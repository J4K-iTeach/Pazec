# Security

Pazec captures network traffic only from sites opened inside Pazec. Captured
requests can contain cookies, Authorization headers, passwords and personal
data.

- Captures are stored in memory on-device by default.
- Secrets are redacted in detail views and snippets unless the user taps
  **Secrets ON**.
- HAR exports contain full headers and bodies. Treat them as sensitive files
  and do not share them publicly.
- Do not commit signing keys, tokens, HAR captures or `.env` files.

Report security issues privately to the repository owner.
