package com.safepay.user.dto;

import com.safepay.user.entity.Role;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Inscription d'un utilisateur")
public record CreateUserRequest(
        @Schema(example = "Yassmine") @NotBlank @Size(max = 100) String firstName,
        @Schema(example = "Rahmouni") @NotBlank @Size(max = 100) String lastName,
        @Schema(example = "yassmine@safepay.tn") @NotBlank @Email String email,
        @Schema(example = "+21620123456") @Pattern(regexp = "^\\+?[0-9 ]{8,15}$", message = "numero de telephone invalide") String phoneNumber,
        @Schema(description = "Par defaut CLIENT", example = "CLIENT") Role role,
        @Schema(description = "Identifiant Keycloak (optionnel pour le moment)") String keycloakId) {
}
