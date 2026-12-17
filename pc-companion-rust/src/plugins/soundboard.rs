use serde::{Deserialize, Serialize};
use std::collections::hash_map::DefaultHasher;
use std::hash::{Hash, Hasher};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use tracing::{info, warn};

static ALIAS_COUNTER: AtomicU64 = AtomicU64::new(1);

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SoundboardPlayRequest {
    pub path: String,
    #[serde(default = "default_vol")]
    pub volume: u8,
    #[serde(default = "default_mode")]
    pub mode: String, // "cut" (default, single-channel restart) | "restart" | "toggle" | legacy "overlap"
    #[serde(default)]
    pub output_device: Option<String>,
}

fn default_vol() -> u8 {
    90
}

fn default_mode() -> String {
    "cut".to_string()
}

pub struct SoundboardPlugin;

impl SoundboardPlugin {
    pub fn execute_action(action_value: &str) -> Result<(), String> {
        let trimmed = action_value.trim();
        let upper = trimmed.to_uppercase();

        if upper == "SOUNDBOARD_STOP_ALL" || upper == "STOP_ALL" || upper == "STOP" {
            return Self::stop_all();
        }

        if let Some(rest) = trimmed
            .strip_prefix("SOUNDBOARD_RANDOM:")
            .or_else(|| trimmed.strip_prefix("RANDOM:"))
        {
            let (folder, vol, mode, device) = Self::parse_params(rest);
            let chosen = Self::pick_random_audio_from_folder(&folder)?;
            return Self::play_file(&chosen, vol, &mode, device.as_deref());
        }

        if trimmed.starts_with('{') {
            if let Ok(req) = serde_json::from_str::<SoundboardPlayRequest>(trimmed) {
                let p = Path::new(&req.path);
                if p.is_dir() {
                    let chosen = Self::pick_random_audio_from_folder(&req.path)?;
                    return Self::play_file(&chosen, req.volume, &req.mode, req.output_device.as_deref());
                }
                return Self::play_file(&req.path, req.volume, &req.mode, req.output_device.as_deref());
            }
        }

        let payload = trimmed
            .strip_prefix("SOUNDBOARD_PLAY:")
            .or_else(|| trimmed.strip_prefix("PLAY:"))
            .unwrap_or(trimmed);

        let (path_str, vol, mode, device) = Self::parse_params(payload);
        if path_str.is_empty() {
            return Err("No se especificó ningún archivo o carpeta de audio".to_string());
        }
        let path = Path::new(&path_str);
        if path.is_dir() {
            let chosen = Self::pick_random_audio_from_folder(&path_str)?;
            return Self::play_file(&chosen, vol, &mode, device.as_deref());
        }
        Self::play_file(&path_str, vol, &mode, device.as_deref())
    }

    pub fn parse_params(raw: &str) -> (String, u8, String, Option<String>) {
        // Format: C:\sounds\airhorn.mp3|vol=85|mode=cut|device=CABLE Input
        let mut parts = raw.split('|');
        let path = parts.next().unwrap_or("").trim().trim_matches('"').to_string();
        let mut vol = 90u8;
        let mut mode = "cut".to_string();
        let mut device: Option<String> = None;

        for part in parts {
            let p = part.trim();
            if let Some((k, v)) = p.split_once('=') {
                match k.trim().to_lowercase().as_str() {
                    "vol" | "volume" => {
                        if let Ok(n) = v.trim().parse::<u8>() {
                            vol = n.min(100);
                        }
                    }
                    "mode" => {
                        let m = v.trim().to_lowercase();
                        if matches!(m.as_str(), "cut" | "restart" | "toggle" | "overlap") {
                            mode = m;
                        }
                    }
                    "device" | "output" => {
                        let d = v.trim();
                        if !d.is_empty() && !d.eq_ignore_ascii_case("default") {
                            device = Some(d.to_string());
                        }
                    }
                    _ => {}
                }
            }
        }
        (path, vol, mode, device)
    }

