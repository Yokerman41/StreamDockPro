# Memoria del Proyecto - Stream Dock Pro (Servidor Rust y Editor de Escritorio)

Este documento registra la arquitectura, los componentes implementados y todos los avances realizados en el ecosistema de PC (`pc-companion-rust` y `pc-companion-winui`) junto con su sincronización con la app Android y la publicación en GitHub.

---

## 1. Arquitectura General y Empaquetado Unificado

1. **`pc-companion-rust/` (Servidor Backend Silencioso)**:
   - Motor asíncrono basado en **Tokio** y **Axum** (`ws://0.0.0.0:8081/ws`).
   - Compilado con `#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]` para ejecutarse 100% en segundo plano sin ventana CMD.
   - Incrustado como recurso (`EmbeddedResource`) dentro de `StreamDockPro.exe`, extraído y lanzado automáticamente por `App.xaml.cs` en `%LOCALAPPDATA%\StreamDockPro\server\pc-companion-rust.exe`.
   - Gestión de contextos aislados por `ClientUUID` mediante `ContextManager` con persistencia atómica en `%LOCALAPPDATA%\StreamDockPro\workspaces\` y mensajería por conexión (`DashMap<u64, ClientConn>` con colas `mpsc`, respuestas unicast y `broadcast_except` sin eco).

2. **`pc-companion-winui/` (Editor Gráfico de Escritorio .NET 8)**:
   - Aplicación WPF .NET 8 con arquitectura MVVM (`CommunityToolkit.Mvvm`).
   - Empaquetada como ejecutable único `dist/StreamDockPro.exe` e instalador gráfico `dist/StreamDockPro_Instalador.exe` con icono oficial multi-capa (`app_icon.ico`).
   - Incluye monitor automático de USB ADB (`UsbAdbMonitor.cs`) que ejecuta `adb reverse tcp:8081 tcp:8081` al detectar dispositivos Android conectados por cable.

---

## 2. Funcionalidades e Implementaciones Realizadas

### A. Backend Servidor Core (`pc-companion-rust`)
- **Control Exacto de Volumen por Barras Verticales (`win32_input.rs`)**:
  - **Volumen Maestro del PC (`VOLUME_SET:<0..100>`, `PC_SET_VOL:<0..100>`, `VOLUME_SLIDER_PC:<0..100>`)**: Invoca directamente `IAudioEndpointVolume::SetMasterVolumeLevelScalar` (vtable slot 7) y `SetMute(0)` (vtable slot 14) de Windows Core Audio para fijar el nivel exacto de `0%` a `100%`.
  - **Volumen Exclusivo de Spotify (`SPOTIFY_SET_VOL:<0..100>`, `VOLUME_SLIDER_SPOTIFY:<0..100>`)**: Recorre las sesiones de audio activas (`IAudioSessionEnumerator`) e invoca `ISimpleAudioVolume::SetMasterVolume` únicamente sobre el proceso `Spotify.exe` sin alterar el volumen de juegos ni del resto del PC.
- **Protocolo de Sincronización (`db_sync`) y Compactación Automática**:
  - Soporte completo para sincronización de `Workspace`, `update_button` y `delete_button`.
  - Al eliminar un botón, reordena y compacta automáticamente los botones restantes (`0..N`) sin dejar huecos vacíos.
- **Sincronización de Iconos (`icon_manager.rs`)**:
  - Preservación de imágenes PNG en Base64 (`data:image/png;base64,...`) de alta resolución `256×256` y asignación automática de iconos vectoriales por tipo de acción.
- **Integración Nativa con OBS WebSocket v5 (`obs_websocket.rs`)**:
  - Autenticación SHA-256 (`salt` + `challenge`), escaneo de escenas (`GetSceneList`) y fuentes (`GetSceneItemList`), cambio de escena, visibilidad de fuentes, mute de micrófono y control de transmisión/grabación.
- **Motor de Administrador de Tareas de Windows (`plugins/task_manager.rs`)**:
  - Escaneo nativo ultra-rápido de procesos mediante `CreateToolhelp32Snapshot` y detección de títulos de ventana con `EnumWindows` + `GetWindowTextW`.
  - Lectura de consumo de memoria RAM por proceso mediante `GetProcessMemoryInfo` (en Megabytes).
  - Protocolo WebSocket asíncrono con mensajes `get_processes` y `kill_process`.
  - Terminación segura de procesos por PID (`OpenProcess` + `TerminateProcess` y fallback `taskkill /F /PID`).

---

### B. Editor Gráfico de Escritorio (`pc-companion-winui`)
- **Espacio Dedicado de Barras Verticales de Volumen en el Perfil (`MainWindow.xaml`, `MainViewModel.cs`, `SpotifyController.cs`)**:
  - Panel **`🎚️ VOLUMEN`** a la derecha de la cuadrícula `4×5` del perfil activo.
  - Botones directos **`🔊 + Barra PC`** y **`🟢 + Spotify`** para agregar las barras deslizantes verticales al perfil en 1 clic (también disponibles en las categorías **`🎵 Audio PC`** y **`🟢 Spotify`**).
  - Sliders verticales (`0% - 100%`) sincronizados en tiempo real con Windows Core Audio (`IAudioEndpointVolume` e `ISimpleAudioVolume`), porcentaje en vivo y botón de silencio (`🔇`).
- **Rediseño de "TIPO DE ACCIÓN" en 8 Categorías Visuales**:
  - Matriz visual en 2 columnas para **`🎵 Audio PC`**, **`🟢 Spotify`**, **`🚀 Abrir App`**, **`🪟 Ventanas`**, **`🎥 OBS Studio`**, **`⌨️ Atajo Teclado`**, **`📄 Ir a Página`** y **`⚙️ Sistema PC`**, acompañada de vista previa en vivo y paleta rápida de 8 colores.
- **Grabador de Atajos en Vivo, Auto-Perfil, IP Local y Bandeja del Sistema**:
  - Grabación física de combinaciones de teclado (`IsRecordingHotkey`).
  - Detección automática del proceso en primer plano (`WindowController.GetForegroundProcessName`) para cambiar de perfil automáticamente (`AutoSwitchProcess`).
  - Detección y copia en 1 clic de la dirección IP LAN (`192.168.x.x:8081`).
  - Minimizado opcional a la bandeja del sistema de Windows (System Tray).
- **Extracción de Iconos Jumbo 256×256 (`IconExtractor.cs`)**:
  - Extracción nativa mediante `SHGetImageList` (`SHIL_JUMBO`) con recorte de márgenes transparentes y sincronización Base64 con Android.

---

### C. Optimizaciones de Estabilidad, Rendimiento, Arquitectura y Seguridad (P0, P1 y P2)

#### 1. Servidor Backend (`pc-companion-rust`)
- **Persistencia Atómica de Workspaces (`engines/storage_engine.rs`, `core/context_manager.rs`, `main.rs`)**:
  - `JsonFileStorageAdapter` conectado en arranque (`with_storage`, `load_all_workspaces`, `save_workspace_async`) con sanitización de UUID y escritura segura mediante archivo temporal `.json.tmp` + `rename`.
- **Despacho WebSocket por Conexión (`transport/ws_server.rs`)**:
  - Reemplazo del canal `broadcast` global por `DashMap<u64, ClientConn>` con colas `mpsc` (capacidad 256), evitando desconexiones silenciosas por `RecvError::Lagged`.
  - Respuestas **unicast** para consultas puntuales (`get_processes`, `get_audio_state`, `voicemeeter_get_state`, `obs_*`, `get_security_config`) y difusión `broadcast_except` sin eco para `db_sync` y `set_active_profile`.
  - Seguimiento real de estado `Online`/`Offline` del cliente en `ContextManager::set_status`.
- **Ejecución Win32 Completa y No Bloqueante (`plugins/win32_input.rs`, `engines/action_engine.rs`)**:
  - Atajos de teclado reales con `SendInput` (`parse_vk`, `parse_hotkey_vks`, `send_hotkey`, `is_extended_vk`), `SHOW_DESKTOP` (`WIN+D`), `SLEEP` (`SetSuspendState`), `SHUTDOWN` y `REBOOT`.
  - Control de Spotify migrado a `SendMessageTimeoutW` (`SMTO_ABORTIFHUNG`, 1 s) para impedir bloqueos si la ventana de Spotify no responde.
  - Lectura en vivo del estado de audio (`get_audio_state` → `audio_state` con volumen/mute maestro de Windows y sesión de `Spotify.exe`).
  - Todas las llamadas bloqueantes (Win32, Voicemeeter, TaskManager, lanzador de procesos) descargadas a `tokio::task::spawn_blocking`.
- **OBS WebSocket v5 Persistente (`plugins/obs_websocket.rs`)**:
  - Sesión persistente (`PersistentObsSession`) con reconexión automática, identificadores únicos (`AtomicU64`), manejo de `Ping`/`Pong` y reensamblado de frames fragmentados.
- **Voicemeeter Robusto (`plugins/voicemeeter.rs`)**:
  - Implementación de `Drop` (`VBVMR_Logout` + `FreeLibrary`), recuperación segura de mutex envenenado, recarga perezosa de DLL, detección real `connected` (`vm_type > 0`) y consolidación a una sola llamada `refresh_dirty()` por snapshot.
- **Descubrimiento mDNS 100% Offline (`transport/mdns_discovery.rs`)**:
  - Detección de IPv4 LAN sin requerir acceso a internet combinando sondeos de ruta UDP en subredes privadas y resolución del sistema (`ToSocketAddrs`), priorizando `192.168.x` > `10.x` > `172.16-31.x` y descartando loopback/APIPA/unspecified (con pruebas unitarias).
- **Seguridad LAN con PIN Opcional (`engines/security_engine.rs`, `transport/ws_server.rs`)**:
  - Configuración opcional mediante variable de entorno `STREAMDOCK_PAIRING_PIN` o archivo `%LOCALAPPDATA%\StreamDockPro\security.json`, verificación en tiempo constante y gestión exclusiva desde `loopback` (`get_security_config`, `set_pairing_pin`).
  - Uso de `ConnectInfo<SocketAddr>` para confiar automáticamente en conexiones locales `loopback` (USB ADB y Editor PC) y requerir autenticación a clientes LAN externos, respondiendo `auth_required` y aislándolos de broadcasts mientras no estén autenticados.

#### 2. Editor Gráfico de Escritorio (`pc-companion-winui`)
- **Cliente WebSocket Resiliente (`Services/WebSocketService.cs`)**:
  - Sincronización de envíos y reconexión con `SemaphoreSlim`, bucle `StartAutoReconnect()` con backoff exponencial, `KeepAliveInterval`, eventos `OnConnected`/`OnDisconnected`, propiedad `IsConnected` e implementación de `IDisposable`.
- **Ciclo de Vida Limpio y Sin Doble Ejecución (`App.xaml.cs`, `MainWindow.xaml.cs`, `ViewModels/MainViewModel.cs`)**:
  - `App.StopRustServer()` y `MainViewModel.Dispose()` garantizan la terminación limpia del proceso Rust embebido al cerrar completamente la aplicación.
  - Eliminada la doble ejecución en `ExecuteSelectedAction`, añadido `[RelayCommand] RefreshClientList()`, preservación del botón seleccionado en `UpdateVisibleButtons()` y resincronización automática al reconectar (`HandleWebSocketConnected`).
- **Rendimiento de UI y Sincronización Ligera (`MainViewModel.*.cs`, `Models/ButtonModel.cs`)**:
  - Cambio automático de perfil (`AutoSwitchProcess`) mediante mensaje ligero `set_active_profile` en lugar de retransmitir todo el `Workspace`.
  - Evita operaciones de disco en `ActionValue` que no representan rutas válidas y suprime la doble decodificación Base64 de iconos.
- **Monitor USB ADB Eficiente (`Services/UsbAdbMonitor.cs`)**:
  - Resolución cacheada de `adb.exe` (PATH y Android SDK) con backoff de 60 s cuando ADB no está presente.
  - Seguimiento por número de serie para ejecutar `adb reverse` solo ante dispositivos nuevos o refresco cada 60 s, timeout de 4 s con `Dispose()` de procesos y sondeo adaptativo de 10 s en estado estable.
- **Refactorización Modular de `MainViewModel`**:
  - División de `MainViewModel.cs` (~1,790 líneas) en cuatro archivos parciales cohesivos: `MainViewModel.cs`, `MainViewModel.Sync.cs`, `MainViewModel.Profiles.cs` y `MainViewModel.Actions.cs`.

---

### D. Evolución Reciente (v2.0.0 – v2.1.0+): Rediseño macOS/iOS, TikTok LIVE, Fader Voicemeeter, Corrección OBS/TikTok y Selector de Dispositivos Conectados

1. **Rediseño macOS/iOS, Multi-Idioma y ADB Embebido**:
   - Temas Claro/Oscuro (`Themes/MacLight.xaml`, `Themes/MacDark.xaml`), localización dinámica (`Resources/Strings.es.xaml`, `Strings.en.xaml`, `Strings.pt.xaml`) y 10 categorías visuales + **Multi-Acción (Macros)**.
   - El instalador generado por `crear_ejecutable_pc.bat` empaqueta `adb.exe`, `AdbWinApi.dll` y `AdbWinUsbApi.dll` para habilitar conexión USB automática sin dependencias externas.
2. **Integración y Estabilización de TikTok LIVE Studio y OBS Studio**:
   - Backend nativo `plugins/tiktok_live_studio.rs` y correcciones en `plugins/obs_websocket.rs` y `Services/ObsWebSocketClient.cs` para garantizar que los botones de OBS y TikTok LIVE Studio ejecuten sus comandos exactos sin interferencias con acciones multimedia/Spotify.
   - Nuevos presets rápidos en OBS Studio dentro de `MainWindow.xaml` y `MainViewModel.Actions.cs`: **Pausar grabación** (`PAUSE_RECORD`) y **Guardar Replay** (`SAVE_REPLAY`).
3. **Paridad de Voicemeeter y Dock Vertical de Volumen Voicemeeter**:
   - Catálogo completo de controles Voicemeeter en `MainWindow.xaml` y `MainViewModel.Actions.cs` con descripciones universales (sin nombres de hardware específicos de una sola PC).
   - Bandera de perfil `HasVoicemeeterVolumeBar` sincronizada en `workspace_engine.rs`, `voicemeeter.rs`, `ProfileModel.cs` y `MainViewModel.*.cs`, desplegando la tercera cápsula vertical deslizante con cambio rápido de canal (`Mic / VAIO / AUX / A1 / A2 / B1`) y botón de silenciado reactivo.
4. **Selector de Dispositivos Conectados Exclusivamente (`Online`)**:
   - `ContextManager::list_online_clients()` en `pc-companion-rust/src/core/context_manager.rs` filtra estrictamente `ConnectionStatus::Online` y ordena alfabéticamente; `transport/ws_server.rs` lo utiliza en registro, `get_client_list` y desconexión (cubierto por la prueba `list_online_clients_returns_only_connected_devices`, **21/21 pruebas Rust aprobadas**).
   - `MainViewModel.cs` y `MainViewModel.Sync.cs` eliminan el cliente ficticio inicial `UUID-AAA-111`, depuran clientes desconectados en tiempo real y exponen `HasConnectedClients` para mostrar el indicador limpio **«Sin dispositivos»** cuando no hay teléfonos conectados o un punto verde + `DisplayName` (con UUID en el *tooltip*) cuando sí los hay.
5. **Tipografía Nítida ClearType, Mayor Contraste y Redacción Pulida**:
   - `MainWindow.xaml` habilita `UseLayoutRounding="True"`, `SnapsToDevicePixels="True"`, `TextOptions.TextFormattingMode="Display"` y `TextOptions.TextRenderingMode="ClearType"`.
   - Mejora de contraste de `TextSecondaryBrush` y `TextTertiaryBrush` en `MacDark.xaml` y `MacLight.xaml`, elevación de tamaños de fuente mínimos (`8.5–9.5` → `10.5`, cabeceras `11`, teclas `12`, barra de estado `12`) y revisión general de textos en español.

---

### E. Suite v3.0: Mezclador WASAPI, Soundboard, Web/IA/Twitch/Discord, Live State, Web Deck PWA, MCP Server, QR y Deck Flotante
1. **Nuevos Plugins y Motores en Rust (`pc-companion-rust/`)**:
   - `plugins/audio_mixer.rs`: Mezclador WASAPI por aplicación (volumen, mute, peak VU), selector/ciclo de dispositivo de salida predeterminado y control de micrófono.
   - `plugins/soundboard.rs`: Reproductor nativo de clips de audio (MP3/WAV/OGG/M4A) con volumen, modo solapar/cortar, carpeta aleatoria y `STOP_ALL`.
   - `plugins/web_automation.rs` y `plugins/integrations.rs`: `OPEN_URL`, `HTTP_WEBHOOK`, `TEXT_SNIPPET`, `AI_PROMPT` (Ollama/OpenAI/Gemini), `TWITCH_ACTION` (Helix API) y `DISCORD_ACTION`, además de pasos condicionales y bucles en macros (`WAIT`, `CONDITION`, `REPEAT`) en `engines/action_engine.rs`.
   - `plugins/live_state.rs` + difusión en `main.rs`: Telemetría en vivo cada 2.5 s (OBS LIVE/REC/Escena/FPS/duración, Now Playing, CPU/RAM/GPU, volumen y micrófono).
   - `transport/web_client.rs` y `transport/mcp_server.rs`: Web Deck PWA en `http://<IP>:8081/` + `/manifest.json` y servidor MCP JSON-RPC 2.0 en `POST /mcp` (9 herramientas: `list_devices`, `get_live_status`, `list_profiles`, `set_button`, `trigger_action`, `get_audio_mixer`, `set_app_volume`, `play_sound`, `cycle_audio_output`).
   - `engines/workspace_engine.rs`: Campos v3.0 con `#[serde(default)]` (`double_tap_*`, `toggle_*`, `col_span`, `row_span`, `live_widget`, `folder_auto_return_sec`, `pinned_row_enabled`, `auto_return_*`). Verificado con **25/25 pruebas unitarias** (`cargo test`).
