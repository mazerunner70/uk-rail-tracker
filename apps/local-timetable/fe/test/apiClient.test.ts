import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { fileURLToPath } from "node:url";
import { loadBoardFixture } from "../../contract/src/boardFixture.js";
import { createApiClient } from "../src/apiClient.js";
import type { BoardAnswer } from "../src/types.js";

const BOARD_DIR = fileURLToPath(new URL("../../contract/board", import.meta.url));

function boardQuery(url: string): URLSearchParams {
  return new URL(url).searchParams;
}

function assertLegacyBoardParams(url: string): void {
  const params = boardQuery(url);
  assert.equal(params.has("mode"), false);
  assert.equal(params.has("after"), false);
  assert.equal(params.has("before"), false);
  assert.equal(params.has("limit"), false);
}

describe("apiClient", () => {
  it("maps 503 train failure on network", async () => {
    const fetchFn = async () =>
      new Response(JSON.stringify({ reason: "missing" }), {
        status: 503,
        headers: { "Content-Type": "application/json" },
      });
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getNetwork();
    assert.equal(result.ok, false);
    if (!result.ok) {
      assert.equal(result.kind, "train-failure");
      assert.equal(result.reason, "missing");
    }
  });

  it("returns comms on fetch throw", async () => {
    const fetchFn = async () => {
      throw new Error("offline");
    };
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getLoadProgress();
    assert.equal(result.ok, false);
    if (!result.ok) assert.equal(result.kind, "comms");
  });

  it("parses successful load progress", async () => {
    const fetchFn = async () =>
      new Response(JSON.stringify({ state: "running", sentence: "Working", howFar: "10" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getLoadProgress();
    assert.equal(result.ok, true);
    if (result.ok) assert.equal(result.data.state, "running");
  });

  it("parses the timetable date on load progress", async () => {
    const fetchFn = async () =>
      new Response(
        JSON.stringify({
          state: "succeeded",
          sentence: "The timetable is loaded.",
          howFar: "100",
          timetableDate: "20261222",
        }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      );
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getLoadProgress();
    assert.equal(result.ok, true);
    if (result.ok) assert.equal(result.data.timetableDate, "20261222");
  });

  it("maps 503 train failure on board", async () => {
    const fetchFn = async () =>
      new Response(JSON.stringify({ reason: "missing" }), {
        status: 503,
        headers: { "Content-Type": "application/json" },
      });
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getBoard("CRE");
    assert.equal(result.ok, false);
    if (!result.ok) {
      assert.equal(result.kind, "train-failure");
      assert.equal(result.reason, "missing");
    }
  });

  it("requests service with guid and run date", async () => {
    let seenUrl = "";
    const fetchFn = async (input: RequestInfo | URL) => {
      seenUrl = String(input);
      return new Response("{}", { status: 200 });
    };
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    await api.getService("g1", "261223");
    assert.equal(seenUrl, "http://example/service?guid=g1&runDate=261223");
  });

  it("requests board with crs and optional toCrs", async () => {
    let seenUrl = "";
    const fetchFn = async (input: RequestInfo | URL) => {
      seenUrl = String(input);
      return new Response(
        JSON.stringify({
          calendarDate: "261102",
          crs: "CRE",
          toCrs: "BHM",
          trains: [],
        }),
        {
          status: 200,
          headers: { "Content-Type": "application/json" },
        },
      );
    };
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getBoard("CRE", "BHM");
    assert.equal(result.ok, true);
    assert.equal(seenUrl, "http://example/board?crs=CRE&toCrs=BHM");
    assertLegacyBoardParams(seenUrl);
  });

  it("requests board with only crs when toCrs is omitted", async () => {
    let seenUrl = "";
    const fetchFn = async (input: RequestInfo | URL) => {
      seenUrl = String(input);
      return new Response(
        JSON.stringify({
          calendarDate: "261102",
          crs: "CRE",
          trains: [],
        }),
        {
          status: 200,
          headers: { "Content-Type": "application/json" },
        },
      );
    };
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getBoard("CRE");
    assert.equal(result.ok, true);
    assert.equal(seenUrl, "http://example/board?crs=CRE");
    assert.deepEqual([...boardQuery(seenUrl).keys()], ["crs"]);
    assertLegacyBoardParams(seenUrl);
  });

  it("accepts a C2 additive 200 board body", async () => {
    const fixture = loadBoardFixture(BOARD_DIR);
    if (!fixture.ok) assert.fail(fixture.errors.join("\n"));
    const golden = fixture.golden.find((entry) => entry.name === "board-legacy-200");
    if (!golden) assert.fail("board-legacy-200 golden is missing");
    const fetchFn = async () =>
      new Response(JSON.stringify(golden.body), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    const api = createApiClient("http://example", fetchFn as typeof fetch);
    const result = await api.getBoard("SOL");
    assert.equal(result.ok, true);
    if (!result.ok) return;
    const answer = result.data as BoardAnswer;
    assert.equal(answer.serviceDate, "261214");
    assert.equal(answer.cutover, "0400");
    assert.equal(answer.trains[0]?.runDate, "261214");
    assert.equal(answer.trains[0]?.trainUid, "U-A");
  });

  it("prefixes paths with baseUrl and sends Bearer token", async () => {
    let seenUrl = "";
    let seenAuth = "";
    const fetchFn = async (input: RequestInfo | URL, init?: RequestInit) => {
      seenUrl = String(input);
      const headers = new Headers(init?.headers);
      seenAuth = headers.get("Authorization") ?? "";
      return new Response(JSON.stringify({ state: "idle", sentence: "", howFar: "" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    };
    const api = createApiClient("/api", {
      fetchFn: fetchFn as typeof fetch,
      getAccessToken: async () => "id.token.value",
    });
    await api.getLoadProgress();
    assert.equal(seenUrl, "/api/load");
    assert.equal(seenAuth, "Bearer id.token.value");
  });
});
