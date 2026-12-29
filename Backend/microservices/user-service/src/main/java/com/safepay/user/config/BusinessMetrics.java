package com.safepay.user.config;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import com.safepay.user.repository.UserRepository;
import com.safepay.user.entity.AccountStatus;

/** Comptages agreges : aucune identite ni valeur financiere dans les labels. */
@Component
public class BusinessMetrics {
    private final MeterRegistry registry;
    private final UserRepository repository;
    public BusinessMetrics(MeterRegistry registry, UserRepository repository) { this.registry=registry; this.repository=repository; }
    @PostConstruct void register() {
        for (AccountStatus status : AccountStatus.values())
            Gauge.builder("safepay.users", repository, r -> r.countByAccountStatus(status))
                    .tag("status", status.name()).description("Nombre de users par statut").register(registry);
    }
}
