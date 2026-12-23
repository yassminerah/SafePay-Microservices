package tn.esprit.wallet.controllers;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.wallet.dto.*;
import tn.esprit.wallet.services.WalletService;

@RestController @RequestMapping("/api/wallets") @Tag(name = "Wallets")
public class WalletController {
    private final WalletService wallets;
    public WalletController(WalletService wallets) { this.wallets = wallets; }
    @PostMapping @Operation(summary = "Create a wallet") @ApiResponse(responseCode = "201", description = "Wallet created")
    public ResponseEntity<WalletResponse> create(@Valid @RequestBody CreateWalletRequest request) {
        WalletResponse response = WalletResponse.from(wallets.create(request.userId(), request.currency()));
        return ResponseEntity.created(URI.create("/api/wallets/" + response.id())).body(response);
    }
    @GetMapping("/me") @Operation(summary = "List wallets for a simulated user ID")
    public ResponseEntity<List<WalletResponse>> mine(@RequestParam UUID userId) {
        return ResponseEntity.ok(wallets.getByUser(userId).stream().map(WalletResponse::from).toList());
    }
    @GetMapping("/{id}/balance") @Operation(summary = "Read a wallet balance")
    public ResponseEntity<BalanceResponse> balance(@PathVariable UUID id) {
        return ResponseEntity.ok(BalanceResponse.from(wallets.get(id)));
    }
    @PostMapping("/{id}/top-up") @Operation(summary = "Simulate a wallet top-up")
    public ResponseEntity<WalletResponse> topUp(@PathVariable UUID id, @Valid @RequestBody TopUpRequest request) {
        return ResponseEntity.ok(WalletResponse.from(wallets.topUp(id, request.operationId(), request.amount())));
    }
}
