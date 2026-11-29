package tn.esprit.wallet.repositories;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.wallet.entities.WalletTransaction;
import tn.esprit.wallet.enums.TransactionType;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, UUID> {
    List<WalletTransaction> findByWallet_Id(UUID walletId);
    Page<WalletTransaction> findByWallet_Id(UUID walletId, Pageable pageable);
    List<WalletTransaction> findByType(TransactionType type);
    List<WalletTransaction> findByOperationId(UUID operationId);
    List<WalletTransaction> findByPaymentId(UUID paymentId);
    boolean existsByWallet_IdAndOperationId(UUID walletId, UUID operationId);
    boolean existsByOperationId(UUID operationId);
}
