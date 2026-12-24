
package tn.esprit.card.dto;

import tn.esprit.card.enums.CardStatus;
import tn.esprit.card.enums.LimitPeriod;

import java.math.BigDecimal;
import java.util.UUID;

public record CardResponse(

        UUID id,
        UUID userId,
        UUID walletId,
        String lastFourDigits,
        int expiryMonth,
        int expiryYear,
        BigDecimal spendingLimit,
        LimitPeriod limitPeriod,
        CardStatus status

) {
}
