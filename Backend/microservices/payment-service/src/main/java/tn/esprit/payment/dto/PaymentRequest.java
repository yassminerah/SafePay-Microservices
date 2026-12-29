package tn.esprit.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentType;

import java.math.BigDecimal;
import java.util.UUID;

/** Corps des requetes POST de creation ; aucune modification generique des paiements. */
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
        @Schema(description = "Motif d'echec ou de rejet (optionnel)") String failureReason,
        @Schema(description = "Pays de l'operation (ISO 3166-1 alpha-2)")
        @NotBlank @Pattern(regexp = "^[A-Z]{2}$") String country,
        @Schema(description = "Identifiant stable de l'appareil du client")
        @NotBlank @Size(min = 8, max = 100) String deviceId,
        @jakarta.validation.Valid tn.esprit.payment.domain.Exchange exchange
) {
    public PaymentRequest(UUID userId, UUID sourceWalletId, UUID destinationWalletId, UUID cardId,
            PaymentType paymentType, BigDecimal amount, String currency, PaymentStatus status,
            UUID fraudCheckId, String idempotencyKey, String failureReason) {
        this(userId, sourceWalletId, destinationWalletId, cardId, paymentType, amount, currency,
                status, fraudCheckId, idempotencyKey, failureReason, null, null, null);
    }
    public PaymentRequest withIdempotencyKey(String key) {
        return new PaymentRequest(userId, sourceWalletId, destinationWalletId, cardId, paymentType,
                amount, currency, status, fraudCheckId, key, failureReason, country, deviceId, exchange);
    }
}
