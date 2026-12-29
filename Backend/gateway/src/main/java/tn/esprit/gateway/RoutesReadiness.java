package tn.esprit.gateway;

import java.util.List;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Component;

/** Nginx attend que la Gateway ait charge ses destinations dans son registre local. */
@Component("routesReadiness")
public class RoutesReadiness implements HealthIndicator {
    private static final List<String> REQUIRED =
            List.of("user-service", "wallet-service", "payment-service", "card", "fraud-service");
    private final DiscoveryClient discovery;

    public RoutesReadiness(DiscoveryClient discovery) { this.discovery = discovery; }

    @Override
    public Health health() {
        boolean ready = REQUIRED.stream().allMatch(service -> !discovery.getInstances(service).isEmpty());
        return ready ? Health.up().build() : Health.down().build();
    }
}
