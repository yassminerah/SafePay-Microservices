package tn.esprit.wallet.entities;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import tn.esprit.wallet.enums.TransactionSource;
import tn.esprit.wallet.enums.TransactionType;

@Entity
@Table(name = "wallet_transactions", uniqueConstraints = @UniqueConstraint(name = "uk_wallet_operation", columnNames = {"wallet_id", "operation_id"}), indexes = {
        @Index(name = "idx_transaction_operation", columnList = "operation_id"),
        @Index(name = "idx_transaction_payment", columnList = "payment_id")})
public class WalletTransaction {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false)
    private Wallet wallet;
    @Column(name = "operation_id", nullable = false)
    private UUID operationId;
    @Column(name = "payment_id")
    private UUID paymentId;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private TransactionType type;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private TransactionSource source;
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(name = "balance_after", nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected WalletTransaction() {}
    public WalletTransaction(Wallet wallet, UUID operationId, UUID paymentId, TransactionType type,
                             TransactionSource source, BigDecimal amount, BigDecimal balanceAfter) {
        this.wallet = wallet; this.operationId = operationId; this.paymentId = paymentId;
        this.type = type; this.source = source; this.amount = amount; this.balanceAfter = balanceAfter;
    }
    @PrePersist void setCreationTime() { if (createdAt == null) createdAt = LocalDateTime.now(); }
    public UUID getId() { return id; }
    public UUID getWalletId() { return wallet.getId(); }
    public Wallet getWallet() { return wallet; }
    public UUID getOperationId() { return operationId; }
    public UUID getPaymentId() { return paymentId; }
    public TransactionType getType() { return type; }
    public TransactionSource getSource() { return source; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
