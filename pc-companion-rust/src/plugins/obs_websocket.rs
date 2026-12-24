use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs;
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{OnceLock, RwLock};
use std::time::{Duration, Instant};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::sync::Mutex as AsyncMutex;
use tokio::time::timeout;
use tracing::{info, warn};

use crate::plugins::se_live::SeLivePlugin;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ObsConfig {
    pub host: String,
    pub port: u16,
    pub password: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ObsLiveStatus {
    pub connected: bool,
    pub streaming: bool,
    pub recording: bool,
    pub recording_paused: bool,
    pub stream_timecode: String,
    pub record_timecode: String,
    pub current_scene: String,
    pub active_fps: f64,
    #[serde(default)]
    pub se_live_detected: bool,
    /// Canvas name (e.g. "Vertical") -> active scene name (e.g. "Gameplay 1")
    #[serde(default)]
    pub canvas_scenes: HashMap<String, String>,
    /// "Canvas|Scene|Source" (SE.Live) or "Scene|Source" (OBS Main) -> visible
    #[serde(default)]
    pub source_visibility: HashMap<String, bool>,
    /// SE.Live Multi-Streaming target name -> enabled
    #[serde(default)]
    pub multistream_targets: HashMap<String, bool>,
}

impl Default for ObsConfig {
    fn default() -> Self {
        Self {
            host: "127.0.0.1".to_string(),
            port: 4455,
            password: String::new(),
        }
    }
}

struct PersistentObsSession {
    cfg: ObsConfig,
    stream: TcpStream,
}

static OBS_CONFIG: RwLock<Option<ObsConfig>> = RwLock::new(None);
static OBS_SESSION: OnceLock<AsyncMutex<Option<PersistentObsSession>>> = OnceLock::new();
static NEXT_REQ_ID: AtomicU64 = AtomicU64::new(1);

fn obs_session_lock() -> &'static AsyncMutex<Option<PersistentObsSession>> {
    OBS_SESSION.get_or_init(|| AsyncMutex::new(None))
}

fn next_request_id(prefix: &str) -> String {
    let n = NEXT_REQ_ID.fetch_add(1, Ordering::Relaxed);
    format!("{prefix}-{n}")
}

pub struct ObsWebsocketPlugin;

impl ObsWebsocketPlugin {
    fn settings_file_path() -> Option<PathBuf> {
        let local_app_data = std::env::var("LOCALAPPDATA").ok()?;
        let dir = PathBuf::from(local_app_data).join("StreamDockPro");
        let _ = fs::create_dir_all(&dir);
        Some(dir.join("obs_settings.json"))
    }

    fn load_from_disk() -> ObsConfig {
        if let Some(path) = Self::settings_file_path() {
            if let Ok(content) = fs::read_to_string(&path) {
                let clean = content.trim_start_matches('\u{feff}');
                if let Ok(mut cfg) = serde_json::from_str::<ObsConfig>(clean) {
                    cfg.password = crate::utils::secure_storage::unprotect_secret(&cfg.password);
                    return cfg;
                }
            }
        }

        // Fallback: leer directamente la configuración de obs-websocket de OBS Studio si existe
        if let Ok(appdata) = std::env::var("APPDATA") {
            let obs_cfg_path = PathBuf::from(appdata)
                .join("obs-studio")
                .join("plugin_config")
                .join("obs-websocket")
                .join("config.json");
            if let Ok(content) = fs::read_to_string(obs_cfg_path) {
                if let Ok(val) = serde_json::from_str::<Value>(&content) {
                    let port = val
                        .get("server_port")
                        .and_then(|v| v.as_u64())
                        .map(|p| p as u16)
                        .unwrap_or(4455);
                    let password = val
                        .get("server_password")
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .to_string();
                    return ObsConfig {
                        host: "127.0.0.1".to_string(),
                        port,
                        password,
                    };
                }
            }
        }

        ObsConfig::default()
    }

