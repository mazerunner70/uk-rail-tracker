# Local Timetable — Native Android Implementation Plan

Plan for a new native Android app under `apps/local-timetable/android/` that:

1. **Keeps the key UX of the existing UK Rail Tracker app** (bottom nav, commute Home, Nearby, Journeys, Settings, walk-up → board → on-train).
2. **Replaces direct Darwin LDB phone calls** with the local-timetable **MCA + Kafka** HTTP API.
3. **Adds** the local-timetable exploration surface (Network / Pair / Route & Live Track) from the web FE.

Design canon: [KDD-001](../kdd/001-live-track-station-chart-window.md) · [KDD-002](../kdd/002-terminology-map.md) · [KDD-003](../kdd/003-journey-window-station-chart.md).  
Web data/behaviour reference: `apps/local-timetable/fe/src/` · `apps/local-timetable/server/`.  
Existing app reference: repo-root `android/` · [architecture.md](../architecture.md) · [milestone-roadmap.md](../milestone-roadmap.md).

---

## Glossary

| Term | Meaning here |
|------|----------------|
| **local-timetable** | MCA/SQLite + Kafka overlay + HTTP under `apps/local-timetable/` |
| **UK Rail Tracker** | Existing commute Android product under repo-root `android/` |
| **MCA** | Published timetable load (today’s CIF/MCA → SQLite journeys + calling points) |
| **Kafka overlay** | Darwin Push Port JSON → forecast times, cancel, deactivate, platform, etc. on those journeys |
| **LDB** | OpenLDBWS (`GetArrDepBoardWithDetails`, `GetServiceDetails`) — what the existing app calls from the phone |
| **live-track context** | UI session for a selected Station or train (`routeTrack`) — not topology Route (KDD-002) |
| **spine / window / WINDOW_RADIUS** | Chart backbone and ±5 Station slice (KDD-003; `WINDOW_RADIUS = 5`) |
| **Survive** | Feature/UX that must remain in the new app (same job for the user), even if the data path changes |

---

## Decision: new app, MCA/Kafka data plane, surviving UX

**Create** `apps/local-timetable/android/` as a **new** app id (do not rewrite root `android/` in place).

| Keep (survive) | Change |
|----------------|--------|
| Bottom-nav product shape and commute flows (see tab analysis) | Live train data via local-timetable HTTP, **not** Darwin LDB keys on device |
| Session engine / geofence / GPS walk-up → boarding → on-train (device-side) | Service identity: Darwin `serviceID` → MCA `serviceGuid` |
| Favourites, commute windows, journey pin/history, neon theme | Station boards and A→B options derived from `/network`, `/pair`, `/service` |
| Bundled station metadata for GPS Nearby (`stations.xml`) where useful | Add Network / Pair / Route exploration (FE parity) |

Root `android/` can remain as the Darwin-direct product until this app replaces it; this plan does not require deleting it first.

---

## Existing app — tab analysis (what must survive)

The existing app has **four** bottom-nav tabs (not three): **Home**, **Nearby**, **Journeys**, **Settings**. The three primary feature tabs are Home / Nearby / Journeys; Settings is configuration that those tabs depend on.

Sources: `AppNavHost.kt` top-level destinations; Home bodies in `HomeUi.kt`; M1–M6 in [milestone-roadmap.md](../milestone-roadmap.md).

### Tab 1 — Home (survive)

Contextual commute dashboard driven by a **session state engine** (Idle → Near → At → Confirming → OnTrain).

| Body / chrome | What the user gets | Current live data |
|---------------|--------------------|-------------------|
| **StationList** | 1–3 commute/favourite stations with next-train chips + disruption banner | `GetArrDepBoardWithDetails` per CRS |
| **AtStation** | Walk-up locked origin → trains to each favourite destination (next hour) + **platform watch** | Board + `filterCrs` per favourite |
| **BoardingPrompt** | Confirm / pick co-departing candidate after leave-station GPS | Recent board candidates + motion |
| **OnJourney** | Progress, countdown, calling-point diagram, delay, route-mismatch, arrival buzz | `GetServiceDetails` + GPS |
| **Presence chrome** | Not at station / Near / At / Boarding / On journey | GPS + geofence (device) |

**Survive:** all Home bodies and the presence bar.  
**Data swap:** boards and service detail come from MCA/Kafka views (see gaps). GPS/geofence/session logic stays on-device.

