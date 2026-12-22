"use strict";
const fs = require("fs");
const vm = require("vm");
const assert = require("assert");

const listeners = {};
const nativeMessages = [];
let portMessageListener = null;

function listener(name) {
  return {
    addListener(fn) { listeners[name] = fn; },
    removeListener(fn) { if (listeners[name] === fn) delete listeners[name]; },
    hasListener(fn) { return listeners[name] === fn; }
  };
}

const browser = {
  runtime: {
    connectNative() {
      return {
        onMessage: { addListener(fn) { portMessageListener = fn; } },
        postMessage(message) { nativeMessages.push({ port: message }); }
      };
    },
    sendNativeMessage(app, message) {
      nativeMessages.push({ app, message });
      return Promise.resolve();
    }
  },
  storage: { local: { set() {}, get() { return Promise.resolve({}); } } },
  webRequest: {
    onBeforeRequest: listener("onBeforeRequest"),
    onBeforeSendHeaders: listener("onBeforeSendHeaders"),
    onHeadersReceived: listener("onHeadersReceived"),
    onBeforeRedirect: listener("onBeforeRedirect"),
    onCompleted: listener("onCompleted"),
    onErrorOccurred: listener("onErrorOccurred"),
    filterResponseData() {
      return {
        write() {},
        disconnect() {},
        set ondata(fn) { this._ondata = fn; },
        set onstop(fn) { this._onstop = fn; },
        set onerror(fn) { this._onerror = fn; }
      };
    }
  }
};

const code = fs.readFileSync("app/src/main/assets/pazec-capture/background.js", "utf8");
vm.runInNewContext(code, { browser, console, setTimeout, clearTimeout, TextDecoder, URLSearchParams, URL });

async function main() {
  // Capture OFF by default: no webRequest listeners registered at all,
  // so normal browsing pays zero capture cost.
  assert.strictEqual(listeners.onBeforeRequest, undefined);
  assert.strictEqual(typeof portMessageListener, "function");
  portMessageListener({ captureEnabled: true, bodyCaptureEnabled: true });
  assert.strictEqual(typeof listeners.onBeforeRequest, "function");

  const body = new TextEncoder().encode(JSON.stringify({ username: "jodey", ok: true }));
  listeners.onBeforeRequest({
    requestId: "1",
    tabId: 1,
    frameId: 0,
    url: "https://api.example.com/login",
    method: "POST",
    type: "xmlhttprequest",
    timeStamp: 1000,
    requestBody: { raw: [{ bytes: body.buffer }] }
  });
  listeners.onBeforeSendHeaders({
    requestId: "1",
    url: "https://api.example.com/login",
    method: "POST",
    type: "xmlhttprequest",
    requestHeaders: [
      { name: "Content-Type", value: "application/json" },
      { name: "Authorization", value: "Bearer test" }
    ]
  });
  listeners.onHeadersReceived({
    requestId: "1",
    url: "https://api.example.com/login",
    method: "POST",
    type: "xmlhttprequest",
    statusCode: 200,
    statusLine: "HTTP/2 200",
    responseHeaders: [{ name: "Content-Type", value: "application/json" }]
  });
  listeners.onCompleted({
    requestId: "1",
    url: "https://api.example.com/login",
    method: "POST",
    type: "xmlhttprequest",
    statusCode: 200,
    responseHeaders: []
  });

  await new Promise((resolve) => setTimeout(resolve, 720));
  const batch = nativeMessages.find((m) => m.message && m.message.type === "batch");
  assert(batch, "expected a native batch message");
  const events = batch.message.events;
  assert(events.some((e) => e.kind === "request" && e.requestBody.includes("jodey")), "POST body captured");
  assert(events.some((e) => e.kind === "requestHeaders" && e.requestHeaders.Authorization === "Bearer test"), "headers captured");
  assert(events.some((e) => e.kind === "responseHeaders" && e.statusCode === 200), "status captured");
  assert(events.some((e) => e.kind === "completed"), "completed captured");
  // Blocked domains match case-insensitively, and an invalid custom
  // header name is never injected into requests.
  portMessageListener({ blockedDomains: ["Ads.Example.COM"], customHeaderEnabled: true, customHeaderName: "Bad Header", customHeaderValue: "x" });
  const blocked = listeners.onBeforeRequest({ requestId: "9", url: "https://ads.example.com/banner", method: "GET", type: "image", timeStamp: 2000 });
  assert.strictEqual(blocked.cancel, true, "blocked domain cancelled");
  const headerResult = listeners.onBeforeSendHeaders({ requestId: "9", url: "https://api.example.com/", method: "GET", type: "xmlhttprequest", requestHeaders: [] });
  assert(!headerResult.requestHeaders, "invalid custom header not injected");
  portMessageListener({ blockedDomains: [], customHeaderEnabled: false });

  // Turning capture OFF flushes queued events instead of dropping them.
  listeners.onBeforeRequest({ requestId: "2", url: "https://api.example.com/last", method: "GET", type: "xmlhttprequest", timeStamp: 3000 });
  portMessageListener({ captureEnabled: false });
  const flushed = nativeMessages.some((m) => m.message && m.message.type === "batch"
    && m.message.events.some((e) => e.requestId === "2"));
  assert(flushed, "queued events flushed on capture OFF");
  // Turning capture OFF unregisters every listener again.
  assert.strictEqual(listeners.onBeforeRequest, undefined);
  assert.strictEqual(listeners.onCompleted, undefined);
  console.log("Pazec capture extension test passed:", events.length, "events");
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
