# Pazec V0.1 (BETA)

**Powered by J4K iTeach, Inc.**

Pazec is an Android browser with built-in network/API capture, like Chrome
DevTools Network and the useful parts of Reqable — but for sites opened
inside Pazec, there is **no proxy to configure and no certificate to install**.

## Why no certificate?

Proxy tools sit between another app and the internet, so HTTPS must be
decrypted with a trusted CA certificate. Pazec owns its browsing engine
(GeckoView, the Firefox engine), so its built-in capture layer reads requests
before TLS encryption and responses after TLS decryption, inside the app.

Pazec intentionally does **not** capture other apps. Open the site in Pazec
and capture it there.

## VPN and location

- Turn on any VPN app normally. Pazec captures inside the browser before
  traffic enters the VPN, so capture remains fast, stable and accurate while
  websites see the VPN IP/location.
- Built-in VPN status chip and IP/location check.
- Real GPS permission support, plus location presets (Manila, Singapore,
  Tokyo, Los Angeles, London, Sydney) for testing. Presets are best-effort on
  pages with strict CSP; the Network capture layer itself is engine-level.

## Features

- Tabs, private tabs, bookmarks, history, address/search bar, desktop/mobile mode, dark premium UI.
- User-Agent changer with 49 built-in devices: Samsung, Pixel, Xiaomi, Redmi, OnePlus, OPPO, vivo, realme, Infinix, TECNO, Huawei, Sony, ROG, iPhone, iPad, tablets, Windows, macOS, Linux, ChromeOS, Android TV, Smart TV, PlayStation, Xbox, Nintendo Switch and testing tools. Custom UA, random device and reset are included.
- Advanced tools: QR code, translate page, view source, JavaScript toggle, tracking-protection toggle, custom request header, domain block rules, and import cURL then replay.
- Chrome-like Network panel: All, API, Fetch/XHR, WebSocket, GraphQL, Media
  and Errors filters; live search by domain/path/method/status/header/body.
- Accurate capture: method, URL, final request headers, cookies,
  Authorization, POST/PUT payload, status, response headers, response body,
  redirects, cache state, duration, size and remote IP when the engine
  exposes it.
- WebSocket handshake plus best-effort frame capture; SSE message capture.
- Request detail: Overview, Request, Response and Code tabs.
- Code snippets: cURL, Python requests/httpx, JavaScript fetch, Axios,
  Node.js fetch, PHP cURL, Java/Kotlin OkHttp, Go, Dart, Rust, PowerShell
  and wget.
- Secrets are redacted by default; tap **Secrets ON** only when you really
  want tokens/cookies in a snippet.
- Edit-free replay of a captured request, HAR export, copy/share.
- Performance guards for smooth browsing: batched capture events, bounded
  capture list, capped request/response bodies, and no body copying for
  script/style/image/media/font downloads. Body capture can be turned off
  for very heavy pages.

## Build

GitHub Actions builds the APK:

1. Create/open the `J4K-iTeach/Pazec` repository.
2. Upload this source.
3. Add `.github/workflows/build-pazec.yml` if the GitHub App cannot upload
   workflow files.
4. Run **Actions → Build Pazec V0.1 → Run workflow**.
5. Download the **Pazec V0.1 APK** artifact, extract it, and install
   `Pazec-V0.1-BETA.apk`.

Local build requires JDK 17, Android SDK 36 and Gradle 8.11.1:

```bash
gradle :app:assembleDebug
```

V0.1 is arm64-v8a only for a smaller, faster APK on modern phones and is
debug-signed. A permanent signing key is required before public release
updates can install over each other reliably.

## Privacy

Captures stay on-device. Pazec has no account and no cloud upload. Captured
headers and bodies can contain passwords and tokens — review HAR exports and
snippets before sharing them.
