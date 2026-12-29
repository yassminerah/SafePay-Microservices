package tn.esprit.card.service;

import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tn.esprit.card.config.RabbitMQConfig;
import tn.esprit.card.entity.CardOutboxEvent;
import tn.esprit.card.repository.CardOutboxRepository;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CardEvents {
    private final CardOutboxRepository outbox;
    private final JsonMapper json;
    public CardEvents(CardOutboxRepository outbox, JsonMapper json) {
        this.outbox = outbox; this.json = json;
    }
    public void blocked(UUID cardId, UUID userId) {
        UUID eventId = UUID.randomUUID();
        outbox.save(new CardOutboxEvent(eventId, RabbitMQConfig.CARD_BLOCKED,
                json.writeValueAsString(Map.of("eventId", eventId, "cardId", cardId, "userId", userId))));
    }
}
