# Guía de Firma Digital y Distribución Sin Advertencias (SmartScreen & Control Inteligente de Aplicaciones)

Este proyecto está preparado para los **3 métodos oficiales** de firma digital y distribución en Windows 10/11:

1. **Microsoft Store (MSIX)** — *Gratis para desarrolladores individuales · 0 pantallas azules y 0 bloqueos de Smart App Control desde el día 1*.
2. **SignPath Foundation + GitHub Actions** — *Gratis para proyectos Open Source · Firma automática en nube HSM de todos los `.exe` e instalador Inno Setup*.
3. **Certum Open Source (SimplySign) / Certificado OV Local + Inno Setup (`signtool`)** — *Económico a nivel mundial (~$40–$80 USD/año) · Firma local con tu propio nombre*.

---

## Opción 1 — Microsoft Store (MSIX)

> **Ventaja:** Microsoft re-firma tu `.msix` al publicarlo. Los usuarios descargan e instalan sin ninguna advertencia de SmartScreen ni bloqueo de Control inteligente de aplicaciones.

### Pasos en Microsoft Partner Center
1. Crea tu cuenta gratuita de desarrollador individual en [Microsoft Partner Center](https://partner.microsoft.com/dashboard/windows/overview) (requiere verificación de identidad).
2. Haz clic en **Crear una aplicación nueva** y reserva el nombre **`Stream Dock Pro`**.
3. Ve a **Administración de productos → Identidad de producto** y copia estos 3 valores exactos:
   * `Nombre` (ej. `12345Yokerman41.StreamDockPro`)
   * `Publicador` (ej. `CN=XXXXXXXX-XXXX-XXXX-XXXX-XXXXXXXXXXXX`)
   * `Nombre para mostrar del publicador` (ej. `Tu Nombre`)
4. Configura esos 3 valores en **GitHub → Settings → Secrets and variables → Actions → Variables**:
   * `MSIX_PACKAGE_NAME`
   * `MSIX_PUBLISHER`
   * `MSIX_PUBLISHER_DISPLAY_NAME`
5. Ejecuta el workflow **Build & Sign Windows Release (MSIX + SignPath Foundation)** en la pestaña **Actions** de GitHub (o ejecuta localmente `.\crear_msix_store.bat` si tienes Windows SDK instalado vía `winget install Microsoft.WindowsSDK.10.0.26100`).
6. Descarga el artefacto `streamdockpro-msix-store-<version>` (`StreamDockPro_<version>_x64.msix`) y súbelo directamente en Partner Center (**Paquetes**).
   * En **Propiedades / Capacidades restringidas**, explica brevemente que `runFullTrust` se usa para controlar atajos, audio WASAPI, ventanas locales y WebSocket en `localhost`/LAN.

---

## Opción 2 — SignPath Foundation + GitHub Actions (Gratis Open Source)

> **Ventaja:** Firma digital OV en la nube sin costo para tus releases públicos de GitHub (`StreamDockPro.exe`, `pc-companion-rust.exe` y `StreamDockPro_Setup_<version>.exe`).

### Prerrequisitos ya incluidos en este repositorio
* Licencia OSI aprobada: [`LICENSE`](../LICENSE) (MIT).
* Política obligatoria publicada: [`CODE_SIGNING_POLICY.md`](../CODE_SIGNING_POLICY.md), enlazada desde [`README.md`](../README.md) e [`index.html`](../index.html).
* Workflow 100% reproducible en runners oficiales de GitHub (`windows-latest`): [`.github/workflows/release-windows-signpath.yml`](../.github/workflows/release-windows-signpath.yml).

### Pasos para activar SignPath Foundation
1. Verifica que tienes **2FA (Autenticación en 2 factores)** activa en tu cuenta de GitHub.
2. Ejecuta **al menos una vez** el workflow `Build & Sign Windows Release` en GitHub Actions (pestaña **Actions → Run workflow**) para demostrar builds públicos reproducibles antes de enviar la solicitud.
3. Envía la solicitud gratuita en [SignPath Foundation](https://signpath.org/terms) (Open Source Program), indicando:
   * Repositorio: `https://github.com/Yokerman41/StreamDockPro`
   * Política de firma: `https://github.com/Yokerman41/StreamDockPro/blob/main/CODE_SIGNING_POLICY.md`
4. Una vez aprobado, en tu panel de **SignPath.io**:
   * Vincula el **Trusted Build System → GitHub.com** e instala la GitHub App de SignPath en el repo.
   * Crea el proyecto (ej. slug `streamdockpro`) y dos **Artifact Configurations**:
     * `zip-binaries` (`<zip-file>` que firma `StreamDockPro.exe` y `pc-companion-rust.exe`).
     * `zip-installer` (`<zip-file>` que firma `StreamDockPro_Setup_*.exe`).
   * Crea un usuario CI con permiso *Submitter* y genera su `API Token`.
5. En **GitHub → Settings → Secrets and variables → Actions**:
   * **Secret:**
     * `SIGNPATH_API_TOKEN` = tu API token de SignPath
   * **Variables:**
     * `SIGNPATH_ORG_ID` = tu Organization ID de SignPath
     * `SIGNPATH_PROJECT_SLUG` = `streamdockpro`
     * `SIGNPATH_APP_ARTIFACT_CONFIG` = `zip-binaries`
     * `SIGNPATH_INSTALLER_ARTIFACT_CONFIG` = `zip-installer`
     * `SIGNPATH_ENABLED` = `true`
6. Al publicar un tag (`git tag v3.0.1 && git push origin v3.0.1`) o lanzar el workflow manualmente, GitHub compila todo, envía las solicitudes a SignPath (donde apruebas en 1 clic) y te entrega `streamdockpro-windows-signed-<version>` con todos los `.exe` firmados + `SHA256SUMS.txt`.

---

## Opción 3 — Certum Open Source (SimplySign) / Certificado OV Local + Inno Setup (`signtool`)

> **Ventaja:** Firma digital con tu propio nombre (`Open Source Developer, Tu Nombre`), disponible globalmente sin necesitar empresa en EE. UU./UE.

### Requisitos en tu PC Windows (instalación en 1 comando)
```powershell
winget install Microsoft.WindowsSDK.10.0.26100
winget install JRSoftware.InnoSetup
```

### Pasos para compilar y firmar todo de adentro hacia afuera
1. Adquiere tu certificado **Certum Open Source Code Signing** (en la nube **SimplySign**) y completa la validación de identidad.
2. Abre la app **SimplySign Desktop** en Windows e inicia sesión con tu código 2FA móvil (esto monta automáticamente tu certificado en el almacén de certificados de Windows).
3. Ejecuta desde la raíz del proyecto:
   ```powershell
   .\packaging\sign-local.ps1 -Version "3.0.0"
   ```
   *(o haz doble clic en `firmar_local_inno.bat`; si tienes varios certificados, pasa `-Thumbprint "HUELLA_SHA1"`).*
4. El script firma automáticamente en el orden exacto exigido por **Control inteligente de aplicaciones (SAC)**:
   1. `pc-companion-rust.exe` (servidor Rust)
   2. `StreamDockPro.exe` (versión instalada side-by-side + versión portable única)
   3. `StreamDockPro_Setup_<version>.exe` y su desinstalador interno `unins000.exe` (Inno Setup 6)
   4. Todos con **SHA-256 + Sello de tiempo RFC 3161** (`http://timestamp.digicert.com`) y verificación automática `signtool verify /pa /v`.

---

## Paso Final Recomendado (para SmartScreen)

Cuando publiques cada nueva versión firmada fuera de Microsoft Store (Opción 2 u Opción 3), sube el instalador firmado en:
* [Microsoft Security Intelligence — Submit a file for malware analysis](https://www.microsoft.com/en-us/wdsi/filesubmission) → selecciona **Software developer** → marca que es software legítimo (falso positivo / nueva versión firmada). Esto acelera drásticamente la reputación en Windows SmartScreen y Defender.

---

## Android — Firma de Producción (`.APK` y `.AAB`) para Google Play, F-Droid y GitHub

A diferencia de Windows, en Android **no** necesitas comprar un certificado comercial: usas tu propio **Keystore de producción (`streamdockpro-release.jks`, RSA 4096-bit)** con firma **v1 + v2 + v3**.

> **Respaldo obligatorio:** Guarda tu carpeta `C:\Users\<TuUsuario>\StreamDockPro-Keys\` en un gestor de contraseñas o nube privada. **Nunca** la subas a Git (ya está bloqueada en `.gitignore`).

### 1. Generar el Keystore local (una sola vez)
```powershell
.\packaging\android\crear_keystore.ps1
```
Esto crea:
* `C:\Users\<TuUsuario>\StreamDockPro-Keys\streamdockpro-release.jks`
* `C:\Users\<TuUsuario>\StreamDockPro-Keys\RESPALDO_IMPORTANTE.txt` (con huella SHA-256 y credenciales)
* `C:\Users\<TuUsuario>\StreamDockPro-Keys\ANDROID_KEYSTORE_BASE64.txt` (para GitHub Secrets)
* `app/keystore.properties` (ignorado por `.gitignore`)

### 2. Compilar `.APK` y `.AAB` firmados en producción
```powershell
.\packaging\android\build-android-release.ps1
```
*(o doble clic en `crear_aab_playstore.bat` / `crear_apk_android.bat`)*:
* `dist\Android\StreamDockPro.apk` — Firmado con tu clave `release` (listo para GitHub Releases, Samsung Galaxy Store e instalación directa).
* `dist\Android\StreamDockPro.aab` — Android App Bundle firmado con tu clave `release` (listo para **Google Play Console**).

### 3. Activar firma automática en GitHub Actions (`.github/workflows/release-android.yml`)
Agrega estos 4 **Secrets** en **GitHub → Settings → Secrets and variables → Actions → Secrets**:
* `ANDROID_KEYSTORE_BASE64` — Contenido exacto de `ANDROID_KEYSTORE_BASE64.txt`
* `ANDROID_KEYSTORE_PASSWORD` — Tu contraseña del keystore
* `ANDROID_KEY_ALIAS` — `streamdockpro`
* `ANDROID_KEY_PASSWORD` — Tu contraseña de la clave (igual que el keystore)

### 4. Canales recomendados para evitar alertas de Play Protect
* **Google Play Console (`.aab`):** Pago único de \$25 USD. Sube `StreamDockPro.aab` con **Play App Signing** activo → 0 avisos de Play Protect en todos los Android.
* **F-Droid / IzzyOnDroid (Gratis Open Source):** Licencia MIT + repo público en GitHub.
* **Samsung Galaxy Store (Gratis):** Acepta directamente tu `StreamDockPro.apk` firmado con clave `release`.

