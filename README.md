| `traces` | When `true`, each request starts a trace with a `traceparent` header. Point the OpenTelemetry agents of your services to this application (`OTEL_EXPORTER_OTLP_ENDPOINT`, protocol `http/protobuf`), and `GET /api/traces/{traceId}` returns what they did. The log gives the trace ids; the latest 200 are kept in memory |
| `fake` | Fake data from [Datafaker](https://www.datafaker.net), e.g. `fake.name().firstName()`. The seed is logged; send it back as parameter `seed` to get the same values |
| `openapi-url` | OpenAPI document of the API, in JSON. `GET /api/operations?keyword=...` and the agent tools search its operations |
# Flowrunner

[![CI](https://img.shields.io/github/actions/workflow/status/nidyran/Flowrunner/ci.yml?branch=main&label=CI)](https://github.com/nidyran/Flowrunner/actions/workflows/ci.yml)
[![CodeQL](https://img.shields.io/github/actions/workflow/status/nidyran/Flowrunner/codeql.yml?branch=main&label=CodeQL)](https://github.com/nidyran/Flowrunner/security/code-scanning)
[![Coverage](.github/badges/jacoco.svg)](https://nidyran.github.io/Flowrunner/jacoco/)
[![License](https://img.shields.io/github/license/nidyran/Flowrunner)](https://github.com/nidyran/Flowrunner/blob/main/LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/nidyran/Flowrunner)](https://github.com/nidyran/Flowrunner/stargazers)

Flowrunner lets developers and testers define, configure, and run API flows — from a single request to full campaigns, headlessly in CI or interactively during dev. Business-agnostic and target-app-agnostic, built with Java, Spring Boot, and REST Assured.

> ⚠️ **Project status**: Flowrunner is actively under development and is not ready for usage yet.

## Built with

[![Java](https://img.shields.io/badge/Java-25-orange)](https://openjdk.org/projects/jdk/25/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2.0-6DB33F)](https://spring.io/projects/spring-boot)
[![REST Assured](https://img.shields.io/badge/REST_Assured-7.0.0-DF4C4C)](https://rest-assured.io/)
[![Jackson](https://img.shields.io/badge/Jackson-3.1.8-brightgreen)](https://github.com/FasterXML/jackson)

## Why this project exists

Flowrunner is a ground-up rebuild of a tool I originally wrote for a specific project — one whose dimensions were hardcoded to that project's world. This version generalizes the idea: dimensions are entirely yours to define.

I built the original as a way to speed up my own development process. Testing APIs across multiple applications — each with several layers of security, complicated authentication flows, and second factors — had become a nightmare. Before writing my own tool, I invested a lot of time in existing solutions like Postman, Karate, and many others; none of them fit the way I work as a developer. So I built one that does.

What started as an idea is now a fully working solution with many features. I'm sharing it with the community as a small return for all the tools I've been using for free since I started working in this industry.

## What a flow can do

Flows are plain Java, so a flow isn't limited to HTTP calls — it can run SQL statements, connect to databases, call AI models, perform Keycloak operations, and almost everything else you can do in Java.

The flow runner's logger will support rich, structured output:

- HTTP traces
- Raw text with multiple levels (INFO, WARN, ERROR)
- Insights from AI, rendered as Markdown
- JSON
- SQL

## Roadmap

The [feature comparison](https://nidyran.github.io/Flowrunner/comparison/flowrunner-vs-original.html) lists what Flowrunner still lacks compared with the original tool, and what it adds.

- [ ] Complete the migration of the project with the main features
- [x] Headless mode to run the existing flows and generate a report from CI
- [x] Allow defining flows in a declarative way

## Concepts

### Flow dimensions

A **dimension** describes an axis a flow can be run against. Dimensions are optional and entirely up to you — define whatever axes make sense for your use case, or none at all. Each dimension has:

- `key` — the identifier used to reference the dimension
- `name` — a human-readable label
- `defaultValue` — optional value used when none is supplied at run time
- `required` — whether a value for this dimension must be supplied to run the flow (defaults to `false`)
- `children` — optional list of nested sub-dimensions

Dimensions can nest: a dimension's `children` are themselves dimensions, so hierarchies like environment → application → channel can be expressed as a single tree instead of a flat list, with the tree structure itself expressing the parent/child relationship.

Example values for a typical hierarchy:

- **Environment** — e.g. `local`, `dev`, `uat`
- **Application** — e.g. `Customer`, `Backoffice`, `Customer Service App`
- **Channel** — e.g. `Web`, `Mob`, `API`

Dimensions are declared under `flowrunner.flow.dimensions` in configuration:

```yaml
flowrunner:
  flow:
    dimensions:
      - key: environment
        name: Environment
        defaultValue: local
        required: true
        children:
          - key: application
            name: Application
            required: true
            children:
              - key: channel
                name: Channel
                defaultValue: Web
                required: false
```

### Flow dimension instances

The actual configured values live under `flowrunner.flow.configuration` as a tree of **dimension instances**, bound directly to `FlowDimensionInstance` objects. Each instance has:

- `dimension` — the key of the dimension this instance belongs to (matches a `FlowDimension.key`)
- `key` — the key of the instance itself (e.g. `dev`, `customer`, `WEB`)
- `name` — an optional human-readable label
- `metadata` — an optional map of arbitrary attributes (e.g. `host`, `port`)
- `children` — instances of child dimensions under this instance

A dimension can have any number of instances at any level — several environments, several applications per environment, several channels per application:

```yaml
flowrunner:
  flow:
    configuration:
      - dimension: environment
        key: dev
        metadata:
          host: localhost
          port: 8080
        children:
          - dimension: application
            key: customer
            name: Customer
            children:
              - dimension: channel
                key: WEB
                name: Web
      - dimension: environment
        key: prod
        metadata:
          host: prod.flowrunner.dev
          port: 443
        children:
          - dimension: application
            key: customer
            name: Customer
```

### Configuration validation

At startup, the dimension tree and the configuration are validated. All errors are collected, then startup fails with a `FlowConfigurationValidationException` listing every one of them:

| Rule | Example error |
|---|---|
| Every branch contains at least one instance of each `required` dimension | `Missing required dimension 'environment[prod].application'` |
| Every instance names its dimension | `Missing dimension of instance 'environment[dev].?[customer]'` |
| An instance's dimension is declared at that level of the dimension tree | `Unknown dimension of instance 'environment[dev].aplication[customer]'` |
| Every instance has a key | `Missing instance key 'environment[?]'` |
| Instance keys don't contain dots, which separate the levels in [dimension patterns](#supported-dimension-patterns) | `Dot in instance key 'environment[v1.2]'` |
| Instance keys are unique per dimension within a branch | `Duplicate instance key 'environment[dev].application[customer]'` |
| Every dimension in the tree has a key | `Missing dimension key in schema 'environment.?'` |
| Dimension keys are unique under the same parent | `Duplicate dimension key in schema 'environment.application'` |
| A dimension key isn't repeated below itself | `Repeated dimension key in schema 'environment.region.environment'` |
| Dimension keys aren't the name of another request parameter (`type`, `path`, `method`, `authenticated`, `username`, `password`) | `Reserved dimension key in schema 'environment.type'` |

Paths are qualified by instance key, with `?` in place of a missing key. An absent optional dimension doesn't exempt its subtree: required dimensions nested below it are still reported.

Startup validation can be turned off with `flowrunner.flow.validate-on-startup: false`; `FlowConfigurationValidator.validate()` can then be invoked on demand.

Given the dimension tree above (environment and application required, channel optional), this configuration fails validation:

```yaml
flowrunner:
  flow:
    configuration:
      - dimension: environment
        key: dev
        children:
          - dimension: application
            key: customer
            name: Customer
      - dimension: environment
        key: prod
        # no application instances, but application is required
```

The `dev` branch is fine; only the `prod` branch is reported.

### Pre/post load configuration visitors

Two extension points let you hook into this validation lifecycle by registering beans that implement:

- `PreLoadConfigurationVisitor` — runs before validation. Use it to fill gaps in the configuration, or supply all of it when none is declared (e.g. resolve missing values from another source) so that validation doesn't fail on dimensions you can supply another way.
- `PostLoadConfigurationVisitor` — runs after validation succeeds. Use it to customize or extend the configuration further once it's known to be valid.

Both receive the list of root `FlowDimensionInstance` objects; instances are mutable, so visitors can adjust the tree in place. Any number of beans of each type can be registered; they run in bean order.

### Supported dimension patterns

A flow handler declares which dimension instances it can run against via `supportedDimensionsPattern()` — a regular expression matched against dot-separated instance-key paths through the configured dimension tree (e.g. `dev.customer.WEB`), one segment per dimension level. Instead of hand-writing the regex, build it fluently with `DimensionPattern`:

```java
// any environment -> customer application -> anything below
DimensionPattern.any().with("customer").build();

// dev or uat environment -> any application -> WEB channel, exactly that depth
DimensionPattern.anyOf("dev", "uat").any().with("WEB").exact().build();
```

By default a pattern also matches any deeper path below its last segment; end the chain with `exact()` to match that depth only. Keys are quoted, so regex metacharacters in instance keys are matched literally.

## Running flows

A flow is a Spring bean implementing `FlowRunnerHandler`. It runs against one **dimension path**, chosen in the UI or sent as one query parameter per dimension:

```
POST /flow/executor/handle?type=http-check&environment=local&application=customer
Content-Type: application/json

{"path": "/api/flowrunner/config"}
```

The response streams the log as server-sent events. A dimension left out takes its `defaultValue`.

```java
@Component
@RequiredArgsConstructor
public class ListOrdersHandler implements FlowRunnerHandler {

    private final FlowRequestFactory requestFactory;

    @Override
    public void run(Map<String, String> parameters) {
        List<Order> orders = requestFactory.request().path("/orders").build().getAsList(Order.class);
        FlowExecutionLogger.success("%d orders".formatted(orders.size()));
    }

    @Override
    public String supportedDimensionsPattern() {
        return DimensionPattern.any().with("customer").build();
    }

    @Override
    public String module() {
        return "Orders";
    }
}
```

| Endpoint | Purpose |
|---|---|
| `POST /flow/executor/handle` | Run the flow `type`, with its parameters as a JSON body |
| `POST /flow/executor/run-all-flows` | Run every flow supporting the path, except the manual ones |
| `POST /flow/executor/handle-api` | Send a single request (`method`, `path`, `authenticated`) |
| `POST /flow/executor/handle-curl` | Send a logged request again (`curlHash`) |
| `POST /flow/executor/cancel` | Stop an execution, by the `X-Execution-Id` header of its response |
| `POST /flow/executor/update-configuration` | Change the user of a path until the next restart |
| `GET /download/{name}` | Open a document a flow saved with `DocumentStore.attach(name, content)`, linked from its log |

There is no login, so the application only accepts connections from its own machine unless `FLOWRUNNER_ADDRESS` is set. In that case, also list its host name in `flowrunner.api.allowed-hosts`.

### Flows as scripts

A flow can also be a Groovy script, added without rebuilding the application. Scripts are read from `flows/` on the classpath and from the `flows` folder of the storage directory, at startup; sub-folders are fine. A stored script replaces a bundled one of the same type.

```groovy
flow(type: 'create-order', name: 'Create an order', module: 'Orders', supports: '.*\\.customer',
     params: [item: [description: 'What to order', required: true]]) {

    step('create') {
        def response = api POST, '/orders', body: [item: params.item], expect: [201]
        save id: response.body.id
    }
    step('wait') {
        poll(attempts: 10, every: '2s') { api(GET, "/orders/${steps.create.id}").body.status == 'READY' }
    }
}
```

`flow(...)` also takes `description`, `manual`, `authenticated`, `incognito`, `isolated`, `sinceVersion`, `untilVersion` and `tags`, with the meaning they have in `FlowRunnerHandler`.

| Verb | Purpose |
|---|---|
| `step(id, name:, continueOnFailure:) { }` | Part of the flow, with its own log section |
| `api METHOD, path, query:, headers:, form:, parts:, body:, contentType:, expect:` | Send a request; returns `status`, `headers`, `body` and `raw` |
| `apiPages METHOD, path, items:, page:, size:, firstPage:, pageSize:, maxPages:` | Send a request once per page and return the items of all pages. `items` is the JSON pointer of the list, e.g. `'/content'`; `page` and `size` name the query parameters. It stops at a page shorter than the others, or after 20 |
| `check condition, message` | Fail unless the condition holds |
| `poll(attempts:, every:) { }`, `pause '2s'` | Repeat until the result is true; wait |
| `save`, `set` | Keep values, read as `steps.<id>.<name>` and `vars.<name>` |
| `switchTo dimension, key`, `login`, `logout`, `incognito` | Change the path or the session |
| `runFlow type, name: value` | Run another flow in the same session |
| `sql statement, values...`, `sqlUpdate statement, values...` | Query or change the database of the path, with `?` for each value. The PostgreSQL driver is included |
| `file(kind, ...)` | Make a file to upload with `parts: [document: file('png', width: 800)]`: `png` or `jpeg` (`width:`, `height:`), `txt` or `pdf` (`text:`, `size:` in bytes). The parameter `seed` makes the same image again |
| `asset(name)` | A file to upload, from the `assets` folder of the storage directory |
| `attach file`, `attach name, bytes`, `info`, `success`, `warn`, `json` | Write to the log |
| `params`, `path`, `attribute(name)`, `bean(Class)`, `uuid()` | Parameters, current path and its attributes, Spring beans |

With `flowrunner.scripts.editable: true`, scripts can also be written and run from the UI. **A script can do anything the application can**, so only enable it where everyone who can reach the application may control its machine account.

### Insights

The search button of the UI opens five pages: a live feed of everything that runs, whoever started it; the operations of the OpenAPI document of a path, ready to be sent; the traces of the latest requests; statistics; and the sessions kept for later flows, which can be forgotten there. `GET /api/executions/feed` (server-sent events), `GET /api/traces` and `GET /api/sessions` return the same data. Sessions never show a token or cookie value.

### Changing the configuration at runtime

`PUT /api/flowrunner/config` replaces the dimension instances, after validating them; the UI has an editor for it. They are saved as `configuration.json` in the storage directory, **in plain text, passwords included**, and win over the properties from then on. Delete that file to return to the properties.

### AI agents

With `FLOWRUNNER_MCP=true` (or `spring.ai.mcp.server.enabled: true`), agents can list and run flows over the [Model Context Protocol](https://modelcontextprotocol.io) at `/mcp`: `list-paths`, `list-flows`, `run-flow`, `list-executions`, `flow-status`, `flow-logs`, `flow-traces`, `cancel-flow`, `send-request`, `find-operations`, `describe-operation`, `refresh-operations`, `run-suite`, `suite-status`, `cancel-suite`, `list-reports`, `get-configuration`, `save-configuration`, `get-schedule`, `set-schedule`, `list-scripts`, `validate-script`, `run-script`, `save-script`, `delete-script`, `get-statistics`, `list-sessions` and `clear-sessions`. Logs show agents the requests and responses, without the secrets described below. The tools that validate, run, save or delete a script also need `flowrunner.scripts.editable`.

### Using it as a library

Flows and logins written in Java can live in your own Spring Boot project. Install Flowrunner in your local Maven repository, then depend on it:

```xml
<dependency>
    <groupId>dev.flowrunner</groupId>
    <artifactId>flowrunner</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Your beans of type `FlowRunnerHandler`, `FlowAuthenticator` and `FlowFilter` are picked up from your own package, and your `application.yaml` replaces the one of Flowrunner. Two defaults to know: only your machine can connect unless you set `server.address`, and the MCP server is on unless you set `spring.ai.mcp.server.enabled: false`. To use the profile `headless` from a build server, also end your `main` method like the one in `examples/shared-login`, or the exit code won't tell whether a flow failed.

### Docker

```shell
docker build -t flowrunner .
docker run --rm -p 127.0.0.1:8080:8080 -v flowrunner:/data flowrunner
```

The image listens on every address of its container, so publish its port on `127.0.0.1` only, as above, unless its network is trusted.

### Attributes used by the engine

The engine reads these `metadata` entries. Each is inherited from the levels above, and a deeper level overrides it. Flows can read any other entry with `ExecutionContext.current().getPath().attribute("name")`.

| Attribute | Meaning |
|---|---|
| `base-uri` | Where the requests of the path are sent |
| `username`, `password` | User the flows log in as |
| `version` | Integer compared with the `sinceVersion()` and `untilVersion()` of flows and preconditions |
| `tags` | Comma-separated list; a flow only runs where all its `tags()` are present. Tags of all levels add up |
| `brave` | Whether preconditions that need it may change the target system |
| `suite` | Whether suites run on the path |
| `enabled` | When `false`, nothing runs on the path or below it. A deeper level can't enable it again |
| `jdbc-url`, `jdbc-username`, `jdbc-password` | Database, reached through a pool of up to 5 connections, used by `SqlClient` and the script verbs `sql` and `sqlUpdate`. Keep the password out of the URL, which isn't hidden |

Logs, reports, cURL commands and traces show `***` instead of secrets: values whose name contains one of the words of `flowrunner.api.masked-keys`, cookies, bearer tokens and the passwords of the configuration, wherever they come back. Requests are still sent, and replayed, with the real values. Three things to know: a secret under an unrelated name isn't recognized, so add its word to the list; attached documents are kept as they are; and reports written by earlier versions still hold their secrets, so delete those you don't need.

### Extension points

| Bean | Role |
|---|---|
| `FlowAuthenticator` | Logs a user in. Flows then share the login, unless they are `incognito()` or `isolated()`. Flows starting together log in once. When a request of a logged-in session gets an unexpected `401`, the user is logged in again and the request is sent once more |
| `RequestCustomizer` | Adjusts every request, e.g. adds a header |
| `FlowFilter` | REST Assured filter for the paths it supports, e.g. signs requests |
| `Precondition` | Returned by a flow: checked before it runs, may adjust the target system or skip the flow |

## Suites and reports

A suite runs every non-manual flow on every path open to it. Paths have to opt in with the attribute `suite: true`, so that a suite never reaches a system nobody meant it to.

Each run is stored under `flowrunner.storage.directory` as a web page, a JUnit XML file and a JSON summary. Reports contain the log of every flow, including request headers and bodies, so treat them as confidential.

| Endpoint | Purpose |
|---|---|
| `POST /reports/run?stopOnFailure=true&resumeFrom=...`, `POST /reports/cancel` | Start or stop a suite. Both parameters are optional: end at the first failed flow, and skip the flows before the given type; `409` when one is already running, or none is |
| `GET /reports?page=0&size=20` | Stored reports, latest first |
| `GET /reports/latest`, `GET /reports/{name}` | A report as a web page |
| `GET /reports/{name}/junit` | A report as JUnit XML |
| `GET /reports/status` | Progress and schedule |
| `PUT /reports/schedule` | Change the schedule, e.g. `{"enabled": true, "intervalSeconds": 3600}`. It survives restarts and wins over the properties |
| `GET /api/stats`, `DELETE /api/stats` | Counts of flows and responses since the last reset |

To run the suite once from a build server, without the web application:

```shell
java -jar flowrunner-exec.jar --spring.profiles.active=headless
```

The exit code is `1` when a flow failed or when there was no flow to run.

`examples/jsonplaceholder` holds a complete example: three flows that only read from a public API made for testing. GitHub Actions runs them when they change; to run them yourself, from the root of the project:

```shell
java -jar target/flowrunner-exec.jar --spring.profiles.active=headless --spring.config.additional-location=file:examples/jsonplaceholder/
```

`examples/keycloak` shows a login: its flows sign in to a local Keycloak, call it with the token, and check that a wrong password is refused. The workflow `login-example.yml` starts that Keycloak with a random password, and fails if the password or a token shows up in the reports.

`examples/shared-login` is a project of its own that uses Flowrunner as a library: one `FlowAuthenticator` logs in to the same Keycloak for all its flows. The same workflow runs three of them together, and checks in the log of Keycloak that they logged in once. A fourth waits until its login has expired and goes on with a new one.

## Properties

| Property | Type | Default | Description |
|---|---|---|---|
| `flowrunner.flow.dimensions` | list of `FlowDimension` | empty | The dimension tree describing the axes flows can be run against. |
| `flowrunner.flow.dimensions[].key` | string | — | Identifier used to reference the dimension. Required, and unique under the same parent. |
| `flowrunner.flow.dimensions[].name` | string | — | Human-readable label. |
| `flowrunner.flow.dimensions[].defaultValue` | string | — | Value used when none is supplied at run time. |
| `flowrunner.flow.dimensions[].required` | boolean | `false` | Whether an instance of this dimension must be configured in every branch. |
| `flowrunner.flow.dimensions[].children` | list of `FlowDimension` | empty | Nested sub-dimensions. |
| `flowrunner.flow.configuration` | list of `FlowDimensionInstance` | empty | The configured dimension instances, validated against the dimension tree at startup. |
| `flowrunner.flow.configuration[].dimension` | string | — | Key of the dimension this instance belongs to. Required, and declared at the same level of the dimension tree. |
| `flowrunner.flow.configuration[].key` | string | — | Key of the instance itself (e.g. `dev`, `customer`). Required, without dots, and unique per dimension within a branch. |
| `flowrunner.flow.configuration[].name` | string | — | Human-readable label. |
| `flowrunner.flow.configuration[].metadata` | map | empty | Arbitrary attributes of the instance (e.g. `host`, `port`). |
| `flowrunner.flow.configuration[].children` | list of `FlowDimensionInstance` | empty | Instances of child dimensions under this instance. |
| `flowrunner.flow.validate-on-startup` | boolean | `true` | Whether the configuration is validated (and the pre/post load visitors run) at application startup. |
| `flowrunner.execution.timeout` | duration | `10m` | Longest time one flow may run. |
| `flowrunner.http.connect-timeout` | duration | `10s` | Longest time to connect to a target system. |
| `flowrunner.http.read-timeout` | duration | `30s` | Longest time to wait for a response. |
| `flowrunner.http.relaxed-https` | boolean | `false` | Whether certificates are accepted without being verified. |
| `flowrunner.api.masked-keys` | list | `password`, `passwd`, `secret`, `token`, `authorization`, `api-key`, `cookie`, `session-id` | Values whose name contains one of these words are hidden in the configuration endpoint, logs, reports and traces. Your list replaces the default one.| Metadata whose key contains one of these words is hidden by the configuration endpoint. |
| `flowrunner.suite.parallelism` | integer | `1` | How many flows of a suite run at the same time. |
| `flowrunner.storage.directory` | path | `.flowrunner` in the home directory | Where reports, the schedule and statistics are kept. |
| `flowrunner.reports.max-reports` | integer | `100` | How many reports are kept; older ones are deleted. |
| `flowrunner.reports.schedule.enabled` | boolean | `false` | Whether suites run on a schedule, until another one is saved. |
| `flowrunner.reports.schedule.interval` | duration | `1h` | Time between two scheduled suites. |
| `flowrunner.reports.schedule.initial-delay` | duration | `1m` | Time between startup and the first scheduled suite. |
| `flowrunner.reports.ntfy.enabled` | boolean | `false` | Whether the figures of each report are sent to an [ntfy](https://ntfy.sh) topic. |
| `flowrunner.reports.ntfy.url` | string | `https://ntfy.sh` | Address of the ntfy server. |
| `flowrunner.reports.ntfy.topic` | string | — | Topic the figures are sent to. |
| `flowrunner.reports.ntfy.report-base-url` | string | — | Public address of this application, to link the report from the notification. |
| `flowrunner.samples.enabled` | boolean | `true` | Whether the sample flows are available. |
| `flowrunner.headless.enabled` | boolean | `false` | Whether the application runs the suite once and exits. |
| `flowrunner.scripts.location` | string | `classpath*:flows/**/*.groovy` | Where the scripts shipped with the application are. |
| `flowrunner.scripts.editable` | boolean | `false` | Whether scripts can be written and run over HTTP, see the warning above. |
| `flowrunner.api.allowed-hosts` | set | `localhost`, `127.0.0.1`, `[::1]` | Host names the application answers to. Add its public name when it is reached from other machines. |

## Known issues

- **`@PropertySource` / `@TestPropertySource` don't support YAML files** — test classes can't load their YAML fixtures through `@TestPropertySource(locations = ...)`; Spring Boot declined shipping a built-in `YamlPropertySourceFactory` because it couldn't honor `spring.config.activate.on-profile`, `spring.config.import` or multi-document YAML. Workaround: tests select their fixture with `@SpringBootTest(properties = "spring.config.location=classpath:/<fixture>.yaml")`, which routes through Spring Boot's full YAML processing. See [spring-boot#33434](https://github.com/spring-projects/spring-boot/issues/33434) and [spring-boot#42603 (declined)](https://github.com/spring-projects/spring-boot/pull/42603).
