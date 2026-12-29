# SafePay — Secure Digital Payment Platform

**Projet académique | Architecture microservices | Année universitaire 2026–2027**

SafePay est un projet de plateforme de paiement numérique sécurisée. Il permet de gérer des comptes utilisateurs, des portefeuilles électroniques, des paiements, des transferts d'argent et des cartes virtuelles, tout en intégrant un mécanisme de détection des transactions suspectes.

> **Stabilisation — décembre 2026 :** les phases 1 et 2 portent sur les sauvegardes, Docker Compose, MySQL et Keycloak. Le [bilan de validation](Documentation/validation_phases_1_2.md) précise les essais réellement exécutés, les limites et les opérations encore à valider. Les évolutions du CRUD, de Swagger et du monitoring attendent les phases suivantes.

## 1. Problématique et objectifs

**Problématique :** comment améliorer la détection et la prévention de la fraude dans les services financiers numériques ?

Nos objectifs sont de :

- Faciliter les paiements et les transferts d'argent.
- Permettre aux clients de gérer leurs portefeuilles et leurs cartes virtuelles.
- Analyser le risque de fraude avant l'exécution des mouvements de fonds.
- Conserver un historique des opérations et des changements de statut.
- Concevoir une application évolutive, maintenable et sécurisée grâce aux microservices.

## 2. Principales fonctionnalités

- **Client :** inscription, authentification (cible), gestion du profil, consultation et alimentation du portefeuille, paiements, transferts, création et blocage de cartes virtuelles, consultation des historiques.
- **Administrateur :** gestion des utilisateurs, activation ou suspension des comptes et suivi du statut KYC (*Know Your Customer*).
- **Analyste fraude :** consultation des alertes et examen des transactions suspectes, avec une décision de revue.
- **Détection automatique :** calcul d'un score de risque et attribution du verdict `APPROVED`, `SUSPICIOUS` ou `REJECTED`.

## 3. Architecture microservices

SafePay repose sur **cinq microservices**, chacun responsable de sa logique métier et de ses données.

| Microservice | Responsabilité principale | Base de données | Port de référence |
|---|---|---|---|
| **MS1 — User Service** | Profils, rôles, statut KYC et état des comptes | MySQL persistant (`db_user`) | `8086` |
| **MS2 — Wallet Service** | Portefeuilles, soldes, crédits/débits et mouvements | H2 fichier, volume Docker | `8088` |
| **MS3 — Payment Service** | Paiements, transferts et suivi des statuts | H2 fichier dans Docker, mémoire par défaut hors Docker | `8087` |
| **MS4 — Card Service** | Cartes virtuelles, plafonds, blocage et déblocage | MySQL (`DB_CARD`) | `8084` |
| **MS5 — Fraud Detection** | Scoring antifraude, vérifications et alertes | PostgreSQL dans la stack Docker | `8085` |

### Composants transverses

- **Eureka Server :** enregistrement et découverte dynamique des instances de services.
- **API Gateway :** point d'entrée commun et routage des requêtes vers les microservices.
- **Spring Cloud LoadBalancer :** distribution des requêtes entre plusieurs instances enregistrées.
- **Resilience4j / Circuit Breaker :** limitation des appels répétés à un service indisponible et réponse de secours (*fallback*).
- **REST / OpenFeign :** communications synchrones interservices, selon les besoins métier.
- **RabbitMQ :** échanges asynchrones d'événements (développés ou prévus selon le service).
- **Spring Cloud Config Server :** configuration centralisée à partir des fichiers embarqués ; un dépôt Git peut être activé séparément.
- **Keycloak / OAuth2 / OIDC / JWT :** connexion OIDC du frontend ; validation JWT par la Gateway, User, Wallet, Payment, Card et Fraud ; contrôles de rôle et de propriété des ressources ; jetons de service pour les appels internes protégés.
- **Docker / Docker Compose :** préparation du déploiement coordonné.
- **OpenAPI / Swagger :** documentation et tests des API REST.

### Vue simplifiée des relations

