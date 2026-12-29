package com.safepay.user.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.safepay.user.dto.UpdateKycRequest;
import com.safepay.user.dto.UpdateStatusRequest;
import com.safepay.user.dto.UserResponse;
import com.safepay.user.service.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * API administrateur (routee par la Gateway : /api/admin/users/**).
 * Reserve au role ADMIN (401 sans jeton, 403 sinon) - voir SecurityConfig.
 */
@RestController
@RequestMapping("/api/admin/users")
@Tag(name = "Administration des utilisateurs", description = "Gestion des comptes et du KYC (role ADMIN)")
@SecurityRequirement(name = "bearer-jwt")
public class AdminUserController {

    private final UserService service;

    public AdminUserController(UserService service) {
        this.service = service;
    }

    @Operation(summary = "Lister tous les utilisateurs")
    @GetMapping
    public List<UserResponse> list() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public UserResponse get(@PathVariable UUID id) { return service.getById(id); }

    @org.springframework.web.bind.annotation.DeleteMapping("/{id}")
    public org.springframework.http.ResponseEntity<Void> close(@PathVariable UUID id,
            @org.springframework.security.core.annotation.AuthenticationPrincipal org.springframework.security.oauth2.jwt.Jwt jwt) {
        service.close(id, "Bearer " + jwt.getTokenValue());
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    @Operation(summary = "Suspendre, reactiver ou cloturer un compte")
    @ApiResponse(responseCode = "200", description = "Statut modifie")
    @ApiResponse(responseCode = "400", description = "Statut invalide")
    @ApiResponse(responseCode = "403", description = "Role ADMIN requis")
    @ApiResponse(responseCode = "404", description = "Utilisateur introuvable")
    @ApiResponse(responseCode = "409", description = "Compte CLOSED ou statut deja en place")
    @PatchMapping("/{id}/status")
    public UserResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody UpdateStatusRequest request,
            @org.springframework.security.core.annotation.AuthenticationPrincipal org.springframework.security.oauth2.jwt.Jwt jwt) {
        return service.changeStatus(id, request, "Bearer " + jwt.getTokenValue());
    }

    @Operation(summary = "Modifier le statut KYC (PENDING, VERIFIED, REJECTED)")
    @ApiResponse(responseCode = "200", description = "KYC modifie")
    @ApiResponse(responseCode = "400", description = "Statut KYC invalide")
    @ApiResponse(responseCode = "404", description = "Utilisateur introuvable")
    @PatchMapping("/{id}/kyc")
    public UserResponse changeKyc(@PathVariable UUID id, @Valid @RequestBody UpdateKycRequest request) {
        return service.changeKyc(id, request);
    }
}
