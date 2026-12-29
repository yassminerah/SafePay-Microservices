package com.safepay.user.config;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.safepay.user.entity.AccountStatus;
import com.safepay.user.entity.KycStatus;
import com.safepay.user.entity.Role;
import com.safepay.user.entity.User;
import com.safepay.user.repository.UserRepository;

/**
 * Jeu de demonstration avec des identifiants stables. Une base existante reste intacte.
 * Desactivable avec safepay.seed.enabled=false.
 */
@Configuration
public class DataSeeder {

    public static final UUID CLIENT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    public static final UUID ADMIN_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    public static final UUID ANALYST_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    public static final UUID RECEIVER_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Bean
    CommandLineRunner seedUsers(UserRepository repository,
                                @Value("${safepay.seed.enabled:true}") boolean enabled) {
        return args -> {
            if (!enabled || repository.count() > 0) {
                return;
            }
            repository.save(build(CLIENT_ID, "Yassmine", "Rahmouni", "client@safepay.tn", "+21620111111",
                    Role.CLIENT, KycStatus.VERIFIED));
            repository.save(build(ADMIN_ID, "Admin", "SafePay", "admin@safepay.tn", "+21620222222",
                    Role.ADMIN, KycStatus.VERIFIED));
            repository.save(build(ANALYST_ID, "Analyste", "Fraude", "analyste@safepay.tn", "+21620333333",
                    Role.FRAUD_ANALYST, KycStatus.VERIFIED));
            repository.save(build(RECEIVER_ID, "Destinataire", "SafePay", "receiver@safepay.tn", "+21620444444",
                    Role.CLIENT, KycStatus.VERIFIED));
        };
    }

    private User build(UUID id, String firstName, String lastName, String email, String phone,
                       Role role, KycStatus kyc) {
        User u = new User();
        u.setId(id);
        u.setFirstName(firstName);
        u.setLastName(lastName);
        u.setEmail(email);
        u.setPhoneNumber(phone);
        u.setRole(role);
        u.setKycStatus(kyc);
        u.setAccountStatus(AccountStatus.ACTIVE);
        return u;
    }
}
