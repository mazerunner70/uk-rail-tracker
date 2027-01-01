# 02 — Specification: CIF / MCA / CFA (RSPS5046 P-04-02)

**Source:** [`RSPS5046 P-04-02 Timetable Information Data Feed Interface Specification.pdf`](../../server/poc/timetable/RSPS5046%20P-04-02%20Timetable%20Information%20Data%20Feed%20Interface%20Specification.pdf) (*03-Jun-2025*), [`apps/local-timetable/scripts/analyse-mca-fields.py`](../../apps/local-timetable/scripts/analyse-mca-fields.py), [`apps/local-timetable/docs/mca-RJTTF012-field-analysis.md`](../../apps/local-timetable/docs/mca-RJTTF012-field-analysis.md).  
**Record width:** Fixed **80 bytes** ASCII per line (1-based inclusive columns `start–end`).  
**Disposition values:** `apply` (mutates `Store`), `ignore` (no schedule mutation; cursor advances), `refuse` (entire store unchanged; sequence/cursor does not advance).

---

## 1. Feed bundle & companion files (RSPS5046 §5.2, §7.2)

Full refresh zip: `RJTTFnnn.ZIP`. Daily update zip: `RJTTCnnn.ZIP`. Sequence `nnn` runs `001`–`999` and rolls to `001` (§4.2).

| Extension | File role | Full vs Delta | Current use | Target disposition |
|-----------|-----------|---------------|-------------|--------------------|
| `.DAT` | Manifest listing every file in the zip | Per zip | Not validated | `apply` (validate completeness; `refuse` zip if any listed file missing) |
| `.MCA` | Full Basic Timetable Detail (CIF) | Full (`F`) | Parsed via `mcaStream.ts` | `apply` (replace plan layer only; preserve active `rid`/live state) |
| `.CFA` | Daily incremental CIF updates | Delta (`U`) | **Not implemented** | `apply` (`N`/`R`/`D` transactions when `last_file_ref` chains cleanly; `refuse` on sequence gap) |
| `.MSN` | Master Station Names (CRS, interchange, names) | Always full | Not loaded (`stations.xml` used) | `apply` (primary source for TIPLOC↔CRS & station names; `stations.xml` is fallback for missing TIPLOCs; `TI`/`TA`/`TD` updates `tiploc_map` incrementally) |
| `.FLF` | Fixed Links (walk/bus/metro between stations) | Always full | Ignored | `ignore` (v1 direct services; retain for multi-leg connections) |
| `.ALF` | Additional Fixed Links | Always full | Ignored | `ignore` (same as `.FLF`) |
| `.TSI` | TOC-specific interchange times | Always full | Ignored | `ignore` (same as `.FLF`) |
| `.ZTR` | Bus/ferry quasi-CIF ("Z-trains") | Refresh only | Ignored | `ignore` (excluded from rail boards) |
| `.REJ` | Schedules rejected by DTD pre-validation | Diagnostic | Ignored | `ignore` (log count in daily audit) |
| `.SET` | CIF set details (effectively static) | Static | Ignored | `ignore` |

**Empty DTD feed (§7.3.2):** If upstream fails by 16:00, DTD resends last good full files + empty change files (`HD` + `ZZ` only). That restores the last good day; it does **not** fill a missing sequence gap.

**File ordering invariant (§5.4.3):** `HD` → `TI`/`TA`/`TD` → `AA` → `(BS, BX, LO, (CR? LI)*, LT)*` → `ZZ`.  
**Empty CFA (§5.4.6):** `HD` immediately followed by `ZZ` (`apply` = cursor advances, plan unchanged).

---

## 2. Record-type closed alphabet

