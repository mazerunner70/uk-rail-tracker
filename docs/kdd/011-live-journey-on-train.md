---
id: KDD-011
title: Release 0.7 — Live journey & on-train experience
type: Release goals & epic specification
status: draft
date: 2026-12-27
app: local-timetable
related:
  - docs/kdd/002-terminology-map.md
  - docs/kdd/004-client-backend-data-needs.md
  - docs/kdd/008-board-contract.md
  - docs/kdd/010-commute-context-ranking.md
source_of_truth:
  - apps/local-timetable/android/
  - apps/local-timetable/server/
  - apps/local-timetable/web/
---

# KDD-011 — Release 0.7: Live journey & on-train experience

Draft goals and epic breakdown for **Release 0.7**, mirroring the structure of Release 0.6 ([KDD-010](010-commute-context-ranking.md)).

Scope is **full-stack** (Android + backend + web). Every epic includes a **User impact (Before → After)** and **How to verify** section so changes are easy to validate from an app user's perspective.

---

## Release 0.7 Goals

1. **Seamless transition into the live journey:** From any `Home` or `AtStation` card, commuters can board a train in one tap — or accept a GPS/speed-assisted *"Are you on this train?"* prompt — without losing context.
2. **Clear, reliable on-train progress:** Show real-time next stop, arrival ETA, calling-point progression, delays, and platform/exit info when available.
3. **Trustworthy live data end-to-end:** Harden backend live polling/SSE, run-date and cancellation edge cases, and delay/ETA accuracy so Android and web agree on what's happening.
4. **Web read-only live parity:** Bring the same live ETA, calling points, and disruption state to the web app.
5. **Actionable alerts & disruption recovery:** Notify users locally for approaching destination stop, platform changes, and delay spikes, handle offline/stale data gracefully, and suggest alternative trains when disrupted.

---

## Epic 0 — Live Data & ETA Accuracy Foundations (Backend)

### Scope
- Harden live service polling / SSE reconnect & backoff behavior.
- Tighten known run-date, cancellation, short-formation, and part-cancellation edge cases.
- Ensure consistent delay/ETA calculation between `GET /board` and the live train detail endpoint.
- Ensure the live service payload carries everything needed by Android and web (calling points, expected vs scheduled times, platform, disruption status, staleness timestamp).

