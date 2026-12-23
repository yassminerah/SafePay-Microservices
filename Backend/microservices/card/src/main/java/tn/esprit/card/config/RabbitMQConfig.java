
package tn.esprit.card.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    // Exchange commun aux evenements SafePay
    public static final String EXCHANGE_NAME =
            "safepay.events";

    // File de reception du microservice Card
    public static final String USER_EVENTS_QUEUE =
            "safepay.card.user-events";

    // Routing keys
    public static final String USER_SUSPENDED =
            "user.suspended";

    public static final String USER_REACTIVATED =
            "user.reactivated";

    public static final String CARD_BLOCKED =
            "card.blocked";

    // 1. Creer l'exchange
    @Bean
    public TopicExchange safepayEventsExchange() {
        return new TopicExchange(
                EXCHANGE_NAME,
                true,
                false
        );
    }

    // 2. Creer la queue du Card Service
    @Bean
    public Queue cardUserEventsQueue() {
        return QueueBuilder
                .durable(USER_EVENTS_QUEUE)
                .build();
    }

    // 3. Recevoir user.suspended
    @Bean
    public Binding userSuspendedBinding(
            Queue cardUserEventsQueue,
            TopicExchange safepayEventsExchange) {

        return BindingBuilder
                .bind(cardUserEventsQueue)
                .to(safepayEventsExchange)
                .with(USER_SUSPENDED);
    }

    // 4. Recevoir user.reactivated
    @Bean
    public Binding userReactivatedBinding(
            Queue cardUserEventsQueue,
            TopicExchange safepayEventsExchange) {

        return BindingBuilder
                .bind(cardUserEventsQueue)
                .to(safepayEventsExchange)
                .with(USER_REACTIVATED);
    }
}
