package tn.esprit.wallet.client;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ClosureChecks {
    private final RestClient payments;
    private final RestClient cards;
    private final ServiceTokenProvider tokens;
    public record Obligations(Boolean pending) {}
    public ClosureChecks(@Value("${PAYMENT_SERVICE_URL:http://localhost:8087}") String paymentUrl,
                         @Value("${CARD_SERVICE_URL:http://localhost:8084}") String cardUrl,
                         ServiceTokenProvider tokens) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000); factory.setReadTimeout(5000);
        payments = RestClient.builder().baseUrl(paymentUrl).requestFactory(factory).build();
        cards = RestClient.builder().baseUrl(cardUrl).requestFactory(factory).build();
        this.tokens = tokens;
    }
    public boolean hasObligations(UUID walletId) {
        try {
            String bearer = tokens.bearer();
            Obligations p = payments.get().uri("/internal/payments/wallets/{id}/obligations", walletId)
                    .header("Authorization", bearer).retrieve().body(Obligations.class);
            Obligations c = cards.get().uri("/internal/cards/wallets/{id}/obligations", walletId)
                    .header("Authorization", bearer).retrieve().body(Obligations.class);
            if (p == null || c == null || p.pending() == null || c.pending() == null)
                throw new IllegalStateException("Reponse absente");
            if (p.pending() || c.pending()) return true;
            cards.post().uri("/internal/cards/wallets/{id}/prepare-close", walletId)
                    .header("Authorization", bearer).retrieve().toBodilessEntity();
            return false;
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 409) return true;
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Verification des engagements indisponible", ex);
        } catch (RestClientException | IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Verification des engagements indisponible", ex);
        }
    }
}
