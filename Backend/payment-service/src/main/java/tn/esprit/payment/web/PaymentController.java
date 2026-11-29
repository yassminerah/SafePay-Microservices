package tn.esprit.payment.web;

import tn.esprit.payment.domain.PaymentStatus;
import tn.esprit.payment.dto.PaymentRequest;
import tn.esprit.payment.dto.PaymentResponse;
import tn.esprit.payment.dto.PaymentStatusHistoryResponse;
import tn.esprit.payment.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/** CRUD des paiements, exposé via la Gateway sous /api/payments. */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService service;

    /** Affiché par /hello pour identifier l'instance qui répond (test du load balancing). */
    @Value("${server.port}")
    private String port;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @GetMapping("/hello")
    public String sayHello() {
        return "Hello Im payment service! (instance port " + port + ")";
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> create(@Valid @RequestBody PaymentRequest request) {
        PaymentResponse created = PaymentResponse.from(service.create(request));
        return ResponseEntity.created(URI.create("/api/payments/" + created.id())).body(created);
    }

    @GetMapping
    public List<PaymentResponse> list(@RequestParam(required = false) UUID userId,
                                      @RequestParam(required = false) PaymentStatus status) {
        return service.list(userId, status).stream().map(PaymentResponse::from).toList();
    }

    @GetMapping("/{id:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}")
    public PaymentResponse get(@PathVariable UUID id) {
        return PaymentResponse.from(service.get(id));
    }

    @GetMapping("/{id}/history")
    public List<PaymentStatusHistoryResponse> history(@PathVariable UUID id) {
        return service.history(id).stream().map(PaymentStatusHistoryResponse::from).toList();
    }

    @PutMapping("/{id}")
    public PaymentResponse update(@PathVariable UUID id, @Valid @RequestBody PaymentRequest request) {
        return PaymentResponse.from(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
