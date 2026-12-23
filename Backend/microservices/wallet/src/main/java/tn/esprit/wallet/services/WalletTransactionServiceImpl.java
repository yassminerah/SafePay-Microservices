package tn.esprit.wallet.services;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.wallet.entities.WalletTransaction;
import tn.esprit.wallet.exceptions.WalletNotFoundException;
import tn.esprit.wallet.repositories.WalletRepository;
import tn.esprit.wallet.repositories.WalletTransactionRepository;

@Service
public class WalletTransactionServiceImpl implements WalletTransactionService {
    private final WalletRepository wallets;
    private final WalletTransactionRepository transactions;
    public WalletTransactionServiceImpl(WalletRepository wallets, WalletTransactionRepository transactions) {
        this.wallets = wallets; this.transactions = transactions;
    }
    @Override @Transactional(readOnly = true)
    public Page<WalletTransaction> history(UUID walletId, Pageable pageable) {
        if (!wallets.existsById(walletId)) throw new WalletNotFoundException("Wallet not found: " + walletId);
        return transactions.findByWallet_Id(walletId, pageable);
    }
}
