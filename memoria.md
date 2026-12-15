# Memoria General del Proyecto - Stream Dock Pro

Este archivo consolida toda la memoria técnica, mejoras de interfaz, controles de audio vertical, empaquetado y despliegue web de **Stream Dock Pro** (Servidor Rust + Editor de PC + App Android + Página Web Oficial).

---

## 1. Resumen de Componentes del Ecosistema

| Componente | Ruta Principal | Tecnología | Binario / Salida |
| :--- | :--- | :--- | :--- |
| **Servidor Core PC** | `pc-companion-rust/` | Rust (`Tokio`, `Axum`, `DashMap`, `Win32`, `CoreAudio`) | Incrustado dentro de `StreamDockPro.exe` |
| **Editor Gráfico PC** | `pc-companion-winui/` | C# / WPF (.NET 8, MVVM, COM Audio & Shell Interop) | `dist/StreamDockPro.exe` y `dist/StreamDockPro_Instalador.exe` |
| **Aplicación Android** | `app/` | Kotlin + Jetpack Compose + Room + OkHttp WebSocket | `dist/Android/StreamDockPro.apk` |
| **Página Web Oficial** | `index.html` | HTML5 + CSS3 Cyber-Deck + Simulador JS en Vivo | Local (`index.html`) y GitHub Pages (`.github/workflows/pages.yml`) |

---

## 2. Registro Cronológico de Implementaciones

### Fase 1: Iconos Oficiales, Ejecutable Único (Sin CMD) e Instalador
1. **Generación de Icono Oficial `.ICO` Multi-Capa (256×256 a 16×16)**:
   - Diseño tipo consola Stream Deck de 9 teclas luminosas sobre chasis oscuro (`pc-companion-winui/StreamDockWinUI/app_icon.ico` y `dist/StreamDockPro.ico`).
   - Aplicado al ejecutable principal (`ApplicationIcon` en `StreamDockWinUI.csproj`), a la ventana principal (`MainWindow.xaml`) y al instalador gráfico (`StreamDockPro_Instalador.exe`).
2. **Icono Adaptativo Oficial para Android (API 26+ y API 33+ Monocromo)**:
   - Implementados `ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`, `ic_launcher.xml` e `ic_launcher_round.xml`.
3. **Unificación de Servidor Rust + Editor PC en 1 Solo `.EXE`**:
   - `pc-companion-rust` configurado con `#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]` para ejecutarse 100% en segundo plano sin abrir ventana CMD.
   - `App.xaml.cs` extrae automáticamente el recurso embebido `pc-companion-rust.exe` en `%LOCALAPPDATA%\StreamDockPro\server\` y lo inicia silenciosamente al abrir el Editor.

---

### Fase 2: Las 5 Mejoras de Interfaz y Facilidad de Uso (PC y Android)
1. **Tarjetas de Red e IP Local con Copia en 1 Clic**:
   - El Editor de PC muestra la IP local real (`192.168.x.x:8081`) en la barra superior con botón para copiarla en 1 clic.
   - La pestaña **Conexión** de la App Android guarda historial de IPs recientes como chips interactivos de conexión en 1 toque.
2. **Grabador Interactivo de Atajos de Teclado (`🎹 Grabar Combinación`)**:
   - Permite presionar físicamente cualquier combinación en el teclado (ej. `CTRL+SHIFT+M`, `ALT+F1`, `WIN+SHIFT+S`) y la asigna automáticamente al botón sin escribir códigos manualmente.
3. **Cambio Automático de Perfil según Juego/App Activa (`Auto-Perfil`)**:
   - Cada perfil permite asociar un ejecutable (ej. `obs64.exe`, `Spotify.exe`). Cuando esa ventana pasa a primer plano en Windows, el Editor cambia automáticamente el perfil activo en PC y Android.
4. **Reordenamiento por Drag & Drop y Modo Edición en 1 Toque (`✏️ EDITAR`)**:
   - En PC: Arrastrar y soltar botones entre casillas o arrastrar accesos directos desde el Escritorio.
   - En Android: Botón **`✏️ EDITAR`** en la cabecera para configurar o mover botones con un toque sin esperar pulsaciones largas.
5. **Bandeja del Sistema en Windows y Modo Consola Siempre Activo en Android**:
   - Opción de minimizar el Editor de PC al System Tray y `FLAG_KEEP_SCREEN_ON` en Android para que la pantalla nunca se apague durante el stream.

---

### Fase 3: Rediseño de "TIPO DE ACCIÓN" en 8 Categorías Visuales
Se reemplazó la lista desplegable técnica por una matriz visual de **8 Categorías con Presets de 1 Clic** y **Paleta Rápida de 8 Colores** tanto en PC (`MainWindow.xaml`) como en Android (`ButtonConfigDialog.kt`):
1. **`🎵 Audio PC`**: Controles multimedia globales de Windows + Barra Deslizante de Volumen PC.
2. **`🟢 Spotify Exclusivo`**: Control en 2do plano exclusivo para Spotify + Barra Deslizante de Volumen Spotify.
3. **`🚀 Abrir App`**: Selector de ejecutables `.exe` / `.lnk` con extracción de icono Jumbo `256×256`.
4. **`🪟 Ventanas`**: Minimizar, Maximizar/Restaurar, Cerrar ventana activa y Mostrar Escritorio (`Win+D`).
5. **`🎥 OBS Studio`**: Auto-escaneo en 1 clic de escenas y fuentes vía WebSocket v5, Stream, Grabar y Mute Mic.
6. **`⌨️ Atajo Teclado`**: Grabador de teclas en vivo + catálogo de atajos rápidos (Mute Discord, Captura, Copiar, Pegar, Alt+Tab, Alt+F4).
7. **`📄 Ir a Página`**: Selector visual de perfiles para navegar entre páginas.
8. **`⚙️ Sistema PC`**: Bloquear PC, Suspender, Reiniciar y Apagar.

---

### Fase 4: Modernización de la App Android y Adaptabilidad de Pantalla
- **Teclas 3D estilo Hardware (`ButtonTile.kt`)**: Biselado superior, indicador LED inferior, animación elástica al toque y feedback háptico.
- **Navegación Adaptativa en 4 Pestañas (`BottomNavBar.kt` / `SideNavRail`)**: *Panel Deck*, *Quick Deck*, *OBS Studio* y *Conexión*.
- **Modo Consola a Pantalla Completa (`🔲`)**: Oculta barras de navegación para maximizar el área táctil.
- **Adaptación a Vertical, Horizontal y Tablets**: Rotación automática de filas/columnas en modo horizontal (`isLandscape`) y matrices adaptativas en `ApplicationsScreen.kt` y `OBSScreen.kt`.

---

### Fase 5: Barras Deslizantes Verticales de Volumen y Espacio de Volumen en el Perfil
1. **Nuevos Tipos de Interfaz de Volumen Vertical (`VOLUME_SLIDER_PC` y `VOLUME_SLIDER_SPOTIFY`)**:
   - Permiten subir y bajar el volumen deslizando de arriba a abajo (`100%` a `0%`) tanto para el **Volumen Maestro del PC** como para el **Volumen Exclusivo de Spotify**.
2. **Espacio Dedicado de Volumen dentro del Perfil (`🎚️ VOLUMEN`)**:
   - **En el Editor de PC (`MainWindow.xaml` y `MainViewModel.cs`)**: Panel lateral **`🎚️ VOLUMEN`** junto a la cuadrícula `4×5` con botones de activación rápida (`🔊 + Barra PC` y `🟢 + Spotify`), sliders verticales en tiempo real, visor de porcentaje (`0% - 100%`) y botón de silencio (`🔇`).
   - **En la App Android (`GridScreen.kt` y `ButtonTile.kt`)**:
     - Botones rápidos **`🎚️ +Vol PC`** y **`🟢 +Spotify`** en la barra superior del perfil (`PageSelector`).
     - **`ProfileVolumeFaderDock` y `VerticalVolumeFaderBar`**: Espacio lateral dedicado dentro del perfil con barras táctiles verticales que envían `VOLUME_SET:<0..100>` y `SPOTIFY_SET_VOL:<0..100>` mientras deslizas el dedo de arriba a abajo.
     - Soporte adicional de deslizamiento vertical directamente sobre el botón en la cuadrícula.
3. **Motor de Audio CoreAudio por Porcentaje Exacto (`win32_input.rs` y `SpotifyController.cs`)**:
   - `IAudioEndpointVolume::SetMasterVolumeLevelScalar` para fijar el porcentaje exacto del volumen maestro de Windows (`0%` a `100%`).
   - `ISimpleAudioVolume::SetMasterVolume` para fijar el porcentaje exacto de la sesión de audio de `Spotify.exe` en segundo plano.

---

### Fase 6: Publicación en GitHub y Página Web Oficial
- **Repositorio GitHub**: `https://github.com/Yokerman41/StreamDockPro` (ramas `main` y `gh-pages`).
- **Página Web Local y GitHub Pages (`index.html`)**:
  - Incluye demostración interactiva de los botones y de las barras verticales deslizantes de volumen (`🔊 PC` y `🟢 SPO`), documentación visual de las 8 categorías, arquitectura y botones de descarga directa para `StreamDockPro_Instalador.exe`, `StreamDockPro.apk` y `StreamDockPro.exe`.

