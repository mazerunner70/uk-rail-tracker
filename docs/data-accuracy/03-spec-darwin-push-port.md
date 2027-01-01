# 03 — Specification: Darwin Push Port (Issue 27 / Schema v19)

**Sources:**
- [`P75301004 Push Port Data Interface Specification Issue 27.pdf`](../../apps/local-timetable/docs/darwin-push-port/P75301004%20Push%20Port%20Data%20Interface%20Specification%20Issue%2027.pdf) (§3.3 message semantics)
- [`RSPS5053 P-01-01 Darwin PubSub via RDM.pdf`](../../apps/local-timetable/docs/darwin-push-port/RSPS5053%20P-01-01%20Darwin%20PubSub%20via%20RDM.pdf) (Kafka transport)
- XSD ground truth in [`apps/local-timetable/docs/darwin-push-port/`](../../apps/local-timetable/docs/darwin-push-port/) (`rttiPPTSchema_v19.xsd`, `rttiPPTForecasts_v4.xsd`, `rttiPPTSchedules_v5.xsd`, `rttiPPTSchedules_v2.xsd`, `rttiPPTFormations_v1–v3.xsd`, `rttiPPTStationMessages_v2.xsd` + `v1`, `rttiPPTStationInformation_v1.xsd`, `rttiPPTTrainOrder_v1.xsd`, `rttiPPTTrainAlerts_v1.xsd`, `rttiPPTTDData_v1.xsd`, `rttiPPTAlarms_v1.xsd`, `rttiPPTStatus_v1.xsd`, `rttiPPTCommonTypes_v1–v5.xsd`).

**Disposition values:** `apply` (mutates `Store`), `ignore` (no schedule mutation; Kafka offset advances), `refuse` (transaction aborted; offset does not advance).

---

## 1. Envelope & transport (RDM Kafka JSON)

| Layer | Field | Type | Required | Current | Target | Notes |
|-------|-------|------|----------|---------|--------|-------|
| Kafka wrapper | `bytes` | UTF-8 JSON string | Optional | `yes` | `apply` | Unwrapped by `decodePushPort()` |
| `Pport` | `@ts` | `RTTIDateTimeType` (ISO) | Yes | `no` | `apply` | Record `message_ts` on audit |
| `Pport` | `@version` | string (e.g. `19.0`) | Yes | `no` | `ignore` | Log unexpected major version |
| `Pport` choice | `uR` | `DataResponse` + attrs | — | `yes` | `apply` | Live Update Response (empty `uR` = heartbeat → `ignore`, advance offset) |
| `Pport` choice | `sR` | `DataResponse` | — | `yes` | `apply` | Snapshot Response (same child semantics as `uR`) |
| `uR` attrs | `@updateOrigin` | string | Opt | `no` | `ignore` | e.g. `CIS`, `Darwin` |
| `uR` attrs | `@requestSource` | `SourceTypeInst` | Opt | `no` | `ignore` | Source instance |
| `uR` attrs | `@requestID` | `DCISRequestID` (`[-_A-Za-z0-9]{1,16}`) | Opt | `no` | `ignore` | Dedup/correlation |

### Non-`DataResponse` control elements under `Pport`

| Element | Attributes / Type | Target disposition |
|---------|-------------------|--------------------|
| `QueryTimetable` | empty | `ignore` (offset advances) |
| `TimeTableId` | text `TimetableIDType`, `@ttfile`, `@ttreffile` | `ignore` (optionally log timetable ID drift) |
| `GetSnapshotReq` | `@viaftp` (bool, default `false`) | `ignore` |
| `GetFullSnapshotReq` | `@viaftp` (bool, default `false`) | `ignore` |
| `SnapshotId` | `SnapshotIDType` (maxLen 40) | `ignore` |
| `StartUpdateReq` | empty | `ignore` |
| `StopUpdateReq` | empty | `ignore` |
| `FailureResp` | `StatusType` (`@code`), `@requestSource`, `@requestID` | `ignore` (log alert) |

---

## 2. `DataResponse` closed alphabet (`rttiPPTSchema_v19.xsd`)

All 13 child elements (each `0..unbounded`; single object or array in JSON):

