# Validation SafePay — phase 3

## Perimetre et restauration

Les phases 1 et 2 ne sont pas recommencees. Branche : `fix/validation-safepay`. Point de restauration avant les modifications metier : `safepay-before-phase3-20261228` (commit `3d966ac`). Les fichiers IntelliJ du dossier parent restent hors intervention. Aucun push ni suppression de volume n'est autorise.

Le cycle Payment propose a ete presente : retrait des PUT/DELETE generiques, maintien des POST de reprise et d'annulation, confirmation de l'annulation aupres de Wallet et rapprochement apres timeout. L'utilisateur l'a explicitement autorise en repondant « Oui, valider et conserver ces corrections Payment ». Aucun remboursement n'est implemente : il exigerait une transaction compensatoire distincte, tracee et une nouvelle validation de ses regles.

## Conformite existante preservee

- User : MySQL persistant, identite issue du JWT, unicite email/Keycloak, KYC et statuts, outbox des changements de compte.
- Wallet : mouvements debits/credits dedies, absence de decouvert, verrous et idempotence des transferts, historique conserve et conversion existante.
- Card : plafonds DAILY/MONTHLY cumules, verification des comptes suspendus au deblocage, outbox `card.blocked`, tokens de carte non exposes dans les DTO.
- Payment : orchestration User/Card/Fraud/Wallet, controles antifraude obligatoires, mise en revue sans debit, etats existants, cle d'idempotence et operationId Wallet stable.
- Fraud : moteur de regles existant, seuils inchanges, alertes clients filtrees par proprietaire, decisions analystes avec identite JWT et outbox.
- Infrastructure : ports, volumes, realm Keycloak et chaine de demarrage de la phase 2 conserves. Les seules extensions du routage concernent les nouvelles API administratives.

## Matrice CRUD avant / apres

| Service | Avant | Apres phase 3 |
|---|---|---|
| User | Creation/lecture/profil/KYC/statut ; CLOSED sans controles financiers | Lecture admin par ID, fermeture logique idempotente exigeant suspension puis ressources cloturees et absence de paiement en attente ; aucune suppression SQL |
| Wallet | Creation/lecture/mouvements ; pas de modification de libelle ni cloture publique | Libelle modifiable seul ; blocage client/admin trace ; deblocage ADMIN motive ; cloture logique a solde nul, sans blocage non resolu, paiement en cours ou carte non resiliee |
| Card | Creation/lecture/plafond/blocage ; TERMINATED existe sans operation publique | Resiliation definitive idempotente, refus si reservation en cours ; API admin dediees soumises aux memes regles ; historique conserve |
| Payment | POST/GET/retry/cancel ; PUT/DELETE generiques encore codes mais interdits | POST/GET/retry/cancel conserves ; aucun CRUD generique de statut ni suppression ; annulation confirmee dans Wallet et serialisee avec l'execution |
| Fraud | Creation interne, consultation et decisions historisees | Decisions concurrentes serialisees dans PostgreSQL ; historique expose seulement a l'analyste ; aucune suppression ni modification libre d'un resultat |

Un DELETE financier signifie ici une fermeture logique de ressource, pas un effacement. Payment conserve son POST d'annulation : l'equivalence avec le CRUD conventionnel doit etre expliquee et acceptee par l'enseignant. Aucun archivage Fraud n'est ajoute sans besoin fonctionnel etabli ; une alerte resolue reste consultable avec ses preuves.

## Regles de concurrence et erreurs

Wallet ferme une ressource sous le meme verrou SQL que ses mouvements. Un blocage positif conserve les fonds et interdit les nouveaux mouvements. Le motif, l'auteur JWT et la date sont conserves dans `wallet_status_history` et les metadonnees du blocage. Une reactivation de compte ne leve que les blocages poses par la suspension du compte ; elle ne leve pas un blocage client, administratif ou ancien dont l'origine est inconnue. ADMIN fournit un motif de resolution et le compte doit etre eligible avant deblocage. Un blocage non resolu interdit la cloture, meme a solde nul.

La cloture exige de resilier les cartes associees au prealable. Card conserve une barriere par portefeuille afin qu'une creation de carte ayant commence avant la cloture ne puisse pas s'enregistrer apres celle-ci. Les reservations Card ne sont plus abandonnees automatiquement apres trente minutes : un timeout ne prouve pas un echec. Une reservation incertaine reste engagee jusqu'a un resultat Payment confirme.

