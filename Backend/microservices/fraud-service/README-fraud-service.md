# MS5 — Fraud Detection Service

Service FastAPI sur le port `8085` (Eureka : `fraud-service`). Il évalue le risque des transactions, conserve les vérifications et gère les alertes dans PostgreSQL.

## Démarrage

Depuis la racine du projet :

```powershell
docker compose up -d --build fraud-service
```

Swagger UI : `http://localhost:8085/swagger-ui.html`. Sur le déploiement local testé, la Gateway est accessible par le frontend à `http://127.0.0.1:4200` ; voir [le rapport de déploiement](../../../Documentation/test_deploiement_local.md).

## API

| Méthode | Route | Fonction |
|---|---|---|
| `POST` | `/internal/fraud/checks` | Évaluer une transaction |
| `GET` | `/api/admin/fraud/checks/{id}` | Lire une vérification |
| `GET` | `/api/admin/fraud/alerts?status=OPEN` | Lister les alertes |
| `GET` | `/api/admin/fraud/alerts/{id}` | Lire une alerte |
| `PATCH` | `/api/admin/fraud/alerts/{id}/decision` | Enregistrer une décision |

Toutes les routes `/api/admin/fraud/**` exigent `Authorization: Bearer <JWT>` avec le rôle `FRAUD_ANALYST` dans `resource_access.user-service.roles`. Le service vérifie la signature RS256, l'émetteur et l'expiration via les clés publiques Keycloak. Les variables `KEYCLOAK_ISSUER` et `KEYCLOAK_JWKS_URL` sont configurées dans `docker-compose.yml`.

`POST /internal/fraud/checks` exige un Bearer de service avec le rôle `SERVICE`. La vérification obligatoire auprès de User Service utilise le compte de service `fraud-service`. Si ce contrôle ne répond pas, Fraud retourne `503` et aucun verdict positif n'est émis.

Pour une décision, `reviewedBy` est dérivé du `sub` du JWT ; `X-User-Id` n'est pas utilisé. Sans jeton : `401` ; sans rôle : `403` ; clés Keycloak indisponibles : `503`.

Exemple de corps de décision : `{"decision":"APPROVED","reason":"Client connu"}`. Une alerte déjà résolue renvoie `409`.

Les événements RabbitMQ `fraud.alert.created` et `fraud.review.completed` sont enregistrés dans l'outbox et publiés vers RabbitMQ. Le service consomme `payment.completed`, `payment.failed`, `payment.rejected` et `payment.cancelled`. Les résultats terminaux sont idempotents par `paymentId`. Les messages impossibles à traiter sont conservés dans `safepay.fraud.payment-events.dead` pour examen et rejeu contrôlé.

Le contexte du contrôle (devise, pays, appareil, portefeuille destinataire) est conservé séparément dans `fraud_contexts`. Un même `paymentId` et les mêmes données renvoient le verdict déjà enregistré ; des données différentes renvoient `409`. Les décisions d'analyste sont historisées dans `fraud_decision_history`.

## Tests

```powershell
$tests=(Resolve-Path 'Backend/microservices/fraud-service/tests').Path
docker run --rm -e PYTHONPATH=/app --mount "type=bind,source=$tests,target=/app/tests,readonly" yassminerah/safepay-fraud-service:1.0 pytest -q /app/tests
```
