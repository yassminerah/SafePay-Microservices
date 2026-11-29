package tn.esprit.payment.dto;

import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.util.UUID;

/** Corps des requêtes POST (création) et PUT (mise à jour). */
public record PaymentRequest(
        @NotNull UUID userId,
        UUID sourceWalletId,
        @NotNull UUID destinationWalletId,
        UUID cardId,
        @NotNull PaymentType paymentType,
        @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$", message = "doit être un code ISO 4217 (ex. TND)") String currency,
        PaymentStatus status,
        UUID fraudCheckId,
        String idempotencyKey,
        String failureReason
) {
}
