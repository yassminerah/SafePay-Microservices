package tn.esprit.gateway;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Catalogue centralise des API REST publiques exposees par l'API Gateway.
 * Les routes /internal/** sont volontairement absentes (jamais exposees publiquement).
 */
@RestController
@RequestMapping("/api/gateway")
public class ApiCatalogController {

    public record RouteDescriptor(
            String id,
            String service,
            String pathPattern,
            String targetUri,
            String circuitBreaker,
            String fallbackUri,
            List<String> endpoints
    ) {}

    @GetMapping("/routes")
    public List<RouteDescriptor> routes() {
        return List.of(
                new RouteDescriptor(
                        "user-service",
                        "MS1 - User Service",
                        "/api/users/**",
                        "lb://user-service",
                        "userCircuitBreaker",
                        "/fallback/users",
                        List.of("POST /api/users", "GET /api/users/me", "PATCH /api/users/me", "GET /api/users/ping")
                ),
                new RouteDescriptor(
                        "user-admin-service",
                        "MS1 - User Service (Admin)",
                        "/api/admin/users/**",
                        "lb://user-service",
                        "userCircuitBreaker",
                        "/fallback/users",
                        List.of("GET /api/admin/users", "PATCH /api/admin/users/{id}/status", "PATCH /api/admin/users/{id}/kyc")
                ),
                new RouteDescriptor(
                        "wallet-service",
                        "MS2 - Wallet Service",
                        "/api/wallets/**",
                        "lb://wallet-service",
                        "walletCircuitBreaker",
                        "/fallback/wallets",
                        List.of("POST /api/wallets", "GET /api/wallets/me", "GET /api/wallets/{id}/balance", "POST /api/wallets/{id}/top-up", "GET /api/wallets/{id}/transactions")
                ),
                new RouteDescriptor(
                        "wallet-admin-service",
                        "MS2 - Wallet Service (Admin)",
                        "/api/admin/wallets/**",
                        "lb://wallet-service",
                        "walletCircuitBreaker",
                        "/fallback/wallets",
                        List.of("GET /api/admin/wallets", "PATCH /api/admin/wallets/{id}/block", "PATCH /api/admin/wallets/{id}/unblock", "DELETE /api/admin/wallets/{id}")
                ),
                new RouteDescriptor(
                        "payment-service",
                        "MS3 - Payment Service",
                        "/api/payments/**",
                        "lb://payment-service",
                        "paymentCircuitBreaker",
                        "/fallback/payments",
                        List.of("POST /api/payments", "GET /api/payments", "GET /api/payments/{id}", "GET /api/payments/{id}/history", "POST /api/payments/{id}/retry", "POST /api/payments/{id}/cancel", "GET /api/payments/{id}/receipt")
                ),
                new RouteDescriptor(
                        "transfer-service",
                        "MS3 - Payment Service (Transfers)",
                        "/api/transfers/**",
                        "lb://payment-service",
                        "paymentCircuitBreaker",
                        "/fallback/transfers",
                        List.of("POST /api/transfers")
                ),
                new RouteDescriptor(
                        "card-service",
                        "MS4 - Card Service",
                        "/api/cards/**",
                        "lb://card",
                        "cardCircuitBreaker",
                        "/fallback/cards",
                        List.of("POST /api/cards", "GET /api/cards", "GET /api/cards/{id}", "PATCH /api/cards/{id}/block", "PATCH /api/cards/{id}/unblock", "PUT /api/cards/{id}/limit")
                ),
                new RouteDescriptor(
                        "card-admin-service",
                        "MS4 - Card Service (Admin)",
                        "/api/admin/cards/**",
                        "lb://card",
                        "cardCircuitBreaker",
                        "/fallback/cards",
                        List.of("GET /api/admin/cards", "PATCH /api/admin/cards/{id}/block", "DELETE /api/admin/cards/{id}")
                ),
                new RouteDescriptor(
                        "fraud-service",
                        "MS5 - Fraud Detection Service",
                        "/api/admin/fraud/**",
                        "lb://fraud-service",
                        "fraudCircuitBreaker",
                        "/fallback/fraud",
                        List.of("GET /api/admin/fraud/checks/{id}", "GET /api/admin/fraud/alerts", "GET /api/admin/fraud/alerts/{id}", "PATCH /api/admin/fraud/alerts/{id}/decision")
                ),
                new RouteDescriptor(
                        "fraud-client-service", "MS5 - Fraud Detection Service (Client)",
                        "/api/fraud/**", "lb://fraud-service", "fraudCircuitBreaker",
                        "/fallback/fraud", List.of("GET /api/fraud/alerts/me")
                )
        );
    }
}
