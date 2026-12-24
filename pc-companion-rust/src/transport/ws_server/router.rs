use axum::{
    extract::{ws::WebSocketUpgrade, ConnectInfo},
    http::StatusCode,
    response::IntoResponse,
    routing::{get, post},
    Json, Router,
};
use std::net::SocketAddr;
use std::sync::Arc;
use tracing::warn;

use super::{handle_socket, ServerState};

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
        .route("/internal/shutdown", post(internal_shutdown_handler))
        .route("/ws", get(ws_handler))
        .with_state(state)
}

async fn internal_shutdown_handler(
    ConnectInfo(peer_addr): ConnectInfo<SocketAddr>,
    axum::extract::State(state): axum::extract::State<Arc<ServerState>>,
) -> impl IntoResponse {
    if !peer_addr.ip().is_loopback() {
        warn!("Rejected remote shutdown request from {peer_addr}");
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "ok": false, "error": "Loopback only" })),
        );
    }
    state.request_graceful_shutdown();
    (StatusCode::OK, Json(serde_json::json!({ "ok": true })))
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
            | "dial_rotate"
            | "dial_press"
    )
}

async fn ws_handler(
    ws: WebSocketUpgrade,
    ConnectInfo(peer_addr): ConnectInfo<SocketAddr>,
    axum::extract::State(state): axum::extract::State<Arc<ServerState>>,
) -> impl IntoResponse {
    ws.on_upgrade(move |socket| handle_socket(socket, state, peer_addr))
}

/// Resolves the primary local LAN IPv4 address using the unified network adapter selector.
pub fn detect_local_ipv4() -> Option<String> {
    crate::transport::mdns_discovery::get_local_ipv4().map(|ip| ip.to_string())
}
