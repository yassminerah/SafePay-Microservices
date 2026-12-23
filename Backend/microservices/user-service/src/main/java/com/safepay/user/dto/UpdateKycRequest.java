package com.safepay.user.dto;

import com.safepay.user.entity.KycStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Nouveau statut KYC")
public record UpdateKycRequest(
        @Schema(example = "VERIFIED") @NotNull KycStatus kycStatus) {
}
