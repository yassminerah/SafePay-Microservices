package tn.esprit.card.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.card.entity.CardSpend;

public interface CardSpendRepository extends JpaRepository<CardSpend, UUID> {
    boolean existsByCardIdAndStatus(UUID cardId, CardSpend.Status status);
    Optional<CardSpend> findByPaymentId(UUID paymentId);
    List<CardSpend> findByCardId(UUID cardId);
}
