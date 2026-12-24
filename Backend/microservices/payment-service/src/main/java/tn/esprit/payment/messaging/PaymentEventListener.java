package tn.esprit.payment.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tn.esprit.payment.service.PaymentOrchestrator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.UUID;

@Component
public class PaymentEventListener {
    private final PaymentOrchestrator orchestrator;
    private final JsonMapper json;

    public PaymentEventListener(PaymentOrchestrator orchestrator, JsonMapper json) {
        this.orchestrator = orchestrator;
        this.json = json;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void on(Message message) {
        String key = message.getMessageProperties().getReceivedRoutingKey();
        JsonNode body = json.readTree(message.getBody());
        switch (key) {
            case "wallet.transfer.completed" -> orchestrator.transferCompleted(uuid(body, "operationId"));
            case "fraud.review.completed" ->
                    orchestrator.reviewCompleted(uuid(body, "paymentId"), body.path("decision").asString());
            case "user.suspended" -> orchestrator.userSuspended(uuid(body, "userId"));
            case "card.blocked" -> orchestrator.cardBlocked(uuid(body, "cardId"));
            default -> throw new IllegalArgumentException("Evenement inconnu : " + key);
        }
    }

    private UUID uuid(JsonNode body, String field) {
        return UUID.fromString(body.path(field).asString());
    }
}
