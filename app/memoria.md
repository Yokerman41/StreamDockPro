# Memoria del Proyecto - Stream Dock Pro (Android, Servidor Rust, Editor PC y Web Oficial)

Este documento detalla la evolución, arquitectura, correcciones y todas las funcionalidades implementadas en la aplicación Android (`app`), el servidor backend (`pc-companion-rust`), el editor de escritorio (`pc-companion-winui`), el sistema de empaquetado e instalador único y la página web oficial (`index.html`).

---

## 1. Correcciones de Estabilidad Inicial
- **Compilación de Compose**: Se eliminaron bloques `try-catch` alrededor de funciones composables en `ButtonTile.kt`, sustituyéndolos por lógica de estado recordada (`remember`).
- **Resolución de Ámbitos**: Se corrigieron errores de receptores implícitos en animaciones de visibilidad en `GridScreen.kt`.
- **Ajustes de Memoria**: Se aumentó la memoria del demonio de Gradle (`-Xmx4g`) para soportar la compilación de librerías extensas como `material-icons-extended`.

---

## 2. Interfaz de Usuario (UI) Moderna, Experiencia (UX) y Adaptabilidad Total
### Sistema de Diseño (Atomic Design & Cyber-Deck UI)
- **`AtomicComponents.kt`**: Componentes reutilizables (`StyledInput`, `PrimaryActionButton`, `SectionHeader`) con estética "Cyber-Obsidian / Stream Deck".
- **Teclas con Relieve 3D Tactile Keycaps (`ButtonTile.kt`)**:
  - Superficie biselada con brillo superior especular, indicador LED inferior de estado activo, respuesta elástica al presionar (`animateFloatAsState` con resorte) y retroalimentación háptica (`HapticFeedbackType`).
  - En modo normal, las casillas vacías se muestran como paneles oscuros discretos; en **Modo Edición (`✏️ EDITAR`)**, se iluminan con un botón `+` para configurarlas en 1 toque.

### Navegación Simplificada y Adaptabilidad Multi-Pantalla (`MainScreen.kt`, `BottomNavBar.kt`, `CommandHeader.kt`)
- **4 Destinos Principales Claros**:
  1. **`Panel Deck`**: Cuadrícula interactiva de perfiles + Espacio de Barras Verticales de Volumen.
  2. **`Quick Deck`**: Centro rápido de ventanas, volumen maestro, Spotify exclusivo y energía del PC.
  3. **`OBS Studio`**: Centro de mando en vivo con matriz adaptable de escenas y fuentes.
  4. **`Conexión`**: Estado de red, dirección IP de la PC con chips de 1 toque y credenciales de OBS / Streamer.bot.
- **Adaptación Automática a Teléfonos, Tablets, Vertical y Horizontal**:
  - **Modo Vertical (Portrait)**: `Scaffold` con `CommandHeader` superior y `BottomNavBar` inferior.
  - **Modo Horizontal (Landscape)**: `Row` con riel lateral izquierdo (`SideNavRail`) y `CommandHeader` compacto, liberando el 100% del alto para las teclas y los faders de volumen.
  - **Transposición Inteligente de Cuadrícula**: Cuando el dispositivo está en horizontal (`isLandscape && rawRows > rawCols`), las cuadrículas verticales (como `5×4` o `4×3`) se rotan automáticamente a `4×5` o `3×4`.
  - **Modo Consola a Pantalla Completa (`🔲`)**: Botón en el encabezado que oculta las barras de navegación para dejar exclusivamente el panel de botones y las barras de volumen ocupando toda la pantalla.
  - **Pantalla Siempre Activa (`FLAG_KEEP_SCREEN_ON`)**: Evita que el teléfono o tablet se bloquee mientras se usa como consola sobre el escritorio.

---

## 3. Barras Deslizantes Verticales de Volumen y Espacio de Volumen en el Perfil (`0% - 100%`)
Tanto en el **Editor de PC** como en la **App de Android**, el control de volumen para **Volumen Maestro del PC** y **Spotify Exclusivo** se puede agregar como **barras deslizantes verticales (faders)** para subir o bajar el nivel deslizando de arriba a abajo (`100%` arriba → `0%` abajo):

