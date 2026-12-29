package tn.esprit.card.config;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tn.esprit.card.repository.CardOutboxRepository;

@Component
public class CardOutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(CardOutboxPublisher.class);
    private final CardOutboxRepository outbox;
    private final RabbitTemplate rabbit;
    public CardOutboxPublisher(CardOutboxRepository outbox, RabbitTemplate rabbit) {
        this.outbox = outbox; this.rabbit = rabbit;
    }
    @Scheduled(fixedDelay = 2000)
    public void publish() {
        for (var event : outbox.findTop50BySentAtIsNullOrderByCreatedAtAsc()) {
            try {
                Message message = MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                        .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
                rabbit.invoke(ops -> {
                    ops.send(RabbitMQConfig.EXCHANGE_NAME, event.getRoutingKey(), message);
                    ops.waitForConfirmsOrDie(5000);
                    return null;
                });
                event.markSent();
                outbox.save(event);
            } catch (Exception ex) {
                log.warn("Card event pending for retry: {}", ex.getMessage());
                return;
            }
        }
    }
}
