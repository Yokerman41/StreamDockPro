use dashmap::DashMap;
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use tokio::sync::RwLock;
use tracing::{info, warn};
use crate::core::client_context::{ClientContext, ConnectionStatus};
use crate::engines::storage_engine::StorageRepository;
use crate::engines::workspace_engine::Workspace;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClientSummary {
    pub uuid: String,
    pub display_name: String,
    pub status: String,
}

pub struct ContextManager {
    contexts: DashMap<String, Arc<RwLock<ClientContext>>>,
    storage: Option<Arc<dyn StorageRepository>>,
}

impl ContextManager {
    pub fn new() -> Self {
        Self {
            contexts: DashMap::new(),
            storage: None,
        }
    }

    pub fn with_storage(storage: Arc<dyn StorageRepository>) -> Self {
        let manager = Self {
            contexts: DashMap::new(),
            storage: Some(storage.clone()),
        };

        for ws in storage.load_all_workspaces() {
            let uuid = ws.client_uuid.clone();
            let mut ctx = ClientContext::new(uuid.clone(), format!("Dispositivo ({uuid})"));
            ctx.workspace = ws;
            ctx.connection_status = ConnectionStatus::Offline;
            info!("Loaded persisted workspace for UUID '{uuid}' (version {})", ctx.workspace.version);
            manager.contexts.insert(uuid, Arc::new(RwLock::new(ctx)));
        }

        manager
    }

    pub fn get_or_create(&self, uuid: String, display_name: String) -> Arc<RwLock<ClientContext>> {
        self.contexts
            .entry(uuid.clone())
            .or_insert_with(|| {
                let mut ctx = ClientContext::new(uuid.clone(), display_name);
                if let Some(ref storage) = self.storage {
                    if let Ok(saved_ws) = storage.load_workspace(&uuid) {
                        info!("Loaded workspace from disk for UUID '{uuid}' (version {})", saved_ws.version);
                        ctx.workspace = saved_ws;
                    }
                }
                Arc::new(RwLock::new(ctx))
            })
            .value()
            .clone()
    }

    pub fn get(&self, uuid: &str) -> Option<Arc<RwLock<ClientContext>>> {
        self.contexts.get(uuid).map(|r| r.value().clone())
    }

    pub fn save_workspace_async(&self, workspace: Workspace) {
        if let Some(storage) = self.storage.clone() {
            tokio::task::spawn_blocking(move || {
                if let Err(err) = storage.save_workspace(&workspace) {
                    warn!("Failed to persist workspace '{}': {err}", workspace.client_uuid);
                }
            });
        }
    }

    pub async fn set_status(&self, uuid: &str, status: ConnectionStatus) -> bool {
        if let Some(ctx_lock) = self.get(uuid) {
            let mut ctx = ctx_lock.write().await;
            if ctx.connection_status != status {
                ctx.connection_status = status;
                return true;
            }
        }
        false
    }

    pub fn list_uuids(&self) -> Vec<String> {
        self.contexts.iter().map(|kv| kv.key().clone()).collect()
    }

    pub async fn list_clients(&self) -> Vec<ClientSummary> {
        let entries: Vec<Arc<RwLock<ClientContext>>> =
            self.contexts.iter().map(|entry| entry.value().clone()).collect();
        let mut list = Vec::with_capacity(entries.len());
        for ctx_lock in entries {
            let ctx = ctx_lock.read().await;
            let status_str = match ctx.connection_status {
                ConnectionStatus::Online => "Online",
                ConnectionStatus::Offline => "Offline",
            };
            list.push(ClientSummary {
                uuid: ctx.metadata.client_uuid.clone(),
                display_name: ctx.metadata.display_name.clone(),
                status: status_str.to_string(),
            });
        }
        list
    }
}