| # | Element | Schema type | Current server | Target disposition |
|---|---------|-------------|----------------|--------------------|
| 1 | `schedule` | `sch5:Schedule` | Partial (`can` only) | `apply` (full schedule upsert, part-cancel, diversion, VSTP, deletion) |
| 2 | `deactivated` | `sch2:DeactivatedSchedule` | `apply` | `apply` (record per `run_date`; stop expecting further updates for `rid`) |
| 3 | `association` | `sch2:Association` | Ignored | `apply` (`JJ`/`VV` links; `ignore` `NP`/`LK` for passenger boards) |
| 4 | `scheduleFormations` | `fm2:ScheduleFormations` | Ignored | `ignore` (v1) → optional Phase E enrichment |
| 5 | `TS` | `for:TS` | Partial | `apply` (all forecast, actual, `atRemoved`, `delayed`, `etUnknown`, platform, length, `LateReason`, `pass`) |
| 6 | `serviceLoading` | `fm3:LoadingData` | Ignored | `ignore` (v1; replaces deprecated `avgLoading`) |
| 7 | `formationLoading` | `fm:Loading` | Ignored | `ignore` (v1) |
| 8 | `OW` | `sm2:StationMessage` | Ignored | `ignore` (v1; feed into DisruptionRepository later) |
| 9 | `stationInformation` | `si:StationInformation` | Ignored | `ignore` (v1; lift status) |
| 10 | `trainAlert` | `ta:TrainAlert` | Ignored | `ignore` (v1) |
| 11 | `trainOrder` | `tor:TrainOrder` | Ignored | `ignore` (v1) |
| 12 | `trackingID` | `td:TrackingID` | Ignored | `ignore` (v1; TD berth headcode correction) |
| 13 | `alarm` | `alm:RTTIAlarm` | Ignored | `ignore` (log operational alarm in audit/metrics) |
| * | *(any other)* | — | Ignored | `ignore` + log unknown child warning (never write schedule fields) |

---

## 3. Common scalar types (`rttiPPTCommonTypes_v1–v5.xsd`)

| Type | Constraint / Pattern | Notes |
|------|----------------------|-------|
| `RIDType` | string, maxLen 16 | Primary Darwin running ID (`YYYYMMDD` + 7–8 digits) |
| `UIDType` | string (6 chars) | Matches CIF `train_uid` |
| `TrainIdType` | `[0-9][A-Z][0-9][0-9]` | Operational headcode (e.g. `1H23`) |
| `RSIDType` | string, maxLen 8 | Retail Service ID |
| `TiplocType` | string, maxLen 7 | TIPLOC code |
| `PlatformType` | string, maxLen 3 | Platform label (e.g. `1`, `12A`) |
| `ActivityType` | `([A-Z0-9\- ][A-Z0-9\- ]){1,6}`, maxLen 12 | Up to 6×2-char CIF activity codes |
| `CIFTrainStatusType` | `[BFPST12345]` | Same as CIF `BS` col 30 |
| `CIFTrainCategoryType` | string, maxLen 2 | Same as CIF `BS` cols 31–32 |
| `RTTITimeType` | `([0-1][0-9]|2[0-3]):[0-5][0-9]` | Public `HH:MM` |
| `WTimeType` | `([0-1][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9])?` | Working `HH:MM[:SS]` |
| `FormationIDType` | string, maxLen 20 | Links `schedule` ↔ `scheduleFormations` |
| `CoachNumberType` | string, maxLen 2 | Coach label |
| `ToiletStatus` | enum: `Unknown`, `InService`, `NotInService` | Coach toilet availability |
| `LoadingCategory` | string, maxLen 4 | Service loading band |
| `UncertaintyStatus` | enum: `Delay`, `Cancellation`, `Other` | Reason for forecast uncertainty |

---

## 4. Detailed message schemas

### 4.1 `TS` — Train Status (`rttiPPTForecasts_v4.xsd`)

**Root `TS` attributes/elements:**

| Field | Type | Required | Current | Target | Test assertion |
|-------|------|----------|---------|--------|----------------|
| `@rid` | `RIDType` | Yes | `yes` | `apply` | Bind key #1; upsert `service_aliases` |
| `@uid` | `UIDType` | Yes | `yes` | `apply` | Bind key #2 with `@ssd` |
| `@ssd` | `RTTIDateType` | Yes | `yes` | `apply` | Run date (`YYYY-MM-DD` → `YYMMDD`) |
| `@isReverseFormation` | bool | Opt | `no` | `ignore` | Future formation UI |
| `LateReason` | `DisruptionReasonType` | 0..1 | Tag only | `apply` | Store `late_reason_code` per run date |
| `Location` | `TSLocation` | 0..∞ | Partial | `apply` | Match `(service_guid, tiploc, wta/wtd/wtp/pta/ptd)`! |

**`TSLocation` attributes/elements:**

