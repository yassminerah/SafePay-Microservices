# Test du déploiement local — 24 décembre 2026

## Démarrage

La stack a été construite avec `docker compose up --build -d`. Sur ce poste, ce premier démarrage a échoué lors de la publication du port hôte `8761`. Un autre projet Docker utilisait déjà `5672`, `15672` et `3307`. La variante [docker-compose.local-test.yml](../docker-compose.local-test.yml) publie ces services sur d'autres ports, sans changer leurs ports internes :

```powershell
docker compose -f docker-compose.yml -f docker-compose.local-test.yml up -d --no-build
docker compose -f docker-compose.yml -f docker-compose.local-test.yml ps
```

Les 13 conteneurs SafePay sont ensuite passés à l'état `Up`. Les ports utiles sur ce poste sont `4200` (frontend), `8099` (Keycloak), `8888` (Config Server), `18761` (Eureka), `18090` (Gateway), `18086` (User), `18088` (Wallet), `18087` (Payment), `18084` (Card), `8085` (Fraud) et `15673` (RabbitMQ UI). Les ports internes entre conteneurs restent ceux de `docker-compose.yml`.

## Résultats constatés

| Contrôle | Résultat |
|---|---|
| Frontend Nginx `GET /` | `200` |
| Config Server `GET /actuator/health` et `GET /user-service/docker` | `200` ; quatre sources de propriétés pour le profil `docker` |
| Eureka `GET /eureka/apps` | `200` ; Gateway, Payment, Config, Wallet, Fraud, User et Card enregistrés |
| Keycloak découverte OIDC du realm SafePay | `200` |
| Gateway, User, Wallet, Payment, Card et Fraud `/actuator/health` | `200` après démarrage complet |
| RabbitMQ UI | `200` |
| Connexion dans le navigateur via le client public `safepay-frontend` et PKCE S256 | Réussie ; retour sur le frontend et affichage du profil client |
| `/api/users/me` via le proxy frontend, sans JWT / avec JWT client | `401` / `200` ; UUID métier `11111111-1111-1111-1111-111111111111` |
| `/api/admin/users` avec JWT client / admin | `403` / `200` |
| Lecture des portefeuilles, paiements, cartes et alertes via le frontend | `200` après stabilisation de la passerelle |
| Calcul antifraude sur une transaction fictive de 100 TND | `APPROVED`, score `0` |

Les premières requêtes via la Gateway vers Payment, Card et Fraud ont reçu `503` pendant le démarrage. Les délais de la Gateway sont désormais adaptés aux appels des services (5 s, et 15 s pour Payment).

## Corrections et parcours métier validés

Wallet et Payment obtiennent maintenant un JWT `client_credentials` auprès de Keycloak et l'envoient en Bearer à l'endpoint interne protégé de User Service. Le client confidentiel `payment-service` et son rôle `SERVICE` figurent dans l'export du realm. Sur ce déploiement, le realm déjà importé a aussi été mis à jour dans Keycloak.

Fraud Service valide la signature et l'émetteur du JWT, exige le rôle `FRAUD_ANALYST` sur toutes ses routes `/api/admin/fraud/**` et utilise le `sub` du jeton pour `reviewedBy`. L'en-tête `X-User-Id` n'est plus requis.

| Contrôle après correction | Résultat |
|---|---|
| Création d'un portefeuille TND via Wallet Service | `201`, portefeuille `d9f90264-cac8-4615-9692-30cdcdf5d40b` |
| Création d'un portefeuille EUR via le frontend et la Gateway | `201`, portefeuille `d64972cf-d012-4c59-a81d-3d1b64ba60b7` |
| Alimentation de 2 TND et transfert de 1 TND via les services | Paiement `COMPLETED`, soldes source/destination 1 TND chacun |
| Transfert de 0,50 TND via le frontend et la Gateway | `201`, paiement `COMPLETED` |
| Soldes après les deux transferts de démonstration | Source `0,50` TND ; destination `1,50` TND |
| `GET /api/admin/fraud/alerts` sans JWT / avec JWT `CLIENT` / avec JWT analyste | `401` / `403` / `200` |
| Décision analyste avec Bearer seul | `RESOLVED` ; `reviewedBy` égale le `sub` du JWT |

Vérification finale : les 13 conteneurs sont en état `running` ; la configuration Compose est valide ; les endpoints frontend, Config Server, Eureka, Gateway, User, Wallet, Payment et Card répondent `200`. Les tests Wallet Maven passent et les 4 tests Fraud passent sur l'image Docker finale.

Ces transferts sont des opérations de démonstration entre portefeuilles locaux. Aucun réseau bancaire externe n'a été sollicité. Les conteneurs SafePay restent en fonctionnement pour les essais.

## Alignement avec le rapport technique

La dernière version de Payment, Gateway et du frontend a été reconstruite et redéployée sans changement de ports. Après stabilisation d'Eureka, un test navigateur et API avec de vrais jetons Keycloak a vérifié les rôles CLIENT, ADMIN et FRAUD_ANALYST. Le client peut accéder à ses cartes ; l'admin ne peut pas y accéder ; le client ne peut pas consulter les alertes et l'analyste le peut. Sans JWT, `/api/cards`, `/api/payments` et `/api/admin/fraud/alerts` répondent `401`.

Le parcours complet a validé un transfert de 1 TND (`201 COMPLETED`), le rejeu avec la même `Idempotency-Key` (même paiement, aucun second débit), un transfert suspect de 5 500 TND (`202 PENDING_REVIEW`), puis une décision analyste avec le seul Bearer JWT (`RESOLVED`, `reviewedBy` égal au `sub` du jeton). Le paiement est passé à `REJECTED` sans débit. Le blocage et le déblocage de carte ont rendu `BLOCKED`, puis `ACTIVE`.

Une panne contrôlée de Fraud Service a produit le fallback Gateway `503` avec `degraded: true`. Après redémarrage, la même route a retrouvé `200`. Les 13 conteneurs sont restés en état `running` en fin de test. Frontend, Config Server, Eureka, découverte OIDC Keycloak et Gateway ont répondu `200` ; les trois routes protégées ci-dessus ont répondu `401` sans jeton. Le premier appel Payment après son redéploiement avait reçu `503` car Eureka n'avait pas encore actualisé l'instance ; le parcours a réussi après enregistrement.

Voir [l'état d'alignement](alignement_rapport.md) pour les autres scénarios et les limites du prototype.
