package tn.esprit.card.entity;

import jakarta.persistence.*;
import java.util.UUID;

/** Serialise la creation de ressources avec la fermeture definitive d'un compte. */
@Entity
@Table(name = "wallet_provisioning_fences")
public class WalletProvisioningFence {
    @Id private UUID walletId;
    @Column(nullable = false) private boolean closing;
    protected WalletProvisioningFence() {}
    public WalletProvisioningFence(UUID walletId) { this.walletId = walletId; }
    public boolean isClosing() { return closing; }
    public void setClosing(boolean closing) { this.closing = closing; }
}