| Code | Name | Context | Current parser | Target disposition |
|------|------|---------|----------------|--------------------|
| `HD` | Header | Line 1 | `headerGate.ts` (`F` or `U`) | `apply` (validate `last_file_ref` & `update_indicator`; `refuse` on mismatch/gap) |
| `TI` | TIPLOC Insert | Reference | `mcaLoadSteps.ts` → `tipCrs` | `apply` (insert `tiploc_map` row) |
| `TA` | TIPLOC Amend | Reference (CFA) | `mcaLoadSteps.ts` → `tipCrs` | `apply` (update; handle rename via cols 73–79 `New TIPLOC`) |
| `TD` | TIPLOC Delete | Reference (CFA) | Ignored | `apply` (delete from `tiploc_map`) |
| `AA` | Association | Associations | **BUG: routed to `parseTiplocCrs`** | `apply` (store `JJ`/`VV` type `P`; `ignore` `NP`/`O` — never pass to `tipCrs`!) |
| `BS` | Basic Schedule | Schedule start | `cif.ts` (partial) | `apply` (start draft for `N`/`R`; delete by CIF identity for `D`) |
| `BX` | Basic Schedule Extra Details | Follows `BS` | `cif.ts` (`ATOC` only) | `apply` (`toc`, `rsid`, `applicable_tt`, `uic_code`) |
| `LO` | Origin Location | First stop | `cif.ts` (partial) | `apply` (tiploc, times, `planned_platform`, `activity`) |
| `CR` | Changes En Route | Precedes `LI` | Ignored | `apply` (record mid-journey headcode/cat/RSID change) |
| `LI` | Intermediate Location | Middle stops | `cif.ts` (partial) | `apply` (tiploc, times, `planned_platform`, `activity`, pass detection) |
| `LT` | Terminating Location | Final stop | `cif.ts` (partial) | `apply` (tiploc, times, `planned_platform`, `activity`) |
| `ZZ` | Trailer | Final line | `mcaLoadSteps.ts` (stops scan) | `apply` (commit file receipt; `refuse` file if `ZZ` missing / truncated) |
| `TN` | Train Note | Legacy | Ignored | `ignore` (not implemented in feed per RSPS5046 §5.4.7) |
| `LN` | Location Note | Legacy | Ignored | `ignore` (not implemented in feed per RSPS5046 §5.4.7) |
| *(any other)* | Unknown code | Any | Ignored | `refuse` (fail closed; do not silently skip unknown record type) |

---

## 3. Field-by-field layouts (all records sum to 80 bytes)

### 3.1 `HD` — Header (RSPS5046 §5.5.1) — [Glossary](#51-hd--header)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `HD` | `yes` | `apply` | First non-blank line must be `HD` |
| 3–22 | 20 | File Identity | ASCII text | `no` | `ignore` | Trim; log in `feed_receipt` |
| 23–28 | 6 | Date of Extract | `DDMMYY` | `no` | `apply` | Store in `feed_receipt.extract_date` |
| 29–32 | 4 | Time of Extract | `HHMM` | `no` | `apply` | Store in `feed_receipt.extract_time` |
| 33–39 | 7 | Current File Reference | e.g. `DFTTISS` / seq | `partial` | `apply` | Must match expected sequence token |
| 40–46 | 7 | Last-file-reference | Previous file ref | `no` | `apply` | **CFA:** must equal last applied `current_file_ref`; else `refuse` |
| 47 | 1 | Update Indicator | `F` = full extract, `U` = update | `yes` | `apply` | `MCA` requires `F`; `CFA` requires `U`; else `refuse` |
| 48 | 1 | Version | CIF version char | `no` | `ignore` | Log in `feed_receipt` |
| 49–54 | 6 | Extract start date | `DDMMYY` (fixed quirk on `F`!) | `no` | `ignore` (for `F`) / `apply` (for `U`) | Do not use for `MCA` validity window (§5.5.1.2) |
| 55–60 | 6 | Extract end date | `DDMMYY` (fixed quirk on `F`!) | `no` | `ignore` (for `F`) / `apply` (for `U`) | Same as above |
| 61–80 | 20 | Spare | Spaces | `no` | `ignore` | — |

