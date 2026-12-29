import type { IncomingMessage, ServerResponse } from "node:http";
import type { SimulatorCoordinator, SimulatorRate } from "./coordinator.js";

const VALID_RATES = new Set<number>([0, 1, 5, 20]);

const SIM_HTML = `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>Journey &amp; Speed Simulator</title>
  <style>
    body { font-family: system-ui, sans-serif; max-width: 720px; margin: 2rem auto; padding: 0 1rem; background: #0f172a; color: #e2e8f0; }
    h1 { font-size: 1.4rem; margin-bottom: 1rem; }
    .card { background: #1e293b; border-radius: 10px; padding: 1rem; margin-bottom: 1rem; }
    .row { display: flex; gap: 0.5rem; flex-wrap: wrap; align-items: center; margin-top: 0.75rem; }
    button, select { background: #334155; color: #f8fafc; border: 1px solid #475569; border-radius: 6px; padding: 0.5rem 0.85rem; cursor: pointer; font-size: 0.9rem; }
    button:hover { background: #475569; }
    button.primary { background: #2563eb; border-color: #3b82f6; }
    button.danger { background: #991b1b; border-color: #dc2626; }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0.6rem; font-size: 0.9rem; }
    .label { color: #94a3b8; font-size: 0.78rem; text-transform: uppercase; }
    .warn { color: #fbbf24; font-size: 0.85rem; margin-top: 0.5rem; }
  </style>
</head>
<body>
  <h1>Journey &amp; Speed Simulator</h1>
  <div class="card">
    <div class="row">
      <select id="bundleSelect"></select>
      <button id="loadBtn" class="primary">Load Bundle</button>
    </div>
    <div class="row">
      <button id="startBtn" class="primary">Start</button>
      <button id="pauseBtn">Pause</button>
      <button id="resetBtn">Reset</button>
      <button id="jumpBtn">Jump to next stop</button>
      <button id="stopBtn" class="danger">Stop Replay</button>
    </div>
    <div class="row">
      <span class="label">Speed:</span>
      <button data-rate="1">1&times;</button>
      <button data-rate="5">5&times;</button>
      <button data-rate="20">20&times;</button>
    </div>
  </div>
  <div class="card">
    <div class="grid">
      <div><div class="label">Status</div><div id="status">-</div></div>
      <div><div class="label">Simulated Clock</div><div id="clock">-</div></div>
      <div><div class="label">Rate</div><div id="rate">-</div></div>
      <div><div class="label">Applied Updates</div><div id="updates">-</div></div>
      <div><div class="label">Speed</div><div id="speed">-</div></div>
      <div><div class="label">Motion / Stop</div><div id="motion">-</div></div>
      <div><div class="label">Next Stop</div><div id="nextStop">-</div></div>
      <div><div class="label">ADB Device</div><div id="adb">-</div></div>
    </div>
    <div id="warnings" class="warn"></div>
  </div>
  <script>
    const sel = document.getElementById('bundleSelect');
    const post = (path, body) => fetch(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body || {})
    }).then(r => r.json()).then(render);

    function render(s) {
      const existing = Array.from(sel.options).map(o => o.value);
      if (JSON.stringify(existing) !== JSON.stringify(s.availableBundles)) {
        sel.innerHTML = '';
        s.availableBundles.forEach(b => {
          const opt = document.createElement('option');
          opt.value = b; opt.textContent = b;
          if (b === s.bundleId) opt.selected = true;
          sel.appendChild(opt);
        });
      }
      document.getElementById('status').textContent = s.active ? (s.playing ? 'Playing' : 'Paused') : 'Idle';
      document.getElementById('clock').textContent = s.simulatedIso || '-';
      document.getElementById('rate').textContent = s.rate + 'x';
      document.getElementById('updates').textContent = s.appliedUpdateCount + ' / ' + s.totalUpdateCount;
      document.getElementById('speed').textContent = (s.currentSpeedMps * 2.23694).toFixed(1) + ' mph';
      document.getElementById('motion').textContent = s.currentMotion + (s.currentStopCrs ? ' @ ' + s.currentStopCrs : '');
      document.getElementById('nextStop').textContent = s.nextStopCrs || '-';
      document.getElementById('adb').textContent = s.adbDevice || 'none';
      const warns = [...(s.warnings || [])];
      if (s.adbWarning) warns.push(s.adbWarning);
      document.getElementById('warnings').textContent = warns.join(' | ');
    }

    document.getElementById('loadBtn').onclick = () => post('/sim/load', { bundleId: sel.value });
    document.getElementById('startBtn').onclick = () => post('/sim/start', {});
    document.getElementById('pauseBtn').onclick = () => post('/sim/pause', {});
    document.getElementById('resetBtn').onclick = () => post('/sim/reset', {});
    document.getElementById('jumpBtn').onclick = () => post('/sim/jump-next-stop', {});
    document.getElementById('stopBtn').onclick = () => post('/sim/stop', {});
    document.querySelectorAll('button[data-rate]').forEach(btn => {
      btn.onclick = () => post('/sim/rate', { rate: Number(btn.dataset.rate) });
    });

    const refresh = () => fetch('/sim/state').then(r => r.json()).then(render).catch(() => {});
    refresh();
    setInterval(refresh, 500);
  </script>
</body>
</html>`;

