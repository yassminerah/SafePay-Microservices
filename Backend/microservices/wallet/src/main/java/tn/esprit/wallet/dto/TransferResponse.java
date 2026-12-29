package tn.esprit.wallet.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferResponse(UUID operationId, UUID sourceWalletId, UUID targetWalletId,
        BigDecimal amount, String currency, BigDecimal sourceBalance, BigDecimal targetBalance, tn.esprit.wallet.dto.ExchangeQuote exchange) {}
