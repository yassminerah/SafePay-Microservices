package com.safepay.user.config;

import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.safepay.user.dto.UserResponse;
import com.safepay.user.entity.*;
import com.safepay.user.repository.UserRepository;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {"spring.cloud.config.enabled=false", "spring.config.import="})
@ActiveProfiles("test")
@TestExecutionListeners(listeners = DependencyInjectionTestExecutionListener.class,
        mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class UserSnapshotImportTest {
    @Autowired UserRepository users;
    @Autowired ObjectMapper json;
    @Autowired TransactionTemplate tx;
    @TempDir Path directory;

    @Test
    void importsStableIdentifiersAndRejectsConflictingReplay() throws Exception {
        users.deleteAll();
        var original = new UserResponse(UUID.randomUUID(), UUID.randomUUID().toString(), "Test", "Migration",
                "migration@example.test", "+21600000000", Role.CLIENT, KycStatus.VERIFIED,
                AccountStatus.SUSPENDED, LocalDateTime.of(2026, 1, 2, 12, 30, 0));
        Path snapshot = directory.resolve("users.json");
        json.writeValue(snapshot.toFile(), List.of(original));
        var importer = new UserSnapshotImport(users, json, tx, snapshot.toString());
        importer.run(null);
        assertThat(UserResponse.from(users.findById(original.id()).orElseThrow())).isEqualTo(original);
        importer.run(null);
        assertThat(users.count()).isEqualTo(1);
        var changed = users.findById(original.id()).orElseThrow();
        changed.setPhoneNumber("+21611111111");
        users.saveAndFlush(changed);
        assertThatThrownBy(() -> importer.run(null)).isInstanceOf(IllegalStateException.class);
        assertThat(users.findById(original.id()).orElseThrow().getPhoneNumber()).isEqualTo("+21611111111");
    }
}
