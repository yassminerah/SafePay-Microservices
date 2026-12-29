# Audit Fraud et communications — 25 décembre 2026

## Corrections réalisées

- Payment transmet à Fraud `paymentId`, `userId`, montant, devise, pays, identifiant d'appareil et portefeuille destinataire. Le pays et l'appareil sont obligatoires pour les nouvelles requêtes Payment. Les données du contrôle sont enregistrées dans `fraud_contexts` sans modifier la table historique `fraud_checks`.
- Le moteur à règles existant conserve les seuils de score `40` (revue) et `80` (refus). Il tient compte du montant selon la devise, de la fréquence, du pays étranger, d'un nouveau pays ou appareil, d'un montant inhabituel par rapport à au moins trois opérations autorisées et de répétitions vers la même destination. Les seuils EUR/USD sont configurables séparément ; aucun taux de change n'est supposé. Une première utilisation à l'étranger seule reste sous le seuil de revue : cas de faux négatif possible à surveiller.
- L'éligibilité User Service est obligatoire dans Fraud. Si son jeton de service ou le service est indisponible, Fraud répond `503` et ne délivre aucun verdict positif. Payment conserve alors le paiement en `PENDING`, sans débit. `POST /api/payments/{id}/retry` relance Fraud et les contrôles User/Wallet avant exécution.
- Une transaction `SUSPICIOUS` reste `PENDING_REVIEW`. Une décision `REJECTED` la termine sans débit. Après une approbation manuelle, Payment revérifie User, Wallet et Card avant le transfert. L'identifiant du paiement sert d'identifiant d'opération Wallet pour le rejeu. Un événement Wallet ne peut terminer un paiement sans `fraudCheckId`.
- Le même `paymentId` et le même contexte renvoient le verdict enregistré ; un contexte différent renvoie `409`. Les événements de résultat Payment sont enregistrés une fois par `paymentId` et les erreurs de traitement sont conservées dans `safepay.fraud.payment-events.dead` pour examen. Les décisions manuelles sont enregistrées dans `fraud_decision_history`.
- Les alertes client sont filtrées par identité JWT via User Service et leur réponse ne donne ni score ni règles internes. Les routes analyste exigent `FRAUD_ANALYST` ; `reviewedBy` provient du `sub` JWT. Le frontend affiche des messages génériques de succès, avertissement, attente et erreur selon le statut Payment.

## HTTP et HTTPS

Le déploiement Docker local reste en HTTP sur les ports actuels. Angular appelle `/api/` sur sa propre origine ; Nginx transmet le Bearer à la Gateway sur `api-gateway:8090`. Keycloak reste accessible au navigateur sur `localhost:8099`, tandis que les services utilisent les URL internes Docker pour les clés JWKS et les jetons de service. La validation de l'émetteur JWT reste liée à l'URL publique de Keycloak. Aucun certificat TLS n'est ignoré.

Pour exposer SafePay en HTTPS, terminer TLS sur un reverse proxy externe : router `https://app.exemple/...` vers le frontend sur son port hôte actuel et `https://app.exemple/api/...` vers la Gateway sur son port hôte actuel ; router `https://auth.exemple/...` vers Keycloak sur son port hôte actuel. Utiliser des certificats valides et limiter l'accès direct aux ports HTTP. Définir l'URL `https://auth.exemple` dans le fichier frontend `/runtime-config.js`, l'URL publique de Keycloak, les `redirectUris` et `webOrigins` du client public, puis la valeur `issuer-uri` de la Gateway et des services. L'URL JWKS et l'URL de jeton de service peuvent rester internes en HTTP sur le réseau Docker. Si le navigateur appelle directement la Gateway depuis une autre origine, ajouter cette origine exacte à `SAFEPAY_CORS_ALLOWED_ORIGINS`. Les routes Swagger des services sont destinées à l'accès local ou via un proxy HTTPS configuré ; leurs exemples Payment incluent maintenant pays et appareil.

Correspondance des erreurs : `401` jeton absent/invalide, `403` rôle ou propriété refusé, `404` ressource absente, `422` données métier refusées (dont solde insuffisant), `500` incident non géré, `503` dépendance indisponible. Le proxy ne convertit pas les URL internes en HTTPS. Les timeouts Gateway existants sont conservés (15 s pour Payment, 5 s pour Fraud). La Gateway ne publie pas de document OpenAPI agrégé ; `/v3/api-docs` et Swagger sont disponibles directement sur Fraud et Payment. Une requête vers `/v3/api-docs` sur la Gateway répond actuellement `401`.

## Tests exécutés sur cette version

| Contrôle | Résultat observé |
|---|---|
| `mvn -q -o ... test` dans Payment Service | `7 tests`, `0 failure`, `0 error` ; y compris panne Fraud simulée : `PENDING`, aucun transfert ; données de contexte transmises ; événement Wallet sans verdict ignoré ; rejeu Wallet avec même identifiant d'opération. |
| `mvn -q -o -DskipTests compile` dans Gateway | Réussi. |
| `npm run build` dans Frontend | Réussi. |
| `python -m compileall -q app tests` dans Fraud Service | Réussi (syntaxe seulement). |
| `python -m pytest -q` dans Fraud Service sur l'hôte | Collecte interrompue par `ModuleNotFoundError: No module named 'jwt'` (`PyJWT` absent sur le Python hôte). |
| Suite Python avec le code actuel monté dans l'image Docker Fraud | `8 passed` ; trois avertissements non bloquants. |
| Test de contexte Spring de la Gateway | Rapport Surefire : `1 test`, `0 failure`, `0 error`. Le processus Maven est resté actif après l'écriture du rapport et a été interrompu ; le test lui-même a réussi. |

