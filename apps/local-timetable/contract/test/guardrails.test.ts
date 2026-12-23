import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(here, "..", "..", "..", "..");
const CONTRACT_FILE = "apps/local-timetable/contract/board/reasons.json";

function readRepoFile(...parts: string[]): string {
  return readFileSync(path.join(repoRoot, ...parts), "utf8");
}

/** The CI jobs that a change to one file needs, as `.github/scripts/ci-changes.sh` decides. */
function jobsNeededBy(file: string): string[] {
  const script = path.join(repoRoot, ".github", "scripts", "ci-changes.sh");
  const run = spawnSync("bash", [script], { input: `${file}\n`, encoding: "utf8" });
  assert.equal(run.status, 0, run.stderr);
  return run.stdout
    .split("\n")
    .filter((line) => line.endsWith("=true"))
    .map((line) => line.replace("=true", ""));
}

describe("repository guardrails (U1)", () => {
  it("a contract change runs the server, web, contract and Android checks", () => {
    assert.deepEqual(jobsNeededBy(CONTRACT_FILE), ["server", "web", "contract", "android"]);
  });

  it("CI runs the catalogue check, also when stations.xml changes", () => {
    const workflow = readRepoFile(".github", "workflows", "local-timetable-ci.yml");
    assert.match(workflow, /run: pnpm check:catalogue\s*$/m);
    assert.ok(jobsNeededBy("stations.xml").includes("contract"));
  });

  it(".editorconfig exists at the repository root", () => {
    assert.ok(existsSync(path.join(repoRoot, ".editorconfig")));
  });
});
