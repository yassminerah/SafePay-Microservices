package tn.esprit.wallet.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record TransferRequest(@NotNull UUID sourceWalletId, @NotNull UUID targetWalletId,
        @NotNull UUID operationId,
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) @Schema(example = "10.00") BigDecimal amount,
        UUID userId, String currency, ExchangeQuote exchange) {}