La fermeture User exige d'abord SUSPENDED, puis tous les portefeuilles CLOSED, toutes les cartes TERMINATED et aucun paiement PENDING/PENDING_REVIEW. Des barrieres durables de creation sont posees dans Wallet, Card et Payment. En cas d'echec partiel ou de panne, le compte reste suspendu ; une nouvelle tentative complete la fermeture, ou une reactivation administrative libere les barrieres. Les JWT existants peuvent encore permettre la consultation historique ; les controles metier et les ressources closes refusent les nouvelles operations.

Payment verrouille sa ligne pendant une execution ou annulation. Wallet conserve une barriere durable d'annulation sous les verrous des deux portefeuilles. Si le transfert est deja execute, un resultat EXECUTED empeche une fausse annulation ; Payment rapproche l'etat avec le debit existant. Si Wallet est injoignable, aucune annulation ni aucun refus financier n'est declare definitif sans confirmation. Les transitions terminales ne peuvent pas etre reecrites, et le verrou de transition evite les doublons d'historique/outbox lors d'evenements concurrents.

Le modele actuel ne definit ni decouvert autorise ni entite de litige. Aucun faux controle sur des engagements inexistants n'a ete invente : solde strictement nul, statuts, paiements en attente et autorisations de cartes sont controles. Un futur module de litige devra devenir une condition obligatoire de la cloture avant son activation.

## Permissions backend

| Operation | CLIENT | ADMIN | FRAUD_ANALYST | SERVICE |
|---|---|---|---|---|
| Profil courant | Son profil | Son profil | Son profil | Selon contrat existant |
| Liste/lecture admin User, KYC/statut/fermeture | Non | Oui | Non | Non |
| Wallet lecture/libelle/blocage/cloture | Ses ressources | API admin dediees | Non | Pas via API client |
| Wallet deblocage | Non | Motif de resolution et compte eligible | Non | Non, y compris l'ancien endpoint interne |
| Card lecture/plafond/blocage/resiliation | Ses cartes | API admin dediees, memes regles | Non | Validations internes seulement |
| Payment creation/lecture/retry/cancel | Ses paiements | Pas de modification financiere arbitraire | Non | Evenements et lectures internes autorises |
| Alertes client | Les siennes | Pas de privilege analyste implicite | Non via API client | Non via API client |
| Alertes/decisions/historique analyste | Non | Seulement si role analyste attribue | Oui | Pas de decision humaine |
| Preparation/liberation d'une fermeture de compte | Non | JWT delegue par User aux routes internes dediees | Non | Non |

La Gateway et chaque service verifient les permissions. Les routes internes restent absentes des routes publiques de la Gateway. Les raisons et identites d'audit sont issues des requetes validees et du JWT, jamais d'un `X-User-Id` fourni par le client.

## API nouvelles et codes attendus

| Service | Endpoints |
|---|---|
| User | GET et DELETE `/api/admin/users/{id}` |
| Wallet client | GET/PATCH/DELETE `/api/wallets/{id}`, PATCH `/api/wallets/{id}/block`, GET `/api/wallets/{id}/status-history` |
| Wallet admin | GET `/api/admin/wallets`, PATCH `/{id}/block`, `/{id}/unblock`, DELETE `/{id}`, GET `/{id}/status-history` |
| Card client | DELETE `/api/cards/{id}` |
| Card admin | GET `/api/admin/cards`, GET/DELETE `/{id}`, PATCH `/{id}/block`, `/{id}/unblock`, PUT `/{id}/limit` |
| Fraud analyste | GET `/api/admin/fraud/alerts/{id}/history` |

Les DELETE User/Wallet/Card reussis retournent 204, les modifications 200 et les creations 201. Payment conserve 202 pour l'attente et 422 pour les refus metier, dont le solde insuffisant. Autres codes : 400 requete invalide, 401 JWT absent/invalide, 403 role ou proprietaire incorrect, 404 ressource absente, 409 conflit d'etat ou operation concurrente, 503 controle obligatoire indisponible. Une annulation qui rapproche un debit deja execute retourne 409 avec le paiement conserve COMPLETED.

## Architecture et fichiers a montrer

