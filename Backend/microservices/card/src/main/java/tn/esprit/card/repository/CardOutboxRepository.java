package tn.esprit.card.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.card.entity.CardOutboxEvent;

public interface CardOutboxRepository extends JpaRepository<CardOutboxEvent, UUID> {
    List<CardOutboxEvent> findTop50BySentAtIsNullOrderByCreatedAtAsc();
}
