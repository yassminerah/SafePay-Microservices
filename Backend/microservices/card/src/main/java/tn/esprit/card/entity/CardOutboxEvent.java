package tn.esprit.card.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "card_outbox_events")
public class CardOutboxEvent {
    @Id private UUID id;
    @Column(nullable = false) private String routingKey;
    @Column(nullable = false, length = 1000) private String payload;
    @Column(nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime sentAt;
    protected CardOutboxEvent() {}
    public CardOutboxEvent(UUID id, String routingKey, String payload) {
        this.id = id; this.routingKey = routingKey; this.payload = payload;
    }
    public String getRoutingKey() { return routingKey; }
    public String getPayload() { return payload; }
    public void markSent() { sentAt = LocalDateTime.now(); }
}
