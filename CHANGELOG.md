# Changelog

All notable changes to **Stream Dock Pro** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [Unreleased]

---

## [3.4.0] - 2026-12-29

### Security
- **Native LAN TLS 1.2/1.3 (`:8443` `https://` / `wss://`) + SHA-256 certificate pinning:** The Rust server generates and persists a self-signed ECDSA P-256 certificate (`%LOCALAPPDATA%\StreamDockPro\tls\server.crt` + DPAPI-encrypted `server.key.dat`) and serves TLS concurrently on `:8443` alongside `:8081` (configurable via `STREAMDOCK_TLS_PORT`, or strict `STREAMDOCK_LAN_TLS_ONLY=1` restricting `:8081` to `127.0.0.1` loopback). Android connects TLS-first on Wi-Fi with SHA-256 TOFU pinning and anti-downgrade protection (`LanTlsPinning.kt`), protecting pairing PINs and payloads against LAN eavesdropping and offline brute-force cracking.
- **Hardened `/mcp` endpoint & Anti-DNS-Rebinding across local routes:** `GET /mcp`, `POST /mcp`, `/ws`, and `/internal/shutdown` now enforce a strict `Host` allowlist (`is_allowed_server_host`) to block DNS-rebinding attacks; `/mcp` also rejects any browser `Origin` header (`403 Forbidden`) and requires the per-boot 256-bit local session token (`X-StreamDock-Token` or `Authorization: Bearer`, `401 Unauthorized`).
- **Cryptographic per-device 256-bit identity (`device_token` + `device_proof`):** Approved Android clients are no longer trusted by UUID alone. Manual approval on the PC issues a random 256-bit `device_token` persisted with Windows DPAPI on PC and Android Keystore (AES-256-GCM) on Android; reconnections prove possession via domain-separated `HMAC-SHA256(device_token, "device:<nonce>:<client_id>")` without transmitting the secret.

### Changed
- Advertised `tls_port` (`8443`) and `tls_fingerprint` (SHA-256) via UDP LAN beacons, `pairing_info`, and `web_access_info` (`https://<ip>:8443/`), with Desktop Studio displaying the HTTPS Web Deck URL automatically.
- Updated `Docs/18_SECURITY.md`, `SECURITY.md`, `README.md`, `MANUAL_USUARIO.md`, `index.html`, and `manual.html` with the accurate PIN + TLS threat model and `v3.4.0` security controls.

---

## [3.3.0] - 2026-12-29

### Security
- **Secure-by-default LAN pairing:** Enabled manual LAN approval (`require_approval = true`) by default on fresh installations and persisted both `require_approval` and `approved_client_uuids` atomically in `security.json`.
- **Anti-CSWSH WebSocket `Origin` validation:** `/ws` now rejects foreign, opaque (`null`), `file://`, or malformed `Origin` headers with `403 Forbidden` before upgrading.
- **Per-boot local admin token:** Generated a 256-bit session token (`%LOCALAPPDATA%\StreamDockPro\local_session.token`) required via `X-StreamDock-Token` on loopback `/ws` and `/internal/shutdown` for Desktop Studio admin privileges; browser tabs and USB ADB devices no longer inherit admin access.
- **Strict server-side Web Deck read-only enforcement:** Blocked browser clients from calling `register_client` and validated every Web Viewer `action`, `MULTI_ACTION` macro, volume dock (`position = -1`), and rotary dial event strictly against the server's `WEB-DEVICE-MAIN` workspace.
- **HMAC-SHA256 challenge-response PIN auth:** Added per-connection `auth_challenge` nonces so Android and Web Deck authenticate with `pin_proof = HMAC-SHA256(pin, "<nonce>:<client_id>")` instead of transmitting plaintext PINs over `ws://`.
- **Fail-fast Android release signing:** Removed silent fallback to the debug keystore in `app/app/build.gradle.kts` and `.github/workflows/release-android.yml`.

### Added
- Automated GitHub Actions CI workflow (`.github/workflows/ci.yml`) running `cargo test`, `node --check`, `dotnet test`, and `./gradlew testDebugUnitTest` on pushes and pull requests, plus test gates in Windows and Android release workflows.
- Repository community and governance documentation: `SECURITY.md`, `CONTRIBUTING.md`, and `CHANGELOG.md`.

### Changed
- Modularized Android `ButtonConfigDialog.kt` (2,756 → 1,019 lines) into focused Compose modules (`ButtonConfigCatalogs.kt`, `ButtonConfigWidgets.kt`, `ButtonConfigObsLiveSection.kt`, `ButtonConfigSpecialtySections.kt`).
- Modularized WPF `MainWindow.xaml` (4,381 → 1,464 lines) by extracting 6 MVVM `UserControl`s under `StreamDockWinUI/Views/Panels/`.
- Stopped tracking compiled release binaries (`dist/StreamDockPro.exe`, `dist/StreamDockPro_Instalador.exe`, `dist/Android/StreamDockPro.apk`) and ignored `app/memoria.md` in Git; updated download links in `README.md`, `index.html`, and `CODE_SIGNING_POLICY.md` to point to GitHub Releases.
- Updated `Docs/18_SECURITY.md`, `README.md`, `CODE_SIGNING_POLICY.md`, `MANUAL_USUARIO.md`, `Docs/`, and web pages to accurately reflect WPF (.NET 8), actual build scripts, realistic LAN/USB latency (< 5 ms), and implemented security controls.

---

## [3.2.0]

### Added
- Inline 270° rotary dial controls across PC, Android, and Rust for timeline scrubbing, zoom, scrolling, tab switching, and brush sizing.
- Windows DPAPI encryption + atomic file writes (`MoveFileExW`) for Rust secrets and workspace storage; AES-256-GCM via Android Keystore for pairing PINs.
- PIN brute-force rate limiting, loopback-only MCP server, modular `ws_server`, rotating logs, and `/internal/shutdown`.
- Always-visible window controls (Minimize / Maximize / Close) in Desktop Studio and expanded unit test suites across Rust, WPF, and Android.

---

## [3.1.0]

### Added
- Hybrid vector icon catalog (60 brand logos), 58-site URL catalog, and Windows Start Menu / UWP drag-and-drop support.
- Single-channel instant Soundboard, single-instance protection, permanent LAN Web Deck with 6-digit PIN, and Floating Virtual Deck (`Ctrl+Alt+Space`).
- OBS Studio WebSocket v5, StreamElements SE.Live (Vertical & Multi-Canvas), TikTok LIVE Studio, and Voicemeeter integrations.
