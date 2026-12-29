# Stabilisation SafePay — phases 1 et 2

## État initial et restauration

Branche de correction : `fix/validation-safepay`.
État initial : commit `b90673c`, tag `safepay-before-validation-20261225`.
Sauvegarde locale Git : `%LOCALAPPDATA%/SafePay/backups/validation-20261225/before-validation.bundle`.
Le fichier IntelliJ non suivi du dossier parent est copié à cet emplacement.
Le dépôt du projet était propre au début de cette intervention.

La sauvegarde Git restaure le code. Les sauvegardes de données sont distinctes et doivent rester hors Git.
Pour revenir au code initial, consulter le tag dans un autre checkout ou restaurer les fichiers de configuration depuis ce tag.
Ne jamais retirer les volumes pour revenir à une version du code.

## Architecture et dépendances observées

| Élément | Dépendances |
|---|---|
| Eureka | Serveur de découverte autonome |
| Config Server | Configuration native embarquée, Eureka |
| Keycloak | Stockage persistant dans son volume |
| User | Keycloak, RabbitMQ, Eureka, Config Server, base métier |
| Wallet | User, Keycloak, RabbitMQ, Eureka, stockage H2 sur disque |
| Card | Wallet, User, Keycloak, RabbitMQ, Eureka, MySQL |
| Fraud FastAPI | User, Keycloak, PostgreSQL, RabbitMQ, Eureka |
| Payment | User, Wallet, Card selon le paiement, Fraud, Keycloak, RabbitMQ, Eureka |
| Gateway | Eureka et routes publiques des services |
| Angular / Nginx | Keycloak public et Gateway via le proxy /api |

Les communications internes continuent d'utiliser les noms de services Docker et les jetons de service.
Les ports définis dans le Compose principal et sa variante locale restent des contrats à préserver.

## Problèmes identifiés avant correction

- User utilise une base H2 en mémoire, avec profils et outbox perdus lors d'un arrêt.
- Le realm importé contient un rôle composite référençant des rôles intégrés absents d'une première importation.
- Plusieurs dépendances attendent uniquement le démarrage du conteneur, sans vérifier sa disponibilité.
- La Gateway peut servir des requêtes avant le chargement de son registre Eureka.
- Le démarrage simultané des JVM exerce une pression mémoire sur Docker Desktop.
- L'import de realm au démarrage ignore un realm existant, ce qui protège ses utilisateurs mais ne le met pas à jour.

## Stockages et limites de périmètre

| Service | Stockage initial | Traitement prévu |
|---|---|---|
| User | H2 mémoire | Migration MySQL dédiée avec utilisateur limité |
| Wallet | H2 fichier, volume wallet_data | Conservé pendant la phase 2 |
| Payment | H2 fichier via Compose, volume payment_data | Conservé ; le lancement hors Docker a encore une valeur par défaut H2 mémoire à traiter ultérieurement |
| Card | MySQL db_card | Conservé |
| Fraud | PostgreSQL fraud_db | Conservé |
| Keycloak | H2 dev-file dans keycloak_data | Conservé pour le Docker local, sauvegardé avant intervention |

## Matrice métier constatée — analyse uniquement

| Service | Création | Lecture | Modification métier | Suppression logique |
|---|---|---|---|---|
| User | Profil lié au JWT | Profil, liste admin | Profil, KYC, statut | Statut CLOSED ; contrôles financiers à étudier |
| Wallet | Portefeuille | Soldes, historique | Alimentation, transferts, blocage interne | Manquante |
| Card | Émission | Liste et détail | Plafond, blocage et déblocage | Révocation manquante |
| Payment | Paiement et transfert | Liste, détail, historique, reçu | Reprise et décision fraude | Annulation existante ; PUT/DELETE génériques à corriger |
| Fraud | Contrôle et alerte | Contrôles et alertes selon rôle | Décision analyste historisée | Archivage à étudier |

Les corrections de CRUD et les modifications du cycle de vie Payment attendent l'autorisation de phase 3.
Le remboursement ne sera envisagé que comme compensation tracée et idempotente.
L'équivalence entre opérations financières et CRUD conventionnel reste à faire accepter par l'enseignant.

