# Contributing to Stream Dock Pro

Thank you for your interest in contributing to **Stream Dock Pro**! This repository is a monorepo covering three platforms:

- `pc-companion-rust/` — Rust async companion server (Axum, Tokio, Win32, WASAPI, Web Deck, MCP).
- `pc-companion-winui/` — Windows Desktop Studio editor in **C# / WPF (.NET 8)** (retains the historical folder name).
- `app/` — Android client in **Kotlin + Jetpack Compose + Room**.

---

## Development Prerequisites

- **Rust:** `rustup` with stable toolchain (`x86_64-pc-windows-msvc` on Windows).
- **.NET:** `.NET 8.0 SDK` (for WPF Desktop Studio and xUnit tests).
- **Android:** JDK 21 (or Android Studio bundled JBR) and Android SDK API 36.
- **Node.js (optional):** for quick Web Deck JS syntax checks (`node --check pc-companion-rust/web/app.js`).

---

## Building & Running Tests Locally

All pull requests must pass unit tests across all three platforms (automated in `.github/workflows/ci.yml`):

```powershell
# 1. Rust server unit tests
cargo test --manifest-path pc-companion-rust/Cargo.toml

# 2. Web Deck JavaScript syntax check
node --check pc-companion-rust/web/app.js

# 3. Windows WPF Desktop Studio tests (xUnit)
dotnet test pc-companion-winui/StreamDockWinUI.Tests/StreamDockWinUI.Tests.csproj -p:EmbedRustServer=false

# 4. Android unit tests
cd app
.\gradlew.bat testDebugUnitTest
```

> **Note on Android Release Signing:** Release tasks (`assembleRelease`, `bundleRelease`) intentionally fail fast when production signing credentials (`app/keystore.properties` or `ANDROID_KEYSTORE_*` environment variables) are absent. Use `assembleDebug` and `testDebugUnitTest` for local development and PRs.

---

## Pull Request Guidelines

1. Fork the repository and create a focused feature/fix branch from `main`.
2. Keep changes scoped and well-tested; add unit tests for new protocol messages, security checks, or core logic.
3. **Do not commit** compiled binaries (`.exe`, `.apk`, `.aab`, `.msix`), keystores (`*.jks`, `keystore.properties`), or personal scratch notes. Release binaries are distributed via GitHub Releases and Microsoft Store.
4. Keep documentation (`README.md`, `Docs/`, `CHANGELOG.md`) accurate when modifying behavior or protocol contracts.
5. For security issues, follow [`SECURITY.md`](./SECURITY.md) instead of opening a public PR or issue.
