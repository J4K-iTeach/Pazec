# Pazec V0.2 phone test checklist

Install `Pazec-V0.2-BETA.apk`, open Pazec, then test in order:

1. Home page loads and the top chip says Capture ON.
2. Tap **Test capture** (example.com), then **Network**. Document request is listed.
3. Open `https://httpbin.org/get`, then Network → API. Response JSON is visible.
4. Open a login/API site you own, submit a form, then Network → API. Check POST payload, headers and response.
5. Tap a request → Code. Test cURL, Python and JavaScript fetch snippets. Secrets should be redacted until Secrets ON.
6. Tap Replay on a safe GET request. A replay entry appears with status/body.
7. Turn on any VPN app, reopen Pazec, tap VPN / Loc → IP check. Site shows VPN IP/location and Network still captures.
8. Tools → Location preset → Singapore. Page reloads and chip shows Singapore.
9. Desktop mode toggle reloads the page in desktop layout.
10. Tap **UA**, choose iPhone 16 Pro Max, then Tools → Check my User-Agent. Repeat with Windows 11 Chrome and Samsung Galaxy S24 Ultra.
11. Tools → Custom User-Agent, paste a UA, apply, and check it. Reset to Pazec default after.
12. Test private tab, bookmark/history, QR code, translate, view source, JavaScript toggle and tracking-protection toggle.
13. Tools → Import cURL and replay with a safe GET cURL command.
14. Export HAR and confirm the saved path toast appears.

Report screenshots for: icon crop, home UI, Network list, request detail, and any site that does not load.
