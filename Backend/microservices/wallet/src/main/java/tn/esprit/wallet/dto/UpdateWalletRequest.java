package tn.esprit.wallet.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record UpdateWalletRequest(@NotBlank @Size(max = 80) String label) {}
