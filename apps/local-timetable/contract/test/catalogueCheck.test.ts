import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  compareCatalogues,
  type CatalogueGeoEntry,
  type CatalogueStation,
} from "../src/catalogueCheck.js";

type MutableInput = {
  stations: CatalogueStation[];
  names: Record<string, string>;
  geo: CatalogueGeoEntry[];
};

function agreeing(): MutableInput {
  return {
    stations: [
      { crs: "AAA", name: "Alpha Town", lat: 51.5, lon: -0.1 },
      { crs: "BBB", name: "Beta Cross", lat: 52.25, lon: -1.5 },
      { crs: "CCC", name: "Gamma Road", lat: 53, lon: -2 },
    ],
    names: { AAA: "Alpha Town", BBB: "Beta Cross", CCC: "Gamma Road" },
    geo: [
      { crs: "AAA", lat: 51.5, lon: -0.1 },
      { crs: "BBB", lat: 52.25, lon: -1.5 },
      { crs: "CCC", lat: 53, lon: -2 },
    ],
  };
}

describe("compareCatalogues (C5)", () => {
  it("returns no disagreement when the three lists agree", () => {
    assert.deepEqual(compareCatalogues(agreeing()), []);
  });

  it("reports a code that is missing from one list", () => {
    const input = agreeing();
    delete input.names["CCC"];
    const result = compareCatalogues(input);
    assert.equal(result.length, 1);
    assert.equal(result[0]?.crs, "CCC");
    assert.equal(result[0]?.rule, "codes");
    assert.match(result[0]?.message ?? "", /missing from names/);
  });

  it("reports a name that differs after trimming", () => {
    const input = agreeing();
    input.names["BBB"] = "Beta Crossing";
    const result = compareCatalogues(input);
    assert.deepEqual(
      result.map((d) => [d.crs, d.rule]),
      [["BBB", "names"]],
    );
  });

  it("accepts a trailing-space name that matches after trimming", () => {
    const input = agreeing();
    input.names["AAA"] = "Alpha Town ";
    input.stations[1] = { crs: "BBB", name: " Beta Cross", lat: 52.25, lon: -1.5 };
    assert.deepEqual(compareCatalogues(input), []);
  });

  it("fails a difference in internal spacing", () => {
    const input = agreeing();
    input.names["CCC"] = "Gamma  Road";
    const result = compareCatalogues(input);
    assert.deepEqual(
      result.map((d) => [d.crs, d.rule]),
      [["CCC", "names"]],
    );
  });

  it("passes coordinates 0.0100 degrees apart in latitude and in longitude", () => {
    const input = agreeing();
    input.geo[0] = { crs: "AAA", lat: 51.51, lon: -0.11 };
    assert.deepEqual(compareCatalogues(input), []);
  });

  it("fails coordinates 0.0101 degrees apart, in either axis", () => {
    const lat = agreeing();
    lat.geo[0] = { crs: "AAA", lat: 51.5101, lon: -0.1 };
    const lon = agreeing();
    lon.geo[1] = { crs: "BBB", lat: 52.25, lon: -1.4899 };
    assert.deepEqual(
      compareCatalogues(lat).map((d) => [d.crs, d.rule]),
      [["AAA", "coordinates"]],
    );
    assert.deepEqual(
      compareCatalogues(lon).map((d) => [d.crs, d.rule]),
      [["BBB", "coordinates"]],
    );
  });

  it("allows a BUU coordinate error but still fails a BUU name or code mismatch", () => {
    const base = agreeing();
    base.stations.push({ crs: "BUU", name: "Burnham-on-Crouch", lat: 51.6, lon: 0.8 });
    base.names["BUU"] = "Burnham-on-Crouch";
    base.geo.push({ crs: "BUU", lat: 51.84, lon: 2.31 });
    assert.deepEqual(compareCatalogues(base), [], "coordinate error alone is allowed");

    const badName = structuredClone(base);
    badName.names["BUU"] = "Burnham on Crouch";
    assert.deepEqual(
      compareCatalogues(badName).map((d) => [d.crs, d.rule]),
      [["BUU", "names"]],
    );

    const badCode = structuredClone(base);
    badCode.geo = badCode.geo.filter((g) => g.crs !== "BUU");
    assert.deepEqual(
      compareCatalogues(badCode).map((d) => [d.crs, d.rule]),
      [["BUU", "codes"]],
    );
  });
});
