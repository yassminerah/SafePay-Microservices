# MS5 - Fraud Detection Service (port 8085, nom Eureka : fraud-service)

Evalue le risque d'une transaction avant tout debit, conserve les motifs et gere les alertes (rapport 4.9, figure 10).
Entites : `FraudCheck` (id, paymentId, userId, amount, riskScore, verdict, rulesTriggered JSON, checkedAt)
et `FraudAlert` (id, fraudCheckId, alertType, status, decision, reason, reviewedBy, reviewedAt, createdAt).
Enums : FraudVerdict (APPROVED/SUSPICIOUS/REJECTED), AlertStatus (OPEN/UNDER_REVIEW/RESOLVED), ReviewDecision (APPROVED/REJECTED).

## Lancer
Executer `FraudServiceApplication` (Eureka sur :8761 optionnel pour Swagger).
- Swagger UI : http://localhost:8085/swagger-ui.html
- Console H2 : http://localhost:8085/h2-console (JDBC URL `jdbc:h2:mem:db_fraud`, user `sa`)
- PostgreSQL (rapport 4.2) : creer la base `db_fraud` puis lancer avec `-Dspring.profiles.active=postgres`
  (parametres dans `application-postgres.properties`). Par defaut : H2 en memoire, comme User.

## Regles de detection (modifiables dans application.properties)
| Regle | Condition | Poids |
|---|---|---|
| AMOUNT_HIGH | montant >= 5000 | 40 |
| AMOUNT_VERY_HIGH | montant >= 20000 | 80 |
| HIGH_FREQUENCY | l'utilisateur a deja >= 3 verifications dans les 10 dernieres minutes | 30 |
| FOREIGN_COUNTRY | pays fourni et different de TN | 20 |

Score = somme des poids (max 100). Verdict : score >= 80 -> REJECTED ; >= 40 -> SUSPICIOUS (alerte OPEN creee) ; sinon APPROVED.

## Endpoints (contrats du rapport)
| Methode | Endpoint | Codes |
|---|---|---|
| POST | /internal/fraud/checks | 200, 400, 409 |
| GET | /api/admin/fraud/checks/{id} | 200, 404 |
| GET | /api/admin/fraud/alerts[?status=OPEN] | 200, 400 |
| GET | /api/admin/fraud/alerts/{id} | 200, 404 |
| PATCH | /api/admin/fraud/alerts/{id}/decision | 200, 400, 401, 404, 409 |

Temporaire : avant Keycloak, la decision de l'analyste est identifiee par l'en-tete `X-User-Id` (absent -> 401).
403 (role FRAUD_ANALYST) et 503 viendront avec Keycloak/JWT. Non implemente : evenements RabbitMQ
(fraud.alert.created, fraud.review.completed) et regle sur l'appareil ; l'appel optionnel a User n'est pas branche.

## Scenario de test dans Swagger
1. `POST /internal/fraud/checks` :
   `{"paymentId":"aaaaaaaa-0000-0000-0000-000000000001","userId":"11111111-1111-1111-1111-111111111111","amount":100,"country":"TN"}`
   -> 200, `APPROVED`, score 0, `rulesTriggered: []`.
2. Meme requete (meme paymentId) -> 409. Montant `-5` ou `paymentId` absent -> 400.
3. Nouveau paymentId (`...0002`), `amount: 6000` -> `SUSPICIOUS`, score 40, `AMOUNT_HIGH`, un `alertId` est renvoye. Copier cet `alertId`.
4. Nouveau paymentId (`...0003`), `amount: 25000` -> `REJECTED`, score 80, `AMOUNT_VERY_HIGH` (pas d'alerte).
5. `amount: 100, country: "FR"` (paymentId `...0004`) -> `APPROVED`, score 20, `FOREIGN_COUNTRY`.
6. Frequence : les verifications 1 a 4 ci-dessus sont du meme utilisateur ; le paiement suivant (`...0005`, montant 100) declenche `HIGH_FREQUENCY` (+30, `APPROVED`) ; avec `amount: 6000` -> score 70, `SUSPICIOUS`.
7. `GET /api/admin/fraud/alerts` -> les alertes OPEN ; `?status=RESOLVED` -> vide ; `?status=XYZ` -> 400.
8. `GET /api/admin/fraud/alerts/{alertId}` -> 200 ; un UUID inconnu -> 404.
9. `GET /api/admin/fraud/checks/{id}` avec l'`id` d'une verification -> 200, contient `alertId` si SUSPICIOUS.
10. `PATCH /api/admin/fraud/alerts/{alertId}/decision`, en-tete `X-User-Id` = `33333333-3333-3333-3333-333333333333`
    (analyste du user-service), corps `{"decision":"APPROVED","reason":"Client connu"}` -> 200, `RESOLVED`.
    Rejouer -> 409 ; sans en-tete -> 401 ; `decision: "MAYBE"` -> 400.
11. Via la Gateway (port 8090, Eureka + Gateway demarres) :
    `GET http://localhost:8090/api/admin/fraud/alerts` -> 200 ;
    `POST http://localhost:8090/internal/fraud/checks` -> 404 (interne, non route).
12. Circuit Breaker : arreter fraud-service puis `GET http://localhost:8090/api/admin/fraud/alerts` -> 503 avec `"degraded": true`.
