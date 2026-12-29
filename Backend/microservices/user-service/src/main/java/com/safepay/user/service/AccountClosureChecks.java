package com.safepay.user.service;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/** Delegation du JWT ADMIN : seules les routes de fermeture, jamais les routes monetaires SERVICE. */
@Component
public class AccountClosureChecks {
    private final RestClient wallets;
    private final RestClient cards;
    private final RestClient payments;
    private record Obligations(Boolean pending) {}
    public AccountClosureChecks(@Value("${WALLET_SERVICE_URL:http://localhost:8088}") String walletUrl,
                                @Value("${CARD_SERVICE_URL:http://localhost:8084}") String cardUrl,
                                @Value("${PAYMENT_SERVICE_URL:http://localhost:8087}") String paymentUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000); factory.setReadTimeout(5000);
        wallets = RestClient.builder().baseUrl(walletUrl).requestFactory(factory).build();
        cards = RestClient.builder().baseUrl(cardUrl).requestFactory(factory).build();
        payments = RestClient.builder().baseUrl(paymentUrl).requestFactory(factory).build();
    }
    public void prepare(UUID id, String bearer) {
        try {
            wallets.post().uri("/internal/wallets/users/{id}/prepare-close", id)
                    .header("Authorization", bearer).retrieve().toBodilessEntity();
            cards.post().uri("/internal/cards/users/{id}/prepare-close", id)
                    .header("Authorization", bearer).retrieve().toBodilessEntity();
            payments.post().uri("/internal/payments/users/{id}/prepare-close", id)
                    .header("Authorization", bearer).retrieve().toBodilessEntity();
        } catch (RestClientException ex) { throw remote(ex); }
    }
    public void release(UUID id, String bearer) {
        try {
            wallets.post().uri("/internal/wallets/users/{id}/release-close", id)
                    .header("Authorization", bearer).retrieve().toBodilessEntity();
            cards.post().uri("/internal/cards/users/{id}/release-close", id)
                    .header("Authorization", bearer).retrieve().toBodilessEntity();
            payments.post().uri("/internal/payments/users/{id}/release-close", id)
                    .header("Authorization", bearer).retrieve().toBodilessEntity();
        } catch (RestClientException ex) { throw remote(ex); }
    }
    private ResponseStatusException remote(RestClientException ex) {
        if (ex instanceof RestClientResponseException response && response.getStatusCode().value() == 409)
            return new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cloturez les portefeuilles et resiliez les cartes avant de fermer le compte", ex);
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Verification financiere indisponible ; aucun changement du compte", ex);
    }
}
