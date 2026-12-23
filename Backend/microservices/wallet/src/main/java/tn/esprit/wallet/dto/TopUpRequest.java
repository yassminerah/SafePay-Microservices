package tn.esprit.wallet.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record TopUpRequest(@NotNull UUID operationId,
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) @Schema(example = "25.00") BigDecimal amount) {}
