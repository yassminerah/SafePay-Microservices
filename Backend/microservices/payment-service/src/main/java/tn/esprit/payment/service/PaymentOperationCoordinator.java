package tn.esprit.payment.service;

import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.payment.domain.Payment;
import tn.esprit.payment.repository.PaymentRepository;
import tn.esprit.payment.web.PaymentNotFoundException;

/** Verrou SQL, valable aussi entre plusieurs instances Payment, pour execution/annulation. */
@Service
public class PaymentOperationCoordinator {
    private final PaymentRepository payments;
    public PaymentOperationCoordinator(PaymentRepository payments) { this.payments = payments; }
    @Transactional
    public Payment locked(UUID id, Function<Payment, Payment> work) {
        Payment payment = payments.findByIdForUpdate(id).orElseThrow(() -> new PaymentNotFoundException(id));
        return work.apply(payment);
    }
}
