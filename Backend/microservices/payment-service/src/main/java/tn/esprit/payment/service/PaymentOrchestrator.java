package tn.esprit.payment.service;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.payment.client.*;
import tn.esprit.payment.domain.*;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.repository.PaymentRepository;
import java.util.Objects;
import java.util.UUID;

/** Pas de @Transactional : un statut enregistre ne doit pas disparaitre si un appel distant echoue. */
@Service
public class PaymentOrchestrator {
    private static final Logger log = LoggerFactory.getLogger(PaymentOrchestrator.class);

    private final UserClient users;
    private final FraudClient fraud;
    private final CardClient cards;
    private final WalletClient wallets;
    private final PaymentStateService state;
    private final PaymentRepository payments;

    public PaymentOrchestrator(UserClient users, FraudClient fraud, CardClient cards, WalletClient wallets,
                               PaymentStateService state, PaymentRepository payments) {
        this.users = users;
        this.fraud = fraud;
        this.cards = cards;
        this.wallets = wallets;
        this.state = state;
        this.payments = payments;
    }

    public Payment create(PaymentRequest r) {
        if (r.idempotencyKey() != null) {
            var existing = payments.findByUserIdAndIdempotencyKey(r.userId(), r.idempotencyKey());
            if (existing.isPresent()) return replay(existing.get(), r);
        }
        checkUser(r.userId());

        UUID source = r.sourceWalletId();
        if (r.cardId() != null) {
            CardClient.Card card = cards.get(r.cardId());
            if (!card.userId().equals(r.userId())) throw refuse("La carte n'appartient pas a cet utilisateur");
            if (source != null && !source.equals(card.walletId())) throw refuse("La carte n'est pas liee a ce wallet");
            source = card.walletId();
        }
        if (source == null) throw refuse("sourceWalletId ou cardId obligatoire");
        checkWallet(source, r.currency());
        checkWallet(r.destinationWalletId(), r.currency());

        Payment p = state.create(r, source);
        try {
            if (p.getCardId() != null) validateCard(p);
            FraudClient.Result result = fraud.check(new FraudClient.Request(p.getId(), p.getUserId(), p.getAmount()));
            return switch (result.verdict()) {
                case "APPROVED" -> {
                    state.approve(p.getId(), result.id());
                    yield execute(p.getId());
                }
                case "SUSPICIOUS" -> {
                    state.approve(p.getId(), result.id());
                    yield state.transition(p.getId(), PaymentStatus.PENDING,
                            PaymentStatus.PENDING_REVIEW, "FRAUD_SUSPICIOUS");
                }
                default -> state.transition(p.getId(), PaymentStatus.PENDING,
                        PaymentStatus.REJECTED, "FRAUD_REJECTED");
            };
        } catch (FeignException e) {
            // Carte ou Fraud en echec : aucun argent n'a bouge
            state.transition(p.getId(), PaymentStatus.PENDING, PaymentStatus.FAILED,
                    "CHECK_FAILED_HTTP_" + e.status());
            throw e;
        }
    }

    /** Debit/credit dans Wallet. operationId = id du paiement, donc rejouable sans double debit. */
    public Payment execute(UUID id) {
        Payment p = payments.findById(id).orElseThrow();
        if (p.getStatus() != PaymentStatus.PENDING || p.getFraudCheckId() == null) return p;
        try {
            wallets.transfer(new WalletClient.Transfer(p.getSourceWalletId(), p.getDestinationWalletId(),
                    p.getId(), p.getAmount()));
        } catch (FeignException e) {
            if (e.status() >= 400 && e.status() < 500) {
                return state.transition(id, PaymentStatus.PENDING, PaymentStatus.FAILED,
                        "WALLET_REFUSED_HTTP_" + e.status());
            }
            // Timeout ou panne : resultat inconnu, on reste PENDING
            log.warn("Resultat Wallet inconnu pour {} : {}", id, e.getMessage());
            return p;
        }
        return state.transition(id, PaymentStatus.PENDING, PaymentStatus.COMPLETED, "WALLET_CONFIRMED");
    }

