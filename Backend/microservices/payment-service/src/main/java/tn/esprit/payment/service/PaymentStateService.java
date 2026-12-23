package tn.esprit.payment.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.payment.domain.*;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.messaging.OutboxEvent;
import tn.esprit.payment.messaging.OutboxRepository;
import tn.esprit.payment.repository.PaymentRepository;
import tools.jackson.databind.json.JsonMapper;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

/** Chaque methode est une transaction locale : aucun appel distant ici. */
@Service
@Transactional
public class PaymentStateService {
    private final PaymentRepository payments;
    private final OutboxRepository outbox;
    private final JsonMapper json;

    public PaymentStateService(PaymentRepository payments, OutboxRepository outbox, JsonMapper json) {
        this.payments = payments;
        this.outbox = outbox;
        this.json = json;
    }

    /** status, fraudCheckId et failureReason envoyes par le client sont ignores. */
    public Payment create(PaymentRequest r, UUID sourceWalletId) {
        Payment p = new Payment();
        p.setUserId(r.userId());
        p.setSourceWalletId(sourceWalletId);
        p.setDestinationWalletId(r.destinationWalletId());
        p.setCardId(r.cardId());
        p.setPaymentType(r.paymentType());
        p.setAmount(r.amount().setScale(2, RoundingMode.UNNECESSARY));
        p.setCurrency(r.currency());
        p.setIdempotencyKey(r.idempotencyKey());
        p.getHistory().add(new PaymentStatusHistory(p, p.getStatus(), "CREATED"));
        return payments.saveAndFlush(p);
    }

    public Payment approve(UUID id, UUID fraudCheckId) {
        Payment p = payments.findById(id).orElseThrow();
        p.setFraudCheckId(fraudCheckId);
        return p;
    }

    /** Change le statut seulement si le statut actuel est celui attendu (doublons sans effet). */
    public Payment transition(UUID id, PaymentStatus expected, PaymentStatus next, String reason) {
        Payment p = payments.findById(id).orElseThrow();
        if (p.getStatus() != expected) return p;
        p.setStatus(next);
        p.getHistory().add(new PaymentStatusHistory(p, next, reason));
        if (next == PaymentStatus.COMPLETED) {
            p.setCompletedAt(LocalDateTime.now());
            event(p, "payment.completed");
        }
        if (next == PaymentStatus.FAILED || next == PaymentStatus.REJECTED) {
            p.setFailureReason(reason);
            if (next == PaymentStatus.FAILED) event(p, "payment.failed");
        }
        return p;
    }

    private void event(Payment p, String routingKey) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> body = Map.of("eventId", eventId, "paymentId", p.getId(),
                "userId", p.getUserId(), "amount", p.getAmount(), "currency", p.getCurrency());
        outbox.save(new OutboxEvent(eventId, routingKey, json.writeValueAsString(body)));
    }
}
