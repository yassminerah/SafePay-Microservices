package com.safepay.user.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.safepay.user.entity.AccountStatus;
import com.safepay.user.entity.KycStatus;
import com.safepay.user.entity.Role;
import com.safepay.user.entity.User;

public record UserResponse(
        UUID id,
        String keycloakId,
        String firstName,
        String lastName,
        String email,
        String phoneNumber,
        Role role,
        KycStatus kycStatus,
        AccountStatus accountStatus,
        LocalDateTime createdAt) {

    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getKeycloakId(), u.getFirstName(), u.getLastName(),
                u.getEmail(), u.getPhoneNumber(), u.getRole(), u.getKycStatus(),
                u.getAccountStatus(), u.getCreatedAt());
    }
}
