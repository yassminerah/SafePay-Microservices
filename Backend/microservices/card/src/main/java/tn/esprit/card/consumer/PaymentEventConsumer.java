package tn.esprit.card.consumer;

import java.util.UUID;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.card.config.RabbitMQConfig;
import tn.esprit.card.entity.CardSpend;
import tn.esprit.card.repository.CardSpendRepository;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;

@Component
public class PaymentEventConsumer {
    private final CardSpendRepository spends;
    private final JsonMapper json;
    private final tn.esprit.card.repository.CardRepository cards;
    public PaymentEventConsumer(CardSpendRepository spends, JsonMapper json, tn.esprit.card.repository.CardRepository cards) {
        this.spends = spends; this.json = json;
        this.cards = cards;
    }
    @Transactional
    @RabbitListener(queues = RabbitMQConfig.PAYMENT_EVENTS_QUEUE)
    public void receive(String body, @Header(AmqpHeaders.RECEIVED_ROUTING_KEY) String routingKey) {
        if (!java.util.Set.of("payment.completed", "payment.failed", "payment.rejected", "payment.cancelled").contains(routingKey)) return;
        JsonNode event;
        try { event = json.readTree(body); }
        catch (Exception ex) { throw new AmqpRejectAndDontRequeueException("Evenement Payment invalide", ex); }
        if (event == null || event.path("paymentId").isMissingNode()) throw new AmqpRejectAndDontRequeueException("paymentId requis");
        if (event.path("cardId").isMissingNode()) return;
        UUID paymentId = UUID.fromString(event.path("paymentId").asString());
        UUID cardId = UUID.fromString(event.path("cardId").asString());
        if (cards.findByIdForUpdate(cardId).isEmpty()) return;
        CardSpend spend = spends.findByPaymentId(paymentId).orElse(null);
        if (spend == null || !spend.getCardId().equals(cardId)) return;
        if ("payment.completed".equals(routingKey)) spend.complete();
        else if (spend.getStatus() != CardSpend.Status.COMPLETED) spend.release();
    }
}
