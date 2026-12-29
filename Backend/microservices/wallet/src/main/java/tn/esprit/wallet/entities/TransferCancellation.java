package tn.esprit.wallet.entities;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Barriere durable : un transfert annule ne peut plus etre execute, meme apres timeout. */
@Entity
@Table(name = "transfer_cancellations")
public class TransferCancellation {
    @Id private UUID operationId;
    @Column(nullable = false) private UUID sourceWalletId;
    @Column(nullable = false) private UUID targetWalletId;
    @Column(nullable = false) private Instant cancelledAt;
    protected TransferCancellation() {}
    public TransferCancellation(UUID operationId, UUID source, UUID target) {
        this.operationId = operationId; this.sourceWalletId = source;
        this.targetWalletId = target; this.cancelledAt = Instant.now();
    }
    public boolean matches(UUID source, UUID target) {
        return sourceWalletId.equals(source) && targetWalletId.equals(target);
    }
}
