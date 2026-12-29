package tn.esprit.wallet.dto;
import java.time.Instant;
import java.util.UUID;
import tn.esprit.wallet.entities.WalletStatusHistory;
public record WalletStatusHistoryResponse(UUID id, String action, String reason, String actor, Instant createdAt) {
    public static WalletStatusHistoryResponse from(WalletStatusHistory entry) {
        return new WalletStatusHistoryResponse(entry.getId(), entry.getAction(), entry.getReason(), entry.getActor(), entry.getCreatedAt());
    }
}
