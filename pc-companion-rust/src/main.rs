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
use transport::mdns_discovery::start_mdns_responder;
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

    start_mdns_responder(8081);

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
        "LAN security: pairing_pin={}, require_approval={}",
        if pairing_pin.is_some() { "ENABLED" } else { "DISABLED" },
        if require_approval { "ENABLED" } else { "DISABLED" }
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
    let addr = SocketAddr::from(([0, 0, 0, 0], 8081));

    let listener = match tokio::net::TcpListener::bind(addr).await {
        Ok(l) => l,
        Err(e) => {
            error!("FATAL: No se pudo enlazar el puerto 8081 ({e}). Verifica si otro programa está usando el puerto.");
            return Err(e.into());
        }
    };

    info!(
        "Server listening on http://{} (WebSocket: /ws, Web PWA: /, MCP: /mcp [loopback])",
        addr
    );

    axum::serve(
        listener,
        app.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .with_graceful_shutdown(async move {
        tokio::select! {
            _ = shutdown_notify.notified() => {
                info!("Shutting down Rust server gracefully (host request)");
            }
            _ = tokio::signal::ctrl_c() => {
                info!("Shutting down Rust server gracefully (Ctrl+C)");
            }
        }
    })
    .await?;

    info!("Stream Dock Pro Rust server exited cleanly");
    Ok(())
}
