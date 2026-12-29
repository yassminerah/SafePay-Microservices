package tn.esprit.payment.web;

import java.util.UUID;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import tn.esprit.payment.repository.PaymentRepository;
import tn.esprit.payment.domain.PaymentStatus;

@RestController
@RequestMapping("/internal/payments")
public class InternalPaymentController {
    private final PaymentRepository payments;
    private final tn.esprit.payment.service.PaymentStateService state;
    private static final List<PaymentStatus> OPEN = List.of(PaymentStatus.PENDING, PaymentStatus.PENDING_REVIEW);
    public record Obligations(boolean pending) {}
    public InternalPaymentController(PaymentRepository payments, tn.esprit.payment.service.PaymentStateService state) {
        this.payments = payments; this.state = state;
    }
    @GetMapping("/wallets/{id}/obligations")
    public Obligations wallet(@PathVariable UUID id) { return new Obligations(payments.hasWalletObligations(id, OPEN)); }
    @GetMapping("/users/{id}/obligations")
    public Obligations user(@PathVariable UUID id) { return new Obligations(payments.existsByUserIdAndStatusIn(id, OPEN)); }
    @PostMapping("/users/{id}/prepare-close")
    public void prepare(@PathVariable UUID id) { state.prepareUserClosure(id); }
    @PostMapping("/users/{id}/release-close")
    public void release(@PathVariable UUID id) { state.releaseUserClosure(id); }
}
