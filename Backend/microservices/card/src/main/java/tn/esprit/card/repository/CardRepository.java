package tn.esprit.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import tn.esprit.card.entity.Card;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CardRepository extends JpaRepository<Card, UUID> {
    long countByStatus(tn.esprit.card.enums.CardStatus status);


    List<Card> findByUserId(UUID userId);
    List<Card> findByWalletId(UUID walletId);
    @Query("select c.id from Card c where c.userId = :id order by c.id")
    List<UUID> findIdsByUserId(@Param("id") UUID id);

    Optional<Card> findByCardToken(String cardToken);

    boolean existsByCardToken(String cardToken);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Card c where c.id = :id")
    Optional<Card> findByIdForUpdate(@Param("id") UUID id);
}
