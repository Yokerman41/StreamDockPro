use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct SecurityConfigFile {
    #[serde(default)]
    pairing_pin: Option<String>,
}

pub struct SecurityEngine;

impl SecurityEngine {
    pub fn config_path() -> PathBuf {
        let root = std::env::var_os("LOCALAPPDATA")
            .or_else(|| std::env::var_os("APPDATA"))
            .or_else(|| std::env::var_os("HOME"))
            .map(PathBuf::from)
            .unwrap_or_else(|| std::env::current_dir().unwrap_or_else(|_| PathBuf::from(".")));
        root.join("StreamDockPro").join("security.json")
    }

    /// Comparación en tiempo constante para evitar fugas de información por temporización.
    pub fn verify_pairing_pin(input_pin: &str, expected_pin: &str) -> bool {
        let a = input_pin.trim().as_bytes();
        let b = expected_pin.trim().as_bytes();
        if a.len() != b.len() {
            return false;
        }
        let mut diff = 0u8;
        for (x, y) in a.iter().zip(b.iter()) {
            diff |= x ^ y;
        }
        diff == 0
    }

    /// Carga el PIN opcional de emparejamiento LAN:
    /// 1) Variable de entorno `STREAMDOCK_PAIRING_PIN`
    /// 2) Archivo `%LOCALAPPDATA%\StreamDockPro\security.json`
    /// Si no hay PIN configurado, devuelve `None` (modo LAN abierto compatible).
    pub fn load_pairing_pin() -> Option<String> {
        if let Ok(env_pin) = std::env::var("STREAMDOCK_PAIRING_PIN") {
            let trimmed = env_pin.trim();
            if !trimmed.is_empty() {
                return Some(trimmed.to_string());
            }
        }
        Self::load_pairing_pin_from_path(&Self::config_path())
    }

    pub fn load_pairing_pin_from_path(path: &Path) -> Option<String> {
        let content = fs::read_to_string(path).ok()?;
        let parsed: SecurityConfigFile = serde_json::from_str(&content).ok()?;
        parsed
            .pairing_pin
            .map(|p| p.trim().to_string())
            .filter(|p| !p.is_empty())
    }

    pub fn save_pairing_pin(pin: Option<&str>) -> std::io::Result<()> {
        Self::save_pairing_pin_to_path(&Self::config_path(), pin)
    }

    pub fn save_pairing_pin_to_path(path: &Path, pin: Option<&str>) -> std::io::Result<()> {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let normalized = pin
            .map(|p| p.trim().to_string())
            .filter(|p| !p.is_empty());
        let payload = serde_json::to_string_pretty(&SecurityConfigFile {
            pairing_pin: normalized,
        })
        .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;

        let tmp = path.with_extension("json.tmp");
        fs::write(&tmp, payload)?;
        if path.exists() {
            let _ = fs::remove_file(path);
        }
        fs::rename(tmp, path)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn verifies_pin_in_constant_time() {
        assert!(SecurityEngine::verify_pairing_pin("4829", "4829"));
        assert!(SecurityEngine::verify_pairing_pin(" 4829 ", "4829"));
        assert!(!SecurityEngine::verify_pairing_pin("4820", "4829"));
        assert!(!SecurityEngine::verify_pairing_pin("482", "4829"));
        assert!(!SecurityEngine::verify_pairing_pin("", "4829"));
    }

    #[test]
    fn saves_and_loads_pin_config() {
        let tmp = std::env::temp_dir().join(format!("streamdock_sec_{}.json", uuid::Uuid::new_v4()));
        SecurityEngine::save_pairing_pin_to_path(&tmp, Some("7391")).unwrap();
        assert_eq!(SecurityEngine::load_pairing_pin_from_path(&tmp).as_deref(), Some("7391"));

        SecurityEngine::save_pairing_pin_to_path(&tmp, None).unwrap();
        assert_eq!(SecurityEngine::load_pairing_pin_from_path(&tmp), None);
        let _ = fs::remove_file(&tmp);
    }
}
