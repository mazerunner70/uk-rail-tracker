import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { openTimetableReader } from "../../src/sqliteReader.js";
import {
  CALENDAR_YYMMDD,
  createFixtureDb,
  insertLmJourney,
} from "./helpers.js";

describe("sqliteReader", () => {
  it("reports missing when the file does not exist", () => {
    const result = openTimetableReader("/tmp/does-not-exist-timetable.sqlite");
    assert.equal(result.ok, false);
    if (result.ok) {
      return;
    }
    assert.equal(result.reason, "missing");
  });

  it("opens a current-schema fixture", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const result = openTimetableReader(sqlitePath);
    assert.equal(result.ok, true);
    result.ok && result.db.close();
  });

  it("reports older-schema when a required column is absent", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    db.exec("DROP TABLE calling_points");
    db.exec(
      "CREATE TABLE calling_points (service_guid TEXT, seq INTEGER PRIMARY KEY)",
    );
    db.close();
    const result = openTimetableReader(sqlitePath);
    assert.equal(result.ok, false);
    if (result.ok) {
      return;
    }
    assert.equal(result.reason, "older-schema");
  });
});

describe("trainViews network", () => {
  it("lists LM journeys for the calendar day", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const { buildNetworkAnswer } = await import("../../src/trainViews.js");
    const answer = buildNetworkAnswer({
      sqlitePath,
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in answer));
    if ("reason" in answer) {
      return;
    }
    assert.equal(answer.trains.length, 1);
    assert.equal(answer.trains[0]?.serviceGuid, "lm-guid-1");
    assert.equal(answer.trains[0]?.originCrs, "CRE");
    assert.equal(answer.trains[0]?.destCrs, "BHM");
    assert.equal(answer.trains[0]?.scheduledTime, "1025");
    assert.equal(answer.trains[0]?.problem, false);
    assert.equal(answer.trains[0]?.statusLabel, "on time");
    assert.equal(answer.trains[0]?.delayMinutes, null);
    assert.deepEqual(answer.trains[0]?.stops, [
      {
        crs: "CRE",
        arr: null,
        dep: "0925",
        platform: null,
        platformSuppressed: false,
        trainLength: null,
      },
      {
        crs: "BHM",
        arr: "1025",
        dep: null,
        platform: null,
        platformSuppressed: false,
        trainLength: null,
      },
    ]);
    assert.equal("graph" in answer, false);
    assert.equal("fraction" in answer.trains[0]!, false);
    assert.equal("atStation" in answer.trains[0]!, false);
  });

  it("tracks forecast times and omits a crs when the stop has none", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db, { forecastMismatch: true });
    db.prepare(
      `UPDATE calling_points SET live_run_date = ? WHERE service_guid = 'lm-guid-1' AND forecast_arr IS NOT NULL`,
    ).run(CALENDAR_YYMMDD);
    db.prepare(
      `INSERT INTO calling_points (
        service_guid, seq, tiploc, crs, public_arr, public_dep, forecast_arr, forecast_dep, activity
      ) VALUES ('lm-guid-1', 3, 'PASSONLY', NULL, '1040', '1042', NULL, NULL, 'call')`,
    ).run();
    db.close();
    const { buildNetworkAnswer } = await import("../../src/trainViews.js");
    const answer = buildNetworkAnswer({
      sqlitePath,
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in answer));
    if ("reason" in answer) return;
    const stops = answer.trains[0]?.stops ?? [];
    assert.equal(stops[1]?.arr, "1030");
    assert.equal(stops[1]?.dep, "1030");
    assert.equal(stops[2]?.arr, "1040");
    assert.equal(stops[2]?.dep, null);
    assert.equal(Object.hasOwn(stops[2] ?? {}, "crs"), false);
    assert.equal(answer.trains[0]?.problem, true);
    assert.equal(answer.trains[0]?.statusLabel, "delayed");
    assert.equal(answer.trains[0]?.delayMinutes, 5);
  });

  it("marks deactivated journeys as problems only for the run date deactivated", async () => {
    const { buildNetworkAnswer } = await import("../../src/trainViews.js");
    const clock = {
      calendarYyymmdd: () => CALENDAR_YYMMDD,
      nowHhmm: () => "1000",
    };

    const earlierFixture = await createFixtureDb();
    insertLmJourney(earlierFixture.db, { status: "deactivated" });
    earlierFixture.db
      .prepare(
        `INSERT INTO applied_updates (service_guid, rid, update_type, payload_json, update_run_date, event_tags, applied_at)
         VALUES ('lm-guid-1', '202612230000001', 'deactivated', '{}', '261223', '["deactivated"]', '2026-12-23T08:00:00Z')`,
      )
      .run();
    earlierFixture.db.close();
    const earlierAnswer = buildNetworkAnswer({ sqlitePath: earlierFixture.sqlitePath, clock });
    assert.ok(!("reason" in earlierAnswer));
    if (!("reason" in earlierAnswer)) {
      assert.equal(earlierAnswer.trains[0]?.problem, false);
      assert.equal(earlierAnswer.trains[0]?.statusLabel, "on time");
    }

    const todayFixture = await createFixtureDb();
    insertLmJourney(todayFixture.db, { status: "deactivated" });
    todayFixture.db
      .prepare(
        `INSERT INTO applied_updates (service_guid, rid, update_type, payload_json, update_run_date, event_tags, applied_at)
         VALUES ('lm-guid-1', '202612240000001', 'deactivated', '{}', ?, '["deactivated"]', '2026-12-24T08:00:00Z')`,
      )
      .run(CALENDAR_YYMMDD);
    todayFixture.db.close();
    const todayAnswer = buildNetworkAnswer({ sqlitePath: todayFixture.sqlitePath, clock });
    assert.ok(!("reason" in todayAnswer));
    if (!("reason" in todayAnswer)) {
      assert.equal(todayAnswer.trains[0]?.problem, true);
      assert.equal(todayAnswer.trains[0]?.statusLabel, "deactivated");
    }
  });
});

