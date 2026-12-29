package tn.esprit.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClientException;
import tn.esprit.payment.client.*;
import tn.esprit.payment.domain.*;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.repository.PaymentRepository;

import java.util.Objects;
import java.util.UUID;

/**
 * Pas de @Transactional :
 * un statut enregistre ne doit pas disparaitre
 * si un appel distant echoue.
 */
@Service
public class PaymentOrchestrator {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentOrchestrator.class);

    private static final ObjectMapper objectMapper =
            new ObjectMapper();

    private final UserClient users;
    private final FraudClient fraud;
    private final CardClient cards;
    private final WalletClient wallets;
    private final PaymentStateService state;
    private final PaymentRepository payments;
    private final ServiceTokenProvider serviceTokens;
    private final PaymentOperationCoordinator coordinator;

    public PaymentOrchestrator(
            UserClient users,
            FraudClient fraud,
            CardClient cards,
            WalletClient wallets,
            PaymentStateService state,
            PaymentRepository payments,
            ServiceTokenProvider serviceTokens,
            PaymentOperationCoordinator coordinator
    ) {
        this.users = users;
        this.fraud = fraud;
        this.cards = cards;
        this.wallets = wallets;
        this.state = state;
        this.payments = payments;
        this.serviceTokens = serviceTokens;
        this.coordinator = coordinator;
    }

    // ----- Creation du paiement -----

    public Payment create(PaymentRequest r) {
        if (r.exchange() != null) {
            validateExchange(r);
        }


        if (r.idempotencyKey() != null) {
            var existing = payments.findByUserIdAndIdempotencyKey(
                    r.userId(),
                    r.idempotencyKey()
            );

            if (existing.isPresent()) {
                Payment p = replay(existing.get(), r);
                if (p.getStatus() == PaymentStatus.PENDING && p.getFraudCheckId() == null) {
                    checkUser(p.getUserId());
                    checkWallet(p.getSourceWalletId(), p.getCurrency(), p.getUserId());
                    checkDestination(p);
                    return continueBeforeDebit(p);
                }
                return p;
            }
        }

        checkUser(r.userId());

        UUID source = r.sourceWalletId();

        if (r.cardId() != null) {

            CardClient.Card card = cards.get(
                    r.cardId(),
                    serviceTokens.bearer()
            );

            if (!card.userId().equals(r.userId())) {
                throw refuse(
                        "La carte n'appartient pas a cet utilisateur"
                );
            }

            if (source != null && !source.equals(card.walletId())) {
                throw refuse(
                        "La carte n'est pas liee a ce wallet"
                );
            }

            source = card.walletId();
        }

        if (source == null) {
            throw refuse("sourceWalletId ou cardId obligatoire");
        }

        checkWallet(source, r.currency(), r.userId());
        checkDestination(r.destinationWalletId(), r.currency(), r.userId(), r.exchange());

        if (r.exchange() != null && !r.exchange().matches(wallets.quote(r.userId(), source,
                r.destinationWalletId(), r.amount(), serviceTokens.bearer()))) {
            throw refuse("Le taux a changé. Recalculez le montant à recevoir.");
        }
        Payment p = state.create(r, source);

        return continueBeforeDebit(p);
    }

    private Payment continueBeforeDebit(Payment p) {
        try {
            if (p.getCardId() != null) validateCard(p);
            FraudClient.Result result = fraud.check(
                    new FraudClient.Request(
                            p.getId(),
                            p.getUserId(),
                            p.getAmount(),
                            p.getCurrency(),
                            p.getDestinationWalletId(),
                            p.getCountry(),
                            p.getDeviceId()
                    ),
                    serviceTokens.bearer()
            );

            return switch (result.verdict()) {

                case "APPROVED" -> {
                    state.approve(p.getId(), result.id());
                    yield execute(p.getId());
                }

                case "SUSPICIOUS" -> {
                    state.approve(p.getId(), result.id());

                    yield state.transition(
                            p.getId(),
                            PaymentStatus.PENDING,
                            PaymentStatus.PENDING_REVIEW,
                            "FRAUD_SUSPICIOUS"
                    );
                }

                default -> state.transition(
                        p.getId(),
                        PaymentStatus.PENDING,
                        PaymentStatus.REJECTED,
                        "FRAUD_REJECTED"
                );
            };

        } catch (FeignException e) {
            // Echec distant : aucun debit. Une panne transitoire garde PENDING pour rejeu.
            if (e.status() < 0 || e.status() >= 500) {
                log.warn("Controle Card/Fraud incertain pour {} : HTTP {}", p.getId(), e.status());
                return p;
            }
            state.transition(
                    p.getId(),
                    PaymentStatus.PENDING,
                    PaymentStatus.FAILED,
                    "CHECK_FAILED_HTTP_" + e.status()
            );

            throw e;
        }
    }

    // ----- Execution du transfert -----

    public Payment retry(UUID id) {
        Payment p = payments.findById(id).orElseThrow();
        if (p.getStatus() != PaymentStatus.PENDING) return p;
        if (p.getFraudCheckId() != null) return execute(id);
        checkUser(p.getUserId());
        checkWallet(p.getSourceWalletId(), p.getCurrency(), p.getUserId());
        checkDestination(p);
        return continueBeforeDebit(p);
    }

    /**
     * Debit/credit dans Wallet.
     * operationId = id du paiement,
     * donc rejouable sans double debit.
     */
    public Payment execute(UUID id) {
        return coordinator.locked(id, this::executeLocked);
    }

    private Payment executeLocked(Payment p) {
        UUID id = p.getId();

        if (p.getStatus() != PaymentStatus.PENDING
                || p.getFraudCheckId() == null) {
            return p;
        }

        try {

            // Reconcilier d'abord : un timeout precedent peut cacher un debit deja confirme.
            WalletClient.Outcome receipt = wallets.outcome(id, p.getSourceWalletId(),
                    p.getDestinationWalletId(), serviceTokens.bearer());
            if (receipt == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Resultat Wallet absent");
            if ("EXECUTED".equals(receipt.outcome()))
                return state.transition(id, PaymentStatus.PENDING, PaymentStatus.COMPLETED, "WALLET_RECONCILED");
            if ("CANCELLED".equals(receipt.outcome()))
                return state.transition(id, PaymentStatus.PENDING, PaymentStatus.CANCELLED, "WALLET_CANCELLED");
            if (!"UNKNOWN".equals(receipt.outcome()))
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Resultat Wallet invalide");

            checkUser(p.getUserId());
            checkWallet(p.getSourceWalletId(), p.getCurrency(), p.getUserId());
            checkDestination(p);
            if (p.getCardId() != null) validateCard(p);

            wallets.transfer(
                    new WalletClient.Transfer(
                            p.getSourceWalletId(),
                            p.getDestinationWalletId(),
                            p.getId(),
                            p.getAmount(), p.getUserId(), p.getCurrency(), p.getExchange()
                    ),
                    serviceTokens.bearer()
            );

        } catch (FeignException e) {

            if (e.status() >= 400 && e.status() < 500) {

                String failureReason =
                        resolveWalletFailureReason(e);

                log.warn(
                        "Paiement {} refuse par Wallet : HTTP {}, motif={}",
                        id,
                        e.status(),
                        failureReason
                );

                if ("TRANSFER_CANCELLED".equals(failureReason))
                    return state.transition(id, PaymentStatus.PENDING, PaymentStatus.CANCELLED, failureReason);
                return settleRefusal(p, failureReason);
            }

            // Timeout ou panne : resultat inconnu,
            // on conserve le statut PENDING.
            log.warn(
                    "Resultat Wallet inconnu pour {} : HTTP {}",
                    id,
                    e.status()
            );

            return p;
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().is5xxServerError()) return p;
            return settleRefusal(p, "RECHECK_REFUSED");
        } catch (RestClientException | IllegalStateException ex) {
            return p; // controle obligatoire indisponible : aucun contournement
        }

        return state.transition(
                id,
                PaymentStatus.PENDING,
                PaymentStatus.COMPLETED,
                "WALLET_CONFIRMED"
        );
    }

    // ----- Evenements asynchrones -----

    private Payment settleRefusal(Payment p, String reason) {
        try {
            WalletClient.Outcome result = wallets.cancel(p.getId(), new WalletClient.Cancellation(
                    p.getSourceWalletId(), p.getDestinationWalletId()), serviceTokens.bearer());
            if (result != null && "EXECUTED".equals(result.outcome()))
                return state.transition(p.getId(), PaymentStatus.PENDING, PaymentStatus.COMPLETED, "WALLET_RECONCILED");
            if (result != null && "CANCELLED".equals(result.outcome()))
                return state.transition(p.getId(), PaymentStatus.PENDING, PaymentStatus.FAILED, reason);
        } catch (FeignException | RestClientException | IllegalStateException ex) {
            log.warn("Refus encore incertain pour {} : attente de reconciliation Wallet", p.getId());
        }
        return p;
    }

    public void transferCompleted(UUID paymentId) {

        Payment payment = payments.findById(paymentId).orElse(null);
        if (payment != null && payment.getFraudCheckId() != null && payment.getStatus() == PaymentStatus.PENDING) {
            coordinator.locked(paymentId, p -> {
                WalletClient.Outcome receipt = wallets.outcome(paymentId, p.getSourceWalletId(),
                        p.getDestinationWalletId(), serviceTokens.bearer());
                if (receipt == null || !"EXECUTED".equals(receipt.outcome())) return p;
                return state.transition(paymentId, PaymentStatus.PENDING, PaymentStatus.COMPLETED, "WALLET_EVENT");
            });
        }
    }

    public void reviewCompleted(
            UUID paymentId,
            String decision
    ) {

        Payment p = payments.findById(paymentId).orElse(null);

        if (p == null
                || p.getStatus() != PaymentStatus.PENDING_REVIEW) {
            return;
        }

        if ("REJECTED".equals(decision)) {

            state.transition(
                    paymentId,
                    PaymentStatus.PENDING_REVIEW,
                    PaymentStatus.REJECTED,
                    "REVIEW_REJECTED"
            );

            return;
        }

        if (!"APPROVED".equals(decision)) {
            throw new IllegalArgumentException(
                    "Decision inconnue : " + decision
            );
        }

        try {

            // On reverifie avant de debiter.
            checkUser(p.getUserId());

            checkWallet(
                    p.getSourceWalletId(),
                    p.getCurrency(),
                    p.getUserId()
            );

            checkDestination(p);

            if (p.getCardId() != null) {
                validateCard(p);
            }

        } catch (ResponseStatusException e) {
            if (e.getStatusCode().is5xxServerError()) throw e;
            state.transition(paymentId, PaymentStatus.PENDING_REVIEW, PaymentStatus.REJECTED, "RECHECK_REFUSED");
            return;
        } catch (FeignException.FeignClientException e) {

            state.transition(
                    paymentId,
                    PaymentStatus.PENDING_REVIEW,
                    PaymentStatus.REJECTED,
                    "RECHECK_REFUSED"
            );

            return;
        }

        state.transition(
                paymentId,
                PaymentStatus.PENDING_REVIEW,
                PaymentStatus.PENDING,
                "REVIEW_APPROVED"
        );

        execute(paymentId);
    }

    public void userSuspended(UUID userId) {

        payments.findByUserIdAndStatus(
                userId,
                PaymentStatus.PENDING_REVIEW
        ).forEach(p -> state.transition(
                p.getId(),
                PaymentStatus.PENDING_REVIEW,
                PaymentStatus.REJECTED,
                "USER_SUSPENDED"
        ));
    }

    public void cardBlocked(UUID cardId) {

        Objects.requireNonNull(cardId);

        payments.findByStatus(PaymentStatus.PENDING_REVIEW)
                .stream()
                .filter(p -> cardId.equals(p.getCardId()))
                .forEach(p -> state.transition(
                        p.getId(),
                        PaymentStatus.PENDING_REVIEW,
                        PaymentStatus.REJECTED,
                        "CARD_BLOCKED"
                ));
    }

    // ----- Annulation -----

    public Payment cancel(UUID id) {
        return coordinator.locked(id, this::cancelLocked);
    }

    private Payment cancelLocked(Payment p) {
        UUID id = p.getId();
        if (p.getStatus() == PaymentStatus.CANCELLED) return p;

        if (p.getStatus() != PaymentStatus.PENDING
                && p.getStatus() != PaymentStatus.PENDING_REVIEW) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Impossible d'annuler un paiement au statut "
                            + p.getStatus()
            );
        }

        WalletClient.Outcome result;
        try {
            result = wallets.cancel(id, new WalletClient.Cancellation(p.getSourceWalletId(),
                    p.getDestinationWalletId()), serviceTokens.bearer());
        } catch (FeignException | RestClientException | IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Annulation non confirmee par Wallet ; reessayez avec le meme paiement", ex);
        }
        if (result != null && "EXECUTED".equals(result.outcome())
                && p.getStatus() == PaymentStatus.PENDING && p.getFraudCheckId() != null)
            return state.transition(id, PaymentStatus.PENDING, PaymentStatus.COMPLETED, "WALLET_RECONCILED");
        if (result == null || !"CANCELLED".equals(result.outcome()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le transfert est deja execute ou son resultat est incertain");
        return state.transition(
                id,
                p.getStatus(),
                PaymentStatus.CANCELLED,
                "USER_CANCELLED"
        );
    }

    // ----- Regles metier -----

    private Payment replay(Payment p, PaymentRequest r) {

        if (p.getAmount().compareTo(r.amount()) != 0
                || !p.getDestinationWalletId()
                        .equals(r.destinationWalletId())
                || !p.getCurrency().equals(r.currency())
                || (p.getExchange() == null ? r.exchange() != null : !p.getExchange().matches(r.exchange()))
                || !Objects.equals(p.getCountry(), r.country())
                || !Objects.equals(p.getDeviceId(), r.deviceId())
                || p.getPaymentType() != r.paymentType()
                || !Objects.equals(p.getCardId(), r.cardId())
                || (r.sourceWalletId() != null
                    && !p.getSourceWalletId()
                            .equals(r.sourceWalletId()))) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cle d'idempotence deja utilisee"
            );
        }

        return p;
    }

    private void checkUser(UUID userId) {

        UserClient.Eligibility e;

        try {

            e = users.eligibility(
                    userId,
                    serviceTokens.bearer()
            );

        } catch (
                RestClientException
                | IllegalStateException ex
        ) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Jeton de service Keycloak indisponible",
                    ex
            );
        }

        if (!e.eligible()) {
            throw refuse(
                    "Utilisateur non eligible : " + e.reason()
            );
        }
    }

    private void validateExchange(PaymentRequest r) {
        Exchange quote = r.exchange();
        if (r.paymentType() != PaymentType.TRANSFER || r.cardId() != null
                || r.sourceWalletId() == null || r.sourceWalletId().equals(r.destinationWalletId())
                || r.idempotencyKey() == null || r.idempotencyKey().isBlank()
                || r.currency().equals(quote.currency())
                || !java.util.Set.of("TND", "USD", "EUR").contains(r.currency())) {
            throw refuse("Conversion invalide. Recalculez le montant à recevoir.");
        }
    }

    private void checkDestination(Payment p) {
        checkDestination(p.getDestinationWalletId(), p.getCurrency(), p.getUserId(), p.getExchange());
    }

    private void checkDestination(UUID target, String currency, UUID owner, Exchange exchange) {
        checkWallet(target, exchange == null ? currency : exchange.currency(), exchange == null ? null : owner);
    }

    private void checkWallet(
            UUID walletId,
            String currency,
            UUID expectedOwner
    ) {

        WalletClient.Eligibility w = wallets.eligibility(
                walletId,
                serviceTokens.bearer()
        );

        if (!w.eligible()) {
            throw refuse("Wallet inactif : " + walletId);
        }

        if (!w.currency().equals(currency)) {
            throw refuse(
                    "Devise differente de celle du wallet " + walletId
            );
        }

        if (expectedOwner != null
                && !expectedOwner.equals(w.userId())) {

            throw refuse(
                    "Le portefeuille source n'appartient pas a cet utilisateur"
            );
        }
    }

    private void validateCard(Payment p) {

        cards.validate(
                p.getCardId(),
                new CardClient.Validation(
                        p.getId(),
                        p.getAmount()
                ),
                serviceTokens.bearer()
        );
    }

    // ----- Gestion des erreurs Wallet -----

    /**
     * Recupere le motif metier retourne par Wallet.
     * Conserve un code generique si la reponse
     * est vide, invalide ou non reconnue.
     */
    private String resolveWalletFailureReason(FeignException e) {

        String fallback = "WALLET_REFUSED_HTTP_" + e.status();

        try {

            String body = e.contentUTF8();

            if (body == null || body.isBlank()) {
                return fallback;
            }

            JsonNode response = objectMapper.readTree(body);

            if (response == null || !response.isObject()) {
                return fallback;
            }

            String message = response.path("message")
                    .asText("")
                    .trim();
            if ("TRANSFER_CANCELLED".equals(message)) return "TRANSFER_CANCELLED";

            if (e.status() == 422
                    && "Insufficient balance"
                            .equalsIgnoreCase(message)) {

                return "INSUFFICIENT_BALANCE";
            }

            return fallback;

        } catch (JsonProcessingException ex) {

            log.warn(
                    "Reponse Wallet non exploitable, HTTP {}",
                    e.status()
            );

            return fallback;
        }
    }

    private ResponseStatusException refuse(String reason) {

        return new ResponseStatusException(
                HttpStatus.valueOf(422),
                reason
        );
    }
}
