package tn.esprit.payment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.UUID;

@FeignClient(name = "card")   // nom Eureka du Card Service
public interface CardClient {
    @GetMapping("/api/cards/{id}")
    Card get(@PathVariable("id") UUID id);

    @PostMapping("/internal/cards/{id}/validate-payment")
    void validate(@PathVariable("id") UUID id, @RequestBody Validation request);

    record Card(UUID id, UUID userId, UUID walletId) {}
    record Validation(UUID paymentId, BigDecimal amount) {}
}
