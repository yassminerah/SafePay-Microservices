package tn.esprit.wallet.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import tn.esprit.wallet.entities.WalletTransaction;
import tn.esprit.wallet.enums.TransactionSource;
import tn.esprit.wallet.enums.TransactionType;

public record WalletTransactionResponse(UUID id, UUID walletId, UUID operationId, UUID paymentId,
        TransactionType type, TransactionSource source, BigDecimal amount, BigDecimal balanceAfter,
        LocalDateTime createdAt) {
    public static WalletTransactionResponse from(WalletTransaction transaction) {
        return new WalletTransactionResponse(transaction.getId(), transaction.getWalletId(),
                transaction.getOperationId(), transaction.getPaymentId(), transaction.getType(),
                transaction.getSource(), transaction.getAmount(), transaction.getBalanceAfter(), transaction.getCreatedAt());
    }
}
