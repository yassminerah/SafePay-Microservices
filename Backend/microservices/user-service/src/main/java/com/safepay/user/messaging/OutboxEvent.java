package com.safepay.user.messaging;

import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Evenement a publier (pattern Transactional Outbox, rapport 5.2 / fiabilite).
 * Enregistre dans la MEME transaction que le changement metier ; un publieur l'envoie ensuite a RabbitMQ.
 * eventId permet aux consommateurs d'etre idempotents.
 */
@Entity
@Table(name = "user_outbox")
public class OutboxEvent {

    @Id
    private UUID eventId = UUID.randomUUID();

    @Column(nullable = false)
    private String routingKey;

    @Column(nullable = false, length = 2000)
    private String payload;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /** null tant que l'evenement n'a pas ete confirme par le broker. */
    private LocalDateTime sentAt;

    protected OutboxEvent() {
    }

    public OutboxEvent(UUID eventId, String routingKey, String payload) {
        this.eventId = eventId;
        this.routingKey = routingKey;
        this.payload = payload;
    }

    public UUID getEventId() { return eventId; }
    public String getRoutingKey() { return routingKey; }
    public String getPayload() { return payload; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getSentAt() { return sentAt; }
    public void markSent() { this.sentAt = LocalDateTime.now(); }
}
