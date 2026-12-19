# Integration Map

An interactive map of every Spring service in a business process and how they talk to each other: REST calls,
Kafka topics, scheduled jobs, the payloads they carry and the problems between them. The map is read from the
code of the running services, not from traffic, so it is complete from the first minute: a job that runs once a
week shows up on day one.

```
[service + starter] --GET /actuator/integrations--> [integration-map-server] --/api/*--> [UI in the browser]
```

- **`integration-map-spring-boot-starter`** — a dependency a service adds. Right after startup it scans the
  service once (Spring MVC mappings, Feign clients, `@KafkaListener`s, `@Scheduled` jobs, and the bytecode of
  every `KafkaTemplate.send(...)`), works out which outgoing calls each entry point triggers, builds OpenAPI
  schemas of every payload, and serves the result at `GET /actuator/integrations`.
- **`integration-map-server`** — collects those descriptors, joins them into one graph (Feign call ↔ endpoint,
  producer ↔ topic ↔ consumer), checks contracts, finds sensitive data, missing endpoints and dead topics, traces
  processes step by step, and serves the API and the UI.
- **`integration-map-ui`** — React app (Map · Process · Table), built into the server jar.

The demo is ten card-process services (application → enrichment → scoring → card account → embossing →
card production → notifications) with planted defects the map has to find.

## Run the demo

Docker must be running with about 6 GB of memory available to it.

```bash
docker compose up -d --build
```

The first build downloads Maven and npm dependencies and takes a few minutes. Ten JVMs then start at once; give
them a minute or two. Open **http://localhost:8090**.

Check the map against the expected links and findings (no local tools needed; it waits up to 5 minutes for all
services to report):

```bash
docker compose --profile tools run --rm verify
```

Stop everything (add `-v` to also forget the saved descriptors):

```bash
docker compose down
```

Deep links:

- Card issue, from application to plastic: http://localhost:8090/process?preset=card-issue
- Card block from the mobile app: http://localhost:8090/process?preset=card-block
- Embossing and production: http://localhost:8090/process?preset=emboss-production

Each demo service also has Swagger UI, e.g. http://localhost:18081/swagger-ui.html (ports 18081–18090;
reference-data lives under `/reference`).

### What the demo map finds

| Finding | Where |
|---|---|
| `CONTRACT_MISMATCH` ERROR | scoring → product-catalog: scoring requires `maxCreditLimit`, the catalog sends `creditLimitMax` |
| `CONTRACT_MISMATCH` WARN | `card.decision.made` → notification: the Kotlin event reads `clientPhone`, scoring never sends it |
| `ENDPOINT_NOT_FOUND` ERROR | card-production → reference-data `GET /reference/api/v1/branches/{branchCode}/delivery-address` |
| `UNRESOLVED_TOPIC` WARN | card-account's audit send (`"card.audit." + region`) |
| `NO_PRODUCER` WARN | `client.contacts.changed` |
| `NO_CONSUMER` INFO | `client.profile.updated`, `client.notification.sent` |
| `SENSITIVE_TO_EXTERNAL` WARN | scoring → credit-bureau carries `passportNumber`, `fullName`, `birthDate` |
| `NO_KNOWN_CALLER` INFO | four internal endpoints nobody in the map calls |

Plus two hubs (product-catalog, reference-data), two external systems (credit-bureau, plastic-vendor) and two
technical endpoints. `scripts/expected-demo.json` lists every expected link and finding; both `verify` and the
server's golden test read it.

## Add the starter to a real service

1. Add the dependency (Spring Boot 3.x, Java 17+):

   ```xml
   <dependency>
       <groupId>com.demo</groupId>
       <artifactId>integration-map-spring-boot-starter</artifactId>
       <version>0.1.0</version>
   </dependency>
   ```

2. Turn it on and expose the endpoint, in the sandbox profile only (the descriptor shows internal topology):

   ```yaml
   integration-map:
     enabled: true                       # default false
     team: Card Production               # optional
     description: Builds embossing files from opened card accounts   # optional
     scan-packages: []                   # optional: extra packages, e.g. a shared Feign client library
   management:
     endpoints:
       web:
         exposure:
           include: health,integrations
   ```

3. Add the service to `map-config/application.yml` of the server (see below).

That's all; no annotations are required. What it reads:

