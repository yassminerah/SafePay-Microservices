package tn.esprit.payment.security;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.payment.client.UserClient;

@Component
public class CurrentUser {
    private final UserClient users;

    public CurrentUser(UserClient users) { this.users = users; }

    public UUID id(Jwt jwt) {
        return users.me("Bearer " + jwt.getTokenValue()).id();
    }

    public void requireOwner(UUID ownerId, Jwt jwt) {
        if (!id(jwt).equals(ownerId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ressource d'un autre utilisateur");
    }
}
