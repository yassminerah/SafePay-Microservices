package tn.esprit.wallet.dto;

import java.math.BigDecimal;
import java.util.UUID;
import tn.esprit.wallet.entities.Wallet;

public record BalanceResponse(UUID walletId, BigDecimal balance, String currency) {
    public static BalanceResponse from(Wallet wallet) {
        return new BalanceResponse(wallet.getId(), wallet.getBalance(), wallet.getCurrency());
    }
}
