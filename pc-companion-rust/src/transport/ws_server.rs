use axum::{
    extract::{
        ws::{Message, WebSocket, WebSocketUpgrade},
        ConnectInfo,
    },
    response::IntoResponse,
    routing::get,
    Router,
};
use dashmap::DashMap;
use futures_util::{SinkExt, StreamExt};
use serde::{Deserialize, Serialize};
use std::net::SocketAddr;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use tokio::sync::{mpsc, RwLock};
use tracing::{error, info, warn};

use crate::core::client_context::ConnectionStatus;
use crate::core::context_manager::{ClientSummary, ContextManager, PERMANENT_WEB_DEVICE_UUID};
use crate::engines::action_engine::ActionEngine;
use crate::engines::icon_manager::IconManager;
use crate::engines::security_engine::{
    SecurityEngine, WebDeviceConfig, DEFAULT_WEB_DEVICE_NAME,
};
use crate::engines::workspace_engine::Button;

const CLIENT_CHANNEL_CAPACITY: usize = 256;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WsEnvelope {
    pub r#type: String,
    pub uuid: Option<String>,
    pub timestamp: Option<u64>,
    pub payload: Option<serde_json::Value>,
}

struct ClientConn {
    tx: mpsc::Sender<String>,
    authenticated: Arc<AtomicBool>,
    is_loopback: bool,
    is_web_viewer: Arc<AtomicBool>,
}

#[derive(Clone)]
struct PendingPairing {
    conn_id: u64,
    uuid: String,
    display_name: String,
    peer_ip: String,
    authenticated_flag: Arc<AtomicBool>,
    is_web_viewer: bool,
    is_web_viewer_flag: Arc<AtomicBool>,
    verification_code: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct WebSessionInfo {
    pub session_key: String,
    pub client_id: String,
    pub display_name: String,
    pub ip: String,
    pub approved_at_ms: u64,
}

pub fn normalize_web_device_name(raw_display_name: Option<&str>) -> String {
    let trimmed = raw_display_name.unwrap_or("").trim();
    if trimmed.is_empty() {
        DEFAULT_WEB_DEVICE_NAME.to_string()
    } else {
        trimmed.to_string()
    }
}

pub struct ServerState {
    pub context_manager: ContextManager,
    pairing_pin: RwLock<Option<String>>,
    web_device_config: RwLock<WebDeviceConfig>,
    require_approval: AtomicBool,
    pending_pairings: DashMap<u64, PendingPairing>,
    approved_uuids: DashMap<String, ()>,
    approved_web_sessions: DashMap<String, WebSessionInfo>,
    active_web_conns: DashMap<u64, String>,
    connections: DashMap<u64, ClientConn>,
    active_client_conns: DashMap<String, usize>,
    next_conn_id: AtomicU64,
}

impl ServerState {
    pub fn new(context_manager: ContextManager) -> Self {
        Self::with_security(context_manager, None, WebDeviceConfig::default())
    }

    pub fn with_pairing_pin(context_manager: ContextManager, pairing_pin: Option<String>) -> Self {
        Self::with_security(context_manager, pairing_pin, WebDeviceConfig::default())
    }

    pub fn with_security(
        context_manager: ContextManager,
        pairing_pin: Option<String>,
        web_device_config: WebDeviceConfig,
    ) -> Self {
        let normalized = pairing_pin
            .map(|p| p.trim().to_string())
            .filter(|p| !p.is_empty());
        Self {
            context_manager,
            pairing_pin: RwLock::new(normalized),
            web_device_config: RwLock::new(web_device_config),
            require_approval: AtomicBool::new(false),
            pending_pairings: DashMap::new(),
            approved_uuids: DashMap::new(),
            approved_web_sessions: DashMap::new(),
            active_web_conns: DashMap::new(),
            connections: DashMap::new(),
            active_client_conns: DashMap::new(),
            next_conn_id: AtomicU64::new(1),
        }
    }

    pub async fn get_web_device_config(&self) -> WebDeviceConfig {
        self.web_device_config.read().await.clone()
    }

    pub async fn is_web_device_registered(&self) -> bool {
        let cfg = self.web_device_config.read().await;
        cfg.registered
            && cfg
                .pin
                .as_deref()
                .map(SecurityEngine::is_valid_six_digit_pin)
                .unwrap_or(false)
    }

    pub async fn list_visible_clients(&self) -> Vec<ClientSummary> {
        let include_web = self.is_web_device_registered().await;
        self.context_manager.list_visible_clients(include_web).await
    }

    pub async fn register_or_update_web_device(
        &self,
        raw_pin: &str,
        raw_device_name: Option<&str>,
        persist: bool,
    ) -> Result<WebDeviceConfig, String> {
        let cleaned_pin: String = raw_pin
            .chars()
            .filter(|c| !c.is_whitespace() && *c != '·' && *c != '-')
            .collect();
        if !SecurityEngine::is_valid_six_digit_pin(&cleaned_pin) {
            return Err("El PIN debe tener exactamente 6 dígitos numéricos (0-9).".to_string());
        }

        let (prev_registered, prev_pin, resolved_name) = {
            let guard = self.web_device_config.read().await;
            let name = match raw_device_name.map(str::trim).filter(|s| !s.is_empty()) {
                Some(custom) => custom.to_string(),
                None if !guard.device_name.trim().is_empty() => guard.device_name.clone(),
                None => DEFAULT_WEB_DEVICE_NAME.to_string(),
            };
            (guard.registered, guard.pin.clone(), name)
        };

        let new_cfg = WebDeviceConfig {
            registered: true,
            pin: Some(cleaned_pin.clone()),
            device_name: normalize_web_device_name(Some(&resolved_name)),
        };

        if persist {
            SecurityEngine::save_web_device_config(&new_cfg)
                .map_err(|e| format!("No se pudo guardar el registro web: {e}"))?;
        }

        {
            let mut guard = self.web_device_config.write().await;
            *guard = new_cfg.clone();
        }

        self.context_manager
            .ensure_permanent_web_workspace(&new_cfg.device_name)
            .await;

        if prev_registered && prev_pin.as_deref() != Some(cleaned_pin.as_str()) {
            self.revoke_all_web_sessions().await;
        }

        self.broadcast_online_client_list().await;
        self.broadcast_web_sessions_to_loopback();
        Ok(new_cfg)
    }

    pub async fn unregister_web_device(&self, persist: bool) -> Result<WebDeviceConfig, String> {
        let device_name = {
            let guard = self.web_device_config.read().await;
            if guard.device_name.trim().is_empty() {
                DEFAULT_WEB_DEVICE_NAME.to_string()
            } else {
                guard.device_name.clone()
            }
        };
        let new_cfg = WebDeviceConfig {
            registered: false,
            pin: None,
            device_name,
        };

        if persist {
            SecurityEngine::save_web_device_config(&new_cfg)
                .map_err(|e| format!("No se pudo desactivar el registro web: {e}"))?;
        }

        {
            let mut guard = self.web_device_config.write().await;
            *guard = new_cfg.clone();
        }

        self.revoke_all_web_sessions().await;
        self.broadcast_online_client_list().await;
        Ok(new_cfg)
    }

    async fn build_web_access_info(&self, uuid: Option<String>) -> WsEnvelope {
        let local_ip = detect_local_ipv4().unwrap_or_else(|| "127.0.0.1".to_string());
        let cfg = self.get_web_device_config().await;
        let is_registered = cfg.registered
            && cfg
                .pin
                .as_deref()
                .map(SecurityEngine::is_valid_six_digit_pin)
                .unwrap_or(false);
        let pin_str = if is_registered {
            cfg.pin.clone().unwrap_or_default()
        } else {
            String::new()
        };
        let sessions = self.list_web_sessions();
        WsEnvelope {
            r#type: "web_access_info".to_string(),
            uuid,
            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
            payload: Some(serde_json::json!({
                "registered": is_registered,
                "pin": pin_str,
                "device_name": cfg.device_name,
                "device_uuid": PERMANENT_WEB_DEVICE_UUID,
                "ip": local_ip,
                "port": 8081,
                "url": format!("http://{local_ip}:8081/"),
                "active_count": self.active_web_viewer_count(),
                "approved_count": sessions.len(),
                "sessions": sessions
            })),
        }
    }

    pub fn has_authenticated_clients(&self) -> bool {
        self.connections
            .iter()
            .any(|e| e.value().authenticated.load(Ordering::Acquire))
    }

    pub fn broadcast_workspace(&self, uuid: &str, ws: &crate::engines::workspace_engine::Workspace) {
        let msg = WsEnvelope {
            r#type: "db_sync".to_string(),
            uuid: Some(uuid.to_string()),
            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
            payload: Some(serde_json::json!({ "workspace": ws })),
        };
        self.broadcast_all(&msg);
    }

    pub fn broadcast_live_state(&self, snapshot: &crate::plugins::live_state::LiveStateSnapshot) {
        let msg = WsEnvelope {
            r#type: "live_state".to_string(),
            uuid: None,
            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
            payload: Some(serde_json::to_value(snapshot).unwrap_or_default()),
        };
        self.broadcast_all(&msg);
    }

    fn broadcast_loopback(&self, msg: &WsEnvelope) {
        let Ok(json_str) = serde_json::to_string(msg) else {
            return;
        };
        for entry in self.connections.iter() {
            if entry.value().is_loopback {
                let _ = entry.value().tx.try_send(json_str.clone());
            }
        }
    }

