# 🤖 Module `adapters-in-mcp` — Model Context Protocol

Adaptateur **primaire** (IN) qui expose l'application bancaire à un **agent conversationnel (LLM)** via un serveur
[MCP](https://modelcontextprotocol.io) fourni par **Spring AI 1.1.8** (transport *Streamable HTTP*).

C'est la troisième « porte d'entrée » du domain, à côté de `adapters-in-rest` et `adapters-in-listeners` :
le domain n'a pas changé d'une ligne pour l'accueillir. C'est précisément ce que l'architecture hexagonale promet.

> 📜 L'ancienne implémentation « maison » (contrôleur JSON-RPC écrit à la main) est archivée dans
> [`docs/implementation-maison-historique.md`](docs/implementation-maison-historique.md). Elle reste utile pour comprendre
> ce que MCP fait sous le capot, mais **ne décrit plus le serveur actuel**.

---

## 📋 Ce que le serveur publie

| Primitive | Nom | Rôle |
|---|---|---|
| **Tool** | `GetAllClients` | Liste tous les clients |
| **Tool** | `GetOneClient` | Détail d'un client (`identifier`) |
| **Tool** | `GetAllComptes` | Comptes d'un client (`clientIdentifier`) |
| **Tool** | `GetOneCompte` | Détail d'un compte (`clientIdentifier`, `identifier`) |
| **Prompt** | `analyse-client` | Workflow guidé d'analyse financière d'un client (argument `clientIdentifier`) |
| **Resources** | — | *Aucune* : les handlers existent dans le code mais ne sont pas enregistrés (voir plus bas) |

Les outils sont en **lecture seule** : un LLM peut consulter les données, pas les modifier.

---

## 🏗️ Place dans l'architecture hexagonale

```
   Agent LLM (Postman, Claude, IDE…)
          │  MCP (JSON-RPC 2.0 sur HTTP)
          ▼
┌───────────────────────────┐
│  adapters-in-mcp          │   ← ce module : traduit « appel d'outil » en « appel de service métier »
│  *ToolHandler             │
└────────────┬──────────────┘
             │ ClientsService / ComptesService
             ▼
          domain  ──► ClientStorageProvider (port) ◄── adapters-out-bdd (MongoDB)
```

Règles (vérifiées par `ArchitectureRulesTest` dans le module `application`) :

- le module ne dépend **que de `domain`** (plus Spring AI / Spring Web) ;
- il ne connaît ni `adapters-out-bdd`, ni `adapters-in-rest`, ni les listeners ;
- les `*ToolHandler` reçoivent un **service métier** par injection, jamais un repository.

---

## 📦 Structure

```
adapters-in-mcp/src/main/java/com/wgt/imt/architecture/mcp/
├── McpToolsConfiguration.java      ← enregistre outils et prompt auprès de Spring AI
├── tools/
│   ├── ToolHandler.java            ← contrat commun : nom, description, type d'arguments, apply()
│   ├── clients/                    ← GetAllClientToolHandler, GetOneClientToolHandler (+ input/)
│   └── comptes/                    ← GetAllComptesToolHandler, GetOneCompteToolHandler (+ input/)
├── prompts/
│   ├── PromptHandler.java
│   └── clients/AnalyseClientPromptHandler.java
├── resources/                      ← ⚠️ hérité, non enregistré (voir ci-dessous)
└── common/                         ← ⚠️ en grande partie hérité de l'ancienne implémentation maison
```

### Comment fonctionne un outil

Chaque outil est un bean Spring qui implémente `ToolHandler` et porte une annotation `@Tool` de Spring AI :

```java
@Service
@AllArgsConstructor
public class GetAllClientToolHandler implements ToolHandler<EmptyToolArguments> {
    private final ClientsService clientsService;           // service métier du domain

    @Override
    @Tool(name = "GetAllClients", description = "Permet de récupérer tous les clients")
    public Object apply(final EmptyToolArguments arguments) throws ImtException {
        new ConstraintValidatorStep<>().validate(arguments).throwIfInvalid();   // même chaîne de validation que REST
        return this.clientsService.getAll();
    }
}
```

`McpToolsConfiguration` rassemble tous les `ToolHandler` du contexte Spring dans un `ToolCallbackProvider` :
**ajouter un outil = ajouter une classe**, sans toucher à la configuration.

### ⚠️ Piège rencontré : le prompt qui disparaît

Spring AI n'injecte que les beans de type **`List<SyncPromptSpecification>`**. Un bean `SyncPromptSpecification`
isolé est ignoré **sans erreur ni log** : `prompts/list` renvoie alors `[]`. C'est pourquoi
`McpToolsConfiguration.promptSpecifications(...)` retourne une `List`. Après un démarrage, le log doit contenir :

```
Registered tools: 4
Registered prompts: 1
```

---

## ✅ Tester le serveur

### Démarrer

MongoDB doit tourner (voir le [wiki — Installation](../../architecture_hexagonal.wiki/Installation.md)), puis depuis la racine :

```powershell
mvn -pl application -am spring-boot:run
```

Endpoint MCP : **`http://localhost:8080/mcp`** (transport *Streamable HTTP* — il n'y a pas de `/sse`).

### Avec Postman 12

1. Nouvelle requête de type **MCP**, transport **HTTP**.
2. URL : `http://localhost:8080/mcp`, puis **Load Capabilities**.
3. **Prompts** → `analyse-client` → renseigner `clientIdentifier` (UUID d'un client existant) → exécuter.
4. **Tools** → invoquer `GetAllClients`, `GetOneClient`, `GetAllComptes`, `GetOneCompte`.

Le rendu du prompt n'a pas besoin de MongoDB ; l'exécution des outils, si.

### Avec curl (pour voir le protocole à nu)

Le transport Streamable HTTP impose une **session** : on s'ouvre avec `initialize`, on récupère l'en-tête
`Mcp-Session-Id`, puis on le renvoie à chaque requête.

```bash
H='-H Content-Type:application/json -H Accept:application/json,text/event-stream'

# 1. Handshake — noter l'en-tête Mcp-Session-Id dans la réponse
curl -i -X POST http://localhost:8080/mcp $H -d '{"jsonrpc":"2.0","id":1,"method":"initialize",
  "params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"curl","version":"1"}}}'

# 2. Notification « initialized » puis découverte des capacités
curl -X POST http://localhost:8080/mcp $H -H "Mcp-Session-Id: <id>" -d '{"jsonrpc":"2.0","method":"notifications/initialized"}'
curl -X POST http://localhost:8080/mcp $H -H "Mcp-Session-Id: <id>" -d '{"jsonrpc":"2.0","id":2,"method":"tools/list"}'

# 3. Appel d'un outil — attention : les paramètres sont dans une enveloppe "arguments" (voir ci-dessous)
curl -X POST http://localhost:8080/mcp $H -H "Mcp-Session-Id: <id>" -d '{"jsonrpc":"2.0","id":3,"method":"tools/call",
  "params":{"name":"GetOneCompte","arguments":{"arguments":{"clientIdentifier":"<uuid client>","identifier":"<uuid compte>"}}}}'
```

### ⚠️ Particularité : l'enveloppe `arguments`

Les méthodes annotées `@Tool` ont un paramètre Java nommé `arguments` ; Spring AI en déduit un schéma d'entrée dont **la seule
propriété est `arguments`** (visible dans le `inputSchema` de `tools/list`). Il faut donc envoyer `{"arguments":{…}}` **à l'intérieur**
du champ `arguments` de `tools/call`. Sans cette enveloppe, le handler reçoit `null` et répond
`Impossible de valider un objet nul` (y compris pour `GetAllClients`, qui doit être appelé avec `{"arguments":{}}`).
Un LLM qui lit le schéma s'en sort ; un humain avec `curl` ou Postman, non. Piste d'amélioration : prendre directement les champs
en paramètres de la méthode `@Tool`, ou renommer le paramètre.

---

## 🗂️ Code hérité à connaître

| Élément | Statut |
|---|---|
| `resources/` (`GenresResourceHandler`, `TypesCompteResourceHandler`) | Non enregistré sur le serveur : `resources/list` renvoie `[]` |
| `common/model/input|output`, `common/validators`, `common/utils` | Modèles JSON-RPC et utilitaires de l'ancienne implémentation ; `JsonSchemaGenerator` et `JsonUtils` ne sont plus appelés que par les méthodes héritées des handlers |
| `ToolHandler.toOutput()` et `apply(Map)` | Chemin de l'ancienne implémentation, inutilisé par Spring AI |

Pistes d'exercice : publier les *resources* via Spring AI, ou supprimer le code mort sans casser les tests.

---

## 🔗 Voir aussi

- [`docs/implementation-maison-historique.md`](docs/implementation-maison-historique.md) — l'ancienne implémentation, pour comprendre MCP
- [Spécification MCP](https://modelcontextprotocol.io/specification)
- Wiki du projet : page *Architecture* (rôle des adaptateurs IN) et *Regles-Architecture* (tests ArchUnit)
