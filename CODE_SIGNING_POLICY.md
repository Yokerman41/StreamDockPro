# Code signing policy

Free code signing provided by [SignPath.io](https://signpath.io/), certificate by [SignPath Foundation](https://signpath.org/).

---

## Scope of Signed Artifacts

This policy applies to official Windows release binaries and installers published on the [Stream Dock Pro GitHub Releases](https://github.com/Yokerman41/StreamDockPro/releases) page:

* `StreamDockPro.exe` — Windows Desktop Studio GUI (`.NET 8` / WPF).
* `pc-companion-rust.exe` — Local LAN/USB companion server (`Rust`).
* `StreamDockPro_Setup_<version>.exe` — Official Windows installer built with Inno Setup.

All signed releases are compiled exclusively from this public repository using reproducible **GitHub-hosted Windows runners** (`.github/workflows/release-windows-signpath.yml`). Third-party binaries (such as Google Android Platform Tools `adb.exe`, already signed by Google) are never re-signed with the SignPath Foundation certificate.

---

## Team Roles & Responsibilities

All team members maintain Multi-Factor Authentication (MFA) enabled on both GitHub and SignPath.io.

* **Authors / Committers:** [@Yokerman41](https://github.com/Yokerman41) — Authorized to push commits and maintain source code and CI workflows.
* **Reviewers:** [@Yokerman41](https://github.com/Yokerman41) — Reviews all pull requests, dependency updates, and release diffs before merging to `main`.
* **Approvers:** [@Yokerman41](https://github.com/Yokerman41) — Manually reviews and approves every production signing request in SignPath.io before release artifacts are published.

---

## Privacy & User Control Policy

* **100% Local Operation — Zero Telemetry:** Stream Dock Pro operates exclusively on the user's local machine and local area network (Wi-Fi LAN / USB ADB). It does **not** collect, track, or transmit personal data, analytics, usage telemetry, or credentials to any external servers.
* **Explicit Opt-In for System Changes:** Optional Windows startup integration (*Inicio con Windows*) is disabled by default and controlled explicitly by the user inside the application.
* **Clean Uninstallation:** The official Windows installer registers a standard entry in *Windows Installed Apps / Control Panel* with a complete uninstaller that cleanly removes application files and shortcuts.