> **Note:** Broad parity auditing between the MCA + Darwin Kafka feed and the original Live Departures & Arrivals Board API is deliberately **deferred to Release 0.7.5** (see [Out of scope / Deferred to Release 0.7.5](#out-of-scope--deferred-to-release-075) below) so Epic 0 does not turn into an open-ended Darwin edge-case investigation that blocks v0.7.
- build out a data contract doc in kdd folder that shows the evolving data requirements for the backend such that a later spec can be written fro the backend to support a deep refactoring.

### User impact (Before → After)
- **Before:** Live updates can drop silently, show stale or previous-day status after a restart/midnight cutover, or disagree slightly between board and train detail views.
- **After:** Trains stay live and consistent across both the station board and the active journey view, with accurate delays, cancellations, and clear "last updated" freshness.

### How to verify
1. Trigger a brief network drop / server restart while viewing a live train; confirm SSE/polling reconnects automatically and updates resume without manual refresh.
2. Check a cancelled or part-cancelled service and verify both board and detail views show the same cancelled state and do not carry over yesterday's run-date data.
3. Confirm a delayed service shows identical expected departure/arrival times across `GET /board` and the live train detail endpoint.


---

## Epic 1 — Boarding Transition: Manual Tap-to-Board + Assisted Prompt (Android)

### Scope
- One-tap **Board this train** action from `Home` (`Idle` and `AtStation`) cards and train detail sheets.
- Switching active journeys: tapping **Board** on a new train while another journey is active replaces it immediately with a quick **Undo** snackbar/toast (supports frictionless interchange).
- Optional, privacy-preserving on-device *"Are you on this train?"* check delivered as a **non-interrupting notification** (with **Yes** / **Not this train** actions) rather than interrupting active app use:
  - Runs in a **foreground + short-lived window** only (while the app is open or within ~15 min of viewing a station/departure; **no `ACCESS_BACKGROUND_LOCATION`**).
  - Uses Android's **Activity Recognition Transition API** (`IN_VEHICLE`) to cheaply detect motion before sampling GPS, avoiding unnecessary continuous GPS polling.
  - Only notifies on a **single best match** (speed > ~15 mph away from station + direction match); skips the prompt if 2+ close candidates are ambiguous.
  - **Next-stop re-match after "Not this train":** If the user taps **Not this train** while still moving fast enough, wait for the next stop, match the new station by GPS, find a train calling at **both the old and new station** at those times, and prompt again once.
- Tapping **Yes** (or manually boarding) transitions cleanly into the active journey state without forcing the user out of what they are doing; safe exit/reset when the journey ends or is cancelled.

### User impact (Before → After)
- **Before:** Users can see departures on Home, but have no frictionless way to lock onto the specific train they just boarded.
- **After:** One tap (or answering a quiet notification) locks the app onto their current train for the rest of the trip without interrupting what they're doing.

### How to verify
1. Open `Home`, tap **Board** on a departing train, and verify the app activates the journey for that exact service and run date.
2. Simulate/replay a GPS track departing a station at rail speed matching a scheduled service; verify the *"Are you on this train?"* notification appears (with no blocking in-app modal) and responds to both **Yes** and **Not this train**.
3. End/cancel the active journey manually and verify the ongoing notification is dismissed and `Home` returns cleanly to normal card ranking.

---

## Epic 2 — On-Train Live Progress View (Android)

### Scope
- **Ongoing journey notification** updated via a foreground service polling `/service` every ~30s (using the existing `specialUse` FGS declaration in `AndroidManifest.xml`), stopping automatically on arrival or manual end:
  - Line 1: Next stop + live ETA + delay delta (e.g. `Next: Coventry · 18:24 (+3m)`).
  - Line 2: **Favourite destination ETA + delay delta** (e.g. `Euston · 19:12 (+3m)`).
  - Tap opens the **Home** page with its detailed tracking view; action button **End journey**.
- **Arrival & missed-stop detection:**
  - Auto-complete shortly after passing the destination if the phone is no longer in-vehicle (`IN_VEHICLE` stopped).
  - If the phone is **still in-vehicle** after the train resumes past the destination stop, set journey status to **`MISSED_STOP`** (recovery actions tracked in **Release 0.7.7 — Handle missed stop**).
- Live stop-by-stop progress strip showing passed stops, current segment/next stop, and destination stop.
- Passed stops are **greyed out with a tick (✓)** showing the app detected the stop at the station and the subsequent resume of train speed.
- Prominent next-stop name, live arrival ETA (with delay delta), and platform/exit info when available.
- Calling-point list with expected vs scheduled times and cancelled/skipped stop indicators.
- Persisted active journey across app backgrounding and process death until arrival or manual exit.

### User impact (Before → After)
- **Before:** Users have to repeatedly re-open station boards to check where their train is and when it reaches their stop.
- **After:** A persistent notification gives next stop and ETA at a glance, and tapping it opens `Home` directly into full live stop-by-stop tracking.

### How to verify
1. Board a train with multiple intermediate stops (manually or via **Yes** on the boarding notification); confirm an ongoing notification stays visible with live next stop and ETA.
2. Tap the ongoing notification from the shade/lock screen and verify it opens the **Home** page with detailed live tracking for that train.
3. Confirm passed stops grey out, the next stop and ETA are highlighted, and remaining stops count down correctly.
4. Background and kill/reopen the app mid-journey; confirm the active journey and notification restore to the same train and refresh live times.
5. Verify a delayed train displays both scheduled and expected arrival times clearly at the destination stop.

---

## Epic 3 — Web Read-Only Live Journey Parity (Web)

### Scope
- Live train detail / journey view on web matching the backend contract from Epic 0 (**strictly single-service read-only** — no favourite presets, no `MISSED_STOP`, no boarding notifications).
- Same live ETA, stop-by-stop calling points, delay/cancellation badges, and freshness/staleness indicator as Android.
- **Shareable REST URL** `/service/:guid/:runDate` (with SPA rewrite/fallback) so a user can open the same train directly in a browser.
- **Always poll** `GET /service` every **30s**, even when the tab is hidden.
- **Stale / offline badge:** Display a clear stale indicator when **> 60s since the last successful fetch** (2× poll interval) **or** when `lastUpdatedAt` is older than **5 min**.

### User impact (Before → After)
- **Before:** Detailed live journey progress is Android-first; opening a train on the web doesn't give full live parity.
- **After:** Commuters (or anyone they share a link with) see the exact same live ETA, calling points, and disruption state on desktop/mobile web.

### How to verify
1. Open the same active service side-by-side on Android and web; verify expected times, calling-point statuses, and delay/cancellation badges match.
2. Copy/open the service URL in a fresh browser tab and confirm it loads directly into that live service.
3. Simulate stale/disconnected feed data and verify the web UI displays a clear stale/offline indicator rather than silently showing old times.

---

## Epic 4 — Local Alerts, Disruption Recovery & Offline Resilience (Android + Backend)

### Scope
- **Local Android notifications** (user-configurable toggles) for:
  - Approaching destination stop (e.g. 1 stop away / configurable minutes before ETA).
  - Platform change on the boarded or upcoming service.
  - Delay spike beyond threshold (e.g. +5 min jump).
- **In-journey disruption recovery:** When the boarded/selected service is cancelled, terminated short, or heavily delayed, surface alternative catchable trains to the same destination.
- **Offline & stale-data resilience:** Show last-known live state with clear timestamp and degraded-mode badge when connectivity drops (e.g. in tunnels).

### User impact (Before → After)
- **Before:** Users have to keep checking the screen to avoid missing their stop, discovering a platform change too late, or realizing their train was cancelled.
- **After:** The phone taps them on the shoulder for approaching stops, platform changes, and big delays; handles tunnels/offline gracefully; and suggests alternative trains when things go wrong.

### How to verify
1. Trigger each alert condition in test/mock data (approaching stop, platform change, delay spike) and verify the local notification fires once without spamming duplicates.
2. Disable alerts in settings and confirm no notifications fire.
3. Mark the active service as cancelled or terminated short; verify an alternative train suggestion to the same destination appears and can be tapped to switch/view.
4. Turn on airplane mode mid-journey; verify the app keeps showing the last-known stops/ETA with a clear "offline / stale" indicator, and recovers automatically when reconnected.

---

## Out of scope / Deferred to Release 0.7.5

### Release 0.7.5 — Kafka (MCA + Darwin) vs Live Board API Parity Comparator
- **Why separate:** v0.7 is strictly about user-visible boarding and on-train experience, where every epic has a direct *before → after* difference verifiable in the app. A schedule/feed parity comparator is an internal ops/data-quality tool — it does not change the UI until discovered bugs are triaged and fixed.
- **Planned approach:**
  1. Run an **out-of-band, sampled parity job** (not on user request traffic) comparing our cheap MCA + Darwin Kafka state against the original Live Departures & Arrivals Board API for selected commuter stations across peak, off-peak, and midnight/`04:00` cutover windows.
  2. **Debounce propagation lag** (re-check mismatches once after 30–60s) and enforce a strict daily API call budget.
  3. **Bucket mismatches** into actionable categories: `missing_in_kafka`, `extra_in_kafka`, `status_mismatch`, `time_drift` (> 1–2 min), `platform_mismatch`, `calling_point_mismatch`, and `run_date_mismatch`.
  4. **Save compact mismatch fixtures** (raw snippets from both sources) to drive targeted regression tests and fixes for the Kafka/Darwin processor.

