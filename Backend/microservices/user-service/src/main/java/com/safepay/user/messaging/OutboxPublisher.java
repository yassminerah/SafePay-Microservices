package com.safepay.user.messaging;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publie les evenements de l'outbox vers RabbitMQ (producteur : RabbitTemplate, cf. Atelier RabbitMQ).
 * Message persistant + confirmation du broker (publisher confirms) avant de marquer l'evenement envoye.
 * Si RabbitMQ est indisponible, l'evenement reste dans l'outbox et sera reessaye : l'API User n'est pas impactee.
 * Livraison "au moins une fois" : les consommateurs dedupliquent grace a eventId.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository outbox;
    private final RabbitTemplate rabbit;
    private final TransactionTemplate tx;
    private final List<String> exchanges;

    public OutboxPublisher(OutboxRepository outbox, RabbitTemplate rabbit, TransactionTemplate tx,
                           @Value("${safepay.events.exchanges:user.events,safepay.events}") List<String> exchanges) {
        this.outbox = outbox;
        this.rabbit = rabbit;
        this.tx = tx;
        this.exchanges = exchanges.stream().map(String::trim).toList();
    }

    @Scheduled(fixedDelayString = "${safepay.outbox.poll-ms:2000}")
    public void publishPending() {
        List<OutboxEvent> pending = outbox.findTop100BySentAtIsNullOrderByCreatedAtAsc();
        for (OutboxEvent event : pending) {
            try {
                send(event);
                tx.executeWithoutResult(s -> outbox.findById(event.getEventId()).ifPresent(OutboxEvent::markSent));
                log.info("Evenement {} ({}) publie vers {}", event.getEventId(), event.getRoutingKey(), exchanges);
            } catch (Exception e) {
                log.warn("Publication de {} impossible ({}), nouvel essai plus tard", event.getEventId(), e.getMessage());
                return; // on conserve l'ordre : on reessaiera au prochain passage
            }
        }
    }

    private void send(OutboxEvent event) {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setContentEncoding(StandardCharsets.UTF_8.name());
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        props.setMessageId(event.getEventId().toString());
        Message message = MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                .andProperties(props).build();
        rabbit.invoke(ops -> {
            for (String exchange : exchanges) {
                ops.send(exchange, event.getRoutingKey(), message);
            }
            ops.waitForConfirmsOrDie(5000);
            return null;
        });
    }
}
