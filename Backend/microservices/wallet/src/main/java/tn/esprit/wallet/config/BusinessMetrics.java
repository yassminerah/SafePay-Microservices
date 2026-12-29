package tn.esprit.wallet.config;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import tn.esprit.wallet.repositories.WalletRepository;
import tn.esprit.wallet.enums.WalletStatus;

/** Comptages agreges : aucune identite ni valeur financiere dans les labels. */
@Component
public class BusinessMetrics {
    private final MeterRegistry registry;
    private final WalletRepository repository;
    public BusinessMetrics(MeterRegistry registry, WalletRepository repository) { this.registry=registry; this.repository=repository; }
    @PostConstruct void register() {
        for (WalletStatus status : WalletStatus.values())
            Gauge.builder("safepay.wallets", repository, r -> r.countByStatus(status))
                    .tag("status", status.name()).description("Nombre de wallets par statut").register(registry);
    }
}
