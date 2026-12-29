use serde_json::json;
use std::sync::Arc;
use tracing::{info, warn};

use super::{ServerState, WsEnvelope};
use crate::engines::action_engine::ActionEngine;
use crate::plugins::audio_mixer::AudioMixerPlugin;
use crate::plugins::obs_websocket::ObsWebsocketPlugin;
use crate::plugins::voicemeeter::VoicemeeterPlugin;
use crate::plugins::win32_input::Win32InputPlugin;

fn now_ms() -> u64 {
    chrono::Utc::now().timestamp_millis() as u64
}

fn reply(msg_type: &str, uuid: Option<String>, payload: serde_json::Value) -> WsEnvelope {
    WsEnvelope {
        r#type: msg_type.to_string(),
        uuid,
        timestamp: Some(now_ms()),
        payload: Some(payload),
    }
}

use crate::core::context_manager::PERMANENT_WEB_DEVICE_UUID;

/// Handles Interactive Rotary Dial (`dial_rotate`, `dial_press`) execution & cross-client state sync.
pub(super) async fn try_handle_dial_message(
    state: &Arc<ServerState>,
    is_web_viewer: bool,
    envelope: &WsEnvelope,
) -> bool {
    match envelope.r#type.as_str() {
        "dial_rotate" => {
            let Some(ref payload) = envelope.payload else {
                return true;
            };
            let button_id = payload
                .get("button_id")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();
            let raw_delta = payload
                .get("delta")
                .and_then(|v| v.as_i64())
                .unwrap_or(0) as i32;
            let raw_value = payload
                .get("value")
                .and_then(|v| v.as_i64())
                .unwrap_or(50) as i32;

            let (dial_target, delta, value, target_uuid) = if is_web_viewer {
                let Some(ctx_lock) = state.context_manager.get(PERMANENT_WEB_DEVICE_UUID) else {
                    warn!("Blocked web viewer dial_rotate: missing web workspace");
                    return true;
                };
                let ctx = ctx_lock.read().await;
                let Some(btn) = ctx
                    .workspace
                    .buttons
                    .iter()
                    .find(|b| b.id == button_id && b.widget_kind.eq_ignore_ascii_case("dial"))
                else {
                    warn!("Blocked web viewer dial_rotate for unknown/non-dial button '{button_id}'");
                    return true;
                };
                let min_v = btn.dial_min.min(btn.dial_max);
                let max_v = btn.dial_min.max(btn.dial_max);
                (
                    btn.dial_target.clone(),
                    raw_delta.clamp(-20, 20),
                    raw_value.clamp(min_v, max_v),
                    Some(PERMANENT_WEB_DEVICE_UUID.to_string()),
                )
            } else {
                let dt = payload
                    .get("dial_target")
                    .and_then(|v| v.as_str())
                    .unwrap_or("SCRUB")
                    .to_string();
                (dt, raw_delta, raw_value, envelope.uuid.clone())
            };

            let state_clone = state.clone();
            tokio::spawn(async move {
                let res = execute_dial_rotation(&dial_target, delta, value).await;
                if let Err(ref e) = res {
                    warn!("Dial rotate error ({dial_target}): {e}");
                }
                let sync_msg = reply(
                    "dial_state_update",
                    target_uuid,
                    json!({
                        "button_id": button_id,
                        "value": value,
                        "dial_target": dial_target,
                        "ok": res.is_ok()
                    }),
                );
                state_clone.broadcast_all(&sync_msg);
            });
            true
        }
        "dial_press" => {
            let Some(ref payload) = envelope.payload else {
                return true;
            };
            let (action_type, action_value, dial_target) = if is_web_viewer {
                let button_id = payload
                    .get("button_id")
                    .and_then(|v| v.as_str())
                    .unwrap_or("");
                let Some(ctx_lock) = state.context_manager.get(PERMANENT_WEB_DEVICE_UUID) else {
                    warn!("Blocked web viewer dial_press: missing web workspace");
                    return true;
                };
                let ctx = ctx_lock.read().await;
                let Some(btn) = ctx
                    .workspace
                    .buttons
                    .iter()
                    .find(|b| b.id == button_id && b.widget_kind.eq_ignore_ascii_case("dial"))
                else {
                    warn!("Blocked web viewer dial_press for unknown/non-dial button '{button_id}'");
                    return true;
                };
                (
                    btn.dial_press_action_type.clone().unwrap_or_default(),
                    btn.dial_press_action_value.clone().unwrap_or_default(),
                    btn.dial_target.clone(),
                )
            } else {
                (
                    payload
                        .get("action_type")
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .to_string(),
                    payload
                        .get("action_value")
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .to_string(),
                    payload
                        .get("dial_target")
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .to_string(),
                )
            };

            tokio::spawn(async move {
                let trimmed_type = action_type.trim();
                if trimmed_type.eq_ignore_ascii_case("DISABLED") {
                    // Explicitly disabled press action
                } else if !trimmed_type.is_empty() && !trimmed_type.eq_ignore_ascii_case("NONE") {
                    let _ = ActionEngine::execute_action(trimmed_type, &action_value).await;
                } else {
                    let _ = execute_default_dial_press(&dial_target).await;
                }
            });
            true
        }
        _ => false,
    }
}

