import assert from "node:assert/strict";
import { existsSync } from "node:fs";
import { request as httpRequest } from "node:http";
import { describe, it } from "node:test";
import { createTimetableHttpServer } from "../../src/httpServer.js";
import { networkSchematicPath } from "../../src/networkSchematicFile.js";
import {
  CALENDAR_YYMMDD,
  createFixtureDb,
  insertLmJourney,
} from "./helpers.js";

async function request(
  port: number,
  method: string,
  path: string,
  body?: unknown,
): Promise<{ status: number; json: unknown }> {
  const payload = body === undefined ? undefined : JSON.stringify(body);
  return new Promise((resolve, reject) => {
    const req = httpRequest(
      {
        hostname: "127.0.0.1",
        port,
        path,
        method,
        headers: payload
          ? {
              "Content-Type": "application/json",
              "Content-Length": Buffer.byteLength(payload),
            }
          : {},
      },
      (res) => {
        const chunks: Buffer[] = [];
        res.on("data", (chunk) => chunks.push(chunk as Buffer));
        res.on("end", () => {
          const text = Buffer.concat(chunks).toString("utf8");
          resolve({
            status: res.statusCode ?? 0,
            json: text ? JSON.parse(text) : null,
          });
        });
      },
    );
    req.on("error", reject);
    if (payload) {
      req.write(payload);
    }
    req.end();
  });
}

