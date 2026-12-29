package tn.esprit.wallet.dto;

import java.math.BigDecimal;
import java.util.UUID;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.enums.WalletStatus;

public record WalletResponse(UUID id, UUID userId, BigDecimal balance, String currency, WalletStatus status, Long version, String label,
                             String blockReason, String blockSource, String blockedBy, java.time.Instant blockedAt) {
    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getId(), wallet.getUserId(), wallet.getBalance(),
                wallet.getCurrency(), wallet.getStatus(), wallet.getVersion(), wallet.getLabel(),
                wallet.getBlockReason(), wallet.getBlockSource(), wallet.getBlockedBy(), wallet.getBlockedAt());
    }
}
