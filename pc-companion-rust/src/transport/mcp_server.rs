use axum::{
    extract::{ConnectInfo, State},
    http::StatusCode,
    response::IntoResponse,
    Json,
};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::net::SocketAddr;
use std::sync::Arc;
use tracing::warn;

use crate::engines::action_engine::ActionEngine;
use crate::engines::workspace_engine::Button;
use crate::plugins::audio_mixer::AudioMixerPlugin;
use crate::plugins::live_state::LiveStatePlugin;
use crate::plugins::soundboard::SoundboardPlugin;
use crate::transport::ws_server::ServerState;

#[derive(Debug, Deserialize)]
pub struct JsonRpcRequest {
    #[allow(dead_code)]
    pub jsonrpc: Option<String>,
    pub id: Option<Value>,
    pub method: String,
    pub params: Option<Value>,
}

#[derive(Debug, Serialize)]
pub struct JsonRpcResponse {
    pub jsonrpc: &'static str,
    pub id: Value,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub result: Option<Value>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<Value>,
}

fn is_mcp_peer_allowed(peer_addr: SocketAddr) -> bool {
    if peer_addr.ip().is_loopback() {
        return true;
    }
    std::env::var("STREAMDOCK_MCP_ALLOW_LAN")
        .map(|v| matches!(v.trim(), "1" | "true" | "TRUE" | "yes"))
        .unwrap_or(false)
}

pub async fn mcp_info_handler(ConnectInfo(peer_addr): ConnectInfo<SocketAddr>) -> impl IntoResponse {
    if !is_mcp_peer_allowed(peer_addr) {
        warn!("Blocked remote LAN access to GET /mcp from {peer_addr}");
        return (
            StatusCode::FORBIDDEN,
            Json(json!({
                "error": "MCP endpoint is restricted to localhost (127.0.0.1 / ::1)"
            })),
        );
    }
    (
        StatusCode::OK,
        Json(json!({
            "name": "Stream Dock Pro Local MCP Server",
            "protocol": "MCP JSON-RPC 2.0 (Streamable HTTP)",
            "endpoint": "/mcp",
            "version": env!("CARGO_PKG_VERSION"),
            "tools_count": mcp_tools_schema().len()
        })),
    )
}

pub async fn mcp_handler(
    ConnectInfo(peer_addr): ConnectInfo<SocketAddr>,
    State(state): State<Arc<ServerState>>,
    Json(req): Json<JsonRpcRequest>,
) -> impl IntoResponse {
    if !is_mcp_peer_allowed(peer_addr) {
        warn!("Blocked remote LAN access to POST /mcp from {peer_addr}");
        return (
            StatusCode::FORBIDDEN,
            Json(JsonRpcResponse {
                jsonrpc: "2.0",
                id: req.id.unwrap_or(Value::Null),
                result: None,
                error: Some(json!({
                    "code": -32001,
                    "message": "Forbidden: MCP endpoint is restricted to localhost"
                })),
            }),
        );
    }
    let id = req.id.clone().unwrap_or(Value::Null);
    let response = match req.method.as_str() {
        "initialize" => JsonRpcResponse {
            jsonrpc: "2.0",
            id,
            result: Some(json!({
                "protocolVersion": "2024-11-05",
                "capabilities": {
                    "tools": {}
                },
                "serverInfo": {
                    "name": "stream-dock-pro",
                    "version": env!("CARGO_PKG_VERSION")
                }
            })),
            error: None,
        },
        "notifications/initialized" | "ping" => JsonRpcResponse {
            jsonrpc: "2.0",
            id,
            result: Some(json!({})),
            error: None,
        },
        "tools/list" => JsonRpcResponse {
            jsonrpc: "2.0",
            id,
            result: Some(json!({
                "tools": mcp_tools_schema()
            })),
            error: None,
        },
        "tools/call" => {
            let params = req.params.unwrap_or(Value::Null);
            let tool_name = params.get("name").and_then(|v| v.as_str()).unwrap_or("");
            let args = params.get("arguments").cloned().unwrap_or_else(|| json!({}));
            match execute_mcp_tool(state, tool_name, args).await {
                Ok(data) => JsonRpcResponse {
                    jsonrpc: "2.0",
                    id,
                    result: Some(json!({
                        "content": [{
                            "type": "text",
                            "text": serde_json::to_string_pretty(&data).unwrap_or_else(|_| data.to_string())
                        }],
                        "isError": false
                    })),
                    error: None,
                },
                Err(err) => JsonRpcResponse {
                    jsonrpc: "2.0",
                    id,
                    result: Some(json!({
                        "content": [{
                            "type": "text",
                            "text": err
                        }],
                        "isError": true
                    })),
                    error: None,
                },
            }
        }
        other => JsonRpcResponse {
            jsonrpc: "2.0",
            id,
            result: None,
            error: Some(json!({
                "code": -32601,
                "message": format!("Method not found: {other}")
            })),
        },
    };

    (StatusCode::OK, Json(response))
}

