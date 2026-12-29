# Security Policy

## Supported Versions

Only the latest release line receives security fixes:

| Version | Supported |
| :--- | :---: |
| `3.4.x` (current) | ✅ Yes |
| `< 3.4.0` | ❌ No |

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

- **Native LAN TLS 1.2/1.3 (`:8443`):** The Rust server generates and persists a self-signed ECDSA P-256 certificate (private key protected at rest with Windows DPAPI) serving `https://` and `wss://` on port `8443`. Android connects TLS-first on Wi-Fi with SHA-256 certificate pinning (TOFU + anti-downgrade protection). Set `STREAMDOCK_LAN_TLS_ONLY=1` to restrict plain HTTP/WS (`:8081`) exclusively to `127.0.0.1` loopback.
- **Anti-CSWSH & Anti-DNS-Rebinding:** `/ws`, `/mcp`, and `/internal/shutdown` validate `Host` against a strict local/LAN allowlist (blocking attacker domains resolving to `127.0.0.1`) and enforce `Origin` restrictions (`403 Forbidden`).
- **Per-boot local session token (`X-StreamDock-Token` / `Bearer`):** Required on loopback for Desktop Studio admin `/ws`, `/internal/shutdown`, and `/mcp` (which also rejects any browser `Origin` header).
- **Per-device 256-bit cryptographic identity:** Host approval (`require_approval = true` by default) issues a random 256-bit `device_token` stored via Windows DPAPI on PC and Android Keystore (AES-256-GCM) on Android. Reconnections prove possession via `device_proof = HMAC-SHA256(device_token, "device:<nonce>:<client_id>")`; a copied UUID alone is never trusted.
- **Strict server-side Web Deck enforcement:** Browser clients (`register_web_viewer`) are blocked from admin commands and `register_client`; every button action, macro, volume dock, and rotary dial event is validated strictly against the server's `WEB-DEVICE-MAIN` workspace.
- **PIN authentication & honest threat model:** Pairing PINs use per-connection `HMAC-SHA256` challenge-response (`pin_proof`) with constant-time comparison and per-IP brute-force lockout (5 attempts / 45s). Because a 6-digit PIN has only 1,000,000 combinations, HMAC alone prevents plaintext transit and replay but does **not** prevent offline cracking if captured over unencrypted `ws://`; LAN confidentiality against eavesdropping is provided by **TLS (`wss://:8443` / `https://:8443`)**.

For full technical details, see [`Docs/18_SECURITY.md`](./Docs/18_SECURITY.md) and [`CODE_SIGNING_POLICY.md`](./CODE_SIGNING_POLICY.md).