2. **Nuevas Ventanas y Capacidades en WPF (`pc-companion-winui/StreamDockWinUI/`)**:
   - `Services/QrCodeGenerator.cs` + `Views/QrPairingWindow.xaml(.cs)`: Código QR instantáneo (`streamdock://connect?...`), enlace Web Deck PWA y URL MCP; aprobación en escritorio de dispositivos nuevos (`pairing_request`/`pairing_decision`).
   - `Views/VirtualDeckWindow.xaml(.cs)`: Ventana flotante siempre visible con atajo global `Ctrl+Alt+Space`.
   - `ViewModels/MainViewModel.ProV3.cs`: Exportar/Importar `.sdprofile`, plantillas rápidas (Streaming Pro, Edición, Productividad, Audio Mixer), 5 nuevas categorías en el editor y parámetros Key Logic Pro. Empaquetado en `dist/StreamDockPro.exe` (0 errores, 0 advertencias).

---

### F. Depuración v3.1 y Acceso Web LAN Seguro con Confirmación en Servidor (Solo Control + Monitor PC)
1. **Limpieza de Editor y Catálogo Windows (`MainViewModel.Hotkeys.cs`, `MainWindow.xaml`, `web_automation.rs`)**:
   - Eliminadas Plantillas, categorías Mixer / Web/IA / Twitch / Widget / Multi-Acción y todo el emparejamiento por QR (`QrPairingWindow.xaml(.cs)`, `QrCodeGenerator.cs`).
   - Añadidas la categoría **`🌐 Abrir URL`** (navegador predeterminado vía `ShellExecuteW`) y el catálogo buscable de **104 atajos de teclado de Windows**.
