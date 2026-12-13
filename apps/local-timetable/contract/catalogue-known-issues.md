# Catalogue known issues

What the catalogue agreement check (`pnpm --dir apps/local-timetable/contract check:catalogue`, contract C5) knows about and allows. Each item names its rule, its source and what would change it.

## Source of `stations.xml`

- The file is `stations.xml` at the repository root. Despite the name it is JSON: an object with a `stations` list of 2,612 entries (54.7 MB).
- It is downloaded by hand from the Rail Data website, the same place the schedules come from, and is expected to change very slowly.
- **Licence: to be confirmed by William.** The licence terms are not in the repository and are not guessed here (AC5.5.4 is met except for this line).

## The three lists compared

| List | Path | Holds |
|---|---|---|
| Stations list | `stations.xml` | `crsCode`, `name`, `location.latitude`, `location.longitude` |
| Web name map | `apps/local-timetable/fe/src/stationNames.ts` | code to name |
| Server geo file | `apps/local-timetable/server/data/station-geo.json` | `crs`, `lat`, `lon` |

The Android `stations.json` asset is deliberately not compared (its six known names are trimmed by the mapper, AC5.5.1).

## Known issues

### `BUU`: longitude error (coordinate rule only)

- `BUU` (Burnham-on-Crouch, in Essex) has a longitude of about 2.31 east in the stations list and in the geo file (latitude about 51.84). That longitude does not fit an Essex station; it is recorded as a known longitude error. The correct values have not been checked here.
- The allow-list `[BUU]` skips the **coordinate** rule for this code only. A code or name disagreement for `BUU` still fails.
- At the time of writing both lists hold the same wrong value, so the check passes with or without the allow-list. The entry is kept so that correcting one list does not fail CI before the other is corrected. Fixing the value in both lists, and removing `BUU` from the allow-list, is a separate change.

### Six names with a trailing space

These names end in a space in the web name map and in the stations list. The check compares names after trimming leading and trailing spaces, so they pass. Internal spacing is kept and compared.

| Code | Stored name |
|---|---|
| `ECR` | `East Croydon ` |
| `HHY` | `Highbury & Islington ` |
| `MTH` | `Motherwell ` |
| `SCU` | `Scunthorpe ` |
| `SNO` | `St Neots ` |
| `YAT` | `Yatton ` |

- The web name map and the server geo file are not changed in this release (FR9.1).
- The Android mapper trims these six names for display and search (AC5.5.1).

### Ten timetable stations in none of the lists

`ALE, ARP, BPL, HNY, LIF, SCN, SGQ, WEO, WER` and `XGQ` have public calls in the loaded timetable but are in none of the three lists. They are known to the board through the timetable, not through the catalogue, so the catalogue stays equal in all three lists. They have no coordinates and do not appear in Nearby.
