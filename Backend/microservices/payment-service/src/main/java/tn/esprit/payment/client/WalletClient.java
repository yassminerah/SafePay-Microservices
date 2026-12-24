package tn.esprit.payment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.UUID;

@FeignClient(name = "wallet-service")
public interface WalletClient {
    @GetMapping("/internal/wallets/{id}/eligibility")
    Eligibility eligibility(@PathVariable("id") UUID id);

    @PostMapping("/internal/wallets/transfers")
    void transfer(@RequestBody Transfer request);

    record Eligibility(UUID walletId, boolean eligible, String currency) {}
    record Transfer(UUID sourceWalletId, UUID targetWalletId, UUID operationId, BigDecimal amount) {}
}