2. **Cliente Web LAN de Solo Lectura + Seguridad en Servidor (`context_manager.rs`, `ws_server.rs`, `web_client.rs`, `web/*`, `MainWindow.xaml(.cs)`, `MainViewModel.ProV3.cs`)**:
   - Activos embebidos `pc-companion-rust/web/{index.html, styles.css, app.js, icon.svg}` servidos en `GET /`, `/styles.css`, `/app.js`, `/icon.svg`, `/manifest.json` (`Cache-Control: no-store`).
   - Interfaz móvil idéntica a la app Android (`MacStudioDark` / `MacStudioLight`), con únicamente **2 pestañas**: **Panel** (perfiles reales del servidor vía `list_workspaces()`, actualizaciones en vivo por `db_sync`, Live Tally, barras verticales de volumen del perfil y confirmación para acciones críticas, sin controles de edición) y **Monitor PC** (tarjetas CPU/GPU con colores NVIDIA/AMD/Intel, sparklines SVG, RAM, red, discos, uptime y sondeo adaptativo cada 1.5 s).
   - **Confirmación obligatoria en el PC para clientes LAN**: `register_web_viewer` exige PIN LAN (si está activo) + confirmación explícita en `MainWindow.xaml.cs` con **código de verificación de 6 dígitos** (`XXX · XXX`), sin contaminar `list_online_clients()`.
   - **Bloqueo de edición en el servidor**: `is_web_viewer_command_allowed()` rechaza cualquier escritura/administración (`db_sync`, `obs_config`, `kill_process`, `set_pairing_pin`, `set_active_profile`, `pairing_decision`, etc.) y `revoke_web_sessions` revoca al instante todos los navegadores autorizados desde el botón **`🔒 Revocar Web`** junto a **`🌐 Web`** en la barra superior.
   - Verificado con **32/32 pruebas Rust aprobadas** (`cargo test`), compilación release + publicación de `dist/StreamDockPro.exe` (0 errores, 0 advertencias) y comprobación HTTP `200 OK` en vivo sobre `http://127.0.0.1:8081`.

