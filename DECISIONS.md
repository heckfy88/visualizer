# Decisions

Choices made where the spec left room. Newest last.

1. **Repository root.** The spec's `integration-map/` folder is this repository's root (the folder Claude Code was
   opened in). Parent artifact: `com.demo:integration-map-parent:0.1.0`.
2. **Versions.** Spring Boot 3.5.16, Spring Cloud 2025.0.3, springdoc 2.8.17, swagger-core-jakarta 2.2.47 (the
   line springdoc 2.8.17 is built on, pinned in the parent so the starter and springdoc agree), ASM 9.11.1,
   Kotlin 2.2.21 (overrides Boot's managed 1.9.x through `kotlin.version`).
3. **Descriptor model.** Every operation kind is one `Operation` record with nullable fields. KAFKA_IN and
   KAFKA_OUT share the `kafka` object (listeners use `topics/topicPattern/groupId/topicsSource`, sends use
   `topic/resolvedBy/topicSource`). Payload, request and response are `TypeRef {type, schema, inline, unknown}`:
   `schema` names a model in `schemas`; `inline` carries non-model roots (arrays, primitives); `unknown` marks
   String/byte[]/Map/Object.
4. **Mappings without an HTTP method** become one operation with method `ANY`, which the server matches against
   any caller method.
5. **Schema names.** swagger-core runs with its own `TypeNameResolver` instance in FQN mode; names are then
   shortened to the simple class name (`Outer.Inner` for nested classes) unless two classes share it, in which case
   both keep the fully qualified name. This gives collision-safe names without touching swagger's global
   `TypeNameResolver.std`.
6. **Library version** in the descriptor comes from a Maven-filtered `integration-map-version.properties`.
7. **Call-graph walk** follows calls only into app classes. Virtual and interface calls go to the declaration
   (searching app superclasses and default methods) plus every override in app subtypes. Calls on JDK or library
   types (e.g. `Runnable.run`) are not resolved to app implementations; instead, creating a nested/anonymous app
   class (`new Foo$1`, Kotlin `Foo$bar$1.INSTANCE`) follows all of its methods, and lambdas/method references
   follow their implementation method. This covers anonymous classes, Java and Kotlin lambdas and coroutine bodies.
8. **UNRESOLVED_URL in practice.** OpenFeign (eager attribute resolution, the default) refuses to start when a client
   url keeps an unresolved `${...}`, so the warning mostly appears with lazy attribute resolution or clients created
   by other means. The fixture registers such a client as a plain proxy bean to exercise the path.
9. **Feign clients are found by bean type**, including already-created JDK proxies (their interfaces are checked for
   `@FeignClient`), and regardless of package, so shared client libraries count.
10. **Nested classes** keep their outer class in ids and schema names (`LambdaPublisher$1`, `Events.PaymentDone`).
11. **Send sites in lambdas** are named after the enclosing method (`lambda$publish$0` → `publish`), so ids stay
    readable and stable.
12. **Demo packages** are short: `com.demo.cards.{application, catalog, reference, clientprofile, enrichment,
    scoring, account, embossing, production, notification}`.
13. **scoring-service** wraps its `JsonDeserializer` in an `ErrorHandlingDeserializer`, so one bad message can't wedge
    the consumer; the JSON deserializer with the event class as default type still does the work.
14. **External calls in the demo** (credit bureau, plastic vendor, missing delivery-address endpoint) are wrapped in
    try/catch with a fallback, so messages keep flowing through the demo when those hosts don't exist.
15. **Server polling**: besides every `poll-interval`, services that aren't UP are retried every `retry-interval`
    (default 5 s), so a freshly started stack shows up within seconds instead of up to 30 s.
16. **STALE vs NO_DATA**: a service with a last-known descriptor (in memory or on disk) that can't be reached now, or
    answers 503, is STALE; one that never delivered a descriptor is NO_DATA. Descriptors saved on disk load as STALE
    until the first poll.
17. **A REST call to a service without a descriptor** (NO_DATA) links to the service node (`to = "svc:<name>"`), with
    the contract NOT_CHECKED and no ENDPOINT_NOT_FOUND (its endpoints aren't known yet).
18. **Fields carried by a link** (for lineage and sensitive data) come from the writer: request and parameters from the
    caller, response from the callee, payload from the producer. When there is no writer schema (an external system's
    response, a consumer with no producer) the reader's view is used. SENSITIVE_TO_EXTERNAL looks only at what is
    sent (request and parameters).
19. **One CONTRACT_MISMATCH issue per link**, with the worst finding's severity; all findings are on the link.
20. **Path matching**: a caller literal matches an endpoint template; a caller template matching an endpoint literal is
    allowed but scores lowest; the highest score wins (literal-literal > template-template > literal-template).
21. **Trace**: the entry topic of a topic trace and the Channels node are step 0; topic nodes carry the step of their
    consumers (drawn between columns). Links to activations already in the trace reuse them; a link closing a cycle
    (target is an ancestor) is marked `loop`.
22. **expected-demo.json is the single source of truth** for both `verify` and the server's golden test.
23. **UI dev modes**: `npm run dev` proxies `/api` to a running server; `npm run dev:mock` serves captured real
    responses (`src/mocks/real/`) or a hand-made demo dataset, never shipped in the production bundle.
24. **React Flow attribution** stays visible (small, top-right), as its license asks without a Pro subscription.
25. **Map layout wraps**: a process is a long left-to-right chain, so ELK's layered layout wraps it into rows
    (`elk.layered.wrapping.strategy=MULTI_EDGE`, aspect-ratio-driven cuts) and "fit all" fits ELK's whole drawing,
    edges included. On a 1440×900 screen this raises the fit-all zoom from 0.30 to about 0.41.
26. **Line colours by type** (changed at the user's request; the spec had colour for status only): REST blue,
    Kafka green, "continues on schedule" cyan, channel links neutral grey. Problem colours override the type colour
    (red broken/unresolved, amber contract mismatch, violet sensitive overlay, grey possible). Calls to external
    systems keep the REST colour; the grey globe node marks them as external. Each type keeps its dash pattern
    (solid, dashed, dotted) and each status its icon and words, so colour is never the only signal. Field lineage
    and selection show as a halo around the line instead of recolouring it.
27. **Russian everywhere a person reads** (at the user's request): the UI, every server-generated text (issue
    messages and hints, contract findings, operation labels such as «из …» / «в …» / «раз в 5 мин»,
    preset reasons, service errors), the starter's warnings and the CLI output. Translated in place, no i18n
    layer or language switch. Codes, API enum values and identifiers stay English, and so do these build logs
    and code comments. The bytecode core keeps its English reason keys; the starter maps them to Russian.
    The demo services' own descriptions are demo data and stay English.
28. **Showing the map on real services without Docker** (at the user's request): the server jar gained an
    `export` command (fetches every configured or listed service's descriptor once, writes `<service>.json` to a
    folder, exit code 1 if any failed) and an offline mode (`--snapshot=<folder>` /
    `integration-map.snapshot-dir`) that reads that folder instead of polling: config services are matched by
    file name, then by the name the service reports; files of services not in the config are added; refresh
    re-reads the folder; `GraphResponse.mode` is `SNAPSHOT` and the UI shows a badge. The folder format is the
    same as the live server's `data/descriptors`, and plain `curl` output works too. Short options
    (`--config`, `--snapshot`, `--port`) map to Spring properties; the export reads the config through Spring
    Boot, so `${ENV}` placeholders work. Services may set request `headers` (secured actuators).
    `scripts/build-local.sh` builds `dist/integration-map-server.jar` with the UI and installs the starter into
    `~/.m2`; `docs/real-services.md` is the step-by-step guide.
29. **Spring Boot 3 and 4, one code base** (the user's services run Spring Boot 3.5 and are migrating to 4.1):
    two artifacts, `integration-map-spring-boot-starter` (Boot 3) and `integration-map-spring-boot4-starter`
    (Boot 4), built from the same sources and tests, so a fix always lands in both and `mvn test` runs the fixture
    suite on Boot 3.5.16 and on Boot 4.1.4. The Boot 4 module has no sources of its own: its parent is
    `spring-boot-starter-parent` 4.1.4 and build-helper adds the Boot 3 starter's `src/main/java` and
    `src/test/java`. It sits in a default-on profile; `-Dno-boot4` (the Docker demo build) leaves it out, so the
    demo needs no Spring Boot 4 artifacts. Spring Cloud for Boot 4.1 is the 2025.1 train (2025.1.6: OpenFeign 5.0.4);
    2026.0 requires Boot 4.2 and fails its compatibility check on 4.1. Two code changes made the sources work on
    both: the endpoint returns ready-made JSON (a String with `produces = application/json`) instead of a Jackson 2
    `JsonNode`, which Boot 4's Jackson 3 actuator would write as a bean (`{"array":false,...}`); and without a
    Jackson 2 `ObjectMapper` bean (Boot 4) schemas use swagger's mapper plus `spring.jackson.property-naming-strategy`.
    The fixture's descriptor is byte-for-byte the same on both lines apart from `generatedAt`.
30. **On everywhere except production** (at the user's request): `integration-map.enabled-profiles` takes Spring
    profile expressions, e.g. `"!prod"`, and turns the starter on only where the active profiles match. Several
    values match if any one does (as with `@Profile`), so excluding two profiles takes `"!prod & !preprod"`.
    `enabled=false` still turns it off everywhere, `enabled=true` alone still means everywhere, and with both set the
    profiles decide. A custom condition (`OnIntegrationMapEnabledCondition`) replaced `@ConditionalOnProperty`
    because it has to tell an unset `enabled` from `false`. It binds through `Binder`, so YAML lists and environment
    variables (`INTEGRATIONMAP_ENABLEDPROFILES`) work; any `enabled` value other than `true` still counts as off.
31. **Descriptors from jars, without starting the service** (at the user's request: their services can't run
    locally or in Docker). `describe СЕРВИС.jar` unpacks the jar and runs the starter's `OfflineDescriber` in a
    second JVM on the service's class path. The service's `main` runs under a `SpringApplicationHook` that abandons
    the run once the context is loaded, and the context is then refreshed with `refreshForAotProcessing`, the way
    Spring Boot's AOT processor works: configuration, profiles and conditions apply and bean definitions are
    registered, but no bean of the service is created, so nothing connects anywhere. The scan is the starter's, with
    `ScanContext.offline()` switching the three places that read live beans: MVC mappings come from Spring's own
    `RequestMappingHandlerMapping` code run over the controllers' bean definitions; a topic in a `@Value` field (or
    constructor parameter) is resolved from the configuration, a `@ConfigurationProperties` object is bound with
    `Binder`; SpEL sees only `environment`, `systemProperties` and `systemEnvironment`. Lost offline: values only
    running code computes, SpEL that references beans, path prefixes from `WebMvcConfigurer`, and the service's
    `ObjectMapper` (schemas use swagger's mapper plus `spring.jackson.property-naming-strategy`, as on Spring Boot 4).
    The map jar carries both starters (`offline/boot3`, `offline/boot4`: each starter's `target/offline-bundle`,
    without Spring and the libraries collectors read) and picks one by `Spring-Boot-Version`; the starter and core
    come first on the class path, the service next, the bundle's other libraries last, so they only fill gaps. The
    class path goes through a manifest-only "pathing" jar (Windows command-line limit, spaces, Cyrillic). Checks: the
    fixture's offline descriptor equals the live one on Boot 3.5 and 4.1 (`OfflineDescriberTest`); all 10 demo jars
    give byte-identical files to `export` from the running demo, and `verify` passes 32/32 on a map built only from
    them; a Boot 4.1 service with a database and Kafka on unreachable hosts is described in about a second.