    pub fn set_config(host: String, port: u16, password: String) {
        let cfg = ObsConfig {
            host,
            port,
            password,
        };
        if let Some(path) = Self::settings_file_path() {
            let persisted = ObsConfig {
                host: cfg.host.clone(),
                port: cfg.port,
                password: crate::utils::secure_storage::protect_secret(&cfg.password),
            };
            if let Ok(json_str) = serde_json::to_string_pretty(&persisted) {
                let _ = crate::utils::secure_storage::write_atomic(&path, &json_str);
            }
        }
        if let Ok(mut guard) = OBS_CONFIG.write() {
            *guard = Some(cfg);
        }
        // Invalidate existing session asynchronously if config changed
        if let Ok(mut session_guard) = obs_session_lock().try_lock() {
            *session_guard = None;
        }
    }

    pub fn get_config() -> ObsConfig {
        if let Ok(guard) = OBS_CONFIG.read() {
            if let Some(ref cfg) = *guard {
                return cfg.clone();
            }
        }
        let disk_cfg = Self::load_from_disk();
        if let Ok(mut guard) = OBS_CONFIG.write() {
            *guard = Some(disk_cfg.clone());
        }
        disk_cfg
    }

    /// Ejecuta una petición OBS reutilizando la conexión TCP/WebSocket persistente.
    /// Si el socket existente falló (p. ej. OBS se reinició), reconecta una vez y reintenta.
    async fn execute_request_with_retry(
        request_type: &str,
        request_data: Option<Value>,
    ) -> Result<Value, String> {
        let cfg = Self::get_config();
        let mut guard = obs_session_lock().lock().await;

        // Reconectar si no hay sesión o cambió la configuración
        let needs_connect = match guard.as_ref() {
            Some(sess) => sess.cfg != cfg,
            None => true,
        };
        if needs_connect {
            let stream = Self::connect_and_identify(&cfg).await?;
            *guard = Some(PersistentObsSession {
                cfg: cfg.clone(),
                stream,
            });
        }

        let req_id = next_request_id(request_type);
        if let Some(sess) = guard.as_mut() {
            match Self::send_request(&mut sess.stream, request_type, &req_id, request_data.clone()).await {
                Ok(val) => return Ok(val),
                Err(first_err) => {
                    if let Some(obs_err) = first_err.strip_prefix("OBS_REJECTED:") {
                        return Err(obs_err.trim().to_string());
                    }
                    warn!("OBS persistent connection failed ({first_err}); reconnecting once...");
                    *guard = None;
                }
            }
        }

        // Reintento limpio con nueva conexión
        let mut new_stream = Self::connect_and_identify(&cfg).await?;
        let retry_id = next_request_id(request_type);
        let result = Self::send_request(&mut new_stream, request_type, &retry_id, request_data).await;
        match result {
            Ok(val) => {
                *guard = Some(PersistentObsSession {
                    cfg,
                    stream: new_stream,
                });
                Ok(val)
            }
            Err(err) => {
                if let Some(obs_err) = err.strip_prefix("OBS_REJECTED:") {
                    *guard = Some(PersistentObsSession {
                        cfg,
                        stream: new_stream,
                    });
                    Err(obs_err.trim().to_string())
                } else {
                    Err(err)
                }
            }
        }
    }

    pub async fn fetch_scenes_and_sources() -> Result<Vec<String>, String> {
        let mut items = Vec::new();

        // 1. GetSceneList
        let scene_resp = Self::execute_request_with_retry("GetSceneList", None).await?;
        let mut scene_names = Vec::new();
        if let Some(scenes) = scene_resp
            .pointer("/responseData/scenes")
            .and_then(|v| v.as_array())
        {
            for s in scenes.iter().rev() {
                if let Some(name) = s.get("sceneName").and_then(|v| v.as_str()) {
                    scene_names.push(name.to_string());
                    items.push(name.to_string());
                }
            }
        }

        // 2. GetSceneItemList for each scene (reusing the persistent connection)
        for scene_name in &scene_names {
            if let Ok(item_resp) = Self::execute_request_with_retry(
                "GetSceneItemList",
                Some(json!({ "sceneName": scene_name })),
            )
            .await
            {
                if let Some(scene_items) = item_resp
                    .pointer("/responseData/sceneItems")
                    .and_then(|v| v.as_array())
                {
                    for item in scene_items.iter().rev() {
                        if let Some(source_name) = item.get("sourceName").and_then(|v| v.as_str()) {
                            items.push(format!("SOURCE_TOGGLE:{scene_name}|{source_name}"));
                        }
                    }
                }
            }
        }

        // 3. StreamElements SE.Live custom canvases, scenes, sources & controls
        let se_items = tokio::task::spawn_blocking(SeLivePlugin::fetch_action_items)
            .await
            .unwrap_or_default();
        items.extend(se_items);

        // 4. Quick actions
        items.push("START_RECORD".to_string());
        items.push("PAUSE_RECORD".to_string());
        items.push("START_STREAM".to_string());
        items.push("SAVE_REPLAY".to_string());
        items.push("TOGGLE_MUTE".to_string());

        Ok(items)
    }