---

### G. Dispositivo Web Permanente (`WEB-DEVICE-MAIN`) con Registro de PIN de 6 Dígitos
1. **Almacenamiento Atómico y Perfil Permanente (`security_engine.rs`, `context_manager.rs`, `main.rs`, `ws_server.rs`)**:
   - `SecurityEngine::load_web_device_config()` / `save_web_device_config()` persisten `web_registered`, `web_pin` (validado estrictamente como 6 dígitos `0-9` mediante `is_valid_six_digit_pin`) y `web_device_name` en `%LOCALAPPDATA%\StreamDockPro\security.json` sin alterar `pairing_pin`.
   - `ContextManager::PERMANENT_WEB_DEVICE_UUID = "WEB-DEVICE-MAIN"` y `ensure_permanent_web_workspace()` garantizan un workspace fijo en `%LOCALAPPDATA%\StreamDockPro\workspaces\WEB-DEVICE-MAIN.json` que nunca se pierde al desconectar el navegador, revocar sesiones, cambiar el PIN o reiniciar el PC.
   - `ServerState::list_visible_clients()` mantiene visible **`🌐 Dispositivo Web`** en *Dispositivos Conectados* del servidor siempre que esté registrado, mientras filtra dispositivos Android solo a `Online`.
   - Comandos `loopback`: `register_web_device`, `update_web_pin`, `unregister_web_device`, `get_web_access_info` y `revoke_web_sessions`. Verificado con **34/34 pruebas unitarias Rust aprobadas** (`cargo test`).