### 3.2 `TI` — TIPLOC Insert (RSPS5046 §5.5.11) — [Glossary](#52-ti--ta--td--tiploc-reference)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `TI` | `yes` | `apply` | Route to `tiploc_map` |
| 3–9 | 7 | TIPLOC code | 4–7 chars, right-padded | `yes` | `apply` | Key trimmed uppercase |
| 10–11 | 2 | Capitals | Capitalisation hint | `no` | `ignore` | — |
| 12–17 | 6 | National Location Code | NLC (6 chars) | `no` | `ignore` | Retain in metadata if needed |
| 18 | 1 | NLC Check Character | 1 char | `no` | `ignore` | — |
| 19–44 | 26 | TPS Description | Free text | `no` | `ignore` | — |
| 45–49 | 5 | STANOX | 5-digit TOPS location | `no` | `ignore` | Optional for TRUST correlation |
| 50–53 | 4 | PO MCP Code | Legacy Post Office code | `no` | `ignore` | — |
| 54–56 | 3 | CRS Code | 3 uppercase alpha or blank | `yes` | `apply` | Validate `/^[A-Z]{3}$/`, else `null` |
| 57–72 | 16 | Description | LENNON short name | `no` | `ignore` | — |
| 73–80 | 8 | Spare | Spaces | `no` | `ignore` | — |

### 3.3 `TA` — TIPLOC Amend (RSPS5046 §5.5.12) — [Glossary](#52-ti--ta--td--tiploc-reference)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `TA` | `yes` | `apply` | Upsert into `tiploc_map` |
| 3–9 | 7 | TIPLOC code | Existing TIPLOC | `yes` | `apply` | Match existing row |
| 10–72 | 63 | Same as `TI` cols 10–72 | See §3.2 | `partial` (`CRS` only) | `apply` (`CRS`) / `ignore` (rest) | Validate CRS |
| 73–79 | 7 | New TIPLOC | Present only if renamed | `no` | `apply` | Re-key `tiploc_map` **only**; historical `calling_points`/`associations` stay untouched, audit note if active schedule references old TIPLOC |
| 80 | 1 | Spare | Space | `no` | `ignore` | — |

### 3.4 `TD` — TIPLOC Delete (RSPS5046 §5.5.13) — [Glossary](#52-ti--ta--td--tiploc-reference)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `TD` | `no` | `apply` | Delete from `tiploc_map` |
| 3–9 | 7 | TIPLOC code | TIPLOC to remove | `no` | `apply` | Remove key; keep history in `calling_points` |
| 10–80 | 71 | Spare | Spaces | `no` | `ignore` | — |

### 3.5 `AA` — Association (RSPS5046 §5.5.8) — [Glossary](#53-aa--associations)

> **Critical bug fix required:** Remove `"AA"` from `TIPLOC_CODES` in `mcaLoadSteps.ts`.

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `AA` | **BUG** | `apply` | Never route to `parseTiplocCrs` |
| 3 | 1 | Transaction Type | `N` New / `D` Delete / `R` Revise | `no` | `apply` | Required in CFA; `N` in MCA |
| 4–9 | 6 | Base UID | 6-char UID (through train) | `no` | `apply` | Part of association key |
| 10–15 | 6 | Assoc UID | 6-char UID (joining/dividing) | `no` | `apply` | Part of association key |
| 16–21 | 6 | Assoc Start Date | `YYMMDD` | `no` | `apply` | Valid date check |
| 22–27 | 6 | Assoc End Date | `YYMMDD` | `no` | `apply` | `start <= end` |
| 28–34 | 7 | Assoc Days | 7-bit `MTWTFSS` (`1`/`0`) | `no` | `apply` | Match `/^[01]{7}$/` |
| 35–36 | 2 | Assoc Category | `JJ` Join · `VV` Divide · `NP` Next/Prev | `no` | `apply` (`JJ`/`VV`); `ignore` (`NP`) | Drop `NP` for passenger boards |
| 37 | 1 | Assoc Date Ind | `S` same day · `N` next midnight · `P` prev midnight | `no` | `apply` | Date offset for assoc UID |
| 38–44 | 7 | Assoc Location | TIPLOC where join/divide occurs | `no` | `apply` | Must exist in `tiploc_map` |
| 45 | 1 | Base Location Suffix | Space or `2` (double call) | `no` | `apply` | Disambiguates double calls |
| 46 | 1 | Assoc Location Suffix | Space or `2` (double call) | `no` | `apply` | Disambiguates double calls |
| 47 | 1 | Diagram Type | Constant `T` | `no` | `ignore` | Assert `T` in audit |
| 48 | 1 | Association Type | `P` Passenger · `O` Operating · blank | `no` | `apply` (`P`); `ignore` (`O`/blank) | Only `P` affects passenger display |
| 49–79 | 31 | Filler | Spaces | `no` | `ignore` | — |
| 80 | 1 | STP indicator | `C` / `N` / `O` / `P` | `no` | `apply` | Same STP precedence as `BS` |

