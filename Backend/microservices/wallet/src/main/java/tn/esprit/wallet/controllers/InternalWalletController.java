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
    @PostMapping("/transfers/{id}/cancel")
    public CancelTransferResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelTransferRequest request) {
        return wallets.cancelTransfer(id, request.sourceWalletId(), request.targetWalletId());
    }
    @GetMapping("/transfers/{id}/outcome")
    public CancelTransferResponse outcome(@PathVariable UUID id, @RequestParam UUID source, @RequestParam UUID target) {
        return wallets.transferOutcome(id, source, target);
    }
    @PostMapping("/users/{id}/prepare-close")
    public void prepareClosure(@PathVariable UUID id) { wallets.prepareUserClosure(id); }
    @PostMapping("/users/{id}/release-close")
    public void releaseClosure(@PathVariable UUID id) { wallets.releaseUserClosure(id); }
    @PostMapping("/transfers") @Operation(summary = "Transfer between wallets")
    public ResponseEntity<TransferResponse> transfer(@Valid @RequestBody TransferRequest request) {
        return ResponseEntity.ok(wallets.transfer(request));
    }
    @GetMapping("/exchange-quote")
    public ExchangeQuote quote(@RequestParam UUID owner, @RequestParam UUID source,
                               @RequestParam UUID target, @RequestParam java.math.BigDecimal amount) {
        return wallets.quote(owner, source, target, amount);
    }
    @GetMapping("/{id}/eligibility") @Operation(summary = "Check wallet transaction eligibility")
    public ResponseEntity<WalletEligibilityResponse> eligibility(@PathVariable UUID id) {
        return ResponseEntity.ok(WalletEligibilityResponse.from(wallets.get(id)));
    }
    @PatchMapping("/{id}/block") @Operation(summary = "Block a wallet")
    public ResponseEntity<WalletResponse> block(@PathVariable UUID id, @Valid @RequestBody WalletStatusRequest request,
            @org.springframework.security.core.annotation.AuthenticationPrincipal org.springframework.security.oauth2.jwt.Jwt jwt) {
        return ResponseEntity.ok(WalletResponse.from(wallets.block(id, "ADMIN", request.reason(), jwt.getSubject())));
    }
    @PatchMapping("/{id}/unblock") @Operation(summary = "Reactivate a wallet")
    public ResponseEntity<WalletResponse> unblock(@PathVariable UUID id, @Valid @RequestBody WalletStatusRequest request,
            @org.springframework.security.core.annotation.AuthenticationPrincipal org.springframework.security.oauth2.jwt.Jwt jwt) {
        return ResponseEntity.ok(WalletResponse.from(wallets.unblock(id, request.reason(), jwt.getSubject())));
    }
}
