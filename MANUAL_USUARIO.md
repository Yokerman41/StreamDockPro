# 📖 Manual de Usuario — Stream Dock Pro `v3.4.0`

Bienvenido a la guía oficial de **Stream Dock Pro v3.4.0**, tu consola táctil profesional para **Windows, Android y Navegador Web (LAN)**. Esta guía explica paso a paso cómo instalar, conectar por Wi-Fi (**TLS 1.2/1.3 nativo en `:8443` con pinning SHA-256**), USB o Web Deck sin instalación, usar el **Dial Rotativo inline** (Edición, Navegación y Diseño), aprovechar la **seguridad reforzada con TLS, identidad criptográfica por dispositivo (`device_token`), `/mcp` autenticado, DPAPI y Android Keystore**, usar el **Deck Flotante Táctil estilo Web Deck** en una segunda pantalla, crear cuadrículas `1×1` a `8×8`, usar **iconos vectoriales híbridos de 60 marcas**, aprovechar el **catálogo de 58 sitios web populares con arrastrar y soltar**, arrastrar **apps del Menú Inicio (UWP/MSIX)** y juegos con launchers, controlar las **3 barras de volumen simultáneas**, manejar **OBS Studio + StreamElements SE.Live (Lienzo Vertical y Multi-Canvas) / TikTok LIVE / Voicemeeter / Spotify / Soundboard monocanal instantáneo** y monitorear tu PC en vivo.

> 💡 **¿Prefieres la versión web con buscador, índice lateral y visor ampliable de capturas?** Abre [`manual.html`](./manual.html) en tu navegador o visítalo en GitHub Pages.

---

## 📑 Índice