2. **UI de Registro Flotante en WPF y Cliente Web (`WebAccessWindow.xaml(.cs)`, `MainViewModel.ProV3.cs`, `web/app.js`)**:
   - `WebAccessWindow` funciona como asistente de registro permanente (creación de PIN de 6 dígitos + **🎲 Sugerir**) cuando no está registrado, y como panel de acceso permanente (URL, PIN guardado, **✏️ Cambiar PIN**, **🔒 Revocar** y **Desactivar**) una vez registrado.
   - El navegador del teléfono valida el PIN de 6 dígitos (mostrando estado `not_registered` si aún no se creó en el PC), solicita confirmación en el PC y se enlaza directamente a `WEB-DEVICE-MAIN` sin selector de dispositivos y en estricto modo solo lectura.
   - Compilado y publicado en `dist/StreamDockPro.exe` y `dist/pc-companion-rust.exe`.
3. **Drag & Drop Universal desde Categorías de Acción + Guardado en Lote (`MainWindow.xaml(.cs)`, `ButtonModel.cs`, `MainViewModel.cs`, `MainViewModel.Actions.cs`, `MainViewModel.Sync.cs`)**:
   - Eventos tunelizados en `ActionCatalogScrollViewer` (`ActionCatalog_PreviewMouseLeftButtonDown`/`Move`/`Up`) + `IsAssignableActionCommand()` / `AssignDraggedActionToButton()` permiten arrastrar cualquier opción de cualquier categoría sobre cualquier ranura de la cuadrícula manteniendo el clic tradicional y preservando `SelectedCategoryTab` para asignaciones rápidas consecutivas.
   - Cada botón modificado mantiene su bandera `ButtonModel.HasUnsavedChanges` (punto indicador ámbar en la cuadrícula) sin perder cambios al seleccionar otra tecla; el botón muestra **`● Guardar (N)`** y `SaveButtonConfiguration()` persiste todos los botones pendientes de una sola vez en sus posiciones exactas vía `SyncFullWorkspace()`.
