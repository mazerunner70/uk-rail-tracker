---
id: KDD-012
title: Release 0.7.6 — Journey & Speed Simulator
type: Release goals & epic specification
status: ready
date: 2026-12-29
app: local-timetable
related:
  - docs/kdd/011-live-journey-on-train.md
  - docs/ways-of-working.md
source_of_truth:
  - android/
  - apps/local-timetable/server/
  - apps/local-timetable/web/
---

# KDD-012 — Release 0.7.6: Journey & Speed Simulator

Developer and regression-testing release for verifying Release 0.7's boarding transition, Activity Recognition / speed matching, and on-train live progress **without riding a physical train**.

Tracked in Jira as **`SCRUM-114`** (labels: `release-0.7.6`, `live-journey`, `simulator`, `epic-1`) and in Confluence under [Release 0.7.6 — Journey & Speed Simulator](https://mazer92.atlassian.net/wiki/spaces/URT/pages/10452993/Release+0.7.6+Journey+Speed+Simulator).

---

## Release 0.7.6 Goals

1. **Reproducible past-journey harvesting:** Capture a past service's clean base schedule, nearby competing services, and Kafka updates from a copied `timetable.sqlite` snapshot into a self-contained bundle — without connecting localhost to Kafka.
2. **Synchronised full-stack playback:** Replay harvested `applied_updates` into an isolated temp/in-memory SQLite DB under a simulated clock (`X-Simulated-Clock`), while driving emulator GPS fixes and synthetic `IN_VEHICLE` / `STILL` transitions.
3. **Ergonomic operator controls:** Serve a minimal `/sim` web control panel directly from the local server when `SIMULATOR_MODE=1` is enabled.

---

## Architecture: Two-Stage Harvest → Playback

> **Kafka constraint:** AWS is the **sole live Kafka consumer**, writing PushPort events into its `/db/timetable.sqlite` (`applied_updates` table). Localhost never connects to Kafka during Harvest or Playback.

### Stage 1: Harvest (CLI script)
- Reads a local or downloaded snapshot of AWS's `timetable.sqlite` via `--sqlite <path>` (also supports harvesting the active local DB before daily MCA replacement).
- Captures the target `serviceGuid` + `runDate` **plus competing services within `±30 min`** of each public calling point's scheduled time so boarding ambiguity and **Not this train** next-stop re-match work from real data.
- Reconstructs a **clean pre-Kafka base schedule** for each captured service (keeps `public_arr`, `public_dep`, and `planned_platform`; resets `forecast_arr` / `forecast_dep` to `null`, `platform = planned_platform`, `platform_suppressed = 0`, `train_length = null`, `service_day.cancelled = 0`, and `journeys.status = 'published'`).
- Exports timestamped `applied_updates` rows directly from the SQLite snapshot (every matched `TS`, `schedule`, and `deactivated` PushPort item is stored append-only; unmatched `miss` messages are not stored):
  ```sql
  SELECT id, service_guid, update_type, rid, payload_json, applied_at, source_offset, event_tags, update_run_date
  FROM applied_updates
  WHERE service_guid = ? AND update_run_date = ?
  ORDER BY id ASC;
  ```
- Generates a GPX track from `apps/local-timetable/server/data/station-geo.json` (`CRS → lat/lon`):
  - **Skips stops without CRS/geo** (emitting a warning in the Harvest report).
  - Uses a **trapezoidal acceleration / cruise / deceleration curve** (`15%` ramp up / `70%` cruise / `15%` ramp down per leg) with `~0 mph` dwell at stations.
- Stores self-contained bundles in `apps/local-timetable/bundles/` (**gitignored**).

### Stage 2: Playback (`SIMULATOR_MODE=1` on local server + Emulator)
- **Server activation (`SIMULATOR_MODE=1`):** Follows the existing env-var pattern in `apps/local-timetable/server/src/main.ts` (`PORT`, `BOARD_CUTOVER`). Optional: `SIMULATOR_BUNDLES_DIR` (defaults to `apps/local-timetable/bundles`) and `SIMULATOR_ADB_DEVICE` (auto-picks the single connected emulator if unset).
  - Default (unset / `0`): normal live server — no `/sim` routes, no `X-Simulated-Clock` header.
  - `SIMULATOR_MODE=1`: skips `createKafkaOverlay()` and `load.startOnBoot()`, boots with an **isolated temp/in-memory SQLite DB**, a simulated `LondonClock`, and the replay coordinator, and mounts `/sim` + `/sim/state`.
  - Convenience script: `pnpm --dir apps/local-timetable/server sim`.
- **Server clock & header:** The coordinator owns `simulatedNow` and `rate` (`0` = paused, `1`, `5`, `20`), starts **`5 min` before target origin departure** (pre-applying any earlier `applied_updates` on seed), replays subsequent rows directly via `planOverlayWrite(update_type, item, service_guid)` (since `applied_updates.payload_json` is already unwrapped, with no `uR`/`sR` envelope), and emits **`X-Simulated-Clock: <epochMs>; rate=<multiplier>`** on every HTTP response **only while replay is active**. A **`Reset`** action re-seeds the fresh temp/in-memory SQLite DB from the bundle.
- **Android central clock (`AppClock`):** Routes `System.currentTimeMillis()` / `Instant.now()` through one central helper:
  ```text
  now() = anchorServerMs + ((System.currentTimeMillis() - anchorLocalMs) * rate)
  ```
  - Defaults to `offset = 0L`, `rate = 1.0` in production.
  - Gated behind **`BuildConfig.DEBUG` only**: an OkHttp interceptor auto-syncs from header presence — header present updates `(anchorServerMs, anchorLocalMs, rate)`; header absent resets immediately to real time (`anchor = null`, `rate = 1.0`).
  - Overrides **`location.time`** in `FusedLocationProvider` with `AppClock.now()` in debug/replay mode (coroutine `delay()` stays unscaled except for an optional scale-aware helper).
  - Adds a **debug-only `network_security_config.xml`** allowing cleartext HTTP to `10.0.2.2` / `localhost` (never in release builds).
- **Emulator GPS driver:** Sends interpolated `(lon, lat, alt, sats, speed)` along the trapezoidal speed curve via `adb emu geo fix` (explicit `lon` before `lat` and explicit `speed`), with a fallback in `GpsPoller` computing speed from consecutive fixes if `location.hasSpeed()` is false. Auto-picks the single connected emulator (or `SIMULATOR_ADB_DEVICE`) and degrades gracefully with a warning if `adb` / emulator is absent.
- **Motion state seam (`MotionStateProvider`):** Because `android/` has no `ActivityRecognition` code yet, 0.7.6 defines a small `MotionStateProvider` interface (shared with Release 0.7 Epic 1) plus a **debug-only `adb` broadcast receiver** that emits synthetic `IN_VEHICLE` / `STILL` transitions in sync with departure and station dwell.
- **Web control panel (`/sim`):** Tiny self-contained HTML UI served directly by `apps/local-timetable/server` when `SIMULATOR_MODE=1`, backed by `/sim/state` (SSE or JSON). Controls: bundle selector, `Start`, `Pause`, `Reset`, `Jump to next stop`, and `1×` / `5×` / `20×` speed multiplier.

---

## Epic 1 — Journey & Speed Simulator (`SCRUM-114`)

### Scope
- Add `apps/local-timetable/bundles/` to `.gitignore`.
- Harvest CLI supporting `--sqlite <path>`, `±30 min` competing-services window, clean pre-Kafka base schedule reconstruction, `applied_updates` export, and trapezoidal (`15/70/15`) GPX generation (skipping stops without CRS/geo with warnings).
- Server `SIMULATOR_MODE=1` mode with isolated temp/in-memory SQLite DB, simulated `LondonClock`, `applied_updates` replay, `X-Simulated-Clock` header, `/sim` HTML control panel, `/sim/state` telemetry endpoint, and graceful `adb` emulator targeting (`emu geo fix` + motion broadcasts).
- Android `AppClock` central clock helper, `BuildConfig.DEBUG`-only OkHttp header interceptor, `FusedLocationProvider` `location.time` override in debug/replay mode, and `MotionStateProvider` interface + debug-only `adb` broadcast receiver for `IN_VEHICLE` / `STILL`.

### User impact (Before → After)
- **Before:** Testing boarding detection, *"Are you on this train?"* notifications, **Not this train** next-stop re-matching, and live stop-by-stop progress requires manually spoofing arbitrary GPS coordinates or physically riding a train.
- **After:** Developers and testers can harvest any past journey (and its competing trains) from an AWS `timetable.sqlite` snapshot into `apps/local-timetable/bundles/` and replay the exact schedule, Kafka updates, smoothed GPS/speed track, clock rate, and `IN_VEHICLE` / `STILL` transitions reproducibly from `/sim` in minutes.

### How to verify
1. Run the Harvest CLI against a `timetable.sqlite` snapshot (`--sqlite <path>`) for a multi-stop journey (e.g. `BHM` → `EUS`); confirm the bundle (target + `±30 min` competing services, clean base schedule, `applied_updates`, trapezoidal GPX) lands in `apps/local-timetable/bundles/` and is ignored by git.
2. Start the server with `SIMULATOR_MODE=1`, open `/sim`, select the bundle, and start playback at `5×` or `20×`.
3. Confirm responses include `X-Simulated-Clock: <epochMs>; rate=<multiplier>`, the main SQLite DB is untouched, and no Kafka connection is opened.
4. Confirm emitted GPS speed drops to `~0 mph` during station dwell, follows the `15/70/15` accel/cruise/decel curve between calling points, and fires synthetic `IN_VEHICLE` / `STILL` broadcasts in sync.
5. Confirm Android's boarding notification (*"Are you on this train?"*), **Not this train** next-stop re-match (using the harvested competing services), and ongoing journey notification all trigger accurately along the simulated route, with delays/platform changes matching the harvested `applied_updates`.
6. Stop replay mode and verify the next HTTP response omits `X-Simulated-Clock` and resets `AppClock` to real time.
7. Jump to the final stop and verify the journey completes cleanly and dismisses the ongoing notification.

---

## Out of Scope / Follow-ups
- Committing real passenger/timetable bundles to git (bundles live in gitignored `apps/local-timetable/bundles/`).
- Automated CI emulator farm integration (can consume the same bundle format in a future epic).
- Live in-app production/release build hooks (`AppClock` header interceptor and motion broadcast receiver are **debug-only**).
- Full coroutine `delay()` virtual-time scaling across the Android app (optional helper only).
