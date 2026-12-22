"use strict";

/*
 * Pazec Capture runs inside Pazec's own Gecko engine.
 * It reads requests before TLS encryption and responses after decryption,
 * so sites opened in Pazec need no MITM proxy and no installed certificate.
 * VPN apps still work normally: capture happens before traffic enters the VPN.
 */

const MAX_REQUEST_BODY = 128 * 1024;
const MAX_RESPONSE_BODY = 128 * 1024;
const FLUSH_MS = 300;
const FLUSH_COUNT = 40;

let captureEnabled = false;
let bodyCaptureEnabled = true;
let customHeaderEnabled = false;
let customHeaderName = "";
let customHeaderValue = "";
let blockedDomains = [];
let queue = [];
let flushTimer = null;

function sendBatch() {
  flushTimer = null;
  if (!queue.length) return;
  const events = queue;
  queue = [];
  try {
    const sent = browser.runtime.sendNativeMessage("pazec", { type: "batch", events });
    // sendNativeMessage rejects asynchronously when the native side is
    // not ready; an unhandled rejection must not surface as an error.
    if (sent && sent.catch) sent.catch(() => {});
  } catch (e) {
    // Native side may still be starting; dropping a batch is better than
    // slowing the page down with retries.
  }
}

function emit(event) {
  if (!captureEnabled) return;
  // Bounded queue: a runaway page must never grow memory or stall
  // the browser. Oldest events drop first; newest API calls matter.
  if (queue.length >= 500) queue.splice(0, queue.length - 499);
  queue.push(event);
  if (queue.length >= FLUSH_COUNT) {
    if (flushTimer) clearTimeout(flushTimer);
    sendBatch();
  } else if (!flushTimer) {
    flushTimer = setTimeout(sendBatch, FLUSH_MS);
  }
}

function headersToObject(headers) {
  const out = {};
  for (const h of headers || []) {
    if (!h || !h.name) continue;
    const value = h.value == null ? "" : String(h.value);
    if (Object.prototype.hasOwnProperty.call(out, h.name)) {
      out[h.name] += "\n" + value;
    } else {
      out[h.name] = value;
    }
  }
  return out;
}

function decodeBytes(bytes, cap) {
  if (!bytes) return "";
  const view = new Uint8Array(bytes);
  const slice = view.subarray(0, Math.min(view.length, cap));
  let text = "";
  try {
    text = new TextDecoder("utf-8", { fatal: false }).decode(slice);
  } catch (e) {
    text = "";
  }
  if (view.length > cap) text += "\n…[Pazec truncated body]";
  return text;
}

function requestBodyText(details) {
  const body = details.requestBody;
  if (!body) return "";
  if (body.formData) {
    const params = new URLSearchParams();
    for (const [key, values] of Object.entries(body.formData)) {
      for (const value of values || []) params.append(key, value);
    }
    return params.toString();
  }
  if (body.raw && body.raw.length) {
    let out = "";
    for (const part of body.raw) {
      if (part.bytes) out += decodeBytes(part.bytes, MAX_REQUEST_BODY - out.length);
      else if (part.file) out += "[file: " + part.file + "]";
      if (out.length >= MAX_REQUEST_BODY) break;
    }
    return out;
  }
  if (body.error) return "[request body unavailable: " + body.error + "]";
  return "";
}

function isHttp(url) {
  return /^https?:\/\//i.test(url || "");
}

function shouldCaptureBody(details) {
  if (!bodyCaptureEnabled) return false;
  const type = details.type || "";
  // Bodies for API/document traffic are useful. Skipping script/style/image/
  // media/font bodies keeps Pazec smooth and avoids copying large downloads.
  // WebSocket handshakes have no body to copy (frames come from the
  // page hook); filtering the upgrade stream only risks disturbing it.
  return ["xmlhttprequest", "fetch", "other"].includes(type);
}

