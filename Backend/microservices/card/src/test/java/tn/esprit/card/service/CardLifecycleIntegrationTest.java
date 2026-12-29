package tn.esprit.card.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tn.esprit.card.client.*;
import tn.esprit.card.config.CardOutboxPublisher;
import tn.esprit.card.dto.*;
import tn.esprit.card.entity.CardSpend;
import tn.esprit.card.enums.*;
import tn.esprit.card.repository.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {"spring.cloud.config.enabled=false", "spring.config.import="})
@ActiveProfiles("test")
class CardLifecycleIntegrationTest {
    @Autowired CardService service;
    @Autowired CardRepository cards;
    @Autowired CardSpendRepository spends;
    @Autowired CardStatusHistoryRepository history;
    @Autowired CardOutboxRepository outbox;
    @Autowired UserProvisioningFenceRepository fences;
    @Autowired WalletProvisioningFenceRepository walletFences;
    @MockitoBean UserClient users;
    @MockitoBean WalletClient wallets;
    @MockitoBean ServiceTokenProvider tokens;
    @MockitoBean CardOutboxPublisher publisher;
    UUID user;
    UUID wallet;

    @BeforeEach void setup() {
        outbox.deleteAll(); spends.deleteAll(); history.deleteAll(); cards.deleteAll(); fences.deleteAll(); walletFences.deleteAll();
        user = UUID.randomUUID(); wallet = UUID.randomUUID();
        when(tokens.bearer()).thenReturn("Bearer test");
        when(users.eligibility(user, "Bearer test")).thenReturn(new UserClient.Eligibility(true, "OK"));
        when(wallets.eligibility(wallet, "Bearer test")).thenReturn(new WalletClient.Eligibility(wallet, user, true, "TND"));
    }
    private UUID create() { return service.createCard(new CardRequest(user, wallet, new BigDecimal("100"), LimitPeriod.MONTHLY)).id(); }

    @Test void terminationIsPermanentIdempotentAndAudited() {
        UUID id = create();
        service.terminate(id); service.terminate(id);
        assertThat(service.getCardById(id).status()).isEqualTo(CardStatus.TERMINATED);
        assertThat(history.count()).isEqualTo(1);
        assertThat(outbox.count()).isEqualTo(1);
        assertThat(cards.count()).isEqualTo(1);
        assertThatThrownBy(() -> service.unblockCard(id)).hasMessageContaining("bloqu");
        assertThatThrownBy(() -> service.blockCard(id)).hasMessageContaining("active");
        assertThatThrownBy(() -> service.updateLimit(id, new CardLimitRequest(BigDecimal.TEN, LimitPeriod.DAILY)))
                .hasMessageContaining("résiliée");
        assertThatThrownBy(() -> service.validatePayment(id, new CardPaymentValidationRequest(UUID.randomUUID(), BigDecimal.ONE)))
                .hasMessageContaining("active");
    }
    @Test void reservationsPreventTerminationAndDoNotExpireWithoutAConfirmedOutcome() {
        UUID id = create();
        spends.saveAndFlush(new CardSpend(UUID.randomUUID(), id, new BigDecimal("80"), LocalDateTime.now(ZoneOffset.UTC).minusHours(1)));
        assertThatThrownBy(() -> service.terminate(id)).hasMessageContaining("en cours");
        assertThatThrownBy(() -> service.validatePayment(id, new CardPaymentValidationRequest(UUID.randomUUID(), new BigDecimal("30"))))
                .hasMessageContaining("plafond cumule");
        assertThat(service.getCardById(id).status()).isEqualTo(CardStatus.ACTIVE);
    }
    @Test void loweringTheLimitBelowCommittedSpendingIsRefused() {
        UUID id = create();
        CardSpend spend = new CardSpend(UUID.randomUUID(), id, new BigDecimal("70"), LocalDateTime.now(ZoneOffset.UTC));
        spend.complete(); spends.saveAndFlush(spend);
        assertThatThrownBy(() -> service.updateLimit(id, new CardLimitRequest(new BigDecimal("50"), LimitPeriod.MONTHLY)))
                .hasMessageContaining("inferieur");
        assertThat(service.getCardById(id).spendingLimit()).isEqualByComparingTo("100");
    }
    @Test void closedWalletCannotBeUsedToUnblockACard() {
        UUID id = create(); service.blockCard(id);
        when(wallets.eligibility(wallet, "Bearer test")).thenReturn(new WalletClient.Eligibility(wallet, user, false, "TND"));
        assertThatThrownBy(() -> service.unblockCard(id)).hasMessageContaining("portefeuille");
    }
    @Test void preparationPreventsAnyNewCardUntilExplicitReactivation() {
        UUID id = create();
        assertThatThrownBy(() -> service.prepareUserClosure(user)).hasMessageContaining("Resiliez");
        service.terminate(id); service.prepareUserClosure(user);
        assertThatThrownBy(this::create).hasMessageContaining("Fermeture");
        service.releaseUserClosure(user);
        assertThat(create()).isNotNull();
    }

    @Test void walletClosureRequiresTerminationAndPreventsLateCardCreation() {
        UUID id = create();
        assertThatThrownBy(() -> service.prepareWalletClosure(wallet)).hasMessageContaining("Resiliez");
        service.terminate(id);
        service.prepareWalletClosure(wallet);
        assertThatThrownBy(this::create).hasMessageContaining("cloture");
    }
    @Test void concurrentTerminationAndReservationCannotBothSucceed() throws Exception {
        UUID id = create();
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var terminate = pool.submit(() -> attempt(() -> service.terminate(id), start));
            var validate = pool.submit(() -> attempt(() -> service.validatePayment(id,
                    new CardPaymentValidationRequest(UUID.randomUUID(), BigDecimal.ONE)), start));
            start.countDown();
            Object first = terminate.get(10, java.util.concurrent.TimeUnit.SECONDS);
            Object second = validate.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(java.util.List.of(first, second).stream().filter("OK"::equals).count()).isEqualTo(1);
            if (service.getCardById(id).status() == CardStatus.TERMINATED)
                assertThat(spends.existsByCardIdAndStatus(id, CardSpend.Status.RESERVED)).isFalse();
        } finally { pool.shutdownNow(); }
    }
    private Object attempt(Runnable action, java.util.concurrent.CountDownLatch start) throws InterruptedException {
        start.await();
        try { action.run(); return "OK"; } catch (RuntimeException e) { return e; }
    }
}
