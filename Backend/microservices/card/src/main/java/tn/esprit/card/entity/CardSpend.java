package tn.esprit.card.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "card_spends", uniqueConstraints = @UniqueConstraint(name = "uk_card_spend_payment", columnNames = "payment_id"))
public class CardSpend {
    public enum Status { RESERVED, COMPLETED, RELEASED }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "payment_id", nullable = false)
    private UUID paymentId;
    @Column(name = "card_id", nullable = false)
    private UUID cardId;
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Status status;

    protected CardSpend() {}
    public CardSpend(UUID paymentId, UUID cardId, BigDecimal amount, LocalDateTime createdAt) {
        this.paymentId = paymentId;
        this.cardId = cardId;
        this.amount = amount;
        this.createdAt = createdAt;
        this.status = Status.RESERVED;
    }
    public UUID getPaymentId() { return paymentId; }
    public UUID getCardId() { return cardId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public Status getStatus() { return status; }
    public void reserve(LocalDateTime now) { status = Status.RESERVED; createdAt = now; }
    public void complete() { status = Status.COMPLETED; }
    public void release() { status = Status.RELEASED; }
}
