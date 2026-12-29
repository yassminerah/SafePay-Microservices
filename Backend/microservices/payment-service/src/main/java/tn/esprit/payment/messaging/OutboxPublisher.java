package tn.esprit.payment.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;

@Component
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private final OutboxRepository outbox;
    private final RabbitTemplate rabbit;

    public OutboxPublisher(OutboxRepository outbox, RabbitTemplate rabbit) {
        this.outbox = outbox;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelay = 2000)
    public void publish() {
        for (OutboxEvent event : outbox.findTop50BySentAtIsNullOrderByCreatedAtAsc()) {
            try {
                Message message = MessageBuilder
                        .withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                        .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                        .build();
                rabbit.invoke(ops -> {
                    ops.send(RabbitConfig.EVENTS, event.getRoutingKey(), message);
                    ops.waitForConfirmsOrDie(5000);
                    return null;
                });
                event.markSent();
                outbox.save(event);
                log.info("Evenement publie : {} {}", event.getRoutingKey(), event.getPayload());
            } catch (Exception e) {
                log.warn("RabbitMQ indisponible, nouvel essai plus tard : {}", e.getMessage());
                return;
            }
        }
    }
}
