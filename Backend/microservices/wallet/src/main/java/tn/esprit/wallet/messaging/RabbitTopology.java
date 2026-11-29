package tn.esprit.wallet.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class RabbitTopology {
    public static final String WALLET_EVENTS = "wallet.events";
    public static final String USER_EVENTS = "user.events";
    public static final String TRANSFER_COMPLETED = "wallet.transfer.completed";
    public static final String USER_STATUS_QUEUE = "wallet.user.status";
    public static final String DEAD_LETTER_EXCHANGE = "wallet.dead";

    @Bean TopicExchange walletEvents() { return new TopicExchange(WALLET_EVENTS, true, false); }
    @Bean TopicExchange userEvents() { return new TopicExchange(USER_EVENTS, true, false); }
    @Bean Queue transferCompletedQueue() { return new Queue(TRANSFER_COMPLETED, true); }
    @Bean Binding transferCompletedBinding(@Qualifier("transferCompletedQueue") Queue transferCompletedQueue,
            @Qualifier("walletEvents") TopicExchange walletEvents) {
        return BindingBuilder.bind(transferCompletedQueue).to(walletEvents).with(TRANSFER_COMPLETED);
    }
    @Bean TopicExchange deadLetterExchange() { return new TopicExchange(DEAD_LETTER_EXCHANGE, true, false); }
    @Bean Queue userStatusQueue() {
        return QueueBuilder.durable(USER_STATUS_QUEUE).deadLetterExchange(DEAD_LETTER_EXCHANGE).build();
    }
    @Bean Queue userStatusDeadQueue() { return new Queue("wallet.user.status.dead", true); }
    @Bean Binding userStatusDeadBinding(@Qualifier("userStatusDeadQueue") Queue queue,
            @Qualifier("deadLetterExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with("user.*");
    }
    @Bean Binding userSuspendedBinding(@Qualifier("userStatusQueue") Queue userStatusQueue,
            @Qualifier("userEvents") TopicExchange userEvents) {
        return BindingBuilder.bind(userStatusQueue).to(userEvents).with("user.suspended");
    }
    @Bean Binding userReactivatedBinding(@Qualifier("userStatusQueue") Queue userStatusQueue,
            @Qualifier("userEvents") TopicExchange userEvents) {
        return BindingBuilder.bind(userStatusQueue).to(userEvents).with("user.reactivated");
    }
}
