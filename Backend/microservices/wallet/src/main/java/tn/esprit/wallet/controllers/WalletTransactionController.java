package tn.esprit.wallet.controllers;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.wallet.dto.WalletTransactionResponse;
import tn.esprit.wallet.services.WalletTransactionService;

@RestController @RequestMapping("/api/wallets") @Tag(name = "Wallet transactions")
public class WalletTransactionController {
    private final WalletTransactionService transactions;
    public WalletTransactionController(WalletTransactionService transactions) { this.transactions = transactions; }
    @GetMapping("/{id}/transactions") @Operation(summary = "Read paged wallet history")
    public ResponseEntity<Page<WalletTransactionResponse>> history(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("Invalid page or size");
        return ResponseEntity.ok(transactions.history(id, PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "createdAt", "id"))).map(WalletTransactionResponse::from));
    }
}
