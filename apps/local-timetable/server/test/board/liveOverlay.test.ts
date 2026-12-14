import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  checkLive,
  deactivatedOn,
  eventTagsFor,
  liveApplies,
  platformShows,
  serviceDelayMinutes,
  serviceStatus,
  type StoredLive,
} from "../../src/board/liveOverlay.js";

const stored = (liveRunDate: string | null, platform: string | null = "3"): StoredLive => ({
  forecastArr: "0810",
  forecastDep: "0812",
  platform,
  platformSuppressed: true,
  trainLength: 4,
  liveRunDate,
});

describe("run-date check (BR5.4)", () => {
  it("shows every live value when the recorded date is the row's date", () => {
    assert.deepEqual(checkLive(stored("261214"), "261214", true), {
      forecastArr: "0810",
      forecastDep: "0812",
      platform: "3",
      platformSuppressed: true,
      trainLength: 4,
    });
  });
  it("shows scheduled values only when recorded for another date", () => {
    assert.deepEqual(checkLive(stored("261215"), "261214", true), {
      forecastArr: null,
      forecastDep: null,
      platform: null,
      platformSuppressed: false,
      trainLength: null,
    });
  });
  it("keeps the schedule's own platform of a stop never updated, and hides its forecasts", () => {
    const out = checkLive(stored(null), "261214", true);
    assert.equal(out.platform, "3");
    assert.equal(out.forecastDep, null);
    assert.equal(out.trainLength, null);
    assert.equal(out.platformSuppressed, false);
  });
  it("shows scheduled values only on a file without the run-date columns (BR5.7)", () => {
    const out = checkLive(stored(null), "261214", false);
    assert.deepEqual(out, {
      forecastArr: null,
      forecastDep: null,
      platform: null,
      platformSuppressed: false,
      trainLength: null,
    });
  });
  it("applies no filter when there is no run date (/service without runDate, BR7.3)", () => {
    assert.equal(checkLive(stored("261215"), null, false).forecastDep, "0812");
    assert.equal(checkLive(stored(null), null, false).platform, "3");
    assert.equal(liveApplies("261215", null), true);
    assert.equal(platformShows("261215", null, false), true);
  });
});

describe("service delay and status (BR5.6)", () => {
  const call = (
    publicArr: string | null,
    publicDep: string | null,
    forecastArr: string | null,
    forecastDep: string | null,
  ) => ({ publicArr, publicDep, forecastArr, forecastDep });

  it("is null with no forecast", () => {
    assert.equal(serviceDelayMinutes([call("0800", "0801", null, null)]), null);
  });
  it("is null when every forecast equals its public time", () => {
    assert.equal(serviceDelayMinutes([call("0800", "0801", "0800", "0801")]), null);
  });
  it("is the largest lateness over every call", () => {
    assert.equal(
      serviceDelayMinutes([call(null, "0800", null, "0805"), call("0830", "0831", "0840", "0841")]),
      10,
    );
  });
  it("can be negative for an early train", () => {
    assert.equal(serviceDelayMinutes([call("0800", null, "0757", null)]), -3);
  });
  it("takes the short way round midnight", () => {
    assert.equal(serviceDelayMinutes([call("2358", null, "0008", null)]), 10);
  });
  it("derives the label", () => {
    assert.deepEqual(serviceStatus(true, true, 4), { statusLabel: "cancelled", problem: true });
    assert.deepEqual(serviceStatus(false, true, 4), { statusLabel: "deactivated", problem: true });
    assert.deepEqual(serviceStatus(false, false, 4), { statusLabel: "delayed", problem: true });
    assert.deepEqual(serviceStatus(false, false, -2), { statusLabel: "delayed", problem: true });
    assert.deepEqual(serviceStatus(false, false, null), { statusLabel: "on time", problem: false });
  });
});

describe("deactivation and tags per run date (BR5.3, BR5.5)", () => {
  const updates = [
    { updateType: "deactivated", updateRunDate: "261214", eventTags: "[]" },
    { updateType: "TS", updateRunDate: "261214", eventTags: JSON.stringify(["late-departure", "platform-change"]) },
    { updateType: "TS", updateRunDate: "261215", eventTags: JSON.stringify(["late-departure", "cancelled"]) },
    { updateType: "TS", updateRunDate: null, eventTags: JSON.stringify(["no-date"]) },
    { updateType: "TS", updateRunDate: "261214", eventTags: "not json" },
    { updateType: "TS", updateRunDate: "261214", eventTags: JSON.stringify(["platform-change", "late-departure"]) },
  ];
  it("deactivates only the run date it was recorded for", () => {
    assert.equal(deactivatedOn(updates, "261214"), true);
    assert.equal(deactivatedOn(updates, "261215"), false);
  });
  it("lists the tags of one run date once each, in order of first appearance", () => {
    assert.deepEqual(eventTagsFor(updates, "261214"), ["late-departure", "platform-change"]);
    assert.deepEqual(eventTagsFor(updates, "261215"), ["late-departure", "cancelled"]);
  });
  it("lists every tag when there is no run date", () => {
    assert.deepEqual(eventTagsFor(updates, null), [
      "late-departure",
      "platform-change",
      "cancelled",
      "no-date",
    ]);
  });
  it("shows no tag and no deactivation for an update with no run date", () => {
    assert.deepEqual(eventTagsFor([updates[3]!], "261214"), []);
    assert.equal(deactivatedOn([{ updateType: "deactivated", updateRunDate: null, eventTags: null }], "261214"), false);
  });
});
