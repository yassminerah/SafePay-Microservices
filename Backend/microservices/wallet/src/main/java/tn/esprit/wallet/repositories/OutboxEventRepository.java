package tn.esprit.wallet.repositories;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.wallet.entities.OutboxEvent;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
    List<OutboxEvent> findTop100BySentAtIsNullOrderByCreatedAtAsc();
}
