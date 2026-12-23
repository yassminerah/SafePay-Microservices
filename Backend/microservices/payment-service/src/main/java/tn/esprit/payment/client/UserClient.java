package tn.esprit.payment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.UUID;

@FeignClient(name = "user-service")
public interface UserClient {
    @GetMapping("/internal/users/{id}/eligibility")
    Eligibility eligibility(@PathVariable("id") UUID id);

    record Eligibility(UUID userId, boolean eligible, String reason) {}
}
