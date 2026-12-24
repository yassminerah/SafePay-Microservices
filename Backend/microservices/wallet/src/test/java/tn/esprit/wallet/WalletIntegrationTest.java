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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@ActiveProfiles("test")
class WalletIntegrationTest {
    @Autowired WalletService service;
    @Autowired WalletRepository wallets;
    @Autowired WalletTransactionRepository transactions;
    @Autowired OutboxEventRepository outbox;
    @MockitoBean UserClient users;
    @MockitoBean OutboxPublisher publisher;
    UUID user;

    @BeforeEach void setup() {
        outbox.deleteAll();
        transactions.deleteAll();
        wallets.deleteAll();
        user = UUID.randomUUID();
        when(users.checkEligibility(user)).thenReturn(new UserEligibilityResponse(user, true, "ACTIVE", "VERIFIED", "OK"));
    }
    private Wallet create(String currency) { return service.create(user, currency); }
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
        verify(users).checkEligibility(user);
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
        Wallet a = funded(), b = create("EUR"); UUID op = UUID.randomUUID();
        var result = service.transfer(a.getId(), b.getId(), op, new BigDecimal("40"));
        balance(a, "60"); balance(b, "40");
        assertThat(transactions.findByOperationId(op)).hasSize(2);
        assertThat(outbox.findAll()).singleElement().satisfies(e -> assertThat(e.getRoutingKey()).isEqualTo("wallet.transfer.completed"));
        assertThat(service.transfer(a.getId(), b.getId(), op, new BigDecimal("40"))).isEqualTo(result);
        balance(a, "60"); balance(b, "40"); assertThat(outbox.count()).isEqualTo(1);
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), op, BigDecimal.ONE)).isInstanceOf(DuplicateOperationException.class);
    }
    @Test void insufficientBalanceDoesNotChangeEitherWallet() {
        Wallet a = funded(), b = create("EUR");
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), UUID.randomUUID(), new BigDecimal("101"))).isInstanceOf(InsufficientBalanceException.class);
        balance(a, "100"); balance(b, "0"); assertThat(outbox.count()).isZero(); assertThat(transactions.count()).isEqualTo(1);
    }
    @Test void currencyMismatchRejected() {
        Wallet a = funded(), b = create("USD");
        assertThatThrownBy(() -> service.transfer(a.getId(), b.getId(), UUID.randomUUID(), BigDecimal.ONE)).isInstanceOf(CurrencyMismatchException.class);
        balance(a, "100"); balance(b, "0"); assertThat(outbox.count()).isZero();
    }
    @Test void blockedWalletRejectsTopUpAndTransfer() {
        Wallet a = funded(), b = create("EUR"); service.block(a.getId());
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
        when(users.checkEligibility(user)).thenReturn(new UserEligibilityResponse(user, false, "SUSPENDED", "VERIFIED", "Suspended"));
        assertThatThrownBy(() -> create("EUR")).isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(403));
        assertThat(wallets.count()).isZero();
    }
    @Test void unavailableUserServiceDoesNotChangeBalance() {
        Wallet w = funded();
        when(users.checkEligibility(user)).thenThrow(mock(FeignException.class));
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