### A. Espacio Dedicado de Volumen dentro del Perfil (`🎚️ VOLUMEN`)
- **En el Editor de PC (`MainWindow.xaml` y `MainViewModel.cs`)**:
  - A la derecha del lienzo `4×5` del perfil se encuentra el espacio **`🎚️ VOLUMEN`**.
  - Permite activar con 1 clic **`🔊 + Barra PC`** (`VOLUME_SLIDER_PC`) y/o **`🟢 + Spotify`** (`VOLUME_SLIDER_SPOTIFY`), o elegirlos desde la sección **`TIPO DE ACCIÓN`** → **`🎵 Audio PC`** y **`🟢 Spotify`**.
  - Muestra sliders verticales (`Orientation="Vertical" Minimum="0" Maximum="100"`) con porcentaje en vivo, botón de silencio rápido (`🔇`) y botón (`✕`) para quitar la barra del perfil.
- **En la App Android (`GridScreen.kt`, `ButtonTile.kt` y `ButtonConfigDialog.kt`)**:
  - **Activación en 1 Toque desde el Perfil**: En la barra superior de páginas (`PageSelector`), junto a los perfiles y `+ Página`, se incluyen los botones **`🎚️ +Vol PC`** y **`🟢 +Spotify`** para agregar u ocultar las barras verticales en el perfil activo al instante.
  - **Dock Lateral de Faders Verticales (`ProfileVolumeFaderDock` y `VerticalVolumeFaderBar`)**: Cuando el perfil tiene activada la barra de PC, la de Spotify o ambas, se despliega a la derecha de la botonera un espacio dedicado con pistas táctiles verticales, escala graduada, relleno con degradado luminoso en tiempo real, indicador `thumb` y botón `🔇` de silencio.
  - **Deslizamiento Directo sobre el Botón (`ButtonTile.kt`)**: Los botones configurados con `VOLUME_SLIDER_PC` o `VOLUME_SLIDER_SPOTIFY` también muestran una barra vertical interna de nivel y permiten deslizar el dedo de arriba a abajo directamente sobre la tecla.

### B. Control Exacto de Audio en Windows Core Audio (`0%` a `100%`)
- **Servidor Rust (`pc-companion-rust/src/plugins/win32_input.rs`)**:
  - Soporta `VOLUME_SET:<0..100>`, `PC_SET_VOL:<0..100>` y `VOLUME_SLIDER_PC:<0..100>` ajustando el volumen maestro de Windows mediante COM `IAudioEndpointVolume::SetMasterVolumeLevelScalar` (y desmuteando automáticamente).
  - Soporta `SPOTIFY_SET_VOL:<0..100>` y `VOLUME_SLIDER_SPOTIFY:<0..100>` ajustando exclusivamente la sesión de audio de `Spotify.exe` mediante `ISimpleAudioVolume::SetMasterVolume` sin alterar el volumen de juegos ni del resto del sistema.
- **Servicio de Audio en Editor PC (`SpotifyController.cs`)**:
  - Interop COM con `IAudioEndpointVolume` (`GetMasterVolumePercent` / `SetMasterVolumePercent`) e `ISimpleAudioVolume` (`GetSpotifyVolumePercent` / `SetSpotifyVolumeScalar`) para sincronizar y aplicar en tiempo real el porcentaje de las barras verticales en Windows.

---

