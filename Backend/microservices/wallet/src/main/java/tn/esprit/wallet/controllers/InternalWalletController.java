package tn.esprit.wallet.controllers;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.wallet.dto.*;
import tn.esprit.wallet.services.WalletService;

@RestController @RequestMapping("/internal/wallets") @Tag(name = "Internal wallet operations")
public class InternalWalletController {
    private final WalletService wallets;
    public InternalWalletController(WalletService wallets) { this.wallets = wallets; }
    @PostMapping("/transfers") @Operation(summary = "Transfer between wallets")
    public ResponseEntity<TransferResponse> transfer(@Valid @RequestBody TransferRequest request) {
        return ResponseEntity.ok(wallets.transfer(request.sourceWalletId(), request.targetWalletId(),
                request.operationId(), request.amount()));
    }
    @GetMapping("/{id}/eligibility") @Operation(summary = "Check wallet transaction eligibility")
    public ResponseEntity<WalletEligibilityResponse> eligibility(@PathVariable UUID id) {
        return ResponseEntity.ok(WalletEligibilityResponse.from(wallets.get(id)));
    }
    @PatchMapping("/{id}/block") @Operation(summary = "Block a wallet")
    public ResponseEntity<WalletResponse> block(@PathVariable UUID id) {
        return ResponseEntity.ok(WalletResponse.from(wallets.block(id)));
    }
    @PatchMapping("/{id}/unblock") @Operation(summary = "Reactivate a wallet")
    public ResponseEntity<WalletResponse> unblock(@PathVariable UUID id) {
        return ResponseEntity.ok(WalletResponse.from(wallets.unblock(id)));
    }
}
