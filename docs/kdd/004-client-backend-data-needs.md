---
id: KDD-004
title: Client UI data needs vs backend supply
type: Architecture
status: current
app: local-timetable
related:
  - docs/kdd/002-terminology-map.md
  - docs/kdd/001-live-track-station-chart-window.md
  - docs/kdd/003-journey-window-station-chart.md
  - docs/impl/local-timetable-android.md
source_of_truth:
  - apps/local-timetable/server/src/httpServer.ts
  - apps/local-timetable/server/src/trainViews.ts
  - apps/local-timetable/fe/src/types.ts
  - apps/local-timetable/fe/src/apiClient.ts
  - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/remote/LocalTimetableApiClient.kt
---

# KDD-004 — Client UI data needs vs backend supply

What each **local-timetable** UI surface (Android + web FE) needs, what the Node backend can supply today, typical volumes and latency, sensible fallbacks, and cache/TTL guidance.

**Scope:** `apps/local-timetable` clients ↔ `apps/local-timetable/server` HTTP.  
**Out of scope (brief notes only):** legacy root `android/` Darwin OpenLDBWS clients; unimplemented national `/v1/*` in `server/PLAN.md`.

Terminology for places and paths follows [KDD-002](002-terminology-map.md). Live-track strip windows follow [KDD-003](003-journey-window-station-chart.md) (station tap) and [KDD-001](001-live-track-station-chart-window.md) (train tracking / corridor fallback).

## Glossary

| Term | Quick read |
|------|------------|
| **CRS** | Three-letter Station code (primary place id). |
| **serviceGuid** | MCA / local-timetable journey identity (not Darwin LDB `serviceID`). |
| **Live-track context** | UI session for a selected Station or train (Route & Live Track) — not topology Route. |
| **Load gate** | Client waits until day timetable is ready (`POST`/`GET /load`) before board/network/service asks. |
| **generation** | Timetable load identity on `/network`; cursor mismatch forces a full snapshot. |
| **revision** | Monotonic overlay cursor (`MAX(applied_updates.id)`); used with `since` for deltas. |
| **full vs delta** | `/network` returns all trains (`full: true`) or only changed guids + `removed` (`full: false`). |
| **WINDOW_RADIUS** | **5** — Stations either side of centre on the live-track spine (KDD-003). |
| **UI stale** | Android boards treat `ageMs > 90_000` or `fromCache` as stale for chrome. |
| **Device hold** | In-process / Room / DataStore cache on the client. |
| **HTTP TTL** | `Cache-Control` / CDN lifetime when a front door is enabled (not set on Node today). |

## 1 — Backend inventory

Base: Node HTTP (Compose / EC2). Optional gzip when body ≥ ~1 KB and the client accepts encoding. **Poll model only** — no WebSocket push. Freshness = published MCA day timetable + Kafka Push Port overlay into the same SQLite.

| Method | Path | Purpose | Key response fields |
|--------|------|---------|---------------------|
| `POST` | `/load` | Start MCA→SQLite load | `LoadProgress`: `state`, `howFar?`, `sentence` |
| `GET` | `/load` | Poll load progress | Same |
| `GET` | `/network` | All LM journeys for today (+ overlay); optional delta | `calendarDate`, `trains[]` (`serviceGuid`, OD, `reachedCrs`/`nextCrs`, `scheduledTime`, `problem`, `statusLabel`, `delayMinutes`, `stops[]`, `eventTags`), `generation`, `revision`, `full`, `removed[]` |
| `GET` | `/network?since=&generation=` | Incremental after first full | Same shape; shrinks payload when cursor matches |
| `GET` | `/network-map` | Schematic topology for map + strip | `loadDay`, `hdSequence`, `stations[]` (`crs`, `x`, `y`, `rank`, `lane`), `corridors[]`, `lines?[]` (`id`, `stations`), `width`, `height` |
| `GET` | `/board?crs=&toCrs=` | Station departure board (optional dest filter) | `calendarDate`, `crs`, `toCrs?`, `trains[]` (guid, OD, status, delay, place, `boardTime` / platform / length, tags) |
| `POST` | `/pair` | Trains calling earlier CRS then later CRS | Body `{ earlierCrs, laterCrs }` → pair + `trains[]` (guid, status, place, issue labels) |
| `GET` | `/service?guid=` | One journey detail | OD, place, status, delay, length, `stops[]` (public + forecast + platform), `updates[]`, tags |

