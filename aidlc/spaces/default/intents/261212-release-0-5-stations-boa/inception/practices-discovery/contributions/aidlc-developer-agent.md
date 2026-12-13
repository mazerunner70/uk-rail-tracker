**Collaborator:** aidlc-developer-agent

## Contribution

Lens: naming, layer boundaries, error handling, file organisation and code style actually followed in `apps/local-timetable/{server/src,fe/src,android}`. Checked against source, not only the codekb. Items marked *(unverified)* were taken from the codekb and not re-read.

### 1. What the draft Code Style gets right

- TypeScript `strict`, Node 22, ESM. The ordering rule of `senior-typescript.mdc` is followed best in the Kafka overlay (`overlayPlan` pure, `overlayWriter` the only effect).
- Store tokens stay snake_case in SQL. The server maps rows to camelCase at the wire (`row.service_guid` becomes `serviceGuid`).
- `kotlin.code.style=official` is set in `apps/local-timetable/android/gradle.properties`.
- No ESLint, Prettier, detekt, ktlint or `.editorconfig` is configured. I found none under `apps/local-timetable`.

### 2. Where the draft is wrong, aspirational or missing

**2a. "Pure functions, I/O at the edges" is aspirational for the query layer.** The draft, and `evidence.md` ("pure SQL-to-view functions"), overstate it.
- `trainViews.build*Answer` (`buildBoardAnswer` starts at line 640 and runs to about line 800) opens the reader, issues SQL, maps rows, reads the injected clock and closes the DB in one function (`try/finally db.close()`).
- It is a transaction-script style. The seams are `deps: {sqlitePath, clock, openDatabase}` injection and the pure helpers (`pickStopTimeHhmm`, `reachedAndNextCrs`, `pairMatchesCallingPoints`).
- Large files exist: `trainViews.ts` 883 lines, `fe/dom.ts` 1,820, `fe/controller.ts` 1,236, `networkSchematic.ts` 1,160. The rule "one function, one screen" is not met there.
- Wording to use: "pure helpers plus injected dependencies (clock, `openDatabase`); the query builders are the effect boundary". Do not claim the whole server follows the rule.

**2b. TypeScript conventions observed and not stated.** These are mechanically consistent across about 48 files, so they are safe to record as "as followed":
- Server `tsconfig` is `module/moduleResolution: NodeNext` with `verbatimModuleSyntax`. Imports carry the `.js` suffix, and type-only imports use `import type`. The fe uses `moduleResolution: bundler` but copies the `./x.js` suffix style.
- Only `type` aliases are used. There are no `interface`s, no default exports and no `enum`s. The only class is `LayoutDegreeError extends Error`. There is no `any` and no `@ts-ignore`. A grep found one hit each in `networkSchematic.ts` and `fe/routeLiveModel.ts`, which should be confirmed.
- Files are camelCase `.ts`. Server test dirs are kebab-case, grouped by suite (`test/mca-load`, `test/timetable-query`, `test/kafka-overlay`).
- Failure is modelled as data: `X | FailureBody`, discriminated by `"reason" in body` (`isFailureBody`). Throwing is reserved for "the whole run cannot continue" (`londonClock`, `cif`, `serviceDays`).
- Clock and database are injected through an optional `deps` object (`clock?: LondonClock`, `openDatabase?: OpenDatabase`). This is the test seam, and the tests do not need mocks.
- The server logs with bare `console.error("<area> <what failed>", message)`. There is no logger. `.catch(() => undefined)` is used in Kafka shutdown paths.

**2c. Server and fe tests are not type-checked the same way.**
- `server/tsconfig.json` has `include: ["src"]`. Server tests run through `tsx` and are never type-checked.
- `fe/tsconfig.json` includes `test/**` and has `noEmit`, but `fe/package.json` has no script that runs `tsc`.
- The draft says "`strict` and the Kotlin compile are the only style gates". Honest version: only `server` `tsc` (inside `pnpm build`, `src` only) is an effective TS gate. fe type-checking is unwired, and tests are never type-checked on either side.