### 3.6 `BS` — Basic Schedule (RSPS5046 §5.5.2) — [Glossary](#54-bs--bx--schedule-headers)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `BS` | `yes` | `apply` | Flush prior draft; start new |
| 3 | 1 | Transaction Type | `N` New · `D` Delete · `R` Revise | `no` | `apply` | `D` is `BS` record **alone** (§5.4.5) |
| 4–9 | 6 | Train UID | 6-char UID (e.g. `G43966`) | `yes` | `apply` | Part of CIF identity |
| 10–15 | 6 | Date Runs From | `YYMMDD` | `yes` | `apply` | Part of CIF identity; valid calendar date |
| 16–21 | 6 | Date Runs To | `YYMMDD` | `yes` | `apply` | `date_runs_from <= date_runs_to` |
| 22–28 | 7 | Days Run | 7-bit `MTWTFSS` (`1`/`0`) | `yes` | `apply` | Match `/^[01]{7}$/` |
| 29 | 1 | Bank Holiday Running | `X` no BH · `E` BH only (E&W) · `G` Glasgow BH · blank normal | `no` | `apply` | Apply UK/Scotland BH calendar in `serviceDays` |
| 30 | 1 | Train Status | `P` Pass · `B` Bus · `F` Freight · `T` Trip · `1` Pass STP · `2`–`5` STP | `no` | `apply` | Gate passenger rail on `P`/`1` (keep `B`/`5` buses in separate bucket); store non-passenger as hidden rather than dropping silently |
| 31–32 | 2 | Train Category | `XX`, `OO`, `EE`, `XC`, `BS`, etc. | `no` | `apply` | Store on `journeys.train_cat` |
| 33–36 | 4 | Train Identity | Reporting headcode (e.g. `1H23`) | `no` | `apply` | Store on `journeys.headcode` (for Darwin/TD correlate) |
| 37–40 | 4 | Headcode | Legacy 4-char | `no` | `ignore` | — |
| 41 | 1 | Course Indicator | Always `1` | `no` | `ignore` | — |
| 42–49 | 8 | Train Service Code | 8-char profit centre | `no` | `ignore` | — |
| 50 | 1 | Business Sector | Portion suffix for RSID | `no` | `ignore` | — |
| 51–53 | 3 | Power Type | `EMU`, `DMU`, `HST`, etc. | `no` | `ignore` | Optional UI enrichment |
| 54–57 | 4 | Timing Load | Traction class | `no` | `ignore` | — |
| 58–60 | 3 | Speed | Max speed (mph) | `no` | `ignore` | — |
| 61–66 | 6 | Operating Chars | Flags (`B`, `D`, `G`, `H`, `M`, etc.) | `no` | `ignore` | — |
| 67 | 1 | Train Class | `B`/`S`/blank | `no` | `ignore` | — |
| 68 | 1 | Sleepers | `B`/`F`/`S`/blank | `no` | `ignore` | — |
| 69 | 1 | Reservations | `A`/`E`/`R`/`S`/blank | `no` | `ignore` | — |
| 70 | 1 | Connect Indicator | Unused (blank) | `no` | `ignore` | — |
| 71–74 | 4 | Catering Code | Catering flags | `no` | `ignore` | — |
| 75–78 | 4 | Service Branding | Branding flags | `no` | `ignore` | — |
| 79 | 1 | Spare | Space | `no` | `ignore` | — |
| 80 | 1 | STP indicator | `C` Cancel · `N` New STP · `O` Overlay · `P` Permanent | `yes` | `apply` | Part of CIF identity; refuse invalid code |

