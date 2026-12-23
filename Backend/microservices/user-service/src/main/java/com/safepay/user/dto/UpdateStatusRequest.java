package com.safepay.user.dto;

import com.safepay.user.entity.AccountStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Nouveau statut du compte")
public record UpdateStatusRequest(
        @Schema(example = "SUSPENDED") @NotNull AccountStatus status) {
}