```mermaid
flowchart TB
    Client[Application cliente] --> Gateway[API Gateway]
    Gateway --> User[MS1 User]
    Gateway --> Wallet[MS2 Wallet]
    Gateway --> Payment[MS3 Payment]
    Gateway --> Card[MS4 Card]
    Gateway --> Fraud[MS5 Fraud Detection]

    Eureka[Eureka Discovery Server] -. découverte .-> Gateway
    Eureka -. enregistrement .-> Card
    Eureka -. enregistrement .-> User
    Eureka -. enregistrement .-> Wallet
    Eureka -. enregistrement .-> Payment
    Eureka -. enregistrement .-> Fraud

    Payment -- "REST : éligibilité" --> User
    Payment -- "REST : verdict" --> Fraud
    Payment -- "REST : validation carte" --> Card
    Payment -- "REST : transfert" --> Wallet
    Card -- "REST : propriétaire" --> User
    Card -- "REST : portefeuille" --> Wallet

    User -. "user.suspended" .-> MQ[(RabbitMQ)]
    Fraud -. "fraud.review.completed" .-> MQ
    MQ -. "événement" .-> Card
    MQ -. "événement" .-> Wallet
    MQ -. "événement" .-> Payment
```

*Ce schéma représente l'architecture fonctionnelle visée. Les liaisons interservices ne sont pas toutes nécessairement finalisées.*

**Principe de séparation :** chaque microservice conserve ses propres données. Les identifiants `userId`, `walletId`, `cardId` et `paymentId` sont des références logiques entre services, et non des clés étrangères SQL entre bases distinctes.

## 4. API REST principales

Les nouvelles operations de phase 3 sont detaillees dans le [bilan CRUD et regles metier](Documentation/validation_phase_3.md), avec la matrice avant/apres, les permissions et une fiche de presentation pour chacun des cinq microservices. Leur integration dans les boutons Angular attend la phase 4.

| Domaine | Operation ajoutee | Regle principale |
|---|---|---|
| Wallet client | `PATCH /api/wallets/{id}` | Libelle uniquement ; aucun solde ni statut librement modifiable |
| Wallet client | `PATCH /api/wallets/{id}/block` | Son propre portefeuille, motif obligatoire, fonds conserves |
| Wallet client | `DELETE /api/wallets/{id}` | Cloture logique, solde nul, aucun blocage/engagement, cartes resiliees |
| Wallet admin | `/api/admin/wallets/**` | ADMIN pour consulter, bloquer, debloquer avec resolution et cloturer avec motif |
| Card client | `DELETE /api/cards/{id}` | Resiliation definitive, sans autorisation de paiement en cours |
| Card admin | `/api/admin/cards/**` | ADMIN ; memes controles metier que les operations du titulaire |
| User admin | `GET` et `DELETE /api/admin/users/{id}` | Lecture autorisee ; fermeture logique apres suspension et verification financiere |
| Fraud analyste | `GET /api/admin/fraud/alerts/{id}/history` | Historique reserve a FRAUD_ANALYST |

Payment conserve ses operations de creation, lecture, reprise et annulation. Les PUT/DELETE generiques de paiement sont retires ; le montant et les parties d'une transaction executee restent immuables. Un paiement incertain n'est declare annule qu'apres confirmation durable par Wallet. Les comptes, cartes, portefeuilles et transactions ne sont pas effaces physiquement par ces API.

| Service | Méthode | Endpoint | Utilisation |
|---|---|---|---|
| User | `GET` | `/api/users/me` | Consulter son profil |
| User | `PATCH` | `/api/users/me` | Modifier son profil |
| User | `GET` | `/internal/users/{id}/eligibility` | Vérifier l'éligibilité d'un client |
| Wallet | `POST` | `/api/wallets` | Créer un portefeuille |
| Wallet | `GET` | `/api/wallets/me` | Consulter son portefeuille |
| Wallet | `POST` | `/internal/wallets/transfers` | Exécuter un transfert |
| Payment | `POST` | `/api/payments` | Demander un paiement |
| Payment | `POST` | `/api/transfers` | Demander un transfert |
| Payment | `GET` | `/api/payments/{id}` | Consulter une transaction |
| Card | `POST` | `/api/cards` | Créer une carte virtuelle |
| Card | `GET` | `/api/cards` | Lister les cartes dans l'implémentation de test |
| Card | `GET` | `/api/cards/{id}` | Consulter une carte |
| Card | `PATCH` | `/api/cards/{id}/block` | Bloquer une carte |
| Card | `PATCH` | `/api/cards/{id}/unblock` | Débloquer une carte |
| Card | `PUT` | `/api/cards/{id}/limit` | Modifier le plafond |
| Card | `POST` | `/internal/cards/{id}/validate-payment` | Vérifier une carte avant paiement |
| Fraud | `POST` | `/internal/fraud/checks` | Évaluer une transaction |
| Fraud | `GET` | `/api/admin/fraud/checks/{id}` | Consulter une vérification |
| Fraud | `GET` | `/api/admin/fraud/alerts` | Consulter et filtrer les alertes |
| Fraud | `GET` | `/api/admin/fraud/alerts/{id}` | Consulter une alerte |
| Fraud | `PATCH` | `/api/admin/fraud/alerts/{id}/decision` | Décider du traitement d'une alerte |

