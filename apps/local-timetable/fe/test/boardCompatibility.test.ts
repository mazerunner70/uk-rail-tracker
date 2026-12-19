import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, it } from "node:test";
import { loadBoardFixture } from "../../contract/src/boardFixture.js";
import { projectStationBoard } from "../src/stationBoard.js";
import type { BoardAnswer, BoardTrain, ServiceDetail } from "../src/types.js";

const BOARD_DIR = fileURLToPath(new URL("../../contract/board", import.meta.url));
const GOLDEN_DIR = fileURLToPath(new URL("../../contract/board/golden", import.meta.url));

function loadFixture() {
  const result = loadBoardFixture(BOARD_DIR);
  if (!result.ok) {
    assert.fail(result.errors.join("\n"));
  }
  return result;
}

function goldenBody(name: string): unknown {
  const golden = loadFixture().golden.find((entry) => entry.name === name);
  if (!golden) assert.fail(`golden ${name} is missing`);
  return JSON.parse(JSON.stringify(golden.body)) as unknown;
}

function asBoardAnswer(body: unknown): BoardAnswer {
  return body as BoardAnswer;
}

function omitAdditives(answer: BoardAnswer): BoardAnswer {
  const { serviceDate: _serviceDate, cutover: _cutover, ...rest } = answer;
  return {
    ...rest,
    trains: answer.trains.map((train) => {
      const { runDate: _runDate, ...row } = train;
      return row;
    }),
  };
}

describe("board compatibility", () => {
  it("casts the C2 golden board-legacy-200 body and projects it", () => {
    const answer = asBoardAnswer(goldenBody("board-legacy-200"));
    assert.equal(answer.calendarDate, "261214");
    assert.equal(answer.serviceDate, "261214");
    assert.equal(answer.cutover, "0400");
    assert.equal(answer.trains[0]?.runDate, "261214");
    assert.equal(answer.trains[0]?.trainUid, "U-A");
    const rows = projectStationBoard(answer, "departures", "0700");
    assert.equal(rows.length, 1);
    assert.equal(rows[0]?.scheduledTimeLabel, "08:05");
    assert.equal(rows[0]?.placeCrs, "WVH");
  });

  it("still casts and projects an older body that omits C2 additives", () => {
    const older = omitAdditives(asBoardAnswer(goldenBody("board-legacy-200")));
    assert.equal(older.serviceDate, undefined);
    assert.equal(older.cutover, undefined);
    assert.equal(older.trains[0]?.runDate, undefined);
    const rows = projectStationBoard(older, "departures", "0700");
    assert.equal(rows.length, 1);
    assert.equal(rows[0]?.placeCrs, "WVH");
  });

  it("keeps an extra unknown key from failing decode or projection", () => {
    const body = goldenBody("board-legacy-200") as Record<string, unknown>;
    body["unknownExtra"] = "survives";
    const answer = asBoardAnswer(JSON.parse(JSON.stringify(body)) as unknown);
    assert.equal((answer as BoardAnswer & { unknownExtra?: string }).unknownExtra, "survives");
    const rows = projectStationBoard(answer, "departures", "0700");
    assert.equal(rows.length, 1);
  });

  it("reads service-200 as ServiceDetail when a pass-through is omitted from stops", () => {
    const detail = goldenBody("service-200") as ServiceDetail;
    assert.equal(detail.serviceGuid, "g-a");
    assert.equal(detail.stops.length, 3);
    assert.deepEqual(
      detail.stops.map((stop) => stop.crs),
      ["BHM", "SOL", "WVH"],
    );
    assert.equal(
      detail.stops.every((stop) => typeof stop.publicDep === "string" || stop.publicDep === null),
      true,
    );
  });

  it("round-trips the golden file through JSON.parse the way the client decodes", () => {
    const raw = readFileSync(`${GOLDEN_DIR}/board-legacy-200.json`, "utf8");
    const parsed = JSON.parse(raw) as { body: BoardAnswer };
    const train: BoardTrain = parsed.body.trains[0]!;
    assert.equal(train.serviceGuid, "g-a");
    assert.equal(train.runDate, "261214");
  });
});
