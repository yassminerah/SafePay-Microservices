package com.safepay.user.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI userServiceOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("SafePay - User Service (MS1)")
                .description("Profil, KYC, role et etat du compte. Authentification geree par Keycloak.")
                .version("1.0.0"));
    }
}
