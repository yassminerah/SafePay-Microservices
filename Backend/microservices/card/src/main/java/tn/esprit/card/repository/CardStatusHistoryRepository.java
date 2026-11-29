package tn.esprit.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.card.entity.CardStatusHistory;

import java.util.List;
import java.util.UUID;

public interface CardStatusHistoryRepository
        extends JpaRepository<CardStatusHistory, UUID> {

    List<CardStatusHistory> findByCardIdOrderByCreatedAtDesc(UUID cardId);
}
