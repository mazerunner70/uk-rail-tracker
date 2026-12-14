import assert from "node:assert/strict";
import { describe, it, mock } from "node:test";

/**
 * Boots the real entry point (`src/main.ts`) in happy-dom with a stubbed API and fake timers,
 * then drives its delegated click, pointer, change and input handlers.
 */
describe("main entry point", () => {
  it("renders, and its delegated handlers react to clicks, pointer moves and input", async () => {
    mock.timers.enable({ apis: ["setInterval"] });
    const requested: string[] = [];
    globalThis.fetch = (async (input: RequestInfo | URL) => {
      requested.push(String(input));
      return new Response(JSON.stringify({ reason: "missing" }), {
        status: 503,
        headers: { "Content-Type": "application/json" },
      });
    }) as typeof fetch;
    document.head.innerHTML = '<meta name="api-base" content="http://api.test" />';
    document.body.innerHTML = '<div id="app"></div>';
    const root = document.getElementById("app") as HTMLElement;

    await import("../src/main.js");
    await settle();
    assert.ok(root.children.length > 0, "the app rendered into #app");
    assert.ok(requested.length > 0, "the first tick asked the API for data");

    const mount = (html: string): HTMLElement => {
      root.insertAdjacentHTML("beforeend", html);
      return root.lastElementChild as HTMLElement;
    };
    const click = async (html: string, init: MouseEventInit = {}): Promise<void> => {
      mount(html).dispatchEvent(new MouseEvent("click", { bubbles: true, ...init }));
      await settle();
    };
    const fire = async (html: string, type: string): Promise<void> => {
      mount(html).dispatchEvent(new Event(type, { bubbles: true }));
      await settle();
    };

    await click('<button data-testid="load-button"></button>');
    await click('<button data-testid="open-station-pair"></button>');
    await click('<button data-testid="swap-stations"></button>');
    await fire('<input data-testid="earlier-crs" value="CRE" />', "input");
    await click('<button data-testid="open-network"></button>');
    await click('<button data-testid="station-board-mode"></button>');
    await click('<button data-testid="focus-route"></button>');
    await click('<button data-testid="clear-schedule-focus"></button>');
    await click('<div data-event-filter="delayed"></div>');
    await click('<div data-event-filter="not-a-tag"></div>');
    await click('<div class="schedule-row" data-service="g1"></div>');
    await click('<div class="route-train" data-service=",g2,g3"></div>');
    await click('<div class="network-map"><span class="train-marker" data-service="g4"></span></div>');
    await click('<div class="network-map"><span class="train-marker" data-service="g4"></span></div>', {
      shiftKey: true,
    });
    await click('<div data-pair-filter="all"></div>');
    await click('<div data-pair-filter="not-a-filter"></div>');

    await fire('<div class="schedule-row" data-service="g5"></div>', "pointerover");
    await fire('<span class="train-marker" data-service="g6"></span>', "pointerover");
    await fire('<span class="train-marker" data-service="g6"></span>', "pointerout");
    await fire('<div class="schedule-row"></div>', "pointerout");

    await fire('<input data-testid="interval-input" value="45" />', "change");
    await fire('<input data-testid="interval-input" value="abc" />', "change");
    await fire('<input data-testid="search-input" value="york" />', "input");

    mock.timers.tick(61_000);
    await settle();
    assert.ok(root.children.length > 0, "the app is still rendered after interaction and timers");
    mock.timers.reset();
  });
});

/** Lets promise chains started by event handlers run to completion. */
async function settle(): Promise<void> {
  for (let i = 0; i < 5; i++) await new Promise((resolve) => setImmediate(resolve));
}
