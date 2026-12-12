use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::process::Command;
use std::sync::{Mutex, OnceLock};
use tracing::{error, info};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProcessItem {
    pub pid: u32,
    pub name: String,
    pub window_title: String,
    pub memory_mb: u64,
    pub is_app: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub icon_key: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProcessSnapshot {
    pub processes: Vec<ProcessItem>,
    #[serde(default, skip_serializing_if = "HashMap::is_empty")]
    pub icons: HashMap<String, String>,
}

/// Caché en memoria de iconos ya extraídos (icon_key -> Some("data:image/png;base64,...") o None si no tiene icono).
static ICON_CACHE: OnceLock<Mutex<HashMap<String, Option<String>>>> = OnceLock::new();
const MAX_ICON_CACHE_ENTRIES: usize = 512;
const MAX_BG_ICON_EXTRACTIONS: usize = 60;
const TARGET_ICON_SIZE: u32 = 48;

#[cfg(windows)]
#[link(name = "user32")]
extern "system" {
    fn EnumWindows(lpEnumFunc: unsafe extern "system" fn(isize, isize) -> i32, lParam: isize) -> i32;
    fn GetWindowThreadProcessId(hWnd: isize, lpdwProcessId: *mut u32) -> u32;
    fn GetWindowTextLengthW(hWnd: isize) -> i32;
    fn GetWindowTextW(hWnd: isize, lpString: *mut u16, nMaxCount: i32) -> i32;
    fn IsWindowVisible(hWnd: isize) -> i32;
    fn GetIconInfo(hIcon: isize, piconinfo: *mut ICONINFO) -> i32;
    fn DestroyIcon(hIcon: isize) -> i32;
    fn GetDC(hWnd: isize) -> isize;
    fn ReleaseDC(hWnd: isize, hDC: isize) -> i32;
    fn SendMessageTimeoutW(
        hWnd: isize,
        Msg: u32,
        wParam: usize,
        lParam: isize,
        fuFlags: u32,
        uTimeout: u32,
        lpdwResult: *mut usize,
    ) -> isize;
    #[cfg(target_pointer_width = "64")]
    fn GetClassLongPtrW(hWnd: isize, nIndex: i32) -> usize;
    #[cfg(target_pointer_width = "32")]
    fn GetClassLongW(hWnd: isize, nIndex: i32) -> u32;
}

#[cfg(windows)]
#[link(name = "gdi32")]
extern "system" {
    fn GetObjectW(h: isize, c: i32, pv: *mut u8) -> i32;
    fn GetDIBits(
        hdc: isize,
        hbm: isize,
        start: u32,
        cLines: u32,
        lpvBits: *mut u8,
        lpbmi: *mut BITMAPINFOHEADER,
        usage: u32,
    ) -> i32;
    fn DeleteObject(ho: isize) -> i32;
}

#[cfg(windows)]
#[link(name = "shell32")]
extern "system" {
    fn ExtractIconExW(
        lpszFile: *const u16,
        nIconIndex: i32,
        phiconLarge: *mut isize,
        phiconSmall: *mut isize,
        nIcons: u32,
    ) -> u32;
    fn SHDefExtractIconW(
        pszIconFile: *const u16,
        iIndex: i32,
        uFlags: u32,
        phiconLarge: *mut isize,
        phiconSmall: *mut isize,
        nIconSize: u32,
    ) -> i32;
}

#[cfg(windows)]
#[link(name = "kernel32")]
extern "system" {
    fn CreateToolhelp32Snapshot(dwFlags: u32, th32ProcessID: u32) -> isize;
    fn Process32FirstW(hSnapshot: isize, lppe: *mut PROCESSENTRY32W) -> i32;
    fn Process32NextW(hSnapshot: isize, lppe: *mut PROCESSENTRY32W) -> i32;
    fn OpenProcess(dwDesiredAccess: u32, bInheritHandle: i32, dwProcessId: u32) -> isize;
    fn QueryFullProcessImageNameW(
        hProcess: isize,
        dwFlags: u32,
        lpExeName: *mut u16,
        lpdwSize: *mut u32,
    ) -> i32;
    fn TerminateProcess(hProcess: isize, uExitCode: u32) -> i32;
    fn CloseHandle(hObject: isize) -> i32;
}

#[cfg(windows)]
#[link(name = "psapi")]
extern "system" {
    fn GetProcessMemoryInfo(
        hProcess: isize,
        ppmc: *mut PROCESS_MEMORY_COUNTERS,
        cb: u32,
    ) -> i32;
}

#[cfg(windows)]
const TH32CS_SNAPPROCESS: u32 = 0x00000002;
#[cfg(windows)]
const PROCESS_TERMINATE: u32 = 0x0001;
#[cfg(windows)]
const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;
#[cfg(windows)]
const WM_GETICON: u32 = 0x007F;
#[cfg(windows)]
const ICON_BIG: usize = 1;
#[cfg(windows)]
const ICON_SMALL2: usize = 2;
#[cfg(windows)]
const SMTO_ABORTIFHUNG: u32 = 0x0002;
#[cfg(windows)]
const GCLP_HICON: i32 = -14;
#[cfg(windows)]
const DIB_RGB_COLORS: u32 = 0;

#[cfg(windows)]
#[allow(non_snake_case)]
#[repr(C)]
struct PROCESSENTRY32W {
    dwSize: u32,
    cntUsage: u32,
    th32ProcessID: u32,
    th32DefaultHeapID: usize,
    th32ModuleID: u32,
    cntThreads: u32,
    th32ParentProcessID: u32,
    pcPriClassBase: i32,
    dwFlags: u32,
    szExeFile: [u16; 260],
}

#[cfg(windows)]
#[allow(non_snake_case)]
#[repr(C)]
struct PROCESS_MEMORY_COUNTERS {
    cb: u32,
    PageFaultCount: u32,
    PeakWorkingSetSize: usize,
    WorkingSetSize: usize,
    QuotaPeakPagedPoolUsage: usize,
    QuotaPagedPoolUsage: usize,
    QuotaPeakNonPagedPoolUsage: usize,
    QuotaNonPagedPoolUsage: usize,
    PagefileUsage: usize,
    PeakPagefileUsage: usize,
}

#[cfg(windows)]
#[allow(non_snake_case)]
#[repr(C)]
struct ICONINFO {
    fIcon: i32,
    xHotspot: u32,
    yHotspot: u32,
    hbmMask: isize,
    hbmColor: isize,
}

#[cfg(windows)]
#[allow(non_snake_case)]
#[repr(C)]
struct BITMAP {
    bmType: i32,
    bmWidth: i32,
    bmHeight: i32,
    bmWidthBytes: i32,
    bmPlanes: u16,
    bmBitsPixel: u16,
    bmBits: *mut u8,
}

#[cfg(windows)]
#[allow(non_snake_case)]
#[repr(C)]
struct BITMAPINFOHEADER {
    biSize: u32,
    biWidth: i32,
    biHeight: i32,
    biPlanes: u16,
    biBitCount: u16,
    biCompression: u32,
    biSizeImage: u32,
    biXPelsPerMeter: i32,
    biYPelsPerMeter: i32,
    biClrUsed: u32,
    biClrImportant: u32,
}

#[cfg(windows)]
struct WindowEntry {
    title: String,
    hwnd: isize,
}

#[cfg(windows)]
struct WindowEnumContext {
    windows: HashMap<u32, WindowEntry>,
}

#[cfg(windows)]
unsafe extern "system" fn enum_windows_proc(hwnd: isize, lparam: isize) -> i32 {
    let ctx = &mut *(lparam as *mut WindowEnumContext);
    if IsWindowVisible(hwnd) != 0 {
        let mut pid: u32 = 0;
        GetWindowThreadProcessId(hwnd, &mut pid);
        if pid != 0 {
            let length = GetWindowTextLengthW(hwnd);
            if length > 0 {
                let mut buffer: Vec<u16> = vec![0; (length + 1) as usize];
                let copied = GetWindowTextW(hwnd, buffer.as_mut_ptr(), length + 1);
                if copied > 0 {
                    let title = String::from_utf16_lossy(&buffer[..copied as usize])
                        .trim()
                        .to_string();
                    if !title.is_empty()
                        && title != "Default IME"
                        && title != "MSCTFIME UI"
                        && title != "Program Manager"
                    {
                        ctx.windows.entry(pid).or_insert(WindowEntry { title, hwnd });
                    }
                }
            }
        }
    }
    1
}

pub struct TaskManagerPlugin;

impl TaskManagerPlugin {
    pub fn get_process_list() -> Vec<ProcessItem> {
        Self::get_process_snapshot(&HashSet::new()).processes
    }

    /// Devuelve la lista de procesos junto con el mapa de iconos PNG Base64 solo para
    /// las claves (`icon_key`) que el cliente aún no tiene en caché (`known_icons`).
    pub fn get_process_snapshot(known_icons: &HashSet<String>) -> ProcessSnapshot {
        #[cfg(windows)]
        {
            Self::get_process_snapshot_windows(known_icons)
        }
        #[cfg(not(windows))]
        {
            let _ = known_icons;
            ProcessSnapshot {
                processes: Vec::new(),
                icons: HashMap::new(),
            }
        }
    }

    #[cfg(windows)]
    fn get_process_snapshot_windows(known_icons: &HashSet<String>) -> ProcessSnapshot {
        let mut window_ctx = WindowEnumContext {
            windows: HashMap::new(),
        };
        unsafe {
            EnumWindows(enum_windows_proc, &mut window_ctx as *mut _ as isize);
        }

        struct RawProcess {
            item: ProcessItem,
            exe_path: Option<String>,
            hwnd: isize,
        }

        let mut raw_processes: Vec<RawProcess> = Vec::new();
        unsafe {
            let snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
            if snapshot == -1 || snapshot == 0 {
                error!("Failed to create process snapshot");
                return ProcessSnapshot {
                    processes: Vec::new(),
                    icons: HashMap::new(),
                };
            }

            let mut pe: PROCESSENTRY32W = std::mem::zeroed();
            pe.dwSize = std::mem::size_of::<PROCESSENTRY32W>() as u32;

            if Process32FirstW(snapshot, &mut pe) != 0 {
                loop {
                    let pid = pe.th32ProcessID;
                    if pid != 0 {
                        let len = pe
                            .szExeFile
                            .iter()
                            .position(|&c| c == 0)
                            .unwrap_or(pe.szExeFile.len());
                        let name = String::from_utf16_lossy(&pe.szExeFile[..len]);

                        let (window_title, hwnd) = window_ctx
                            .windows
                            .get(&pid)
                            .map(|w| (w.title.clone(), w.hwnd))
                            .unwrap_or_else(|| (String::new(), 0));
                        let is_app = !window_title.is_empty();

                        let mut memory_mb: u64 = 0;
                        let mut exe_path: Option<String> = None;
                        let h_proc = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
                        if h_proc != 0 && h_proc != -1 {
                            let mut pmc: PROCESS_MEMORY_COUNTERS = std::mem::zeroed();
                            pmc.cb = std::mem::size_of::<PROCESS_MEMORY_COUNTERS>() as u32;
                            if GetProcessMemoryInfo(h_proc, &mut pmc, pmc.cb) != 0 {
                                memory_mb = (pmc.WorkingSetSize / (1024 * 1024)) as u64;
                            }

                            let mut path_buf: [u16; 1024] = [0; 1024];
                            let mut path_len: u32 = path_buf.len() as u32;
                            if QueryFullProcessImageNameW(
                                h_proc,
                                0,
                                path_buf.as_mut_ptr(),
                                &mut path_len,
                            ) != 0
                                && path_len > 0
                            {
                                let path = String::from_utf16_lossy(&path_buf[..path_len as usize]);
                                if !path.is_empty() {
                                    exe_path = Some(path);
                                }
                            }

                            CloseHandle(h_proc);
                        }

                        raw_processes.push(RawProcess {
                            item: ProcessItem {
                                pid,
                                name,
                                window_title,
                                memory_mb,
                                is_app,
                                icon_key: None,
                            },
                            exe_path,
                            hwnd,
                        });
                    }

                    if Process32NextW(snapshot, &mut pe) == 0 {
                        break;
                    }
                }
            }
            CloseHandle(snapshot);
        }

        // Ordenar: primero aplicaciones con ventana visible (por RAM descendente),
        // luego procesos de fondo (por RAM descendente).
        raw_processes.sort_by(|a, b| {
            b.item
                .is_app
                .cmp(&a.item.is_app)
                .then_with(|| b.item.memory_mb.cmp(&a.item.memory_mb))
                .then_with(|| {
                    a.item
                        .name
                        .to_lowercase()
                        .cmp(&b.item.name.to_lowercase())
                })
        });

        let mut icons_to_send: HashMap<String, String> = HashMap::new();
        let mut bg_unique_extracted: HashSet<String> = HashSet::new();

        for rp in &mut raw_processes {
            let lower_name = rp.item.name.to_lowercase();
            let is_uwp_host = lower_name == "applicationframehost.exe";

            let candidate_key = if is_uwp_host && !rp.item.window_title.is_empty() {
                Some(build_icon_key("uwp", &rp.item.window_title))
            } else {
                rp.exe_path
                    .as_deref()
                    .map(|p| build_icon_key(&lower_name, p))
            };

            let Some(key) = candidate_key else {
                continue;
            };

            // Para procesos de fondo, limitamos la extracción de iconos únicos a los de mayor RAM
            // para mantener el primer payload ligero y rápido.
            if !rp.item.is_app {
                if !bg_unique_extracted.contains(&key)
                    && bg_unique_extracted.len() >= MAX_BG_ICON_EXTRACTIONS
                {
                    continue;
                }
                bg_unique_extracted.insert(key.clone());
            }

            let data_uri = get_or_extract_icon(
                &key,
                rp.exe_path.as_deref(),
                rp.hwnd,
                is_uwp_host,
            );

            if let Some(uri) = data_uri {
                rp.item.icon_key = Some(key.clone());
                if !known_icons.contains(&key) {
                    icons_to_send.entry(key).or_insert(uri);
                }
            }
        }

        let processes = raw_processes.into_iter().map(|r| r.item).collect();
        ProcessSnapshot {
            processes,
            icons: icons_to_send,
        }
    }

    pub fn kill_process(pid: u32) -> Result<(), String> {
        info!("Terminating process PID: {pid}");
        #[cfg(windows)]
        unsafe {
            let h_proc = OpenProcess(PROCESS_TERMINATE, 0, pid);
            if h_proc != 0 && h_proc != -1 {
                let res = TerminateProcess(h_proc, 1);
                CloseHandle(h_proc);
                if res != 0 {
                    info!("Successfully terminated process PID {pid} via TerminateProcess");
                    return Ok(());
                }
            }

            // Fallback usando taskkill /F /PID para subárboles de procesos o procesos elevados
            let status = Command::new("taskkill")
                .args(["/F", "/PID", &pid.to_string()])
                .status();

            match status {
                Ok(s) if s.success() => {
                    info!("Successfully terminated process PID {pid} via taskkill");
                    Ok(())
                }
                _ => {
                    error!("Failed to terminate process PID {pid}");
                    Err(format!("No se pudo finalizar el proceso con PID {pid}"))
                }
            }
        }
        #[cfg(not(windows))]
        {
            Ok(())
        }
    }
}

fn fnv1a_64(input: &str) -> u64 {
    let mut hash: u64 = 0xcbf29ce484222325;
    for b in input.as_bytes() {
        hash ^= *b as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    hash
}

pub fn build_icon_key(prefix: &str, canonical_source: &str) -> String {
    let normalized = canonical_source.trim().to_lowercase();
    let short_hash = fnv1a_64(&normalized) as u32;
    format!("{prefix}#{short_hash:08x}")
}

#[cfg(windows)]
fn get_or_extract_icon(
    key: &str,
    exe_path: Option<&str>,
    hwnd: isize,
    prefer_window_icon: bool,
) -> Option<String> {
    let cache = ICON_CACHE.get_or_init(|| Mutex::new(HashMap::new()));

    if let Ok(guard) = cache.lock() {
        if let Some(cached) = guard.get(key) {
            return cached.clone();
        }
    }

    let extracted = extract_process_icon_data_uri(exe_path, hwnd, prefer_window_icon);

    if let Ok(mut guard) = cache.lock() {
        if guard.len() >= MAX_ICON_CACHE_ENTRIES {
            guard.clear();
        }
        guard.insert(key.to_string(), extracted.clone());
    }

    extracted
}

#[cfg(windows)]
fn extract_process_icon_data_uri(
    exe_path: Option<&str>,
    hwnd: isize,
    prefer_window_icon: bool,
) -> Option<String> {
    unsafe {
        if prefer_window_icon && hwnd != 0 {
            if let Some(uri) = extract_from_window(hwnd) {
                return Some(uri);
            }
        }

        if let Some(path) = exe_path {
            if let Some(uri) = extract_from_exe_path(path) {
                return Some(uri);
            }
        }

        if !prefer_window_icon && hwnd != 0 {
            if let Some(uri) = extract_from_window(hwnd) {
                return Some(uri);
            }
        }
    }
    None
}

#[cfg(windows)]
unsafe fn extract_from_exe_path(path: &str) -> Option<String> {
    let wide: Vec<u16> = path.encode_utf16().chain(std::iter::once(0)).collect();

    // 1) SHDefExtractIconW obtiene iconos nítidos de 48x48 desde los recursos PE del ejecutable.
    let mut hicon: isize = 0;
    let hr = SHDefExtractIconW(
        wide.as_ptr(),
        0,
        0,
        &mut hicon,
        std::ptr::null_mut(),
        TARGET_ICON_SIZE,
    );
    if hr == 0 && hicon != 0 {
        let result = hicon_to_png_data_uri(hicon);
        DestroyIcon(hicon);
        if result.is_some() {
            return result;
        }
    }

    // 2) Fallback: ExtractIconExW (tamaño grande del sistema, típicamente 32x32 o 48x48)
    let mut hicon_large: isize = 0;
    let count = ExtractIconExW(wide.as_ptr(), 0, &mut hicon_large, std::ptr::null_mut(), 1);
    if count > 0 && hicon_large != 0 {
        let result = hicon_to_png_data_uri(hicon_large);
        DestroyIcon(hicon_large);
        return result;
    }

    None
}

#[cfg(windows)]
unsafe fn extract_from_window(hwnd: isize) -> Option<String> {
    let mut icon_handle: usize = 0;
    let ok = SendMessageTimeoutW(
        hwnd,
        WM_GETICON,
        ICON_BIG,
        0,
        SMTO_ABORTIFHUNG,
        80,
        &mut icon_handle,
    );
    if ok == 0 || icon_handle == 0 {
        icon_handle = 0;
        let _ = SendMessageTimeoutW(
            hwnd,
            WM_GETICON,
            ICON_SMALL2,
            0,
            SMTO_ABORTIFHUNG,
            80,
            &mut icon_handle,
        );
    }
    if icon_handle == 0 {
        #[cfg(target_pointer_width = "64")]
        {
            icon_handle = GetClassLongPtrW(hwnd, GCLP_HICON);
        }
        #[cfg(target_pointer_width = "32")]
        {
            icon_handle = GetClassLongW(hwnd, GCLP_HICON) as usize;
        }
    }

    if icon_handle != 0 {
        // El handle pertenece a la ventana/clase: NO llamar a DestroyIcon.
        return hicon_to_png_data_uri(icon_handle as isize);
    }

    None
}

#[cfg(windows)]
unsafe fn hicon_to_png_data_uri(hicon: isize) -> Option<String> {
    let mut info: ICONINFO = std::mem::zeroed();
    if GetIconInfo(hicon, &mut info) == 0 {
        return None;
    }

    let result = (|| {
        if info.hbmColor == 0 {
            return None;
        }

        let mut bmp: BITMAP = std::mem::zeroed();
        let got = GetObjectW(
            info.hbmColor,
            std::mem::size_of::<BITMAP>() as i32,
            &mut bmp as *mut BITMAP as *mut u8,
        );
        if got == 0 || bmp.bmWidth <= 0 || bmp.bmHeight <= 0 || bmp.bmWidth > 512 || bmp.bmHeight > 512 {
            return None;
        }

        let width = bmp.bmWidth as usize;
        let height = bmp.bmHeight as usize;

        let hdc = GetDC(0);
        if hdc == 0 {
            return None;
        }

        let mut bmi = BITMAPINFOHEADER {
            biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
            biWidth: bmp.bmWidth,
            biHeight: -bmp.bmHeight, // top-down
            biPlanes: 1,
            biBitCount: 32,
            biCompression: 0, // BI_RGB
            biSizeImage: 0,
            biXPelsPerMeter: 0,
            biYPelsPerMeter: 0,
            biClrUsed: 0,
            biClrImportant: 0,
        };

        let mut pixels = vec![0u8; width * height * 4];
        let lines = GetDIBits(
            hdc,
            info.hbmColor,
            0,
            height as u32,
            pixels.as_mut_ptr(),
            &mut bmi,
            DIB_RGB_COLORS,
        );

        if lines == 0 {
            ReleaseDC(0, hdc);
            return None;
        }

        let has_alpha = pixels.chunks_exact(4).any(|px| px[3] != 0);
        if !has_alpha && info.hbmMask != 0 {
            let mut mask_bmi = BITMAPINFOHEADER {
                biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                biWidth: bmp.bmWidth,
                biHeight: -bmp.bmHeight,
                biPlanes: 1,
                biBitCount: 32,
                biCompression: 0,
                biSizeImage: 0,
                biXPelsPerMeter: 0,
                biYPelsPerMeter: 0,
                biClrUsed: 0,
                biClrImportant: 0,
            };
            let mut mask = vec![0u8; width * height * 4];
            let mask_lines = GetDIBits(
                hdc,
                info.hbmMask,
                0,
                height as u32,
                mask.as_mut_ptr(),
                &mut mask_bmi,
                DIB_RGB_COLORS,
            );
            if mask_lines > 0 {
                for (px, mpx) in pixels.chunks_exact_mut(4).zip(mask.chunks_exact(4)) {
                    // En la máscara AND de Win32: negro (0) = opaco, blanco (255) = transparente
                    px[3] = if mpx[0] == 0 { 255 } else { 0 };
                }
            }
        }

        ReleaseDC(0, hdc);

        // Convertir BGRA -> RGBA y comprobar que no sea completamente transparente
        let mut visible_pixels = 0usize;
        for px in pixels.chunks_exact_mut(4) {
            px.swap(0, 2);
            if px[3] > 8 {
                visible_pixels += 1;
            }
        }
        if visible_pixels == 0 {
            return None;
        }

        let (out_w, out_h, out_rgba) =
            if width > TARGET_ICON_SIZE as usize || height > TARGET_ICON_SIZE as usize {
                let target = TARGET_ICON_SIZE as usize;
                (
                    target as u32,
                    target as u32,
                    downsample_rgba_bilinear(&pixels, width, height, target, target),
                )
            } else {
                (width as u32, height as u32, pixels)
            };

        let png = encode_rgba_png(out_w, out_h, &out_rgba);
        Some(format!("data:image/png;base64,{}", base64_encode(&png)))
    })();

    if info.hbmColor != 0 {
        DeleteObject(info.hbmColor);
    }
    if info.hbmMask != 0 {
        DeleteObject(info.hbmMask);
    }

    result
}

fn downsample_rgba_bilinear(
    src: &[u8],
    src_w: usize,
    src_h: usize,
    dst_w: usize,
    dst_h: usize,
) -> Vec<u8> {
    let mut dst = vec![0u8; dst_w * dst_h * 4];
    for y in 0..dst_h {
        let sy = ((y as f32 + 0.5) * src_h as f32 / dst_h as f32 - 0.5)
            .clamp(0.0, (src_h - 1) as f32);
        let y0 = sy.floor() as usize;
        let y1 = (y0 + 1).min(src_h - 1);
        let fy = sy - y0 as f32;

        for x in 0..dst_w {
            let sx = ((x as f32 + 0.5) * src_w as f32 / dst_w as f32 - 0.5)
                .clamp(0.0, (src_w - 1) as f32);
            let x0 = sx.floor() as usize;
            let x1 = (x0 + 1).min(src_w - 1);
            let fx = sx - x0 as f32;

            let idx00 = (y0 * src_w + x0) * 4;
            let idx10 = (y0 * src_w + x1) * 4;
            let idx01 = (y1 * src_w + x0) * 4;
            let idx11 = (y1 * src_w + x1) * 4;

            let w00 = (1.0 - fx) * (1.0 - fy);
            let w10 = fx * (1.0 - fy);
            let w01 = (1.0 - fx) * fy;
            let w11 = fx * fy;

            let out_idx = (y * dst_w + x) * 4;
            for c in 0..4 {
                let val = src[idx00 + c] as f32 * w00
                    + src[idx10 + c] as f32 * w10
                    + src[idx01 + c] as f32 * w01
                    + src[idx11 + c] as f32 * w11;
                dst[out_idx + c] = val.round().clamp(0.0, 255.0) as u8;
            }
        }
    }
    dst
}

/// Codificador PNG 32-bit RGBA puro en Rust (sin dependencias externas, bloques DEFLATE sin compresión).
pub fn encode_rgba_png(width: u32, height: u32, rgba: &[u8]) -> Vec<u8> {
    let row_bytes = (width as usize) * 4;
    let mut raw = Vec::with_capacity((row_bytes + 1) * (height as usize));
    for y in 0..(height as usize) {
        raw.push(0u8); // Filter type 0 (None)
        let start = y * row_bytes;
        raw.extend_from_slice(&rgba[start..start + row_bytes]);
    }

    // Flujo zlib válido (RFC 1950 + RFC 1951 bloques almacenados)
    let mut zlib = Vec::with_capacity(raw.len() + 64);
    zlib.push(0x78); // CMF: Deflate, 32K window
    zlib.push(0x01); // FLG: FCHECK válido para 0x7801 (30721 % 31 == 0)

    let mut offset = 0usize;
    while offset < raw.len() || raw.is_empty() {
        let remaining = raw.len().saturating_sub(offset);
        let chunk_len = remaining.min(65535);
        let is_final = if offset + chunk_len >= raw.len() { 1u8 } else { 0u8 };
        zlib.push(is_final);
        let len_u16 = chunk_len as u16;
        zlib.extend_from_slice(&len_u16.to_le_bytes());
        zlib.extend_from_slice(&(!len_u16).to_le_bytes());
        zlib.extend_from_slice(&raw[offset..offset + chunk_len]);
        offset += chunk_len;
        if is_final == 1 {
            break;
        }
    }

    let adler = adler32(&raw);
    zlib.extend_from_slice(&adler.to_be_bytes());

    let mut png = Vec::with_capacity(zlib.len() + 64);
    png.extend_from_slice(&[137, 80, 78, 71, 13, 10, 26, 10]);

    let mut ihdr = Vec::with_capacity(13);
    ihdr.extend_from_slice(&width.to_be_bytes());
    ihdr.extend_from_slice(&height.to_be_bytes());
    ihdr.push(8); // bit depth
    ihdr.push(6); // color type RGBA
    ihdr.push(0); // compression
    ihdr.push(0); // filter
    ihdr.push(0); // interlace
    write_png_chunk(&mut png, b"IHDR", &ihdr);
    write_png_chunk(&mut png, b"IDAT", &zlib);
    write_png_chunk(&mut png, b"IEND", &[]);
    png
}

fn write_png_chunk(out: &mut Vec<u8>, chunk_type: &[u8; 4], data: &[u8]) {
    out.extend_from_slice(&(data.len() as u32).to_be_bytes());
    out.extend_from_slice(chunk_type);
    out.extend_from_slice(data);
    let crc = crc32_png(chunk_type, data);
    out.extend_from_slice(&crc.to_be_bytes());
}

fn crc32_png(chunk_type: &[u8; 4], data: &[u8]) -> u32 {
    let mut crc: u32 = 0xFFFF_FFFF;
    for &b in chunk_type.iter().chain(data.iter()) {
        crc ^= b as u32;
        for _ in 0..8 {
            if (crc & 1) != 0 {
                crc = (crc >> 1) ^ 0xEDB8_8320;
            } else {
                crc >>= 1;
            }
        }
    }
    !crc
}

fn adler32(data: &[u8]) -> u32 {
    const MOD_ADLER: u32 = 65521;
    let mut a: u32 = 1;
    let mut b: u32 = 0;
    for &byte in data {
        a = (a + byte as u32) % MOD_ADLER;
        b = (b + a) % MOD_ADLER;
    }
    (b << 16) | a
}

fn base64_encode(data: &[u8]) -> String {
    const TABLE: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity(((data.len() + 2) / 3) * 4);
    for chunk in data.chunks(3) {
        let b0 = chunk[0] as u32;
        let b1 = if chunk.len() > 1 { chunk[1] as u32 } else { 0 };
        let b2 = if chunk.len() > 2 { chunk[2] as u32 } else { 0 };
        let triple = (b0 << 16) | (b1 << 8) | b2;
        out.push(TABLE[((triple >> 18) & 0x3F) as usize] as char);
        out.push(TABLE[((triple >> 12) & 0x3F) as usize] as char);
        if chunk.len() > 1 {
            out.push(TABLE[((triple >> 6) & 0x3F) as usize] as char);
        } else {
            out.push('=');
        }
        if chunk.len() > 2 {
            out.push(TABLE[(triple & 0x3F) as usize] as char);
        } else {
            out.push('=');
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encodes_valid_rgba_png_with_signature_and_chunks() {
        // 2x2 RGBA test image
        let rgba = [
            255, 0, 0, 255, 0, 255, 0, 255,
            0, 0, 255, 255, 255, 255, 255, 128,
        ];
        let png = encode_rgba_png(2, 2, &rgba);
        assert_eq!(&png[0..8], &[137, 80, 78, 71, 13, 10, 26, 10]);
        assert_eq!(&png[12..16], b"IHDR");
        assert_eq!(&png[png.len() - 8..png.len() - 4], b"IEND");
        let b64 = base64_encode(&png);
        assert!(b64.starts_with("iVBORw0KGgo"));
    }

    #[test]
    fn icon_key_is_case_insensitive_and_deterministic() {
        let a = build_icon_key("chrome.exe", "C:\\Program Files\\Google\\Chrome\\chrome.exe");
        let b = build_icon_key("chrome.exe", "c:\\program files\\google\\chrome\\chrome.exe");
        assert_eq!(a, b);
        assert!(a.starts_with("chrome.exe#"));
    }

    #[cfg(windows)]
    #[test]
    fn extracts_icon_from_windows_explorer() {
        let path = "C:\\Windows\\explorer.exe";
        if std::path::Path::new(path).exists() {
            let uri = extract_process_icon_data_uri(Some(path), 0, false);
            assert!(uri.is_some(), "Expected explorer.exe icon to be extracted");
            let data = uri.unwrap();
            assert!(data.starts_with("data:image/png;base64,iVBORw0KGgo"));
        }
    }
}