---

### Fase 7: Administrador de Tareas Remoto de Windows en la App Android (`Tareas`)
1. **Nueva Pestaña en la Barra Inferior y Riel Lateral**:
   - Integrada entre **`OBS Studio`** y **`Conexión`**: `Panel Deck` | `Quick Deck` | `OBS Studio` | `Tareas` | `Conexión`.
   - Pantalla [`TaskManagerScreen.kt`](file:///C:/Users/yorke/StudioProjects/StreamDockPro/app/app/src/main/java/com/streamdock/pro/ui/components/TaskManagerScreen.kt) con diseño obsidian, contador de apps con ventana y procesos totales, barra de búsqueda en vivo y selector de filtros (`Apps con Ventana` vs `Todos los Procesos`).
2. **Monitoreo en Tiempo Real de Procesos de Windows**:
   - Títulos reales de ventanas visibles (ej. `"YouTube - Google Chrome"`, `"OBS Studio 30.2"`), nombre del ejecutable (ej. `chrome.exe`, `obs64.exe`), identificador PID y consumo exacto de memoria RAM en Megabytes (`MB`).
3. **Finalización Remota de Procesos (`kill_process`)**:
   - Botón directo `Finalizar` con diálogo modal de confirmación de seguridad y retroalimentación háptica.
   - Motor en Rust (`task_manager.rs`) que ejecuta terminación limpia con `OpenProcess` + `TerminateProcess` y fallback `taskkill /F /PID`, retornando de inmediato la lista actualizada sin retraso.

### Fase 8: Integración Nativa con Voicemeeter Banana (Audio Profesional)
1. **Conexión Directa con la API Oficial de Voicemeeter (`VoicemeeterRemote64.dll`)**:
   - El servidor Rust (`pc-companion-rust/src/plugins/voicemeeter.rs`) localiza y enlaza en tiempo de ejecución la biblioteca oficial de `C:\Program Files (x86)\VB\Voicemeeter\VoicemeeterRemote64.dll`.
   - Inicializa sesión `VBVMR_Login` y detecta automáticamente el tipo de consola (`Voicemeeter Banana` = Tipo 2).
   - Control instantáneo sin latencia de entradas físicas (`Strip[0]` Micrófono Realtek), virtuales (`Strip[3]` VAIO y `Strip[4]` AUX), y buses de salida (`Bus[0..4]`).
2. **Matriz de Control Visual en Quick Deck (`ApplicationsScreen.kt`)**:
   - Tarjeta interactiva **`VOICEMEETER BANANA`** en el centro de control rápido:
     - **Fila de Salidas Master A1..B2**: Botones táctiles de 1 toque para encender o silenciar (`ON / MUTE`) las salidas `A1` (Altavoces), `A2` (Auriculares), `A3` (F998), `B1` (Stream OBS) y `B2` (Aux Virtual).
     - **Matriz de Enrutamiento por Entrada**: Filas dedicadas para *Micrófono (Input 1)*, *PC / Juegos (VAIO)* y *Música / Chat (AUX)* con interruptor de Mute individual y matriz de 5 selectores directos (`[A1]`, `[A2]`, `[A3]`, `[B1]`, `[B2]`) con iluminación reactiva.
3. **Presets de Acción en el Editor de PC y Modal de Configuración Android**:
   - Categoría **`🎛️ Voicemeeter`** con acciones inmediatas para Salidas Master (`VOICEMEETER_OUTPUT_A1` hasta `B2`), Mute de entradas y conmutación de enrutamiento a cualquier bus (`VOICEMEETER_TOGGLE:Strip[x].A1..B2`).
4. **Faders Verticales Táctiles para Pistas de Voicemeeter**:
   - Soporte para botones deslizantes táctiles en el perfil de la app (`VOLUME_SLIDER_VM_STRIP0` para Micrófono, `VOLUME_SLIDER_VM_STRIP3` para PC VAIO, `VOLUME_SLIDER_VM_STRIP4` para AUX).
   - Permiten modular el volumen de cada pista deslizando el dedo de arriba a abajo directamente sobre el botón.

---

### Fase 9: Auditoría Integral y Optimizaciones de Estabilidad, Rendimiento y Seguridad (P0, P1 y P2)
Tras auditar el ecosistema completo (Servidor Rust, Editor PC .NET 8 y App Android), se implementaron y verificaron mejoras en tres fases de prioridad:

1. **Estabilidad y Correcciones Críticas (P0)**:
   - **Persistencia Atómica de Workspaces en Rust (`storage_engine.rs`, `context_manager.rs`, `main.rs`)**: Guardado atómico en disco (`.json.tmp` → `rename`) en `%LOCALAPPDATA%\StreamDockPro\workspaces\` con sanitización de UUID y carga automática al iniciar el servidor.
   - **Canales WebSocket por Conexión (`ws_server.rs`)**: Reemplazo de `broadcast::channel` (propenso a cierres por `RecvError::Lagged`) por `DashMap<u64, ClientConn>` con colas `mpsc` (capacidad 256), respuestas **unicast** para consultas puntuales, `broadcast_except` sin eco en `db_sync` y registro real de estado `Online`/`Offline`.
   - **Ejecución Win32 No Bloqueante y Atajos Reales (`win32_input.rs`, `action_engine.rs`)**: Implementación completa de atajos vía `SendInput` (incluyendo teclas extendidas), `SHOW_DESKTOP` (`WIN+D`), `SLEEP` (`SetSuspendState`), `SHUTDOWN` y `REBOOT`; reemplazo de `SendMessageW` por `SendMessageTimeoutW` (`SMTO_ABORTIFHUNG`, 1 s) para evitar bloqueos con Spotify; aislamiento de tareas bloqueantes con `tokio::task::spawn_blocking`.
   - **Robustez del Editor PC (`WebSocketService.cs`, `App.xaml.cs`, `MainWindow.xaml.cs`, `MainViewModel.cs`)**: Bloqueos `SemaphoreSlim` en envío/conexión, reconexión automática con backoff exponencial y `KeepAliveInterval`, cierre limpio del proceso Rust embebido (`App.StopRustServer()`), eliminación de doble ejecución de acciones y preservación del botón seleccionado al refrescar.

2. **Rendimiento y Sincronización en Tiempo Real (P1)**:
   - **Sesión Persistente OBS WebSocket v5 (`obs_websocket.rs`)**: Conexión reutilizable con reconexión automática, `requestId` únicos (`AtomicU64`), soporte `Ping`/`Pong` y reensamblado de tramas fragmentadas.
   - **Ciclo de Vida Limpio de Voicemeeter (`voicemeeter.rs`)**: Liberación de recursos en `Drop` (`VBVMR_Logout` + `FreeLibrary`), recuperación segura de mutex, recarga perezosa de DLL, detección real de conexión (`vm_type > 0`) y una sola llamada `refresh_dirty()` por snapshot.
   - **Sincronización Real de Audio y Voicemeeter (`win32_input.rs`, `ws_server.rs`, `ApplicationsScreen.kt`, `GridScreen.kt`)**: Nuevo flujo `get_audio_state` → `audio_state` (volumen maestro de Windows + sesión de Spotify) y lectura en vivo de Voicemeeter al registrar el cliente, manteniendo sliders y matriz sincronizados con el estado real del PC.
   - **Sincronización Incremental Ligera (`set_active_profile`, `Daos.kt`, `StreamDockRepository.kt`, `MainViewModel.cs`)**: Cambio de perfil activo sin reenviar todo el `Workspace`, actualizaciones incrementales en Room (`updateActiveProfile`, `upsertButtonAndVersion`) y envío de botones individuales en `db_sync`.
   - **Decodificación Asíncrona de Iconos y Ciclo de Vida Android (`IconMapper.kt`, `ButtonTile.kt`, `TaskManagerScreen.kt`, `StreamDockViewModel.kt`)**: Caché `LruCache` acotada a `16 MiB` con claves SHA-256, decodificación Base64 fuera del hilo principal (`Dispatchers.Default` + `produceState`), polling de procesos pausado en segundo plano (`repeatOnLifecycle(STARTED)`), reconexión con backoff exponencial (`1.5 s → 10 s`) y liberación de recursos en `onCleared()`.

3. **Seguridad LAN, Descubrimiento Offline, Arquitectura y Empaquetado (P2)**:
   - **PIN Opcional de Vinculación LAN (`security_engine.rs`, `ws_server.rs`, `ConnectionSettingsManager.kt`, `ConfigurationScreen.kt`, `CommandHeader.kt`)**: Configurado vía `STREAMDOCK_PAIRING_PIN` o `%LOCALAPPDATA%\StreamDockPro\security.json` con verificación en tiempo constante. Las conexiones locales `loopback` (USB ADB y Editor PC) quedan exentas automáticamente, mientras que los clientes LAN no autenticados reciben `auth_required` (`AUTH_REQUIRED` / badge `PIN REQ.`) y quedan aislados de broadcasts hasta autenticarse.
   - **Descubrimiento mDNS Offline (`mdns_discovery.rs`)**: Detección de IPv4 LAN sin depender de salida a internet mediante sondeos de ruta UDP privados y `ToSocketAddrs`, priorizando `192.168.x` > `10.x` > `172.16-31.x` y filtrando loopback/APIPA.
   - **Optimización de Monitor USB ADB (`UsbAdbMonitor.cs`)**: Caché de ruta de `adb.exe` con backoff de 60 s si no está instalado, seguimiento por número de serie (solo ejecuta `adb reverse` en dispositivos nuevos o cada 60 s), timeout de 4 s y sondeo adaptativo cada 10 s en estado estable.
   - **Refactorización Modular de `MainViewModel`**: División del monolito de ~1,790 líneas en 4 clases parciales (`MainViewModel.cs`, `MainViewModel.Sync.cs`, `MainViewModel.Profiles.cs`, `MainViewModel.Actions.cs`).
   - **R8 y Reducción de APK Release (`build.gradle.kts`, `proguard-rules.pro`)**: Activación de `isMinifyEnabled = true` e `isShrinkResources = true` con reglas mínimas para Gson/OkHttp; compilación y pruebas verificadas (`testDebugUnitTest` y `assembleRelease` exitosos, generando `app-release.apk` de **1.43 MB**).

---

### Fase 10: Rediseño macOS/iOS, TikTok LIVE Studio, Multi-Idioma, Estilos Android y Manual Ilustrado (v2.0.0 – v2.1.0)
1. **Rediseño macOS/iOS del Editor PC y ADB Embebido**:
   - Renovación visual del Editor de PC (`pc-companion-winui`) con barra unificada, temas **Oscuro (`MacDark.xaml`)** y **Claro (`MacLight.xaml`)**, soporte multi-idioma (**Español / English / Português**) y cuadrícula de **10 categorías + Multi-Acción (Macros)**.
   - Empaquetado automático de `adb.exe` + `AdbWinApi.dll` + `AdbWinUsbApi.dll` dentro del instalador gráfico (`crear_ejecutable_pc.bat`) para conexión USB Plug & Play sin instalar Android SDK.
2. **Integración Nativa con TikTok LIVE Studio (`tiktok_live_studio.rs`, `MainWindow.xaml`, `OBSScreen.kt`)**:
   - Control nativo de transmisión (`LIVE_START_END`, `LIVE_PAUSE_RESUME`, `TOGGLE_RECORD`), audio (`TOGGLE_MIC`, `TOGGLE_AUDIO`), escaneo de escenas/fuentes y herramientas interactivas LIVE (Co-Host, Multi-Guest, Cofre, Encuesta, Meta LIVE, Efectos).
3. **App Android v2.1.0: Selector de Temas, Monitor PC por Marca e Iconos en Tareas**:
   - Selector de estilos de interfaz gráfica en Android (`AppearanceTheme.kt`, `Theme.kt`, `ConfigurationScreen.kt`) con soporte completo de **tema Claro y Oscuro**.
   - Pantalla de **Monitor del Sistema (`SystemMonitorScreen.kt`)** con detección de hardware por marca y extracción de iconos reales en el **Administrador de Tareas (`TaskManagerScreen.kt`)**.
4. **Manual de Usuario Ilustrado y Publicación v2.1.0**:
   - Creación de [`MANUAL_USUARIO.md`](file:///C:/Users/yorke/StudioProjects/StreamDockPro/MANUAL_USUARIO.md) y [`manual.html`](file:///C:/Users/yorke/StudioProjects/StreamDockPro/manual.html) con capturas reales del servidor PC y todas las pantallas de la app Android (`assets/screenshots/`), publicado en GitHub y GitHub Pages bajo el tag `v2.1.0`.

---

### Fase 11: Paridad Completa de Voicemeeter y Barra Deslizante Lateral de Volumen Voicemeeter
1. **Catálogo Completo de Voicemeeter en el Editor PC (`MainWindow.xaml`, `MainViewModel.Actions.cs`)**:
   - Paridad total entre los botones disponibles en la app Android y el Editor de PC para salidas master (`A1`–`B2`), silenciado y enrutamiento de entradas (`Strip[0]` Micrófono, `Strip[3]` VAIO, `Strip[4]` AUX), utilidades (`Reiniciar audio`, `Abrir interfaz`) y faders por pista.
2. **Barra Deslizante Vertical de Voicemeeter en el Dock de Volumen del Perfil**:
   - Integrada junto a **Audio PC** y **Spotify** tanto en el Editor PC (`ProfileModel.cs`, `MainViewModel.*.cs`, `MainWindow.xaml`) como en la App Android (`WorkspaceModels.kt`, `Entities.kt`, `AppDatabase.kt`, `StreamDockRepository.kt`, `GridScreen.kt`) y sincronizada vía Rust (`workspace_engine.rs`, `voicemeeter.rs`).
   - Incluye selector cíclico de canal (`Mic / VAIO / AUX / A1 / A2 / B1`), visor porcentual en vivo y botón de silenciado reactivo.

---

### Fase 12: Corrección de Controles de OBS Studio y TikTok LIVE Studio
- **Diagnóstico y Corrección Integral** (`obs_websocket.rs`, `ObsWebSocketClient.cs`, `tiktok_live_studio.rs`, `StreamDockViewModel.kt`, `MainScreen.kt`, `GridScreen.kt`, `OBSScreen.kt`):
  - Corregido el enrutamiento de botones de **OBS Studio** para evitar conflictos que disparaban acciones multimedia/Spotify en lugar de comandos OBS.
  - Corregida la ejecución y respuesta de los botones de **TikTok LIVE Studio** desde la app Android y el backend Rust para asegurar el control efectivo del directo, audio, escenas y herramientas.

---

### Fase 13: Mejora Integral de Textos/Tipografía y Selector de Dispositivos Solo Conectados (`Online`)
1. **Filtro Estricto de Dispositivos Conectados (`Online`)**:
   - **Servidor Rust (`context_manager.rs`, `ws_server.rs`)**: Nuevo método `list_online_clients()` que retorna exclusivamente dispositivos con estado `ConnectionStatus::Online` ordenados alfabéticamente, aplicado en registro, `get_client_list` y desconexión (verificado con la prueba unitaria `list_online_clients_returns_only_connected_devices`, **21/21 pruebas aprobadas**).
   - **Editor PC (`MainViewModel.cs`, `MainViewModel.Sync.cs`, `MainWindow.xaml`)**: Eliminado el cliente ficticio inicial `UUID-AAA-111` (y su archivo residual en `%LOCALAPPDATA%\StreamDockPro\workspaces\`). Al desconectarse un dispositivo se elimina de inmediato del ComboBox; si no hay dispositivos conectados se muestra el estado deshabilitado **«Sin dispositivos»** y, cuando hay conexión, un punto verde con el nombre limpio y el UUID completo en el *tooltip*.
2. **Tipografía Clara, Contraste y Redacción Pulida en Español**:
   - Activado renderizado ClearType y ajuste exacto a píxeles (`TextFormattingMode="Display"`, `TextRenderingMode="ClearType"`, `UseLayoutRounding="True"`, `SnapsToDevicePixels="True"`) en `MainWindow.xaml`.
   - Mayor contraste para textos secundarios y terciarios en `MacDark.xaml` (`#B4B4BC` / `#8E8E98`) y `MacLight.xaml` (`#4E4E56` / `#6E6E78`), y aumento de tamaños de fuente mínimos (`8.5–9.5` → `10.5`, cabeceras `11`, teclas `12`).
   - Redacción natural y consistente en español en `MainWindow.xaml`, `MainViewModel.Actions.cs` y diccionarios `Strings.es/en/pt.xaml` (eliminando anglicismos y nombres específicos de hardware en Voicemeeter), más accesos rápidos de OBS Studio **Pausar grabación (`PAUSE_RECORD`)** y **Guardar Replay (`SAVE_REPLAY`)**.

---

### Fase 14: Suite Completa v3.0 (Audio Mixer WASAPI, Soundboard, Webhooks/IA, Twitch/Discord, Live Tally & Widgets, Key Logic Pro, QR + Aprobación, Web Deck PWA, MCP Server, Deck Flotante y Dials)
1. **Backend Rust (`pc-companion-rust/`) — 25/25 pruebas unitarias aprobadas**:
   - **Mezclador de Audio por App WASAPI (`plugins/audio_mixer.rs`)**: Control por proceso (`volume`, `mute`, nivel VU pico), cambio de salida predeterminada de Windows (`OUTPUT_SWITCH` / `OUTPUT_CYCLE`) y control de micrófono.
   - **Soundboard Nativo (`plugins/soundboard.rs`)**: Reproducción de MP3/WAV/OGG/M4A con volumen, solapamiento/corte, selección aleatoria de carpeta y `STOP_ALL`.
   - **Automatización Web, Snippets e IA (`plugins/web_automation.rs`, `engines/action_engine.rs`)**: `OPEN_URL` (por navegador), `HTTP_WEBHOOK`, `TEXT_SNIPPET`, `AI_PROMPT` (Ollama / OpenAI / Gemini) y control de flujo en macros (`WAIT`, `CONDITION` `IF_OBS_STREAMING`/`IF_OBS_RECORDING`, `REPEAT`).
   - **Integraciones Nativas (`plugins/integrations.rs`)**: Acciones **Twitch Helix API** (marcadores, clips, chat lento/solo seguidores/anuncio) y **Discord** (mute, deafen, PTT, desconectar).
   - **Live State & Tally (`plugins/live_state.rs`, `plugins/obs_websocket.rs`, `main.rs`)**: Difusión periódica `live_state` cada 2.5 s con estado OBS (LIVE/REC/escena/FPS/duración), Now Playing (Spotify/YouTube), CPU/RAM/GPU y micrófono.
   - **Web Deck PWA + MCP Server + Emparejamiento QR (`transport/web_client.rs`, `transport/mcp_server.rs`, `transport/ws_server.rs`)**: Cliente web cero-instalación en `GET /` y `GET /manifest.json`, servidor **MCP JSON-RPC 2.0** en `/mcp` con 9 herramientas para agentes IA y flujo de aprobación de emparejamiento en escritorio (`pairing_request`/`pairing_decision`).
2. **Editor PC WPF (`pc-companion-winui/StreamDockWinUI/`) — Publicado en `dist/StreamDockPro.exe`**:
   - Generador QR nativo en C# (`Services/QrCodeGenerator.cs`) y ventana `Views/QrPairingWindow.xaml` con QR para App Android + enlace PWA + endpoint MCP.
   - **Deck Flotante Virtual (`Views/VirtualDeckWindow.xaml`)** invocable desde cualquier app con `Ctrl+Alt+Space`.
   - Exportar/Importar perfiles portables `.sdprofile` y plantillas de inicio en 1 clic (`MainViewModel.ProV3.cs`), además de 5 nuevas categorías y controles de Doble Toque, Toggle 2 Estados, Tamaño (`col_span`/`row_span`) y Widgets en Vivo en `MainWindow.xaml`.
3. **App Android Compose (`app/`) — 19/19 pruebas unitarias + `dist/Android/StreamDockPro.apk`**:
   - Migración Room v6 → v7 (`MIGRATION_6_7`) con campos v3.0 retrocompatibles en `Entities.kt` y `WorkspaceModels.kt`.
   - **Mezclador de Audio Windows por App** con selector de salida, mute de micrófono y barras VU en `ApplicationsScreen.kt`.
   - **Live Tally, Live Widgets, Doble Toque, Toggle 2 Estados, celdas multi-columna y Auto-Retorno** en `ButtonTile.kt`, `GridScreen.kt` y `StreamDockViewModel.kt`.
   - **Dial Rotatorio Virtual (`RotaryDialOverlay.kt`)** con háptica para Volumen Maestro, Micrófono, Timeline Scrub y Zoom.
   - **Escáner QR de emparejamiento instantáneo** (`play-services-code-scanner` + fallback de portapapeles) en `ConfigurationScreen.kt` y editor actualizado en `ButtonConfigDialog.kt`.

---

### Fase 15: Depuración de Categorías, Catálogo Completo de Atajos Windows, Eliminación de QR y Acceso Web LAN Seguro (Solo Control + Monitor PC)
1. **Curación de Categorías de Acción y Eliminación de Plantillas y QR**:
   - Eliminadas Plantillas iniciales, **Mixer**, **Web/IA**, **Twitch**, **Widget**, **Multi-Acción** y todo el sistema de **códigos QR** (`QrPairingWindow.xaml(.cs)`, `QrCodeGenerator.cs`, `play-services-code-scanner`) en PC y Android.
   - Añadida la categoría **`🌐 Abrir URL`** (`OPEN_URL` con `ShellExecuteW` nativo en Windows) y un catálogo buscable y filtrable con **104 atajos de teclado oficiales de Windows** (`MainViewModel.Hotkeys.cs`, `ButtonConfigDialog.kt`, validado en `win32_input.rs`).
2. **Acceso Web LAN Seguro (1:1 App Móvil — Solo Panel Dock + Monitor PC, sin Edición)**:
   - **Backend Rust (`context_manager.rs`, `ws_server.rs`, `web_client.rs`, `web/`) — 32/32 pruebas aprobadas**:
     - `ContextManager::list_workspaces()` entrega los Panel Docks reales creados en el servidor (priorizando conectados y filtrando restos vacíos `WEB-*`).
     - Flujo dedicado `register_web_viewer`: exige **confirmación obligatoria en el servidor PC** con **código visual de verificación de 6 dígitos** (`XXX · XXX`) + PIN LAN opcional; las sesiones web **nunca** ensucian el selector de dispositivos Android (`list_online_clients`).
     - Lista blanca estricta de solo lectura en servidor (`is_web_viewer_command_allowed`) que bloquea `db_sync`, `obs_config`, `kill_process`, `set_pairing_pin`, `set_active_profile`, `pairing_decision`, etc.
     - Comando `revoke_web_sessions` desde el servidor PC para desconectar y desautorizar inmediatamente a todos los navegadores web.
     - Cliente web embebido (`web/index.html`, `styles.css`, `app.js`, `icon.svg`) servido en `http://<IP-LOCAL>:8081/` con paleta exacta `MacStudioDark`/`MacStudioLight`, barra inferior de **2 pestañas** (**Panel** y **Monitor PC**), barras verticales de volumen del perfil, mapeo completo de iconos + Base64 + Live Tally + confirmaciones de acciones críticas y telemetría de Monitor PC con tarjetas por marca (NVIDIA/AMD/Intel) y sparklines SVG.
   - **Servidor PC WPF (`MainViewModel.ProV3.cs`, `MainWindow.xaml(.cs)`) — Publicado en `dist/StreamDockPro.exe`**:
     - Diálogo de confirmación en primer plano mostrando dispositivo, IP LAN y el código de 6 dígitos para aceptar o rechazar cada navegador.
     - Botones **`🌐 Web`** (copia `http://<IP>:8081/`) y **`🔒 Revocar Web (N)`** en la barra superior (sin QR).

---

### Fase 16: Dispositivo Web Permanente con Registro de PIN de 6 Dígitos (`WEB-DEVICE-MAIN`)
1. **Persistencia Permanente del Registro Web y del Perfil (`security_engine.rs`, `context_manager.rs`, `main.rs`, `ws_server.rs`)**:
   - **Registro Persistente en `%LOCALAPPDATA%\StreamDockPro\security.json`**: Nuevos campos `web_registered`, `web_pin` (estrictamente 6 dígitos numéricos `0-9`) y `web_device_name` (`"🌐 Dispositivo Web"`), guardados atómicamente sin sobrescribir `pairing_pin`.
   - **Workspace Permanente `WEB-DEVICE-MAIN`**: Almacenado en `%LOCALAPPDATA%\StreamDockPro\workspaces\WEB-DEVICE-MAIN.json`. Todos los botones y páginas creados para el Dispositivo Web se conservan de forma definitiva al desconectar el teléfono, revocar sesiones activas, cambiar el PIN o reiniciar el PC.
   - **Visibilidad Permanente en el Servidor (`list_visible_clients`)**: Una vez registrado, **`🌐 Dispositivo Web`** permanece siempre listado en *Dispositivos Conectados* del servidor PC para poder editar sus páginas y botones en cualquier momento, mientras que los teléfonos Android siguen apareciendo solo cuando están `Online`.
   - **RPC Exclusivos desde `loopback`**: `register_web_device`, `update_web_pin`, `unregister_web_device`, `get_web_access_info` y `revoke_web_sessions` (todos estrictamente bloqueados para navegadores web en `is_web_viewer_command_allowed`). Verificado con **34/34 pruebas unitarias Rust aprobadas**.
2. **Ventana Flotante de Registro y Acceso Web en WPF (`WebAccessWindow.xaml(.cs)`, `MainViewModel.ProV3.cs`)**:
   - **Estado sin registrar**: Formulario para crear un PIN permanente de 6 dígitos (con validación numérica en vivo y botón **🎲 Sugerir**) y registrar el Dispositivo Web en el servidor.
   - **Estado registrado**: Muestra URL local + **📋 Copiar URL**, el PIN permanente guardado (`XXX · XXX`) + **📋 Copiar PIN** + editor en línea **✏️ Cambiar PIN** (conservando todos los botones), instrucciones paso a paso, contador de navegadores conectados, **🔒 Revocar** y **Desactivar**.
3. **Flujo del Navegador del Teléfono sin Selector de Dispositivos (`web/app.js`, `web/index.html`)**:
   - Si el Dispositivo Web no está registrado aún en el PC, informa claramente que debe crearse el PIN de 6 dígitos en **`🌐 Web`**.
   - Al ingresar el PIN permanente de 6 dígitos y confirmar en el PC, el navegador se enlaza directamente al perfil permanente `WEB-DEVICE-MAIN` (solo lectura: Panel Dock + Monitor PC, sin selector de dispositivos ni botones de edición) y recibe actualizaciones en tiempo real por `db_sync`.
   - Publicado en `dist/StreamDockPro.exe` y `dist/pc-companion-rust.exe` (0 errores).
4. **Arrastrar y Soltar Opciones de Categorías de Acción + Guardado en Lote (`MainWindow.xaml(.cs)`, `ButtonModel.cs`, `MainViewModel.*.cs`)**:
   - Todas las opciones de las 12 categorías de acción (Audio PC, Spotify, OBS Studio, TikTok LIVE Studio, Voicemeeter, Abrir App, Ventanas, 104 Atajos de Windows, Cambiar Página, Sistema, Soundboard y Abrir URL) pueden asignarse tanto por **clic** como **arrastrando y soltando** sobre cualquier casilla de la cuadrícula sin cambiar la categoría abierta.
   - Seguimiento individual `ButtonModel.HasUnsavedChanges` con punto ámbar en cada tecla pendiente y contador dinámico **`● Guardar (N)`** en el botón Guardar; al pulsar **Guardar**, todos los botones asignados se guardan y sincronizan atómicamente en sus posiciones mediante `SyncFullWorkspace()`.
5. **Filas y Columnas Personalizables por Perfil (`1..8` × `1..8`) en Servidor, Web y Android**:
   - **Editor PC WPF (`CreateProfileWindow.xaml(.cs)`, `ProfileModel.cs`, `MainViewModel.*.cs`, `MainWindow.xaml(.cs)`, `VirtualDeckWindow.xaml`)**:
     - Al pulsar **`+ Nuevo`** se abre el diálogo flotante `CreateProfileWindow` con nombre del perfil, controles paso a paso de **Filas (`1..8`)** y **Columnas (`1..8`)**, presets rápidos (`2×3`, `3×3`, `3×4`, `4×4`, `4×5`, `5×4`, `5×6`), vista previa visual en vivo de la cuadrícula y selector opcional de Auto-Cambio por aplicación (`.exe`).
     - En la barra lateral (*Perfil Activo*) también se pueden ajustar **Filas** y **Columnas** de perfiles existentes (con advertencia si al reducir la cuadrícula se eliminarían botones configurados), y cada perfil muestra su badge de tamaño (`4 × 5`, `3 × 3`, etc.).
     - Tanto la cuadrícula principal del editor como el Deck Flotante (`VirtualDeckWindow`) se adaptan dinámicamente a `ActiveGridRows × ActiveGridCols`, y `.sdprofile` exporta/importa `grid_rows` y `grid_cols`.
   - **Backend Rust, Cliente Web y App Android (`workspace_engine.rs`, `web/app.js`, `StreamDockRepository.kt`)**:
     - Persistencia y sincronización completa de `grid_rows` y `grid_cols` por perfil (**35/35 pruebas Rust aprobadas** con `custom_profile_grid_dimensions_roundtrip`).
     - Cliente Web (`web/app.js`) aplica dinámicamente `grid_cols`/`grid_rows` (`1..8`) con modo compacto `dense-grid` cuando hay 6+ filas o columnas.
     - Corregido `StreamDockRepository.kt` (`parseWorkspace` / `pruneReplacedProfiles`) para respetar las dimensiones `grid_rows`/`grid_cols` enviadas por el servidor en lugar de sobrescribirlas con valores previos de Room (`testDebugUnitTest` aprobado).
     - Publicado en `dist/StreamDockPro.exe` y `dist/pc-companion-rust.exe` (0 errores).
6. **Cliente Web Compacto, Modo Horizontal Lateral (`↻`) y Sincronización Completa de las 3 Barras de Volumen (`web/index.html`, `styles.css`, `app.js`, `App.xaml.cs`, `MainViewModel.Profiles.cs`)**:
   - Navegación **Panel / Monitor PC** movida junto al botón de tema en la cabecera superior (eliminando la barra inferior) + modo lateral derecho en horizontal (`data-layout="side"`, barra de perfiles oculta, botón manual `↻` y tipografía fluida con `clamp(...dvh...)`).
   - Extracción automática por hash SHA-256 en `App.xaml.cs` (`web_ui_version: "6"`) para actualizar `pc-companion-rust.exe` automáticamente sin borrar carpetas.
   - Corregida la activación y visualización simultánea de las **3 barras verticales de volumen** (**PC**, **Spotify** y **Voicemeeter**) en el cliente Web y WPF, con sondeo en vivo de Audio PC, Spotify y Voicemeeter.
7. **Acciones Secundarias y Doble Toque Ligadas a `Abrir app` + Separación de `Comportamiento y Apariencia` (`win32_input.rs`, `process_launcher.rs`, `WindowController.cs`, `MainViewModel.ProActions.cs`, `MainWindow.xaml`)**:
   - **Acción Secundaria (Pulsación Larga)** y **Doble Toque (Double-Tap)** ahora viven dentro de la categoría **`🚀 Abrir app`** y se ligan automáticamente al ejecutable asignado al botón (resolviendo accesos directos `.lnk` a su `.exe` real): *Ventana de `<app>`* (`WIN_FOCUS`, `WIN_MINIMIZE`, `WIN_MAXIMIZE`, `WIN_CLOSE`, `WIN_KILL`, `WIN_RESTART`), *Audio de `<app>`* (`APP_MUTE:<exe>` vía WASAPI) y controles nativos automáticos si el programa es OBS Studio, Spotify, TikTok LIVE o Voicemeeter.
   - **Aislamiento estricto por programa**: si el programa objetivo no está abierto, Rust y WPF devuelven un aviso limpio y **nunca** caen sobre la ventana activa del usuario (como el navegador). Verificado con **36/36 pruebas Rust aprobadas**.
   - **Tarjeta siempre visible `COMPORTAMIENTO Y APARIENCIA`**: separada para todas las categorías de acción con *Confirmar manteniendo pulsado 1,2 s*, *Push-to-Talk*, *Alternar 2 estados visuales (ON / OFF)* (colapsable con texto ON y 6 colores rápidos) y selectores desplegables `MacComboBox` de *Ancho (Columnas)* / *Alto (Filas)* (`1..4`). Publicado en `dist/StreamDockPro.exe` y `dist/pc-companion-rust.exe`.
8. **Compatibilidad Universal de Acciones Secundarias para Juegos, Launchers, `.url` y Anti-Cheat (`GameLauncherResolver.cs`, `win32_input.rs`, `audio_mixer.rs`, `WindowController.cs`, `MainViewModel.ProActions.cs`, `MainWindow.xaml`)**:
   - **Resolvedor Universal de Launchers (`GameLauncherResolver.cs`)**: inspecciona automáticamente accesos directos `.url` y `.lnk` (tanto `TargetPath` como `Arguments`) para **Epic Games** (`Manifests/*.item` + `IconFile`), **Steam** (`libraryfolders.vdf` + `appmanifest_<AppID>.acf`), **Xbox / Game Pass** (`MicrosoftGame.config` / `AppxManifest.xml`), **Battle.net**, **Riot Client**, **Rockstar**, **EA App**, **Ubisoft Connect** y wrappers genéricos (`gamelauncher.exe` / `gamelaunchhelper.exe` → `cod.exe`, `Fortnite.url` → `FortniteClient-Win64-Shipping.exe`).
   - **Motor de Emparejamiento Inteligente en 4 Niveles (Rust + WPF)**: formato enriquecido retrocompatible `<CMD>:<exe>;dir=<carpeta>;title=<título>` y `WIN_RESTART:<spec>|<ruta_original>` (cierra el juego real y relanza el launcher/acceso directo original). Nivel 1 (`.exe` exacto), Nivel 2 (mismo directorio de instalación ignorando helpers/launchers), Nivel 3 (prefijo/stem) y Nivel 4 (título de ventana con lista negra estricta contra navegadores y ventanas del sistema). `APP_MUTE` usa el mismo resolvedor inteligente.
   - **Tolerancia a Anti-Cheat de Kernel (EAC, Ricochet, Vanguard)**: si `taskkill /F /PID` recibe *Acceso Denegado* por `ObRegisterCallbacks`, `WIN_KILL` recurre automáticamente a `WM_CLOSE` sobre la ventana del juego.
   - **Campo Editable `PROCESO REAL A CONTROLAR (.EXE)` + Selector en Vivo `🎯 Abierto`**: permite ver, ajustar manualmente o seleccionar en 1 clic el proceso real de cualquier juego que ya esté abierto en pantalla sin tocar el acceso directo original del botón. Verificado con **37/37 pruebas unitarias Rust** y publicado en `dist/StreamDockPro.exe` y `dist/pc-companion-rust.exe` (0 errores).

---

### Fase 17: Lanzamiento Unificado `v3.0.0`, Landing Page Renovada y Manual Completo
- **Versionado Unificado `v3.0.0` (`versionCode = 4`, `3.0.0.0`)**:
  - Actualizado en `pc-companion-rust/Cargo.toml`, `pc-companion-winui/StreamDockWinUI/StreamDockWinUI.csproj`, `app.manifest`, `app/app/build.gradle.kts`, `crear_ejecutable_pc.bat`, `README.md`, `index.html`, `MANUAL_USUARIO.md` y `manual.html`.
- **Artefactos Oficiales Verificados (`v3.0.0`)**:
  - `dist/StreamDockPro.exe` (**9.24 MB**, ejecutable portable con servidor Rust `v3.0.0` embebido).
  - `dist/StreamDockPro_Instalador.exe` (**13.3 MB**, instalador gráfico con servidor Rust + Editor PC + ADB USB embebido).
  - `dist/Android/StreamDockPro.apk` (**1.61 MB**, `versionCode = 4`, R8 optimizado).
  - Pruebas automatizadas: **37/37 pruebas Rust** (`cargo test`) y pruebas unitarias Android (`testDebugUnitTest`) aprobadas.
- **Landing Page (`index.html`) y Manuales (`MANUAL_USUARIO.md` + `manual.html`)**:
  - Renovados con el simulador interactivo de 3 barras de volumen (PC, Spotify, Voicemeeter), Web Deck LAN con PIN permanente de 6 dígitos, cuadrículas `1×1`–`8×8`, arrastrar y soltar universal + guardado en lote, 104 atajos Windows, Deck Flotante (`Ctrl+Alt+Space`) y Acciones Secundarias/Doble Toque universales para juegos y launchers con selector en vivo `🎯 Abierto`.

---

### Fase 18: Firma Digital de Producción Multiplataforma (Microsoft Store MSIX, SignPath Foundation y Android APK/AAB) + CI/CD
1. **Capturas Oficiales del Servidor v3.0.0 en Web y Manuales**:
   - Integración de 9 capturas reales del servidor `v3.0.0` (`assets/screenshots/pc-server-*.png`) en `index.html`, `manual.html` y `MANUAL_USUARIO.md`.
2. **Empaquetado, Certificación y Publicación Oficial en Microsoft Store (MSIX)**:
   - Identidad configurada: `Yokerman.StreamDockPro` (`Publisher`: `CN=8998D2E0-78ED-4C52-A35D-37BC65119957`, `PublisherDisplayName`: `Yokerman`, Store ID `9NPG5ZWC1P77`).
   - Scripts y automatización: `packaging/msix/AppxManifest.template.xml`, `packaging/build-msix.ps1`, `crear_msix_store.bat` y workflow `.github/workflows/release-windows-msix.yml`.
   - **Estado:** Aprobado, firmado oficialmente por Microsoft y **publicado en Microsoft Store** (`https://apps.microsoft.com/detail/9NPG5ZWC1P77`), destacado como descarga principal en `index.html`, `README.md`, `manual.html` y `MANUAL_USUARIO.md`.
3. **Firma Open-Source Windows (SignPath Foundation) e Instalador Inno Setup**:
   - Infraestructura preparada (`LICENSE` MIT, `CODE_SIGNING_POLICY.md`, `.github/workflows/release-windows-signpath.yml`, `packaging/inno/StreamDockPro.iss`, `packaging/sign-local.ps1`, `firmar_local_inno.bat`).
   - SignPath Foundation pospuso la aprobación gratuita hasta alcanzar mayor tracción comunitaria (estrellas/menciones), por lo que la distribución oficial firmada en Windows se realiza vía **Microsoft Store** y se limpió la mención de SignPath de `index.html`, `README.md` y `CODE_SIGNING_POLICY.md`.
4. **Firma Digital de Producción Android (`APK` + `AAB` Google Play) y GitHub Actions**:
   - `app/app/build.gradle.kts` configurado con `signingConfigs.release` (esquemas **v1 + v2 + v3**), leyendo credenciales desde `app/keystore.properties` (ignorado en `.gitignore`) o variables de entorno de CI.
   - Keystore RSA 4096-bit PKCS12 generado fuera del repositorio en `C:\Users\yorke\StreamDockPro-Keys\streamdockpro-release.jks` (respaldar externamente; nunca subir a Git):
     - **Certificado:** `CN=Yokerman, O=StreamDockPro, C=ES`
     - **SHA-256:** `07de9c35d4035170fdcd434acdb9b90a2470f4d64ebef56ea7ee97df32cbab01`
     - **SHA-1:** `2a4ec5c0b0254d2b12391bae81b7aaf612d6dad3`
   - Artefactos locales y scripts: `dist/Android/StreamDockPro.apk` (`1.62 MB`, firmado en producción y publicado en `main`/`gh-pages`), `dist/Android/StreamDockPro.aab` (`3.99 MB`, listo para Google Play Console, ignorado por Git), `packaging/android/crear_keystore.ps1`, `packaging/android/build-android-release.ps1`, `crear_aab_playstore.bat` y guía actualizada en `packaging/GUIA_FIRMA_DIGITAL.md`.
   - Workflow `.github/workflows/release-android.yml` (JDK 21) con los 4 secretos cifrados configurados en GitHub Actions (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`), verificado en verde (`Run #49436589699`) generando `streamdockpro-android-3.0.0` (`.apk` + `.aab` + `SHA256SUMS.txt`) con la huella de producción exacta.
5. **Convención de Scripts `.bat` de Instalación Android**:
   - **`crear_apk_android.bat`**: compila `:app:assembleRelease` con la clave de producción (`app/keystore.properties`), exporta `dist/Android/StreamDockPro.apk` y, si hay teléfono conectado por USB, **instala el APK Release firmado en producción** (desinstalando automáticamente firmas `debug` previas si hay `INSTALL_FAILED_UPDATE_INCOMPATIBLE`).
   - **`instalar_app.bat`** (`app/instalar_app.bat`): compila `:app:assembleDebug` e instala `app-debug.apk` únicamente para pruebas rápidas de desarrollo.
   - **`crear_aab_playstore.bat`**: genera y verifica con `apksigner` tanto `dist/Android/StreamDockPro.apk` como `dist/Android/StreamDockPro.aab` firmados en producción.






