# 📖 Manual de Usuario — Stream Dock Pro `v2.1.0`

Bienvenido a la guía oficial de **Stream Dock Pro**, tu consola táctil profesional para Windows y Android. Esta guía te explica paso a paso cómo instalar, conectar, personalizar botones, crear macros, controlar OBS Studio / TikTok LIVE Studio / Voicemeeter / Spotify, monitorear tu PC y personalizar la apariencia de la aplicación.

> 💡 **¿Prefieres la versión web con buscador e índice lateral?** Abre [`manual.html`](./manual.html) en tu navegador (o consúltalo en GitHub Pages).

---

## 📑 Índice

1. [Requisitos del Sistema](#1-requisitos-del-sistema)
2. [Instalación (Windows y Android)](#2-instalación-windows-y-android)
3. [Conexión entre Android y PC (Wi-Fi o Cable USB)](#3-conexión-entre-android-y-pc-wi-fi-o-cable-usb)
4. [Editor de Escritorio (PC Desktop Studio)](#4-editor-de-escritorio-pc-desktop-studio)
5. [La Aplicación Android: Estilos, Temas e Interfaz](#5-la-aplicación-android-estilos-temas-e-interfaz)
6. [Perfiles, Cuadrículas y Cambio Automático (Auto-Perfil)](#6-perfiles-cuadrículas-y-cambio-automático-auto-perfil)
7. [Configurar Botones, Macros y Disparadores Pro](#7-configurar-botones-macros-y-disparadores-pro)
8. [Barras Verticales de Volumen (PC y Spotify)](#8-barras-verticales-de-volumen-pc-y-spotify)
9. [Integraciones Nativas (OBS, TikTok LIVE, Voicemeeter, Spotify)](#9-integraciones-nativas-obs-tiktok-live-voicemeeter-spotify)
10. [Monitor PC en Tiempo Real](#10-monitor-pc-en-tiempo-real)
11. [Administrador de Tareas Remoto](#11-administrador-de-tareas-remoto)
12. [Multi-Idioma y Seguridad por PIN](#12-multi-idioma-y-seguridad-por-pin)
13. [Solución de Problemas (FAQ)](#13-solución-de-problemas-faq)

---

## 1. Requisitos del Sistema

| Componente | Requisito mínimo | Recomendado |
| :--- | :--- | :--- |
| **PC (Servidor + Editor)** | Windows 10 (64-bit) | Windows 11 (64-bit) |
| **Dispositivo Móvil / Tablet** | Android 8.0 (API 26) | Android 11+ (teléfono o tablet en horizontal) |
| **Conexión** | Red Wi-Fi local (LAN) o Cable USB | Cable USB (latencia 0 ms) o Wi-Fi 5 GHz |
| **Puertos locales (solo Wi-Fi)** | TCP `8081` (WebSocket) y UDP `8082` (Auto-descubrimiento) | Permitidos en Firewall de Windows (red privada) |

---

## 2. Instalación (Windows y Android)

### En Windows (PC)
Puedes elegir entre el instalador completo o la versión portable (ambos incluyen el **Servidor Rust** y el **Editor gráfico** integrados en un solo flujo):

1. **Instalador todo-en-uno (Recomendado)**:
   - Ejecuta `StreamDockPro_Instalador.exe` (en `dist/` o en la sección Releases de GitHub).
   - Instala el Editor, el Servidor silencioso y las herramientas `ADB` para conexión USB automática.
   - Crea accesos directos en el Menú Inicio y Escritorio.
2. **Versión Portable**:
   - Ejecuta directamente `StreamDockPro.exe` desde cualquier carpeta.
3. **Inicio automático y Bandeja del sistema**:
   - En la barra superior del Editor de PC puedes activar **Inicio Windows** para que Stream Dock Pro arranque al encender tu PC.
   - Usa el botón **Bandeja** (o minimiza a la bandeja del sistema) para dejar el servidor corriendo en segundo plano sin ocupar espacio en la barra de tareas.

### En Android (Teléfono o Tablet)
1. Copia `StreamDockPro.apk` (de `dist/Android/` o Releases) a tu teléfono/tablet y ábrelo para instalarlo (habilita *Instalar apps desconocidas* si Android lo solicita).
2. También puedes instalarlo desde PC conectando tu teléfono por USB con **Depuración USB** activada y ejecutando `instalar_app.bat`.

---

## 3. Conexión entre Android y PC (Wi-Fi o Cable USB)

Al abrir **Stream Dock Pro** en Windows, la barra superior muestra en verde tu dirección IP y puerto (por ejemplo `192.168.100.7:8081`) junto a un botón **Copiar**.

### Opción A — Conexión por Wi-Fi (Sin cables)
1. Asegúrate de que el PC y el teléfono estén en la **misma red Wi-Fi / LAN**.
2. En la app Android, entra en la pestaña **Conexión**.
3. Selecciona **Red Wi-Fi (LAN)**.
4. En **Servidores detectados en red**, tu PC aparecerá automáticamente gracias a mDNS y UDP Broadcast (puerto `8082`). Toca tu PC para conectarte al instante.
5. **Conexión manual**: si tu router bloquea el autodescubrimiento, copia la IP desde el PC, escríbela o pégala en **Conexión manual por IP** (ej. `192.168.1.15:8081`) y pulsa **Conectar**.

### Opción B — Conexión por Cable USB (Latencia 0 ms)
Ideal para sesiones largas de streaming o gaming sin depender del Wi-Fi:

1. En Android, activa **Opciones de desarrollador** y habilita **Depuración USB**.
2. Conecta el teléfono/tablet al PC con un cable USB de datos y acepta el aviso de confianza en pantalla.
3. En la app Android ve a **Conexión** → selecciona **Cable USB (ADB)** → pulsa **Conectar**.
4. Stream Dock Pro en PC configura automáticamente el túnel `adb reverse tcp:8081 tcp:8081` para conectar a `127.0.0.1:8081` con latencia prácticamente nula.

> ℹ️ **Multi-dispositivo (`ClientContext`)**: puedes conectar **varios teléfonos o tablets al mismo PC a la vez**. Cada dispositivo mantiene su propio conjunto independiente de perfiles y botones. En la barra superior del Editor de PC puedes elegir qué dispositivo estás editando desde el selector de clientes.

---

## 4. Editor de Escritorio (PC Desktop Studio)

El Editor de PC tiene un diseño inspirado en estudios macOS que se adapta automáticamente a la resolución y escala DPI de tu monitor (1080p, 1440p, 4K):

* **Barra superior**:
  * **IP del servidor + Copiar**: dirección lista para compartir o conectar manualmente.
  * **Auto-Perfil**: activa/desactiva el cambio automático de perfil según la aplicación activa en Windows.
  * **Inicio Windows**: inicia el servidor junto con Windows.
  * **Selector de Dispositivo**: cambia entre los teléfonos/tablets conectados al servidor.
  * **Selector de Idioma (`Auto` / ES / EN / DE / PT / FR)** y botón de **Tema Claro / Oscuro**.
  * **Bandeja**: oculta la ventana en el área de notificación manteniendo el servidor activo.
* **Columna izquierda (Perfiles)**: crea, renombra, elimina perfiles y configura la aplicación `.exe` para auto-activación.
* **Centro (Panel Táctil)**: vista previa interactiva de tu cuadrícula (`4×5`, `3×5`, etc.), botones rápidos `+ Vol PC` y `+ Spotify`, y soporte de **Arrastrar y Soltar (Drag & Drop)** de accesos directos (`.lnk`) o ejecutables (`.exe`) directamente desde el Escritorio de Windows sobre cualquier casilla.
* **Columna derecha (Inspector de Tecla)**: personaliza etiqueta, color, icono HD (`256×256`), categoría de acción, seguridad Pro y botón **Probar** para ejecutar la acción desde el PC antes de guardarla.

![Editor de Escritorio PC — Modo Oscuro (MacDark)](./assets/screenshots/01_pc_server_dark.png)
*Editor de Escritorio PC en modo Oscuro (`MacDark`)*

![Editor de Escritorio PC — Modo Claro (MacLight)](./assets/screenshots/02_pc_server_light.png)
*Editor de Escritorio PC en modo Claro (`MacLight`)*

---

## 5. La Aplicación Android: Estilos, Temas e Interfaz

### Pantalla Completa Inmersiva
La app aprovecha el **100% de la pantalla** ocultando las barras de estado y navegación de Android para darte más espacio táctil.
* **Cómo mostrar las barras de Android**: desliza el dedo brevemente desde el borde superior o inferior hacia el centro; aparecerán de forma temporal y volverán a ocultarse solas.

### Dos Estilos de Interfaz (Selector en Vivo)
Desde **Conexión → 🎨 Apariencia y Tema** puedes alternar en tiempo real entre dos diseños pensados para distintas preferencias:

| Estilo | Diseño y Enfoque | Ideal para |
| :--- | :--- | :--- |
| **1. `macOS Studio`** | Espejo fiel del Editor de PC: barra de título con 3 puntos macOS, indicador de conexión, barra lateral izquierda en horizontal y dock compacto en vertical. | Quienes buscan consistencia visual total con la app de escritorio. |
| **5. `Graphite Zen`** | Minimalista extremo (negro grafito AMOLED en oscuro / papel limpio en claro) con **una sola barra superior** que integra las pestañas sin barras inferiores ni laterales. | Máxima superficie útil para botones, ideal en teléfonos compactos o escritorios minimalistas. |

### Modo Oscuro, Claro y Automático
* En **Conexión → 🎨 Apariencia y Tema** elige **Oscuro**, **Claro** o **Automático** (sigue el modo del sistema Android).
* También tienes un **botón rápido ☀️ / 🌙** directamente en la barra superior de la app para cambiar entre Claro y Oscuro en un toque.

### Navegación y Modos Rápidos
* **Panel Deck**: tu cuadrícula principal de botones con pestañas de perfiles y deslizamiento táctil.
* **Modo Consola (Pantalla Completa)**: toca el icono de pantalla completa en la barra superior para dejar únicamente los botones visibles (desliza ◀ ▶ para cambiar de página).
* **Modo Edición (✏️)**: actívalo en la barra superior para editar cualquier tecla con un toque o mantener pulsado para arrastrar/mover.

![App Android — Panel Deck en estilo macOS Studio (Oscuro)](./assets/screenshots/03_android_panel_mac_dark.png)
*App Android — Estilo `macOS Studio` (Oscuro)*

![App Android — Panel Deck en estilo Graphite Zen (Oscuro)](./assets/screenshots/07_android_panel_zen_dark.png)
*App Android — Estilo `Graphite Zen` (Oscuro, barra única superior)*

![App Android — Panel Deck en estilo Graphite Zen (Claro)](./assets/screenshots/08_android_panel_zen_light.png)
*App Android — Estilo `Graphite Zen` (Claro)*

![App Android — Selector Visual de Apariencia y Tema en Conexión](./assets/screenshots/06_android_conexion_apariencia.png)
*Selector en vivo de Estilo (`macOS Studio` / `Graphite Zen`) y Modo de Color (Oscuro / Claro / Automático)*

---

## 6. Perfiles, Cuadrículas y Cambio Automático (Auto-Perfil)

### Crear y gestionar páginas/perfiles
* **Desde PC**: pulsa **+ Nuevo** en la columna izquierda, elige el nombre y tamaño de cuadrícula (filas × columnas).
* **Desde Android**: toca el botón **+** junto a las pestañas de perfiles para crear una nueva página y definir filas/columnas.
* **Rotación inteligente**: al girar tu teléfono entre vertical y horizontal, la cuadrícula se reorganiza inteligentemente para mantener teclas cómodas y legibles.

### Cambio Automático de Perfil (Auto-Perfil)
Haz que tu deck cambie solo cuando abres un juego o programa (por ejemplo: *OBS Studio*, *Fortnite*, *Premiere*, *Spotify*):

1. En el Editor de PC selecciona un perfil.
2. En el panel inferior izquierdo (**Perfil Activo**), escribe o selecciona el archivo ejecutable en **Auto-activar con app (.exe)** (ej. `obs64.exe` o `FortniteClient-Win64-Shipping.exe`) y pulsa **Guardar**.
3. Asegúrate de tener encendido el interruptor **Auto-Perfil** en la barra superior del PC.
4. Cada vez que esa ventana pase a primer plano en Windows, tu teléfono cambiará automáticamente a ese perfil.

---

## 7. Configurar Botones, Macros y Disparadores Pro

Puedes editar teclas tanto desde el **Inspector del PC** como directamente en **Android** (activando Modo Edición o manteniendo pulsado un botón para abrir el menú rápido: *Editar*, *Probar*, *Mover*, *Duplicar* o *Vaciar*).

### Categorías de Acciones Disponibles
1. **🎵 Audio PC**: Subir/bajar volumen maestro, silenciar, Reproducir/Pausar, Siguiente/Anterior pista.
2. **🟢 Spotify Exclusivo**: Control dedicado únicamente a Spotify sin tocar el volumen de juegos ni del resto de Windows.
3. **🎥 OBS Studio**: Cambiar escenas, mostrar/ocultar fuentes, silenciar entradas de audio, iniciar/detener transmisión o grabación.
4. **📱 TikTok LIVE Studio**: Cambiar escenas y fuentes, iniciar/detener/pausar LIVE, silenciar micrófono/audio, lanzar alertas y encuestas.
5. **🎛️ Voicemeeter**: Mutear/desmutear canales, conmutar envíos `A1–B2`, controlar ganancia y reiniciar el motor de audio.
6. **🚀 Abrir Aplicación**: Lanza cualquier `.exe`, `.lnk`, `.url` o carpeta. En PC puedes **arrastrar un acceso directo desde tu Escritorio directamente sobre el botón** para extraer automáticamente su icono HD `256×256` y su ruta.
7. **🪟 Gestión de Ventanas**: Minimizar, maximizar, cambiar de ventana o cerrar la ventana activa.
8. **⌨️ Atajo de Teclado (Hotkey)**: Grabador en vivo de combinaciones (ej. `CTRL+SHIFT+M`, `ALT+F4`, `WIN+D`).
9. **📄 Página / Panel**: Salta a otra página del deck o abre directamente la consola integrada de OBS / TikTok LIVE.
10. **⚙️ Sistema PC**: Bloquear PC, suspender, reiniciar, apagar o ejecutar comandos del sistema.
11. **⚡ Multi-Acción (Macros secuenciales)**: Encadena múltiples acciones con pausas configurables en milisegundos (ej. *Cambiar escena OBS → esperar 200 ms → activar micrófono → abrir chat*).

### Seguridad y Pulsación Pro
Dentro del configurador de cualquier tecla puedes activar funciones avanzadas:
* **🔒 Confirmar manteniendo pulsado (1.2 s)**: protege acciones críticas (como *Apagar PC*, *Terminar directo* o `ALT+F4`) exigiendo mantener presionado 1.2 segundos para evitar toques accidentales.
* **🎙️ Modo Push-to-Talk**: activa la acción mientras mantienes el dedo presionado y la revierte automáticamente al soltar (perfecto para micrófono o efectos temporales).
* **⏱️ Acción secundaria (pulsación larga 0.5 s)**: asigna una segunda función a la misma tecla al dejarla pulsada medio segundo.

---

## 8. Barras Verticales de Volumen (PC y Spotify)

Stream Dock Pro te permite añadir **faders verticales táctiles (`0% – 100%`)** al costado de cualquier perfil:

* **Volumen Maestro PC** (`+ Vol PC`): sube/baja o silencia el audio principal de Windows con feedback sincronizado en tiempo real.
* **Volumen Exclusivo de Spotify** (`+ Spotify`): ajusta el volumen individual de Spotify a través de CoreAudio (`ISimpleAudioVolume`) sin alterar Discord, juegos ni el sistema.

Puedes activarlos o desactivarlos por perfil en 1 clic desde la barra superior del panel táctil en el Editor de PC.

---

## 9. Integraciones Nativas (OBS, TikTok LIVE, Voicemeeter, Spotify)

### 🎥 OBS Studio (WebSocket v5)
1. En OBS Studio ve a **Herramientas → Configuración del servidor WebSocket**.
2. Marca **Habilitar servidor WebSocket** (puerto por defecto `4455`) y, si usas contraseña, anótala.
3. En Stream Dock Pro (PC o consola OBS en Android), introduce el puerto y contraseña si aplica y pulsa **Conectar / Escanear**.
4. Tus escenas, fuentes y entradas de audio aparecerán automáticamente listas para usar en vivo o asignarlas a teclas.

### 📱 TikTok LIVE Studio
1. Abre **TikTok LIVE Studio** en tu PC.
2. Stream Dock Pro detecta automáticamente el puerto local de Socket.IO (puerto principal `28189` y puertos alternativos).
3. Podrás ver escenas, controlar fuentes, silenciar micrófono/audio, iniciar/pausar/detener la transmisión y controlar controles rápidos desde la consola **OBS / LIVE** o mediante teclas individuales.

### 🎛️ Voicemeeter (Standard / Banana / Potato)
1. Con Voicemeeter abierto en tu PC, Stream Dock Pro se conecta automáticamente a la API nativa (`VoicemeeterRemote64.dll`).
2. Controla tiras físicas/virtuales (`Strip`), buses (`Bus`), muteos, matriz `A1–B2`, faders de ganancia (`dB`) y reinicio del motor de audio.

### 🟢 Spotify Exclusivo
* No requiere API keys ni inicio de sesión adicional: funciona directamente con la app de escritorio de Spotify en Windows mediante `WM_APPCOMMAND` y CoreAudio por proceso.

---

## 10. Monitor PC en Tiempo Real

La pestaña **Monitor PC** muestra telemetría en vivo de tu computadora con tarjetas compactas y **colores automáticos según la marca de tu hardware**:
* 🟢 **NVIDIA** (verde)
* 🔴 **AMD** (rojo)
* 🔵 **Intel** (azul)

Métricas incluidas:
* **CPU**: uso porcentual, núcleos/hilos, frecuencia base y temperatura.
* **GPU**: uso porcentual, temperatura °C, VRAM usada/total, velocidad de ventiladores (`FAN`), consumo en Watts y reloj en MHz.
* **RAM**: memoria usada, disponible y porcentaje.
* **Red en tiempo real**: velocidad de descarga (↓) y subida (↑).
* **Almacenamiento**: estado y espacio libre de cada disco (`C:`, `D:`, etc.).
* Controles para **Pausar / Reanudar** la telemetría y ver tiempo de encendido (*Uptime*) y procesos activos.

> 🌡️ **Consejo para ver la temperatura de CPU (°C)**: Windows no expone directamente la temperatura del procesador sin permisos de driver. Para ver los °C del CPU en el Monitor PC, simplemente deja abierto en tu PC **HWiNFO64** (con *Shared Memory Support* activado) o **LibreHardwareMonitor** (con *Web Server* activado). Stream Dock Pro los detecta automáticamente.

![App Android — Monitor PC en tiempo real con colores por marca](./assets/screenshots/04_android_monitor_pc.png)
*Monitor PC en vivo con tarjetas diferenciadas por marca (AMD en rojo, NVIDIA en verde, Intel en azul)*

---

## 11. Administrador de Tareas Remoto

La pestaña **Tareas** te permite supervisar y cerrar programas de Windows desde tu móvil sin minimizar tu juego o transmisión:
* **Iconos reales de Windows**: extrae automáticamente el icono nativo de cada `.exe` en tu PC para identificar programas de un vistazo.
* **Filtros**: cambia entre **Aplicaciones** (ventanas visibles) y **Todos** (procesos del sistema) o busca por nombre en la barra de búsqueda.
* **Cierre seguro**: muestra consumo de RAM y PID; al tocar finalizar pide confirmación antes de terminar el proceso.

![App Android — Administrador de Tareas con iconos reales de Windows](./assets/screenshots/05_android_tareas.png)
*Administrador de Tareas con iconos nativos extraídos de los ejecutables `.exe` de Windows*

---

## 12. Multi-Idioma y Seguridad por PIN

### Idiomas soportados (PC + Android)
Tanto el Editor de PC como la App Android soportan **5 idiomas** con cambio en caliente sin reiniciar:
* **Auto (Sistema)** — detecta automáticamente el idioma de Windows o Android.
* **Español (`ES`)** · **English (`EN`)** · **Deutsch (`DE`)** · **Português (`PT`)** · **Français (`FR`)**.

### Seguridad opcional con PIN en LAN
Si utilizas Stream Dock Pro en una red compartida (oficina, evento, universidad):
1. Configura un **PIN de emparejamiento** en el servidor de PC.
2. En la app Android ve a **Conexión → Seguridad LAN (PIN opcional)**, introduce el mismo PIN y guarda.
3. Ningún dispositivo no autorizado en tu Wi-Fi podrá enviar comandos a tu PC.

---

## 13. Solución de Problemas (FAQ)

| Problema | Causa probable | Solución |
| :--- | :--- | :--- |
| **No aparece mi PC en Wi-Fi** | Firewall de Windows bloqueando red o distinta subred Wi-Fi | Verifica que PC y móvil estén en la misma red, permite `StreamDockPro.exe` en el Firewall (puertos TCP `8081` y UDP `8082`) o conecta manualmente ingresando la `IP:8081` mostrada en el PC. |
| **Cable USB no conecta** | Depuración USB desactivada o cable solo de carga | Activa *Depuración USB* en Opciones de desarrollador, usa un cable de datos y acepta el diálogo *"¿Permitir depuración USB?"* en tu teléfono. |
| **Aparece "PIN REQ." en rojo** | El servidor de PC tiene PIN activado | Ve a **Conexión** en Android, escribe el PIN configurado en el PC y pulsa **Guardar / Conectar**. |
| **No se muestra temperatura del CPU** | Windows bloquea lectura directa del sensor CPU | Abre **HWiNFO64** (Shared Memory) o **LibreHardwareMonitor** (Web Server) en segundo plano en tu PC. |
| **OBS Studio no conecta** | WebSocket v5 desactivado o contraseña incorrecta | En OBS ve a *Herramientas → Configuración del servidor WebSocket*, habilítalo en puerto `4455` y verifica la contraseña. |
| **TikTok LIVE Studio no responde** | TikTok LIVE Studio está cerrado | Abre TikTok LIVE Studio en tu PC y pulsa refrescar; Stream Dock Pro detectará el puerto automáticamente. |
| **Spotify no cambia de volumen** | Spotify aún no ha reproducido audio en la sesión | Reproduce una canción 1 segundo en la app de escritorio de Spotify para que Windows registre su sesión de audio en CoreAudio. |

---

*Manual generado para **Stream Dock Pro v2.1.0** — Windows (.NET 8 + Rust) & Android (Jetpack Compose).*
