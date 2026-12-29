package tn.esprit.payment.service;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tn.esprit.payment.domain.*;
import tn.esprit.payment.repository.*;
import tn.esprit.payment.messaging.OutboxRepository;
import tn.esprit.payment.messaging.OutboxPublisher;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {"spring.cloud.config.enabled=false", "spring.config.import="})
@ActiveProfiles("test")
class PaymentStateIntegrationTest {
    @Autowired PaymentStateService state;
    @Autowired PaymentRepository payments;
    @Autowired PaymentStatusHistoryRepository history;
    @Autowired OutboxRepository outbox;
    @MockitoBean OutboxPublisher publisher;
    @BeforeEach void clear() { outbox.deleteAll(); history.deleteAll(); payments.deleteAll(); }
    private UUID create() {
        Payment p = new Payment(); p.setUserId(UUID.randomUUID()); p.setSourceWalletId(UUID.randomUUID());
        p.setDestinationWalletId(UUID.randomUUID()); p.setAmount(BigDecimal.TEN); p.setCurrency("TND");
        p.setPaymentType(PaymentType.TRANSFER); p.setFraudCheckId(UUID.randomUUID());
        return payments.saveAndFlush(p).getId();
    }
    @Test void terminalStateAndItsHistoryCannotBeOverwritten() {
        UUID id = create();
        state.transition(id, PaymentStatus.PENDING, PaymentStatus.CANCELLED, "TEST");
        state.transition(id, PaymentStatus.PENDING, PaymentStatus.COMPLETED, "LATE");
        assertThat(payments.findById(id).orElseThrow().getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(history.count()).isEqualTo(1); assertThat(outbox.count()).isEqualTo(1);
        assertThatThrownBy(() -> state.transition(id, PaymentStatus.CANCELLED, PaymentStatus.PENDING, "FORGED"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }
    @Test void closureFenceRejectsDelayedCreationAfterTheAccountWasChecked() {
        UUID userId = UUID.randomUUID();
        state.prepareUserClosure(userId);
        var request = new tn.esprit.payment.dto.PaymentRequest(userId, UUID.randomUUID(), UUID.randomUUID(), null,
                PaymentType.TRANSFER, BigDecimal.TEN, "TND", null, null, "late", null, "TN", "test-device-001", null);
        assertThatThrownBy(() -> state.create(request, request.sourceWalletId()))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(payments.count()).isZero();
        state.releaseUserClosure(userId);
        assertThat(state.create(request, request.sourceWalletId()).getId()).isNotNull();
    }
    @Test void concurrentCompletionCreatesOnlyOneHistoryAndOneEvent() throws Exception {
        UUID id = create();
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Payment> work = () -> {
                start.await(); return state.transition(id, PaymentStatus.PENDING, PaymentStatus.COMPLETED, "REPLAY");
            };
            var a = pool.submit(work); var b = pool.submit(work); start.countDown();
            a.get(10, java.util.concurrent.TimeUnit.SECONDS); b.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(history.count()).isEqualTo(1); assertThat(outbox.count()).isEqualTo(1);
            assertThat(payments.findById(id).orElseThrow().getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        } finally { pool.shutdownNow(); }
    }
}