**Errors clients must handle:** `400` bad params; `404` unknown service; `503` `{ reason: "missing"|"deleted"|"locked"|"older-schema" }` while load unavailable; `405`/`500` as usual.

**Not supplied by this API today:** station catalogue metadata (names, lat/lng, accessibility), national/multi-TOC coverage, KB incidents, HSP history, multi-leg RTJP, `serviceID`→`serviceGuid` resolve, HTTP `Cache-Control` / `ETag`.

```mermaid
flowchart LR
  subgraph clients [Clients]
    Home[Home boards]
    Explore[Network Route Pair]
    Journey[Journey options detail]
  end
  subgraph api [local-timetable server]
    Board["/board"]
    Network["/network"]
    Map["/network-map"]
    Pair["/pair"]
    Service["/service"]
    Load["/load"]
  end
  Home --> Board
  Home --> Service
  Explore --> Network
  Explore --> Map
  Explore --> Service
  Journey --> Pair
  Journey --> Service
  Home --> Load
  Explore --> Load
  Journey --> Load
```

## 2 — UI → data matrix

Local-only stores (favourites, commute windows, pins, recent searches, journey log, GPS) are noted where they replace or augment the API.

### 2.1 Auth / chrome / load

| Surface | Needs | Supply | Hold / refresh |
|---------|-------|--------|----------------|
| Cognito sign-in (Android) | Auth tokens | Cognito Hosted UI (not timetable API) | Session tokens |
| Speed / commute chrome | GPS speed; session phase | On-device GPS + commute engine | GPS ~10 s |
| Timetable ready | Load state sentence | `POST`/`GET /load` | Poll until succeeded (Android gate up to ~60×1 s) |

### 2.2 Home (Android)

| Body | Needs | Supply | Hold / refresh |
|------|-------|--------|----------------|
| **StationList** | Contextual CRS/names; next deps (time, dest, platform, status); disruption summary; commute/fav reason | Local: commute windows + favourites. Live: `GET /board?crs=` per CRS | Pull on enter / refresh; UI stale >90 s; WorkManager bg ≤15 min for ≤5 CRS |
| **AtStation** | Origin CRS/name; fav destinations; next services to favs; optional platform watch | Room stations; `GET /board?crs=&toCrs=` (or pair+service); `GET /service` for platform | Board on enter; service poll until platform known |
| **BoardingPrompt** | Candidate serviceGuids, O/D, times, platforms | Derive from boards + session boarding snapshot | Session memory |
| **OnJourney** | Calling points; minutes remaining; delay; stop progress; GPS mismatch | `GET /service?guid=` (+ board context); GPS | Poll **45 s** moving / **60 s** stopped |

### 2.3 Nearby / Search / Settings / Journeys list (Android)

| Surface | Needs | Supply | Hold / refresh |
|---------|-------|--------|----------------|
| **Nearby** | Closest Stations by GPS (CRS, name, operator, distance) | Bundled catalogue → Room + Fused location — **no live API** | GPS + Room |
| **Search / pickers** | CRS, name, operator; recent CRS | Room + `RecentSearchStore` | Local |
| **Settings** | Favourite Stations; commute windows; bg refresh toggle | DataStore + Room names; schedules `HomeRefreshWorker` | Local |
| **Journeys list** | Pinned / fav / recent pairs; trip history | DataStore + Room `JourneyLog` — **no live API** | Local |

### 2.4 Station detail / journey planner stack (Android)

| Surface | Needs | Supply | Hold / refresh |
|---------|-------|--------|----------------|
| **Station detail** | Station meta; departure rows; stale flag | Room + `GET /board?crs=` | Pull / pull-to-refresh; stale >90 s |
| **Journey planner** | O/D CRS/names | Room only | Local |
| **Journey options** | Services calling O then D: dep/arr/plat/operator/status; disruption | `POST /pair` then enrich up to ~40× `GET /service`, sort, take ~10 | On navigate / explicit refresh (`forceRefresh` should bypass device cache) |
| **Journey detail** | Full calling points + actuals/forecasts; pin state | `GET /service`; `PinnedJourneyStore` | Poll **45 s** |

