use dashmap::DashMap;
use serde::Serialize;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::{mpsc, Notify, RwLock};
use tracing::{info, warn};

use super::router::detect_local_ipv4;
use super::WsEnvelope;
use crate::core::context_manager::{ClientSummary, ContextManager, PERMANENT_WEB_DEVICE_UUID};
use crate::engines::security_engine::{
    PersistedWebSession, SecurityEngine, WebDeviceConfig, DEFAULT_WEB_DEVICE_NAME,
};

pub(super) const CLIENT_CHANNEL_CAPACITY: usize = 256;
pub(super) const MAX_PIN_ATTEMPTS: u32 = 5;
pub(super) const PIN_LOCKOUT_SECS: u64 = 45;
pub(super) const PENDING_PAIRING_TTL_SECS: u64 = 90;
pub(super) struct ClientConn {
    pub(super) tx: mpsc::Sender<String>,
    pub(super) authenticated: Arc<AtomicBool>,
    pub(super) is_admin_loopback: bool,
    pub(super) is_web_viewer: Arc<AtomicBool>,
}

#[derive(Clone)]
pub(super) struct PendingPairing {
    pub(super) conn_id: u64,
    pub(super) uuid: String,
    pub(super) display_name: String,
    pub(super) peer_ip: String,
    pub(super) authenticated_flag: Arc<AtomicBool>,
    pub(super) is_web_viewer: bool,
    pub(super) is_web_viewer_flag: Arc<AtomicBool>,
    #[allow(dead_code)]
    pub(super) verification_code: String,
    pub(super) created_at: Instant,
}

#[derive(Clone)]
pub(super) struct PinAttemptState {
    pub(super) failures: u32,
    pub(super) locked_until: Option<Instant>,
    pub(super) last_attempt: Instant,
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
    pub(super) pairing_pin: RwLock<Option<String>>,
    pub(super) local_admin_token: Option<String>,
    pub(super) web_device_config: RwLock<WebDeviceConfig>,
    pub(super) require_approval: AtomicBool,
    pub(super) pending_pairings: DashMap<u64, PendingPairing>,
    pub(super) pin_attempts: DashMap<String, PinAttemptState>,
    /// Mapa `client_uuid -> token secreto de 256 bits` para verificar dispositivos LAN aprobados
    /// mediante `device_proof = HMAC-SHA256(device_token, "device:<nonce>:<client_id>")`.
    pub(super) approved_device_tokens: DashMap<String, String>,
    pub(super) approved_web_sessions: DashMap<String, WebSessionInfo>,
    pub(super) persist_web_sessions_to_disk: AtomicBool,
    pub(super) active_web_conns: DashMap<u64, String>,
    pub(super) connections: DashMap<u64, ClientConn>,
    pub(super) active_client_conns: DashMap<String, usize>,
    pub(super) next_conn_id: AtomicU64,
    pub(super) shutdown_notify: Arc<Notify>,
    pub(super) tls_info: RwLock<Option<(u16, String)>>,
}

impl ServerState {
    #[cfg(test)]
    pub fn new(context_manager: ContextManager) -> Self {
        Self::with_security(context_manager, None, WebDeviceConfig::default())
    }

    #[cfg(test)]
    pub fn with_pairing_pin(context_manager: ContextManager, pairing_pin: Option<String>) -> Self {
        Self::with_security(context_manager, pairing_pin, WebDeviceConfig::default())
    }

    pub fn with_security(
        context_manager: ContextManager,
        pairing_pin: Option<String>,
        web_device_config: WebDeviceConfig,
    ) -> Self {
        Self::with_security_and_token(context_manager, pairing_pin, web_device_config, None, true)
    }

    pub fn with_security_and_token(
        context_manager: ContextManager,
        pairing_pin: Option<String>,
        web_device_config: WebDeviceConfig,
        local_admin_token: Option<String>,
        require_approval_default: bool,
    ) -> Self {
        let normalized = pairing_pin
            .map(|p| p.trim().to_string())
            .filter(|p| !p.is_empty());
        let normalized_token = local_admin_token
            .map(|t| t.trim().to_string())
            .filter(|t| !t.is_empty());
        Self {
            context_manager,
            pairing_pin: RwLock::new(normalized),
            local_admin_token: normalized_token,
            web_device_config: RwLock::new(web_device_config),
            require_approval: AtomicBool::new(require_approval_default),
            pending_pairings: DashMap::new(),
            pin_attempts: DashMap::new(),
            approved_device_tokens: DashMap::new(),
            approved_web_sessions: DashMap::new(),
            persist_web_sessions_to_disk: AtomicBool::new(false),
            active_web_conns: DashMap::new(),
            connections: DashMap::new(),
            active_client_conns: DashMap::new(),
            next_conn_id: AtomicU64::new(1),
            shutdown_notify: Arc::new(Notify::new()),
            tls_info: RwLock::new(None),
        }
    }

