package tn.esprit.payment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.UUID;

@FeignClient(name = "wallet-service")
public interface WalletClient {
    @GetMapping("/internal/wallets/{id}/eligibility")
    Eligibility eligibility(@PathVariable("id") UUID id, @RequestHeader("Authorization") String authorization);

    @GetMapping("/internal/wallets/exchange-quote")
    tn.esprit.payment.domain.Exchange quote(@RequestParam("owner") UUID owner,
        @RequestParam("source") UUID source, @RequestParam("target") UUID target,
        @RequestParam("amount") BigDecimal amount, @RequestHeader("Authorization") String authorization);

    @PostMapping("/internal/wallets/transfers")
    void transfer(@RequestBody Transfer request, @RequestHeader("Authorization") String authorization);
    @PostMapping("/internal/wallets/transfers/{id}/cancel")
    Outcome cancel(@PathVariable("id") UUID id, @RequestBody Cancellation request,
                   @RequestHeader("Authorization") String authorization);
    @GetMapping("/internal/wallets/transfers/{id}/outcome")
    Outcome outcome(@PathVariable("id") UUID id, @RequestParam("source") UUID source,
                    @RequestParam("target") UUID target, @RequestHeader("Authorization") String authorization);
    record Cancellation(UUID sourceWalletId, UUID targetWalletId) {}
    record Outcome(String outcome) {}

    record Eligibility(UUID walletId, UUID userId, boolean eligible, String currency) {}
    record Transfer(UUID sourceWalletId, UUID targetWalletId, UUID operationId, BigDecimal amount,
                    UUID userId, String currency, tn.esprit.payment.domain.Exchange exchange) {}
}