| Service | C — endpoint existant | R — exemples | U — opérations existantes | D — état constaté |
|---|---|---|---|---|
| User | `POST /api/users` | `GET /api/users/me`, `GET /api/admin/users` | `PATCH /api/users/me`, `PATCH /api/admin/users/{id}/status`, `/kyc` | État CLOSED possible via statut ; fermeture financière complète à étudier |
| Wallet | `POST /api/wallets` | `GET /api/wallets/me`, `GET /api/wallets/{id}/balance` | Alimentation et mouvements dédiés ; pas de modification libre du solde | Clôture absente |
| Card | `POST /api/cards` | `GET /api/cards`, `GET /api/cards/{id}` | `PUT /api/cards/{id}/limit`, `PATCH .../block`, `.../unblock` | Révocation définitive absente |
| Payment | `POST /api/payments`, `/api/transfers` | `GET /api/payments`, `.../{id}`, `.../{id}/history` | `POST .../{id}/retry`, `.../{id}/cancel` | Annulation métier ; PUT/DELETE génériques présents dans le code mais interdits, à réaligner en phase 3 |
| Fraud | `POST /internal/fraud/checks` réservé aux services | `GET /api/fraud/alerts/me`, `GET /api/admin/fraud/alerts` | `PATCH /api/admin/fraud/alerts/{id}/decision` | Archivage à étudier, aucune suppression de preuves proposée |

## Corrections de phase 2

### Persistance User

Le driver MySQL remplace H2 dans l'application livrée. Les entités existantes restent inchangées : UUID en `BINARY(16)`, dates en `DATETIME(6)`, enums et contraintes d'unicité compatibles avec Hibernate 6. La base `db_user` et son volume `user_mysql_data` sont distincts du stockage Card. Aucune publication de port supplémentaire n'est nécessaire.

Les scripts `Backend/infrastructure/user-mysql/` créent les tables `users` et `user_outbox`. Ils retirent les droits initiaux du compte applicatif et lui accordent seulement SELECT/INSERT/UPDATE sur sa base. Le code actuel n'effectue aucune suppression SQL : DELETE est donc refusé, comme les modifications de schéma. Les soulignés du nom de base sont échappés dans les privilèges MySQL. Hibernate utilise `validate`, pas `update` ; les futures évolutions du schéma devront faire l'objet d'une migration explicite avec un compte de provisionnement.

`UserSnapshotImport` reprend transactionnellement un export de l'API admin avant le seeder. Il conserve les UUID, liens Keycloak, profils, statuts et dates. Un rejeu identique est accepté ; une base non vide différente est refusée. Il ne s'agit pas d'une synchronisation permanente : retirer l'override de migration une fois la reprise vérifiée.

Sauvegardes de données conservées hors Git, dans le dossier de restauration local :

- `keycloak-cold/` : copie à froid du stockage Keycloak avant son redémarrage.
- `users-before-mysql-final.json` : 4 profils récupérables, SHA256 `C425C7D25EF6D640F5CDAE235A4F50055E9742324093A4B3FB7DA562BD6CD538`.
- `main-state-before.json` : état de comparaison des profils, portefeuilles, paiements et cartes des deux comptes clients de démonstration.
- `user-phase2.sql` : sauvegarde transactionnelle MySQL après reprise, SHA256 `B171975B9EDC4AF6A0BDD55E8176BCD7122316F5CB2A85EC3B7C49E7014E9BA3`.

L'export API n'est pas une sauvegarde de l'ancienne base H2 en mémoire. Il ne reprend pas son outbox, inaccessible par cette API. Il ne reconstitue aucune donnée déjà perdue lors d'arrêts antérieurs. Les utilisateurs d'authentification restent dans le volume Keycloak.

### Keycloak et démarrage

Le realm déclare désormais `offline_access` et `uma_authorization` avant leur utilisation dans les composites. L'import sur stockage neuf réussit. Sur stockage existant, Keycloak ignore l'import du realm déjà présent ; ce comportement protège les comptes et n'applique pas de modification de rôles à leur insu. [Référence Keycloak](https://www.keycloak.org/server/importExport).

Les healthchecks vérifient la base et les services, et attendent le document OIDC du realm pour Keycloak. Les dépendances sont ordonnées : infrastructure → Eureka/Config → User → Wallet/Fraud → Card → Payment → Gateway → frontend. Les contraintes exactes sont dans `docker-compose.yml` ; aucun cycle n'a été introduit.

Dans les clients Java Docker, `CONFIG_SERVER_URL` et `SPRING_CONFIG_IMPORT` visent tous deux `http://config-server:8888`. Le lancement principal a confirmé la disparition des tentatives de connexion au `localhost:8888` interne aux conteneurs. L'issuer des JWT est dérivé de l'URL publique Keycloak ; JWKS et jetons de service utilisent les noms Docker internes.