| Field | Type | Card | Current | Target | Test assertion |
|-------|------|------|---------|--------|----------------|
| `@tpl` | `TiplocType` | Req | `yes` | `apply` | Location key (paired with scheduled time to avoid double-call collision) |
| `arr` | `TSTimeData` | 0..1 | Partial | `apply` | Arrival movement/forecast |
| `dep` | `TSTimeData` | 0..1 | Partial | `apply` | Departure movement/forecast |
| `pass` | `TSTimeData` | 0..1 | Tag only | `apply` | Pass-through movement (updates train position!) |
| `plat` | `PlatformData` | 0..1 | Partial | `apply` | Platform text (`""` / `#text`) + flags |
| `suppr` | bool | 0..1 | Merged | `apply` | Separate from `platsup` (location suppressed) |
| `length` | `TrainLengthType` | 0..1 | `yes` | `apply` | Coach count (> 0) |
| `detachFront` | bool | 0..1 | `no` | `apply` | Store for forensics (`07`) / future UI (wire change only if already in KDD-008) |
| `LateReason` | `DisruptionReasonType` | 0..1 | `no` | `apply` | Location-level late reason |
| `uncertainty` | `UncertaintyStatus` (`Delay`, `Cancellation`, `Other`) | 0..1 | `no` | `apply` | Store for forensics (`07`) / future UI; no new `/board` wire change in v1 |
| `reason` | `DisruptionReasonType` | 0..1 | `no` | `ignore` | — |
| `affectedBy` | string | 0..1 | `no` | `ignore` | — |

**`TSTimeData` attributes (on `arr`, `dep`, `pass`):**

| Attribute | Type | Current | Target | Rule / Test assertion |
|-----------|------|---------|--------|------------------------|
| `@at` | `RTTITimeType` | `yes` | `apply` | Actual time (wins over `et`); sets `is_actual = 1` |
| `@et` | `RTTITimeType` | `yes` | `apply` | Public estimated time (used when `@at` absent) |
| `@wet` | `RTTITimeType` | **BUG: leaks** | `apply` (separate col) | Working estimate — **never** display on passenger `/board` or `/service` in v1 (forensics/operational views only) |
| `@atRemoved` | bool | Tag only | `apply` | **Clears** previously stored actual time! |
| `@atClass` | string | `no` | `ignore` | e.g. `Automatic`, `Manual` |
| `@etmin` | `RTTITimeType` | `no` | `apply` | Store for forensics (`07`) / future UI; no new `/board` wire change in v1 |
| `@etUnknown` | bool | Tag only | `apply` | Clear specific time; display `"Delayed"` |
| `@delayed` | bool | Tag only | `apply` | Mark call delayed (even if `et` matches `pt`) |
| `@src` | string | `no` | `ignore` | Source (`TD`, `Darwin`, `CIS`, `TRUST`) |
| `@srcInst` | `SourceTypeInst` | `no` | `ignore` | Source instance |

**`PlatformData` attributes (on `plat`):**

| Attribute | Type | Current | Target | Rule / Test assertion |
|-----------|------|---------|--------|------------------------|
| `#text` / `""` | `PlatformType` | `yes` | `apply` | Platform string |
| `@platsup` | bool | `yes` | `apply` | Platform suppressed globally (stored separately from `cisPlatsup`) |
| `@cisPlatsup` | bool | Merged | `apply` | CIS-suppressed (stored separately; passenger display ORs `platsup \|\| cisPlatsup`) |
| `@platsrc` | string | `no` | `ignore` | `P` / `A` / `M` |
| `@conf` | bool | `no` | `apply` | Store for forensics (`07`) / future UI; no new `/board` wire change in v1 |

### 4.2 `schedule` (`rttiPPTSchedules_v5.xsd`)

**Root `Schedule` attributes/elements:**

| Field | Type | Req | Current | Target | Test assertion |
|-------|------|-----|---------|--------|----------------|
| `@rid` | `RIDType` | Yes | `yes` | `apply` | Upsert `service_aliases` |
| `@uid` | `UIDType` | Yes | `yes` | `apply` | Plan correlation key |
| `@trainId` | `TrainIdType` | Yes | `no` | `apply` | Headcode (`1H23`) |
| `@rsid` | `RSIDType` | Opt | `no` | `apply` | Retail Service ID |
| `@ssd` | `RTTIDateType` | Yes | `yes` | `apply` | Run date (`YYMMDD`) |
| `@toc` | `TOCType` | Yes | `no` | `apply` | Operator filter (e.g. `LM`) |
| `@status` | `CIFTrainStatusType` | Opt | `no` | `apply` | Train status |
| `@trainCat` | `CIFTrainCategoryType` | Opt | `no` | `apply` | Train category |
| `@isPassengerSvc` | bool | Opt | `no` | `apply` | Hide if `false` |
| `@isActive` | bool | Opt | `no` | `apply` | Service activation flag |
| `@deleted` | bool | Opt | `no` | `apply` | Mark deleted for this `run_date` |
| `@isCharter` | bool | Opt | `no` | `ignore` | — |
| `cancelReason` | `DisruptionReasonType` | 0..1 | `no` | `apply` | Store per run date |
| `divertedVia` | `TiplocType` | 0..1 | `no` | `apply` | Store diversion TIPLOC |
| `diversionReason` | `DisruptionReasonType` | 0..1 | `no` | `apply` | Store diversion reason |
| `OR` / `OPOR` / `IP` / `OPIP` / `PP` / `DT` / `OPDT` | Location choice | 1..∞ | **Ignored** | `apply` | Store Darwin run-date calling pattern override (supports part-cancellations, re-times, VSTP) |

