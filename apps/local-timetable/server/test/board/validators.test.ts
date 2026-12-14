import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { toErrorBody, validateBoardParams, validateServiceParams } from "../../src/board/validators.js";

const board = (query: string, cutover = "0400") =>
  validateBoardParams(new URLSearchParams(query), cutover);
const service = (query: string) => validateServiceParams(new URLSearchParams(query));

function badBoard(query: string): void {
  const result = board(query);
  assert.equal(result.ok, false, `${query} should be rejected`);
}

describe("board mode choice (BR2.1)", () => {
  it("is legacy with none of mode, after, before, limit", () => {
    assert.deepEqual(board("crs=SOL"), { ok: true, params: { kind: "legacy", crs: "SOL" } });
  });
  it("keeps toCrs alone legacy, with an empty toCrs absent and no new validation", () => {
    assert.deepEqual(board("crs=SOL&toCrs=WVH"), { ok: true, params: { kind: "legacy", crs: "SOL", toCrs: "WVH" } });
    assert.deepEqual(board("crs=SOL&toCrs="), { ok: true, params: { kind: "legacy", crs: "SOL" } });
    assert.deepEqual(board("crs=sol&toCrs=x"), { ok: true, params: { kind: "legacy", crs: "sol", toCrs: "x" } });
  });
  it("trims crs and rejects a missing or blank one in legacy mode", () => {
    assert.deepEqual(board("crs=%20SOL%20"), { ok: true, params: { kind: "legacy", crs: "SOL" } });
    assert.deepEqual(board(""), { ok: false, error: "crs required" });
    assert.deepEqual(board("crs=%20"), { ok: false, error: "crs required" });
  });
  for (const name of ["mode", "after", "before", "limit"]) {
    it(`is service-day mode when ${name} is present, even empty`, () => {
      const result = board(`crs=SOL&${name}=`);
      assert.equal(result.ok, false, "an empty value is invalid, so it must be a 400, not legacy");
    });
  }
});

describe("board parameters in service-day mode (BR2.2 to BR2.6)", () => {
  it("accepts a full valid request", () => {
    assert.deepEqual(board("crs=SOL&toCrs=WVH&mode=arrivals&after=0700&before=0800&limit=10"), {
      ok: true,
      params: { kind: "serviceDay", crs: "SOL", toCrs: "WVH", mode: "arrivals", after: "0700", before: "0800", limit: 10 },
    });
  });
  it("accepts only the mode present", () => {
    assert.deepEqual(board("crs=SOL&mode=departures"), { ok: true, params: { kind: "serviceDay", crs: "SOL", mode: "departures" } });
  });
  it("takes the first value of a repeated parameter", () => {
    assert.deepEqual(board("crs=SOL&crs=BAD&mode=departures&mode=bad"), {
      ok: true,
      params: { kind: "serviceDay", crs: "SOL", mode: "departures" },
    });
  });
  it("treats an empty toCrs as absent", () => {
    assert.deepEqual(board("crs=SOL&mode=departures&toCrs="), { ok: true, params: { kind: "serviceDay", crs: "SOL", mode: "departures" } });
  });
  const rejected = [
    "mode=departures",
    "crs=&mode=departures",
    "crs=sol&mode=departures",
    "crs=SO&mode=departures",
    "crs=SOLL&mode=departures",
    "crs=S0L&mode=departures",
    "crs=SOL&mode=departures&toCrs=sol",
    "crs=SOL&mode=departures&toCrs=SOL",
    "crs=SOL&mode=departures&toCrs=AB",
    "crs=SOL&mode=Departures",
    "crs=SOL&mode=",
    "crs=SOL&mode=both",
    "crs=SOL&after=2460",
    "crs=SOL&after=24:00",
    "crs=SOL&after=abc",
    "crs=SOL&after=",
    "crs=SOL&after=700",
    "crs=SOL&after=07000",
    "crs=SOL&before=2400",
    "crs=SOL&before=0760",
    "crs=SOL&before=",
    "crs=SOL&after=0800&before=0700",
    "crs=SOL&limit=0",
    "crs=SOL&limit=-1",
    "crs=SOL&limit=1.5",
    "crs=SOL&limit=%2B5",
    "crs=SOL&limit=007",
    "crs=SOL&limit=abc",
    "crs=SOL&limit=",
    "crs=SOL&limit=1000000000",
    "crs=SOL&limit=1e3",
    "crs=SOL&limit=%2010",
  ];
  for (const query of rejected) {
    it(`rejects ${query}`, () => badBoard(query));
  }
  it("accepts limit at its bounds, and a value above the ceiling", () => {
    assert.deepEqual(board("crs=SOL&limit=1"), { ok: true, params: { kind: "serviceDay", crs: "SOL", limit: 1 } });
    assert.deepEqual(board("crs=SOL&limit=999999999"), { ok: true, params: { kind: "serviceDay", crs: "SOL", limit: 999_999_999 } });
    assert.deepEqual(board("crs=SOL&limit=500"), { ok: true, params: { kind: "serviceDay", crs: "SOL", limit: 500 } });
  });
  it("compares after and before as keys, not as text", () => {
    assert.equal(board("crs=SOL&after=2330&before=0030").ok, true, "0030 sorts after 2330 on a 0400 service day");
    assert.equal(board("crs=SOL&after=0030&before=2330").ok, false);
    assert.equal(board("crs=SOL&after=0700&before=0700").ok, true, "equal keys are an empty window");
  });
  it("treats before equal to the cutover as the end of the day", () => {
    assert.equal(board("crs=SOL&after=2000&before=0400").ok, true);
    assert.equal(board("crs=SOL&after=0400&before=0400").ok, true);
    assert.equal(board("crs=SOL&after=0300&before=0400").ok, true, "after 0300 is key 1439, before the end key 1440");
  });
  it("uses the cutover it is given", () => {
    assert.equal(board("crs=SOL&after=0500&before=0600", "0530").ok, false);
    assert.equal(board("crs=SOL&after=0600&before=0500", "0530").ok, true);
  });
  it("never echoes the request in the error text", () => {
    const hostile = "<script>'; DROP TABLE x;--";
    const result = validateBoardParams(new URLSearchParams({ crs: hostile, mode: "departures" }), "0400");
    assert.equal(result.ok, false);
    if (!result.ok) assert.equal(result.error.includes("script"), false);
  });
});

describe("/service parameters (BR7.1)", () => {
  it("needs a non-empty guid", () => {
    assert.deepEqual(service(""), { ok: false, error: "guid required" });
    assert.deepEqual(service("guid=%20"), { ok: false, error: "guid required" });
  });
  it("accepts a guid alone, and with a six-digit runDate", () => {
    assert.deepEqual(service("guid=g-1"), { ok: true, params: { guid: "g-1" } });
    assert.deepEqual(service("guid=g-1&runDate=261214"), { ok: true, params: { guid: "g-1", runDate: "261214" } });
  });
  for (const bad of ["", "26121", "2612145", "abcdef", "26-12-14", "%2026121"]) {
    it(`rejects runDate=${JSON.stringify(bad)}`, () => {
      assert.equal(service(`guid=g-1&runDate=${bad}`).ok, false);
    });
  }
});

describe("error body (BR2.10)", () => {
  it("is { error }", () => assert.deepEqual(toErrorBody("x"), { error: "x" }));
});