## 4. Rediseño de "TIPO DE ACCIÓN" en 8 Categorías Visuales (PC y Android)
Tanto en el panel derecho del **Editor de PC (`MainWindow.xaml`)** como en el modal de configuración de la **App Android (`ButtonConfigDialog.kt`)**, la configuración de botones se organiza en **3 zonas sin scroll innecesario** y **8 categorías claras**:
1. **Zona 1 (Cabecera Compacta)**: Mini vista previa en vivo del botón + campo de etiqueta + **Paleta de 8 Colores en 1 Clic**.
2. **Zona 2 (8 Categorías Visuales + Catálogo de Presets en 2 Columnas)**:
   - **`🎵 1. Audio PC`**: Barra Deslizante de Volumen PC (`VOLUME_SLIDER_PC`), Play/Pausa global, Silenciar PC, Subir/Bajar Volumen, Pista Anterior/Siguiente.
   - **`🟢 2. Spotify Exclusivo`**: Barra Deslizante de Volumen Spotify (`VOLUME_SLIDER_SPOTIFY`), Play/Pausa en 2do plano, Abrir Spotify, Anterior, Siguiente, Spotify Vol+, Spotify Vol-, Silenciar solo Spotify.
   - **`🚀 3. Abrir Aplicación`**: Selector de programas (`.exe`), accesos directos (`.lnk`) o arrastrar y soltar desde el Escritorio con extracción automática de icono 256×256.
   - **`🪟 4. Gestión de Ventanas`**: Minimizar ventana activa (`WIN_MINIMIZE`), Maximizar/Restaurar (`WIN_MAXIMIZE`), Cerrar ventana (`WIN_CLOSE`) y Mostrar Escritorio (`SHOW_DESKTOP`).
   - **`🎥 5. OBS Studio`**: Auto-escaneo en 1 clic de escenas y fuentes por WebSocket v5, Stream, Grabar y Mute Mic OBS.
   - **`⌨️ 6. Atajo de Teclado`**: **Grabador Interactivo de Teclas (`🎹 Grabar Combinación`)** + presets listos (`Ctrl+Shift+M` Mute Discord, `Win+Shift+S` Captura, Copiar, Pegar, `Alt+Tab`, `Alt+F4`).
   - **`📄 7. Ir a Página`**: Selector directo de perfiles/páginas para crear botones de navegación entre pantallas.
   - **`⚙️ 8. Sistema PC`**: Bloquear PC (`Win+L`), Suspender, Reiniciar y Apagar PC.
3. **Zona 3 (Barra Fija de Acciones)**: Botones siempre visibles para **Probar**, **Guardar** y **Eliminar**.

---

## 5. Mejoras Avanzadas de Productividad en Editor PC y App Android
1. **Detección y Copia de IP Local en 1 Clic (`MainViewModel.cs` / `MainWindow.xaml`)**:
   - El encabezado del Editor de PC detecta automáticamente la IP LAN real (`192.168.x.x:8081`) y permite copiarla al portapapeles con un clic para vincular dispositivos por Wi-Fi sin abrir `cmd` ni `ipconfig`.
2. **Cambio Automático de Perfil según Juego o Programa Activo (`AutoSwitchProcess`)**:
   - Monitor en segundo plano (`DispatcherTimer` cada 1.5s + `WindowController.GetForegroundProcessName()`) que detecta qué aplicación está en primer plano en Windows (ej. `obs64.exe`, `Spotify.exe`) y cambia automáticamente el perfil activo tanto en PC como en el teléfono Android.
3. **Drag & Drop y Modo Edición Rápida (`✏️ EDITAR`)**:
   - En PC: Arrastrar y soltar botones para reordenarlos instantáneamente o soltar archivos `.exe` / `.lnk` desde Windows sobre cualquier celda.
   - En Android: Interruptor **`✏️ EDITAR`** en la barra superior para abrir o mover cualquier botón con un solo toque, además del gesto clásico de pulsación larga.
4. **Minimizado a la Bandeja del Sistema (System Tray)**:
   - Icono nativo en la bandeja del sistema de Windows con menú contextual (*Abrir Stream Dock Pro*, *Reiniciar Servidor Rust*, *Salir Completamente*).

---

## 6. Iconos Oficiales, Ejecutable Único, Instalador y Página Web en GitHub
- **Icono Oficial Vectorial y Multi-Capa (`app_icon.ico` y Adaptive Icon Android)**:
  - Icono `.ICO` de alta resolución (`256×256`, `64×64`, `48×48`, `32×32`, `16×16`) incrustado en el ejecutable de PC, ventana WPF, bandeja del sistema e instalador.
  - Adaptive Icon completo en Android (`ic_launcher.xml`, `ic_launcher_round.xml`, `ic_launcher_foreground.xml`, `ic_launcher_background.xml`, `ic_launcher_monochrome.xml`).
