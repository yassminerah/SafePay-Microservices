package tn.esprit.card.client;

import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "user-service")
public interface UserClient {
    @GetMapping("/api/users/me")
    Profile me(@RequestHeader("Authorization") String authorization);

    @GetMapping("/internal/users/{id}/eligibility")
    Eligibility eligibility(@PathVariable("id") UUID id, @RequestHeader("Authorization") String authorization);

    record Profile(UUID id) {}
    record Eligibility(boolean eligible, String reason) {}
}
