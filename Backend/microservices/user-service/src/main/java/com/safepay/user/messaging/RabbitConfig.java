package com.safepay.user.messaging;

import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declare les exchanges de type topic sur lesquels User publie (le User ne consomme rien).
 *
 * ATTENTION equipe : Wallet ecoute l'exchange "user.events" (queue wallet.user.status) alors que Card ecoute
 * "safepay.events" (queue safepay.card.user-events). En attendant l'harmonisation, le meme evenement
 * (meme eventId) est publie sur les deux exchanges. Config : safepay.events.exchanges=a,b
 */
@Configuration
public class RabbitConfig {

    @Bean
    Declarables userExchanges(@Value("${safepay.events.exchanges:user.events,safepay.events}") String[] names) {
        TopicExchange[] exchanges = new TopicExchange[names.length];
        for (int i = 0; i < names.length; i++) {
            exchanges[i] = new TopicExchange(names[i].trim(), true, false);
        }
        return new Declarables(exchanges);
    }
}
