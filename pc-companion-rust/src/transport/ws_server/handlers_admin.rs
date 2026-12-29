use std::net::SocketAddr;
use std::sync::atomic::Ordering;
use std::sync::Arc;
use tracing::{error, info, warn};

use super::{detect_local_ipv4, ServerState, WebSessionInfo, WsEnvelope};
use crate::core::client_context::ConnectionStatus;
use crate::core::context_manager::PERMANENT_WEB_DEVICE_UUID;
use crate::engines::security_engine::SecurityEngine;

/// Handles loopback/admin configuration, OBS/TikTok state, pairing approval, web device registration and AI/Twitch settings.
/// Returns `true` if the message type was handled.
pub(super) async fn try_handle_admin_message(
    state: &Arc<ServerState>,
    conn_id: u64,
    peer_addr: SocketAddr,
    is_loopback: bool,
    envelope: &WsEnvelope,
) -> bool {
    let msg_type = envelope.r#type.as_str();
    match msg_type {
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
                        "get_security_config" => {
                            if !is_loopback {
                                warn!("Ignored get_security_config from non-loopback #{conn_id} ({peer_addr})");
                                return true;
                            }
                            let pin_enabled = state.pairing_pin.read().await.is_some();
                            let require_approval = state.require_approval.load(Ordering::Acquire);
                            let reply = WsEnvelope {
                                r#type: "security_config".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "pin_enabled": pin_enabled,
                                    "require_approval": require_approval
                                })),
                            };
                            state.send_to(conn_id, &reply);
                        }
                        "set_pairing_pin" => {
                            if !is_loopback {
                                warn!("Rejected set_pairing_pin from non-loopback #{conn_id} ({peer_addr})");
                                return true;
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
                                    "pin_enabled": pin_enabled,
                                    "require_approval": state.require_approval.load(Ordering::Acquire)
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
                        "get_pairing_info" => {
                            let local_ip = detect_local_ipv4().unwrap_or_else(|| "127.0.0.1".to_string());
                            let pin_guard = state.pairing_pin.read().await;
                            let pin_enabled = pin_guard.is_some();
                            let pin_value = if is_loopback { pin_guard.clone() } else { None };
                            drop(pin_guard);
                            let require_approval = state.require_approval.load(Ordering::Acquire);
                            let tls_info = state.get_tls_info().await;
                            let (tls_enabled, tls_port, tls_fp, tls_fp_colon) = match tls_info {
                                Some((p, fp)) => {
                                    let colon = crate::transport::tls::format_fingerprint_colon(&fp);
                                    (true, Some(p), Some(fp), Some(colon))
                                }
                                None => (false, None, None, None),
                            };
                            let qr_uri = if let (Some(tp), Some(ref fp)) = (tls_port, &tls_fp) {
                                if let Some(ref pin) = pin_value {
                                    format!("streamdock://connect?host={local_ip}&port={tp}&tls=1&fp={fp}&pin={pin}")
                                } else {
                                    format!("streamdock://connect?host={local_ip}&port={tp}&tls=1&fp={fp}")
                                }
                            } else if let Some(ref pin) = pin_value {
                                format!("streamdock://connect?host={local_ip}&port=8081&pin={pin}")
                            } else {
                                format!("streamdock://connect?host={local_ip}&port=8081")
                            };
                            let web_url = if let Some(tp) = tls_port {
                                format!("https://{local_ip}:{tp}/")
                            } else {
                                format!("http://{local_ip}:8081/")
                            };
                            let mcp_url = "http://127.0.0.1:8081/mcp".to_string();
                            let reply = WsEnvelope {
                                r#type: "pairing_info".to_string(),
                                uuid: envelope.uuid.clone(),
                                timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                payload: Some(serde_json::json!({
                                    "host": local_ip,
                                    "port": 8081,
                                    "tls_enabled": tls_enabled,
                                    "tls_port": tls_port,
                                    "tls_fingerprint": tls_fp,
                                    "tls_fingerprint_colon": tls_fp_colon,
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
                                return true;
                            }
                            let enabled = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("require_approval"))
                                .and_then(|v| v.as_bool())
                                .unwrap_or(true);
                            state.require_approval.store(enabled, Ordering::Release);
                            state.persist_require_approval(enabled);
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
                                return true;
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
                                        state.persist_approved_web_sessions();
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
                                        let device_token =
                                            state.issue_approved_device_token(&pending.uuid);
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
                                        let mut ack_payload =
                                            serde_json::to_value(&workspace).unwrap_or_default();
                                        if let Some(obj) = ack_payload.as_object_mut() {
                                            obj.insert(
                                                "device_token".to_string(),
                                                serde_json::Value::String(device_token),
                                            );
                                        }
                                        let ack = WsEnvelope {
                                            r#type: "register_ack".to_string(),
                                            uuid: Some(pending.uuid),
                                            timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                            payload: Some(ack_payload),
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
                                return true;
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
                                return true;
                            }
                            let reply = state.build_web_access_info(envelope.uuid.clone()).await;
                            state.send_to(conn_id, &reply);
                        }
                        "register_web_device" | "update_web_pin" => {
                            if !is_loopback {
                                warn!("Rejected {msg_type} from non-loopback #{conn_id}");
                                return true;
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
                                return true;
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
                                return true;
                            }
                            let revoked = state.revoke_all_web_sessions().await;
                            info!("Revoked all web viewer sessions from loopback (disconnected={revoked})");
                            let info_msg = state.build_web_access_info(envelope.uuid.clone()).await;
                            state.broadcast_loopback(&info_msg);
                        }
                        "get_ai_config" => {
                            if !is_loopback {
                                return true;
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
                                return true;
                            }
                            if let Some(ref p) = envelope.payload {
                                if let Ok(cfg) = serde_json::from_value::<crate::plugins::web_automation::AiConfig>(p.clone()) {
                                    let _ = crate::plugins::web_automation::WebAutomationPlugin::save_ai_config(&cfg);
                                }
                            }
                        }
                        "get_twitch_config" => {
                            if !is_loopback {
                                return true;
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
                                return true;
                            }
                            if let Some(ref p) = envelope.payload {
                                if let Ok(cfg) = serde_json::from_value::<crate::plugins::integrations::TwitchConfig>(p.clone()) {
                                    let _ = crate::plugins::integrations::IntegrationsPlugin::save_twitch_config(&cfg);
                                }
                            }
                        }
        _ => return false,
    }
    true
}