    pub async fn set_tls_info(&self, port: u16, fingerprint_sha256: String) {
        let mut guard = self.tls_info.write().await;
        *guard = Some((port, fingerprint_sha256));
    }

    pub async fn get_tls_info(&self) -> Option<(u16, String)> {
        self.tls_info.read().await.clone()
    }

    /// Verifica si una conexión loopback está autorizada como Desktop Studio administrador.
    /// Rechaza siempre cualquier conexión que traiga `Origin` (navegadores web locales).
    pub fn verify_local_admin_token(&self, provided_token: Option<&str>, has_origin: bool) -> bool {
        if has_origin {
            return false;
        }
        match &self.local_admin_token {
            Some(expected) => provided_token
                .map(|t| SecurityEngine::verify_constant_time(t, expected))
                .unwrap_or(false),
            None => true,
        }
    }

    /// Habilita y carga sesiones Web Deck, modo de aprobación LAN y UUIDs aprobados desde `security.json`.
    pub fn enable_persisted_web_sessions(&self) {
        self.persist_web_sessions_to_disk
            .store(true, Ordering::Release);
        for s in SecurityEngine::load_approved_web_sessions() {
            self.approved_web_sessions.insert(
                s.session_key.clone(),
                WebSessionInfo {
                    session_key: s.session_key,
                    client_id: s.client_id,
                    display_name: s.display_name,
                    ip: s.ip,
                    approved_at_ms: s.approved_at_ms,
                },
            );
        }
        for (uuid, tok) in SecurityEngine::load_approved_device_tokens() {
            let trimmed_uuid = uuid.trim().to_string();
            let trimmed_tok = tok.trim().to_string();
            if !trimmed_uuid.is_empty() && !trimmed_tok.is_empty() {
                self.approved_device_tokens.insert(trimmed_uuid, trimmed_tok);
            }
        }
    }

    pub(super) fn persist_approved_device_tokens(&self) {
        if !self.persist_web_sessions_to_disk.load(Ordering::Acquire) {
            return;
        }
        let mut map = std::collections::BTreeMap::new();
        for entry in self.approved_device_tokens.iter() {
            map.insert(entry.key().clone(), entry.value().clone());
        }
        if let Err(e) = SecurityEngine::save_approved_device_tokens(&map) {
            warn!("No se pudieron persistir tokens de dispositivos LAN aprobados: {e}");
        }
    }

    /// Emite y persiste un secreto criptográfico de 256 bits para un dispositivo LAN recién aprobado.
    pub fn issue_approved_device_token(&self, uuid: &str) -> String {
        let token = SecurityEngine::generate_random_token_256_hex();
        self.approved_device_tokens
            .insert(uuid.trim().to_string(), token.clone());
        self.persist_approved_device_tokens();
        token
    }

    /// Verifica si un dispositivo LAN aprobado presenta un `device_proof` HMAC-SHA256 válido
    /// para el `nonce` de esta conexión (el UUID solo nunca basta para autenticarse).
    pub fn verify_approved_device(
        &self,
        uuid: &str,
        device_proof: Option<&str>,
        nonce: &str,
    ) -> bool {
        let Some(proof) = device_proof.map(str::trim).filter(|s| !s.is_empty()) else {
            return false;
        };
        let Some(stored_token) = self.approved_device_tokens.get(uuid.trim()) else {
            return false;
        };
        SecurityEngine::verify_device_proof(proof, stored_token.value(), nonce, uuid)
    }

    pub(super) fn persist_require_approval(&self, enabled: bool) {
        if !self.persist_web_sessions_to_disk.load(Ordering::Acquire) {
            return;
        }
        if let Err(e) = SecurityEngine::save_require_approval(enabled) {
            warn!("No se pudo persistir require_approval: {e}");
        }
    }

    pub(super) fn persist_approved_web_sessions(&self) {
        if !self.persist_web_sessions_to_disk.load(Ordering::Acquire) {
            return;
        }
        let persisted: Vec<PersistedWebSession> = self
            .list_web_sessions()
            .into_iter()
            .map(|s| PersistedWebSession {
                session_key: s.session_key,
                client_id: s.client_id,
                display_name: s.display_name,
                ip: s.ip,
                approved_at_ms: s.approved_at_ms,
            })
            .collect();
        if let Err(e) = SecurityEngine::save_approved_web_sessions(&persisted) {
            warn!("No se pudieron persistir sesiones web aprobadas: {e}");
        }
    }

    pub fn shutdown_notifier(&self) -> Arc<Notify> {
        self.shutdown_notify.clone()
    }

    pub fn request_graceful_shutdown(&self) {
        info!("Graceful shutdown requested via loopback endpoint");
        self.shutdown_notify.notify_waiters();
    }

    /// Verifica si la IP está temporalmente bloqueada por demasiados PINs fallidos.
    pub fn check_pin_rate_limit(&self, peer_ip: &str) -> Option<u64> {
        let now = Instant::now();
        if let Some(entry) = self.pin_attempts.get(peer_ip) {
            if let Some(until) = entry.locked_until {
                if until > now {
                    return Some(until.duration_since(now).as_secs().max(1));
                }
            }
        }
        None
    }

