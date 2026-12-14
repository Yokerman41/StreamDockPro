use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::ffi::c_void;
use tracing::info;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AudioSessionInfo {
    pub pid: u32,
    pub app_name: String,
    pub display_name: String,
    pub volume_percent: u8,
    pub muted: bool,
    pub peak_percent: u8,
    pub is_active: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AudioOutputDevice {
    pub id: String,
    pub name: String,
    pub is_default: bool,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct AudioMixerSnapshot {
    pub master_volume_percent: u8,
    pub master_muted: bool,
    pub mic_volume_percent: u8,
    pub mic_muted: bool,
    pub default_output_id: String,
    pub default_output_name: String,
    pub outputs: Vec<AudioOutputDevice>,
    pub sessions: Vec<AudioSessionInfo>,
}

pub struct AudioMixerPlugin;

impl AudioMixerPlugin {
    pub fn get_snapshot() -> AudioMixerSnapshot {
        #[cfg(windows)]
        {
            Self::get_snapshot_windows()
        }
        #[cfg(not(windows))]
        {
            AudioMixerSnapshot {
                master_volume_percent: 80,
                master_muted: false,
                mic_volume_percent: 100,
                mic_muted: false,
                default_output_id: String::new(),
                default_output_name: "Default".to_string(),
                outputs: Vec::new(),
                sessions: Vec::new(),
            }
        }
    }

    pub fn set_app_volume(pid: Option<u32>, app_name: Option<&str>, volume_percent: u8) -> Result<(), String> {
        #[cfg(windows)]
        {
            Self::modify_app_session(pid, app_name, Some(volume_percent.min(100)), None)
        }
        #[cfg(not(windows))]
        {
            let _ = (pid, app_name, volume_percent);
            Ok(())
        }
    }

    pub fn toggle_app_mute(pid: Option<u32>, app_name: Option<&str>, explicit_mute: Option<bool>) -> Result<(), String> {
        #[cfg(windows)]
        {
            Self::modify_app_session(pid, app_name, None, Some(explicit_mute))
        }
        #[cfg(not(windows))]
        {
            let _ = (pid, app_name, explicit_mute);
            Ok(())
        }
    }

    pub fn toggle_mic_mute() -> Result<bool, String> {
        #[cfg(windows)]
        {
            Self::toggle_endpoint_mute(1) // eCapture
        }
        #[cfg(not(windows))]
        {
            Ok(false)
        }
    }

    pub fn set_mic_volume(volume_percent: u8) -> Result<(), String> {
        #[cfg(windows)]
        {
            Self::set_endpoint_volume(1, volume_percent.min(100))
        }
        #[cfg(not(windows))]
        {
            let _ = volume_percent;
            Ok(())
        }
    }

    pub fn list_outputs() -> Vec<AudioOutputDevice> {
        #[cfg(windows)]
        {
            Self::enumerate_output_devices_windows()
        }
        #[cfg(not(windows))]
        {
            Vec::new()
        }
    }

    pub fn set_default_output(device_id_or_name: &str) -> Result<String, String> {
        #[cfg(windows)]
        {
            let target = device_id_or_name.trim();
            if target.is_empty() {
                return Self::cycle_default_output();
            }
            let outputs = Self::enumerate_output_devices_windows();
            let chosen = outputs
                .iter()
                .find(|d| d.id.eq_ignore_ascii_case(target))
                .or_else(|| {
                    let lower = target.to_lowercase();
                    outputs.iter().find(|d| d.name.to_lowercase().contains(&lower))
                })
                .ok_or_else(|| format!("Dispositivo de audio no encontrado: {target}"))?;

            Self::apply_default_endpoint_windows(&chosen.id)?;
            info!("Audio output switched to: {}", chosen.name);
            Ok(chosen.name.clone())
        }
        #[cfg(not(windows))]
        {
            Ok(device_id_or_name.to_string())
        }
    }

    pub fn cycle_default_output() -> Result<String, String> {
        #[cfg(windows)]
        {
            let outputs = Self::enumerate_output_devices_windows();
            if outputs.is_empty() {
                return Err("No hay dispositivos de salida de audio activos".to_string());
            }
            if outputs.len() == 1 {
                return Ok(outputs[0].name.clone());
            }
            let current_idx = outputs.iter().position(|d| d.is_default).unwrap_or(0);
            let next = &outputs[(current_idx + 1) % outputs.len()];
            Self::apply_default_endpoint_windows(&next.id)?;
            info!("Cycled default audio output to: {}", next.name);
            Ok(next.name.clone())
        }
        #[cfg(not(windows))]
        {
            Ok("Default".to_string())
        }
    }

    pub fn execute_action(action_value: &str) -> Result<(), String> {
        let trimmed = action_value.trim();
        let upper = trimmed.to_uppercase();
        if upper == "CYCLE_AUDIO_OUTPUT" || upper == "SWITCH_AUDIO_OUTPUT" {
            Self::cycle_default_output()?;
            return Ok(());
        }
        if upper == "MIC_MUTE_TOGGLE" || upper == "TOGGLE_MIC_MUTE" {
            Self::toggle_mic_mute()?;
            return Ok(());
        }
        if let Some(rest) = trimmed.strip_prefix("SET_AUDIO_OUTPUT:") {
            Self::set_default_output(rest)?;
            return Ok(());
        }
        if let Some(rest) = trimmed.strip_prefix("MIC_SET_VOL:") {
            let pct = rest.trim().parse::<u8>().unwrap_or(100);
            return Self::set_mic_volume(pct);
        }
        if let Some(rest) = trimmed.strip_prefix("APP_VOL:") {
            // Format: APP_VOL:chrome.exe:75
            if let Some((app, val)) = rest.rsplit_once(':') {
                let pct = val.trim().parse::<u8>().unwrap_or(80);
                return Self::set_app_volume(None, Some(app.trim()), pct);
            }
        }
        if let Some(rest) = trimmed.strip_prefix("APP_MUTE:") {
            let spec = crate::plugins::win32_input::Win32InputPlugin::parse_app_target_spec(rest);
            // Primero intentar resolver la ventana/PID real (soporta juegos con launchers como cod.exe o FortniteClient-Win64-Shipping.exe)
            if let Some((_, pid, actual_exe)) =
                crate::plugins::win32_input::Win32InputPlugin::find_window_match_for_app(&spec)
            {
                if Self::toggle_app_mute(Some(pid), Some(&actual_exe), None).is_ok() {
                    return Ok(());
                }
            }
            let fallback_name = spec.exe_name.as_deref().unwrap_or(rest.trim());
            return Self::toggle_app_mute(None, Some(fallback_name), None);
        }
        Err(format!("Acción de mezclador de audio no reconocida: {trimmed}"))
    }
}

#[cfg(windows)]
mod win_audio {
    use super::*;

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct GUID {
        pub data1: u32,
        pub data2: u16,
        pub data3: u16,
        pub data4: [u8; 8],
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    struct PROPERTYKEY {
        fmtid: GUID,
        pid: u32,
    }

    #[repr(C)]
    struct PROPVARIANT {
        vt: u16,
        reserved1: u16,
        reserved2: u16,
        reserved3: u16,
        val1: usize,
        val2: usize,
    }

    const CLSID_MMDEVICE_ENUMERATOR: GUID = GUID {
        data1: 0xBCDE0395,
        data2: 0xE52F,
        data3: 0x467C,
        data4: [0x8E, 0x3D, 0xC4, 0x57, 0x92, 0x91, 0x69, 0x2E],
    };
    const IID_IMMDEVICE_ENUMERATOR: GUID = GUID {
        data1: 0xA95664D2,
        data2: 0x9614,
        data3: 0x4F35,
        data4: [0xA7, 0x46, 0xDE, 0x8D, 0xB6, 0x36, 0x17, 0xE6],
    };
    const IID_IAUDIO_ENDPOINT_VOLUME: GUID = GUID {
        data1: 0x5CDF2C82,
        data2: 0x841E,
        data3: 0x4546,
        data4: [0x97, 0x22, 0x0C, 0xF7, 0x40, 0x78, 0x22, 0x9A],
    };
    const IID_IAUDIO_SESSION_MANAGER2: GUID = GUID {
        data1: 0x77AA99A0,
        data2: 0x1BD6,
        data3: 0x484F,
        data4: [0x8B, 0xC7, 0x2C, 0x65, 0x4C, 0x9A, 0x9B, 0x6F],
    };
    const IID_IAUDIO_SESSION_CONTROL2: GUID = GUID {
        data1: 0xBFB7FF88,
        data2: 0x7239,
        data3: 0x4FC9,
        data4: [0x8F, 0xA2, 0x07, 0xC9, 0x50, 0xBE, 0x9C, 0x6D],
    };
    const IID_ISIMPLE_AUDIO_VOLUME: GUID = GUID {
        data1: 0x87CE5498,
        data2: 0x68D6,
        data3: 0x44E5,
        data4: [0x92, 0x15, 0x6D, 0xA4, 0x7E, 0xF8, 0x83, 0xD8],
    };
    const IID_IAUDIO_METER_INFORMATION: GUID = GUID {
        data1: 0xC02216F6,
        data2: 0x8C67,
        data3: 0x4B5B,
        data4: [0x9D, 0x00, 0xD0, 0x08, 0xE7, 0x3E, 0x00, 0x64],
    };
    // Undocumented but stable since Windows 7 -> Windows 11 IPolicyConfig
    const CLSID_POLICY_CONFIG_CLIENT: GUID = GUID {
        data1: 0x870AF99C,
        data2: 0x171D,
        data3: 0x4F9E,
        data4: [0xAF, 0x0D, 0xE6, 0x3D, 0xF4, 0x0C, 0x2B, 0xC9],
    };
    const IID_IPOLICY_CONFIG: GUID = GUID {
        data1: 0xF8679F50,
        data2: 0x850A,
        data3: 0x41CF,
        data4: [0x9C, 0x72, 0x43, 0x0F, 0x29, 0x02, 0x90, 0xC8],
    };
    const PKEY_DEVICE_FRIENDLY_NAME: PROPERTYKEY = PROPERTYKEY {
        fmtid: GUID {
            data1: 0xA45C254E,
            data2: 0xDF1C,
            data3: 0x4EFD,
            data4: [0x80, 0x20, 0x67, 0xD1, 0x46, 0xA8, 0x50, 0xE0],
        },
        pid: 14,
    };

    const DEVICE_STATE_ACTIVE: u32 = 0x0000_0001;
    const STGM_READ: u32 = 0x0000_0000;
    const VT_LPWSTR: u16 = 31;
    const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;

    #[link(name = "ole32")]
    extern "system" {
        fn CoInitializeEx(pv_reserved: *mut c_void, dw_co_init: u32) -> i32;
        fn CoCreateInstance(
            rclsid: *const GUID,
            punk_outer: *mut c_void,
            dw_cls_context: u32,
            riid: *const GUID,
            ppv: *mut *mut c_void,
        ) -> i32;
        fn CoTaskMemFree(pv: *mut c_void);
        fn PropVariantClear(pvar: *mut PROPVARIANT) -> i32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn OpenProcess(dw_desired_access: u32, b_inherit_handle: i32, dw_process_id: u32) -> isize;
        fn CloseHandle(h_object: isize) -> i32;
        fn QueryFullProcessImageNameW(
            h_process: isize,
            dw_flags: u32,
            lp_exe_name: *mut u16,
            lpdw_size: *mut u32,
        ) -> i32;
    }

    unsafe fn release_com(ptr: *mut c_void) {
        if !ptr.is_null() {
            let vtbl = *(ptr as *mut *mut usize);
            let release: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*vtbl.add(2));
            release(ptr);
        }
    }

    unsafe fn pwstr_to_string(ptr: *const u16) -> String {
        if ptr.is_null() {
            return String::new();
        }
        let mut len = 0usize;
        while *ptr.add(len) != 0 && len < 1024 {
            len += 1;
        }
        let slice = std::slice::from_raw_parts(ptr, len);
        String::from_utf16_lossy(slice)
    }

    fn process_name_from_pid(pid: u32) -> String {
        if pid == 0 {
            return "System Sounds".to_string();
        }
        unsafe {
            let handle = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if handle == 0 {
                return format!("PID {pid}");
            }
            let mut buf = [0u16; 512];
            let mut size = buf.len() as u32;
            let ok = QueryFullProcessImageNameW(handle, 0, buf.as_mut_ptr(), &mut size);
            CloseHandle(handle);
            if ok == 0 || size == 0 {
                return format!("PID {pid}");
            }
            let path = String::from_utf16_lossy(&buf[..size as usize]);
            path.rsplit('\\').next().unwrap_or(&path).to_string()
        }
    }

    fn friendly_display_name(app_name: &str, session_display: &str) -> String {
        let trimmed = session_display.trim();
        if !trimmed.is_empty() && !trimmed.starts_with('@') {
            return trimmed.to_string();
        }
        let base = app_name
            .strip_suffix(".exe")
            .or_else(|| app_name.strip_suffix(".EXE"))
            .unwrap_or(app_name);
        let mut chars = base.chars();
        match chars.next() {
            Some(c) => format!("{}{}", c.to_uppercase(), chars.as_str()),
            None => "App".to_string(),
        }
    }

    unsafe fn read_device_id(device: *mut c_void) -> String {
        let dev_vtbl = *(device as *mut *mut usize);
        let get_id: unsafe extern "system" fn(*mut c_void, *mut *mut u16) -> i32 =
            std::mem::transmute(*dev_vtbl.add(5));
        let mut id_ptr: *mut u16 = std::ptr::null_mut();
        if get_id(device, &mut id_ptr) >= 0 && !id_ptr.is_null() {
            let id = pwstr_to_string(id_ptr);
            CoTaskMemFree(id_ptr as *mut c_void);
            return id;
        }
        String::new()
    }

    unsafe fn read_device_friendly_name(device: *mut c_void) -> String {
        let dev_vtbl = *(device as *mut *mut usize);
        let open_props: unsafe extern "system" fn(*mut c_void, u32, *mut *mut c_void) -> i32 =
            std::mem::transmute(*dev_vtbl.add(4));
        let mut store: *mut c_void = std::ptr::null_mut();
        if open_props(device, STGM_READ, &mut store) < 0 || store.is_null() {
            return "Dispositivo de audio".to_string();
        }
        let store_vtbl = *(store as *mut *mut usize);
        let get_value: unsafe extern "system" fn(*mut c_void, *const PROPERTYKEY, *mut PROPVARIANT) -> i32 =
            std::mem::transmute(*store_vtbl.add(5));
        let mut prop = PROPVARIANT {
            vt: 0,
            reserved1: 0,
            reserved2: 0,
            reserved3: 0,
            val1: 0,
            val2: 0,
        };
        let mut name = "Dispositivo de audio".to_string();
        if get_value(store, &PKEY_DEVICE_FRIENDLY_NAME, &mut prop) >= 0 && prop.vt == VT_LPWSTR {
            let s = pwstr_to_string(prop.val1 as *const u16);
            if !s.is_empty() {
                name = s;
            }
        }
        let _ = PropVariantClear(&mut prop);
        release_com(store);
        name
    }

    unsafe fn get_endpoint_state(data_flow: u32) -> (u8, bool) {
        let _ = CoInitializeEx(std::ptr::null_mut(), 0);
        let mut enumerator: *mut c_void = std::ptr::null_mut();
        if CoCreateInstance(
            &CLSID_MMDEVICE_ENUMERATOR,
            std::ptr::null_mut(),
            23,
            &IID_IMMDEVICE_ENUMERATOR,
            &mut enumerator,
        ) < 0
            || enumerator.is_null()
        {
            return (80, false);
        }
        let enum_vtbl = *(enumerator as *mut *mut usize);
        let get_default: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
            std::mem::transmute(*enum_vtbl.add(4));
        let mut device: *mut c_void = std::ptr::null_mut();
        let hr = get_default(enumerator, data_flow, 1, &mut device);
        release_com(enumerator);
        if hr < 0 || device.is_null() {
            return (80, false);
        }
        let dev_vtbl = *(device as *mut *mut usize);
        let activate: unsafe extern "system" fn(
            *mut c_void,
            *const GUID,
            u32,
            *const usize,
            *mut *mut c_void,
        ) -> i32 = std::mem::transmute(*dev_vtbl.add(3));
        let mut ep_vol: *mut c_void = std::ptr::null_mut();
        let hr_ep = activate(device, &IID_IAUDIO_ENDPOINT_VOLUME, 23, std::ptr::null(), &mut ep_vol);
        release_com(device);
        if hr_ep < 0 || ep_vol.is_null() {
            return (80, false);
        }
        let ep_vtbl = *(ep_vol as *mut *mut usize);
        let get_scalar: unsafe extern "system" fn(*mut c_void, *mut f32) -> i32 =
            std::mem::transmute(*ep_vtbl.add(9));
        let get_mute: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
            std::mem::transmute(*ep_vtbl.add(15));
        let mut scalar = 0.8f32;
        let mut muted = 0i32;
        let _ = get_scalar(ep_vol, &mut scalar);
        let _ = get_mute(ep_vol, &mut muted);
        release_com(ep_vol);
        ((scalar.clamp(0.0, 1.0) * 100.0).round() as u8, muted != 0)
    }

    impl AudioMixerPlugin {
        pub(super) fn set_endpoint_volume(data_flow: u32, volume_percent: u8) -> Result<(), String> {
            unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), 0);
                let mut enumerator: *mut c_void = std::ptr::null_mut();
                if CoCreateInstance(
                    &CLSID_MMDEVICE_ENUMERATOR,
                    std::ptr::null_mut(),
                    23,
                    &IID_IMMDEVICE_ENUMERATOR,
                    &mut enumerator,
                ) < 0
                    || enumerator.is_null()
                {
                    return Err("No se pudo abrir MMDeviceEnumerator".to_string());
                }
                let enum_vtbl = *(enumerator as *mut *mut usize);
                let get_default: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*enum_vtbl.add(4));
                let mut device: *mut c_void = std::ptr::null_mut();
                let hr = get_default(enumerator, data_flow, 1, &mut device);
                release_com(enumerator);
                if hr < 0 || device.is_null() {
                    return Err("No se encontró endpoint de audio".to_string());
                }
                let dev_vtbl = *(device as *mut *mut usize);
                let activate: unsafe extern "system" fn(
                    *mut c_void,
                    *const GUID,
                    u32,
                    *const usize,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*dev_vtbl.add(3));
                let mut ep_vol: *mut c_void = std::ptr::null_mut();
                let hr_ep = activate(device, &IID_IAUDIO_ENDPOINT_VOLUME, 23, std::ptr::null(), &mut ep_vol);
                release_com(device);
                if hr_ep < 0 || ep_vol.is_null() {
                    return Err("No se pudo activar IAudioEndpointVolume".to_string());
                }
                let ep_vtbl = *(ep_vol as *mut *mut usize);
                let set_scalar: unsafe extern "system" fn(*mut c_void, f32, *const GUID) -> i32 =
                    std::mem::transmute(*ep_vtbl.add(7));
                let set_mute: unsafe extern "system" fn(*mut c_void, i32, *const GUID) -> i32 =
                    std::mem::transmute(*ep_vtbl.add(14));
                let empty = GUID { data1: 0, data2: 0, data3: 0, data4: [0; 8] };
                let target = (volume_percent as f32 / 100.0).clamp(0.0, 1.0);
                let _ = set_scalar(ep_vol, target, &empty);
                if target > 0.0 {
                    let _ = set_mute(ep_vol, 0, &empty);
                }
                release_com(ep_vol);
                Ok(())
            }
        }

        pub(super) fn toggle_endpoint_mute(data_flow: u32) -> Result<bool, String> {
            unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), 0);
                let mut enumerator: *mut c_void = std::ptr::null_mut();
                if CoCreateInstance(
                    &CLSID_MMDEVICE_ENUMERATOR,
                    std::ptr::null_mut(),
                    23,
                    &IID_IMMDEVICE_ENUMERATOR,
                    &mut enumerator,
                ) < 0
                    || enumerator.is_null()
                {
                    return Err("No se pudo abrir MMDeviceEnumerator".to_string());
                }
                let enum_vtbl = *(enumerator as *mut *mut usize);
                let get_default: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*enum_vtbl.add(4));
                let mut device: *mut c_void = std::ptr::null_mut();
                let hr = get_default(enumerator, data_flow, 1, &mut device);
                release_com(enumerator);
                if hr < 0 || device.is_null() {
                    return Err("No se encontró endpoint de audio".to_string());
                }
                let dev_vtbl = *(device as *mut *mut usize);
                let activate: unsafe extern "system" fn(
                    *mut c_void,
                    *const GUID,
                    u32,
                    *const usize,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*dev_vtbl.add(3));
                let mut ep_vol: *mut c_void = std::ptr::null_mut();
                let hr_ep = activate(device, &IID_IAUDIO_ENDPOINT_VOLUME, 23, std::ptr::null(), &mut ep_vol);
                release_com(device);
                if hr_ep < 0 || ep_vol.is_null() {
                    return Err("No se pudo activar IAudioEndpointVolume".to_string());
                }
                let ep_vtbl = *(ep_vol as *mut *mut usize);
                let set_mute: unsafe extern "system" fn(*mut c_void, i32, *const GUID) -> i32 =
                    std::mem::transmute(*ep_vtbl.add(14));
                let get_mute: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                    std::mem::transmute(*ep_vtbl.add(15));
                let mut cur = 0i32;
                let _ = get_mute(ep_vol, &mut cur);
                let next = if cur == 0 { 1 } else { 0 };
                let empty = GUID { data1: 0, data2: 0, data3: 0, data4: [0; 8] };
                let _ = set_mute(ep_vol, next, &empty);
                release_com(ep_vol);
                Ok(next != 0)
            }
        }

        pub(super) fn enumerate_output_devices_windows() -> Vec<AudioOutputDevice> {
            unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), 0);
                let mut enumerator: *mut c_void = std::ptr::null_mut();
                if CoCreateInstance(
                    &CLSID_MMDEVICE_ENUMERATOR,
                    std::ptr::null_mut(),
                    23,
                    &IID_IMMDEVICE_ENUMERATOR,
                    &mut enumerator,
                ) < 0
                    || enumerator.is_null()
                {
                    return Vec::new();
                }

                let enum_vtbl = *(enumerator as *mut *mut usize);
                let enum_endpoints: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*enum_vtbl.add(3));
                let get_default: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*enum_vtbl.add(4));

                let mut default_id = String::new();
                let mut def_dev: *mut c_void = std::ptr::null_mut();
                if get_default(enumerator, 0, 1, &mut def_dev) >= 0 && !def_dev.is_null() {
                    default_id = read_device_id(def_dev);
                    release_com(def_dev);
                }

                let mut collection: *mut c_void = std::ptr::null_mut();
                let mut out = Vec::new();
                if enum_endpoints(enumerator, 0, DEVICE_STATE_ACTIVE, &mut collection) >= 0
                    && !collection.is_null()
                {
                    let col_vtbl = *(collection as *mut *mut usize);
                    let get_count: unsafe extern "system" fn(*mut c_void, *mut u32) -> i32 =
                        std::mem::transmute(*col_vtbl.add(3));
                    let item: unsafe extern "system" fn(*mut c_void, u32, *mut *mut c_void) -> i32 =
                        std::mem::transmute(*col_vtbl.add(4));

                    let mut count = 0u32;
                    let _ = get_count(collection, &mut count);
                    for i in 0..count {
                        let mut dev: *mut c_void = std::ptr::null_mut();
                        if item(collection, i, &mut dev) >= 0 && !dev.is_null() {
                            let id = read_device_id(dev);
                            let name = read_device_friendly_name(dev);
                            release_com(dev);
                            if !id.is_empty() {
                                out.push(AudioOutputDevice {
                                    is_default: id.eq_ignore_ascii_case(&default_id),
                                    id,
                                    name,
                                });
                            }
                        }
                    }
                    release_com(collection);
                }
                release_com(enumerator);
                out
            }
        }

        pub(super) fn apply_default_endpoint_windows(device_id: &str) -> Result<(), String> {
            unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), 0);
                let mut policy: *mut c_void = std::ptr::null_mut();
                let hr = CoCreateInstance(
                    &CLSID_POLICY_CONFIG_CLIENT,
                    std::ptr::null_mut(),
                    23,
                    &IID_IPOLICY_CONFIG,
                    &mut policy,
                );
                if hr < 0 || policy.is_null() {
                    return Err("IPolicyConfig no disponible en esta versión de Windows".to_string());
                }
                let vtbl = *(policy as *mut *mut usize);
                // IPolicyConfig::SetDefaultEndpoint (slot 13)
                let set_default_ep: unsafe extern "system" fn(*mut c_void, *const u16, u32) -> i32 =
                    std::mem::transmute(*vtbl.add(13));
                let wide: Vec<u16> = device_id.encode_utf16().chain(std::iter::once(0)).collect();
                // eConsole (0), eMultimedia (1), eCommunications (2)
                let r0 = set_default_ep(policy, wide.as_ptr(), 0);
                let _ = set_default_ep(policy, wide.as_ptr(), 1);
                let _ = set_default_ep(policy, wide.as_ptr(), 2);
                release_com(policy);
                if r0 < 0 {
                    return Err(format!("No se pudo cambiar la salida de audio (0x{r0:08X})"));
                }
                Ok(())
            }
        }

        pub(super) fn get_snapshot_windows() -> AudioMixerSnapshot {
            let (master_vol, master_muted) = unsafe { get_endpoint_state(0) };
            let (mic_vol, mic_muted) = unsafe { get_endpoint_state(1) };
            let outputs = Self::enumerate_output_devices_windows();
            let (default_output_id, default_output_name) = outputs
                .iter()
                .find(|d| d.is_default)
                .map(|d| (d.id.clone(), d.name.clone()))
                .unwrap_or_default();

            let sessions = Self::enumerate_sessions_windows();

            AudioMixerSnapshot {
                master_volume_percent: master_vol,
                master_muted,
                mic_volume_percent: mic_vol,
                mic_muted,
                default_output_id,
                default_output_name,
                outputs,
                sessions,
            }
        }

        fn enumerate_sessions_windows() -> Vec<AudioSessionInfo> {
            unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), 0);
                let mut enumerator: *mut c_void = std::ptr::null_mut();
                if CoCreateInstance(
                    &CLSID_MMDEVICE_ENUMERATOR,
                    std::ptr::null_mut(),
                    23,
                    &IID_IMMDEVICE_ENUMERATOR,
                    &mut enumerator,
                ) < 0
                    || enumerator.is_null()
                {
                    return Vec::new();
                }

                let enum_vtbl = *(enumerator as *mut *mut usize);
                let get_default: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*enum_vtbl.add(4));
                let mut device: *mut c_void = std::ptr::null_mut();
                let hr_dev = get_default(enumerator, 0, 1, &mut device);
                release_com(enumerator);
                if hr_dev < 0 || device.is_null() {
                    return Vec::new();
                }

                let dev_vtbl = *(device as *mut *mut usize);
                let activate: unsafe extern "system" fn(
                    *mut c_void,
                    *const GUID,
                    u32,
                    *const usize,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*dev_vtbl.add(3));
                let mut mgr2: *mut c_void = std::ptr::null_mut();
                let hr_mgr = activate(device, &IID_IAUDIO_SESSION_MANAGER2, 23, std::ptr::null(), &mut mgr2);
                release_com(device);
                if hr_mgr < 0 || mgr2.is_null() {
                    return Vec::new();
                }

                let mgr_vtbl = *(mgr2 as *mut *mut usize);
                let get_session_enum: unsafe extern "system" fn(*mut c_void, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*mgr_vtbl.add(5));
                let mut session_enum: *mut c_void = std::ptr::null_mut();
                let hr_se = get_session_enum(mgr2, &mut session_enum);
                release_com(mgr2);
                if hr_se < 0 || session_enum.is_null() {
                    return Vec::new();
                }

                let se_vtbl = *(session_enum as *mut *mut usize);
                let get_count: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                    std::mem::transmute(*se_vtbl.add(3));
                let get_session: unsafe extern "system" fn(*mut c_void, i32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*se_vtbl.add(4));

                let mut count = 0i32;
                let _ = get_count(session_enum, &mut count);

                // Deduplicate sessions by lowercase app_name (keep highest peak/active)
                let mut by_app: HashMap<String, AudioSessionInfo> = HashMap::new();

                for i in 0..count {
                    let mut ctl: *mut c_void = std::ptr::null_mut();
                    if get_session(session_enum, i, &mut ctl) < 0 || ctl.is_null() {
                        continue;
                    }
                    let ctl_vtbl = *(ctl as *mut *mut usize);
                    let qi: unsafe extern "system" fn(*mut c_void, *const GUID, *mut *mut c_void) -> i32 =
                        std::mem::transmute(*ctl_vtbl.add(0));
                    // IAudioSessionControl::GetState (slot 3), GetDisplayName (slot 4)
                    let get_state: unsafe extern "system" fn(*mut c_void, *mut u32) -> i32 =
                        std::mem::transmute(*ctl_vtbl.add(3));
                    let get_display: unsafe extern "system" fn(*mut c_void, *mut *mut u16) -> i32 =
                        std::mem::transmute(*ctl_vtbl.add(4));

                    let mut state = 0u32;
                    let _ = get_state(ctl, &mut state);
                    // AudioSessionStateExpired == 2 -> skip
                    if state == 2 {
                        release_com(ctl);
                        continue;
                    }

                    let mut disp_ptr: *mut u16 = std::ptr::null_mut();
                    let mut disp_str = String::new();
                    if get_display(ctl, &mut disp_ptr) >= 0 && !disp_ptr.is_null() {
                        disp_str = pwstr_to_string(disp_ptr);
                        CoTaskMemFree(disp_ptr as *mut c_void);
                    }

                    let mut pid = 0u32;
                    let mut ctl2: *mut c_void = std::ptr::null_mut();
                    if qi(ctl, &IID_IAUDIO_SESSION_CONTROL2, &mut ctl2) >= 0 && !ctl2.is_null() {
                        let ctl2_vtbl = *(ctl2 as *mut *mut usize);
                        let get_pid: unsafe extern "system" fn(*mut c_void, *mut u32) -> i32 =
                            std::mem::transmute(*ctl2_vtbl.add(14));
                        let _ = get_pid(ctl2, &mut pid);
                        release_com(ctl2);
                    }

                    let app_name = process_name_from_pid(pid);
                    // Skip system sounds if PID == 0 unless explicitly active
                    if pid == 0 && state != 1 {
                        release_com(ctl);
                        continue;
                    }

                    let mut vol_pct = 100u8;
                    let mut muted = false;
                    let mut simple_vol: *mut c_void = std::ptr::null_mut();
                    if qi(ctl, &IID_ISIMPLE_AUDIO_VOLUME, &mut simple_vol) >= 0 && !simple_vol.is_null() {
                        let vol_vtbl = *(simple_vol as *mut *mut usize);
                        let get_vol: unsafe extern "system" fn(*mut c_void, *mut f32) -> i32 =
                            std::mem::transmute(*vol_vtbl.add(4));
                        let get_mute: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                            std::mem::transmute(*vol_vtbl.add(6));
                        let mut v = 1.0f32;
                        let mut m = 0i32;
                        if get_vol(simple_vol, &mut v) >= 0 {
                            vol_pct = (v.clamp(0.0, 1.0) * 100.0).round() as u8;
                        }
                        if get_mute(simple_vol, &mut m) >= 0 {
                            muted = m != 0;
                        }
                        release_com(simple_vol);
                    }

                    let mut peak_pct = 0u8;
                    let mut meter: *mut c_void = std::ptr::null_mut();
                    if qi(ctl, &IID_IAUDIO_METER_INFORMATION, &mut meter) >= 0 && !meter.is_null() {
                        let meter_vtbl = *(meter as *mut *mut usize);
                        let get_peak: unsafe extern "system" fn(*mut c_void, *mut f32) -> i32 =
                            std::mem::transmute(*meter_vtbl.add(3));
                        let mut peak = 0.0f32;
                        if get_peak(meter, &mut peak) >= 0 {
                            peak_pct = (peak.clamp(0.0, 1.0) * 100.0).round() as u8;
                        }
                        release_com(meter);
                    }

                    release_com(ctl);

                    let display_name = friendly_display_name(&app_name, &disp_str);
                    let key = app_name.to_lowercase();
                    let is_active = state == 1;
                    let info = AudioSessionInfo {
                        pid,
                        app_name,
                        display_name,
                        volume_percent: vol_pct,
                        muted,
                        peak_percent: peak_pct,
                        is_active,
                    };

                    by_app
                        .entry(key)
                        .and_modify(|existing| {
                            if info.peak_percent > existing.peak_percent {
                                existing.peak_percent = info.peak_percent;
                            }
                            if info.is_active && !existing.is_active {
                                existing.is_active = true;
                                existing.pid = info.pid;
                                existing.volume_percent = info.volume_percent;
                                existing.muted = info.muted;
                            }
                        })
                        .or_insert(info);
                }

                release_com(session_enum);
                let mut list: Vec<AudioSessionInfo> = by_app.into_values().collect();
                list.sort_by(|a, b| {
                    b.is_active
                        .cmp(&a.is_active)
                        .then_with(|| b.peak_percent.cmp(&a.peak_percent))
                        .then_with(|| a.display_name.to_lowercase().cmp(&b.display_name.to_lowercase()))
                });
                list
            }
        }

        pub(super) fn modify_app_session(
            target_pid: Option<u32>,
            target_app: Option<&str>,
            new_volume: Option<u8>,
            mute_action: Option<Option<bool>>,
        ) -> Result<(), String> {
            let target_lower = target_app.map(|s| s.trim().to_lowercase()).filter(|s| !s.is_empty());
            unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), 0);
                let mut enumerator: *mut c_void = std::ptr::null_mut();
                if CoCreateInstance(
                    &CLSID_MMDEVICE_ENUMERATOR,
                    std::ptr::null_mut(),
                    23,
                    &IID_IMMDEVICE_ENUMERATOR,
                    &mut enumerator,
                ) < 0
                    || enumerator.is_null()
                {
                    return Err("No se pudo abrir MMDeviceEnumerator".to_string());
                }

                let enum_vtbl = *(enumerator as *mut *mut usize);
                let get_default: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*enum_vtbl.add(4));
                let mut device: *mut c_void = std::ptr::null_mut();
                let hr_dev = get_default(enumerator, 0, 1, &mut device);
                release_com(enumerator);
                if hr_dev < 0 || device.is_null() {
                    return Err("No se encontró endpoint de salida".to_string());
                }

                let dev_vtbl = *(device as *mut *mut usize);
                let activate: unsafe extern "system" fn(
                    *mut c_void,
                    *const GUID,
                    u32,
                    *const usize,
                    *mut *mut c_void,
                ) -> i32 = std::mem::transmute(*dev_vtbl.add(3));
                let mut mgr2: *mut c_void = std::ptr::null_mut();
                let hr_mgr = activate(device, &IID_IAUDIO_SESSION_MANAGER2, 23, std::ptr::null(), &mut mgr2);
                release_com(device);
                if hr_mgr < 0 || mgr2.is_null() {
                    return Err("No se pudo activar IAudioSessionManager2".to_string());
                }

                let mgr_vtbl = *(mgr2 as *mut *mut usize);
                let get_session_enum: unsafe extern "system" fn(*mut c_void, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*mgr_vtbl.add(5));
                let mut session_enum: *mut c_void = std::ptr::null_mut();
                let hr_se = get_session_enum(mgr2, &mut session_enum);
                release_com(mgr2);
                if hr_se < 0 || session_enum.is_null() {
                    return Err("No se pudo enumerar sesiones de audio".to_string());
                }

                let se_vtbl = *(session_enum as *mut *mut usize);
                let get_count: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                    std::mem::transmute(*se_vtbl.add(3));
                let get_session: unsafe extern "system" fn(*mut c_void, i32, *mut *mut c_void) -> i32 =
                    std::mem::transmute(*se_vtbl.add(4));

                let mut count = 0i32;
                let _ = get_count(session_enum, &mut count);
                let mut matched = 0usize;
                let empty = GUID { data1: 0, data2: 0, data3: 0, data4: [0; 8] };

                for i in 0..count {
                    let mut ctl: *mut c_void = std::ptr::null_mut();
                    if get_session(session_enum, i, &mut ctl) < 0 || ctl.is_null() {
                        continue;
                    }
                    let ctl_vtbl = *(ctl as *mut *mut usize);
                    let qi: unsafe extern "system" fn(*mut c_void, *const GUID, *mut *mut c_void) -> i32 =
                        std::mem::transmute(*ctl_vtbl.add(0));

                    let mut pid = 0u32;
                    let mut ctl2: *mut c_void = std::ptr::null_mut();
                    if qi(ctl, &IID_IAUDIO_SESSION_CONTROL2, &mut ctl2) >= 0 && !ctl2.is_null() {
                        let ctl2_vtbl = *(ctl2 as *mut *mut usize);
                        let get_pid: unsafe extern "system" fn(*mut c_void, *mut u32) -> i32 =
                            std::mem::transmute(*ctl2_vtbl.add(14));
                        let _ = get_pid(ctl2, &mut pid);
                        release_com(ctl2);
                    }

                    let app_lower = process_name_from_pid(pid).to_lowercase();
                    let is_match = target_pid.map(|p| p == pid).unwrap_or(false)
                        || target_lower
                            .as_ref()
                            .map(|t| app_lower == *t || app_lower.contains(t))
                            .unwrap_or(false);

                    if is_match {
                        let mut simple_vol: *mut c_void = std::ptr::null_mut();
                        if qi(ctl, &IID_ISIMPLE_AUDIO_VOLUME, &mut simple_vol) >= 0 && !simple_vol.is_null() {
                            let vol_vtbl = *(simple_vol as *mut *mut usize);
                            let set_vol: unsafe extern "system" fn(*mut c_void, f32, *const GUID) -> i32 =
                                std::mem::transmute(*vol_vtbl.add(3));
                            let set_mute: unsafe extern "system" fn(*mut c_void, i32, *const GUID) -> i32 =
                                std::mem::transmute(*vol_vtbl.add(5));
                            let get_mute: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                                std::mem::transmute(*vol_vtbl.add(6));

                            if let Some(pct) = new_volume {
                                let scalar = (pct as f32 / 100.0).clamp(0.0, 1.0);
                                let _ = set_vol(simple_vol, scalar, &empty);
                                if scalar > 0.0 {
                                    let _ = set_mute(simple_vol, 0, &empty);
                                }
                            }
                            if let Some(explicit) = mute_action {
                                let next_mute = match explicit {
                                    Some(b) => if b { 1 } else { 0 },
                                    None => {
                                        let mut cur = 0i32;
                                        let _ = get_mute(simple_vol, &mut cur);
                                        if cur == 0 { 1 } else { 0 }
                                    }
                                };
                                let _ = set_mute(simple_vol, next_mute, &empty);
                            }
                            matched += 1;
                            release_com(simple_vol);
                        }
                    }
                    release_com(ctl);
                }

                release_com(session_enum);
                if matched == 0 {
                    return Err("No se encontró sesión de audio activa para esa aplicación".to_string());
                }
                Ok(())
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn snapshot_returns_valid_structure() {
        let snap = AudioMixerPlugin::get_snapshot();
        assert!(snap.master_volume_percent <= 100);
        assert!(snap.mic_volume_percent <= 100);
    }
}