> Les routes `/internal/**` sont destinées aux échanges entre microservices ; elles ne doivent pas être exposées publiquement par la Gateway.

## 5. Exemple de déroulement d'un transfert

1. Un client authentifié demande un transfert via `POST /api/transfers`.
2. Payment enregistre la demande et vérifie l'éligibilité du client auprès de User.
3. Payment demande un verdict au service Fraud Detection avant le mouvement de fonds.
4. Si le verdict est `APPROVED`, Payment demande à Wallet d'exécuter le transfert.
5. Payment enregistre le résultat et peut publier un événement `payment.completed`.
6. Si la transaction est suspecte, elle peut être placée en `PENDING_REVIEW`, sans mouvement de fonds, en attente de revue.

*Ce déroulement décrit le scénario métier cible ; il doit être validé par des tests interservices de bout en bout.*

## 6. Communication et sécurité

- **Synchrone (REST / OpenFeign) :** obtenir immédiatement un résultat nécessaire à une opération, comme la validation d'une carte ou le verdict antifraude.
- **Asynchrone (RabbitMQ) :** diffuser des événements comme `user.suspended`, `card.blocked`, `fraud.alert.created`, `fraud.review.completed` et `payment.completed`, suivant l'avancement de chaque service.
- **Authentification :** le frontend obtient un JWT via Keycloak et l'envoie en Bearer ; User Service conserve profils, rôles et statuts KYC. Voir [le guide frontend](Frontend/README.md).
- **Traçabilité :** historiques des paiements, cartes et portefeuilles.
- **Fiabilité :** gestion des timeouts, Circuit Breaker avec fallback ; idempotence, outbox et compensation à compléter selon les flux.
- **Sécurité des cartes :** utilisation de cartes de test simulées ou tokenisées, sans stockage de numéro bancaire complet.

## 7. Validation — API Gateway, Eureka, Load Balancing et Circuit Breaker

### Swagger centralisé

