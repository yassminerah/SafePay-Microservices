package tn.esprit.gateway;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FallbackController {

    private static final Logger log =
            LoggerFactory.getLogger(FallbackController.class);

    private static final Map<String, String> SERVICES = Map.of(
            "wallets", "wallet-service",
            "cards", "card",
            "users", "user-service",
            "payments", "payment-service",
            "transfers", "payment-service",
            "fraud", "fraud-service"
    );

    @RequestMapping("/fallback/{service}")
    public ResponseEntity<Map<String, Object>> fallback(
            @PathVariable("service") String service) {

        String serviceName = SERVICES.get(service);

        if (serviceName == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of(
                            "status", 404,
                            "message", "Service inconnu"
                    ));
        }

        log.warn("CIRCUIT BREAKER | Fallback active | Service: {}",
                serviceName);

        Map<String, Object> body = new LinkedHashMap<>();

        body.put("application", "SafePay");
        body.put("service", serviceName);
        body.put("status", HttpStatus.SERVICE_UNAVAILABLE.value());
        body.put("message",
                "Le service " + serviceName +
                        " est temporairement indisponible. Veuillez réessayer plus tard.");
        body.put("degraded", true);
        body.put("timestamp", Instant.now().toString());

        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .header("Retry-After", "10")
                .body(body);
    }
}
