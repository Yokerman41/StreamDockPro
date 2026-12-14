#![cfg_attr(not(test), windows_subsystem = "windows")]
#![allow(dead_code)]
#![allow(unused_variables)]

use std::net::SocketAddr;
use std::sync::Arc;
use tracing::info;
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

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let subscriber = FmtSubscriber::builder()
        .with_max_level(tracing::Level::INFO)
        .finish();
    tracing::subscriber::set_global_default(subscriber)?;

    info!("Starting Stream Dock Pro - Rust Server Core v{}", env!("CARGO_PKG_VERSION"));

    let _mdns = start_mdns_responder(8081);

    let storage = Arc::new(JsonFileStorageAdapter::new(
        JsonFileStorageAdapter::default_base_dir(),
    ));
    let context_manager = ContextManager::with_storage(storage);
    let pairing_pin = SecurityEngine::load_pairing_pin();
    if pairing_pin.is_some() {
        info!("LAN Pairing PIN protection: ENABLED (loopback/USB trusted)");
    } else {
        info!("LAN Pairing PIN protection: DISABLED (set STREAMDOCK_PAIRING_PIN or security.json to enable)");
    }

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

    let state = Arc::new(ServerState::with_security(
        context_manager,
        pairing_pin,
        web_device_config,
    ));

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

    let app = create_router(state);
    let addr = SocketAddr::from(([0, 0, 0, 0], 8081));
    info!("Server listening on http://{} (WebSocket: /ws, Web PWA: /, MCP: /mcp)", addr);

    let listener = tokio::net::TcpListener::bind(addr).await?;
    axum::serve(
        listener,
        app.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .await?;

    Ok(())
}
