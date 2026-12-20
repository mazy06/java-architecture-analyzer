<div align="center">

<img src="docs/icon.svg" alt="" width="96">

# Java Architecture Analyzer

**Montre l'architecture réelle d'un projet Java, explique ce qui s'en écarte avec des schémas, et écrit le test ArchUnit qui la protège.**

[Installation](#installation) · [Utilisation](#utilisation) · [Règles](#règles) · [Limites](#limites)

[![build](https://github.com/mazy06/java-architecture-analyzer/actions/workflows/build.yml/badge.svg)](https://github.com/mazy06/java-architecture-analyzer/actions/workflows/build.yml)
[![version](https://img.shields.io/github/v/release/mazy06/java-architecture-analyzer?label=version)](https://github.com/mazy06/java-architecture-analyzer/releases/latest)
![Java 17+](https://img.shields.io/badge/Java-17%2B-orange)
![ArchUnit](https://img.shields.io/badge/test-ArchUnit-14213d)
![macOS · Windows · Linux](https://img.shields.io/badge/macOS%20%C2%B7%20Windows%20%C2%B7%20Linux-lightgrey)
[![Licence MIT](https://img.shields.io/badge/licence-MIT-lightgrey)](LICENSE)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/apercu-sombre.png">
  <img src="docs/apercu-clair.png" alt="Vue d'ensemble : chiffres du projet, carte des couches avec les liens interdits en rouge, et points à corriger en premier" width="850">
</picture>

[Application de bureau](https://github.com/mazy06/java-architecture-analyzer/releases/tag/desktop-1.1.0) · [Code signing policy](CODE_SIGNING.md)

</div>

## Pourquoi

L'architecture prévue au départ se perd vite : un contrôleur lit la base, deux modules finissent par s'utiliser en rond. ArchUnit sait empêcher cela, mais il faut d'abord savoir quelles règles écrire.

L'analyseur lit les classes compilées, reconnaît l'architecture du projet et vérifie les règles qui lui correspondent. Tu choisis celles à garder, il écrit le test.

## Fonctionnalités

- **Carte** des couches ou des packages, avec les liens interdits en rouge. Un clic montre les classes concernées.
- **Matrice des dépendances** et **mesures** par package : instabilité, abstraction, équilibre.
- **Cycles**, avec le lien le plus simple à couper.
- **Règles** expliquées chacune par un schéma, avec les classes de ton projet.
- **Évolution** : compare deux rapports pour voir les règles qui progressent et celles qui se dégradent.
- **Test ArchUnit** prêt à copier. Les écarts déjà présents sont mis de côté : seuls les nouveaux font échouer le build.
- **Trois styles reconnus** : en couches, hexagonal et par fonctionnalité.
- **Rapport dans un seul fichier HTML**, clair ou sombre. Rien n'est envoyé sur Internet.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/regles-sombre.png">
  <img src="docs/regles-clair.png" alt="Page des règles : familles, schéma d'un contrôleur qui saute le service, et code ArchUnit" width="850">
</picture>

## Installation

Il faut Java 17 ou plus. Télécharge `java-architecture-analyzer.jar` depuis la [dernière version](https://github.com/mazy06/java-architecture-analyzer/releases/latest), ou en ligne de commande :

```bash
curl -LO https://github.com/mazy06/java-architecture-analyzer/releases/latest/download/java-architecture-analyzer.jar
```

Ce fichier fonctionne seul, sur macOS, Windows et Linux.

## Utilisation

Compile d'abord ton projet, avec ses tests : `mvn test-compile` ou `gradle testClasses`. Puis :

```bash
java -jar java-architecture-analyzer.jar ~/mon-projet
```

Ouvre ensuite `rapport-architecture.html`. Pour essayer tout de suite, le dossier `examples/boutique` contient une application avec des défauts volontaires :

```bash
mvn -f examples/boutique/pom.xml test-compile
java -jar java-architecture-analyzer.jar examples/boutique
```

| Option | Effet |
|---|---|
| `--output FICHIER` | Nom du rapport (par défaut `rapport-architecture.html`) |
| `--test DOSSIER` | Écrit aussi `ArchitectureTest.java`, par exemple dans `src/test/java` |
| `--compare FICHIER` | Rapport plus ancien à comparer avec le projet actuel |
| `--no-regression` | Avec `--compare`, code de sortie 1 si une règle est moins respectée qu'avant |
| `--package NOM` | Package racine, s'il est mal reconnu |
| `--style S` | `couches`, `hexagonale` ou `fonctionnalite`, si l'architecture est mal reconnue |
| `--strict` | Les écarts déjà présents font échouer le test généré |

### Suivre les progrès

Garde un rapport, puis compare le projet avec lui quelques semaines plus tard :

```bash
java -jar java-architecture-analyzer.jar ~/mon-projet --output mars.html
java -jar java-architecture-analyzer.jar ~/mon-projet --output avril.html --compare mars.html
```

Le nouveau rapport contient une page **Évolution**, avec les classes corrigées et les nouveaux écarts de chaque règle.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/evolution-sombre.png">
  <img src="docs/evolution-clair.png" alt="Page Évolution : pour chaque règle, le nombre d'écarts avant et maintenant" width="850">
</picture>

### Ajouter le test à ton projet

Le test généré a besoin d'ArchUnit et de JUnit 5 :

```xml
<dependency>
  <groupId>com.tngtech.archunit</groupId>
  <artifactId>archunit-junit5</artifactId>
  <version>1.4.1</version>
  <scope>test</scope>
</dependency>
```

Au premier lancement, ArchUnit enregistre les écarts existants dans `archunit_store`. Ajoute ce dossier à Git : la liste se réduit à mesure que tu corriges.

## Règles

L'outil ne propose que les règles qui ont un sens pour ton projet.

| Famille | Ce qui est vérifié |
|---|---|
| **Clean Architecture** | Sens des dépendances entre contrôleurs, services, repositories et domaine, domaine sans Spring ni JPA, aucun cycle, pas d'entité JPA dans l'API, transactions hors des contrôleurs |
| **DDD** | Chaque module garde ses repositories, objets valeur et événements non modifiables, domaine sans setter public |
| **SOLID** | Injection par constructeur, aucune dépendance vers une classe « Impl » |
| **Clean Code** | Pas d'exception générique, de champ public modifiable ni d'écriture dans la console, `java.time` pour les dates, loggers privés, noms des contrôleurs, pas d'outil de test en production |
| **Tests** | Chaque service est utilisé par un test, tests bien nommés et rangés avec leur classe |

### Signaux

Un signal indique où regarder, sans prouver une erreur. Il apparaît dans le rapport, mais n'entre dans le test que si tu l'actives.

| Famille | Limite conseillée |
|---|---|
| **SOLID** | 7 dépendances injectées par classe, 10 méthodes par interface |
| **Clean Code** | 5 paramètres par méthode |
| **KISS** | 20 classes du projet utilisées par classe, 30 méthodes par classe, 2 classes parentes |
| **Tests** | Aucun test désactivé |

## Limites

- Les couches sont reconnues au nom des packages (`controller`, `service`, `repository`, `domain`…). Un projet rangé autrement aura surtout la vue par package.
- L'outil montre des écarts, pas des intentions : une exception peut être voulue. Désactive alors la règle.
- Il ne peut pas savoir si un test a été écrit avant le code (TDD), ni si un scénario décrit bien le besoin (BDD).
- Dans un projet à plusieurs modules Maven ou Gradle, place le test dans le module qui dépend de tous les autres.
- Une classe renommée ou déplacée apparaît dans l'évolution comme un écart corrigé et un nouveau.
- ArchUnit s'arrête à 100 cycles par règle.
- Sur plusieurs milliers de classes, l'analyse peut dépasser une minute.

## Développement

```bash
mvn package
```

Le résultat est `target/java-architecture-analyzer.jar`.

## Licence

[MIT](LICENSE)