### Tab 2 — Nearby (survive)

| Piece | Behaviour | Current data |
|-------|-----------|--------------|
| Nearby list | Stations sorted by GPS distance | Bundled `stations.xml` → Room + Fused Location |
| Search | Filter all stations by name/CRS | Bundled metadata |
| Station detail | Static info + **live departure board** | Room + `GetArrDepBoardWithDetails` |

**Survive:** GPS nearby, search, station detail shell, live board UX.  
**Data swap:** board rows from MCA/Kafka (network trains calling that CRS), not LDB. Static lat/lng/accessibility still from bundled stations (or schematic CRS set — see gaps).

### Tab 3 — Journeys (survive)

| Piece | Behaviour | Current data |
|-------|-----------|--------------|
| Favourites / recents / history | Saved OD pairs, recent plans, `journey_log` | DataStore + Room (local) |
| Plan journey | Pick origin + destination | Station search (local) |
| Journey options | Direct/through services A→B | LDB board with `filterCrs` / `filterType=to` (M3 v1 — not full RTJP) |
| Journey detail / pin | Live calling points, delay, pin until arrival | Board + `GetServiceDetails` |

**Survive:** favourites, planner shell, options list, detail, pin, local history.  
**Data swap:** options ≈ trains that call earlier then later (`POST /pair` + `/service`); identity is `serviceGuid`.

### Tab 4 — Settings (survive)

| Piece | Behaviour | Live API? |
|-------|-----------|-----------|
| Favourite stations | CRS set for Home / walk-up destinations | No (local) |
| Commute windows | Day/time → station for Home StationList | No (local) |
| Background refresh toggle | WorkManager home poll | Polls live boards today → would poll local-timetable HTTP |

**Survive:** favourites + commute windows (Home depends on them). Background refresh can stay, pointed at the new API.

### Cross-cutting (survive unless noted)

| Capability | Survive? | Notes |
|------------|----------|-------|
| Session engine / geofences / walk-up simulator | Yes | Device-side; not LDB |
| Neon theme / navigation shell | Yes | |
| Foreground on-train tracking notification | Yes | |
| Delay Repay / compensation inbox (M7) | Optional later | Needs operator thresholds + delay history; MCA has `toc` + delay minutes when Kafka runs |
| Direct Darwin API keys on device | **No** | Server owns MCA + Kafka |
| National multi-TOC boards | **Out for now** | LM-only accepted |

---

## Data plane: LDB today → MCA/Kafka tomorrow

```mermaid
flowchart LR
  subgraph today [Existing android/]
    Phone1[Phone] --> LDB[OpenLDBWS]
    Phone1 --> GPS1[GPS / geofence]
  end
  subgraph tomorrow [New local-timetable android]
    Phone2[Phone] --> HTTP[local-timetable HTTP]
    HTTP --> SQLite[(MCA + Kafka SQLite)]
    Phone2 --> GPS2[GPS / geofence]
  end
```

| Existing call | Role in app | MCA/Kafka analogue | Available now? |
|---------------|-------------|--------------------|----------------|
| `GetArrDepBoardWithDetails/{crs}` | Home chips, Nearby board, disruption severity | Derive from `GET /network` trains whose stops include CRS (client-side or new server `/board`) | **Partial** — data in `/network`, **no station-board endpoint** yet |
| Same + `filterCrs` | Walk-up to favourites, Journey options | `POST /pair` `{ earlierCrs, laterCrs }` + enrich via `/service` | **Partial** — pair exists; not identical to LDB filter semantics / ordering |
| `GetServiceDetails/{serviceId}` | On-train progress, journey detail | `GET /service?guid=` | **Yes** — `ServiceDetail` with booked + forecast, platform, tags |
| Bundled `stations.xml` | Nearby GPS, names, accessibility | Keep bundling **or** limit to schematic CRS in `GET /network-map` | **Yes** for metadata; live coverage still LM-only |
| Knowledgebase incidents / HSP / RTJP | Roadmap / unused or deferred | Not in local-timetable server | **No** |

Server endpoints to reuse (`apiClient.ts` / `httpServer.ts`):

