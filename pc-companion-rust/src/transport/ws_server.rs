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
use crate::core::context_manager::ContextManager;
use crate::engines::action_engine::ActionEngine;
use crate::engines::icon_manager::IconManager;
use crate::engines::security_engine::SecurityEngine;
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
}

pub struct ServerState {
    pub context_manager: ContextManager,
    pairing_pin: RwLock<Option<String>>,
    connections: DashMap<u64, ClientConn>,
    active_client_conns: DashMap<String, usize>,
    next_conn_id: AtomicU64,
}

impl ServerState {
    pub fn new(context_manager: ContextManager) -> Self {
        Self::with_pairing_pin(context_manager, None)
    }

    pub fn with_pairing_pin(context_manager: ContextManager, pairing_pin: Option<String>) -> Self {
        let normalized = pairing_pin
            .map(|p| p.trim().to_string())
            .filter(|p| !p.is_empty());
        Self {
            context_manager,
            pairing_pin: RwLock::new(normalized),
            connections: DashMap::new(),
            active_client_conns: DashMap::new(),
            next_conn_id: AtomicU64::new(1),
        }
    }

    fn register_connection(&self, initially_authenticated: bool) -> (u64, mpsc::Receiver<String>, Arc<AtomicBool>) {
        let conn_id = self.next_conn_id.fetch_add(1, Ordering::Relaxed);
        let (tx, rx) = mpsc::channel(CLIENT_CHANNEL_CAPACITY);
        let authenticated = Arc::new(AtomicBool::new(initially_authenticated));
        self.connections.insert(
            conn_id,
            ClientConn {
                tx,
                authenticated: authenticated.clone(),
            },
        );
        (conn_id, rx, authenticated)
    }

    fn unregister_connection(&self, conn_id: u64) {
        self.connections.remove(&conn_id);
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
        .route("/ws", get(ws_handler))
        .with_state(state)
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
    let pin_configured = state.pairing_pin.read().await.is_some();
    let initially_auth = is_loopback || !pin_configured;

    let (mut sender, mut receiver) = socket.split();
    let (conn_id, mut rx, authenticated_flag) = state.register_connection(initially_auth);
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
                    if msg_type != "register_client" && !authenticated_flag.load(Ordering::Acquire) {
                        warn!("Rejected unauthenticated '{msg_type}' from #{conn_id} ({peer_addr})");
                        let reply = WsEnvelope {
                            r#type: "auth_required".to_string(),
                            uuid: envelope.uuid.clone(),
                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                            payload: Some(serde_json::json!({
                                "reason": "pin_required"
                            })),
                        };
                        state.send_to(conn_id, &reply);
                        continue;
                    }

                    match msg_type {
                        "get_workspace" => {
                            let target_uuid = envelope.uuid.clone().unwrap_or_default();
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
                            authenticated_flag.store(true, Ordering::Release);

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

                            let clients = state.context_manager.list_clients().await;
                            let list_msg = WsEnvelope {
                                r#type: "client_list".to_string(),
                                uuid: None,
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::to_value(&clients).unwrap_or_default()),
                            };
                            state.broadcast_all(&list_msg);
                        }
                        "get_client_list" => {
                            let clients = state.context_manager.list_clients().await;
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
                                        || action_value.starts_with("VOLUME_SLIDER_VM_");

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
                                                    uuid: target_uuid,
                                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                    payload: Some(audio_json),
                                                };
                                                state_clone.broadcast_all(&reply);
                                            }
                                        }
                                    }
                                });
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

    state.unregister_connection(conn_id);
    if let Some(uuid) = registered_uuid {
        if state.mark_client_disconnected(&uuid) {
            if state
                .context_manager
                .set_status(&uuid, ConnectionStatus::Offline)
                .await
            {
                let clients = state.context_manager.list_clients().await;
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
