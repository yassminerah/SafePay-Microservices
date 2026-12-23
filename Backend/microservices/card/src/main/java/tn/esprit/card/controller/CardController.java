package tn.esprit.card.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import tn.esprit.card.dto.CardRequest;
import tn.esprit.card.dto.CardResponse;
import tn.esprit.card.dto.CardLimitRequest;
import tn.esprit.card.dto.CardPaymentValidationRequest;

import tn.esprit.card.service.CardService;

import java.util.List;
import java.util.UUID;

@RestController
public class CardController {

    private final CardService cardService;

    public CardController(CardService cardService) {
        this.cardService = cardService;
    }

    // 1. CREER UNE CARTE
    @PostMapping("/api/cards")
    public ResponseEntity<CardResponse> createCard(
            @Valid @RequestBody CardRequest request) {

        CardResponse response = cardService.createCard(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // 2. LISTER LES CARTES
    @GetMapping("/api/cards")
    public ResponseEntity<List<CardResponse>> getAllCards() {

        return ResponseEntity.ok(cardService.getAllCards());
    }

    // 3. CONSULTER UNE CARTE
    @GetMapping("/api/cards/{id}")
    public ResponseEntity<CardResponse> getCardById(
            @PathVariable UUID id) {

        return ResponseEntity.ok(cardService.getCardById(id));
    }

    // 4. BLOQUER UNE CARTE
    @PatchMapping("/api/cards/{id}/block")
    public ResponseEntity<CardResponse> blockCard(
            @PathVariable UUID id) {

        return ResponseEntity.ok(cardService.blockCard(id));
    }

    // 5. DEBLOQUER UNE CARTE
    @PatchMapping("/api/cards/{id}/unblock")
    public ResponseEntity<CardResponse> unblockCard(
            @PathVariable UUID id) {

        return ResponseEntity.ok(cardService.unblockCard(id));
    }

    // 6. MODIFIER LE PLAFOND
    @PutMapping("/api/cards/{id}/limit")
    public ResponseEntity<CardResponse> updateLimit(
            @PathVariable UUID id,
            @Valid @RequestBody CardLimitRequest request) {

        return ResponseEntity.ok(
                cardService.updateLimit(id, request)
        );
    }

    // 7. VALIDER UN PAIEMENT
    @PostMapping("/internal/cards/{id}/validate-payment")
    public ResponseEntity<Void> validatePayment(
            @PathVariable UUID id,
            @Valid @RequestBody CardPaymentValidationRequest request) {

        cardService.validatePayment(id, request);

        return ResponseEntity.ok().build();
    }
}
