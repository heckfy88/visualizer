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