**2d. The draft says "The Android apps are Kotlin with `kotlin.code.style=official`".**
- I verified `official` only for `apps/local-timetable/android`. I could not confirm that for the root `android/` app. The grep that would show it was blocked in my environment, so the lead should check it.
- Kotlin layout facts that are followed and missing from the draft:
  - `:app` keeps sources in `src/main/java/…` (Kotlin files, package `com.ukrailtracker.localtimetable`). `:domain` uses `src/main/kotlin/…`.
  - `:domain` is pure JVM (`jvmToolchain(17)`, JUnit 4, no Android dependency).
  - **Split package.** `:app` also contains `…localtimetable.domain.{commute,session,usecase,model,repository,location}` (48 files), and `:domain` owns `…domain.{board,map,network,route,spine,service,geo,time,model}`. Both have a `domain.model`. `android.uniquePackageNames=false` hides the clash. "`:domain` is the domain layer" is therefore not true: `:app/domain` is the Android-coupled commute and session domain.
  - Layering inside `:app`: `ui` (ViewModel plus Screen) → `data/repository` → `data/remote` (client, `dto`, `mapper`) → `:domain` models. DTOs map to domain models via `toDomain()`.
  - Naming: `…Dto` for wire types, `…Impl` for repository implementations, `…ViewModel`, and `…Test` beside the class. `StationVBoard.kt` exists twice (the projection in `:domain/board`, the composable in `:app/ui/explore`). This is a collision risk, not a convention.

**2e. "Reader never writes SQLite" is narrower than the actual write set.** Non-reader opens of the SQLite file:
- `sqliteReplacer.ts` (delete and recreate, writable `BetterSqlite`).
- `kafkaWorker.ts:79` (`new BetterSqlite(path)`, writable, feeds `overlayWriter`).
- `overlayWriter.ts`.

Boundary as built:
- `sqliteReader.openTimetableReader` (`readonly: true, fileMustExist: true, busy_timeout=5000`) is the only door for `trainViews` and `networkSchematicFile.readNetworkDiagram`. A new endpoint must go through it.
- Writers are exactly `sqliteReplacer` and `overlayWriter`. `networkSchematicFile` also writes `db/network-schematic.json` atomically next to the DB.
- Draft `discovered-rules.md` says "NEVER create or rewrite the SQLite file from the local timetable reader; only the MCA load may replace it". Reword to name the overlay writer, otherwise the rule contradicts shipped code (`applied_updates`, forecast columns, `kafka_offsets`).

**2f. Reader quirks the draft should not canonise.**
- `openTimetableReader` returns `locked` for any open error it cannot classify, including a corrupt file. `deleted` is reachable only via a race after the first existence check. `older-schema` checks only three tables' columns; `applied_updates.event_tags` is handled separately in `loadEventTagsByGuid` by a `table_info` probe at query time.
- `crs` and `toCrs` are not normalised or validated. This is a release-0.5 station-identity hazard (see 3a).

### 3. Failure contract, layer boundaries and duplication (release-0.5 risks)

**3a. The 503 contract is wider than the architecture statement.**
- The `{reason}` shape (`missing | deleted | locked | older-schema`) is defined in three places by hand. They are `sqliteReader.ReadFailureReason` / `trainViews.FailureBody` (server), `fe/src/types.ts` `FailureBody` plus `apiClient.isFailureBody` (fe), and `FAILURE_REASONS` plus `FailureBodyDto` in `LocalTimetableApiClient.kt` (Android). There is no generated contract, and nothing tests that the three agree.
- The routes that use it are `/network`, `/network-map`, `/pair`, `/board` and `/service`, plus `readNetworkDiagram`, which also returns `{reason: "missing"}` when the schematic file is absent. `/load` is not in the contract.
- Other errors are not `{reason}`:
  - 400 and 404 return `{error}`.
  - Any thrown error becomes 500 `{error: err.message}` and leaks the internal message.
  - A malformed `/pair` body hits `JSON.parse` and returns 500, not 400.
  - 405 and `503 {error: "load not configured"}` also carry `{error}`.
