# Build instructions

## Glossary

| Term | Meaning |
|---|---|
| Contract package | `apps/local-timetable/contract`: shared board fixtures, catalogue check, and TypeScript types. |
| Server | `apps/local-timetable/server`: timetable HTTP reader and board pipeline. |
| Web | `apps/local-timetable/fe`: LED board screen. |
| Android | `apps/local-timetable/android`: local timetable app (`:domain` and `:app`). |

## Prerequisites

- Node 22 (this run used 22.18.0) and pnpm 10.12.1
- JDK 17 for Gradle
- Android SDK if the debug APK or emulator record is needed
- From the workspace root: `/home/william/code/personal/2025/uk-rail-tracker`

Install package dependencies once per package if `node_modules` is missing:

```bash
pnpm --dir apps/local-timetable/contract install
pnpm --dir apps/local-timetable/server install
pnpm --dir apps/local-timetable/fe install
```

No new runtime secret is required. The Android debug build reads `API_BASE_URL` from `apps/local-timetable/android/local.properties`.

## Build commands

```bash
export PATH="$HOME/.nvm/versions/node/v22.18.0/bin:$PATH"
pnpm --dir apps/local-timetable/contract typecheck
pnpm --dir apps/local-timetable/server typecheck
pnpm --dir apps/local-timetable/server build
pnpm --dir apps/local-timetable/fe typecheck
pnpm --dir apps/local-timetable/fe build
apps/local-timetable/android/gradlew -p apps/local-timetable/android :app:assembleDebug --stacktrace
```

This release has no infrastructure-as-code root to format or synthesise.

## Build verification

- Contract, server and web type-checks exit 0.
- Server `tsc` build writes `apps/local-timetable/server/dist`.
- Web esbuild writes the `fe` bundle.
- `:app:assembleDebug` writes `apps/local-timetable/android/app/build/outputs/apk/debug/app-debug.apk`.

## Troubleshooting

- If `pnpm` is missing, use the Corepack or nvm Node 22 install and the packageManager pin `pnpm@10.12.1`.
- If Gradle cannot find the SDK, set `ANDROID_HOME` or `apps/local-timetable/android/local.properties` `sdk.dir`.
- If `better-sqlite3` fails to load, reinstall server dependencies on the same Node version that will run the tests.
