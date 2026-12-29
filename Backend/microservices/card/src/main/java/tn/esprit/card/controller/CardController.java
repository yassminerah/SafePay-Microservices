package tn.esprit.card.controller;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tn.esprit.card.dto.*;
import tn.esprit.card.security.CurrentUser;
import tn.esprit.card.service.CardService;

@RestController
public class CardController {
    private final CardService cards;
    private final CurrentUser currentUser;

    public CardController(CardService cards, CurrentUser currentUser) {
        this.cards = cards;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/cards")
    public ResponseEntity<CardResponse> createCard(@Valid @RequestBody CardRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        currentUser.requireOwner(request.userId(), jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(cards.createCard(request));
    }

    @GetMapping("/api/cards")
    public List<CardResponse> getAllCards(@AuthenticationPrincipal Jwt jwt) {
        UUID owner = currentUser.id(jwt);
        return cards.getCardsByUser(owner);
    }

    @GetMapping("/api/cards/{id}")
    public CardResponse getCardById(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        CardResponse card = cards.getCardById(id);
        currentUser.requireOwner(card.userId(), jwt);
        return card;
    }

    @PatchMapping("/api/cards/{id}/block")
    public CardResponse blockCard(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        currentUser.requireOwner(cards.getCardById(id).userId(), jwt);
        return cards.blockCard(id);
    }

    @PatchMapping("/api/cards/{id}/unblock")
    public CardResponse unblockCard(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        currentUser.requireOwner(cards.getCardById(id).userId(), jwt);
        return cards.unblockCard(id);
    }

    @PutMapping("/api/cards/{id}/limit")
    public CardResponse updateLimit(@PathVariable UUID id, @Valid @RequestBody CardLimitRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        currentUser.requireOwner(cards.getCardById(id).userId(), jwt);
        return cards.updateLimit(id, request);
    }

    @GetMapping("/internal/cards/{id}")
    public CardResponse internalCard(@PathVariable UUID id) {
        return cards.getCardById(id);
    }

    @DeleteMapping("/api/cards/{id}")
    public ResponseEntity<Void> terminate(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        currentUser.requireOwner(cards.getCardById(id).userId(), jwt);
        cards.terminate(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/internal/cards/users/{id}/prepare-close")
    public void prepareClosure(@PathVariable UUID id) { cards.prepareUserClosure(id); }
    @PostMapping("/internal/cards/users/{id}/release-close")
    public void releaseClosure(@PathVariable UUID id) { cards.releaseUserClosure(id); }
    public record Obligations(boolean pending) {}
    @GetMapping("/internal/cards/wallets/{id}/obligations")
    public Obligations obligations(@PathVariable UUID id) { return new Obligations(cards.hasWalletObligations(id)); }
    @PostMapping("/internal/cards/wallets/{id}/prepare-close")
    public void prepareWallet(@PathVariable UUID id) { cards.prepareWalletClosure(id); }

    @PostMapping("/internal/cards/{id}/validate-payment")
    public ResponseEntity<Void> validatePayment(@PathVariable UUID id,
            @Valid @RequestBody CardPaymentValidationRequest request) {
        cards.validatePayment(id, request);
        return ResponseEntity.ok().build();
    }
}
