# Security Policy

## Supported Versions

Only the latest release line receives security fixes:

| Version | Supported |
| :--- | :---: |
| `3.2.x` (current) | ✅ Yes |
| `< 3.2.0` | ❌ No |

---

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for security vulnerabilities.

Instead, report vulnerabilities privately through **GitHub Security Advisories**:
- Open the repository's **Security → Advisories → Report a vulnerability** page:  
  `https://github.com/Yokerman41/StreamDockPro/security/advisories/new`

Include as much detail as possible so we can reproduce and fix the issue quickly:
1. Affected component (`pc-companion-rust`, `pc-companion-winui`, `app` Android, or Web Deck).
2. Clear reproduction steps or proof-of-concept payload.
3. Expected vs. actual security impact.

### Response Timeline
- **Acknowledgement:** within 72 hours.
- **Triage & fix plan:** within 7 days.
- **Coordinated disclosure:** once a patched release is published.

---

## Security Architecture Summary

Stream Dock Pro is designed for **100% local operation** (loopback, USB ADB, and private Wi-Fi LAN) with zero cloud telemetry:

- **Secure-by-default LAN access:** New LAN devices require host approval (`require_approval = true` by default) and/or a pairing PIN, persisted in `security.json`.
- **Anti-CSWSH & local admin token:** `/ws` validates HTTP `Origin` headers (rejecting foreign/opaque origins with `403 Forbidden`). Desktop Studio admin privileges and `/internal/shutdown` require loopback access without `Origin` plus a per-boot 256-bit `X-StreamDock-Token`.
- **Strict server-side Web Deck enforcement:** Browser clients (`register_web_viewer`) are blocked from admin commands and `register_client`; every button action, macro, volume dock, and rotary dial event is validated strictly against the server's `WEB-DEVICE-MAIN` workspace.
- **Challenge-response PIN authentication:** PIN verification uses a per-connection random `nonce` with `HMAC-SHA256(pin, "<nonce>:<client_id>")` and constant-time comparison, plus per-IP brute-force lockout (5 attempts / 45s).
- **Secrets at rest:** Windows secrets use DPAPI with atomic writes (`MoveFileExW`); Android pairing PINs use AES-256-GCM backed by Android Keystore and are excluded from cloud backups.

> **Known limitation:** LAN WebSocket traffic currently runs over `ws://` on private networks (PINs are protected via HMAC-SHA256 challenge-response rather than plaintext). Native `wss://` (TLS) support for LAN connections is planned for a future release.

For full technical details, see [`Docs/18_SECURITY.md`](./Docs/18_SECURITY.md) and [`CODE_SIGNING_POLICY.md`](./CODE_SIGNING_POLICY.md).