4. **Filas y Columnas Personalizables por Perfil (`CreateProfileWindow.xaml(.cs)`, `ProfileModel.cs`, `MainViewModel.*.cs`, `MainWindow.xaml(.cs)`, `VirtualDeckWindow.xaml`, `web/app.js`, `StreamDockRepository.kt`)**:
   - `ProfileModel` añade `GridRows`, `GridCols` (`1..8`, por defecto `4×5`), `SafeGridRows`, `SafeGridCols`, `TotalSlots` y `GridSizeLabel`.
   - Nuevo diálogo flotante `Views/CreateProfileWindow.xaml(.cs)` al pulsar **`+ Nuevo`**: nombre del perfil, steppers de **Filas (`1..8`)** y **Columnas (`1..8`)**, presets rápidos (`2×3`, `3×3`, `3×4`, `4×4`, `4×5`, `5×4`, `5×6`), vista previa dinámica `UniformGrid` y selector opcional de Auto-Cambio (`.exe`).
   - Edición en vivo de `EditingProfileRows` / `EditingProfileCols` desde *Perfil Activo* en la barra lateral (con confirmación si reducir el tamaño eliminaría botones configurados) y badge `{Binding GridSizeLabel}` en la lista de perfiles.
   - Cuadrícula principal (`MainWindow.xaml`) y Deck Flotante (`VirtualDeckWindow.xaml`) enlazados dinámicamente a `ActiveGridRows`/`ActiveGridCols`; `SyncFullWorkspace()`, `db_sync`/`register_ack` y exportación/importación `.sdprofile` serializan y restauran `grid_rows` y `grid_cols` por perfil.
   - `web/app.js` renderiza `1..8` filas/columnas con clase `dense-grid` para cuadrículas grandes (`>= 6`), `StreamDockRepository.kt` adopta `grid_rows`/`grid_cols` del servidor sin sobrescribirlos con Room, y `workspace_engine.rs` valida el round-trip (**35/35 pruebas Rust**, Android `testDebugUnitTest` y `dist/StreamDockPro.exe` + `dist/pc-companion-rust.exe` publicados con 0 errores).
