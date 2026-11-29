package tn.esprit.payment.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI paymentServiceOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("SafePay - Payment Service (MS3)")
                .description("CRUD des paiements et transferts, et historique des statuts (PaymentStatusHistory).")
                .version("1.0.0"));
    }
}