**Shared location attribute groups on `schedule` stops (`SchedLocAttributes`, `CallPtAttributes`, `CircularTimes`):**
- `@tpl` (req), `@act` (opt, default `"  "`), `@planAct` (opt), `@can` (opt, default `false` — **part-cancellation!**), `@fid` (opt), `@affectedByDiversion` (opt, default `false`).
- `@pta`, `@ptd` (`RTTITimeType`), `@wta`, `@wtd`, `@wtp` (`WTimeType`), `@avgLoading` (deprecated → use `serviceLoading`).
- Elements: `cancelReason` (`0..1`).
- Stop-specific: `OR`/`IP` have `@fd` (false destination TIPLOC); `IP`/`OPIP`/`PP`/`DT`/`OPDT` have `@rdelay` (routing delay).

### 4.3 `deactivated` (`rttiPPTSchedules_v2.xsd`)

| Attribute | Type | Req | Current | Target | Test assertion |
|-----------|------|-----|---------|--------|----------------|
| `@rid` | `RIDType` | Yes | `yes` | `apply` | Record `deactivated` for `update_run_date` in `applied_updates` / live state; never mutate `journeys.status` across shared run dates |

### 4.4 `association` (`rttiPPTSchedules_v2.xsd`)

| Field | Type | Req | Target | Notes |
|-------|------|-----|--------|-------|
| `main/@rid` | `RIDType` | Yes | `apply` | Base train `rid` |
| `assoc/@rid` | `RIDType` | Yes | `apply` | Joining/dividing train `rid` |
| `@tiploc` | `TiplocType` | Yes | `apply` | Association TIPLOC |
| `@category` | enum `JJ`, `VV`, `LK`, `NP` | Yes | `apply` (`JJ`/`VV`), `ignore` (`LK`/`NP`) | Matches CIF `AA` |
| `@isCancelled` | bool | Opt | `apply` | Cancelled association |
| `@isDeleted` | bool | Opt | `apply` | Deleted association |

### 4.5 Secondary `DataResponse` types (target disposition: `ignore` in v1)

| Element | Key attributes / elements from XSD | Future use |
|---------|-----------------------------------|------------|
| `scheduleFormations` (`fm2`) | `@rid`, `formation` (`@fid`, `@src`, `@srcInst`, `coaches/coach` with `@coachNumber`, `@coachClass`, `toilet` enum) | Coach layout UI |
| `serviceLoading` (`fm3`) | `@rid`, `@tpl`, `loadingCategory`, `loadingPercentage` (`Typical`/`Expected`) | Crowding indicator |
| `formationLoading` (`fm1`) | `@fid`, `@rid`, `@tpl`, `loading` (`@coachNumber`, `@src`, `@srcInst`) | Per-coach crowding |
| `OW` (`sm2`) | `@id`, `@cat` (`Train`/`Station`/`Connections`/`System`/`Misc`/`PriorTrains`/`PriorOther`), `@subcat` (`Lifts`/`NotSpecified`), `@sev` (`0`–`3`), `@suppress`, `Station`, `Msg` | Disruption messages |
| `stationInformation` (`si`) | `Station`, `LiftInformation/LiftStatus` (`liftID`, `status`: `Normal`/`OutOfService`, `description`) | Accessibility alerts |
| `trainAlert` (`ta`) | `AlertID`, `AlertServices/AlertService` (`@RID`, `@UID`, `@SSD`, `Location`), `SendAlertBySMS`/`Email`/`Twitter`, `Source`, `AlertText`, `Audience` (`Customer`/`Staff`/`Operations`), `AlertType` (`Normal`/`Forced`), `CopiedFromAlertID`, `CopiedFromSource` | Push alerts |
| `trainOrder` (`tor`) | `@tiploc`, `@crs`, `@platform`, `set` (`first`, `second`, `third` with `rid`, `trainID`) or `clear` | Platform order |
| `trackingID` (`td`) | `berth` (`@area`), `incorrectTrainID`, `correctTrainID` | TD berth correlation |
| `alarm` (`alm`) | `set` (`@id`, `tdAreaFail` / `tdFeedFail` / `tyrellFeedFail`) or `clear` (`@id`) | Health monitoring |
