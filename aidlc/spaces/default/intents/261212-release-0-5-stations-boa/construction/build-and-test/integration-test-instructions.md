# Integration test instructions

## Glossary

| Term | Meaning |
|---|---|
| Shared fixture | `apps/local-timetable/contract/board`: C4 cases asserted by server, web and Android. |
| Catalogue check | CLI that the three station lists agree on codes, trimmed names and coordinates. |
| Happy DOM | The DOM emulator used by `fe` tests. It is not a real browser engine. |

## Setup

Same prerequisites as `build-instructions.md`. Tests use synthetic fixtures. They do not open the production MCA or a live Kafka broker.

## Boundary checks

Contract package, fixtures and catalogue:

```bash
pnpm --dir apps/local-timetable/contract typecheck
pnpm --dir apps/local-timetable/contract test
pnpm --dir apps/local-timetable/contract check:catalogue
```

Expected: 28 contract tests pass; `catalogue agrees: 2612 stations, 2612 names, 2612 coordinates`.

Server board against the shared fixtures and HTTP reader:

```bash
pnpm --dir apps/local-timetable/server test
```

Expected: fail 0. The existing metro-layout skip may remain.

Web board against additive `/board` goldens (Node + Happy DOM):

```bash
pnpm --dir apps/local-timetable/fe typecheck
pnpm --dir apps/local-timetable/fe test
```

Expected: 156 pass, 0 fail.

Android shared-fixture and board suites, including U9 Robolectric UI tests:

```bash
apps/local-timetable/android/gradlew -p apps/local-timetable/android :domain:test :app:testDebugUnitTest --stacktrace
```

Expected: domain 197 and app 253, fail 0.

## Cross-unit interactions

- Server goldens feed the web `boardCompatibility` and Android `BoardContractFixtureReadTest` / `AndroidBoardFixtureTest`.
- Catalogue agreement covers `stations.xml`, the web name map, the server geo file and the Android asset.
- U9 UI tests render `StationBoardScreen` from fake state on the JVM with Robolectric. They do not start an emulator.

## Coverage

There is no line-coverage floor. The classic 80% floor was carved out. Green means each suite passes and, for TypeScript, the type-check passes.

## Browser note

Web behaviour in this stage ran in Node with Happy DOM. No target in this release requires a real browser engine.
