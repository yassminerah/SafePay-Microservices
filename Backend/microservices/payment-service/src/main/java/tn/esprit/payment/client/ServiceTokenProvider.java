package tn.esprit.payment.client;

import java.time.Instant;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/** Jeton client_credentials pour les appels internes protégés du User Service. */
@Component
public class ServiceTokenProvider {
    private final RestClient restClient;
    private final String tokenUrl;
    private final String clientId;
    private final String clientSecret;
    private String accessToken;
    private Instant expiresAt = Instant.EPOCH;

    public ServiceTokenProvider(
            @Value("${SERVICE_TOKEN_URL:http://localhost:8099/realms/SafePay/protocol/openid-connect/token}") String tokenUrl,
            @Value("${SERVICE_CLIENT_ID:payment-service}") String clientId,
            @Value("${SERVICE_CLIENT_SECRET:}") String clientSecret) {
        this.restClient = RestClient.create();
        this.tokenUrl = tokenUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public synchronized String bearer() {
        if (accessToken == null || Instant.now().isAfter(expiresAt)) {
            if (clientSecret.isBlank()) throw new IllegalStateException("SERVICE_CLIENT_SECRET manquant");
            var form = new LinkedMultiValueMap<String, String>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", clientId);
            form.add("client_secret", clientSecret);
            Map<?, ?> response = restClient.post().uri(tokenUrl)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(Map.class);
            if (response == null || !(response.get("access_token") instanceof String token)
                    || !(response.get("expires_in") instanceof Number lifetime)) {
                throw new IllegalStateException("Réponse Keycloak invalide");
            }
            accessToken = token;
            expiresAt = Instant.now().plusSeconds(Math.max(1, lifetime.longValue() - 30));
        }
        return "Bearer " + accessToken;
    }
}
