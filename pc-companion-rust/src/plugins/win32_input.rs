use std::ffi::c_void;
use std::path::PathBuf;
use std::process::Command;
use tracing::{info, warn};

#[cfg(windows)]
#[repr(C)]
#[derive(Clone, Copy)]
pub struct GUID {
    pub data1: u32,
    pub data2: u16,
    pub data3: u16,
    pub data4: [u8; 8],
}

#[cfg(windows)]
#[repr(C)]
#[derive(Clone, Copy)]
pub struct MOUSEINPUT {
    pub dx: i32,
    pub dy: i32,
    pub mouse_data: u32,
    pub dw_flags: u32,
    pub time: u32,
    pub dw_extra_info: usize,
}

#[cfg(windows)]
#[repr(C)]
#[derive(Clone, Copy)]
pub struct KEYBDINPUT {
    pub w_vk: u16,
    pub w_scan: u16,
    pub dw_flags: u32,
    pub time: u32,
    pub dw_extra_info: usize,
}

#[cfg(windows)]
#[repr(C)]
#[derive(Clone, Copy)]
pub union INPUT_UNION {
    pub mi: MOUSEINPUT,
    pub ki: KEYBDINPUT,
}

#[cfg(windows)]
#[repr(C)]
#[derive(Clone, Copy)]
pub struct INPUT {
    pub r#type: u32,
    pub u: INPUT_UNION,
}

#[cfg(windows)]
#[link(name = "user32")]
extern "system" {
    pub fn keybd_event(bVk: u8, bScan: u8, dwFlags: u32, dwExtraInfo: usize);
    pub fn SendInput(cInputs: u32, pInputs: *const INPUT, cbSize: i32) -> u32;
    pub fn LockWorkStation() -> i32;
    pub fn EnumWindows(lpEnumFunc: unsafe extern "system" fn(isize, isize) -> i32, lParam: isize) -> i32;
    pub fn GetWindowThreadProcessId(hWnd: isize, lpdwProcessId: *mut u32) -> u32;
    pub fn GetClassNameW(hWnd: isize, lpClassName: *mut u16, nMaxCount: i32) -> i32;
    pub fn GetWindowTextLengthW(hWnd: isize) -> i32;
    pub fn GetWindowTextW(hWnd: isize, lpString: *mut u16, nMaxCount: i32) -> i32;
    pub fn SendMessageTimeoutW(
        hWnd: isize,
        Msg: u32,
        wParam: usize,
        lParam: isize,
        fuFlags: u32,
        uTimeout: u32,
        lpdwResult: *mut usize,
    ) -> isize;
    pub fn PostMessageW(hWnd: isize, Msg: u32, wParam: usize, lParam: isize) -> i32;
    pub fn ShowWindow(hWnd: isize, nCmdShow: i32) -> i32;
    pub fn ShowWindowAsync(hWnd: isize, nCmdShow: i32) -> i32;
    pub fn SetForegroundWindow(hWnd: isize) -> i32;
    pub fn BringWindowToTop(hWnd: isize) -> i32;
    pub fn GetForegroundWindow() -> isize;
    pub fn GetWindow(hWnd: isize, uCmd: u32) -> isize;
    pub fn AttachThreadInput(idAttach: u32, idAttachTo: u32, fAttach: i32) -> i32;
    pub fn IsWindowVisible(hWnd: isize) -> i32;
    pub fn IsZoomed(hWnd: isize) -> i32;
    pub fn IsIconic(hWnd: isize) -> i32;
}

#[cfg(windows)]
#[link(name = "powrprof")]
extern "system" {
    pub fn SetSuspendState(bHibernate: u8, bForce: u8, bWakeupEventsDisabled: u8) -> u8;
}

#[cfg(windows)]
#[link(name = "kernel32")]
extern "system" {
    pub fn GetCurrentThreadId() -> u32;
    pub fn OpenProcess(dwDesiredAccess: u32, bInheritHandle: i32, dwProcessId: u32) -> isize;
    pub fn QueryFullProcessImageNameW(
        hProcess: isize,
        dwFlags: u32,
        lpExeName: *mut u16,
        lpdwSize: *mut u32,
    ) -> i32;
    pub fn CloseHandle(hObject: isize) -> i32;
}

#[cfg(windows)]
#[link(name = "ole32")]
extern "system" {
    pub fn CoInitializeEx(pvReserved: *mut c_void, dwCoInit: u32) -> i32;
    pub fn CoCreateInstance(
        rclsid: *const GUID,
        pUnkOuter: *mut c_void,
        dwClsContext: u32,
        riid: *const GUID,
        ppv: *mut *mut c_void,
    ) -> i32;
}

const WM_APPCOMMAND: u32 = 0x0319;
const SMTO_ABORTIFHUNG: u32 = 0x0002;
const INPUT_KEYBOARD: u32 = 1;
const KEYEVENTF_EXTENDEDKEY: u32 = 0x0001;
const KEYEVENTF_KEYUP: u32 = 0x0002;
const APPCOMMAND_MEDIA_NEXTTRACK: isize = 11;
const APPCOMMAND_MEDIA_PREVIOUSTRACK: isize = 12;
const APPCOMMAND_MEDIA_STOP: isize = 13;
const APPCOMMAND_MEDIA_PLAY_PAUSE: isize = 14;
const SW_RESTORE: i32 = 9;
const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;

#[derive(Debug, Clone, Default)]
pub struct AppTargetSpec {
    pub exe_name: Option<String>,
    pub exe_stem: Option<String>,
    pub install_dir: Option<String>,
    pub title_hint: Option<String>,
}

impl AppTargetSpec {
    pub fn display_label(&self, fallback: &str) -> String {
        if let Some(ref exe) = self.exe_name {
            return exe.clone();
        }
        if let Some(ref title) = self.title_hint {
            return title.clone();
        }
        fallback.trim().to_string()
    }
}

pub struct Win32InputPlugin;

impl Win32InputPlugin {
    fn parse_vk(token: &str) -> Option<(u16, bool)> {
        let t = token.trim().to_uppercase();
        if t.is_empty() {
            return None;
        }
        match t.as_str() {
            "CTRL" | "CONTROL" | "LCTRL" | "LEFTCTRL" => Some((0xA2, true)),
            "RCTRL" | "RIGHTCTRL" => Some((0xA3, true)),
            "ALT" | "MENU" | "LALT" | "LEFTALT" => Some((0xA4, true)),
            "RALT" | "RIGHTALT" | "ALTGR" => Some((0xA5, true)),
            "SHIFT" | "LSHIFT" | "LEFTSHIFT" => Some((0xA0, true)),
            "RSHIFT" | "RIGHTSHIFT" => Some((0xA1, true)),
            "WIN" | "LWIN" | "WINDOWS" | "SUPER" | "META" => Some((0x5B, true)),
            "RWIN" => Some((0x5C, true)),

            "ENTER" | "RETURN" => Some((0x0D, false)),
            "BACKSPACE" | "BACK" => Some((0x08, false)),
            "TAB" => Some((0x09, false)),
            "SPACE" | "SPACEBAR" => Some((0x20, false)),
            "ESC" | "ESCAPE" => Some((0x1B, false)),
            "DELETE" | "DEL" => Some((0x2E, false)),
            "INSERT" | "INS" => Some((0x2D, false)),
            "HOME" => Some((0x24, false)),
            "END" => Some((0x23, false)),
            "PAGEUP" | "PGUP" | "PRIOR" => Some((0x21, false)),
            "PAGEDOWN" | "PGDN" | "NEXT" => Some((0x22, false)),
            "LEFT" => Some((0x25, false)),
            "UP" => Some((0x26, false)),
            "RIGHT" => Some((0x27, false)),
            "DOWN" => Some((0x28, false)),
            "PRINTSCREEN" | "PRTSC" | "SNAPSHOT" => Some((0x2C, false)),
            "PAUSE" | "BREAK" => Some((0x13, false)),
            "APPS" | "CONTEXTMENU" => Some((0x5D, false)),
            "CAPSLOCK" | "CAPITAL" => Some((0x14, false)),
            "NUMLOCK" => Some((0x90, false)),
            "SCROLLLOCK" | "SCROLL" => Some((0x91, false)),
            "PLUS" | "OEMPLUS" => Some((0xBB, false)),
            "MINUS" | "OEMMINUS" => Some((0xBD, false)),
            "COMMA" | "OEMCOMMA" => Some((0xBC, false)),
            "PERIOD" | "OEMPERIOD" => Some((0xBE, false)),
            "ADD" => Some((0x6B, false)),
            "SUBTRACT" => Some((0x6D, false)),
            "MULTIPLY" => Some((0x6A, false)),
            "DIVIDE" => Some((0x6F, false)),
            "DECIMAL" => Some((0x6E, false)),
            "OEM1" | "SEMICOLON" => Some((0xBA, false)),
            "OEM2" | "SLASH" => Some((0xBF, false)),
            "OEM3" | "TILDE" | "GRAVE" => Some((0xC0, false)),
            "OEM4" | "LBRACKET" | "[" => Some((0xDB, false)),
            "OEM5" | "BACKSLASH" => Some((0xDC, false)),
            "OEM6" | "RBRACKET" | "]" => Some((0xDD, false)),
            "OEM7" | "QUOTE" => Some((0xDE, false)),

            _ => {
                if t.len() == 1 {
                    let b = t.as_bytes()[0];
                    if b.is_ascii_uppercase() || b.is_ascii_digit() {
                        return Some((b as u16, false));
                    }
                }
                if t.len() == 2 && t.starts_with('D') {
                    let d = t.as_bytes()[1];
                    if d.is_ascii_digit() {
                        return Some((d as u16, false));
                    }
                }
                if let Some(rest) = t.strip_prefix("NUMPAD") {
                    if let Ok(n) = rest.parse::<u16>() {
                        if n <= 9 {
                            return Some((0x60 + n, false));
                        }
                    }
                }
                if let Some(rest) = t.strip_prefix('F') {
                    if let Ok(n) = rest.parse::<u16>() {
                        if (1..=24).contains(&n) {
                            return Some((0x6F + n, false));
                        }
                    }
                }
                None
            }
        }
    }

