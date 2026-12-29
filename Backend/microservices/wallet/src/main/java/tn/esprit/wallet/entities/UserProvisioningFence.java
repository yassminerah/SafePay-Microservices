package tn.esprit.wallet.entities;

import jakarta.persistence.*;
import java.util.UUID;

/** Serialise la creation de ressources avec la fermeture definitive d'un compte. */
@Entity
@Table(name = "user_provisioning_fences")
public class UserProvisioningFence {
    @Id private UUID userId;
    @Column(nullable = false) private boolean closing;
    protected UserProvisioningFence() {}
    public UserProvisioningFence(UUID userId) { this.userId = userId; }
    public boolean isClosing() { return closing; }
    public void setClosing(boolean closing) { this.closing = closing; }
}
