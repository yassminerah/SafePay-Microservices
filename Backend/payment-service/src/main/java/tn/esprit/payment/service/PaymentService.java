package tn.esprit.payment.service;

import tn.esprit.payment.domain.Payment;
import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentStatusHistory;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.repository.PaymentRepository;
import tn.esprit.payment.repository.PaymentStatusHistoryRepository;
import tn.esprit.payment.web.PaymentNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class PaymentService {

    private final PaymentRepository repository;
    private final PaymentStatusHistoryRepository historyRepository;

    public PaymentService(PaymentRepository repository, PaymentStatusHistoryRepository historyRepository) {
        this.repository = repository;
        this.historyRepository = historyRepository;
    }

    public Payment create(PaymentRequest request) {
        Payment payment = new Payment();
        apply(payment, request);
        addHistory(payment, "CREATED");
        return repository.save(payment);
    }

    @Transactional(readOnly = true)
    public Payment get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<Payment> list(UUID userId, PaymentStatus status) {
        if (userId != null && status != null) {
            return repository.findByUserIdAndStatus(userId, status);
        }
        if (userId != null) {
            return repository.findByUserId(userId);
        }
        if (status != null) {
            return repository.findByStatus(status);
        }
        return repository.findAll();
    }

    public Payment update(UUID id, PaymentRequest request) {
        Payment payment = get(id);
        PaymentStatus before = payment.getStatus();
        apply(payment, request);
        if (payment.getStatus() != before) {
            addHistory(payment, request.failureReason() != null ? request.failureReason() : "STATUS_UPDATED");
        }
        return repository.save(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentStatusHistory> history(UUID id) {
        get(id); // 404 si le paiement n'existe pas
        return historyRepository.findByPaymentIdOrderByCreatedAtAsc(id);
    }

    public void delete(UUID id) {
        repository.delete(get(id));
    }

    private void addHistory(Payment p, String reason) {
        p.getHistory().add(new PaymentStatusHistory(p, p.getStatus(), reason));
    }

    private void apply(Payment p, PaymentRequest r) {
        p.setUserId(r.userId());
        p.setSourceWalletId(r.sourceWalletId());
        p.setDestinationWalletId(r.destinationWalletId());
        p.setCardId(r.cardId());
        p.setPaymentType(r.paymentType());
        p.setAmount(r.amount().setScale(2, RoundingMode.UNNECESSARY));
        p.setCurrency(r.currency());
        p.setFraudCheckId(r.fraudCheckId());
        p.setIdempotencyKey(r.idempotencyKey());
        p.setFailureReason(r.failureReason());
        if (r.status() != null) {
            p.setStatus(r.status());
        }
        if (p.getStatus() == PaymentStatus.COMPLETED && p.getCompletedAt() == null) {
            p.setCompletedAt(LocalDateTime.now());
        } else if (p.getStatus() != PaymentStatus.COMPLETED) {
            p.setCompletedAt(null);
        }
    }
}
