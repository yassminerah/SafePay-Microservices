package tn.esprit.payment.messaging;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
@Getter
@NoArgsConstructor
public class OutboxEvent {
    @Id
    private UUID id;
    private String routingKey;
    @Column(length = 1000)
    private String payload;
    private LocalDateTime createdAt;
    private LocalDateTime sentAt;

    public OutboxEvent(UUID id, String routingKey, String payload) {
        this.id = id;
        this.routingKey = routingKey;
        this.payload = payload;
        this.createdAt = LocalDateTime.now();
    }

    public void markSent() {
        sentAt = LocalDateTime.now();
    }
}
