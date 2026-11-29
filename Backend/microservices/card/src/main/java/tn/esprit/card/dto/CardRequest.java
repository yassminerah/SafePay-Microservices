
package tn.esprit.card.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import tn.esprit.card.enums.LimitPeriod;

import java.math.BigDecimal;
import java.util.UUID;

public record CardRequest(

        @NotNull
        UUID userId,

        @NotNull
        UUID walletId,

        @NotNull
        @DecimalMin("0.01")
        @Digits(integer = 17, fraction = 2)
        BigDecimal spendingLimit,

        @NotNull
        LimitPeriod limitPeriod

) {
}