    /// Queries OBS live state (streaming, recording, timecodes, active scene, fps).
    /// Returns `None` quickly if OBS WebSocket is not reachable.
    pub async fn get_live_status() -> Option<ObsLiveStatus> {
        let stream_resp = Self::execute_request_with_retry("GetStreamStatus", None).await.ok()?;
        let streaming = stream_resp
            .pointer("/responseData/outputActive")
            .and_then(|v| v.as_bool())
            .unwrap_or(false);
        let stream_timecode = stream_resp
            .pointer("/responseData/outputTimecode")
            .and_then(|v| v.as_str())
            .unwrap_or("00:00:00")
            .split('.')
            .next()
            .unwrap_or("00:00:00")
            .to_string();

        let record_resp = Self::execute_request_with_retry("GetRecordStatus", None).await.ok();
        let recording = record_resp
            .as_ref()
            .and_then(|v| v.pointer("/responseData/outputActive"))
            .and_then(|v| v.as_bool())
            .unwrap_or(false);
        let recording_paused = record_resp
            .as_ref()
            .and_then(|v| v.pointer("/responseData/outputPaused"))
            .and_then(|v| v.as_bool())
            .unwrap_or(false);
        let record_timecode = record_resp
            .as_ref()
            .and_then(|v| v.pointer("/responseData/outputTimecode"))
            .and_then(|v| v.as_str())
            .unwrap_or("00:00:00")
            .split('.')
            .next()
            .unwrap_or("00:00:00")
            .to_string();

        let scene_resp = Self::execute_request_with_retry("GetCurrentProgramScene", None).await.ok();
        let current_scene = scene_resp
            .as_ref()
            .and_then(|v| v.pointer("/responseData/currentProgramSceneName"))
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();

        let stats_resp = Self::execute_request_with_retry("GetStats", None).await.ok();
        let active_fps = stats_resp
            .as_ref()
            .and_then(|v| v.pointer("/responseData/activeFps"))
            .and_then(|v| v.as_f64())
            .unwrap_or(0.0);

        // Collect OBS Main scene item visibility for current scene
        let mut main_source_visibility: HashMap<String, bool> = HashMap::new();
        if !current_scene.is_empty() {
            if let Ok(items_resp) = Self::execute_request_with_retry(
                "GetSceneItemList",
                Some(json!({ "sceneName": current_scene })),
            )
            .await
            {
                if let Some(arr) = items_resp
                    .pointer("/responseData/sceneItems")
                    .and_then(|v| v.as_array())
                {
                    for item in arr {
                        if let (Some(src), Some(en)) = (
                            item.get("sourceName").and_then(|v| v.as_str()),
                            item.get("sceneItemEnabled").and_then(|v| v.as_bool()),
                        ) {
                            main_source_visibility
                                .insert(format!("{current_scene}|{src}"), en);
                        }
                    }
                }
            }
        }

        // Probe SE.Live unique scene sources via GetSourceActive (reuses persistent WS, ~1-2ms)
        let (_, probes) = SeLivePlugin::get_scene_probe_sources();
        let mut obs_active_probes: HashMap<(String, String), bool> = HashMap::new();
        for (canvas_name, scene_name, probe_source) in probes {
            if let Ok(resp) = Self::execute_request_with_retry(
                "GetSourceActive",
                Some(json!({ "sourceName": probe_source })),
            )
            .await
            {
                let showing = resp
                    .pointer("/responseData/videoShowing")
                    .and_then(|v| v.as_bool())
                    .unwrap_or(false);
                obs_active_probes.insert((canvas_name, scene_name), showing);
            }
        }

        let main_scene_clone = current_scene.clone();
        let (se_live_detected, canvas_scenes, mut source_visibility, multistream_targets) =
            tokio::task::spawn_blocking(move || {
                SeLivePlugin::collect_live_maps(&main_scene_clone, &obs_active_probes)
            })
            .await
            .unwrap_or_default();

        for (k, v) in main_source_visibility {
            source_visibility.insert(k, v);
        }

        Some(ObsLiveStatus {
            connected: true,
            streaming,
            recording,
            recording_paused,
            stream_timecode,
            record_timecode,
            current_scene,
            active_fps: (active_fps * 10.0).round() / 10.0,
            se_live_detected,
            canvas_scenes,
            source_visibility,
            multistream_targets,
        })
    }