    // ----- Evenements asynchrones -----

    public void transferCompleted(UUID paymentId) {
        if (payments.existsById(paymentId)) {
            state.transition(paymentId, PaymentStatus.PENDING, PaymentStatus.COMPLETED, "WALLET_EVENT");
        }
    }

    public void reviewCompleted(UUID paymentId, String decision) {
        Payment p = payments.findById(paymentId).orElse(null);
        if (p == null || p.getStatus() != PaymentStatus.PENDING_REVIEW) return;
        if ("REJECTED".equals(decision)) {
            state.transition(paymentId, PaymentStatus.PENDING_REVIEW, PaymentStatus.REJECTED, "REVIEW_REJECTED");
            return;
        }
        if (!"APPROVED".equals(decision)) throw new IllegalArgumentException("Decision inconnue : " + decision);
        try {
            checkUser(p.getUserId());                   // on reverifie avant de debiter
            if (p.getCardId() != null) validateCard(p);
        } catch (ResponseStatusException | FeignException.FeignClientException e) {
            state.transition(paymentId, PaymentStatus.PENDING_REVIEW, PaymentStatus.REJECTED, "RECHECK_REFUSED");
            return;
        }
        state.transition(paymentId, PaymentStatus.PENDING_REVIEW, PaymentStatus.PENDING, "REVIEW_APPROVED");
        execute(paymentId);
    }

    public void userSuspended(UUID userId) {
        payments.findByUserIdAndStatus(userId, PaymentStatus.PENDING_REVIEW).forEach(p ->
                state.transition(p.getId(), PaymentStatus.PENDING_REVIEW, PaymentStatus.REJECTED, "USER_SUSPENDED"));
    }

    public void cardBlocked(UUID cardId) {
        Objects.requireNonNull(cardId);
        payments.findByStatus(PaymentStatus.PENDING_REVIEW).stream()
                .filter(p -> cardId.equals(p.getCardId()))
                .forEach(p -> state.transition(p.getId(), PaymentStatus.PENDING_REVIEW,
                        PaymentStatus.REJECTED, "CARD_BLOCKED"));
    }

    public Payment cancel(UUID id) {
        Payment p = payments.findById(id)
                .orElseThrow(() -> new tn.esprit.payment.web.PaymentNotFoundException(id));
        if (p.getStatus() != PaymentStatus.PENDING && p.getStatus() != PaymentStatus.PENDING_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible d'annuler un paiement au statut " + p.getStatus());
        }
        return state.transition(id, p.getStatus(), PaymentStatus.CANCELLED, "USER_CANCELLED");
    }

    // ----- Regles -----

    private Payment replay(Payment p, PaymentRequest r) {
        if (p.getAmount().compareTo(r.amount()) != 0
                || !p.getDestinationWalletId().equals(r.destinationWalletId())
                || !p.getCurrency().equals(r.currency())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cle d'idempotence deja utilisee");
        }
        return p;
    }

    private void checkUser(UUID userId) {
        UserClient.Eligibility e = users.eligibility(userId);
        if (!e.eligible()) throw refuse("Utilisateur non eligible : " + e.reason());
    }

    private void checkWallet(UUID walletId, String currency) {
        WalletClient.Eligibility w = wallets.eligibility(walletId);
        if (!w.eligible()) throw refuse("Wallet inactif : " + walletId);
        if (!w.currency().equals(currency)) throw refuse("Devise differente de celle du wallet " + walletId);
    }

    private void validateCard(Payment p) {
        cards.validate(p.getCardId(), new CardClient.Validation(p.getId(), p.getAmount()));
    }

    private ResponseStatusException refuse(String reason) {
        return new ResponseStatusException(HttpStatus.valueOf(422), reason);
    }
}
