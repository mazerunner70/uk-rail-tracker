import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, it } from "node:test";

describe("stopTime copy", () => {
  it("keeps fe/src/stopTime.ts bytes equal to server/src/stopTime.ts", () => {
    const fePath = fileURLToPath(new URL("../src/stopTime.ts", import.meta.url));
    const serverPath = fileURLToPath(
      new URL("../../server/src/stopTime.ts", import.meta.url),
    );
    const feBytes = readFileSync(fePath);
    const serverBytes = readFileSync(serverPath);
    assert.equal(feBytes.equals(serverBytes), true);
  });
});
