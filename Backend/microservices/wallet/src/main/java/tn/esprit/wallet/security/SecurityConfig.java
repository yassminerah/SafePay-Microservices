package tn.esprit.wallet.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        http
                // Désactivation du CSRF pour les API REST
                .csrf(AbstractHttpConfigurer::disable)

                // Autorisation des frames pour la console H2
                .headers(headers -> headers
                        .frameOptions(frame -> frame.sameOrigin())
                )

                // Authentification JWT sans session HTTP Spring Security
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )

                .authorizeHttpRequests(auth -> auth

                        // Swagger et Actuator
                        .requestMatchers(
                                "/actuator/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**"
                        ).permitAll()

                        // Console H2
                        .requestMatchers(
                                "/h2-console",
                                "/h2-console/**"
                        ).permitAll()

                        // Opérations administrateur
                        .requestMatchers(
                                "/api/admin/wallets/**",
                                "/internal/wallets/users/**",
                                "/internal/wallets/*/block",
                                "/internal/wallets/*/unblock"
                        ).hasRole("ADMIN")

                        // Communication entre microservices
                        .requestMatchers("/internal/**")
                        .hasRole("SERVICE")

                        // Opérations client
                        .requestMatchers("/api/**")
                        .hasRole("CLIENT")

                        // Refuser toutes les autres requêtes
                        .anyRequest().denyAll()
                )

                // Validation des tokens JWT Keycloak
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt
                                .jwtAuthenticationConverter(jwtConverter())
                        )
                );

        return http.build();
    }

    @Bean
    Converter<Jwt, AbstractAuthenticationToken> jwtConverter() {

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(
                SecurityConfig::roles
        );

        return converter;
    }

    private static Collection<GrantedAuthority> roles(Jwt jwt) {

        Collection<GrantedAuthority> result = new ArrayList<>();

        // Récupération des rôles du client Keycloak user-service
        Object resources = jwt.getClaim("resource_access");

        if (resources instanceof Map<?, ?> map
                && map.get("user-service") instanceof Map<?, ?> client
                && client.get("roles") instanceof Collection<?> roles) {

            for (Object role : roles) {
                result.add(
                        new SimpleGrantedAuthority("ROLE_" + role)
                );
            }
        }

        // Récupération des rôles du Realm Keycloak
        Object realm = jwt.getClaim("realm_access");

        if (realm instanceof Map<?, ?> map
                && map.get("roles") instanceof Collection<?> roles) {

            for (Object role : roles) {
                result.add(
                        new SimpleGrantedAuthority("ROLE_" + role)
                );
            }
        }

        return result;
    }
}