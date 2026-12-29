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
    private final tn.esprit.payment.repository.UserProvisioningFenceRepository provisioning;

    public PaymentStateService(PaymentRepository payments, OutboxRepository outbox, JsonMapper json,
            tn.esprit.payment.repository.UserProvisioningFenceRepository provisioning) {
        this.payments = payments;
        this.outbox = outbox;
        this.json = json;
        this.provisioning = provisioning;
    }

    /** status, fraudCheckId et failureReason envoyes par le client sont ignores. */
    public Payment create(PaymentRequest r, UUID sourceWalletId) {
        if (userFence(r.userId()).isClosing()) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT, "Fermeture du compte en cours");
        Payment p = new Payment();
        p.setUserId(r.userId());
        p.setSourceWalletId(sourceWalletId);
        p.setDestinationWalletId(r.destinationWalletId());
        p.setCardId(r.cardId());
        p.setPaymentType(r.paymentType());
        p.setAmount(r.amount().setScale(2, RoundingMode.UNNECESSARY));
        p.setCurrency(r.currency());
        p.setExchange(r.exchange());
        p.setCountry(r.country());
        p.setDeviceId(r.deviceId());
        p.setIdempotencyKey(r.idempotencyKey());
        p.getHistory().add(new PaymentStatusHistory(p, p.getStatus(), "CREATED"));
        return payments.saveAndFlush(p);
    }

    public Payment approve(UUID id, UUID fraudCheckId) {
        Payment p = payments.findByIdForUpdate(id).orElseThrow();
        if (p.getStatus() == PaymentStatus.PENDING) p.setFraudCheckId(fraudCheckId);
        return p;
    }

    private tn.esprit.payment.domain.UserProvisioningFence userFence(UUID userId) {
        return provisioning.lock(userId).orElseGet(() -> provisioning.saveAndFlush(
                new tn.esprit.payment.domain.UserProvisioningFence(userId)));
    }

    public void prepareUserClosure(UUID userId) {
        var fence = userFence(userId);
        if (payments.existsByUserIdAndStatusIn(userId, List.of(PaymentStatus.PENDING, PaymentStatus.PENDING_REVIEW)))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "Des paiements sont encore en cours");
        fence.setClosing(true);
    }

    public void releaseUserClosure(UUID userId) { userFence(userId).setClosing(false); }

    /** Change le statut seulement si le statut actuel est celui attendu (doublons sans effet). */
    public Payment transition(UUID id, PaymentStatus expected, PaymentStatus next, String reason) {
        Payment p = payments.findByIdForUpdate(id).orElseThrow();
        if (p.getStatus() != expected) return p;
        boolean allowed = switch (expected) {
            case PENDING -> next == PaymentStatus.COMPLETED || next == PaymentStatus.PENDING_REVIEW
                    || next == PaymentStatus.FAILED || next == PaymentStatus.REJECTED || next == PaymentStatus.CANCELLED;
            case PENDING_REVIEW -> next == PaymentStatus.PENDING || next == PaymentStatus.REJECTED || next == PaymentStatus.CANCELLED;
            default -> false;
        };
        if (!allowed || (next == PaymentStatus.COMPLETED && p.getFraudCheckId() == null))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Transition de paiement interdite");
        p.setStatus(next);
        p.getHistory().add(new PaymentStatusHistory(p, next, reason));
        if (next == PaymentStatus.COMPLETED) {
            p.setCompletedAt(LocalDateTime.now());
            event(p, "payment.completed");
        }
        if (next == PaymentStatus.FAILED || next == PaymentStatus.REJECTED) {
            p.setFailureReason(reason);
            event(p, next == PaymentStatus.FAILED ? "payment.failed" : "payment.rejected");
        }
        if (next == PaymentStatus.CANCELLED) event(p, "payment.cancelled");
        return p;
    }

    private void event(Payment p, String routingKey) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> body = new HashMap<>(Map.of("eventId", eventId, "paymentId", p.getId(),
                "userId", p.getUserId(), "amount", p.getAmount(), "currency", p.getCurrency()));
        if (p.getCardId() != null) body.put("cardId", p.getCardId());
        outbox.save(new OutboxEvent(eventId, routingKey, json.writeValueAsString(body)));
    }
}
