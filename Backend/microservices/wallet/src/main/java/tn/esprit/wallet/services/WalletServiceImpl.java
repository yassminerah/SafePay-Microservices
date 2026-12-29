
package tn.esprit.wallet.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import feign.FeignException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClientException;

import tn.esprit.wallet.client.UserClient;
import tn.esprit.wallet.client.UserEligibilityResponse;
import tn.esprit.wallet.client.ServiceTokenProvider;
import tn.esprit.wallet.dto.TransferResponse;
import tn.esprit.wallet.dto.TransferRequest;
import tn.esprit.wallet.dto.ExchangeQuote;
import tn.esprit.wallet.entities.Wallet;
import tn.esprit.wallet.entities.WalletTransaction;
import tn.esprit.wallet.entities.OutboxEvent;
import tn.esprit.wallet.enums.TransactionSource;
import tn.esprit.wallet.enums.TransactionType;
import tn.esprit.wallet.enums.WalletStatus;
import tn.esprit.wallet.exceptions.*;
import tn.esprit.wallet.repositories.WalletRepository;
import tn.esprit.wallet.repositories.WalletTransactionRepository;
import tn.esprit.wallet.repositories.OutboxEventRepository;
import tn.esprit.wallet.messaging.RabbitTopology;
import tn.esprit.wallet.messaging.TransferCompletedEvent;

@Service
public class WalletServiceImpl implements WalletService {

    private final WalletRepository wallets;
    private final WalletTransactionRepository transactions;
    private final OutboxEventRepository outbox;
    private final ExchangeRates rates;
    private final JsonMapper json;
    private final UserClient userClient;
    private final ServiceTokenProvider serviceTokens;
    private final tn.esprit.wallet.repositories.UserProvisioningFenceRepository provisioning;
    private final tn.esprit.wallet.repositories.TransferCancellationRepository cancellations;
    private final tn.esprit.wallet.client.ClosureChecks closureChecks;
    private final tn.esprit.wallet.repositories.WalletStatusHistoryRepository statusHistory;

    public WalletServiceImpl(
            WalletRepository wallets,
            WalletTransactionRepository transactions,
            OutboxEventRepository outbox,
            ExchangeRates rates,
            JsonMapper json,
            UserClient userClient,
            ServiceTokenProvider serviceTokens,
            tn.esprit.wallet.repositories.UserProvisioningFenceRepository provisioning,
            tn.esprit.wallet.repositories.TransferCancellationRepository cancellations,
            tn.esprit.wallet.client.ClosureChecks closureChecks,
            tn.esprit.wallet.repositories.WalletStatusHistoryRepository statusHistory) {

        this.wallets = wallets;
        this.transactions = transactions;
        this.outbox = outbox;
        this.rates = rates;
        this.json = json;
        this.userClient = userClient;
        this.serviceTokens = serviceTokens;
        this.provisioning = provisioning;
        this.cancellations = cancellations;
        this.closureChecks = closureChecks;
        this.statusHistory = statusHistory;
    }

    // ==================== CREATE ====================

    @Override
    @Transactional
    public Wallet create(UUID userId, String currency) {

        if (userId == null || currency == null) {
            throw new IllegalArgumentException(
                    "User and currency are required"
            );
        }

        String normalized = Currency.getInstance(
                currency.toUpperCase(Locale.ROOT)
        ).getCurrencyCode();

        if (provisioning(userId).isClosing())
            throw new InvalidWalletOperationException("Fermeture du compte en cours");
        requireEligibleUser(userId);

        if (wallets.existsByUserIdAndCurrency(userId, normalized)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Un portefeuille existe deja pour cette devise");
        }

        return wallets.save(new Wallet(userId, normalized));
    }

    // ==================== GET ====================

    private tn.esprit.wallet.entities.UserProvisioningFence provisioning(UUID userId) {
        return provisioning.lock(userId).orElseGet(() -> provisioning.saveAndFlush(
                new tn.esprit.wallet.entities.UserProvisioningFence(userId)));
    }

