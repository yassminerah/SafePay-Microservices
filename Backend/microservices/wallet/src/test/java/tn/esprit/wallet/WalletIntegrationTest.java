package tn.esprit.wallet;

import java.math.BigDecimal;
import java.util.UUID;
import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.wallet.client.*;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.enums.*;
import tn.esprit.wallet.exceptions.*;
import tn.esprit.wallet.messaging.OutboxPublisher;
import tn.esprit.wallet.repositories.*;
import tn.esprit.wallet.services.WalletService;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {"spring.cloud.config.enabled=false", "spring.config.import="})
@ActiveProfiles("test")
class WalletIntegrationTest {
    @Autowired WalletService service;
    @Autowired WalletRepository wallets;
    @Autowired WalletTransactionRepository transactions;
    @Autowired OutboxEventRepository outbox;
    @Autowired WalletStatusHistoryRepository statusHistory;
    @MockitoBean UserClient users;
    @MockitoBean ServiceTokenProvider serviceTokens;
    @MockitoBean OutboxPublisher publisher;
    @MockitoBean ClosureChecks closureChecks;
    UUID user;

    @BeforeEach void setup() {
        statusHistory.deleteAll();
        outbox.deleteAll();
        transactions.deleteAll();
        wallets.deleteAll();
        user = UUID.randomUUID();
        when(serviceTokens.bearer()).thenReturn("Bearer test-service-token");
        when(users.checkEligibility(user, "Bearer test-service-token")).thenReturn(new UserEligibilityResponse(user, true, "ACTIVE", "VERIFIED", "OK"));
    }
    private Wallet create(String currency) { return service.create(user, currency); }
    @Test void closesOnlyZeroBalanceWithoutPendingObligationsAndPreservesHistory() {
        Wallet source = funded(), target = recipient();
        assertThatThrownBy(() -> service.close(source.getId())).hasMessageContaining("solde");
        service.transfer(source.getId(), target.getId(), UUID.randomUUID(), new BigDecimal("100"));
        long count = transactions.count();
        when(closureChecks.hasObligations(source.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.close(source.getId())).hasMessageContaining("en cours");
        when(closureChecks.hasObligations(source.getId())).thenReturn(false);
        service.close(source.getId()); service.close(source.getId());
        assertThat(service.get(source.getId()).getStatus()).isEqualTo(WalletStatus.CLOSED);
        service.setUserSuspended(user, false);
        assertThat(service.get(source.getId()).getStatus()).isEqualTo(WalletStatus.CLOSED);
        assertThat(transactions.count()).isEqualTo(count);
        assertThatThrownBy(() -> service.topUp(source.getId(), UUID.randomUUID(), BigDecimal.ONE))
                .isInstanceOf(WalletClosedException.class);
    }

    @Test void refusesClosureWhenChecksAreUnavailable() {
        Wallet w = create("EUR");
        when(closureChecks.hasObligations(w.getId())).thenThrow(new ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> service.close(w.getId())).isInstanceOf(ResponseStatusException.class);
        assertThat(service.get(w.getId()).getStatus()).isEqualTo(WalletStatus.ACTIVE);
    }

    @Test void changesOnlyTheWalletLabelAndRejectsUpdatesAfterClosure() {
        Wallet w = create("EUR");
        assertThat(service.updateLabel(w.getId(), " Voyages ").getLabel()).isEqualTo("Voyages");
        balance(w, "0");
        service.close(w.getId());
        assertThatThrownBy(() -> service.updateLabel(w.getId(), "Autre")).isInstanceOf(WalletClosedException.class);
    }

    @Test void blockWithFundsIsAuditedAndReactivationDoesNotClearAnAdministrativeBlock() {
        Wallet w = funded();
        service.block(w.getId(), "ADMIN", "Controle de securite", "admin-sub");
        balance(w, "100");
        service.setUserSuspended(user, false);
        assertThat(service.get(w.getId()).getStatus()).isEqualTo(WalletStatus.BLOCKED);
        assertThatThrownBy(() -> service.close(w.getId())).hasMessageContaining("blocage");
        assertThatThrownBy(() -> service.debit(w.getId(), UUID.randomUUID(), null, BigDecimal.ONE, TransactionSource.TRANSFER))
                .isInstanceOf(WalletBlockedException.class);
        service.unblock(w.getId(), "Controle termine", "admin-sub");
        assertThat(service.statusHistory(w.getId())).hasSize(2).allSatisfy(entry ->
                assertThat(entry.getActor()).isEqualTo("admin-sub"));
        assertThat(service.get(w.getId()).getStatus()).isEqualTo(WalletStatus.ACTIVE);
    }

    @Test void unresolvedSecurityBlockCannotBeClosedEvenWithZeroBalance() {
        Wallet w = create("EUR");
        service.block(w.getId(), "CLIENT", "Carte perdue", "client-sub");
        assertThatThrownBy(() -> service.close(w.getId())).hasMessageContaining("blocage");
        assertThatThrownBy(() -> service.unblock(w.getId(), " ", "admin-sub")).isInstanceOf(IllegalArgumentException.class);
        service.unblock(w.getId(), "Verification effectuee", "admin-sub");
        service.close(w.getId(), "Demande de cloture", "client-sub");
        assertThat(service.get(w.getId()).getStatus()).isEqualTo(WalletStatus.CLOSED);
        assertThat(service.statusHistory(w.getId())).hasSize(3);
    }

    @Test void userClosureFenceSerializesResourceCreationAndCanBeReleasedBeforeReactivation() {
        Wallet w = create("EUR");
        assertThatThrownBy(() -> service.prepareUserClosure(user)).hasMessageContaining("Cloturez");
        service.close(w.getId());
        service.prepareUserClosure(user);
        assertThatThrownBy(() -> create("USD")).hasMessageContaining("Fermeture");
        service.releaseUserClosure(user);
        assertThat(create("USD").getStatus()).isEqualTo(WalletStatus.ACTIVE);
    }

    @Test void durableCancellationPreventsAnyLaterDebit() {
        Wallet a = funded(), b = recipient(); UUID op = UUID.randomUUID();
        assertThat(service.cancelTransfer(op, a.getId(), b.getId()).outcome()).isEqualTo("CANCELLED");
        assertThat(service.cancelTransfer(op, a.getId(), b.getId()).outcome()).isEqualTo("CANCELLED");
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), op, BigDecimal.TEN))
                .hasMessage("TRANSFER_CANCELLED");
        balance(a, "100"); balance(b, "0");
        assertThat(transactions.findByOperationId(op)).isEmpty();
    }

    @Test void cancellationOfAnExecutedTransferReturnsReceiptWithoutReversingFunds() {
        Wallet a = funded(), b = recipient(); UUID op = UUID.randomUUID();
        service.transfer(a.getId(), b.getId(), op, BigDecimal.TEN);
        assertThat(service.cancelTransfer(op, a.getId(), b.getId()).outcome()).isEqualTo("EXECUTED");
        balance(a, "90"); balance(b, "10");
    }

    private Object attempt(Runnable work, java.util.concurrent.CountDownLatch start) throws InterruptedException {
        start.await();
        try { work.run(); return "OK"; } catch (RuntimeException e) { return e; }
    }

    @Test void concurrentClosureAndTransferCannotCreditAClosedWallet() throws Exception {
        Wallet a = funded(), b = recipient();
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var close = pool.submit(() -> attempt(() -> service.close(b.getId()), start));
            var transfer = pool.submit(() -> attempt(() -> service.transfer(a.getId(), b.getId(), UUID.randomUUID(), BigDecimal.TEN), start));
            start.countDown();
            Object closed = close.get(10, java.util.concurrent.TimeUnit.SECONDS);
            Object moved = transfer.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(java.util.List.of(closed, moved).stream().filter("OK"::equals).count()).isEqualTo(1);
            if ("OK".equals(closed)) { balance(a, "100"); balance(b, "0");
                assertThat(service.get(b.getId()).getStatus()).isEqualTo(WalletStatus.CLOSED);
            } else { balance(a, "90"); balance(b, "10"); }
        } finally { pool.shutdownNow(); }
    }

    @Test void concurrentCancellationAndTransferHaveOnlyOneFinancialOutcome() throws Exception {
        Wallet a = funded(), b = recipient(); UUID op = UUID.randomUUID();
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var cancel = pool.submit(() -> { start.await(); return service.cancelTransfer(op, a.getId(), b.getId()); });
            var transfer = pool.submit(() -> attempt(() -> service.transfer(a.getId(), b.getId(), op, BigDecimal.TEN), start));
            start.countDown();
            var outcome = cancel.get(10, java.util.concurrent.TimeUnit.SECONDS);
            Object moved = transfer.get(10, java.util.concurrent.TimeUnit.SECONDS);
            if ("CANCELLED".equals(outcome.outcome())) {
                assertThat(moved).isInstanceOf(InvalidWalletOperationException.class); balance(a, "100"); balance(b, "0");
            } else { assertThat(moved).isEqualTo("OK"); balance(a, "90"); balance(b, "10"); }
            assertThat(transactions.findByOperationId(op)).hasSize("CANCELLED".equals(outcome.outcome()) ? 0 : 2);
        } finally { pool.shutdownNow(); }
    }
    private Wallet recipient() {
        UUID other = UUID.randomUUID();
        when(users.checkEligibility(other, "Bearer test-service-token"))
                .thenReturn(new UserEligibilityResponse(other, true, "ACTIVE", "VERIFIED", "OK"));
        return service.create(other, "EUR");
    }
    private Wallet funded() {
        Wallet w = create("EUR");
        return service.topUp(w.getId(), UUID.randomUUID(), new BigDecimal("100"));
    }
    private void balance(Wallet w, String expected) {
        assertThat(service.getBalance(w.getId())).isEqualByComparingTo(expected);
    }
    @Test void createsActiveWalletWithZeroBalance() {
        Wallet w = create("eur");
        assertThat(w.getId()).isNotNull();
        assertThat(w.getCurrency()).isEqualTo("EUR");
        assertThat(w.getStatus()).isEqualTo(WalletStatus.ACTIVE);
        balance(w, "0");
        verify(users).checkEligibility(user, "Bearer test-service-token");
    }
    @Test void duplicateCurrencyForSameUserReturnsConflict() {
        create("EUR");
        assertThatThrownBy(() -> create("eur"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        assertThat(wallets.count()).isEqualTo(1);
    }
    @Test void topUpPersistsCredit() {
        Wallet w = funded();
        balance(w, "100");
        assertThat(transactions.findByWallet_Id(w.getId())).singleElement().satisfies(t -> {
            assertThat(t.getType()).isEqualTo(TransactionType.CREDIT);
            assertThat(t.getSource()).isEqualTo(TransactionSource.TOP_UP);
            assertThat(t.getAmount()).isEqualByComparingTo("100");
            assertThat(t.getBalanceAfter()).isEqualByComparingTo("100");
        });
    }
    @Test void duplicateTopUpDoesNotCreditTwice() {
        Wallet w = create("EUR"); UUID op = UUID.randomUUID();
        service.topUp(w.getId(), op, BigDecimal.TEN);
        assertThatThrownBy(() -> service.topUp(w.getId(), op, BigDecimal.TEN)).isInstanceOf(DuplicateOperationException.class);
        balance(w, "10"); assertThat(transactions.count()).isEqualTo(1);
    }
    @Test void transferPersistsBothEntriesAndOneOutboxEvent() {
        Wallet a = funded(), b = recipient(); UUID op = UUID.randomUUID();
        var result = service.transfer(a.getId(), b.getId(), op, new BigDecimal("40"));
        balance(a, "60"); balance(b, "40");
        assertThat(transactions.findByOperationId(op)).hasSize(2);
        assertThat(outbox.findAll()).singleElement().satisfies(e -> assertThat(e.getRoutingKey()).isEqualTo("wallet.transfer.completed"));
        assertThat(service.transfer(a.getId(), b.getId(), op, new BigDecimal("40"))).isEqualTo(result);
        balance(a, "60"); balance(b, "40"); assertThat(outbox.count()).isEqualTo(1);
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), op, BigDecimal.ONE)).isInstanceOf(DuplicateOperationException.class);
    }
    @Test void insufficientBalanceDoesNotChangeEitherWallet() {
        Wallet a = funded(), b = recipient();
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), UUID.randomUUID(), new BigDecimal("101"))).isInstanceOf(InsufficientBalanceException.class);
        balance(a, "100"); balance(b, "0"); assertThat(outbox.count()).isZero(); assertThat(transactions.count()).isEqualTo(1);
    }
    @Test void currencyMismatchRejected() {
        Wallet a = funded(), b = create("USD");
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), UUID.randomUUID(), BigDecimal.ONE)).isInstanceOf(CurrencyMismatchException.class);
        balance(a, "100"); balance(b, "0"); assertThat(outbox.count()).isZero();
    }
    @Test void exchangeDebitsAndCreditsOnceAtConfirmedRate() {
        Wallet source = funded();
        Wallet target = create("USD");
        BigDecimal amount = new BigDecimal("31.00");
        var quote = service.quote(user, source.getId(), target.getId(), amount);
        assertThat(quote.amount()).isEqualByComparingTo("34.00");
        UUID operation = UUID.randomUUID();
        var request = new tn.esprit.wallet.dto.TransferRequest(source.getId(), target.getId(),
                operation, amount, user, "EUR", quote);
        assertThat(service.transfer(request)).isEqualTo(service.transfer(request));
        balance(source, "69.00");
        balance(target, "34.00");
        assertThat(transactions.findByOperationId(operation)).hasSize(2);
    }

    @Test void exchangeRejectsAnotherOwnerAndModifiedQuote() {
        Wallet source = funded();
        Wallet target = create("TND");
        Wallet other = recipient();
        assertThatThrownBy(() -> service.quote(user, source.getId(), other.getId(), BigDecimal.ONE))
                .isInstanceOf(ResponseStatusException.class);
        var altered = new tn.esprit.wallet.dto.ExchangeQuote("TND", BigDecimal.TEN, BigDecimal.TEN);
        assertThatThrownBy(() -> service.transfer(new tn.esprit.wallet.dto.TransferRequest(
                source.getId(), target.getId(), UUID.randomUUID(), BigDecimal.ONE, user, "EUR", altered)))
                .isInstanceOf(CurrencyMismatchException.class);
        balance(source, "100");
        balance(target, "0");
    }

    @Test void blockedWalletRejectsTopUpAndTransfer() {
        Wallet a = funded(), b = recipient(); service.block(a.getId());
        assertThat(service.isEligible(a.getId())).isFalse();
        assertThatThrownBy(() -> service.topUp(a.getId(), UUID.randomUUID(), BigDecimal.ONE)).isInstanceOf(WalletBlockedException.class);
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), UUID.randomUUID(), BigDecimal.ONE)).isInstanceOf(WalletBlockedException.class);
        balance(a, "100"); balance(b, "0");
        service.unblock(a.getId()); assertThat(service.isEligible(a.getId())).isTrue();
    }
    @Test void rejectsInvalidAmount() {
        Wallet w = create("EUR");
        for (BigDecimal amount : new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ONE.negate(), new BigDecimal("1.001")}) {
            assertThatThrownBy(() -> service.topUp(w.getId(), UUID.randomUUID(), amount)).isInstanceOf(InvalidAmountException.class);
        }
        balance(w, "0"); assertThat(transactions.count()).isZero();
    }
    @Test void ineligibleUserCannotCreateWallet() {
        when(users.checkEligibility(user, "Bearer test-service-token")).thenReturn(new UserEligibilityResponse(user, false, "SUSPENDED", "VERIFIED", "Suspended"));
        assertThatThrownBy(() -> create("EUR")).isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(403));
        assertThat(wallets.count()).isZero();
    }
    @Test void unavailableUserServiceDoesNotChangeBalance() {
        Wallet w = funded();
        when(users.checkEligibility(user, "Bearer test-service-token")).thenThrow(mock(FeignException.class));
        assertThatThrownBy(() -> service.topUp(w.getId(), UUID.randomUUID(), BigDecimal.TEN)).isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
        balance(w, "100"); assertThat(transactions.count()).isEqualTo(1);
    }
    @Test void suspensionAndReactivationAffectAllUserWallets() {
        Wallet a = create("EUR"), b = create("USD");
        service.setUserSuspended(user, true);
        assertThat(service.get(a.getId()).getStatus()).isEqualTo(WalletStatus.BLOCKED);
        assertThat(service.get(b.getId()).getStatus()).isEqualTo(WalletStatus.BLOCKED);
        service.setUserSuspended(user, false);
        assertThat(service.get(a.getId()).getStatus()).isEqualTo(WalletStatus.ACTIVE);
        assertThat(service.get(b.getId()).getStatus()).isEqualTo(WalletStatus.ACTIVE);
    }
}
