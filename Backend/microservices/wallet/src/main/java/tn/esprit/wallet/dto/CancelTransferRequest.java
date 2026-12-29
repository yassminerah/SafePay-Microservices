package tn.esprit.wallet.dto;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
public record CancelTransferRequest(@NotNull UUID sourceWalletId, @NotNull UUID targetWalletId) {}