function baseEvent(kind, details) {
  return {
    kind,
    requestId: String(details.requestId),
    tabId: details.tabId,
    frameId: details.frameId,
    url: details.url || "",
    method: details.method || "GET",
    resourceType: details.type || "other",
    originUrl: details.originUrl || "",
    documentUrl: details.documentUrl || "",
    timeStamp: details.timeStamp || Date.now(),
    fromCache: !!details.fromCache,
    ip: details.ip || ""
  };
}

try {
  const port = browser.runtime.connectNative("pazec");
  port.onMessage.addListener((message) => {
    if (!message || typeof message !== "object") return;
    if (typeof message.captureEnabled === "boolean") { captureEnabled = message.captureEnabled; browser.storage.local.set({ pazecCaptureEnabled: captureEnabled }); }
    if (typeof message.bodyCaptureEnabled === "boolean") bodyCaptureEnabled = message.bodyCaptureEnabled;
    if (message.locationPreset) {
      if (message.locationPreset.lat != null && message.locationPreset.lng != null) {
        browser.storage.local.set({ pazecLocationPreset: message.locationPreset });
      } else {
        browser.storage.local.remove("pazecLocationPreset");
      }
    }
    if (typeof message.customHeaderEnabled === "boolean") customHeaderEnabled = message.customHeaderEnabled;
    if (typeof message.customHeaderName === "string") customHeaderName = message.customHeaderName;
    if (typeof message.customHeaderValue === "string") customHeaderValue = message.customHeaderValue;
    if (Array.isArray(message.blockedDomains)) blockedDomains = message.blockedDomains;
    syncListeners();
  });
  port.postMessage({ type: "ready", engine: "gecko", version: "0.6.0" });
} catch (e) {
  // Capture still works through one-off native messages.
}

function handleBeforeRequest(details) {
    // Fast path: capture OFF and no block rules means zero work.
    if (!captureEnabled && !blockedDomains.length) return {};
    if (!isHttp(details.url)) return {};
    try {
      const host = new URL(details.url).hostname.toLowerCase();
      if (blockedDomains.some((raw) => {
        const domain = String(raw || "").toLowerCase().replace(/\.$/, "");
        return domain && (host === domain || host.endsWith("." + domain));
      })) {
        const blocked = baseEvent("error", details);
        blocked.error = "Blocked by Pazec rule";
        emit(blocked);
        return { cancel: true };
      }
    } catch (e) {}
    if (!captureEnabled) return {};
    const event = baseEvent("request", details);
    event.requestBody = requestBodyText(details);
    emit(event);

    if (shouldCaptureBody(details) && browser.webRequest.filterResponseData) {
      try {
        const filter = browser.webRequest.filterResponseData(details.requestId);
        const decoder = new TextDecoder("utf-8", { fatal: false });
        let captured = "";
        let total = 0;
        filter.ondata = (e) => {
          // Pass the page its bytes first, unchanged. Capture is a copy.
          filter.write(e.data);
          total += e.data.byteLength || 0;
          if (captured.length < MAX_RESPONSE_BODY) {
            captured += decoder.decode(e.data, { stream: true });
            if (captured.length > MAX_RESPONSE_BODY) {
              captured = captured.slice(0, MAX_RESPONSE_BODY) + "\n…[Pazec truncated body]";
            }
          }
        };
        filter.onstop = () => {
          try { captured += decoder.decode(); } catch (e) {}
          try { filter.disconnect(); } catch (e) {}
          emit({
            kind: "responseBody",
            requestId: String(details.requestId),
            url: details.url,
            responseBody: captured,
            responseSize: total,
            timeStamp: Date.now()
          });
        };
        filter.onerror = () => {
          try { filter.disconnect(); } catch (e) {}
          // Keep whatever partial body was already copied instead of
          // losing the response entirely on a stream error.
          if (captured) {
            emit({
              kind: "responseBody",
              requestId: String(details.requestId),
              url: details.url,
              responseBody: captured,
              responseSize: total,
              timeStamp: Date.now()
            });
          }
        };
      } catch (e) {
        // Some cached/opaque responses cannot be filtered; metadata remains.
      }
    }
    return {};
}

