# Alignement du prototype SafePay avec le rapport technique

Ce document distingue le code présent, les tests exécutés et les scénarios encore à vérifier. Les ports du projet et de la variante locale sont inchangés.

Les ports `8081`, `8082`, `8083` et `8180` indiqués dans le rapport pour User, Wallet, Payment et Keycloak désignent la cible documentaire. L'implémentation actuelle utilise respectivement `8086`, `8088`, `8087` et `8099`. Aucun port n'a été modifié dans ce chantier ; le rapport devra reprendre les valeurs réelles.

| Exigence du rapport | État du projet |
|---|---|
| Connexion OIDC du frontend | Code Authorization Code avec PKCE S256, jeton Bearer ajouté aux appels API. Connexion navigateur validée lors du premier déploiement. |
| Validation JWT par la Gateway et les services | Configurations de sécurité ajoutées à la Gateway, Wallet, Payment et Card ; User et Fraud étaient déjà protégés sur leurs routes publiques sensibles. Les ports directs des services appliquent les mêmes règles. |
| Identités pour les appels internes | Clients Keycloak `wallet-service`, `payment-service`, `card-service` et `fraud-service` avec rôle `SERVICE`. Wallet, Payment, Card et Fraud transmettent leur jeton aux API internes protégées. |
| Propriété des ressources | Wallet, Payment et Card résolvent l'UUID métier depuis `/api/users/me` avec le JWT du client ; ils vérifient le propriétaire avant lecture ou mutation. Payment vérifie aussi le propriétaire du portefeuille source ; Card vérifie l'éligibilité User et Wallet avant émission. |
| Fraude avant débit | Un verdict `SUSPICIOUS` conserve le paiement en `PENDING_REVIEW` ; la revue analyste publie `fraud.review.completed`. |
| Idempotence | Payment accepte `Idempotency-Key` en en-tête, tout en gardant le champ JSON pour compatibilité. Un rejeu avec une source, une carte, un type, un montant, une devise ou une destination différente est rejeté. |
| Résilience | Un résultat Wallet incertain laisse le paiement `PENDING` pour reprise. Les événements métier sont publiés par outbox dans plusieurs services. |

## Vérifications exécutées

- Construction des images Docker Wallet, Payment, Card, Fraud et Gateway ; déploiement de ces images sur les mêmes ports.
- Tests Maven Wallet (11 tests) et Gateway passés. Les tests Wallet couvrent notamment le solde insuffisant, l'idempotence, la suspension et l'indisponibilité de User. Les cinq tests Payment passent avec l'agent Mockito, dont le refus d'une source appartenant à autrui, le maintien en revue, le rejet d'un rejeu différent et la reprise après timeout avec le même `operationId`. Le test Card ajouté vérifie le refus d'un portefeuille appartenant à autrui et passe.
- Quatre tests Fraud passés sur l'image Docker qui exige maintenant le rôle `SERVICE` pour l'API interne, y compris l'acceptation d'un JWT `SERVICE`.
- Construction Angular passée après l'ajout de l'en-tête d'idempotence.
- Les dernières images Payment, Gateway et frontend ont été redéployées. Treize conteneurs ont été observés en état `running` après le parcours final. Les appels anonymes à `/api/cards`, `/api/payments` et `/api/admin/fraud/alerts` ont répondu `401`.
- Connexion navigateur avec les comptes client, admin et analyste ; contrôles de rôles `403`/`200` attendus ; transfert `COMPLETED`, rejeu idempotent sans second débit, alerte `PENDING_REVIEW`, décision analyste avec Bearer seul, paiement `REJECTED` sans débit, blocage et déblocage de carte.
- Arrêt contrôlé de Fraud Service : fallback Gateway `503` avec `degraded: true`. Après redémarrage, la route Fraud a répondu `200`.

## Vérifications encore nécessaires

Le solde insuffisant, la suspension d'un portefeuille, la reprise d'une opération de débit incertaine et un doublon RabbitMQ ont été vérifiés en tests de service, mais pas tous sur la stack Docker complète. La panne et la reprise contrôlées ont été validées pour Fraud Service. Les bases H2 de User, Wallet et Payment restent en mémoire : un redémarrage de ces services efface leurs données de démonstration. Ces limites empêchent de qualifier ce prototype de déploiement de production.

Le prototype reste une simulation de paiements et de cartes, sans intégration bancaire réelle.