`RoutesReadiness` attend que les cinq services métier soient visibles dans le registre local de la Gateway. Les JVM utilisent un tas limité, deux processeurs actifs, Serial GC et des pools SQL réduits. Les renouvellements et lectures Eureka sont rapprochés, et les détails de santé ne sont pas exposés. Ces contrôles réduisent les 503 pendant le démarrage ; ils ne promettent pas l'absence de toute indisponibilité lors d'une panne réelle.

Le stockage Wallet et Payment sur disque reste inchangé. Pour les prochains travaux, proposer d'abord la migration de Wallet/Payment vers une base durable de production et supprimer le défaut mémoire Payment hors Docker. Keycloak `start-dev` avec H2 fichier reste adapté à la démonstration locale ; sa mise en production demanderait un stockage et une configuration propres. Aucune de ces migrations supplémentaires n'est effectuée en phase 2.

## Comparaison avant / après

| Point | Avant | Après phase 2 |
|---|---|---|
| Données User | H2 mémoire, pertes à l'arrêt | MySQL, volume dédié, schéma validé |
| Compte SQL User | Compte H2 local | Compte MySQL dédié, droits DML seulement |
| Reprise des profils | Aucun chemin explicite | Export privé et import transactionnel conservant les références |
| Première importation Keycloak | Composite avec références manquantes | Rôles déclarés, import neuf testé |
| Realm existant | Données dans le volume | Volume conservé, import ignoré sans écrasement |
| Disponibilité au démarrage | Dépendances partiellement prêtes | Healthchecks et attente des destinations Eureka |
| Mémoire JVM | Valeurs par défaut variables | Tas borné, pools et nombre de threads réduits |
| Ports/réseaux principaux | Compose et variante Windows | Identiques, MySQL User reste interne |
| CRUD financier | Écarts analysés | Aucun changement de cycle de vie dans cette phase |

## Commandes et résultats réels

Essais exécutés le 28 décembre 2026, Docker Desktop disposant d'environ 5,8 Gio de mémoire. Aucune commande de suppression de volumes n'a été exécutée. Le tag de restauration conserve son nom créé au début de l'intervention.

```powershell
# Compilations / test ciblé
mvn -q -o test # dans Backend/microservices/user-service
mvn -q -o -DskipTests compile # dans Backend/gateway

# Copie isolée initiale
pwsh -File scripts/New-ValidationEnvironment.ps1
docker compose -p safepay-validation -f .local/validation/compose.json up -d --build
pwsh -File scripts/Test-ValidationInfrastructure.ps1
pwsh -File scripts/Test-KeycloakPersistence.ps1
pwsh -File scripts/Test-ValidationTransfers.ps1

# Nouvelle installation complète, volumes neufs après correction des droits
docker compose -p safepay-validation -f .local/validation/compose.json stop
pwsh -File scripts/New-ValidationEnvironment.ps1 -Project safepay-validation-clean
docker compose -p safepay-validation-clean -f .local/validation/compose.json up -d --build
pwsh -File scripts/Test-ValidationInfrastructure.ps1 -Project safepay-validation-clean
```

| Vérification | Résultat observé |
|---|---|
| Test Java de reprise | 1 test, 0 échec, 0 erreur ; import avec identifiants stables, rejeu identique et refus d'un conflit |
| Compilation Gateway | Réussie, code de sortie 0 |
| Démarrage complet sur volumes neufs | 14 conteneurs démarrés ; les 13 munis d'un healthcheck sont sains ; frontend démarré |
| Première importation realm | Journal `Realm 'SafePay' imported`, sans erreur de rôle composite |
| MySQL sur volume neuf après correction | Tables créées et droits DML seulement ; CREATE TABLE refusé avec erreur 1142 |
| Permissions minimales finales | SELECT/INSERT/UPDATE seulement ; DELETE sans effet (`WHERE 1=0`) et CREATE refusés avec erreur 1142 sur la base principale |
| JWT absent | GET `/api/users/me` → 401 |
| Client sur API admin User | 403 |
| Client sur API analyste fraude | 403 |
| Admin sur API admin User | 200 |
| Analyste sur alertes | 200 |
| Routes client Wallet/Payment/Card/Fraud | 200 |
| Proxy API Nginx du frontend principal | Profil obtenu avec Bearer en 200, identique à celui de la Gateway |
| Swagger centralisé et 5 documents OpenAPI | 200 |
| Redémarrage User | Téléphone de test, UUID et lien Keycloak conservés ; téléphone restauré ensuite |
| Redémarrage MySQL | Modification conservée et API récupérée après la coupure |
| Redémarrage Keycloak isolé | Quatre identités et leurs rôles inchangés ; nouvelles connexions par jeton réussies |
| RabbitMQ | `rabbitmq-diagnostics -q ping` → `Ping succeeded` |
| JWT interservices | Création et alimentation de portefeuilles puis transfert fictif de 1 TND réussis ; contrôles User/Fraud/Wallet actifs |
| Idempotence du transfert | Même paiement au rejeu ; un seul débit de 1 TND et un seul crédit |
| Propriété d'un portefeuille | Lecture du portefeuille destinataire par l'autre client → 403 |
| Frontend navigateur | Connexion Keycloak effectuee par l'utilisateur puis retour Angular confirme : profil client ACTIVE / KYC VERIFIED, 2 portefeuilles, 9 paiements dans l'historique, alertes et 2 cartes affiches ; seuls les menus client sont visibles |