5. **Cliente Web Horizontal/Compacto y Corrección de las 3 Barras de Volumen (`web/*`, `App.xaml.cs`, `MainViewModel.Profiles.cs`)**:
   - Barra superior compacta con **Panel / Monitor PC** junto al selector de tema, modo lateral derecho (`data-layout="side"`) con botón de rotación manual `↻`, y verificación SHA-256 en `App.xaml.cs` para actualizar `pc-companion-rust.exe` automáticamente.
   - Sincronización inmediata y visualización simultánea de las 3 barras verticales (**PC**, **Spotify** y **Voicemeeter**) en WPF y Web con niveles reales en vivo.
6. **Acciones Secundarias y Doble Toque Ligadas a `Abrir app` + Separación de `Comportamiento y Apariencia` (`win32_input.rs`, `process_launcher.rs`, `icon_manager.rs`, `WindowController.cs`, `MainViewModel.ProActions.cs`, `MainViewModel.cs`, `MainWindow.xaml`)**:
   - Nuevos comandos dirigidos por proceso en Rust y WPF: `WIN_FOCUS:<exe>` (restaura y trae al frente con `AttachThreadInput`), `WIN_KILL:<exe>`, `WIN_RESTART:<ruta>` y `APP_MUTE:<exe>` (WASAPI), eliminando el fallback a la ventana activa cuando el programa objetivo no tiene ventana abierta (**36/36 pruebas Rust aprobadas** con `parses_targeted_window_actions_and_never_falls_back_on_missing_app`).
   - Resolución automática de accesos directos `.lnk` al `.exe` real (`WindowController.ResolveExecutableTarget`) y retargeting automático si se reemplaza la app asignada al botón.
   - En `MainWindow.xaml`, **Acción Secundaria (Pulsación Larga)** y **Doble Toque** aparecen exclusivamente dentro de **`🚀 Abrir app`** ligados al programa elegido (Ventana, Audio y controles nativos para OBS/Spotify/TikTok/Voicemeeter), mientras **Comportamiento y Apariencia** (*Confirmar 1,2 s*, *Push-to-Talk*, *Alternar 2 estados ON/OFF* colapsable y *Ancho/Alto* `1..4`) permanece siempre visible para todas las categorías. Publicado en `dist/StreamDockPro.exe` y `dist/pc-companion-rust.exe` (0 errores).
