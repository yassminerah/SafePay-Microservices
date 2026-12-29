package com.safepay.user.controller;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.safepay.user.dto.EligibilityResponse;
import com.safepay.user.service.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Endpoints INTERNES (appeles par Wallet, Payment, Card, Fraud via OpenFeign).
 * Volontairement non routes par la Gateway : /internal/** n'est jamais expose au client.
 * Communication SYNCHRONE : User est fournisseur ; les appelants s'authentifient avec une identite de service
 * (client credentials Keycloak, role SERVICE).
 */
@RestController
@RequestMapping("/internal/users")
@Tag(name = "Interne", description = "Appels interservices (non exposes par la Gateway)")
@SecurityRequirement(name = "bearer-jwt")
public class InternalUserController {

    private final UserService service;

    public InternalUserController(UserService service) {
        this.service = service;
    }

    @Operation(summary = "Eligibilite d'un utilisateur (compte ACTIVE et KYC VERIFIED)")
    @ApiResponse(responseCode = "200", description = "Eligibilite calculee")
    @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide")
    @ApiResponse(responseCode = "403", description = "Identite de service (role SERVICE) requise")
    @ApiResponse(responseCode = "404", description = "Utilisateur introuvable")
    @GetMapping("/{id}/eligibility")
    public EligibilityResponse eligibility(@PathVariable UUID id) {
        return service.eligibility(id);
    }
}
