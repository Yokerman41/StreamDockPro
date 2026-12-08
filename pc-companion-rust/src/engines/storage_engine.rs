use std::fs;
use std::path::PathBuf;
use tracing::{info, warn};
use super::workspace_engine::Workspace;

pub trait StorageRepository: Send + Sync {
    fn load_workspace(&self, uuid: &str) -> Result<Workspace, String>;
    fn save_workspace(&self, workspace: &Workspace) -> Result<(), String>;
    fn load_all_workspaces(&self) -> Vec<Workspace>;
}

pub struct JsonFileStorageAdapter {
    pub base_dir: PathBuf,
}

impl JsonFileStorageAdapter {
    pub fn default_base_dir() -> PathBuf {
        if let Ok(local_app_data) = std::env::var("LOCALAPPDATA") {
            PathBuf::from(local_app_data).join("StreamDockPro")
        } else {
            PathBuf::from("streamdock_data")
        }
    }

    pub fn new(base_dir: PathBuf) -> Self {
        let workspaces_dir = base_dir.join("workspaces");
        let _ = fs::create_dir_all(&workspaces_dir);
        info!("Workspace storage directory: {:?}", workspaces_dir);
        Self { base_dir: workspaces_dir }
    }

    fn sanitize_uuid(uuid: &str) -> String {
        let cleaned: String = uuid
            .chars()
            .filter(|c| c.is_ascii_alphanumeric() || *c == '-' || *c == '_')
            .collect();
        if cleaned.is_empty() {
            "default".to_string()
        } else {
            cleaned
        }
    }

    fn workspace_path(&self, uuid: &str) -> PathBuf {
        let safe = Self::sanitize_uuid(uuid);
        self.base_dir.join(format!("{safe}.json"))
    }
}

impl StorageRepository for JsonFileStorageAdapter {
    fn load_workspace(&self, uuid: &str) -> Result<Workspace, String> {
        let file_path = self.workspace_path(uuid);
        if !file_path.exists() {
            return Err("Workspace file not found".to_string());
        }
        let content = fs::read_to_string(file_path).map_err(|e| e.to_string())?;
        let clean = content.trim_start_matches('\u{feff}');
        serde_json::from_str(clean).map_err(|e| e.to_string())
    }

    fn save_workspace(&self, workspace: &Workspace) -> Result<(), String> {
        let _ = fs::create_dir_all(&self.base_dir);
        let file_path = self.workspace_path(&workspace.client_uuid);
        let tmp_path = self.base_dir.join(format!(
            "{}.json.tmp",
            Self::sanitize_uuid(&workspace.client_uuid)
        ));
        let content = serde_json::to_string_pretty(workspace).map_err(|e| e.to_string())?;

        // Escritura atómica: escribir en archivo temporal y reemplazar
        fs::write(&tmp_path, &content).map_err(|e| e.to_string())?;
        if let Err(rename_err) = fs::rename(&tmp_path, &file_path) {
            warn!("Atomic rename failed ({rename_err}), falling back to direct write");
            let _ = fs::remove_file(&tmp_path);
            fs::write(&file_path, &content).map_err(|e| e.to_string())?;
        }
        Ok(())
    }

    fn load_all_workspaces(&self) -> Vec<Workspace> {
        let mut results = Vec::new();
        let entries = match fs::read_dir(&self.base_dir) {
            Ok(e) => e,
            Err(_) => return results,
        };

        for entry in entries.flatten() {
            let path = entry.path();
            if path.extension().and_then(|e| e.to_str()) == Some("json") {
                if let Ok(content) = fs::read_to_string(&path) {
                    let clean = content.trim_start_matches('\u{feff}');
                    match serde_json::from_str::<Workspace>(clean) {
                        Ok(ws) if !ws.client_uuid.is_empty() => results.push(ws),
                        Ok(_) => {}
                        Err(e) => warn!("Skipping invalid workspace file {:?}: {e}", path),
                    }
                }
            }
        }
        results
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sanitize_uuid_strips_traversal_chars() {
        assert_eq!(JsonFileStorageAdapter::sanitize_uuid("../evil/uuid_1"), "eviluuid_1");
        assert_eq!(JsonFileStorageAdapter::sanitize_uuid("UUID-AAA-111"), "UUID-AAA-111");
    }

    #[test]
    fn save_and_load_workspace_roundtrip() {
        let tmp_dir = std::env::temp_dir().join(format!("streamdock_test_{}", uuid::Uuid::new_v4()));
        let adapter = JsonFileStorageAdapter::new(tmp_dir.clone());
        let mut ws = Workspace::new_default("test-uuid-123".to_string());
        ws.version = 7;

        adapter.save_workspace(&ws).expect("save should succeed");
        let loaded = adapter.load_workspace("test-uuid-123").expect("load should succeed");
        assert_eq!(loaded.client_uuid, "test-uuid-123");
        assert_eq!(loaded.version, 7);

        let all = adapter.load_all_workspaces();
        assert_eq!(all.len(), 1);

        let _ = fs::remove_dir_all(&tmp_dir);
    }
}
