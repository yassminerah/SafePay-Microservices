package com.safepay.user.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.safepay.user.dto.CreateUserRequest;
import com.safepay.user.dto.EligibilityResponse;
import com.safepay.user.dto.UpdateKycRequest;
import com.safepay.user.dto.UpdateProfileRequest;
import com.safepay.user.dto.UpdateStatusRequest;
import com.safepay.user.dto.UserResponse;
import com.safepay.user.entity.AccountStatus;
import com.safepay.user.entity.KycStatus;
import com.safepay.user.entity.Role;
import com.safepay.user.entity.User;
import com.safepay.user.exception.ConflictException;
import com.safepay.user.exception.ResourceNotFoundException;
import com.safepay.user.messaging.UserEvents;
import com.safepay.user.repository.UserRepository;

@Service
@Transactional
public class UserService {

    private final UserRepository repository;
    private final UserEvents events;

    public UserService(UserRepository repository, UserEvents events) {
        this.repository = repository;
        this.events = events;
    }

    /**
     * Cree le profil metier de l'utilisateur authentifie (keycloakId = sub du JWT).
     * Le role est toujours CLIENT : un ADMIN / FRAUD_ANALYST est attribue dans Keycloak, jamais par ce endpoint.
     */
    public UserResponse register(CreateUserRequest req, String keycloakId) {
        String email = normalize(req.email());
        if (repository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Un compte existe deja avec l'email " + email);
        }
        if (repository.existsByKeycloakId(keycloakId)) {
            throw new ConflictException("Un profil existe deja pour cet utilisateur Keycloak");
        }
        User u = new User();
        u.setFirstName(req.firstName().trim());
        u.setLastName(req.lastName().trim());
        u.setEmail(email);
        u.setPhoneNumber(req.phoneNumber());
        u.setKeycloakId(keycloakId);
        u.setRole(Role.CLIENT);
        u.setKycStatus(KycStatus.PENDING);
        u.setAccountStatus(AccountStatus.ACTIVE);
        return UserResponse.from(repository.save(u));
    }

    /**
     * Retrouve l'utilisateur courant a partir du JWT : d'abord par keycloakId (= sub), sinon par email
     * (premier appel : le profil existant est alors lie au compte Keycloak).
     */
    public User resolveCurrent(String keycloakId, String email) {
        if (keycloakId != null) {
            var byKc = repository.findByKeycloakId(keycloakId);
            if (byKc.isPresent()) {
                return byKc.get();
            }
        }
        if (email != null) {
            var byEmail = repository.findByEmailIgnoreCase(email.trim());
            if (byEmail.isPresent()) {
                User u = byEmail.get();
                if (u.getKeycloakId() == null && keycloakId != null) {
                    u.setKeycloakId(keycloakId);
                    repository.save(u);
                }
                if (keycloakId == null || keycloakId.equals(u.getKeycloakId())) {
                    return u;
                }
            }
        }
        throw new ResourceNotFoundException("Aucun profil utilisateur associe a ce compte Keycloak");
    }

    @Transactional(readOnly = true)
    public UserResponse getById(UUID id) {
        return UserResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public List<UserResponse> findAll() {
        return repository.findAll().stream().map(UserResponse::from).toList();
    }

    public UserResponse updateProfile(UUID id, UpdateProfileRequest req) {
        User u = find(id);
        if (req.firstName() != null) {
            u.setFirstName(req.firstName().trim());
        }
        if (req.lastName() != null) {
            u.setLastName(req.lastName().trim());
        }
        if (req.phoneNumber() != null) {
            u.setPhoneNumber(req.phoneNumber());
        }
        if (req.email() != null) {
            String email = normalize(req.email());
            if (repository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
                throw new ConflictException("Email deja utilise par un autre compte : " + email);
            }
            u.setEmail(email);
        }
        return UserResponse.from(repository.save(u));
    }

    /** Regles : un compte CLOSED est definitif ; demander le statut deja en place est un conflit. */
    public UserResponse changeStatus(UUID id, UpdateStatusRequest req) {
        User u = find(id);
        if (u.getAccountStatus() == AccountStatus.CLOSED) {
            throw new ConflictException("Le compte est CLOSED : aucun changement de statut n'est possible");
        }
        if (u.getAccountStatus() == req.status()) {
            throw new ConflictException("Le compte est deja " + req.status());
        }
        AccountStatus previous = u.getAccountStatus();
        u.setAccountStatus(req.status());
        User saved = repository.save(u);
        // Evenements asynchrones (outbox, meme transaction que le changement de statut)
        if (req.status() == AccountStatus.SUSPENDED) {
            events.userSuspended(saved.getId());
        } else if (req.status() == AccountStatus.ACTIVE && previous == AccountStatus.SUSPENDED) {
            events.userReactivated(saved.getId());
        }
        return UserResponse.from(saved);
    }

    public UserResponse changeKyc(UUID id, UpdateKycRequest req) {
        User u = find(id);
        u.setKycStatus(req.kycStatus());
        return UserResponse.from(repository.save(u));
    }

    /** Eligible = compte ACTIVE et KYC VERIFIED. Utilise par Wallet, Payment, Card et Fraud. */
    @Transactional(readOnly = true)
    public EligibilityResponse eligibility(UUID id) {
        User u = find(id);
        boolean active = u.getAccountStatus() == AccountStatus.ACTIVE;
        boolean verified = u.getKycStatus() == KycStatus.VERIFIED;
        String reason;
        if (active && verified) {
            reason = "Utilisateur eligible";
        } else if (!active) {
            reason = "Compte " + u.getAccountStatus();
        } else {
            reason = "KYC " + u.getKycStatus();
        }
        return new EligibilityResponse(u.getId(), active && verified, u.getAccountStatus(),
                u.getKycStatus(), reason);
    }

    private User find(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable : " + id));
    }

    private String normalize(String email) {
        return email.trim().toLowerCase();
    }
}
