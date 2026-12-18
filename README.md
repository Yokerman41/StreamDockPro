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
