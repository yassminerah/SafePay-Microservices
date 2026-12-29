package tn.esprit.payment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import java.math.BigDecimal;
import java.util.UUID;

@FeignClient(name = "fraud-service")
public interface FraudClient {
    @PostMapping("/internal/fraud/checks")
    Result check(@RequestBody Request request, @RequestHeader("Authorization") String authorization);

    record Request(UUID paymentId, UUID userId, BigDecimal amount, String currency,
                   UUID destinationWalletId, String country, String deviceId) {}
    record Result(UUID id, String verdict) {}
}
