package tn.esprit.wallet.services;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import tn.esprit.wallet.dto.TransferResponse;
import tn.esprit.wallet.dto.TransferRequest;
import tn.esprit.wallet.dto.ExchangeQuote;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.enums.TransactionSource;

public interface WalletService {
    Wallet updateLabel(UUID id, String label);
    void close(UUID id);
    void close(UUID id, String reason, String actor);
    Wallet block(UUID id, String source, String reason, String actor);
    Wallet unblock(UUID id, String resolution, String actor);
    List<tn.esprit.wallet.entities.WalletStatusHistory> statusHistory(UUID id);
    List<Wallet> allWallets();
    void prepareUserClosure(UUID userId);
    void releaseUserClosure(UUID userId);
    tn.esprit.wallet.dto.CancelTransferResponse cancelTransfer(UUID operationId, UUID sourceId, UUID targetId);
    tn.esprit.wallet.dto.CancelTransferResponse transferOutcome(UUID operationId, UUID sourceId, UUID targetId);
    Wallet create(UUID userId, String currency);
    Wallet get(UUID walletId);
    List<Wallet> getByUser(UUID userId);
    BigDecimal getBalance(UUID walletId);
    Wallet topUp(UUID walletId, UUID operationId, BigDecimal amount);
    Wallet credit(UUID walletId, UUID operationId, UUID paymentId, BigDecimal amount, TransactionSource source);
    Wallet debit(UUID walletId, UUID operationId, UUID paymentId, BigDecimal amount, TransactionSource source);
    TransferResponse transfer(UUID sourceId, UUID targetId, UUID operationId, BigDecimal amount);
    TransferResponse transfer(TransferRequest request);
    ExchangeQuote quote(UUID owner, UUID sourceId, UUID targetId, BigDecimal amount);
    Wallet block(UUID walletId);
    Wallet unblock(UUID walletId);
    void setUserSuspended(UUID userId, boolean suspended);
    boolean isEligible(UUID walletId);
}
