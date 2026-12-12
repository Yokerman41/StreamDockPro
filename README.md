# Stream Dock Pro `v2.1.0`

Plataforma profesional de control remoto, automatización de escritorio y superficie táctil interactiva multi-dispositivo para Windows y Android, basada en una arquitectura **Cliente-Servidor asíncrona** en tiempo real con **Aislamiento por `ClientContext`**.

---

## 🌐 Página Web Oficial y Manual de Usuario

* **Manual de Usuario (Markdown)**: Consulta [`MANUAL_USUARIO.md`](./MANUAL_USUARIO.md) directamente en GitHub o tu editor.
* **Manual Web Interactivo (con buscador, índice y modo Claro/Oscuro)**: Abre [`manual.html`](./manual.html) o visita [https://yokerman41.github.io/StreamDockPro/manual.html](https://yokerman41.github.io/StreamDockPro/manual.html).
* **Página Web Local**: Abre directamente [`index.html`](./index.html) en tu navegador (incluye una demo interactiva del Stream Dock y de las barras deslizantes verticales de volumen).
* **GitHub Pages**: [https://yokerman41.github.io/StreamDockPro/](https://yokerman41.github.io/StreamDockPro/)

---

## 📦 Descargas Directas (`v2.1.0`)

Puedes descargar el instalador de Windows y el APK de Android directamente desde la sección [**Releases**](https://github.com/Yokerman41/StreamDockPro/releases/latest) o desde la carpeta [`dist/`](./dist):

| Plataforma | Archivo | Descripción |
| :--- | :--- | :--- |
| **Windows (Instalador)** | [`StreamDockPro_Instalador.exe`](./dist/StreamDockPro_Instalador.exe) | Instalador gráfico todo-en-uno con Editor de PC estilo macOS + Servidor Rust silencioso + ADB USB integrado (`adb.exe` y DLLs) y accesos directos. |
| **Windows (Portable)** | [`StreamDockPro.exe`](./dist/StreamDockPro.exe) | Ejecutable único portable con el Servidor Rust incrustado automáticamente. |
| **Android (APK Firmado)** | [`StreamDockPro.apk`](./dist/Android/StreamDockPro.apk) | Aplicación Android `v2.1.0` lista para instalar en teléfonos o tablets (orientación vertical y horizontal adaptativa). |

---

## ✨ Características Principales

* **Soporte Multi-Idioma Completo (PC + Android)**: Detección automática del idioma del sistema (`Auto`) + cambio manual en vivo entre **Español, English, Deutsch, Português y Français**.
* **Dos Estilos de Interfaz en Android + Tema Claro/Oscuro**: Cambia al instante entre **`macOS Studio`** (espejo 1:1 del Editor de PC) y **`Graphite Zen`** (barra única superior minimalista), con modo Oscuro, Claro y Automático + pantalla completa inmersiva.
* **Monitor PC en Tiempo Real con Colores por Marca**: Tarjetas compactas para CPU, GPU, RAM, Red y Discos con identidad visual automática (**NVIDIA** verde, **AMD** rojo, **Intel** azul) y soporte de temperatura CPU vía HWiNFO64 / LibreHardwareMonitor.
* **Administrador de Tareas con Iconos Reales**: Extrae los iconos nativos de los ejecutables `.exe` de Windows para visualizar y finalizar procesos desde Android.
* **Macros Secuenciales (Multi-Acción) y Disparadores Pro**: Encadena comandos con pausas en ms, confirmación manteniendo pulsado `1.2 s`, modo *Push-to-Talk* y acción secundaria en pulsación larga.
* **Integración Nativa con TikTok LIVE Studio**: Conexión directa por Socket.IO (`streamdeck_ttls_v1`) con autodescubrimiento de puerto, escaneo de escenas y fuentes, control LIVE (iniciar/detener/pausar), micrófono/cámara, alertas, encuestas y panel unificado junto a OBS Studio en Android y PC.
* **Integración Nativa con Voicemeeter Banana**: Control completo en tiempo real de matriz `A1–B2`, silencios, faders de ganancia y reinicio del motor de audio.
* **Editor de PC Rediseñado estilo macOS / iOS**: Interfaz moderna con cambio en vivo entre tema Oscuro y Claro, bandeja del sistema y seguridad opcional con emparejamiento por PIN en LAN.
* **Administrador de Tareas Remoto**: Visualiza y finaliza procesos de Windows directamente desde la app Android.
* **Barras Deslizantes Verticales de Volumen en el Perfil (`0% - 100%`)**: Espacio lateral dedicado dentro del perfil para subir o bajar el **Volumen Maestro del PC** (`VOLUME_SLIDER_PC`) y el **Volumen Exclusivo de Spotify** (`VOLUME_SLIDER_SPOTIFY`) deslizando de arriba a abajo tanto en la App Android como en el Editor de PC.
* **Instalador Autocontenido con ADB USB**: Incluye `adb.exe`, `AdbWinApi.dll` y `AdbWinUsbApi.dll` empaquetados para conexión automática por cable USB sin instalaciones manuales.
* **Control Exclusivo de Spotify**: Botones y barras dedicadas para `Play/Pause`, `Siguiente`, `Anterior`, `Subir/Bajar Volumen`, `Barra Deslizante` y `Silenciar` exclusivos de Spotify mediante `WM_APPCOMMAND` directo a la ventana de Spotify y `ISimpleAudioVolume` (CoreAudio por proceso) sin afectar el volumen de juegos ni del resto de Windows.
* **Integración Completa con OBS Studio (WebSocket v5)**: Auto-escaneo en 1 clic de escenas y fuentes, autenticación SHA-256 con conexión persistente, cambio de escenas, control de visibilidad de fuentes, muteo de entradas de audio y control de transmisión/grabación.
* **10 Categorías Visuales de Acciones + Grabador de Atajos**: Selector visual organizado en *Audio PC*, *Spotify Exclusivo*, *Abrir Aplicación*, *Gestión de Ventanas*, *OBS Studio*, *TikTok LIVE Studio*, *Voicemeeter*, *Atajo de Teclado* (con grabador en vivo), *Ir a Página* y *Sistema PC*.
* **Cambio Automático de Perfil (Auto-Switch)**: Detecta la ventana o juego activo en Windows y cambia automáticamente al perfil asignado.
* **Sincronización de Iconos de Alta Resolución (256×256)**: Extracción nativa en Windows (`SHGetFileInfo` / `SHGetImageList` Jumbo) sincronizada en tiempo real con el teléfono Android.
* **Interfaz Android Moderna y Adaptativa**: `NavigationRail` en horizontal, barra inferior en vertical, Modo Consola a pantalla completa, Modo Edición rápida en 1 toque y rotación inteligente de cuadrículas.

---

## 🏗️ Estructura del Proyecto

```
StreamDockPro/
├── index.html               # Página web interactiva oficial (Local & GitHub Pages)
├── Docs/                    # Especificaciones técnicas de arquitectura
├── pc-companion-rust/       # Servidor Núcleo en Rust (Axum, Tokio, DashMap, Win32/CoreAudio)
├── pc-companion-winui/      # Editor GUI para Windows en WPF / C# (.NET 8)
├── app/                     # Aplicación Android en Kotlin + Jetpack Compose
├── crear_ejecutable_pc.bat  # Empaquetador del ejecutable único e instalador de Windows
├── crear_apk_android.bat    # Compilador y exportador del APK firmado de Android
└── dist/                    # Binarios compilados listos para instalar
```

---

## 🛠️ Compilación desde el Código Fuente

* **Generar Ejecutable Único e Instalador de PC**:
  Ejecuta `crear_ejecutable_pc.bat` (genera `dist\StreamDockPro.exe` y `dist\StreamDockPro_Instalador.exe`).
* **Generar APK Firmado de Android**:
  Ejecuta `crear_apk_android.bat` (genera `dist\Android\StreamDockPro.apk` y lo instala por ADB si hay un teléfono conectado).
