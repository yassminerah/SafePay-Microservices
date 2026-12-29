package com.safepay.user.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.safepay.user.dto.UserResponse;
import com.safepay.user.entity.User;
import com.safepay.user.repository.UserRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Reprise hors HTTP d'un export admin local, avant le jeu de demonstration. */
@Component
@Order(-1000)
public class UserSnapshotImport implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(UserSnapshotImport.class);
    private final UserRepository users;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final String filename;

    public UserSnapshotImport(UserRepository users, ObjectMapper json, TransactionTemplate tx,
                              @Value("${safepay.migration.file:}") String filename) {
        this.users = users;
        this.json = json;
        this.tx = tx;
        this.filename = filename;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (filename.isBlank()) return;
        Path path = Path.of(filename);
        if (!Files.isRegularFile(path)) throw new IllegalStateException("Export User introuvable");
        List<UserResponse> rows = json.readValue(path.toFile(), new TypeReference<>() {});
        if (rows.isEmpty()) throw new IllegalStateException("Export User vide");
        tx.executeWithoutResult(status -> {
            if (users.count() > 0) {
                boolean identical = users.count() == rows.size() && rows.stream().allMatch(row ->
                        users.findById(row.id()).map(UserResponse::from).filter(row::equals).isPresent());
                if (!identical) throw new IllegalStateException("Base User non vide et differente de l'export");
                return;
            }
            for (UserResponse row : rows) {
                Objects.requireNonNull(row.id());
                Objects.requireNonNull(row.email());
                Objects.requireNonNull(row.createdAt());
                User user = new User();
                user.setId(row.id());
                user.setKeycloakId(row.keycloakId());
                user.setFirstName(row.firstName());
                user.setLastName(row.lastName());
                user.setEmail(row.email());
                user.setPhoneNumber(row.phoneNumber());
                user.setRole(Objects.requireNonNull(row.role()));
                user.setKycStatus(Objects.requireNonNull(row.kycStatus()));
                user.setAccountStatus(Objects.requireNonNull(row.accountStatus()));
                user.setCreatedAt(row.createdAt());
                users.save(user);
            }
            users.flush();
        });
        log.info("Export User verifie et repris : {} profils", rows.size());
    }
}
