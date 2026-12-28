---
id: KDD-010
title: Commute context-ranking rules engine, learned walking leeway, and local train affinity
type: Architecture & domain specification
status: proposed
date: 2026-12-26
app: local-timetable
related:
  - docs/kdd/002-terminology-map.md
  - docs/kdd/004-client-backend-data-needs.md
  - docs/kdd/008-board-contract.md
source_of_truth:
  - apps/local-timetable/android/domain/
  - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/home/
  - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/
---

# KDD-010 — Commute context-ranking rules engine, learned walking leeway, and local train affinity

Specification for Release 0.6 (**My commute**, Confluence: [Release 0.6 — My commute](https://mazer92.atlassian.net/wiki/spaces/URT/pages/9732097)): how `apps/local-timetable/android` selects, orders, and annotates commute cards and train rows on `Home` (`Idle` and `AtStation`) using purely on-device signals and the existing `GET /board` service-day contract ([KDD-008](008-board-contract.md), C1).

## Glossary

| Term | Meaning |
|------|---------|
| **`CommuteRuleConfig`** | Serializable configuration object holding all thresholds, radii, buffers, and rule weights; no magic numbers live in ViewModels or UI composables |
| **`RuleTrace`** | Diagnostic pair `(ruleId, reasonLabel)` attached to every ranked card and annotated row explaining which rule selected or badged it |
| **Today override** | Service-day-scoped override made on `Home` (destination swap, `"ALL"` unfiltered departures, or temporary Card #1 pin) that expires automatically at the `04:00` London service-day cutover |
| **`v_personal`** | Locally learned foreground walking speed (`m/s`) stored in DataStore via exponential moving average, defaulting to `1.20 m/s` |
| **`leewayMinutes`** | `minutesUntilExpectedDeparture - neededWalkAndPlatformMinutes`; drives catchability hints without ever hiding undeparted trains (when `distance <= 100 m`, switches to a simple countdown such as `in 4m`) |
| **`platformBufferMinutes`** | Extra time after reaching the station (buying a ticket, reaching the platform); defaults to **`5` min** and is stored/learned locally across the first few journeys |
| **`★ Usual`** | Habitual service badge derived from local-only Room `travelled_trains` weekday/time history |
| **Overtaken preferred train** | A `★ Usual` service that is delayed (or cancelled) such that another catchable service on the same card has an earlier expected departure |
| **Fan-out budget** | Hard concurrency cap on `GET /board`: at most **3 cards × 4 displayed rows** on `Home`, and at most **4 destinations × 3 rows** in `AtStation` walk-up (`SCRUM-40`) |

## Context & Architectural Mandate

1. **North Star:** Every time `Home` opens, it must answer *"How do I get to my destination as soon as possible right now?"* using every signal the phone already knows locally (GPS distance, learned walking speed, day of week and London clock, Morning/Evening Home–Work profiles, optional target departure times, local travelled-train history, and explicit pin order), while allowing frictionless same-day overrides on disrupted travel days.
2. **Rules will shift frequently:** Ranking heuristics will be tuned often from real-world commute use and are expected to evolve toward an externalized/serialized rules engine (JSON/DSL). Therefore, **ranking MUST be implemented in pure JVM `:domain` as an ordered, data-driven rule pipeline parameterized by `CommuteRuleConfig`**, never as ad-hoc `if/else` branches inside Android `ViewModel`s or Compose screens.
3. **Zero `/board` wire changes:** Service-day `GET /board` ([KDD-008](008-board-contract.md), C1) already accepts `crs`, `toCrs`, `mode=departures`, `after=HHMM`, `before=HHMM`, and `limit`. All 2,612 GB CRS codes are valid known stations (`station-geo.json`), returning an empty `200` when outside West Midlands Trains coverage (only `crs == toCrs` or unknown codes return `400`).
4. **Privacy (`D7`):** GPS fixes, `v_personal`, `TodayOverride`, and `travelled_trains` remain strictly on-device.

---

## Decision

### 1. Declarative rule-pipeline architecture (`:domain`)

`ContextRankingEngine` lives in `apps/local-timetable/android/domain/` (zero Android framework imports) and evaluates an ordered list of `CommuteRankingRule` stages against an immutable `CommuteContextSnapshot` + `CommuteRuleConfig`:

```plaintext
CommuteContextSnapshot + CommuteRuleConfig.DEFAULT_V0_6
   ├── Stage 1: TodayOverrideRule        (ruleId: "today_override")
   ├── Stage 2: GpsWalkUpAndProximityRule(ruleId: "gps_pinned_2km" | "gps_unpinned_500m")
   ├── Stage 3: ActiveTimeProfileRule    (ruleId: "active_window")
   └── Stage 4: OrderedPinsFallbackRule  (ruleId: "pin_order" | "cold_start_empty")
          │
          ▼
   Up to 3 RankedCommuteCardSpec(originCrs, destinationCrs?, queryAfterHhmm, trace)
          │
          ▼  (after GET /board responses arrive)
   RowAnnotator(CommuteRuleConfig, distanceMetres?, vPersonalMps, travelledHistory)
          ├── Leeway hint per row (never hides undeparted trains)
          ├── ★ Usual badge & 4-row window inclusion (strict chronological display order)
          └── Overtaken preferred-train warning ("Delayed past HH:MM" / "Leaves sooner")
```

Default `CommuteRuleConfig.DEFAULT_V0_6` constants:

| Parameter | v0.6 Default | Purpose |
|-----------|--------------|---------|
| `maxHomeCards` / `homeDisplayRows` | `3` / `4` | Home card & visible row cap (`SCRUM-40` bound) |
| `boardFetchLimitWithHistory` | `8` | Rows fetched per Home card when habitual history exists so the 4-row slice can include `★ Usual` |
| `maxWalkUpDestinations` / `walkUpRows` | `4` / `3` | `AtStation` walk-up `/board?crs=&toCrs=&limit=3` bound |
| `pinnedProximityRadiusMetres` | `2_000` | Radius within which pinned/profile stations sort by GPS distance |
| `unpinnedWalkUpRadiusMetres` | `500` | Max radius for an unpinned station with non-empty trains to float to Card #1 |
| `targetPreviewLeadMinutes` | `15` | Remote preview offset (`after = max(now, target - 15m)`) |
| `defaultWalkSpeedMps` / `[min, max]` | `1.20` / `[0.80, 2.00]` | Personal walking speed baseline and clamp bounds (shows `(est.)` until `>= 3` samples) |
| `walkEmaAlpha` | `0.15` | Foreground walking speed EMA smoothing factor |
| `walkDetourFactor` / `platformBufferMinutes` | `1.25` / `5` | Straight-line-to-street multiplier and default station/ticket/platform buffer (learned locally over first few journeys) |
| `atStationCountdownRadiusMetres` | `100` | Radius within which leeway switches to a simple departure countdown (e.g. `in 4m`) |
| `usualSlotToleranceMinutes` | `15` | `±15m` scheduled departure matching band for habitual trains |
| `usualSameWeekdayMinHits` / `usualAllWeekdayMinHits` | `2` / `3` | Ride count within `60` days to qualify for `★ Usual` (retention `90` days) |

---

### 2. Card selection & station promotion rules

1. **Today override (`TodayOverrideStore`):**
   - Keyed by `serviceDate` (`YYMMDD` from `LondonServiceDayClock`, `04:00` → `04:00` London cutover). **"Today" has this same `04:00`–`04:00` meaning everywhere in the app** (both `Idle` Home cards and `AtStationHome` walk-up). If `stored.serviceDate != currentServiceDate`, the store treats overrides as absent and clears stale keys.
   - Capabilities:
     - `promotedTopCard: CardKey(originCrs, destinationCrs?)?` — floats a temporary station or A→B pair to Card #1 for today.
     - `destinationOverridesByOrigin: Map<String, DestinationOverride>` — overrides the inferred destination pill on any card for today (`SpecificCrs(crs)` or `AllDepartures`, which omits `toCrs`).
     - Explicit `Reset today` clears the store immediately.
2. **GPS proximity & unpinned walk-up promotion:**
   - **Pinned stations win within `2,000 m`:** Any station referenced by Home/Work presets, active `CommuteWindow`s, ordered OD origins, or ordered Favourite Stations within `2,000 m` is ranked by ascending straight-line distance.
   - **Unpinned nearby station (`<= 500 m` only, must have trains):** An unpinned catalogue station floats to Card #1 **only** when distance `<= 500 m` **and** it returns `trains.isNotEmpty()` from `GET /board`. If an active destination `D` (`D != U`) is inferred from time-of-day profile, prefer `GET /board?crs=U&toCrs=D`; if that returns `0` trains, fall back to `GET /board?crs=U` (all departures); if still `0` trains (e.g. non-LM station), do **not** float `U` onto Home.
   - **GPS disabled / unavailable:** Set `showEnableGpsCta = true` and fall through directly to active time-of-day profile + pin order.
3. **Time-of-day profile & destination inference:**
   - Active `CommuteWindow`s at `LondonServiceDayClock.now()` supply `(originCrs, destinationCrs?, targetDepartureMinutes?)`.
   - With the 2-tap **Home & Work** preset:
     - When near `Home` (or during Morning window when GPS is off/far), default destination is `Work`.
     - When near `Work` (or during Evening window when GPS is off/far), default destination is `Home`.
   - Guard against `crs == toCrs` (`400` in [KDD-008](008-board-contract.md)): if `originCrs == destinationCrs`, omit `toCrs`.
4. **Ordered pins fallback & cold start:**
   - Remaining slots up to `3` cards are filled from permanent ordered OD pairs (`FavouriteJourneysStore`) then ordered favourite stations (`FavouritesStore.orderedFavouritesFlow`), deduplicated by `(originCrs, destinationCrs?)`.
   - When `0` cards exist, Home renders the cold-start setup card (`Set Home & Work` + `Nearby stations`, plus `Enable GPS` if disabled).

---

### 3. `GET /board?after=HHMM` time-window rule

For each selected card:
- Let `nowKey` be the current London service-day key (`0..1439` from `04:00` cutover) and `targetKey` be the card's optional `targetDepartureMinutes` in service-day key space.
- **Remote preview mode:** When `(distanceMetres == null || distanceMetres > 500)` **and** `targetKey != null` **and** `nowKey < targetKey` **and** the user has not toggled the card's `Now` chip:
  - Query `after = toHhmm(max(nowKey, targetKey - 15))`, and display a compact `Aim HH:MM · [Now]` chip on the card.
- **Immediate mode:** When `distanceMetres <= 500`, or `nowKey >= targetKey`, or `targetKey == null`, or `Now` is toggled on:
  - Query `after = toHhmm(nowKey)`.

---

### 4. On-device learned walking speed & leeway hints

1. **Foreground walking-speed estimator (`WalkingSpeedTracker`):**
   - Observes consecutive foreground GPS fixes `(fixA, fixB)` **only while the app is open** and `CommuteSession` is not `OnTrain`.
   - A pair of fixes qualifies as a walking sample iff:
     - `dtSeconds` is in `5..60`;
     - both fixes report horizontal accuracy `<= 25 m`;
     - derived speed `v = distanceMetres(fixA, fixB) / dtSeconds` is in `[0.60, 2.20] m/s`.
   - Updates persisted `v_personal` in DataStore: `v_new = clamp(0.80, 2.00, (1 - 0.15) * v_old + 0.15 * v)`. Cold-start default before any qualifying sample is `1.20 m/s`. Track sample count and show a subtle `(est.)` leeway hint until at least **3** qualifying walking samples have been collected.
2. **Leeway calculation & non-hiding rule:**
   - **Never hide undeparted trains:** Every service returned in the card's `after` slice remains visible (passenger may be cycling, running, or taking a bus).
   - When `distanceMetres` to the card's origin is `<= 100 m` (already at the station): switch to a simple departure countdown (e.g. `in 4m`).
   - When `distanceMetres` is in `101..3_000 m`:
     - `walkMinutes = ceil((distanceMetres * 1.25) / v_personal / 60.0)`
     - `neededMinutes = walkMinutes + platformBufferMinutes` (defaults to **`5` min** for ticket purchase / concourse / platform; stored locally and refined across the first few journeys)
     - `leewayMinutes = minutesUntilExpectedDeparture - neededMinutes`
   - UI annotation per non-cancelled row:
     - `leewayMinutes >= 2`: **Comfortable** — highlight the **first** comfortable row as primary catchable candidate; show `+Nm leeway` (append `(est.)` while walking samples `< 3`).
     - `leewayMinutes in -2..1`: **Tight** — amber hint `Tight (${signed(leewayMinutes)}m)` (append `(est.)` while walking samples `< 3`).
     - `leewayMinutes < -2`: **Unlikely on foot** — muted hint `${leewayMinutes}m walk` (row stays visible and tappable).

---

### 5. Local `travelled_trains` affinity & overtaken preferred-train indicator

1. **Room schema & recording trigger:**
   - Table `travelled_trains`:
     - `id` (PK), `serviceDate` (`YYMMDD`), `originCrs`, `destinationCrs` (nullable `""` when station-only), `serviceKey` (`serviceGuid ?: trainUid`), `scheduledDepMinutes` (`0..1439`), `dayOfWeek` (`1..7`), `recordedAtEpochMs`.
     - Unique index on `(serviceDate, originCrs, destinationCrs, serviceKey)` so repeated taps on the same service in one service day record **at most 1 row**.
   - **Explicit-intent triggers only:** Selecting a service for `Platform watch`, tapping `Track train` / opening `Service detail`, or confirming `Boarding`. Expanding a row inline does **not** record a ride.
   - Rolling prune deletes rows older than `90` days (`recordedAtEpochMs < now - 90d`).
2. **Habitual (`★ Usual`) scoring & strict chronological slice:**
   - Query `travelled_trains` from the last `60` days for matching `(originCrs, destinationCrs)`.
   - A board row (`scheduledDepMinutes = T`) is marked `isPreferredUsual = true` (`★ Usual`) if entries with `abs(entry.scheduledDepMinutes - T) <= 15` have:
     - `>= 2` rows matching today's `DayOfWeek`, **or**
     - today is `MONDAY..FRIDAY` and `>= 3` rows fall on `MONDAY..FRIDAY`.
   - **4-row window selection:** Fetch `limit = 8` (when history exists for that card) and pick a contiguous 4-row slice in **strict scheduled-time chronological order** ([KDD-008](008-board-contract.md), D1) starting at the first upcoming row, shifted forward only if needed to keep an upcoming `★ Usual` train (within the next 6 rows) inside the 4 visible rows without ever dropping the first catchable train. Never reorder rows out of chronological order.
3. **Delayed-past-another-train ("Overtaken") indicator:**
   - Let `P` be a row on the card with `isPreferredUsual == true`.
   - Let `Q` be another **non-cancelled** row on the same card (same destination filter) that is still catchable (`leewayMinutes >= -2` when GPS distance `<= 3_000 m`, else `Q.expectedKey >= nowKey`).
   - `P` is **overtaken / beaten by `Q`** when:
     - `P` is cancelled, **or**
     - `P.delayAtCallMinutes > 0` **and** `Q.expectedKey < P.expectedKey` **and** (`Q.scheduledKey > P.scheduledKey` **[true overtake]** or `P.expectedKey - Q.expectedKey >= 2` **[earlier train still available before delayed usual]**).
   - When triggered, pick the earliest-departing qualifying `Q`:
     - Annotate `P` with amber warning: `★ Usual · Delayed past ${Q.expectedHhmm}` (or `★ Usual · Cancelled — ${Q.expectedHhmm} running`).
     - Annotate `Q` with cyan/amber cue: `Leaves sooner`.

---

### 6. Fan-out & caching bounds (`SCRUM-40` alignment)

- `HomeViewModel` issues at most **3 concurrent `GET /board` calls** (`limit = 4`, or `limit = 8` when local `travelled_trains` history exists for that `(origin, dest)` pair), painting immediately from `BoardCache` when warm and polling every **15 s** while `STARTED`.
- `AtStationHome` replaces `LoadFavouriteBoundDepartures`'s legacy `POST /pair` + up to 40× `GET /service` loop with at most **4 concurrent `GET /board?crs=origin&toCrs=dest&mode=departures&limit=3`** requests.
- `HomeRefreshWorker` (15-min periodic WorkManager job when enabled and battery saver is off) runs `ContextRankingEngine` with last-known preferences/location and pre-warms `BoardCache` for the top `<= 3` cards.
