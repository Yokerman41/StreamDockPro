# Stream Dock Pro `v3.4.0`

Plataforma profesional de control remoto, automatización de escritorio y superficie táctil interactiva multi-dispositivo para **Windows, Android y Navegador Web (LAN)**, impulsada por un núcleo asíncrono en **Rust** con aislamiento por dispositivo y baja latencia (< 5 ms típicos en LAN/USB).

---

## 🌐 Página Web Oficial y Manual de Usuario

* **Manual de Usuario (Markdown)**: Consulta [`MANUAL_USUARIO.md`](./MANUAL_USUARIO.md) directamente en GitHub o tu editor.
* **Manual Web Interactivo (con buscador, índice y modo Claro/Oscuro)**: Abre [`manual.html`](./manual.html) o visita [https://yokerman41.github.io/StreamDockPro/manual.html](https://yokerman41.github.io/StreamDockPro/manual.html).
* **Página Web Oficial (Landing Page + Demo Interactiva)**: Abre [`index.html`](./index.html) o visita [https://yokerman41.github.io/StreamDockPro/](https://yokerman41.github.io/StreamDockPro/).

---

## 📦 Descargas Oficiales (`v3.4.0`)

<p>
  <a href="https://apps.microsoft.com/detail/9NPG5ZWC1P77">
    <img src="https://get.microsoft.com/images/es-es%20dark.svg" width="200" alt="Descargar en Microsoft Store" />
  </a>
</p>

Instala **Stream Dock Pro** desde [**Microsoft Store (Recomendado)**](https://apps.microsoft.com/detail/9NPG5ZWC1P77), o descarga los binarios directos desde [**GitHub Releases**](https://github.com/Yokerman41/StreamDockPro/releases/latest):

| Plataforma | Descarga | Descripción |
| :--- | :--- | :--- |
| **Windows (Microsoft Store · Recomendado)** | [**Descargar en Microsoft Store**](https://apps.microsoft.com/detail/9NPG5ZWC1P77) | Versión oficial `v3.4.0` certificada y firmada por Microsoft (sin avisos de SmartScreen, actualizaciones automáticas y ADB USB integrado). |
| **Windows (Instalador Directo)** | [`StreamDockPro_Instalador.exe`](https://github.com/Yokerman41/StreamDockPro/releases/latest) | Instalador gráfico `v3.4.0` todo-en-uno con Editor de PC estilo macOS + Servidor Rust silencioso + ADB USB integrado (`adb.exe` y DLLs) y accesos directos (publicado en GitHub Releases). |
| **Windows (Portable)** | [`StreamDockPro.exe`](https://github.com/Yokerman41/StreamDockPro/releases/latest) | Ejecutable único portable `v3.4.0` con el Servidor Rust y Web Deck embebidos automáticamente (publicado en GitHub Releases). |
| **Android (APK Firmado)** | [`StreamDockPro.apk`](https://github.com/Yokerman41/StreamDockPro/releases/latest) | Aplicación Android `v3.4.0` (firmada en producción, R8 optimizada) lista para instalar en teléfonos o tablets (publicado en GitHub Releases). |
| **Web Deck (Cero Instalación)** | `https://<IP-DE-TU-PC>:8443/` | Incluido en el servidor de Windows con **TLS nativo** (y respaldo `http://...:8081/`): úsalo en cualquier teléfono, tablet, iPad o navegador en tu red Wi-Fi con PIN permanente de 6 dígitos. |

---

## ✨ Novedades Principales en `v3.4.0`

* **🔒 TLS 1.2/1.3 Nativo en LAN (`:8443`), `/mcp` Blindado e Identidad por Dispositivo (`v3.4.0`)**: Certificado persistente **ECDSA P-256** (clave cifrada con Windows DPAPI) sirviendo `https://` y `wss://` en `:8443` con **pinning SHA-256 (TOFU + anti-downgrade)** en Android para proteger el PIN y el tráfico frente a captura en LAN; protección **anti-DNS-rebinding** (`Host`/`Origin`) + token obligatorio en `/mcp`; e **identidad criptográfica de 256 bits por dispositivo** (`device_token` en DPAPI/Keystore + `device_proof` HMAC-SHA256) para evitar suplantación por UUID.
* **🛡️ Hardening de Red, CI Multiplataforma y UI Modular (`v3.3.0`)**: Emparejamiento LAN seguro por defecto (`require_approval = true`), protección anti-CSWSH mediante validación estricta de `Origin` en WebSocket, token local de sesión (`X-StreamDock-Token`) para privilegios de administración, modo Web Deck solo-lectura validado en servidor, autenticación de PIN por desafío **HMAC-SHA256**, firma Android *fail-fast*, CI automatizado en las 3 plataformas y refactor modular de `MainWindow.xaml` y `ButtonConfigDialog.kt`.
* **🎛️ Dial Rotativo Inline (Edición, Navegación y Diseño)**: Convierte cualquier tecla en un dial táctil de 270° sincronizado en PC, Android y Rust para **Línea de tiempo / Scrub**, **Zoom**, **Scroll vertical**, **Cambiar pestañas** y **Tamaño de pincel**, con gesto vertical háptico en Android y atajos inteligentes al pulsar.
* **🔐 Seguridad Endurecida y Arquitectura Modular**: Cifrado **Windows DPAPI** + escrituras atómicas (`MoveFileExW`) para secretos y configuración en Rust, cifrado **AES-256-GCM en Android Keystore** para el PIN y el `device_token`, exclusión de credenciales en backups/transferencias Android, *rate-limiting* anti-fuerza bruta de PIN, servidor MCP autenticado en loopback, `ws_server` modular, logs rotativos y apagado limpio (`/internal/shutdown`).
* **🪟 Barra de Ventana Siempre Visible y Pruebas Ampliadas**: Controles **Minimizar / Maximizar / Cerrar** fijados permanentemente en el Editor PC (incluso al reducir la ventana al tamaño mínimo) con barra izquierda desplazable, y más de 130 pruebas unitarias en Rust, WPF (xUnit) y Android.
* **🎨 Sistema de Iconos Vectoriales Híbrido + Catálogo de 58 Webs + Menú Inicio UWP**: 60 logos de marca nítidos, arrastrar y soltar desde Windows/Menú Inicio/navegador, Soundboard monocanal instantáneo, protección de instancia única, Web Deck LAN permanente, Deck Flotante táctil y soporte **OBS Studio + StreamElements SE.Live (Vertical y Multi-Canvas) / TikTok LIVE / Voicemeeter**.

---

## 📸 Galería Visual Completa (`53 Capturas: 28 PC + 25 Android`)

| Servidor PC — Programas y Juegos (`5×5`) | Servidor PC — Multimedia (`4×5`) + 3 Faders |
| :---: | :---: |
| ![Servidor PC Programas y Juegos](./assets/screenshots/full_showcase/pc/02_pc_perfil_programas_y_juegos_5x5.png) | ![Servidor PC Multimedia 3 Faders](./assets/screenshots/full_showcase/pc/04_pc_perfil_multimedia_4x5.png) |
| **App Android — Programas y Juegos (`macOS Studio`)** | **App Android — Monitor PC en Vivo por Marca** |
| ![App Android Programas y Juegos](./assets/screenshots/full_showcase/android/02_android_perfil_programas_y_juegos_5x5.png) | ![App Android Monitor PC](./assets/screenshots/full_showcase/android/13_android_monitor_pc_cpu_gpu.png) |

<details>
<summary><strong>💻 Ver las 28 capturas completas del Servidor PC (6 Perfiles + 13 Categorías + Ventanas y Detalles)</strong></summary>

#### Los 6 Perfiles del Servidor PC
| # | Perfil | Captura |
| :---: | :--- | :---: |
| 01 | **POWER (4×1)** — Energía con confirmación 🔒 | ![PC POWER](./assets/screenshots/full_showcase/pc/01_pc_perfil_power_4x1.png) |
| 02 | **Programas y Juegos (5×5)** — 25 accesos HD | ![PC Programas y Juegos](./assets/screenshots/full_showcase/pc/02_pc_perfil_programas_y_juegos_5x5.png) |
| 03 | **Stream (4×5)** — OBS Studio, TikTok LIVE y Voicemeeter | ![PC Stream](./assets/screenshots/full_showcase/pc/03_pc_perfil_stream_4x5.png) |
| 04 | **Multimedia (4×5)** — 3 Barras de Volumen simultáneas | ![PC Multimedia](./assets/screenshots/full_showcase/pc/04_pc_perfil_multimedia_4x5.png) |
| 05 | **SONIDOS (4×5)** — Soundboard monocanal instantáneo | ![PC SONIDOS](./assets/screenshots/full_showcase/pc/05_pc_perfil_sonidos_4x5.png) |
| 06 | **Páginas Web (4×4)** — 60 logos vectoriales oficiales | ![PC Paginas Web](./assets/screenshots/full_showcase/pc/06_pc_perfil_paginas_web_4x4.png) |

#### Las 13 Categorías de Acción del Inspector PC
| # | Categoría | Captura |
| :---: | :--- | :---: |
| 07 | **Audio PC + 3 Barras Verticales** | ![Audio PC](./assets/screenshots/full_showcase/pc/07_pc_func_audio_pc_y_3_barras_volumen.png) |
| 08 | **Spotify Exclusivo** | ![Spotify](./assets/screenshots/full_showcase/pc/08_pc_func_spotify.png) |
| 09 | **OBS Studio (WebSocket v5)** | ![OBS Studio](./assets/screenshots/full_showcase/pc/09_pc_func_obs_studio.png) |
| 10 | **TikTok LIVE Studio** | ![TikTok LIVE](./assets/screenshots/full_showcase/pc/10_pc_func_tiktok_live.png) |
| 11 | **Voicemeeter (Matriz A1–B2)** | ![Voicemeeter](./assets/screenshots/full_showcase/pc/11_pc_func_voicemeeter.png) |
| 12 | **Abrir App Pro + Acciones Secundarias y Doble Toque** | ![Abrir App](./assets/screenshots/full_showcase/pc/12_pc_func_abrir_app_y_acciones_secundarias.png) |
| 13 | **Ventanas de Windows** | ![Ventanas](./assets/screenshots/full_showcase/pc/13_pc_func_ventanas.png) |
| 14 | **Atajos (Grabador + 104 Atajos Windows)** | ![Atajos](./assets/screenshots/full_showcase/pc/14_pc_func_atajos_windows_104.png) |
| 15 | **Página / Panel** | ![Pagina Panel](./assets/screenshots/full_showcase/pc/15_pc_func_pagina_panel.png) |
| 16 | **Sistema y Energía** | ![Sistema](./assets/screenshots/full_showcase/pc/16_pc_func_sistema_energia.png) |
| 17 | **Mezclador de Audio WASAPI por App** | ![Mezclador](./assets/screenshots/full_showcase/pc/17_pc_func_mezclador_audio_wasapi.png) |
| 18 | **Soundboard Monocanal Instantáneo** | ![Soundboard](./assets/screenshots/full_showcase/pc/18_pc_func_soundboard_monocanal.png) |
| 19 | **Abrir URL (Catálogo de 58 Sitios Populares)** | ![Abrir URL](./assets/screenshots/full_showcase/pc/19_pc_func_abrir_url_catalogo_58.png) |

#### Detalles, Menús, Tema Claro y Ventanas Secundarias
| # | Vista | Captura |
| :---: | :--- | :---: |
| 20 | **Comportamiento y Apariencia** (Confirmar, PTT, Toggle, Span) | ![Comportamiento](./assets/screenshots/full_showcase/pc/20_pc_detalle_comportamiento_y_apariencia.png) |
| 21 | **Menú Contextual de Tecla** | ![Menu Contextual](./assets/screenshots/full_showcase/pc/21_pc_detalle_menu_contextual_tecla.png) |
| 22 | **Selector Multi-Dispositivo** | ![Selector Dispositivos](./assets/screenshots/full_showcase/pc/22_pc_detalle_selector_dispositivos.png) |
| 23 | **Selector de 5 Idiomas en Vivo** | ![Selector Idiomas](./assets/screenshots/full_showcase/pc/23_pc_detalle_selector_idiomas.png) |
| 24 | **Tema Claro (`MacLight`)** | ![Tema Claro](./assets/screenshots/full_showcase/pc/24_pc_tema_claro.png) |
| 25 | **Ventana Nuevo Perfil (`1×1` a `8×8`)** | ![Nuevo Perfil](./assets/screenshots/full_showcase/pc/25_pc_ventana_nuevo_perfil.png) |
| 26 | **Ventana Acceso Web LAN + PIN Permanente** | ![Web PIN](./assets/screenshots/full_showcase/pc/26_pc_ventana_dispositivo_web_pin.png) |
| 27 | **Ventana Deck Flotante Virtual (`Ctrl+Alt+Space`)** | ![Deck Flotante](./assets/screenshots/full_showcase/pc/27_pc_ventana_deck_flotante.png) |
| 28 | **Alerta de Protección de Instancia Única** | ![Instancia Unica](./assets/screenshots/full_showcase/pc/28_pc_alerta_instancia_unica.png) |

</details>

<details>
<summary><strong>📱 Ver las 25 capturas completas de la App Android (Perfiles, Edición, Monitor PC, Tareas, Paneles y Temas)</strong></summary>

#### Los 6 Perfiles, Edición y Modo Consola en Android
| # | Pantalla | Captura |
| :---: | :--- | :---: |
| 01 | **Perfil POWER (4×1)** con candado 🔒 | ![Android POWER](./assets/screenshots/full_showcase/android/01_android_perfil_power_4x1.png) |
| 02 | **Perfil Programas y Juegos (5×5)** | ![Android Programas](./assets/screenshots/full_showcase/android/02_android_perfil_programas_y_juegos_5x5.png) |
| 03 | **Perfil Stream (4×5)** con Live Tally | ![Android Stream](./assets/screenshots/full_showcase/android/03_android_perfil_stream_4x5.png) |
| 04 | **Perfil Multimedia (4×5)** + 3 Faders Táctiles | ![Android Multimedia](./assets/screenshots/full_showcase/android/04_android_perfil_multimedia_4x5.png) |
| 05 | **Perfil SONIDOS (4×5)** | ![Android SONIDOS](./assets/screenshots/full_showcase/android/05_android_perfil_sonidos_4x5.png) |
| 06 | **Perfil Páginas Web (4×4)** | ![Android Paginas Web](./assets/screenshots/full_showcase/android/06_android_perfil_paginas_web_4x4.png) |
| 07 | **Modo Edición Táctil** | ![Android Edicion](./assets/screenshots/full_showcase/android/07_android_modo_edicion.png) |
| 08 | **Editor de Tecla (12 Categorías)** | ![Android Editor Tecla](./assets/screenshots/full_showcase/android/08_android_editor_de_tecla.png) |
| 09 | **Catálogo 58 Webs y Estilo de Tecla** | ![Android Catalogo Webs](./assets/screenshots/full_showcase/android/09_android_editor_de_tecla_catalogo_y_estilo.png) |
| 10 | **Diálogo Nueva Página** | ![Android Nueva Pagina](./assets/screenshots/full_showcase/android/10_android_dialogo_nueva_pagina.png) |
| 11 | **Modo Consola Fullscreen** | ![Android Consola](./assets/screenshots/full_showcase/android/11_android_modo_consola_fullscreen.png) |
| 12 | **Categoría Ventanas en el Editor** | ![Android Ventanas](./assets/screenshots/full_showcase/android/12_android_editor_ventanas_y_acciones.png) |

#### Monitor PC, Tareas, Paneles Dedicados, Estilos y Temas
| # | Pantalla | Captura |
| :---: | :--- | :---: |
| 13 | **Monitor PC — CPU AMD y GPU NVIDIA** | ![Android Monitor CPU GPU](./assets/screenshots/full_showcase/android/13_android_monitor_pc_cpu_gpu.png) |
| 14 | **Monitor PC — RAM, Red y Discos** | ![Android Monitor RAM](./assets/screenshots/full_showcase/android/14_android_monitor_pc_ram_discos.png) |
| 15 | **Gestor de Tareas Remoto** | ![Android Tareas](./assets/screenshots/full_showcase/android/15_android_gestor_de_tareas.png) |
| 16 | **Conexión y Selector de Apariencia** | ![Android Conexion](./assets/screenshots/full_showcase/android/16_android_conexion_y_apariencia.png) |
| 17 | **5 Idiomas, Wi-Fi LAN, USB ADB y PIN** | ![Android Idiomas Red](./assets/screenshots/full_showcase/android/17_android_conexion_idioma_y_red.png) |
| 18 | **Panel Quick Deck y Salidas de Audio** | ![Android Quick Deck](./assets/screenshots/full_showcase/android/18_android_panel_quick_deck.png) |
| 19 | **Mezclador WASAPI por App y Voicemeeter** | ![Android Mezclador](./assets/screenshots/full_showcase/android/19_android_panel_mezclador_y_voicemeeter.png) |
| 20 | **Consola Dedicada OBS Studio** | ![Android OBS](./assets/screenshots/full_showcase/android/20_android_panel_obs_studio.png) |
| 21 | **Consola Dedicada TikTok LIVE** | ![Android TikTok](./assets/screenshots/full_showcase/android/21_android_panel_tiktok_live.png) |
| 22 | **Estilo `macOS Studio` (Claro)** | ![Android macOS Claro](./assets/screenshots/full_showcase/android/22_android_estilo_macos_claro.png) |
| 23 | **Estilo `Graphite Zen` (Oscuro)** | ![Android Zen Oscuro](./assets/screenshots/full_showcase/android/23_android_estilo_graphite_zen_oscuro.png) |
| 24 | **Estilo `Graphite Zen` (Claro)** | ![Android Zen Claro](./assets/screenshots/full_showcase/android/24_android_estilo_graphite_zen_claro.png) |
| 25 | **Modo Vertical (Portrait)** | ![Android Portrait](./assets/screenshots/full_showcase/android/25_android_modo_vertical_portrait.png) |

</details>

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
├── packaging/               # Scripts de empaquetado y firma (MSIX, Inno Setup, Android release)
└── dist/                    # Directorio local de salida de compilación (binarios publicados en GitHub Releases)
```

---

## 🛠️ Compilación, Pruebas y Firma Digital desde el Código Fuente

* **Ejecutar todas las pruebas unitarias**:
  * **Rust**: `cargo test --manifest-path pc-companion-rust/Cargo.toml`
  * **Desktop WPF (.NET 8)**: `dotnet test pc-companion-winui/StreamDockWinUI.Tests/StreamDockWinUI.Tests.csproj -p:EmbedRustServer=false`
  * **Android**: `cd app && ./gradlew testDebugUnitTest`
* **Compilar Servidor Rust + Editor WPF de PC**:
  Ejecuta `cargo build --release --manifest-path pc-companion-rust/Cargo.toml` y `dotnet publish pc-companion-winui/StreamDockWinUI/StreamDockWinUI.csproj -c Release -r win-x64 --self-contained true` (o usa `.\packaging\sign-local.ps1` para firmar e integrar el instalador Inno Setup).
* **Generar Paquete MSIX para Microsoft Store**:
  Ejecuta `.\packaging\build-msix.ps1` (o dispara el workflow `.github/workflows/release-windows-signpath.yml` en GitHub Actions).
* **Generar APK y AAB Firmados de Android (`v3.4.0`)**:
  Configura `app/keystore.properties` (o las variables `ANDROID_KEYSTORE_*`) y ejecuta `.\packaging\android\build-android-release.ps1` (o `./gradlew :app:assembleRelease :app:bundleRelease` en `app/`). Los builds release fallan automáticamente si no existe la clave de producción.
* Consulta la guía paso a paso completa en [`packaging/GUIA_FIRMA_DIGITAL.md`](./packaging/GUIA_FIRMA_DIGITAL.md).

---

## 🔐 Firma Digital, Seguridad y Comunidad

* **Windows (Microsoft Store · Recomendado):** Paquete MSIX certificado y firmado oficialmente por Microsoft en [**Microsoft Store**](https://apps.microsoft.com/detail/9NPG5ZWC1P77) (sin advertencias de SmartScreen).
* **Android (`.apk` / `.aab`):** Firmado en producción (v1 + v2 + v3) con certificado propio (`CN=Yokerman, O=StreamDockPro, C=ES`, SHA-256 `07de9c35d4035170fdcd434acdb9b90a2470f4d64ebef56ea7ee97df32cbab01`).
* **Binarios directos `.exe`:** Compilados desde este repositorio abierto; para evitar advertencias de SmartScreen se recomienda instalar desde Microsoft Store.
* **Documentos del repositorio:** [`SECURITY.md`](./SECURITY.md) (reporte de vulnerabilidades) · [`CODE_SIGNING_POLICY.md`](./CODE_SIGNING_POLICY.md) · [`CONTRIBUTING.md`](./CONTRIBUTING.md) · [`CHANGELOG.md`](./CHANGELOG.md).

---

## 📄 Licencia

Distribuido bajo licencia **MIT**. Consulta [`LICENSE`](./LICENSE) para más información.