export function handleSimRoute(
  sim: SimulatorCoordinator,
  req: IncomingMessage,
  res: ServerResponse,
  pathname: string,
  body: Record<string, unknown> | null,
): boolean {
  const applyHeader = () => {
    const clockHeader = sim.clockHeaderValue();
    if (clockHeader) {
      res.setHeader("X-Simulated-Clock", clockHeader);
    } else {
      res.removeHeader("X-Simulated-Clock");
    }
  };
  const sendJson = (status: number, payload: unknown) => {
    applyHeader();
    res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
    res.end(JSON.stringify(payload));
  };

  if (req.method === "GET" && pathname === "/sim") {
    applyHeader();
    res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
    res.end(SIM_HTML);
    return true;
  }

  if (req.method === "GET" && pathname === "/sim/state") {
    sendJson(200, sim.getState());
    return true;
  }

  if (req.method !== "POST") {
    return false;
  }

  try {
    if (pathname === "/sim/load") {
      const bundleId = typeof body?.bundleId === "string" ? body.bundleId : "";
      if (!bundleId) {
        sendJson(400, { error: "bundleId is required" });
        return true;
      }
      sendJson(200, sim.loadBundle(bundleId));
      return true;
    }
    if (pathname === "/sim/start") {
      const rateRaw = typeof body?.rate === "number" ? body.rate : undefined;
      const rate =
        rateRaw !== undefined && VALID_RATES.has(rateRaw)
          ? (rateRaw as SimulatorRate)
          : undefined;
      sendJson(200, sim.start(rate));
      return true;
    }
    if (pathname === "/sim/pause") {
      sendJson(200, sim.pause());
      return true;
    }
    if (pathname === "/sim/reset") {
      sendJson(200, sim.reset());
      return true;
    }
    if (pathname === "/sim/stop") {
      sendJson(200, sim.stop());
      return true;
    }
    if (pathname === "/sim/jump-next-stop") {
      sendJson(200, sim.jumpToNextStop());
      return true;
    }
    if (pathname === "/sim/rate") {
      const rateRaw = typeof body?.rate === "number" ? body.rate : Number.NaN;
      if (!VALID_RATES.has(rateRaw)) {
        sendJson(400, { error: "rate must be 0, 1, 5, or 20" });
        return true;
      }
      sendJson(200, sim.setRate(rateRaw as SimulatorRate));
      return true;
    }
  } catch (err) {
    sendJson(400, { error: err instanceof Error ? err.message : "simulator error" });
    return true;
  }
  return false;
}
