package tn.esprit.payment.repository;

import tn.esprit.payment.domain.Payment;
import tn.esprit.payment.domain.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    long countByStatus(tn.esprit.payment.domain.PaymentStatus status);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Payment p where p.id = :id")
    java.util.Optional<Payment> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);

    @org.springframework.data.jpa.repository.Query("select count(p) > 0 from Payment p where " +
            "(p.sourceWalletId = :id or p.destinationWalletId = :id) and p.status in :states")
    boolean hasWalletObligations(@org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("states") List<PaymentStatus> states);
    boolean existsByUserIdAndStatusIn(UUID id, List<PaymentStatus> states);

    List<Payment> findByUserId(UUID userId);

    java.util.Optional<Payment> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    List<Payment> findByStatus(PaymentStatus status);

    List<Payment> findByUserIdAndStatus(UUID userId, PaymentStatus status);
}
