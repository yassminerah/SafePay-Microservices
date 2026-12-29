package com.safepay.user.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.safepay.user.dto.CreateUserRequest;
import com.safepay.user.dto.UpdateProfileRequest;
import com.safepay.user.dto.UserResponse;
import com.safepay.user.service.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * API publique du client (routee par la Gateway : /api/users/**).
 * L'utilisateur courant vient du JWT Keycloak (sub = keycloakId) : on ne peut agir que sur son propre profil.
 */
@RestController
@RequestMapping("/api/users")
@Tag(name = "Utilisateurs", description = "Profil du client connecte (JWT Keycloak)")
@SecurityRequirement(name = "bearer-jwt")
public class UserController {

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @Operation(summary = "Creer le profil metier de l'utilisateur connecte (role CLIENT, KYC PENDING)",
            description = "Hors contrats du rapport : permet de tester sans seed. keycloakId = sub du jeton.")
    @ApiResponse(responseCode = "201", description = "Profil cree")
    @ApiResponse(responseCode = "400", description = "Donnees invalides")
    @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide")
    @ApiResponse(responseCode = "409", description = "Email ou compte Keycloak deja utilise")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateUserRequest request) {
        String tokenEmail = jwt.getClaimAsString("email");
        if (tokenEmail == null || !tokenEmail.equalsIgnoreCase(request.email().trim())) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'adresse e-mail doit correspondre au compte Keycloak");
        }
        return service.register(request, jwt.getSubject());
    }

    @Operation(summary = "Consulter mon profil")
    @ApiResponse(responseCode = "200", description = "Profil trouve")
    @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide")
    @ApiResponse(responseCode = "403", description = "Role CLIENT requis")
    @ApiResponse(responseCode = "404", description = "Aucun profil lie a ce compte")
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return UserResponse.from(service.resolveCurrent(jwt.getSubject(), jwt.getClaimAsString("email")));
    }

    @Operation(summary = "Modifier mon profil (prenom, nom, email, telephone)")
    @ApiResponse(responseCode = "200", description = "Profil modifie")
    @ApiResponse(responseCode = "400", description = "Donnees invalides")
    @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide")
    @ApiResponse(responseCode = "403", description = "Role CLIENT requis")
    @ApiResponse(responseCode = "409", description = "Email deja utilise")
    @PatchMapping("/me")
    public UserResponse updateMe(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
        if (request.email() != null && (jwt.getClaimAsString("email") == null
                || !request.email().trim().equalsIgnoreCase(jwt.getClaimAsString("email"))))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'adresse e-mail doit correspondre au compte Keycloak ; actualisez votre connexion apres un changement");
        var current = service.resolveCurrent(jwt.getSubject(), jwt.getClaimAsString("email"));
        return service.updateProfile(current.getId(), request);
    }
}
