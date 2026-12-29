package tn.esprit.wallet.client;

import java.util.UUID;

public record UserEligibilityResponse(
        UUID userId,
        Boolean eligible,
        String accountStatus,
        String kycStatus,
        String reason
) {
}