- **Ejecutable Único e Instalador Gráfico de Windows (`crear_ejecutable_pc.bat`)**:
  - Compila `pc-companion-rust.exe` en modo Release sin ventana de consola (`#![windows_subsystem = "windows"]`).
  - Incrusta el servidor Rust dentro de `StreamDockPro.exe` (`EmbeddedResource`) y lo extrae/ejecuta automáticamente en `%LOCALAPPDATA%\StreamDockPro\server\pc-companion-rust.exe`.
  - Genera el instalador gráfico en un solo archivo `dist/StreamDockPro_Instalador.exe` (y copia automática al Escritorio).
- **APK Firmado de Android (`crear_apk_android.bat`)**:
  - Compila y exporta `dist/Android/StreamDockPro.apk` (y copia en el Escritorio) e instala directamente por ADB si hay un dispositivo conectado.
- **Página Web Oficial Interactiva (`index.html` y GitHub Pages)**:
  - Landing page moderna en `index.html` con simulador interactivo en vivo de la consola Stream Dock y de las barras deslizantes verticales de volumen (`🔊 PC` y `🟢 SPO`), enlaces de descarga directa y flujo de publicación automática en `.github/workflows/pages.yml`.

---

## 7. Administrador de Tareas de Windows Integrado en la App Android (`TaskManagerScreen.kt`)
- **Ubicación en Navegación**: Integrado como pestaña intermedia entre **`OBS Studio`** y **`Conexión`** (`Panel Deck` | `Quick Deck` | `OBS Studio` | `Tareas` | `Conexión`).
- **Visualización en Tiempo Real**: Lista dinámica de todos los procesos y programas en ejecución en Windows, con diferenciación automática entre aplicaciones con ventana abierta y procesos de fondo.
- **Información Detallada por Proceso**: Título real de la ventana activa, nombre del ejecutable (`.exe`), PID de Windows y memoria RAM en Megabytes (`MB`) con badges cromáticos.
- **Búsqueda y Filtros**: Buscador instantáneo por nombre/PID/título y filtros de 1 toque (`Apps con Ventana` vs `Todos los Procesos`).
- **Finalización Remota de Procesos**: Botón `Finalizar` que invoca `kill_process` en el servidor Rust mediante `OpenProcess` + `TerminateProcess` / `taskkill /F /PID`, con diálogo de confirmación de seguridad.
- **Optimización Integral para Modo Horizontal (Landscape)**:
  - **Scroll Unificado Natural**: La cabecera, la barra de búsqueda y los filtros de selección se integraron directamente dentro del contenedor desplazable (`LazyColumn`). Al deslizar hacia arriba o hacia abajo, estos elementos se mueven suavemente con la lista en lugar de quedar fijos, liberando el 100% de la altura de la pantalla para visualizar los procesos.
  - **Buscador y Filtros en Fila Compacta**: En orientación horizontal, la barra de búsqueda y los botones de filtro se organizan lado a lado en una sola fila (`Row(height = 44.dp)`), ahorrando más del 50% del espacio vertical.
  - **Cuadrícula de 2 Columnas Paralelas**: Los procesos se agrupan en pares (`chunked(2)`) ocupando dos columnas balanceadas en pantallas panorámicas, lo que permite visualizar entre 6 y 10 procesos simultáneamente sin recortes ni saturación.

---

## 8. Integración Nativa con Voicemeeter Banana (Audio Profesional)
- **Conexión Directa con la API Oficial de Voicemeeter (`VoicemeeterRemote64.dll`)**:
  - El servidor Rust (`pc-companion-rust/src/plugins/voicemeeter.rs`) localiza y enlaza en tiempo de ejecución la biblioteca oficial instalada en `C:\Program Files (x86)\VB\Voicemeeter\VoicemeeterRemote64.dll`.
  - Inicializa sesión con `VBVMR_Login` y detecta automáticamente el tipo de consola (`Voicemeeter Banana` = Tipo 2).
  - Control instantáneo sin latencia ni atajos de teclado para entradas físicas (`Strip[0]` Micrófono Realtek), entradas virtuales (`Strip[3]` VAIO y `Strip[4]` AUX), y salidas master (`Bus[0..4]`).
