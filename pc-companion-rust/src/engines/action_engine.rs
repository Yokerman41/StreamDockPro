use tracing::info;
use crate::plugins::obs_websocket::ObsWebsocketPlugin;
use crate::plugins::process_launcher::ProcessLauncherPlugin;
use crate::plugins::streamer_bot::StreamerBotPlugin;
use crate::plugins::tiktok_live_studio::TikTokLiveStudioPlugin;
use crate::plugins::voicemeeter::VoicemeeterPlugin;
use crate::plugins::win32_input::Win32InputPlugin;

pub struct ActionEngine;

impl ActionEngine {
    pub async fn execute_action(action_type: &str, action_value: &str) -> Result<(), String> {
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
