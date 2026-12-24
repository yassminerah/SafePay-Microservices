package tn.esprit.payment.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.domain.PaymentType;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.dto.PaymentResponse;
import tn.esprit.payment.service.PaymentOrchestrator;

import java.net.URI;

/**
 * Endpoint dedie aux transferts entre portefeuilles (rapport technique 4.7).
 * Route par la Gateway : /api/transfers/**
 */
@RestController
@RequestMapping("/api/transfers")
@Tag(name = "Transferts", description = "Creation de transferts entre portefeuilles avec controles User, Fraud et Wallet")
public class TransferController {

    private final PaymentOrchestrator orchestrator;

    public TransferController(PaymentOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    @Operation(summary = "Demander un transfert entre deux portefeuilles")
    @ApiResponse(responseCode = "201", description = "Transfert execute")
    @ApiResponse(responseCode = "202", description = "Transfert en attente (revue fraude ou Wallet injoignable)")
    @ApiResponse(responseCode = "400", description = "Donnees invalides")
    @ApiResponse(responseCode = "409", description = "Conflit d'idempotence")
    @ApiResponse(responseCode = "422", description = "Regle metier refusee")
    @PostMapping
    public ResponseEntity<PaymentResponse> createTransfer(@Valid @RequestBody PaymentRequest request) {
        PaymentRequest transferRequest = new PaymentRequest(
                request.userId(),
                request.sourceWalletId(),
                request.destinationWalletId(),
                request.cardId(),
                PaymentType.TRANSFER,
                request.amount(),
                request.currency(),
                request.status(),
                request.fraudCheckId(),
                request.idempotencyKey(),
                request.failureReason()
        );
        PaymentResponse created = PaymentResponse.from(orchestrator.create(transferRequest));
        URI location = URI.create("/api/payments/" + created.id());
        if (created.status() == PaymentStatus.PENDING || created.status() == PaymentStatus.PENDING_REVIEW) {
            return ResponseEntity.accepted().location(location).body(created);
        }
        return ResponseEntity.created(location).body(created);
    }
}
