package tn.esprit.card.config;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import tn.esprit.card.repository.CardRepository;
import tn.esprit.card.enums.CardStatus;

/** Comptages agreges : aucune identite ni valeur financiere dans les labels. */
@Component
public class BusinessMetrics {
    private final MeterRegistry registry;
    private final CardRepository repository;
    public BusinessMetrics(MeterRegistry registry, CardRepository repository) { this.registry=registry; this.repository=repository; }
    @PostConstruct void register() {
        for (CardStatus status : CardStatus.values())
            Gauge.builder("safepay.cards", repository, r -> r.countByStatus(status))
                    .tag("status", status.name()).description("Nombre de cards par statut").register(registry);
    }
}
