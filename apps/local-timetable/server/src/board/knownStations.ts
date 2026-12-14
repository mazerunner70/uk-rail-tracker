/**
 * Known stations (BR2.8): a code is known when it is in the geo file or has at least one public call
 * in the loaded timetable. The timetable set is read once per generation and kept in memory (NFR1.4);
 * it is derived data, so losing it costs one query. Edge code: it reads the database.
 */
import type BetterSqlite3 from "better-sqlite3";

export type KnownStations = {
  /** True when the code is in the geo set or the timetable set. */
  has: (code: string) => boolean;
  /** True when the code is in the geo set (decidable without the timetable). */
  inGeo: (code: string) => boolean;
};

export type KnownStationRegistry = {
  /** The known stations for the open file. Reads the generation; reads the code set only when it changed. */
  forFile: (db: BetterSqlite3.Database, sqlitePath: string) => KnownStations;
  /** True when the code is in the geo set. No database needed. */
  inGeo: (code: string) => boolean;
};

/** The identity of one timetable load: `load_day`, `hd_sequence` and `loaded_at` of `feed_meta`. */
export function readGeneration(db: BetterSqlite3.Database): string {
  const rows = db
    .prepare(
      `SELECT key, value FROM feed_meta
       WHERE key IN ('load_day', 'hd_sequence', 'loaded_at')`,
    )
    .all() as Array<{ key: string; value: string }>;
  const map = new Map(rows.map((row) => [row.key, row.value]));
  return `${map.get("load_day") ?? ""}|${map.get("hd_sequence") ?? ""}|${map.get("loaded_at") ?? ""}`;
}

/**
 * The distinct station codes with at least one public call. A stop counts when it has a real public
 * time, or is the origin with a departure of 0000 or the destination with an arrival of 0000 (BR1.3).
 * Written to agree with the classifier even on a file loaded before the loader fix (BR1.5).
 */
const TIMETABLE_CODES = `
  SELECT DISTINCT cp.crs AS crs
  FROM calling_points cp
  WHERE cp.crs IS NOT NULL
    AND (
      (cp.public_arr IS NOT NULL AND cp.public_arr NOT IN ('', '0000'))
      OR (cp.public_dep IS NOT NULL AND cp.public_dep NOT IN ('', '0000'))
      OR (cp.public_dep = '0000'
          AND cp.seq = (SELECT MIN(lo.seq) FROM calling_points lo WHERE lo.service_guid = cp.service_guid))
      OR (cp.public_arr = '0000'
          AND cp.seq = (SELECT MAX(hi.seq) FROM calling_points hi WHERE hi.service_guid = cp.service_guid))
    )`;

export function readTimetableCodes(db: BetterSqlite3.Database): Set<string> {
  const rows = db.prepare(TIMETABLE_CODES).all() as Array<{ crs: string }>;
  return new Set(rows.map((row) => row.crs));
}

type Memo = { generation: string; codes: ReadonlySet<string> };

export function createKnownStationRegistry(geoCodes: ReadonlySet<string>): KnownStationRegistry {
  const memo = new Map<string, Memo>();
  const inGeo = (code: string): boolean => geoCodes.has(code);
  return {
    inGeo,
    forFile: (db, sqlitePath) => {
      const generation = readGeneration(db);
      let entry = memo.get(sqlitePath);
      if (!entry || entry.generation !== generation) {
        entry = { generation, codes: readTimetableCodes(db) };
        memo.set(sqlitePath, entry);
      }
      const codes = entry.codes;
      return { inGeo, has: (code) => geoCodes.has(code) || codes.has(code) };
    },
  };
}
