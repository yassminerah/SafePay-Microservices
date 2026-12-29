package com.safepay.user.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.safepay.user.entity.User;

public interface UserRepository extends JpaRepository<User, UUID> {
    long countByAccountStatus(com.safepay.user.entity.AccountStatus status);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query("update User u set u.keycloakId = :subject where u.id = :id and u.keycloakId is null")
    int linkKeycloakIfAbsent(@org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("subject") String subject);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    boolean existsByKeycloakId(String keycloakId);

    Optional<User> findByKeycloakId(String keycloakId);

    Optional<User> findByEmailIgnoreCase(String email);
}