pub fn mcp_tools_schema() -> Vec<Value> {
    vec![
        json!({
            "name": "list_devices",
            "description": "List all currently connected Stream Dock Pro devices (Android, Web, Desktop).",
            "inputSchema": { "type": "object", "properties": {} }
        }),
        json!({
            "name": "get_live_status",
            "description": "Get live PC status: OBS stream/record/scene state, Now Playing, CPU/RAM/GPU, audio master & mic mute.",
            "inputSchema": { "type": "object", "properties": {} }
        }),
        json!({
            "name": "list_profiles",
            "description": "List profiles and buttons for a connected device UUID (or the first connected device if omitted).",
            "inputSchema": {
                "type": "object",
                "properties": { "uuid": { "type": "string" } }
            }
        }),
        json!({
            "name": "set_button",
            "description": "Create or update a Stream Dock button on a profile and broadcast the change to connected devices.",
            "inputSchema": {
                "type": "object",
                "required": ["profile_id", "position", "label", "action_type", "action_value"],
                "properties": {
                    "uuid": { "type": "string" },
                    "profile_id": { "type": "string" },
                    "position": { "type": "integer" },
                    "label": { "type": "string" },
                    "action_type": { "type": "string" },
                    "action_value": { "type": "string" },
                    "color": { "type": "string" },
                    "icon": { "type": "string" }
                }
            }
        }),
        json!({
            "name": "trigger_action",
            "description": "Execute any Stream Dock Pro action directly on the PC (OBS_CONTROL, TIKTOK_LIVE_STUDIO, HOTKEY, MEDIA_CONTROL, VOICEMEETER, SOUNDBOARD, AUDIO_MIXER, OPEN_URL, HTTP_WEBHOOK, TEXT_SNIPPET, AI_PROMPT, TWITCH_ACTION, DISCORD_ACTION).",
            "inputSchema": {
                "type": "object",
                "required": ["action_type", "action_value"],
                "properties": {
                    "action_type": { "type": "string" },
                    "action_value": { "type": "string" }
                }
            }
        }),
        json!({
            "name": "get_audio_mixer",
            "description": "Get Windows WASAPI per-app audio sessions (volume, mute, peak) and available audio output devices.",
            "inputSchema": { "type": "object", "properties": {} }
        }),
        json!({
            "name": "set_app_volume",
            "description": "Set the volume (0-100) of a running Windows application by process name (e.g. spotify.exe, discord.exe, chrome.exe).",
            "inputSchema": {
                "type": "object",
                "required": ["process_name", "volume"],
                "properties": {
                    "process_name": { "type": "string" },
                    "volume": { "type": "integer", "minimum": 0, "maximum": 100 }
                }
            }
        }),
        json!({
            "name": "play_sound",
            "description": "Play an audio clip via the built-in Soundboard engine or pass STOP_ALL to stop playback.",
            "inputSchema": {
                "type": "object",
                "required": ["path_or_command"],
                "properties": {
                    "path_or_command": { "type": "string" }
                }
            }
        }),
        json!({
            "name": "cycle_audio_output",
            "description": "Switch Windows default playback audio device to the next available output (e.g. Headphones <-> Speakers).",
            "inputSchema": { "type": "object", "properties": {} }
        }),
    ]
}

async fn resolve_target_uuid(state: &ServerState, requested: Option<&str>) -> Option<String> {
    if let Some(u) = requested.filter(|s| !s.trim().is_empty()) {
        return Some(u.to_string());
    }
    let online = state.context_manager.list_online_clients().await;
    if let Some(first) = online.first() {
        return Some(first.uuid.clone());
    }
    state.context_manager.list_clients().await.first().map(|c| c.uuid.clone())
}