    fn is_extended_vk(vk: u16) -> bool {
        matches!(
            vk,
            0x21..=0x28
                | 0x2C
                | 0x2D
                | 0x2E
                | 0x5B
                | 0x5C
                | 0x6F
                | 0x90
                | 0xA3
                | 0xA5
        )
    }

    pub fn parse_hotkey_vks(hotkey: &str) -> Result<(Vec<u16>, Vec<u16>), String> {
        let mut modifiers = Vec::new();
        let mut keys = Vec::new();
        for part in hotkey.split('+') {
            let trimmed = part.trim();
            if trimmed.is_empty() {
                continue;
            }
            match Self::parse_vk(trimmed) {
                Some((vk, true)) => {
                    if !modifiers.contains(&vk) {
                        modifiers.push(vk);
                    }
                }
                Some((vk, false)) => keys.push(vk),
                None => return Err(format!("Tecla no reconocida en atajo '{hotkey}': '{trimmed}'")),
            }
        }
        if modifiers.is_empty() && keys.is_empty() {
            return Err(format!("Atajo vacío o inválido: '{hotkey}'"));
        }
        Ok((modifiers, keys))
    }

    pub fn send_hotkey(hotkey: &str) -> Result<(), String> {
        let (modifiers, keys) = Self::parse_hotkey_vks(hotkey)?;
        info!("Win32 SendInput hotkey executing: '{hotkey}' (mods={modifiers:?}, keys={keys:?})");

        #[cfg(windows)]
        {
            let make_input = |vk: u16, key_up: bool| -> INPUT {
                let mut flags = 0u32;
                if Self::is_extended_vk(vk) {
                    flags |= KEYEVENTF_EXTENDEDKEY;
                }
                if key_up {
                    flags |= KEYEVENTF_KEYUP;
                }
                INPUT {
                    r#type: INPUT_KEYBOARD,
                    u: INPUT_UNION {
                        ki: KEYBDINPUT {
                            w_vk: vk,
                            w_scan: 0,
                            dw_flags: flags,
                            time: 0,
                            dw_extra_info: 0,
                        },
                    },
                }
            };

            let mut inputs = Vec::with_capacity((modifiers.len() + keys.len()) * 2);
            for &m in &modifiers {
                inputs.push(make_input(m, false));
            }
            for &k in &keys {
                inputs.push(make_input(k, false));
            }
            for &k in keys.iter().rev() {
                inputs.push(make_input(k, true));
            }
            for &m in modifiers.iter().rev() {
                inputs.push(make_input(m, true));
            }

            let sent = unsafe {
                SendInput(
                    inputs.len() as u32,
                    inputs.as_ptr(),
                    std::mem::size_of::<INPUT>() as i32,
                )
            };
            if sent == 0 {
                return Err(format!("SendInput falló al ejecutar el atajo '{hotkey}'"));
            }
        }
        Ok(())
    }

    /// Emits a vertical mouse wheel scroll event (`notches > 0` = scroll up, `notches < 0` = scroll down).
    pub fn send_mouse_wheel(notches: i32) -> Result<(), String> {
        let clamped = notches.clamp(-10, 10);
        if clamped == 0 {
            return Ok(());
        }
        info!("Win32 SendInput mouse wheel: notches={clamped}");

        #[cfg(windows)]
        {
            const INPUT_MOUSE: u32 = 0;
            const MOUSEEVENTF_WHEEL: u32 = 0x0800;
            const WHEEL_DELTA: i32 = 120;

            let input = INPUT {
                r#type: INPUT_MOUSE,
                u: INPUT_UNION {
                    mi: MOUSEINPUT {
                        dx: 0,
                        dy: 0,
                        mouse_data: (clamped * WHEEL_DELTA) as u32,
                        dw_flags: MOUSEEVENTF_WHEEL,
                        time: 0,
                        dw_extra_info: 0,
                    },
                },
            };
            let sent = unsafe { SendInput(1, &input, std::mem::size_of::<INPUT>() as i32) };
            if sent == 0 {
                return Err("SendInput falló al ejecutar el scroll de ratón".to_string());
            }
        }
        Ok(())
    }

    pub fn send_media_key(action: &str) -> Result<(), String> {
        let normalized = action.trim().to_uppercase();
        if normalized.starts_with("SPOTIFY_") || normalized.starts_with("VOLUME_SLIDER_SPOTIFY") {
            return Self::execute_spotify_action(&normalized);
        }

        if let Some(level_str) = normalized
            .strip_prefix("VOLUME_SET:")
            .or_else(|| normalized.strip_prefix("PC_SET_VOL:"))
            .or_else(|| normalized.strip_prefix("VOLUME_SLIDER_PC:"))
        {
            if let Ok(pct) = level_str.trim().parse::<f32>() {
                #[cfg(windows)]
                return Self::set_master_volume_scalar((pct / 100.0).clamp(0.0, 1.0));
                #[cfg(not(windows))]
                return Ok(());
            }
        }

        info!("Win32 Media Key simulating: {normalized}");
        let vk: u8 = match normalized.as_str() {
            "PLAY_PAUSE" => 0xB3,
            "NEXT_TRACK" => 0xB0,
            "PREV_TRACK" => 0xB1,
            "VOLUME_MUTE" | "VOLUME_SLIDER_PC" => 0xAD,
            "VOLUME_DOWN" => 0xAE,
            "VOLUME_UP" => 0xAF,
            _ => 0,
        };

        if vk != 0 {
            #[cfg(windows)]
            unsafe {
                keybd_event(vk, 0, 0, 0);
                keybd_event(vk, 0, KEYEVENTF_KEYUP, 0);
            }
        }
        Ok(())
    }

