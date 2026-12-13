import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import path from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const packageDir = path.resolve(here, "..");
const fixtures = path.join(here, "fixtures", "catalogue");

function run(args: string[]): { status: number | null; stdout: string; stderr: string } {
  const r = spawnSync(
    process.execPath,
    ["--import", "tsx", path.join(packageDir, "src", "checkCatalogue.ts"), ...args],
    { cwd: packageDir, encoding: "utf8" },
  );
  return { status: r.status, stdout: r.stdout, stderr: r.stderr };
}

function lines(text: string): string[] {
  return text.split("\n").filter((l) => l.length > 0);
}

describe("check:catalogue command line (C5)", () => {
  it("exits 0 when the synthetic lists agree", () => {
    const r = run([
      "--stations", path.join(fixtures, "agree", "stations.json"),
      "--names", path.join(fixtures, "agree", "names.ts"),
      "--geo", path.join(fixtures, "agree", "geo.json"),
    ]);
    assert.equal(r.status, 0, r.stdout + r.stderr);
    assert.match(r.stdout, /catalogue agrees: 3 stations/);
  });

  it("exits 1 with exactly one line per disagreement", () => {
    const r = run([
      "--stations", path.join(fixtures, "agree", "stations.json"),
      "--names", path.join(fixtures, "disagree", "names.ts"),
      "--geo", path.join(fixtures, "disagree", "geo.json"),
    ]);
    assert.equal(r.status, 1, r.stdout + r.stderr);
    const out = lines(r.stdout);
    assert.equal(out.length, 3, r.stdout);
    assert.ok(out.some((l) => l.startsWith("AAA [coordinates]")));
    assert.ok(out.some((l) => l.startsWith("BBB [names]")));
    assert.ok(out.some((l) => l.startsWith("CCC [codes]")));
  });

  it("exits non-zero with a clear line when an input file is missing", () => {
    const r = run([
      "--stations", path.join(fixtures, "agree", "no-such-stations.json"),
      "--names", path.join(fixtures, "agree", "names.ts"),
      "--geo", path.join(fixtures, "agree", "geo.json"),
    ]);
    assert.notEqual(r.status, 0);
    const err = lines(r.stderr);
    assert.equal(err.length, 1, r.stderr);
    assert.match(err[0] ?? "", /^check:catalogue: cannot read the stations file .*no-such-stations\.json/);
  });
});