### 3.7 `BX` — Basic Schedule Extra Details (RSPS5046 §5.5.3) — [Glossary](#54-bs--bx--schedule-headers)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `BX` | `yes` | `apply` | Must follow `BS` (`N`/`R`) |
| 3–6 | 4 | Traction Class | Unused (blank) | `no` | `ignore` | — |
| 7–11 | 5 | UIC Code | Channel Tunnel only | `no` | `ignore` | — |
| 12–13 | 2 | ATOC Code | TOC code (e.g. `LM`, `VT`, `GW`) | `yes` | `apply` | Store on `journeys.toc` |
| 14 | 1 | Applicable Timetable Code | Always `Y` | `no` | `ignore` | — |
| 15–22 | 8 | Retail Service ID | RSID (e.g. `LM123400`) | `no` | `apply` | Store on `journeys.rsid` (correlates with LDBWS `rsid`) |
| 23 | 1 | Source | Unused (blank) | `no` | `ignore` | — |
| 24–80 | 57 | Spare | Spaces | `no` | `ignore` | — |

### 3.8 `LO` — Origin Location (RSPS5046 §5.5.4) — [Glossary](#55-lo--li--lt--cr--locations--en-route-changes)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `LO` | `yes` | `apply` | Must be `seq = 0` |
| 3–9 | 7 | TIPLOC | 4–7 chars | `yes` | `apply` | Map to CRS via `tiploc_map` |
| 10 | 1 | Location Suffix | Space or `2` | `no` | `apply` | Store `loc_suffix` |
| 11–15 | 5 | Scheduled Departure (WTT) | `HHMM` + optional `H` half-min | `partial` | `apply` | Store `wtt_dep`; **never** overwrite `public_dep` unless rule allows |
| 16–19 | 4 | Public Departure | `HHMM`; `0000` = none | `yes` | `apply` | `public_arr` must be `NULL` |
| 20–22 | 3 | Platform | Planned platform | `no` | `apply` | Store in `calling_points.planned_platform` |
| 23–25 | 3 | Line | Departure line | `no` | `ignore` | — |
| 26–27 | 2 | Engineering Allowance | Mins | `no` | `ignore` | — |
| 28–29 | 2 | Pathing Allowance | Mins | `no` | `ignore` | — |
| 30–41 | 12 | Activity | 6×2-char codes (`TB` first) | `no` | `apply` | Store raw `cif_activity` |
| 42–43 | 2 | Performance Allowance | Mins | `no` | `ignore` | — |
| 44–80 | 37 | Spare | Spaces | `no` | `ignore` | — |

### 3.9 `LI` — Intermediate Location (RSPS5046 §5.5.5) — [Glossary](#55-lo--li--lt--cr--locations--en-route-changes)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `LI` | `yes` | `apply` | `seq > 0` |
| 3–9 | 7 | TIPLOC | 4–7 chars | `yes` | `apply` | Map to CRS |
| 10 | 1 | Location Suffix | Space or `2` (double call!) | `no` | `apply` | Disambiguates `TS` matching |
| 11–15 | 5 | Scheduled Arrival (WTT) | `HHMM[H]` or blank if pass | `partial` | `apply` | Store `wtt_arr` |
| 16–20 | 5 | Scheduled Departure (WTT) | `HHMM[H]` or blank if pass | `partial` | `apply` | Store `wtt_dep` |
| 21–25 | 5 | Scheduled Pass (WTT) | `HHMM[H]` if non-stop | `partial` | `apply` | Store `wtt_pass` |
| 26–29 | 4 | Public Arrival | `HHMM`; `0000` = none | `yes` | `apply` | `0000` → `NULL` on intermediate stop (KDD-008 BR1.1) |
| 30–33 | 4 | Public Departure | `HHMM`; `0000` = none | `yes` | `apply` | `0000` → `NULL` on intermediate stop (KDD-008 BR1.2) |
| 34–36 | 3 | Platform | Planned platform | `no` | `apply` | Store in `calling_points.planned_platform` |
| 37–39 | 3 | Line | Line code | `no` | `ignore` | — |
| 40–42 | 3 | Path | Path code | `no` | `ignore` | — |
| 43–54 | 12 | Activity | 6×2-char codes | `partial` | `apply` | Classify: `T `/`R ` call, `D ` set-down only, `U ` pick-up only, `N `/`S `/`A `/`X ` non-passenger |
| 55–56 | 2 | Engineering Allowance | Mins | `no` | `ignore` | — |
| 57–58 | 2 | Pathing Allowance | Mins | `no` | `ignore` | — |
| 59–60 | 2 | Performance Allowance | Mins | `no` | `ignore` | — |
| 61–80 | 20 | Spare | Spaces | `no` | `ignore` | — |