1. [Requisitos del Sistema](#1-requisitos-del-sistema)
2. [Instalación (Windows y Android)](#2-instalación-windows-y-android)
3. [Conexión Android ↔ PC (Wi-Fi o Cable USB)](#3-conexión-android--pc-wi-fi-o-cable-usb)
4. [Web Deck LAN Permanente (Cero Instalación)](#4-web-deck-lan-permanente-cero-instalación)
5. [Editor de Escritorio (PC Desktop Studio) y Deck Flotante](#5-editor-de-escritorio-pc-desktop-studio-y-deck-flotante)
6. [La Aplicación Android: Estilos, Temas, Live Tally y Dial Rotatorio](#6-la-aplicación-android-estilos-temas-live-tally-y-dial-rotatorio)
7. [Perfiles, Cuadrículas 1×1 a 8×8, Exportar `.sdprofile` y Auto-Perfil](#7-perfiles-cuadrículas-11-a-88-exportar-sdprofile-y-auto-perfil)
8. [Las 13 Categorías, Catálogo de 58 URLs, Drag & Drop y Comportamiento](#8-las-13-categorías-catálogo-de-58-urls-drag--drop-y-comportamiento)
9. [Acciones Secundarias y Doble Toque en `Abrir app` (Juegos, Launchers y Anti-Cheat)](#9-acciones-secundarias-y-doble-toque-en-abrir-app-juegos-launchers-y-anti-cheat)
10. [3 Barras Verticales de Volumen Simultáneas (PC, Spotify y Voicemeeter)](#10-3-barras-verticales-de-volumen-simultáneas-pc-spotify-y-voicemeeter)
11. [Integraciones Nativas (OBS, TikTok LIVE, Voicemeeter, Spotify, Soundboard y MCP)](#11-integraciones-nativas-obs-tiktok-live-voicemeeter-spotify-soundboard-y-mcp)
12. [Monitor PC en Tiempo Real (App Android y Web Deck)](#12-monitor-pc-en-tiempo-real-app-android-y-web-deck)
13. [Administrador de Tareas Remoto](#13-administrador-de-tareas-remoto)
14. [Multi-Idioma y Seguridad por PIN](#14-multi-idioma-y-seguridad-por-pin)
15. [Solución de Problemas (FAQ)](#15-solución-de-problemas-faq)
16. [Galería Visual Completa (53 Capturas: 28 PC + 25 Android)](#16-galería-visual-completa-53-capturas-28-pc--25-android)

---

## 1. Requisitos del Sistema

| Componente | Requisito mínimo | Recomendado |
| :--- | :--- | :--- |
| **PC (Servidor Rust + Editor)** | Windows 10 (64-bit) | Windows 11 (64-bit) |
| **App Android** | Android 7.0 (API 24) | Android 11+ (teléfono o tablet) |
| **Web Deck LAN (Sin instalar)** | Cualquier navegador moderno (Chrome, Safari, Edge, Firefox) | iPhone, iPad, Android o tablet en horizontal |
| **Conexión** | Red Wi-Fi local (LAN) o Cable USB | Cable USB (latencia 0 ms) o Wi-Fi 5 GHz |
| **Puertos locales (Wi-Fi)** | TCP `8443` (HTTPS / WSS TLS nativo), TCP `8081` (WS/HTTP local) y UDP `8082` (Auto-descubrimiento) | Permitidos en Firewall de Windows (red privada) |

---

## 2. Instalación (Windows y Android)

### En Windows (PC)
Todas las versiones incluyen el **Servidor Rust v3.4.0** (silencioso, sin ventana CMD, TLS nativo `:8443`, cifrado DPAPI y apagado limpio), el **Web Deck LAN** y `ADB USB` embebidos en un solo flujo:

1. **Microsoft Store (Recomendado · Oficial y Firmado)**:
   - Descarga e instala directamente desde [**Microsoft Store**](https://apps.microsoft.com/detail/9NPG5ZWC1P77).
   - Certificado y firmado oficialmente por Microsoft (sin avisos de Windows SmartScreen) y con actualizaciones automáticas.
2. **Instalador directo todo-en-uno (`StreamDockPro_Instalador.exe`)**:
   - Ejecuta `StreamDockPro_Instalador.exe` (en `dist/` o Releases de GitHub).
   - Instala el Editor PC, el Servidor Rust silencioso y el paquete `ADB USB` (`adb.exe` + DLLs) y crea accesos directos en el Escritorio y Menú Inicio.
3. **Versión Portable (`StreamDockPro.exe`)**:
   - Ejecuta directamente `StreamDockPro.exe` desde cualquier carpeta o memoria USB.
4. **Inicio automático y Bandeja del sistema**:
   - En la barra superior del Editor activa **Inicio con Windows** para arrancar automáticamente.
   - Usa el botón **Bandeja** para dejar el servidor trabajando en segundo plano sin ocupar la barra de tareas.
5. **Protección de Instancia Única (`v3.1.0`)**:
   - Stream Dock Pro impide abrir dos copias al mismo tiempo. Si ya está en ejecución (incluso minimizado en la bandeja del sistema), al intentar abrirlo nuevamente restaura la ventana existente y muestra un aviso localizado en tu idioma sin interrumpir el servidor Rust ni tus conexiones activas.

![Protección de instancia única en Windows](./assets/screenshots/full_showcase/pc/28_pc_alerta_instancia_unica.png)
*Aviso localizado de instancia única que protege tu servidor Rust y evita ejecuciones duplicadas*

### En Android (Teléfono o Tablet)
1. Copia `StreamDockPro.apk` (`dist/Android/`, firmado en producción y con el mismo icono oficial del servidor PC) a tu teléfono/tablet y ábrelo para instalarlo.
2. O conéctalo por USB con **Depuración USB** activada e instálalo con `adb install -r dist\Android\StreamDockPro.apk` (o compila con `.\packaging\android\build-android-release.ps1`).

---

## 3. Conexión Android ↔ PC (Wi-Fi o Cable USB)

Al abrir **Stream Dock Pro** en Windows, la barra superior muestra en verde tu IP local y puerto (ej. `192.168.100.7:8081`) con el botón **Copiar**.

### Opción A — Conexión por Wi-Fi (LAN)
1. Verifica que PC y móvil estén en la **misma red Wi-Fi**.
2. En la app Android abre **Conexión** → **Red Wi-Fi (LAN)**.
3. Toca tu PC en **Servidores detectados en red** (autodescubrimiento mDNS + UDP `8082`), o escribe la IP manualmente y pulsa **Conectar**.

### Opción B — Conexión por Cable USB (Latencia 0 ms)
1. Habilita **Depuración USB** en *Opciones de desarrollador* de Android y conecta un cable de datos al PC.
2. Acepta el diálogo de confianza USB en tu teléfono.
3. En la app Android elige **Cable USB (ADB)** → **Conectar**. El servidor crea automáticamente el túnel `adb reverse tcp:8081 tcp:8081`.

> ℹ️ **Dispositivos conectados en vivo**: el selector superior del PC muestra únicamente los teléfonos Android actualmente **en línea** (además del **`🌐 Dispositivo Web`** si lo registraste), evitando dispositivos fantasma desconectados.

---

## 4. Web Deck LAN Permanente (Cero Instalación)

Con **Web Deck LAN** puedes usar **cualquier teléfono (Android o iPhone), iPad, tablet o navegador** en tu Wi-Fi como una consola Stream Dock de solo control **sin instalar ninguna app**.

### Cómo activarlo por primera vez
1. En la barra superior del Editor PC pulsa **`🌐 Web`**.
2. Crea un **PIN permanente de 6 dígitos** (o pulsa **🎲 Sugerir**) y guarda el registro.
3. A partir de ese momento aparecerá permanentemente **`🌐 Dispositivo Web`** (`WEB-DEVICE-MAIN`) en el selector de dispositivos del PC para que puedas diseñar sus páginas y botones cuando quieras (nunca se pierden al cerrar el navegador ni al reiniciar el PC).
4. Abre en el navegador de tu teléfono/tablet la dirección `https://<IP-DE-TU-PC>:8443/` (TLS local autofirmado; también disponible en `http://<IP-DE-TU-PC>:8081/` salvo que actives `STREAMDOCK_LAN_TLS_ONLY=1`).
5. Introduce tu **PIN permanente de 6 dígitos** y **aprueba la solicitud** que aparecerá en tu PC (verificando que coincida el código visual `XXX · XXX`).

### Características del Web Deck LAN
* **Solo control (100% seguro)**: el navegador solo puede pulsar teclas, ajustar las **3 barras de volumen** y ver el **Monitor PC**; el servidor bloquea cualquier edición o comando administrativo desde la web.
* **Modo Horizontal Lateral (`↻`)**: al girar el teléfono (o pulsar el botón **`↻`**), la barra de herramientas compacta se ubica en el lateral derecho para maximizar el tamaño de los botones y las barras de volumen.
* **Control instantáneo desde el PC**: desde **`🌐 Web`** puedes ver/copiar la URL y el PIN, **✏️ Cambiar PIN** sin perder tus botones, ver cuántos navegadores están conectados o pulsar **`🔒 Revocar Web`** en la barra superior para desconectar inmediatamente todos los navegadores.

![Ventana Acceso Web LAN con PIN permanente de 6 dígitos](./assets/screenshots/full_showcase/pc/26_pc_ventana_dispositivo_web_pin.png)
*Ventana emergente `🌐 Web` — URL local, PIN permanente de 6 dígitos y control de sesiones*

---

## 5. Editor de Escritorio (PC Desktop Studio) y Deck Flotante

* **Barra superior**: IP + Copiar, **`Flotante`** (abre el Deck Flotante Virtual), **`🌐 Web`**, **`🔒 Revocar Web (N)`**, interruptores **Auto-perfil** e **Inicio con Windows**, selector de dispositivo, idioma, tema Claro/Oscuro, **Bandeja** y **controles circulares de ventana a la derecha** (`−`, `□`/`❐`, `×`) con iconos vectoriales siempre visibles.
* **Sistema Híbrido de Iconos Vectoriales (`v3.1.0`)**: incluye **60 logotipos vectoriales oficiales** (Streaming, Redes, IA, Productividad, Buscadores, Gaming y Compras) + iconos vectoriales de sistema, renderizados con la misma nitidez y color de marca en el **Editor PC**, el **Deck Flotante**, la **App Android** y el **Web Deck LAN**.
* **Deck Flotante Táctil estilo Web Deck (`Ctrl+Alt+Space`)**: rediseñado con la misma apariencia e interactividad directa del **Web Deck**, ideal para usarlo en una **segunda pantalla táctil** o encima de cualquier programa/juego. Incluye selector rápido de perfiles y páginas, barras verticales de volumen integradas y estado **Live Tally** verde sincronizado en tiempo real.
* **Tipografía Inter v4.1 embebida y escala visual cómoda**: fuentes `Inter` integradas en el ejecutable para máxima legibilidad en pantallas 1080p, 1440p y 4K tanto en modo **Oscuro (`MacDark`)** como **Claro (`MacLight`)**.

![Editor de Escritorio PC — Modo Oscuro (MacDark)](./assets/screenshots/full_showcase/pc/02_pc_perfil_programas_y_juegos_5x5.png)
*Editor de Escritorio PC v3.1.0 en modo Oscuro (`MacDark`) con tipografía Inter v4.1, iconos HD y controles circulares a la derecha*

![Editor de Escritorio PC — Modo Claro (MacLight)](./assets/screenshots/full_showcase/pc/24_pc_tema_claro.png)
*Editor de Escritorio PC v3.1.0 en modo Claro (`MacLight`)*

![Deck Flotante Virtual sobre el Escritorio](./assets/screenshots/full_showcase/pc/27_pc_ventana_deck_flotante.png)
*Deck Flotante Virtual (`Ctrl+Alt+Space`) siempre visible encima de cualquier programa o juego*

---

## 6. La Aplicación Android: Estilos, Temas, Live Tally y Dial Rotatorio

* **Pantalla completa inmersiva**: aprovecha el 100% de la pantalla ocultando las barras de Android (desliza desde el borde superior o inferior si deseas verlas).
* **Dos estilos visuales en vivo** (*Conexión → 🎨 Apariencia y Tema*):
  * **`macOS Studio`**: espejo 1:1 del Editor PC con barra lateral en horizontal y dock compacto en vertical.
  * **`Graphite Zen`**: minimalista con una sola barra superior para maximizar el tamaño táctil de los botones.
* **Live Tally instantáneo en tiempo real**: tus botones muestran borde y punto verde al primer toque reflejando estados reales en vivo de **OBS Studio** (`EN VIVO`, `REC`, escena y fuentes activas), **StreamElements SE.Live** (escenas y fuentes del lienzo Vertical/Multi-Canvas y destinos de Multi-Streaming), **TikTok LIVE Studio** (escena activa al instante) y micrófono silenciado.
* **Dial Rotatorio Virtual**: rueda táctil con vibración háptica para ajustar Volumen Maestro, Micrófono, Timeline o Zoom con precisión.

![App Android — Panel Deck en estilo macOS Studio (Oscuro)](./assets/screenshots/full_showcase/android/02_android_perfil_programas_y_juegos_5x5.png)
*App Android — Estilo `macOS Studio` (Oscuro)*

![App Android — Panel Deck en estilo macOS Studio (Claro)](./assets/screenshots/full_showcase/android/22_android_estilo_macos_claro.png)
*App Android — Estilo `macOS Studio` (Claro)*

![App Android — Panel Deck en estilo Graphite Zen (Oscuro)](./assets/screenshots/full_showcase/android/23_android_estilo_graphite_zen_oscuro.png)
*App Android — Estilo `Graphite Zen` (Oscuro)*

![App Android — Panel Deck en estilo Graphite Zen (Claro)](./assets/screenshots/full_showcase/android/24_android_estilo_graphite_zen_claro.png)
*App Android — Estilo `Graphite Zen` (Claro)*

![App Android — Modo Consola Fullscreen](./assets/screenshots/full_showcase/android/11_android_modo_consola_fullscreen.png)
*App Android — Modo Consola Fullscreen con gestos laterales para cambiar de página*

![App Android — Selector Visual de Apariencia y Tema en Conexión](./assets/screenshots/full_showcase/android/16_android_conexion_y_apariencia.png)
*Selector en vivo de Estilo y Modo de Color (Oscuro / Claro / Automático)*

---

## 7. Perfiles, Cuadrículas 1×1 a 8×8, Exportar `.sdprofile` y Auto-Perfil

### Cuadrículas Personalizables (`1×1` hasta `8×8`)
* Pulsa **`+ Nuevo`** en la columna izquierda del PC para abrir el **Creador de Perfil**: elige el nombre, ajusta **Filas (`1..8`)** y **Columnas (`1..8`)** o usa un preset rápido (`2×3`, `3×3`, `3×4`, `4×4`, `4×5`, `5×4`, `5×6`) con vista previa en vivo.
* También puedes modificar las filas y columnas de un perfil ya creado desde **Perfil Activo** (con aviso previo si al reducir el tamaño se ocultarían teclas ya configuradas).
* Las dimensiones exactas se sincronizan automáticamente en el **Editor PC**, **Deck Flotante**, **Web Deck** y **App Android**.

### Exportar e Importar Perfiles (`.sdprofile`)
* Usa los botones **Exportar** e **Importar** en *Perfil Activo* para guardar respaldos portables `.sdprofile` con tus botones, colores, iconos y tamaño de cuadrícula.

### Cambio Automático de Perfil (Auto-Perfil)
1. Selecciona un perfil y asigna un ejecutable en **Auto-activar con app (.exe)** (ej. `obs64.exe`, `cod.exe`, `Spotify.exe`).
2. Activa el interruptor **Auto-perfil** en la barra superior. Cuando esa ventana pase al frente en Windows, tu deck cambiará de página automáticamente.

![Creador de Perfiles 1×1 hasta 8×8](./assets/screenshots/full_showcase/pc/25_pc_ventana_nuevo_perfil.png)
*Creador de Perfiles (`+ Nuevo`) con presets rápidos y cuadrículas libres `1×1`–`8×8`*

![Perfil Multimedia 4×5 con 3 barras de volumen](./assets/screenshots/full_showcase/pc/04_pc_perfil_multimedia_4x5.png)
*Perfil `Multimedia` (`4×5`) con 3 barras verticales simultáneas (`PC`, `SPO` y `VM`)*

![Perfil Stream 4×5 conectado a OBS Studio](./assets/screenshots/full_showcase/pc/03_pc_perfil_stream_4x5.png)
*Perfil `Stream` (`4×5`) conectado en vivo a OBS Studio WebSocket v5*

---

## 8. Las 13 Categorías, Catálogo de 58 URLs, Drag & Drop y Comportamiento

### Arrastrar y Soltar Universal + Guardado en Lote
* **Drag & Drop desde cualquier categoría**: puedes asignar acciones haciendo clic o **arrastrando cualquier botón de las 13 categorías** directamente sobre la casilla de la cuadrícula que quieras, sin perder la categoría abierta.
* **Drag & Drop desde Windows y Menú Inicio (`v3.1.0`)**: arrastra cualquier `.exe`, `.lnk`, `.url` **o aplicación moderna UWP/MSIX del Menú Inicio** (como WhatsApp, Microsoft Store, Calculadora, Spotify Store o Xbox) directo sobre una tecla; Stream Dock Pro extrae su icono HD `256×256`, genera su ruta `shell:AppsFolder\<AUMID>` y resuelve su proceso real automáticamente.
* **Drag & Drop de URLs y Sitios Populares (`v3.1.0`)**: arrastra cualquier tarjeta del **catálogo de 58 sitios populares** en `Abrir URL` —o un enlace directo desde la barra de direcciones de tu navegador— sobre un botón para asignar la URL, el título y el **logo vectorial oficial de la marca** en un gesto.
* **Guardado en lote (`● Guardar (N)`)**: cada tecla con cambios pendientes muestra un punto ámbar; puedes configurar varios botones seguidos y guardar todos a la vez con un solo clic en **Guardar**.

### Las 13 Categorías de Acción
1. **🎵 Audio PC**: Barra vertical de volumen maestro, Play/Pausa, Silenciar, Subir/Bajar volumen, Pista anterior/siguiente.
2. **🟢 Spotify**: Control en 2do plano exclusivo para Spotify (Play/Pausa, Siguiente, Anterior, Volumen y Barra vertical).
3. **🎥 OBS Studio (incluye StreamElements SE.Live)**: Auto-escaneo unificado de escenas y fuentes principales (WebSocket v5) + **StreamElements SE.Live** (escenas y fuentes de lienzos **Vertical / Multi-Canvas**, grabación/replay por lienzo, destinos de **Multi-Streaming** y alertas/overlays), además de Directo, Grabar, **Pausar grabación**, **Guardar Replay** y Mute Mic.
4. **📱 TikTok LIVE Studio**: Escaneo de escenas/fuentes, Iniciar/Detener/Pausar LIVE, audio, Co-Host, Multi-Guest, Cofre y Encuestas.
5. **🎛️ Voicemeeter**: Matriz completa `A1–B2`, silencios de entradas/salidas, barra vertical de canal, reiniciar audio y abrir interfaz.
6. **🚀 Abrir app**: Abre aplicaciones clásicas, juegos con launcher (`.exe`, `.lnk`, `.url`) y **apps UWP/MSIX del Menú Inicio** + **Acciones Secundarias y Doble Toque**.
7. **🪟 Ventanas**: Minimizar, Maximizar/Restaurar, Cerrar ventana activa y Mostrar Escritorio (`Win+D`).
8. **⌨️ Atajo**: Grabador de teclas en vivo + **catálogo buscable con 104 atajos oficiales de Windows**.
9. **📄 Página / Panel**: Navegación instantánea entre perfiles y páginas.
10. **⚙️ Sistema**: Bloquear PC (`Win+L`), Suspender, Reiniciar y Apagar.
11. **🎚️ Mezclador**: Control de volumen por aplicación (WASAPI) y cambio rápido de dispositivo de salida de audio.
12. **🔊 Soundboard**: Reproducción **monocanal instantánea** de clips MP3/WAV/OGG/M4A (al volver a pulsar corta y reinicia desde `0:00` sin solaparse), carpeta aleatoria y `STOP_ALL`.
13. **🌐 Abrir URL (`v3.1.0`)**: Catálogo integrado con **58 sitios web populares** en **7 categorías** (*Streaming, Redes, IA, Productividad, Buscadores, Gaming y Compras*), buscador en tiempo real, detección automática de marca por dominio y **drag & drop directo a botones**.

### Tarjeta Siempre Visible: `COMPORTAMIENTO Y APARIENCIA`
Disponible para todas las categorías debajo del inspector de tecla:
* **🔒 Confirmar manteniendo pulsado 1,2 s**: exige mantener pulsado para acciones críticas (Apagar PC, Terminar directo, etc.).
* **🎙️ Push-to-Talk**: activa al pulsar y revierte al soltar.
* **⇄ Alternar 2 estados visuales (ON / OFF)**: despliega texto de estado ON y 6 colores rápidos para teclas tipo interruptor.
* **Ancho (Columnas) y Alto (Filas) (`1..4`)**: crea botones anchos o grandes dentro de la cuadrícula.

![Catálogo de 58 sitios populares en Abrir URL con iconos vectoriales y drag & drop](./assets/screenshots/full_showcase/pc/19_pc_func_abrir_url_catalogo_58.png)
*Inspector `🌐 Abrir URL` v3.1.0 con 58 sitios populares en 7 categorías, buscador, logos vectoriales de marca y drag & drop directo al panel*

![Catálogo de 104 Atajos de Windows](./assets/screenshots/full_showcase/pc/14_pc_func_atajos_windows_104.png)
*Inspector `⌨️ Atajo` con catálogo buscable de 104 atajos de Windows*

![Comportamiento y Apariencia](./assets/screenshots/full_showcase/pc/20_pc_detalle_comportamiento_y_apariencia.png)
*Tarjeta `COMPORTAMIENTO Y APARIENCIA` (Confirmar 1,2 s, Push-to-Talk, Toggle 2 estados y Span 1..4)*

---

## 9. Acciones Secundarias y Doble Toque en `Abrir app` (Juegos, Launchers y Anti-Cheat)

Cuando asignas un programa o juego en **`🚀 Abrir app`**, aparece el bloque exclusivo de **Acción Secundaria (Pulsación Larga)** y **Doble Toque (Double-Tap)** ligado **estrictamente al programa de ese botón** mediante menús desplegables intuitivos (*Categoría* → *Sub-acción*):

* **Ventana de `<app>`**: *Traer al frente*, *Minimizar*, *Maximizar / Restaurar*, *Cerrar*, *Forzar cierre* y *Reiniciar* (cierra el juego/app real y relanza el acceso directo o launcher original).
* **Audio de `<app>`**: *Silenciar / Activar audio* exclusivo del proceso vía WASAPI sin afectar el resto del PC.
* **Controles nativos automáticos**: si el botón abre **OBS Studio**, **Spotify**, **TikTok LIVE Studio** o **Voicemeeter**, se habilitan además sus acciones nativas en los menús desplegables.
* **Aislamiento estricto**: si el programa del botón no está ejecutándose, el servidor muestra un aviso limpio y **nunca** toca ni cierra otra ventana activa (como tu navegador).

### Compatibilidad Universal con Juegos, `.url`, Launchers y Anti-Cheat
Muchos juegos no se abren desde su `.exe` final, sino a través de accesos `.url`, apps UWP/MSIX (`shell:AppsFolder\...`) o launchers intermedios (por ejemplo `Fortnite.url` → `FortniteClient-Win64-Shipping.exe`, o `gamelauncher.exe` → `cod.exe` en Warzone). Stream Dock Pro `v3.1.0` resuelve esto con una arquitectura de 4 capas:

1. **Resolvedor Automático de Launchers**: al arrastrar o elegir el acceso directo (`.url` o `.lnk`), detecta automáticamente el juego real en **Epic Games** (`Manifests/*.item`), **Steam** (`libraryfolders.vdf` + `appmanifest_*.acf`), **Xbox / Game Pass** (`MicrosoftGame.config` / `AppxManifest.xml`), **Battle.net**, **Riot Client**, **Rockstar**, **EA App**, **Ubisoft Connect** y wrappers genéricos.
2. **Motor Inteligente en 4 Niveles**: busca la ventana real por `.exe` exacto → misma carpeta de instalación (ignorando helpers) → prefijo del ejecutable → título de ventana con **lista negra estricta contra navegadores** (Chrome, Edge, Firefox, Brave, Opera, Vivaldi, Arc) y ventanas del sistema.
3. **Tolerancia a Anti-Cheat de Kernel (EasyAntiCheat, Ricochet, Vanguard)**: si el anti-cheat bloquea `taskkill /F`, *Forzar cierre* cambia automáticamente a un cierre limpio por mensaje de ventana (`WM_CLOSE`) en lugar de fallar.
4. **Campo `PROCESO REAL A CONTROLAR (.EXE)` + Botón en Vivo `🎯 Abierto`**:
   - Si algún launcher exótico no puede deducirse desde su acceso directo, abre el juego, pulsa **`🎯 Abierto`** dentro de **`🚀 Abrir app`**, elige la ventana real del juego en la lista (puedes refrescar con **`↻`**) y pulsa **Guardar**. El acceso directo original para abrir y reiniciar el juego se mantiene intacto.

![Abrir app Pro — Proceso real, selector Abierto, Acción Secundaria y Doble Toque](./assets/screenshots/full_showcase/pc/12_pc_func_abrir_app_y_acciones_secundarias.png)
*Inspector `🚀 Abrir app` mostrando proceso real, selector en vivo `🎯 Abierto`, Acción Secundaria y Doble Toque*

---

## 10. 3 Barras Verticales de Volumen Simultáneas (PC, Spotify y Voicemeeter)

Puedes activar al mismo tiempo hasta **3 barras verticales táctiles (`0% – 100%`)** en cada perfil desde la barra superior del Panel Táctil del PC:

* **🔊 Vol PC**: Volumen Maestro de Windows (`IAudioEndpointVolume`) + botón de silencio.
* **🟢 Spotify**: Volumen exclusivo de `Spotify.exe` (`ISimpleAudioVolume`) sin afectar juegos ni Discord.
* **🎛️ Voicemeeter**: Fader vertical con selector cíclico de pista (**`Mic` / `VAIO` / `AUX` / `A1` / `A2` / `B1`**) y botón de silencio en vivo.

Las 3 barras se sincronizan simultáneamente en el **Editor PC**, la **App Android** y el **Web Deck LAN**.

---

## 11. Integraciones Nativas (OBS, TikTok LIVE, Voicemeeter, Spotify, Soundboard y MCP)

* **🎥 OBS Studio (WebSocket v5) + StreamElements SE.Live (Lienzo Vertical y Multi-Canvas)**:
  - Habilita el servidor WebSocket en OBS (puerto `4455`), conecta desde Stream Dock Pro y escanea en 1 clic escenas, fuentes, audio, Directo, Grabación, **Pausar grabación** y **Guardar Replay**.
  - **Soporte nativo para StreamElements SE.Live dentro de la misma categoría OBS**: al escanear, Stream Dock Pro detecta automáticamente tus composiciones de SE.Live (como el lienzo **Vertical**) y añade sus **escenas**, **fuentes** (mostrar/ocultar y bloquear, incluso con escenas contraídas en el dock), **grabación y búfer de replay del lienzo**, **destinos de Multi-Streaming** y **alertas/overlays** (`Mute alerts`, `Skip alert`, `Reload overlays`, `Empty cup`).
  - Todas las acciones de SE.Live se ejecutan en segundo plano **sin robar el foco ni mover el mouse**, manteniendo el indicador verde **Live Tally** sincronizado al instante en PC Studio, Deck Flotante, Web Deck y App Android (incluso si cambias la escena manualmente desde OBS).
* **📱 TikTok LIVE Studio**: autodescubrimiento automático de Socket.IO (`28189` y alternativos) para controlar escenas, fuentes, audio y directo, con actualización inmediata del indicador verde **Live Tally** al primer toque en todos los dispositivos.
* **🎛️ Voicemeeter (Standard / Banana / Potato)**: enlace directo con `VoicemeeterRemote64.dll` para matriz `A1–B2`, silencios, faders y reinicio de motor.
* **🟢 Spotify Escritorio**: funciona sin API keys mediante `WM_APPCOMMAND` y CoreAudio por proceso.
* **🔊 Soundboard Monocanal Instantáneo (`v3.1.0`)**: motor dedicado en hilo nativo (`soundboard-mci-worker`) que reproduce clips MP3/WAV/OGG/M4A o carpetas aleatorias con volumen personalizado y `STOP_ALL`. Al pulsar repetidamente el mismo botón (o activar otro efecto distinto), **cancela de inmediato el sonido en curso y reinicia desde `0:00` sin solaparse**.

![Perfil SONIDOS y Soundboard monocanal instantáneo](./assets/screenshots/full_showcase/pc/18_pc_func_soundboard_monocanal.png)
*Perfil `SONIDOS` e inspector `🔊 Soundboard` v3.1.0 con motor monocanal instantáneo sin solapamiento*

![App Android — Panel Quick Deck y Salidas de Audio](./assets/screenshots/full_showcase/android/18_android_panel_quick_deck.png)
*App Android — Panel Quick Deck con salidas de audio de Windows y cables virtuales*

![App Android — Consola Dedicada OBS Studio](./assets/screenshots/full_showcase/android/20_android_panel_obs_studio.png)
*App Android — Consola dedicada OBS Studio (escenas, fuentes, directo y grabación)*

![App Android — Consola Dedicada TikTok LIVE](./assets/screenshots/full_showcase/android/21_android_panel_tiktok_live.png)
*App Android — Consola dedicada TikTok LIVE Studio*

* **🤖 Servidor MCP (`POST /mcp`)**: expone 9 herramientas JSON-RPC 2.0 locales (`list_devices`, `get_live_status`, `list_profiles`, `set_button`, `trigger_action`, `get_audio_mixer`, `set_app_volume`, `play_sound`, `cycle_audio_output`) restringidas a `127.0.0.1` con validación estricta de `Host`/`Origin` anti-DNS-rebinding y token local obligatorio (`X-StreamDock-Token` o `Authorization: Bearer`).

---

## 12. Monitor PC en Tiempo Real (App Android y Web Deck)

Supervisa tu PC desde Android o desde el **Web Deck LAN** con tarjetas codificadas por color de marca (**🟢 NVIDIA**, **🔴 AMD**, **🔵 Intel**), gráficas sparkline SVG en vivo y métricas de **CPU, GPU (uso, °C, VRAM, FAN, Watts, MHz), RAM, Red (↓/↑), Discos y Uptime**.

> 🌡️ **Temperatura del CPU (°C)**: deja abierto **HWiNFO64** (*Shared Memory Support*) o **LibreHardwareMonitor** (*Web Server*) en tu PC y Stream Dock Pro mostrará los °C automáticamente.

![App Android — Monitor PC en tiempo real con colores por marca](./assets/screenshots/full_showcase/android/13_android_monitor_pc_cpu_gpu.png)
*Monitor PC en vivo — CPU AMD y GPU NVIDIA diferenciadas por color de marca*

![App Android — Monitor PC RAM, Red y Discos](./assets/screenshots/full_showcase/android/14_android_monitor_pc_ram_discos.png)
*Monitor PC en vivo — Memoria RAM, tráfico de red y espacio en discos*

---

## 13. Administrador de Tareas Remoto

Desde la pestaña **Tareas** en Android supervisa y cierra procesos de Windows sin salir de tu juego o directo:
* **Iconos reales de Windows** extraídos de cada `.exe`.
* Filtros de **Aplicaciones** vs **Todos los procesos**, buscador en tiempo real, RAM, PID y diálogo de confirmación antes de finalizar.

![App Android — Administrador de Tareas con iconos reales de Windows](./assets/screenshots/full_showcase/android/15_android_gestor_de_tareas.png)
*Administrador de Tareas con iconos nativos de Windows*

---

## 14. Multi-Idioma y Seguridad LAN (`v3.4.0`)

* **Multi-Idioma en caliente**: cambia entre `Auto`, **Español, English, Deutsch, Português y Français** sin reiniciar (traducción completa en PC y Android).
* **TLS 1.2/1.3 nativo en LAN (`:8443`) + Pinning SHA-256**: el servidor genera y persiste un certificado ECDSA P-256 (clave protegida con DPAPI); Android conecta primero por `wss://:8443` con *pinning* TOFU y protección anti-downgrade para cifrar el PIN y todos los mensajes frente a captura en red local.
* **Identidad criptográfica por dispositivo (`device_token` + `device_proof`)**: al aprobar un móvil en PC, el servidor emite un secreto aleatorio de 256 bits cifrado con DPAPI/Android Keystore; las reconexiones prueban posesión vía HMAC-SHA256 sin aceptar un UUID suplantado.
* **PIN permanente de 6 dígitos para Web Deck y `/mcp` blindado**: registro independiente en **`🌐 Web`** + confirmación visual obligatoria en el PC + botón **`🔒 Revocar Web`**, junto con validación estricta anti-DNS-rebinding y token de sesión en `/ws`, `/mcp` y `/internal/shutdown`.

![Servidor PC — Selector de 5 idiomas en vivo](./assets/screenshots/full_showcase/pc/23_pc_detalle_selector_idiomas.png)
*Selector en vivo de los 5 idiomas en el Servidor PC*

![App Android — Idiomas, Wi-Fi LAN, USB ADB y PIN](./assets/screenshots/full_showcase/android/17_android_conexion_idioma_y_red.png)
*Selector de 5 idiomas, Wi-Fi LAN, cable USB ADB y PIN de seguridad en la App Android*

---

## 15. Solución de Problemas (FAQ)

| Problema | Causa probable | Solución |
| :--- | :--- | :--- |
| **No abre el Web Deck en mi teléfono** | Firewall o red Wi-Fi diferente | Verifica que ambos estén en el mismo Wi-Fi, permite `StreamDockPro.exe` (TCP `8443` y `8081`) y registra primero tu PIN de 6 dígitos en **`🌐 Web`**. |
| **Un juego dice «no está en ejecución» al usar acción secundaria** | Juego con launcher exótico o botón creado en una versión anterior | Abre el juego, selecciona su botón en **`🚀 Abrir app`**, pulsa **`🎯 Abierto`**, elige su ventana real y pulsa **Guardar**. |
| **No aparece mi PC en Wi-Fi (Android)** | Router bloqueando mDNS/UDP `8082` | Copia la `IP:8081` de la barra superior del PC y pégala en *Conexión manual por IP*. |
| **Cable USB no conecta** | Depuración USB desactivada o cable solo de carga | Activa *Depuración USB* en Android, usa cable de datos y acepta el aviso de confianza en pantalla. |
| **No se muestra temperatura del CPU** | Windows bloquea lectura directa del sensor CPU | Deja abierto **HWiNFO64** (Shared Memory) o **LibreHardwareMonitor** (Web Server) en tu PC. |
| **OBS Studio no conecta** | WebSocket v5 desactivado o contraseña incorrecta | Habilita WebSocket v5 en OBS (puerto `4455`) y verifica la contraseña. |
| **No aparecen las escenas o fuentes de StreamElements SE.Live (Vertical)** | OBS o el panel de lienzo de SE.Live cerrado al escanear | Abre OBS con el dock de *StreamElements Canvas / Multi-Streaming* activo y vuelve a pulsar **Escanear** dentro de la categoría **OBS Studio**. |
| **Al abrir Stream Dock Pro dice que ya está en ejecución** | Protección de instancia única activa (puede estar en la bandeja) | La app restaura automáticamente la ventana existente desde la bandeja del sistema para evitar duplicar el servidor Rust; no necesitas abrir una segunda copia. |
| **Spotify no cambia de volumen** | Sesión de audio de Spotify sin inicializar | Reproduce 1 segundo de música en Spotify de escritorio para registrar su sesión en Windows CoreAudio. |

---

## 16. Galería Visual Completa (53 Capturas: 28 PC + 25 Android)

<details>
<summary><strong>💻 Servidor PC — 28 Capturas (6 Perfiles + 13 Categorías + Ventanas y Detalles)</strong></summary>

| # | Sección | Archivo |
| :---: | :--- | :--- |
| 01 | Perfil POWER (4×1) | [01_pc_perfil_power_4x1.png](./assets/screenshots/full_showcase/pc/01_pc_perfil_power_4x1.png) |
| 02 | Perfil Programas y Juegos (5×5) | [02_pc_perfil_programas_y_juegos_5x5.png](./assets/screenshots/full_showcase/pc/02_pc_perfil_programas_y_juegos_5x5.png) |
| 03 | Perfil Stream (4×5) | [03_pc_perfil_stream_4x5.png](./assets/screenshots/full_showcase/pc/03_pc_perfil_stream_4x5.png) |
| 04 | Perfil Multimedia (4×5) + 3 Faders | [04_pc_perfil_multimedia_4x5.png](./assets/screenshots/full_showcase/pc/04_pc_perfil_multimedia_4x5.png) |
| 05 | Perfil SONIDOS (4×5) | [05_pc_perfil_sonidos_4x5.png](./assets/screenshots/full_showcase/pc/05_pc_perfil_sonidos_4x5.png) |
| 06 | Perfil Páginas Web (4×4) | [06_pc_perfil_paginas_web_4x4.png](./assets/screenshots/full_showcase/pc/06_pc_perfil_paginas_web_4x4.png) |
| 07 | Categoría Audio PC y 3 Barras de Volumen | [07_pc_func_audio_pc_y_3_barras_volumen.png](./assets/screenshots/full_showcase/pc/07_pc_func_audio_pc_y_3_barras_volumen.png) |
| 08 | Categoría Spotify | [08_pc_func_spotify.png](./assets/screenshots/full_showcase/pc/08_pc_func_spotify.png) |
| 09 | Categoría OBS Studio | [09_pc_func_obs_studio.png](./assets/screenshots/full_showcase/pc/09_pc_func_obs_studio.png) |
| 10 | Categoría TikTok LIVE | [10_pc_func_tiktok_live.png](./assets/screenshots/full_showcase/pc/10_pc_func_tiktok_live.png) |
| 11 | Categoría Voicemeeter | [11_pc_func_voicemeeter.png](./assets/screenshots/full_showcase/pc/11_pc_func_voicemeeter.png) |
| 12 | Categoría Abrir App y Acciones Secundarias | [12_pc_func_abrir_app_y_acciones_secundarias.png](./assets/screenshots/full_showcase/pc/12_pc_func_abrir_app_y_acciones_secundarias.png) |
| 13 | Categoría Ventanas | [13_pc_func_ventanas.png](./assets/screenshots/full_showcase/pc/13_pc_func_ventanas.png) |
| 14 | Categoría Atajos (104 Atajos Windows) | [14_pc_func_atajos_windows_104.png](./assets/screenshots/full_showcase/pc/14_pc_func_atajos_windows_104.png) |
| 15 | Categoría Página / Panel | [15_pc_func_pagina_panel.png](./assets/screenshots/full_showcase/pc/15_pc_func_pagina_panel.png) |
| 16 | Categoría Sistema y Energía | [16_pc_func_sistema_energia.png](./assets/screenshots/full_showcase/pc/16_pc_func_sistema_energia.png) |
| 17 | Categoría Mezclador Audio WASAPI | [17_pc_func_mezclador_audio_wasapi.png](./assets/screenshots/full_showcase/pc/17_pc_func_mezclador_audio_wasapi.png) |
| 18 | Categoría Soundboard Monocanal | [18_pc_func_soundboard_monocanal.png](./assets/screenshots/full_showcase/pc/18_pc_func_soundboard_monocanal.png) |
| 19 | Categoría Abrir URL (Catálogo 58 Sitios) | [19_pc_func_abrir_url_catalogo_58.png](./assets/screenshots/full_showcase/pc/19_pc_func_abrir_url_catalogo_58.png) |
| 20 | Detalle Comportamiento y Apariencia | [20_pc_detalle_comportamiento_y_apariencia.png](./assets/screenshots/full_showcase/pc/20_pc_detalle_comportamiento_y_apariencia.png) |
| 21 | Detalle Menú Contextual de Tecla | [21_pc_detalle_menu_contextual_tecla.png](./assets/screenshots/full_showcase/pc/21_pc_detalle_menu_contextual_tecla.png) |
| 22 | Detalle Selector Multi-Dispositivo | [22_pc_detalle_selector_dispositivos.png](./assets/screenshots/full_showcase/pc/22_pc_detalle_selector_dispositivos.png) |
| 23 | Detalle Selector de 5 Idiomas | [23_pc_detalle_selector_idiomas.png](./assets/screenshots/full_showcase/pc/23_pc_detalle_selector_idiomas.png) |
| 24 | Tema Claro (`MacLight`) | [24_pc_tema_claro.png](./assets/screenshots/full_showcase/pc/24_pc_tema_claro.png) |
| 25 | Ventana Nuevo Perfil (`1×1`–`8×8`) | [25_pc_ventana_nuevo_perfil.png](./assets/screenshots/full_showcase/pc/25_pc_ventana_nuevo_perfil.png) |
| 26 | Ventana Acceso Web LAN + PIN | [26_pc_ventana_dispositivo_web_pin.png](./assets/screenshots/full_showcase/pc/26_pc_ventana_dispositivo_web_pin.png) |
| 27 | Ventana Deck Flotante Virtual | [27_pc_ventana_deck_flotante.png](./assets/screenshots/full_showcase/pc/27_pc_ventana_deck_flotante.png) |
| 28 | Alerta de Instancia Única | [28_pc_alerta_instancia_unica.png](./assets/screenshots/full_showcase/pc/28_pc_alerta_instancia_unica.png) |

</details>

<details>
<summary><strong>📱 App Android — 25 Capturas (Perfiles, Edición, Monitor PC, Tareas, Paneles y Temas)</strong></summary>

| # | Pantalla | Archivo |
| :---: | :--- | :--- |
| 01 | Perfil POWER (4×1) | [01_android_perfil_power_4x1.png](./assets/screenshots/full_showcase/android/01_android_perfil_power_4x1.png) |
| 02 | Perfil Programas y Juegos (5×5) | [02_android_perfil_programas_y_juegos_5x5.png](./assets/screenshots/full_showcase/android/02_android_perfil_programas_y_juegos_5x5.png) |
| 03 | Perfil Stream (4×5) | [03_android_perfil_stream_4x5.png](./assets/screenshots/full_showcase/android/03_android_perfil_stream_4x5.png) |
| 04 | Perfil Multimedia (4×5) + 3 Faders | [04_android_perfil_multimedia_4x5.png](./assets/screenshots/full_showcase/android/04_android_perfil_multimedia_4x5.png) |
| 05 | Perfil SONIDOS (4×5) | [05_android_perfil_sonidos_4x5.png](./assets/screenshots/full_showcase/android/05_android_perfil_sonidos_4x5.png) |
| 06 | Perfil Páginas Web (4×4) | [06_android_perfil_paginas_web_4x4.png](./assets/screenshots/full_showcase/android/06_android_perfil_paginas_web_4x4.png) |
| 07 | Modo Edición Táctil | [07_android_modo_edicion.png](./assets/screenshots/full_showcase/android/07_android_modo_edicion.png) |
| 08 | Editor de Tecla (12 Categorías) | [08_android_editor_de_tecla.png](./assets/screenshots/full_showcase/android/08_android_editor_de_tecla.png) |
| 09 | Catálogo 58 Webs y Estilo de Tecla | [09_android_editor_de_tecla_catalogo_y_estilo.png](./assets/screenshots/full_showcase/android/09_android_editor_de_tecla_catalogo_y_estilo.png) |
| 10 | Diálogo Nueva Página | [10_android_dialogo_nueva_pagina.png](./assets/screenshots/full_showcase/android/10_android_dialogo_nueva_pagina.png) |
| 11 | Modo Consola Fullscreen | [11_android_modo_consola_fullscreen.png](./assets/screenshots/full_showcase/android/11_android_modo_consola_fullscreen.png) |
| 12 | Categoría Ventanas en Editor | [12_android_editor_ventanas_y_acciones.png](./assets/screenshots/full_showcase/android/12_android_editor_ventanas_y_acciones.png) |
| 13 | Monitor PC — CPU y GPU | [13_android_monitor_pc_cpu_gpu.png](./assets/screenshots/full_showcase/android/13_android_monitor_pc_cpu_gpu.png) |
| 14 | Monitor PC — RAM, Red y Discos | [14_android_monitor_pc_ram_discos.png](./assets/screenshots/full_showcase/android/14_android_monitor_pc_ram_discos.png) |
| 15 | Gestor de Tareas Remoto | [15_android_gestor_de_tareas.png](./assets/screenshots/full_showcase/android/15_android_gestor_de_tareas.png) |
| 16 | Conexión y Selector de Apariencia | [16_android_conexion_y_apariencia.png](./assets/screenshots/full_showcase/android/16_android_conexion_y_apariencia.png) |
| 17 | 5 Idiomas, Wi-Fi LAN, USB ADB y PIN | [17_android_conexion_idioma_y_red.png](./assets/screenshots/full_showcase/android/17_android_conexion_idioma_y_red.png) |
| 18 | Panel Quick Deck y Salidas de Audio | [18_android_panel_quick_deck.png](./assets/screenshots/full_showcase/android/18_android_panel_quick_deck.png) |
| 19 | Mezclador WASAPI y Voicemeeter | [19_android_panel_mezclador_y_voicemeeter.png](./assets/screenshots/full_showcase/android/19_android_panel_mezclador_y_voicemeeter.png) |
| 20 | Consola Dedicada OBS Studio | [20_android_panel_obs_studio.png](./assets/screenshots/full_showcase/android/20_android_panel_obs_studio.png) |
| 21 | Consola Dedicada TikTok LIVE | [21_android_panel_tiktok_live.png](./assets/screenshots/full_showcase/android/21_android_panel_tiktok_live.png) |
| 22 | Estilo `macOS Studio` (Claro) | [22_android_estilo_macos_claro.png](./assets/screenshots/full_showcase/android/22_android_estilo_macos_claro.png) |
| 23 | Estilo `Graphite Zen` (Oscuro) | [23_android_estilo_graphite_zen_oscuro.png](./assets/screenshots/full_showcase/android/23_android_estilo_graphite_zen_oscuro.png) |
| 24 | Estilo `Graphite Zen` (Claro) | [24_android_estilo_graphite_zen_claro.png](./assets/screenshots/full_showcase/android/24_android_estilo_graphite_zen_claro.png) |
| 25 | Modo Vertical (Portrait) | [25_android_modo_vertical_portrait.png](./assets/screenshots/full_showcase/android/25_android_modo_vertical_portrait.png) |

</details>

---

*Manual oficial generado para **Stream Dock Pro v3.4.0** — Windows (.NET 8 + Rust), Android (Jetpack Compose) y Web Deck LAN.*
