package tn.esprit.configserver.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;

/** Collecte privee : ne change ni le JWT ni les permissions des API metier. */
@Configuration
public class MonitoringSecurity {
    @Bean @Order(-10)
    SecurityFilterChain metricsSecurity(HttpSecurity http, @Value("${METRICS_PASSWORD:}") String password) throws Exception {
        http.securityMatcher("/actuator/prometheus")
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authenticationManager(auth -> {
                if (!password.isBlank() && "safepay-metrics".equals(auth.getName()) &&
                        MessageDigest.isEqual(password.getBytes(StandardCharsets.UTF_8),
                                String.valueOf(auth.getCredentials()).getBytes(StandardCharsets.UTF_8)))
                    return new UsernamePasswordAuthenticationToken(auth.getPrincipal(), null,
                            List.of(new SimpleGrantedAuthority("METRICS")));
                throw new BadCredentialsException("Acces aux metriques refuse");
            })
            .authorizeHttpRequests(a -> a.anyRequest().authenticated())
            .httpBasic(Customizer.withDefaults());
        return http.build();
    }
}
