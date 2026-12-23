package tn.esprit.wallet.messaging;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tn.esprit.wallet.entities.OutboxEvent;
import tn.esprit.wallet.repositories.OutboxEventRepository;

@Component
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private final OutboxEventRepository outbox;
    private final RabbitTemplate rabbit;

    public OutboxPublisher(OutboxEventRepository outbox, RabbitTemplate rabbit) {
        this.outbox = outbox;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelayString = "${wallet.outbox.poll-delay-ms:1000}")
    public void publishPending() {
        for (OutboxEvent event : outbox.findTop100BySentAtIsNullOrderByCreatedAtAsc()) {
            try {
                MessageProperties properties = new MessageProperties();
                properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                Message message = new Message(event.getPayload().getBytes(StandardCharsets.UTF_8), properties);
                rabbit.invoke(operations -> {
                    operations.send(RabbitTopology.WALLET_EVENTS, event.getRoutingKey(), message);
                    operations.waitForConfirmsOrDie(5000);
                    return null;
                });
                event.markSent();
                outbox.save(event);
            } catch (Exception e) {
                log.warn("RabbitMQ publication failed; outbox event {} will be retried", event.getId(), e);
                return;
            }
        }
    }
}
