
package tn.esprit.card.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import tn.esprit.card.config.RabbitMQConfig;
import tn.esprit.card.service.CardService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

@Component
public class UserEventConsumer {

    private static final Logger logger =
            LoggerFactory.getLogger(UserEventConsumer.class);

    private final CardService cardService;
    private final JsonMapper jsonMapper;

    public UserEventConsumer(
            CardService cardService,
            JsonMapper jsonMapper) {

        this.cardService = cardService;
        this.jsonMapper = jsonMapper;
    }

    @RabbitListener(queues = RabbitMQConfig.USER_EVENTS_QUEUE)
    public void receiveUserEvent(
            String message,
            @Header(AmqpHeaders.RECEIVED_ROUTING_KEY)
            String routingKey) {

        logger.info("Evenement RabbitMQ recu : {}", routingKey);

        UserEvent event;

        try {
            event = jsonMapper.readValue(message, UserEvent.class);
        } catch (JacksonException ex) {
            throw new AmqpRejectAndDontRequeueException(
                    "Message JSON invalide", ex
            );
        }

        if (event == null ||
                event.eventId() == null ||
                event.userId() == null) {

            throw new AmqpRejectAndDontRequeueException(
                    "eventId et userId sont obligatoires"
            );
        }

        switch (routingKey) {

            case RabbitMQConfig.USER_SUSPENDED:

                int blockedCount =
                        cardService.blockActiveCardsByUserId(
                                event.userId()
                        );

                logger.info(
                        "Utilisateur suspendu : {}",
                        event.userId()
                );

                logger.info(
                        "Nombre de cartes bloquees : {}",
                        blockedCount
                );
                break;

            case RabbitMQConfig.USER_REACTIVATED:

                logger.info(
                        "Utilisateur reactive : {}",
                        event.userId()
                );

                logger.info(
                        "Aucun deblocage automatique des cartes"
                );
                break;

            default:
                logger.warn(
                        "Evenement inconnu : {}",
                        routingKey
                );
        }
    }

    public record UserEvent(
            UUID eventId,
            UUID userId
    ) {
    }
}
