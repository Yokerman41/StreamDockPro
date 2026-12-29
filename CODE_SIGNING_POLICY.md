# Code Signing & Security Policy

This document describes how official **Stream Dock Pro** releases are built, signed, verified, and distributed.

---

## Official Signed Distribution Channels

### 1. Windows — Microsoft Store (Recommended)
* **Store Listing:** [StreamDockPro on Microsoft Store](https://apps.microsoft.com/detail/9NPG5ZWC1P77)
* **Package Identity:** `Yokerman.StreamDockPro` (`Publisher: CN=8998D2E0-78ED-4C52-A35D-37BC65119957`)
* **Signing:** Certified and digitally signed by **Microsoft Store** upon submission. Packages are built from this public repository using reproducible GitHub Actions runners (`.github/workflows/release-windows-signpath.yml`).

### 2. Android — Production Release (`.apk` & `.aab`)
* **Distribution:** Direct release `StreamDockPro.apk` (published on [GitHub Releases](https://github.com/Yokerman41/StreamDockPro/releases/latest)) and Google Play App Bundle (`StreamDockPro.aab`), built reproducibly via `.github/workflows/release-android.yml`.
* **Signing Schemes:** APK Signature Scheme v1, v2, and v3 (RSA 4096-bit).
* **Certificate Subject:** `CN=Yokerman, O=StreamDockPro, C=ES`
* **SHA-256 Fingerprint:** `07de9c35d4035170fdcd434acdb9b90a2470f4d64ebef56ea7ee97df32cbab01`
* **SHA-1 Fingerprint:** `2a4ec5c0b0254d2b12391bae81b7aaf612d6dad3`

### 3. Direct Windows Binaries (`.exe` Portable & Installer)
* Direct `.exe` files (`StreamDockPro.exe`, `StreamDockPro_Instalador.exe`, published on [GitHub Releases](https://github.com/Yokerman41/StreamDockPro/releases/latest)) are compiled from this open-source repository as an offline/portable alternative and are currently **unsigned** (Windows SmartScreen may show an unknown publisher warning).
* For a Microsoft-signed installation without SmartScreen warnings, install via **Microsoft Store**.
* Third-party binaries bundled for USB support (Google Android Platform Tools `adb.exe` / DLLs) retain their original Google signature and are never re-signed.

---

## Maintainer & Release Controls

* **Maintainer / Release Approver:** [@Yokerman41](https://github.com/Yokerman41)
* All private signing keys are stored outside Git and protected with Multi-Factor Authentication (MFA) and encrypted GitHub Actions secrets.

---

## Privacy & User Control Policy

* **100% Local Operation — Zero Telemetry:** Stream Dock Pro operates exclusively on the user's local machine and local area network (Wi-Fi LAN / USB ADB). It does **not** collect, track, or transmit personal data, analytics, usage telemetry, or credentials to any external servers.
* **Explicit Opt-In for System Changes:** Optional Windows startup integration (*Inicio con Windows*) is disabled by default and controlled explicitly by the user inside the application.
* **Clean Uninstallation:** Both the Microsoft Store MSIX package and the standalone Windows installer support clean, complete uninstallation from *Windows Installed Apps*.
