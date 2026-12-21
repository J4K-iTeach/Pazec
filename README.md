<p align="center">
  <img src="docs/images/pazec-banner.svg" alt="Pazec - Android browser with built-in network capture" width="100%">
</p>

<h1 align="center">Pazec</h1>

<p align="center">
  <b>A fast Android browser with Chrome-like built-in network / API capture.</b><br>
  No proxy. No certificate to install. Works with any VPN.
</p>

<p align="center">
  <a href="https://github.com/J4K-iTeach/Pazec/releases/download/pazec-latest/Pazec.apk"><b>Download Pazec.apk</b></a>
  &nbsp;•&nbsp;
  <a href="https://github.com/J4K-iTeach/Pazec/actions">Build status</a>
  &nbsp;•&nbsp;
  Android 8.0+ &nbsp;•&nbsp; Universal APK (arm64 / arm32 / x86_64)
</p>

> **Powered by J4K iTeach, Inc.**

## Why Pazec?

Tools like Reqable and ProxyPin sit between another app and the internet, so
HTTPS traffic must be decrypted with a trusted CA certificate. Pazec owns its
browsing engine (GeckoView, the Firefox engine), so its built-in capture layer
reads requests **before TLS encryption** and responses **after TLS
decryption**, inside the app itself.

- Open the site in Pazec, turn Capture ON, and inspect every API request.
- **No certificate to install** for sites opened inside Pazec.
- Pazec intentionally does **not** capture other apps.
- Turn on **any VPN app** normally: Pazec captures inside the browser before
  traffic enters the VPN, so capture stays fast, stable and accurate while
  websites see the VPN IP and location.

## Browser features

- Chrome-like layout: address/search pill, tab count, three-dot menu on the
  right, real tab switcher, Welcome landing page.
- Tabs, private tabs, bookmarks, history, desktop/mobile mode.
- Search engine choice: Bing, Google, DuckDuckGo, Yahoo, Brave. Home-page
  search always uses the engine you selected.
- Downloads save to `Downloads/Pazec`; long-press links and media for
  open-in-new-tab and copy actions.
- Share page, copy link, QR code, translate page, view source.
- JavaScript toggle, tracking-protection toggle, custom request header,
  domain block rules, import cURL and replay.
- Dark, compact, formal UI. Floating `Capture: {amount} OFF/ON` pill:
  tap to toggle capture, hold 0.5s to open the Network panel, drag to move.

## Network capture

- Chrome DevTools-style Network panel: All, API, Fetch/XHR, WebSocket,
  GraphQL, Media and Errors filters, with live search by domain, path,
  method, status, header or body.
- Accurate capture: method, URL, final request headers, cookies,
  Authorization, POST/PUT payload, status, response headers, response body,
  redirects, cache state, duration, size and remote IP when exposed.
- WebSocket handshake plus best-effort frame capture; SSE capture.
- Request detail with Overview, Request, Response and Code tabs.
- Code snippets in 14 formats: cURL, Python requests, Python httpx,
  JavaScript fetch, Axios, Node.js fetch, PHP cURL, Java OkHttp,
  Kotlin OkHttp, Go, Dart, Rust, PowerShell and wget.
- Secrets redacted by default. Replay a captured request, export HAR,
  copy or share.
- Capture is **OFF by default** and registers zero network listeners while
  OFF, so normal browsing pays no capture cost. Turning it ON registers the
  capture layer instantly.

## User-Agent changer

49 built-in device profiles: Samsung, Pixel, Xiaomi, Redmi, OnePlus, OPPO,
vivo, realme, Infinix, TECNO, Huawei, Sony, ROG, iPhone, iPad, tablets,
Windows, macOS, Linux, ChromeOS, Android TV, Smart TV, PlayStation, Xbox,
Nintendo Switch and testing tools. Custom User-Agent, random device and
reset are included.

## VPN and location

- Built-in VPN status and IP/location check.
- Real GPS permission support, plus location presets for testing: Manila,
  Singapore, Tokyo, Los Angeles, London and Sydney. Presets are best-effort
  on pages with strict CSP; the Network capture layer is engine-level.

## Proof it works

- Capture extension logic is tested in CI on every build
  (`node tools/test_capture.js`): POST body, headers, status and completion
  events must be captured, and no listeners may exist while capture is OFF.
- Every push builds the APK in GitHub Actions and publishes the direct
  download above. Build history is public in the Actions tab.
- Tested on a real Samsung Galaxy A05 during development.

## Install

1. Download **[Pazec-arm64.apk](https://github.com/J4K-iTeach/Pazec/releases/download/pazec-latest/Pazec-arm64.apk)**
   for most modern phones, or
   **[Pazec.apk](https://github.com/J4K-iTeach/Pazec/releases/download/pazec-latest/Pazec.apk)**
   universal for all devices (direct APK, no zip to extract).
2. Install it. Allow "install unknown apps" if Android asks.
3. One universal APK for all devices: arm64-v8a, armeabi-v7a and x86_64,
   Android 8.0 and above.

## Build from source

Local build requires JDK 17, Android SDK 37 and Gradle 9.3.1:

```bash
gradle :app:assembleDebug
```

GitHub Actions (`.github/workflows/build-pazec.yml`) tests the capture
extension, builds the universal APK and publishes it to the
`pazec-latest` release.

Current builds are debug-signed beta builds. A permanent signing key is
required before public release updates can install over each other reliably.

## Privacy

Captures stay on-device. Pazec has no account and no cloud upload. Captured
headers and bodies can contain passwords and tokens, so review HAR exports
and snippets before sharing them. See [SECURITY.md](SECURITY.md).

## License

MIT for Pazec code. GeckoView is MPL-2.0. See [LICENSE](LICENSE).
