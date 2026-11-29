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
import com.safepay.user.repository.UserRepository;

@Service
@Transactional
public class UserService {

    private final UserRepository repository;

    public UserService(UserRepository repository) {
        this.repository = repository;
    }

    public UserResponse create(CreateUserRequest req) {
        String email = normalize(req.email());
        if (repository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Un compte existe deja avec l'email " + email);
        }
        if (req.keycloakId() != null && repository.existsByKeycloakId(req.keycloakId())) {
            throw new ConflictException("keycloakId deja utilise");
        }
        User u = new User();
        u.setFirstName(req.firstName().trim());
        u.setLastName(req.lastName().trim());
        u.setEmail(email);
        u.setPhoneNumber(req.phoneNumber());
        u.setKeycloakId(req.keycloakId());
        u.setRole(req.role() != null ? req.role() : Role.CLIENT);
        u.setKycStatus(KycStatus.PENDING);
        u.setAccountStatus(AccountStatus.ACTIVE);
        return UserResponse.from(repository.save(u));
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
        u.setAccountStatus(req.status());
        return UserResponse.from(repository.save(u));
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
