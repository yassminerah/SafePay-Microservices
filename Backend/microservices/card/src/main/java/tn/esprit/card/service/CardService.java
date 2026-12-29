
package tn.esprit.card.service;

import tn.esprit.card.dto.CardRequest;
import tn.esprit.card.dto.CardResponse;
import tn.esprit.card.dto.CardLimitRequest;
import tn.esprit.card.dto.CardPaymentValidationRequest;

import java.util.List;
import java.util.UUID;

public interface CardService {
    void terminate(UUID id);
    void prepareUserClosure(UUID userId);
    void releaseUserClosure(UUID userId);
    boolean hasWalletObligations(UUID walletId);
    void prepareWalletClosure(UUID walletId);
    List<CardResponse> getCardsByUser(UUID userId);

    // Créer une carte virtuelle
    CardResponse createCard(CardRequest request);

    // Lister les cartes
    List<CardResponse> getAllCards();

    // Consulter une carte par son ID
    CardResponse getCardById(UUID id);

    // Bloquer une carte
    CardResponse blockCard(UUID id);

    // Débloquer une carte
    CardResponse unblockCard(UUID id);

    // Modifier le plafond d'une carte
    CardResponse updateLimit(UUID id, CardLimitRequest request);

    // Vérifier si un paiement est autorisé
    void validatePayment(
            UUID id,
            CardPaymentValidationRequest request
    );

    // Bloquer les cartes actives d'un utilisateur suspendu
    int blockActiveCardsByUserId(UUID userId);

}