| Method | Path | Role |
|--------|------|------|
| `POST`/`GET` | `/load` | Timetable load gate |
| `GET` | `/network-map` | Schematic |
| `GET` | `/network` | All LM journeys today (+ Kafka overlays), cursor merge |
| `GET` | `/board?crs=` | Station board (+ optional `toCrs`); Home/Nearby contract |
| `POST` | `/pair` | Trains calling earlier then later CRS |
| `GET` | `/service?guid=` | Single-journey detail |

Kafka is a **hard dependency** for live UX. If env is missing the server can still serve booked MCA — treat that as a deploy failure, not a supported mode.

---

## Coverage matrix — can MCA/Kafka show the same?

Legend: **Yes** = available · **Derive** = buildable from current payloads · **Gap** = missing or materially different · **No** = not in this data plane.

### Accepted product constraints (decision)

| Constraint | Decision |
|------------|----------|
| TOC scope | **LM only** for now — national / other TOCs not required |
| Operator label | Always LM (map `toc` locally if shown) |
| Live overlay | **Kafka always on** in deployed environments (hard dependency for live UX) |
| Service identity | Prefer **`serviceGuid`** (stable for the journey; better than Darwin LDB `serviceID`) |
| Incidents / HSP / RTJP | Out of scope (board-derived disruption is enough) |
| Station display names | CRS from MCA; pretty names from bundled station directory |

Under those constraints, MCA + Kafka is **sufficient** for the surviving commute tabs. Remaining items are engineering (e.g. `/board`) or later enrichments, not day-1 data blockers.

### Why “Kafka always on” was flagged (ops, not model)

Not a schema gap if Kafka is mandatory. The earlier warning was **operational**:

- If Kafka env is missing, the server still boots and serves **booked MCA only** (forecasts/platforms empty). Treat missing Kafka as a **deploy failure**, not a supported mode.
- During MCA reload the overlay is **paused** and then seeks to the **live end** — messages during the load are not replayed (`kafka-updates.md` Load hand-off). Expect a short stale window after each daily load.
- Even with Kafka healthy, **platform can stay null** until Darwin publishes a TS platform for that stop (MCA load does not populate planned platforms into `calling_points.platform`). Same real-world pattern as waiting for a board announcement — UI should show “Platform —”, not hang forever.

### Push Port types we ignore — showstopping?

Consumer applies only **`TS`**, **`schedule`** (cancel flag), **`deactivated`**. Ignored: `association`, `OW`, `trainAlert`, and other Darwin keys (offset still advances).

| Ignored / limited | Needed for LM commute v1? | Notes |
|-------------------|---------------------------|-------|
| `association` (join/divide) | **No** | Track one `serviceGuid`; joins are later polish |
| `OW` / `trainAlert` | **No** | Free-text station/train alerts — nice disruption copy, not required for boards/progress |
| `schedule` does **not** rewrite calling points | **Rare edge** | Whole-journey cancel works; mid-day path rewrite / partial stop cancel can leave MCA calling order stale until next load. Not day-1 showstopping for typical LM commute; handle later if route-mismatch false positives appear |
| Formation / length / misc tags | **No** | Optional strip chrome |

**Nothing showstopping** for Home / Nearby / Journeys / walk-up → on-train given LM + Kafka-on. Watch later: schedule-driven calling-point rewrites if on-train mismatch becomes noisy.

### Critical / product-wide (after decisions)

| Need | Status | Detail |
|------|--------|--------|
| LM journeys + stops + times | **Yes** | MCA |
| Forecast / delay / cancel / deactivated | **Yes** | Kafka (required) |
| Platform | **Yes when Darwin sends it** | Via Kafka TS; null until then |
| `serviceGuid` as pin/log id | **Yes** | Preferred over LDB `serviceID` |
| Station boards API | **Yes** | `GET /board?crs=` (+ optional `toCrs`) |
| National / other TOCs | **Accepted out** | — |
| Incidents / HSP / RTJP | **Accepted out** | — |

### Per surviving surface

Design-of-record for fields, volumes, fallbacks, and cache/TTL: [KDD-004](../kdd/004-client-backend-data-needs.md).