Les tentatives intermédiaires sont distinguées du résultat final :

- Le premier script de privilèges tentait de retirer un grant sous un nom de base non échappé : erreur 1141. Le retrait au niveau du compte dédié et l'échappement de la base corrigent le problème ; une seconde installation vierge l'a vérifié sans erreur d'initialisation.
- Le test Java déclenchait une auto-instrumentation Mockito bloquée par les canaux Windows. Ce test n'utilise aucun mock ; ses listeners sont limités à l'injection Spring nécessaire. `mvn -q -o test` passe ensuite sans agent spécial ni dépendance réseau au Config Server.
- Le script de transfert supposait d'abord le statut `SUCCEEDED`, absent du modèle. L'assertion vérifie désormais le statut réellement défini `COMPLETED`. Le traitement PowerShell de la liste des portefeuilles a également été corrigé avant le test final réussi.
- L'ancien environnement principal répondait 503 sur la route Gateway Card alors que Card répondait directement en 200. La comparaison des données avant migration a utilisé les services directement ; après le redémarrage ordonné, la route Gateway Card répond 200.

### Application sur l'environnement principal

La reprise a été effectuée avec `docker-compose.yml`, `docker-compose.local-test.yml` et l'override privé de migration. Le journal User confirme la reprise de 4 profils ; le compte MySQL est limité et le realm principal a été conservé (`Import skipped`). L'override de migration a ensuite été retiré et User a redémarré sans import, avec les données présentes dans MySQL.

Un `.env` local ignoré par Git sélectionne les deux fichiers Compose et le projet existant `safepay-microservices-user`. La commande courte demandée a réellement été exécutée avec succès :

```powershell
docker compose up -d --build
docker compose ps
pwsh -File scripts/Test-DeploymentReadOnly.ps1
```

Ce dernier script a vérifié sur la Gateway principale : absence et invalidité du JWT → 401, rôle client sur les API réservées → 403, admin/analyste autorisés → 200, routes client et cinq documents OpenAPI → 200. Le jeton client_credentials de Wallet permet l'appel d'éligibilité User en 200. Les cinq domaines sont présents dans Eureka.

Comparaison des ressources financières avant/après, sans créer de paiement dans l'environnement principal :

| Compte de démonstration | Portefeuilles | Paiements retournés | Cartes |
|---|---:|---:|---:|
| Client | 2 | 9 | 2 |
| Destinataire | 1 | 1 | 1 |

Les données de ces ressources, y compris les soldes, sont identiques. Les UUID, dates, rôles et statuts des 4 profils sont conservés. Le seul écart est la liaison Keycloak du destinataire, initialement vide dans le relevé avant sa première lecture : le mécanisme `resolveCurrent` existant l'a complétée lors de `/api/users/me`. La liaison des deux comptes clients a été vérifiée avec le `sub` de leur JWT ; aucune nouvelle identité n'a été inventée. L'ancien relevé a été conservé sans réécriture.

Après déploiement, les 14 conteneurs sont démarrés ; les 13 ayant un healthcheck sont sains. Le relevé `docker stats --no-stream` donne environ 2,6 Gio cumulés pour la stack seule à cet instant. Ce relevé n'est ni un pic de consommation ni une mesure de toute la VM Docker ou de Windows. Les deux copies isolées et la base auxiliaire sont arrêtées, leurs volumes conservés.

