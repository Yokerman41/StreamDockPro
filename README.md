# Stream Dock Pro `v3.0.0`

Plataforma profesional de control remoto, automatización de escritorio y superficie táctil interactiva multi-dispositivo para **Windows, Android y Navegador Web (LAN)**, impulsada por un núcleo asíncrono en **Rust** con aislamiento por dispositivo y latencia cero.

---

## 🌐 Página Web Oficial y Manual de Usuario

* **Manual de Usuario (Markdown)**: Consulta [`MANUAL_USUARIO.md`](./MANUAL_USUARIO.md) directamente en GitHub o tu editor.
* **Manual Web Interactivo (con buscador, índice y modo Claro/Oscuro)**: Abre [`manual.html`](./manual.html) o visita [https://yokerman41.github.io/StreamDockPro/manual.html](https://yokerman41.github.io/StreamDockPro/manual.html).
* **Página Web Oficial (Landing Page + Demo Interactiva)**: Abre [`index.html`](./index.html) o visita [https://yokerman41.github.io/StreamDockPro/](https://yokerman41.github.io/StreamDockPro/).

---

## 📦 Descargas Oficiales (`v3.0.0`)

<p>
  <a href="https://apps.microsoft.com/detail/9NPG5ZWC1P77">
    <img src="https://get.microsoft.com/images/es-es%20dark.svg" width="200" alt="Descargar en Microsoft Store" />
  </a>
</p>

Instala **Stream Dock Pro** desde [**Microsoft Store (Recomendado)**](https://apps.microsoft.com/detail/9NPG5ZWC1P77), o descarga los binarios directos desde [**Releases**](https://github.com/Yokerman41/StreamDockPro/releases/latest) y la carpeta [`dist/`](./dist):

| Plataforma | Descarga | Descripción |
| :--- | :--- | :--- |
| **Windows (Microsoft Store · Recomendado)** | [**Descargar en Microsoft Store**](https://apps.microsoft.com/detail/9NPG5ZWC1P77) | Versión oficial `v3.0.0` certificada y firmada por Microsoft (sin avisos de SmartScreen, actualizaciones automáticas y ADB USB integrado). |
| **Windows (Instalador Directo)** | [`StreamDockPro_Instalador.exe`](./dist/StreamDockPro_Instalador.exe) | Instalador gráfico `v3.0.0` todo-en-uno con Editor de PC estilo macOS + Servidor Rust silencioso + ADB USB integrado (`adb.exe` y DLLs) y accesos directos. |
| **Windows (Portable)** | [`StreamDockPro.exe`](./dist/StreamDockPro.exe) | Ejecutable único portable `v3.0.0` con el Servidor Rust y Web Deck embebidos automáticamente. |
| **Android (APK Firmado)** | [`StreamDockPro.apk`](./dist/Android/StreamDockPro.apk) | Aplicación Android `v3.0.0` (`1.62 MB`, firmada en producción, R8 optimizada) lista para instalar en teléfonos o tablets. |
| **Web Deck (Cero Instalación)** | `http://<IP-DE-TU-PC>:8081/` | Incluido en el servidor de Windows: úsalo en cualquier teléfono, tablet, iPad o navegador en tu red Wi-Fi con PIN permanente de 6 dígitos. |

---

## ✨ Novedades Principales en `v3.0.0`

* **🌐 Web Deck LAN Permanente (Cero Instalación)**: Convierte cualquier teléfono (Android o iPhone), tablet o navegador en un Stream Dock táctil de solo control con **Panel Deck + 3 Barras de Volumen + Monitor PC en vivo**. Protegido con **PIN permanente de 6 dígitos** y confirmación en el PC, perfil fijo `WEB-DEVICE-MAIN` que nunca se borra, tema Claro/Oscuro y **modo horizontal lateral (`↻`)** para aprovechar el 100% de la pantalla.
* **🎮 Acciones Secundarias y Doble Toque Universales para Apps y Juegos**: Dentro de **`🚀 Abrir app`**, asigna acciones secundarias (pulsación larga) y doble toque ligadas estrictamente al programa del botón (*Traer al frente*, *Minimizar*, *Maximizar*, *Cerrar*, *Forzar cierre*, *Reiniciar*, *Silenciar audio WASAPI* y controles nativos para OBS, Spotify, TikTok LIVE y Voicemeeter). Incluye **Resolvedor Universal de Launchers** para **Epic Games / Fortnite (`.url`), Steam, Xbox / Game Pass (`gamelaunchhelper` → `cod.exe`), Battle.net, Riot, Rockstar, EA y Ubisoft**, emparejamiento inteligente en 4 niveles con lista negra de navegadores, tolerancia a anti-cheat de kernel (EAC/Ricochet/Vanguard) y selector en vivo **`🎯 Abierto`**.
* **🧩 Cuadrículas Personalizables por Perfil (`1×1` hasta `8×8`)**: Crea y redimensiona perfiles con las filas y columnas exactas que necesites desde el creador interactivo **`+ Nuevo`** o desde *Perfil Activo*, con sincronización exacta en Editor PC, Deck Flotante, Web Deck y App Android.
* **🖱️ Arrastrar y Soltar Universal + Guardado en Lote**: Arrastra cualquier acción de las 12 categorías o accesos directos del Escritorio directamente a cualquier tecla de la cuadrícula sin perder los cambios pendientes (`● Guardar (N)`).
* **🎚️ 3 Barras Deslizantes Verticales de Volumen Simultáneas**: Control táctil de `0%` a `100%` en tiempo real para **Audio PC**, **Spotify Exclusivo** y **Voicemeeter** (con selector de canal `Mic / VAIO / AUX / A1 / A2 / B1`) visibles simultáneamente en PC, Android y Web Deck.
* **🎛️ Comportamiento y Apariencia Independiente**: Tarjeta siempre visible en todas las categorías para *Confirmar manteniendo pulsado 1,2 s*, *Push-to-Talk*, *Alternar 2 estados visuales (ON / OFF)* y tamaño de tecla (*Ancho × Alto* `1..4`).
* **⌨️ 104 Atajos Oficiales de Windows + 🌐 Abrir URL + 🔊 Soundboard + 🪟 Deck Flotante (`Ctrl+Alt+Space`)**: Catálogo buscable de atajos Windows, apertura directa de sitios web, reproductor nativo de clips de audio MP3/WAV/OGG/M4A, perfiles portables `.sdprofile`, **Live Tally** en vivo, **Dial Rotatorio Virtual** en Android y servidor **MCP JSON-RPC 2.0** en `/mcp`.
* **🎥 OBS Studio + 🎵 TikTok LIVE Studio + 🎛️ Voicemeeter Banana + 📊 Monitor PC + 🧰 Administrador de Tareas**: Control completo de directos, mezcla de audio profesional, telemetría CPU/GPU/RAM/Red con colores por marca (NVIDIA/AMD/Intel) y gestión remota de procesos Windows con iconos reales.

---

## 🏗️ Estructura del Proyecto

```
StreamDockPro/
├── index.html               # Landing page interactiva oficial (Local & GitHub Pages)
├── manual.html              # Manual web interactivo con buscador y modo Claro/Oscuro
├── MANUAL_USUARIO.md        # Manual completo en Markdown con capturas
├── pc-companion-rust/       # Servidor Núcleo en Rust (Axum, Tokio, Win32, WASAPI, Web Deck, MCP)
├── pc-companion-winui/      # Editor GUI para Windows en WPF / C# (.NET 8)
├── app/                     # Aplicación Android en Kotlin + Jetpack Compose + Room
├── crear_ejecutable_pc.bat  # Empaquetador del ejecutable único e instalador Windows v3.0.0
├── crear_apk_android.bat    # Compilador y exportador del APK firmado de Android
└── dist/                    # Binarios compilados v3.0.0 listos para descargar
```

---

## 🛠️ Compilación y Firma Digital desde el Código Fuente

* **Generar Ejecutable Único e Instalador de PC (`v3.0.0`)**:
  Ejecuta `crear_ejecutable_pc.bat` (genera `dist\StreamDockPro.exe` y `dist\StreamDockPro_Instalador.exe` con ADB embebido).
* **Generar Paquete MSIX para Microsoft Store**:
  Ejecuta `crear_msix_store.bat` o `packaging\build-msix.ps1` (o dispara el workflow `.github/workflows/release-windows-msix.yml` en GitHub Actions).
* **Compilar y Firmar Localmente con Certum SimplySign / `signtool` + Inno Setup 6**:
  Ejecuta `firmar_local_inno.bat` o `packaging\sign-local.ps1`.
* **Generar APK y AAB Firmados de Android (`v3.0.0`)**:
  Ejecuta `crear_apk_android.bat` (genera `dist\Android\StreamDockPro.apk` firmado en producción y lo instala por ADB si hay un teléfono conectado) o `crear_aab_playstore.bat` (genera además `dist\Android\StreamDockPro.aab` para Google Play).
* Consulta la guía paso a paso completa en [`packaging/GUIA_FIRMA_DIGITAL.md`](./packaging/GUIA_FIRMA_DIGITAL.md).

---

## 🔐 Firma Digital y Política de Seguridad

* **Windows (Microsoft Store · Recomendado):** Paquete MSIX certificado y firmado oficialmente por Microsoft en [**Microsoft Store**](https://apps.microsoft.com/detail/9NPG5ZWC1P77) (sin advertencias de SmartScreen).
* **Android (`.apk` / `.aab`):** Firmado en producción (v1 + v2 + v3) con certificado propio (`CN=Yokerman, O=StreamDockPro, C=ES`, SHA-256 `07de9c35d4035170fdcd434acdb9b90a2470f4d64ebef56ea7ee97df32cbab01`).
* **Binarios directos `.exe`:** Compilados desde este repositorio abierto; para evitar advertencias de SmartScreen se recomienda instalar desde Microsoft Store.

Consulta la política completa de firma digital, verificación y privacidad en [`CODE_SIGNING_POLICY.md`](./CODE_SIGNING_POLICY.md).

---

## 📄 Licencia

Distribuido bajo licencia **MIT**. Consulta [`LICENSE`](./LICENSE) para más información.
