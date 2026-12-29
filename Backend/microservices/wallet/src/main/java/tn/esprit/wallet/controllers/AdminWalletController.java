package tn.esprit.wallet.controllers;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tn.esprit.wallet.dto.*;
import tn.esprit.wallet.services.WalletService;

@RestController
@RequestMapping("/api/admin/wallets")
public class AdminWalletController {
    private final WalletService wallets;
    public AdminWalletController(WalletService wallets) { this.wallets = wallets; }
    @GetMapping
    public List<WalletResponse> list() { return wallets.allWallets().stream().map(WalletResponse::from).toList(); }
    @PatchMapping("/{id}/block")
    public WalletResponse block(@PathVariable UUID id, @Valid @RequestBody WalletStatusRequest request,
                                @AuthenticationPrincipal Jwt jwt) {
        return WalletResponse.from(wallets.block(id, "ADMIN", request.reason(), jwt.getSubject()));
    }
    @PatchMapping("/{id}/unblock")
    public WalletResponse unblock(@PathVariable UUID id, @Valid @RequestBody WalletStatusRequest request,
                                  @AuthenticationPrincipal Jwt jwt) {
        return WalletResponse.from(wallets.unblock(id, request.reason(), jwt.getSubject()));
    }
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> close(@PathVariable UUID id, @Valid @RequestBody WalletStatusRequest request,
                                      @AuthenticationPrincipal Jwt jwt) {
        wallets.close(id, request.reason(), jwt.getSubject());
        return ResponseEntity.noContent().build();
    }
    @GetMapping("/{id}/status-history")
    public List<WalletStatusHistoryResponse> history(@PathVariable UUID id) {
        return wallets.statusHistory(id).stream().map(WalletStatusHistoryResponse::from).toList();
    }
}
