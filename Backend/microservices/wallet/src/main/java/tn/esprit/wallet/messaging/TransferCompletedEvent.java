package tn.esprit.wallet.messaging;

import java.math.BigDecimal;
import java.util.UUID;
import tn.esprit.wallet.dto.TransferResponse;

public record TransferCompletedEvent(UUID operationId, UUID sourceWalletId, UUID targetWalletId,
        BigDecimal amount, String currency, BigDecimal sourceBalance, BigDecimal targetBalance, tn.esprit.wallet.dto.ExchangeQuote exchange) {
    public static TransferCompletedEvent from(TransferResponse result) {
        return new TransferCompletedEvent(result.operationId(), result.sourceWalletId(), result.targetWalletId(),
                result.amount(), result.currency(), result.sourceBalance(), result.targetBalance(), result.exchange());
    }
}
