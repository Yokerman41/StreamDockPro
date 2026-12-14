use serde::{Deserialize, Serialize};
use std::collections::hash_map::DefaultHasher;
use std::hash::{Hash, Hasher};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};
use tracing::{info, warn};

static ALIAS_COUNTER: AtomicU64 = AtomicU64::new(1);
static ACTIVE_ALIASES: OnceLock<Mutex<Vec<String>>> = OnceLock::new();

fn aliases_store() -> &'static Mutex<Vec<String>> {
    ACTIVE_ALIASES.get_or_init(|| Mutex::new(Vec::new()))
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SoundboardPlayRequest {
    pub path: String,
    #[serde(default = "default_vol")]
    pub volume: u8,
    #[serde(default = "default_mode")]
    pub mode: String, // "overlap" | "cut" | "toggle"
    #[serde(default)]
    pub output_device: Option<String>,
}

fn default_vol() -> u8 {
    90
}

fn default_mode() -> String {
    "overlap".to_string()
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
        // Format: C:\sounds\airhorn.mp3|vol=85|mode=overlap|device=CABLE Input
        let mut parts = raw.split('|');
        let path = parts.next().unwrap_or("").trim().trim_matches('"').to_string();
        let mut vol = 90u8;
        let mut mode = "overlap".to_string();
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
                        if matches!(m.as_str(), "overlap" | "cut" | "toggle") {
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
        if mode.eq_ignore_ascii_case("cut") {
            let _ = Self::stop_all();
        }
        info!("Soundboard play: '{path}' (vol={volume}%, mode={mode}, device={output_device:?})");

        #[cfg(windows)]
        {
            win_soundboard::play_windows(path, volume, output_device)
        }
        #[cfg(not(windows))]
        {
            let _ = (path, volume, mode, output_device);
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

    pub fn play_windows(path: &str, volume: u8, output_device: Option<&str>) -> Result<(), String> {
        // Spawn a dedicated short-lived thread so MCI commands run on a single STA thread
        // and clean up their alias when playback completes.
        let path_owned = path.to_string();
        let vol_mci = ((volume.min(100) as u32) * 10).min(1000);
        let device_id = output_device.and_then(find_wave_out_id);
        let alias = format!("sdp_snd_{}", ALIAS_COUNTER.fetch_add(1, Ordering::Relaxed));

        if let Ok(mut guard) = aliases_store().lock() {
            if guard.len() > 32 {
                guard.drain(0..16);
            }
            guard.push(alias.clone());
        }

        let is_wav = path_owned.to_lowercase().ends_with(".wav");
        let media_type = if is_wav && device_id.is_some() {
            "waveaudio"
        } else {
            "mpegvideo"
        };

        std::thread::spawn(move || {
            let escaped = path_owned.replace('"', "");
            let open_cmd = format!("open \"{escaped}\" type {media_type} alias {alias}");
            if let Err(err) = mci_send(&open_cmd) {
                warn!("MCI open failed ({err}) for '{escaped}', trying fallback without type");
                let fallback = format!("open \"{escaped}\" alias {alias}");
                if let Err(err2) = mci_send(&fallback) {
                    warn!("MCI fallback open failed ({err2}) for '{escaped}'");
                    return;
                }
            }

            if let Some(dev_id) = device_id {
                let _ = mci_send(&format!("set {alias} output {dev_id}"));
            }
            let _ = mci_send(&format!("setaudio {alias} volume to {vol_mci}"));

            if let Err(err) = mci_send(&format!("play {alias} wait")) {
                warn!("MCI play wait failed ({err}) for {alias}");
            }
            let _ = mci_send(&format!("close {alias}"));
            if let Ok(mut guard) = aliases_store().lock() {
                guard.retain(|a| a != &alias);
            }
        });

        Ok(())
    }

    pub fn stop_all_windows() {
        let aliases: Vec<String> = aliases_store()
            .lock()
            .map(|mut g| g.drain(..).collect())
            .unwrap_or_default();
        for alias in aliases {
            let _ = mci_send(&format!("stop {alias}"));
            let _ = mci_send(&format!("close {alias}"));
        }
        let _ = mci_send("stop all");
        let _ = mci_send("close all");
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
}
