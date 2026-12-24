import assert from "node:assert/strict";
import { chmod, mkdir, utimes, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { describe, it } from "node:test";
import { locateLatestMca, londonYyyymmdd, timetableDateFor } from "../../src/dayMcaLocator.js";
import { tempDir } from "./helpers.js";

describe("latest MCA locator", () => {
  it("returns the only MCA file and its filename date", async () => {
    const dir = await tempDir();
    await writeFile(join(dir, "RJTTF20261027.MCA"), "x");
    const found = locateLatestMca(dir);
    assert.equal(found.ok, true);
    if (found.ok) {
      assert.equal(found.path, join(dir, "RJTTF20261027.MCA"));
      assert.equal(found.timetableDate, "20261027");
    }
  });

  it("fails when the folder has no MCA file", async () => {
    const dir = await tempDir();
    await writeFile(join(dir, "notes.txt"), "no mca");
    const found = locateLatestMca(dir);
    assert.deepEqual(found, { ok: false, reason: "no-match" });
  });

  it("picks the newest MCA when several files are present", async () => {
    const dir = await tempDir();
    const older = join(dir, "a-20261026.mca");
    const newer = join(dir, "b-20261027.mca");
    await writeFile(older, "old");
    await writeFile(newer, "new");
    const past = new Date("2026-10-26T12:00:00Z");
    const later = new Date("2026-10-27T12:00:00Z");
    await utimes(older, past, past);
    await utimes(newer, later, later);
    const found = locateLatestMca(dir);
    assert.equal(found.ok, true);
    if (found.ok) {
      assert.equal(found.path, newer);
      assert.equal(found.timetableDate, "20261027");
    }
  });

  it("fails when the directory is missing", () => {
    const found = locateLatestMca("/tmp/mca-load-missing-dir-does-not-exist");
    assert.deepEqual(found, { ok: false, reason: "missing-dir" });
  });

  it("ignores files that are not MCA files", async () => {
    const dir = await tempDir();
    await writeFile(join(dir, "notes.txt"), "no date");
    await writeFile(join(dir, "full-20261027-mca.txt"), "ok");
    const found = locateLatestMca(dir);
    assert.equal(found.ok, true);
    if (found.ok) {
      assert.ok(found.path.endsWith("full-20261027-mca.txt"));
    }
  });

  it("does not depend on today's calendar date", async () => {
    const dir = await tempDir();
    const today = londonYyyymmdd();
    const other = today === "20260101" ? "20260102" : "20260101";
    await writeFile(join(dir, `file-${other}.mca`), "x");
    const found = locateLatestMca(dir);
    assert.equal(found.ok, true);
    if (found.ok) {
      assert.equal(found.timetableDate, other);
    }
  });

  it("uses the file date when the name has no YYYYMMDD", () => {
    const date = timetableDateFor("RJTTF058MCA.txt", new Date("2026-12-21T21:16:18Z"));
    assert.equal(date, "20261221");
  });

  it("fails when the directory cannot be read", async (t) => {
    const parent = await tempDir();
    const dir = join(parent, "locked");
    await mkdir(dir);
    await writeFile(join(dir, "20261027.mca"), "x");
    await chmod(dir, 0);
    try {
      const found = locateLatestMca(dir);
      if (found.ok) {
        t.skip("process can still read a chmod 000 directory");
        return;
      }
      assert.equal(found.ok, false);
    } finally {
      await chmod(dir, 0o700);
    }
  });
});
