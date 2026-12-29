package tn.esprit.payment.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import feign.FeignException;
import tn.esprit.payment.client.*;
import tn.esprit.payment.domain.*;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.repository.PaymentRepository;

class PaymentOrchestratorTest {
    private final UserClient users = mock(UserClient.class);
    private final FraudClient fraud = mock(FraudClient.class);
    private final CardClient cards = mock(CardClient.class);
    private final WalletClient wallets = mock(WalletClient.class);
    private final PaymentStateService state = mock(PaymentStateService.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final ServiceTokenProvider tokens = mock(ServiceTokenProvider.class);
    private final PaymentOperationCoordinator coordinator = mock(PaymentOperationCoordinator.class);
    private final PaymentOrchestrator orchestrator =
            new PaymentOrchestrator(users, fraud, cards, wallets, state, payments, tokens, coordinator);

    private final UUID user = UUID.randomUUID();
    private final UUID source = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();

    @BeforeEach
    void setup() {
        when(coordinator.locked(any(), any())).thenAnswer(call -> {
            java.util.function.Function<Payment, Payment> work = call.getArgument(1);
            return work.apply(payments.findById(call.getArgument(0)).orElseThrow());
        });
        when(wallets.outcome(any(), any(), any(), any())).thenReturn(new WalletClient.Outcome("UNKNOWN"));
        when(tokens.bearer()).thenReturn("Bearer service-token");
        when(users.eligibility(user, "Bearer service-token"))
                .thenReturn(new UserClient.Eligibility(user, true, "OK"));
        when(wallets.eligibility(source, "Bearer service-token"))
                .thenReturn(new WalletClient.Eligibility(source, user, true, "TND"));
        when(wallets.eligibility(target, "Bearer service-token"))
                .thenReturn(new WalletClient.Eligibility(target, UUID.randomUUID(), true, "TND"));
    }

    private PaymentRequest request() {
        return new PaymentRequest(user, source, target, null, PaymentType.TRANSFER,
                new BigDecimal("10.00"), "TND", null, null, "test-key", null);
    }

    private Payment pending() {
        Payment p = new Payment(); p.setId(UUID.randomUUID()); p.setUserId(user);
        p.setSourceWalletId(source); p.setDestinationWalletId(target); p.setCurrency("TND");
        p.setAmount(BigDecimal.TEN); p.setFraudCheckId(UUID.randomUUID());
        when(payments.findById(p.getId())).thenReturn(Optional.of(p));
        when(state.transition(eq(p.getId()), any(), any(), any())).thenAnswer(call -> {
            p.setStatus(call.getArgument(2)); return p;
        });
        return p;
    }

    @Test void lostWalletResponseIsReconciledEvenIfUserIsNowSuspended() {
        Payment p = pending();
        when(wallets.outcome(eq(p.getId()), any(), any(), any())).thenReturn(new WalletClient.Outcome("EXECUTED"));
        when(users.eligibility(any(), any())).thenReturn(new UserClient.Eligibility(user, false, "SUSPENDED"));
        assertThat(orchestrator.execute(p.getId()).getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(wallets, never()).transfer(any(), any());
        verify(users, never()).eligibility(any(), any());
    }

    @Test void confirmedCancellationIsIdempotentAndNeverDebits() {
        Payment p = pending(); p.setStatus(PaymentStatus.PENDING_REVIEW);
        when(wallets.cancel(eq(p.getId()), any(), any())).thenReturn(new WalletClient.Outcome("CANCELLED"));
        assertThat(orchestrator.cancel(p.getId()).getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(orchestrator.cancel(p.getId()).getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        verify(wallets, times(1)).cancel(eq(p.getId()), any(), any());
        verify(wallets, never()).transfer(any(), any());
    }

    @Test void unconfirmedCancellationKeepsPaymentPending() {
        Payment p = pending();
        FeignException unavailable = mock(FeignException.class);
        when(unavailable.status()).thenReturn(503);
        when(wallets.cancel(eq(p.getId()), any(), any())).thenThrow(unavailable);
        assertThatThrownBy(() -> orchestrator.cancel(p.getId())).isInstanceOf(ResponseStatusException.class);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(state, never()).transition(any(), any(), any(), any());
    }

    @Test void cancellationOfPreviouslyExecutedPaymentReconcilesWithoutRefunding() {
        Payment p = pending();
        when(wallets.cancel(eq(p.getId()), any(), any())).thenReturn(new WalletClient.Outcome("EXECUTED"));
        assertThat(orchestrator.cancel(p.getId()).getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(wallets, never()).transfer(any(), any());
    }

    @Test void cancelledWalletFenceStopsRetriesBeforeAnyChecksOrDebit() {
        Payment p = pending();
        when(wallets.outcome(eq(p.getId()), any(), any(), any())).thenReturn(new WalletClient.Outcome("CANCELLED"));
        assertThat(orchestrator.execute(p.getId()).getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        verify(wallets, never()).transfer(any(), any());
        verifyNoInteractions(fraud);
    }

    @Test void businessRefusalAfterTimeoutRequiresWalletFenceBeforeMarkingFailed() {
        Payment p = pending();
        when(users.eligibility(user, "Bearer service-token")).thenReturn(new UserClient.Eligibility(user, false, "SUSPENDED"));
        when(wallets.cancel(eq(p.getId()), any(), any())).thenReturn(new WalletClient.Outcome("CANCELLED"));
        assertThat(orchestrator.execute(p.getId()).getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(wallets).cancel(eq(p.getId()), any(), any());
        verify(wallets, never()).transfer(any(), any());
    }

    @Test void lateDebitWinsReconciliationInsteadOfAnIncorrectFailedStatus() {
        Payment p = pending();
        when(users.eligibility(user, "Bearer service-token")).thenReturn(new UserClient.Eligibility(user, false, "SUSPENDED"));
        when(wallets.cancel(eq(p.getId()), any(), any())).thenReturn(new WalletClient.Outcome("EXECUTED"));
        assertThat(orchestrator.execute(p.getId()).getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(wallets, never()).transfer(any(), any());
    }

    @Test void mandatoryControlOutageDoesNotRejectAManuallyApprovedReview() {
        Payment p = pending(); p.setStatus(PaymentStatus.PENDING_REVIEW);
        when(users.eligibility(any(), any())).thenThrow(new ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> orchestrator.reviewCompleted(p.getId(), "APPROVED"))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING_REVIEW);
        verify(state, never()).transition(any(), any(), any(), any());
        verify(wallets, never()).transfer(any(), any());
    }

    @Test
    void exchangeRequiresSameOwnerAndConfirmedAmount() {
        Exchange quote = new Exchange("USD", new BigDecimal("0.32"), new BigDecimal("3.20"));
        PaymentRequest r = new PaymentRequest(user, source, target, null, PaymentType.TRANSFER,
                new BigDecimal("10.00"), "TND", null, null, "fx-key", null, "TN", "device-001", quote);
        when(wallets.eligibility(target, "Bearer service-token"))
                .thenReturn(new WalletClient.Eligibility(target, UUID.randomUUID(), true, "USD"));
        assertThatThrownBy(() -> orchestrator.create(r)).isInstanceOf(ResponseStatusException.class);
        verify(state, never()).create(any(), any());
        verifyNoInteractions(fraud);
    }

    @Test
    void rejectsTransferFromSomeoneElsesWallet() {
        when(wallets.eligibility(source, "Bearer service-token"))
                .thenReturn(new WalletClient.Eligibility(source, UUID.randomUUID(), true, "TND"));
        assertThatThrownBy(() -> orchestrator.create(request()))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(422));
        verify(state, never()).create(any(), any());
    }

    @Test
    void suspiciousTransferStaysPendingReviewWithoutDebit() {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setUserId(user);
        payment.setStatus(PaymentStatus.PENDING);
        when(state.create(any(), eq(source))).thenReturn(payment);
        UUID check = UUID.randomUUID();
        when(fraud.check(any(), eq("Bearer service-token")))
                .thenReturn(new FraudClient.Result(check, "SUSPICIOUS"));
        when(state.transition(payment.getId(), PaymentStatus.PENDING, PaymentStatus.PENDING_REVIEW,
                "FRAUD_SUSPICIOUS")).thenAnswer(invocation -> {
                    payment.setStatus(PaymentStatus.PENDING_REVIEW);
                    return payment;
                });

        Payment result = orchestrator.create(request());

        assertThat(result.getStatus()).isEqualTo(PaymentStatus.PENDING_REVIEW);
        verify(wallets, never()).transfer(any(), anyString());
    }

    @Test
    void walletFailureWithUnknownOutcomeKeepsPaymentPending() {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setUserId(user);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setFraudCheckId(UUID.randomUUID());
        payment.setSourceWalletId(source);
        payment.setDestinationWalletId(target);
        payment.setAmount(new BigDecimal("10.00"));
        payment.setCurrency("TND");
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));
        FeignException unavailable = mock(FeignException.class);
        when(unavailable.status()).thenReturn(503);
        doThrow(unavailable).when(wallets).transfer(any(), eq("Bearer service-token"));

        assertThat(orchestrator.execute(payment.getId())).isSameAs(payment);
        verify(state, never()).transition(any(), any(), any(), any());
    }

    @Test
    void idempotencyKeyCannotBeReusedWithAnotherSource() {
        Payment existing = new Payment();
        existing.setUserId(user);
        existing.setSourceWalletId(UUID.randomUUID());
        existing.setDestinationWalletId(target);
        existing.setAmount(new BigDecimal("10.00"));
        existing.setCurrency("TND");
        existing.setPaymentType(PaymentType.TRANSFER);
        when(payments.findByUserIdAndIdempotencyKey(user, "test-key"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> orchestrator.create(request()))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(409));
        verify(state, never()).create(any(), any());
    }

    @Test
    void retryAfterWalletTimeoutUsesTheSameOperationId() {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setUserId(user);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setFraudCheckId(UUID.randomUUID());
        payment.setSourceWalletId(source);
        payment.setDestinationWalletId(target);
        payment.setAmount(new BigDecimal("10.00"));
        payment.setCurrency("TND");
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));
        FeignException unavailable = mock(FeignException.class);
        when(unavailable.status()).thenReturn(503);
        doThrow(unavailable).doNothing().when(wallets).transfer(any(), eq("Bearer service-token"));
        when(state.transition(payment.getId(), PaymentStatus.PENDING, PaymentStatus.COMPLETED,
                "WALLET_CONFIRMED")).thenAnswer(invocation -> {
                    payment.setStatus(PaymentStatus.COMPLETED);
                    return payment;
                });

        assertThat(orchestrator.execute(payment.getId()).getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(orchestrator.execute(payment.getId()).getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        var transfers = org.mockito.ArgumentCaptor.forClass(WalletClient.Transfer.class);
        verify(wallets, times(2)).transfer(transfers.capture(), eq("Bearer service-token"));
        assertThat(transfers.getAllValues()).allSatisfy(t ->
                assertThat(t.operationId()).isEqualTo(payment.getId()));
    }
    @Test
    void fraudOutageLeavesPaymentPendingWithoutDebit() {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setUserId(user);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setCurrency("TND");
        payment.setAmount(new BigDecimal("10.00"));
        payment.setDestinationWalletId(target);
        payment.setCountry("TN");
        payment.setDeviceId("device-001");
        when(state.create(any(), eq(source))).thenReturn(payment);
        FeignException unavailable = mock(FeignException.class);
        when(unavailable.status()).thenReturn(503);
        when(fraud.check(any(), eq("Bearer service-token"))).thenThrow(unavailable);
        PaymentRequest request = new PaymentRequest(user, source, target, null,
                PaymentType.TRANSFER, new BigDecimal("10.00"), "TND", null, null,
                "test-key", null, "TN", "device-001", null);

        assertThat(orchestrator.create(request).getStatus()).isEqualTo(PaymentStatus.PENDING);
        var sent = org.mockito.ArgumentCaptor.forClass(FraudClient.Request.class);
        verify(fraud).check(sent.capture(), eq("Bearer service-token"));
        assertThat(sent.getValue().currency()).isEqualTo("TND");
        assertThat(sent.getValue().country()).isEqualTo("TN");
        assertThat(sent.getValue().deviceId()).isEqualTo("device-001");
        assertThat(sent.getValue().destinationWalletId()).isEqualTo(target);
        verify(wallets, never()).transfer(any(), anyString());
    }

    @Test
    void walletEventCannotCompletePaymentWithoutFraudApproval() {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setStatus(PaymentStatus.PENDING);
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));
        orchestrator.transferCompleted(payment.getId());
        verify(state, never()).transition(any(), any(), any(), any());
    }
}
