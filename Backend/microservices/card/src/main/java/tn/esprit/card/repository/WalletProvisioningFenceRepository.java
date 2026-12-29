package tn.esprit.card.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import tn.esprit.card.entity.WalletProvisioningFence;

public interface WalletProvisioningFenceRepository extends JpaRepository<WalletProvisioningFence, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from WalletProvisioningFence f where f.walletId = :id")
    Optional<WalletProvisioningFence> lock(@Param("id") UUID id);
}
