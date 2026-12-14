import { createApiClient } from "./apiClient.js";
import {
  createCognitoAuth,
  readCognitoConfigFromDocument,
  type CognitoAuth,
} from "./cognitoAuth.js";
import { renderApp, schedulePick } from "./dom.js";
import {
  createScreenController,
  findHeldTrain,
  formatLondonClock,
  isEventTag,
  isPairFilter,
  nextNetworkEventFilter,
  parseIntervalInput,
} from "./controller.js";

const meta = document.querySelector('meta[name="api-base"]');
const apiBase = meta?.getAttribute("content")?.trim() || "/api";

async function ensureAuth(): Promise<CognitoAuth | null> {
  const cfg = readCognitoConfigFromDocument();
  if (!cfg) return null;
  const auth = createCognitoAuth(cfg);
  try {
    await auth.completeRedirectIfPresent();
  } catch (err) {
    console.error(err);
    clearAuthBanner(`Sign-in failed: ${err instanceof Error ? err.message : String(err)}`);
  }
  if (!auth.isAuthenticated()) {
    await auth.signIn();
    return null; // navigating away
  }
  return auth;
}

function clearAuthBanner(message: string): void {
  const root = document.getElementById("app");
  if (root) root.textContent = message;
}

/** The `data-service` attribute (comma-separated service guids) of a DOM or SVG element. */
function serviceAttr(element: Element): string | null {
  return (element as HTMLElement | SVGElement).dataset.service ?? null;
}

function firstServiceGuid(raw: string | null): string | null {
  if (!raw) return null;
  return raw.split(",").find((id) => id.length > 0) ?? null;
}

