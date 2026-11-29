package tn.esprit.wallet.config;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
@Configuration
public class SwaggerConfig {
    @Bean OpenAPI walletOpenApi() {
        return new OpenAPI().info(new Info().title("SafePay Wallet Service").version("1.0")
                .description("Local development API. userId is a simulated UUID, not authentication."));
    }
}
