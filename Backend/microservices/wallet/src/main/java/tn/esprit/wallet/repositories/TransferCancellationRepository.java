package tn.esprit.wallet.repositories;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.wallet.entities.TransferCancellation;
public interface TransferCancellationRepository extends JpaRepository<TransferCancellation, UUID> {}
