# Progress

Milestones from the spec, section 9. Each one ends green and committed.

- [x] 1. Skeleton — parent POM and all modules compile; the starter's endpoint describes the service; application-service runs
- [x] 2. Collect — REST_IN, REST_OUT, KAFKA_IN and schemas, with fixture tests (`CollectTest`, 17 tests)
- [x] 3. Bytecode — KAFKA_OUT, SCHEDULED and triggers, with fixture tests (`BytecodeTest`, 14 tests)
- [x] 4. Demo services — the 10 services of section 7 (descriptors checked by hand; captured to `integration-map-server/src/test/resources/demo/`)
- [x] 5. Server — polling, persistence, graph, matching, checks, trace, API, golden test (35 tests; `DemoGoldenTest` reads `scripts/expected-demo.json`)
- [x] 6. UI — map, process, table, drawer, search, issues, URL state (React + Vite; built into the server jar)
- [x] 7. Docker — `docker compose up -d --build` from a clean clone; `verify` passes (32/32 checks)
- [x] 8. README

After v1, at the user's request:

- [x] Line colours by type (decision 26)
- [x] Russian UI, server messages, starter warnings and docs (decision 27)
- [x] `export` command and offline snapshot mode; local build without Docker; `docs/real-services.md` (decision 28)
- [x] Starter for Spring Boot 4 (`integration-map-spring-boot4-starter`, same sources, tests on Boot 3.5 and 4.1) (decision 29)
- [x] Switch on by profile: `integration-map.enabled-profiles: "!prod"` (`EnablementTest`, both Boot lines) (decision 30)
- [x] `describe` command: descriptors from service jars without starting them (`OfflineDescriberTest` on both Boot lines, `ServiceDescribeTest`) (decision 31)

## Local build notes

- JDK 21 lives at `~/Library/Java/JavaVirtualMachines/jbr-21.0.9`; a Python `test` script on this machine's
  PATH breaks the Maven launcher, so builds run with a clean PATH (see `DECISIONS.md`).