Les controllers valident les DTO et les roles/proprietaires ; les services appliquent les regles et les transactions ; les repositories prennent les verrous et consultent les donnees. Les mappers/DTO existants sont conserves, et les histories sont projetees en DTO. Les exceptions centralisees traduisent les conflits et les erreurs sans exposer de SQL ou de stack trace. FastAPI conserve ses services/repositories/schemas et son traitement natif des erreurs.

| Microservice | Fichiers de code pour la demonstration | Choix a expliquer | Modification pratique possible |
|---|---|---|---|
| User | `UserController`, `AdminUserController`, `UserService`, `AccountClosureChecks`, `UserRepository`, `User` | Identite JWT vs profil MySQL ; fermeture sous conditions ; conservation des UUID | Ajouter une validation de longueur d'un champ DTO et montrer le 400 |
| Wallet | `WalletController`, `AdminWalletController`, `WalletServiceImpl`, `WalletRepository`, `TransferCancellation`, `WalletStatusHistory` | Solde non modifiable par CRUD ; verrouillage ; blocage vs cloture ; annulation durable | Modifier la longueur maximale du libelle, reexecuter le test correspondant |
| Card | `CardController`, `AdminCardController`, `CardServiceImpl`, `CardSpend`, `PaymentEventConsumer` | Plafond cumule ; reservation avant debit ; resiliation irreversible ; outbox | Ajouter une contrainte DTO de plafond et verifier le refus sans changement de carte |
| Payment | `PaymentController`, `PaymentOrchestrator`, `PaymentOperationCoordinator`, `PaymentStateService`, `PaymentRepository` | Pourquoi aucun PUT/DELETE generique ; reconciliation ; transitions immuables ; idempotence | Ajouter un test de transition interdite, sans exposer de modification libre du statut |
| Fraud | `admin_fraud.py`, `fraud_alert_service.py`, `fraud_alert_repository.py`, `entities.py` | JWT analyste ; verrou PostgreSQL ; audit unique ; moteur conserve | Ajouter un cas de test de decision repetee et montrer le 409 |

## Tests et commandes

Les resultats HTTP et le deploiement final seront ajoutes seulement apres execution. Les tests Java deja passes couvrent l'import User, les fermetures, la concurrence locale, les cartes et l'orchestrateur. La suite Python Fraud a passe 8 tests apres ajout de l'historique protege. Les seuils et scores n'ont pas ete modifies.

La construction Docker ordinaire a rencontre des echecs DNS Maven lors des reconstructions paralleles, puis un arret 137 dans la copie isolee. La copie a ete arretee pour liberer la memoire ; le principal est reste sain au controle suivant. Le script `scripts/Build-LocalImages.ps1` construit sequentiellement les JAR avec Maven hors ligne et remplace uniquement le JAR dans les images runtime locales deja validees. Cela necessite un cache Maven et des images de reference presents ; ce n'est pas une installation vierge.

```powershell
pwsh -File scripts/New-ValidationEnvironment.ps1 -Project safepay-validation-phase3
pwsh -File scripts/Build-LocalImages.ps1 -Project safepay-validation-phase3
docker compose -p safepay-validation-phase3 -f .local/validation/compose.json up -d --no-build
python scripts/test_phase3.py --project safepay-validation-phase3
```

Le script HTTP refuse un projet hors `safepay-validation-*` et les ports principaux. Il cree des comptes fictifs locaux avec mots de passe aleatoires non affiches, conserve les donnees de preuve dans la copie, et arrete uniquement des services de cette copie pour les essais de panne. Les resultats detailles restent dans `.local/phase3-results.json`, hors Git.

## Rollback et suite

Conserver tous les volumes et sauvegarder les bases avant de changer des images. Le tag avant phase 3 permet de reconstruire l'ancien code dans un checkout distinct. Les ajouts de schema sont conservateurs : colonnes nullable et nouvelles tables. Ne pas supprimer l'historique, les barrieres d'annulation ni les fermetures deja decidees pour revenir sur du code. Un retour a l'ancien orchestrateur perdrait la garantie d'annulation durable et ne doit pas etre fait alors que des paiements incertains sont encore en cours.

La phase 4 n'a pas commence : les boutons Angular de blocage/cloture/resiliation et la documentation OpenAPI detaillee seront integres apres autorisation. Les operations existantes restent accessibles dans l'interface actuelle. Prometheus et Grafana attendent la phase 5 ; aucune URL ou metrique n'est declaree validee ici.