    fn register_connection(
        &self,
        initially_authenticated: bool,
        is_loopback: bool,
    ) -> (u64, mpsc::Receiver<String>, Arc<AtomicBool>, Arc<AtomicBool>) {
        let conn_id = self.next_conn_id.fetch_add(1, Ordering::Relaxed);
        let (tx, rx) = mpsc::channel(CLIENT_CHANNEL_CAPACITY);
        let authenticated = Arc::new(AtomicBool::new(initially_authenticated));
        let is_web_viewer = Arc::new(AtomicBool::new(false));
        self.connections.insert(
            conn_id,
            ClientConn {
                tx,
                authenticated: authenticated.clone(),
                is_loopback,
                is_web_viewer: is_web_viewer.clone(),
            },
        );
        (conn_id, rx, authenticated, is_web_viewer)
    }

    fn unregister_connection(&self, conn_id: u64) -> bool {
        self.connections.remove(&conn_id);
        self.pending_pairings.remove(&conn_id);
        self.active_web_conns.remove(&conn_id).is_some()
    }

    pub async fn register_web_viewer_connection(&self, conn_id: u64, session_key: String) {
        self.active_web_conns.insert(conn_id, session_key);
        let cfg = self.get_web_device_config().await;
        self.context_manager
            .ensure_permanent_web_workspace(&cfg.device_name)
            .await;
        self.broadcast_web_sessions_to_loopback();
        let info_msg = self.build_web_access_info(None).await;
        self.broadcast_loopback(&info_msg);
    }

    async fn broadcast_online_client_list(&self) {
        let clients = self.list_visible_clients().await;
        let list_msg = WsEnvelope {
            r#type: "client_list".to_string(),
            uuid: None,
            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
            payload: Some(serde_json::to_value(&clients).unwrap_or_default()),
        };
        self.broadcast_all(&list_msg);
    }

    pub fn active_web_viewer_count(&self) -> usize {
        self.active_web_conns.len()
    }

    pub fn list_web_sessions(&self) -> Vec<WebSessionInfo> {
        self.approved_web_sessions
            .iter()
            .map(|e| e.value().clone())
            .collect()
    }

    fn broadcast_web_sessions_to_loopback(&self) {
        let sessions = self.list_web_sessions();
        let active_count = self.active_web_viewer_count();
        let msg = WsEnvelope {
            r#type: "web_sessions_updated".to_string(),
            uuid: None,
            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
            payload: Some(serde_json::json!({
                "active_count": active_count,
                "approved_count": sessions.len(),
                "sessions": sessions
            })),
        };
        self.broadcast_loopback(&msg);
    }

    pub async fn revoke_all_web_sessions(&self) -> usize {
        self.approved_web_sessions.clear();
        let mut revoked = 0usize;
        let viewer_ids: Vec<u64> = self
            .connections
            .iter()
            .filter(|e| e.value().is_web_viewer.load(Ordering::Acquire))
            .map(|e| *e.key())
            .collect();

        for id in viewer_ids {
            if let Some(conn) = self.connections.get(&id) {
                conn.authenticated.store(false, Ordering::Release);
            }
            self.active_web_conns.remove(&id);
            let msg = WsEnvelope {
                r#type: "auth_required".to_string(),
                uuid: None,
                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                payload: Some(serde_json::json!({ "reason": "session_revoked" })),
            };
            self.send_to(id, &msg);
            revoked += 1;
        }

        // Also reject any pending web pairings
        let pending_web_ids: Vec<u64> = self
            .pending_pairings
            .iter()
            .filter(|e| e.value().is_web_viewer)
            .map(|e| *e.key())
            .collect();
        for id in pending_web_ids {
            if let Some((_, p)) = self.pending_pairings.remove(&id) {
                let denied = WsEnvelope {
                    r#type: "auth_required".to_string(),
                    uuid: Some(p.uuid),
                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                    payload: Some(serde_json::json!({ "reason": "session_revoked" })),
                };
                self.send_to(p.conn_id, &denied);
            }
        }

        // El perfil permanente WEB-DEVICE-MAIN NO se elimina ni se desconecta al revocar sesiones activas.
        self.broadcast_web_sessions_to_loopback();
        revoked
    }

    async fn build_web_viewer_ack(&self) -> WsEnvelope {
        let cfg = self.get_web_device_config().await;
        self.context_manager
            .ensure_permanent_web_workspace(&cfg.device_name)
            .await;
        let workspaces: Vec<_> = self
            .context_manager
            .get_permanent_web_workspace_item()
            .await
            .into_iter()
            .collect();
        let local_ip = detect_local_ipv4().unwrap_or_else(|| "127.0.0.1".to_string());
        let server_name = std::env::var("COMPUTERNAME")
            .or_else(|_| std::env::var("HOSTNAME"))
            .unwrap_or_else(|_| "Stream Dock Pro PC".to_string());
        WsEnvelope {
            r#type: "web_viewer_ack".to_string(),
            uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
            payload: Some(serde_json::json!({
                "read_only": true,
                "web_ui_version": crate::transport::web_client::WEB_UI_VERSION,
                "server_name": server_name,
                "device_uuid": PERMANENT_WEB_DEVICE_UUID,
                "device_name": cfg.device_name,
                "ip": local_ip,
                "port": 8081,
                "workspaces": workspaces
            })),
        }
    }

