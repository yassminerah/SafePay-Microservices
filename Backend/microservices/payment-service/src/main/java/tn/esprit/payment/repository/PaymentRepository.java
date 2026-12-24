package tn.esprit.payment.repository;

import tn.esprit.payment.domain.Payment;
import tn.esprit.payment.domain.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findByUserId(UUID userId);

    java.util.Optional<Payment> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    List<Payment> findByStatus(PaymentStatus status);

    List<Payment> findByUserIdAndStatus(UUID userId, PaymentStatus status);
}