- Both clients collapse every non-OK response on a "train ask" to `train-failure`. The web client gives it no reason. Android adds `reason = "sign-in required"` for 401 and 403, which the fe lacks. A 400 or 404 therefore looks like a database failure on the client. A new station endpoint (unknown CRS, not found) must define its non-503 error body and client mapping, or it will be reported as a "train failure".
- Android `ask()` has `catch (_: Exception)` inside `withContext`. That also swallows `CancellationException` and reports it as `Comms`. It should rethrow cancellation. The `runCatching { if blank "{}" else text }.getOrDefault("{}")` there is dead code.
- Clients send `Accept-Encoding: gzip` manually in the fe. Android must not (see the comment in `ask`). This is a platform quirk, not a drift bug.

**3b. Duplicated logic across fe, server and Android `:domain`.**
- `fe/src/stopTime.ts` and `server/src/stopTime.ts` are both 113 lines with identical export signatures at the same lines. They look like a verbatim copy. The fe rule is "projection client-side", but the server uses the same functions for `reachedCrs`/`nextCrs`, so both must change together.
- Kotlin ports carry "ported from FE" comments: `PairProjection` (`controller.ts`, `stopTime.ts`), `RouteStrip`, `RouteLiveModel`, `ResolveRouteWindow`, plus `AskResult`, `AuthGate` and `CognitoAuthManager` ("FE parity"). The `:domain` tests are hand-written and share no fixtures with the fe or server tests. Parity depends on someone remembering.
- Type shapes are hand-synced in three places. Server `*Row` and `*Answer` types in `trainViews.ts` (`BoardTrainRow`, `ServiceDetailAnswer`) are `BoardTrain` and `ServiceDetail` in `fe/src/types.ts`, and `…Dto` plus a domain model in Kotlin. The names differ, so a rename grep misses them. The architecture note already states the rule: "`tsc`, the Kotlin DTOs and `fe/src/types.ts` change together".
- Station identity is held three times (`stations.xml`, `stationNames.ts`, `station-geo.json`) with no generator or test. Two `LondonClock`-style helpers also exist, in `server/londonClock.ts` and `:domain/time/LondonClock.kt`.
- Decision hint for the team: for 0.5 station work, either accept "change all copies, touch a parity test" as the practice, or move station identity behind one server endpoint. This pass cannot decide that. The practice should at least require a parity or drift check when station identity or the contract changes.

### 4. Proposed integrable text