Les tests Python couvrent pays, appareil, montant inhabituel, répétition, client inéligible, panne User, idempotence du contrôle et de l'événement Payment, filtrage d'alerte et historique de décision. Les tests de fréquence et de refus automatique sont présents dans la suite. Le test TLS avec certificats valides reste à exécuter sur un environnement doté d'un domaine et d'un certificat. Les essais Docker rapportés dans `test_deploiement_local.md` concernent une version antérieure.

## Validation Docker de cette version

Seules les images Fraud, Payment, Gateway et Frontend ont été reconstruites puis redémarrées ; la Gateway a été reconstruite une seconde fois pour corriger le prévol CORS. Les 13 conteneurs sont restés `running`. Les URL frontend, `/runtime-config.js`, Config Server, Eureka, Keycloak, Gateway, Fraud et Payment ont toutes répondu `200` lors du contrôle de santé ou de disponibilité. Le prévol CORS `OPTIONS /api/payments` depuis `http://localhost:4200` répond `200` avec `Access-Control-Allow-Origin: http://localhost:4200` ; `GET /api/payments` sans JWT reste à `401`. Les documents OpenAPI directs de Fraud et Payment répondent `200`.

| Scénario réel | Résultat observé |
|---|---|
| JWT client vers `/api/admin/fraud/alerts`, JWT analyste vers `/api/fraud/alerts/me`, absence de JWT | `403`, `403`, `401`. Le client accède à ses alertes (`200`) et le second client n'avait aucune alerte (`200`, liste vide). |
| Paiement sur un nouvel appareil, rejeu avec la même `Idempotency-Key`, approbation analyste | `202 PENDING_REVIEW`, même paiement au rejeu et solde inchangé ; après décision JWT analyste `200`, statut `COMPLETED` et un seul débit de `0,01 TND`. |
| Rejeu RabbitMQ de `fraud.review.completed` après exécution | Message routé ; paiement toujours `COMPLETED`, solde inchangé (`5953,49 TND`). |
| Paiement normal depuis l'appareil désormais reconnu | `201 COMPLETED` pour `0,02 TND`. |
| Nouvel appareil puis refus analyste | `202 PENDING_REVIEW`, puis `REJECTED` ; solde source inchangé. |
| Montant très élevé | `422 REJECTED / FRAUD_REJECTED` ; solde inchangé. |
| Fraud Service arrêté puis relancé | Pendant la panne : `202 PENDING`, `fraudCheckId` absent et aucun débit. Après redémarrage, `POST /api/payments/{id}/retry` : `200 COMPLETED`, verdict présent et un débit de `0,04 TND`. Santé Fraud : `200`. |
| API interne Fraud avec aucun JWT, JWT client, JWT service, même paiement avec contexte modifié | `401`, `403`, `200`, `409`. |
| Solde insuffisant après contrôle Fraud | `422 FAILED / INSUFFICIENT_BALANCE` ; solde source inchangé. |
| Création d'un portefeuille USD client | `201`. Un essai antérieur avait reçu `403` ; sa cause ponctuelle n'a pas été établie. |

Les contrôles de montant inhabituel, de fréquence, de pays et de répétition ont été validés par la suite Python ; seuls l'appareil et le montant élevé ont aussi été parcourus de bout en bout via HTTP dans cette session. Aucun domaine HTTPS de test ni certificat de confiance n'était disponible pour la vérification TLS réelle.

## Scénarios à valider sur le déploiement

1. Connecter un client éligible et effectuer un transfert normal : attendre `COMPLETED`, un seul débit et une notification de succès.
2. Refaire des opérations courtes pour atteindre la fréquence de revue ; comparer avec un montant inhabituel, un pays différent et un nouvel appareil : attendre `PENDING_REVIEW`, sans débit, et une alerte visible uniquement par ce client et l'analyste.
3. Approuver puis refuser deux alertes distinctes avec un JWT analyste : vérifier l'historique des décisions, le réexamen User/Wallet/Card à l'approbation et l'absence de débit au refus.
4. Arrêter Fraud, créer un paiement, vérifier `PENDING` sans débit, redémarrer Fraud puis reprendre via `POST /api/payments/{id}/retry`. Rejouer la même clé d'idempotence et le même événement RabbitMQ : le solde ne doit changer qu'une fois.
5. Tester les routes alertes avec aucun JWT, un JWT client d'un autre utilisateur et un JWT analyste ; vérifier `401`, `403` ou une liste limitée à l'utilisateur selon la route.
6. Vérifier localement les URL HTTP actuelles, puis tester sur un environnement TLS dédié les redirections Keycloak, CORS, issuer/JWKS, Swagger et l'absence de Mixed Content avec un certificat valide.

Le scénario de création de portefeuille a été retesté avec succès (`201`) après le redéploiement ciblé ; l'ancien `403` n'est pas reproduit.