async fn execute_dial_rotation(target: &str, delta: i32, value: i32) -> Result<(), String> {
    let trimmed = target.trim();
    let upper = trimmed.to_uppercase();
    info!("Rotary Dial rotate: target='{trimmed}' delta={delta} value={value}");

    if upper == "SCRUB" || upper == "TIMELINE" {
        let key = if delta >= 0 { "RIGHT" } else { "LEFT" }.to_string();
        return tokio::task::spawn_blocking(move || Win32InputPlugin::send_hotkey(&key))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper == "ZOOM" {
        let key = if delta >= 0 { "CTRL+PLUS" } else { "CTRL+MINUS" }.to_string();
        return tokio::task::spawn_blocking(move || Win32InputPlugin::send_hotkey(&key))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper == "SCROLL" || upper == "MOUSE_SCROLL" {
        let notches = if delta >= 0 { -2 } else { 2 };
        return tokio::task::spawn_blocking(move || Win32InputPlugin::send_mouse_wheel(notches))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper == "BRUSH_SIZE" {
        let key = if delta >= 0 { "RBRACKET" } else { "LBRACKET" }.to_string();
        return tokio::task::spawn_blocking(move || Win32InputPlugin::send_hotkey(&key))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper == "TAB_SWITCH" {
        let key = if delta >= 0 {
            "CTRL+TAB"
        } else {
            "CTRL+SHIFT+TAB"
        }
        .to_string();
        return tokio::task::spawn_blocking(move || Win32InputPlugin::send_hotkey(&key))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper.is_empty() || upper == "MASTER_VOLUME" || upper == "PC_VOLUME" {
        let pct = value.clamp(0, 100);
        return tokio::task::spawn_blocking(move || {
            Win32InputPlugin::send_media_key(&format!("VOLUME_SET:{pct}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if upper == "SPOTIFY_VOLUME" {
        let pct = value.clamp(0, 100);
        return tokio::task::spawn_blocking(move || {
            Win32InputPlugin::execute_spotify_action(&format!("SPOTIFY_SET_VOL:{pct}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if upper == "MIC_VOLUME" {
        let pct = value.clamp(0, 100);
        return tokio::task::spawn_blocking(move || {
            AudioMixerPlugin::execute_action(&format!("MIC_SET_VOL:{pct}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if let Some(app_name) = trimmed
        .strip_prefix("APP_VOL:")
        .or_else(|| trimmed.strip_prefix("app_vol:"))
    {
        let app = app_name.trim().to_string();
        let pct = value.clamp(0, 100);
        return tokio::task::spawn_blocking(move || {
            AudioMixerPlugin::execute_action(&format!("APP_VOL:{app}:{pct}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if let Some(dev_name) = trimmed
        .strip_prefix("DEVICE_VOL:")
        .or_else(|| trimmed.strip_prefix("device_vol:"))
    {
        let dev = dev_name.trim().to_string();
        let pct = value.clamp(0, 100);
        return tokio::task::spawn_blocking(move || {
            AudioMixerPlugin::execute_action(&format!("DEVICE_VOL:{dev}:{pct}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if let Some(vm_chan) = trimmed
        .strip_prefix("VM_GAIN:")
        .or_else(|| trimmed.strip_prefix("vm_gain:"))
    {
        let ch = vm_chan.trim().to_string();
        let pct = value.clamp(0, 100);
        return tokio::task::spawn_blocking(move || {
            VoicemeeterPlugin::execute_action(&format!("VOICEMEETER_SET_VOL:{ch}:{pct}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if let Some(obs_input) = trimmed
        .strip_prefix("OBS_VOL:")
        .or_else(|| trimmed.strip_prefix("obs_vol:"))
    {
        let pct = value.clamp(0, 100);
        return ObsWebsocketPlugin::switch_scene(&format!("INPUT_VOLUME:{}|{pct}", obs_input.trim()))
            .await;
    }
    if upper == "MEDIA_TRACK" {
        let media = if delta >= 0 {
            "NEXT_TRACK"
        } else {
            "PREV_TRACK"
        }
        .to_string();
        return tokio::task::spawn_blocking(move || Win32InputPlugin::send_media_key(&media))
            .await
            .map_err(|e| e.to_string())?;
    }
    if let Some(hk_pair) = trimmed
        .strip_prefix("HOTKEY:")
        .or_else(|| trimmed.strip_prefix("hotkey:"))
    {
        if let Some((ccw, cw)) = hk_pair.split_once('|') {
            let key = if delta >= 0 { cw.trim() } else { ccw.trim() }.to_string();
            return tokio::task::spawn_blocking(move || Win32InputPlugin::send_hotkey(&key))
                .await
                .map_err(|e| e.to_string())?;
        }
    }

    Ok(())
}

async fn execute_default_dial_press(target: &str) -> Result<(), String> {
    let trimmed = target.trim();
    let upper = trimmed.to_uppercase();
    if upper == "SCRUB" || upper == "TIMELINE" {
        return tokio::task::spawn_blocking(|| Win32InputPlugin::send_hotkey("SPACE"))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper == "ZOOM" {
        return tokio::task::spawn_blocking(|| Win32InputPlugin::send_hotkey("CTRL+0"))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper == "MASTER_VOLUME" || upper == "PC_VOLUME" {
        return tokio::task::spawn_blocking(|| Win32InputPlugin::send_media_key("VOLUME_MUTE"))
            .await
            .map_err(|e| e.to_string())?;
    }
    if upper == "SPOTIFY_VOLUME" {
        return tokio::task::spawn_blocking(|| {
            Win32InputPlugin::execute_spotify_action("SPOTIFY_MUTE")
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if upper == "MIC_VOLUME" {
        return tokio::task::spawn_blocking(|| AudioMixerPlugin::execute_action("MIC_MUTE_TOGGLE"))
            .await
            .map_err(|e| e.to_string())?;
    }
    if let Some(app_name) = trimmed
        .strip_prefix("APP_VOL:")
        .or_else(|| trimmed.strip_prefix("app_vol:"))
    {
        let app = app_name.trim().to_string();
        return tokio::task::spawn_blocking(move || {
            AudioMixerPlugin::execute_action(&format!("APP_MUTE:{app}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if let Some(dev_name) = trimmed
        .strip_prefix("DEVICE_VOL:")
        .or_else(|| trimmed.strip_prefix("device_vol:"))
    {
        let dev = dev_name.trim().to_string();
        return tokio::task::spawn_blocking(move || {
            AudioMixerPlugin::execute_action(&format!("DEVICE_MUTE:{dev}"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if let Some(vm_chan) = trimmed
        .strip_prefix("VM_GAIN:")
        .or_else(|| trimmed.strip_prefix("vm_gain:"))
    {
        let ch = vm_chan.trim().to_string();
        return tokio::task::spawn_blocking(move || {
            VoicemeeterPlugin::execute_action(&format!("VOICEMEETER_TOGGLE:{ch}.Mute"))
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    if let Some(obs_input) = trimmed
        .strip_prefix("OBS_VOL:")
        .or_else(|| trimmed.strip_prefix("obs_vol:"))
    {
        return ObsWebsocketPlugin::switch_scene(&format!("MUTE_INPUT:{}", obs_input.trim())).await;
    }
    if upper == "MEDIA_TRACK" {
        return tokio::task::spawn_blocking(|| Win32InputPlugin::send_media_key("PLAY_PAUSE"))
            .await
            .map_err(|e| e.to_string())?;
    }
    Ok(())
}