### 3.10 `CR` — Changes En Route (RSPS5046 §5.5.6) — [Glossary](#55-lo--li--lt--cr--locations--en-route-changes)

Precedes the `LI` record at which the change takes effect.

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `CR` | `no` | `apply` | Applies to following `LI` |
| 3–9 | 7 | TIPLOC | Change location | `no` | `apply` | Must match next `LI` |
| 10 | 1 | Location Suffix | Space or `2` | `no` | `apply` | Matches next `LI` |
| 11–12 | 2 | Train Category | New category | `no` | `apply` | Optional override |
| 13–16 | 4 | Train Identity | New headcode | `no` | `apply` | Update headcode from this stop |
| 17–20 | 4 | Headcode | Legacy | `no` | `ignore` | — |
| 21 | 1 | Course Indicator | Unused | `no` | `ignore` | — |
| 22–29 | 8 | Train Service Code | Profit centre | `no` | `ignore` | — |
| 30 | 1 | Business Sector | Portion suffix | `no` | `ignore` | — |
| 31–33 | 3 | Power Type | Traction | `no` | `ignore` | — |
| 34–37 | 4 | Timing Load | Load class | `no` | `ignore` | — |
| 38–40 | 3 | Speed | mph | `no` | `ignore` | — |
| 41–46 | 6 | Operating Chars | Flags | `no` | `ignore` | — |
| 47 | 1 | Train Class | Class | `no` | `ignore` | — |
| 48 | 1 | Sleepers | Flag | `no` | `ignore` | — |
| 49 | 1 | Reservations | Flag | `no` | `ignore` | — |
| 50 | 1 | Connect Indicator | Unused | `no` | `ignore` | — |
| 51–54 | 4 | Catering Code | Flags | `no` | `ignore` | — |
| 55–58 | 4 | Service Branding | Flags | `no` | `ignore` | — |
| 59–62 | 4 | Traction Class | Unused | `no` | `ignore` | — |
| 63–67 | 5 | UIC Code | Channel Tunnel | `no` | `ignore` | — |
| 68–75 | 8 | Retail Service ID | New RSID | `no` | `apply` | Update RSID from this stop |
| 76–80 | 5 | Spare | Spaces | `no` | `ignore` | — |

### 3.11 `LT` — Terminating Location (RSPS5046 §5.5.7) — [Glossary](#55-lo--li--lt--cr--locations--en-route-changes)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `LT` | `yes` | `apply` | Final stop (`seq = max`) |
| 3–9 | 7 | TIPLOC | 4–7 chars | `yes` | `apply` | Map to CRS |
| 10 | 1 | Location Suffix | Space or `2` | `no` | `apply` | Store `loc_suffix` |
| 11–15 | 5 | Scheduled Arrival (WTT) | `HHMM[H]` | `partial` | `apply` | Store `wtt_arr` |
| 16–19 | 4 | Public Arrival | `HHMM`; `0000` = none | `yes` | `apply` | `public_dep` must be `NULL` |
| 20–22 | 3 | Platform | Planned platform | `no` | `apply` | Store in `calling_points.planned_platform` |
| 23–25 | 3 | Path | Arrival path | `no` | `ignore` | — |
| 26–37 | 12 | Activity | 6×2-char codes (`TF` first) | `no` | `apply` | Store raw `cif_activity` |
| 38–80 | 43 | Spare | Spaces | `no` | `ignore` | — |

### 3.12 `ZZ` — Trailer (RSPS5046 §5.5.14)

| Pos (1-based) | Len | Field | Format / Values | Current | Target | Test assertion |
|---------------|-----|-------|-----------------|---------|--------|----------------|
| 1–2 | 2 | Record Identity | Constant `ZZ` | `yes` | `apply` | End-of-file completeness gate |
| 3–80 | 78 | Spare | Spaces | `no` | `ignore` | — |

