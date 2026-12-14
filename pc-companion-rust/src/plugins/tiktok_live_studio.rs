use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashSet;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{OnceLock, RwLock};
use std::time::{Duration, Instant};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::sync::Mutex as AsyncMutex;
use tokio::time::timeout;
use tracing::{info, warn};

const FALLBACK_PORTS: [u16; 7] = [28189, 39728, 34246, 42205, 38534, 40825, 40622];
const SUBPROTOCOL: &str = "streamdeck_ttls_v1";
const EVENT_JOIN_ROOM: &str = "stream_deck/join_room";
const EVENT_SYNC_SETTINGS: &str = "stream_deck/sync_settings";
const EVENT_ACTION_EMIT: &str = "stream_deck/action_emit";
const ACTION_RESULT_PREFIX: &str = "stream_deck/";
/// Engine.IO de TikTok LIVE Studio usa pingInterval=25s / pingTimeout=20s.
/// Si la sesión lleva más de 18s inactiva sin responder pings, reconectamos proactivamente en ~30ms
/// en lugar de esperar un timeout de 3s en un socket muerto.
const SESSION_MAX_IDLE: Duration = Duration::from_secs(18);

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokSource {
    pub label: String,
    pub value: String,
    pub visible: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokScene {
    pub name: String,
    pub sources: Vec<TikTokSource>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TikTokStudioState {
    pub running: bool,
    pub connected: bool,
    pub endpoint: Option<String>,
    pub active_scene: Option<String>,
    pub audio_muted: bool,
    pub mic_muted: bool,
    pub recording: bool,
    /// 0 = offline, 1 = paused, 2 = live
    pub stream_status: i32,
    pub scenes: Vec<TikTokScene>,
    pub error: Option<String>,
}

impl TikTokStudioState {
    pub fn disconnected(running: bool, error: Option<String>) -> Self {
        Self {
            running,
            connected: false,
            endpoint: None,
            active_scene: None,
            audio_muted: false,
            mic_muted: false,
            recording: false,
            stream_status: 0,
            scenes: Vec::new(),
            error,
        }
    }
}

struct PersistentTikTokSession {
    port: u16,
    stream: TcpStream,
    last_activity: Instant,
}

static TIKTOK_SESSION: OnceLock<AsyncMutex<Option<PersistentTikTokSession>>> = OnceLock::new();
static LAST_WORKING_PORT: RwLock<Option<u16>> = RwLock::new(None);
static LAST_KNOWN_SCENES: RwLock<Vec<TikTokScene>> = RwLock::new(Vec::new());
static LAST_ACTIVE_SCENE: RwLock<Option<String>> = RwLock::new(None);
static NEXT_CTX_ID: AtomicU64 = AtomicU64::new(1);

fn session_lock() -> &'static AsyncMutex<Option<PersistentTikTokSession>> {
    TIKTOK_SESSION.get_or_init(|| AsyncMutex::new(None))
}

fn next_context_id() -> String {
    let n = NEXT_CTX_ID.fetch_add(1, Ordering::Relaxed);
    let ts = chrono::Utc::now().timestamp_millis();
    format!("sdp_{ts}_{n}")
}

pub struct TikTokLiveStudioPlugin;

impl TikTokLiveStudioPlugin {
    /// Consulta el estado completo actual de TikTok LIVE Studio (escenas, fuentes, mute, live/grabación).
    pub async fn get_state() -> TikTokStudioState {
        let mut guard = session_lock().lock().await;

        // Descartar sesión inactiva antes de que Engine.IO cierre por falta de pong
        if let Some(sess) = guard.as_ref() {
            if sess.last_activity.elapsed() > SESSION_MAX_IDLE {
                *guard = None;
            }
        }

        // Intentar usar sesión existente primero
        if let Some(sess) = guard.as_mut() {
            let port = sess.port;
            match Self::request_sync_settings(&mut sess.stream, port).await {
                Ok(state) => {
                    sess.last_activity = Instant::now();
                    Self::cache_state(&state);
                    return state;
                }
                Err(err) => {
                    warn!("TikTok LIVE Studio session error during sync_settings ({err}); reconnecting...");
                    *guard = None;
                }
            }
        }

        // Descubrir y conectar
        let (running, ports) = Self::discover_runtime_ports().await;
        match Self::connect_best_port(&ports).await {
            Ok(mut new_sess) => {
                let port = new_sess.port;
                match Self::request_sync_settings(&mut new_sess.stream, port).await {
                    Ok(state) => {
                        new_sess.last_activity = Instant::now();
                        Self::cache_state(&state);
                        *guard = Some(new_sess);
                        state
                    }
                    Err(err) => TikTokStudioState::disconnected(
                        true,
                        Some(format!("Conectado a TikTok LIVE Studio pero falló sync_settings: {err}")),
                    ),
                }
            }
            Err(err) => {
                let msg = if running {
                    format!("TikTok LIVE Studio está abierto pero no respondió en el canal Stream Deck ({err})")
                } else {
                    "TikTok LIVE Studio no está ejecutándose. Ábrelo en tu PC y vuelve a sincronizar.".to_string()
                };
                TikTokStudioState::disconnected(running, Some(msg))
            }
        }
    }

    /// Ejecuta una acción nativa en TikTok LIVE Studio vía Socket.IO (`streamdeck_ttls_v1`).
    pub async fn execute_action(action_value: &str) -> Result<(), String> {
        let raw = action_value.trim();
        if raw.is_empty() {
            return Err("Acción de TikTok LIVE Studio vacía".to_string());
        }

        let (action_id, mut settings) = Self::resolve_action_mapping(raw);
        info!(
            "TikTok LIVE Studio: Executing '{}' -> action='{}' settings={}",
            raw, action_id, settings
        );

        // Si es SOURCE_TOGGLE y el valor recibido es el label visible en lugar del ID interno,
        // intentamos resolverlo contra las escenas conocidas o una consulta rápida de estado.
        if action_id == "com.tiktok.livestudio.source" {
            let scene_name = settings
                .get("scene")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();
            let source_key = settings
                .get("source")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();

            if let Some(resolved_id) = Self::resolve_source_id_from_cache(&scene_name, &source_key) {
                settings["source"] = Value::String(resolved_id);
            } else {
                let state = Self::get_state().await;
                if state.connected {
                    if let Some(resolved_id) = Self::resolve_source_id(&state.scenes, &scene_name, &source_key) {
                        settings["source"] = Value::String(resolved_id);
                    }
                }
            }
        }

        let mut guard = session_lock().lock().await;

        // Descartar sesión inactiva antes de que Engine.IO expire por ping/pong
        if let Some(sess) = guard.as_ref() {
            if sess.last_activity.elapsed() > SESSION_MAX_IDLE {
                *guard = None;
            }
        }

        // Intentar con la sesión persistente actual
        if let Some(sess) = guard.as_mut() {
            let port = sess.port;
            match Self::emit_action_on_stream(&mut sess.stream, port, &action_id, &settings).await {
                Ok(()) => {
                    sess.last_activity = Instant::now();
                    return Ok(());
                }
                Err(first_err) => {
                    // Si TikTok LIVE Studio rechazó explícitamente con code != 0, no reintentar
                    if first_err.starts_with("ACTION_REJECTED:") {
                        sess.last_activity = Instant::now();
                        return Err(first_err);
                    }
                    warn!("TikTok LIVE Studio persistent session failed ({first_err}); reconnecting once...");
                    *guard = None;
                }
            }
        }

        // Reconectar y ejecutar
        let (_running, ports) = Self::discover_runtime_ports().await;
        let mut new_sess = Self::connect_best_port(&ports).await?;
        let port = new_sess.port;
        let result = Self::emit_action_on_stream(&mut new_sess.stream, port, &action_id, &settings).await;
        if result.is_ok() || result.as_ref().err().is_some_and(|e| e.starts_with("ACTION_REJECTED:")) {
            new_sess.last_activity = Instant::now();
            *guard = Some(new_sess);
        }
        result
    }

    fn cache_state(state: &TikTokStudioState) {
        if let Ok(mut guard) = LAST_KNOWN_SCENES.write() {
            *guard = state.scenes.clone();
        }
        if let Ok(mut guard) = LAST_ACTIVE_SCENE.write() {
            *guard = state.active_scene.clone();
        }
    }

    fn is_already_active_scene(scene_name: &str) -> bool {
        if let Ok(guard) = LAST_ACTIVE_SCENE.read() {
            if let Some(ref active) = *guard {
                return active.eq_ignore_ascii_case(scene_name.trim());
            }
        }
        false
    }

    fn resolve_source_id_from_cache(scene_name: &str, source_key: &str) -> Option<String> {
        let guard = LAST_KNOWN_SCENES.read().ok()?;
        Self::resolve_source_id(&guard, scene_name, source_key)
    }

    fn resolve_source_id(scenes: &[TikTokScene], scene_name: &str, source_key: &str) -> Option<String> {
        let scene = scenes
            .iter()
            .find(|s| s.name.eq_ignore_ascii_case(scene_name))
            .or_else(|| scenes.iter().find(|s| s.name == scene_name))?;

        // 1. Coincidencia exacta por internal ID (`value`)
        if let Some(src) = scene.sources.iter().find(|s| s.value == source_key) {
            return Some(src.value.clone());
        }
        // 2. Coincidencia por nombre visible (`label`)
        if let Some(src) = scene
            .sources
            .iter()
            .find(|s| s.label.eq_ignore_ascii_case(source_key))
        {
            return Some(src.value.clone());
        }
        None
    }

    /// Mapea el `action_value` de StreamDock Pro al `action_id` y `settings` de TikTok LIVE Studio.
    pub fn resolve_action_mapping(raw: &str) -> (String, Value) {
        let trimmed = raw.trim();

        if let Some(raw_id) = trimmed.strip_prefix("RAW:") {
            return (raw_id.trim().to_string(), json!({}));
        }

        if let Some(rest) = trimmed.strip_prefix("SOURCE_TOGGLE:") {
            let mut parts = rest.split('|');
            let scene = parts.next().unwrap_or("").trim();
            let source = parts.next().unwrap_or("").trim();
            return (
                "com.tiktok.livestudio.source".to_string(),
                json!({ "scene": scene, "source": source }),
            );
        }

        if let Some(scene_name) = trimmed.strip_prefix("SCENE:") {
            return (
                "com.tiktok.livestudio.scene".to_string(),
                json!({ "scene": scene_name.trim() }),
            );
        }

        let upper = trimmed.to_ascii_uppercase();
        match upper.as_str() {
            "LIVE_START_END" | "START_LIVE" | "STOP_LIVE" | "TOGGLE_LIVE" | "START_STREAM" => {
                ("com.tiktok.livestudio.livestartend".to_string(), json!({}))
            }
            "LIVE_PAUSE_RESUME" | "LIVE_PAUSE" | "PAUSE_LIVE" => {
                ("com.tiktok.livestudio.livepauseresume".to_string(), json!({}))
            }
            "TOGGLE_RECORD" | "START_RECORD" | "STOP_RECORD" | "RECORDING" => {
                ("com.tiktok.livestudio.recording".to_string(), json!({}))
            }
            "TOGGLE_MIC" | "MUTE_MIC" | "MIC" => {
                ("com.tiktok.livestudio.mic".to_string(), json!({}))
            }
            "TOGGLE_AUDIO" | "MUTE_AUDIO" | "AUDIO" => {
                ("com.tiktok.livestudio.audio".to_string(), json!({}))
            }
            "HIGHLIGHT" => ("com.tiktok.livestudio.highlight".to_string(), json!({})),
            "RECORDING_GALLERY" => ("com.tiktok.livestudio.recordinggallery".to_string(), json!({})),
            "CO_HOST" | "COHOST" => ("com.tiktok.livestudio.cohost".to_string(), json!({})),
            "MULTI_GUEST" | "MULTIGUEST" => ("com.tiktok.livestudio.multiguest".to_string(), json!({})),
            "TREASURE_BOX" | "TREASUREBOX" => ("com.tiktok.livestudio.treasurebox".to_string(), json!({})),
            "GOODY_BAG" | "GOODYBAG" => ("com.tiktok.livestudio.goodybag".to_string(), json!({})),
            "LIVE_GOAL" | "LIVEGOAL" => ("com.tiktok.livestudio.livegoal".to_string(), json!({})),
            "VOTE" => ("com.tiktok.livestudio.vote".to_string(), json!({})),
            "SAY_HI" | "SAYHI" => ("com.tiktok.livestudio.sayhi".to_string(), json!({})),
            "GUESS_GAME" | "GUESSGAME" => ("com.tiktok.livestudio.guessgame".to_string(), json!({})),
            "PLAY_TOGETHER" | "PLAYTOGETHER" => ("com.tiktok.livestudio.playtogether".to_string(), json!({})),
            "TEAM" => ("com.tiktok.livestudio.team".to_string(), json!({})),
            "GAME_REWARDS" | "GAMEPAD" => ("com.tiktok.livestudio.gamepad".to_string(), json!({})),
            "PROMOTE" => ("com.tiktok.livestudio.promote".to_string(), json!({})),
            "VIEWER_WISHES" | "VIEWERWISHES" => ("com.tiktok.livestudio.viewerwishes".to_string(), json!({})),
            "SOUND_EFFECT" | "SOUNDEFFECT" => ("com.tiktok.livestudio.soundeffect".to_string(), json!({})),
            "AUDIO_FILTER" | "AUDIOFILTER" => ("com.tiktok.livestudio.audiofilter".to_string(), json!({})),
            "CAMERA_EFFECTS" | "CAMERAEFFECTS" => ("com.tiktok.livestudio.cameraeffects".to_string(), json!({})),
            "FILTER" => ("com.tiktok.livestudio.filter".to_string(), json!({})),
            "EQUALIZER" => ("com.tiktok.livestudio.equalizer".to_string(), json!({})),
            "REVERBERATION" => ("com.tiktok.livestudio.reverberation".to_string(), json!({})),
            "VIBE" => ("com.tiktok.livestudio.vibe".to_string(), json!({})),
            _ => (
                "com.tiktok.livestudio.scene".to_string(),
                json!({ "scene": trimmed }),
            ),
        }
    }

    async fn discover_runtime_ports() -> (bool, Vec<u16>) {
        let mut ordered = Vec::new();
        let mut seen = HashSet::new();

        // 1. Último puerto funcional conocido (reconexión instantánea)
        if let Ok(guard) = LAST_WORKING_PORT.read() {
            if let Some(p) = *guard {
                if seen.insert(p) {
                    ordered.push(p);
                }
            }
        }

        // 2. Descubrimiento en vivo de puertos TCP escuchando por el proceso "TikTok LIVE Studio"
        let (running, discovered_ports) = tokio::task::spawn_blocking(Self::discover_windows_studio_ports)
            .await
            .unwrap_or((false, Vec::new()));

        for p in discovered_ports {
            if seen.insert(p) {
                ordered.push(p);
            }
        }

        // 3. Puertos fallback conocidos del plugin oficial
        for &p in &FALLBACK_PORTS {
            if seen.insert(p) {
                ordered.push(p);
            }
        }

        (running, ordered)
    }

    #[cfg(target_os = "windows")]
    fn discover_windows_studio_ports() -> (bool, Vec<u16>) {
        use std::os::windows::process::CommandExt;
        use std::process::Command;

        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        let ps_script = r#"
$ErrorActionPreference = 'SilentlyContinue'
$procs = @(Get-Process | Where-Object { $_.ProcessName -eq 'TikTok LIVE Studio' -or $_.ProcessName -like '*TikTok*LIVE*Studio*' })
$pids = @($procs | ForEach-Object { $_.Id })
$ports = @()
if ($pids.Count -gt 0) {
  $ports = @(Get-NetTCPConnection -State Listen | Where-Object { $pids -contains $_.OwningProcess } | Select-Object -ExpandProperty LocalPort -Unique | Sort-Object)
}
[pscustomobject]@{ running = ($pids.Count -gt 0); ports = $ports } | ConvertTo-Json -Compress
"#;

        let output = Command::new("powershell.exe")
            .args(["-NoProfile", "-NonInteractive", "-Command", ps_script])
            .creation_flags(CREATE_NO_WINDOW)
            .output();

        if let Ok(out) = output {
            if out.status.success() {
                let text = String::from_utf8_lossy(&out.stdout);
                if let Ok(val) = serde_json::from_str::<Value>(text.trim()) {
                    let running = val.get("running").and_then(|v| v.as_bool()).unwrap_or(false);
                    let mut ports = Vec::new();
                    if let Some(arr) = val.get("ports").and_then(|v| v.as_array()) {
                        for p in arr {
                            if let Some(num) = p.as_u64() {
                                if num > 0 && num <= 65535 {
                                    ports.push(num as u16);
                                }
                            }
                        }
                    } else if let Some(single) = val.get("ports").and_then(|v| v.as_u64()) {
                        if single > 0 && single <= 65535 {
                            ports.push(single as u16);
                        }
                    }
                    return (running, ports);
                }
            }
        }
        (false, Vec::new())
    }

    #[cfg(not(target_os = "windows"))]
    fn discover_windows_studio_ports() -> (bool, Vec<u16>) {
        (false, Vec::new())
    }

    async fn connect_best_port(ports: &[u16]) -> Result<PersistentTikTokSession, String> {
        let mut last_err = "No hay puertos candidatos".to_string();
        for &port in ports {
            match Self::connect_socket_io(port).await {
                Ok(stream) => {
                    if let Ok(mut guard) = LAST_WORKING_PORT.write() {
                        *guard = Some(port);
                    }
                    info!("✓ TikTok LIVE Studio Socket.IO session established (127.0.0.1:{port})");
                    return Ok(PersistentTikTokSession {
                        port,
                        stream,
                        last_activity: Instant::now(),
                    });
                }
                Err(err) => {
                    last_err = format!("puerto {port}: {err}");
                }
            }
        }
        Err(last_err)
    }

    async fn connect_socket_io(port: u16) -> Result<TcpStream, String> {
        let addr = format!("127.0.0.1:{port}");
        let mut stream = timeout(Duration::from_millis(600), TcpStream::connect(&addr))
            .await
            .map_err(|_| "timeout TCP".to_string())?
            .map_err(|e| format!("TCP rechazado: {e}"))?;
        let _ = stream.set_nodelay(true);

        let req = format!(
            "GET /socket.io/?EIO=4&transport=websocket HTTP/1.1\r\n\
             Host: {addr}\r\n\
             Upgrade: websocket\r\n\
             Connection: Upgrade\r\n\
             Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\
             Sec-WebSocket-Version: 13\r\n\
             Sec-WebSocket-Protocol: {SUBPROTOCOL}\r\n\r\n"
        );
        stream
            .write_all(req.as_bytes())
            .await
            .map_err(|e| format!("error escribiendo upgrade HTTP: {e}"))?;

        let mut header_buf = Vec::new();
        let mut byte = [0u8; 1];
        while !header_buf.ends_with(b"\r\n\r\n") {
            let n = timeout(Duration::from_millis(1200), stream.read(&mut byte))
                .await
                .map_err(|_| "timeout en handshake HTTP".to_string())?
                .map_err(|e| e.to_string())?;
            if n == 0 {
                return Err("conexión cerrada durante handshake HTTP".to_string());
            }
            header_buf.push(byte[0]);
            if header_buf.len() > 8192 {
                return Err("respuesta HTTP demasiado grande".to_string());
            }
        }

        let header_str = String::from_utf8_lossy(&header_buf);
        let first_line = header_str.lines().next().unwrap_or("");
        if !first_line.contains("101") {
            return Err(format!("upgrade rechazado ({first_line})"));
        }

        // 1. Esperar Engine.IO OPEN ('0{...}')
        let deadline = Instant::now() + Duration::from_millis(2500);
        let mut got_eio_open = false;
        while Instant::now() < deadline {
            let remaining = deadline.saturating_duration_since(Instant::now());
            let text = Self::read_ws_text_frame(&mut stream, remaining).await?;
            if text.starts_with('0') {
                got_eio_open = true;
                break;
            } else if text == "2" {
                Self::write_ws_frame(&mut stream, 0x01, b"3").await?;
            }
        }
        if !got_eio_open {
            return Err("no se recibió paquete Engine.IO OPEN".to_string());
        }

        // 2. Enviar Socket.IO CONNECT para namespace '/' ('40')
        Self::write_ws_frame(&mut stream, 0x01, b"40").await?;

        // 3. Esperar Socket.IO CONNECT ACK ('40{...}')
        let mut got_sio_connect = false;
        while Instant::now() < deadline {
            let remaining = deadline.saturating_duration_since(Instant::now());
            let text = Self::read_ws_text_frame(&mut stream, remaining).await?;
            if text.starts_with("40") {
                got_sio_connect = true;
                break;
            } else if text == "2" {
                Self::write_ws_frame(&mut stream, 0x01, b"3").await?;
            } else if text.starts_with("44") {
                return Err(format!("Socket.IO CONNECT rechazado: {text}"));
            }
        }
        if !got_sio_connect {
            return Err("no se recibió Socket.IO CONNECT ACK".to_string());
        }

        // 4. Emitir stream_deck/join_room UNA sola vez por conexión y esperar confirmación
        //    (Sin esperar este ACK, TikTok LIVE Studio descarta action_emit enviados de inmediato).
        let join_pkt = format!("42{}", json!([EVENT_JOIN_ROOM]));
        Self::write_ws_frame(&mut stream, 0x01, join_pkt.as_bytes()).await?;

        let join_deadline = Instant::now() + Duration::from_millis(2000);
        let mut got_join_ack = false;
        while Instant::now() < join_deadline {
            let remaining = join_deadline.saturating_duration_since(Instant::now());
            let text = Self::read_ws_text_frame(&mut stream, remaining).await?;
            if text == "2" {
                Self::write_ws_frame(&mut stream, 0x01, b"3").await?;
                continue;
            }
            if text == "1" || text.starts_with("41") {
                return Err("TikTok LIVE Studio cerró la sesión tras join_room".to_string());
            }
            if let Some((event_name, payload_opt)) = Self::parse_socketio_event(&text) {
                if event_name == EVENT_JOIN_ROOM {
                    got_join_ack = true;
                    break;
                }
                if event_name == EVENT_SYNC_SETTINGS {
                    if let Some(payload) = payload_opt {
                        if let Ok(st) = Self::parse_sync_settings_payload(&payload, port) {
                            Self::cache_state(&st);
                        }
                    }
                    got_join_ack = true;
                    break;
                }
            }
        }
        if !got_join_ack {
            return Err("no se recibió ACK de stream_deck/join_room".to_string());
        }

        Ok(stream)
    }

    async fn request_sync_settings(
        stream: &mut TcpStream,
        port: u16,
    ) -> Result<TikTokStudioState, String> {
        let sync_pkt = format!("42{}", json!([EVENT_SYNC_SETTINGS]));
        Self::write_ws_frame(stream, 0x01, sync_pkt.as_bytes()).await?;

        let deadline = Instant::now() + Duration::from_secs(3);
        while Instant::now() < deadline {
            let remaining = deadline.saturating_duration_since(Instant::now());
            let text = Self::read_ws_text_frame(stream, remaining).await?;
            if text == "2" {
                Self::write_ws_frame(stream, 0x01, b"3").await?;
                continue;
            }
            if text == "1" || text.starts_with("41") {
                return Err("TikTok LIVE Studio cerró la sesión Socket.IO".to_string());
            }
            if let Some((event_name, payload_opt)) = Self::parse_socketio_event(&text) {
                if event_name == EVENT_SYNC_SETTINGS {
                    let payload = payload_opt
                        .ok_or_else(|| "sync_settings llegó sin payload".to_string())?;
                    return Self::parse_sync_settings_payload(&payload, port);
                }
            }
        }
        Err("timeout esperando stream_deck/sync_settings".to_string())
    }

    async fn emit_action_on_stream(
        stream: &mut TcpStream,
        port: u16,
        action_id: &str,
        settings: &Value,
    ) -> Result<(), String> {
        let context = next_context_id();
        let expected_event = format!("{ACTION_RESULT_PREFIX}{context}");

        let envelope_str = json!({
            "action": action_id,
            "context": context,
            "payload": {
                "settings": settings
            }
        })
        .to_string();

        let emit_pkt = format!("42{}", json!([EVENT_ACTION_EMIT, envelope_str]));
        Self::write_ws_frame(stream, 0x01, emit_pkt.as_bytes()).await?;

        let deadline = Instant::now() + Duration::from_secs(3);
        while Instant::now() < deadline {
            let remaining = deadline.saturating_duration_since(Instant::now());
            let text = Self::read_ws_text_frame(stream, remaining).await?;
            if text == "2" {
                Self::write_ws_frame(stream, 0x01, b"3").await?;
                continue;
            }
            if text == "1" || text.starts_with("41") {
                return Err("TikTok LIVE Studio cerró la sesión Socket.IO".to_string());
            }
            if let Some((event_name, payload_opt)) = Self::parse_socketio_event(&text) {
                if event_name == EVENT_SYNC_SETTINGS {
                    if let Some(payload) = payload_opt {
                        if let Ok(st) = Self::parse_sync_settings_payload(&payload, port) {
                            Self::cache_state(&st);
                        }
                    }
                    continue;
                }
                if event_name == expected_event {
                    let code = Self::extract_result_code(payload_opt.as_ref());
                    return match code {
                        Some(0) => {
                            if action_id == "com.tiktok.livestudio.scene" {
                                if let Some(sc) = settings.get("scene").and_then(|v| v.as_str()) {
                                    if let Ok(mut guard) = LAST_ACTIVE_SCENE.write() {
                                        *guard = Some(sc.to_string());
                                    }
                                }
                            }
                            Ok(())
                        }
                        Some(-1)
                            if action_id == "com.tiktok.livestudio.scene"
                                && settings
                                    .get("scene")
                                    .and_then(|v| v.as_str())
                                    .is_some_and(Self::is_already_active_scene) =>
                        {
                            // TikTok LIVE Studio devuelve code=-1 cuando la escena solicitada ya es la activa.
                            Ok(())
                        }
                        Some(other) => Err(format!(
                            "ACTION_REJECTED: TikTok LIVE Studio rechazó '{action_id}' (code={other}; verifica el estado actual del LIVE)"
                        )),
                        None => Err(format!(
                            "ACTION_REJECTED: Respuesta inesperada de TikTok LIVE Studio para '{action_id}'"
                        )),
                    };
                }
            }
        }

        Err(format!("Timeout esperando respuesta de TikTok LIVE Studio para '{action_id}'"))
    }

    pub fn parse_socketio_event(packet: &str) -> Option<(String, Option<Value>)> {
        let rest = packet.strip_prefix("42")?;
        let json_start = rest.find('[')?;
        let arr: Value = serde_json::from_str(&rest[json_start..]).ok()?;
        let items = arr.as_array()?;
        let event_name = items.first()?.as_str()?.to_string();
        let data = items.get(1).cloned();
        Some((event_name, data))
    }

    pub fn parse_sync_settings_payload(payload: &Value, port: u16) -> Result<TikTokStudioState, String> {
        let obj: Value = match payload {
            Value::String(s) => serde_json::from_str(s)
                .map_err(|e| format!("JSON inválido en sync_settings: {e}"))?,
            other => other.clone(),
        };

        let audio_muted = obj.get("audio_mute").and_then(|v| v.as_bool()).unwrap_or(false);
        let mic_muted = obj.get("mic_mute").and_then(|v| v.as_bool()).unwrap_or(false);
        let active_scene = obj
            .get("scene")
            .and_then(|v| v.as_str())
            .filter(|s| !s.is_empty())
            .map(|s| s.to_string());
        let recording = obj.get("recording").and_then(|v| v.as_bool()).unwrap_or(false);
        let stream_status = obj
            .get("stream_status")
            .and_then(|v| v.as_i64())
            .unwrap_or(0) as i32;

        let mut scenes = Vec::new();
        if let Some(scene_list) = obj.get("scene_list").and_then(|v| v.as_array()) {
            for scene_val in scene_list {
                let name = scene_val
                    .get("name")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .to_string();
                if name.is_empty() {
                    continue;
                }

                let mut visible_ids: HashSet<String> = HashSet::new();
                if let Some(vis_arr) = scene_val.get("visible_sources").and_then(|v| v.as_array()) {
                    for v in vis_arr {
                        if let Some(id) = v.get("value").and_then(|x| x.as_str()) {
                            visible_ids.insert(id.to_string());
                        }
                    }
                }

                let mut sources = Vec::new();
                if let Some(src_arr) = scene_val.get("sources").and_then(|v| v.as_array()) {
                    for s in src_arr {
                        let label = s
                            .get("label")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .to_string();
                        let value = s
                            .get("value")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .to_string();
                        if !label.is_empty() && !value.is_empty() {
                            let visible = visible_ids.contains(&value);
                            sources.push(TikTokSource {
                                label,
                                value,
                                visible,
                            });
                        }
                    }
                }

                scenes.push(TikTokScene { name, sources });
            }
        }

        Ok(TikTokStudioState {
            running: true,
            connected: true,
            endpoint: Some(format!("ws://127.0.0.1:{port}")),
            active_scene,
            audio_muted,
            mic_muted,
            recording,
            stream_status,
            scenes,
            error: None,
        })
    }

    fn extract_result_code(payload: Option<&Value>) -> Option<i64> {
        let val = payload?;
        match val {
            Value::String(s) => serde_json::from_str::<Value>(s)
                .ok()?
                .get("code")
                .and_then(|v| v.as_i64()),
            Value::Object(map) => map.get("code").and_then(|v| v.as_i64()),
            _ => None,
        }
    }

    async fn write_ws_frame(stream: &mut TcpStream, opcode: u8, bytes: &[u8]) -> Result<(), String> {
        let len = bytes.len();
        let mask_key: [u8; 4] = [0x4A, 0x91, 0xC3, 0x27];
        let mut frame = Vec::with_capacity(len + 14);
        frame.push(0x80 | (opcode & 0x0F));

        if len <= 125 {
            frame.push(0x80 | (len as u8));
        } else if len <= 65535 {
            frame.push(0x80 | 126);
            frame.extend_from_slice(&(len as u16).to_be_bytes());
        } else {
            frame.push(0x80 | 127);
            frame.extend_from_slice(&(len as u64).to_be_bytes());
        }

        frame.extend_from_slice(&mask_key);
        for (i, &b) in bytes.iter().enumerate() {
            frame.push(b ^ mask_key[i % 4]);
        }

        stream
            .write_all(&frame)
            .await
            .map_err(|e| format!("error enviando trama WS: {e}"))
    }

    async fn read_ws_text_frame(stream: &mut TcpStream, read_timeout: Duration) -> Result<String, String> {
        let mut message_buf = Vec::new();
        let mut collecting_text = false;
        let deadline = Instant::now() + read_timeout;

        loop {
            let remaining = deadline.saturating_duration_since(Instant::now());
            if remaining.is_zero() {
                return Err("timeout leyendo trama WS".to_string());
            }

            let mut header = [0u8; 2];
            timeout(remaining, stream.read_exact(&mut header))
                .await
                .map_err(|_| "timeout leyendo cabecera WS".to_string())?
                .map_err(|e| format!("conexión cerrada: {e}"))?;

            let fin = (header[0] & 0x80) != 0;
            let opcode = header[0] & 0x0F;
            let masked = (header[1] & 0x80) != 0;
            let mut payload_len = (header[1] & 0x7F) as usize;

            if payload_len == 126 {
                let mut ext = [0u8; 2];
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut ext))
                    .await
                    .map_err(|_| "timeout leyendo longitud WS".to_string())?
                    .map_err(|e| e.to_string())?;
                payload_len = u16::from_be_bytes(ext) as usize;
            } else if payload_len == 127 {
                let mut ext = [0u8; 8];
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut ext))
                    .await
                    .map_err(|_| "timeout leyendo longitud extendida WS".to_string())?
                    .map_err(|e| e.to_string())?;
                payload_len = u64::from_be_bytes(ext) as usize;
            }

            let mut mask_key = [0u8; 4];
            if masked {
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut mask_key))
                    .await
                    .map_err(|_| "timeout leyendo máscara WS".to_string())?
                    .map_err(|e| e.to_string())?;
            }

            let mut payload = vec![0u8; payload_len];
            if payload_len > 0 {
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut payload))
                    .await
                    .map_err(|_| "timeout leyendo payload WS".to_string())?
                    .map_err(|e| e.to_string())?;
            }

            if masked {
                for (i, b) in payload.iter_mut().enumerate() {
                    *b ^= mask_key[i % 4];
                }
            }

            match opcode {
                0x08 => {
                    return Err("TikTok LIVE Studio cerró el WebSocket".to_string());
                }
                0x09 => {
                    let _ = Self::write_ws_frame(stream, 0x0A, &payload).await;
                }
                0x0A => {}
                0x01 => {
                    message_buf.clear();
                    message_buf.extend_from_slice(&payload);
                    if fin {
                        return String::from_utf8(message_buf).map_err(|e| e.to_string());
                    }
                    collecting_text = true;
                }
                0x00 if collecting_text => {
                    message_buf.extend_from_slice(&payload);
                    if fin {
                        return String::from_utf8(message_buf).map_err(|e| e.to_string());
                    }
                }
                _ => {}
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_socketio_event_packets() {
        let pkt = r#"42["stream_deck/sync_settings","{\"scene\":\"Main\",\"audio_mute\":true}"]"#;
        let (event, data) = TikTokLiveStudioPlugin::parse_socketio_event(pkt).expect("event");
        assert_eq!(event, "stream_deck/sync_settings");
        assert!(data.is_some());
    }

    #[test]
    fn parses_sync_settings_json_string() {
        let raw = Value::String(
            r#"{
                "audio_mute": true,
                "mic_mute": false,
                "scene": "Gameplay",
                "recording": true,
                "stream_status": 2,
                "scene_list": [
                    {
                        "name": "Gameplay",
                        "sources": [
                            {"label": "Camara", "value": "src-1"},
                            {"label": "Overlay", "value": "src-2"}
                        ],
                        "visible_sources": [
                            {"label": "Camara", "value": "src-1"}
                        ]
                    }
                ]
            }"#
            .to_string(),
        );

        let state = TikTokLiveStudioPlugin::parse_sync_settings_payload(&raw, 28189).expect("parsed");
        assert!(state.connected);
        assert_eq!(state.active_scene.as_deref(), Some("Gameplay"));
        assert!(state.audio_muted);
        assert!(!state.mic_muted);
        assert!(state.recording);
        assert_eq!(state.stream_status, 2);
        assert_eq!(state.scenes.len(), 1);
        assert_eq!(state.scenes[0].sources.len(), 2);
        assert!(state.scenes[0].sources[0].visible);
        assert!(!state.scenes[0].sources[1].visible);
    }

    #[test]
    fn maps_actions_correctly() {
        let (id, settings) = TikTokLiveStudioPlugin::resolve_action_mapping("SCENE:Just Chatting");
        assert_eq!(id, "com.tiktok.livestudio.scene");
        assert_eq!(settings["scene"], "Just Chatting");

        let (id, settings) =
            TikTokLiveStudioPlugin::resolve_action_mapping("SOURCE_TOGGLE:Main|src-42|Camara");
        assert_eq!(id, "com.tiktok.livestudio.source");
        assert_eq!(settings["scene"], "Main");
        assert_eq!(settings["source"], "src-42");

        let (id, _) = TikTokLiveStudioPlugin::resolve_action_mapping("TOGGLE_MIC");
        assert_eq!(id, "com.tiktok.livestudio.mic");

        let (id, _) = TikTokLiveStudioPlugin::resolve_action_mapping("LIVE_START_END");
        assert_eq!(id, "com.tiktok.livestudio.livestartend");

        let (id, _) = TikTokLiveStudioPlugin::resolve_action_mapping("CO_HOST");
        assert_eq!(id, "com.tiktok.livestudio.cohost");
    }
}
