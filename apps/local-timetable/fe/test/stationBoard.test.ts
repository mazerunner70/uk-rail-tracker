import assert from "node:assert/strict";
import { describe, it } from "node:test";
import type { BoardAnswer, BoardStopTimes, BoardTrain } from "../src/types.js";
import {
  BOARD_ROW_LIMIT,
  boardClockLabel,
  boardCrsForTrack,
  isUpcomingHhmm,
  projectStationBoard,
} from "../src/stationBoard.js";

function stop(partial: Partial<BoardStopTimes> = {}): BoardStopTimes {
  return {
    publicArr: null,
    publicDep: null,
    forecastArr: null,
    forecastDep: null,
    arr: null,
    dep: null,
    platform: null,
    platformSuppressed: false,
    trainLength: null,
    ...partial,
  };
}

function train(partial: Partial<BoardTrain> & Pick<BoardTrain, "originCrs" | "destCrs">): BoardTrain {
  return {
    serviceGuid: "g1",
    statusLabel: "on time",
    problem: false,
    delayMinutes: null,
    reachedCrs: null,
    nextCrs: null,
    boardTime: null,
    board: stop(),
    eventTags: [],
    ...partial,
  };
}

function answer(trains: BoardTrain[]): BoardAnswer {
  return { calendarDate: "261128", crs: "APS", trains };
}

describe("stationBoard projector", () => {
  it("formats board clock labels as HH:MM", () => {
    assert.equal(boardClockLabel("1745"), "17:45");
    assert.equal(boardClockLabel("17:45"), "17:45");
    assert.equal(boardClockLabel(null), "—");
  });

  it("projects upcoming departures with destination and On time", () => {
    const rows = projectStationBoard(
      answer([
        train({
          serviceGuid: "a",
          originCrs: "EUS",
          destCrs: "MKC",
          board: stop({ publicDep: "1800", platform: "2" }),
        }),
        train({
          serviceGuid: "b",
          originCrs: "TRI",
          destCrs: "EUS",
          board: stop({ publicDep: "1810", forecastDep: "1812", platform: "1" }),
        }),
        train({
          serviceGuid: "past",
          originCrs: "EUS",
          destCrs: "BHM",
          board: stop({ publicDep: "1700" }),
        }),
      ]),
      "departures",
      "1755",
    );
    assert.equal(rows.length, 2);
    assert.equal(rows[0]!.placeCrs, "MKC");
    assert.equal(rows[0]!.scheduledTimeLabel, "18:00");
    assert.equal(rows[0]!.expectedLabel, "On time");
    assert.equal(rows[0]!.platform, "2");
    assert.equal(rows[1]!.expectedLabel, "18:12");
  });

  it("projects arrivals using origin and arrival times", () => {
    const rows = projectStationBoard(
      answer([
        train({
          originCrs: "EUS",
          destCrs: "MKC",
          board: stop({ publicArr: "1805", publicDep: "1807" }),
        }),
      ]),
      "arrivals",
      "1800",
    );
    assert.equal(rows.length, 1);
    assert.equal(rows[0]!.placeCrs, "EUS");
    assert.equal(rows[0]!.scheduledTimeLabel, "18:05");
    assert.equal(rows[0]!.expectedLabel, "On time");
  });

  it("caps at BOARD_ROW_LIMIT", () => {
    const trains = Array.from({ length: 8 }, (_, i) =>
      train({
        serviceGuid: `g${i}`,
        originCrs: "EUS",
        destCrs: "MKC",
        board: stop({ publicDep: `18${String(i).padStart(2, "0")}` }),
      }),
    );
    const rows = projectStationBoard(answer(trains), "departures", "1750");
    assert.equal(rows.length, BOARD_ROW_LIMIT);
    assert.equal(rows[0]!.scheduledTimeLabel, "18:00");
    assert.equal(rows[3]!.scheduledTimeLabel, "18:03");
  });

  it("marks cancelled expected as Cancelled", () => {
    const rows = projectStationBoard(
      answer([
        train({
          originCrs: "EUS",
          destCrs: "MKC",
          statusLabel: "cancelled",
          problem: true,
          board: stop({ publicDep: "1815" }),
        }),
      ]),
      "departures",
      "1800",
    );
    assert.equal(rows[0]!.expectedLabel, "Cancelled");
  });

  it("suppresses platform when flagged", () => {
    const rows = projectStationBoard(
      answer([
        train({
          originCrs: "EUS",
          destCrs: "MKC",
          board: stop({ publicDep: "1815", platform: "4", platformSuppressed: true }),
        }),
      ]),
      "departures",
      "1800",
    );
    assert.equal(rows[0]!.platform, null);
  });

  it("isUpcomingHhmm wraps overnight", () => {
    assert.equal(isUpcomingHhmm("0010", "2350"), true);
    assert.equal(isUpcomingHhmm("2340", "2350"), false);
  });

  it("boardCrsForTrack prefers station, else next, else reached", () => {
    assert.equal(
      boardCrsForTrack({ track: { kind: "station", crs: "aps" } }),
      "APS",
    );
    assert.equal(
      boardCrsForTrack({
        track: { kind: "train", serviceGuid: "g" },
        nextCrs: "WFJ",
        reachedCrs: "APS",
      }),
      "WFJ",
    );
    assert.equal(
      boardCrsForTrack({
        track: { kind: "train", serviceGuid: "g" },
        nextCrs: null,
        reachedCrs: "APS",
      }),
      "APS",
    );
    assert.equal(
      boardCrsForTrack({ track: { kind: "train", serviceGuid: "g" } }),
      null,
    );
  });
});
