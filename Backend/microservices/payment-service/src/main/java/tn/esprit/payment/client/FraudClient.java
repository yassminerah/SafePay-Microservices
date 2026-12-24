package tn.esprit.payment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import java.math.BigDecimal;
import java.util.UUID;

@FeignClient(name = "fraud-service")
public interface FraudClient {
    @PostMapping("/internal/fraud/checks")
    Result check(@RequestBody Request request);

    record Request(UUID paymentId, UUID userId, BigDecimal amount) {}
    record Result(UUID id, String verdict) {}
}
