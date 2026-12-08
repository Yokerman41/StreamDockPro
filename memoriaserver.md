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
