import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { rm } from "node:fs/promises";
import {
  applyKafkaMessage,
  kafkaOffsetsForTopic,
  openOverlayWriter,
  startOffsetForPartition,
  updateRunDateOf,
} from "../../src/overlayWriter.js";
import { columnsOf, createTempDb, indexNames, OLD_SCHEMA_SQL } from "../board/helpers.js";
import {
  buildNetworkAnswer,
  buildStationPairAnswer,
} from "../../src/trainViews.js";
import {
  CALENDAR_YYMMDD,
  createFixtureDb,
  insertLmJourney,
} from "../timetable-query/helpers.js";

const clock = {
  calendarYyymmdd: () => CALENDAR_YYMMDD,
  nowHhmm: () => "1000",
};

function calendarSsd(): string {
  return `20${CALENDAR_YYMMDD.slice(0, 2)}-${CALENDAR_YYMMDD.slice(2, 4)}-${CALENDAR_YYMMDD.slice(4, 6)}`;
}

describe("overlayWriter", () => {
  const dirs: string[] = [];

  afterEach(async () => {
    while (dirs.length > 0) {
      const dir = dirs.pop();
      if (dir) await rm(dir, { recursive: true, force: true });
    }
  });

  it("updates forecast times and leaves public times", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });

    applyKafkaMessage(
      fixture.db,
      {
        uR: {
          TS: {
            rid: "202605178765432",
            uid: "C16922",
            ssd: calendarSsd(),
            Location: { tpl: "CREWE", dep: { et: "09:30" } },
          },
        },
      },
      { topic: "darwin.json", partition: 0, offset: 10 },
      { nowIso: () => "2026-11-02T12:00:00.000Z" },
    );

    const point = fixture.db
      .prepare(
        `SELECT public_dep, forecast_dep FROM calling_points
         WHERE service_guid = 'guid-1' AND tiploc = 'CREWE'`,
      )
      .get() as { public_dep: string; forecast_dep: string };
    assert.equal(point.public_dep, "0925");
    assert.equal(point.forecast_dep, "0930");
    assert.equal(kafkaOffsetsForTopic(fixture.db, "darwin.json").get(0), 11);

    const alias = fixture.db
      .prepare(
        `SELECT service_guid FROM service_aliases
         WHERE alias_type = 'rid' AND alias_value = '202605178765432'`,
      )
      .get() as { service_guid: string };
    assert.equal(alias.service_guid, "guid-1");
    const audit = fixture.db
      .prepare(
        `SELECT event_tags FROM applied_updates WHERE service_guid = 'guid-1'`,
      )
      .get() as { event_tags: string };
    const tags = JSON.parse(audit.event_tags) as string[];
    assert.ok(tags.includes("call_forecast"));
    fixture.db.close();
  });

  it("persists platform and train length from TS and overwrites on later update", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
    const payload = (plat: string, length: number) => ({
      uR: {
        TS: {
          rid: "r-plat",
          uid: "C16922",
          ssd: calendarSsd(),
          Location: {
            tpl: "CREWE",
            dep: { et: "09:30" },
            plat: { "": plat },
            length,
          },
        },
      },
    });
    applyKafkaMessage(fixture.db, payload("3", 8), {
      topic: "t",
      partition: 0,
      offset: 1,
    });
    let point = fixture.db
      .prepare(
        `SELECT platform, platform_suppressed, train_length FROM calling_points
         WHERE tiploc = 'CREWE'`,
      )
      .get() as {
        platform: string;
        platform_suppressed: number;
        train_length: number;
      };
    assert.equal(point.platform, "3");
    assert.equal(point.platform_suppressed, 0);
    assert.equal(point.train_length, 8);

    applyKafkaMessage(fixture.db, payload("4", 10), {
      topic: "t",
      partition: 0,
      offset: 2,
    });
    point = fixture.db
      .prepare(
        `SELECT platform, train_length FROM calling_points WHERE tiploc = 'CREWE'`,
      )
      .get() as { platform: string; train_length: number };
    assert.equal(point.platform, "4");
    assert.equal(point.train_length, 10);
    fixture.db.close();

    const network = buildNetworkAnswer({
      sqlitePath: fixture.sqlitePath,
      clock,
    });
    assert.ok(!("reason" in network));
    if ("reason" in network) return;
    const stop = network.trains[0]?.stops.find((row) => row.crs === "CRE");
    assert.equal(stop?.platform, "4");
    assert.equal(stop?.trainLength, 10);

    const { buildServiceDetailAnswer } = await import("../../src/trainViews.js");
    const detail = buildServiceDetailAnswer({
      sqlitePath: fixture.sqlitePath,
      clock,
      serviceGuid: "guid-1",
    });
    assert.ok(!("reason" in detail) && !("missing" in detail));
    if ("reason" in detail || "missing" in detail) return;
    assert.equal(detail.trainLength, 10);
    assert.equal(detail.stops[0]?.platform, "4");
    assert.ok(detail.updates.length >= 2);
  });

  it("replaces a second TS forecast for the same stop", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
    const payload = (dep: string) => ({
      uR: {
        TS: {
          rid: "r1",
          uid: "C16922",
          ssd: calendarSsd(),
          Location: { tpl: "CREWE", dep: { et: dep } },
        },
      },
    });
    applyKafkaMessage(fixture.db, payload("09:30"), {
      topic: "t",
      partition: 0,
      offset: 1,
    });
    applyKafkaMessage(fixture.db, payload("09:35"), {
      topic: "t",
      partition: 0,
      offset: 2,
    });
    const point = fixture.db
      .prepare(
        `SELECT forecast_dep FROM calling_points WHERE tiploc = 'CREWE'`,
      )
      .get() as { forecast_dep: string };
    assert.equal(point.forecast_dep, "0935");
    fixture.db.close();
  });

  it("sets service_day.cancelled from schedule can and shows on pair view", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });

    applyKafkaMessage(
      fixture.db,
      {
        uR: {
          schedule: {
            rid: "r1",
            uid: "C16922",
            ssd: calendarSsd(),
            can: true,
          },
        },
      },
      { topic: "t", partition: 0, offset: 3 },
    );
    const day = fixture.db
      .prepare(`SELECT cancelled FROM service_day WHERE train_uid = 'C16922'`)
      .get() as { cancelled: number };
    assert.equal(day.cancelled, 1);
    fixture.db.close();

    const pair = buildStationPairAnswer({
      sqlitePath: fixture.sqlitePath,
      clock,
      earlierCrs: "CRE",
      laterCrs: "BHM",
    });
    assert.ok(!("reason" in pair));
    if (!("reason" in pair)) {
      assert.ok(pair.trains.some((t) => t.status === "cancelled"));
    }
  });

  it("clears cancelled when can is false", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, {
      serviceGuid: "guid-1",
      trainUid: "C16922",
      cancelled: true,
    });
    applyKafkaMessage(
      fixture.db,
      {
        uR: {
          schedule: {
            rid: "r1",
            uid: "C16922",
            ssd: calendarSsd(),
            can: false,
          },
        },
      },
      { topic: "t", partition: 0, offset: 4 },
    );
    const cleared = fixture.db
      .prepare(`SELECT cancelled FROM service_day WHERE train_uid = 'C16922'`)
      .get() as { cancelled: number };
    assert.equal(cleared.cancelled, 0);
    fixture.db.close();
  });

  it("deactivates a journey and marks problem on the network view", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
    applyKafkaMessage(
      fixture.db,
      {
        uR: {
          deactivated: { rid: "r1", uid: "C16922", ssd: calendarSsd() },
        },
      },
      { topic: "t", partition: 0, offset: 5 },
    );
    const journey = fixture.db
      .prepare(`SELECT status FROM journeys WHERE service_guid = 'guid-1'`)
      .get() as { status: string };
    assert.equal(journey.status, "published");
    fixture.db.close();

    const network = buildNetworkAnswer({
      sqlitePath: fixture.sqlitePath,
      clock,
    });
    assert.ok(!("reason" in network));
    if (!("reason" in network)) {
      assert.equal(network.trains[0]?.problem, true);
      assert.equal(network.trains[0]?.statusLabel, "deactivated");
    }
  });

  it("binds by rid after the first service_day hit", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
    applyKafkaMessage(
      fixture.db,
      {
        uR: {
          TS: {
            rid: "rid-only-later",
            uid: "C16922",
            ssd: calendarSsd(),
            Location: { tpl: "CREWE", dep: { et: "09:40" } },
          },
        },
      },
      { topic: "t", partition: 0, offset: 6 },
    );
    applyKafkaMessage(
      fixture.db,
      {
        uR: {
          TS: {
            rid: "rid-only-later",
            Location: { tpl: "CREWE", dep: { et: "09:41" } },
          },
        },
      },
      { topic: "t", partition: 0, offset: 7 },
    );
    const point = fixture.db
      .prepare(`SELECT forecast_dep FROM calling_points WHERE tiploc = 'CREWE'`)
      .get() as { forecast_dep: string };
    assert.equal(point.forecast_dep, "0941");
    fixture.db.close();
  });

  it("advances offset on unknown UID without creating a journey", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
    applyKafkaMessage(
      fixture.db,
      {
        uR: {
          TS: {
            rid: "x",
            uid: "Y99999",
            ssd: "260517",
            Location: { tpl: "CREWE", dep: { et: "08:01" } },
          },
        },
      },
      { topic: "t", partition: 1, offset: 99 },
    );
    assert.equal(kafkaOffsetsForTopic(fixture.db, "t").get(1), 100);
    const journeys = fixture.db
      .prepare(`SELECT COUNT(*) AS n FROM journeys`)
      .get() as { n: number };
    assert.equal(journeys.n, 1);
    const updates = fixture.db
      .prepare(`SELECT COUNT(*) AS n FROM applied_updates`)
      .get() as { n: number };
    assert.equal(updates.n, 0);
    fixture.db.close();
  });

  it("rolls back forecast and offset when a statement fails", async () => {
    const fixture = await createFixtureDb();
    dirs.push(fixture.dir);
    openOverlayWriter(fixture.db);
    insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });

    const original = fixture.db.prepare.bind(fixture.db);
    let boom = false;
    fixture.db.prepare = ((sql: string) => {
      const stmt = original(sql);
      if (boom && sql.includes("INSERT INTO applied_updates")) {
        return {
          run: () => {
            throw new Error("forced failure");
          },
        } as ReturnType<typeof original>;
      }
      return stmt;
    }) as typeof fixture.db.prepare;

    boom = true;
    assert.throws(() =>
      applyKafkaMessage(
        fixture.db,
        {
          uR: {
            TS: {
              rid: "r1",
              uid: "C16922",
              ssd: calendarSsd(),
              Location: { tpl: "CREWE", dep: { et: "09:50" } },
            },
          },
        },
        { topic: "t", partition: 0, offset: 20 },
      ),
    );

    fixture.db.prepare = original;
    const point = fixture.db
      .prepare(`SELECT forecast_dep FROM calling_points WHERE tiploc = 'CREWE'`)
      .get() as { forecast_dep: string | null };
    assert.equal(point.forecast_dep, null);
    assert.equal(kafkaOffsetsForTopic(fixture.db, "t").size, 0);
    fixture.db.close();
  });

  it("chooses seek offsets from saved rows or the live end", () => {
    assert.equal(startOffsetForPartition(12, 100), 12);
    assert.equal(startOffsetForPartition(undefined, 100), 100);
  });

  describe("run dates (BR5.1 to BR5.3, BR5.8)", () => {
    const ts = (rid: string, ssd: string | null, location: Record<string, unknown>) => ({
      uR: {
        TS: {
          rid,
          uid: "C16922",
          ...(ssd === null ? {} : { ssd }),
          Location: { tpl: "CREWE", ...location },
        },
      },
    });
    const meta = (offset: number) => ({ topic: "t", partition: 0, offset });

    function crewe(db: import("better-sqlite3").Database) {
      return db
        .prepare(
          `SELECT forecast_dep, platform, platform_suppressed, train_length, live_run_date
           FROM calling_points WHERE tiploc = 'CREWE'`,
        )
        .get() as {
          forecast_dep: string | null;
          platform: string | null;
          platform_suppressed: number;
          train_length: number | null;
          live_run_date: string | null;
        };
    }

    it("works out the run date from ssd, else from the start of rid", () => {
      assert.equal(updateRunDateOf("261102", "202611031234567"), "261102");
      assert.equal(updateRunDateOf(null, "202611031234567"), "261103");
      assert.equal(updateRunDateOf("not a date", "202611031234567"), "261103");
      assert.equal(updateRunDateOf(null, "r-1"), null);
      assert.equal(updateRunDateOf(null, "2026110"), null);
      assert.equal(updateRunDateOf(null, null), null);
    });

    it("stores the run date on the call and on the recorded update", async () => {
      const fixture = await createFixtureDb();
      dirs.push(fixture.dir);
      openOverlayWriter(fixture.db);
      insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
      applyKafkaMessage(
        fixture.db,
        ts("r1", calendarSsd(), { dep: { et: "09:30" } }),
        meta(1),
      );
      assert.equal(crewe(fixture.db).live_run_date, CALENDAR_YYMMDD);
      const update = fixture.db
        .prepare(`SELECT update_run_date FROM applied_updates WHERE service_guid = 'guid-1'`)
        .get() as { update_run_date: string };
      assert.equal(update.update_run_date, CALENDAR_YYMMDD);
      fixture.db.close();
    });

    it("merges an update for the same run date: a field it lacks keeps its stored value", async () => {
      const fixture = await createFixtureDb();
      dirs.push(fixture.dir);
      openOverlayWriter(fixture.db);
      insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
      applyKafkaMessage(
        fixture.db,
        ts("r1", calendarSsd(), { dep: { et: "09:30" }, plat: { "": "3" }, length: 8 }),
        meta(1),
      );
      applyKafkaMessage(fixture.db, ts("r1", calendarSsd(), { dep: { et: "09:35" } }), meta(2));
      const point = crewe(fixture.db);
      assert.equal(point.forecast_dep, "0935");
      assert.equal(point.platform, "3");
      assert.equal(point.train_length, 8);
      fixture.db.close();
    });

    it("replaces, never merges, an update for another run date", async () => {
      const fixture = await createFixtureDb();
      dirs.push(fixture.dir);
      openOverlayWriter(fixture.db);
      insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
      applyKafkaMessage(
        fixture.db,
        ts("r1", calendarSsd(), { dep: { et: "09:30" }, plat: { "": "3" }, length: 8 }),
        meta(1),
      );
      applyKafkaMessage(fixture.db, ts("r1", "2026-11-03", { dep: { et: "09:40" } }), meta(2));
      assert.deepEqual(crewe(fixture.db), {
        forecast_dep: "0940",
        platform: null,
        platform_suppressed: 0,
        train_length: null,
        live_run_date: "261103",
      });
      fixture.db.close();
    });

    it("applies an update with no derivable run date, and its values carry none", async () => {
      const fixture = await createFixtureDb();
      dirs.push(fixture.dir);
      openOverlayWriter(fixture.db);
      insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
      applyKafkaMessage(fixture.db, ts("r-plain", calendarSsd(), { dep: { et: "09:30" } }), meta(1));
      applyKafkaMessage(fixture.db, ts("r-plain", null, { dep: { et: "09:45" } }), meta(2));
      const point = crewe(fixture.db);
      assert.equal(point.forecast_dep, "0945");
      assert.equal(point.live_run_date, null);
      const dates = fixture.db
        .prepare(`SELECT update_run_date FROM applied_updates ORDER BY id`)
        .all() as Array<{ update_run_date: string | null }>;
      assert.deepEqual(dates.map((row) => row.update_run_date), [CALENDAR_YYMMDD, null]);
      fixture.db.close();
    });

    it("takes the run date from the start of the rid when there is no ssd", async () => {
      const fixture = await createFixtureDb();
      dirs.push(fixture.dir);
      openOverlayWriter(fixture.db);
      insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
      applyKafkaMessage(fixture.db, ts("202611021234567", calendarSsd(), { dep: { et: "09:30" } }), meta(1));
      applyKafkaMessage(fixture.db, ts("202611021234567", null, { dep: { et: "09:31" } }), meta(2));
      assert.equal(crewe(fixture.db).live_run_date, "261102");
      fixture.db.close();
    });

    it("records a deactivation per run date without mutating the shared schedule", async () => {
      const fixture = await createFixtureDb();
      dirs.push(fixture.dir);
      openOverlayWriter(fixture.db);
      insertLmJourney(fixture.db, { serviceGuid: "guid-1", trainUid: "C16922" });
      applyKafkaMessage(
        fixture.db,
        { uR: { deactivated: { rid: "r1", uid: "C16922", ssd: calendarSsd() } } },
        meta(1),
      );
      const update = fixture.db
        .prepare(
          `SELECT update_type, update_run_date FROM applied_updates WHERE service_guid = 'guid-1'`,
        )
        .get() as { update_type: string; update_run_date: string };
      assert.deepEqual(update, { update_type: "deactivated", update_run_date: CALENDAR_YYMMDD });
      const journey = fixture.db
        .prepare(`SELECT status FROM journeys WHERE service_guid = 'guid-1'`)
        .get() as { status: string };
      assert.equal(journey.status, "published");
      fixture.db.close();
    });

    it("adds the run-date columns and index to an older file when the writer opens it, twice without error", async () => {
      const old = await createTempDb(OLD_SCHEMA_SQL);
      dirs.push(old.dir);
      assert.equal(columnsOf(old.db, "calling_points").includes("live_run_date"), false);
      openOverlayWriter(old.db);
      openOverlayWriter(old.db);
      assert.equal(columnsOf(old.db, "calling_points").includes("live_run_date"), true);
      assert.equal(columnsOf(old.db, "applied_updates").includes("update_run_date"), true);
      assert.equal(indexNames(old.db).includes("idx_applied_updates_guid_run"), true);
      old.db.close();
    });
  });
});
