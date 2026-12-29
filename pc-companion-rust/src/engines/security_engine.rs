use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::BTreeMap;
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
    /// Por seguridad, la aprobación de dispositivos LAN viene activada por defecto (`None` => `true`).
    #[serde(default)]
    require_approval: Option<bool>,
    #[serde(default)]
    approved_client_uuids: Vec<String>,
    /// Mapa `client_uuid -> token secreto de 256 bits` (cifrado con DPAPI en Windows).
    /// Sustituye la confianza por UUID desnudo por prueba HMAC-SHA256 challenge-response.
    #[serde(default)]
    approved_device_tokens: BTreeMap<String, String>,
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

    /// Ruta del token local de sesión usado por Desktop Studio para autenticarse vía loopback
    /// (impide que pestañas web locales en `127.0.0.1` hereden privilegios de administrador).
    pub fn local_session_token_path() -> PathBuf {
        Self::config_path()
            .parent()
            .map(|p| p.join("local_session.token"))
            .unwrap_or_else(|| PathBuf::from("local_session.token"))
    }

    /// Genera un token criptográfico aleatorio de 256 bits (64 caracteres hex) usando CSPRNG del SO.
    pub fn generate_random_token_256_hex() -> String {
        let mut hasher = Sha256::new();
        hasher.update(uuid::Uuid::new_v4().as_bytes());
        hasher.update(uuid::Uuid::new_v4().as_bytes());
        hasher.update(uuid::Uuid::new_v4().as_bytes());
        hasher.update(std::process::id().to_le_bytes());
        hasher.update(chrono::Utc::now().timestamp_nanos_opt().unwrap_or(0).to_le_bytes());
        hex_encode(&hasher.finalize())
    }

    /// Genera un token criptográfico de 256 bits por arranque y lo guarda atómicamente en disco.
    pub fn generate_and_save_local_session_token() -> std::io::Result<String> {
        let token = Self::generate_random_token_256_hex();
        write_atomic(&Self::local_session_token_path(), &token)?;
        Ok(token)
    }

    /// Valida que el PIN de registro del Dispositivo Web tenga exactamente 6 dígitos numéricos.
    pub fn is_valid_six_digit_pin(pin: &str) -> bool {
        let trimmed = pin.trim();
        trimmed.len() == 6 && trimmed.chars().all(|c| c.is_ascii_digit())
    }

    /// Comparación en tiempo constante para evitar fugas de información por temporización.
    pub fn verify_constant_time(input: &str, expected: &str) -> bool {
        let a = input.trim().as_bytes();
        let b = expected.trim().as_bytes();
        if a.len() != b.len() {
            return false;
        }
        let mut diff = 0u8;
        for (x, y) in a.iter().zip(b.iter()) {
            diff |= x ^ y;
        }
        diff == 0
    }

    /// Comparación en tiempo constante para PINs de emparejamiento.
    pub fn verify_pairing_pin(input_pin: &str, expected_pin: &str) -> bool {
        Self::verify_constant_time(input_pin, expected_pin)
    }

    /// Calcula HMAC-SHA256 (RFC 2104) en hexadecimal minúscula sin dependencias adicionales.
    pub fn hmac_sha256_hex(key: &str, message: &str) -> String {
        const BLOCK_SIZE: usize = 64;
        let key_bytes = key.as_bytes();
        let mut key_block = [0u8; BLOCK_SIZE];
        if key_bytes.len() > BLOCK_SIZE {
            let hashed = Sha256::digest(key_bytes);
            key_block[..hashed.len()].copy_from_slice(&hashed);
        } else {
            key_block[..key_bytes.len()].copy_from_slice(key_bytes);
        }

        let mut i_key_pad = [0x36u8; BLOCK_SIZE];
        let mut o_key_pad = [0x5cu8; BLOCK_SIZE];
        for i in 0..BLOCK_SIZE {
            i_key_pad[i] ^= key_block[i];
            o_key_pad[i] ^= key_block[i];
        }

        let mut inner = Sha256::new();
        inner.update(i_key_pad);
        inner.update(message.as_bytes());
        let inner_hash = inner.finalize();

        let mut outer = Sha256::new();
        outer.update(o_key_pad);
        outer.update(inner_hash);
        hex_encode(&outer.finalize())
    }

    /// Verifica una prueba challenge-response `HMAC-SHA256(key = expected_pin, msg = "<nonce>:<client_id>")`
    /// para evitar transmisión en texto plano y ataques de replay del PIN.
    pub fn verify_pin_proof(proof: &str, expected_pin: &str, nonce: &str, client_id: &str) -> bool {
        let trimmed_proof = proof.trim().to_ascii_lowercase();
        if trimmed_proof.len() != 64 || nonce.trim().is_empty() {
            return false;
        }
        let msg = format!("{}:{}", nonce.trim(), client_id.trim());
        let expected_hex = Self::hmac_sha256_hex(expected_pin.trim(), &msg);
        Self::verify_constant_time(&trimmed_proof, &expected_hex)
    }

    /// Verifica una prueba challenge-response de dispositivo aprobado:
    /// `HMAC-SHA256(key = device_token, msg = "device:<nonce>:<client_id>")`.
    /// Al usar un secreto de 256 bits con separación de dominio (`device:`), impide suplantar
    /// un dispositivo copiando su UUID y resiste fuerza bruta offline.
    pub fn verify_device_proof(
        proof: &str,
        device_token: &str,
        nonce: &str,
        client_id: &str,
    ) -> bool {
        let trimmed_proof = proof.trim().to_ascii_lowercase();
        let trimmed_token = device_token.trim();
        if trimmed_proof.len() != 64 || trimmed_token.is_empty() || nonce.trim().is_empty() {
            return false;
        }
        let msg = format!("device:{}:{}", nonce.trim(), client_id.trim());
        let expected_hex = Self::hmac_sha256_hex(trimmed_token, &msg);
        Self::verify_constant_time(&trimmed_proof, &expected_hex)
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

    /// Carga si se requiere aprobación manual para nuevos clientes LAN (activado por defecto).
    pub fn load_require_approval() -> bool {
        Self::load_require_approval_from_path(&Self::config_path())
    }

    pub fn load_require_approval_from_path(path: &Path) -> bool {
        Self::read_config_file(path).require_approval.unwrap_or(true)
    }

    pub fn save_require_approval(enabled: bool) -> std::io::Result<()> {
        Self::save_require_approval_to_path(&Self::config_path(), enabled)
    }

    pub fn save_require_approval_to_path(path: &Path, enabled: bool) -> std::io::Result<()> {
        let mut current = Self::read_config_file(path);
        current.require_approval = Some(enabled);
        Self::write_config_file(path, &current)
    }

    /// Carga la lista de UUIDs de clientes LAN previamente aprobados por el anfitrión.
    pub fn load_approved_client_uuids() -> Vec<String> {
        Self::load_approved_client_uuids_from_path(&Self::config_path())
    }

    pub fn load_approved_client_uuids_from_path(path: &Path) -> Vec<String> {
        Self::read_config_file(path).approved_client_uuids
    }

    pub fn save_approved_client_uuids(uuids: &[String]) -> std::io::Result<()> {
        Self::save_approved_client_uuids_to_path(&Self::config_path(), uuids)
    }

    pub fn save_approved_client_uuids_to_path(
        path: &Path,
        uuids: &[String],
    ) -> std::io::Result<()> {
        let mut current = Self::read_config_file(path);
        current.approved_client_uuids = uuids.to_vec();
        Self::write_config_file(path, &current)
    }

    /// Carga el mapa `client_uuid -> device_token` (descifrado vía DPAPI en Windows).
    pub fn load_approved_device_tokens() -> BTreeMap<String, String> {
        Self::load_approved_device_tokens_from_path(&Self::config_path())
    }

    pub fn load_approved_device_tokens_from_path(path: &Path) -> BTreeMap<String, String> {
        let parsed = Self::read_config_file(path);
        let mut out = BTreeMap::new();
        for (uuid, protected_tok) in parsed.approved_device_tokens {
            let clean_uuid = uuid.trim().to_string();
            if clean_uuid.is_empty() {
                continue;
            }
            if let Some(plain_tok) = unprotect_opt_secret(Some(protected_tok)) {
                if !plain_tok.is_empty() {
                    out.insert(clean_uuid, plain_tok);
                }
            }
        }
        out
    }

    /// Guarda atómicamente el mapa `client_uuid -> device_token`, cifrando cada secreto con DPAPI.
    pub fn save_approved_device_tokens(tokens: &BTreeMap<String, String>) -> std::io::Result<()> {
        Self::save_approved_device_tokens_to_path(&Self::config_path(), tokens)
    }

    pub fn save_approved_device_tokens_to_path(
        path: &Path,
        tokens: &BTreeMap<String, String>,
    ) -> std::io::Result<()> {
        let mut current = Self::read_config_file(path);
        let mut protected_map = BTreeMap::new();
        for (uuid, plain_tok) in tokens {
            let clean_uuid = uuid.trim();
            let clean_tok = plain_tok.trim();
            if clean_uuid.is_empty() || clean_tok.is_empty() {
                continue;
            }
            if let Some(enc) = protect_opt_secret(Some(clean_tok)) {
                protected_map.insert(clean_uuid.to_string(), enc);
            }
        }
        current.approved_device_tokens = protected_map;
        // Limpiar lista legacy de UUIDs desnudos para que el archivo solo confíe en tokens criptográficos
        current.approved_client_uuids.clear();
        Self::write_config_file(path, &current)
    }
}

