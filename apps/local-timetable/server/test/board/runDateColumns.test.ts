import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { detectColumns, ensureRunDateColumns } from "../../src/board/runDateColumns.js";
import { columnsOf, createTempDb, indexNames, OLD_SCHEMA_SQL, openReadOnly, sha256File } from "./helpers.js";

describe("run-date columns (NFR3.5, NFR3.7)", () => {
  it("detectColumns is false on an old file and the read leaves the file unchanged", async () => {
    const { sqlitePath, db } = await createTempDb(OLD_SCHEMA_SQL);
    db.close();
    const before = sha256File(sqlitePath);
    const reader = openReadOnly(sqlitePath);
    assert.equal(detectColumns(reader), false);
    reader.close();
    assert.equal(sha256File(sqlitePath), before);
  });

  it("detectColumns is true on a new file", async () => {
    const { db } = await createTempDb();
    assert.equal(detectColumns(db), true);
    db.close();
  });

  it("ensureRunDateColumns adds both columns and the index to an old file", async () => {
    const { db } = await createTempDb(OLD_SCHEMA_SQL);
    ensureRunDateColumns(db);
    assert.ok(columnsOf(db, "calling_points").includes("live_run_date"));
    assert.ok(columnsOf(db, "applied_updates").includes("update_run_date"));
    assert.ok(indexNames(db).includes("idx_applied_updates_guid_run"));
    assert.equal(detectColumns(db), true);
    db.close();
  });

  it("ensureRunDateColumns twice is a no-op with no error", async () => {
    const { db } = await createTempDb(OLD_SCHEMA_SQL);
    ensureRunDateColumns(db);
    assert.doesNotThrow(() => ensureRunDateColumns(db));
    assert.equal(detectColumns(db), true);
    db.close();
  });

  it("a second writer that loses the race does not fail", async () => {
    const { db } = await createTempDb(OLD_SCHEMA_SQL);
    let first = true;
    const racing = {
      pragma: (source: string): unknown => {
        // Report "missing" on the first look at calling_points, as if the other writer had not yet added it.
        if (first && source.includes("calling_points")) {
          first = false;
          return db.pragma(source.replace("calling_points", "journeys"));
        }
        return db.pragma(source);
      },
      exec: (source: string): unknown => db.exec(source),
    };
    ensureRunDateColumns(db);
    ensureRunDateColumns(racing);
    assert.equal(detectColumns(db), true);
    db.close();
  });
});