---

## 4. Resolution rules (RSPS5046 §5.5.2)

For each `(train_uid, calendar_date)`:

1. Filter schedules where `date_runs_from <= calendar_date <= date_runs_to` AND `days_run[weekdayMon0(calendar_date)] === '1'`.
2. Apply `bank_holiday_running` using the committed static JSON calendar built from gov.uk `bank-holidays.json` (refreshed annually by script/PR):
   - `X`: exclude on England & Wales bank holidays (Scotland handled by regional flag).
   - `E`: include **only** on England & Wales bank holidays.
   - `G`: include **only** on Glasgow bank holidays list.
   - blank: ignore bank holiday flag.
3. Precedence: **`C` (cancel) > `O` (overlay) > `P` (permanent)**, and **`N` (new STP)** stands alone alongside `P`.
4. **Conflict rule:** More than one `P` or more than one `O` matching the same `(train_uid, calendar_date)` is a **data anomaly** — recorded in the daily store audit (`CIF-01`) rather than silently broken by `serviceGuid` sort order. Multiple overlapping `C` (cancel) rows are **harmless** and are not flagged as conflicts.

### 4.1 Per-file-type sequence validation

Validate sequence numbers **per file type** (`MCA` sequence separately from `CFA` sequence) — do **not** require cross-file-type sequence sync between `.MCA` and `.CFA`. For `.CFA`, assert that the sequence increments by **1** each day (with `999 → 001` rollover) and that the file is processed atomically as one transaction (any `refuse` rolls back the entire file).

### 4.2 Activity → public call display mapping

Each `LO`/`LI`/`LT` record carries up to six 2-character activity codes. Classify passenger board visibility as follows:

| Activity code(s) | Meaning | Passenger board display | Public times exposed |
|------------------|---------|-------------------------|----------------------|
| `TB` | Train begins (`LO`) | Origin (`origin`) | `public_dep` only (`public_arr = NULL`) |
| `TF` | Train finishes (`LT`) | Destination (`destination`) | `public_arr` only (`public_dep = NULL`) |
| `T ` | Normal passenger stop (take up & set down) | Calling point (`call`) | `public_arr` and `public_dep` |
| `D ` | Set-down only | Calling point (`set_down_only`) | `public_arr` only (no departure advertised) |
| `U ` | Pick-up only | Calling point (`pick_up_only`) | `public_dep` only (no arrival advertised) |
| `R ` | Request stop | Calling point (`request`) | `public_arr` and `public_dep` (flagged as request) |
| `N `, `S `, `A `, `X `, `OP`, `H `, `HH`, `K `, `KC`, `KE`, `KF`, `KS`, `L `, `RM`, `RR`, `TW`, `W ` | Operational / non-passenger stop | Hidden from passenger boards (`non_passenger`) | None (stored for internal/WTT matching only) |
| `-D`, `-U`, `-T` | Portion detach / attach / detach-attach | Combine with passenger code at same stop | Per co-occurring passenger code; retained for `JJ`/`VV` correlation |

*If a location carries both a passenger code (`T `, `D `, `U `, `R `) and an operational code, the passenger code governs board visibility. Intermediate `0000` public times normalize to `NULL` per KDD-008 BR1.1/BR1.2.*

---

## 5. Field glossary

### 5.1 `HD` — Header

- **File Identity**: Human-readable label (e.g. `DFTTISS...`) logged for diagnostics; not used by matching logic.
- **Current / Last-file-reference**: Sequence tokens used to verify daily `.CFA` deltas chain cleanly with no missing days.
- **Update Indicator**: `F` = full extract (`.MCA`), `U` = incremental update (`.CFA`).
- **Extract start / end date**: On full (`F`) files these have a known DTD quirk and do **not** represent the actual schedule validity window, so they are ignored for `F`.

### 5.2 `TI` / `TA` / `TD` — TIPLOC reference

