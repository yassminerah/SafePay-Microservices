package tn.esprit.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentType;

import java.math.BigDecimal;
import java.util.UUID;

/** Corps des requetes POST (creation) et PUT (mise a jour). */
@Schema(description = "Donnees d'un paiement ou d'un transfert")
public record PaymentRequest(
        @Schema(description = "Id de l'utilisateur (reference vers User Service)") @NotNull UUID userId,
        @Schema(description = "Portefeuille source (optionnel pour un paiement par carte)") UUID sourceWalletId,
        @Schema(description = "Portefeuille destinataire") @NotNull UUID destinationWalletId,
        @Schema(description = "Carte virtuelle utilisee (optionnel)") UUID cardId,
        @Schema(description = "PAYMENT ou TRANSFER") @NotNull PaymentType paymentType,
        @Schema(description = "Montant strictement positif, 2 decimales maximum", example = "50.00")
        @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
        @Schema(description = "Code devise ISO 4217", example = "TND")
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$", message = "doit etre un code ISO 4217 (ex. TND)") String currency,
        @Schema(description = "Statut (PENDING par defaut a la creation)") PaymentStatus status,
        @Schema(description = "Id de l'analyse antifraude (optionnel)") UUID fraudCheckId,
        @Schema(description = "Cle d'idempotence (optionnel)") String idempotencyKey,
        @Schema(description = "Motif d'echec ou de rejet (optionnel)") String failureReason
) {
}