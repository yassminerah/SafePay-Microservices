package tn.esprit.card.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClientException;
import feign.FeignException;
import tn.esprit.card.client.UserClient;
import tn.esprit.card.client.WalletClient;
import tn.esprit.card.client.ServiceTokenProvider;

import tn.esprit.card.dto.CardLimitRequest;
import tn.esprit.card.dto.CardPaymentValidationRequest;
import tn.esprit.card.dto.CardRequest;
import tn.esprit.card.dto.CardResponse;

import tn.esprit.card.entity.Card;
import tn.esprit.card.entity.CardSpend;
import tn.esprit.card.entity.CardStatusHistory;
import tn.esprit.card.enums.CardStatus;

import tn.esprit.card.exception.BusinessRuleException;
import tn.esprit.card.exception.ConflictException;
import tn.esprit.card.exception.ResourceNotFoundException;

import tn.esprit.card.mapper.CardMapper;
import tn.esprit.card.repository.CardRepository;
import tn.esprit.card.repository.CardSpendRepository;
import tn.esprit.card.repository.CardStatusHistoryRepository;

import java.security.SecureRandom;
import java.time.YearMonth;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class CardServiceImpl implements CardService {

    private final CardRepository cardRepository;
    private final CardStatusHistoryRepository historyRepository;
    private final CardSpendRepository spends;
    private final CardEvents events;
    private final CardMapper cardMapper;
    private final UserClient users;
    private final WalletClient wallets;
    private final ServiceTokenProvider serviceTokens;
    private final tn.esprit.card.repository.UserProvisioningFenceRepository provisioning;
    private final tn.esprit.card.repository.WalletProvisioningFenceRepository walletProvisioning;

    private static final SecureRandom RANDOM = new SecureRandom();

    public CardServiceImpl(
            CardRepository cardRepository,
            CardStatusHistoryRepository historyRepository,
            CardMapper cardMapper, UserClient users, WalletClient wallets,
            ServiceTokenProvider serviceTokens, CardSpendRepository spends, CardEvents events,
            tn.esprit.card.repository.UserProvisioningFenceRepository provisioning,
            tn.esprit.card.repository.WalletProvisioningFenceRepository walletProvisioning) {

        this.cardRepository = cardRepository;
        this.historyRepository = historyRepository;
        this.cardMapper = cardMapper;
        this.users = users;
        this.wallets = wallets;
        this.serviceTokens = serviceTokens;
        this.spends = spends;
        this.events = events;
        this.provisioning = provisioning;
        this.walletProvisioning = walletProvisioning;
    }

    @Override
    public CardResponse createCard(CardRequest request) {
        if (provisioning(request.userId()).isClosing()) throw new ConflictException("Fermeture du compte en cours");
        if (walletFence(request.walletId()).isClosing()) throw new ConflictException("Portefeuille en cours de cloture");
        try {
            String bearer = serviceTokens.bearer();
            UserClient.Eligibility user = users.eligibility(request.userId(), bearer);
            WalletClient.Eligibility wallet = wallets.eligibility(request.walletId(), bearer);
            if (!user.eligible() || !wallet.eligible() || !request.userId().equals(wallet.userId()))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Utilisateur ou portefeuille non eligible");
        } catch (FeignException ex) {
            if (ex.status() >= 400 && ex.status() < 500)
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Utilisateur ou portefeuille non eligible", ex);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Controle interservice indisponible", ex);
        } catch (RestClientException | IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Controle interservice indisponible", ex);
        }

        Card card = new Card();

        card.setUserId(request.userId());
        card.setWalletId(request.walletId());


        card.setCardToken(UUID.randomUUID().toString());


        card.setLastFourDigits(
                String.format("%04d", RANDOM.nextInt(10000))
        );


        YearMonth expiry = YearMonth.now().plusYears(3);

        card.setExpiryMonth(expiry.getMonthValue());
        card.setExpiryYear(expiry.getYear());

        card.setSpendingLimit(request.spendingLimit());
        card.setLimitPeriod(request.limitPeriod());
        card.setStatus(CardStatus.ACTIVE);

        Card savedCard = cardRepository.save(card);

        return cardMapper.toResponse(savedCard);
    }


    @Override
    @Transactional(readOnly = true)
    public List<CardResponse> getAllCards() {

        return cardRepository.findAll()
                .stream()
                .map(cardMapper::toResponse)
                .toList();
    }


    @Override
    @Transactional(readOnly = true)
    public CardResponse getCardById(UUID id) {

        Card card = findCard(id);

        return cardMapper.toResponse(card);
    }


    @Override
    public CardResponse blockCard(UUID id) {

        Card card = lockCard(id);

        if (card.getStatus() != CardStatus.ACTIVE) {
            throw new ConflictException(
                    "Seule une carte active peut être bloquée"
            );
        }

        card.setStatus(CardStatus.BLOCKED);

        Card savedCard = cardRepository.save(card);

        saveHistory(
                savedCard.getId(),
                CardStatus.BLOCKED,
                "Blocage de la carte"
        );
        events.blocked(savedCard.getId(), savedCard.getUserId());

        return cardMapper.toResponse(savedCard);
    }


    @Override
    public CardResponse unblockCard(UUID id) {

        Card card = lockCard(id);

        if (card.getStatus() != CardStatus.BLOCKED) {
            throw new ConflictException(
                    "Seule une carte bloquée peut être débloquée"
            );
        }

        if (isExpired(card)) {
            throw new ConflictException(
                    "Impossible de débloquer une carte expirée"
            );
        }

        UserClient.Eligibility eligibility;
        try {
            eligibility = users.eligibility(card.getUserId(), serviceTokens.bearer());
        } catch (FeignException | RestClientException | IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Controle du compte indisponible", ex);
        }
        if (!eligibility.eligible()) {
            throw new BusinessRuleException("Le compte utilisateur n'est pas eligible");
        }
        requireWallet(card);

        card.setStatus(CardStatus.ACTIVE);

        Card savedCard = cardRepository.save(card);

        saveHistory(
                savedCard.getId(),
                CardStatus.ACTIVE,
                "Déblocage de la carte"
        );

        return cardMapper.toResponse(savedCard);
    }


    @Override
    public CardResponse updateLimit(
            UUID id,
            CardLimitRequest request) {

        Card card = lockCard(id);

        if (card.getStatus() == CardStatus.TERMINATED) {
            throw new ConflictException(
                    "Impossible de modifier une carte résiliée"
            );
        }

        if (used(card, request.limitPeriod(), null).compareTo(request.spendingLimit()) > 0)
            throw new BusinessRuleException("Le plafond est inferieur aux depenses et reservations en cours");

        card.setSpendingLimit(request.spendingLimit());
        card.setLimitPeriod(request.limitPeriod());

        Card savedCard = cardRepository.save(card);

        return cardMapper.toResponse(savedCard);
    }


    @Override
    public void validatePayment(
            UUID id,
            CardPaymentValidationRequest request) {

        Card card = cardRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Carte introuvable : " + id));

        if (card.getStatus() != CardStatus.ACTIVE) {
            throw new BusinessRuleException(
                    "La carte n'est pas active"
            );
        }

        if (isExpired(card)) {
            throw new BusinessRuleException(
                    "La carte est expirée"
            );
        }

        requireWallet(card);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        CardSpend existing = spends.findByPaymentId(request.paymentId()).orElse(null);
        if (existing != null) {
            if (!existing.getCardId().equals(id) || existing.getAmount().compareTo(request.amount()) != 0)
                throw new ConflictException("Identifiant de paiement deja utilise pour une autre carte ou un autre montant");
            if (existing.getStatus() == CardSpend.Status.COMPLETED) return;
            if (existing.getStatus() == CardSpend.Status.RELEASED)
                throw new ConflictException("Reservation de carte deja liberee");
        }
        java.math.BigDecimal used = used(card, card.getLimitPeriod(), request.paymentId());
        if (used.add(request.amount()).compareTo(card.getSpendingLimit()) > 0)
            throw new BusinessRuleException("Le plafond cumule de la carte est depasse");
        if (existing == null) spends.save(new CardSpend(request.paymentId(), id, request.amount(), now));
        else existing.reserve(now);
    }


    private Card findCard(UUID id) {

        return cardRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Carte introuvable : " + id
                        )
                );
    }

    private Card lockCard(UUID id) {
        return cardRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Carte introuvable : " + id));
    }

    private void requireWallet(Card card) {
        try {
            var wallet = wallets.eligibility(card.getWalletId(), serviceTokens.bearer());
            if (wallet == null || !wallet.eligible() || !card.getUserId().equals(wallet.userId()))
                throw new BusinessRuleException("Le portefeuille n'est pas eligible");
        } catch (FeignException | RestClientException | IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Controle du portefeuille indisponible", ex);
        }
    }

    private java.math.BigDecimal used(Card card, tn.esprit.card.enums.LimitPeriod period, UUID exclude) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime start = period == tn.esprit.card.enums.LimitPeriod.DAILY
                ? now.toLocalDate().atStartOfDay() : now.toLocalDate().withDayOfMonth(1).atStartOfDay();
        return spends.findByCardId(card.getId()).stream()
                .filter(s -> !s.getPaymentId().equals(exclude))
                .filter(s -> !s.getCreatedAt().isBefore(start))
                .filter(s -> s.getStatus() != CardSpend.Status.RELEASED)
                .map(CardSpend::getAmount).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
    }

    @Override
    public void terminate(UUID id) {
        Card card = lockCard(id);
        if (card.getStatus() == CardStatus.TERMINATED) return;
        if (spends.existsByCardIdAndStatus(id, CardSpend.Status.RESERVED))
            throw new ConflictException("Des autorisations de paiement sont encore en cours");
        card.setStatus(CardStatus.TERMINATED);
        cardRepository.save(card);
        saveHistory(id, CardStatus.TERMINATED, "Resiliation definitive par le titulaire");
        events.blocked(id, card.getUserId());
    }

    private tn.esprit.card.entity.UserProvisioningFence provisioning(UUID userId) {
        return provisioning.lock(userId).orElseGet(() -> provisioning.saveAndFlush(
                new tn.esprit.card.entity.UserProvisioningFence(userId)));
    }

    @Override
    public void prepareUserClosure(UUID userId) {
        var fence = provisioning(userId);
        if (cardRepository.findByUserId(userId).stream().anyMatch(c -> c.getStatus() != CardStatus.TERMINATED))
            throw new ConflictException("Resiliez toutes les cartes avant de fermer le compte");
        fence.setClosing(true);
    }

    @Override
    public void releaseUserClosure(UUID userId) { provisioning(userId).setClosing(false); }

    @Override @Transactional(readOnly = true)
    public boolean hasWalletObligations(UUID walletId) {
        return cardRepository.findByWalletId(walletId).stream().anyMatch(c ->
                c.getStatus() != CardStatus.TERMINATED || spends.existsByCardIdAndStatus(c.getId(), CardSpend.Status.RESERVED));
    }

    private tn.esprit.card.entity.WalletProvisioningFence walletFence(UUID walletId) {
        return walletProvisioning.lock(walletId).orElseGet(() -> walletProvisioning.saveAndFlush(
                new tn.esprit.card.entity.WalletProvisioningFence(walletId)));
    }

    @Override
    public void prepareWalletClosure(UUID walletId) {
        var fence = walletFence(walletId);
        if (hasWalletObligations(walletId))
            throw new ConflictException("Resiliez les cartes associees et resolvez leurs autorisations avant cloture");
        fence.setClosing(true);
    }

    @Override @Transactional(readOnly = true)
    public List<CardResponse> getCardsByUser(UUID userId) {
        return cardRepository.findByUserId(userId).stream().map(cardMapper::toResponse).toList();
    }


    private boolean isExpired(Card card) {

        YearMonth expiry = YearMonth.of(
                card.getExpiryYear(),
                card.getExpiryMonth()
        );

        return expiry.isBefore(YearMonth.now());
    }


    private void saveHistory(
            UUID cardId,
            CardStatus status,
            String reason) {

        CardStatusHistory history = new CardStatusHistory();

        history.setCardId(cardId);
        history.setNewStatus(status);
        history.setReason(reason);
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        history.setActor(authentication != null && authentication.getPrincipal() instanceof org.springframework.security.oauth2.jwt.Jwt jwt
                ? jwt.getSubject() : "service:user-service");

        historyRepository.save(history);
    }

    // BLOQUER LES CARTES D'UN UTILISATEUR SUSPENDU
    @Override
    public int blockActiveCardsByUserId(UUID userId) {

        List<UUID> cardIds = cardRepository.findIdsByUserId(userId);

        int blockedCount = 0;

        for (UUID cardId : cardIds) {
            Card card = lockCard(cardId);

            if (card.getStatus() == CardStatus.ACTIVE) {

                card.setStatus(CardStatus.BLOCKED);

                cardRepository.save(card);

                saveHistory(
                        card.getId(),
                        CardStatus.BLOCKED,
                        "Suspension du compte utilisateur"
                );
                events.blocked(card.getId(), card.getUserId());

                blockedCount++;
            }
        }

        return blockedCount;
    }

}
