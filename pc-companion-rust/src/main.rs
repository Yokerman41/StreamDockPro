#![cfg_attr(not(test), windows_subsystem = "windows")]

use std::fs::{self, OpenOptions};
use std::io::Write;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use tracing::{error, info};
use tracing_subscriber::FmtSubscriber;

mod core;
mod engines;
mod plugins;
mod transport;
mod utils;

use core::context_manager::ContextManager;
use engines::security_engine::SecurityEngine;
use engines::storage_engine::JsonFileStorageAdapter;
use transport::mdns_discovery::{get_hostname, get_local_ipv4, start_discovery_services};
use transport::tls::{load_or_create_default_tls_runtime, serve_tls, DEFAULT_TLS_PORT};
use transport::ws_server::{create_router, ServerState};

const MAX_LOG_FILE_BYTES: u64 = 2 * 1024 * 1024;

struct RotatingFileWriter {
    path: PathBuf,
    lock: Arc<Mutex<()>>,
}

impl RotatingFileWriter {
    fn new(path: PathBuf) -> Self {
        if let Some(parent) = path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        Self {
            path,
            lock: Arc::new(Mutex::new(())),
        }
    }
}

impl Clone for RotatingFileWriter {
    fn clone(&self) -> Self {
        Self {
            path: self.path.clone(),
            lock: self.lock.clone(),
        }
    }
}

impl Write for RotatingFileWriter {
    fn write(&mut self, buf: &[u8]) -> std::io::Result<usize> {
        let _guard = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        if let Ok(meta) = fs::metadata(&self.path) {
            if meta.len() >= MAX_LOG_FILE_BYTES {
                let backup = self.path.with_extension("log.1");
                let _ = fs::remove_file(&backup);
                let _ = fs::rename(&self.path, &backup);
            }
        }
        if let Ok(mut file) = OpenOptions::new()
            .create(true)
            .append(true)
            .open(&self.path)
        {
            let _ = file.write_all(buf);
        }
        Ok(buf.len())
    }

    fn flush(&mut self) -> std::io::Result<()> {
        Ok(())
    }
}

impl<'a> tracing_subscriber::fmt::MakeWriter<'a> for RotatingFileWriter {
    type Writer = RotatingFileWriter;

    fn make_writer(&'a self) -> Self::Writer {
        self.clone()
    }
}

