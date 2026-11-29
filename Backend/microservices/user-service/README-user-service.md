# MS1 - User Service (port 8081)

Entite `User` (rapport technique, figure 6) : id (UUID), keycloakId, firstName, lastName, email, phoneNumber,
role (CLIENT / ADMIN / FRAUD_ANALYST), kycStatus (PENDING / VERIFIED / REJECTED),
accountStatus (ACTIVE / SUSPENDED / CLOSED), createdAt. Base H2 en memoire `db_user`, table `users`.

## Lancer
Executer `UserServiceApplication` (Eureka sur :8761 est optionnel pour tester Swagger).
- Swagger UI : http://localhost:8081/swagger-ui.html
- JSON OpenAPI : http://localhost:8081/v3/api-docs
- Console H2 : http://localhost:8081/h2-console (JDBC URL `jdbc:h2:mem:db_user`, user `sa`, mot de passe vide)

## Donnees de test (creees au demarrage)
| Id | Role | Email | KYC |
|---|---|---|---|
| 11111111-1111-1111-1111-111111111111 | CLIENT | client@safepay.tn | VERIFIED |
| 22222222-2222-2222-2222-222222222222 | ADMIN | admin@safepay.tn | VERIFIED |
| 33333333-3333-3333-3333-333333333333 | FRAUD_ANALYST | analyste@safepay.tn | VERIFIED |

## Endpoints (contrats du rapport, 4.5)
| Methode | Endpoint | Codes |
|---|---|---|
| POST | /api/users (inscription) | 201, 400, 409 |
| GET | /api/users/me | 200, 401, 404 |
| PATCH | /api/users/me | 200, 400, 401, 409 |
| GET | /api/admin/users | 200 |
| PATCH | /api/admin/users/{id}/status | 200, 400, 404, 409 |
| PATCH | /api/admin/users/{id}/kyc | 200, 400, 404 |
| GET | /internal/users/{id}/eligibility | 200, 404 |

Temporaire : avant Keycloak, `/api/users/me` identifie l'utilisateur par l'en-tete `X-User-Id`
(absent -> 401). Les codes 403 (role ADMIN) et 503 viendront avec Keycloak/JWT et la resilience.

## Scenario de test dans Swagger
1. `GET /api/admin/users` -> 3 utilisateurs.
2. `POST /api/users` avec un nouvel email -> 201 ; copier l'`id` retourne. Rejouer avec le meme email -> 409 ; email invalide -> 400.
3. `GET /api/users/me` avec `X-User-Id` = id du client de test -> 200 ; sans en-tete -> 401 ; avec un UUID inconnu -> 404.
4. `PATCH /api/users/me` : changer `phoneNumber` -> 200 ; mettre l'email de l'admin -> 409.
5. `GET /internal/users/{id}/eligibility` pour le nouvel utilisateur -> `eligible:false` (KYC PENDING).
6. `PATCH /api/admin/users/{id}/kyc` `{"kycStatus":"VERIFIED"}` -> puis eligibilite -> `eligible:true`.
7. `PATCH /api/admin/users/{id}/status` `{"status":"SUSPENDED"}` -> 200 ; rejouer -> 409 ; eligibilite -> `eligible:false`.
8. `PATCH .../status` `{"status":"CLOSED"}` puis `{"status":"ACTIVE"}` -> 409 (CLOSED est definitif).
9. Via la Gateway (Postman) : `GET http://localhost:8080/api/users/me` avec `X-User-Id` -> 200 ;
   `GET http://localhost:8080/internal/users/{id}/eligibility` -> 404 (interne, non route).
