import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { createKafkaOverlay } from "../../src/kafkaOverlay.js";

describe("kafka overlay commands", () => {
  it("finishes resume before a following pause starts", async () => {
    const overlay = createKafkaOverlay({
      workerUrl: new URL("./serialOverlayWorker.mjs", import.meta.url),
    });
    const order: string[] = [];
    try {
      const resume = overlay.resume().then(() => {
        order.push("resume");
      });
      const pause = overlay.pause().then(() => {
        order.push("pause");
      });
      await Promise.all([resume, pause]);
      assert.deepEqual(order, ["resume", "pause"]);
    } finally {
      await overlay.stop();
    }
  });

  it("still resolves pause and resume when they are called together", async () => {
    const overlay = createKafkaOverlay({
      workerUrl: new URL("./serialOverlayWorker.mjs", import.meta.url),
    });
    const done: string[] = [];
    try {
      await Promise.all([
        overlay.pause().then(() => {
          done.push("pause");
        }),
        overlay.resume().then(() => {
          done.push("resume");
        }),
        overlay.pause().then(() => {
          done.push("pause");
        }),
      ]);
      assert.deepEqual(done, ["pause", "resume", "pause"]);
    } finally {
      await overlay.stop();
    }
  });
});
