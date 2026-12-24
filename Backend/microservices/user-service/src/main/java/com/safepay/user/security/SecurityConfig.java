package com.safepay.user.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * User Service = OAuth2 Resource Server (Atelier Keycloak, rapport 6.3).
 *  /api/users/me, /api/users        -> role CLIENT (ses propres ressources uniquement)
 *  /api/admin/users/**              -> role ADMIN
 *  /internal/**                     -> identite de service (role SERVICE), jamais public
 *  /actuator/**, Swagger, ping      -> libres
 * Sans jeton valide : 401. Jeton valide mais role insuffisant : 403.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Nom du client Keycloak dont on lit les roles (resource_access.<client>.roles). */
    private static final String CLIENT_ID = "user-service";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(h -> h.frameOptions(f -> f.sameOrigin())) // console H2
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/**").permitAll()
                .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                .requestMatchers("/h2-console/**").permitAll()
                .requestMatchers("/api/users/ping").permitAll()
                .requestMatchers("/api/admin/users/**").hasRole("ADMIN")
                .requestMatchers("/internal/**").hasRole("SERVICE")
                .requestMatchers(HttpMethod.POST, "/api/users").authenticated()
                .requestMatchers("/api/users/me").hasAnyRole("CLIENT", "ADMIN", "FRAUD_ANALYST")
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter())));
        return http.build();
    }

    /** Transforme les roles Keycloak (realm_access + resource_access.user-service) en ROLE_xxx. */
    @Bean
    Converter<Jwt, AbstractAuthenticationToken> jwtConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::extractRoles);
        return converter;
    }

    @SuppressWarnings("unchecked")
    static Collection<GrantedAuthority> extractRoles(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        Object realm = jwt.getClaim("realm_access");
        if (realm instanceof Map<?, ?> m && m.get("roles") instanceof Collection<?> roles) {
            roles.forEach(r -> authorities.add(role(String.valueOf(r))));
        }
        Object resources = jwt.getClaim("resource_access");
        if (resources instanceof Map<?, ?> m && m.get(CLIENT_ID) instanceof Map<?, ?> client
                && client.get("roles") instanceof Collection<?> roles) {
            roles.forEach(r -> authorities.add(role(String.valueOf(r))));
        }
        return authorities;
    }

    private static GrantedAuthority role(String name) {
        return new SimpleGrantedAuthority("ROLE_" + name.toUpperCase());
    }
}
