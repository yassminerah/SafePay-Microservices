package tn.esprit.payment.domain;

public enum PaymentStatus {
    PENDING,
    PENDING_REVIEW,
    COMPLETED,
    REJECTED,
    FAILED,
    CANCELLED
}
