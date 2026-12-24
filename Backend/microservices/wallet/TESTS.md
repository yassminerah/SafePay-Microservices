# SafePay Wallet — Tests automatisés

Depuis le dossier wallet, exécuter ` .\mvnw.cmd test ` sous PowerShell ou `bash mvnw test` sous Linux.
Les rapports Surefire sont dans `target/surefire-reports`.
15 méthodes de test : 11 intégration métier/JPA et 4 tests unitaires du listener.
Le profil test utilise H2 en mémoire, désactive Eureka et le démarrage des consommateurs RabbitMQ, et remplace UserClient et OutboxPublisher par des mocks. Aucun serveur externe n'est nécessaire pour ces tests. Les tests ne valident pas le transport HTTP Feign réel ni le transport RabbitMQ réel.
Le code de production et le pom.xml sont conservés. L'archive exclut les données locales, .git, .idea et target. Copier uniquement src/test dans le projet existant pour conserver les données et l'historique Git.
Exécution non vérifiée dans l'environnement de préparation : Maven et ses dépendances ne sont pas disponibles et le dépôt distant est inaccessible.
