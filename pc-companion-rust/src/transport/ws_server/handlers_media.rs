use std::sync::Arc;

use super::{ServerState, WsEnvelope};

/// Handles media, audio mixer, soundboard, Voicemeeter, system metrics, processes and live state queries.
/// Returns `true` if the message type was handled.
pub(super) async fn try_handle_media_message(
    state: &Arc<ServerState>,
    conn_id: u64,
    envelope: &WsEnvelope,
) -> bool {
    match envelope.r#type.as_str() {
                        "get_system_metrics" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let metrics = tokio::task::spawn_blocking(
                                    crate::plugins::system_monitor::SystemMonitorPlugin::get_snapshot,
                                )
                                .await;
                                if let Ok(snapshot) = metrics {
                                    let reply = WsEnvelope {
                                        r#type: "system_metrics".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: serde_json::to_value(&snapshot).ok(),
                                    };
                                    state_clone.send_to(conn_id, &reply);
                                }
                            });
                        }
                        "get_processes" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            let known_icons: std::collections::HashSet<String> = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("known_icons"))
                                .and_then(|v| v.as_array())
                                .map(|arr| {
                                    arr.iter()
                                        .filter_map(|item| item.as_str().map(|s| s.to_string()))
                                        .collect()
                                })
                                .unwrap_or_default();
                            tokio::spawn(async move {
                                let snapshot = tokio::task::spawn_blocking(move || {
                                    crate::plugins::task_manager::TaskManagerPlugin::get_process_snapshot(
                                        &known_icons,
                                    )
                                })
                                .await
                                .unwrap_or(crate::plugins::task_manager::ProcessSnapshot {
                                    processes: Vec::new(),
                                    icons: std::collections::HashMap::new(),
                                });
                                let reply = WsEnvelope {
                                    r#type: "process_list".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "processes": snapshot.processes,
                                        "icons": snapshot.icons,
                                    })),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "kill_process" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            let pid = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("pid"))
                                .and_then(|v| v.as_u64())
                                .map(|p| p as u32);
                            let known_icons: std::collections::HashSet<String> = envelope
                                .payload
                                .as_ref()
                                .and_then(|p| p.get("known_icons"))
                                .and_then(|v| v.as_array())
                                .map(|arr| {
                                    arr.iter()
                                        .filter_map(|item| item.as_str().map(|s| s.to_string()))
                                        .collect()
                                })
                                .unwrap_or_default();
                            tokio::spawn(async move {
                                if let Some(pid) = pid {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::task_manager::TaskManagerPlugin::kill_process(pid)
                                    })
                                    .await;
                                }
                                tokio::time::sleep(tokio::time::Duration::from_millis(150)).await;
                                let snapshot = tokio::task::spawn_blocking(move || {
                                    crate::plugins::task_manager::TaskManagerPlugin::get_process_snapshot(
                                        &known_icons,
                                    )
                                })
                                .await
                                .unwrap_or(crate::plugins::task_manager::ProcessSnapshot {
                                    processes: Vec::new(),
                                    icons: std::collections::HashMap::new(),
                                });
                                let reply = WsEnvelope {
                                    r#type: "process_list".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({
                                        "processes": snapshot.processes,
                                        "icons": snapshot.icons,
                                    })),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "voicemeeter_get_state" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let vm_state = tokio::task::spawn_blocking(
                                    crate::plugins::voicemeeter::VoicemeeterPlugin::get_state,
                                )
                                .await
                                .unwrap_or_else(|_| serde_json::json!({ "available": false, "connected": false }));
                                let reply = WsEnvelope {
                                    r#type: "voicemeeter_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(vm_state),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "voicemeeter_set_param" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            let payload = envelope.payload.clone();
                            tokio::spawn(async move {
                                if let Some(ref payload) = payload {
                                    if let Some(param) = payload.get("param").and_then(|v| v.as_str()).map(|s| s.to_string()) {
                                        if let Some(val) = payload.get("value").and_then(|v| v.as_f64()) {
                                            let _ = tokio::task::spawn_blocking(move || {
                                                crate::plugins::voicemeeter::VoicemeeterPlugin::set_parameter_float(&param, val as f32)
                                            })
                                            .await;
                                        } else if payload.get("action").and_then(|v| v.as_str()) == Some("toggle") {
                                            let _ = tokio::task::spawn_blocking(move || {
                                                crate::plugins::voicemeeter::VoicemeeterPlugin::toggle_parameter(&param)
                                            })
                                            .await;
                                        }
                                    }
                                }
                                tokio::time::sleep(tokio::time::Duration::from_millis(50)).await;
                                let vm_state = tokio::task::spawn_blocking(
                                    crate::plugins::voicemeeter::VoicemeeterPlugin::get_state,
                                )
                                .await
                                .unwrap_or_else(|_| serde_json::json!({ "available": false, "connected": false }));
                                let reply = WsEnvelope {
                                    r#type: "voicemeeter_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(vm_state),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "get_audio_state" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let audio = tokio::task::spawn_blocking(
                                    crate::plugins::win32_input::Win32InputPlugin::get_audio_state,
                                )
                                .await
                                .unwrap_or_else(|_| {
                                    serde_json::json!({
                                        "pc_volume_percent": 80,
                                        "pc_muted": false,
                                        "spotify_volume_percent": 85,
                                        "spotify_muted": false,
                                        "spotify_running": false
                                    })
                                });
                                let reply = WsEnvelope {
                                    r#type: "audio_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(audio),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "get_audio_mixer" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "set_app_volume" => {
                            if let Some(ref p) = envelope.payload {
                                let pid = p.get("pid").and_then(|v| v.as_u64()).map(|v| v as u32);
                                let proc_name = p.get("process_name").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let vol = p.get("volume").and_then(|v| v.as_u64()).unwrap_or(50) as u8;
                                tokio::task::spawn_blocking(move || {
                                    let name_opt = if proc_name.is_empty() { None } else { Some(proc_name.as_str()) };
                                    let _ = crate::plugins::audio_mixer::AudioMixerPlugin::set_app_volume(pid, name_opt, vol);
                                });
                            }
                        }
                        "toggle_app_mute" => {
                            if let Some(ref p) = envelope.payload {
                                let pid = p.get("pid").and_then(|v| v.as_u64()).map(|v| v as u32);
                                let proc_name = p.get("process_name").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        let name_opt = if proc_name.is_empty() { None } else { Some(proc_name.as_str()) };
                                        crate::plugins::audio_mixer::AudioMixerPlugin::toggle_app_mute(pid, name_opt, None)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "toggle_mic_mute" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let _ = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::toggle_mic_mute,
                                )
                                .await;
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "set_mic_volume" => {
                            if let Some(ref p) = envelope.payload {
                                let vol = p.get("volume").and_then(|v| v.as_u64()).unwrap_or(50) as u8;
                                tokio::task::spawn_blocking(move || {
                                    let _ = crate::plugins::audio_mixer::AudioMixerPlugin::set_mic_volume(vol);
                                });
                            }
                        }
                        "set_audio_output" => {
                            if let Some(ref p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::audio_mixer::AudioMixerPlugin::set_default_output(&device_id)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "cycle_audio_output" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let _ = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::cycle_default_output,
                                )
                                .await;
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "set_audio_input" => {
                            if let Some(ref p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::audio_mixer::AudioMixerPlugin::set_default_input(&device_id)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "cycle_audio_input" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let _ = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::cycle_default_input,
                                )
                                .await;
                                let snap = tokio::task::spawn_blocking(
                                    crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "audio_mixer_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.broadcast_all(&reply);
                            });
                        }
                        "set_device_volume" => {
                            if let Some(ref p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let vol = p.get("volume").and_then(|v| v.as_u64()).unwrap_or(50) as u8;
                                tokio::task::spawn_blocking(move || {
                                    let _ = crate::plugins::audio_mixer::AudioMixerPlugin::set_device_volume(&device_id, vol);
                                });
                            }
                        }
                        "toggle_device_mute" => {
                            if let Some(ref p) = envelope.payload {
                                let device_id = p.get("device_id").and_then(|v| v.as_str()).unwrap_or_default().to_string();
                                let explicit_mute = p.get("muted").and_then(|v| v.as_bool());
                                let state_clone = state.clone();
                                let target_uuid = envelope.uuid.clone();
                                tokio::spawn(async move {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        crate::plugins::audio_mixer::AudioMixerPlugin::toggle_device_mute(&device_id, explicit_mute)
                                    })
                                    .await;
                                    let snap = tokio::task::spawn_blocking(
                                        crate::plugins::audio_mixer::AudioMixerPlugin::get_snapshot,
                                    )
                                    .await
                                    .unwrap_or_default();
                                    let reply = WsEnvelope {
                                        r#type: "audio_mixer_state".to_string(),
                                        uuid: target_uuid,
                                        timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                        payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                    };
                                    state_clone.broadcast_all(&reply);
                                });
                            }
                        }
                        "list_soundboard_devices" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let devices = tokio::task::spawn_blocking(
                                    crate::plugins::soundboard::SoundboardPlugin::list_wave_output_devices,
                                )
                                .await
                                .unwrap_or_default();
                                let reply = WsEnvelope {
                                    r#type: "soundboard_devices".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::json!({ "devices": devices })),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
                        "get_live_state" => {
                            let state_clone = state.clone();
                            let target_uuid = envelope.uuid.clone();
                            tokio::spawn(async move {
                                let snap = crate::plugins::live_state::LiveStatePlugin::collect().await;
                                let reply = WsEnvelope {
                                    r#type: "live_state".to_string(),
                                    uuid: target_uuid,
                                    timestamp: Some(chrono::Utc::now().timestamp_millis() as u64),
                                    payload: Some(serde_json::to_value(&snap).unwrap_or_default()),
                                };
                                state_clone.send_to(conn_id, &reply);
                            });
                        }
        _ => return false,
    }
    true
}