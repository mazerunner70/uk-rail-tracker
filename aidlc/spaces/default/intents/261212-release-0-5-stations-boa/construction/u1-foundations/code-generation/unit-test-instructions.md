# Unit Test Instructions — u1-foundations

How to run the tests that belong to this Unit. Every command runs as written from the workspace root (`/home/william/code/personal/2025/uk-rail-tracker`). None of them runs a bare project-wide command: each is scoped to one package or to named test classes.

## Framework setup

| Layer | Runner | Where | Already set up? |
|---|---|---|---|
| Contract package (new): loader, fixture content, catalogue comparator and CLI, guardrail files | `node:test` through `tsx` | `apps/local-timetable/contract/test` | Set up in plan Step 1 and Step 2 (new package; dev dependencies `tsx`, `typescript`, `@types/node`) |
| Web type-check | `tsc --noEmit` | `apps/local-timetable/fe` | New script in Step 10 |
| Server type-check | `tsc --noEmit` | `apps/local-timetable/server` | New script in Step 10 |
| Android `:domain` fixture read | JUnit 4 | `apps/local-timetable/android/domain/src/test` | Existing; one system property added in Step 11 |
| Android `:app` station mapper | JUnit 4 with the real `org.json` already on the unit-test classpath | `apps/local-timetable/android/app/src/test` | Existing |

Node 22 and `pnpm` 10.12.1 are needed for the TypeScript commands, and JDK 17 for Gradle. Robolectric is not used. Instrumented tests stay off.

## Commands for this Unit

Runnable before the first test is written (they report zero tests until Step 4):

```bash
pnpm --dir apps/local-timetable/contract test
```

Contract package, tests and type-check (the type-check is part of "green"):

```bash
pnpm --dir apps/local-timetable/contract test
pnpm --dir apps/local-timetable/contract typecheck
```

Catalogue check against the three real lists (the `[E]` check for AC5.5.3; run it once and record the output):

```bash
pnpm --dir apps/local-timetable/contract check:catalogue
```

Web type-check and the existing web suite (must stay green):

```bash
pnpm --dir apps/local-timetable/fe typecheck
pnpm --dir apps/local-timetable/fe test
```

Server type-check and the existing server suite (must stay green):

```bash
pnpm --dir apps/local-timetable/server typecheck
pnpm --dir apps/local-timetable/server test
```

Android `:domain` fixture read and `:app` station mapper:

```bash
cd apps/local-timetable/android && ./gradlew :domain:test --tests '*BoardContractFixtureReadTest' :app:testDebugUnitTest --tests '*StationMappersTest' --tests '*StationsAssetVersionTest' --stacktrace
```

The existing Android suites, run once before any edit and once after, to show nothing regressed:

```bash
cd apps/local-timetable/android && ./gradlew :domain:test :app:testDebugUnitTest --stacktrace
```

## Expected tests and coverage targets

About 40 new tests:

| Component | Tests | Where |
|---|---|---|
| BoardContractFixture (loader) | 8 | `contract/test/boardFixture.test.ts` |
| BoardContractFixture (real folder content) | 6 | `contract/test/boardFixtureContent.test.ts` |
| CatalogueAgreementCheck (comparator) | 8 | `contract/test/catalogueCheck.test.ts` |
| CatalogueAgreementCheck (command line) | 3 | `contract/test/checkCatalogueCli.test.ts` |
| DeliveryGuardrails (workflow paths, `.editorconfig`) | 3 | `contract/test/guardrails.test.ts` |
| Android fixture read path | 3 | `domain/.../contract/BoardContractFixtureReadTest.kt` |
| StationCatalogue (mapper: 3 characterisation, 5 trim) and asset version pin (1) | 9 | `app/.../data/mapper/StationMappersTest.kt`, `StationsAssetVersionTest.kt` |

There is no line-coverage gate and no coverage tool in this project (team rule). The bar is that every suite touched is green, the TypeScript type-checks pass and each changed behaviour has a test tied to its acceptance criterion. No threshold exists to lower or move; none is added. Build and Test checks any coverage floor on the whole project later.

Evidence that is not a unit test, recorded in `code-summary.md`:

- AC5.7.1: the web `typecheck` fails on a deliberate type error (throwaway edit, reverted) and passes on the real tree.
- AC5.7.4: the pasted `gh api` output for secret scanning and dependency alerts.
- AC5.5.3: the real-lists run of `check:catalogue`.
- Residual: the Room `ORDER BY` and search for station names run in SQL and are not unit-tested here.

## Mocking and stubbing

- No mocks. The TypeScript tests use small synthetic fixture folders and synthetic three-entry station lists written under the test's own throwaway directory; they never read the 54.7 MB `stations.xml` or any `.mca` file, and they never open the SQLite file.
- The command-line tests run `check:catalogue` as a child process against those synthetic files through its path options.
- The Android tests use no Android framework classes beyond annotations on `StationEntity`; the mapper test builds `StationEntity` values directly. The `:domain` test reads the real `board/` folder through the system property and fails, never skips, if the property is missing.

## Test data management

- The shared fixture folder `apps/local-timetable/contract/board/` is itself test data and is the contract. Case ids are lowercase with hyphens and equal to the file name; a new case needs a `scope`.
- Synthetic folders for the loader tests live under the test files' own directory (`contract/test/fixtures/`) and are small, checked in and read-only to the tests.
- Nothing in this Unit writes under `apps/local-timetable/db` or touches `timetable.sqlite`.
