mod handlers_admin;
mod handlers_dial;
mod handlers_media;
mod router;
mod state;
#[cfg(test)]
mod tests;

use axum::extract::ws::{Message, WebSocket};
use futures_util::{SinkExt, StreamExt};
use serde::{Deserialize, Serialize};
use std::net::SocketAddr;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};
use tracing::{error, info, warn};

use crate::core::client_context::ConnectionStatus;
use crate::core::context_manager::PERMANENT_WEB_DEVICE_UUID;
use crate::engines::action_engine::ActionEngine;
use crate::engines::icon_manager::IconManager;
use crate::engines::security_engine::SecurityEngine;
use crate::engines::workspace_engine::Button;

pub use router::{
    create_router, detect_local_ipv4, generate_verification_code, is_web_viewer_command_allowed,
};
pub use state::{ServerState, WebSessionInfo};
use state::PendingPairing;

const WS_PING_INTERVAL_SECS: u64 = 20;
const WS_IDLE_TIMEOUT_SECS: u64 = 60;
/// Secuencia monótona para invalidar confirmaciones `tiktok_state` obsoletas si el usuario
/// pulsa otro botón antes de que expire el debounce interno de 1000ms de TikTok LIVE Studio.
static TIKTOK_SYNC_GEN: AtomicU64 = AtomicU64::new(0);

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WsEnvelope {
    pub r#type: String,
    pub uuid: Option<String>,
    pub timestamp: Option<u64>,
    pub payload: Option<serde_json::Value>,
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

    let last_activity = Arc::new(AtomicU64::new(
        chrono::Utc::now().timestamp_millis() as u64,
    ));
    let send_task = tokio::spawn(async move {
        let mut ping_interval = tokio::time::interval(Duration::from_secs(WS_PING_INTERVAL_SECS));
        ping_interval.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
        ping_interval.tick().await; // skip immediate first tick
        loop {
            tokio::select! {
                maybe_msg = rx.recv() => {
                    let Some(json_str) = maybe_msg else { break; };
                    if sender.send(Message::Text(json_str)).await.is_err() {
                        break;
                    }
                }
                _ = ping_interval.tick() => {
                    if sender.send(Message::Ping(Vec::new())).await.is_err() {
                        break;
                    }
                }
            }
        }
    });

    while let Some(next_res) = tokio::time::timeout(
        Duration::from_secs(WS_IDLE_TIMEOUT_SECS),
        receiver.next(),
    )
    .await
    .ok()
    .flatten()
    {
        let Ok(msg) = next_res else { break; };
        last_activity.store(
            chrono::Utc::now().timestamp_millis() as u64,
            Ordering::Relaxed,
        );
        if matches!(msg, Message::Pong(_) | Message::Ping(_)) {
            continue;
        }
        if matches!(msg, Message::Close(_)) {
            break;
        }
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
                            let peer_ip = peer_addr.ip().to_string();
                            if !is_loopback {
                                if let Some(retry_after) = state.check_pin_rate_limit(&peer_ip) {
                                    warn!("Rate-limited register_client from #{conn_id} ({peer_addr})");
                                    let reply = WsEnvelope {
                                        r#type: "auth_required".to_string(),
                                        uuid: envelope.uuid.clone(),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({
                                            "reason": "rate_limited",
                                            "retry_after_sec": retry_after
                                        })),
                                    };
                                    state.send_to(conn_id, &reply);
                                    continue;
                                }
                                let expected_pin = state.pairing_pin.read().await.clone();
                                if let Some(expected) = expected_pin {
                                    let provided = envelope
                                        .payload
                                        .as_ref()
                                        .and_then(|p| p.get("pin"))
                                        .and_then(|v| v.as_str())
                                        .unwrap_or("");
                                    if !SecurityEngine::verify_pairing_pin(provided, &expected) {
                                        let locked_for = if provided.trim().is_empty() {
                                            None
                                        } else {
                                            state.record_pin_failure(&peer_ip)
                                        };
                                        warn!("Rejected register_client from #{conn_id} ({peer_addr}): invalid or missing PIN");
                                        let reason = if locked_for.is_some() {
                                            "rate_limited"
                                        } else if provided.trim().is_empty() {
                                            "pin_required"
                                        } else {
                                            "invalid_pin"
                                        };
                                        let reply = WsEnvelope {
                                            r#type: "auth_required".to_string(),
                                            uuid: envelope.uuid.clone(),
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(serde_json::json!({
                                                "reason": reason,
                                                "retry_after_sec": locked_for
                                            })),
                                        };
                                        state.send_to(conn_id, &reply);
                                        continue;
                                    }
                                    state.clear_pin_failures(&peer_ip);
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
                                state.insert_pending_pairing(PendingPairing {
                                    conn_id,
                                    uuid: uuid.clone(),
                                    display_name: display_name.clone(),
                                    peer_ip: peer_ip.clone(),
                                    authenticated_flag: authenticated_flag.clone(),
                                    is_web_viewer: false,
                                    is_web_viewer_flag: is_web_viewer_flag.clone(),
                                    verification_code: code.clone(),
                                    created_at: Instant::now(),
                                });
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

                                if !is_loopback {
                                    if let Some(retry_after) = state.check_pin_rate_limit(&peer_ip) {
                                        warn!("Rate-limited web viewer #{conn_id} ({peer_addr})");
                                        let reply = WsEnvelope {
                                            r#type: "auth_required".to_string(),
                                            uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(serde_json::json!({
                                                "reason": "rate_limited",
                                                "retry_after_sec": retry_after
                                            })),
                                        };
                                        state.send_to(conn_id, &reply);
                                        continue;
                                    }
                                }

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
                                    let locked_for = if !is_loopback && !provided_clean.is_empty() {
                                        state.record_pin_failure(&peer_ip)
                                    } else {
                                        None
                                    };
                                    warn!("Web viewer #{conn_id} ({peer_addr}) requires valid 6-digit Web PIN");
                                    let reason = if locked_for.is_some() {
                                        "rate_limited"
                                    } else if provided_clean.is_empty() {
                                        "pin_required"
                                    } else {
                                        "invalid_pin"
                                    };
                                    let reply = WsEnvelope {
                                        r#type: "auth_required".to_string(),
                                        uuid: Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::json!({
                                            "reason": reason,
                                            "retry_after_sec": locked_for
                                        })),
                                    };
                                    state.send_to(conn_id, &reply);
                                    continue;
                                }
                                state.clear_pin_failures(&peer_ip);

                                if !is_loopback {
                                    let code = generate_verification_code();
                                    state.insert_pending_pairing(PendingPairing {
                                        conn_id,
                                        uuid: web_client_id.clone(),
                                        display_name: display_name.clone(),
                                        peer_ip: peer_ip.clone(),
                                        authenticated_flag: authenticated_flag.clone(),
                                        is_web_viewer: true,
                                        is_web_viewer_flag: is_web_viewer_flag.clone(),
                                        verification_code: code.clone(),
                                        created_at: Instant::now(),
                                    });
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
                                    state.persist_approved_web_sessions();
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
                                            let is_delete = is_button_delete_update(action, &btn);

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
                                                    widget_kind: "button".to_string(),
                                                    dial_min: 0,
                                                    dial_max: 100,
                                                    dial_step: 5,
                                                    dial_value: 50,
                                                    dial_unit: "%".to_string(),
                                                    dial_target: String::new(),
                                                    dial_press_action_type: None,
                                                    dial_press_action_value: None,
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
                                        || (action_type == "TIKTOK_LIVE_STUDIO"
                                            && (action_value.starts_with("AUDIO_VOL:")
                                                || action_value.starts_with("MIC_VOL:")))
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
                                        // Auto-activar perfil vinculado al botón pulsado (independiente de auto_switch_process)
                                        if !event.eq_ignore_ascii_case("up") && !is_continuous_slider {
                                            if let (Some(uuid), Some(prof_id), Some(pos)) =
                                                (&target_uuid, &profile_id, position)
                                            {
                                                if let Some(ctx_lock) = state_clone.context_manager.get(uuid) {
                                                    let switched = {
                                                        let mut ctx = ctx_lock.write().await;
                                                        let pressed_btn_id = ctx
                                                            .workspace
                                                            .buttons
                                                            .iter()
                                                            .find(|b| b.profile_id == *prof_id && b.position as u64 == pos)
                                                            .map(|b| b.id.clone());
                                                        if let Some(btn_id) = pressed_btn_id {
                                                            let target_profile_id = crate::engines::profile_engine::ProfileEngine::find_profile_for_button(
                                                                &ctx.workspace,
                                                                &btn_id,
                                                            )
                                                            .map(|p| p.id.clone());
                                                            if let Some(next_prof_id) = target_profile_id {
                                                                if next_prof_id != ctx.workspace.active_profile_id {
                                                                    ctx.workspace.active_profile_id = next_prof_id.clone();
                                                                    ctx.workspace.version += 1;
                                                                    Some((next_prof_id, ctx.workspace.clone()))
                                                                } else {
                                                                    None
                                                                }
                                                            } else {
                                                                None
                                                            }
                                                        } else {
                                                            None
                                                        }
                                                    };
                                                    if let Some((next_prof_id, saved_ws)) = switched {
                                                        info!("Auto-switched profile via linked button ({prof_id}#{pos}) -> {next_prof_id}");
                                                        state_clone.context_manager.save_workspace_async(saved_ws);
                                                        let relay = WsEnvelope {
                                                            r#type: "set_active_profile".to_string(),
                                                            uuid: Some(uuid.clone()),
                                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                            payload: Some(serde_json::json!({
                                                                "active_profile_id": next_prof_id
                                                            })),
                                                        };
                                                        state_clone.broadcast_all(&relay);
                                                    }
                                                }
                                            }
                                        }

                                        let is_obs = action_type == "OBS_SCENE_SWITCH"
                                            || (action_type == "MULTI_ACTION" && action_value.contains("OBS_SCENE_SWITCH"));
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

                                        if is_obs && !is_continuous_slider {
                                            let state_obs = state_clone.clone();
                                            tokio::spawn(async move {
                                                let snap = crate::plugins::live_state::LiveStatePlugin::collect().await;
                                                state_obs.broadcast_live_state(&snap);
                                            });
                                        }

                                        if is_tiktok && !is_continuous_slider {
                                            let sync_gen = TIKTOK_SYNC_GEN.fetch_add(1, Ordering::SeqCst) + 1;
                                            let expected_scene = if action_type == "TIKTOK_LIVE_STUDIO" {
                                                action_value
                                                    .strip_prefix("SCENE:")
                                                    .or_else(|| action_value.strip_prefix("SWITCH_SCENE:"))
                                                    .or_else(|| action_value.strip_prefix("scene:"))
                                                    .or_else(|| action_value.strip_prefix("switch_scene:"))
                                                    .map(|s| s.trim().to_string())
                                                    .filter(|s| !s.is_empty())
                                            } else {
                                                None
                                            };

                                            // 1. Difundir DE INMEDIATO (0ms) el estado optimista ya confirmado por code=0
                                            //    para que el tally verde/activo responda al primer toque sin parpadeo.
                                            if let Some(mut cached) =
                                                crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin::get_cached_state()
                                            {
                                                if let Some(ref exp_scene) = expected_scene {
                                                    cached.active_scene = Some(exp_scene.clone());
                                                }
                                                let instant_reply = WsEnvelope {
                                                    r#type: "tiktok_state".to_string(),
                                                    uuid: target_uuid.clone(),
                                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                    payload: Some(serde_json::to_value(&cached).unwrap_or_default()),
                                                };
                                                state_clone.broadcast_all(&instant_reply);
                                            }

                                            // 2. Confirmar en segundo plano DESPUÉS del debounce interno de 1000ms
                                            //    de TikTok LIVE Studio (`listenChange(..., 1e3)`), descartando esta
                                            //    confirmación si el usuario pulsó otra acción mientras tanto.
                                            let state_bg = state_clone.clone();
                                            let uuid_bg = target_uuid.clone();
                                            let exp_bg = expected_scene;
                                            tokio::spawn(async move {
                                                tokio::time::sleep(tokio::time::Duration::from_millis(1250)).await;
                                                if TIKTOK_SYNC_GEN.load(Ordering::SeqCst) != sync_gen {
                                                    return;
                                                }
                                                let mut tt_state =
                                                    crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin::get_state()
                                                        .await;
                                                if TIKTOK_SYNC_GEN.load(Ordering::SeqCst) != sync_gen {
                                                    return;
                                                }
                                                if let Some(ref exp_scene) = exp_bg {
                                                    if tt_state.connected
                                                        && !tt_state
                                                            .active_scene
                                                            .as_deref()
                                                            .is_some_and(|s| s.eq_ignore_ascii_case(exp_scene))
                                                    {
                                                        // Si la PC iba cargada y el debounce de TikTok tardó un poco más,
                                                        // reintentar una vez antes de difundir para jamás revertir a la escena anterior.
                                                        tokio::time::sleep(tokio::time::Duration::from_millis(450)).await;
                                                        if TIKTOK_SYNC_GEN.load(Ordering::SeqCst) != sync_gen {
                                                            return;
                                                        }
                                                        tt_state =
                                                            crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin::get_state()
                                                                .await;
                                                        if TIKTOK_SYNC_GEN.load(Ordering::SeqCst) != sync_gen {
                                                            return;
                                                        }
                                                    }
                                                }
                                                let reply = WsEnvelope {
                                                    r#type: "tiktok_state".to_string(),
                                                    uuid: uuid_bg,
                                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                                    payload: Some(serde_json::to_value(&tt_state).unwrap_or_default()),
                                                };
                                                state_bg.broadcast_all(&reply);
                                            });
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
                        _ => {
                            let handled = handlers_media::try_handle_media_message(
                                &state,
                                conn_id,
                                &envelope,
                            )
                            .await
                                || handlers_dial::try_handle_dial_message(&state, &envelope).await
                                || handlers_admin::try_handle_admin_message(
                                    &state,
                                    conn_id,
                                    peer_addr,
                                    is_loopback,
                                    &envelope,
                                )
                                .await;
                            if !handled {
                                warn!("Unhandled WebSocket message type: {}", envelope.r#type);
                            }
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
        if state.mark_client_disconnected(&uuid)
            && state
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
    info!("WebSocket connection #{conn_id} closed");
    send_task.abort();
}

/// Returns `true` when an incoming `db_sync` single-button update should clear/delete the slot.
/// Preserves rotary dials (`widget_kind == "dial"`) and live widgets even if no
/// regular action, label, or icon has been assigned yet.
fn is_button_delete_update(action: &str, btn: &Button) -> bool {
    if action == "delete_button" {
        return true;
    }
    let has_action =
        !btn.action_type.trim().is_empty() && !btn.action_type.eq_ignore_ascii_case("NONE");
    let has_label = !btn.label.trim().is_empty();
    let has_icon =
        !btn.icon_name.trim().is_empty() && !btn.icon_name.eq_ignore_ascii_case("none");
    let is_dial = btn.widget_kind.eq_ignore_ascii_case("dial");
    let has_live_widget = btn
        .live_widget
        .as_deref()
        .map(|s| !s.trim().is_empty())
        .unwrap_or(false);

    !has_action && !has_label && !has_icon && !is_dial && !has_live_widget
}

#[cfg(test)]
mod button_delete_tests {
    use super::*;

    fn empty_button() -> Button {
        Button {
            id: "btn-prof-0".to_string(),
            profile_id: "prof".to_string(),
            position: 0,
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
            widget_kind: "button".to_string(),
            dial_min: 0,
            dial_max: 100,
            dial_step: 5,
            dial_value: 50,
            dial_unit: "%".to_string(),
            dial_target: String::new(),
            dial_press_action_type: None,
            dial_press_action_value: None,
        }
    }

    #[test]
    fn dial_and_live_widget_buttons_without_action_are_not_deleted() {
        let mut dial_only = empty_button();
        dial_only.widget_kind = "dial".to_string();
        dial_only.dial_target = "SCRUB".to_string();
        assert!(!is_button_delete_update("update_button", &dial_only));
        assert!(is_button_delete_update("delete_button", &dial_only));

        let mut widget_only = empty_button();
        widget_only.live_widget = Some("CPU_USAGE".to_string());
        assert!(!is_button_delete_update("update_button", &widget_only));

        let blank = empty_button();
        assert!(is_button_delete_update("update_button", &blank));
    }
}
