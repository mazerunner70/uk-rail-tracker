import assert from "node:assert/strict";
import path from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { loadBoardFixture } from "../src/boardFixture.js";

const here = path.dirname(fileURLToPath(import.meta.url));
const validDir = path.join(here, "fixtures", "board", "valid");
const invalidDir = path.join(here, "fixtures", "board", "invalid");

/** Every error the loader reports for the one folder of deliberately bad files. */
function invalidErrors(): string[] {
  const result = loadBoardFixture(invalidDir);
  assert.equal(result.ok, false, "the invalid folder must not load");
  return result.ok ? [] : result.errors;
}

function errorsFor(file: string, needle: string): string[] {
  return invalidErrors().filter((e) => e.startsWith(`${file}:`) && e.includes(needle));
}

describe("board fixture loader (C4)", () => {
  it("loads a valid folder: reasons, cases and golden responses", () => {
    const result = loadBoardFixture(validDir);
    assert.equal(result.ok, true);
    if (!result.ok) return;
    assert.deepEqual(result.reasons, ["missing", "deleted"]);
    assert.deepEqual(
      result.cases.map((c) => c.caseId),
      ["one-case"],
    );
    assert.deepEqual(
      result.golden.map((g) => g.name),
      ["one-golden"],
    );
  });

  it("rejects an unknown scope", () => {
    assert.equal(errorsFor("cases/bad-scope.json", 'unknown scope "desktop"').length, 1);
  });

  it("rejects an empty scope list", () => {
    assert.equal(errorsFor("cases/empty-scope.json", "scope must be a non-empty list").length, 1);
  });

  it("rejects a badly formed caseId and a duplicate caseId", () => {
    assert.equal(errorsFor("cases/Bad_Id.json", "caseId must be lowercase words joined by hyphens").length, 1);
    assert.equal(errorsFor("cases/dup-b.json", 'caseId "dup-a" is used twice').length, 1);
  });

  it("rejects rows that hold both or neither of services and answer", () => {
    assert.equal(errorsFor("cases/rows-both.json", "exactly one of services or answer").length, 1);
    assert.equal(errorsFor("cases/rows-neither.json", "exactly one of services or answer").length, 1);
  });

  it("rejects a simulate.unavailable value that is not in reasons.json", () => {
    assert.equal(errorsFor("cases/bad-simulate.json", "simulate.unavailable must be one of reasons.json").length, 1);
  });

  it("rejects an expected entry that is missing for a named scope", () => {
    assert.equal(errorsFor("cases/missing-expected.json", "expected.android is missing for scope android").length, 1);
  });

  it("rejects a golden file that names a case that is not there", () => {
    assert.equal(errorsFor("golden/names-missing-case.json", 'case "nope" is not a case in cases/').length, 1);
  });
});
