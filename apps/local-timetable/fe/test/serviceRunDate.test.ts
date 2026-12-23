import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { getCurrentService } from "../src/serviceRunDate.js";
import type { ServiceDetail } from "../src/types.js";

type Times = [dep: string | null, arr: string | null];

/** Answers "on time" for `runsOn` only. Any other date is a train that finished on another day. */
function apiFor(runsOn: string, times: Times[]) {
  const asked: (string | undefined)[] = [];
  return {
    asked,
    getService: async (serviceGuid: string, runDate?: string) => {
      asked.push(runDate);
      const data = {
        serviceGuid,
        statusLabel: runDate === runsOn ? "on time" : "deactivated",
        stops: times.map(([publicDep, publicArr]) => ({ publicDep, publicArr })),
      } as unknown as ServiceDetail;
      return { ok: true as const, data };
    },
  };
}

async function statusAt(api: ReturnType<typeof apiFor>, now: string): Promise<string> {
  const result = await getCurrentService(api, "g1", new Date(now));
  assert.equal(result.ok, true);
  return result.ok ? result.data.statusLabel : "";
}

describe("getCurrentService (SCRUM-79)", () => {
  it("shows today's status for a train that finished on an earlier day", async () => {
    const api = apiFor("261223", [["1607", null], [null, "1640"]]);
    assert.equal(await statusAt(api, "2026-12-23T15:44:00Z"), "on time");
    assert.deepEqual(api.asked, ["261223"]);
  });

  it("uses yesterday after midnight for a train that set off the evening before", async () => {
    const api = apiFor("261231", [["2350", null], [null, "0020"]]);
    assert.equal(await statusAt(api, "2027-01-01T00:10:00Z"), "on time");
    assert.deepEqual(api.asked, ["270101", "261231"]);
  });

  it("uses today after midnight for a train that sets off after midnight", async () => {
    const api = apiFor("261223", [["0015", null], ["0000", "0050"]]);
    assert.equal(await statusAt(api, "2026-12-23T00:10:00Z"), "on time");
    assert.deepEqual(api.asked, ["261223"]);
  });

  it("uses the London date in summer time", async () => {
    const api = apiFor("260702", [["0045", null], [null, "0110"]]);
    assert.equal(await statusAt(api, "2026-07-01T23:30:00Z"), "on time");
    assert.deepEqual(api.asked, ["260702"]);
  });
});
