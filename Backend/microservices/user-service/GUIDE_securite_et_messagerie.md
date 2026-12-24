# User Service - Sync / Async / Keycloak (selon le rapport technique)

## Ce qui est implemente (uniquement ce que le rapport prevoit pour MS1 User)
| Sujet | Rapport | Implementation |
|---|---|---|
| Synchrone | User = fournisseur : `GET /internal/users/{id}/eligibility` (200/404) consomme par Wallet, Payment, Card, Fraud | Endpoint existant, maintenant protege : identite de service (role `SERVICE`). Aucun Feign sortant : le rapport ne prevoit aucun appel de User vers un autre MS |
| Asynchrone | User publie `user.suspended` et `user.reactivated` ; outbox transactionnel ; `eventId` ; persistant | `messaging/` : `UserEvents` (ecrit dans l'outbox dans la meme transaction que `PATCH /api/admin/users/{id}/status`), `OutboxPublisher` (@Scheduled, RabbitTemplate, publisher confirms) |
| Securite | Keycloak OIDC/JWT ; `/api/users/me`=CLIENT ; `/api/admin/users/**`=ADMIN ; `/internal/**`=service ; mots de passe dans Keycloak | `security/SecurityConfig` (resource server, `@EnableMethodSecurity`, roles Keycloak -> `ROLE_*`) ; `X-User-Id` supprime : l'utilisateur courant = `sub` du JWT (lie par email au premier appel pour les comptes seedes) |

Regles d'evenements : passage a SUSPENDED -> `user.suspended` ; SUSPENDED -> ACTIVE -> `user.reactivated` ; CLOSED -> aucun evenement (non prevu par le rapport).

**Point equipe a harmoniser** : Wallet ecoute l'exchange `user.events`, Card ecoute `safepay.events`. En attendant, User publie le meme message (meme `eventId`) sur les deux (`safepay.events.exchanges`). Payload : `{eventId, userId, type, occurredAt}`.

Non touche : Gateway (elle transmet deja l'en-tete Authorization ; User valide lui-meme le JWT), autres microservices.
`POST /api/users` n'est pas dans les contrats du rapport : conserve pour les tests, protege (JWT requis, role force a CLIENT, keycloakId = sub).

## Demarrage
1. RabbitMQ : `docker compose up -d` dans `Backend/` (compose.yaml existant ; user `wallet` / `wallet-dev`).
2. Keycloak : `docker compose up -d` dans `user-service/keycloak/` -> http://localhost:8099 (admin/admin), realm **SafePay** importe automatiquement.
3. Discovery (8761) puis user-service (8086). Recharger Maven (nouvelles dependances).

Comptes Keycloak (realm SafePay, client `user-service`, secret `user-service-secret`) :
client@safepay.tn / client123 (CLIENT) - admin@safepay.tn / admin123 (ADMIN) - analyste@safepay.tn / analyste123 (FRAUD_ANALYST)
Identite de service : client `wallet-service`, secret `wallet-service-secret` (role SERVICE).
(Si vous creez le realm a la main : client `user-service` Client authentication ON, Standard flow, Direct access grants, Service accounts ; roles client CLIENT/ADMIN/FRAUD_ANALYST/SERVICE ; mapper "client roles" vers `resource_access.user-service.roles` dans le jeton.)

## Scenario de test (PowerShell, `curl.exe`)
```powershell
# Jetons
$c = (curl.exe -s -X POST http://localhost:8099/realms/SafePay/protocol/openid-connect/token -d "grant_type=password&client_id=user-service&client_secret=user-service-secret&username=client@safepay.tn&password=client123" | ConvertFrom-Json).access_token
$a = (curl.exe -s -X POST http://localhost:8099/realms/SafePay/protocol/openid-connect/token -d "grant_type=password&client_id=user-service&client_secret=user-service-secret&username=admin@safepay.tn&password=admin123" | ConvertFrom-Json).access_token
$s = (curl.exe -s -X POST http://localhost:8099/realms/SafePay/protocol/openid-connect/token -d "grant_type=client_credentials&client_id=wallet-service&client_secret=wallet-service-secret" | ConvertFrom-Json).access_token
```
| # | Requete | Attendu |
|---|---|---|
| 1 | `curl.exe -i http://localhost:8086/api/users/me` | 401 |
| 2 | `curl.exe -i -H "Authorization: Bearer $c" http://localhost:8086/api/users/me` | 200 profil Yassmine (1er appel : lie keycloakId) |
| 3 | `curl.exe -i -X PATCH -H "Authorization: Bearer $c" -H "Content-Type: application/json" -d '{\"phoneNumber\":\"+21620999999\"}' http://localhost:8086/api/users/me` | 200 |
| 4 | `curl.exe -i -H "Authorization: Bearer $c" http://localhost:8086/api/admin/users` | 403 |
| 5 | `curl.exe -i -H "Authorization: Bearer $a" http://localhost:8086/api/admin/users` | 200 |
| 6 | `curl.exe -i -H "Authorization: Bearer $c" http://localhost:8086/internal/users/11111111-1111-1111-1111-111111111111/eligibility` | 403 |
| 7 | idem avec `$s` | 200 `eligible:true` |
| 8 | idem avec `$s` et id `99999999-9999-9999-9999-999999999999` | 404 |
| 9 | Suspendre : `curl.exe -i -X PATCH -H "Authorization: Bearer $a" -H "Content-Type: application/json" -d '{\"status\":\"SUSPENDED\"}' http://localhost:8086/api/admin/users/11111111-1111-1111-1111-111111111111/status` | 200 ; log `Evenement ... (user.suspended) publie` |
| 10 | Rabbit UI http://localhost:15672 (wallet / wallet-dev) -> Queues : `wallet.user.status` recoit 1 message (queue creee par Wallet ; si le Wallet n'a jamais demarre, la queue n'existe pas et le message est perdu cote broker - demarrer Wallet une fois avant) | 1 Ready |
| 11 | Eligibilite ($s) apres suspension | `eligible:false`, reason "Compte SUSPENDED" |
| 12 | Reactiver (`ACTIVE`) | 200 ; evenement `user.reactivated` |
| 13 | Re-suspendre un compte deja SUSPENDED | 409 |
| 14 | Arreter RabbitMQ, suspendre un autre compte | API repond 200 ; logs "Publication impossible" ; relancer RabbitMQ -> l'evenement part tout seul (outbox) |

Swagger : http://localhost:8086/swagger-ui.html -> bouton **Authorize** -> coller le jeton (sans "Bearer").
Console H2 : table `USER_OUTBOX` (colonne SENT_AT renseignee une fois confirme).

## Pousser sur la branche user
```
git checkout user
git add Backend/microservices/user-service
git commit -m "user-service: Keycloak, outbox RabbitMQ, endpoint interne securise"
git push origin user
```