    pub fn execute_spotify_action(action: &str) -> Result<(), String> {
        info!("Executing exclusive Spotify action: {action}");
        #[cfg(windows)]
        {
            if let Some(level_str) = action
                .strip_prefix("SPOTIFY_SET_VOL:")
                .or_else(|| action.strip_prefix("VOLUME_SLIDER_SPOTIFY:"))
            {
                if let Ok(pct) = level_str.trim().parse::<f32>() {
                    return Self::set_spotify_volume_scalar((pct / 100.0).clamp(0.0, 1.0));
                }
            }

            match action {
                "SPOTIFY_OPEN" => {
                    let hwnds = Self::find_spotify_windows();
                    if let Some(&hwnd) = hwnds.first() {
                        unsafe {
                            ShowWindow(hwnd, SW_RESTORE);
                            SetForegroundWindow(hwnd);
                        }
                        return Ok(());
                    }
                    return Self::launch_spotify();
                }
                "SPOTIFY_VOL_UP" => return Self::adjust_spotify_volume(0.08),
                "SPOTIFY_VOL_DOWN" => return Self::adjust_spotify_volume(-0.08),
                "SPOTIFY_MUTE" | "VOLUME_SLIDER_SPOTIFY" => return Self::toggle_spotify_mute(),
                _ => {
                    let app_cmd = match action {
                        "SPOTIFY_PLAY_PAUSE" => APPCOMMAND_MEDIA_PLAY_PAUSE,
                        "SPOTIFY_NEXT" => APPCOMMAND_MEDIA_NEXTTRACK,
                        "SPOTIFY_PREV" => APPCOMMAND_MEDIA_PREVIOUSTRACK,
                        "SPOTIFY_STOP" => APPCOMMAND_MEDIA_STOP,
                        _ => return Err(format!("Unsupported Spotify command: {action}")),
                    };

                    let hwnds = Self::find_spotify_windows();
                    if hwnds.is_empty() {
                        info!("Spotify window not found; launching Spotify automatically");
                        return Self::launch_spotify();
                    }

                    let lparam = app_cmd << 16;
                    for hwnd in hwnds {
                        let mut result: usize = 0;
                        unsafe {
                            SendMessageTimeoutW(
                                hwnd,
                                WM_APPCOMMAND,
                                hwnd as usize,
                                lparam,
                                SMTO_ABORTIFHUNG,
                                1000,
                                &mut result,
                            );
                        }
                    }
                }
            }
        }
        Ok(())
    }

    #[cfg(windows)]
    fn is_spotify_pid(pid: u32) -> bool {
        if pid == 0 {
            return false;
        }
        unsafe {
            let handle = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if handle == 0 {
                return false;
            }
            let mut buf = [0u16; 512];
            let mut size = buf.len() as u32;
            let ok = QueryFullProcessImageNameW(handle, 0, buf.as_mut_ptr(), &mut size);
            CloseHandle(handle);
            if ok == 0 {
                return false;
            }
            let path = String::from_utf16_lossy(&buf[..size as usize]).to_lowercase();
            path.ends_with("\\spotify.exe") || path.ends_with("/spotify.exe")
        }
    }

    #[cfg(windows)]
    fn find_spotify_windows() -> Vec<isize> {
        unsafe extern "system" fn enum_proc(hwnd: isize, lparam: isize) -> i32 {
            let list = &mut *(lparam as *mut Vec<isize>);
            let mut pid: u32 = 0;
            GetWindowThreadProcessId(hwnd, &mut pid);
            if Win32InputPlugin::is_spotify_pid(pid) {
                let mut class_buf = [0u16; 128];
                let len = GetClassNameW(hwnd, class_buf.as_mut_ptr(), class_buf.len() as i32);
                if len > 0 {
                    let class_name = String::from_utf16_lossy(&class_buf[..len as usize]);
                    if class_name.starts_with("Chrome_WidgetWin_") && GetWindowTextLengthW(hwnd) > 0 {
                        list.push(hwnd);
                    }
                }
            }
            1
        }

        let mut windows: Vec<isize> = Vec::new();
        unsafe {
            EnumWindows(enum_proc, (&mut windows as *mut Vec<isize>) as isize);
        }
        windows
    }

    #[cfg(windows)]
    fn find_spotify_exe_path() -> Option<PathBuf> {
        if let Ok(appdata) = std::env::var("APPDATA") {
            let p = PathBuf::from(appdata).join("Spotify").join("Spotify.exe");
            if p.exists() {
                return Some(p);
            }
        }
        if let Ok(local) = std::env::var("LOCALAPPDATA") {
            let p1 = PathBuf::from(&local).join("Spotify").join("Spotify.exe");
            if p1.exists() {
                return Some(p1);
            }
            let p2 = PathBuf::from(&local)
                .join("Microsoft")
                .join("WindowsApps")
                .join("Spotify.exe");
            if p2.exists() {
                return Some(p2);
            }
        }
        None
    }

    #[cfg(windows)]
    fn launch_spotify() -> Result<(), String> {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x08000000;

        if let Some(exe) = Self::find_spotify_exe_path() {
            Command::new(exe)
                .spawn()
                .map_err(|e| format!("Failed to start Spotify.exe: {e}"))?;
            return Ok(());
        }
        Command::new("cmd")
            .args(["/C", "start", "", "spotify:"])
            .creation_flags(CREATE_NO_WINDOW)
            .spawn()
            .map_err(|e| format!("Failed to launch spotify URI: {e}"))?;
        Ok(())
    }

    #[cfg(windows)]
    fn adjust_spotify_volume(delta: f32) -> Result<(), String> {
        Self::with_spotify_audio_volumes(|vol_ptr, set_vol, get_vol, set_mute, _| unsafe {
            let mut current: f32 = 1.0;
            if get_vol(vol_ptr, &mut current) >= 0 {
                let target = (current + delta).clamp(0.0, 1.0);
                let empty_guid = GUID {
                    data1: 0,
                    data2: 0,
                    data3: 0,
                    data4: [0; 8],
                };
                let _ = set_vol(vol_ptr, target, &empty_guid);
                let _ = set_mute(vol_ptr, 0, &empty_guid);
            }
        })
    }

    #[cfg(windows)]
    fn toggle_spotify_mute() -> Result<(), String> {
        let mut target_mute: Option<i32> = None;
        Self::with_spotify_audio_volumes(|vol_ptr, _, _, set_mute, get_mute| unsafe {
            let next = match target_mute {
                Some(m) => m,
                None => {
                    let mut cur: i32 = 0;
                    let _ = get_mute(vol_ptr, &mut cur);
                    let m = if cur != 0 { 0 } else { 1 };
                    target_mute = Some(m);
                    m
                }
            };
            let empty_guid = GUID {
                data1: 0,
                data2: 0,
                data3: 0,
                data4: [0; 8],
            };
            let _ = set_mute(vol_ptr, next, &empty_guid);
        })
    }

    #[cfg(windows)]
    fn set_spotify_volume_scalar(level: f32) -> Result<(), String> {
        let target = level.clamp(0.0, 1.0);
        Self::with_spotify_audio_volumes(|vol_ptr, set_vol, _, set_mute, _| unsafe {
            let empty_guid = GUID {
                data1: 0,
                data2: 0,
                data3: 0,
                data4: [0; 8],
            };
            let _ = set_vol(vol_ptr, target, &empty_guid);
            if target > 0.0 {
                let _ = set_mute(vol_ptr, 0, &empty_guid);
            }
        })
    }

    #[cfg(windows)]
    fn set_master_volume_scalar(level: f32) -> Result<(), String> {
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

        let target = level.clamp(0.0, 1.0);
        unsafe {
            let _ = CoInitializeEx(std::ptr::null_mut(), 0);

            let mut enumerator: *mut c_void = std::ptr::null_mut();
            let hr = CoCreateInstance(
                &CLSID_MMDEVICE_ENUMERATOR,
                std::ptr::null_mut(),
                23,
                &IID_IMMDEVICE_ENUMERATOR,
                &mut enumerator,
            );
            if hr < 0 || enumerator.is_null() {
                return Err("No se pudo abrir el controlador maestro de audio".to_string());
            }

            let enum_vtbl = *(enumerator as *mut *mut usize);
            let get_default_endpoint: unsafe extern "system" fn(
                *mut c_void,
                u32,
                u32,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*enum_vtbl.add(4));
            let release_enum: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*enum_vtbl.add(2));

            let mut device: *mut c_void = std::ptr::null_mut();
            let hr_dev = get_default_endpoint(enumerator, 0, 1, &mut device);
            if hr_dev < 0 || device.is_null() {
                release_enum(enumerator);
                return Err("No se encontró dispositivo de salida de audio maestro".to_string());
            }

            let dev_vtbl = *(device as *mut *mut usize);
            let activate: unsafe extern "system" fn(
                *mut c_void,
                *const GUID,
                u32,
                *const usize,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*dev_vtbl.add(3));
            let release_dev: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*dev_vtbl.add(2));