    fn send_to(&self, conn_id: u64, msg: &WsEnvelope) {
        let Ok(json_str) = serde_json::to_string(msg) else {
            return;
        };
        if let Some(conn) = self.connections.get(&conn_id) {
            match conn.tx.try_send(json_str) {
                Ok(()) => {}
                Err(mpsc::error::TrySendError::Full(_)) => {
                    warn!("Client connection #{conn_id} send buffer full; dropping message '{}'", msg.r#type);
                }
                Err(mpsc::error::TrySendError::Closed(_)) => {
                    drop(conn);
                    self.connections.remove(&conn_id);
                }
            }
        }
    }

    fn broadcast_all(&self, msg: &WsEnvelope) {
        self.broadcast_filtered(msg, None);
    }

    fn broadcast_except(&self, exclude_conn_id: u64, msg: &WsEnvelope) {
        self.broadcast_filtered(msg, Some(exclude_conn_id));
    }

    fn broadcast_filtered(&self, msg: &WsEnvelope, exclude_conn_id: Option<u64>) {
        let Ok(json_str) = serde_json::to_string(msg) else {
            return;
        };
        let mut stale_ids = Vec::new();
        for entry in self.connections.iter() {
            let id = *entry.key();
            if exclude_conn_id == Some(id) {
                continue;
            }
            // No filtrar estado del PC ni workspaces hacia sockets LAN no autenticados
            if !entry.value().authenticated.load(Ordering::Acquire) {
                continue;
            }
            match entry.value().tx.try_send(json_str.clone()) {
                Ok(()) => {}
                Err(mpsc::error::TrySendError::Full(_)) => {
                    warn!("Client connection #{id} send buffer full during broadcast '{}'", msg.r#type);
                }
                Err(mpsc::error::TrySendError::Closed(_)) => {
                    stale_ids.push(id);
                }
            }
        }
        for id in stale_ids {
            self.connections.remove(&id);
        }
    }

    fn mark_client_connected(&self, uuid: &str) {
        self.active_client_conns
            .entry(uuid.to_string())
            .and_modify(|count| *count += 1)
            .or_insert(1);
    }

    fn mark_client_disconnected(&self, uuid: &str) -> bool {
        let mut became_zero = false;
        if let Some(mut entry) = self.active_client_conns.get_mut(uuid) {
            if *entry <= 1 {
                *entry = 0;
                became_zero = true;
            } else {
                *entry -= 1;
            }
        }
        if became_zero {
            self.active_client_conns.remove(uuid);
        }
        became_zero
    }
}

pub fn create_router(state: Arc<ServerState>) -> Router {
    Router::new()
        .route("/", get(crate::transport::web_client::index_handler))
        .route("/styles.css", get(crate::transport::web_client::styles_handler))
        .route("/app.js", get(crate::transport::web_client::script_handler))
        .route("/icon.svg", get(crate::transport::web_client::icon_handler))
        .route(
            "/manifest.json",
            get(crate::transport::web_client::manifest_handler),
        )
        .route(
            "/mcp",
            get(crate::transport::mcp_server::mcp_info_handler)
                .post(crate::transport::mcp_server::mcp_handler),
        )
        .route("/ws", get(ws_handler))
        .with_state(state)
}

/// Genera un código numérico de 6 dígitos para confirmar visualmente la conexión web en el servidor PC.
pub fn generate_verification_code() -> String {
    let bytes = uuid::Uuid::new_v4();
    let b = bytes.as_bytes();
    let num = u32::from_be_bytes([b[0], b[1], b[2], b[3]]) % 1_000_000;
    format!("{:06}", num)
}

/// Lista blanca estricta de comandos permitidos desde el navegador web (solo visualización y ejecución, sin edición).
pub fn is_web_viewer_command_allowed(msg_type: &str) -> bool {
    matches!(
        msg_type,
        "register_web_viewer"
            | "get_web_workspaces"
            | "get_workspace"
            | "action"
            | "get_system_metrics"
            | "get_audio_state"
            | "get_audio_mixer"
            | "set_device_volume"
            | "toggle_device_mute"
            | "set_app_volume"
            | "toggle_app_mute"
            | "set_mic_volume"
            | "toggle_mic_mute"
            | "set_audio_output"
            | "cycle_audio_output"
            | "set_audio_input"
            | "cycle_audio_input"
            | "voicemeeter_get_state"
            | "voicemeeter_set_param"
            | "get_live_state"
            | "tiktok_get_state"
            | "set_language"
    )
}

async fn ws_handler(
    ws: WebSocketUpgrade,
    ConnectInfo(peer_addr): ConnectInfo<SocketAddr>,
    axum::extract::State(state): axum::extract::State<Arc<ServerState>>,
) -> impl IntoResponse {
    ws.on_upgrade(move |socket| handle_socket(socket, state, peer_addr))
}

async fn handle_socket(socket: WebSocket, state: Arc<ServerState>, peer_addr: SocketAddr) {
    let is_loopback = peer_addr.ip().is_loopback();
    // Solo conexiones locales (Desktop Studio en el mismo PC) arrancan autenticadas.
    // Los clientes LAN deben autenticarse mediante `register_client` o `register_web_viewer`.
    let initially_auth = is_loopback;

    let (mut sender, mut receiver) = socket.split();
    let (conn_id, mut rx, authenticated_flag, is_web_viewer_flag) =
        state.register_connection(initially_auth, is_loopback);
    let mut registered_uuid: Option<String> = None;
    let mut client_lang = crate::utils::i18n::detect_system_lang();
    info!("New WebSocket connection #{conn_id} from {peer_addr} (loopback={is_loopback}, lang={})", client_lang.code());

    let send_task = tokio::spawn(async move {
        while let Some(json_str) = rx.recv().await {
            if sender.send(Message::Text(json_str)).await.is_err() {
                break;
            }
        }
    });

    while let Some(Ok(msg)) = receiver.next().await {
        if let Message::Text(text) = msg {
            match serde_json::from_str::<WsEnvelope>(&text) {
                Ok(envelope) => {
                    let msg_type = envelope.r#type.as_str();
                    if msg_type != "register_client"
                        && msg_type != "register_web_viewer"
                        && !authenticated_flag.load(Ordering::Acquire)
                    {
                        warn!("Rejected unauthenticated '{msg_type}' from #{conn_id} ({peer_addr})");
                        let reply = WsEnvelope {
                            r#type: "auth_required".to_string(),
                            uuid: envelope.uuid.clone(),
                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                            payload: Some(serde_json::json!({
                                "reason": if is_web_viewer_flag.load(Ordering::Acquire) {
                                    "approval_required"
                                } else {
                                    "pin_required"
                                }
                            })),
                        };
                        state.send_to(conn_id, &reply);
                        continue;
                    }

                    // Bloqueo estricto de solo lectura en servidor para sesiones de navegador web
                    if is_web_viewer_flag.load(Ordering::Acquire)
                        && !is_web_viewer_command_allowed(msg_type)
                    {
                        warn!("Blocked write/admin command '{msg_type}' from web viewer #{conn_id} ({peer_addr})");
                        let reply = WsEnvelope {
                            r#type: "action_result".to_string(),
                            uuid: envelope.uuid.clone(),
                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                            payload: Some(serde_json::json!({
                                "ok": false,
                                "action_type": msg_type,
                                "message": "Modo solo lectura: la edición está deshabilitada desde el navegador web."
                            })),
                        };
                        state.send_to(conn_id, &reply);
                        continue;
                    }

                    match msg_type {
                        "get_workspace" => {
                            let target_uuid = if is_web_viewer_flag.load(Ordering::Acquire) {
                                PERMANENT_WEB_DEVICE_UUID.to_string()
                            } else {
                                envelope.uuid.clone().unwrap_or_default()
                            };
                            if let Some(ctx_lock) = state.context_manager.get(&target_uuid) {
                                let workspace = ctx_lock.read().await.workspace.clone();
                                let reply = WsEnvelope {
                                    r#type: "db_sync".to_string(),
                                    uuid: Some(target_uuid),
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "workspace": workspace
                                    })),
                                };
                                state.send_to(conn_id, &reply);
                            }
                        }
                        "register_client" => {
                            if !is_loopback {
                                let expected_pin = state.pairing_pin.read().await.clone();
                                if let Some(expected) = expected_pin {
                                    let provided = envelope
                                        .payload
                                        .as_ref()
                                        .and_then(|p| p.get("pin"))
                                        .and_then(|v| v.as_str())
                                        .unwrap_or("");
                                    if !SecurityEngine::verify_pairing_pin(provided, &expected) {
                                        warn!("Rejected register_client from #{conn_id} ({peer_addr}): invalid or missing PIN");
                                        let reply = WsEnvelope {
                                            r#type: "auth_required".to_string(),
                                            uuid: envelope.uuid.clone(),
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(serde_json::json!({
                                                "reason": if provided.trim().is_empty() { "pin_required" } else { "invalid_pin" }
                                            })),
                                        };
                                        state.send_to(conn_id, &reply);
                                        continue;
                                    }
                                }
                            }
                            let uuid = envelope
                                .uuid
                                .clone()
                                .filter(|u| !u.trim().is_empty())
                                .unwrap_or_else(|| uuid::Uuid::new_v4().to_string());
                            let display_name = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("display_name"))
                                .and_then(|v| v.as_str())
                                .unwrap_or("Android Client")
                                .to_string();

                            // Desktop Studio approval check for new LAN devices when enabled
                            if !is_loopback
                                && state.require_approval.load(Ordering::Acquire)
                                && !state.approved_uuids.contains_key(&uuid)
                            {
                                let code = generate_verification_code();
                                state.pending_pairings.insert(
                                    conn_id,
                                    PendingPairing {
                                        conn_id,
                                        uuid: uuid.clone(),
                                        display_name: display_name.clone(),
                                        peer_ip: peer_addr.ip().to_string(),
                                        authenticated_flag: authenticated_flag.clone(),
                                        is_web_viewer: false,
                                        is_web_viewer_flag: is_web_viewer_flag.clone(),
                                        verification_code: code.clone(),
                                    },
                                );
                                let pending_msg = WsEnvelope {
                                    r#type: "pairing_pending".to_string(),
                                    uuid: Some(uuid.clone()),
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "message": "Waiting for approval on Stream Dock Pro PC",
                                        "code": code
                                    })),
                                };
                                state.send_to(conn_id, &pending_msg);

                                let prompt = WsEnvelope {
                                    r#type: "pairing_request".to_string(),
                                    uuid: Some(uuid.clone()),
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "conn_id": conn_id,
                                        "uuid": uuid,
                                        "display_name": display_name,
                                        "ip": peer_addr.ip().to_string(),
                                        "is_web_viewer": false,
                                        "verification_code": code
                                    })),
                                };
                                state.broadcast_loopback(&prompt);
                                continue;
                            }

                            authenticated_flag.store(true, Ordering::Release);
                            if let Some(lang_str) = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("lang"))
                                .and_then(|v| v.as_str())
                            {
                                if let Some(parsed_lang) = crate::utils::i18n::Lang::from_code(lang_str) {
                                    client_lang = parsed_lang;
                                }
                            }
                            info!("Registering client #{conn_id} with UUID: {uuid} ({display_name}, lang={})", client_lang.code());

                            if registered_uuid.as_deref() != Some(uuid.as_str()) {
                                if let Some(prev_uuid) = registered_uuid.replace(uuid.clone()) {
                                    if state.mark_client_disconnected(&prev_uuid) {
                                        state
                                            .context_manager
                                            .set_status(&prev_uuid, ConnectionStatus::Offline)
                                            .await;
                                    }
                                }
                                state.mark_client_connected(&uuid);
                            }

                            let ctx_lock = state
                                .context_manager
                                .get_or_create(uuid.clone(), display_name.clone());
                            let workspace = {
                                let mut ctx = ctx_lock.write().await;
                                ctx.connection_status = ConnectionStatus::Online;
                                if !display_name.is_empty() {
                                    ctx.metadata.display_name = display_name;
                                }
                                ctx.workspace.clone()
                            };

                            let ack = WsEnvelope {
                                r#type: "register_ack".to_string(),
                                uuid: Some(uuid),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::to_value(&workspace).unwrap_or_default()),
                            };
                            state.send_to(conn_id, &ack);

                            let clients = state.list_visible_clients().await;
                            let list_msg = WsEnvelope {
                                r#type: "client_list".to_string(),
                                uuid: None,
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::to_value(&clients).unwrap_or_default()),
                            };
                            state.broadcast_all(&list_msg);
                        }
                        "register_web_viewer" => {
                            is_web_viewer_flag.store(true, Ordering::Release);

                            if let Some(lang_str) = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("lang"))
                                .and_then(|v| v.as_str())
                            {
                                if let Some(parsed_lang) = crate::utils::i18n::Lang::from_code(lang_str) {
                                    client_lang = parsed_lang;
                                }
                            }

                            let web_client_id = envelope
                                .uuid
                                .clone()
                                .filter(|u| !u.trim().is_empty())
                                .unwrap_or_else(|| format!("WEBVIEW-{}", uuid::Uuid::new_v4()));
                            let display_name = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("display_name"))
                                .and_then(|v| v.as_str())
                                .filter(|s| !s.trim().is_empty())
                                .unwrap_or("Navegador Móvil")
                                .to_string();
                            let peer_ip = peer_addr.ip().to_string();
                            let session_key = format!("{web_client_id}@{peer_ip}");

                            let web_cfg = state.get_web_device_config().await;
                            let expected_pin = web_cfg
                                .pin
                                .as_deref()
                                .filter(|p| SecurityEngine::is_valid_six_digit_pin(p));
                            let Some(expected_pin) = (if web_cfg.registered { expected_pin } else { None }) else {
                                authenticated_flag.store(false, Ordering::Release);
                                warn!("Web viewer #{conn_id} ({peer_addr}) blocked: permanent web device not registered");
                                let reply = WsEnvelope {
                                    r#type: "auth_required".to_string(),
                                    uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "reason": "not_registered"
                                    })),
                                };
                                state.send_to(conn_id, &reply);
                                continue;
                            };

                            // Validar PIN persistente de 6 dígitos siempre que la sesión no esté ya aprobada
                            if !state.approved_web_sessions.contains_key(&session_key) {
                                authenticated_flag.store(false, Ordering::Release);

                                let provided_raw = envelope
                                    .payload
                                    .as_ref()
                                    .and_then(|p| p.get("pin"))
                                    .and_then(|v| v.as_str())
                                    .unwrap_or("");
                                let provided_clean: String = provided_raw
                                    .chars()
                                    .filter(|c| !c.is_whitespace() && *c != '·' && *c != '-')
                                    .collect();

                                if !SecurityEngine::verify_pairing_pin(&provided_clean, expected_pin) {
                                    warn!("Web viewer #{conn_id} ({peer_addr}) requires valid 6-digit Web PIN");
                                    let reply = WsEnvelope {
                                        r#type: "auth_required".to_string(),
                                        uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({
                                            "reason": if provided_clean.is_empty() { "pin_required" } else { "invalid_pin" }
                                        })),
                                    };
                                    state.send_to(conn_id, &reply);
                                    continue;
                                }

                                if !is_loopback {
                                    let code = generate_verification_code();
                                    state.pending_pairings.insert(
                                        conn_id,
                                        PendingPairing {
                                            conn_id,
                                            uuid: web_client_id.clone(),
                                            display_name: display_name.clone(),
                                            peer_ip: peer_ip.clone(),
                                            authenticated_flag: authenticated_flag.clone(),
                                            is_web_viewer: true,
                                            is_web_viewer_flag: is_web_viewer_flag.clone(),
                                            verification_code: code.clone(),
                                        },
                                    );
                                    info!("Web viewer #{conn_id} ({display_name} @ {peer_ip}) PIN OK -> waiting for host confirmation [code={code}]");

                                    let pending_msg = WsEnvelope {
                                        r#type: "pairing_pending".to_string(),
                                        uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({
                                            "is_web_viewer": true,
                                            "code": code,
                                            "message": "PIN verificado. Confirma el acceso en Stream Dock Pro en tu PC."
                                        })),
                                    };
                                    state.send_to(conn_id, &pending_msg);

                                    let prompt = WsEnvelope {
                                        r#type: "pairing_request".to_string(),
                                        uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({
                                            "conn_id": conn_id,
                                            "uuid": session_key,
                                            "display_name": display_name,
                                            "ip": peer_ip,
                                            "is_web_viewer": true,
                                            "verification_code": code
                                        })),
                                    };
                                    state.broadcast_loopback(&prompt);
                                    continue;
                                } else {
                                    state.approved_web_sessions.insert(
                                        session_key.clone(),
                                        WebSessionInfo {
                                            session_key: session_key.clone(),
                                            client_id: web_client_id.clone(),
                                            display_name: display_name.clone(),
                                            ip: peer_ip.clone(),
                                            approved_at_ms: chrono::Utc::now().timestamp_millis() as u64,
                                        },
                                    );
                                }
                            }

                            authenticated_flag.store(true, Ordering::Release);
                            state
                                .register_web_viewer_connection(conn_id, session_key)
                                .await;
                            info!("Authenticated read-only Web Viewer #{conn_id} ({display_name} @ {peer_ip}, loopback={is_loopback}) -> {PERMANENT_WEB_DEVICE_UUID}");
                            let ack = state.build_web_viewer_ack().await;
                            state.send_to(conn_id, &ack);
                        }
                        "get_web_workspaces" => {
                            let cfg = state.get_web_device_config().await;
                            if cfg.registered {
                                state
                                    .context_manager
                                    .ensure_permanent_web_workspace(&cfg.device_name)
                                    .await;
                            }
                            let workspaces: Vec<_> = state
                                .context_manager
                                .get_permanent_web_workspace_item()
                                .await
                                .into_iter()
                                .collect();
                            let reply = WsEnvelope {
                                r#type: "web_workspaces".to_string(),
                                uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "workspaces": workspaces
                                })),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "get_client_list" => {
                            let clients = state.list_visible_clients().await;
                            let list_msg = WsEnvelope {
                                r#type: "client_list".to_string(),
                                uuid: None,
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::to_value(&clients).unwrap_or_default()),
                            };
                            state.send_to(conn_id, &list_msg);
                        }
                        "db_sync" => {
                            let target_uuid = envelope.uuid.clone().unwrap_or_default();
                            info!("db_sync received from #{conn_id} for target ClientUUID: '{target_uuid}'");

                            if let Some(ref payload) = envelope.payload {
                                // Caso 1: Sincronización de Workspace completo
                                if let Some(ws_json) = payload.get("workspace") {
                                    match serde_json::from_value::<crate::engines::workspace_engine::Workspace>(ws_json.clone()) {
                                        Ok(mut new_ws) => {
                                            for btn in &mut new_ws.buttons {
                                                IconManager::enrich_button_icon(btn);
                                            }
                                            let ctx_lock = state
                                                .context_manager
                                                .get_or_create(target_uuid.clone(), "Android Client".to_string());
                                            let saved_ws = {
                                                let mut ctx = ctx_lock.write().await;
                                                let next_version = ctx.workspace.version.max(new_ws.version) + 1;
                                                ctx.workspace = new_ws;
                                                ctx.workspace.version = next_version;
                                                ctx.workspace.clone()
                                            };
                                            info!("✓ Full Workspace synced for UUID '{target_uuid}'. Version: {}", saved_ws.version);
                                            state.context_manager.save_workspace_async(saved_ws.clone());

                                            // Retransmitir a los demás clientes conectados (evitando eco destructivo al emisor)
                                            let sync_broadcast = WsEnvelope {
                                                r#type: "db_sync".to_string(),
                                                uuid: Some(target_uuid),
                                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                payload: Some(serde_json::json!({
                                                    "workspace": saved_ws
                                                })),
                                            };
                                            state.broadcast_except(conn_id, &sync_broadcast);
                                        }
                                        Err(err) => error!("Failed to deserialize Workspace in db_sync: {err}"),
                                    }
                                }
                                // Caso 2: Sincronización de botón individual (actualización o eliminación)
                                else if let Some(button_json) = payload.get("button") {
                                    match serde_json::from_value::<Button>(button_json.clone()) {
                                        Ok(mut btn) => {
                                            let action = payload
                                                .get("action")
                                                .and_then(|v| v.as_str())
                                                .unwrap_or("update_button");
                                            let is_delete = action == "delete_button"
                                                || (btn.action_type == "NONE"
                                                    && btn.label.trim().is_empty()
                                                    && (btn.icon_name == "none" || btn.icon_name.is_empty()));

                                            let ctx_lock = state
                                                .context_manager
                                                .get_or_create(target_uuid.clone(), "Client".to_string());

                                            if is_delete {
                                                let profile_id = btn.profile_id.clone();
                                                let removed_pos = btn.position;
                                                let cleared_btn = Button {
                                                    id: format!("btn-{profile_id}-{removed_pos}"),
                                                    profile_id: profile_id.clone(),
                                                    position: removed_pos,
                                                    label: String::new(),
                                                    icon_name: "none".to_string(),
                                                    icon_tint: None,
                                                    background_color: Some("#1E1E2E".to_string()),
                                                    font_size: None,
                                                    action_type: "NONE".to_string(),
                                                    action_value: String::new(),
                                                    is_pressed: false,
                                                    is_active_state: false,
                                                    require_confirmation: false,
                                                    is_push_to_talk: false,
                                                    long_press_action_type: None,
                                                    long_press_action_value: None,
                                                    double_tap_action_type: None,
                                                    double_tap_action_value: None,
                                                    toggle_state_enabled: false,
                                                    toggle_label: None,
                                                    toggle_color: None,
                                                    toggle_icon: None,
                                                    toggle_action_value: None,
                                                    col_span: 1,
                                                    row_span: 1,
                                                    live_widget: None,
                                                    folder_auto_return_sec: 0,
                                                    macro_steps: Vec::new(),
                                                };
                                                let saved_ws = {
                                                    let mut ctx = ctx_lock.write().await;
                                                    // Borrado no destructivo: vacía solo esta ranura sin desplazar los demás botones
                                                    ctx.workspace.buttons.retain(|b| {
                                                        !(b.profile_id == profile_id && b.position == removed_pos)
                                                    });
                                                    ctx.workspace.version += 1;
                                                    info!("✓ Cleared slot #{} in place (profile '{}') for UUID '{target_uuid}'", removed_pos + 1, profile_id);
                                                    ctx.workspace.clone()
                                                };
                                                state.context_manager.save_workspace_async(saved_ws);

                                                let sync_broadcast = WsEnvelope {
                                                    r#type: "db_sync".to_string(),
                                                    uuid: Some(target_uuid),
                                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                    payload: Some(serde_json::json!({
                                                        "action": "delete_button",
                                                        "button": cleared_btn
                                                    })),
                                                };
                                                state.broadcast_except(conn_id, &sync_broadcast);
                                            } else {
                                                IconManager::enrich_button_icon(&mut btn);
                                                let saved_ws = {
                                                    let mut ctx = ctx_lock.write().await;
                                                    if let Some(pos) = ctx.workspace.buttons.iter().position(|b| b.profile_id == btn.profile_id && b.position == btn.position) {
                                                        ctx.workspace.buttons[pos] = btn.clone();
                                                    } else {
                                                        ctx.workspace.buttons.push(btn.clone());
                                                    }
                                                    ctx.workspace.version += 1;
                                                    info!("✓ Saved button #{} (profile '{}') for UUID '{target_uuid}'", btn.position + 1, btn.profile_id);
                                                    ctx.workspace.clone()
                                                };
                                                state.context_manager.save_workspace_async(saved_ws);

                                                let sync_broadcast = WsEnvelope {
                                                    r#type: "db_sync".to_string(),
                                                    uuid: Some(target_uuid),
                                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                    payload: Some(serde_json::json!({
                                                        "action": "update_button",
                                                        "button": btn
                                                    })),
                                                };
                                                state.broadcast_except(conn_id, &sync_broadcast);
                                            }
                                        }
                                        Err(err) => error!("Failed to deserialize Button in db_sync: {err}"),
                                    }
                                }
                            }
                        }
                        "obs_config" => {
                            if let Some(ref payload) = envelope.payload {
                                let host = payload
                                    .get("host")
                                    .and_then(|v| v.as_str())
                                    .unwrap_or("127.0.0.1")
                                    .to_string();
                                let port = payload
                                    .get("port")
                                    .and_then(|v| v.as_u64())
                                    .unwrap_or(4455) as u16;
                                let password = payload
                                    .get("password")
                                    .and_then(|v| v.as_str())
                                    .unwrap_or("")
                                    .to_string();
                                crate::plugins::obs_websocket::ObsWebsocketPlugin::set_config(
                                    host, port, password,
                                );
                            }
                        }
                        "obs_get_scenes" => {
                            if let Some(ref payload) = envelope.payload {
                                if payload.get("host").is_some()
                                    || payload.get("port").is_some()
                                    || payload.get("password").is_some()
                                {
                                    let current =
                                        crate::plugins::obs_websocket::ObsWebsocketPlugin::get_config();
                                    let host = payload
                                        .get("host")
                                        .and_then(|v| v.as_str())
                                        .unwrap_or(&current.host)
                                        .to_string();
                                    let port = payload
                                        .get("port")
                                        .and_then(|v| v.as_u64())
                                        .map(|p| p as u16)
                                        .unwrap_or(current.port);
                                    let password = payload
                                        .get("password")
                                        .and_then(|v| v.as_str())
                                        .unwrap_or(&current.password)
                                        .to_string();
                                    crate::plugins::obs_websocket::ObsWebsocketPlugin::set_config(
                                        host, port, password,
                                    );
                                }
                            }

                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let scenes = match crate::plugins::obs_websocket::ObsWebsocketPlugin::fetch_scenes_and_sources().await {
                                    Ok(list) if !list.is_empty() => list,
                                    Ok(_) | Err(_) => vec![
                                        "Escena Principal".to_string(),
                                        "START_RECORD".to_string(),
                                        "START_STREAM".to_string(),
                                        "TOGGLE_MUTE".to_string(),
                                    ],
                                };

                                let reply = WsEnvelope {
                                    r#type: "obs_scenes_list".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "scenes": scenes
                                    })),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "set_language" => {
                            if let Some(lang_str) = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("lang"))
                                .and_then(|v| v.as_str())
                            {
                                if let Some(parsed) = crate::utils::i18n::Lang::from_code(lang_str) {
                                    client_lang = parsed;
                                    info!("Updated client #{conn_id} language to {}", client_lang.code());
                                }
                            }
                        }
                        "get_system_metrics" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let metrics = tokio::task::spawn_blocking(
                                    crate::plugins::system_monitor::SystemMonitorPlugin::get_snapshot,
                                )
                                .await;
                                if let Ok(snapshot) = metrics {
                                    let reply = WsEnvelope {
                                        r#type: "system_metrics".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: serde_json::to_value(&snapshot).ok(),
                                    };
                                    state_clone.send_to(conn_id, &reply);
                                }
                            });
                        }
                        "get_processes" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            let known_icons: std::collections::HashSet<String> = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("known_icons"))
                                .and_then(|v| v.as_array())
                                .map(|arr| {
                                    arr.iter()
                                        .filter_map(|item| item.as_str().map(|s| s.to_string()))
                                        .collect()
                                })
                                .unwrap_or_default();
                            tokio::spawn(async move {
                                let snapshot = tokio::task::spawn_blocking(move || {
                                    crate::plugins::task_manager::TaskManagerPlugin::get_process_snapshot(
                                        &known_icons,
                                    )
                                })
                                .await
                                .unwrap_or(crate::plugins::task_manager::ProcessSnapshot {
                                    processes: Vec::new(),
                                    icons: std::collections::HashMap::new(),
                                });
                                let reply = WsEnvelope {
                                    r#type: "process_list".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "processes": snapshot.processes,
                                        "icons": snapshot.icons,
                                    })),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "kill_process" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            let pid = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("pid"))
                                .and_then(|v| v.as_u64())
                                .map(|p| p as u32);
                            let known_icons: std::collections::HashSet<String> = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("known_icons"))
                                .and_then(|v| v.as_array())
                                .map(|arr| {
                                    arr.iter()
                                        .filter_map(|item| item.as_str().map(|s| s.to_string()))
                                        .collect()
                                })
                                .unwrap_or_default();
                            tokio::spawn(async move {
                                if let Some(pid) = pid {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::task_manager::TaskManagerPlugin::kill_process(pid)
                                    })
                                    .await;
                                }
                                tokio::time::sleep(tokio::time::Duration::from_millis(150)).await;
                                let snapshot = tokio::task::spawn_blocking(move || {
                                    crate::plugins::task_manager::TaskManagerPlugin::get_process_snapshot(
                                        &known_icons,
                                    )
                                })
                                .await
                                .unwrap_or(crate::plugins::task_manager::ProcessSnapshot {
                                    processes: Vec::new(),
                                    icons: std::collections::HashMap::new(),
                                });
                                let reply = WsEnvelope {
                                    r#type: "process_list".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "processes": snapshot.processes,
                                        "icons": snapshot.icons,
                                    })),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "voicemeeter_get_state" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let vm_state = tokio::task::spawn_blocking(
                                    crate::plugins::voicemeeter::VoicemeeterPlugin::get_state,
                                )
                                .await
                                .unwrap_or_else(|_| serde_json::json!({ "available": false, "connected": false }));
                                let reply = WsEnvelope {
                                    r#type: "voicemeeter_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(vm_state),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "voicemeeter_set_param" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            let payload = envelope.payload.clone();
                            tokio::spawn(async move {
                                if let Some(ref payload) = payload {
                                    if let Some(param) = payload.get("param").and_then(|v| v.as_str()).map(|s| s.to_string()) {
                                        if let Some(val) = payload.get("value").and_then(|v| v.as_f64()) {
                                            let _ = tokio::task::spawn_blocking(move || {
                                                crate::plugins::voicemeeter::VoicemeeterPlugin::set_parameter_float(&param, val as f32)
                                            })
                                            .await;
                                        } else if payload.get("action").and_then(|v| v.as_str()) == Some("toggle") {
                                            let _ = tokio::task::spawn_blocking(move || {
                                                crate::plugins::voicemeeter::VoicemeeterPlugin::toggle_parameter(&param)
                                            })
                                            .await;
                                        }
                                    }
                                }
                                tokio::time::sleep(tokio::time::Duration::from_millis(50)).await;
                                let vm_state = tokio::task::spawn_blocking(
                                    crate::plugins::voicemeeter::VoicemeeterPlugin::get_state,
                                )
                                .await
                                .unwrap_or_else(|_| serde_json::json!({ "available": false, "connected": false }));
                                let reply = WsEnvelope {
                                    r#type: "voicemeeter_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(vm_state),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "get_audio_state" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let audio = tokio::task::spawn_blocking(
                                    crate::plugins::win32_input::Win32InputPlugin::get_audio_state,
                                )
                                .await
                                .unwrap_or_else(|_| {
                                    serde_json::json!({
                                        "pc_volume_percent": 80,
                                        "pc_muted": false,
                                        "spotify_volume_percent": 85,
                                        "spotify_muted": false,
                                        "spotify_running": false
                                    })
                                });
                                let reply = WsEnvelope {
                                    r#type: "audio_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(audio),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "set_active_profile" => {
                            let target_uuid = envelope.uuid.clone().unwrap_or_default();
                            if let Some(profile_id) = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("active_profile_id"))
                                .and_then(|v| v.as_str())
                                .filter(|s| !s.is_empty())
                                .map(|s| s.to_string())
                            {
                                if let Some(ctx_lock) = state.context_manager.get(&target_uuid) {
                                    let saved_ws = {
                                        let mut ctx = ctx_lock.write().await;
                                        if ctx.workspace.profiles.iter().any(|p| p.id == profile_id) {
                                            ctx.workspace.active_profile_id = profile_id.clone();
                                            ctx.workspace.version += 1;
                                            Some(ctx.workspace.clone())
                                        } else {
                                            None
                                        }
                                    };
                                    if let Some(ws) = saved_ws {
                                        state.context_manager.save_workspace_async(ws);
                                        let relay = WsEnvelope {
                                            r#type: "set_active_profile".to_string(),
                                            uuid: Some(target_uuid),
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(serde_json::json!({
                                                "active_profile_id": profile_id
                                            })),
                                        };
                                        state.broadcast_except(conn_id, &relay);
                                    }
                                }
                            }
                        }
                        "get_security_config" => {
                            if !is_loopback {
                                warn!("Ignored get_security_config from non-loopback #{conn_id} ({peer_addr})");
                                continue;
                            }
                            let pin_enabled = state.pairing_pin.read().await.is_some();
                            let reply = WsEnvelope {
                                r#type: "security_config".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "pin_enabled": pin_enabled
                                })),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "set_pairing_pin" => {
                            if !is_loopback {
                                warn!("Rejected set_pairing_pin from non-loopback #{conn_id} ({peer_addr})");
                                continue;
                            }
                            let new_pin = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("pin"))
                                .and_then(|v| v.as_str())
                                .map(|s| s.trim().to_string())
                                .filter(|s| !s.is_empty());
                            {
                                let mut guard = state.pairing_pin.write().await;
                                *guard = new_pin.clone();
                            }
                            let pin_enabled = new_pin.is_some();
                            let persist_pin = new_pin.clone();
                            tokio::task::spawn_blocking(move || {
                                if let Err(err) = SecurityEngine::save_pairing_pin(persist_pin.as_deref()) {
                                    error!("Failed to save security.json: {err}");
                                }
                            });
                            info!("LAN Pairing PIN updated from loopback (enabled={pin_enabled})");
                            let reply = WsEnvelope {
                                r#type: "security_config".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "pin_enabled": pin_enabled
                                })),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "tiktok_get_state" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let tt_state =
                                    crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin::get_state()
                                        .await;
                                let reply = WsEnvelope {
                                    r#type: "tiktok_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&tt_state).unwrap_or_default()),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "action" => {
                            if let Some(payload) = envelope.payload {
                                let action_type = payload["action_type"].as_str().unwrap_or_default().to_string();
                                let action_value = payload["action_value"].as_str().unwrap_or_default().to_string();
                                let event = payload
                                    .get("event")
                                    .and_then(|v| v.as_str())
                                    .unwrap_or("press")
                                    .to_string();
                                let position = payload.get("position").and_then(|v| v.as_u64());
                                let profile_id = payload
                                    .get("profile_id")
                                    .and_then(|v| v.as_str())
                                    .map(|s| s.to_string());
                                let payload_macro_steps: Option<Vec<crate::engines::workspace_engine::MacroStep>> =
                                    payload
                                        .get("macro_steps")
                                        .and_then(|v| serde_json::from_value(v.clone()).ok());

                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let exec_result = if event.eq_ignore_ascii_case("up") {
                                        ActionEngine::execute_release_action(&action_type, &action_value).await
                                    } else if action_type.eq_ignore_ascii_case("MULTI_ACTION") {
                                        let mut resolved_steps = payload_macro_steps.unwrap_or_default();
                                        if resolved_steps.is_empty() && !action_value.trim().is_empty() {
                                            resolved_steps = ActionEngine::parse_macro_steps(&action_value).unwrap_or_default();
                                        }
                                        if resolved_steps.is_empty() {
                                            if let (Some(uuid), Some(prof_id), Some(pos)) =
                                                (&target_uuid, &profile_id, position)
                                            {
                                                if let Some(ctx_lock) = state_clone.context_manager.get(uuid) {
                                                    let ctx = ctx_lock.read().await;
                                                    if let Some(btn) = ctx.workspace.buttons.iter().find(|b| {
                                                        b.profile_id == *prof_id && b.position as u64 == pos
                                                    }) {
                                                        resolved_steps = btn.macro_steps.clone();
                                                    }
                                                }
                                            }
                                        }
                                        ActionEngine::execute_multi_action(&resolved_steps).await
                                    } else {
                                        ActionEngine::execute_action(&action_type, &action_value).await
                                    };

                                    let is_continuous_slider = action_value.starts_with("PC_SET_VOL:")
                                        || action_value.starts_with("SPOTIFY_SET_VOL:")
                                        || action_value.starts_with("VOLUME_SLIDER_VM_")
                                        || action_value.starts_with("DEVICE_VOL:")
                                        || action_value.starts_with("APP_VOL:")
                                        || action_value.starts_with("MIC_SET_VOL:")
                                        || (action_value.starts_with("VOLUME_SLIDER_DEVICE:")
                                            && action_value.rsplit_once(':').and_then(|(_, p)| p.parse::<u8>().ok()).is_some())
                                        || (action_value.starts_with("VOLUME_SLIDER_APP:")
                                            && action_value.rsplit_once(':').and_then(|(_, p)| p.parse::<u8>().ok()).is_some())
                                        || (action_value.starts_with("VOLUME_SLIDER_MIC:")
                                            && action_value.rsplit_once(':').and_then(|(_, p)| p.parse::<u8>().ok()).is_some());

                                    match &exec_result {
                                        Ok(_) => {
                                            info!("Action executed ({event}): {action_type} -> {action_value}");
                                        }
                                        Err(err) => {
                                            error!("Action execution failed ({event}): {err}");
                                        }
                                    }

                                    // Enviar feedback estructurado al cliente que disparó la acción (salvo arrastre continuo de faders)
                                    if !is_continuous_slider {
                                        let localized_err = exec_result.as_ref().err().map(|err| {
                                            crate::utils::i18n::localize_server_error(client_lang, err)
                                        });
                                        let result_msg = WsEnvelope {
                                            r#type: "action_result".to_string(),
                                            uuid: target_uuid.clone(),
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(serde_json::json!({
                                                "ok": exec_result.is_ok(),
                                                "position": position,
                                                "profile_id": profile_id,
                                                "action_type": action_type,
                                                "action_value": action_value,
                                                "message": localized_err
                                            })),
                                        };
                                        state_clone.send_to(conn_id, &result_msg);
                                    }

                                    if exec_result.is_ok() {
                                        let is_tiktok = action_type == "TIKTOK_LIVE_STUDIO"
                                            || (action_type == "MULTI_ACTION" && action_value.contains("TIKTOK_LIVE_STUDIO"));
                                        let is_voicemeeter = action_type == "VOICEMEETER"
                                            || action_type == "VOICEMEETER_CONTROL"
                                            || action_value.starts_with("VOICEMEETER_")
                                            || (action_type == "MULTI_ACTION" && action_value.contains("VOICEMEETER"));
                                        let is_audio_toggle = action_type == "MEDIA_CONTROL"
                                            && matches!(
                                                action_value.as_str(),
                                                "VOLUME_MUTE" | "SPOTIFY_MUTE" | "VOLUME_UP" | "VOLUME_DOWN" | "SPOTIFY_VOL_UP" | "SPOTIFY_VOL_DOWN"
                                            );
                                        let is_audio_mixer_change = (action_type == "AUDIO_MIXER"
                                            || action_value.starts_with("CYCLE_AUDIO_")
                                            || action_value.starts_with("SET_AUDIO_")
                                            || action_value.starts_with("DEVICE_MUTE:")
                                            || action_value.starts_with("APP_MUTE:")
                                            || action_value == "MIC_MUTE_TOGGLE"
                                            || action_value.starts_with("VOLUME_SLIDER_DEVICE:")
                                            || action_value.starts_with("VOLUME_SLIDER_APP:")
                                            || action_value.starts_with("VOLUME_SLIDER_MIC"))
                                            && !is_continuous_slider;

                                        if is_tiktok {
                                            tokio::time::sleep(tokio::time::Duration::from_millis(120)).await;
                                            let tt_state =
                                                crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin::get_state()
                                                    .await;
                                            let reply = WsEnvelope {
                                                r#type: "tiktok_state".to_string(),
                                                uuid: target_uuid.clone(),
                                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                payload: Some(serde_json::to_value(&tt_state).unwrap_or_default()),
                                            };
                                            state_clone.broadcast_all(&reply);
                                        }
                                        if is_voicemeeter && !is_continuous_slider {
                                            tokio::time::sleep(tokio::time::Duration::from_millis(50)).await;
                                            let vm_state = tokio::task::spawn_blocking(
                                                crate::plugins::voicemeeter::VoicemeeterPlugin::get_state,
                                            )
                                            .await
                                            .unwrap_or_else(|_| serde_json::json!({ "available": false, "connected": false }));
                                            let reply = WsEnvelope {
                                                r#type: "voicemeeter_state".to_string(),
                                                uuid: target_uuid.clone(),
                                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                payload: Some(vm_state),
                                            };
                                            state_clone.broadcast_all(&reply);
                                        }
                                        if is_audio_toggle {
                                            tokio::time::sleep(tokio::time::Duration::from_millis(60)).await;
                                            let audio = tokio::task::spawn_blocking(
                                                crate::plugins::win32_input::Win32InputPlugin::get_audio_state,
                                            )
                                            .await
                                            .ok();
                                            if let Some(audio_json) = audio {
                                                let reply = WsEnvelope {
                                                    r#type: "audio_state".to_string(),
                                                    uuid: target_uuid.clone(),
                                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                    payload: Some(audio_json),
                                                };
                                                state_clone.broadcast_all(&reply);
                                            }
                                        }
                                        if is_audio_mixer_change {
                                            tokio::time::sleep(tokio::time::Duration::from_millis(60)).await;
                                            let snap = tokio::task::spawn_blocking(
                                                crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                            )
                                            .await
                                            .unwrap_or_default();
                                            let reply = WsEnvelope {
                                                r#type: "audio_mixer_state".to_string(),
                                                uuid: target_uuid,
                                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                            };
                                            state_clone.broadcast_all(&reply);
                                        }
                                    }
                                });
                            }
                        }
                        "get_audio_mixer" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "set_app_volume" => {
                            if let Some(p) = envelope.payload {
                                let pid = p.get("pid").and_then(|v| v.as_u64()).map(|v| v as u32);
                                let proc_name = p.get("process_name").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let vol = p.get("volume").and_then(|v| v.as_u64()).unwrap_or(50) as u8;
                                tokio::task::spawn_blocking(move || {
                                    let name_opt = if proc_name.is_empty() { None } else { Some(proc_name.as_str()) };
                                    let _ = crate::plugins::audio_mixer::AudioMixerPlugin::set_app_volume(pid, name_opt, vol);
                                });
                            }
                        }
                        "toggle_app_mute" => {
                            if let Some(p) = envelope.payload {
                                let pid = p.get("pid").and_then(|v| v.as_u64()).map(|v| v as u32);
                                let proc_name = p.get("process_name").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        let name_opt = if proc_name.is_empty() { None } else { Some(proc_name.as_str()) };
                                        crate::plugins::audio_mixer::AudioMixerPlugin::toggle_app_mute(pid, name_opt, None)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "toggle_mic_mute" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let _ = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::toggle_mic_mute,
                                )
                                .await;
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "set_mic_volume" => {
                            if let Some(p) = envelope.payload {
                                let vol = p.get("volume").and_then(|v| v.as_u64()).unwrap_or(50) as u8;
                                tokio::task::spawn_blocking(move || {
                                    let _ = crate::plugins::audio_mixer::AudioMixerPlugin::set_mic_volume(vol);
                                });
                            }
                        }
                        "set_audio_output" => {
                            if let Some(p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::audio_mixer::AudioMixerPlugin::set_default_output(&device_id)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "cycle_audio_output" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let _ = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::cycle_default_output,
                                )
                                .await;
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "set_audio_input" => {
                            if let Some(p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::audio_mixer::AudioMixerPlugin::set_default_input(&device_id)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "cycle_audio_input" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let _ = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::cycle_default_input,
                                )
                                .await;
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "set_device_volume" => {
                            if let Some(p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let vol = p.get("volume").and_then(|v| v.as_u64()).unwrap_or(50) as u8;
                                tokio::task::spawn_blocking(move || {
                                    let _ = crate::plugins::audio_mixer::AudioMixerPlugin::set_device_volume(&device_id, vol);
                                });
                            }
                        }
                        "toggle_device_mute" => {
                            if let Some(p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let explicit_mute = p.get("muted").and_then(|v| v.as_bool());
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::audio_mixer::AudioMixerPlugin::toggle_device_mute(&device_id, explicit_mute)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "list_soundboard_devices" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let devices = tokio::task::spawn_blocking(
                                    crate::plugins::soundboard::SoundboardPlugin::list_wave_output_devices,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "soundboard_devices".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({ "devices": devices })),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "get_live_state" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let snap = crate::plugins::live_state::LiveStatePlugin::collect().await;
                                let reply = WsEnvelope {
                                    r#type: "live_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "get_pairing_info" => {
                            let local_ip = detect_local_ipv4().unwrap_or_else(|| "127.0.0.1".to_string());
                            let pin_guard = state.pairing_pin.read().await;
                            let pin_enabled = pin_guard.is_some();
                            let pin_value = if is_loopback { pin_guard.clone() } else { None };
                            drop(pin_guard);
                            let require_approval = state.require_approval.load(Ordering::Acquire);
                            let qr_uri = if let Some(ref pin) = pin_value {
                                format!("streamdock://connect?host={local_ip}&port=8081&pin={pin}")
                            } else {
                                format!("streamdock://connect?host={local_ip}&port=8081")
                            };
                            let web_url = if let Some(ref pin) = pin_value {
                                format!("http://{local_ip}:8081/?pin={pin}")
                            } else {
                                format!("http://{local_ip}:8081/")
                            };
                            let mcp_url = format!("http://{local_ip}:8081/mcp");
                            let reply = WsEnvelope {
                                r#type: "pairing_info".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "host": local_ip,
                                    "port": 8081,
                                    "pin_enabled": pin_enabled,
                                    "pin": pin_value,
                                    "require_approval": require_approval,
                                    "android_qr_uri": qr_uri,
                                    "web_url": web_url,
                                    "mcp_url": mcp_url
                                })),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "set_pairing_approval_mode" => {
                            if !is_loopback {
                                continue;
                            }
                            let enabled = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("require_approval"))
                                .and_then(|v| v.as_bool())
                                .unwrap_or(false);
                            state.require_approval.store(enabled, Ordering::Release);
                            let reply = WsEnvelope {
                                r#type: "security_config".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "pin_enabled": state.pairing_pin.read().await.is_some(),
                                    "require_approval": enabled
                                })),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "pairing_decision" => {
                            if !is_loopback {
                                continue;
                            }
                            let target_conn_id = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("conn_id"))
                                .and_then(|v| v.as_u64())
                                .unwrap_or(0);
                            let approved = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("approved"))
                                .and_then(|v| v.as_bool())
                                .unwrap_or(false);
                            if let Some((_, pending)) = state.pending_pairings.remove(&target_conn_id) {
                                if approved {
                                    if pending.is_web_viewer {
                                        let session_key = format!("{}@{}", pending.uuid, pending.peer_ip);
                                        state.approved_web_sessions.insert(
                                            session_key.clone(),
                                            WebSessionInfo {
                                                session_key: session_key.clone(),
                                                client_id: pending.uuid.clone(),
                                                display_name: pending.display_name.clone(),
                                                ip: pending.peer_ip.clone(),
                                                approved_at_ms: chrono::Utc::now().timestamp_millis() as u64,
                                            },
                                        );
                                        pending.is_web_viewer_flag.store(true, Ordering::Release);
                                        pending.authenticated_flag.store(true, Ordering::Release);
                                        state
                                            .register_web_viewer_connection(
                                                pending.conn_id,
                                                session_key,
                                            )
                                            .await;
                                        info!(
                                            "Host APPROVED web viewer #{} ({} @ {}) -> {PERMANENT_WEB_DEVICE_UUID}",
                                            pending.conn_id, pending.display_name, pending.peer_ip
                                        );
                                        let ack = state.build_web_viewer_ack().await;
                                        state.send_to(pending.conn_id, &ack);
                                    } else {
                                        state.approved_uuids.insert(pending.uuid.clone(), ());
                                        pending.authenticated_flag.store(true, Ordering::Release);
                                        state.mark_client_connected(&pending.uuid);
                                        let ctx_lock = state
                                            .context_manager
                                            .get_or_create(pending.uuid.clone(), pending.display_name.clone());
                                        let workspace = {
                                            let mut ctx = ctx_lock.write().await;
                                            ctx.connection_status = ConnectionStatus::Online;
                                            ctx.workspace.clone()
                                        };
                                        let ack = WsEnvelope {
                                            r#type: "register_ack".to_string(),
                                            uuid: Some(pending.uuid),
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(serde_json::to_value(&workspace).unwrap_or_default()),
                                        };
                                        state.send_to(pending.conn_id, &ack);
                                        let clients = state.list_visible_clients().await;
                                        let list_msg = WsEnvelope {
                                            r#type: "client_list".to_string(),
                                            uuid: None,
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(serde_json::to_value(&clients).unwrap_or_default()),
                                        };
                                        state.broadcast_all(&list_msg);
                                    }
                                } else {
                                    info!(
                                        "Host DENIED pairing #{} ({} @ {}, web={})",
                                        pending.conn_id, pending.display_name, pending.peer_ip, pending.is_web_viewer
                                    );
                                    let denied = WsEnvelope {
                                        r#type: "auth_required".to_string(),
                                        uuid: Some(pending.uuid),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({ "reason": "denied_by_host" })),
                                    };
                                    state.send_to(pending.conn_id, &denied);
                                }
                            }
                        }
                        "get_web_sessions" => {
                            if !is_loopback {
                                continue;
                            }
                            let sessions = state.list_web_sessions();
                            let reply = WsEnvelope {
                                r#type: "web_sessions_updated".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "active_count": state.active_web_viewer_count(),
                                    "approved_count": sessions.len(),
                                    "sessions": sessions
                                })),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "get_web_access_info" => {
                            if !is_loopback {
                                warn!("Rejected get_web_access_info from non-loopback #{conn_id}");
                                continue;
                            }
                            let reply = state.build_web_access_info(envelope.uuid.clone()).await;
                            state.send_to(conn_id, &reply);
                        }
                        "register_web_device" | "update_web_pin" => {
                            if !is_loopback {
                                warn!("Rejected {msg_type} from non-loopback #{conn_id}");
                                continue;
                            }
                            let pin = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("pin"))
                                .and_then(|v| v.as_str())
                                .unwrap_or("");
                            let device_name = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("device_name"))
                                .and_then(|v| v.as_str());
                            match state
                                .register_or_update_web_device(pin, device_name, true)
                                .await
                            {
                                Ok(cfg) => {
                                    info!(
                                        "Saved permanent Web Device registration ({msg_type}): '{}' [{}]",
                                        cfg.device_name, PERMANENT_WEB_DEVICE_UUID
                                    );
                                    let info_msg = state
                                        .build_web_access_info(envelope.uuid.clone())
                                        .await;
                                    state.broadcast_loopback(&info_msg);
                                }
                                Err(err_msg) => {
                                    warn!("Failed {msg_type} from loopback: {err_msg}");
                                    let err_env = WsEnvelope {
                                        r#type: "web_access_error".to_string(),
                                        uuid: envelope.uuid.clone(),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({ "message": err_msg })),
                                    };
                                    state.send_to(conn_id, &err_env);
                                }
                            }
                        }
                        "unregister_web_device" => {
                            if !is_loopback {
                                warn!("Rejected unregister_web_device from non-loopback #{conn_id}");
                                continue;
                            }
                            match state.unregister_web_device(true).await {
                                Ok(_) => {
                                    info!("Unregistered permanent Web Device from loopback");
                                    let info_msg = state
                                        .build_web_access_info(envelope.uuid.clone())
                                        .await;
                                    state.broadcast_loopback(&info_msg);
                                }
                                Err(err_msg) => {
                                    let err_env = WsEnvelope {
                                        r#type: "web_access_error".to_string(),
                                        uuid: envelope.uuid.clone(),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({ "message": err_msg })),
                                    };
                                    state.send_to(conn_id, &err_env);
                                }
                            }
                        }
                        "revoke_web_sessions" => {
                            if !is_loopback {
                                warn!("Rejected revoke_web_sessions from non-loopback #{conn_id}");
                                continue;
                            }
                            let revoked = state.revoke_all_web_sessions().await;
                            info!("Revoked all web viewer sessions from loopback (disconnected={revoked})");
                            let info_msg = state.build_web_access_info(envelope.uuid.clone()).await;
                            state.broadcast_loopback(&info_msg);
                        }
                        "get_ai_config" => {
                            if !is_loopback {
                                continue;
                            }
                            let cfg = crate::plugins::web_automation::WebAutomationPlugin::load_ai_config();
                            let reply = WsEnvelope {
                                r#type: "ai_config".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::to_value(&cfg).unwrap_or_default()),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "save_ai_config" => {
                            if !is_loopback {
                                continue;
                            }
                            if let Some(p) = envelope.payload {
                                if let Ok(cfg) = serde_json::from_value::<crate::plugins::web_automation::AiConfig>(p) {
                                    let _ = crate::plugins::web_automation::WebAutomationPlugin::save_ai_config(&cfg);
                                }
                            }
                        }
                        "get_twitch_config" => {
                            if !is_loopback {
                                continue;
                            }
                            let cfg = crate::plugins::integrations::IntegrationsPlugin::load_twitch_config();
                            let reply = WsEnvelope {
                                r#type: "twitch_config".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::to_value(&cfg).unwrap_or_default()),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "save_twitch_config" => {
                            if !is_loopback {
                                continue;
                            }
                            if let Some(p) = envelope.payload {
                                if let Ok(cfg) = serde_json::from_value::<crate::plugins::integrations::TwitchConfig>(p) {
                                    let _ = crate::plugins::integrations::IntegrationsPlugin::save_twitch_config(&cfg);
                                }
                            }
                        }
                        _ => {
                            warn!("Unhandled WebSocket message type: {}", envelope.r#type);
                        }
                    }
                }
                Err(err) => {
                    error!("Failed to parse WsEnvelope: {err} | Message: {text}");
                }
            }
        }
    }

    if state.unregister_connection(conn_id) {
        state.broadcast_web_sessions_to_loopback();
        let info_msg = state.build_web_access_info(None).await;
        state.broadcast_loopback(&info_msg);
    }
    if let Some(uuid) = registered_uuid {
        if state.mark_client_disconnected(&uuid) {
            if state
                .context_manager
                .set_status(&uuid, ConnectionStatus::Offline)
                .await
            {
                let clients = state.list_visible_clients().await;
                let list_msg = WsEnvelope {
                    r#type: "client_list".to_string(),
                    uuid: None,
                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                    payload: Some(serde_json::to_value(&clients).unwrap_or_default()),
                };
                state.broadcast_all(&list_msg);
            }
        }
    }
    info!("WebSocket connection #{conn_id} closed");
    send_task.abort();
}

