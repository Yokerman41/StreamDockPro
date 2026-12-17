# Stream Dock Pro `v3.1.0`

Plataforma profesional de control remoto, automatización de escritorio y superficie táctil interactiva multi-dispositivo para **Windows, Android y Navegador Web (LAN)**, impulsada por un núcleo asíncrono en **Rust** con aislamiento por dispositivo y latencia cero.

---

## 🌐 Página Web Oficial y Manual de Usuario

* **Manual de Usuario (Markdown)**: Consulta [`MANUAL_USUARIO.md`](./MANUAL_USUARIO.md) directamente en GitHub o tu editor.
* **Manual Web Interactivo (con buscador, índice y modo Claro/Oscuro)**: Abre [`manual.html`](./manual.html) o visita [https://yokerman41.github.io/StreamDockPro/manual.html](https://yokerman41.github.io/StreamDockPro/manual.html).
* **Página Web Oficial (Landing Page + Demo Interactiva)**: Abre [`index.html`](./index.html) o visita [https://yokerman41.github.io/StreamDockPro/](https://yokerman41.github.io/StreamDockPro/).

---

## 📦 Descargas Oficiales (`v3.1.0`)

<p>
  <a href="https://apps.microsoft.com/detail/9NPG5ZWC1P77">
    <img src="https://get.microsoft.com/images/es-es%20dark.svg" width="200" alt="Descargar en Microsoft Store" />
  </a>
</p>

Instala **Stream Dock Pro** desde [**Microsoft Store (Recomendado)**](https://apps.microsoft.com/detail/9NPG5ZWC1P77), o descarga los binarios directos desde [**Releases**](https://github.com/Yokerman41/StreamDockPro/releases/latest) y la carpeta [`dist/`](./dist):

| Plataforma | Descarga | Descripción |
| :--- | :--- | :--- |
| **Windows (Microsoft Store · Recomendado)** | [**Descargar en Microsoft Store**](https://apps.microsoft.com/detail/9NPG5ZWC1P77) | Versión oficial `v3.1.0` certificada y firmada por Microsoft (sin avisos de SmartScreen, actualizaciones automáticas y ADB USB integrado). |
| **Windows (Instalador Directo)** | [`StreamDockPro_Instalador.exe`](./dist/StreamDockPro_Instalador.exe) | Instalador gráfico `v3.1.0` todo-en-uno con Editor de PC estilo macOS + Servidor Rust silencioso + ADB USB integrado (`adb.exe` y DLLs) y accesos directos. |
| **Windows (Portable)** | [`StreamDockPro.exe`](./dist/StreamDockPro.exe) | Ejecutable único portable `v3.1.0` con el Servidor Rust y Web Deck embebidos automáticamente. |
| **Android (APK Firmado)** | [`StreamDockPro.apk`](./dist/Android/StreamDockPro.apk) | Aplicación Android `v3.1.0` (`1.62 MB`, firmada en producción, R8 optimizada) lista para instalar en teléfonos o tablets. |
| **Web Deck (Cero Instalación)** | `http://<IP-DE-TU-PC>:8081/` | Incluido en el servidor de Windows: úsalo en cualquier teléfono, tablet, iPad o navegador en tu red Wi-Fi con PIN permanente de 6 dígitos. |

---

## ✨ Novedades Principales en `v3.1.0`

* **🎨 Sistema de Iconos Vectoriales Híbrido (PC, Android y Web Deck)**: Iconos vectoriales limpios de estudio y **60 logos de marca** nítidos sincronizados en todas las plataformas.
* **🌐 Catálogo de 58 Páginas Populares en «Abrir URL» + Arrastrar y Soltar**: 7 categorías (*Streaming, Redes, IA, Productividad, Buscadores, Gaming y Compras*) con buscador en vivo, filtros por categoría, colores/logos oficiales automáticos y **drag & drop** tanto desde el catálogo como desde enlaces arrastrados del navegador.
* **🪟 Arrastrar Apps desde el Menú Inicio de Windows 10/11 (UWP / MSIX / `.lnk` / `.exe`)**: Resolución nativa vía COM `IShellItem2` (`shell:AppsFolder\AUMID`), extracción automática de icono en alta calidad y lanzamiento nativo desde Rust.
* **🔊 Motor Soundboard Monocanal Instantáneo**: Cualquier pulsación corta al instante el sonido anterior y reinicia el clip desde `0:00` sin solapamientos ni ecos.
* **🔤 Tipografía Inter v4.1 Embebida y Controles de Ventana Rediseñados**: Escala visual más legible y botones circulares de color a la derecha con iconos vectoriales siempre visibles (`−`, `□`, `×`).
* **🔒 Instancia Única Inteligente en Windows**: Evita abrir dos instancias simultáneas de Stream Dock Pro, muestra una advertencia localizada en los 5 idiomas y restaura automáticamente la ventana activa desde la bandeja del sistema.
* **🌐 Web Deck LAN Permanente + 🎚️ Audio Hub Completo + 🎥 OBS / TikTok LIVE / Voicemeeter**: Todo el núcleo `v3.0` (Web Deck LAN con PIN de 6 dígitos, cuadrículas `1×1`–`8×8`, barras de volumen simultáneas, acciones secundarias y doble toque universales para juegos/launchers, 104 atajos Windows, Monitor PC y Administrador de Tareas).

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
├── crear_ejecutable_pc.bat  # Empaquetador del ejecutable único e instalador Windows v3.1.0
├── crear_apk_android.bat    # Compilador y exportador del APK firmado de Android
└── dist/                    # Binarios compilados v3.1.0 listos para descargar
```

---

## 🛠️ Compilación y Firma Digital desde el Código Fuente

* **Generar Ejecutable Único e Instalador de PC (`v3.1.0`)**:
  Ejecuta `crear_ejecutable_pc.bat` (genera `dist\StreamDockPro.exe` y `dist\StreamDockPro_Instalador.exe` con ADB embebido).
* **Generar Paquete MSIX para Microsoft Store**:
  Ejecuta `crear_msix_store.bat` o `packaging\build-msix.ps1` (o dispara el workflow `.github/workflows/release-windows-msix.yml` en GitHub Actions).
* **Generar APK y AAB Firmados de Android (`v3.1.0`)**:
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
