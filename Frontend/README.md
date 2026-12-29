# Connexion Keycloak du frontend

Le frontend utilise le flux OpenID Connect **Authorization Code + PKCE S256** avec le client public `safepay-frontend` du realm `SafePay`. La page de connexion est servie par Keycloak. Après le retour, `keycloak-js` conserve le jeton en mémoire et le renouvelle avant les appels `/api/**`. L'intercepteur Angular ajoute `Authorization: Bearer <JWT>` à ces appels. Le profil `/api/users/me` fournit l'UUID métier utilisé par les écrans portefeuille, paiement et carte.

## Lancement local

1. Démarrer Keycloak, la passerelle et le User Service avec `docker compose up --build -d` à la racine du projet.
2. Ouvrir `http://localhost:4200/#/compte`, puis choisir **Se connecter avec Keycloak**.
3. Utiliser un compte de démonstration du realm, par exemple `client@safepay.tn` / `client123`.
4. Pour le serveur Angular local : `npm ci` puis `npm start` dans `Frontend/`. Il utilise aussi le port 4200 ; arrêter le conteneur frontend avant de le lancer.

La configuration locale cible Keycloak à `http://localhost:8099` et le frontend à `http://localhost:4200` (ou `127.0.0.1:4200`). L'URL publique Keycloak est définie dans `public/runtime-config.js`, copié dans le build sous `/runtime-config.js`. Pour un déploiement HTTPS, remplacer ce fichier par une URL Keycloak publique `https://...`, adapter les `redirectUris` / `webOrigins` du client `safepay-frontend` et l'issuer JWT attendu par la Gateway et les services. Le frontend refuse une URL Keycloak HTTP lorsqu'il est servi en HTTPS.

Si le realm `SafePay` existait déjà dans un volume Keycloak, l'import `--import-realm` ne remplace pas sa configuration. Vérifier alors le client public `safepay-frontend` (Standard Flow et PKCE S256) et les comptes de service Wallet, Payment, Card et Fraud avec le rôle `SERVICE`, ou importer le realm dans une instance neuve. Le realm persistant utilisé pour les essais a été synchronisé. Le frontend ne contient aucun secret de client.

L'inscription est activée dans l'export du realm et le frontend propose le lien d'inscription Keycloak. La Gateway, User, Wallet, Payment et Card valident les JWT ; Fraud Service protège ses routes d'administration avec le rôle `FRAUD_ANALYST` et son API interne avec `SERVICE`. Les appels internes protégés utilisent des jetons de service. Les écrans métier utilisent l'UUID du profil User et les services vérifient la propriété des ressources.
