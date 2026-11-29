package tn.esprit.card.mapper;

import org.springframework.stereotype.Component;
import tn.esprit.card.dto.CardResponse;
import tn.esprit.card.entity.Card;

@Component
public class CardMapper {

    public CardResponse toResponse(Card card) {

        if (card == null) {
            return null;
        }

        return new CardResponse(
                card.getId(),
                card.getUserId(),
                card.getWalletId(),
                card.getLastFourDigits(),
                card.getExpiryMonth(),
                card.getExpiryYear(),
                card.getSpendingLimit(),
                card.getLimitPeriod(),
                card.getStatus()
        );
    }
}
