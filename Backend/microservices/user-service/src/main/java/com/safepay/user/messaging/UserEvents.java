package com.safepay.user.messaging;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Enregistre les evenements metier du User Service dans l'outbox (rapport 5.2) :
 *  - user.suspended   : compte passe a SUSPENDED (consommateurs : Card, Wallet, Payment)
 *  - user.reactivated : compte repasse de SUSPENDED a ACTIVE (consommateurs : Card, Wallet)
 * Doit etre appele DANS la transaction du changement de statut (propagation MANDATORY).
 */
@Component
public class UserEvents {

    public static final String USER_SUSPENDED = "user.suspended";
    public static final String USER_REACTIVATED = "user.reactivated";

    private final OutboxRepository outbox;
    private final ObjectMapper mapper;

    public UserEvents(OutboxRepository outbox, ObjectMapper mapper) {
        this.outbox = outbox;
        this.mapper = mapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void userSuspended(UUID userId) {
        record(USER_SUSPENDED, userId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void userReactivated(UUID userId) {
        record(USER_REACTIVATED, userId);
    }

    private void record(String routingKey, UUID userId) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventId", eventId.toString());
        body.put("userId", userId.toString());
        body.put("type", routingKey);
        body.put("occurredAt", Instant.now().toString());
        try {
            outbox.save(new OutboxEvent(eventId, routingKey, mapper.writeValueAsString(body)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Serialisation de l'evenement impossible", e);
        }
    }
}
