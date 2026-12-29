
package tn.esprit.card.entity;

import jakarta.persistence.*;
import tn.esprit.card.enums.CardStatus;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "card_status_history")
public class CardStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID cardId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CardStatus newStatus;

    @Column(nullable = false)
    private String reason;
    private String actor;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public CardStatusHistory() {
    }

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getCardId() {
        return cardId;
    }

    public void setCardId(UUID cardId) {
        this.cardId = cardId;
    }

    public CardStatus getNewStatus() {
        return newStatus;
    }

    public void setNewStatus(CardStatus newStatus) {
        this.newStatus = newStatus;
    }

    public String getReason() {
        return reason;
    }
    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
