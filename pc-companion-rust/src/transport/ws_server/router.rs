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
    let host = headers.get(header::HOST).and_then(|v| v.to_str().ok());
    let provided_token = extract_local_session_token(&headers);
    if !peer_addr.ip().is_loopback()
        || has_origin
        || !is_allowed_server_host(host, None, false)
        || !state.verify_local_admin_token(provided_token.as_deref(), has_origin)
    {
        warn!("Rejected unauthorized shutdown request from {peer_addr} (origin={has_origin}, host={host:?})");
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "ok": false, "error": "Unauthorized loopback control" })),
        );
    }
    state.request_graceful_shutdown();
    (StatusCode::OK, Json(serde_json::json!({ "ok": true })))
}

/// Extrae el token local de sesión desde `X-StreamDock-Token` o `Authorization: Bearer <token>`.
pub fn extract_local_session_token(headers: &HeaderMap) -> Option<String> {
    if let Some(tok) = headers
        .get(LOCAL_SESSION_TOKEN_HEADER)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        return Some(tok.to_string());
    }
    if let Some(auth) = headers
        .get(header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
    {
        if let Some(bearer) = auth
            .strip_prefix("Bearer ")
            .or_else(|| auth.strip_prefix("bearer "))
            .map(str::trim)
            .filter(|s| !s.is_empty())
        {
            return Some(bearer.to_string());
        }
    }
    None
}

/// Genera un código numérico de 6 dígitos para confirmar visualmente la conexión web en el servidor PC.
pub fn generate_verification_code() -> String {
    let bytes = uuid::Uuid::new_v4();
    let b = bytes.as_bytes();
    let num = u32::from_be_bytes([b[0], b[1], b[2], b[3]]) % 1_000_000;
    format!("{:06}", num)
}

fn split_host_and_port(authority: &str) -> Option<(&str, Option<u16>)> {
    if authority.starts_with('[') {
        let end = authority.find(']')?;
        let host = &authority[..=end];
        let rest = &authority[end + 1..];
        if rest.is_empty() {
            Some((host, None))
        } else if let Some(p) = rest.strip_prefix(':') {
            let port = p.parse::<u16>().ok()?;
            Some((host, Some(port)))
        } else {
            None
        }
    } else if let Some((h, p)) = authority.rsplit_once(':') {
        if h.contains(':') || h.is_empty() {
            return None;
        }
        let port = p.parse::<u16>().ok()?;
        Some((h, Some(port)))
    } else {
        Some((authority, None))
    }
}

/// Valida un valor `Host` (o autoridad de `Origin`) contra la lista blanca local/LAN para
/// impedir ataques de DNS rebinding (p. ej. `Host: evil.com:8081` resolviendo a `127.0.0.1`).
pub fn is_allowed_server_host(
    raw_host: Option<&str>,
    local_ip: Option<&str>,
    allow_lan: bool,
) -> bool {
    let Some(raw) = raw_host else {
        return false;
    };
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.contains('/')
        || trimmed.contains('?')
        || trimmed.contains('#')
        || trimmed.contains('@')
        || trimmed.chars().any(|c| c.is_whitespace())
    {
        return false;
    }

    let lower = trimmed.to_ascii_lowercase();
    let Some((host_part, port_opt)) = split_host_and_port(&lower) else {
        return false;
    };

    if let Some(port) = port_opt {
        if !matches!(port, 8081 | 8443 | 80 | 443) {
            return false;
        }
    }

    if matches!(host_part, "localhost" | "127.0.0.1" | "[::1]") {
        return true;
    }

    if allow_lan {
        if let Some(ip) = local_ip.map(str::trim).filter(|s| !s.is_empty()) {
            if host_part == ip.to_ascii_lowercase() {
                return true;
            }
        }
    }

    false
}

/// Valida el header HTTP `Origin` y el header `Host` en el handshake WebSocket para impedir
/// ataques CSWSH y DNS rebinding desde páginas web externas abiertas en el navegador.
///
/// - Clientes nativos (Desktop Studio WPF, Android OkHttp) no envían `Origin` -> permitido si
///   `Host` no es un dominio externo (acepta loopback, `local_ip` o literal IPv4 LAN privada).
/// - Navegadores web siempre envían `Origin` -> tanto `Origin` como `Host` deben pertenecer
///   estrictamente a la lista blanca local/LAN (nunca dominios arbitrarios).
pub fn is_allowed_ws_origin(
    origin_header: Option<&str>,
    host_header: Option<&str>,
    local_ip: Option<&str>,
) -> bool {
    let Some(raw_origin) = origin_header else {
        // Cliente nativo sin Origin: rechazar Host con dominios externos (DNS rebinding),
        // permitiendo loopback, local_ip o cualquier literal IPv4 privado en multi-NIC.
        if let Some(host) = host_header {
            if is_allowed_server_host(Some(host), local_ip, true) {
                return true;
            }
            let lower = host.trim().to_ascii_lowercase();
            if let Some((h, p)) = split_host_and_port(&lower) {
                let port_ok = p.map(|v| matches!(v, 8081 | 8443 | 80 | 443)).unwrap_or(true);
                if port_ok {
                    if let Ok(ip) = h.parse::<std::net::Ipv4Addr>() {
                        return ip.is_private() || ip.is_loopback();
                    }
                }
            }
            return false;
        }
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

    // Tanto la autoridad de Origin como el Host recibido deben ser hosts locales/LAN permitidos
    // (evita DNS rebinding donde Origin == Host == "evil.com:8081").
    if !is_allowed_server_host(Some(authority), local_ip, true) {
        return false;
    }
    if let Some(host) = host_header {
        if !is_allowed_server_host(Some(host), local_ip, true) {
            return false;
        }
    }

    let authority_lower = authority.to_ascii_lowercase();
    if let Some(host) = host_header.map(|h| h.trim().to_ascii_lowercase()) {
        if !host.is_empty() && authority_lower == host {
            return true;
        }
    }

    if matches!(
        authority_lower.as_str(),
        "localhost:8081"
            | "127.0.0.1:8081"
            | "[::1]:8081"
            | "localhost:8443"
            | "127.0.0.1:8443"
            | "[::1]:8443"
    ) {
        return true;
    }

    if let Some(ip) = local_ip.map(str::trim).filter(|s| !s.is_empty()) {
        let ip_lower = ip.to_ascii_lowercase();
        if authority_lower == format!("{ip_lower}:8081")
            || authority_lower == format!("{ip_lower}:8443")
        {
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
            "Rejected WebSocket upgrade from {peer_addr} due to disallowed Origin/Host (origin={origin:?}, host={host:?})"
        );
        return (StatusCode::FORBIDDEN, "Forbidden WebSocket Origin or Host").into_response();
    }

    let has_origin = origin.is_some();
    let provided_token = extract_local_session_token(&headers);
    let is_admin_loopback = peer_addr.ip().is_loopback()
        && state.verify_local_admin_token(provided_token.as_deref(), has_origin);

    ws.on_upgrade(move |socket| {
        handle_socket(socket, state, peer_addr, is_admin_loopback, has_origin)
    })
    .into_response()
}

/// Resolves the primary local LAN IPv4 address using the unified network adapter selector.
pub fn detect_local_ipv4() -> Option<String> {
    crate::transport::mdns_discovery::get_local_ipv4().map(|ip| ip.to_string())
}