            let mut ep_vol: *mut c_void = std::ptr::null_mut();
            let hr_ep = activate(
                device,
                &IID_IAUDIO_ENDPOINT_VOLUME,
                23,
                std::ptr::null(),
                &mut ep_vol,
            );
            release_dev(device);
            release_enum(enumerator);

            if hr_ep < 0 || ep_vol.is_null() {
                return Err("No se pudo activar IAudioEndpointVolume".to_string());
            }

            let ep_vtbl = *(ep_vol as *mut *mut usize);
            let release_ep: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*ep_vtbl.add(2));
            // IAudioEndpointVolume::SetMasterVolumeLevelScalar (slot 7)
            let set_master_scalar: unsafe extern "system" fn(
                *mut c_void,
                f32,
                *const GUID,
            ) -> i32 = std::mem::transmute(*ep_vtbl.add(7));
            // IAudioEndpointVolume::SetMute (slot 14)
            let set_mute: unsafe extern "system" fn(
                *mut c_void,
                i32,
                *const GUID,
            ) -> i32 = std::mem::transmute(*ep_vtbl.add(14));

            let empty_guid = GUID {
                data1: 0,
                data2: 0,
                data3: 0,
                data4: [0; 8],
            };
            let _ = set_master_scalar(ep_vol, target, &empty_guid);
            if target > 0.0 {
                let _ = set_mute(ep_vol, 0, &empty_guid);
            }
            release_ep(ep_vol);
        }
        Ok(())
    }

    pub fn get_audio_state() -> serde_json::Value {
        #[cfg(windows)]
        {
            let (pc_vol, pc_muted) = Self::get_master_audio_state().unwrap_or((80, false));
            let mut spotify_vol: Option<u8> = None;
            let mut spotify_muted = false;
            let _ = Self::with_spotify_audio_volumes(|vol_ptr, _, get_vol, _, get_mute| unsafe {
                if spotify_vol.is_none() {
                    let mut v: f32 = 0.85;
                    if get_vol(vol_ptr, &mut v) >= 0 {
                        spotify_vol = Some((v.clamp(0.0, 1.0) * 100.0).round() as u8);
                    }
                    let mut m: i32 = 0;
                    if get_mute(vol_ptr, &mut m) >= 0 {
                        spotify_muted = m != 0;
                    }
                }
            });

            serde_json::json!({
                "pc_volume_percent": pc_vol,
                "pc_muted": pc_muted,
                "spotify_volume_percent": spotify_vol.unwrap_or(85),
                "spotify_muted": spotify_muted,
                "spotify_running": spotify_vol.is_some()
            })
        }
        #[cfg(not(windows))]
        {
            serde_json::json!({
                "pc_volume_percent": 80,
                "pc_muted": false,
                "spotify_volume_percent": 85,
                "spotify_muted": false,
                "spotify_running": false
            })
        }
    }

    #[cfg(windows)]
    fn get_master_audio_state() -> Result<(u8, bool), String> {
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

        unsafe {
            let _ = CoInitializeEx(std::ptr::null_mut(), 0);

            let mut enumerator: *mut c_void = std::ptr::null_mut();
            let hr = CoCreateInstance(
                &CLSID_MMDEVICE_ENUMERATOR,
                std::ptr::null_mut(),
                23,
                &IID_IMMDEVICE_ENUMERATOR,
                &mut enumerator,
            );
            if hr < 0 || enumerator.is_null() {
                return Err("No se pudo abrir MMDeviceEnumerator".to_string());
            }

            let enum_vtbl = *(enumerator as *mut *mut usize);
            let get_default_endpoint: unsafe extern "system" fn(
                *mut c_void,
                u32,
                u32,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*enum_vtbl.add(4));
            let release_enum: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*enum_vtbl.add(2));

            let mut device: *mut c_void = std::ptr::null_mut();
            let hr_dev = get_default_endpoint(enumerator, 0, 1, &mut device);
            if hr_dev < 0 || device.is_null() {
                release_enum(enumerator);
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
            let release_dev: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*dev_vtbl.add(2));

            let mut ep_vol: *mut c_void = std::ptr::null_mut();
            let hr_ep = activate(
                device,
                &IID_IAUDIO_ENDPOINT_VOLUME,
                23,
                std::ptr::null(),
                &mut ep_vol,
            );
            release_dev(device);
            release_enum(enumerator);

            if hr_ep < 0 || ep_vol.is_null() {
                return Err("No se pudo activar IAudioEndpointVolume".to_string());
            }

            let ep_vtbl = *(ep_vol as *mut *mut usize);
            let release_ep: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*ep_vtbl.add(2));
            // IAudioEndpointVolume::GetMasterVolumeLevelScalar (slot 9)
            let get_master_scalar: unsafe extern "system" fn(*mut c_void, *mut f32) -> i32 =
                std::mem::transmute(*ep_vtbl.add(9));
            // IAudioEndpointVolume::GetMute (slot 15)
            let get_mute: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                std::mem::transmute(*ep_vtbl.add(15));

            let mut scalar: f32 = 0.8;
            let _ = get_master_scalar(ep_vol, &mut scalar);
            let mut muted: i32 = 0;
            let _ = get_mute(ep_vol, &mut muted);
            release_ep(ep_vol);

            Ok(((scalar.clamp(0.0, 1.0) * 100.0).round() as u8, muted != 0))
        }
    }

    #[cfg(windows)]
    fn with_spotify_audio_volumes<F>(mut callback: F) -> Result<(), String>
    where
        F: FnMut(
            *mut c_void,
            unsafe extern "system" fn(*mut c_void, f32, *const GUID) -> i32,
            unsafe extern "system" fn(*mut c_void, *mut f32) -> i32,
            unsafe extern "system" fn(*mut c_void, i32, *const GUID) -> i32,
            unsafe extern "system" fn(*mut c_void, *mut i32) -> i32,
        ),
    {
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

        unsafe {
            let _ = CoInitializeEx(std::ptr::null_mut(), 0);

            let mut enumerator: *mut c_void = std::ptr::null_mut();
            let hr = CoCreateInstance(
                &CLSID_MMDEVICE_ENUMERATOR,
                std::ptr::null_mut(),
                23, // CLSCTX_ALL
                &IID_IMMDEVICE_ENUMERATOR,
                &mut enumerator,
            );
            if hr < 0 || enumerator.is_null() {
                warn!("CoCreateInstance(MMDeviceEnumerator) failed: 0x{hr:08X}");
                return Err("No se pudo abrir el mezclador de audio de Windows".to_string());
            }

            // IMMDeviceEnumerator::GetDefaultAudioEndpoint (slot 4)
            let enum_vtbl = *(enumerator as *mut *mut usize);
            let get_default_endpoint: unsafe extern "system" fn(
                *mut c_void,
                u32,
                u32,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*enum_vtbl.add(4));
            let release_enum: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*enum_vtbl.add(2));

            let mut device: *mut c_void = std::ptr::null_mut();
            let hr_dev = get_default_endpoint(enumerator, 0, 1, &mut device);
            if hr_dev < 0 || device.is_null() {
                release_enum(enumerator);
                return Err("No se encontró dispositivo de salida de audio".to_string());
            }

            // IMMDevice::Activate (slot 3)
            let dev_vtbl = *(device as *mut *mut usize);
            let activate: unsafe extern "system" fn(
                *mut c_void,
                *const GUID,
                u32,
                *const usize,
                *mut *mut c_void,
            ) -> i32 = std::mem::transmute(*dev_vtbl.add(3));
            let release_dev: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*dev_vtbl.add(2));

            let mut mgr2: *mut c_void = std::ptr::null_mut();
            let hr_mgr = activate(
                device,
                &IID_IAUDIO_SESSION_MANAGER2,
                23,
                std::ptr::null(),
                &mut mgr2,
            );
            release_dev(device);
            release_enum(enumerator);

            if hr_mgr < 0 || mgr2.is_null() {
                return Err("No se pudo activar IAudioSessionManager2".to_string());
            }

            // IAudioSessionManager2::GetSessionEnumerator (slot 5)
            let mgr_vtbl = *(mgr2 as *mut *mut usize);
            let get_session_enum: unsafe extern "system" fn(*mut c_void, *mut *mut c_void) -> i32 =
                std::mem::transmute(*mgr_vtbl.add(5));
            let release_mgr: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*mgr_vtbl.add(2));

            let mut session_enum: *mut c_void = std::ptr::null_mut();
            let hr_se = get_session_enum(mgr2, &mut session_enum);
            release_mgr(mgr2);

            if hr_se < 0 || session_enum.is_null() {
                return Err("No se pudo obtener el enumerador de sesiones de audio".to_string());
            }

            let se_vtbl = *(session_enum as *mut *mut usize);
            let get_count: unsafe extern "system" fn(*mut c_void, *mut i32) -> i32 =
                std::mem::transmute(*se_vtbl.add(3));
            let get_session: unsafe extern "system" fn(*mut c_void, i32, *mut *mut c_void) -> i32 =
                std::mem::transmute(*se_vtbl.add(4));
            let release_se: unsafe extern "system" fn(*mut c_void) -> u32 =
                std::mem::transmute(*se_vtbl.add(2));

            let mut count: i32 = 0;
            let _ = get_count(session_enum, &mut count);

            for i in 0..count {
                let mut session_ctl: *mut c_void = std::ptr::null_mut();
                if get_session(session_enum, i, &mut session_ctl) >= 0 && !session_ctl.is_null() {
                    let ctl_vtbl = *(session_ctl as *mut *mut usize);
                    let qi: unsafe extern "system" fn(
                        *mut c_void,
                        *const GUID,
                        *mut *mut c_void,
                    ) -> i32 = std::mem::transmute(*ctl_vtbl.add(0));
                    let release_ctl: unsafe extern "system" fn(*mut c_void) -> u32 =
                        std::mem::transmute(*ctl_vtbl.add(2));

                    let mut ctl2: *mut c_void = std::ptr::null_mut();
                    if qi(session_ctl, &IID_IAUDIO_SESSION_CONTROL2, &mut ctl2) >= 0
                        && !ctl2.is_null()
                    {
                        let ctl2_vtbl = *(ctl2 as *mut *mut usize);
                        let get_pid: unsafe extern "system" fn(*mut c_void, *mut u32) -> i32 =
                            std::mem::transmute(*ctl2_vtbl.add(14));
                        let release_ctl2: unsafe extern "system" fn(*mut c_void) -> u32 =
                            std::mem::transmute(*ctl2_vtbl.add(2));

                        let mut pid: u32 = 0;
                        if get_pid(ctl2, &mut pid) >= 0 && Self::is_spotify_pid(pid) {
                            let mut simple_vol: *mut c_void = std::ptr::null_mut();
                            if qi(session_ctl, &IID_ISIMPLE_AUDIO_VOLUME, &mut simple_vol) >= 0
                                && !simple_vol.is_null()
                            {
                                let vol_vtbl = *(simple_vol as *mut *mut usize);
                                let release_vol: unsafe extern "system" fn(*mut c_void) -> u32 =
                                    std::mem::transmute(*vol_vtbl.add(2));
                                let set_vol: unsafe extern "system" fn(
                                    *mut c_void,
                                    f32,
                                    *const GUID,
                                ) -> i32 = std::mem::transmute(*vol_vtbl.add(3));
                                let get_vol: unsafe extern "system" fn(
                                    *mut c_void,
                                    *mut f32,
                                ) -> i32 = std::mem::transmute(*vol_vtbl.add(4));
                                let set_mute: unsafe extern "system" fn(
                                    *mut c_void,
                                    i32,
                                    *const GUID,
                                ) -> i32 = std::mem::transmute(*vol_vtbl.add(5));
                                let get_mute: unsafe extern "system" fn(
                                    *mut c_void,
                                    *mut i32,
                                ) -> i32 = std::mem::transmute(*vol_vtbl.add(6));

                                callback(simple_vol, set_vol, get_vol, set_mute, get_mute);
                                release_vol(simple_vol);
                            }
                        }
                        release_ctl2(ctl2);
                    }
                    release_ctl(session_ctl);
                }
            }

            release_se(session_enum);
        }
        Ok(())
    }

    pub fn is_window_action_command(action: &str) -> bool {
        let upper = action.trim().to_uppercase();
        upper.starts_with("WIN_MINIMIZE")
            || upper.starts_with("WIN_MAXIMIZE")
            || upper.starts_with("WIN_CLOSE")
            || upper.starts_with("WIN_FOCUS")
            || upper.starts_with("WIN_KILL")
            || upper.starts_with("WIN_RESTART")
    }

    pub fn parse_window_action(action: &str) -> (String, Option<String>) {
        match action.trim().split_once(':') {
            Some((cmd, app)) => {
                let target = app.trim().trim_matches('"');
                (
                    cmd.trim().to_uppercase(),
                    if target.is_empty() {
                        None
                    } else {
                        Some(target.to_string())
                    },
                )
            }
            None => (action.trim().to_uppercase(), None),
        }
    }

    pub fn normalize_target_exe_name(app_path_or_name: &str) -> Option<String> {
        let cleaned = app_path_or_name.trim().trim_matches('"');
        if cleaned.is_empty() {
            return None;
        }
        let stem = std::path::Path::new(cleaned)
            .file_stem()
            .and_then(|s| s.to_str())?
            .trim();
        if stem.is_empty() {
            return None;
        }
        Some(format!("{}.exe", stem.to_lowercase()))
    }

    pub fn parse_app_target_spec(raw: &str) -> AppTargetSpec {
        let mut spec = AppTargetSpec::default();
        for (idx, raw_part) in raw.split(';').enumerate() {
            let part = raw_part.trim().trim_matches('"');
            if part.is_empty() {
                continue;
            }
            let lower = part.to_lowercase();
            if let Some(dir_val) = part.strip_prefix("dir=").or_else(|| part.strip_prefix("DIR=")) {
                let clean_dir = Self::normalize_install_dir(dir_val);
                if clean_dir.is_some() {
                    spec.install_dir = clean_dir;
                }
            } else if let Some(title_val) = part
                .strip_prefix("title=")
                .or_else(|| part.strip_prefix("TITLE="))
            {
                let t = title_val.trim().to_lowercase();
                if !t.is_empty() {
                    spec.title_hint = Some(t);
                }
            } else if idx == 0 || spec.exe_name.is_none() {
                if let Some(exe) = Self::normalize_target_exe_name(part) {
                    let stem = exe.trim_end_matches(".exe").to_string();
                    spec.exe_name = Some(exe);
                    if !stem.is_empty() {
                        spec.exe_stem = Some(stem);
                    }
                }
                if (part.contains('\\') || part.contains('/')) && spec.install_dir.is_none() {
                    if let Some(parent) = std::path::Path::new(part).parent().and_then(|p| p.to_str()) {
                        spec.install_dir = Self::normalize_install_dir(parent);
                    }
                }
            } else if !lower.is_empty() && spec.title_hint.is_none() {
                spec.title_hint = Some(lower);
            }
        }
        spec
    }

    fn normalize_install_dir(raw_dir: &str) -> Option<String> {
        let trimmed = raw_dir.trim().trim_matches('"').replace('/', "\\");
        let trimmed = trimmed.trim_end_matches('\\');
        if trimmed.len() < 5 {
            return None;
        }
        let lower = trimmed.to_lowercase();
        // Ignorar carpetas genéricas del sistema donde viven muchas apps no relacionadas
        let generic_roots = [
            "c:\\windows",
            "c:\\windows\\system32",
            "c:\\windows\\syswow64",
            "c:\\program files",
            "c:\\program files (x86)",
        ];
        if generic_roots.contains(&lower.as_str())
            || lower.ends_with("\\desktop")
            || lower.ends_with("\\escritorio")
            || lower.ends_with("\\downloads")
            || lower.ends_with("\\descargas")
            || lower.ends_with("\\start menu\\programs")
        {
            return None;
        }
        Some(format!("{lower}\\"))
    }

    pub fn is_ignored_non_game_shell(proc_exe_lower: &str) -> bool {
        matches!(
            proc_exe_lower,
            "chrome.exe"
                | "msedge.exe"
                | "firefox.exe"
                | "brave.exe"
                | "opera.exe"
                | "opera_gx.exe"
                | "vivaldi.exe"
                | "arc.exe"
                | "waterfox.exe"
                | "explorer.exe"
                | "streamdockpro.exe"
                | "pc-companion-rust.exe"
                | "shellexperiencehost.exe"
                | "searchhost.exe"
                | "startmenuexperiencehost.exe"
                | "applicationframehost.exe"
                | "textinputhost.exe"
                | "taskmgr.exe"
        )
    }

    pub fn is_launcher_or_helper_exe(proc_exe_lower: &str) -> bool {
        matches!(
            proc_exe_lower,
            "epicgameslauncher.exe"
                | "epicwebhelper.exe"
                | "steam.exe"
                | "steamwebhelper.exe"
                | "battle.net.exe"
                | "battle.net launcher.exe"
                | "gamelaunchhelper.exe"
                | "gamelauncher.exe"
                | "riotclientservices.exe"
                | "riotclientux.exe"
                | "riotclientuxrender.exe"
                | "eadesktop.exe"
                | "ealauncher.exe"
                | "ealaunchhelper.exe"
                | "eabackgroundservice.exe"
                | "upc.exe"
                | "uplaywebcore.exe"
                | "ubisoftconnect.exe"
                | "launcher.exe"
                | "launcherpatcher.exe"
                | "rockstarservice.exe"
                | "socialclubhelper.exe"
                | "start_protected_game.exe"
                | "easyanticheat_launcher.exe"
                | "easyanticheat_eos.exe"
                | "vgc.exe"
                | "vgtray.exe"
                | "crashreportclient.exe"
        ) || proc_exe_lower.ends_with("_be.exe")
            || proc_exe_lower.ends_with("launcher.exe")
            || proc_exe_lower.contains("crashreport")
            || proc_exe_lower.contains("easyanticheat")
            || proc_exe_lower.contains("battleye")
            || proc_exe_lower.starts_with("unins")
    }

    pub fn split_restart_target(target_arg: &str) -> (String, String) {
        if let Some((close_part, launch_part)) = target_arg.split_once('|') {
            let c = close_part.trim();
            let l = launch_part.trim();
            if !c.is_empty() && !l.is_empty() {
                return (c.to_string(), l.to_string());
            }
        }
        let s = target_arg.trim().to_string();
        (s.clone(), s)
    }

    pub fn execute_window_action(action: &str) -> Result<(), String> {
        info!("Executing Window Action: {action}");
        let (cmd_part, target_app) = Self::parse_window_action(action);

        #[cfg(windows)]
        {
            const SW_MAXIMIZE: i32 = 3;
            const SW_MINIMIZE: i32 = 6;
            const WM_CLOSE: u32 = 0x0010;
            const CREATE_NO_WINDOW: u32 = 0x08000000;

            if cmd_part == "WIN_KILL" {
                let app = target_app.as_deref().ok_or_else(|| {
                    "WIN_KILL requiere especificar el programa objetivo".to_string()
                })?;
                let spec = Self::parse_app_target_spec(app);
                use std::os::windows::process::CommandExt;

                if let Some((hwnd, pid, actual_exe)) = Self::find_window_match_for_app(&spec) {
                    let status = Command::new("taskkill")
                        .args(["/F", "/PID", &pid.to_string()])
                        .creation_flags(CREATE_NO_WINDOW)
                        .status();
                    if matches!(status, Ok(s) if s.success()) {
                        return Ok(());
                    }
                    // Respaldo seguro para juegos con anti-cheat kernel (EAC / Ricochet / Vanguard)
                    // que bloquean PROCESS_TERMINATE vía ObRegisterCallbacks:
                    unsafe {
                        PostMessageW(hwnd, WM_CLOSE, 0, 0);
                    }
                    info!(
                        "WIN_KILL bloqueado por anti-cheat/permisos en {actual_exe} (PID {pid}); enviado WM_CLOSE limpio"
                    );
                    return Ok(());
                }

                if let Some(exe_name) = spec.exe_name.as_deref() {
                    if !Self::is_launcher_or_helper_exe(exe_name) {
                        let status = Command::new("taskkill")
                            .args(["/F", "/IM", exe_name])
                            .creation_flags(CREATE_NO_WINDOW)
                            .status()
                            .map_err(|e| format!("Error al forzar cierre de {exe_name}: {e}"))?;
                        if status.success() {
                            return Ok(());
                        }
                    }
                }

                let display = spec.display_label(app);
                return Err(format!("El programa '{display}' no está en ejecución"));
            }

            if cmd_part == "WIN_RESTART" {
                let app = target_app.as_deref().ok_or_else(|| {
                    "WIN_RESTART requiere especificar el programa objetivo".to_string()
                })?;
                let (close_target, launch_target) = Self::split_restart_target(app);
                let spec = Self::parse_app_target_spec(&close_target);

                if let Some((hwnd, pid, _)) = Self::find_window_match_for_app(&spec) {
                    unsafe {
                        PostMessageW(hwnd, WM_CLOSE, 0, 0);
                    }
                    std::thread::sleep(std::time::Duration::from_millis(400));

                    if Self::find_window_match_for_app(&spec).is_some() {
                        use std::os::windows::process::CommandExt;
                        let _ = Command::new("taskkill")
                            .args(["/F", "/PID", &pid.to_string()])
                            .creation_flags(CREATE_NO_WINDOW)
                            .status();
                        std::thread::sleep(std::time::Duration::from_millis(300));
                    }
                }
                return crate::plugins::process_launcher::ProcessLauncherPlugin::launch_raw(
                    &launch_target,
                );
            }

            // Regla estricta: si el comando especifica un programa objetivo (ej. WIN_CLOSE:cod.exe),
            // NUNCA caer a la ventana activa del usuario si ese programa no está abierto.
            let target_hwnd = if let Some(app) = target_app.as_deref() {
                let spec = Self::parse_app_target_spec(app);
                Self::find_window_match_for_app(&spec)
                    .map(|(hwnd, _, _)| hwnd)
                    .ok_or_else(|| {
                        let display = spec.display_label(app);
                        format!("No se encontró ninguna ventana abierta de '{display}'")
                    })?
            } else {
                Self::find_target_active_window()
            };

            if target_hwnd == 0 {
                return Err("No se encontró ninguna ventana activa para controlar".to_string());
            }

            unsafe {
                match cmd_part.as_str() {
                    "WIN_FOCUS" => {
                        if IsIconic(target_hwnd) != 0 {
                            ShowWindowAsync(target_hwnd, SW_RESTORE);
                            ShowWindow(target_hwnd, SW_RESTORE);
                        }
                        let fg = GetForegroundWindow();
                        let mut fg_pid: u32 = 0;
                        let fg_tid = if fg != 0 {
                            GetWindowThreadProcessId(fg, &mut fg_pid)
                        } else {
                            0
                        };
                        let cur_tid = GetCurrentThreadId();
                        let attached = fg_tid != 0
                            && fg_tid != cur_tid
                            && AttachThreadInput(cur_tid, fg_tid, 1) != 0;
                        BringWindowToTop(target_hwnd);
                        SetForegroundWindow(target_hwnd);
                        if attached {
                            AttachThreadInput(cur_tid, fg_tid, 0);
                        }
                    }
                    "WIN_MINIMIZE" => {
                        ShowWindowAsync(target_hwnd, SW_MINIMIZE);
                    }
                    "WIN_MAXIMIZE" => {
                        if IsZoomed(target_hwnd) != 0 {
                            ShowWindowAsync(target_hwnd, SW_RESTORE);
                        } else {
                            ShowWindowAsync(target_hwnd, SW_MAXIMIZE);
                        }
                    }
                    "WIN_CLOSE" => {
                        PostMessageW(target_hwnd, WM_CLOSE, 0, 0);
                    }
                    _ => return Err(format!("Acción de ventana no reconocida: {cmd_part}")),
                }
            }
        }
        #[cfg(not(windows))]
        let _ = (cmd_part, target_app);
        Ok(())
    }

    #[cfg(windows)]
    fn is_controllable_user_window(hwnd: isize) -> bool {
        if hwnd == 0 {
            return false;
        }
        unsafe {
            if IsWindowVisible(hwnd) == 0 || GetWindowTextLengthW(hwnd) <= 0 {
                return false;
            }
            let mut class_buf = [0u16; 128];
            let len = GetClassNameW(hwnd, class_buf.as_mut_ptr(), class_buf.len() as i32);
            if len > 0 {
                let cls = String::from_utf16_lossy(&class_buf[..len as usize]);
                let lower = cls.to_lowercase();
                if lower == "progman"
                    || lower == "workerw"
                    || lower == "shell_traywnd"
                    || lower == "shell_secondarytraywnd"
                    || lower == "windows.ui.core.corewindow"
                {
                    return false;
                }
            }
            true
        }
    }

    #[cfg(windows)]
    fn find_target_active_window() -> isize {
        unsafe {
            let fg = GetForegroundWindow();
            if Self::is_controllable_user_window(fg) {
                return fg;
            }

            unsafe extern "system" fn enum_active_proc(hwnd: isize, lparam: isize) -> i32 {
                let out = &mut *(lparam as *mut isize);
                if Win32InputPlugin::is_controllable_user_window(hwnd) && IsIconic(hwnd) == 0 {
                    *out = hwnd;
                    return 0;
                }
                1
            }

            let mut found: isize = 0;
            EnumWindows(enum_active_proc, (&mut found as *mut isize) as isize);
            found
        }
    }

    pub fn score_candidate_window(
        spec: &AppTargetSpec,
        full_path_lower: &str,
        proc_exe_lower: &str,
        window_title_lower: &str,
        is_ownerless: bool,
    ) -> u32 {
        let proc_stem = proc_exe_lower.trim_end_matches(".exe");
        let owner_bonus: u32 = if is_ownerless { 5 } else { 0 };

        // Nivel 1: Coincidencia exacta de ejecutable (ej. cod.exe, obs64.exe, chrome.exe, FortniteClient-Win64-Shipping.exe)
        if let Some(ref target_exe) = spec.exe_name {
            if proc_exe_lower == target_exe {
                return 100 + owner_bonus;
            }
        }

        // A partir del Nivel 2, excluir siempre navegadores, Explorer, StreamDockPro y launchers/anti-cheat
        if Self::is_ignored_non_game_shell(proc_exe_lower)
            || Self::is_launcher_or_helper_exe(proc_exe_lower)
        {
            return 0;
        }

        // Nivel 2: Misma carpeta de instalación del juego (ej. gamelauncher.exe -> ...\Call of Duty\_retail_\cod.exe)
        if let Some(ref dir) = spec.install_dir {
            let normalized_path = full_path_lower.replace('/', "\\");
            if normalized_path.starts_with(dir) {
                return 80 + owner_bonus;
            }
        }

        // Nivel 3: Prefijo de ejecutable (ej. "fortnite" -> "fortniteclient-win64-shipping.exe")
        if let Some(ref stem) = spec.exe_stem {
            if stem.len() >= 4
                && !Self::is_launcher_or_helper_exe(&format!("{stem}.exe"))
                && (proc_stem.starts_with(stem.as_str())
                    || proc_stem.contains(&format!("{stem}client"))
                    || proc_stem.starts_with(&format!("{stem}-win")))
            {
                return 60 + owner_bonus;
            }
        }

        // Nivel 4: Coincidencia por título de ventana del juego (con lista negra estricta de navegadores)
        if let Some(ref title_hint) = spec.title_hint {
            if title_hint.len() >= 3 && window_title_lower.contains(title_hint.as_str()) {
                return 40 + owner_bonus;
            }
        } else if let Some(ref stem) = spec.exe_stem {
            if stem.len() >= 4
                && !Self::is_launcher_or_helper_exe(&format!("{stem}.exe"))
                && window_title_lower.contains(stem.as_str())
            {
                return 35 + owner_bonus;
            }
        }

        0
    }

    #[cfg(windows)]
    pub fn find_window_match_for_app(spec: &AppTargetSpec) -> Option<(isize, u32, String)> {
        if spec.exe_name.is_none() && spec.install_dir.is_none() && spec.title_hint.is_none() {
            return None;
        }

        struct SearchCtx<'a> {
            spec: &'a AppTargetSpec,
            best_score: u32,
            best_hwnd: isize,
            best_pid: u32,
            best_exe: String,
        }

        unsafe extern "system" fn enum_app_proc(hwnd: isize, lparam: isize) -> i32 {
            const GW_OWNER: u32 = 4;
            let ctx = &mut *(lparam as *mut SearchCtx);
            if !Win32InputPlugin::is_controllable_user_window(hwnd) {
                return 1;
            }
            let mut pid: u32 = 0;
            GetWindowThreadProcessId(hwnd, &mut pid);
            if pid == 0 {
                return 1;
            }

            let handle = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if handle == 0 {
                return 1;
            }

            let mut path_buf = [0u16; 512];
            let mut size = path_buf.len() as u32;
            let ok = QueryFullProcessImageNameW(handle, 0, path_buf.as_mut_ptr(), &mut size);
            CloseHandle(handle);
            if ok == 0 || size == 0 {
                return 1;
            }

            let full_path = String::from_utf16_lossy(&path_buf[..size as usize]);
            let full_path_lower = full_path.to_lowercase();
            let proc_exe_lower = std::path::Path::new(&full_path_lower)
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or_default()
                .to_string();
            if proc_exe_lower.is_empty() {
                return 1;
            }

            let mut title_buf = [0u16; 256];
            let tlen = GetWindowTextW(hwnd, title_buf.as_mut_ptr(), title_buf.len() as i32);
            let title_lower = if tlen > 0 {
                String::from_utf16_lossy(&title_buf[..tlen as usize]).to_lowercase()
            } else {
                String::new()
            };

            let is_ownerless = GetWindow(hwnd, GW_OWNER) == 0;
            let score = Win32InputPlugin::score_candidate_window(
                ctx.spec,
                &full_path_lower,
                &proc_exe_lower,
                &title_lower,
                is_ownerless,
            );

            if score > ctx.best_score {
                ctx.best_score = score;
                ctx.best_hwnd = hwnd;
                ctx.best_pid = pid;
                ctx.best_exe = proc_exe_lower;
                if score >= 105 {
                    return 0; // Coincidencia exacta en ventana principal
                }
            }
            1
        }

        let mut ctx = SearchCtx {
            spec,
            best_score: 0,
            best_hwnd: 0,
            best_pid: 0,
            best_exe: String::new(),
        };
        unsafe {
            EnumWindows(enum_app_proc, (&mut ctx as *mut SearchCtx) as isize);
        }
        if ctx.best_hwnd != 0 {
            Some((ctx.best_hwnd, ctx.best_pid, ctx.best_exe))
        } else {
            None
        }
    }

    #[cfg(not(windows))]
    pub fn find_window_match_for_app(_spec: &AppTargetSpec) -> Option<(isize, u32, String)> {
        None
    }

    pub fn execute_system_command(command: &str) -> Result<(), String> {
        let upper = command.trim().to_uppercase();
        if Self::is_window_action_command(&upper) {
            return Self::execute_window_action(command);
        }

        info!("Win32 System Command executing: {upper}");
        match upper.as_str() {
            "LOCK_WORKSTATION" => {
                #[cfg(windows)]
                unsafe {
                    LockWorkStation();
                }
            }
            "SHOW_DESKTOP" => {
                return Self::send_hotkey("WIN+D");
            }
            "SLEEP" => {
                #[cfg(windows)]
                unsafe {
                    SetSuspendState(0, 0, 0);
                }
            }
            "SHUTDOWN" => {
                #[cfg(windows)]
                {
                    use std::os::windows::process::CommandExt;
                    const CREATE_NO_WINDOW: u32 = 0x08000000;
                    Command::new("shutdown")
                        .args(["/s", "/t", "0"])
                        .creation_flags(CREATE_NO_WINDOW)
                        .spawn()
                        .map_err(|e| format!("Error al apagar el PC: {e}"))?;
                }
            }
            "REBOOT" | "RESTART" => {
                #[cfg(windows)]
                {
                    use std::os::windows::process::CommandExt;
                    const CREATE_NO_WINDOW: u32 = 0x08000000;
                    Command::new("shutdown")
                        .args(["/r", "/t", "0"])
                        .creation_flags(CREATE_NO_WINDOW)
                        .spawn()
                        .map_err(|e| format!("Error al reiniciar el PC: {e}"))?;
                }
            }
            _ => {
                warn!("Unknown system command: '{upper}'");
            }
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_common_hotkeys() {
        let (mods, keys) = Win32InputPlugin::parse_hotkey_vks("CTRL+SHIFT+M").unwrap();
        assert_eq!(mods, vec![0xA2, 0xA0]);
        assert_eq!(keys, vec![b'M' as u16]);

        let (mods, keys) = Win32InputPlugin::parse_hotkey_vks("WIN+SHIFT+S").unwrap();
        assert_eq!(mods, vec![0x5B, 0xA0]);
        assert_eq!(keys, vec![b'S' as u16]);

        let (mods, keys) = Win32InputPlugin::parse_hotkey_vks("ALT+F4").unwrap();
        assert_eq!(mods, vec![0xA4]);
        assert_eq!(keys, vec![0x73]);
    }

    #[test]
    fn parses_all_windows_catalog_hotkeys() {
        let catalog = [
            "CTRL+C", "CTRL+X", "CTRL+V", "CTRL+SHIFT+V", "WIN+V", "CTRL+Z", "CTRL+Y", "CTRL+A",
            "CTRL+S", "CTRL+SHIFT+S", "CTRL+P", "CTRL+F", "CTRL+H", "CTRL+N", "CTRL+O", "DELETE",
            "SHIFT+DELETE", "F2", "ALT+TAB", "WIN+TAB", "ALT+F4", "ALT+ESC", "ALT+SPACE", "WIN+D",
            "WIN+M", "WIN+SHIFT+M", "WIN+HOME", "WIN+COMMA", "WIN+LEFT", "WIN+RIGHT", "WIN+UP",
            "WIN+DOWN", "WIN+Z", "WIN+SHIFT+LEFT", "WIN+SHIFT+RIGHT", "WIN+CTRL+D",
            "WIN+CTRL+LEFT", "WIN+CTRL+RIGHT", "WIN+CTRL+F4", "WIN", "WIN+S", "WIN+E", "WIN+I",
            "WIN+R", "WIN+X", "WIN+L", "WIN+A", "WIN+N", "WIN+W", "WIN+C", "WIN+K", "WIN+P",
            "WIN+B", "WIN+T", "WIN+PAUSE", "CTRL+SHIFT+ESC", "WIN+PERIOD", "WIN+H", "WIN+SPACE",
            "WIN+CTRL+SHIFT+B", "WIN+1", "WIN+2", "WIN+3", "WIN+SHIFT+S", "PRINTSCREEN",
            "WIN+PRINTSCREEN", "ALT+PRINTSCREEN", "WIN+G", "WIN+ALT+R", "WIN+ALT+PRINTSCREEN",
            "CTRL+T", "CTRL+W", "CTRL+SHIFT+T", "CTRL+TAB", "CTRL+SHIFT+TAB", "CTRL+SHIFT+N",
            "CTRL+L", "CTRL+R", "CTRL+SHIFT+R", "F5", "F11", "CTRL+D", "CTRL+J", "CTRL+PLUS",
            "CTRL+MINUS", "CTRL+0", "ALT+LEFT", "ALT+RIGHT", "ALT+UP", "ALT+ENTER", "CTRL+E",
            "F4", "SHIFT+F10", "F1", "WIN+PLUS", "WIN+MINUS", "WIN+ESC", "WIN+U",
            "WIN+CTRL+ENTER", "WIN+CTRL+O", "WIN+CTRL+L", "WIN+CTRL+C", "CTRL+SHIFT+M",
            "CTRL+SHIFT+D",
        ];
        for hk in catalog {
            assert!(
                Win32InputPlugin::parse_hotkey_vks(hk).is_ok(),
                "Failed to parse Windows hotkey: {hk}"
            );
        }
    }

    #[test]
    fn parses_targeted_window_actions_and_never_falls_back_on_missing_app() {
        let (cmd, target) = Win32InputPlugin::parse_window_action("WIN_FOCUS:obs64.exe");
        assert_eq!(cmd, "WIN_FOCUS");
        assert_eq!(target.as_deref(), Some("obs64.exe"));

        let (cmd2, target2) = Win32InputPlugin::parse_window_action(
            r"WIN_RESTART:C:\Program Files\obs-studio\bin\64bit\obs64.exe",
        );
        assert_eq!(cmd2, "WIN_RESTART");
        assert_eq!(
            target2.as_deref(),
            Some(r"C:\Program Files\obs-studio\bin\64bit\obs64.exe")
        );
        assert_eq!(
            Win32InputPlugin::normalize_target_exe_name(target2.as_deref().unwrap()).as_deref(),
            Some("obs64.exe")
        );

        assert!(Win32InputPlugin::is_window_action_command("WIN_FOCUS:obs64.exe"));
        assert!(Win32InputPlugin::is_window_action_command("WIN_KILL:obs64.exe"));
        assert!(Win32InputPlugin::is_window_action_command("WIN_RESTART:obs64.exe"));

        // Programa inexistente debe devolver error sin tocar ninguna ventana activa del usuario
        let res = Win32InputPlugin::execute_window_action(
            "WIN_MINIMIZE:__streamdock_nonexistent_app_test_99999__.exe",
        );
        assert!(res.is_err());
    }

    #[test]
    fn four_level_matcher_resolves_fortnite_warzone_and_blocks_browsers() {
        // Caso 1: Fortnite desde .url sin resolver todavía ("fortnite.exe") -> encuentra FortniteClient-Win64-Shipping.exe
        let fn_spec = Win32InputPlugin::parse_app_target_spec("Fortnite.exe;title=Fortnite");
        let score_game = Win32InputPlugin::score_candidate_window(
            &fn_spec,
            r"c:\program files\epic games\fortnite\fortnitegame\binaries\win64\fortniteclient-win64-shipping.exe",
            "fortniteclient-win64-shipping.exe",
            "fortnite  ",
            true,
        );
        let score_browser = Win32InputPlugin::score_candidate_window(
            &fn_spec,
            r"c:\program files\google\chrome\application\chrome.exe",
            "chrome.exe",
            "fortnite temporada nueva - youtube - google chrome",
            true,
        );
        let score_launcher = Win32InputPlugin::score_candidate_window(
            &fn_spec,
            r"c:\program files (x86)\epic games\launcher\portal\binaries\win64\epicgameslauncher.exe",
            "epicgameslauncher.exe",
            "epic games launcher - fortnite",
            true,
        );
        assert!(score_game >= 60, "Debe detectar FortniteClient-Win64-Shipping.exe");
        assert_eq!(score_browser, 0, "Nunca debe confundir una pestaña del navegador con el juego");
        assert_eq!(score_launcher, 0, "Nunca debe elegir el launcher cuando busca el juego");

        // Caso 2: Warzone lanzado vía gamelauncher.exe -> encuentra cod.exe dentro de la misma carpeta
        let wz_spec = Win32InputPlugin::parse_app_target_spec(
            r"gamelauncher.exe;dir=C:\XboxGames\Call of Duty\Content;title=Call of Duty",
        );
        let score_cod = Win32InputPlugin::score_candidate_window(
            &wz_spec,
            r"c:\xboxgames\call of duty\content\_retail_\cod.exe",
            "cod.exe",
            "call of duty® hq",
            true,
        );
        assert!(score_cod >= 80, "Debe detectar cod.exe por carpeta de instalación del juego");

        // Caso 3: WIN_RESTART en 2 partes (cerrar cod.exe, relanzar gamelauncher.exe)
        let (close_t, launch_t) = Win32InputPlugin::split_restart_target(
            r"cod.exe;dir=C:\XboxGames\Call of Duty\Content|C:\XboxGames\Call of Duty\Content\gamelaunchhelper.exe",
        );
        assert!(close_t.starts_with("cod.exe"));
        assert!(launch_t.ends_with("gamelaunchhelper.exe"));
    }
}
