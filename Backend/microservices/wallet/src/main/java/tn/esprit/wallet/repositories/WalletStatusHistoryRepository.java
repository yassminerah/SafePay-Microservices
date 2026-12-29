package tn.esprit.wallet.repositories;
import java.util.UUID;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.wallet.entities.WalletStatusHistory;
public interface WalletStatusHistoryRepository extends JpaRepository<WalletStatusHistory, UUID> {
    List<WalletStatusHistory> findByWalletIdOrderByCreatedAtAsc(UUID walletId);
}