| Surface | Feature | MCA/Kafka path | Status |
|---------|---------|----------------|--------|
| **Home StationList** | Next trains at commute CRS | `GET /board?crs=` | **Yes** |
| **Home StationList** | Disruption banner | Delayed/cancelled among board rows | **Derive** |
| **Home AtStation** | Trains origin → favourite | `/board?crs=&toCrs=` or `/pair` + enrich | **Yes** |
| **Home AtStation** | Platform watch | Poll `/service` until platform set | **Yes** (Kafka on; UI for unknown) |
| **Home Boarding** | Candidate list | Board window around depart + GPS | **Derive** |
| **Home OnJourney** | Progress / ETA / mismatch | `/service` + GPS | **Yes** |
| **Nearby** | Distance sort | Bundled lat/lng | **Yes** |
| **Nearby / Station detail** | Departure board | `/board?crs=` | **Yes** |
| **Nearby** | Accessibility / address | `stations.xml` | **Yes** |
| **Journeys options** | A→B services | `/board?toCrs=` or `/pair` + `/service` | **Derive** |
| **Journeys detail/pin** | Live calling points | `/service` by `serviceGuid` | **Yes** |
| **Settings** | Favourites / windows | Local DataStore | **Yes** |
| **FE Network/Pair/Route** | Schematic live track | `/network-map`, `/network`, spine port | **Yes** |

### Server follow-ups (not data blockers)

1. Deploy guard: fail health check if Kafka overlay is not running.
2. Later: apply richer `schedule` / association / alert messages if product needs them.

---

## Target layout

```text
apps/local-timetable/
├── fe/                 # web reference + golden tests
├── server/             # MCA + Kafka HTTP — extend if /board needed
├── db/
└── android/            # NEW
    ├── settings.gradle.kts
    ├── app/            # Compose: surviving tabs + Network/Pair/Route
    └── domain/         # pure: spine/window + board/pair projections from DTOs
```

| Field | Value |
|-------|--------|
| Path | `apps/local-timetable/android/` |
| `applicationId` / `namespace` | `com.ukrailtracker.localtimetable` |
| UI | Kotlin + Jetpack Compose |
| HTTP | OkHttp / Retrofit → local-timetable server |
| Auth | Cognito when server requires it (FE parity) |
| Location | Same as today (Play Services + geofences) — **not** replaced by Kafka |

---

## Product surface (combined)

**Surviving tabs (from UK Rail Tracker):** Home · Nearby · Journeys · Settings  

**Additive exploration (from local-timetable FE):** Network overview · Pair · Route & Live Track (KDD-003)

**Phase 0 nav decision:** keep the four surviving tabs; Network / Pair / Route is a **drill-in stack** (not a 5th tab), entered from Nearby (and later Journeys where pair language already exists), mirroring the FE page hierarchy (`network` → `pair` / `route`).

**Visual theme (locked):** port the existing neon theme from root `android/` (`ui/theme/Color.kt`, `Theme.kt`, `Type.kt`) into `apps/local-timetable/android/`. Dark neon palette is mandatory for all Compose UI from Phase 1 onward — wrap the app in neon `MaterialTheme` from day one; placeholders use neon background/surface/accents (no Material default light theme interim).

Load gate: poll `/load` until MCA ready before showing live boards.

---

## Architecture sketch

```mermaid
flowchart TB
  subgraph ui [Presentation]
    Tabs[Home / Nearby / Journeys / Settings]
    Explore[Network / Pair / Route]
  end
  subgraph domain [Domain]
    Session[Session engine + geofence — survive]
    Board[Board / pair projection from NetworkAnswer]
    Spine[JourneySpine / RouteLiveModel — FE port]
  end
  subgraph data [Data]
    Api[ApiClient — no LDB keys]
    Local[Room stations + DataStore favourites]
    Loc[LocationProvider]
  end
  Server[local-timetable server: MCA + Kafka]

  Tabs --> Session
  Tabs --> Board
  Explore --> Spine
  Session --> Loc
  Session --> Board
  Board --> Api
  Spine --> Api
  Api --> Server
  Tabs --> Local
```

**Rule:** UI never imports Darwin DTOs. Live trains only enter through local-timetable DTOs → domain.

---

## Domain port (FE algorithms + commute projections)