7. **Soporte Universal para Juegos con Launchers, `.url`, Wrappers y Anti-Cheat (`GameLauncherResolver.cs`, `win32_input.rs`, `audio_mixer.rs`, `WindowController.cs`, `MainViewModel.ProActions.cs`, `MainWindow.xaml`)**:
   - `GameLauncherResolver.cs`: resuelve `.url` y `.lnk` (target + arguments) de Epic (`Manifests/*.item`, `IconFile`), Steam (`libraryfolders.vdf`, `appmanifest_*.acf`), Xbox/Game Pass (`MicrosoftGame.config`, `AppxManifest.xml`), Battle.net, Riot Client, Rockstar, EA App, Ubisoft Connect y wrappers (`gamelauncher.exe`/`gamelaunchhelper.exe` → `cod.exe`, `Fortnite.url` → `FortniteClient-Win64-Shipping.exe`) hacia `ResolvedAppTarget` (`ExeName`, `InstallDir`, `LaunchPath`, `TitleHint`, `PlatformBadge`).
   - `win32_input.rs` y `WindowController.cs`: motor de puntuación en 4 niveles (`exe` exacto 100 pts → directorio de instalación 80 pts ignorando launchers/helpers → stem 60 pts → título seguro 40 pts con lista negra estricta de navegadores y shells del SO), formato retrocompatible `<CMD>:<exe>;dir=<dir>;title=<title>`, reinicio en 2 partes `WIN_RESTART:<spec>|<launch_path>` y fallback `WM_CLOSE` en `WIN_KILL` cuando anti-cheats de kernel (EAC/Ricochet/Vanguard) bloquean `taskkill /F`. `audio_mixer.rs` resuelve el proceso real antes de silenciar en WASAPI.
   - `MainWindow.xaml` + `MainViewModel.ProActions.cs`: campo editable **`PROCESO REAL A CONTROLAR (.EXE)`** con conservación de override manual y selector en vivo **`🎯 Abierto`** (`WindowController.GetRunningControllableApps`) para vincular cualquier juego en ejecución en 1 clic sin modificar la ruta original de apertura. Verificado con **37/37 pruebas unitarias Rust** (`four_level_matcher_resolves_fortnite_warzone_and_blocks_browsers`) y publicado en `dist/StreamDockPro.exe` + `dist/pc-companion-rust.exe` (0 errores).
8. **Empaquetado y Lanzamiento Unificado `v3.0.0`**:
   - Versiones alineadas a `3.0.0` / `3.0.0.0` en `Cargo.toml`, `StreamDockWinUI.csproj`, `app.manifest` y `crear_ejecutable_pc.bat`.
   - Generación completa con `crear_ejecutable_pc.bat`: `dist/StreamDockPro.exe` (**9.24 MB**, `3.0.0.0`) y `dist/StreamDockPro_Instalador.exe` (**13.3 MB**, `3.0.0.0`, con ADB USB integrado) + **37/37 pruebas unitarias Rust aprobadas**.
9. **Empaquetado MSIX (Microsoft Store), SignPath Foundation y Firma Local Windows**:
   - Plantilla y empaquetado MSIX (`packaging/msix/AppxManifest.template.xml`, `packaging/build-msix.ps1`, `crear_msix_store.bat`, `.github/workflows/release-windows-msix.yml`) para `Yokerman.StreamDockPro` (`9NPG5ZWC1P77`): certificado, firmado oficialmente por Microsoft y **publicado en Microsoft Store** (`https://apps.microsoft.com/detail/9NPG5ZWC1P77`).
   - Infraestructura de firma digital abierta con **SignPath Foundation** (`LICENSE` MIT, `CODE_SIGNING_POLICY.md`, `.github/workflows/release-windows-signpath.yml`, `packaging/inno/StreamDockPro.iss`) y firma local con certificado (`packaging/sign-local.ps1`, `firmar_local_inno.bat`), documentado en `packaging/GUIA_FIRMA_DIGITAL.md`.





