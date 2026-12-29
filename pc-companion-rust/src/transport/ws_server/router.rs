use axum::{
    extract::{ws::WebSocketUpgrade, ConnectInfo},
    http::{header, HeaderMap, StatusCode},
    response::IntoResponse,
    routing::{get, post},
    Json, Router,
};
use std::net::SocketAddr;
use std::sync::Arc;
use tracing::warn;

use super::{handle_socket, ServerState};

pub const LOCAL_SESSION_TOKEN_HEADER: &str = "x-streamdock-token";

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
    headers: HeaderMap,
    axum::extract::State(state): axum::extract::State<Arc<ServerState>>,
) -> impl IntoResponse {
    let has_origin = headers.contains_key(header::ORIGIN);
    let provided_token = headers
        .get(LOCAL_SESSION_TOKEN_HEADER)
        .and_then(|v| v.to_str().ok());
    if !peer_addr.ip().is_loopback()
        || has_origin
        || !state.verify_local_admin_token(provided_token, has_origin)
    {
        warn!("Rejected unauthorized shutdown request from {peer_addr} (origin={has_origin})");
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "ok": false, "error": "Unauthorized loopback control" })),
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

/// Valida el header HTTP `Origin` en el handshake WebSocket para impedir ataques CSWSH
/// desde páginas web externas abiertas en el navegador del usuario.
///
/// - Clientes nativos (Desktop Studio WPF, Android OkHttp) no envían `Origin` -> permitido.
/// - Navegadores web siempre envían `Origin` -> solo se permite si coincide con el propio
///   servidor (`Host` header o `localhost` / `127.0.0.1` / `[::1]` / IP LAN en puerto `8081`).
pub fn is_allowed_ws_origin(
    origin_header: Option<&str>,
    host_header: Option<&str>,
    local_ip: Option<&str>,
) -> bool {
    let Some(raw_origin) = origin_header else {
        return true;
    };
    let trimmed = raw_origin.trim();
    if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("null") {
        return false;
    }
    let rest = trimmed
        .strip_prefix("http://")
        .or_else(|| trimmed.strip_prefix("https://"));
    let Some(authority) = rest else {
        return false;
    };
    // Reject paths, queries, fragments, or userinfo (`user@host`) inside Origin
    if authority.is_empty()
        || authority.contains('/')
        || authority.contains('?')
        || authority.contains('#')
        || authority.contains('@')
    {
        return false;
    }

    let authority_lower = authority.to_ascii_lowercase();
    if let Some(host) = host_header.map(|h| h.trim().to_ascii_lowercase()) {
        if !host.is_empty() && authority_lower == host {
            return true;
        }
    }

    if matches!(
        authority_lower.as_str(),
        "localhost:8081" | "127.0.0.1:8081" | "[::1]:8081"
    ) {
        return true;
    }

    if let Some(ip) = local_ip.map(str::trim).filter(|s| !s.is_empty()) {
        if authority_lower == format!("{}:8081", ip.to_ascii_lowercase()) {
            return true;
        }
    }

    false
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
    headers: HeaderMap,
    axum::extract::State(state): axum::extract::State<Arc<ServerState>>,
) -> impl IntoResponse {
    let origin = headers
        .get(header::ORIGIN)
        .and_then(|v| v.to_str().ok());
    let host = headers
        .get(header::HOST)
        .and_then(|v| v.to_str().ok());
    let local_ip = detect_local_ipv4();

    if !is_allowed_ws_origin(origin, host, local_ip.as_deref()) {
        warn!(
            "Rejected WebSocket upgrade from {peer_addr} due to disallowed Origin: {:?}",
            origin
        );
        return (StatusCode::FORBIDDEN, "Forbidden WebSocket Origin").into_response();
    }

    let has_origin = origin.is_some();
    let provided_token = headers
        .get(LOCAL_SESSION_TOKEN_HEADER)
        .and_then(|v| v.to_str().ok());
    let is_admin_loopback =
        peer_addr.ip().is_loopback() && state.verify_local_admin_token(provided_token, has_origin);

    ws.on_upgrade(move |socket| {
        handle_socket(socket, state, peer_addr, is_admin_loopback, has_origin)
    })
    .into_response()
}

/// Resolves the primary local LAN IPv4 address using the unified network adapter selector.
pub fn detect_local_ipv4() -> Option<String> {
    crate::transport::mdns_discovery::get_local_ipv4().map(|ip| ip.to_string())
}