- **Matriz de Control Visual en Quick Deck (`ApplicationsScreen.kt`)**:
  - Tarjeta interactiva **`VOICEMEETER BANANA`** en el centro de control rápido:
    - **Fila de Salidas Master A1..B2**: Botones táctiles de 1 toque para encender o silenciar (`ON / MUTE`) las salidas `A1` (Altavoces), `A2` (Auriculares), `A3` (F998), `B1` (Stream OBS) y `B2` (Aux Virtual).
    - **Matriz de Enrutamiento por Entrada**: Filas dedicadas para *Micrófono (Input 1)*, *PC / Juegos (VAIO)* y *Música / Chat (AUX)* con interruptor de Mute individual y matriz de 5 selectores directos (`[A1]`, `[A2]`, `[A3]`, `[B1]`, `[B2]`) con iluminación reactiva.
- **Presets de Acción en el Editor de PC y Modal de Configuración Android**:
  - Categoría **`🎛️ Voicemeeter`** con acciones inmediatas para Salidas Master (`VOICEMEETER_OUTPUT_A1` hasta `B2`), Mute de entradas y conmutación de enrutamiento a cualquier bus (`VOICEMEETER_TOGGLE:Strip[x].A1..B2`).
- **Faders Verticales Táctiles para Pistas de Voicemeeter**:
  - Soporte para botones deslizantes táctiles en el perfil de la app (`VOLUME_SLIDER_VM_STRIP0` para Micrófono, `VOLUME_SLIDER_VM_STRIP3` para PC VAIO, `VOLUME_SLIDER_VM_STRIP4` para AUX).
  - Permiten modular la ganancia en decibelios de cada canal deslizando el dedo de arriba a abajo directamente sobre el botón.

---

## 9. Optimizaciones de Rendimiento, Sincronización Incremental, Seguridad LAN y R8 (P1 y P2)
- **Sincronización Incremental en Room y WebSocket (`Daos.kt`, `StreamDockRepository.kt`, `ProtocolModels.kt`)**:
  - Nuevas operaciones incrementales en Room (`updateActiveProfile`, `upsertButtonAndVersion`) para evitar reescribir toda la base de datos ante cambios puntuales.
  - Protocolo ligero `set_active_profile` para cambiar de perfil al instante y `db_sync` incremental de un solo botón al editar teclas.
- **Sincronización en Tiempo Real de Audio y Voicemeeter (`StreamDockRepository.kt`, `StreamDockViewModel.kt`, `ApplicationsScreen.kt`, `GridScreen.kt`)**:
  - Nuevos DTOs `AudioState` y `VoicemeeterState` (`Strip`/`Bus`) consultados automáticamente tras `REGISTER_ACK`.
  - Los sliders verticales de PC, Spotify y Voicemeeter (`GridScreen.kt`) y la matriz de control rápido (`ApplicationsScreen.kt`) reflejan el volumen y estado mute real del PC, incorporando throttling por clave y `rememberUpdatedState` para gestos táctiles fluidos.
- **Decodificación Asíncrona de Iconos con Caché Acotada (`IconMapper.kt`, `ButtonTile.kt`)**:
  - Sustitución de mapa ilimitado por `LruCache<String, ImageBitmap>` acotada a **16 MiB** indexada por hash **SHA-256**.
  - Decodificación Base64 fuera del hilo principal mediante `decodeBitmapAsync` en `Dispatchers.Default` integrado con `produceState` en `ButtonTile.kt`, eliminando tirones al renderizar cuadrículas con muchos iconos personalizados.
