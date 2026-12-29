package tn.esprit.card.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.card.dto.*;
import tn.esprit.card.service.CardService;

/** Operations administratives explicites, toujours soumises aux regles metier Card. */
@RestController
@RequestMapping("/api/admin/cards")
public class AdminCardController {
    private final CardService cards;
    public AdminCardController(CardService cards) { this.cards = cards; }
    @GetMapping public List<CardResponse> list() { return cards.getAllCards(); }
    @GetMapping("/{id}") public CardResponse get(@PathVariable UUID id) { return cards.getCardById(id); }
    @PatchMapping("/{id}/block") public CardResponse block(@PathVariable UUID id) { return cards.blockCard(id); }
    @PatchMapping("/{id}/unblock") public CardResponse unblock(@PathVariable UUID id) { return cards.unblockCard(id); }
    @PutMapping("/{id}/limit") public CardResponse limit(@PathVariable UUID id, @Valid @RequestBody CardLimitRequest request) {
        return cards.updateLimit(id, request);
    }
    @DeleteMapping("/{id}") public ResponseEntity<Void> terminate(@PathVariable UUID id) {
        cards.terminate(id); return ResponseEntity.noContent().build();
    }
}