    @Override @Transactional
    public Wallet updateLabel(UUID id, String label) {
        if (label == null || label.isBlank() || label.trim().length() > 80)
            throw new IllegalArgumentException("Libelle invalide");
        Wallet wallet = lock(id);
        if (wallet.getStatus() == WalletStatus.CLOSED) throw new WalletClosedException("Wallet is closed");
        wallet.setLabel(label.trim());
        return wallets.saveAndFlush(wallet);
    }

    @Override @Transactional
    public void close(UUID id) {
        close(id, "Cloture demandee par le titulaire", "owner");
    }

    @Override @Transactional
    public void close(UUID id, String reason, String actor) {
        reason = validReason(reason);
        Wallet wallet = lock(id);
        if (wallet.getStatus() == WalletStatus.CLOSED) return;
        if (wallet.getStatus() == WalletStatus.BLOCKED)
            throw new InvalidWalletOperationException("Le blocage doit etre resolu avant cloture");
        if (wallet.getBalance().signum() != 0)
            throw new InvalidWalletOperationException("Le solde doit etre nul avant cloture");
        // Le meme verrou que debit/credit serialise la cloture avec les mouvements.
        if (closureChecks.hasObligations(id))
            throw new InvalidWalletOperationException("Des operations sont encore en cours");
        wallet.setStatus(WalletStatus.CLOSED);
        wallets.saveAndFlush(wallet);
        audit(wallet, "CLOSED", reason, actor);
    }

    @Override @Transactional(readOnly = true)
    public List<Wallet> allWallets() { return wallets.findAll(); }

    @Override @Transactional(readOnly = true)
    public List<tn.esprit.wallet.entities.WalletStatusHistory> statusHistory(UUID id) {
        get(id); return statusHistory.findByWalletIdOrderByCreatedAtAsc(id);
    }

