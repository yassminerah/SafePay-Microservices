package com.safepay.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Modification partielle du profil : seuls les champs renseignes sont modifies")
public record UpdateProfileRequest(
        @Size(min = 1, max = 100) String firstName,
        @Size(min = 1, max = 100) String lastName,
        @Email String email,
        @Pattern(regexp = "^\\+?[0-9 ]{8,15}$", message = "numero de telephone invalide") String phoneNumber) {
}
