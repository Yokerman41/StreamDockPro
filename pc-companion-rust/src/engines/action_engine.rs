use tracing::info;
use crate::engines::workspace_engine::MacroStep;
use crate::plugins::obs_websocket::ObsWebsocketPlugin;
use crate::plugins::process_launcher::ProcessLauncherPlugin;
use crate::plugins::streamer_bot::StreamerBotPlugin;
use crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin;
use crate::plugins::voicemeeter::VoicemeeterPlugin;
use crate::plugins::win32_input::Win32InputPlugin;

pub struct ActionEngine;

impl ActionEngine {
    pub fn parse_macro_steps(action_value: &str) -> Result<Vec<MacroStep>, String> {
        let trimmed = action_value.trim();
        if trimmed.is_empty() {
            return Ok(Vec::new());
        }
        serde_json::from_str::<Vec<MacroStep>>(trimmed)
            .map_err(|e| format!("Formato de macro inválido: {e}"))
    }

    pub fn is_release_revertible_action(action_type: &str, action_value: &str) -> bool {
        let t = action_type.trim().to_uppercase();
        let v = action_value.trim().to_uppercase();
        match t.as_str() {
            "MEDIA_CONTROL" => matches!(v.as_str(), "VOLUME_MUTE" | "SPOTIFY_MUTE"),
            "TIKTOK_LIVE_STUDIO" => matches!(v.as_str(), "TOGGLE_MIC" | "TOGGLE_AUDIO"),
            "OBS_SCENE_SWITCH" => v == "TOGGLE_MUTE" || v.starts_with("SOURCE_TOGGLE:"),
            "VOICEMEETER" | "VOICEMEETER_CONTROL" => {
                v.starts_with("VOICEMEETER_TOGGLE:") || v.starts_with("VOICEMEETER_OUTPUT_")
            }
            "KEYBOARD_HOTKEY" => !v.is_empty(),
            _ => false,
        }
    }

    pub async fn execute_multi_action(steps: &[MacroStep]) -> Result<(), String> {
        if steps.is_empty() {
            return Err("La multi-acción no tiene pasos configurados".to_string());
        }
        for (idx, step) in steps.iter().enumerate() {
            let step_type = step.action_type.trim();
            let step_value = step.action_value.trim();
            if step_type.is_empty()
                || step_type.eq_ignore_ascii_case("NONE")
                || step_type.eq_ignore_ascii_case("MULTI_ACTION")
            {
                continue;
            }
            Self::execute_single_action(step_type, step_value)
                .await
                .map_err(|e| format!("Paso #{} ({step_type}): {e}", idx + 1))?;

            if step.delay_ms > 0 && idx + 1 < steps.len() {
                let capped_delay = step.delay_ms.min(60_000);
                tokio::time::sleep(tokio::time::Duration::from_millis(capped_delay)).await;
            }
        }
        Ok(())
    }

    pub async fn execute_release_action(action_type: &str, action_value: &str) -> Result<(), String> {
        if !Self::is_release_revertible_action(action_type, action_value) {
            return Ok(());
        }
        info!("Executing Push-to-Talk release revert [{action_type}] -> [{action_value}]");
        Self::execute_single_action(action_type, action_value).await
    }

    pub async fn execute_action(action_type: &str, action_value: &str) -> Result<(), String> {
        if action_type.eq_ignore_ascii_case("MULTI_ACTION") {
            let steps = Self::parse_macro_steps(action_value)?;
            return Self::execute_multi_action(&steps).await;
        }
        Self::execute_single_action(action_type, action_value).await
    }

    async fn execute_single_action(action_type: &str, action_value: &str) -> Result<(), String> {
        info!("Executing action [{action_type}] with value [{action_value}]");

        if action_type == "OBS_SCENE_SWITCH" {
            return ObsWebsocketPlugin::switch_scene(action_value).await;
        }
        if action_type == "TIKTOK_LIVE_STUDIO" {
            return TikTokLiveStudioPlugin::execute_action(action_value).await;
        }

        let action_type_owned = action_type.to_string();
        let action_value_owned = action_value.to_string();

        tokio::task::spawn_blocking(move || {
            let action_type = action_type_owned.as_str();
            let action_value = action_value_owned.as_str();

            match action_type {
                "LAUNCH_APP" | "LAUNCH_SHORTCUT" => ProcessLauncherPlugin::launch(action_value),
                "MEDIA_CONTROL" => {
                    if action_value.starts_with("VOICEMEETER_")
                        || action_value.starts_with("VM_")
                        || action_value.starts_with("VOLUME_SLIDER_VM_")
                    {
                        VoicemeeterPlugin::execute_action(action_value)
                    } else {
                        Win32InputPlugin::send_media_key(action_value)
                    }
                }
                "VOICEMEETER" | "VOICEMEETER_CONTROL" => VoicemeeterPlugin::execute_action(action_value),
                "SYSTEM_COMMAND" => {
                    if let Some(pid_str) = action_value.strip_prefix("KILL_PROCESS:") {
                        if let Ok(pid) = pid_str.trim().parse::<u32>() {
                            return crate::plugins::task_manager::TaskManagerPlugin::kill_process(pid);
                        }
                    }
                    if action_value.starts_with("VOICEMEETER_") || action_value.starts_with("VM_") {
                        return VoicemeeterPlugin::execute_action(action_value);
                    }
                    Win32InputPlugin::execute_system_command(action_value)
                }
                "KEYBOARD_HOTKEY" => Win32InputPlugin::send_hotkey(action_value),
                "STREAMER_BOT_ACTION" => StreamerBotPlugin::run_action(action_value),
                _ => {
                    if action_value.starts_with("VOICEMEETER_")
                        || action_value.starts_with("VM_")
                        || action_value.starts_with("VOLUME_SLIDER_VM_")
                    {
                        VoicemeeterPlugin::execute_action(action_value)
                    } else {
                        info!("Generic action executed: {action_type} -> {action_value}");
                        Ok(())
                    }
                }
            }
        })
        .await
        .map_err(|e| format!("Action task panicked: {e}"))?
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_macro_steps_with_default_delay() {
        let json = r#"[
            {"action_type":"MEDIA_CONTROL","action_value":"VOLUME_MUTE"},
            {"action_type":"TIKTOK_LIVE_STUDIO","action_value":"TOGGLE_MIC","delay_ms":300}
        ]"#;
        let steps = ActionEngine::parse_macro_steps(json).expect("valid macro steps");
        assert_eq!(steps.len(), 2);
        assert_eq!(steps[0].delay_ms, 150);
        assert_eq!(steps[1].delay_ms, 300);
        assert_eq!(steps[1].action_value, "TOGGLE_MIC");
    }

    #[test]
    fn release_revertible_only_for_toggle_or_hotkey_actions() {
        assert!(ActionEngine::is_release_revertible_action("MEDIA_CONTROL", "VOLUME_MUTE"));
        assert!(ActionEngine::is_release_revertible_action("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC"));
        assert!(ActionEngine::is_release_revertible_action("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute"));
        assert!(ActionEngine::is_release_revertible_action("KEYBOARD_HOTKEY", "CTRL+SHIFT+M"));
        assert!(!ActionEngine::is_release_revertible_action("LAUNCH_APP", "notepad.exe"));
        assert!(!ActionEngine::is_release_revertible_action("SYSTEM_COMMAND", "SHUTDOWN"));
    }
}