    private String validReason(String reason) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500)
            throw new IllegalArgumentException("Motif obligatoire, 500 caracteres maximum");
        return reason.trim();
    }

    private void audit(Wallet wallet, String action, String reason, String actor) {
        statusHistory.save(new tn.esprit.wallet.entities.WalletStatusHistory(wallet.getId(), action, reason, actor));
    }

    @Override @Transactional
    public void prepareUserClosure(UUID userId) {
        var fence = provisioning(userId);
        if (wallets.findByUserId(userId).stream().anyMatch(w -> w.getStatus() != WalletStatus.CLOSED))
            throw new InvalidWalletOperationException("Cloturez tous les portefeuilles avant de fermer le compte");
        fence.setClosing(true);
    }

    @Override @Transactional
    public void releaseUserClosure(UUID userId) { provisioning(userId).setClosing(false); }

    @Override @Transactional
    public tn.esprit.wallet.dto.CancelTransferResponse cancelTransfer(UUID operationId, UUID sourceId, UUID targetId) {
        if (sourceId.equals(targetId)) throw new IllegalArgumentException("Portefeuilles identiques");
        lock(sourceId.compareTo(targetId) < 0 ? sourceId : targetId);
        lock(sourceId.compareTo(targetId) < 0 ? targetId : sourceId);
        var outcome = transferOutcome(operationId, sourceId, targetId);
        if (!"UNKNOWN".equals(outcome.outcome())) return outcome;
        cancellations.saveAndFlush(new tn.esprit.wallet.entities.TransferCancellation(operationId, sourceId, targetId));
        return new tn.esprit.wallet.dto.CancelTransferResponse("CANCELLED");
    }

    @Override @Transactional
    public tn.esprit.wallet.dto.CancelTransferResponse transferOutcome(UUID operationId, UUID sourceId, UUID targetId) {
        if (sourceId.equals(targetId)) throw new IllegalArgumentException("Portefeuilles identiques");
        lock(sourceId.compareTo(targetId) < 0 ? sourceId : targetId);
        lock(sourceId.compareTo(targetId) < 0 ? targetId : sourceId);
        var entries = transactions.findByOperationId(operationId);
        if (!entries.isEmpty()) {
            boolean debit = entries.stream().anyMatch(t -> t.getWalletId().equals(sourceId)
                    && t.getType() == TransactionType.DEBIT && t.getSource() == TransactionSource.TRANSFER);
            boolean credit = entries.stream().anyMatch(t -> t.getWalletId().equals(targetId)
                    && t.getType() == TransactionType.CREDIT && t.getSource() == TransactionSource.TRANSFER);
            if (entries.size() != 2 || !debit || !credit)
                throw new DuplicateOperationException("Operation deja utilisee");
            return new tn.esprit.wallet.dto.CancelTransferResponse("EXECUTED");
        }
        var previous = cancellations.findById(operationId).orElse(null);
        if (previous != null && !previous.matches(sourceId, targetId))
            throw new DuplicateOperationException("Operation deja utilisee");
        return new tn.esprit.wallet.dto.CancelTransferResponse(previous == null ? "UNKNOWN" : "CANCELLED");
    }

    @Override
    @Transactional(readOnly = true)
    public Wallet get(UUID walletId) {
        return wallets.findById(walletId)
                .orElseThrow(() -> missing(walletId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Wallet> getByUser(UUID userId) {
        return wallets.findByUserId(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getBalance(UUID walletId) {
        return get(walletId).getBalance();
    }

    // ==================== TOP UP ====================

    @Override
    @Transactional
    public Wallet topUp(
            UUID walletId,
            UUID operationId,
            BigDecimal amount) {

        BigDecimal value = validAmount(amount);

        requireOperation(operationId, TransactionSource.TOP_UP);

        Wallet wallet = get(walletId);

        active(wallet);
        unique(walletId, operationId);

        requireEligibleUser(wallet.getUserId());

        return credit(
                walletId,
                operationId,
                null,
                value,
                TransactionSource.TOP_UP
        );
    }

    // ==================== CREDIT ====================

    @Override
    @Transactional
    public Wallet credit(
            UUID walletId,
            UUID operationId,
            UUID paymentId,
            BigDecimal amount,
            TransactionSource source) {

        BigDecimal value = validAmount(amount);

        requireOperation(operationId, source);

        Wallet wallet = lock(walletId);

        active(wallet);
        unique(walletId, operationId);

        return move(
                wallet,
                operationId,
                paymentId,
                TransactionType.CREDIT,
                source,
                value
        );
    }

    // ==================== DEBIT ====================

    @Override
    @Transactional
    public Wallet debit(
            UUID walletId,
            UUID operationId,
            UUID paymentId,
            BigDecimal amount,
            TransactionSource source) {

        BigDecimal value = validAmount(amount);

        requireOperation(operationId, source);

        Wallet wallet = lock(walletId);

        active(wallet);
        unique(walletId, operationId);

        if (wallet.getBalance().compareTo(value) < 0) {
            throw new InsufficientBalanceException(
                    "Insufficient balance"
            );
        }

        return move(
                wallet,
                operationId,
                paymentId,
                TransactionType.DEBIT,
                source,
                value
        );
    }

    // ==================== TRANSFER ====================

    @Override
    @Transactional(readOnly = true)
    public ExchangeQuote quote(UUID owner, UUID sourceId, UUID targetId, BigDecimal amount) {
        BigDecimal value = validAmount(amount);
        Wallet source = get(sourceId);
        Wallet target = get(targetId);
        requireOwnPair(owner, source, target);
        active(source);
        active(target);
        if (source.getBalance().compareTo(value) < 0) {
            throw new InsufficientBalanceException("Insufficient balance");
        }
        return rates.quote(source.getCurrency(), target.getCurrency(), value);
    }

    private void requireOwnPair(UUID owner, Wallet source, Wallet target) {
        if (owner == null || !owner.equals(source.getUserId()) || !owner.equals(target.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Conversion réservée à vos portefeuilles.");
        }
    }

    @Override
    @Transactional
    public TransferResponse transfer(
            UUID sourceId,
            UUID targetId,
            UUID operationId,
            BigDecimal amount) {

        return transfer(new TransferRequest(sourceId, targetId, operationId, amount, null, null, null));
    }

    @Override
    @Transactional
    public TransferResponse transfer(TransferRequest request) {
        UUID sourceId = request.sourceWalletId();
        UUID targetId = request.targetWalletId();
        UUID operationId = request.operationId();
        ExchangeQuote exchange = request.exchange();
        BigDecimal value = validAmount(request.amount());

        if (sourceId == null
                || targetId == null
                || operationId == null) {

            throw new IllegalArgumentException(
                    "Wallet IDs and operation ID are required"
            );
        }

        if (sourceId.equals(targetId)) {
            throw new InvalidWalletOperationException(
                    "Cannot transfer to the same wallet"
            );
        }

        TransferResponse replay = existingTransfer(
                sourceId, targetId, operationId, value, request
        );

        if (replay != null) {
            return replay;
        }

        // Stable lock order prevents deadlocks.
        Wallet first = lock(
                sourceId.compareTo(targetId) < 0
                        ? sourceId : targetId
        );

        Wallet second = lock(
                sourceId.compareTo(targetId) < 0
                        ? targetId : sourceId
        );

        Wallet source = first.getId().equals(sourceId)
                ? first : second;

        Wallet target = first.getId().equals(targetId)
                ? first : second;

        // Recheck idempotency after acquiring locks.
        replay = existingTransfer(
                sourceId, targetId, operationId, value, request
        );

        if (replay != null) {
            return replay;
        }

        if (cancellations.existsById(operationId))
            throw new InvalidWalletOperationException("TRANSFER_CANCELLED");
        active(source);
        active(target);

        unique(sourceId, operationId);
        unique(targetId, operationId);

        BigDecimal received = value;
        if (exchange != null) {
            requireOwnPair(request.userId(), source, target);
            ExchangeQuote current = rates.quote(source.getCurrency(), target.getCurrency(), value);
            if (!source.getCurrency().equals(request.currency()) || !current.matches(exchange)) {
                throw new CurrencyMismatchException("Conversion modifiée. Demandez un nouveau taux.");
            }
            received = current.amount();
        } else if (!source.getCurrency().equals(target.getCurrency())) {
            throw new CurrencyMismatchException(
                    "Wallet currencies differ"
            );
        }

        if (source.getBalance().compareTo(value) < 0) {
            throw new InsufficientBalanceException(
                    "Insufficient balance"
            );
        }

        move(
                source,
                operationId,
                null,
                TransactionType.DEBIT,
                TransactionSource.TRANSFER,
                value
        );

        move(
                target,
                operationId,
                null,
                TransactionType.CREDIT,
                TransactionSource.TRANSFER,
                received
        );

        TransferResponse result = new TransferResponse(
                operationId,
                sourceId,
                targetId,
                value,
                source.getCurrency(),
                source.getBalance(),
                target.getBalance(),
                exchange
        );

        outbox.saveAndFlush(
                new OutboxEvent(
                        operationId,
                        RabbitTopology.TRANSFER_COMPLETED,
                        json.writeValueAsString(
                                TransferCompletedEvent.from(result)
                        )
                )
        );

        return result;
    }

    // ==================== BLOCK ====================

    @Override
    @Transactional
    public Wallet block(UUID walletId) {
        return block(walletId, "ADMIN", "Blocage administratif", "internal-admin");
    }

    @Override @Transactional
    public Wallet block(UUID walletId, String source, String reason, String actor) {
        reason = validReason(reason);
        Wallet wallet = lock(walletId);
        if (wallet.getStatus() == WalletStatus.CLOSED) throw new WalletClosedException("Wallet is closed");
        if (wallet.getStatus() == WalletStatus.BLOCKED)
            throw new InvalidWalletOperationException("Portefeuille deja bloque ; resolvez le blocage existant");
        wallet.markBlocked(source, reason, actor);
        audit(wallet, "BLOCKED_" + source, reason, actor);
        return wallets.saveAndFlush(wallet);
    }

    // ==================== UNBLOCK ====================

    @Override
    @Transactional
    public Wallet unblock(UUID walletId) {
        return unblock(walletId, "Resolution administrative du blocage", "internal-admin");
    }

    @Override @Transactional
    public Wallet unblock(UUID walletId, String resolution, String actor) {
        resolution = validReason(resolution);
        Wallet wallet = lock(walletId);
        if (wallet.getStatus() == WalletStatus.CLOSED) throw new WalletClosedException("Wallet is closed");
        if (wallet.getStatus() != WalletStatus.BLOCKED)
            throw new InvalidWalletOperationException("Le portefeuille n'est pas bloque");
        requireEligibleUser(wallet.getUserId());
        wallet.clearBlock();
        audit(wallet, "UNBLOCKED", resolution, actor);
        return wallets.saveAndFlush(wallet);
    }

    // ==================== RABBITMQ USER EVENTS ====================

    @Override
    @Transactional
    public void setUserSuspended(
            UUID userId,
            boolean suspended) {

        if (userId == null) {
            throw new IllegalArgumentException(
                    "User ID is required"
            );
        }

        for (UUID walletId : wallets.findIdsByUserId(userId)) {

            Wallet wallet = lock(walletId);

            if (wallet.getStatus() != WalletStatus.CLOSED) {
                if (suspended && wallet.getStatus() == WalletStatus.ACTIVE) {
                    wallet.markBlocked("ACCOUNT", "Compte suspendu", "service:user-service");
                    audit(wallet, "BLOCKED_ACCOUNT", "Compte suspendu", "service:user-service");
                    wallets.save(wallet);
                } else if (!suspended && "ACCOUNT".equals(wallet.getBlockSource())) {
                    wallet.clearBlock();
                    audit(wallet, "UNBLOCKED_ACCOUNT", "Compte reactive", "service:user-service");
                    wallets.save(wallet);
                }
            }
        }
    }

    // ==================== WALLET ELIGIBILITY ====================

    @Override
    @Transactional(readOnly = true)
    public boolean isEligible(UUID walletId) {
        return get(walletId).getStatus() == WalletStatus.ACTIVE;
    }

    // ==================== OPENFEIGN USER ELIGIBILITY ====================

    private void requireEligibleUser(UUID userId) {

        if (userId == null) {
            throw new IllegalArgumentException(
                    "User ID is required"
            );
        }

        UserEligibilityResponse response;

        try {

            response = userClient.checkEligibility(userId, serviceTokens.bearer());

        } catch (FeignException.NotFound e) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "User not found: " + userId,
                    e
            );

        } catch (FeignException e) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "User Service unavailable",
                    e
            );
        } catch (RestClientException | IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Jeton de service Keycloak indisponible", e);
        }

        // Reject missing or invalid responses.
        if (response == null
                || !userId.equals(response.userId())
                || response.eligible() == null
                || response.accountStatus() == null
                || response.kycStatus() == null) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Invalid response from User Service"
            );
        }

        // User must have an active account and verified KYC.
        if (!Boolean.TRUE.equals(response.eligible())
                || !"ACTIVE".equals(response.accountStatus())
                || !"VERIFIED".equals(response.kycStatus())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "User is not eligible"
            );
        }
    }

    // ==================== BALANCE MOVEMENT ====================

    private Wallet move(
            Wallet wallet,
            UUID operationId,
            UUID paymentId,
            TransactionType type,
            TransactionSource source,
            BigDecimal amount) {

        BigDecimal next = type == TransactionType.CREDIT
                ? wallet.getBalance().add(amount)
                : wallet.getBalance().subtract(amount);

        wallet.setBalance(next);

        wallets.saveAndFlush(wallet);

        transactions.saveAndFlush(
                new WalletTransaction(
                        wallet,
                        operationId,
                        paymentId,
                        type,
                        source,
                        amount,
                        next
                )
        );

        return wallet;
    }

    // ==================== LOCK ====================

    private Wallet lock(UUID id) {

        return wallets.findByIdForUpdate(id)
                .orElseThrow(() -> missing(id));
    }

    private WalletNotFoundException missing(UUID id) {

        return new WalletNotFoundException(
                "Wallet not found: " + id
        );
    }

    // ==================== STATUS VALIDATION ====================

    private void active(Wallet wallet) {

        if (wallet.getStatus() == WalletStatus.BLOCKED) {
            throw new WalletBlockedException("Wallet is blocked");
        }

        if (wallet.getStatus() == WalletStatus.CLOSED) {
            throw new WalletClosedException("Wallet is closed");
        }
    }

    // ==================== IDEMPOTENCY ====================

    private void unique(UUID walletId, UUID operationId) {

        if (transactions.existsByWallet_IdAndOperationId(
                walletId, operationId)) {

            throw new DuplicateOperationException(
                    "Operation already processed for wallet: "
                            + walletId
            );
        }
    }

    private TransferResponse existingTransfer(
            UUID sourceId,
            UUID targetId,
            UUID operationId,
            BigDecimal amount, TransferRequest request) {

        List<WalletTransaction> entries =
                transactions.findByOperationId(operationId);

        if (entries.isEmpty()) {
            return null;
        }

        if (entries.size() != 2) {
            throw new DuplicateOperationException(
                    "Operation ID already used"
            );
        }

        WalletTransaction debit = entries.stream()
                .filter(t ->
                        t.getSource() == TransactionSource.TRANSFER
                                && t.getType() == TransactionType.DEBIT
                                && t.getWalletId().equals(sourceId))
                .findFirst()
                .orElse(null);

        WalletTransaction credit = entries.stream()
                .filter(t ->
                        t.getSource() == TransactionSource.TRANSFER
                                && t.getType() == TransactionType.CREDIT
                                && t.getWalletId().equals(targetId))
                .findFirst()
                .orElse(null);

        ExchangeQuote exchange = request.exchange();
        if (debit != null && credit != null && exchange != null) {
            requireOwnPair(request.userId(), debit.getWallet(), credit.getWallet());
            if (!debit.getWallet().getCurrency().equals(request.currency())
                    || !credit.getWallet().getCurrency().equals(exchange.currency())
                    || debit.getWallet().getCurrency().equals(exchange.currency())
                    || exchange.amount() == null) {
                throw new DuplicateOperationException("Conversion incompatible avec le transfert enregistré");
            }
        }
        if (debit == null
                || credit == null
                || debit.getAmount().compareTo(amount) != 0
                || (exchange == null && !debit.getWallet().getCurrency().equals(credit.getWallet().getCurrency()))
                || credit.getAmount().compareTo(exchange == null ? amount : exchange.amount()) != 0) {

            throw new DuplicateOperationException(
                    "Operation ID already used with different transfer content"
            );
        }

        return new TransferResponse(
                operationId,
                sourceId,
                targetId,
                debit.getAmount(),
                debit.getWallet().getCurrency(),
                debit.getBalanceAfter(),
                credit.getBalanceAfter(), exchange
        );
    }

    // ==================== OPERATION VALIDATION ====================

    private void requireOperation(
            UUID operationId,
            TransactionSource source) {

        if (operationId == null || source == null) {
            throw new IllegalArgumentException(
                    "Operation ID and source are required"
            );
        }
    }

    // ==================== AMOUNT VALIDATION ====================

    private BigDecimal validAmount(BigDecimal amount) {

        if (amount == null
                || amount.signum() <= 0
                || amount.scale() > 2
                || amount.precision() - amount.scale() > 17) {

            throw new InvalidAmountException(
                    "Amount must be positive and have at most two decimals"
            );
        }

        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}
