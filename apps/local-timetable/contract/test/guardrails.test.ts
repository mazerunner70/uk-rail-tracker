import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(here, "..", "..", "..", "..");
const CONTRACT_PATH = "apps/local-timetable/contract/**";

function readRepoFile(...parts: string[]): string {
  return readFileSync(path.join(repoRoot, ...parts), "utf8");
}

/** The `paths:` entries under one trigger (`push` or `pull_request`) of a workflow file. */
function triggerPaths(workflow: string, trigger: "push" | "pull_request"): string[] {
  const lines = workflow.split("\n");
  const start = lines.findIndex((l) => l === `  ${trigger}:`);
  assert.notEqual(start, -1, `trigger ${trigger} not found`);
  const out: string[] = [];
  for (const line of lines.slice(start + 1)) {
    if (/^ {2}\S/.test(line) || /^\S/.test(line)) break; // the next trigger or the next top-level key
    const m = /^\s+-\s+"([^"]+)"\s*$/.exec(line);
    if (m?.[1]) out.push(m[1]);
  }
  return out;
}

describe("repository guardrails (U1)", () => {
  it("the Android workflow runs when the contract folder changes, on push and on pull request", () => {
    const workflow = readRepoFile(".github", "workflows", "local-timetable-android.yml");
    assert.ok(triggerPaths(workflow, "push").includes(CONTRACT_PATH), "push paths");
    assert.ok(triggerPaths(workflow, "pull_request").includes(CONTRACT_PATH), "pull_request paths");
  });

  it("the new CI workflow runs the catalogue check", () => {
    const workflow = readRepoFile(".github", "workflows", "local-timetable-ci.yml");
    assert.match(workflow, /run: pnpm check:catalogue\s*$/m);
    assert.ok(triggerPaths(workflow, "push").includes("stations.xml"));
    assert.ok(triggerPaths(workflow, "pull_request").includes("stations.xml"));
  });

  it(".editorconfig exists at the repository root", () => {
    assert.ok(existsSync(path.join(repoRoot, ".editorconfig")));
  });
});