### 2.5 Network / Route / Pair explore (Android + FE)

| Surface | Needs | Supply | Hold / refresh |
|---------|-------|--------|----------------|
| **Network overview** | Schematic layout; all live trains; corridor heat / markers; schedule focus | `GET /network-map` once; `GET /network` full then delta | Map held for process/session (invalidate on `loadDay`/generation change); network merge **~15 s** (FE `intervalSeconds` default 15, user-editable) |
| **Route strip (station tap)** | Window CRS ±`WINDOW_RADIUS`; Junction side branches; trains on strip; LED dep/arr board for focus CRS | Held `/network` trains through S + optional diagram fallback; algorithm [KDD-003](003-journey-window-station-chart.md); `GET /board?crs=` for header vboard | Rebuild on each network tick; board with poll (~15 s) |
| **Route strip (train track)** | OD/spine window; train place; optional forecasts; LED board for next/reached CRS | Held network + diagram ([KDD-001](001-live-track-station-chart-window.md)); `GET /service` when tracking; `GET /board?crs=` for next/reached | Network 15 s; service **~15 s** on train-track path; board with poll |
| **Pair explore panel** | Earlier/later CRS; pair trains status/issues | **Prefer:** filter held `/network` client-side. Journey planner path still uses `POST /pair` | Same as network hold |

### 2.6 Field checklist (condensed)

| UI | Stations | Journeys / services | Live times | Topology / strip | Other |
|----|----------|---------------------|------------|------------------|-------|
| Home list | Contextual CRS | — | Board dep/status/plat | — | Commute/fav prefs |
| Home at-station | Origin | Fav-bound options | Board→dest | — | Platform watch |
| Home on-train | Calling CRS names | Pinned serviceGuid | Forecast/actuals | Progress spine | GPS mismatch |
| Nearby / Search / Settings | Catalogue | — | — | — | GPS / prefs |
| Station detail | One Station | Board rows | Live board | — | Stale >90 s |
| Journey options/detail | O/D names | Pair→services | Dep/arr/plat | Calling points | Fav/pin/history |
| Network explore | Layout CRS | All day trains | Live place | Corridors/lines | Heat/markers |
| Route strip | Window ±5 + branches | Trains on spine | Place on strip + LED `/board` | Diagram + journey merge | Service detail if train |
| Pair explore | Two CRS | Pair trains | Status from network | — | Client-side filter |

## 3 — Volumes and latency

| Resource | Volume class | Latency notes |
|----------|--------------|---------------|
| Full `/network` | **Large** — all LM trains for the day with full stop lists | First paint / generation change only; gzip strongly recommended |
| Delta `/network` | **Small–medium** — changed guids + `removed` | Target poll cadence ~15 s; cheap if revision unchanged / empty delta |
| `/network-map` | **Medium** — stations + corridors + lines for load day | One-shot per session; not Kafka-hot |
| `/board` | **Small** — one CRS (optional `toCrs`) | Foreground interactive; parallelise Home multi-CRS carefully |
| `/pair` | **Small** — matching guids for two CRS | Then N+1: journey options enrich up to ~40 `/service` before truncating to ~10 |
| `/service` | **Small** — one guid stops + updates | Frequent on on-train / detail / train-track |
| `/load` | Tiny progress JSON | Blocking gate before other asks |

**Optimisations already in play:** network cursor merge; hold diagram; FE ±2 h schedule window filter for list visibility; gzip on large bodies; explore pair derived from held network (avoids `/pair` + enrich on that panel).

**Optimisations to prefer:** never re-fetch full `/network` when `generation` still matches; cap parallel `/service` enrichments (already ~40); prefer `/board?toCrs=` for walk-up over full pair enrich when only next-few rows are needed; background board refresh capped (≤5 CRS, skip battery saver).

## 4 — Fallbacks