- **Ciclo de Vida, Polling y Reconexión Resiliente (`TaskManagerScreen.kt`, `StreamDockViewModel.kt`, `WebSocketClient.kt`)**:
  - Polling automático de procesos en `TaskManagerScreen.kt` gobernado por `repeatOnLifecycle(Lifecycle.State.STARTED)` para detener tráfico y batería cuando la app pasa a segundo plano.
  - Reconexión WebSocket con backoff exponencial (`1.5 s → 3 s → 6 s → 10 s`) y cierre limpio de corrutinas y cliente mediante `repository.close()` en `ViewModel.onCleared()`.
- **Autenticación LAN Opcional por PIN (`ConnectionSettingsManager.kt`, `WebSocketClient.kt`, `CommandHeader.kt`, `ConfigurationScreen.kt`, `MainScreen.kt`, `MainActivity.kt`)**:
  - Persistencia del PIN opcional de vinculación LAN y envío en el registro WebSocket (`register`).
  - Nuevo estado `ConnectionStatus.AUTH_REQUIRED` cuando el servidor rechaza una conexión LAN sin PIN válido (badge `PIN REQ.` en `CommandHeader`, banner informativo y campo dedicado en `ConfigurationScreen.kt`), manteniendo las conexiones USB ADB (`127.0.0.1`) libres de PIN.
- **Compilación Release con R8 y Pruebas Unitarias (`build.gradle.kts`, `proguard-rules.pro`, `ProtocolCompatibilityTest.kt`)**:
  - Habilitados `isMinifyEnabled = true` e `isShrinkResources = true` en `release` con reglas ProGuard/R8 mínimas para Gson y OkHttp.
  - Verificación completa con `testDebugUnitTest` (incluyendo pruebas de compatibilidad para `audio_state`, `voicemeeter_state`, `set_active_profile`, `auth_required` y PIN) y `assembleRelease` sin errores de `lintVitalRelease`, logrando un `app-release.apk` compacto de **1.43 MB**.

---

## 10. Evolución v2.1.0+: Estilos Visuales (Claro/Oscuro), Monitor PC, Dock Voicemeeter y Corrección OBS/TikTok
- **Selector de Estilos de Interfaz con Soporte Claro y Oscuro (`AppearanceTheme.kt`, `Theme.kt`, `ConnectionSettingsManager.kt`, `ConfigurationScreen.kt`)**:
  - Implementación de alternativas visuales seleccionables desde Configuración con persistencia local y modo **Claro / Oscuro** adaptable a todas las pantallas (`CommandHeader.kt`, `BottomNavBar.kt`, `ButtonTile.kt`, `GridScreen.kt`, `MainScreen.kt`, `OBSScreen.kt`, `ApplicationsScreen.kt`, `SystemMonitorScreen.kt`, `TaskManagerScreen.kt`).
- **Monitor PC por Marca e Iconos en Tareas (`SystemMonitorScreen.kt`, `TaskManagerScreen.kt`)**:
  - Telemetría en tiempo real de CPU, GPU, temperaturas y RAM con estilizado acorde a la marca detectada, además de iconos reales de procesos en la pantalla de Tareas.
- **Barra Deslizante Vertical de Voicemeeter en el Perfil (`GridScreen.kt`, `Entities.kt`, `AppDatabase.kt`, `WorkspaceModels.kt`, `ProtocolModels.kt`, `StreamDockRepository.kt`, `StreamDockViewModel.kt`, `MainActivity.kt`, `MainScreen.kt`)**:
  - Soporte completo para activar/desactivar la barra deslizante de **Voicemeeter** junto a las de PC y Spotify en cada perfil, con persistencia en Room, sincronización bidireccional con PC/Rust y pruebas actualizadas en `ProtocolCompatibilityTest.kt`.
- **Corrección de Botones de OBS Studio y TikTok LIVE Studio (`StreamDockViewModel.kt`, `MainScreen.kt`, `GridScreen.kt`, `OBSScreen.kt`)**:
  - Corregido el despacho de acciones para que los botones de **OBS Studio** no disparen controles multimedia/Spotify por error y los botones de **TikTok LIVE Studio** respondan correctamente desde la app Android.
