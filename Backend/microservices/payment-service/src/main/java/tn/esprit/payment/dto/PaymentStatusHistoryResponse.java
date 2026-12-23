package tn.esprit.payment.dto;

import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentStatusHistory;

import java.time.LocalDateTime;
import java.util.UUID;

public record PaymentStatusHistoryResponse(
        UUID id,
        PaymentStatus newStatus,
        String reason,
        LocalDateTime createdAt
) {
    public static PaymentStatusHistoryResponse from(PaymentStatusHistory h) {
        return new PaymentStatusHistoryResponse(h.getId(), h.getNewStatus(), h.getReason(), h.getCreatedAt());
    }
}
