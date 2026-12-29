package tn.esprit.wallet.entities;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import tn.esprit.wallet.enums.WalletStatus;

@Entity
@Table(name = "wallets", indexes = @Index(name = "idx_wallet_user", columnList = "user_id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_wallet_user_currency", columnNames = {"user_id", "currency"}))
public class Wallet {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO.setScale(2);
    @Column(nullable = false, length = 3)
    private String currency;
    @Column(length = 80)
    private String label;
    @Column(length = 500) private String blockReason;
    private String blockSource;
    private String blockedBy;
    private java.time.Instant blockedAt;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private WalletStatus status = WalletStatus.ACTIVE;
    @Version
    private Long version;
    @OneToMany(mappedBy = "wallet", fetch = FetchType.LAZY)
    private List<WalletTransaction> transactions = new ArrayList<>();

    protected Wallet() {}
    public Wallet(UUID userId, String currency) { this.userId = userId; this.currency = currency; }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public BigDecimal getBalance() { return balance; }
    public String getCurrency() { return currency; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public String getBlockReason() { return blockReason; }
    public String getBlockSource() { return blockSource; }
    public String getBlockedBy() { return blockedBy; }
    public java.time.Instant getBlockedAt() { return blockedAt; }
    public void markBlocked(String source, String reason, String actor) {
        status = WalletStatus.BLOCKED; blockSource = source; blockReason = reason;
        blockedBy = actor; blockedAt = java.time.Instant.now();
    }
    public void clearBlock() { status = WalletStatus.ACTIVE; blockSource = null; blockReason = null; blockedBy = null; blockedAt = null; }
    public WalletStatus getStatus() { return status; }
    public Long getVersion() { return version; }
    public List<WalletTransaction> getTransactions() { return transactions; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public void setStatus(WalletStatus status) { this.status = status; }
}