fn log_file_path() -> PathBuf {
    JsonFileStorageAdapter::default_base_dir()
        .join("logs")
        .join("server.log")
}

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let writer = RotatingFileWriter::new(log_file_path());
    let subscriber = FmtSubscriber::builder()
        .with_max_level(tracing::Level::INFO)
        .with_ansi(false)
        .with_writer(writer)
        .finish();
    tracing::subscriber::set_global_default(subscriber)?;

    info!(
        "Starting Stream Dock Pro - Rust Server Core v{} (logs: {:?})",
        env!("CARGO_PKG_VERSION"),
        log_file_path()
    );

    let tls_port: u16 = std::env::var("STREAMDOCK_TLS_PORT")
        .ok()
        .and_then(|v| v.trim().parse().ok())
        .unwrap_or(DEFAULT_TLS_PORT);
    let lan_tls_only = std::env::var("STREAMDOCK_LAN_TLS_ONLY")
        .map(|v| matches!(v.trim(), "1" | "true" | "TRUE" | "yes"))
        .unwrap_or(false);

    let local_ip_str = get_local_ipv4().map(|ip| ip.to_string());
    let hostname = get_hostname();
    let tls_runtime = match load_or_create_default_tls_runtime(
        tls_port,
        &hostname,
        local_ip_str.as_deref(),
    ) {
        Ok(rt) => {
            info!(
                "TLS 1.2/1.3 ready on port {} (SHA-256 fingerprint: {})",
                rt.port, rt.fingerprint_colon
            );
            Some(rt)
        }
        Err(err) => {
            error!("TLS initialization failed (continuing on HTTP/WS :8081): {err}");
            None
        }
    };

    let discovery_tls_info = tls_runtime
        .as_ref()
        .map(|rt| (rt.port, rt.fingerprint_sha256.clone()));
    start_discovery_services(8081, discovery_tls_info);

    let storage = Arc::new(JsonFileStorageAdapter::new(
        JsonFileStorageAdapter::default_base_dir(),
    ));
    let context_manager = ContextManager::with_storage(storage);
    let pairing_pin = SecurityEngine::load_pairing_pin();
    let require_approval = SecurityEngine::load_require_approval();
    let local_admin_token = match SecurityEngine::generate_and_save_local_session_token() {
        Ok(tok) => {
            info!("Local loopback admin session token generated");
            Some(tok)
        }
        Err(err) => {
            error!("Failed to persist local_session.token: {err}");
            None
        }
    };
    info!(
        "LAN security: pairing_pin={}, require_approval={}, lan_tls_only={}",
        if pairing_pin.is_some() { "ENABLED" } else { "DISABLED" },
        if require_approval { "ENABLED" } else { "DISABLED" },
        if lan_tls_only { "ENABLED" } else { "COMPAT" }
    );

    let web_device_config = SecurityEngine::load_web_device_config();
    if web_device_config.registered {
        context_manager
            .ensure_permanent_web_workspace(&web_device_config.device_name)
            .await;
        info!(
            "Permanent Web Device registered: '{}' (UUID={})",
            web_device_config.device_name,
            core::context_manager::PERMANENT_WEB_DEVICE_UUID
        );
    } else {
        info!("Permanent Web Device: not registered yet (configure PIN in 'Web' dialog)");
    }

    let state = Arc::new(ServerState::with_security_and_token(
        context_manager,
        pairing_pin,
        web_device_config,
        local_admin_token,
        require_approval,
    ));
    if let Some(ref rt) = tls_runtime {
        state
            .set_tls_info(rt.port, rt.fingerprint_sha256.clone())
            .await;
    }
    state.enable_persisted_web_sessions();

    // Lightweight live-state broadcaster for OBS tally, timers, Now Playing, CPU/RAM/GPU & mic status
    let live_state_ref = state.clone();
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(std::time::Duration::from_millis(2500));
        loop {
            interval.tick().await;
            if live_state_ref.has_authenticated_clients() {
                let snap = plugins::live_state::LiveStatePlugin::collect().await;
                live_state_ref.broadcast_live_state(&snap);
            }
        }
    });

    let shutdown_notify = state.shutdown_notifier();
    let app = create_router(state);

    // Optional strict mode: bind plain HTTP/WS :8081 only to loopback when TLS is active
    let plain_bind_ip = if lan_tls_only && tls_runtime.is_some() {
        [127, 0, 0, 1]
    } else {
        [0, 0, 0, 0]
    };
    let addr = SocketAddr::from((plain_bind_ip, 8081));

    let listener = match tokio::net::TcpListener::bind(addr).await {
        Ok(l) => l,
        Err(e) => {
            error!("FATAL: No se pudo enlazar el puerto 8081 ({e}). Verifica si otro programa está usando el puerto.");
            return Err(e.into());
        }
    };

    // Start TLS listener (:8443) concurrently for encrypted LAN WSS/HTTPS traffic
    let mut tls_task = None;
    if let Some(rt) = tls_runtime {
        let tls_addr = SocketAddr::from(([0, 0, 0, 0], rt.port));
        match tokio::net::TcpListener::bind(tls_addr).await {
            Ok(tls_listener) => {
                info!(
                    "TLS Server listening on https://{} (WSS: /ws, Web PWA: /)",
                    tls_addr
                );
                tls_task = Some(tokio::spawn(serve_tls(
                    tls_listener,
                    app.clone(),
                    rt.acceptor,
                    shutdown_notify.clone(),
                )));
            }
            Err(e) => {
                error!("Could not bind TLS port {} ({e}); continuing on :8081", rt.port);
            }
        }
    }

    info!(
        "Server listening on http://{} (WebSocket: /ws, Web PWA: /, MCP: /mcp [loopback + token])",
        addr
    );

    let shutdown_for_http = shutdown_notify.clone();
    axum::serve(
        listener,
        app.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .with_graceful_shutdown(async move {
        tokio::select! {
            _ = shutdown_for_http.notified() => {
                info!("Shutting down Rust server gracefully (host request)");
            }
            _ = tokio::signal::ctrl_c() => {
                info!("Shutting down Rust server gracefully (Ctrl+C)");
                shutdown_for_http.notify_waiters();
            }
        }
    })
    .await?;

    if let Some(handle) = tls_task {
        let _ = tokio::time::timeout(std::time::Duration::from_secs(2), handle).await;
    }

    info!("Stream Dock Pro Rust server exited cleanly");
    Ok(())
}
