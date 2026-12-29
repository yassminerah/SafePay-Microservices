package tn.esprit.wallet.controllers;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tn.esprit.wallet.dto.WalletTransactionResponse;
import tn.esprit.wallet.services.WalletTransactionService;
import tn.esprit.wallet.services.WalletService;
import tn.esprit.wallet.security.CurrentUser;

@RestController @RequestMapping("/api/wallets") @Tag(name = "Wallet transactions")
public class WalletTransactionController {
    private final WalletTransactionService transactions;
    private final WalletService wallets;
    private final CurrentUser currentUser;
    public WalletTransactionController(WalletTransactionService transactions, WalletService wallets,
            CurrentUser currentUser) {
        this.transactions = transactions;
        this.wallets = wallets;
        this.currentUser = currentUser;
    }
    @GetMapping("/{id}/transactions") @Operation(summary = "Read paged wallet history")
    public ResponseEntity<Page<WalletTransactionResponse>> history(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        currentUser.requireOwner(wallets.get(id).getUserId(), jwt);
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("Invalid page or size");
        return ResponseEntity.ok(transactions.history(id, PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "createdAt", "id"))).map(WalletTransactionResponse::from));
    }
}