/// Resolves the primary local LAN IPv4 address using a non-transmitting UDP route lookup.
pub fn detect_local_ipv4() -> Option<String> {
    let socket = std::net::UdpSocket::bind("0.0.0.0:0").ok()?;
    socket.connect("8.8.8.8:80").ok()?;
    match socket.local_addr().ok()?.ip() {
        std::net::IpAddr::V4(v4) if !v4.is_loopback() => Some(v4.to_string()),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::transport::web_client;

    #[test]
    fn verification_code_is_always_six_digits() {
        for _ in 0..20 {
            let code = generate_verification_code();
            assert_eq!(code.len(), 6);
            assert!(code.chars().all(|c| c.is_ascii_digit()));
        }
    }

    #[test]
    fn web_viewer_command_allowlist_blocks_all_editing_and_admin_commands() {
        // Allowed read/execute commands
        for allowed in [
            "register_web_viewer",
            "get_web_workspaces",
            "get_workspace",
            "action",
            "get_system_metrics",
            "get_audio_state",
            "get_audio_mixer",
            "set_device_volume",
            "toggle_device_mute",
            "set_app_volume",
            "toggle_app_mute",
            "set_mic_volume",
            "toggle_mic_mute",
            "set_audio_output",
            "cycle_audio_output",
            "set_audio_input",
            "cycle_audio_input",
            "voicemeeter_get_state",
            "voicemeeter_set_param",
            "get_live_state",
            "tiktok_get_state",
            "set_language",
        ] {
            assert!(
                is_web_viewer_command_allowed(allowed),
                "Expected '{allowed}' to be allowed for web viewer"
            );
        }

        // Strictly blocked write/edit/admin commands
        for blocked in [
            "db_sync",
            "obs_config",
            "set_pairing_pin",
            "set_pairing_approval_mode",
            "pairing_decision",
            "kill_process",
            "set_active_profile",
            "save_ai_config",
            "save_twitch_config",
            "revoke_web_sessions",
            "register_web_device",
            "update_web_pin",
            "unregister_web_device",
            "get_web_access_info",
            "register_client",
        ] {
            assert!(
                !is_web_viewer_command_allowed(blocked),
                "Expected '{blocked}' to be BLOCKED for web viewer"
            );
        }
    }

    #[tokio::test]
    async fn permanent_web_device_persists_across_browser_disconnect_and_revoke() {
        let manager = ContextManager::new();
        let _real = manager.get_or_create("android-1".to_string(), "Pixel 9".to_string());
        manager.set_status("android-1", ConnectionStatus::Online).await;

        let state = ServerState::new(manager);

        // Before registration, only Android device appears
        let before = state.list_visible_clients().await;
        assert_eq!(before.len(), 1);
        assert_eq!(before[0].uuid, "android-1");

        // Invalid PIN must fail
        assert!(state
            .register_or_update_web_device("1234", None, false)
            .await
            .is_err());
        assert!(state
            .register_or_update_web_device("12ab56", None, false)
            .await
            .is_err());

        // Valid 6-digit PIN registers the permanent Web Device
        let cfg = state
            .register_or_update_web_device("482915", None, false)
            .await
            .expect("6-digit PIN should succeed");
        assert!(cfg.registered);
        assert_eq!(cfg.pin.as_deref(), Some("482915"));
        assert_eq!(cfg.device_name, DEFAULT_WEB_DEVICE_NAME);

        // Visible clients now include WEB-DEVICE-MAIN even with 0 browsers connected
        let after_reg = state.list_visible_clients().await;
        assert_eq!(after_reg.len(), 2);
        let web_dev = after_reg
            .iter()
            .find(|c| c.uuid == PERMANENT_WEB_DEVICE_UUID)
            .expect("permanent web device should be visible");
        assert_eq!(web_dev.display_name, DEFAULT_WEB_DEVICE_NAME);
        assert_eq!(web_dev.status, "Online");

        // Add a custom button to WEB-DEVICE-MAIN
        {
            let ctx = state.context_manager.get(PERMANENT_WEB_DEVICE_UUID).unwrap();
            let mut guard = ctx.write().await;
            let btn: Button = serde_json::from_value(serde_json::json!({
                "id": "btn-1",
                "profile_id": "default",
                "position": 0,
                "label": "Mi Escena OBS",
                "action_type": "OBS_SCENE_SWITCH",
                "action_value": "Escena 1"
            }))
            .expect("valid test button");
            guard.workspace.buttons.push(btn);
        }

        // Simulate browser connect + revoke
        let (conn_id, mut rx, auth_flag, web_flag) = state.register_connection(false, false);
        web_flag.store(true, Ordering::Release);
        auth_flag.store(true, Ordering::Release);
        state.approved_web_sessions.insert(
            "WEBVIEW-1@192.168.1.50".to_string(),
            WebSessionInfo {
                session_key: "WEBVIEW-1@192.168.1.50".to_string(),
                client_id: "WEBVIEW-1".to_string(),
                display_name: "Chrome · Android".to_string(),
                ip: "192.168.1.50".to_string(),
                approved_at_ms: 1,
            },
        );
        state
            .register_web_viewer_connection(conn_id, "WEBVIEW-1@192.168.1.50".to_string())
            .await;
        assert_eq!(state.active_web_viewer_count(), 1);

        while rx.try_recv().is_ok() {}

        // Revoking sessions kicks active browser, but WEB-DEVICE-MAIN & its buttons stay intact!
        let revoked = state.revoke_all_web_sessions().await;
        assert_eq!(revoked, 1);
        assert!(!auth_flag.load(Ordering::Acquire));
        assert_eq!(state.active_web_viewer_count(), 0);
        assert!(state.list_web_sessions().is_empty());

        let visible_after_revoke = state.list_visible_clients().await;
        assert_eq!(visible_after_revoke.len(), 2);
        let ctx = state.context_manager.get(PERMANENT_WEB_DEVICE_UUID).unwrap();
        assert_eq!(ctx.read().await.workspace.buttons[0].label, "Mi Escena OBS");

        let msg_str = rx.try_recv().expect("expected session_revoked message");
        assert!(msg_str.contains("session_revoked"));

        // Updating PIN keeps buttons intact and revokes sessions
        let updated = state
            .register_or_update_web_device("900123", None, false)
            .await
            .expect("PIN update should succeed");
        assert_eq!(updated.pin.as_deref(), Some("900123"));
        assert_eq!(ctx.read().await.workspace.buttons[0].label, "Mi Escena OBS");

        // Unregistering hides WEB-DEVICE-MAIN from visible clients
        state
            .unregister_web_device(false)
            .await
            .expect("unregister should succeed");
        assert!(!state.is_web_device_registered().await);
        let after_unreg = state.list_visible_clients().await;
        assert_eq!(after_unreg.len(), 1);
        assert_eq!(after_unreg[0].uuid, "android-1");
    }

    #[tokio::test]
    async fn embedded_web_assets_serve_200_ok() {
        let index = web_client::index_handler().await;
        let styles = web_client::styles_handler().await;
        let script = web_client::script_handler().await;
        let icon = web_client::icon_handler().await;
        let manifest = web_client::manifest_handler().await;

        assert_eq!(index.status(), axum::http::StatusCode::OK);
        assert_eq!(styles.status(), axum::http::StatusCode::OK);
        assert_eq!(script.status(), axum::http::StatusCode::OK);
        assert_eq!(icon.status(), axum::http::StatusCode::OK);
        assert_eq!(manifest.status(), axum::http::StatusCode::OK);
    }
}

