package tn.esprit.card.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.esprit.card.dto.CardLimitRequest;
import tn.esprit.card.dto.CardPaymentValidationRequest;
import tn.esprit.card.dto.CardRequest;
import tn.esprit.card.dto.CardResponse;

import tn.esprit.card.entity.Card;
import tn.esprit.card.entity.CardStatusHistory;
import tn.esprit.card.enums.CardStatus;

import tn.esprit.card.exception.BusinessRuleException;
import tn.esprit.card.exception.ConflictException;
import tn.esprit.card.exception.ResourceNotFoundException;

import tn.esprit.card.mapper.CardMapper;
import tn.esprit.card.repository.CardRepository;
import tn.esprit.card.repository.CardStatusHistoryRepository;

import java.security.SecureRandom;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class CardServiceImpl implements CardService {

    private final CardRepository cardRepository;
    private final CardStatusHistoryRepository historyRepository;
    private final CardMapper cardMapper;

    private static final SecureRandom RANDOM = new SecureRandom();

    public CardServiceImpl(
            CardRepository cardRepository,
            CardStatusHistoryRepository historyRepository,
            CardMapper cardMapper) {

        this.cardRepository = cardRepository;
        this.historyRepository = historyRepository;
        this.cardMapper = cardMapper;
    }

    @Override
    public CardResponse createCard(CardRequest request) {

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

        Card card = findCard(id);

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

        return cardMapper.toResponse(savedCard);
    }


    @Override
    public CardResponse unblockCard(UUID id) {

        Card card = findCard(id);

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

        Card card = findCard(id);

        if (card.getStatus() == CardStatus.TERMINATED) {
            throw new ConflictException(
                    "Impossible de modifier une carte résiliée"
            );
        }

        card.setSpendingLimit(request.spendingLimit());
        card.setLimitPeriod(request.limitPeriod());

        Card savedCard = cardRepository.save(card);

        return cardMapper.toResponse(savedCard);
    }


    @Override
    @Transactional(readOnly = true)
    public void validatePayment(
            UUID id,
            CardPaymentValidationRequest request) {

        Card card = findCard(id);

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

        if (request.amount().compareTo(
                card.getSpendingLimit()) > 0) {

            throw new BusinessRuleException(
                    "Le montant dépasse le plafond de la carte"
            );
        }
    }


    private Card findCard(UUID id) {

        return cardRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Carte introuvable : " + id
                        )
                );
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

        historyRepository.save(history);
    }

    // BLOQUER LES CARTES D'UN UTILISATEUR SUSPENDU
    @Override
    public int blockActiveCardsByUserId(UUID userId) {

        List<Card> cards = cardRepository.findByUserId(userId);

        int blockedCount = 0;

        for (Card card : cards) {

            if (card.getStatus() == CardStatus.ACTIVE) {

                card.setStatus(CardStatus.BLOCKED);

                cardRepository.save(card);

                saveHistory(
                        card.getId(),
                        CardStatus.BLOCKED,
                        "Suspension du compte utilisateur"
                );

                blockedCount++;
            }
        }

        return blockedCount;
    }

}