- **Documentación y Manual Ilustrado (`MANUAL_USUARIO.md`, `manual.html`)**:
  - Generación del manual completo de uso con capturas reales de todas las pantallas de la app Android y del servidor PC (`assets/screenshots/`).

---

## 11. Suite v3.0: Mezclador WASAPI, Live Tally & Widgets, Key Logic Pro, Dial Rotatorio Virtual y QR
- **Protocolo y Persistencia Room v7 (`ProtocolModels.kt`, `WorkspaceModels.kt`, `Entities.kt`, `AppDatabase.kt`, `StreamDockRepository.kt`)**:
  - Nuevos DTOs `AudioMixerState`, `AudioSessionItem`, `AudioOutputDevice`, `LiveStateSnapshot`, `ObsLiveStatus` y `NowPlayingInfo`.
  - Migración automática `MIGRATION_6_7` añadiendo soporte para doble toque, toggle de 2 estados, celdas multi-columna (`col_span`/`row_span`), widgets en vivo (`live_widget`), fila fijada y auto-retorno de perfil.
- **Mezclador de Audio Windows por App (`ApplicationsScreen.kt`)**:
  - Tarjeta `WindowsAudioMixerCard` con selector de dispositivo de salida predeterminado, silenciado rápido de micrófono y sliders por aplicación con medidor VU pico en tiempo real.
- **Cuadrícula Inteligente, Live Tally y Dial Rotatorio (`ButtonTile.kt`, `GridScreen.kt`, `RotaryDialOverlay.kt`, `StreamDockViewModel.kt`)**:
  - Indicadores en vivo (OBS LIVE/REC/escena, Mic silenciado) y lectura dinámica en botones (`CLOCK`, `STREAM_TIMER`, `NOW_PLAYING`, `CPU_GPU`, `OBS_STATS`, `DIAL_VOLUME`, `DIAL_SCRUB`).
  - Soporte de **Doble Toque**, **Toggle visual de 2 estados**, celdas anchas (`GridItemSpan`), swipe entre páginas con **Auto-Retorno** y **Dial Rotatorio Virtual** con vibración háptica (`RotaryDialOverlay.kt`).
- **Emparejamiento y Editor Expandido (`ConfigurationScreen.kt`, `ButtonConfigDialog.kt`, `build.gradle.kts`)**:
  - Catálogo buscable de **104 atajos oficiales de Windows**, categoría **`🌐 Abrir URL`**, Soundboard, Mezclador WASAPI, controles Pro (Doble Toque, Toggle 2 Estados, Celdas multi-columna) y eliminación del código QR para simplificar la app y reducir el APK.
- **Sincronización de Cuadrículas Personalizadas (`1×1` a `8×8`) y Lanzamiento `v3.0.0` (`StreamDockRepository.kt`, `build.gradle.kts`)**:
  - Corregido `parseWorkspace` / `pruneReplacedProfiles` para respetar `grid_rows` y `grid_cols` enviados por el servidor PC sin sobrescribirlos con valores previos de Room.
  - Versión actualizada a **`v3.0.0`** (`versionCode = 4`), verificada con `testDebugUnitTest` y `assembleRelease`, generando `dist/Android/StreamDockPro.apk` compacto de **1.61 MB** (R8 + resource shrinking).

---

## 12. Mejoras v3.1: Live Tally Instantáneo (TikTok / OBS), Panel Flotante Táctil estilo Web Deck, Icono Unificado y Soporte Multi-Canvas StreamElements SE.Live
- **Corrección de Efecto Verde (Live Tally) en Escenas de TikTok LIVE Studio (`tiktok_live_studio.rs`, `ws_server.rs`)**:
  - Corregido el desfase donde el borde y punto verde se quedaban en la escena anterior al cambiar a una nueva escena hasta presionar una segunda vez; ahora el cambio se propaga de forma inmediata mediante `broadcast_live_state` hacia PC Studio, Panel Flotante, Web Deck y App Android.
