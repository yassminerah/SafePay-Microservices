package tn.esprit.wallet.entities;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_status_history")
public class WalletStatusHistory {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false) private UUID walletId;
    @Column(nullable = false) private String action;
    @Column(nullable = false, length = 500) private String reason;
    @Column(nullable = false) private String actor;
    @Column(nullable = false) private Instant createdAt;
    protected WalletStatusHistory() {}
    public WalletStatusHistory(UUID walletId, String action, String reason, String actor) {
        this.walletId=walletId; this.action=action; this.reason=reason; this.actor=actor; this.createdAt=Instant.now();
    }
    public UUID getId() { return id; }
    public String getAction() { return action; }
    public String getReason() { return reason; }
    public String getActor() { return actor; }
    public Instant getCreatedAt() { return createdAt; }
}