| Condition | Behaviour |
|-----------|-----------|
| Timetable not ready / `503` load reasons | Load gate: poll `/load`; do not hammer board/network/service |
| Kafka overlay down | Serve **booked-only** times/status; UI must tolerate missing forecast/platform |
| Empty Journeys through S (strip) | Fall back to KDD-001 `corridorThroughStation` so the strip is never empty |
| Network poll / comms loss | Keep last good in-memory merge; show stale chrome |
| Station names / latlng missing from API | Android: Room bundled catalogue; FE: CRS + schematic/server names |
| Board age >90 s or `fromCache` | Show stale affordance; allow pull-to-refresh (`forceRefresh`) |
| Background / Doze | WorkManager boards on interval; skip when battery saver if configured |
| Post-MCA reload | Overlay cleared; short stale window until Kafka catches live end — treat as new `generation` |

## 5 — Caching and TTL (normative for local-timetable)

Three tiers: **device hold** (Room / memory / DataStore), **client refresh** (when to re-ask), **HTTP Cache-Control** (when CloudFront or similar fronts the API — **not emitted by Node today**; values below are the target contract).

| Resource | Device / process hold | Suggested client refresh | Suggested HTTP Cache-Control |
|----------|----------------------|--------------------------|------------------------------|
| `/network-map` | Hold until process death or `loadDay` / generation change | Once per session (or on day/generation change) | `public, max-age=3600` |
| `/network` full | In-memory merge base | First paint / generation mismatch | `private, max-age=0` (prefer delta after) |
| `/network` delta | Merge on `revision` | ~**15 s** (explore / FE default) | `private, max-age=5–15, stale-while-revalidate=30` |
| `/board` | Optional Room/memory keyed by CRS (+ `toCrs`) | Foreground pull / PTR; UI stale >**90 s**; bg ≤**15 min** | `public, max-age=30, stale-while-revalidate=60` |
| `/pair` | Short memory keyed by CRS pair | On navigate / explicit refresh | `public, max-age=60–300` |
| `/service` | Per-guid memory | Journey detail / on-train **45–60 s**; train-track strip **~15 s** | `public, max-age=15, stale-while-revalidate=30` |
| Station catalogue | Bundled Room (Android) | App update / asset bump | N/A (no `/stations` yet) |
| Prefs / pins / logs | DataStore / Room | Local only | — |

**Rules:**

1. **`forceRefresh`** must bypass device hold and revalidate with the origin (implement in repositories that currently ignore the flag).
2. When the server adds **`ETag`**, clients should send `If-None-Match` and accept `304`.
3. Do **not** CDN-cache authenticated live payloads without a deliberate cache-key design (auth headers out of key, or `private`).
4. Keep **gzip** / transparent decompression; clients must not break content-encoding negotiation.
5. Align board CDN TTL with UI stale (~30 s fresh, SWR ~60 s) so thundering herds on commute peaks are absorbed.

National `/v1/*` TTLs in `server/PLAN.md` §7.2 are compatible in spirit (boards 30 s, live service 15 s, stations 24 h) but are **not** this app’s live contract until that API exists.

## 6 — Gaps

| Gap | Impact |
|-----|--------|
| No `Cache-Control` / `ETag` on Node responses | Every client poll hits origin; CDN API caching currently disabled in AWS plan |
| Android `forceRefresh` / `fromCache` largely unused | Always network; stale UI relies on `fetchedAt` age only |
| Dual pair paths | Explore filters held `/network`; journey planner uses `/pair` + `/service` enrich |
| No stations HTTP API | Android bundles catalogue; FE limited to schematic CRS/names |
| No push / WebSocket | Poll intervals bound freshness and radio cost |
| LM-only TOC scope | Non-LM Stations/services absent from boards/network |
| Incidents / HSP / RTJP / join-split | Accepted product outs; not in responses |
| OpenAPI / public typed contract | Practical schema is FE `types.ts` + Android DTOs |

## 7 — Related implementation notes

- Android surface checklist: [docs/impl/local-timetable-android.md](../impl/local-timetable-android.md) (this KDD is design-of-record for data/cache).
- Kafka overlay behaviour: `apps/local-timetable/docs/kafka-updates.md`.
- Planned national cache tiers: `server/PLAN.md` §7 (future).