**Code Style (replace the draft's server/fe/Android paragraphs):**

> **TypeScript (server, fe).** ESM, `strict`. The server uses NodeNext with `verbatimModuleSyntax`, so imports carry the `.js` suffix and use `import type`. The fe is bundled by esbuild (`moduleResolution: bundler`) and follows the same suffix style. We use `type` aliases and named exports only. We avoid `interface`, `enum`, default exports and `any`. Files are camelCase. Pure helpers hold the logic; query builders (`trainViews`) and writers are the effect boundary; clock and database are injected through an optional `deps` object so tests need no mocks. A skippable or failed result is data (`X | FailureBody`); throw only when the whole operation cannot continue. The "one function, one screen" ideal is not met in `trainViews.ts`, `fe/dom.ts` or `fe/controller.ts`; do not copy their size into new code.
>
> **Kotlin (`apps/local-timetable/android`).** `kotlin.code.style=official`. `:domain` is pure Kotlin/JVM (projections and models, JUnit 4). `:app` layers `ui` (ViewModel + Screen) → `data/repository` → `data/remote` (client, `dto`, `mapper` `toDomain()`) → `:domain` models. `:app/…/domain` is a second, Android-coupled domain with an overlapping package name; put pure projections in `:domain`. Don't add another file with an existing name in a different layer.
>
> **Reader boundary.** The reader is `sqliteReader.openTimetableReader` (`readonly`, `fileMustExist`). The writers are `sqliteReplacer` (the MCA load replaces the file) and `overlayWriter` (the Kafka overlay), and no other code opens the file for writing. The reader does not create the file. Reader failures answer 503 `{reason}`.
>
> **Failure contract.** The reasons (`missing | deleted | locked | older-schema`) are mirrored in `trainViews`/`sqliteReader`, `fe/src/types.ts` + `apiClient.ts`, and `LocalTimetableApiClient.kt`. A change to the reason set, or any new endpoint's error body, updates all three and their client tests in the same Bolt. Non-503 errors are `{error}` with 400, 404 or 500; define the client mapping for them explicitly.
>
> **Duplicated logic.** `stopTime.ts` (fe and server), the Kotlin `:domain` ports, the wire types, and the three station sources are hand-kept copies. When one changes, change the others in the same Bolt or record why not. Prefer a shared fixture or parity test (same input and expected output in each language) over comment-only "FE parity".

**Discovered rules (suggested additions):**
- ALWAYS route any new server read through `sqliteReader.openTimetableReader` and return `{reason}` as the 503 body on failure.
- ALWAYS update `trainViews.ts`/`sqliteReader.ts`, `fe/src/types.ts`/`apiClient.ts` and `LocalTimetableApiClient.kt`/DTOs together when the wire contract or failure reasons change.
- NEVER open `timetable.sqlite` writable outside `sqliteReplacer`, `kafkaWorker`/`overlayWriter`.
- Not a rule: the Android `Exception` catch, the 500 `err.message` leak and the missing CRS validation. These are debts, not conventions.

### 5. Tooling and evidence corrections

- `evidence.md` "pure SQL-to-view functions with I/O at the edges" should be marked partly aspirational.
- Add the type-check gap (2c) to "Lint and format".
- Server tests are `node:test` via `tsx` and run under `METRO_LAYOUT_ENGINE=geo`. Any new server test script that touches layout needs that variable. Both are visible in `server/package.json`.
- The 24 server test files are grouped by three scripts; `test:metro-layout` is a fourth, separate script that is not part of `pnpm test`.

## Positions

- AGREE: Prefer functional style and `senior-typescript.mdc` as the stated direction, but record it as direction rather than an enforced convention.
- AGREE: No linter or formatter is added by this pass. None is configured and the team did not ask for one.
- AGREE: Keep camelCase around snake_case store tokens and the `YYMMDD` / `HHMM` text formats. This is observed in the server mapping.
- AGREE: Android `:domain` plus `:app` JUnit 4 stays as the CI-run suite, with instrumented tests off.
- OBJECT: Draft says the reader "does not create or rewrite the SQLite file; only the MCA load replaces it", and the rule says "only the MCA load may replace it". The Kafka overlay (`kafkaWorker`, `overlayWriter`) also writes it. State both writers.
- OBJECT: Draft Code Style says "TypeScript `strict` and the Kotlin compile are the only style gates". Server tests are outside `tsc` (`include: ["src"]`), and fe `tsc` has no script.
- OBJECT: Draft is missing the 503 `{reason}` failure contract and its three hand-mirrored copies as a Mandated rule, even though `architecture.md` calls it a release-0.5 constraint. Add the rule and the non-503 `{error}` caveat.
- OBJECT: Draft is missing a duplicated-logic practice (`stopTime.ts` copy, Kotlin "FE parity" ports, three station sources). Add a change-together rule.
- OBJECT: "The Android apps are Kotlin with `kotlin.code.style=official`" is unverified for the root `android/` app, and it ignores the `:domain` / `:app` split and the overlapping `domain` package.
- OBJECT: `evidence.md` presents "pure SQL-to-view functions with I/O at the edges" as an observed style. `trainViews` mixes I/O and mapping, so call it partly aspirational.