describe("trainViews pair", () => {
  it("returns an empty list when codes match no calling point", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const { buildStationPairAnswer } = await import("../../src/trainViews.js");
    const answer = buildStationPairAnswer({
      sqlitePath,
      earlierCrs: "XXX",
      laterCrs: "YYY",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in answer));
    if ("reason" in answer) {
      return;
    }
    assert.equal(answer.trains.length, 0);
  });

  it("includes a cancellation row on the pair view", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db, { cancelled: true });
    db.close();
    const { buildStationPairAnswer } = await import("../../src/trainViews.js");
    const answer = buildStationPairAnswer({
      sqlitePath,
      earlierCrs: "CRE",
      laterCrs: "BHM",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in answer));
    if ("reason" in answer) {
      return;
    }
    assert.equal(answer.trains.length, 1);
    assert.equal(answer.trains[0]?.serviceGuid, null);
    assert.equal(answer.trains[0]?.issue, true);
    assert.equal(answer.trains[0]?.status, "cancelled");
  });

  it("does not change sqlite bytes on a train ask", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const before = (await import("./helpers.js")).fileBytes(sqlitePath);
    const { readOnlyTrainAsk } = await import("../../src/trainViews.js");
    readOnlyTrainAsk({
      sqlitePath,
      earlierCrs: "CRE",
      laterCrs: "BHM",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    const after = (await import("./helpers.js")).fileBytes(sqlitePath);
    assert.equal(before.compare(after), 0);
  });
});

describe("trainViews board", () => {
  it("lists LM trains calling at a CRS with board-stop times", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.prepare(
      `UPDATE calling_points SET platform = '3'
       WHERE service_guid = 'lm-guid-1' AND crs = 'CRE'`,
    ).run();
    db.close();
    const { buildBoardAnswer } = await import("../../src/trainViews.js");
    const answer = buildBoardAnswer({
      sqlitePath,
      crs: "CRE",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in answer));
    if ("reason" in answer) {
      return;
    }
    assert.equal(answer.calendarDate, CALENDAR_YYMMDD);
    assert.equal(answer.crs, "CRE");
    assert.equal(answer.toCrs, undefined);
    assert.equal(answer.trains.length, 1);
    const train = answer.trains[0]!;
    assert.equal(train.serviceGuid, "lm-guid-1");
    assert.equal(train.originCrs, "CRE");
    assert.equal(train.destCrs, "BHM");
    assert.equal(train.statusLabel, "on time");
    assert.equal(train.boardTime, "0925");
    assert.equal(train.board.dep, "0925");
    assert.equal(train.board.publicDep, "0925");
    assert.equal(train.board.platform, "3");
  });

  it("filters by toCrs using pair-match order", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const { buildBoardAnswer } = await import("../../src/trainViews.js");
    const matched = buildBoardAnswer({
      sqlitePath,
      crs: "CRE",
      toCrs: "BHM",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in matched));
    if ("reason" in matched) {
      return;
    }
    assert.equal(matched.toCrs, "BHM");
    assert.equal(matched.trains.length, 1);

    const reversed = buildBoardAnswer({
      sqlitePath,
      crs: "BHM",
      toCrs: "CRE",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in reversed));
    if ("reason" in reversed) {
      return;
    }
    assert.equal(reversed.trains.length, 0);
  });

  it("includes a cancellation row for the board CRS", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db, { cancelled: true });
    db.close();
    const { buildBoardAnswer } = await import("../../src/trainViews.js");
    const answer = buildBoardAnswer({
      sqlitePath,
      crs: "CRE",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in answer));
    if ("reason" in answer) {
      return;
    }
    assert.equal(answer.trains.length, 1);
    assert.equal(answer.trains[0]?.serviceGuid, null);
    assert.equal(answer.trains[0]?.statusLabel, "cancelled");
    assert.equal(answer.trains[0]?.cancellationLabel, "cancelled");
    assert.equal(answer.trains[0]?.problem, true);
  });

  it("returns an empty list when no journey calls at the CRS", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const { buildBoardAnswer } = await import("../../src/trainViews.js");
    const answer = buildBoardAnswer({
      sqlitePath,
      crs: "XXX",
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
    });
    assert.ok(!("reason" in answer));
    if ("reason" in answer) {
      return;
    }
    assert.equal(answer.trains.length, 0);
  });
});
