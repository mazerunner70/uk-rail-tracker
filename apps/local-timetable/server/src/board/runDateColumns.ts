/**
 * The two run-date columns (BR5.8, NFR3.7): `calling_points.live_run_date` and
 * `applied_updates.update_run_date`, both YYMMDD text.
 * `detectColumns` is read-only and is what the reader uses; `ensureRunDateColumns` writes and is
 * called only by the overlay writer when it opens the file.
 */

type ColumnDb = {
  pragma: (source: string) => unknown;
};

type ExecDb = ColumnDb & {
  exec: (source: string) => unknown;
};

function columnNames(db: ColumnDb, table: string): Set<string> {
  const cols = db.pragma(`table_info(${table})`) as Array<{ name: string }>;
  return new Set(cols.map((col) => col.name));
}

/** True when both run-date columns exist. Read-only. A file without them shows scheduled values only (BR5.7). */
export function detectColumns(db: ColumnDb): boolean {
  return (
    columnNames(db, "calling_points").has("live_run_date")
    && columnNames(db, "applied_updates").has("update_run_date")
  );
}

function isDuplicateColumn(err: unknown): boolean {
  return err instanceof Error && /duplicate column name/i.test(err.message);
}

function addColumn(db: ExecDb, table: string, column: string): void {
  if (columnNames(db, table).has(column)) return;
  try {
    db.exec(`ALTER TABLE ${table} ADD COLUMN ${column} TEXT`);
  } catch (err) {
    // Two writers racing: the other one added it first. Anything else is a real failure.
    if (!isDuplicateColumn(err)) throw err;
  }
}

/** Adds the two columns and the index the board reads use. Safe to call any number of times. */
export function ensureRunDateColumns(db: ExecDb): void {
  addColumn(db, "calling_points", "live_run_date");
  addColumn(db, "applied_updates", "update_run_date");
  db.exec(
    `CREATE INDEX IF NOT EXISTS idx_applied_updates_guid_run
       ON applied_updates(service_guid, update_run_date)`,
  );
}
