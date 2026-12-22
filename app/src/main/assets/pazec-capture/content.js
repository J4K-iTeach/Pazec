"use strict";

/*
 * Page-level helpers for things webRequest cannot describe by itself:
 * WebSocket/SSE frames and an optional geolocation preset.
 * This is best-effort on pages with strict CSP; webRequest capture remains
 * the accurate network layer.
 */

// The page hook stays installed until reload, so gate here: turning
// capture OFF must stop page events immediately, not on next reload.
// Turning it ON installs the hook for new sockets on this page too.
let pazecCaptureOn = false;
let pazecHookInstalled = false;

function sendToPazec(event) {
  if (!pazecCaptureOn) return;
  try {
    const sent = browser.runtime.sendNativeMessage("pazec", { type: "pageEvent", event });
    if (sent && sent.catch) sent.catch(() => {});
  } catch (e) {}
}

try {
  browser.storage.onChanged.addListener((changes, area) => {
    if (area !== "local" || !changes.pazecCaptureEnabled) return;
    pazecCaptureOn = !!changes.pazecCaptureEnabled.newValue;
    if (pazecCaptureOn && !pazecHookInstalled) installHook();
  });
} catch (e) {}

window.addEventListener("message", (e) => {
  if (e.source !== window) return;
  const data = e.data;
  if (!data || data.__pazec !== true) return;
  sendToPazec({
    kind: data.kind || "page",
    requestId: data.requestId || ("page-" + Date.now()),
    url: data.url || location.href,
    method: data.method || "WS",
    resourceType: data.resourceType || "websocket",
    requestBody: data.requestBody || "",
    responseBody: data.responseBody || "",
    timeStamp: Date.now()
  });
});

function pageHook() {
  const script = document.currentScript;
  const lat = script && script.dataset ? script.dataset.lat : "";
  const lng = script && script.dataset ? script.dataset.lng : "";
  const label = script && script.dataset ? script.dataset.label : "";

  function post(kind, url, body, isResponse, stableId) {
    try {
      window.postMessage({
        __pazec: true,
        kind,
        requestId: stableId || ("ws-" + Math.random().toString(36).slice(2)),
        url: String(url || location.href),
        method: "WS",
        resourceType: kind === "sse" ? "eventsource" : "websocket",
        requestBody: isResponse ? "" : String(body == null ? "" : body).slice(0, 32768),
        responseBody: isResponse ? String(body == null ? "" : body).slice(0, 32768) : ""
      }, "*");
    } catch (e) {}
  }

  if (lat && lng && navigator.geolocation) {
    const position = {
      coords: {
        latitude: Number(lat),
        longitude: Number(lng),
        accuracy: 25,
        altitude: null,
        altitudeAccuracy: null,
        heading: null,
        speed: null
      },
      timestamp: Date.now()
    };
    const geo = {
      getCurrentPosition(success) { if (success) setTimeout(() => success(position), 0); },
      watchPosition(success) { if (success) setTimeout(() => success(position), 0); return 1; },
      clearWatch() {}
    };
    try {
      Object.defineProperty(navigator, "geolocation", { value: geo, configurable: true });
    } catch (e) {}
  }

  const OriginalWebSocket = window.WebSocket;
  if (OriginalWebSocket && !window.__pazecWsHooked) {
    window.__pazecWsHooked = true;
    function PazecWebSocket(url, protocols) {
      const ws = protocols ? new OriginalWebSocket(url, protocols) : new OriginalWebSocket(url);
      const socketId = "ws-" + Math.random().toString(36).slice(2);
      const originalSend = ws.send.bind(ws);
      ws.send = function (data) {
        post("websocket", url, typeof data === "string" ? data : "[binary frame]", false, socketId);
        return originalSend(data);
      };
      ws.addEventListener("message", (event) => {
        post("websocket", url, typeof event.data === "string" ? event.data : "[binary frame]", true, socketId);
      });
      return ws;
    }
    PazecWebSocket.prototype = OriginalWebSocket.prototype;
    PazecWebSocket.CONNECTING = OriginalWebSocket.CONNECTING;
    PazecWebSocket.OPEN = OriginalWebSocket.OPEN;
    PazecWebSocket.CLOSING = OriginalWebSocket.CLOSING;
    PazecWebSocket.CLOSED = OriginalWebSocket.CLOSED;
    window.WebSocket = PazecWebSocket;
  }

  const OriginalEventSource = window.EventSource;
  if (OriginalEventSource && !window.__pazecSseHooked) {
    window.__pazecSseHooked = true;
    function PazecEventSource(url, options) {
      const es = new OriginalEventSource(url, options);
      const sseId = "sse-" + Math.random().toString(36).slice(2);
      es.addEventListener("message", (event) => post("sse", url, event.data, true, sseId));
      return es;
    }
    PazecEventSource.prototype = OriginalEventSource.prototype;
    PazecEventSource.CONNECTING = OriginalEventSource.CONNECTING;
    PazecEventSource.OPEN = OriginalEventSource.OPEN;
    PazecEventSource.CLOSED = OriginalEventSource.CLOSED;
    window.EventSource = PazecEventSource;
  }
}

async function installHook() {
  if (pazecHookInstalled) return;
  let preset = null;
  try {
    const stored = await browser.storage.local.get(["pazecLocationPreset", "pazecCaptureEnabled"]);
    preset = stored.pazecLocationPreset || null;
    pazecCaptureOn = !!stored.pazecCaptureEnabled;
    if (!pazecCaptureOn && !preset) return;
  } catch (e) { return; }
  pazecHookInstalled = true;
  try {
    const script = document.createElement("script");
    if (preset && preset.lat != null && preset.lng != null) {
      script.dataset.lat = String(preset.lat);
      script.dataset.lng = String(preset.lng);
      script.dataset.label = preset.label || "Preset";
    }
    script.textContent = "(" + pageHook.toString() + ")();";
    (document.documentElement || document.head || document.body).appendChild(script);
    script.remove();
  } catch (e) {}
}

installHook();
