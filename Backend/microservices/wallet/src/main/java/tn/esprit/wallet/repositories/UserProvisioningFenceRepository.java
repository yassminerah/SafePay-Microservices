package tn.esprit.wallet.repositories;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import tn.esprit.wallet.entities.UserProvisioningFence;

public interface UserProvisioningFenceRepository extends JpaRepository<UserProvisioningFence, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from UserProvisioningFence f where f.userId = :id")
    Optional<UserProvisioningFence> lock(@Param("id") UUID id);
}
