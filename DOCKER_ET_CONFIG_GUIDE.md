# SafePay — Docker Compose Multi-Conteneurs & Spring Cloud Config

Guide rapide pour exécuter SafePay avec **Docker Compose** (local, Docker Hub, KillerCoda) et **Spring Cloud Config Server** (`:8888`).

## 1. Spring Cloud Config Server (`Backend/config-server`)

Le serveur fonctionne en mode **`native`** par défaut (aucun dépôt Git externe requis). Les fichiers centralisés se trouvent dans :
`Backend/config-server/src/main/resources/config/`

- `application.properties` / `application-docker.properties` : configuration partagée (Eureka, RabbitMQ, Actuator `refresh`)
- `user-service.properties` / `user-service-docker.properties`
- `wallet-service.properties` / `wallet-service-docker.properties`
- `payment-service.properties`
- `card.properties` / `card-docker.properties`
- `Gateway.properties` *(respecter le `G` majuscule de `spring.application.name=Gateway`)*

### Vérifier Config Server dans le navigateur
- `http://localhost:8888/actuator/health`
- `http://localhost:8888/user-service/default`
- `http://localhost:8888/user-service/docker`
- `http://localhost:8888/card/docker`
- `http://localhost:8888/Gateway/default`

### Rafraîchir une propriété à chaud (sans redémarrer)
```powershell
curl.exe -X POST http://localhost:8086/actuator/refresh
```

### Passer en mode dépôt Git externe (optionnel)
```powershell
$env:CONFIG_SERVER_BACKEND="git"
$env:SPRING_CLOUD_CONFIG_SERVER_GIT_URI="https://github.com/<compte>/safepay-config"
```

---

## 2. Docker Compose multi-conteneurs (local)

Sur un poste où `8761`, `5672`, `15672` ou `3307` sont indisponibles, utiliser `docker compose -f docker-compose.yml -f docker-compose.local-test.yml up -d --build`. La variante publie Eureka sur `18761`, RabbitMQ sur `5673` / `15673`, MySQL sur `13307`, User sur `18086`, Wallet sur `18088`, Payment sur `18087`, Card sur `18084` et Gateway sur `18090`. Le [compte rendu du test local](Documentation/test_deploiement_local.md) détaille les résultats et les blocages fonctionnels.

```powershell
# (Optionnel) personnaliser les variables
Copy-Item .env.example .env

# Construire et démarrer toute la plateforme
docker compose up --build -d

# Vérifier les conteneurs
docker ps
```

### URLs locales
| Service | URL |
|---|---|
| Frontend Angular | http://localhost:4200 |
| API Gateway | http://localhost:8090/api/gateway/routes |
| Eureka Server | http://localhost:8761 |
| Config Server | http://localhost:8888/actuator/health |
| Keycloak | http://localhost:8099 (`admin` / `admin`) |
| RabbitMQ UI | http://localhost:15672 (`wallet` / `wallet-dev`) |

---

## 3. Pousser vers Docker Hub & lancer sur KillerCoda

```powershell
docker login
docker compose build
docker compose push
```

Sur **KillerCoda** (`https://killercoda.com/` → Playgrounds → Ubuntu) :
1. Créer `docker-compose.yml` et coller le contenu de **`docker-compose.killercoda.yml`** (sans aucune directive `build:`).
2. Lancer : `docker compose up -d`
3. Vérifier : `docker ps`
4. Ouvrir **Traffic / Ports** → `Custom Ports` : `8761` (Eureka), `8888` (Config Server), `8090` (Gateway), `4200` (Frontend).

> **Keycloak sur KillerCoda** : importer `Backend/microservices/user-service/keycloak/SafePay-realm.json` via `http://<url-8099>/` → **Manage realms** → **Create realm** → **Browse**.
