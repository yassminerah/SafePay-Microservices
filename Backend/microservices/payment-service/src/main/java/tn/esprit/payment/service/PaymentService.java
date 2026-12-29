package tn.esprit.payment.service;

import tn.esprit.payment.domain.Payment;
import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentStatusHistory;
import tn.esprit.payment.repository.PaymentRepository;
import tn.esprit.payment.repository.PaymentStatusHistoryRepository;
import tn.esprit.payment.web.PaymentNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    @Transactional(readOnly = true)
    public List<PaymentStatusHistory> history(UUID id) {
        get(id); // 404 si le paiement n'existe pas
        return historyRepository.findByPaymentIdOrderByCreatedAtAsc(id);
    }

}
