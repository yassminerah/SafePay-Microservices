package tn.esprit.wallet.services;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import tn.esprit.wallet.dto.TransferResponse;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.enums.TransactionSource;

public interface WalletService {
    Wallet create(UUID userId, String currency);
    Wallet get(UUID walletId);
    List<Wallet> getByUser(UUID userId);
    BigDecimal getBalance(UUID walletId);
    Wallet topUp(UUID walletId, UUID operationId, BigDecimal amount);
    Wallet credit(UUID walletId, UUID operationId, UUID paymentId, BigDecimal amount, TransactionSource source);
    Wallet debit(UUID walletId, UUID operationId, UUID paymentId, BigDecimal amount, TransactionSource source);
    TransferResponse transfer(UUID sourceId, UUID targetId, UUID operationId, BigDecimal amount);
    Wallet block(UUID walletId);
    Wallet unblock(UUID walletId);
    void setUserSuspended(UUID userId, boolean suspended);
    boolean isEligible(UUID walletId);
}
