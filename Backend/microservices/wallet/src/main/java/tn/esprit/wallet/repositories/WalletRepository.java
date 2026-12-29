package tn.esprit.wallet.repositories;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.enums.WalletStatus;

public interface WalletRepository extends JpaRepository<Wallet, UUID> {
    long countByStatus(tn.esprit.wallet.enums.WalletStatus status);

    List<Wallet> findByUserId(UUID userId);
    boolean existsByUserIdAndCurrency(UUID userId, String currency);
    @Query("select w.id from Wallet w where w.userId = :userId order by w.id")
    List<UUID> findIdsByUserId(@Param("userId") UUID userId);
    List<Wallet> findByStatus(WalletStatus status);
    List<Wallet> findByCurrency(String currency);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.id = :id")
    Optional<Wallet> findByIdForUpdate(@Param("id") UUID id);
}