Dans le déploiement local, ouvrez [Swagger UI](http://localhost:18090/swagger-ui.html).
Le sélecteur en haut de la page propose User, Wallet, Payment, Card, Fraud et Gateway.
La passerelle récupère chaque définition via Eureka et limite les chemins aux routes publiques du service.

1. Choisissez le service. Pour une première lecture, ouvrez **User → GET /api/users/me**.
2. Cliquez sur **Authorize** et collez uniquement le jeton d’accès Keycloak dans **Keycloak**. Swagger ajoute automatiquement le préfixe Bearer.
3. Cliquez sur **Try it out**, puis **Execute**. Vérifiez que la requête utilise `http://localhost:18090/api/`.

Le client peut consulter ses alertes via `GET /api/fraud/alerts/me`. La revue des alertes exige le rôle `FRAUD_ANALYST` et la liste des utilisateurs le rôle `ADMIN`. Les opérations de création et de mise à jour agissent sur les données de l’environnement ouvert.

### Objectif

Cette validation a consisté à **intégrer et tester des mécanismes d'architecture distribuée dans SafePay**, afin de rendre l'accès aux microservices dynamique et de mieux gérer les pannes.

### 7.1. Eureka Server — découverte dynamique

- Mise en place du **Discovery Server Eureka** pour centraliser l'enregistrement des microservices.
- Configuration des services comme **clients Eureka**, avec identification par nom de service plutôt que par URL de serveur codée en dur.
- Vérification de la visibilité des instances dans le tableau de bord Eureka.

**Résultat recherché :** la Gateway découvre automatiquement les instances disponibles et n'a pas besoin de connaître leur port individuel à l'avance.

### 7.2. API Gateway — point d'entrée unique

- Configuration de l'**API Gateway** comme point d'entrée commun de SafePay.
- Définition des routes vers les microservices à partir de leurs noms enregistrés dans Eureka.
- Utilisation du schéma de routage `lb://<nom-service>` pour éviter de coder en dur l'adresse d'une instance.
- Tests des endpoints métier en passant par la Gateway, au lieu d'appeler chaque microservice directement.

**Résultat recherché :** les requêtes reçues par la Gateway sont redirigées vers le bon service.

### 7.3. Load Balancing — répartition de charge

- Démarrage de **deux instances d'un même microservice** sur des ports différents.
- Enregistrement des deux instances sous **un même nom de service** dans Eureka.
- Envoi de plusieurs requêtes à travers la Gateway.
- Vérification de la répartition des appels entre les instances, à l'aide des réponses et/ou des journaux applicatifs.

**Résultat recherché :** la Gateway peut utiliser plusieurs instances du même service, sans changement d'URL côté client.

### 7.4. Circuit Breaker avec Resilience4j — tolérance aux pannes

- Intégration d'un **Circuit Breaker Resilience4j** sur le routage vers un microservice.
- Configuration d'une **réponse de secours (fallback)** lorsque le service cible est indisponible.
- Simulation d'une panne par arrêt du service concerné.
- Tests de requêtes répétées pour vérifier l'activation du fallback, puis retour au fonctionnement normal après redémarrage.

Les états du Circuit Breaker sont `CLOSED` (appels autorisés), `OPEN` (appels interrompus temporairement) et `HALF_OPEN` (tests de reprise).

**Résultat recherché :** une indisponibilité temporaire n'entraîne pas une cascade d'échecs non gérés ; une réponse de secours explicite peut être retournée au client.

### 7.5. Tests réalisés et éléments de preuve

Les scénarios de validation portent sur :

| Scénario | Manipulation | Preuve attendue |
|---|---|---|
| **Routage dynamique** | Appel REST via la Gateway | Réponse du microservice correspondant |
| **Découverte Eureka** | Démarrage des services | Instances visibles dans Eureka |
| **Load Balancing** | Deux instances actives et plusieurs requêtes | Réponses ou logs provenant des deux instances |
| **Circuit Breaker** | Arrêt du microservice cible | Activation du fallback |
| **Reprise** | Redémarrage du microservice | Retour des réponses normales |

### 7.6. Rapport de validation (PDF)

Le document ci-dessous regroupe les **captures d'écran et les éléments de démonstration** associés au travail sur l'API Gateway, le Load Balancing et le Circuit Breaker :

📄 **[Consulter le rapport — API Gateway, Load Balancing et Circuit Breaker (PDF)](Documentation/gateway%2Bloadbalancer%2Bcircuit%20breaker/gateway%2Bloadbalancer%2Bcircuit%20breaker.pdf)**

> **Important :** ce lien relatif fonctionnera après ajout du PDF à cet emplacement dans le dépôt GitHub. Vérifier le nom exact du fichier et son extension `.pdf` avant le commit.

## 8. Structure du dépôt

```text
SafePay-Microservices/
├── Backend/
│   ├── discovery/                # Eureka Server
│   ├── gateway/                  # API Gateway et fallback
│   ├── microservices/
│   │   ├── user-service/
│   │   ├── wallet/
│   │   ├── payment-service/
│   │   ├── card/
│   │   └── fraud-service/
│   └── compose.yaml             # Orchestration locale, selon configuration
├── Frontend/
├── Documentation/
│   ├── diagrams/
│   ├── Dossier_technique/
│   ├── presentation/
│   └── gateway+loadbalancer+circuit breaker/
│       └── gateway+loadbalancer+circuit breaker.pdf
└── README.md
```

> Cette arborescence présente l'organisation du travail d'équipe et l'emplacement prévu pour le rapport PDF. Vérifier les noms effectifs des dossiers lors de la publication.

## 9. Lancement du projet

Le fichier de référence est `docker-compose.yml` à la racine. La variante locale existante conserve les publications Windows utilisées pendant les démonstrations :

```powershell
docker compose -f docker-compose.yml -f docker-compose.local-test.yml up -d --build
docker compose -f docker-compose.yml -f docker-compose.local-test.yml ps
pwsh -File scripts/Test-DeploymentReadOnly.ps1
```

Un `.env` local contenant `COMPOSE_FILE=docker-compose.yml;docker-compose.local-test.yml` permet d'utiliser simplement `docker compose up -d --build` sous Windows, avec les mêmes ports. Ne pas ajouter ce fichier à Git. Le Compose seul conserve ses ports de référence ; la variante locale évite notamment le port Windows réservé 8761.

| Accès local | Port hôte | Port interne |
|---|---:|---:|
| Angular / Nginx | 4200 | 80 |
| Gateway / Swagger | 18090 | 8090 |
| Keycloak | 8099 | 8099 |
| Eureka | 18761 | 8761 |
| Config Server | 8888 | 8888 |
| User / Wallet / Payment / Card | 18086 / 18088 / 18087 / 18084 | 8086 / 8088 / 8087 / 8084 |
| Fraud | 8085 | 8085 |
| MySQL User | Aucun port publié | 3306 |
| MySQL Card / PostgreSQL / RabbitMQ | 13307 / 5432 / 5673 | 3306 / 5432 / 5672 |
| Console RabbitMQ | 15673 | 15672 |

Les services attendent leurs dépendances saines ; la Gateway attend aussi les cinq destinations métier dans son registre Eureka. Les JVM sont limitées à un tas de 256 Mio par défaut, avec deux processeurs actifs et des pools SQL réduits. Cela ne constitue pas une limite sur toute la mémoire du conteneur.

### MySQL User et reprise des profils

User utilise la base dédiée `db_user`, le volume `user_mysql_data` et un compte limité à `SELECT`, `INSERT`, `UPDATE`. Le service actuel ne supprime aucune ligne ; DELETE et les modifications de schéma sont refusés. Le schéma est créé par les scripts de provisionnement ; Hibernate le valide sans le modifier. H2 n'est plus livré dans l'application User et reste une dépendance de test.

Personnaliser les variables de [`.env.example`](.env.example) dans un `.env` privé : `USER_DB_USER`, `USER_DB_PASSWORD`, `USER_DB_ROOT_PASSWORD`, `KEYCLOAK_PUBLIC_URL`, `SAFEPAY_SEED_ENABLED`, `SAFEPAY_JAVA_OPTS`. Les valeurs de démonstration publiées ne sont pas des secrets de production. Le nom d'utilisateur SQL accepte les caractères alphanumériques et le souligné. `USER_DB_URL` permet un lancement User hors Docker vers une base MySQL préalablement provisionnée ; aucune base User n'est publiée sur l'hôte par défaut.

Pour une ancienne instance User encore accessible, exporter les profils **avant son arrêt** :

```powershell
pwsh -File scripts/Backup-UserProfiles.ps1 -Destination C:/chemin/prive/users.json
pwsh -File scripts/New-UserMigrationOverride.ps1 -Snapshot C:/chemin/prive/users.json
docker compose -f docker-compose.yml -f docker-compose.local-test.yml -f .local/user-migration.json up -d --build
```

Le premier script demande un jeton administrateur sans l'écrire sur disque. L'import conserve UUID, liens Keycloak, statuts et dates ; une base déjà remplie et différente de l'export fait échouer la reprise au lieu d'écraser les données. Après vérification, relancer **sans** `.local/user-migration.json` pour retirer le mode migration avant les modifications de profils :

```powershell
docker compose -f docker-compose.yml -f docker-compose.local-test.yml up -d
```

L'export HTTP reprend les profils accessibles, pas une sauvegarde SQL complète de l'ancienne H2 volatile ni de son outbox. Les données déjà perdues lors d'anciens arrêts ne peuvent pas être reconstruites. Les mots de passe et utilisateurs d'authentification restent dans Keycloak. Les scripts d'initialisation MySQL ne s'exécutent que sur une base neuve : modifier un mot de passe dans `.env` ne change pas celui d'un volume existant.

### Keycloak et copie isolée

Le realm contient les rôles intégrés référencés par ses composites pour permettre une première importation. Un realm déjà présent est conservé au démarrage ; éditer le JSON ne met pas à jour les comptes existants. Voir la [documentation Keycloak sur l'import](https://www.keycloak.org/server/importExport). Le volume `keycloak_data` est conservé. Les URL publiques et les URL JWKS internes restent distinctes.

Les comptes de démonstration sont `client@safepay.tn`, `receiver@safepay.tn`, `analyste@safepay.tn` et `admin@safepay.tn`. Utiliser les identifiants de démonstration fournis avec le projet ; ne jamais y remplacer les valeurs par des secrets réels suivis par Git.

```powershell
pwsh -File scripts/New-ValidationEnvironment.ps1
docker compose -p safepay-validation -f .local/validation/compose.json up -d --build
pwsh -File scripts/Test-ValidationInfrastructure.ps1
pwsh -File scripts/Test-KeycloakPersistence.ps1
pwsh -File scripts/Test-ValidationTransfers.ps1
```

La copie utilise ses propres volumes, réseau et noms de conteneurs, avec frontend 24200, Gateway 28090 et Keycloak 28099. Le test de transfert crée exclusivement des soldes fictifs dans cette copie. Le test de persistance modifie temporairement un téléphone puis le restaure. Arrêter une copie avec `docker compose ... stop` conserve ses volumes.

La matrice CRUD, les limites H2 restantes, les résultats et le rollback sont détaillés dans le [bilan des phases 1 et 2](Documentation/validation_phases_1_2.md). Prometheus et Grafana ne sont pas installés pendant cette phase et n'ont donc pas d'URL d'accès.

Les lancements individuels et `Backend/compose.yaml` restent des configurations distinctes, non couvertes par la validation du Compose racine.

Pour la validation Gateway / Eureka / Circuit Breaker :

1. Démarrer les bases de données nécessaires aux services concernés.
2. Démarrer **Eureka Server**.
3. Démarrer les microservices à tester et vérifier leur enregistrement dans Eureka.
4. Démarrer l'**API Gateway**.
5. Envoyer des appels REST à travers la Gateway.
6. Pour la répartition de charge, lancer une deuxième instance d'un même service et répéter les appels.
7. Pour le Circuit Breaker, simuler une indisponibilité puis vérifier la réponse de fallback.

**Prérequis selon les modules :** JDK et Maven pour les services Java/Spring Boot, environnement Python pour les éventuels services Python, MySQL ou bases correspondantes, Docker/Compose si utilisés.

**Bonne pratique :** ne jamais publier de mots de passe, tokens, fichiers `.env`, bases de données locales ou secrets dans le dépôt.

## 10. Répartition de l'équipe

| Membre | Responsabilité principale |
|---|---|
| Rahmouni Yassmine | MS1 — User Service |
| Bougacha Mohamed Aziz | MS2 — Wallet Service |
| Kobbi Yosr | MS3 — Payment Service |
| Mhiri Mohamed Fedi | MS4 — Card Service |
| Toute l'équipe | MS5 — Fraud Detection ; intégration et validation transverses |

**Encadrante :** Ben Salah Ons  
**Année universitaire :** 2026–2027

## 11. Avancement du projet

- [x] Définition du sujet, des acteurs et des fonctionnalités.
- [x] Conception de l'architecture cible et du découpage en microservices.
- [x] Définition des modèles de données et des contrats d'API dans le document technique.
- [x] Développement des cinq domaines de microservices et premiers tests fonctionnels.
- [x] Mise en place d'Eureka Server et de l'API Gateway pour la validation.
- [x] Préparation et exécution des tests de routage dynamique, Load Balancing et Circuit Breaker/fallback.
- [ ] Consolidation des échanges synchrones/asynchrones entre tous les services.
- [ ] Intégration complète de Keycloak/JWT et des contrôles d'accès.
- [ ] Finalisation et intégration du frontend.
- [ ] Conteneurisation et tests de bout en bout de l'ensemble de la plateforme.

> Les fonctionnalités de validation (Gateway, découverte, Load Balancing et résilience) sont distinctes de l'intégration complète, de la sécurité et de la mise en production de la plateforme.

---

**SafePay** — Projet pédagogique de conception d'une plateforme de paiement numérique sécurisée. Aucun service bancaire réel n'est intégré à ce stade.
