use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::{HashMap, HashSet};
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

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokAudioChannel {
    pub id: String,
    pub name: String,
    pub volume: i32,
    #[serde(rename = "muted", alias = "is_mute")]
    pub is_mute: bool,
    #[serde(default)]
    pub audio_type: i32,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokVibeItem {
    pub id: String,
    pub name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokCameraSource {
    pub label: String,
    pub value: String,
    #[serde(default)]
    pub is_default: bool,
    #[serde(default, rename = "active_effect_id", alias = "effect_id")]
    pub effect_id: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokCameraEffectOption {
    pub label: String,
    pub value: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokCameraEffectCategory {
    pub key: String,
    pub name: String,
    #[serde(default)]
    pub effects: Vec<TikTokCameraEffectOption>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokAudioFilterDevice {
    pub label: String,
    pub value: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TikTokAudioFilterCategory {
    #[serde(rename = "filter_type", alias = "name")]
    pub name: String,
    #[serde(default)]
    pub presets: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq, Default)]
pub struct TikTokAudioFiltersState {
    #[serde(default)]
    pub devices: Vec<TikTokAudioFilterDevice>,
    #[serde(default)]
    pub categories: Vec<TikTokAudioFilterCategory>,
    /// device_id -> (category_name -> active_preset_name)
    #[serde(default)]
    pub active_by_device: HashMap<String, HashMap<String, String>>,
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
    #[serde(default)]
    pub audio_list: Vec<TikTokAudioChannel>,
    #[serde(default)]
    pub mic_list: Vec<TikTokAudioChannel>,
    #[serde(default)]
    pub sound_effects: Vec<String>,
    #[serde(default)]
    pub current_sound: Option<String>,
    #[serde(default)]
    pub vibes: Vec<TikTokVibeItem>,
    #[serde(default)]
    pub playing_vibe: Option<String>,
    #[serde(default)]
    pub vote_types: Vec<String>,
    #[serde(default)]
    pub camera_sources: Vec<TikTokCameraSource>,
    #[serde(default)]
    pub camera_effect_categories: Vec<TikTokCameraEffectCategory>,
    #[serde(default)]
    pub audio_filters: TikTokAudioFiltersState,
    #[serde(default)]
    pub highlight_able: bool,
    #[serde(default)]
    pub live_replay_able: bool,
    #[serde(default)]
    pub viewer_wishes_ongoing: bool,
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
            audio_list: Vec::new(),
            mic_list: Vec::new(),
            sound_effects: Vec::new(),
            current_sound: None,
            vibes: Vec::new(),
            playing_vibe: None,
            vote_types: Vec::new(),
            camera_sources: Vec::new(),
            camera_effect_categories: Vec::new(),
            audio_filters: TikTokAudioFiltersState::default(),
            highlight_able: false,
            live_replay_able: false,
            viewer_wishes_ongoing: false,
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
static LAST_SCENE_SWITCH_AT: RwLock<Option<Instant>> = RwLock::new(None);
static LAST_KNOWN_STATE: RwLock<Option<TikTokStudioState>> = RwLock::new(None);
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
    /// Devuelve la última instantánea en caché (actualizada optimistamente al cambiar de escena).
    pub fn get_cached_state() -> Option<TikTokStudioState> {
        LAST_KNOWN_STATE.read().ok().and_then(|g| g.clone())
    }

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

        let (action_id, mut settings, mutation_value) = Self::resolve_action_request(raw);
        info!(
            "TikTok LIVE Studio: Executing '{}' -> action='{}' settings={} mutation={:?}",
            raw, action_id, settings, mutation_value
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

        // Fallback inteligente para acciones parametrizadas enviadas sin parámetro (botones legacy)
        if action_id == "com.tiktok.livestudio.vote"
            && settings.get("voteType").and_then(|v| v.as_str()).unwrap_or("").is_empty()
        {
            if let Some(first_vote) = Self::resolve_default_vote_type().await {
                settings["voteType"] = Value::String(first_vote);
            }
        } else if action_id == "com.tiktok.livestudio.soundeffect"
            && settings.get("currentSound").and_then(|v| v.as_str()).unwrap_or("").is_empty()
        {
            if let Some(first_sound) = Self::resolve_default_sound().await {
                settings["currentSound"] = Value::String(first_sound);
            }
        } else if action_id == "com.tiktok.livestudio.vibe"
            && settings.get("currentVibeId").and_then(|v| v.as_str()).unwrap_or("").is_empty()
        {
            if let Some(first_vibe) = Self::resolve_default_vibe_id().await {
                settings["currentVibeId"] = Value::String(first_vibe);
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
            match Self::emit_action_on_stream(&mut sess.stream, port, &action_id, &settings, mutation_value).await {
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
        let result = Self::emit_action_on_stream(&mut new_sess.stream, port, &action_id, &settings, mutation_value).await;
        if result.is_ok() || result.as_ref().err().is_some_and(|e| e.starts_with("ACTION_REJECTED:")) {
            new_sess.last_activity = Instant::now();
            *guard = Some(new_sess);
        }
        result
    }

    async fn resolve_default_vote_type() -> Option<String> {
        if let Ok(guard) = LAST_KNOWN_STATE.read() {
            if let Some(v) = guard.as_ref().and_then(|s| s.vote_types.first()).cloned() {
                return Some(v);
            }
        }
        let st = Self::get_state().await;
        st.vote_types.into_iter().next()
    }

    async fn resolve_default_sound() -> Option<String> {
        if let Ok(guard) = LAST_KNOWN_STATE.read() {
            if let Some(v) = guard.as_ref().and_then(|s| s.sound_effects.first()).cloned() {
                return Some(v);
            }
        }
        let st = Self::get_state().await;
        st.sound_effects.into_iter().next()
    }

    async fn resolve_default_vibe_id() -> Option<String> {
        if let Ok(guard) = LAST_KNOWN_STATE.read() {
            if let Some(v) = guard.as_ref().and_then(|s| s.vibes.first()).map(|x| x.id.clone()) {
                return Some(v);
            }
        }
        let st = Self::get_state().await;
        st.vibes.into_iter().next().map(|v| v.id)
    }

    fn cache_state(state: &TikTokStudioState) {
        if let Ok(mut guard) = LAST_KNOWN_SCENES.write() {
            *guard = state.scenes.clone();
        }
        if let Ok(mut guard) = LAST_ACTIVE_SCENE.write() {
            *guard = state.active_scene.clone();
        }
        if let Ok(mut guard) = LAST_KNOWN_STATE.write() {
            *guard = Some(state.clone());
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

    fn is_valid_scene_within_tiktok_debounce(scene_name: &str) -> bool {
        let within_window = LAST_SCENE_SWITCH_AT
            .read()
            .ok()
            .and_then(|g| *g)
            .is_some_and(|t| t.elapsed() <= Duration::from_millis(1600));
        if !within_window {
            return false;
        }
        LAST_KNOWN_SCENES
            .read()
            .ok()
            .map(|scenes| scenes.iter().any(|s| s.name.eq_ignore_ascii_case(scene_name.trim())))
            .unwrap_or(false)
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
        let (id, settings, _) = Self::resolve_action_request(raw);
        (id, settings)
    }

    /// Mapea `action_value` a `(action_id, settings, mutation_value)` soportando todos los controles de v1.41.2.
    pub fn resolve_action_request(raw: &str) -> (String, Value, Option<i32>) {
        let trimmed = raw.trim();

        if let Some(raw_id) = trimmed.strip_prefix("RAW:") {
            return (raw_id.trim().to_string(), json!({}), None);
        }

        // Control individual de volumen/mute de fuente de audio (com.tiktok.livestudio.audiocontrol)
        if let Some(rest) = trimmed.strip_prefix("AUDIO_VOL:") {
            let mut parts = rest.split('|');
            let audio_id = parts.next().unwrap_or("").trim();
            let vol = parts
                .next()
                .and_then(|v| v.trim().parse::<i32>().ok())
                .unwrap_or(50)
                .clamp(0, 100);
            return (
                "com.tiktok.livestudio.audiocontrol".to_string(),
                json!({ "currentAudioId": audio_id }),
                Some(vol),
            );
        }
        if let Some(rest) = trimmed.strip_prefix("AUDIO_MUTE:") {
            let audio_id = rest.split('|').next().unwrap_or("").trim();
            return (
                "com.tiktok.livestudio.audiocontrol".to_string(),
                json!({ "currentAudioId": audio_id }),
                None,
            );
        }

        // Control individual de volumen/mute de micrófono (com.tiktok.livestudio.miccontrol)
        if let Some(rest) = trimmed.strip_prefix("MIC_VOL:") {
            let mut parts = rest.split('|');
            let mic_id = parts.next().unwrap_or("").trim();
            let vol = parts
                .next()
                .and_then(|v| v.trim().parse::<i32>().ok())
                .unwrap_or(80)
                .clamp(0, 100);
            return (
                "com.tiktok.livestudio.miccontrol".to_string(),
                json!({ "currentMicId": mic_id }),
                Some(vol),
            );
        }
        if let Some(rest) = trimmed.strip_prefix("MIC_MUTE:") {
            let mic_id = rest.split('|').next().unwrap_or("").trim();
            return (
                "com.tiktok.livestudio.miccontrol".to_string(),
                json!({ "currentMicId": mic_id }),
                None,
            );
        }

        // Soundboard nativo de TikTok LIVE Studio (com.tiktok.livestudio.soundeffect)
        if let Some(sound_name) = trimmed.strip_prefix("SOUND_EFFECT:") {
            return (
                "com.tiktok.livestudio.soundeffect".to_string(),
                json!({ "currentSound": sound_name.trim() }),
                None,
            );
        }

        // Vibe trigger específico (com.tiktok.livestudio.vibe)
        if let Some(rest) = trimmed.strip_prefix("VIBE:") {
            let vibe_id = rest.split('|').next().unwrap_or("").trim();
            return (
                "com.tiktok.livestudio.vibe".to_string(),
                json!({ "currentVibeId": vibe_id }),
                None,
            );
        }

        // Encuesta / Votación por tipo (com.tiktok.livestudio.vote)
        if let Some(vote_type) = trimmed.strip_prefix("VOTE:") {
            return (
                "com.tiktok.livestudio.vote".to_string(),
                json!({ "voteType": vote_type.trim() }),
                None,
            );
        }

        // Efecto de cámara específico (com.tiktok.livestudio.cameraeffects)
        // Formato: CAMERA_EFFECT:<cameraSource>|<cameraEffectType>|<cameraEffectId>[|<label>]
        if let Some(rest) = trimmed.strip_prefix("CAMERA_EFFECT:") {
            let mut parts = rest.split('|');
            let cam_src = parts.next().unwrap_or("default").trim();
            let eff_type = parts.next().unwrap_or("").trim();
            let eff_id = parts.next().unwrap_or("").trim();
            return (
                "com.tiktok.livestudio.cameraeffects".to_string(),
                json!({
                    "cameraSource": if cam_src.is_empty() { "default" } else { cam_src },
                    "cameraEffectType": eff_type,
                    "cameraEffectId": eff_id
                }),
                None,
            );
        }

        // Filtro / Plantilla / EQ / Reverberación de audio (com.tiktok.livestudio.audiofilter)
        // Formato: AUDIO_FILTER:<deviceId>|<filterType>|<presetName>
        if let Some(rest) = trimmed.strip_prefix("AUDIO_FILTER:") {
            let mut parts = rest.split('|');
            let dev_id = parts.next().unwrap_or("").trim();
            let filter_type = parts.next().unwrap_or("").trim();
            let preset = parts.next().unwrap_or("").trim();
            return (
                "com.tiktok.livestudio.audiofilter".to_string(),
                json!({
                    "audioFilterDevice": dev_id,
                    "audioFilterType": filter_type,
                    "audioFilterSelect": preset
                }),
                None,
            );
        }

        if let Some(rest) = trimmed.strip_prefix("SOURCE_TOGGLE:") {
            let mut parts = rest.split('|');
            let scene = parts.next().unwrap_or("").trim();
            let source = parts.next().unwrap_or("").trim();
            return (
                "com.tiktok.livestudio.source".to_string(),
                json!({ "scene": scene, "source": source }),
                None,
            );
        }

        if let Some(scene_name) = trimmed.strip_prefix("SCENE:") {
            return (
                "com.tiktok.livestudio.scene".to_string(),
                json!({ "scene": scene_name.trim() }),
                None,
            );
        }

        let upper = trimmed.to_ascii_uppercase();
        let (id, settings) = match upper.as_str() {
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
            // En TikTok LIVE Studio 1.41+, filter/equalizer/reverberation están unificados en audiofilter
            "AUDIO_FILTER" | "AUDIOFILTER" | "FILTER" | "EQUALIZER" | "REVERBERATION" => {
                ("com.tiktok.livestudio.audiofilter".to_string(), json!({}))
            }
            "CAMERA_EFFECTS" | "CAMERAEFFECTS" => ("com.tiktok.livestudio.cameraeffects".to_string(), json!({})),
            "VIBE" => ("com.tiktok.livestudio.vibe".to_string(), json!({})),
            _ => (
                "com.tiktok.livestudio.scene".to_string(),
                json!({ "scene": trimmed }),
            ),
        };
        (id, settings, None)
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

    /// Vacía de forma cancel-safe cualquier trama WebSocket ya encolada en el buffer TCP
    /// (por ejemplo, `sync_settings` antiguos enviados por suscripción) antes de pedir un estado nuevo.
    async fn drain_queued_frames(
        stream: &mut TcpStream,
        port: u16,
        wait_window: Duration,
    ) -> Result<Option<TikTokStudioState>, String> {
        let mut latest_state: Option<TikTokStudioState> = None;
        for _ in 0..24 {
            let mut peek_buf = [0u8; 1];
            match timeout(wait_window, stream.peek(&mut peek_buf)).await {
                Ok(Ok(0)) => return Err("TikTok LIVE Studio cerró la conexión".to_string()),
                Ok(Ok(_)) => {
                    let text = Self::read_ws_text_frame(stream, Duration::from_millis(800)).await?;
                    if text == "2" {
                        let _ = Self::write_ws_frame(stream, 0x01, b"3").await;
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
                                    latest_state = Some(st);
                                }
                            }
                        }
                    }
                }
                Ok(Err(e)) => return Err(format!("error leyendo socket TikTok: {e}")),
                Err(_) => break,
            }
        }
        Ok(latest_state)
    }

    async fn request_sync_settings(
        stream: &mut TcpStream,
        port: u16,
    ) -> Result<TikTokStudioState, String> {
        // Descartar tramas `sync_settings` antiguas que quedaron en el buffer TCP tras acciones previas
        let _ = Self::drain_queued_frames(stream, port, Duration::from_millis(8)).await?;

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
                    let fresh = Self::parse_sync_settings_payload(&payload, port)?;
                    // Si llegó otro sync_settings inmediatamente detrás, quedarse con el más reciente
                    let newer = Self::drain_queued_frames(stream, port, Duration::from_millis(12))
                        .await
                        .ok()
                        .flatten();
                    return Ok(newer.unwrap_or(fresh));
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
        mutation_value: Option<i32>,
    ) -> Result<(), String> {
        let context = next_context_id();
        let expected_event = format!("{ACTION_RESULT_PREFIX}{context}");

        let mut payload_obj = json!({
            "settings": settings
        });
        if let Some(mv) = mutation_value {
            payload_obj["mutationValue"] = json!(mv);
        }

        let envelope_str = json!({
            "action": action_id,
            "context": context,
            "payload": payload_obj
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
                            Self::apply_optimistic_update(port, action_id, settings, mutation_value);
                            Ok(())
                        }
                        Some(-1)
                            if action_id == "com.tiktok.livestudio.scene"
                                && settings
                                    .get("scene")
                                    .and_then(|v| v.as_str())
                                    .is_some_and(|sc| {
                                        Self::is_already_active_scene(sc)
                                            || Self::is_valid_scene_within_tiktok_debounce(sc)
                                    }) =>
                        {
                            // TikTok LIVE Studio devuelve code=-1 si la escena ya está activa
                            // o si se vuelve a la escena anterior antes de que venza su debounce interno de 1000ms.
                            Self::apply_optimistic_update(port, action_id, settings, mutation_value);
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

    /// Actualiza de forma optimista `LAST_KNOWN_STATE` justo cuando TikTok LIVE Studio confirma
    /// `code == 0`, evitando el retraso de 1000ms del debounce interno `listenChange` de TikTok.
    fn apply_optimistic_update(
        port: u16,
        action_id: &str,
        settings: &Value,
        mutation_value: Option<i32>,
    ) {
        if action_id == "com.tiktok.livestudio.scene" {
            if let Some(sc) = settings.get("scene").and_then(|v| v.as_str()).filter(|s| !s.is_empty()) {
                if let Ok(mut guard) = LAST_ACTIVE_SCENE.write() {
                    *guard = Some(sc.to_string());
                }
                if let Ok(mut ts_guard) = LAST_SCENE_SWITCH_AT.write() {
                    *ts_guard = Some(Instant::now());
                }
            }
        }

        if let Ok(mut st_guard) = LAST_KNOWN_STATE.write() {
            let st = st_guard.get_or_insert_with(|| TikTokStudioState {
                running: true,
                connected: true,
                endpoint: Some(format!("ws://127.0.0.1:{port}")),
                active_scene: None,
                audio_muted: false,
                mic_muted: false,
                recording: false,
                stream_status: 0,
                scenes: LAST_KNOWN_SCENES.read().ok().map(|g| g.clone()).unwrap_or_default(),
                audio_list: Vec::new(),
                mic_list: Vec::new(),
                sound_effects: Vec::new(),
                current_sound: None,
                vibes: Vec::new(),
                playing_vibe: None,
                vote_types: Vec::new(),
                camera_sources: Vec::new(),
                camera_effect_categories: Vec::new(),
                audio_filters: TikTokAudioFiltersState::default(),
                highlight_able: false,
                live_replay_able: false,
                viewer_wishes_ongoing: false,
                error: None,
            });
            st.running = true;
            st.connected = true;

            match action_id {
                "com.tiktok.livestudio.scene" => {
                    if let Some(sc) = settings.get("scene").and_then(|v| v.as_str()).filter(|s| !s.is_empty()) {
                        st.active_scene = Some(sc.to_string());
                    }
                }
                "com.tiktok.livestudio.source" => {
                    let scene_name = settings.get("scene").and_then(|v| v.as_str()).unwrap_or("");
                    let src_val = settings.get("source").and_then(|v| v.as_str()).unwrap_or("");
                    if let Some(sc) = st.scenes.iter_mut().find(|s| s.name.eq_ignore_ascii_case(scene_name)) {
                        if let Some(src) = sc.sources.iter_mut().find(|x| x.value == src_val) {
                            src.visible = !src.visible;
                        }
                    }
                }
                "com.tiktok.livestudio.mic" => {
                    st.mic_muted = !st.mic_muted;
                }
                "com.tiktok.livestudio.audio" => {
                    st.audio_muted = !st.audio_muted;
                }
                "com.tiktok.livestudio.miccontrol" => {
                    if let Some(id) = settings.get("currentMicId").and_then(|v| v.as_str()) {
                        if let Some(ch) = st.mic_list.iter_mut().find(|c| c.id == id) {
                            if let Some(vol) = mutation_value {
                                ch.volume = vol.clamp(0, 100);
                            } else {
                                ch.is_mute = !ch.is_mute;
                            }
                        }
                    }
                }
                "com.tiktok.livestudio.audiocontrol" => {
                    if let Some(id) = settings.get("currentAudioId").and_then(|v| v.as_str()) {
                        if let Some(ch) = st.audio_list.iter_mut().find(|c| c.id == id) {
                            if let Some(vol) = mutation_value {
                                ch.volume = vol.clamp(0, 100);
                            } else {
                                ch.is_mute = !ch.is_mute;
                            }
                        }
                    }
                }
                "com.tiktok.livestudio.soundeffect" => {
                    if let Some(snd) = settings.get("currentSound").and_then(|v| v.as_str()).filter(|s| !s.is_empty()) {
                        st.current_sound = Some(snd.to_string());
                    }
                }
                "com.tiktok.livestudio.vibe" => {
                    if let Some(vid) = settings.get("currentVibeId").and_then(|v| v.as_str()).filter(|s| !s.is_empty()) {
                        if st.playing_vibe.as_deref() == Some(vid) {
                            st.playing_vibe = None;
                        } else {
                            st.playing_vibe = Some(vid.to_string());
                        }
                    }
                }
                "com.tiktok.livestudio.cameraeffects" => {
                    let cam_val = settings.get("cameraSource").and_then(|v| v.as_str()).unwrap_or("");
                    let eff_id = settings.get("cameraEffectId").and_then(|v| v.as_str()).unwrap_or("");
                    if let Some(cam) = st.camera_sources.iter_mut().find(|c| c.value == cam_val) {
                        if cam.effect_id.as_deref() == Some(eff_id) {
                            cam.effect_id = None;
                        } else {
                            cam.effect_id = Some(eff_id.to_string());
                        }
                    }
                }
                "com.tiktok.livestudio.audiofilter" => {
                    let dev = settings.get("audioFilterDevice").and_then(|v| v.as_str()).unwrap_or("");
                    let ftype = settings.get("audioFilterType").and_then(|v| v.as_str()).unwrap_or("");
                    let preset = settings.get("audioFilterSelect").and_then(|v| v.as_str()).unwrap_or("");
                    if !dev.is_empty() && !ftype.is_empty() && !preset.is_empty() {
                        let entry = st
                            .audio_filters
                            .active_by_device
                            .entry(dev.to_string())
                            .or_default();
                        if entry.get(ftype).map(|s| s.as_str()) == Some(preset) {
                            entry.remove(ftype);
                        } else {
                            entry.insert(ftype.to_string(), preset.to_string());
                        }
                    }
                }
                "com.tiktok.livestudio.recording" => {
                    st.recording = !st.recording;
                }
                _ => {}
            }
        }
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

        // 1. Canales de audio individuales (audio_control.audioList)
        let mut audio_list = Vec::new();
        if let Some(arr) = obj
            .get("audio_control")
            .and_then(|v| v.get("audioList"))
            .and_then(|v| v.as_array())
        {
            for item in arr {
                let id = item.get("id").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                if id.is_empty() {
                    continue;
                }
                let name = item
                    .get("customName")
                    .and_then(|v| v.as_str())
                    .filter(|s| !s.trim().is_empty())
                    .or_else(|| item.get("name").and_then(|v| v.as_str()))
                    .unwrap_or(&id)
                    .trim()
                    .to_string();
                let volume = item.get("volume").and_then(|v| v.as_f64()).unwrap_or(100.0).round() as i32;
                let is_mute = item.get("isMute").and_then(|v| v.as_bool()).unwrap_or(false);
                let audio_type = item.get("audioType").and_then(|v| v.as_i64()).unwrap_or(1) as i32;
                audio_list.push(TikTokAudioChannel {
                    id,
                    name,
                    volume: volume.clamp(0, 100),
                    is_mute,
                    audio_type,
                });
            }
        }

        // 2. Micrófonos individuales (mic_control.micList)
        let mut mic_list = Vec::new();
        if let Some(arr) = obj
            .get("mic_control")
            .and_then(|v| v.get("micList"))
            .and_then(|v| v.as_array())
        {
            for item in arr {
                let id = item.get("id").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                if id.is_empty() {
                    continue;
                }
                let name = item
                    .get("customName")
                    .and_then(|v| v.as_str())
                    .filter(|s| !s.trim().is_empty())
                    .or_else(|| item.get("name").and_then(|v| v.as_str()))
                    .unwrap_or(&id)
                    .trim()
                    .to_string();
                let volume = item.get("volume").and_then(|v| v.as_f64()).unwrap_or(100.0).round() as i32;
                let is_mute = item.get("isMute").and_then(|v| v.as_bool()).unwrap_or(false);
                mic_list.push(TikTokAudioChannel {
                    id,
                    name,
                    volume: volume.clamp(0, 100),
                    is_mute,
                    audio_type: 0,
                });
            }
        }

        // 3. Soundboard nativo (sound_effect.sound_Info + currentsound)
        let mut sound_effects = Vec::new();
        let current_sound = obj
            .get("sound_effect")
            .and_then(|v| v.get("currentsound"))
            .and_then(|v| v.as_str())
            .filter(|s| !s.trim().is_empty())
            .map(|s| s.to_string());
        if let Some(arr) = obj
            .get("sound_effect")
            .and_then(|v| v.get("sound_Info"))
            .and_then(|v| v.as_array())
        {
            for s in arr {
                if let Some(name) = s.as_str().map(|x| x.trim()).filter(|x| !x.is_empty()) {
                    sound_effects.push(name.to_string());
                }
            }
        }

        // 4. Vibes (vibeList + playingVibe)
        let mut vibes = Vec::new();
        let playing_vibe = obj
            .get("playingVibe")
            .and_then(|v| v.as_str())
            .filter(|s| !s.trim().is_empty())
            .map(|s| s.to_string());
        if let Some(arr) = obj.get("vibeList").and_then(|v| v.as_array()) {
            for item in arr {
                let id = item.get("id").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                let name = item.get("name").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                if !id.is_empty() && !name.is_empty() {
                    vibes.push(TikTokVibeItem { id, name });
                }
            }
        }

        // 5. Tipos de encuesta (voteTypes)
        let mut vote_types = Vec::new();
        if let Some(arr) = obj.get("voteTypes").and_then(|v| v.as_array()) {
            for item in arr {
                if let Some(vt) = item.as_str().map(|x| x.trim()).filter(|x| !x.is_empty()) {
                    vote_types.push(vt.to_string());
                }
            }
        }

        // 6. Efectos de cámara (camera_effect.sourceList + effectList)
        let mut camera_sources = Vec::new();
        let mut camera_effect_categories = Vec::new();
        if let Some(cam_obj) = obj.get("camera_effect") {
            if let Some(src_arr) = cam_obj.get("sourceList").and_then(|v| v.as_array()) {
                for src in src_arr {
                    let label = src.get("label").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                    let value = src.get("value").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                    if !label.is_empty() && !value.is_empty() {
                        camera_sources.push(TikTokCameraSource {
                            label,
                            value,
                            is_default: src.get("isDefault").and_then(|v| v.as_bool()).unwrap_or(false),
                            effect_id: src
                                .get("effectId")
                                .and_then(|v| v.as_str())
                                .filter(|s| !s.is_empty())
                                .map(|s| s.to_string()),
                        });
                    }
                }
            }
            if let Some(cat_arr) = cam_obj.get("effectList").and_then(|v| v.as_array()) {
                for cat in cat_arr {
                    let key = cat.get("key").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                    let name = cat.get("name").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                    if name.is_empty() {
                        continue;
                    }
                    let mut effects = Vec::new();
                    if let Some(eff_arr) = cat.get("effects").and_then(|v| v.as_array()) {
                        for ef in eff_arr {
                            let label = ef.get("label").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                            let value = ef.get("value").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                            if !label.is_empty() && !value.is_empty() {
                                effects.push(TikTokCameraEffectOption { label, value });
                            }
                        }
                    }
                    if !effects.is_empty() {
                        camera_effect_categories.push(TikTokCameraEffectCategory { key, name, effects });
                    }
                }
            }
        }

        // 7. Filtros de audio: Plantillas, Ecualizador y Reverberación (audio_filter)
        let mut audio_filters = TikTokAudioFiltersState::default();
        if let Some(af_obj) = obj.get("audio_filter") {
            if let Some(dev_arr) = af_obj.get("deviceList").and_then(|v| v.as_array()) {
                for dev in dev_arr {
                    let label = dev.get("label").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                    let value = dev.get("value").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
                    if !label.is_empty() && !value.is_empty() {
                        audio_filters.devices.push(TikTokAudioFilterDevice { label, value });
                    }
                }
            }
            if let Some(type_arr) = af_obj.get("typeList").and_then(|v| v.as_array()) {
                let filter_map = af_obj.get("filterList").and_then(|v| v.as_object());
                for t_val in type_arr {
                    let cat_name = t_val.as_str().unwrap_or("").trim().to_string();
                    if cat_name.is_empty() {
                        continue;
                    }
                    let presets = filter_map
                        .and_then(|m| m.get(&cat_name))
                        .and_then(|v| v.as_array())
                        .map(|arr| {
                            arr.iter()
                                .filter_map(|x| x.as_str().map(|s| s.trim().to_string()))
                                .filter(|s| !s.is_empty())
                                .collect::<Vec<_>>()
                        })
                        .unwrap_or_default();
                    if !presets.is_empty() {
                        audio_filters.categories.push(TikTokAudioFilterCategory {
                            name: cat_name,
                            presets,
                        });
                    }
                }
            }
            if let Some(en_map) = af_obj.get("enableTypes").and_then(|v| v.as_object()) {
                for (dev_id, cats_val) in en_map {
                    if let Some(cats_obj) = cats_val.as_object() {
                        let mut active_cats = HashMap::new();
                        for (cat_name, preset_val) in cats_obj {
                            if let Some(preset_str) = preset_val.as_str().filter(|s| !s.trim().is_empty()) {
                                active_cats.insert(cat_name.clone(), preset_str.to_string());
                            }
                        }
                        if !active_cats.is_empty() {
                            audio_filters.active_by_device.insert(dev_id.clone(), active_cats);
                        }
                    }
                }
            }
        }

        // 8. Indicadores en vivo adicionales
        let highlight_able = obj.get("highlight_able").and_then(|v| v.as_bool()).unwrap_or(false);
        let live_replay_able = obj.get("live_replay_able").and_then(|v| v.as_bool()).unwrap_or(false);
        let viewer_wishes_ongoing = obj
            .get("viewerWishesOngoing")
            .and_then(|v| v.as_bool())
            .unwrap_or(false);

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
            audio_list,
            mic_list,
            sound_effects,
            current_sound,
            vibes,
            playing_vibe,
            vote_types,
            camera_sources,
            camera_effect_categories,
            audio_filters,
            highlight_able,
            live_replay_able,
            viewer_wishes_ongoing,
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

        let (id, settings, mv) = TikTokLiveStudioPlugin::resolve_action_request("AUDIO_VOL:out-1|73");
        assert_eq!(id, "com.tiktok.livestudio.audiocontrol");
        assert_eq!(settings["currentAudioId"], "out-1");
        assert_eq!(mv, Some(73));

        let (id, settings, mv) = TikTokLiveStudioPlugin::resolve_action_request("MIC_MUTE:mic-1|Shure");
        assert_eq!(id, "com.tiktok.livestudio.miccontrol");
        assert_eq!(settings["currentMicId"], "mic-1");
        assert_eq!(mv, None);

        let (id, settings, mv) = TikTokLiveStudioPlugin::resolve_action_request("MIC_VOL:mic-1|120");
        assert_eq!(id, "com.tiktok.livestudio.miccontrol");
        assert_eq!(settings["currentMicId"], "mic-1");
        assert_eq!(mv, Some(100));

        let (id, settings, _) = TikTokLiveStudioPlugin::resolve_action_request("SOUND_EFFECT:Aplausos");
        assert_eq!(id, "com.tiktok.livestudio.soundeffect");
        assert_eq!(settings["currentSound"], "Aplausos");

        let (id, settings, _) = TikTokLiveStudioPlugin::resolve_action_request("VIBE:vibe-42|Fiesta");
        assert_eq!(id, "com.tiktok.livestudio.vibe");
        assert_eq!(settings["currentVibeId"], "vibe-42");

        let (id, settings, _) = TikTokLiveStudioPlugin::resolve_action_request("VOTE:Encuesta rápida");
        assert_eq!(id, "com.tiktok.livestudio.vote");
        assert_eq!(settings["voteType"], "Encuesta rápida");

        let (id, settings, _) = TikTokLiveStudioPlugin::resolve_action_request(
            "CAMERA_EFFECT:default|Favoritos|eff-999|Fondo Blur",
        );
        assert_eq!(id, "com.tiktok.livestudio.cameraeffects");
        assert_eq!(settings["cameraSource"], "default");
        assert_eq!(settings["cameraEffectType"], "Favoritos");
        assert_eq!(settings["cameraEffectId"], "eff-999");

        let (id, settings, _) = TikTokLiveStudioPlugin::resolve_action_request(
            "AUDIO_FILTER:mic-1|Ecualizador|Voz clara",
        );
        assert_eq!(id, "com.tiktok.livestudio.audiofilter");
        assert_eq!(settings["audioFilterDevice"], "mic-1");
        assert_eq!(settings["audioFilterType"], "Ecualizador");
        assert_eq!(settings["audioFilterSelect"], "Voz clara");
    }

    #[test]
    fn parses_full_v141_sync_settings_payload() {
        let raw = Value::String(
            r#"{
                "audio_mute": false,
                "mic_mute": false,
                "scene": "Main",
                "recording": false,
                "stream_status": 2,
                "highlight_able": true,
                "live_replay_able": true,
                "viewerWishesOngoing": true,
                "playingVibe": "vb-1",
                "vibeList": [{"id": "vb-1", "name": "Hype"}],
                "voteTypes": ["Quick Poll", "Gift Poll"],
                "sound_effect": {"currentsound": "Clap", "sound_Info": ["Clap", "Laugh"]},
                "audio_control": {"audioList": [{"id": "a1", "name": "Desktop", "volume": 80, "isMute": false, "audioType": 1}]},
                "mic_control": {"micList": [{"id": "m1", "customName": "Blue Yeti", "volume": 65, "isMute": true}]},
                "camera_effect": {
                    "sourceList": [{"label": "Default", "value": "default", "isDefault": true, "effectId": "ef-1"}],
                    "effectList": [{"key": "fav", "name": "Favorites", "effects": [{"label": "Blur", "value": "ef-1"}]}]
                },
                "audio_filter": {
                    "deviceList": [{"label": "Blue Yeti", "value": "m1"}],
                    "typeList": ["Equalizer"],
                    "filterList": {"Equalizer": ["Podcast", "Studio"]},
                    "enableTypes": {"m1": {"Equalizer": "Podcast"}}
                },
                "scene_list": []
            }"#
            .to_string(),
        );

        let st = TikTokLiveStudioPlugin::parse_sync_settings_payload(&raw, 28189).expect("parsed");
        assert!(st.highlight_able);
        assert!(st.live_replay_able);
        assert!(st.viewer_wishes_ongoing);
        assert_eq!(st.playing_vibe.as_deref(), Some("vb-1"));
        assert_eq!(st.vibes.len(), 1);
        assert_eq!(st.vote_types, vec!["Quick Poll", "Gift Poll"]);
        assert_eq!(st.sound_effects, vec!["Clap", "Laugh"]);
        assert_eq!(st.current_sound.as_deref(), Some("Clap"));
        assert_eq!(st.audio_list.len(), 1);
        assert_eq!(st.audio_list[0].volume, 80);
        assert_eq!(st.mic_list.len(), 1);
        assert_eq!(st.mic_list[0].name, "Blue Yeti");
        assert!(st.mic_list[0].is_mute);
        assert_eq!(st.camera_sources.len(), 1);
        assert_eq!(st.camera_effect_categories.len(), 1);
        assert_eq!(st.audio_filters.devices.len(), 1);
        assert_eq!(
            st.audio_filters.active_by_device["m1"]["Equalizer"],
            "Podcast"
        );
    }
}
