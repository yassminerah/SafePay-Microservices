package com.safepay.user.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.safepay.user.dto.CreateUserRequest;
import com.safepay.user.dto.UpdateProfileRequest;
import com.safepay.user.dto.UserResponse;
import com.safepay.user.exception.UnauthorizedException;
import com.safepay.user.service.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * API publique du client (routee par la Gateway : /api/users/**).
 *
 * TEMPORAIRE : en attendant Keycloak, l'utilisateur courant est identifie par l'en-tete X-User-Id
 * (la Gateway l'injectera plus tard a partir du JWT). Sans cet en-tete : 401.
 */
@RestController
@RequestMapping("/api/users")
@Tag(name = "Utilisateurs", description = "Profil du client connecte")
public class UserController {

    private static final String USER_ID_HEADER = "X-User-Id";

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @Operation(summary = "Inscription d'un utilisateur (statut KYC PENDING, compte ACTIVE)")
    @ApiResponse(responseCode = "201", description = "Utilisateur cree")
    @ApiResponse(responseCode = "400", description = "Donnees invalides")
    @ApiResponse(responseCode = "409", description = "Email deja utilise")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody CreateUserRequest request) {
        return service.create(request);
    }

    @Operation(summary = "Consulter mon profil")
    @ApiResponse(responseCode = "200", description = "Profil trouve")
    @ApiResponse(responseCode = "401", description = "En-tete X-User-Id absent")
    @ApiResponse(responseCode = "404", description = "Utilisateur introuvable")
    @GetMapping("/me")
    public UserResponse me(
            @Parameter(description = "Id de l'utilisateur courant (temporaire, avant Keycloak)", required = true)
            @RequestHeader(value = USER_ID_HEADER, required = false) UUID userId) {
        return service.getById(requireUser(userId));
    }

    @Operation(summary = "Modifier mon profil (prenom, nom, email, telephone)")
    @ApiResponse(responseCode = "200", description = "Profil modifie")
    @ApiResponse(responseCode = "400", description = "Donnees invalides")
    @ApiResponse(responseCode = "401", description = "En-tete X-User-Id absent")
    @ApiResponse(responseCode = "409", description = "Email deja utilise")
    @PatchMapping("/me")
    public UserResponse updateMe(
            @Parameter(description = "Id de l'utilisateur courant (temporaire, avant Keycloak)", required = true)
            @RequestHeader(value = USER_ID_HEADER, required = false) UUID userId,
            @Valid @RequestBody UpdateProfileRequest request) {
        return service.updateProfile(requireUser(userId), request);
    }

    private UUID requireUser(UUID userId) {
        if (userId == null) {
            throw new UnauthorizedException("Authentification requise : en-tete " + USER_ID_HEADER + " absent");
        }
        return userId;
    }
}
