package tn.esprit.wallet.entities;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_outbox", uniqueConstraints = @UniqueConstraint(name = "uk_outbox_operation", columnNames = "operation_id"))
public class OutboxEvent {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "operation_id", nullable = false)
    private UUID operationId;
    @Column(nullable = false, length = 100)
    private String routingKey;
    @Lob @Column(nullable = false)
    private String payload;
    @Column(nullable = false)
    private Instant createdAt;
    private Instant sentAt;

    protected OutboxEvent() {}
    public OutboxEvent(UUID operationId, String routingKey, String payload) {
        this.operationId = operationId;
        this.routingKey = routingKey;
        this.payload = payload;
        this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
    public String getRoutingKey() { return routingKey; }
    public String getPayload() { return payload; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
    public void markSent() { this.sentAt = Instant.now(); }
}
