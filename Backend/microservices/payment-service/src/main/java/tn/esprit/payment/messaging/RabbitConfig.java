package tn.esprit.payment.messaging;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class RabbitConfig {
    public static final String EVENTS = "safepay.events";
    public static final String WALLET_EVENTS = "wallet.events";   // utilise par Wallet
    public static final String USER_EVENTS = "user.events";       // ecoute par Wallet
    public static final String QUEUE = "safepay.payment.events";
    public static final String DEAD_QUEUE = "safepay.payment.events.dead";

    @Bean
    Declarables paymentTopology() {
        TopicExchange events = new TopicExchange(EVENTS);
        TopicExchange wallet = new TopicExchange(WALLET_EVENTS);
        TopicExchange user = new TopicExchange(USER_EVENTS);
        Queue queue = QueueBuilder.durable(QUEUE)
                .deadLetterExchange("").deadLetterRoutingKey(DEAD_QUEUE).build();
        return new Declarables(events, wallet, user, queue, new Queue(DEAD_QUEUE),
                BindingBuilder.bind(queue).to(wallet).with("wallet.transfer.completed"),
                BindingBuilder.bind(queue).to(events).with("user.suspended"),
                BindingBuilder.bind(queue).to(user).with("user.suspended"),
                BindingBuilder.bind(queue).to(events).with("card.blocked"),
                BindingBuilder.bind(queue).to(events).with("fraud.review.completed"));
    }
}