describe("httpServer", () => {
  it("returns 503 when the timetable file is missing", async () => {
    const server = createTimetableHttpServer({
      sqlitePath: "/tmp/no-such-timetable-for-http.sqlite",
      load: {
        startLoad: () => ({ state: "idle", sentence: "idle" }),
        getLoadProgress: () => ({ state: "idle", sentence: "idle" }),
      },
    });
    await new Promise<void>((resolve) => server.listen(0, resolve));
    const address = server.address();
    if (!address || typeof address === "string") {
      throw new Error("no port");
    }
    const response = await request(address.port, "GET", "/network");
    const map = await request(address.port, "GET", "/network-map");
    const board = await request(address.port, "GET", "/board?crs=CRE");
    server.close();
    assert.equal(response.status, 503);
    assert.deepEqual(response.json, { reason: "missing" });
    assert.equal(map.status, 503);
    assert.deepEqual(map.json, { reason: "missing" });
    assert.equal(board.status, 503);
    assert.deepEqual(board.json, { reason: "missing" });
  });

  it("returns network JSON for a fixture database", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const server = createTimetableHttpServer({
      sqlitePath,
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
      load: {
        startLoad: () => ({ state: "idle", sentence: "idle" }),
        getLoadProgress: () => ({ state: "idle", sentence: "idle" }),
      },
    });
    await new Promise<void>((resolve) => server.listen(0, resolve));
    const address = server.address();
    if (!address || typeof address === "string") {
      throw new Error("no port");
    }
    const response = await request(address.port, "GET", "/network");
    server.close();
    assert.equal(response.status, 200);
    const json = response.json as { trains: unknown[] };
    assert.equal(json.trains.length, 1);
  });

  it("returns board JSON for a fixture CRS", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.close();
    const server = createTimetableHttpServer({
      sqlitePath,
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
      load: {
        startLoad: () => ({ state: "idle", sentence: "idle" }),
        getLoadProgress: () => ({ state: "idle", sentence: "idle" }),
      },
    });
    await new Promise<void>((resolve) => server.listen(0, resolve));
    const address = server.address();
    if (!address || typeof address === "string") {
      throw new Error("no port");
    }
    const missing = await request(address.port, "GET", "/board");
    const response = await request(address.port, "GET", "/board?crs=CRE");
    const filtered = await request(
      address.port,
      "GET",
      "/board?crs=CRE&toCrs=BHM",
    );
    server.close();
    assert.equal(missing.status, 400);
    assert.equal(response.status, 200);
    const json = response.json as {
      crs: string;
      trains: Array<{ serviceGuid: string | null; boardTime: string | null }>;
    };
    assert.equal(json.crs, "CRE");
    assert.equal(json.trains.length, 1);
    assert.equal(json.trains[0]?.serviceGuid, "lm-guid-1");
    assert.equal(json.trains[0]?.boardTime, "0925");
    assert.equal(filtered.status, 200);
    const filteredJson = filtered.json as { toCrs?: string; trains: unknown[] };
    assert.equal(filteredJson.toCrs, "BHM");
    assert.equal(filteredJson.trains.length, 1);
  });

  it("returns service detail for a fixture guid", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.prepare(
      `UPDATE calling_points SET platform = '2', train_length = 5
       WHERE service_guid = 'lm-guid-1' AND crs = 'CRE'`,
    ).run();
    db.close();
    const server = createTimetableHttpServer({
      sqlitePath,
      clock: {
        calendarYyymmdd: () => CALENDAR_YYMMDD,
        nowHhmm: () => "1000",
      },
      load: {
        startLoad: () => ({ state: "idle", sentence: "idle" }),
        getLoadProgress: () => ({ state: "idle", sentence: "idle" }),
      },
    });
    await new Promise<void>((resolve) => server.listen(0, resolve));
    const address = server.address();
    if (!address || typeof address === "string") {
      throw new Error("no port");
    }
    const missing = await request(address.port, "GET", "/service");
    const response = await request(
      address.port,
      "GET",
      "/service?guid=lm-guid-1",
    );
    const absent = await request(
      address.port,
      "GET",
      "/service?guid=does-not-exist",
    );
    server.close();
    assert.equal(missing.status, 400);
    assert.equal(response.status, 200);
    const json = response.json as {
      serviceGuid: string;
      stops: Array<{ platform: string | null; trainLength: number | null }>;
      trainLength: number | null;
    };
    assert.equal(json.serviceGuid, "lm-guid-1");
    assert.equal(json.stops[0]?.platform, "2");
    assert.equal(json.trainLength, 5);
    assert.equal(absent.status, 404);
  });

  it("returns the timetable date on load progress", async () => {
    const server = createTimetableHttpServer({
      sqlitePath: "/tmp/no-such-timetable-for-http.sqlite",
      load: {
        startLoad: () => ({
          state: "running",
          sentence: "Reading the MCA.",
          timetableDate: "20261222",
        }),
        getLoadProgress: () => ({
          state: "succeeded",
          sentence: "The timetable is loaded.",
          howFar: "100",
          timetableDate: "20261222",
        }),
      },
    });
    await new Promise<void>((resolve) => server.listen(0, resolve));
    const address = server.address();
    if (!address || typeof address === "string") {
      throw new Error("no port");
    }
    const response = await request(address.port, "GET", "/load");
    server.close();
    assert.equal(response.status, 200);
    assert.deepEqual(response.json, {
      state: "succeeded",
      sentence: "The timetable is loaded.",
      howFar: "100",
      timetableDate: "20261222",
    });
  });

  it("returns 503 for network-map when the schematic file is missing", async () => {
    const { sqlitePath, db } = await createFixtureDb();
    insertLmJourney(db);
    db.prepare("INSERT INTO feed_meta (key, value) VALUES ('load_day', '20261027')").run();
    db.prepare("INSERT INTO feed_meta (key, value) VALUES ('hd_sequence', '004')").run();
    db.close();
    assert.equal(existsSync(networkSchematicPath(sqlitePath)), false);
    const server = createTimetableHttpServer({ sqlitePath });
    await new Promise<void>((resolve) => server.listen(0, resolve));
    const address = server.address();
    if (!address || typeof address === "string") {
      throw new Error("no port");
    }
    const response = await request(address.port, "GET", "/network-map");
    server.close();
    assert.equal(response.status, 503);
    assert.deepEqual(response.json, { reason: "missing" });
  });
});