Aucune régression des données comparées ni des routes testées n'a été observée. Les scénarios métier non rejoués ne sont pas déclarés validés par cette seule campagne d'infrastructure.

## Fichiers concernés

- User : `pom.xml`, configuration applicative, commentaire du seeder, `UserSnapshotImport`, test d'import et profil de test.
- Infrastructure : schéma et privilèges MySQL, Compose racine et exemple de variables, fins de lignes des scripts.
- Identité : export de realm, variables issuer/JWKS dans la configuration User Docker.
- Gateway : indicateur de disponibilité des routes.
- Exploitation : scripts de sauvegarde, reprise, génération d'une copie isolée et contrôles ciblés.
- Documentation : README et présent bilan ; `.local/` exclu de Git.

## Rollback et limites

1. Arrêter les nouvelles opérations le temps d'une restauration et sauvegarder la base MySQL actuelle avant tout changement. Conserver tous les volumes.
2. Pour comparer/reconstruire le code initial, utiliser un checkout séparé du tag `safepay-before-validation-20261225` ou le bundle Git local. Ne pas réinitialiser brutalement la branche de correction.
3. Les images précédentes User, Gateway et Config Server sont aussi conservées localement sous `safepay-backup/<service>:before-validation`.
4. Un retour complet à l'ancienne application User réintroduirait H2 mémoire et ne lirait pas les nouveaux profils MySQL. Ne pas le présenter comme une restauration de données : conserver la version User/MySQL ou préparer une migration inverse explicitement vérifiée. Les données MySQL restent dans leur volume, même si l'ancien code est lancé ailleurs.
5. La copie Keycloak à froid est un dernier recours, à restaurer seulement service arrêté et vers un volume distinct pour vérification ; l'import JSON n'est pas une sauvegarde complète d'un realm vivant.
6. Le rollback de Wallet, Payment, Card ou Fraud doit conserver leurs volumes et historiques. Aucun effacement des transactions n'est nécessaire pour revenir sur ces configurations.

Exemple de sauvegarde SQL avant une intervention ultérieure (le mot de passe reste dans l'environnement du conteneur) :

```powershell
docker compose exec -T user-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -u root --single-transaction --no-tablespaces --set-gtid-purged=OFF --result-file=/tmp/user-backup.sql db_user'
docker cp safepay-microservices-user-user-mysql-1:/tmp/user-backup.sql C:/chemin/prive/user-backup.sql
```

Pour restaurer une sauvegarde, préparer une base/volume **distincts**, y importer le dump avec le compte de provisionnement puis vérifier les profils et références avant de basculer `USER_DB_URL`. Ne pas rejouer un dump contenant des DROP sur la base active sans plan de restauration validé.

Les valeurs publiques sont celles du Docker de démonstration. Aucun JWT, export de profils, snapshot financier ou secret réel n'a été ajouté à Git. Aucun push n'est effectué.

Commits distincts sur `fix/validation-safepay` :

- `5c7188a` : état initial, dépendances et point de restauration.
- `19d743b` : MySQL User, import conservant les identifiants et test de reprise.
- `901eed5` : rôles composites nécessaires à l'import Keycloak neuf.
- `399d526` : retrait du droit DELETE inutilisé par User.
- `5c87f93` : démarrage Docker ordonné, disponibilité Gateway et scripts de validation.

## Critères couverts et suite

Les essais couvrent la conteneurisation, la séparation des bases, la persistance User, les dépendances, la découverte, le routage, l'import de rôles et plusieurs contrôles JWT réels. Ils ne constituent pas une certification de production ni une validation de tous les cas financiers.

La connexion interactive Angular est confirmee dans l'environnement principal apres la connexion manuelle du client. Les ecrans Compte, Portefeuilles, Paiements (historique et alertes) et Cartes ont ete consultes sans erreur affichee. Les menus Admin et Fraude ne sont pas visibles pour ce client. Les portefeuilles et cartes du jeu de donnees actuel sont bloques ; aucune operation de deblocage ou nouvelle transaction n'a ete executee pendant cette verification de navigation.

Les phases 1 et 2 sont terminees pour le perimetre documente. La phase 3 n'est pas commencée : clôtures logiques Wallet/Card, contrôles financiers avant fermeture User, contrats PUT/DELETE Payment et éventuels remboursements restent à proposer et à valider. Les phases 4 et 5 attendent également l'autorisation ; aucun Prometheus/Grafana n'a été ajouté.