function startApp(auth: CognitoAuth | null): void {
  const api = createApiClient(apiBase, {
    getAccessToken: auth ? () => auth.getBearerToken() : undefined,
  });
  const controller = createScreenController(api);
  const appRoot = document.getElementById("app");
  if (!appRoot) {
    throw new Error("#app missing");
  }
  const root: HTMLElement = appRoot;

  let timer: ReturnType<typeof setInterval> | null = null;
  let controlsBound = false;

  function scheduleTick(): void {
    if (timer) clearInterval(timer);
    timer = setInterval(() => {
      void controller.tick().then(refresh);
    }, controller.getView().intervalSeconds * 1000);
  }

  function refresh(): void {
    const active = document.activeElement;
    const testId =
      active instanceof HTMLElement && root.contains(active)
        ? active.dataset.testid
        : null;
    const selection =
      active instanceof HTMLInputElement
        ? { start: active.selectionStart, end: active.selectionEnd }
        : null;
    renderApp(root, controller.getView());
    if (!testId) return;
    const next = root.querySelector<HTMLElement>(`[data-testid="${testId}"]`);
    if (!next) return;
    next.focus();
    if (
      next instanceof HTMLInputElement &&
      selection &&
      selection.start !== null &&
      selection.end !== null
    ) {
      next.setSelectionRange(selection.start, selection.end);
    }
  }

  function readStations(): void {
    const earlier = root.querySelector<HTMLInputElement>('[data-testid="earlier-crs"]');
    const later = root.querySelector<HTMLInputElement>('[data-testid="later-crs"]');
    controller.setPairCrs(earlier?.value ?? "", later?.value ?? "");
  }

  function openTrainByGuid(serviceGuid: string): boolean {
    const train = findHeldTrain(controller.getView(), serviceGuid);
    if (!train) return false;
    return controller.openRouteFromTrain(train);
  }

  function afterOpenTrainRoute(): void {
    refresh();
    void controller.refreshServiceDetail().then(refresh);
  }

  /** Buttons that change page or mode and then re-render. */
  function runToolbarClicks(target: HTMLElement): void {
    if (target.closest('[data-testid="load-button"]')) {
      void controller.startLoad().then(() => {
        refresh();
        scheduleTick();
      });
    }
    if (target.closest('[data-testid="swap-stations"]')) {
      readStations();
      controller.swapStations();
      refresh();
    }
    if (target.closest('[data-testid="open-station-pair"]')) {
      controller.setPage("pair");
      refresh();
    }
    if (target.closest('[data-testid="open-network"]')) {
      controller.clearRoute();
      controller.setPage("network");
      refresh();
    }
    if (target.closest('[data-testid="station-board-mode"]')) {
      controller.toggleBoardMode();
      refresh();
    }
  }

  /** Returns true when the click opened the route page for the focused station. */
  function handleFocusRouteClick(target: HTMLElement): boolean {
    if (!target.closest('[data-testid="focus-route"]')) return false;
    const focus = controller.getView().scheduleFocus;
    if (focus?.kind === "station" && controller.openRouteFromStation(focus.crs)) {
      refresh();
      return true;
    }
    return false;
  }

  /** Returns true when the click toggled a valid event filter. */
  function handleEventFilterClick(target: HTMLElement): boolean {
    const row = target.closest("[data-event-filter]");
    if (!(row instanceof HTMLElement)) return false;
    const value = row.dataset.eventFilter ?? "";
    if (!isEventTag(value)) return false;
    const current = controller.getView().networkEventFilter;
    controller.setNetworkEventFilter(nextNetworkEventFilter(current, value));
    refresh();
    return true;
  }

  /** Returns true when the click opened a train from a schedule row or the route strip. */
  function handleRowClick(target: HTMLElement): boolean {
    const scheduleRow = target.closest(".schedule-row");
    if (scheduleRow instanceof HTMLElement) {
      const guid = scheduleRow.dataset.service;
      if (guid && openTrainByGuid(guid)) {
        afterOpenTrainRoute();
        return true;
      }
    }
    const routeTrain = target.closest(".route-train");
    if (routeTrain instanceof Element) {
      const guid = firstServiceGuid(serviceAttr(routeTrain));
      if (guid) {
        controller.selectRouteTrain(guid);
        afterOpenTrainRoute();
        return true;
      }
    }
    return false;
  }

  /** Returns true when a tap on the network map opened a train or a station. */
  function handleNetworkMapClick(target: HTMLElement, ev: MouseEvent): boolean {
    const map = target.closest(".network-map");
    if (!(map instanceof Element) || ev.shiftKey) return false;
    const train = target.closest(".train-marker");
    if (train) {
      const guid = firstServiceGuid(serviceAttr(train));
      if (guid && openTrainByGuid(guid)) {
        afterOpenTrainRoute();
        return true;
      }
    }
    const pick = schedulePick(target);
    if (pick?.kind !== "station") return false;
    // Station tap: filter the network list and open the station tracking page.
    controller.setScheduleFocus(pick);
    const opened = controller.openRouteFromStation(pick.crs);
    refresh();
    return opened;
  }

  function handlePairFilterClick(target: HTMLElement): void {
    const filterButton = target.closest("[data-pair-filter]");
    if (!(filterButton instanceof HTMLElement)) return;
    const value = filterButton.dataset.pairFilter ?? "";
    if (!isPairFilter(value)) return;
    controller.setPairFilter(value);
    refresh();
  }

  function bindControlsOnce(): void {
    if (controlsBound) return;
    controlsBound = true;

    root.addEventListener("click", (ev) => {
      const target = ev.target as HTMLElement;
      runToolbarClicks(target);
      if (handleFocusRouteClick(target)) return;
      if (target.closest('[data-testid="clear-schedule-focus"]')) {
        controller.setScheduleFocus(null);
        controller.setNetworkEventFilter(null);
        refresh();
      }
      if (handleEventFilterClick(target)) return;
      if (handleRowClick(target)) return;
      if (handleNetworkMapClick(target, ev)) return;
      handlePairFilterClick(target);
    });

    root.addEventListener("pointerover", (ev) => {
      if (controller.getView().page !== "network") return;
      const target = ev.target;
      if (!(target instanceof Element)) return;
      const row = target.closest(".schedule-row");
      if (row) {
        const guid = serviceAttr(row);
        if (guid && controller.setRoutePreview({ serviceGuid: guid })) refresh();
        return;
      }
      const train = target.closest(".train-marker");
      if (train) {
        const guid = firstServiceGuid(serviceAttr(train));
        if (guid && controller.setRoutePreview({ serviceGuid: guid })) refresh();
      }
    });

    root.addEventListener("pointerout", (ev) => {
      if (controller.getView().page !== "network") return;
      if (!controller.getView().routePreview) return;
      const related = ev.relatedTarget;
      if (related instanceof Element) {
        if (related.closest(".schedule-row")) return;
        if (related.closest(".train-marker")) return;
        if (related.closest('[data-testid="route-preview-card"]')) return;
      }
      const leaving = ev.target;
      if (!(leaving instanceof Element)) return;
      const fromPreviewSurface =
        leaving.closest(".schedule-row")
        || leaving.closest(".train-marker")
        || leaving.closest('[data-testid="route-preview-card"]');
      if (!fromPreviewSurface) return;
      if (controller.setRoutePreview(null)) refresh();
    });

    root.addEventListener("change", (ev) => {
      const target = ev.target as HTMLElement;
      if (!target.matches('[data-testid="interval-input"]')) return;
      const intervalInput = target as HTMLInputElement;
      const parsed = parseIntervalInput(
        intervalInput.value,
        controller.getView().intervalSeconds,
      );
      if (parsed === null) {
        intervalInput.value = String(controller.getView().intervalSeconds);
        return;
      }
      controller.setIntervalSeconds(parsed);
      scheduleTick();
    });

    root.addEventListener("input", (ev) => {
      const target = ev.target as HTMLElement;
      if (
        target.matches('[data-testid="earlier-crs"]') ||
        target.matches('[data-testid="later-crs"]')
      ) {
        readStations();
      }
      if (target.matches('[data-testid="search-input"]')) {
        controller.setSearchText((target as HTMLInputElement).value);
        refresh();
      }
    });
  }

  bindControlsOnce();
  if (typeof window.matchMedia === "function") {
    const mobileQuery = window.matchMedia("(max-width: 720px), (pointer: coarse) and (max-width: 900px)");
    const onViewportChange = (): void => {
      refresh();
    };
    mobileQuery.addEventListener("change", onViewportChange);
  }
  refresh();
  scheduleTick();
  setInterval(() => {
    const clock = root.querySelector('[data-testid="clock"]');
    if (clock) clock.textContent = formatLondonClock();
  }, 1000);
  void controller.tick().then(refresh);
}

const auth = await ensureAuth();
// With Cognito configured but no auth, the page is redirecting to the Hosted UI.
if (auth || !readCognitoConfigFromDocument()) {
  startApp(auth);
}
