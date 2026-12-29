package tn.esprit.gateway;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.node.ObjectNode;

@RestController
@Hidden
public class SwaggerCatalog {
    private static final String AUTH = "Keycloak";
    private static final String HELP = "Dans Authorize, collez le jeton d’accès Keycloak sans le préfixe Bearer.";
    private static final Map<String, String> SERVICES = Map.of(
            "user", "user-service", "wallet", "wallet-service", "payment", "payment-service",
            "card", "card", "fraud", "fraud-service");
    private final LoadBalancerClient discovery;
    private final ApiCatalogController catalog;
    private final RestClient docs;

    public SwaggerCatalog(LoadBalancerClient discovery, ApiCatalogController catalog) {
        this.discovery = discovery;
        this.catalog = catalog;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.docs = RestClient.builder().requestFactory(factory).build();
    }

    @Bean
    OpenAPI gatewayApi() {
        return new OpenAPI().info(new Info().title("SafePay · Gateway").version("1.0").description(HELP))
                .servers(List.of(new Server().url("/").description("SafePay Gateway")))
                .schemaRequirement(AUTH, new SecurityScheme().type(SecurityScheme.Type.HTTP)
                        .scheme("bearer").bearerFormat("JWT"))
                .addSecurityItem(new SecurityRequirement().addList(AUTH));
    }

    @GetMapping("/v3/api-docs/services/{name}")
    public ObjectNode definition(@PathVariable String name) {
        String service = SERVICES.get(name);
        if (service == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var instance = discovery.choose(service);
        if (instance == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        ObjectNode spec;
        try {
            spec = docs.get().uri(instance.getUri().resolve("/v3/api-docs")).retrieve().body(ObjectNode.class);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Documentation indisponible", ex);
        }
        if (spec == null || !(spec.get("paths") instanceof ObjectNode paths)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Document OpenAPI invalide");
        }
        var prefixes = catalog.routes().stream()
                .filter(route -> route.targetUri().equals("lb://" + service))
                .map(route -> route.pathPattern().replace("/**", "")).toList();
        for (String path : List.copyOf(paths.propertyNames())) {
            if (prefixes.stream().noneMatch(prefix -> path.equals(prefix) || path.startsWith(prefix + "/"))) {
                paths.remove(path);
                continue;
            }
            ObjectNode item = (ObjectNode) paths.get(path);
            item.remove("servers");
            for (var entry : item.properties()) {
                if (entry.getValue() instanceof ObjectNode operation) {
                    operation.remove("servers");
                    operation.remove("security");
                    // FastAPI déclare aussi Authorization comme paramètre sur /alerts/me.
                    if (operation.get("parameters") instanceof tools.jackson.databind.node.ArrayNode params) {
                        params.removeIf(p -> "header".equals(p.path("in").asString())
                                && "authorization".equalsIgnoreCase(p.path("name").asString()));
                    }
                }
            }
        }
        spec.putArray("servers").addObject().put("url", "/").put("description", "SafePay Gateway");
        spec.withObjectProperty("components").putObject("securitySchemes").putObject(AUTH)
                .put("type", "http").put("scheme", "bearer").put("bearerFormat", "JWT").put("description", HELP);
        spec.putArray("security").addObject().putArray(AUTH);
        spec.withObjectProperty("info").put("description", HELP);
        return spec;
    }
}
