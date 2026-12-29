package tn.esprit.payment.config;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import tn.esprit.payment.repository.PaymentRepository;
import tn.esprit.payment.domain.PaymentStatus;

/** Comptages agreges : aucune identite ni valeur financiere dans les labels. */
@Component
public class BusinessMetrics {
    private final MeterRegistry registry;
    private final PaymentRepository repository;
    public BusinessMetrics(MeterRegistry registry, PaymentRepository repository) { this.registry=registry; this.repository=repository; }
    @PostConstruct void register() {
        for (PaymentStatus status : PaymentStatus.values())
            Gauge.builder("safepay.payments", repository, r -> r.countByStatus(status))
                    .tag("status", status.name()).description("Nombre de payments par statut").register(registry);
    }
}
