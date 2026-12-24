use tracing::info;
use crate::engines::workspace_engine::MacroStep;
use crate::plugins::audio_mixer::AudioMixerPlugin;
use crate::plugins::integrations::IntegrationsPlugin;
use crate::plugins::obs_websocket::ObsWebsocketPlugin;
use crate::plugins::process_launcher::ProcessLauncherPlugin;
use crate::plugins::soundboard::SoundboardPlugin;
use crate::plugins::streamer_bot::StreamerBotPlugin;
use crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin;
use crate::plugins::voicemeeter::VoicemeeterPlugin;
use crate::plugins::web_automation::WebAutomationPlugin;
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
            "AUDIO_MIXER" => {
                v == "MIC_MUTE_TOGGLE"
                    || v.starts_with("APP_MUTE:")
                    || v.starts_with("DEVICE_MUTE:")
            }
            "TIKTOK_LIVE_STUDIO" => matches!(v.as_str(), "TOGGLE_MIC" | "TOGGLE_AUDIO"),
            "OBS_SCENE_SWITCH" => {
                v == "TOGGLE_MUTE"
                    || v == "SELIVE_MUTE_ALERTS"
                    || v.starts_with("SOURCE_TOGGLE:")
                    || v.starts_with("SELIVE_SOURCE_TOGGLE:")
            }
            "VOICEMEETER" | "VOICEMEETER_CONTROL" => {
                v.starts_with("VOICEMEETER_TOGGLE:") || v.starts_with("VOICEMEETER_OUTPUT_")
            }
            "DISCORD_ACTION" => matches!(v.as_str(), "DISCORD_MUTE" | "MUTE" | "MUTE_MIC" | "DISCORD_DEAFEN" | "DEAFEN"),
            "KEYBOARD_HOTKEY" => !v.is_empty(),
            _ => false,
        }
    }

    pub async fn execute_multi_action(steps: &[MacroStep]) -> Result<(), String> {
        if steps.is_empty() {
            return Err("La multi-acción no tiene pasos configurados".to_string());
        }
        let mut idx = 0usize;
        while idx < steps.len() {
            let step = &steps[idx];
            let step_type = step.action_type.trim();
            let step_value = step.action_value.trim();
            if step_type.is_empty()
                || step_type.eq_ignore_ascii_case("NONE")
                || step_type.eq_ignore_ascii_case("MULTI_ACTION")
            {
                idx += 1;
                continue;
            }

            // Conditional / flow control steps in macros
            if step_type.eq_ignore_ascii_case("WAIT") {
                let ms = step_value.parse::<u64>().unwrap_or(step.delay_ms).min(60_000);
                tokio::time::sleep(tokio::time::Duration::from_millis(ms)).await;
                idx += 1;
                continue;
            }
            if step_type.eq_ignore_ascii_case("CONDITION") {
                let cond_ok = Self::evaluate_condition(step_value).await;
                if !cond_ok {
                    info!("Macro condition '{step_value}' evaluated FALSE -> skipping next step");
                    idx += 2;
                    continue;
                }
                idx += 1;
                continue;
            }
            if step_type.eq_ignore_ascii_case("REPEAT") {
                let count = step_value.parse::<usize>().unwrap_or(1).clamp(1, 20);
                if let Some(next_step) = steps.get(idx + 1) {
                    for rep in 0..count {
                        Self::execute_single_action(next_step.action_type.trim(), next_step.action_value.trim())
                            .await
                            .map_err(|e| format!("Repetición #{}: {e}", rep + 1))?;
                        if next_step.delay_ms > 0 && rep + 1 < count {
                            tokio::time::sleep(tokio::time::Duration::from_millis(next_step.delay_ms.min(60_000))).await;
                        }
                    }
                    idx += 2;
                    continue;
                }
                idx += 1;
                continue;
            }

            Self::execute_single_action(step_type, step_value)
                .await
                .map_err(|e| format!("Paso #{} ({step_type}): {e}", idx + 1))?;

            if step.delay_ms > 0 && idx + 1 < steps.len() {
                let capped_delay = step.delay_ms.min(60_000);
                tokio::time::sleep(tokio::time::Duration::from_millis(capped_delay)).await;
            }
            idx += 1;
        }
        Ok(())
    }

    async fn evaluate_condition(expr: &str) -> bool {
        let upper = expr.trim().to_uppercase();
        if let Some(obs) = ObsWebsocketPlugin::get_live_status().await {
            return match upper.as_str() {
                "IF_OBS_STREAMING" => obs.streaming,
                "IF_OBS_NOT_STREAMING" => !obs.streaming,
                "IF_OBS_RECORDING" => obs.recording,
                "IF_OBS_NOT_RECORDING" => !obs.recording,
                _ => true,
            };
        }
        matches!(upper.as_str(), "IF_OBS_NOT_STREAMING" | "IF_OBS_NOT_RECORDING")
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
                    } else if action_value.starts_with("CYCLE_AUDIO_OUTPUT")
                        || action_value.starts_with("CYCLE_AUDIO_INPUT")
                        || action_value.starts_with("SET_AUDIO_OUTPUT:")
                        || action_value.starts_with("SET_AUDIO_INPUT:")
                        || action_value.starts_with("MIC_MUTE_TOGGLE")
                        || action_value.starts_with("MIC_SET_VOL:")
                        || action_value.starts_with("VOLUME_SLIDER_MIC")
                        || action_value.starts_with("DEVICE_MUTE:")
                        || action_value.starts_with("DEVICE_VOL:")
                        || action_value.starts_with("VOLUME_SLIDER_DEVICE:")
                        || action_value.starts_with("APP_VOL:")
                        || action_value.starts_with("APP_MUTE:")
                        || action_value.starts_with("VOLUME_SLIDER_APP:")
                    {
                        AudioMixerPlugin::execute_action(action_value)
                    } else {
                        Win32InputPlugin::send_media_key(action_value)
                    }
                }
                "AUDIO_MIXER" => AudioMixerPlugin::execute_action(action_value),
                "SOUNDBOARD" => SoundboardPlugin::execute_action(action_value),
                "OPEN_URL" => WebAutomationPlugin::open_url(action_value),
                "HTTP_WEBHOOK" => WebAutomationPlugin::execute_webhook(action_value).map(|_| ()),
                "TEXT_SNIPPET" => WebAutomationPlugin::send_text_snippet(action_value),
                "AI_PROMPT" => WebAutomationPlugin::execute_ai_prompt(action_value).map(|_| ()),
                "TWITCH_ACTION" => IntegrationsPlugin::execute_twitch_action(action_value).map(|_| ()),
                "DISCORD_ACTION" => IntegrationsPlugin::execute_discord_action(action_value),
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
                    } else if action_value.starts_with("SOUNDBOARD_") {
                        SoundboardPlugin::execute_action(action_value)
                    } else if action_value.starts_with("CYCLE_AUDIO_")
                        || action_value.starts_with("SET_AUDIO_")
                        || action_value.starts_with("DEVICE_MUTE:")
                        || action_value.starts_with("DEVICE_VOL:")
                        || action_value.starts_with("VOLUME_SLIDER_DEVICE:")
                        || action_value.starts_with("APP_MUTE:")
                        || action_value.starts_with("APP_VOL:")
                        || action_value.starts_with("VOLUME_SLIDER_APP:")
                        || action_value.starts_with("MIC_MUTE_TOGGLE")
                        || action_value.starts_with("MIC_SET_VOL:")
                        || action_value.starts_with("VOLUME_SLIDER_MIC")
                    {
                        AudioMixerPlugin::execute_action(action_value)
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
        assert!(ActionEngine::is_release_revertible_action("AUDIO_MIXER", "MIC_MUTE_TOGGLE"));
        assert!(ActionEngine::is_release_revertible_action("DISCORD_ACTION", "DISCORD_MUTE"));
        assert!(ActionEngine::is_release_revertible_action("TIKTOK_LIVE_STUDIO", "TOGGLE_MIC"));
        assert!(ActionEngine::is_release_revertible_action("VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute"));
        assert!(ActionEngine::is_release_revertible_action("KEYBOARD_HOTKEY", "CTRL+SHIFT+M"));
        assert!(!ActionEngine::is_release_revertible_action("LAUNCH_APP", "notepad.exe"));
        assert!(!ActionEngine::is_release_revertible_action("SYSTEM_COMMAND", "SHUTDOWN"));
    }
}