| Kind | From |
|---|---|
| `REST_IN` | every `@RequestMapping` handler of the service's own packages (context path and servlet path included; annotations on shared API interfaces count) |
| `REST_OUT` | every `@FeignClient` bean, including clients from shared libraries; `url` and `path` with placeholders resolved, or `spring.cloud.openfeign.client.config.<name>.url` |
| `KAFKA_IN` | `@KafkaListener` methods (repeatable, class-level with `@KafkaHandler`), topics, patterns and groups resolved the way Spring Kafka does |
| `KAFKA_OUT` | `send(...)` calls on `KafkaTemplate`/`KafkaOperations` found in bytecode; the topic is read from string constants, `@Value` fields and constructor parameters, `@ConfigurationProperties` getters, `static final` fields, `ProducerRecord`s, or `@IntegrationInfo(topic = ...)` |
| `SCHEDULED` | `@Scheduled` methods (cron, fixed delay, fixed rate) |
| triggers | for every entry point, the outgoing calls and sends its code reaches (static call graph through services, interface implementations, lambdas, anonymous classes, Kotlin lambdas) |
| schemas | swagger-core (the engine springdoc uses), so `@Schema` and Jakarta Validation constraints come along; Kotlin non-null properties are required |

Safety: the scan runs once, on a background daemon thread after `ApplicationReadyEvent`, never creates beans,
never touches springdoc's global swagger state (it uses its own converter and a copy of the service's
`ObjectMapper`), and turns any failure into a `SCAN_FAILED` warning instead of an exception. Until the scan is
done the endpoint answers 503 and the server retries.

**Spring Security**: permit the endpoint for the map server, e.g.
`http.authorizeHttpRequests(a -> a.requestMatchers("/actuator/integrations").permitAll())` in the sandbox
profile, or protect it with whatever the server can present (a network policy, basic auth through a reverse
proxy).

**Separate management port or base path** (`management.server.port`, `management.endpoints.web.base-path`): set
`descriptor-url` for that service in the server config, e.g.
`descriptor-url: http://my-service:8081/manage/integrations`.

### `@IntegrationInfo` (optional)

```java
@IntegrationInfo(description = "Announces a new application", technical = false)
public void publishSubmitted(ApplicationSubmittedEvent event) { ... }

@IntegrationInfo(topic = "${app.audit-topic}", payload = AuditEvent.class)  // fill a gap the scanner reports
public void publish(String region, AuditEvent event) { kafkaTemplate.send("card.audit." + region, event); }
```

It goes on controller methods, Feign interfaces and methods, listeners, scheduled methods and methods that
send. `technical = true` marks plumbing people can hide. When code and annotation disagree, the code wins and an
`ANNOTATION_MISMATCH` warning is raised. Descriptions otherwise come from swagger's `@Operation(summary)`.

## Configure the server

`map-config/application.yml` is mounted into the container at `/app/config/application.yml`. Editing it needs a
restart, not a rebuild: `docker compose restart integration-map`.

```yaml
integration-map:
  poll-interval: 30s                      # services that aren't UP are retried every 5 s (retry-interval)
  services:
    - name: application-service           # id on the map
      url: http://application-service:8080          # how the server reaches it, context path included
      public-url: http://localhost:18081            # optional, for "Open Swagger UI"
      # descriptor-url: ...                          # optional, defaults to <url>/actuator/integrations
  ui-path-patterns: ["/ui/**"]            # REST_IN audience: UI if matched, otherwise internal
  technical-path-patterns: ["/internal/admin/**"]
  hub-min-callers: 3
  sensitive-field-patterns: ["(?i)passport", "(?i)^pan$", ...]
  presets: [...]
```

### Add a preset

A preset is a name plus an entry point; the process is traced from it, nobody draws it by hand.

```yaml
  presets:
    - id: card-issue
      name: "Card issue: from application to plastic"
      description: "..."
      entry: { service: application-service, method: POST, path: /ui/api/v1/card-applications }
    - id: decisions
      name: "What happens after a decision"
      entry: { topic: card.decision.made }
    - id: nightly-embossing
      name: "Nightly embossing"
      entry: { service: embossing-service, operation: "SCHEDULED:EmbossBatchJob#buildNightlyBatch" }
```

In the Process view, "Trace from here" works on any operation and "Save as preset" copies this YAML. A preset
whose entry no longer exists stays in the list, marked broken with the reason.

### API

| | |
|---|---|
| `GET /api/graph` | services, operations, topics, externals, links (status, contract, sensitive fields), issues, presets, stats |
| `GET /api/trace?from=<service>\|<operationId>` or `from=topic:<name>` | activations with steps, links (`possible`, `inferred`, `loop`), steps |
| `GET /api/descriptors/{service}` | raw descriptor |
| `POST /api/refresh` | poll every service now |
| `GET /api/status` | `{servicesConfigured, servicesUp, operations, links, issuesBySeverity, issuesByCode}` |

