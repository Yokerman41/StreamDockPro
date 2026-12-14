use dashmap::DashMap;
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use tokio::sync::RwLock;
use tracing::{info, warn};
use crate::core::client_context::{ClientContext, ConnectionStatus};
use crate::engines::storage_engine::StorageRepository;
use crate::engines::workspace_engine::Workspace;

/// UUID permanente y fijo para el perfil del Dispositivo Web en el servidor.
pub const PERMANENT_WEB_DEVICE_UUID: &str = "WEB-DEVICE-MAIN";

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClientSummary {
    pub uuid: String,
    pub display_name: String,
    pub status: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WebWorkspaceItem {
    pub uuid: String,
    pub display_name: String,
    pub status: String,
    pub workspace: Workspace,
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
            let default_name = if uuid == PERMANENT_WEB_DEVICE_UUID {
                crate::engines::security_engine::DEFAULT_WEB_DEVICE_NAME.to_string()
            } else {
                format!("Dispositivo ({uuid})")
            };
            let mut ctx = ClientContext::new(uuid.clone(), default_name);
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
        list.sort_by(|a, b| {
            a.display_name
                .to_lowercase()
                .cmp(&b.display_name.to_lowercase())
                .then_with(|| a.uuid.cmp(&b.uuid))
        });
        list
    }

    /// Devuelve únicamente los dispositivos que se encuentran conectados actualmente (`Online`).
    pub async fn list_online_clients(&self) -> Vec<ClientSummary> {
        self.list_clients()
            .await
            .into_iter()
            .filter(|c| c.status.eq_ignore_ascii_case("Online"))
            .collect()
    }

    /// Asegura la existencia en memoria y disco del workspace permanente del Dispositivo Web (`WEB-DEVICE-MAIN`).
    pub async fn ensure_permanent_web_workspace(&self, display_name: &str) -> Workspace {
        let name = if display_name.trim().is_empty() {
            crate::engines::security_engine::DEFAULT_WEB_DEVICE_NAME.to_string()
        } else {
            display_name.trim().to_string()
        };
        let ctx_lock = self.get_or_create(PERMANENT_WEB_DEVICE_UUID.to_string(), name.clone());
        let (ws, should_save) = {
            let mut ctx = ctx_lock.write().await;
            ctx.metadata.display_name = name;
            let is_fresh = ctx.workspace.version <= 1;
            (ctx.workspace.clone(), is_fresh)
        };
        if should_save {
            self.save_workspace_async(ws.clone());
        }
        ws
    }

    /// Devuelve los dispositivos visibles en el selector del servidor PC:
    /// todos los dispositivos `Online` + el Dispositivo Web permanente si está registrado.
    pub async fn list_visible_clients(&self, include_permanent_web: bool) -> Vec<ClientSummary> {
        let mut list = self
            .list_clients()
            .await
            .into_iter()
            .filter(|c| {
                c.status.eq_ignore_ascii_case("Online")
                    || (include_permanent_web && c.uuid == PERMANENT_WEB_DEVICE_UUID)
            })
            .collect::<Vec<_>>();

        for item in &mut list {
            if include_permanent_web && item.uuid == PERMANENT_WEB_DEVICE_UUID {
                item.status = "Online".to_string();
            }
        }
        list
    }

    /// Devuelve el workspace permanente del Dispositivo Web si existe.
    pub async fn get_permanent_web_workspace_item(&self) -> Option<WebWorkspaceItem> {
        let ctx_lock = self.get(PERMANENT_WEB_DEVICE_UUID)?;
        let ctx = ctx_lock.read().await;
        Some(WebWorkspaceItem {
            uuid: PERMANENT_WEB_DEVICE_UUID.to_string(),
            display_name: ctx.metadata.display_name.clone(),
            status: "Online".to_string(),
            workspace: ctx.workspace.clone(),
        })
    }

    /// Devuelve todos los Panel Docks reales existentes en el servidor (priorizando el Dispositivo Web permanente
    /// y los workspaces con botones configurados), excluyendo restos vacíos de sesiones WEB-*/WEBVIEW-*.
    pub async fn list_workspaces(&self) -> Vec<WebWorkspaceItem> {
        let entries: Vec<Arc<RwLock<ClientContext>>> =
            self.contexts.iter().map(|entry| entry.value().clone()).collect();
        let mut items = Vec::with_capacity(entries.len());
        for ctx_lock in entries {
            let ctx = ctx_lock.read().await;
            let configured_buttons = ctx
                .workspace
                .buttons
                .iter()
                .filter(|b| !b.action_type.eq_ignore_ascii_case("NONE") && !b.action_type.trim().is_empty())
                .count();
            let is_permanent_web = ctx.metadata.client_uuid == PERMANENT_WEB_DEVICE_UUID;
            // Filtrar workspaces fantasma antiguos de la antigua Web Deck o sesiones temporales vacías
            if !is_permanent_web
                && (ctx.metadata.client_uuid.starts_with("WEB-")
                    || ctx.metadata.client_uuid.starts_with("WEBVIEW-"))
                && configured_buttons == 0
            {
                continue;
            }
            let status_str = match ctx.connection_status {
                ConnectionStatus::Online => "Online",
                ConnectionStatus::Offline => "Offline",
            };
            items.push((
                configured_buttons,
                WebWorkspaceItem {
                    uuid: ctx.metadata.client_uuid.clone(),
                    display_name: ctx.metadata.display_name.clone(),
                    status: status_str.to_string(),
                    workspace: ctx.workspace.clone(),
                },
            ));
        }

        items.sort_by(|(cnt_a, a), (cnt_b, b)| {
            let perm_a = a.uuid == PERMANENT_WEB_DEVICE_UUID;
            let perm_b = b.uuid == PERMANENT_WEB_DEVICE_UUID;
            let has_btns_a = *cnt_a > 0;
            let has_btns_b = *cnt_b > 0;
            let online_a = a.status.eq_ignore_ascii_case("Online");
            let online_b = b.status.eq_ignore_ascii_case("Online");
            perm_b
                .cmp(&perm_a)
                .then_with(|| has_btns_b.cmp(&has_btns_a))
                .then_with(|| online_b.cmp(&online_a))
                .then_with(|| cnt_b.cmp(cnt_a))
                .then_with(|| b.workspace.version.cmp(&a.workspace.version))
                .then_with(|| a.display_name.to_lowercase().cmp(&b.display_name.to_lowercase()))
        });

        items.into_iter().map(|(_, item)| item).collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn list_online_clients_returns_only_connected_devices() {
        let manager = ContextManager::new();
        let _offline = manager.get_or_create("uuid-offline".to_string(), "Teléfono Viejo".to_string());
        let _online = manager.get_or_create("uuid-online".to_string(), "Xiaomi Redmi".to_string());

        manager.set_status("uuid-online", ConnectionStatus::Online).await;

        let online_only = manager.list_online_clients().await;
        assert_eq!(online_only.len(), 1);
        assert_eq!(online_only[0].uuid, "uuid-online");
        assert_eq!(online_only[0].display_name, "Xiaomi Redmi");
        assert_eq!(online_only[0].status, "Online");
    }

    #[tokio::test]
    async fn list_workspaces_prioritizes_online_and_filters_empty_legacy_web_ghosts() {
        let manager = ContextManager::new();
        let _ghost = manager.get_or_create("WEB-OLD123".to_string(), "Web Deck".to_string());
        let _offline = manager.get_or_create("uuid-offline".to_string(), "Tablet".to_string());
        let _online = manager.get_or_create("uuid-online".to_string(), "Mi Teléfono".to_string());
        manager.set_status("uuid-online", ConnectionStatus::Online).await;

        let list = manager.list_workspaces().await;
        assert_eq!(list.len(), 2);
        assert_eq!(list[0].uuid, "uuid-online");
        assert_eq!(list[1].uuid, "uuid-offline");
    }
}