- **TIPLOC** (*Timing Point Location*): Internal operational identifier for any timing point on the network — stations, junctions, sidings, depots.
- **Capitals**: Legacy 2-digit hint telling old display printers which letters to capitalise in the station name. Ignored.
- **National Location Code (NLC)**: 6-character code from the UK rail ticketing/fares system (historically BR's accounting and fare-manual code, e.g. `107200` for London Euston). Ignored because this tracker handles timetables and live running, not fares or ticket issuing; TIPLOC and CRS already cover scheduling and passenger boards.
- **NLC Check Character**: Single validation character for the NLC. Ignored alongside NLC.
- **TPS Description**: Name from the *Train Planning System* (often abbreviated for planners, not passenger-friendly). Ignored in favour of `.MSN` / `stations.xml`.
- **STANOX** (*Station Number*): 5-digit code used by **TOPS/TRUST** (Network Rail's real-time train movement reporting system). Optional/ignored for v1 because Darwin uses TIPLOC/CRS; only needed if ingesting raw TRUST feeds later.
- **PO MCP Code**: Legacy Post Office / parcels accounting code. Ignored.
- **CRS Code** (*Computer Reservation System*): 3-letter public station code passengers recognise (e.g. `EUS`, `PAD`, `BHM`, `EDB`).
- **Description (LENNON short name)**: 16-char truncated name from **LENNON** (the rail ticketing/revenue system). Ignored in favour of `.MSN` / `stations.xml`.

### 5.3 `AA` — Associations

- **Assoc Category**: `JJ` = **Join** (two trains couple into one); `VV` = **Divide** (one train splits into two); `NP` = **Next/Previous** (same physical train turns around to form a new service — ignored for passenger boards).
- **Base / Assoc Location Suffix**: Blank or `2` — distinguishes the 1st vs 2nd call when a train loops through and calls at the same TIPLOC twice.
- **Association Type**: `P` = Passenger (shown on boards), `O` = Operating (internal/empty stock only — ignored).
- **Diagram Type**: Legacy constant `T`.

### 5.4 `BS` / `BX` — Schedule headers

- **Train UID**: Unique 6-character timetable ID for a service (e.g. `G43966`).
- **STP indicator** (*Short Term Plan*): Precedence layer — `P` Permanent (base timetable), `O` Overlay (temporary change), `N` New STP (one-off train), `C` Cancel.
- **Train Identity (Reporting Headcode)**: 4-char train number used by signallers and Darwin (e.g. `1H23`).
- **Headcode (cols 37–40)**: Legacy/unused duplicate field from older BR systems. Ignored.
- **Course Indicator**: Legacy constant `1`. Ignored.
- **Train Service Code**: 8-digit internal profit-centre / route-grouping code for rail finance. Ignored.
- **Business Sector**: Legacy BR sector code used as a portion suffix. Ignored.
- **Timing Load**: Traction/weight class used by planners to calculate running times between timing points. Ignored.
- **Operating Chars**: Single-letter operational flags (e.g. `B` bicycle, `D` DOO, `G` guard, `M` metro). Ignored.
- **ATOC Code**: 2-letter train operator code (e.g. `VT`, `GW`, `LM`).
- **RSID** (*Retail Service ID*): 8-char passenger-facing service ID (e.g. `LM123400`) used to correlate CIF schedules with LDBWS/Darwin.
- **UIC Code**: International rail operator code, only relevant for Channel Tunnel / Eurostar services. Ignored.

### 5.5 `LO` / `LI` / `LT` / `CR` — Locations & en-route changes

- **WTT** (*Working Timetable*): Internal planner's schedule, accurate to the half-minute (`H` = +30s).
- **Public Arrival / Departure**: Rounded minute times shown to passengers (`0000` means not advertised / no public call).
- **Line / Path**: Specific track/line the train uses entering or leaving a location. Ignored.
- **Engineering / Pathing / Performance Allowance**: Extra recovery minutes hidden in the WTT for track works, congestion, or punctuality buffering. Ignored.
- **Activity**: 2-character codes describing what happens at a stop (e.g. `TB` train begins, `TF` train finishes, `T ` normal passenger call, `D ` set-down only, `U ` pick-up only, `R ` request stop).
- **CR** (*Changes En Route*): Precedes an `LI` record when a train changes its headcode, category, or RSID mid-journey.
