import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  appendIntermediate,
  appendOrigin,
  appendTerminate,
  emptyDraft,
  prepareLmJourney,
  type PreparedJourney,
  type ScheduleDraft,
} from "../../src/cif.js";
import { openTimetableReader } from "../../src/sqliteReader.js";
import { replaceFromJourneys } from "../../src/sqliteReplacer.js";
import { tempDir } from "../mca-load/helpers.js";
import { columnsOf, indexNames, liLine, OLD_SCHEMA_SQL, createTempDb, openReadOnly } from "./helpers.js";
import { join } from "node:path";

const TIP_CRS = new Map([
  ["BHAMNWS", "BHM"],
  ["SOLIHUL", "SOL"],
  ["LICHFLD", "LIC"],
  ["WOLVRHM", "WVH"],
]);

function baseDraft(): ScheduleDraft {
  const draft = emptyDraft("BSNC169222610272610271111111 PXX1G453012122300000 EMU506 110      S S          P");
  draft.toc = "LM";
  appendOrigin(draft, `LOBHAMNWS 0750 07503     TB`.padEnd(80, " "), TIP_CRS);
  return draft;
}

function finish(draft: ScheduleDraft): PreparedJourney {
  appendTerminate(draft, `LTWOLVRHM 0830 08305     TF`.padEnd(80, " "), TIP_CRS);
  const prepared = prepareLmJourney(draft, TIP_CRS);
  assert.ok(prepared);
  return prepared;
}

describe("CIF loader: public calls (BR1.1 to BR1.4)", () => {
  it("clears a raw 0000/0000 on an intermediate stop and stores it as a pass", () => {
    const draft = baseDraft();
    appendIntermediate(draft, liLine({ tiploc: "SOLIHUL", workingArr: "0800", workingDep: "0801", publicArr: "0000", publicDep: "0000" }), TIP_CRS);
    const stops = finish(draft).callingPoints;
    assert.equal(stops[1]?.publicArr, null);
    assert.equal(stops[1]?.publicDep, null);
    assert.equal(stops[1]?.activity, "pass");
  });

  it("does not replace a raw 0000 by the working time", () => {
    const draft = baseDraft();
    appendIntermediate(draft, liLine({ tiploc: "SOLIHUL", workingArr: "0815", workingDep: "0816", publicArr: "0000", publicDep: "0000" }), TIP_CRS);
    const stop = finish(draft).callingPoints[1];
    assert.equal(stop?.publicArr, null);
    assert.equal(stop?.publicDep, null);
  });

  it("applies Rule B to one field and keeps 2359 with 0000", () => {
    const draft = baseDraft();
    appendIntermediate(draft, liLine({ tiploc: "SOLIHUL", workingArr: "2201", workingDep: "2202", publicArr: "2201", publicDep: "0000" }), TIP_CRS);
    appendIntermediate(draft, liLine({ tiploc: "LICHFLD", workingArr: "2359", workingDep: "0000", publicArr: "2359", publicDep: "0000" }), TIP_CRS);
    const stops = finish(draft).callingPoints;
    assert.deepEqual([stops[1]?.publicArr, stops[1]?.publicDep, stops[1]?.activity], ["2201", null, "call"]);
    assert.deepEqual([stops[2]?.publicArr, stops[2]?.publicDep, stops[2]?.activity], ["2359", "0000", "call"]);
  });

  it("still falls back to the working time when a public column is blank (D-U2-6)", () => {
    const draft = baseDraft();
    appendIntermediate(draft, liLine({ tiploc: "SOLIHUL", workingArr: "0810", workingDep: "0812" }), TIP_CRS);
    const stop = finish(draft).callingPoints[1];
    assert.equal(stop?.publicArr, "0810");
    assert.equal(stop?.publicDep, "0812");
    assert.equal(stop?.activity, "call");
  });

  it("keeps an ordinary stop and the origin and destination times", () => {
    const draft = baseDraft();
    appendIntermediate(draft, liLine({ tiploc: "SOLIHUL", workingArr: "0810", workingDep: "0812", publicArr: "0810", publicDep: "0812" }), TIP_CRS);
    const stops = finish(draft).callingPoints;
    assert.equal(stops[0]?.publicDep, "0750");
    assert.equal(stops[1]?.publicArr, "0810");
    assert.equal(stops[2]?.publicArr, "0830");
  });
});

describe("CIF loader: schema (BR5.8, NFR4.2)", () => {
  it("a new load has the run-date columns and index and no live values", async () => {
    const dir = await tempDir("board-load-");
    const sqlitePath = join(dir, "timetable.sqlite");
    const draft = baseDraft();
    appendIntermediate(draft, liLine({ tiploc: "SOLIHUL", publicArr: "0000", publicDep: "0000" }), TIP_CRS);
    replaceFromJourneys(sqlitePath, [finish(draft)], { loadDay: "20261027", hdSequence: "991" });
    const db = openReadOnly(sqlitePath);
    const calling = columnsOf(db, "calling_points");
    const updates = columnsOf(db, "applied_updates");
    const indexes = indexNames(db);
    const live = db
      .prepare(`SELECT COUNT(*) AS n FROM calling_points WHERE live_run_date IS NOT NULL OR forecast_arr IS NOT NULL`)
      .get() as { n: number };
    const pass = db
      .prepare(`SELECT public_arr, public_dep, activity FROM calling_points WHERE crs = 'SOL'`)
      .get() as { public_arr: string | null; public_dep: string | null; activity: string };
    db.close();
    assert.ok(calling.includes("live_run_date"));
    assert.ok(updates.includes("update_run_date"));
    assert.ok(indexes.includes("idx_applied_updates_guid_run"));
    assert.equal(live.n, 0);
    assert.deepEqual(pass, { public_arr: null, public_dep: null, activity: "pass" });
  });

  it("a database loaded by the old code still opens for the reader", async () => {
    const { sqlitePath, db } = await createTempDb(OLD_SCHEMA_SQL);
    db.close();
    const opened = openTimetableReader(sqlitePath);
    assert.equal(opened.ok, true);
    if (opened.ok) {
      assert.ok(!columnsOf(opened.db, "calling_points").includes("live_run_date"));
      opened.db.close();
    }
  });
});