| Source | Android target | Notes |
|--------|----------------|-------|
| `journeySpine.ts` | `JourneySpine` | KDD-003 window + side branches |
| `routeLiveModel.ts` / `routeStrip.ts` | Route live + strip helpers | Exploration Route tab |
| `controller.ts` helpers | Visibility / pair / clock helpers | Where useful |
| New | `StationBoardProjector` | `GET /board` (+ optional `/network` fallback) → Home/Nearby chips |
| New | `PairToJourneyOptions` | `/pair` + `/service` → Journeys options / walk-up rows |
| Existing session package (conceptual port) | Session engine | Survive behaviour; swap repository implementations |

**Golden tests:** FE spine fixtures; plus board/pair fixtures asserting LM-only expected rows.

---

## Phased delivery

### Phase 0 — Contract + gap decisions

1. **Done:** Surviving tabs Home / Nearby / Journeys / Settings; Network / Pair / Route is drill-in (not a 5th tab); neon theme mandatory from Phase 1.
2. **Done:** LM-only, Kafka always on, `serviceGuid` identity.
3. **Done:** **`GET /board?crs=`** (+ optional `toCrs`) is the Home/Nearby contract (M0 may briefly derive from `/network` until Android consumes `/board`).

### Phase 1 — Scaffold

New Gradle app; Compose nav with four surviving tabs (placeholders OK); **neon theme from day one**; Cognito + API base URL; **no** Darwin keys.

### Phase 2 — Data layer

1. **Done:** `LocalTimetableApiClient` for `/load`, `/network`, `/network-map`, `/board`, `/pair`, `/service` (OkHttp + kotlinx.serialization DTOs → domain).
2. **Done:** Pure `mergeNetworkAnswer` + `NetworkCursor` in `:domain` (FE cursor merge parity).
3. **Done:** Bundled `stations.xml` → Room via `StationRepository` (Nearby GPS metadata).

### Phase 3 — Survive Home/Nearby/Journeys on MCA data

1. Station board projection → Home StationList + Nearby detail.  
2. Pair/filter → AtStation favourites + Journey options.  
3. `/service` → OnJourney + journey detail.  
4. Port/adapt session engine against new repositories.  
5. **UI:** “Platform —” until Darwin TS sets it; treat Kafka-down as error, not silent booked mode.

### Phase 4 — Exploration (FE parity)

1. **Done:** `:domain` KDD-003 `JourneySpine` + route helpers (`placeTrain`, `resolveRouteWindow`, pair derive) with spine/route golden tests.  
2. **Done:** Drill-in stack Network → Route → Pair (entry from Nearby + station live-track); shared `NetworkExploreRepository` cursor-merges `/network`.  
3. Strip/map visual polish completed in Phase 5.

### Phase 5 — UI fidelity + hardening

1. **Done:** `:domain` `stripLayout` + corridor heat + schematic markers; FE-mirroring goldens.  
2. **Done:** Compose `RouteStripCanvas` / `NetworkSchematicCanvas` (heat, pan/zoom, taps) replacing list placeholders.  
3. **Done:** `AskResult.Kind` threaded into explore + board UI (FE copy; held data on Comms).  
4. **Done:** GitHub Actions runs `./gradlew :domain:test :app:testDebugUnitTest`.

---

## First milestone (M0)

1. App installs; hits `/load` + `/network`.  
2. Nearby or debug: pick a **LM** CRS → show departures projected from `/network` (label TOC scope).  
3. Tap one `serviceGuid` → `/service` calling points.  

Proves MCA/Kafka path before porting the full session engine.

---

## Explicit non-goals

- Shipping Darwin LDB consumer keys inside this app  
- Pretending non-LM operators appear while server filter is `toc = 'LM'`  
- Changing KDD window rules in Android only (change KDD + FE first)  
- Requiring deletion of root `android/` before this app ships  

---

## References

| Doc / path | Why |
|------------|-----|
| [KDD-002](../kdd/002-terminology-map.md) | Terminology |
| [KDD-003](../kdd/003-journey-window-station-chart.md) | Station-tap chart |
| [architecture.md](../architecture.md) · [milestone-roadmap.md](../milestone-roadmap.md) | Surviving commute product |
| [data-sources.md](../data-sources.md) | What LDB provided historically |
| `apps/local-timetable/server/README.md` | MCA load + Kafka overlay |
| `apps/local-timetable/docs/kafka-updates.md` | What overlay writes |
| `apps/local-timetable/fe/src/types.ts` | Client payload shapes |
| `android/.../ui/navigation/AppNavHost.kt` | Four-tab nav |
