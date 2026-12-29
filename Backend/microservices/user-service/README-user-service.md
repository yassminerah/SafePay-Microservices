# MS1 — User Service

User Service écoute sur le port `8086` dans la configuration actuelle. Il gère les profils métier, le KYC et le statut des comptes. Keycloak gère la connexion et émet les JWT.

## Démarrage et données

Dans la stack Docker : `docker compose up -d --build user-service`. Swagger : `http://localhost:8086/swagger-ui.html`. La base de démonstration est H2 ; la console H2 est désactivée dans Docker.

Trois profils métier sont initialisés : client `11111111-1111-1111-1111-111111111111`, administrateur `22222222-2222-2222-2222-222222222222` et analyste fraude `33333333-3333-3333-3333-333333333333`.

## Contrats principaux

| Méthode | Route | Autorisation |
|---|---|---|
| `POST` | `/api/users` | JWT authentifié ; crée le profil du compte connecté |
| `GET`, `PATCH` | `/api/users/me` | JWT du titulaire ; profil lié au `sub` du jeton |
| `GET`, `PATCH` | `/api/admin/users/**` | Rôle `ADMIN` |
| `GET` | `/internal/users/{id}/eligibility` | Rôle de service `SERVICE` |

Les rôles sont lus dans les JWT Keycloak. L'identifiant métier du profil est résolu par User Service ; les autres services utilisent `/api/users/me` avec le JWT du client pour contrôler la propriété des ressources. Les appels internes vers l'éligibilité envoient un JWT obtenu par `client_credentials`.

Les routes `/internal/**` ne sont pas exposées par la Gateway. Sur le déploiement local, la Gateway est publiée sur `18090` par [la variante Compose](../../../docker-compose.local-test.yml), et sur `8090` dans le Compose principal.

Voir [le suivi d'alignement](../../../Documentation/alignement_rapport.md) pour les tests effectués et ceux restant à exécuter.
