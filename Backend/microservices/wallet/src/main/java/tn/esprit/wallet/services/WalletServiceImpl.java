package tn.esprit.wallet.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.wallet.dto.TransferResponse;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.entities.WalletTransaction;
import tn.esprit.wallet.enums.TransactionSource;
import tn.esprit.wallet.enums.TransactionType;
import tn.esprit.wallet.enums.WalletStatus;
import tn.esprit.wallet.exceptions.*;
import tn.esprit.wallet.repositories.WalletRepository;
import tn.esprit.wallet.repositories.WalletTransactionRepository;
import tn.esprit.wallet.repositories.OutboxEventRepository;
import tn.esprit.wallet.entities.OutboxEvent;
import tn.esprit.wallet.messaging.RabbitTopology;
import tn.esprit.wallet.messaging.TransferCompletedEvent;

@Service
public class WalletServiceImpl implements WalletService {
    private final WalletRepository wallets;
    private final WalletTransactionRepository transactions;
    private final OutboxEventRepository outbox;
    private final JsonMapper json;
    public WalletServiceImpl(WalletRepository wallets, WalletTransactionRepository transactions,
            OutboxEventRepository outbox, JsonMapper json) {
        this.wallets = wallets; this.transactions = transactions; this.outbox = outbox; this.json = json;
    }
    @Override @Transactional
    public Wallet create(UUID userId, String currency) {
        if (userId == null || currency == null) throw new IllegalArgumentException("User and currency are required");
        String normalized = Currency.getInstance(currency.toUpperCase()).getCurrencyCode();
        return wallets.save(new Wallet(userId, normalized));
    }
    @Override @Transactional(readOnly = true)
    public Wallet get(UUID walletId) { return wallets.findById(walletId).orElseThrow(() -> missing(walletId)); }
    @Override @Transactional(readOnly = true)
    public List<Wallet> getByUser(UUID userId) { return wallets.findByUserId(userId); }
    @Override @Transactional(readOnly = true)
    public BigDecimal getBalance(UUID walletId) { return get(walletId).getBalance(); }
    @Override @Transactional
    public Wallet topUp(UUID walletId, UUID operationId, BigDecimal amount) {
        return credit(walletId, operationId, null, amount, TransactionSource.TOP_UP);
    }
    @Override @Transactional
    public Wallet credit(UUID walletId, UUID operationId, UUID paymentId, BigDecimal amount, TransactionSource source) {
        BigDecimal value = validAmount(amount);
        requireOperation(operationId, source);
        Wallet wallet = lock(walletId);
        active(wallet);
        unique(walletId, operationId);
        return move(wallet, operationId, paymentId, TransactionType.CREDIT, source, value);
    }
    @Override @Transactional
    public Wallet debit(UUID walletId, UUID operationId, UUID paymentId, BigDecimal amount, TransactionSource source) {
        BigDecimal value = validAmount(amount);
        requireOperation(operationId, source);
        Wallet wallet = lock(walletId);
        active(wallet);
        unique(walletId, operationId);
        if (wallet.getBalance().compareTo(value) < 0) throw new InsufficientBalanceException("Insufficient balance");
        return move(wallet, operationId, paymentId, TransactionType.DEBIT, source, value);
    }
    @Override @Transactional
    public TransferResponse transfer(UUID sourceId, UUID targetId, UUID operationId, BigDecimal amount) {
        BigDecimal value = validAmount(amount);
        if (sourceId == null || targetId == null || operationId == null)
            throw new IllegalArgumentException("Wallet IDs and operation ID are required");
        if (sourceId.equals(targetId)) throw new InvalidWalletOperationException("Cannot transfer to the same wallet");
        TransferResponse replay = existingTransfer(sourceId, targetId, operationId, value);
        if (replay != null) return replay;
        // Stable lock order avoids deadlocks for transfers in opposite directions.
        Wallet first = lock(sourceId.compareTo(targetId) < 0 ? sourceId : targetId);
        Wallet second = lock(sourceId.compareTo(targetId) < 0 ? targetId : sourceId);
        Wallet source = first.getId().equals(sourceId) ? first : second;
        Wallet target = first.getId().equals(targetId) ? first : second;
        // Recheck after acquiring both locks in case another request just completed this operation.
        replay = existingTransfer(sourceId, targetId, operationId, value);
        if (replay != null) return replay;
        active(source); active(target);
        unique(sourceId, operationId); unique(targetId, operationId);
        if (!source.getCurrency().equals(target.getCurrency()))
            throw new CurrencyMismatchException("Wallet currencies differ");
        if (source.getBalance().compareTo(value) < 0) throw new InsufficientBalanceException("Insufficient balance");
        move(source, operationId, null, TransactionType.DEBIT, TransactionSource.TRANSFER, value);
        move(target, operationId, null, TransactionType.CREDIT, TransactionSource.TRANSFER, value);
        TransferResponse result = new TransferResponse(operationId, sourceId, targetId, value, source.getCurrency(),
                source.getBalance(), target.getBalance());
        outbox.saveAndFlush(new OutboxEvent(operationId, RabbitTopology.TRANSFER_COMPLETED,
                json.writeValueAsString(TransferCompletedEvent.from(result))));
        return result;
    }
    @Override @Transactional
    public Wallet block(UUID walletId) {
        Wallet wallet = lock(walletId);
        if (wallet.getStatus() == WalletStatus.CLOSED) throw new WalletClosedException("Wallet is closed");
        wallet.setStatus(WalletStatus.BLOCKED);
        return wallets.saveAndFlush(wallet);
    }
    @Override @Transactional
    public Wallet unblock(UUID walletId) {
        Wallet wallet = lock(walletId);
        if (wallet.getStatus() == WalletStatus.CLOSED) throw new WalletClosedException("Wallet is closed");
        wallet.setStatus(WalletStatus.ACTIVE);
        return wallets.saveAndFlush(wallet);
    }
    @Override @Transactional
    public void setUserSuspended(UUID userId, boolean suspended) {
        if (userId == null) throw new IllegalArgumentException("User ID is required");
        for (UUID walletId : wallets.findIdsByUserId(userId)) {
            Wallet wallet = lock(walletId);
            if (wallet.getStatus() != WalletStatus.CLOSED) {
                wallet.setStatus(suspended ? WalletStatus.BLOCKED : WalletStatus.ACTIVE);
                wallets.save(wallet);
            }
        }
    }
    @Override @Transactional(readOnly = true)
    public boolean isEligible(UUID walletId) { return get(walletId).getStatus() == WalletStatus.ACTIVE; }
    private Wallet move(Wallet wallet, UUID operationId, UUID paymentId, TransactionType type,
                        TransactionSource source, BigDecimal amount) {
        BigDecimal next = type == TransactionType.CREDIT ? wallet.getBalance().add(amount) : wallet.getBalance().subtract(amount);
        wallet.setBalance(next);
        wallets.saveAndFlush(wallet);
        transactions.saveAndFlush(new WalletTransaction(wallet, operationId, paymentId, type, source, amount, next));
        return wallet;
    }
    private Wallet lock(UUID id) { return wallets.findByIdForUpdate(id).orElseThrow(() -> missing(id)); }
    private WalletNotFoundException missing(UUID id) { return new WalletNotFoundException("Wallet not found: " + id); }
    private void active(Wallet wallet) {
        if (wallet.getStatus() == WalletStatus.BLOCKED) throw new WalletBlockedException("Wallet is blocked");
        if (wallet.getStatus() == WalletStatus.CLOSED) throw new WalletClosedException("Wallet is closed");
    }
    private void unique(UUID walletId, UUID operationId) {
        if (transactions.existsByWallet_IdAndOperationId(walletId, operationId))
            throw new DuplicateOperationException("Operation already processed for wallet: " + walletId);
    }
    private TransferResponse existingTransfer(UUID sourceId, UUID targetId, UUID operationId, BigDecimal amount) {
        List<WalletTransaction> entries = transactions.findByOperationId(operationId);
        if (entries.isEmpty()) return null;
        if (entries.size() != 2) throw new DuplicateOperationException("Operation ID already used");
        WalletTransaction debit = entries.stream().filter(t -> t.getSource() == TransactionSource.TRANSFER
                && t.getType() == TransactionType.DEBIT && t.getWalletId().equals(sourceId)).findFirst().orElse(null);
        WalletTransaction credit = entries.stream().filter(t -> t.getSource() == TransactionSource.TRANSFER
                && t.getType() == TransactionType.CREDIT && t.getWalletId().equals(targetId)).findFirst().orElse(null);
        if (debit == null || credit == null || debit.getAmount().compareTo(amount) != 0
                || credit.getAmount().compareTo(amount) != 0)
            throw new DuplicateOperationException("Operation ID already used with different transfer content");
        return new TransferResponse(operationId, sourceId, targetId, debit.getAmount(),
                debit.getWallet().getCurrency(), debit.getBalanceAfter(), credit.getBalanceAfter());
    }
    private void requireOperation(UUID operationId, TransactionSource source) {
        if (operationId == null || source == null) throw new IllegalArgumentException("Operation ID and source are required");
    }
    private BigDecimal validAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2 || amount.precision() - amount.scale() > 17)
            throw new InvalidAmountException("Amount must be positive and have at most two decimals");
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}
