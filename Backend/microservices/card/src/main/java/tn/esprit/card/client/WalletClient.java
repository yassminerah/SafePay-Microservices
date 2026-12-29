package tn.esprit.card.client;

import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "wallet-service")
public interface WalletClient {
    @GetMapping("/internal/wallets/{id}/eligibility")
    Eligibility eligibility(@PathVariable("id") UUID id, @RequestHeader("Authorization") String authorization);

    record Eligibility(UUID walletId, UUID userId, boolean eligible, String currency) {}
}
