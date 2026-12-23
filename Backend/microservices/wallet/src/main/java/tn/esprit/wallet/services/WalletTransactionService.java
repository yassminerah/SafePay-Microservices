package tn.esprit.wallet.services;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import tn.esprit.wallet.entities.WalletTransaction;

public interface WalletTransactionService {
    Page<WalletTransaction> history(UUID walletId, Pageable pageable);
}
