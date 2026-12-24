use serde::{Deserialize, Serialize};
use crate::plugins::audio_mixer::AudioMixerPlugin;
use crate::plugins::obs_websocket::{ObsLiveStatus, ObsWebsocketPlugin};
use crate::plugins::system_monitor::SystemMonitorPlugin;

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct NowPlayingInfo {
    pub title: String,
    pub artist: String,
    pub source_app: String,
    pub is_playing: bool,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct LiveStateSnapshot {
    pub local_time: String,
    pub obs: ObsLiveStatus,
    pub now_playing: NowPlayingInfo,
    pub master_volume_percent: u8,
    pub master_muted: bool,
    pub mic_volume_percent: u8,
    pub mic_muted: bool,
    pub default_output_name: String,
    pub cpu_percent: f32,
    pub ram_percent: f32,
    pub gpu_percent: f32,
}

pub struct LiveStatePlugin;

impl LiveStatePlugin {
    pub async fn collect() -> LiveStateSnapshot {
        let local_time = chrono::Local::now().format("%H:%M:%S").to_string();

        let obs = tokio::time::timeout(
            std::time::Duration::from_millis(950),
            ObsWebsocketPlugin::get_live_status(),
        )
        .await
        .ok()
        .flatten()
        .unwrap_or_default();

        let (mixer, now_playing, sys) = tokio::task::spawn_blocking(|| {
            let mixer = AudioMixerPlugin::get_snapshot();
            let np = detect_now_playing();
            let sys = SystemMonitorPlugin::get_snapshot();
            (mixer, np, sys)
        })
        .await
        .unwrap_or_else(|_| {
            (
                AudioMixerPlugin::get_snapshot(),
                NowPlayingInfo::default(),
                SystemMonitorPlugin::get_snapshot(),
            )
        });

        LiveStateSnapshot {
            local_time,
            obs,
            now_playing,
            master_volume_percent: mixer.master_volume_percent,
            master_muted: mixer.master_muted,
            mic_volume_percent: mixer.mic_volume_percent,
            mic_muted: mixer.mic_muted,
            default_output_name: mixer.default_output_name,
            cpu_percent: sys.cpu_usage_percent,
            ram_percent: sys.ram_usage_percent,
            gpu_percent: sys.gpu_usage_percent.unwrap_or(0.0),
        }
    }
}

/// Detects the currently playing track from Spotify / Chrome / Edge / VLC / Music window titles
/// using lightweight Win32 window enumeration (zero PowerShell overhead).
fn detect_now_playing() -> NowPlayingInfo {
    #[cfg(windows)]
    {
        let procs = crate::plugins::task_manager::TaskManagerPlugin::get_process_list();
        for p in &procs {
            let exe = p.name.to_lowercase();
            let title = p.window_title.trim();
            if title.is_empty() {
                continue;
            }
            if exe.contains("spotify") {
                if title.eq_ignore_ascii_case("Spotify")
                    || title.eq_ignore_ascii_case("Spotify Free")
                    || title.eq_ignore_ascii_case("Spotify Premium")
                {
                    return NowPlayingInfo {
                        title: "En pausa".to_string(),
                        artist: "Spotify".to_string(),
                        source_app: "Spotify".to_string(),
                        is_playing: false,
                    };
                }
                if let Some((artist, track)) = title.split_once(" - ") {
                    return NowPlayingInfo {
                        title: track.trim().to_string(),
                        artist: artist.trim().to_string(),
                        source_app: "Spotify".to_string(),
                        is_playing: true,
                    };
                }
                return NowPlayingInfo {
                    title: title.to_string(),
                    artist: "Spotify".to_string(),
                    source_app: "Spotify".to_string(),
                    is_playing: true,
                };
            }
        }
        // Fallback: YouTube / YouTube Music / Twitch in browser tab title
        for p in &procs {
            let title = p.window_title.trim();
            if title.contains(" - YouTube") {
                let clean = title
                    .split(" - YouTube")
                    .next()
                    .unwrap_or(title)
                    .trim();
                return NowPlayingInfo {
                    title: clean.to_string(),
                    artist: "YouTube".to_string(),
                    source_app: p.name.clone(),
                    is_playing: true,
                };
            }
        }
    }
    NowPlayingInfo::default()
}
