import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { join } from "node:path";
import type BetterSqlite3 from "better-sqlite3";
import { SCHEMA_SQL } from "../../src/sqliteSchema.js";
import { assertThrowawaySqlite, tempDir } from "../mca-load/helpers.js";

const require = createRequire(import.meta.url);
const BetterSqlite = require("better-sqlite3") as typeof import("better-sqlite3");

/** The schema as written before this release: no run-date columns and no run-date index. */
export const OLD_SCHEMA_SQL = SCHEMA_SQL.replace("    live_run_date TEXT,\n", "")
  .replace(",\n    update_run_date TEXT", "")
  .replace(/CREATE INDEX IF NOT EXISTS idx_applied_updates_guid_run[^\n]*\n/, "");

export type TempDb = { dir: string; sqlitePath: string; db: BetterSqlite3.Database };

/** A throwaway SQLite file in a temporary folder, created from the given schema text. */
export async function createTempDb(schema: string = SCHEMA_SQL): Promise<TempDb> {
  const dir = await tempDir("board-");
  const sqlitePath = join(dir, "timetable.sqlite");
  assertThrowawaySqlite(sqlitePath);
  const db = new BetterSqlite(sqlitePath);
  db.exec(schema);
  return { dir, sqlitePath, db };
}

export function openReadOnly(sqlitePath: string): BetterSqlite3.Database {
  return new BetterSqlite(sqlitePath, { readonly: true, fileMustExist: true });
}

export function columnsOf(db: BetterSqlite3.Database, table: string): string[] {
  return (db.pragma(`table_info(${table})`) as Array<{ name: string }>).map((col) => col.name);
}

export function indexNames(db: BetterSqlite3.Database): string[] {
  return (
    db.prepare(`SELECT name FROM sqlite_master WHERE type = 'index'`).all() as Array<{
      name: string;
    }>
  ).map((row) => row.name);
}

/** SHA-256 of a file's bytes (the read-only checks of NFR5.2). */
export function sha256File(path: string): string {
  return createHash("sha256").update(readFileSync(path)).digest("hex");
}

/** A CIF location record of type LI, with the columns the loader reads. */
export function liLine(options: {
  tiploc: string;
  workingArr?: string;
  workingDep?: string;
  publicArr?: string;
  publicDep?: string;
}): string {
  const field = (value: string | undefined, width: number): string =>
    (value ?? "").padEnd(width, " ").slice(0, width);
  return (
    "LI"
    + field(options.tiploc, 7)
    + " "
    + field(options.workingArr, 5)
    + field(options.workingDep, 5)
    + field("", 5)
    + field(options.publicArr, 4)
    + field(options.publicDep, 4)
  ).padEnd(80, " ");
}