    pub fn pick_random_audio_from_folder(folder: &str) -> Result<String, String> {
        let dir = Path::new(folder);
        if !dir.is_dir() {
            return Err(format!("Carpeta de sonidos no encontrada: {folder}"));
        }
        let mut candidates: Vec<PathBuf> = Vec::new();
        let entries = std::fs::read_dir(dir)
            .map_err(|e| format!("No se pudo leer la carpeta de sonidos: {e}"))?;
        for entry in entries.flatten() {
            let p = entry.path();
            if p.is_file() {
                if let Some(ext) = p.extension().and_then(|e| e.to_str()) {
                    if matches!(
                        ext.to_lowercase().as_str(),
                        "mp3" | "wav" | "ogg" | "flac" | "m4a" | "wma"
                    ) {
                        candidates.push(p);
                    }
                }
            }
        }
        if candidates.is_empty() {
            return Err(format!("La carpeta '{folder}' no contiene archivos de audio (.mp3/.wav/.ogg/.m4a)"));
        }
        let mut hasher = DefaultHasher::new();
        std::time::SystemTime::now().hash(&mut hasher);
        ALIAS_COUNTER.fetch_add(1, Ordering::Relaxed).hash(&mut hasher);
        let idx = (hasher.finish() as usize) % candidates.len();
        Ok(candidates[idx].to_string_lossy().to_string())
    }

    pub fn play_file(path: &str, volume: u8, mode: &str, output_device: Option<&str>) -> Result<(), String> {
        if !Path::new(path).exists() {
            return Err(format!("Archivo de sonido no encontrado: {path}"));
        }
        // Single-channel Soundboard engine: any new trigger immediately cancels any currently
        // playing sound and restarts the requested clip from 0:00 (including legacy mode=overlap
        // buttons so sounds never stack/overlap). Explicit mode=toggle stops if same clip plays.
        let toggle = mode.eq_ignore_ascii_case("toggle");
        info!("Soundboard play: '{path}' (vol={volume}%, mode={mode}, toggle={toggle}, device={output_device:?})");

        #[cfg(windows)]
        {
            win_soundboard::play_windows(path, volume, output_device, toggle)
        }
        #[cfg(not(windows))]
        {
            let _ = (path, volume, mode, output_device, toggle);
            Ok(())
        }
    }

    pub fn stop_all() -> Result<(), String> {
        info!("Soundboard stopping all active sounds");
        #[cfg(windows)]
        {
            win_soundboard::stop_all_windows();
        }
        Ok(())
    }

    pub fn list_wave_output_devices() -> Vec<String> {
        #[cfg(windows)]
        {
            win_soundboard::list_wave_out_names()
        }
        #[cfg(not(windows))]
        {
            Vec::new()
        }
    }
}

#[cfg(windows)]
mod win_soundboard {
    use super::*;
    use std::sync::mpsc::{self, RecvTimeoutError, Sender};
    use std::sync::OnceLock;
    use std::time::Duration;

    #[repr(C)]
    struct WAVEOUTCAPSW {
        w_mid: u16,
        w_pid: u16,
        v_driver_version: u32,
        sz_pname: [u16; 32],
        dw_formats: u32,
        w_channels: u16,
        w_reserved1: u16,
        dw_support: u32,
    }

    #[link(name = "winmm")]
    extern "system" {
        fn mciSendStringW(
            lpsz_command: *const u16,
            lpsz_return_string: *mut u16,
            cch_return: u32,
            hwnd_callback: isize,
        ) -> u32;
        fn waveOutGetNumDevs() -> u32;
        fn waveOutGetDevCapsW(u_device_id: usize, pwoc: *mut WAVEOUTCAPSW, cbwoc: u32) -> u32;
    }

    enum SoundboardCmd {
        Play {
            path: String,
            volume: u8,
            output_device: Option<String>,
            toggle: bool,
        },
        StopAll,
    }

    struct ActiveSound {
        alias: String,
        path_key: String,
        device_id: Option<u32>,
    }

    static WORKER_TX: OnceLock<Sender<SoundboardCmd>> = OnceLock::new();

