package tn.esprit.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.card.entity.Card;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CardRepository extends JpaRepository<Card, UUID> {

    List<Card> findByUserId(UUID userId);

    Optional<Card> findByCardToken(String cardToken);

    boolean existsByCardToken(String cardToken);
}
