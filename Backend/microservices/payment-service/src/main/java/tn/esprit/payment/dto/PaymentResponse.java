package tn.esprit.payment.dto;

import tn.esprit.payment.domain.Payment;
import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        UUID userId,
        UUID sourceWalletId,
        UUID destinationWalletId,
        UUID cardId,
        PaymentType paymentType,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        UUID fraudCheckId,
        String idempotencyKey,
        String failureReason,
        LocalDateTime createdAt,
        LocalDateTime completedAt,
        tn.esprit.payment.domain.Exchange exchange
) {
    public static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getId(), p.getUserId(), p.getSourceWalletId(), p.getDestinationWalletId(),
                p.getCardId(), p.getPaymentType(), p.getAmount(), p.getCurrency(), p.getStatus(),
                p.getFraudCheckId(), p.getIdempotencyKey(), p.getFailureReason(),
                p.getCreatedAt(), p.getCompletedAt(), p.getExchange());
    }
}