function handleBeforeSendHeaders(details) {
    if (!captureEnabled && !customHeaderEnabled) return {};
    if (!isHttp(details.url)) return {};
    let headers = details.requestHeaders || [];
    // An invalid header name must never be injected: Gecko can reject
    // the whole request, which would break every page load.
    const headerNameOk = /^[!#$%&'*+\-.^_`|~0-9A-Za-z]+$/.test(customHeaderName);
    if (customHeaderEnabled && customHeaderName && headerNameOk) {
      headers = headers.filter((h) => h.name.toLowerCase() !== customHeaderName.toLowerCase());
      headers.push({ name: customHeaderName, value: customHeaderValue });
    }
    const event = baseEvent("requestHeaders", details);
    event.requestHeaders = headersToObject(headers);
    emit(event);
    return customHeaderEnabled && customHeaderName && headerNameOk
      ? { requestHeaders: headers } : {};
}

function handleHeadersReceived(details) {
    if (!captureEnabled) return;
    if (!isHttp(details.url)) return;
    const event = baseEvent("responseHeaders", details);
    event.statusCode = details.statusCode || 0;
    event.statusLine = details.statusLine || "";
    event.responseHeaders = headersToObject(details.responseHeaders);
    const length = event.responseHeaders["content-length"]
      || event.responseHeaders["Content-Length"];
    if (length && !isNaN(Number(length))) event.responseSize = Number(length);
    emit(event);
}

function handleBeforeRedirect(details) {
    if (!captureEnabled) return;
    if (!isHttp(details.url)) return;
    const event = baseEvent("redirect", details);
    event.statusCode = details.statusCode || 0;
    event.redirectUrl = details.redirectUrl || "";
    event.responseHeaders = headersToObject(details.responseHeaders);
    emit(event);
}

function handleCompleted(details) {
    if (!captureEnabled) return;
    if (!isHttp(details.url)) return;
    const event = baseEvent("completed", details);
    event.statusCode = details.statusCode || 0;
    event.responseHeaders = headersToObject(details.responseHeaders);
    emit(event);
}

function handleErrorOccurred(details) {
    if (!captureEnabled) return;
    if (!isHttp(details.url)) return;
    const event = baseEvent("error", details);
    event.error = details.error || "Network error";
    emit(event);
}

/*
 * Networking improvement: listeners exist only while they are needed.
 * Capture OFF (the default) registers no webRequest listeners at all,
 * so Gecko does not collect request bodies or call into the extension
 * for every subresource. That removes a whole class of slow/blank
 * page loads. Turning capture ON registers them instantly; turning
 * it OFF unregisters and flushes what was already captured.
 */
function setListener(event, fn, extra, wanted) {
  try {
    const has = event.hasListener ? event.hasListener(fn) : false;
    if (wanted && !has) event.addListener(fn, { urls: ["<all_urls>"] }, extra);
    if (!wanted && has && event.removeListener) event.removeListener(fn);
  } catch (e) {}
}

function syncListeners() {
  const wr = browser.webRequest;
  setListener(wr.onBeforeRequest, handleBeforeRequest,
    ["blocking", "requestBody"], captureEnabled || blockedDomains.length > 0);
  setListener(wr.onBeforeSendHeaders, handleBeforeSendHeaders,
    ["blocking", "requestHeaders"], captureEnabled || customHeaderEnabled);
  setListener(wr.onHeadersReceived, handleHeadersReceived,
    ["responseHeaders"], captureEnabled);
  setListener(wr.onBeforeRedirect, handleBeforeRedirect,
    ["responseHeaders"], captureEnabled);
  setListener(wr.onCompleted, handleCompleted,
    ["responseHeaders"], captureEnabled);
  setListener(wr.onErrorOccurred, handleErrorOccurred,
    undefined, captureEnabled);
  if (!captureEnabled && queue.length) {
    if (flushTimer) clearTimeout(flushTimer);
    sendBatch();
  }
}

try { browser.storage.local.set({ pazecCaptureEnabled: false }); } catch (e) {}
syncListeners();
