package tn.esprit.wallet.dto;

import java.math.BigDecimal;
import java.util.UUID;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.enums.WalletStatus;

public record WalletEligibilityResponse(UUID walletId, UUID userId, boolean eligible, WalletStatus status,
        BigDecimal balance, String currency) {
    public static WalletEligibilityResponse from(Wallet wallet) {
        return new WalletEligibilityResponse(wallet.getId(), wallet.getUserId(), wallet.getStatus() == WalletStatus.ACTIVE,
                wallet.getStatus(), wallet.getBalance(), wallet.getCurrency());
    }
}