    pub async fn switch_scene(action_value: &str) -> Result<(), String> {
        let cfg = Self::get_config();
        info!(
            "OBS WebSocket v5 ({}:{}): Executing '{}'",
            cfg.host, cfg.port, action_value
        );

        let val = action_value.trim();

        if val.eq_ignore_ascii_case("START_RECORD") || val.eq_ignore_ascii_case("TOGGLE_RECORD") {
            Self::execute_request_with_retry("ToggleRecord", None).await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("STOP_RECORD") {
            Self::execute_request_with_retry("StopRecord", None).await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("PAUSE_RECORD") || val.eq_ignore_ascii_case("TOGGLE_RECORD_PAUSE") {
            Self::execute_request_with_retry("ToggleRecordPause", None).await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("RESUME_RECORD") {
            Self::execute_request_with_retry("ResumeRecord", None).await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("SAVE_REPLAY") {
            Self::execute_request_with_retry("SaveReplayBuffer", None).await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("TOGGLE_REPLAY") {
            Self::execute_request_with_retry("ToggleReplayBuffer", None).await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("START_STREAM") || val.eq_ignore_ascii_case("TOGGLE_STREAM") {
            Self::execute_request_with_retry("ToggleStream", None).await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("STOP_STREAM") {
            Self::execute_request_with_retry("StopStream", None).await?;
            return Ok(());
        }
        if let Some(input_name) = val.strip_prefix("MUTE_INPUT:") {
            Self::execute_request_with_retry(
                "ToggleInputMute",
                Some(json!({ "inputName": input_name.trim() })),
            )
            .await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("TOGGLE_MUTE") {
            let inputs_resp = Self::execute_request_with_retry("GetInputList", None).await?;
            if let Some(inputs) = inputs_resp
                .pointer("/responseData/inputs")
                .and_then(|v| v.as_array())
            {
                let audio_input = inputs
                    .iter()
                    .find(|i| {
                        let kind = i
                            .get("unversionedInputKind")
                            .or_else(|| i.get("inputKind"))
                            .and_then(|v| v.as_str())
                            .unwrap_or("");
                        kind.contains("wasapi") || kind.contains("audio")
                    })
                    .or_else(|| inputs.first());

                if let Some(name) = audio_input
                    .and_then(|i| i.get("inputName"))
                    .and_then(|v| v.as_str())
                {
                    Self::execute_request_with_retry(
                        "ToggleInputMute",
                        Some(json!({ "inputName": name })),
                    )
                    .await?;
                }
            }
            return Ok(());
        }
        // StreamElements SE.Live hotkeys (alerts & overlays via OBS WebSocket TriggerHotkeyByName)
        if val.eq_ignore_ascii_case("SELIVE_MUTE_ALERTS") {
            Self::execute_request_with_retry(
                "TriggerHotkeyByName",
                Some(json!({ "hotkeyName": "Mute alerts" })),
            )
            .await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("SELIVE_SKIP_ALERT") {
            Self::execute_request_with_retry(
                "TriggerHotkeyByName",
                Some(json!({ "hotkeyName": "Skip alert" })),
            )
            .await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("SELIVE_RELOAD_OVERLAYS") {
            Self::execute_request_with_retry(
                "TriggerHotkeyByName",
                Some(json!({ "hotkeyName": "Reload overlays" })),
            )
            .await?;
            return Ok(());
        }
        if val.eq_ignore_ascii_case("SELIVE_EMPTY_CUP") {
            Self::execute_request_with_retry(
                "TriggerHotkeyByName",
                Some(json!({ "hotkeyName": "Empty cup" })),
            )
            .await?;
            return Ok(());
        }

        // StreamElements SE.Live multi-canvas scenes, sources, recording, replay & multistream targets
        if SeLivePlugin::is_se_live_action(val) {
            let owned = val.to_string();
            tokio::task::spawn_blocking(move || SeLivePlugin::execute_uia_action(&owned))
                .await
                .map_err(|e| format!("Error ejecutando acción SE.Live: {e}"))??;
            return Ok(());
        }

        if let Some(rest) = val.strip_prefix("SOURCE_TOGGLE:") {
            if let Some((scene_name, source_name)) = rest.split_once('|') {
                let scene_name = scene_name.trim();
                let source_name = source_name.trim();
                let id_resp = Self::execute_request_with_retry(
                    "GetSceneItemId",
                    Some(json!({ "sceneName": scene_name, "sourceName": source_name })),
                )
                .await;

                match id_resp {
                    Ok(resp) => {
                        if let Some(item_id) = resp
                            .pointer("/responseData/sceneItemId")
                            .and_then(|v| v.as_i64())
                        {
                            let en_resp = Self::execute_request_with_retry(
                                "GetSceneItemEnabled",
                                Some(json!({ "sceneName": scene_name, "sceneItemId": item_id })),
                            )
                            .await?;
                            let current_enabled = en_resp
                                .pointer("/responseData/sceneItemEnabled")
                                .and_then(|v| v.as_bool())
                                .unwrap_or(true);
                            Self::execute_request_with_retry(
                                "SetSceneItemEnabled",
                                Some(json!({
                                    "sceneName": scene_name,
                                    "sceneItemId": item_id,
                                    "sceneItemEnabled": !current_enabled
                                })),
                            )
                            .await?;
                            return Ok(());
                        }
                    }
                    Err(main_err) => {
                        // Smart fallback: if the source lives inside an SE.Live custom canvas (e.g. Vertical),
                        // toggle it seamlessly there so existing buttons work immediately!
                        let src_owned = source_name.to_string();
                        if let Ok(Ok(_)) = tokio::task::spawn_blocking(move || {
                            SeLivePlugin::try_toggle_source_fallback(&src_owned)
                        })
                        .await
                        {
                            return Ok(());
                        }
                        return Err(main_err);
                    }
                }
            }
            return Ok(());
        }

        let target_scene = val.strip_prefix("SCENE:").unwrap_or(val).trim();
        Self::execute_request_with_retry(
            "SetCurrentProgramScene",
            Some(json!({ "sceneName": target_scene })),
        )
        .await?;

        Ok(())
    }

    async fn connect_and_identify(cfg: &ObsConfig) -> Result<TcpStream, String> {
        let addr = format!("{}:{}", cfg.host.trim(), cfg.port);
        let mut stream = timeout(Duration::from_secs(3), TcpStream::connect(&addr))
            .await
            .map_err(|_| format!("Timeout conectando a OBS en {addr}"))?
            .map_err(|e| format!("No se pudo conectar a OBS en {addr}: {e}"))?;
        let _ = stream.set_nodelay(true);

        let req = format!(
            "GET / HTTP/1.1\r\n\
             Host: {addr}\r\n\
             Upgrade: websocket\r\n\
             Connection: Upgrade\r\n\
             Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\
             Sec-WebSocket-Version: 13\r\n\r\n"
        );
        stream
            .write_all(req.as_bytes())
            .await
            .map_err(|e| e.to_string())?;

        // Read HTTP response header until \r\n\r\n
        let mut header_buf = Vec::new();
        let mut byte = [0u8; 1];
        while !header_buf.ends_with(b"\r\n\r\n") {
            let n = timeout(Duration::from_secs(3), stream.read(&mut byte))
                .await
                .map_err(|_| "Timeout en handshake HTTP con OBS".to_string())?
                .map_err(|e| e.to_string())?;
            if n == 0 {
                return Err("OBS cerró la conexión durante el handshake".to_string());
            }
            header_buf.push(byte[0]);
            if header_buf.len() > 8192 {
                return Err("Respuesta HTTP de OBS demasiado grande".to_string());
            }
        }

        // Read OpCode 0 (Hello)
        let hello_text = Self::read_ws_text_frame(&mut stream).await?;
        let hello_json: Value = serde_json::from_str(&hello_text).map_err(|e| e.to_string())?;

        let mut identify_d = json!({
            "rpcVersion": 1,
            "eventSubscriptions": 0
        });

        if let Some(auth_obj) = hello_json.pointer("/d/authentication") {
            let challenge = auth_obj
                .get("challenge")
                .and_then(|v| v.as_str())
                .unwrap_or("");
            let salt = auth_obj.get("salt").and_then(|v| v.as_str()).unwrap_or("");
            let auth_str = Self::compute_auth(&cfg.password, salt, challenge);
            identify_d["authentication"] = Value::String(auth_str);
        }

        let identify_msg = json!({
            "op": 1,
            "d": identify_d
        });
        Self::write_ws_frame(&mut stream, 0x01, identify_msg.to_string().as_bytes()).await?;

        let identified_text = Self::read_ws_text_frame(&mut stream).await?;
        let identified_json: Value =
            serde_json::from_str(&identified_text).map_err(|e| e.to_string())?;
        if identified_json.get("op").and_then(|v| v.as_i64()) != Some(2) {
            warn!("OBS Identify failed: {identified_text}");
            return Err("Autenticación rechazada por OBS WebSocket".to_string());
        }

        info!("✓ OBS WebSocket v5 persistent session established ({addr})");
        Ok(stream)
    }

    async fn send_request(
        stream: &mut TcpStream,
        request_type: &str,
        request_id: &str,
        request_data: Option<Value>,
    ) -> Result<Value, String> {
        let mut d = json!({
            "requestType": request_type,
            "requestId": request_id
        });
        if let Some(data) = request_data {
            d["requestData"] = data;
        }
        let payload = json!({
            "op": 6,
            "d": d
        });
        Self::write_ws_frame(stream, 0x01, payload.to_string().as_bytes()).await?;

        loop {
            let text = Self::read_ws_text_frame(stream).await?;
            let val: Value = serde_json::from_str(&text).map_err(|e| e.to_string())?;
            if val.get("op").and_then(|v| v.as_i64()) == Some(7)
                && val.pointer("/d/requestId").and_then(|v| v.as_str()) == Some(request_id)
            {
                let d_val = val.get("d").cloned().unwrap_or(Value::Null);
                if d_val.pointer("/requestStatus/result").and_then(|v| v.as_bool()) == Some(false) {
                    let code = d_val
                        .pointer("/requestStatus/code")
                        .and_then(|v| v.as_i64())
                        .unwrap_or(-1);
                    let comment = d_val
                        .pointer("/requestStatus/comment")
                        .and_then(|v| v.as_str())
                        .unwrap_or("");
                    let detail = if comment.is_empty() {
                        format!("OBS rechazó '{request_type}' (código {code})")
                    } else {
                        format!("OBS rechazó '{request_type}': {comment}")
                    };
                    return Err(format!("OBS_REJECTED: {detail}"));
                }
                return Ok(d_val);
            }
        }
    }

    async fn write_ws_frame(stream: &mut TcpStream, opcode: u8, bytes: &[u8]) -> Result<(), String> {
        let len = bytes.len();
        let mask_key: [u8; 4] = [0x37, 0xFA, 0x21, 0x3D];
        let mut frame = Vec::with_capacity(len + 14);
        frame.push(0x80 | (opcode & 0x0F)); // FIN + opcode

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
            .map_err(|e| format!("Error enviando trama WS a OBS: {e}"))
    }

    async fn read_ws_text_frame(stream: &mut TcpStream) -> Result<String, String> {
        let mut message_buf = Vec::new();
        let mut collecting_text = false;
        let deadline = Instant::now() + Duration::from_secs(4);

        loop {
            let remaining = deadline.saturating_duration_since(Instant::now());
            if remaining.is_zero() {
                return Err("Timeout leyendo respuesta de OBS".to_string());
            }

            let mut header = [0u8; 2];
            timeout(remaining, stream.read_exact(&mut header))
                .await
                .map_err(|_| "Timeout leyendo respuesta de OBS".to_string())?
                .map_err(|e| format!("Conexión cerrada por OBS: {e}"))?;

            let fin = (header[0] & 0x80) != 0;
            let opcode = header[0] & 0x0F;
            let masked = (header[1] & 0x80) != 0;
            let mut payload_len = (header[1] & 0x7F) as usize;

            if payload_len == 126 {
                let mut ext = [0u8; 2];
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut ext))
                    .await
                    .map_err(|_| "Timeout leyendo longitud de OBS".to_string())?
                    .map_err(|e| e.to_string())?;
                payload_len = u16::from_be_bytes(ext) as usize;
            } else if payload_len == 127 {
                let mut ext = [0u8; 8];
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut ext))
                    .await
                    .map_err(|_| "Timeout leyendo longitud extendida de OBS".to_string())?
                    .map_err(|e| e.to_string())?;
                payload_len = u64::from_be_bytes(ext) as usize;
            }

            let mut mask_key = [0u8; 4];
            if masked {
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut mask_key))
                    .await
                    .map_err(|_| "Timeout leyendo máscara de OBS".to_string())?
                    .map_err(|e| e.to_string())?;
            }

            let mut payload = vec![0u8; payload_len];
            if payload_len > 0 {
                let rem = deadline.saturating_duration_since(Instant::now());
                timeout(rem, stream.read_exact(&mut payload))
                    .await
                    .map_err(|_| "Timeout leyendo payload de OBS".to_string())?
                    .map_err(|e| e.to_string())?;
            }

            if masked {
                for (i, b) in payload.iter_mut().enumerate() {
                    *b ^= mask_key[i % 4];
                }
            }

            match opcode {
                0x08 => {
                    return Err("OBS cerró la sesión WebSocket (Verifica la contraseña)".to_string());
                }
                0x09 => {
                    // Responder Pong a Ping para mantener viva la sesión persistente
                    let _ = Self::write_ws_frame(stream, 0x0A, &payload).await;
                }
                0x0A => {
                    // Ignorar Pong
                }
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

    fn compute_auth(password: &str, salt: &str, challenge: &str) -> String {
        let mut h1 = Sha256::new();
        h1.update(password.as_bytes());
        h1.update(salt.as_bytes());
        let secret_b64 = Self::base64_encode(&h1.finalize());

        let mut h2 = Sha256::new();
        h2.update(secret_b64.as_bytes());
        h2.update(challenge.as_bytes());
        Self::base64_encode(&h2.finalize())
    }

    fn base64_encode(data: &[u8]) -> String {
        const TABLE: &[u8; 64] =
            b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        let mut out = String::with_capacity((data.len() + 2) / 3 * 4);
        for chunk in data.chunks(3) {
            let b0 = chunk[0] as u32;
            let b1 = if chunk.len() > 1 { chunk[1] as u32 } else { 0 };
            let b2 = if chunk.len() > 2 { chunk[2] as u32 } else { 0 };
            let triple = (b0 << 16) | (b1 << 8) | b2;

            out.push(TABLE[((triple >> 18) & 0x3F) as usize] as char);
            out.push(TABLE[((triple >> 12) & 0x3F) as usize] as char);
            if chunk.len() > 1 {
                out.push(TABLE[((triple >> 6) & 0x3F) as usize] as char);
            } else {
                out.push('=');
            }
            if chunk.len() > 2 {
                out.push(TABLE[(triple & 0x3F) as usize] as char);
            } else {
                out.push('=');
            }
        }
        out
    }
}