The UI's TypeScript types (`integration-map-ui/src/api/types.ts`) document every field.

## Checks

| Code | Severity | When |
|---|---|---|
| `ENDPOINT_NOT_FOUND` | ERROR | Feign call to a known service, no matching endpoint |
| `CONTRACT_MISMATCH` | ERROR / WARN | reader requires a field the writer lacks (ERROR), reads an optional one it lacks (WARN; fine in REST requests), types differ (ERROR), writer enum values the reader doesn't know (WARN) |
| `NO_PRODUCER` | WARN | a topic is consumed, but no known service produces it |
| `NO_CONSUMER` | INFO | a topic is produced, but nobody in the map consumes it |
| `SENSITIVE_TO_EXTERNAL` | WARN | sensitive fields are sent to an external system |
| `NO_KNOWN_CALLER` | INFO | an internal, non-technical endpoint nobody in the map calls |
| `SERVICE_UNREACHABLE` | WARN | a service is STALE (last data kept) or NO_DATA |
| `UNRESOLVED_TOPIC`, `UNRESOLVED_URL`, `ANNOTATION_MISMATCH` | WARN | reported by the library, with code location and fix |
| `UNKNOWN_PAYLOAD`, `TRIGGERS_INCOMPLETE` | INFO | reported by the library |
| `SCAN_FAILED` | ERROR | reported by the library |

## Known blind spots

The map reads declarations and bytecode, so it can't see:

- work handed off through Spring application events, reflection, or a database table (a scheduled job that picks
  rows up is shown as "continues on schedule", an inference);
- topics or urls computed at runtime (string concatenation, method parameters, `send(Message)`, `sendDefault`) —
  reported as warnings with a hint to declare them with `@IntegrationInfo`;
- calls through JDK or library interfaces implemented by app code (e.g. `Runnable.run()` called by an executor)
  are followed only when the app code creates the nested/anonymous class or lambda itself;
- not in v1: gateways, proxies and URL rewriting (calls are assumed direct); RestTemplate, WebClient and
  RestClient; the outbox pattern; Spring Cloud Stream; WebFlux; runtime interceptors; login on the UI;
  Spring Boot 2.7 (javax) services.

Over-approximation: a virtual call goes to every app implementation, so a trace may show a branch that never
runs for a given input.

## What comes next

- Gateways and proxies: read routing config (Spring Cloud Gateway, nginx, Istio) and rewrite URLs before matching.
- RestTemplate, WebClient and RestClient calls with constant URLs, using the same bytecode approach.
- A Maven plugin that runs the core scanner at build time (`integration-map-core` has no Spring Boot dependency
  for this), and a CI check that fails on new unresolved items.
- Agent-written descriptions and process narratives from traces, reviewed by a person.
- Service discovery in the sandbox (Kubernetes labels, or services pushing their descriptor) instead of a static list.
- Field-level data classification annotations instead of name patterns.
- Shade ASM into the core jar if a host service's own ASM version ever clashes.

## Repository layout

```
pom.xml                                 parent: modules, BOMs, versions (Spring Boot 3.5.16, Spring Cloud 2025.0.3, ...)
integration-map-core/                   descriptor model, JSON, bytecode analysis (ASM); no Spring Boot
integration-map-spring-boot-starter/    auto-configuration, collectors, schemas, actuator endpoint (+ fixture tests)
integration-map-server/                 collector, graph, checks, trace, REST API, serves the UI (+ golden test)
integration-map-ui/                     React + TypeScript + Vite, @xyflow/react, elkjs, Tailwind
demo/                                   10 demo services (one Kotlin)
map-config/application.yml              server config: services, presets, rules
scripts/verify.mjs                      live verification (Node 18+, no dependencies)
scripts/expected-demo.json              expected links and findings of the demo
Dockerfile, docker-compose.yml, .env    one multi-stage build; Kafka + 10 services + map server
DECISIONS.md, PROGRESS.md               choices made where the spec left room; milestones
```

## Develop

Requires JDK 21, Maven 3.9+ and Node 22.

```bash
mvn test
```

Run the server against the Docker demo services with the UI dev server (hot reload, proxies `/api` to :8090):

```bash
cd integration-map-ui && npm ci && npm run dev
```

`npm run dev:mock` runs the UI on built-in sample data without any server.

The base images, a Maven mirror (`MAVEN_MIRROR_URL`) and an npm registry (`NPM_REGISTRY`) can be set in `.env`
for builds inside a closed network; the UI loads nothing from CDNs at runtime.
