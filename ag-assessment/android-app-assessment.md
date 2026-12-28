# Android App Assessment: `apps/local-timetable/android`

## Executive Summary

The Android app in `apps/local-timetable/android` is **cleanly architected, modern, and well-modularized**. Built with **Kotlin 2.2.10**, **Jetpack Compose** (`compose-bom:2024.10.01`), **Room 2.8.5 (KSP)**, **OkHttp 4.12.0**, **WorkManager**, and **DataStore**, it separates pure business logic into a framework-free `:domain` JVM module (`38` main / `21` test files) and Android UI/data/platform concerns into `:app` (`153` main / `35` test files).

Its standout engineering qualities are **fast, Android-free domain testing** (including shared cross-repo contract fixtures), **clean multi-environment build types** (`localhost` vs `aws`) that can be installed side-by-side, and **zero-bloat dependency choices** (no heavy DI framework or unnecessary abstraction layers).

---

## 1. Module & Architecture Overview

| Module | Plugin / Target | Main Files | Test Files | Responsibility |
| :--- | :--- | :--- | :--- | :--- |
| **`:domain`** | `kotlin("jvm")`, JVM 17 | 38 `.kt` | 21 `.kt` | Pure rail/timetable logic: `board`, `geo`, `map`, `model`, `nearby`, `network`, `route`, `service`, `session`, `spine`, `time`, `timing` |
| **`:app`** | `com.android.application`, `compileSdk 35`, `minSdk 26` | 153 `.kt` | 35 `.kt` | Compose UI, Navigation, Room DB, DataStore, OkHttp remote/cache, Cognito Auth, Location/Geofencing, WorkManager |
| **Total** | **2 modules** | **191 `.kt`** | **56 `.kt`** | **247 Kotlin files** |

### Architectural Strengths
- **Pure `:domain` module**: `:domain` has zero Android dependencies (`junit` and `org.json` for tests only). Domain unit tests run on the JVM without Robolectric or an emulator, keeping feedback loops fast.
- **Shared contract fixtures**: `domain/build.gradle.kts` wires `board.contract.dir` directly to `../contract/board` (with `inputs.dir` tracking), so Android domain tests validate against the exact same board contract fixtures used by the server/web without duplicating files.
- **Clear `:app` package boundaries**: `:app` is organized into `auth`, `config`, `data` (`cache`, `local/db`, `local/datastore`, `remote`, `repository`), `domain` (`commute`, `location`, `usecase`), `location/geofence`, `service`, `ui` (feature-grouped screens + `components`, `theme`, `navigation`), and `worker`.

---

## 2. Build System & Environment Isolation

`app/build.gradle.kts` (228 lines) and `build.gradle.kts` (8 lines) use **AGP 9.3.3** and **Kotlin 2.2.10** with `FAIL_ON_PROJECT_REPOS` in `settings.gradle.kts`.

### Well-Crafted Build Features
- **Side-by-side `localhost` and `aws` build types**:
  - `localhost` adds `applicationIdSuffix = ".localhost"`, sets `manifestPlaceholders["authScheme"] = "com.ukrailtracker.localtimetable.localhost"`, hardcodes `API_BASE_URL = "http://10.0.2.2:8080"`, and ignores `local.properties` so emulator builds are deterministic.
  - `aws` sets `isDebuggable = false`, injects `AWS_API_BASE_URL`, `COGNITO_DOMAIN`, and `COGNITO_CLIENT_ID` from CI environment variables, and requires `AWS_KEYSTORE` + `AWS_KEYSTORE_PASSWORD` for signing.
- **Commit-stamped `versionNameSuffix`**: Both `localhost` and `aws` append `BUILD_COMMIT.take(12)` to `versionName` and read `VERSION_CODE` from the environment, making every APK traceable to its exact commit.
- **Disabled unused `androidTest` variants**: `beforeVariants { it.enableAndroidTest = false }` avoids generating unused instrumentation test tasks/configurations.

---

## 3. Testing & CI Integration

- **CI coverage**: `ci-android` in `.github/workflows/local-timetable-ci.yml` runs `./gradlew :domain:test :app:testDebugUnitTest --stacktrace` with Gradle caching.
- **Test stack**:
  - `:domain`: JUnit 4 + `org.json` against shared `../contract/board` fixtures.
  - `:app`: JUnit 4, `kotlinx-coroutines-test`, `MockWebServer`, `Robolectric 4.14.1`, and Compose UI testing (`ui-test-junit4`).
- **Ratio**: **56 test files** across **191 main files** (~29% test-to-main file ratio), with strong coverage in `:domain` (21 test files for 38 main files).

---

## 4. Minor Observations & Opportunities

1. **R8 / ProGuard minification is off on `release` (`isMinifyEnabled = false`)**: `aws` initializes from `release`, so the production AWS APK currently ships unminified. Enabling `isMinifyEnabled = true` and `isShrinkResources = true` (with appropriate keep rules for `kotlinx.serialization` / Room / OkHttp) would reduce APK size and obfuscate code.
2. **Hardcoded `versionName = "0.1.0"`**: `defaultConfig.versionName` is still `"0.1.0"` while the project is at `v0.55` (only `versionNameSuffix` changes per commit). Aligning `versionName` or driving it from a tag/property would make release metadata clearer.
3. **AGP 9 compatibility flags in `gradle.properties`**: `gradle.properties` includes several migration/compatibility flags (`android.builtInKotlin=false`, `android.newDsl=false`, `android.enableAppCompileTimeRClass=false`, `android.r8.strictFullModeForKeepRules=false`). These are fine for now, but worth cleaning up incrementally when convenient.
4. **No instrumented (`androidTest`) suite yet**: `enableAndroidTest = false` is intentional and keeps CI fast, though critical flows (e.g., Cognito Chrome Custom Tabs callback or geofence/WorkManager integration) are only tested via unit/Robolectric tests.

---

## Verdict

**Grade: A- / Well-Engineered.**  
The Android codebase is **cleanly layered, modern, and practical**: pure JVM `:domain` logic with shared contract fixtures, Compose + Room + OkHttp in `:app`, deterministic `localhost`/`aws` build types, and solid JVM/Robolectric test coverage. Enabling R8 minification on `aws`/`release` and syncing `versionName` are the only notable polish items.
