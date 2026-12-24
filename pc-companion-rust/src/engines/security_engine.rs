use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use crate::utils::secure_storage::{
    protect_opt_secret, unprotect_opt_secret, write_atomic,
};

pub const DEFAULT_WEB_DEVICE_NAME: &str = "🌐 Dispositivo Web";

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct WebDeviceConfig {
    pub registered: bool,
    pub pin: Option<String>,
    pub device_name: String,
}

impl Default for WebDeviceConfig {
    fn default() -> Self {
        Self {
            registered: false,
            pin: None,
            device_name: DEFAULT_WEB_DEVICE_NAME.to_string(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PersistedWebSession {
    pub session_key: String,
    pub client_id: String,
    pub display_name: String,
    pub ip: String,
    pub approved_at_ms: u64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct SecurityConfigFile {
    #[serde(default)]
    pairing_pin: Option<String>,
    #[serde(default)]
    web_registered: bool,
    #[serde(default)]
    web_pin: Option<String>,
    #[serde(default)]
    web_device_name: Option<String>,
    #[serde(default)]
    approved_web_sessions: Vec<PersistedWebSession>,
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

    /// Valida que el PIN de registro del Dispositivo Web tenga exactamente 6 dígitos numéricos.
    pub fn is_valid_six_digit_pin(pin: &str) -> bool {
        let trimmed = pin.trim();
        trimmed.len() == 6 && trimmed.chars().all(|c| c.is_ascii_digit())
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

    fn read_config_file(path: &Path) -> SecurityConfigFile {
        fs::read_to_string(path)
            .ok()
            .and_then(|c| serde_json::from_str::<SecurityConfigFile>(&c).ok())
            .unwrap_or_default()
    }

    fn write_config_file(path: &Path, cfg: &SecurityConfigFile) -> std::io::Result<()> {
        let payload = serde_json::to_string_pretty(cfg)
            .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
        write_atomic(path, &payload)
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
        let parsed = Self::read_config_file(path);
        unprotect_opt_secret(parsed.pairing_pin)
    }

    pub fn save_pairing_pin(pin: Option<&str>) -> std::io::Result<()> {
        Self::save_pairing_pin_to_path(&Self::config_path(), pin)
    }

    pub fn save_pairing_pin_to_path(path: &Path, pin: Option<&str>) -> std::io::Result<()> {
        let mut current = Self::read_config_file(path);
        current.pairing_pin = protect_opt_secret(pin);
        Self::write_config_file(path, &current)
    }

    /// Carga la configuración permanente del Dispositivo Web desde `%LOCALAPPDATA%\StreamDockPro\security.json`.
    pub fn load_web_device_config() -> WebDeviceConfig {
        Self::load_web_device_config_from_path(&Self::config_path())
    }

    pub fn load_web_device_config_from_path(path: &Path) -> WebDeviceConfig {
        let parsed = Self::read_config_file(path);
        let pin = unprotect_opt_secret(parsed.web_pin)
            .filter(|p| Self::is_valid_six_digit_pin(p));
        let registered = parsed.web_registered && pin.is_some();
        let device_name = parsed
            .web_device_name
            .map(|n| n.trim().to_string())
            .filter(|n| !n.is_empty())
            .unwrap_or_else(|| DEFAULT_WEB_DEVICE_NAME.to_string());

        WebDeviceConfig {
            registered,
            pin,
            device_name,
        }
    }

    /// Guarda de forma atómica el registro y PIN permanente de 6 dígitos del Dispositivo Web.
    pub fn save_web_device_config(config: &WebDeviceConfig) -> std::io::Result<()> {
        Self::save_web_device_config_to_path(&Self::config_path(), config)
    }

    pub fn save_web_device_config_to_path(
        path: &Path,
        config: &WebDeviceConfig,
    ) -> std::io::Result<()> {
        let mut current = Self::read_config_file(path);
        let valid_pin = config
            .pin
            .as_deref()
            .map(|p| p.trim().to_string())
            .filter(|p| Self::is_valid_six_digit_pin(p));
        current.web_registered = config.registered && valid_pin.is_some();
        current.web_pin = protect_opt_secret(valid_pin.as_deref());
        let name = config.device_name.trim();
        current.web_device_name = Some(if name.is_empty() {
            DEFAULT_WEB_DEVICE_NAME.to_string()
        } else {
            name.to_string()
        });
        Self::write_config_file(path, &current)
    }

    /// Carga las sesiones Web Deck previamente aprobadas (para sobrevivir reinicios del servidor PC).
    pub fn load_approved_web_sessions() -> Vec<PersistedWebSession> {
        Self::load_approved_web_sessions_from_path(&Self::config_path())
    }

    pub fn load_approved_web_sessions_from_path(path: &Path) -> Vec<PersistedWebSession> {
        Self::read_config_file(path).approved_web_sessions
    }

    /// Persiste de forma atómica la lista de sesiones Web Deck aprobadas.
    pub fn save_approved_web_sessions(sessions: &[PersistedWebSession]) -> std::io::Result<()> {
        Self::save_approved_web_sessions_to_path(&Self::config_path(), sessions)
    }

    pub fn save_approved_web_sessions_to_path(
        path: &Path,
        sessions: &[PersistedWebSession],
    ) -> std::io::Result<()> {
        let mut current = Self::read_config_file(path);
        current.approved_web_sessions = sessions.to_vec();
        Self::write_config_file(path, &current)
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
    fn validates_six_digit_pin_strictly() {
        assert!(SecurityEngine::is_valid_six_digit_pin("123456"));
        assert!(SecurityEngine::is_valid_six_digit_pin(" 000999 "));
        assert!(!SecurityEngine::is_valid_six_digit_pin("12345"));
        assert!(!SecurityEngine::is_valid_six_digit_pin("1234567"));
        assert!(!SecurityEngine::is_valid_six_digit_pin("12345a"));
        assert!(!SecurityEngine::is_valid_six_digit_pin(""));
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

    #[test]
    fn saves_and_loads_web_device_config_without_clobbering_pairing_pin() {
        let tmp = std::env::temp_dir().join(format!("streamdock_websec_{}.json", uuid::Uuid::new_v4()));
        SecurityEngine::save_pairing_pin_to_path(&tmp, Some("9988")).unwrap();

        let web_cfg = WebDeviceConfig {
            registered: true,
            pin: Some("654321".to_string()),
            device_name: "🌐 Dispositivo Web".to_string(),
        };
        SecurityEngine::save_web_device_config_to_path(&tmp, &web_cfg).unwrap();

        assert_eq!(SecurityEngine::load_pairing_pin_from_path(&tmp).as_deref(), Some("9988"));
        let loaded = SecurityEngine::load_web_device_config_from_path(&tmp);
        assert!(loaded.registered);
        assert_eq!(loaded.pin.as_deref(), Some("654321"));
        assert_eq!(loaded.device_name, "🌐 Dispositivo Web");

        // Changing pairing_pin must preserve permanent web registration
        SecurityEngine::save_pairing_pin_to_path(&tmp, None).unwrap();
        let reloaded = SecurityEngine::load_web_device_config_from_path(&tmp);
        assert!(reloaded.registered);
        assert_eq!(reloaded.pin.as_deref(), Some("654321"));

        let _ = fs::remove_file(&tmp);
    }
}