    fn mci_send(cmd: &str) -> Result<String, u32> {
        let wide: Vec<u16> = cmd.encode_utf16().chain(std::iter::once(0)).collect();
        let mut ret = [0u16; 256];
        let err = unsafe { mciSendStringW(wide.as_ptr(), ret.as_mut_ptr(), ret.len() as u32, 0) };
        if err != 0 {
            return Err(err);
        }
        let len = ret.iter().position(|&c| c == 0).unwrap_or(ret.len());
        Ok(String::from_utf16_lossy(&ret[..len]))
    }

    fn normalize_path_key(path: &str) -> String {
        path.trim().replace('/', "\\").to_lowercase()
    }

    fn is_alias_playing(alias: &str) -> bool {
        mci_send(&format!("status {alias} mode"))
            .map(|s| s.trim().eq_ignore_ascii_case("playing"))
            .unwrap_or(false)
    }

    fn stop_and_close_active(active: &mut Option<ActiveSound>) {
        if let Some(snd) = active.take() {
            let _ = mci_send(&format!("stop {}", snd.alias));
            let _ = mci_send(&format!("close {}", snd.alias));
        }
    }

    fn worker_sender() -> &'static Sender<SoundboardCmd> {
        WORKER_TX.get_or_init(|| {
            let (tx, rx) = mpsc::channel::<SoundboardCmd>();
            std::thread::Builder::new()
                .name("soundboard-mci-worker".to_string())
                .spawn(move || {
                    // Single dedicated MCI thread: Windows WinMM ties MCI device aliases to the
                    // thread that opened them, so running all open/play/stop/close calls here
                    // guarantees instant cancellation & restart with zero overlap.
                    let mut active: Option<ActiveSound> = None;

                    loop {
                        let first_cmd = if active.is_some() {
                            match rx.recv_timeout(Duration::from_millis(450)) {
                                Ok(cmd) => Some(cmd),
                                Err(RecvTimeoutError::Timeout) => {
                                    // Release the audio file handle as soon as natural playback ends
                                    if let Some(ref snd) = active {
                                        if !is_alias_playing(&snd.alias) {
                                            stop_and_close_active(&mut active);
                                        }
                                    }
                                    None
                                }
                                Err(RecvTimeoutError::Disconnected) => break,
                            }
                        } else {
                            match rx.recv() {
                                Ok(cmd) => Some(cmd),
                                Err(_) => break,
                            }
                        };

                        let Some(mut latest_cmd) = first_cmd else {
                            continue;
                        };

                        // Coalesce burst clicks so rapid tapping jumps immediately to the latest press
                        while let Ok(next_cmd) = rx.try_recv() {
                            latest_cmd = next_cmd;
                        }

                        match latest_cmd {
                            SoundboardCmd::StopAll => {
                                stop_and_close_active(&mut active);
                                let _ = mci_send("stop all");
                                let _ = mci_send("close all");
                            }
                            SoundboardCmd::Play {
                                path,
                                volume,
                                output_device,
                                toggle,
                            } => {
                                let vol_mci = ((volume.min(100) as u32) * 10).min(1000);
                                let device_id = output_device.as_deref().and_then(find_wave_out_id);
                                let path_key = normalize_path_key(&path);

                                if let Some(ref cur) = active {
                                    let same_clip = cur.path_key == path_key && cur.device_id == device_id;
                                    if toggle && same_clip && is_alias_playing(&cur.alias) {
                                        stop_and_close_active(&mut active);
                                        continue;
                                    }

                                    // Fast-path restart from 0:00 if same clip & device is already open
                                    if same_clip {
                                        let alias = cur.alias.clone();
                                        let _ = mci_send(&format!("stop {alias}"));
                                        let _ = mci_send(&format!("setaudio {alias} volume to {vol_mci}"));
                                        if mci_send(&format!("play {alias} from 0")).is_ok() {
                                            continue;
                                        }
                                        // Fallback if codec/driver doesn't support `from 0`: reopen cleanly
                                        stop_and_close_active(&mut active);
                                    } else {
                                        // Option 2: cut any previously playing sound before starting the new one
                                        stop_and_close_active(&mut active);
                                    }
                                }

                                let alias = format!("sdp_snd_{}", ALIAS_COUNTER.fetch_add(1, Ordering::Relaxed));
                                let escaped = path.replace('"', "");
                                let is_wav = path_key.ends_with(".wav");
                                let media_type = if is_wav && device_id.is_some() {
                                    "waveaudio"
                                } else {
                                    "mpegvideo"
                                };

                                let open_cmd = format!("open \"{escaped}\" type {media_type} alias {alias}");
                                if let Err(err) = mci_send(&open_cmd) {
                                    warn!("MCI open failed ({err}) for '{escaped}', trying fallback without type");
                                    let fallback = format!("open \"{escaped}\" alias {alias}");
                                    if let Err(err2) = mci_send(&fallback) {
                                        warn!("MCI fallback open failed ({err2}) for '{escaped}'");
                                        continue;
                                    }
                                }

                                if let Some(dev_id) = device_id {
                                    let _ = mci_send(&format!("set {alias} output {dev_id}"));
                                }
                                let _ = mci_send(&format!("setaudio {alias} volume to {vol_mci}"));

                                if let Err(err) = mci_send(&format!("play {alias} from 0")) {
                                    if let Err(err2) = mci_send(&format!("play {alias}")) {
                                        warn!("MCI play failed ({err} / {err2}) for {alias}");
                                        let _ = mci_send(&format!("close {alias}"));
                                        continue;
                                    }
                                }

                                active = Some(ActiveSound {
                                    alias,
                                    path_key,
                                    device_id,
                                });
                            }
                        }
                    }

                    stop_and_close_active(&mut active);
                })
                .expect("failed to spawn soundboard MCI worker thread");
            tx
        })
    }

    pub fn list_wave_out_names() -> Vec<String> {
        let mut names = Vec::new();
        let count = unsafe { waveOutGetNumDevs() };
        for i in 0..count {
            let mut caps: WAVEOUTCAPSW = unsafe { std::mem::zeroed() };
            let res = unsafe {
                waveOutGetDevCapsW(
                    i as usize,
                    &mut caps,
                    std::mem::size_of::<WAVEOUTCAPSW>() as u32,
                )
            };
            if res == 0 {
                let len = caps.sz_pname.iter().position(|&c| c == 0).unwrap_or(caps.sz_pname.len());
                let name = String::from_utf16_lossy(&caps.sz_pname[..len]).trim().to_string();
                if !name.is_empty() {
                    names.push(name);
                }
            }
        }
        names
    }

    fn find_wave_out_id(device_filter: &str) -> Option<u32> {
        let lower = device_filter.trim().to_lowercase();
        let names = list_wave_out_names();
        names
            .iter()
            .position(|n| n.to_lowercase().contains(&lower))
            .map(|i| i as u32)
    }

    pub fn play_windows(
        path: &str,
        volume: u8,
        output_device: Option<&str>,
        toggle: bool,
    ) -> Result<(), String> {
        worker_sender()
            .send(SoundboardCmd::Play {
                path: path.to_string(),
                volume,
                output_device: output_device.map(|s| s.to_string()),
                toggle,
            })
            .map_err(|e| format!("Error enviando comando al motor Soundboard: {e}"))
    }

    pub fn stop_all_windows() {
        let _ = worker_sender().send(SoundboardCmd::StopAll);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_soundboard_parameters() {
        let (path, vol, mode, dev) =
            SoundboardPlugin::parse_params(r#"C:\Sounds\horn.mp3|vol=75|mode=cut|device=Voicemeeter Input"#);
        assert_eq!(path, r#"C:\Sounds\horn.mp3"#);
        assert_eq!(vol, 75);
        assert_eq!(mode, "cut");
        assert_eq!(dev.as_deref(), Some("Voicemeeter Input"));
    }

    #[test]
    fn defaults_to_cut_mode_without_explicit_mode() {
        let (path, vol, mode, dev) = SoundboardPlugin::parse_params(r#"C:\Sounds\applause.mp3|vol=80"#);
        assert_eq!(path, r#"C:\Sounds\applause.mp3"#);
        assert_eq!(vol, 80);
        assert_eq!(mode, "cut");
        assert_eq!(dev, None);
    }
}