fn hex_encode(bytes: &[u8]) -> String {
    let mut out = String::with_capacity(bytes.len() * 2);
    for b in bytes {
        use std::fmt::Write;
        let _ = write!(&mut out, "{b:02x}");
    }
    out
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

    #[test]
    fn computes_rfc2104_hmac_sha256_vector_and_verifies_pin_proof() {
        // Known RFC 2104 / Wikipedia HMAC-SHA256 test vector
        let digest = SecurityEngine::hmac_sha256_hex(
            "key",
            "The quick brown fox jumps over the lazy dog",
        );
        assert_eq!(
            digest,
            "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8"
        );

        let nonce = "a1b2c3d4e5f60718293a4b5c6d7e8f90";
        let client_id = "android-uuid-123";
        let expected_pin = "482915";
        let msg = format!("{nonce}:{client_id}");
        let valid_proof = SecurityEngine::hmac_sha256_hex(expected_pin, &msg);

        assert!(SecurityEngine::verify_pin_proof(
            &valid_proof,
            expected_pin,
            nonce,
            client_id
        ));
        assert!(SecurityEngine::verify_pin_proof(
            &valid_proof.to_ascii_uppercase(),
            expected_pin,
            nonce,
            client_id
        ));
        assert!(!SecurityEngine::verify_pin_proof(
            &valid_proof,
            "000000",
            nonce,
            client_id
        ));
        assert!(!SecurityEngine::verify_pin_proof(
            &valid_proof,
            expected_pin,
            "different-nonce",
            client_id
        ));
        assert!(!SecurityEngine::verify_pin_proof(
            &valid_proof,
            expected_pin,
            nonce,
            "other-client"
        ));
        assert!(!SecurityEngine::verify_pin_proof(
            "not-valid-hex",
            expected_pin,
            nonce,
            client_id
        ));
    }

    #[test]
    fn require_approval_defaults_to_true_and_persists_with_approved_uuids() {
        let tmp = std::env::temp_dir().join(format!(
            "streamdock_approval_{}.json",
            uuid::Uuid::new_v4()
        ));
        // Missing file must default to secure-by-default (`true`)
        assert!(SecurityEngine::load_require_approval_from_path(&tmp));
        assert!(SecurityEngine::load_approved_client_uuids_from_path(&tmp).is_empty());

        SecurityEngine::save_require_approval_to_path(&tmp, false).unwrap();
        SecurityEngine::save_approved_client_uuids_to_path(
            &tmp,
            &["dev-1".to_string(), "dev-2".to_string()],
        )
        .unwrap();

        assert!(!SecurityEngine::load_require_approval_from_path(&tmp));
        assert_eq!(
            SecurityEngine::load_approved_client_uuids_from_path(&tmp),
            vec!["dev-1".to_string(), "dev-2".to_string()]
        );

        // Toggling require_approval back to true preserves approved UUIDs
        SecurityEngine::save_require_approval_to_path(&tmp, true).unwrap();
        assert!(SecurityEngine::load_require_approval_from_path(&tmp));
        assert_eq!(
            SecurityEngine::load_approved_client_uuids_from_path(&tmp).len(),
            2
        );

        let _ = fs::remove_file(&tmp);
    }

    #[test]
    fn device_token_persists_protected_and_verifies_domain_separated_hmac_proof() {
        let tmp = std::env::temp_dir().join(format!(
            "streamdock_devtok_{}.json",
            uuid::Uuid::new_v4()
        ));
        let token = SecurityEngine::generate_random_token_256_hex();
        assert_eq!(token.len(), 64);
        assert!(token.chars().all(|c| c.is_ascii_hexdigit()));

        let mut map = BTreeMap::new();
        map.insert("pixel-9-uuid".to_string(), token.clone());
        SecurityEngine::save_approved_device_tokens_to_path(&tmp, &map).unwrap();

        let loaded = SecurityEngine::load_approved_device_tokens_from_path(&tmp);
        assert_eq!(loaded.get("pixel-9-uuid").map(String::as_str), Some(token.as_str()));

        let nonce = "aabbccddeeff00112233445566778899";
        let client_id = "pixel-9-uuid";
        let valid_proof =
            SecurityEngine::hmac_sha256_hex(&token, &format!("device:{nonce}:{client_id}"));
        assert!(SecurityEngine::verify_device_proof(
            &valid_proof,
            &token,
            nonce,
            client_id
        ));

        // Cross-domain PIN proof (without "device:" prefix) must be rejected
        let pin_domain_proof =
            SecurityEngine::hmac_sha256_hex(&token, &format!("{nonce}:{client_id}"));
        assert!(!SecurityEngine::verify_device_proof(
            &pin_domain_proof,
            &token,
            nonce,
            client_id
        ));

        // Spoofed UUID without matching token -> rejected
        assert!(!SecurityEngine::verify_device_proof(
            &valid_proof,
            &token,
            nonce,
            "spoofed-uuid"
        ));
        assert!(!SecurityEngine::verify_device_proof(
            "",
            &token,
            nonce,
            client_id
        ));

        let _ = fs::remove_file(&tmp);
    }
}