async fn execute_mcp_tool(
    state: Arc<ServerState>,
    tool_name: &str,
    args: Value,
) -> Result<Value, String> {
    match tool_name {
        "list_devices" => {
            let clients = state.context_manager.list_online_clients().await;
            serde_json::to_value(clients).map_err(|e| e.to_string())
        }
        "get_live_status" => {
            let snap = LiveStatePlugin::collect().await;
            serde_json::to_value(snap).map_err(|e| e.to_string())
        }
        "list_profiles" => {
            let uuid = resolve_target_uuid(&state, args.get("uuid").and_then(|v| v.as_str()))
                .await
                .ok_or_else(|| "No device workspace available".to_string())?;
            let ctx = state
                .context_manager
                .get(&uuid)
                .ok_or_else(|| format!("Workspace not found for {uuid}"))?;
            let ws = ctx.read().await.workspace.clone();
            Ok(json!({
                "uuid": uuid,
                "profiles": ws.profiles,
                "buttons_count": ws.buttons.len()
            }))
        }
        "set_button" => {
            let uuid = resolve_target_uuid(&state, args.get("uuid").and_then(|v| v.as_str()))
                .await
                .ok_or_else(|| "No device workspace available".to_string())?;
            let profile_id = args.get("profile_id").and_then(|v| v.as_str()).ok_or("Missing profile_id")?.to_string();
            let position = args.get("position").and_then(|v| v.as_u64()).ok_or("Missing position")? as u8;
            let label = args.get("label").and_then(|v| v.as_str()).ok_or("Missing label")?.to_string();
            let action_type = args.get("action_type").and_then(|v| v.as_str()).ok_or("Missing action_type")?.to_string();
            let action_value = args.get("action_value").and_then(|v| v.as_str()).ok_or("Missing action_value")?.to_string();
            let color = args.get("color").and_then(|v| v.as_str()).map(|s| s.to_string());
            let icon = args.get("icon").and_then(|v| v.as_str()).unwrap_or("none").to_string();

            let ctx_lock = state
                .context_manager
                .get_or_create(uuid.clone(), "MCP Device".to_string());
            let saved_ws = {
                let mut ctx = ctx_lock.write().await;
                ctx.workspace
                    .buttons
                    .retain(|b| !(b.profile_id == profile_id && b.position == position));
                ctx.workspace.buttons.push(Button {
                    id: format!("btn-{profile_id}-{position}"),
                    profile_id: profile_id.clone(),
                    position,
                    label: label.clone(),
                    icon_name: icon,
                    icon_tint: None,
                    background_color: color.or_else(|| Some("#1E2534".to_string())),
                    font_size: None,
                    action_type,
                    action_value,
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
                });
                ctx.workspace.version += 1;
                ctx.workspace.clone()
            };
            state.context_manager.save_workspace_async(saved_ws.clone());
            state.broadcast_workspace(&uuid, &saved_ws);
            Ok(json!({ "ok": true, "uuid": uuid, "profile_id": profile_id, "position": position, "label": label }))
        }
        "trigger_action" => {
            let action_type = args.get("action_type").and_then(|v| v.as_str()).ok_or("Missing action_type")?;
            let action_value = args.get("action_value").and_then(|v| v.as_str()).ok_or("Missing action_value")?;
            ActionEngine::execute_action(action_type, action_value).await?;
            Ok(json!({ "ok": true, "action_type": action_type, "action_value": action_value }))
        }
        "get_audio_mixer" => {
            let snap = tokio::task::spawn_blocking(AudioMixerPlugin::get_snapshot)
                .await
                .map_err(|e| e.to_string())?;
            serde_json::to_value(snap).map_err(|e| e.to_string())
        }
        "set_app_volume" => {
            let proc_name = args.get("process_name").and_then(|v| v.as_str()).ok_or("Missing process_name")?.to_string();
            let vol = args.get("volume").and_then(|v| v.as_u64()).ok_or("Missing volume")? as u8;
            tokio::task::spawn_blocking(move || AudioMixerPlugin::set_app_volume(None, Some(&proc_name), vol))
                .await
                .map_err(|e| e.to_string())??;
            Ok(json!({ "ok": true, "volume": vol }))
        }
        "play_sound" => {
            let cmd = args.get("path_or_command").and_then(|v| v.as_str()).ok_or("Missing path_or_command")?.to_string();
            tokio::task::spawn_blocking(move || SoundboardPlugin::execute_action(&cmd))
                .await
                .map_err(|e| e.to_string())??;
            Ok(json!({ "ok": true }))
        }
        "cycle_audio_output" => {
            let chosen = tokio::task::spawn_blocking(AudioMixerPlugin::cycle_default_output)
                .await
                .map_err(|e| e.to_string())??;
            Ok(json!({ "ok": true, "output": chosen }))
        }
        other => Err(format!("Unknown tool: {other}")),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn exposes_core_mcp_tools() {
        let tools = mcp_tools_schema();
        let names: Vec<&str> = tools
            .iter()
            .filter_map(|t| t.get("name").and_then(|n| n.as_str()))
            .collect();
        assert!(names.contains(&"list_devices"));
        assert!(names.contains(&"get_live_status"));
        assert!(names.contains(&"trigger_action"));
        assert!(names.contains(&"get_audio_mixer"));
        assert!(names.contains(&"cycle_audio_output"));
    }

    #[test]
    fn restricts_mcp_to_loopback_by_default() {
        let local_v4: SocketAddr = "127.0.0.1:54321".parse().unwrap();
        let local_v6: SocketAddr = "[::1]:54321".parse().unwrap();
        let lan_ip: SocketAddr = "192.168.1.50:54321".parse().unwrap();
        assert!(is_mcp_peer_allowed(local_v4));
        assert!(is_mcp_peer_allowed(local_v6));
        assert!(!is_mcp_peer_allowed(lan_ip));
    }
}
