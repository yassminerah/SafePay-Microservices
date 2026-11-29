package tn.esprit.wallet.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public record CreateWalletRequest(@NotNull UUID userId,
        @NotBlank @Pattern(regexp = "[A-Za-z]{3}") @Schema(example = "EUR") String currency) {}