    /// Registra un intento de PIN fallido; si alcanza `MAX_PIN_ATTEMPTS`, bloquea `PIN_LOCKOUT_SECS`.
    pub fn record_pin_failure(&self, peer_ip: &str) -> Option<u64> {
        let now = Instant::now();
        let mut entry = self
            .pin_attempts
            .entry(peer_ip.to_string())
            .or_insert(PinAttemptState {
                failures: 0,
                locked_until: None,
                last_attempt: now,
            });
        // Reset counter if previous attempt was long ago or lockout expired
        if now.duration_since(entry.last_attempt) > Duration::from_secs(300)
            || entry.locked_until.map(|u| now >= u).unwrap_or(false)
        {
            entry.failures = 0;
            entry.locked_until = None;
        }
        entry.last_attempt = now;
        entry.failures = entry.failures.saturating_add(1);
        if entry.failures >= MAX_PIN_ATTEMPTS {
            entry.locked_until = Some(now + Duration::from_secs(PIN_LOCKOUT_SECS));
            warn!("Rate-limited PIN attempts from {peer_ip} for {PIN_LOCKOUT_SECS}s");
            Some(PIN_LOCKOUT_SECS)
        } else {
            None
        }
    }

    pub fn clear_pin_failures(&self, peer_ip: &str) {
        self.pin_attempts.remove(peer_ip);
    }

    /// Inserta una solicitud pendiente limpiando entradas expiradas (>90s) y reemplazando
    /// cualquier solicitud previa de la misma IP para evitar inundación de popups en PC.
    pub(super) fn insert_pending_pairing(&self, pending: PendingPairing) {
        let now = Instant::now();
        let ttl = Duration::from_secs(PENDING_PAIRING_TTL_SECS);
        let stale_ids: Vec<u64> = self
            .pending_pairings
            .iter()
            .filter(|e| {
                now.duration_since(e.value().created_at) > ttl
                    || (e.value().peer_ip == pending.peer_ip
                        && e.value().is_web_viewer == pending.is_web_viewer)
            })
            .map(|e| *e.key())
            .collect();
        for id in stale_ids {
            self.pending_pairings.remove(&id);
        }
        self.pending_pairings.insert(pending.conn_id, pending);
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

    pub(super) async fn build_web_access_info(&self, uuid: Option<String>) -> WsEnvelope {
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
        let tls_info = self.get_tls_info().await;
        let http_url = format!("http://{local_ip}:8081/");
        let (primary_url, tls_enabled, tls_port, tls_fp, tls_fp_colon) = match tls_info {
            Some((port, fp)) => {
                let colon = crate::transport::tls::format_fingerprint_colon(&fp);
                (
                    format!("https://{local_ip}:{port}/"),
                    true,
                    Some(port),
                    Some(fp),
                    Some(colon),
                )
            }
            None => (http_url.clone(), false, None, None, None),
        };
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
                "url": primary_url,
                "http_url": http_url,
                "tls_enabled": tls_enabled,
                "tls_port": tls_port,
                "tls_fingerprint": tls_fp,
                "tls_fingerprint_colon": tls_fp_colon,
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

    pub(super) fn broadcast_loopback(&self, msg: &WsEnvelope) {
        let Ok(json_str) = serde_json::to_string(msg) else {
            return;
        };
        for entry in self.connections.iter() {
            if entry.value().is_admin_loopback {
                let _ = entry.value().tx.try_send(json_str.clone());
            }
        }
    }

    pub(super) fn register_connection(
        &self,
        initially_authenticated: bool,
        is_admin_loopback: bool,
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
                is_admin_loopback,
                is_web_viewer: is_web_viewer.clone(),
            },
        );
        (conn_id, rx, authenticated, is_web_viewer)
    }

    pub(super) fn unregister_connection(&self, conn_id: u64) -> bool {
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

    pub(super) fn broadcast_web_sessions_to_loopback(&self) {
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
        self.persist_approved_web_sessions();
        self.broadcast_web_sessions_to_loopback();
        revoked
    }

    pub(super) async fn build_web_viewer_ack(&self) -> WsEnvelope {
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

    pub(super) fn send_to(&self, conn_id: u64, msg: &WsEnvelope) {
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

    pub(super) fn broadcast_all(&self, msg: &WsEnvelope) {
        self.broadcast_filtered(msg, None);
    }

    pub(super) fn broadcast_except(&self, exclude_conn_id: u64, msg: &WsEnvelope) {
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

    pub(super) fn mark_client_connected(&self, uuid: &str) {
        self.active_client_conns
            .entry(uuid.to_string())
            .and_modify(|count| *count += 1)
            .or_insert(1);
    }

    pub(super) fn mark_client_disconnected(&self, uuid: &str) -> bool {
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

