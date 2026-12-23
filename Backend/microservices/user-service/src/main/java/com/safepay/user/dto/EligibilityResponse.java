package com.safepay.user.dto;

import java.util.UUID;

import com.safepay.user.entity.AccountStatus;
import com.safepay.user.entity.KycStatus;

/** Reponse de GET /internal/users/{id}/eligibility, consommee par Wallet, Payment, Card et Fraud. */
public record EligibilityResponse(
        UUID userId,
        boolean eligible,
        AccountStatus accountStatus,
        KycStatus kycStatus,
        String reason) {
}
