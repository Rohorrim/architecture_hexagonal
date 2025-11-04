# Tests d'intégration REST

[`java/com/wgt/imt/architecture/rest/ClientsAndComptesControllerIntegrationTest.java`](java/com/wgt/imt/architecture/rest/ClientsAndComptesControllerIntegrationTest.java)
exerce les endpoints des contrôleurs Clients et Comptes via Spring MVC et une
instance MongoDB réelle.

## Pourquoi Docker ?

Les tests utilisent [Testcontainers](https://testcontainers.com/) pour démarrer
automatiquement MongoDB (`mongo:8.0.4`) dans un conteneur temporaire. Cela permet
de tester le parcours HTTP jusqu'à la persistance réelle, sans mocker les
repositories ni dépendre d'une base locale partagée. Les fixtures sont chargées
avant chaque test et les collections nettoyées après chaque test ; le conteneur
est arrêté et supprimé à la fin de la suite.

Un moteur compatible Docker doit donc être démarré et accessible depuis la JVM
qui lance les tests. Un serveur MongoDB local seul ne remplace pas ce prérequis :
la suite utilise l'URI fournie par le conteneur éphémère.

## Prérequis et installation

### Développement local sous Windows

1. Activer la virtualisation matérielle dans le BIOS/UEFI : **SVM Mode** sur AMD
   ou **Intel Virtualization Technology (VT-x)** sur Intel. Après redémarrage,
   vérifier dans le Gestionnaire des tâches que la virtualisation est activée.
2. Ouvrir PowerShell en tant qu'administrateur et installer WSL 2 avec une
   distribution Linux par défaut :

   ```powershell
   wsl --install
   ```

   Au premier lancement de la distribution, terminer sa configuration en créant
   le compte Linux. Vérifier WSL avec `wsl --status` ou le mettre à jour avec
   `wsl --update`.
3. Installer et démarrer [Docker Desktop](https://docs.docker.com/desktop/setup/install/windows-install/)
   avec le backend WSL 2. Vérifier que **Use the WSL 2 based engine** est activé
   et, si nécessaire, activer l'intégration pour la distribution Linux utilisée.
4. Vérifier que le moteur Docker est démarré et joignable :

   ```powershell
   docker info
   ```

### Intégration continue

Sur un runner GitHub-hosted Linux comme `ubuntu-latest`, Docker est déjà
disponible. Sur un runner auto-hébergé ou un autre fournisseur CI, installer et
démarrer un moteur Docker compatible, puis s'assurer que l'utilisateur qui
exécute Maven peut y accéder. Le runner doit également pouvoir télécharger
l'image MongoDB si elle n'est pas déjà présente.

## Exécution

Depuis la racine du dépôt, lancer uniquement la suite d'intégration :

```shell
mvn -pl application -am -Dtest=ClientsAndComptesControllerIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Ou lancer toute la suite de tests :

```shell
mvn test
```

Le premier lancement peut prendre plus longtemps, car Docker doit télécharger
l'image MongoDB. Aucun service MongoDB local n'est à configurer : Testcontainers
fournit l'URI et supprime le conteneur après les tests.

Si Testcontainers affiche `Could not find a valid Docker environment`, vérifier
que le moteur Docker est démarré et joignable par le même utilisateur/processus
qui lance Maven ou IntelliJ.
