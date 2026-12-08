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