- **Panel Flotante Táctil estilo Web Deck (`VirtualDeckWindow.xaml`, `VirtualDeckWindow.xaml.cs`, `MainViewModel.FloatingDeck.cs`, `ButtonModel.cs`, `MainWindow.xaml.cs`)**:
  - Rediseño de la ventana flotante pensada para usarse en una segunda pantalla táctil con la apariencia, navegación de perfiles/páginas, faders e interactividad directa del Web Deck y estado Live Tally sincronizado en tiempo real.
- **Unificación del Icono del APK Android con el Servidor PC (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`)**:
  - Actualización completa del Adaptive Icon de Android para coincidir visualmente con el icono oficial del servidor de escritorio.
- **Integración Completa de StreamElements SE.Live (Lienzo Vertical y Multi-Canvas) dentro de la Categoría OBS Studio**:
  - **Backend Rust (`se_live.rs`, `mod.rs`, `obs_websocket.rs`, `action_engine.rs`, `icon_manager.rs`, `live_state.rs`, `ws_server.rs`)**:
    - Lector BOM-safe de composiciones y enlaces de SE.Live (`%AppData%\obs-studio\plugin_config\obs-streamelements-core\scoped_config_storage\streamelements_multi-streaming\compositions\*.json` y `scene-links.json`).
    - Cliente COM nativo `IUIAutomation` sin dependencias externas para controlar en segundo plano (sin robar foco ni mover el mouse) escenas (`SELIVE_SCENE:<Lienzo>|<Escena>`), visibilidad y bloqueo de fuentes (`SELIVE_SOURCE_TOGGLE:`, `SELIVE_SOURCE_LOCK:`, auto-expandiendo escenas colapsadas), grabación/replay por lienzo (`SELIVE_RECORD:`, `SELIVE_REPLAY:`) y destinos de Multi-Streaming (`SELIVE_MULTISTREAM_TOGGLE:`).
    - Control de alertas/overlays de SE.Live mediante hotkeys de `obs-websocket` (`SELIVE_MUTE_ALERTS`, `SELIVE_SKIP_ALERT`, `SELIVE_RELOAD_OVERLAYS`, `SELIVE_EMPTY_CUP`) y fallback inteligente para botones `SOURCE_TOGGLE:` existentes que apuntaban a fuentes de SE.Live.
    - Extensión de `ObsLiveStatus` con `se_live_detected`, `canvas_scenes`, `source_visibility` y `multistream_targets`, reconciliando caché optimista, sondeos `GetSourceActive` sobre fuentes únicas por escena, `scene-links.json` y sondeo UIA throttled.
  - **Editor PC y Panel Flotante (`SeLiveService.cs`, `ObsWebSocketClient.cs`, `VectorIconCatalog.cs`, `MainViewModel.ProV3.cs`, `MainViewModel.FloatingDeck.cs`, `MainViewModel.Actions.cs`)**:
    - Descubrimiento e integración directa de escenas, fuentes y controles de SE.Live dentro de la misma categoría **OBS Studio**, filtrando wrappers internos de audio de SE.Live, enrutando pruebas por el servidor Rust cuando está conectado y mostrando el Live Tally verde en tiempo real.
  - **Web Deck y App Android (`app.js`, `ProtocolModels.kt`, `GridScreen.kt`, `IconMapper.kt`, `OBSScreen.kt`, `ButtonConfigDialog.kt`)**:
    - Soporte de los nuevos campos de estado en vivo de SE.Live, renderizado de iconos/etiquetas legibles dentro de OBS y sincronización del indicador verde en vivo para escenas principales, escenas verticales/multi-canvas, fuentes y destinos de Multi-Streaming.
  - **Verificación y Artefactos**:
    - Pruebas superadas (`cargo test` 47/47, `dotnet build -c Release` sin advertencias, `testDebugUnitTest` Android) y verificación WebSocket en vivo contra OBS 33.0.3 + SE.Live 26.11.25.1141, generando `dist/StreamDockPro.exe`, `dist/StreamDockPro_Instalador.exe` y `dist/Android/StreamDockPro.apk`.




