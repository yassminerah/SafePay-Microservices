package tn.esprit.wallet.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.UUID;

@FeignClient(name = "user-service")
public interface UserClient {
    @GetMapping("/api/users/me")
    Profile me(@RequestHeader("Authorization") String authorization);

    record Profile(UUID id) {}

    @GetMapping("/internal/users/{id}/eligibility")
    UserEligibilityResponse checkEligibility(
            @PathVariable("id") UUID id,
            @RequestHeader("Authorization") String authorization
    );
}
