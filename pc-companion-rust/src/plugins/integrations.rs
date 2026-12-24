use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::path::PathBuf;
use tracing::info;

use crate::plugins::web_automation::WebAutomationPlugin;
use crate::plugins::win32_input::Win32InputPlugin;

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TwitchConfig {
    #[serde(default)]
    pub client_id: String,
    #[serde(default)]
    pub access_token: String,
    #[serde(default)]
    pub broadcaster_id: String,
    #[serde(default)]
    pub moderator_id: String,
}

pub struct IntegrationsPlugin;

impl IntegrationsPlugin {
    pub fn twitch_config_path() -> PathBuf {
        let root = std::env::var_os("LOCALAPPDATA")
            .or_else(|| std::env::var_os("APPDATA"))
            .or_else(|| std::env::var_os("HOME"))
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("."));
        root.join("StreamDockPro").join("twitch_config.json")
    }

    pub fn load_twitch_config() -> TwitchConfig {
        let mut cfg = std::fs::read_to_string(Self::twitch_config_path())
            .ok()
            .and_then(|s| serde_json::from_str::<TwitchConfig>(&s).ok())
            .unwrap_or_default();
        cfg.access_token = crate::utils::secure_storage::unprotect_secret(&cfg.access_token);
        cfg
    }

    pub fn save_twitch_config(cfg: &TwitchConfig) -> Result<(), String> {
        let path = Self::twitch_config_path();
        let mut protected = cfg.clone();
        protected.access_token = crate::utils::secure_storage::protect_secret(&cfg.access_token);
        let json = serde_json::to_string_pretty(&protected).map_err(|e| e.to_string())?;
        crate::utils::secure_storage::write_atomic(&path, &json).map_err(|e| e.to_string())
    }

    /// Executes native Twitch Helix API actions (supports both Broadcaster & Moderator accounts).
    pub fn execute_twitch_action(action_value: &str) -> Result<String, String> {
        let cfg = Self::load_twitch_config();
        if cfg.client_id.trim().is_empty() || cfg.access_token.trim().is_empty() || cfg.broadcaster_id.trim().is_empty() {
            return Err("Configura Twitch (client_id, access_token, broadcaster_id) en twitch_config.json o desde Desktop Studio".to_string());
        }

        let mod_id = if cfg.moderator_id.trim().is_empty() {
            cfg.broadcaster_id.trim()
        } else {
            cfg.moderator_id.trim()
        };

        let mut headers = HashMap::new();
        headers.insert("Client-Id".to_string(), cfg.client_id.trim().to_string());
        headers.insert("Authorization".to_string(), format!("Bearer {}", cfg.access_token.trim()));
        headers.insert("Content-Type".to_string(), "application/json".to_string());

        let trimmed = action_value.trim();
        let upper = trimmed.to_uppercase();
        info!("Executing Twitch action: {trimmed}");

        if upper == "CREATE_CLIP" {
            let url = format!("https://api.twitch.tv/helix/clips?broadcaster_id={}", cfg.broadcaster_id.trim());
            return WebAutomationPlugin::http_request("POST", &url, &headers, None);
        }
        if upper.starts_with("STREAM_MARKER") {
            let desc = trimmed.split_once(':').map(|(_, d)| d.trim()).unwrap_or("Marcador Stream Dock Pro");
            let body = serde_json::json!({
                "user_id": cfg.broadcaster_id.trim(),
                "description": desc
            });
            return WebAutomationPlugin::http_request(
                "POST",
                "https://api.twitch.tv/helix/streams/markers",
                &headers,
                Some(&body.to_string()),
            );
        }
        if upper == "FOLLOWERS_ONLY_ON" || upper == "FOLLOWERS_ONLY" {
            let url = format!(
                "https://api.twitch.tv/helix/chat/settings?broadcaster_id={}&moderator_id={mod_id}",
                cfg.broadcaster_id.trim()
            );
            let body = serde_json::json!({ "follower_mode": true, "follower_mode_duration": 10 });
            return WebAutomationPlugin::http_request("PATCH", &url, &headers, Some(&body.to_string()));
        }
        if upper == "FOLLOWERS_ONLY_OFF" {
            let url = format!(
                "https://api.twitch.tv/helix/chat/settings?broadcaster_id={}&moderator_id={mod_id}",
                cfg.broadcaster_id.trim()
            );
            let body = serde_json::json!({ "follower_mode": false });
            return WebAutomationPlugin::http_request("PATCH", &url, &headers, Some(&body.to_string()));
        }
        if upper == "EMOTE_ONLY_ON" || upper == "EMOTE_ONLY" {
            let url = format!(
                "https://api.twitch.tv/helix/chat/settings?broadcaster_id={}&moderator_id={mod_id}",
                cfg.broadcaster_id.trim()
            );
            let body = serde_json::json!({ "emote_mode": true });
            return WebAutomationPlugin::http_request("PATCH", &url, &headers, Some(&body.to_string()));
        }
        if upper == "EMOTE_ONLY_OFF" {
            let url = format!(
                "https://api.twitch.tv/helix/chat/settings?broadcaster_id={}&moderator_id={mod_id}",
                cfg.broadcaster_id.trim()
            );
            let body = serde_json::json!({ "emote_mode": false });
            return WebAutomationPlugin::http_request("PATCH", &url, &headers, Some(&body.to_string()));
        }
        if upper == "SLOW_MODE_ON" || upper == "SLOW_MODE" {
            let url = format!(
                "https://api.twitch.tv/helix/chat/settings?broadcaster_id={}&moderator_id={mod_id}",
                cfg.broadcaster_id.trim()
            );
            let body = serde_json::json!({ "slow_mode": true, "slow_mode_wait_time": 10 });
            return WebAutomationPlugin::http_request("PATCH", &url, &headers, Some(&body.to_string()));
        }
        if let Some(secs_str) = upper.strip_prefix("START_AD:") {
            let length: u32 = secs_str.trim().parse().unwrap_or(30);
            let body = serde_json::json!({
                "broadcaster_id": cfg.broadcaster_id.trim(),
                "length": length
            });
            return WebAutomationPlugin::http_request(
                "POST",
                "https://api.twitch.tv/helix/channels/commercial",
                &headers,
                Some(&body.to_string()),
            );
        }
        if let Some(msg) = trimmed.strip_prefix("ANNOUNCE:") {
            let url = format!(
                "https://api.twitch.tv/helix/chat/announcements?broadcaster_id={}&moderator_id={mod_id}",
                cfg.broadcaster_id.trim()
            );
            let body = serde_json::json!({ "message": msg.trim(), "color": "primary" });
            return WebAutomationPlugin::http_request("POST", &url, &headers, Some(&body.to_string()));
        }
        if upper == "CLEAR_CHAT" {
            let url = format!(
                "https://api.twitch.tv/helix/moderation/chat?broadcaster_id={}&moderator_id={mod_id}",
                cfg.broadcaster_id.trim()
            );
            return WebAutomationPlugin::http_request("DELETE", &url, &headers, None);
        }

        Err(format!("Acción de Twitch no reconocida: {trimmed}"))
    }

    /// Executes reliable Discord controls without fragile RPC OAuth loops.
    pub fn execute_discord_action(action_value: &str) -> Result<(), String> {
        let trimmed = action_value.trim();
        let upper = trimmed.to_uppercase();
        info!("Executing Discord action: {trimmed}");

        let hotkey = match upper.as_str() {
            "DISCORD_MUTE" | "MUTE" | "MUTE_MIC" => "CTRL+SHIFT+M",
            "DISCORD_DEAFEN" | "DEAFEN" => "CTRL+SHIFT+D",
            "DISCORD_OVERLAY" | "TOGGLE_OVERLAY" => "SHIFT+`",
            "DISCORD_ANSWER" | "ANSWER_CALL" => "CTRL+ENTER",
            "DISCORD_DECLINE" | "DECLINE_CALL" => "ESC",
            "DISCORD_NEXT_CHANNEL" | "NEXT_CHANNEL" => "ALT+DOWN",
            "DISCORD_PREV_CHANNEL" | "PREV_CHANNEL" => "ALT+UP",
            "DISCORD_SOUNDBOARD" => "CTRL+SHIFT+B",
            "DISCORD_QUICK_SWITCHER" => "CTRL+K",
            _ => {
                if trimmed.contains('+') {
                    trimmed
                } else {
                    return Err(format!("Acción de Discord no reconocida: {trimmed}"));
                }
            }
        };

        Win32InputPlugin::send_hotkey(hotkey)
    }
}
