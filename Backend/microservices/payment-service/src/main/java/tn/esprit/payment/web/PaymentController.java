package tn.esprit.payment.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.dto.PaymentResponse;
import tn.esprit.payment.dto.PaymentStatusHistoryResponse;
import tn.esprit.payment.service.PaymentOrchestrator;
import tn.esprit.payment.service.PaymentService;
import tn.esprit.payment.security.CurrentUser;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * Operations metier des paiements (route par la Gateway : /api/payments/**).
 * Swagger UI : http://localhost:8087/swagger-ui.html
 */
@RestController
@RequestMapping("/api/payments")
@Tag(name = "Paiements", description = "Paiements immuables, transferts, reprise, annulation et historique")
public class PaymentController {

    private final PaymentService service;

    /** Affiche par /hello pour identifier l'instance qui repond (test du load balancing). */
    @Value("${server.port}")
    private String port;

    private final PaymentOrchestrator orchestrator;
    private final CurrentUser currentUser;

    public PaymentController(PaymentService service, PaymentOrchestrator orchestrator, CurrentUser currentUser) {
        this.service = service;
        this.orchestrator = orchestrator;
        this.currentUser = currentUser;
    }

    private void requireOwner(UUID id, Jwt jwt) {
        currentUser.requireOwner(service.get(id).getUserId(), jwt);
    }

    @Operation(summary = "Test de routage : indique le port de l'instance qui repond")
    @ApiResponse(responseCode = "200", description = "Instance joignable")
    @GetMapping("/hello")
    public String sayHello() {
        return "Hello Im payment service! (instance port " + port + ")";
    }

    @Operation(summary = "Creer un paiement ou un transfert (controles User, Card, Wallet et Fraud)")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
            mediaType = "application/json",
            examples = {
                    @ExampleObject(name = "Transfert entre portefeuilles", value = """
                            {
                              "userId": "11111111-1111-1111-1111-111111111111",
                              "sourceWalletId": "22222222-2222-2222-2222-222222222222",
                              "destinationWalletId": "33333333-3333-3333-3333-333333333333",
                              "paymentType": "TRANSFER",
                              "amount": 50.00,
                              "currency": "TND",
                              "country": "TN",
                              "deviceId": "navigateur-client-001"
                            }
                            """),
                    @ExampleObject(name = "Paiement par carte", value = """
                            {
                              "userId": "11111111-1111-1111-1111-111111111111",
                              "destinationWalletId": "33333333-3333-3333-3333-333333333333",
                              "cardId": "44444444-4444-4444-4444-444444444444",
                              "paymentType": "PAYMENT",
                              "amount": 120.50,
                              "currency": "TND",
                              "country": "TN",
                              "deviceId": "navigateur-client-001"
                            }
                            """)
            }))
    @ApiResponse(responseCode = "201", description = "Paiement traite")
    @ApiResponse(responseCode = "202", description = "En attente (revue fraude ou Wallet injoignable)")
    @ApiResponse(responseCode = "400", description = "Donnees invalides (montant <= 0, devise non ISO, champ obligatoire absent)")
    @PostMapping
    public ResponseEntity<PaymentResponse> create(@Valid @RequestBody PaymentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) request = request.withIdempotencyKey(idempotencyKey);
        currentUser.requireOwner(request.userId(), jwt);
        PaymentResponse created = PaymentResponse.from(orchestrator.create(request));
        URI location = URI.create("/api/payments/" + created.id());
        if (created.status() == PaymentStatus.PENDING || created.status() == PaymentStatus.PENDING_REVIEW) {
            return ResponseEntity.accepted().location(location).body(created);
        }
        if (created.status() == PaymentStatus.FAILED || created.status() == PaymentStatus.REJECTED) {
            return ResponseEntity.status(422).location(location).body(created);
        }
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Reprendre un paiement PENDING : relancer Fraud si necessaire, puis le transfert")
    @PostMapping("/{id}/retry")
    public PaymentResponse retry(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        service.get(id);
        return PaymentResponse.from(orchestrator.retry(id));
    }

    @Operation(summary = "Annuler un paiement en attente (PENDING ou PENDING_REVIEW)")
    @ApiResponse(responseCode = "200", description = "Paiement annule")
    @ApiResponse(responseCode = "404", description = "Paiement introuvable")
    @ApiResponse(responseCode = "409", description = "Statut terminal, annulation impossible")
    @PostMapping("/{id}/cancel")
    public ResponseEntity<PaymentResponse> cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        PaymentResponse result = PaymentResponse.from(orchestrator.cancel(id));
        return ResponseEntity.status(result.status() == tn.esprit.payment.domain.PaymentStatus.CANCELLED ? 200 : 409).body(result);
    }

    @Operation(summary = "Recu d'un paiement execute (statut COMPLETED uniquement)")
    @ApiResponse(responseCode = "200", description = "Recu retourne")
    @ApiResponse(responseCode = "404", description = "Paiement introuvable")
    @ApiResponse(responseCode = "409", description = "Paiement non finalise")
    @GetMapping("/{id}/receipt")
    public ResponseEntity<java.util.Map<String, Object>> receipt(@PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        PaymentResponse p = PaymentResponse.from(service.get(id));
        if (p.status() != PaymentStatus.COMPLETED) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "Recu disponible uniquement pour un paiement COMPLETED (statut actuel : " + p.status() + ")");
        }
        java.util.Map<String, Object> receipt = new java.util.LinkedHashMap<>();
        receipt.put("receiptNumber", "RCP-" + p.id().toString().substring(0, 8).toUpperCase());
        receipt.put("paymentId", p.id());
        receipt.put("userId", p.userId());
        receipt.put("paymentType", p.paymentType());
        receipt.put("sourceWalletId", p.sourceWalletId());
        receipt.put("destinationWalletId", p.destinationWalletId());
        receipt.put("amount", p.amount());
        receipt.put("currency", p.currency());
        receipt.put("status", p.status());
        receipt.put("completedAt", p.completedAt());
        return ResponseEntity.ok(receipt);
    }

    @Operation(summary = "Lister les paiements (filtres optionnels : userId, status)")
    @ApiResponse(responseCode = "200", description = "Liste des paiements")
    @ApiResponse(responseCode = "400", description = "Valeur de filtre invalide")
    @GetMapping
    public List<PaymentResponse> list(
            @Parameter(description = "Filtrer par utilisateur (UUID)")
            @RequestParam(required = false) UUID userId,
            @Parameter(description = "Filtrer par statut : PENDING, PENDING_REVIEW, COMPLETED, REJECTED, FAILED, CANCELLED")
            @RequestParam(required = false) PaymentStatus status, @AuthenticationPrincipal Jwt jwt) {
        UUID owner = currentUser.id(jwt);
        if (userId != null && !userId.equals(owner))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        return service.list(owner, status).stream().map(PaymentResponse::from).toList();
    }

    @Operation(summary = "Consulter un paiement par son id")
    @ApiResponse(responseCode = "200", description = "Paiement trouve")
    @ApiResponse(responseCode = "404", description = "Paiement introuvable")
    @GetMapping("/{id:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}")
    public PaymentResponse get(
            @Parameter(description = "Id du paiement (UUID)", required = true) @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        return PaymentResponse.from(service.get(id));
    }

    @Operation(summary = "Historique des changements de statut d'un paiement (PaymentStatusHistory)")
    @ApiResponse(responseCode = "200", description = "Historique, du plus ancien au plus recent")
    @ApiResponse(responseCode = "404", description = "Paiement introuvable")
    @GetMapping("/{id}/history")
    public List<PaymentStatusHistoryResponse> history(
            @Parameter(description = "Id du paiement (UUID)", required = true) @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        return service.history(id).stream().map(PaymentStatusHistoryResponse::from).toList();
    }

}
