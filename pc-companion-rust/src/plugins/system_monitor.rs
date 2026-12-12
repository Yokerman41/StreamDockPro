use serde::{Deserialize, Serialize};
use std::sync::{Mutex, OnceLock};
use std::time::Instant;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DiskMetric {
    pub mount: String,
    pub used_gb: f64,
    pub total_gb: f64,
    pub usage_percent: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SystemMetricsSnapshot {
    pub cpu_name: String,
    pub cpu_usage_percent: f32,
    pub cpu_temp_c: Option<f32>,
    pub cpu_temp_source: Option<String>,
    pub cpu_cores: u32,
    pub cpu_freq_mhz: u32,
    pub ram_used_mb: u64,
    pub ram_total_mb: u64,
    pub ram_usage_percent: f32,
    pub gpu_available: bool,
    pub gpu_name: Option<String>,
    pub gpu_usage_percent: Option<f32>,
    pub gpu_temp_c: Option<f32>,
    pub gpu_vram_used_mb: Option<u64>,
    pub gpu_vram_total_mb: Option<u64>,
    pub gpu_fan_percent: Option<u32>,
    pub gpu_power_watts: Option<f32>,
    pub gpu_clock_mhz: Option<u32>,
    pub net_download_kbps: f64,
    pub net_upload_kbps: f64,
    pub disks: Vec<DiskMetric>,
    pub uptime_seconds: u64,
    pub process_count: u32,
    pub timestamp_ms: u64,
}

#[derive(Default)]
struct MonitorRuntimeState {
    prev_idle: u64,
    prev_kernel: u64,
    prev_user: u64,
    has_cpu_sample: bool,
    prev_net_in: u64,
    prev_net_out: u64,
    prev_net_at: Option<Instant>,
}

static RUNTIME_STATE: OnceLock<Mutex<MonitorRuntimeState>> = OnceLock::new();

fn runtime_state() -> &'static Mutex<MonitorRuntimeState> {
    RUNTIME_STATE.get_or_init(|| Mutex::new(MonitorRuntimeState::default()))
}

pub struct SystemMonitorPlugin;

impl SystemMonitorPlugin {
    pub fn get_snapshot() -> SystemMetricsSnapshot {
        #[cfg(windows)]
        {
            win_impl::collect_snapshot()
        }
        #[cfg(not(windows))]
        {
            SystemMetricsSnapshot {
                cpu_name: "CPU".to_string(),
                cpu_usage_percent: 0.0,
                cpu_temp_c: None,
                cpu_temp_source: None,
                cpu_cores: 1,
                cpu_freq_mhz: 0,
                ram_used_mb: 0,
                ram_total_mb: 0,
                ram_usage_percent: 0.0,
                gpu_available: false,
                gpu_name: None,
                gpu_usage_percent: None,
                gpu_temp_c: None,
                gpu_vram_used_mb: None,
                gpu_vram_total_mb: None,
                gpu_fan_percent: None,
                gpu_power_watts: None,
                gpu_clock_mhz: None,
                net_download_kbps: 0.0,
                net_upload_kbps: 0.0,
                disks: Vec::new(),
                uptime_seconds: 0,
                process_count: 0,
                timestamp_ms: chrono::Utc::now().timestamp_millis() as u64,
            }
        }
    }
}

#[cfg(windows)]
mod win_impl {
    use super::{runtime_state, DiskMetric, SystemMetricsSnapshot};
    use std::ffi::{c_void, CStr, OsStr};
    use std::io::{Read, Write};
    use std::net::{SocketAddr, TcpStream};
    use std::os::windows::ffi::OsStrExt;
    use std::sync::OnceLock;
    use std::time::{Duration, Instant};

    #[repr(C)]
    #[derive(Clone, Copy, Default)]
    struct FileTime {
        dw_low_date_time: u32,
        dw_high_date_time: u32,
    }

    impl FileTime {
        fn as_u64(self) -> u64 {
            ((self.dw_high_date_time as u64) << 32) | (self.dw_low_date_time as u64)
        }
    }

    #[repr(C)]
    struct MemoryStatusEx {
        dw_length: u32,
        dw_memory_load: u32,
        ull_total_phys: u64,
        ull_avail_phys: u64,
        ull_total_page_file: u64,
        ull_avail_page_file: u64,
        ull_total_virtual: u64,
        ull_avail_virtual: u64,
        ull_avail_extended_virtual: u64,
    }

    #[repr(C)]
    struct SystemInfo {
        dw_oem_id: u32,
        dw_page_size: u32,
        lp_min_app_addr: *mut c_void,
        lp_max_app_addr: *mut c_void,
        dw_active_processor_mask: usize,
        dw_number_of_processors: u32,
        dw_processor_type: u32,
        dw_allocation_granularity: u32,
        w_processor_level: u16,
        w_processor_revision: u16,
    }

    #[repr(C)]
    #[allow(non_snake_case)]
    struct ProcessEntry32W {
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

    #[repr(C)]
    #[allow(non_snake_case)]
    struct MibIfRow {
        wszName: [u16; 256],
        dwIndex: u32,
        dwType: u32,
        dwMtu: u32,
        dwSpeed: u32,
        dwPhysAddrLen: u32,
        bPhysAddr: [u8; 8],
        dwAdminStatus: u32,
        dwOperStatus: u32,
        dwLastChange: u32,
        dwInOctets: u32,
        dwInUcastPkts: u32,
        dwInNUcastPkts: u32,
        dwInDiscards: u32,
        dwInErrors: u32,
        dwInUnknownProtos: u32,
        dwOutOctets: u32,
        dwOutUcastPkts: u32,
        dwOutNUcastPkts: u32,
        dwOutDiscards: u32,
        dwOutErrors: u32,
        dwOutQLen: u32,
        dwDescrLen: u32,
        bDescr: [u8; 256],
    }

    const DRIVE_FIXED: u32 = 3;
    const TH32CS_SNAPPROCESS: u32 = 0x00000002;
    const HKEY_LOCAL_MACHINE: isize = 0x80000002u32 as isize;
    const KEY_READ: u32 = 0x20019;
    const FILE_MAP_READ: u32 = 0x0004;

    #[link(name = "kernel32")]
    extern "system" {
        fn GetSystemTimes(
            idle_time: *mut FileTime,
            kernel_time: *mut FileTime,
            user_time: *mut FileTime,
        ) -> i32;
        fn GlobalMemoryStatusEx(lp_buffer: *mut MemoryStatusEx) -> i32;
        fn GetSystemInfo(lp_system_info: *mut SystemInfo);
        fn GetTickCount64() -> u64;
        fn GetLogicalDrives() -> u32;
        fn GetDriveTypeW(lp_root_path_name: *const u16) -> u32;
        fn GetDiskFreeSpaceExW(
            lp_directory_name: *const u16,
            lp_free_bytes_available_to_caller: *mut u64,
            lp_total_number_of_bytes: *mut u64,
            lp_total_number_of_free_bytes: *mut u64,
        ) -> i32;
        fn CreateToolhelp32Snapshot(dw_flags: u32, th32_process_id: u32) -> isize;
        fn Process32FirstW(h_snapshot: isize, lppe: *mut ProcessEntry32W) -> i32;
        fn Process32NextW(h_snapshot: isize, lppe: *mut ProcessEntry32W) -> i32;
        fn CloseHandle(h_object: isize) -> i32;
        fn LoadLibraryW(lp_lib_file_name: *const u16) -> isize;
        fn GetProcAddress(h_module: isize, lp_proc_name: *const u8) -> usize;
        fn OpenFileMappingW(
            dw_desired_access: u32,
            b_inherit_handle: i32,
            lp_name: *const u16,
        ) -> isize;
        fn MapViewOfFile(
            h_file_mapping_object: isize,
            dw_desired_access: u32,
            dw_file_offset_high: u32,
            dw_file_offset_low: u32,
            dw_number_of_bytes_to_map: usize,
        ) -> *const c_void;
        fn UnmapViewOfFile(lp_base_address: *const c_void) -> i32;
    }

    #[link(name = "advapi32")]
    extern "system" {
        fn RegOpenKeyExW(
            h_key: isize,
            lp_sub_key: *const u16,
            ul_options: u32,
            sam_desired: u32,
            phk_result: *mut isize,
        ) -> i32;
        fn RegQueryValueExW(
            h_key: isize,
            lp_value_name: *const u16,
            lp_reserved: *mut u32,
            lp_type: *mut u32,
            lp_data: *mut u8,
            lpcb_data: *mut u32,
        ) -> i32;
        fn RegCloseKey(h_key: isize) -> i32;
    }

    #[link(name = "iphlpapi")]
    extern "system" {
        fn GetIfTable(p_if_table: *mut u8, pdw_size: *mut u32, b_order: i32) -> u32;
    }

    fn to_wide(s: &str) -> Vec<u16> {
        OsStr::new(s).encode_wide().chain(std::iter::once(0)).collect()
    }

    fn read_registry_string(subkey: &str, value_name: &str) -> Option<String> {
        let subkey_w = to_wide(subkey);
        let value_w = to_wide(value_name);
        let mut hkey: isize = 0;
        let rc = unsafe {
            RegOpenKeyExW(
                HKEY_LOCAL_MACHINE,
                subkey_w.as_ptr(),
                0,
                KEY_READ,
                &mut hkey,
            )
        };
        if rc != 0 || hkey == 0 {
            return None;
        }
        let mut data_type: u32 = 0;
        let mut data_size: u32 = 0;
        let rc_size = unsafe {
            RegQueryValueExW(
                hkey,
                value_w.as_ptr(),
                std::ptr::null_mut(),
                &mut data_type,
                std::ptr::null_mut(),
                &mut data_size,
            )
        };
        if rc_size != 0 || data_size == 0 || data_size > 4096 {
            unsafe { RegCloseKey(hkey) };
            return None;
        }
        let mut buf = vec![0u8; data_size as usize];
        let rc_read = unsafe {
            RegQueryValueExW(
                hkey,
                value_w.as_ptr(),
                std::ptr::null_mut(),
                &mut data_type,
                buf.as_mut_ptr(),
                &mut data_size,
            )
        };
        unsafe { RegCloseKey(hkey) };
        if rc_read != 0 {
            return None;
        }
        let u16_slice: Vec<u16> = buf
            .chunks_exact(2)
            .map(|c| u16::from_le_bytes([c[0], c[1]]))
            .collect();
        let len = u16_slice.iter().position(|&c| c == 0).unwrap_or(u16_slice.len());
        let text = String::from_utf16_lossy(&u16_slice[..len]).trim().to_string();
        if text.is_empty() {
            None
        } else {
            Some(text)
        }
    }

    fn read_registry_dword(subkey: &str, value_name: &str) -> Option<u32> {
        let subkey_w = to_wide(subkey);
        let value_w = to_wide(value_name);
        let mut hkey: isize = 0;
        let rc = unsafe {
            RegOpenKeyExW(
                HKEY_LOCAL_MACHINE,
                subkey_w.as_ptr(),
                0,
                KEY_READ,
                &mut hkey,
            )
        };
        if rc != 0 || hkey == 0 {
            return None;
        }
        let mut data_type: u32 = 0;
        let mut val: u32 = 0;
        let mut data_size: u32 = 4;
        let rc_read = unsafe {
            RegQueryValueExW(
                hkey,
                value_w.as_ptr(),
                std::ptr::null_mut(),
                &mut data_type,
                (&mut val as *mut u32) as *mut u8,
                &mut data_size,
            )
        };
        unsafe { RegCloseKey(hkey) };
        if rc_read == 0 {
            Some(val)
        } else {
            None
        }
    }

    struct StaticCpuInfo {
        name: String,
        cores: u32,
        freq_mhz: u32,
    }

    fn get_static_cpu_info() -> &'static StaticCpuInfo {
        static INFO: OnceLock<StaticCpuInfo> = OnceLock::new();
        INFO.get_or_init(|| {
            let name = read_registry_string(
                r"HARDWARE\DESCRIPTION\System\CentralProcessor\0",
                "ProcessorNameString",
            )
            .unwrap_or_else(|| "Procesador Windows".to_string());
            let freq_mhz = read_registry_dword(
                r"HARDWARE\DESCRIPTION\System\CentralProcessor\0",
                "~MHz",
            )
            .unwrap_or(0);
            let mut si: SystemInfo = unsafe { std::mem::zeroed() };
            unsafe { GetSystemInfo(&mut si) };
            StaticCpuInfo {
                name,
                cores: si.dw_number_of_processors.max(1),
                freq_mhz,
            }
        })
    }

    fn get_fallback_gpu_name() -> Option<String> {
        static GPU_NAME: OnceLock<Option<String>> = OnceLock::new();
        GPU_NAME
            .get_or_init(|| {
                for idx in 0..4 {
                    let sub = format!(
                        r"SYSTEM\CurrentControlSet\Control\Class\{{4d36e968-e325-11ce-bfc1-08002be10318}}\{:04}",
                        idx
                    );
                    if let Some(name) = read_registry_string(&sub, "DriverDesc") {
                        let lower = name.to_lowercase();
                        if !lower.contains("microsoft basic") && !lower.contains("virtual") {
                            return Some(name);
                        }
                    }
                }
                None
            })
            .clone()
    }

    fn read_cpu_usage_percent() -> f32 {
        let mut idle = FileTime::default();
        let mut kernel = FileTime::default();
        let mut user = FileTime::default();
        if unsafe { GetSystemTimes(&mut idle, &mut kernel, &mut user) } == 0 {
            return 0.0;
        }
        let idle_u = idle.as_u64();
        let kernel_u = kernel.as_u64();
        let user_u = user.as_u64();

        let mut guard = match runtime_state().lock() {
            Ok(g) => g,
            Err(_) => return 0.0,
        };

        if !guard.has_cpu_sample {
            guard.prev_idle = idle_u;
            guard.prev_kernel = kernel_u;
            guard.prev_user = user_u;
            guard.has_cpu_sample = true;
            drop(guard);

            // Primera lectura: espera breve para devolver un porcentaje real inmediato
            std::thread::sleep(Duration::from_millis(80));
            let mut idle2 = FileTime::default();
            let mut kernel2 = FileTime::default();
            let mut user2 = FileTime::default();
            if unsafe { GetSystemTimes(&mut idle2, &mut kernel2, &mut user2) } == 0 {
                return 0.0;
            }
            let d_idle = idle2.as_u64().saturating_sub(idle_u);
            let d_kernel = kernel2.as_u64().saturating_sub(kernel_u);
            let d_user = user2.as_u64().saturating_sub(user_u);
            if let Ok(mut g2) = runtime_state().lock() {
                g2.prev_idle = idle2.as_u64();
                g2.prev_kernel = kernel2.as_u64();
                g2.prev_user = user2.as_u64();
            }
            let total = d_kernel.saturating_add(d_user);
            if total == 0 {
                return 0.0;
            }
            let busy = total.saturating_sub(d_idle);
            return ((busy as f64 / total as f64) * 100.0).clamp(0.0, 100.0) as f32;
        }

        let d_idle = idle_u.saturating_sub(guard.prev_idle);
        let d_kernel = kernel_u.saturating_sub(guard.prev_kernel);
        let d_user = user_u.saturating_sub(guard.prev_user);
        guard.prev_idle = idle_u;
        guard.prev_kernel = kernel_u;
        guard.prev_user = user_u;

        let total = d_kernel.saturating_add(d_user);
        if total == 0 {
            return 0.0;
        }
        let busy = total.saturating_sub(d_idle);
        ((busy as f64 / total as f64) * 100.0).clamp(0.0, 100.0) as f32
    }

    fn read_memory() -> (u64, u64, f32) {
        let mut status: MemoryStatusEx = unsafe { std::mem::zeroed() };
        status.dw_length = std::mem::size_of::<MemoryStatusEx>() as u32;
        if unsafe { GlobalMemoryStatusEx(&mut status) } == 0 {
            return (0, 0, 0.0);
        }
        let total_mb = status.ull_total_phys / (1024 * 1024);
        let avail_mb = status.ull_avail_phys / (1024 * 1024);
        let used_mb = total_mb.saturating_sub(avail_mb);
        let pct = if total_mb > 0 {
            ((used_mb as f64 / total_mb as f64) * 100.0) as f32
        } else {
            status.dw_memory_load as f32
        };
        (used_mb, total_mb, pct.clamp(0.0, 100.0))
    }

    fn read_disks() -> Vec<DiskMetric> {
        let mut disks = Vec::new();
        let mask = unsafe { GetLogicalDrives() };
        for i in 0..26u8 {
            if (mask & (1u32 << i)) == 0 {
                continue;
            }
            let letter = (b'A' + i) as char;
            let root = format!("{}:\\", letter);
            let root_w = to_wide(&root);
            let drive_type = unsafe { GetDriveTypeW(root_w.as_ptr()) };
            if drive_type != DRIVE_FIXED {
                continue;
            }
            let mut free_avail: u64 = 0;
            let mut total_bytes: u64 = 0;
            let mut total_free: u64 = 0;
            let ok = unsafe {
                GetDiskFreeSpaceExW(
                    root_w.as_ptr(),
                    &mut free_avail,
                    &mut total_bytes,
                    &mut total_free,
                )
            };
            if ok != 0 && total_bytes > 0 {
                let used_bytes = total_bytes.saturating_sub(total_free);
                let gb = 1024.0 * 1024.0 * 1024.0;
                let total_gb = (total_bytes as f64 / gb * 10.0).round() / 10.0;
                let used_gb = (used_bytes as f64 / gb * 10.0).round() / 10.0;
                let pct = ((used_bytes as f64 / total_bytes as f64) * 100.0).clamp(0.0, 100.0) as f32;
                disks.push(DiskMetric {
                    mount: format!("{}:", letter),
                    used_gb,
                    total_gb,
                    usage_percent: (pct * 10.0).round() / 10.0,
                });
            }
        }
        disks
    }

    fn read_process_count() -> u32 {
        let snapshot = unsafe { CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0) };
        if snapshot == -1 || snapshot == 0 {
            return 0;
        }
        let mut entry: ProcessEntry32W = unsafe { std::mem::zeroed() };
        entry.dwSize = std::mem::size_of::<ProcessEntry32W>() as u32;
        let mut count = 0u32;
        if unsafe { Process32FirstW(snapshot, &mut entry) } != 0 {
            count += 1;
            while unsafe { Process32NextW(snapshot, &mut entry) } != 0 {
                count += 1;
            }
        }
        unsafe { CloseHandle(snapshot) };
        count
    }

    fn read_network_totals() -> Option<(u64, u64)> {
        let mut size: u32 = 0;
        unsafe { GetIfTable(std::ptr::null_mut(), &mut size, 0) };
        if size < 4 || size > 4 * 1024 * 1024 {
            return None;
        }
        let mut buf = vec![0u8; size as usize + 64];
        let rc = unsafe { GetIfTable(buf.as_mut_ptr(), &mut size, 0) };
        if rc != 0 {
            return None;
        }
        let num_entries = u32::from_le_bytes([buf[0], buf[1], buf[2], buf[3]]) as usize;
        let row_size = std::mem::size_of::<MibIfRow>();
        let mut total_in: u64 = 0;
        let mut total_out: u64 = 0;

        for i in 0..num_entries {
            let offset = 4 + i * row_size;
            if offset + row_size > buf.len() {
                break;
            }
            let row = unsafe { &*(buf.as_ptr().add(offset) as *const MibIfRow) };
            // 6 = Ethernet, 71 = Wi-Fi (IEEE 802.11)
            let is_eth_or_wifi = row.dwType == 6 || row.dwType == 71;
            let is_connected = row.dwOperStatus >= 4;
            if !is_eth_or_wifi || !is_connected || row.dwPhysAddrLen != 6 {
                continue;
            }
            let desc_len = (row.dwDescrLen as usize).min(row.bDescr.len());
            let desc = String::from_utf8_lossy(&row.bDescr[..desc_len]).to_lowercase();
            if desc.contains("filter")
                || desc.contains("qos")
                || desc.contains("wfp")
                || desc.contains("virtual")
                || desc.contains("hyper-v")
                || desc.contains("loopback")
                || desc.contains("npcap")
            {
                continue;
            }
            total_in = total_in.saturating_add(row.dwInOctets as u64);
            total_out = total_out.saturating_add(row.dwOutOctets as u64);
        }
        Some((total_in, total_out))
    }

    fn read_network_kbps() -> (f64, f64) {
        let Some((cur_in, cur_out)) = read_network_totals() else {
            return (0.0, 0.0);
        };
        let now = Instant::now();
        let mut guard = match runtime_state().lock() {
            Ok(g) => g,
            Err(_) => return (0.0, 0.0),
        };
        let result = if let Some(prev_at) = guard.prev_net_at {
            let elapsed = now.duration_since(prev_at).as_secs_f64();
            if elapsed >= 0.05 && cur_in >= guard.prev_net_in && cur_out >= guard.prev_net_out {
                let dl = (cur_in - guard.prev_net_in) as f64 / 1024.0 / elapsed;
                let ul = (cur_out - guard.prev_net_out) as f64 / 1024.0 / elapsed;
                ((dl * 10.0).round() / 10.0, (ul * 10.0).round() / 10.0)
            } else {
                (0.0, 0.0)
            }
        } else {
            (0.0, 0.0)
        };
        guard.prev_net_in = cur_in;
        guard.prev_net_out = cur_out;
        guard.prev_net_at = Some(now);
        result
    }

    // ==================== NVIDIA NVML (Sin admin, driver oficial) ====================

    #[repr(C)]
    #[derive(Default)]
    struct NvmlUtilization {
        gpu: u32,
        memory: u32,
    }

    #[repr(C)]
    #[derive(Default)]
    struct NvmlMemory {
        total: u64,
        free: u64,
        used: u64,
    }

    struct NvmlApi {
        device: *mut c_void,
        gpu_name: String,
        get_temp: unsafe extern "C" fn(*mut c_void, u32, *mut u32) -> i32,
        get_util: Option<unsafe extern "C" fn(*mut c_void, *mut NvmlUtilization) -> i32>,
        get_mem: Option<unsafe extern "C" fn(*mut c_void, *mut NvmlMemory) -> i32>,
        get_fan: Option<unsafe extern "C" fn(*mut c_void, *mut u32) -> i32>,
        get_power: Option<unsafe extern "C" fn(*mut c_void, *mut u32) -> i32>,
        get_clock: Option<unsafe extern "C" fn(*mut c_void, u32, *mut u32) -> i32>,
    }

    // El handle de dispositivo NVML es seguro para consultas concurrentes (o serializado por lectura).
    unsafe impl Send for NvmlApi {}
    unsafe impl Sync for NvmlApi {}

    #[derive(Default)]
    struct GpuReading {
        available: bool,
        name: Option<String>,
        usage_percent: Option<f32>,
        temp_c: Option<f32>,
        vram_used_mb: Option<u64>,
        vram_total_mb: Option<u64>,
        fan_percent: Option<u32>,
        power_watts: Option<f32>,
        clock_mhz: Option<u32>,
    }

    fn get_nvml() -> Option<&'static NvmlApi> {
        static NVML: OnceLock<Option<NvmlApi>> = OnceLock::new();
        NVML.get_or_init(|| unsafe {
            let candidates = [
                "nvml.dll",
                r"C:\Windows\System32\nvml.dll",
                r"C:\Program Files\NVIDIA Corporation\NVSMI\nvml.dll",
            ];
            let mut module: isize = 0;
            for path in candidates {
                let w = to_wide(path);
                let h = LoadLibraryW(w.as_ptr());
                if h != 0 {
                    module = h;
                    break;
                }
            }
            if module == 0 {
                return None;
            }

            let init_ptr = GetProcAddress(module, b"nvmlInit_v2\0".as_ptr());
            let get_dev_ptr =
                GetProcAddress(module, b"nvmlDeviceGetHandleByIndex_v2\0".as_ptr());
            let get_name_ptr = GetProcAddress(module, b"nvmlDeviceGetName\0".as_ptr());
            let get_temp_ptr = GetProcAddress(module, b"nvmlDeviceGetTemperature\0".as_ptr());
            if init_ptr == 0 || get_dev_ptr == 0 || get_temp_ptr == 0 {
                return None;
            }

            let nvml_init: unsafe extern "C" fn() -> i32 = std::mem::transmute(init_ptr);
            if nvml_init() != 0 {
                return None;
            }

            let get_dev: unsafe extern "C" fn(u32, *mut *mut c_void) -> i32 =
                std::mem::transmute(get_dev_ptr);
            let mut device: *mut c_void = std::ptr::null_mut();
            if get_dev(0, &mut device) != 0 || device.is_null() {
                return None;
            }

            let mut gpu_name = "NVIDIA GPU".to_string();
            if get_name_ptr != 0 {
                let get_name: unsafe extern "C" fn(*mut c_void, *mut u8, u32) -> i32 =
                    std::mem::transmute(get_name_ptr);
                let mut name_buf = [0u8; 96];
                if get_name(device, name_buf.as_mut_ptr(), name_buf.len() as u32) == 0 {
                    if let Ok(cstr) = CStr::from_bytes_until_nul(&name_buf) {
                        if let Ok(s) = cstr.to_str() {
                            if !s.trim().is_empty() {
                                gpu_name = s.trim().to_string();
                            }
                        }
                    }
                }
            }

            let get_util_ptr =
                GetProcAddress(module, b"nvmlDeviceGetUtilizationRates\0".as_ptr());
            let get_mem_ptr = GetProcAddress(module, b"nvmlDeviceGetMemoryInfo\0".as_ptr());
            let get_fan_ptr = GetProcAddress(module, b"nvmlDeviceGetFanSpeed\0".as_ptr());
            let get_power_ptr = GetProcAddress(module, b"nvmlDeviceGetPowerUsage\0".as_ptr());
            let get_clock_ptr = GetProcAddress(module, b"nvmlDeviceGetClockInfo\0".as_ptr());

            Some(NvmlApi {
                device,
                gpu_name,
                get_temp: std::mem::transmute(get_temp_ptr),
                get_util: if get_util_ptr == 0 {
                    None
                } else {
                    Some(std::mem::transmute(get_util_ptr))
                },
                get_mem: if get_mem_ptr == 0 {
                    None
                } else {
                    Some(std::mem::transmute(get_mem_ptr))
                },
                get_fan: if get_fan_ptr == 0 {
                    None
                } else {
                    Some(std::mem::transmute(get_fan_ptr))
                },
                get_power: if get_power_ptr == 0 {
                    None
                } else {
                    Some(std::mem::transmute(get_power_ptr))
                },
                get_clock: if get_clock_ptr == 0 {
                    None
                } else {
                    Some(std::mem::transmute(get_clock_ptr))
                },
            })
        })
        .as_ref()
    }

    fn read_nvml_gpu() -> GpuReading {
        let Some(nvml) = get_nvml() else {
            return GpuReading {
                available: false,
                name: get_fallback_gpu_name(),
                ..Default::default()
            };
        };

        let mut reading = GpuReading {
            available: true,
            name: Some(nvml.gpu_name.clone()),
            ..Default::default()
        };

        unsafe {
            let mut temp: u32 = 0;
            if (nvml.get_temp)(nvml.device, 0, &mut temp) == 0 {
                reading.temp_c = Some(temp as f32);
            }
            if let Some(f) = nvml.get_util {
                let mut util = NvmlUtilization::default();
                if f(nvml.device, &mut util) == 0 {
                    reading.usage_percent = Some(util.gpu as f32);
                }
            }
            if let Some(f) = nvml.get_mem {
                let mut mem = NvmlMemory::default();
                if f(nvml.device, &mut mem) == 0 {
                    reading.vram_used_mb = Some(mem.used / (1024 * 1024));
                    reading.vram_total_mb = Some(mem.total / (1024 * 1024));
                }
            }
            if let Some(f) = nvml.get_fan {
                let mut fan: u32 = 0;
                if f(nvml.device, &mut fan) == 0 {
                    reading.fan_percent = Some(fan);
                }
            }
            if let Some(f) = nvml.get_power {
                let mut power_mw: u32 = 0;
                if f(nvml.device, &mut power_mw) == 0 {
                    reading.power_watts = Some(((power_mw as f32 / 1000.0) * 10.0).round() / 10.0);
                }
            }
            if let Some(f) = nvml.get_clock {
                let mut clock_mhz: u32 = 0;
                if f(nvml.device, 0, &mut clock_mhz) == 0 {
                    reading.clock_mhz = Some(clock_mhz);
                }
            }
        }

        reading
    }

    // ==================== SENSORES TÉRMICOS CPU (HWiNFO64 / LibreHardwareMonitor) ====================

    #[repr(C, packed)]
    struct HwinfoHeader {
        dw_signature: u32,
        dw_version: u32,
        dw_revision: u32,
        poll_time: i64,
        dw_offset_of_sensor_section: u32,
        dw_size_of_sensor_element: u32,
        dw_num_sensor_elements: u32,
        dw_offset_of_reading_section: u32,
        dw_size_of_reading_element: u32,
        dw_num_reading_elements: u32,
    }

    /// Lee la temperatura del CPU desde HWiNFO64 Shared Memory (`Global\HWiNFO_SENS_SM2`) si está abierto.
    fn read_hwinfo_cpu_temp() -> Option<(f32, String)> {
        let name_w = to_wide(r"Global\HWiNFO_SENS_SM2");
        let handle = unsafe { OpenFileMappingW(FILE_MAP_READ, 0, name_w.as_ptr()) };
        if handle == 0 {
            return None;
        }
        let view = unsafe { MapViewOfFile(handle, FILE_MAP_READ, 0, 0, 0) };
        if view.is_null() {
            unsafe { CloseHandle(handle) };
            return None;
        }

        let result = (|| {
            let hdr = unsafe { &*(view as *const HwinfoHeader) };
            let sig = hdr.dw_signature;
            if sig != 0x53695748 {
                // "HWiS"
                return None;
            }
            let base_offset = hdr.dw_offset_of_reading_section as usize;
            let elem_size = hdr.dw_size_of_reading_element as usize;
            let count = (hdr.dw_num_reading_elements as usize).min(2048);
            if elem_size < 312 {
                return None;
            }

            let mut best: Option<(u8, f32)> = None;
            for i in 0..count {
                let ptr = unsafe { (view as *const u8).add(base_offset + i * elem_size) };
                let reading_type = unsafe { *(ptr as *const u32) };
                // SENSOR_TYPE_TEMP = 1
                if reading_type != 1 {
                    continue;
                }
                // Layout HWiNFO_SENSORS_READING_ELEMENT:
                // 0: u32 tReading, 4: u32 dwSensorIndex, 8: u32 dwReadingID
                // 12: [u8; 128] szLabelOrig, 140: [u8; 128] szLabelUser, 268: [u8; 16] szUnit
                // 284: f64 Value
                let label_bytes = unsafe { std::slice::from_raw_parts(ptr.add(12), 128) };
                let nul = label_bytes.iter().position(|&b| b == 0).unwrap_or(128);
                let label = String::from_utf8_lossy(&label_bytes[..nul]).to_lowercase();
                let value = unsafe { std::ptr::read_unaligned(ptr.add(284) as *const f64) };
                if !(5.0..=125.0).contains(&value) {
                    continue;
                }
                let prio = if label.contains("cpu (tctl/tdie)") || label.contains("cpu package") {
                    3
                } else if label.contains("core max") || label.contains("cpu die") || label == "cpu" {
                    2
                } else if label.contains("cpu") && !label.contains("gpu") {
                    1
                } else {
                    0
                };
                if prio > 0 {
                    if best.map(|(p, _)| prio > p).unwrap_or(true) {
                        best = Some((prio, (value as f32 * 10.0).round() / 10.0));
                    }
                }
            }
            best.map(|(_, temp)| (temp, "HWiNFO64".to_string()))
        })();

        unsafe {
            UnmapViewOfFile(view);
            CloseHandle(handle);
        }
        result
    }

    /// Intenta leer sensores de LibreHardwareMonitor / OpenHardwareMonitor Web Server en 127.0.0.1:8085.
    fn read_lhm_http_sensors() -> Option<(Option<f32>, Option<f32>)> {
        let addr: SocketAddr = "127.0.0.1:8085".parse().ok()?;
        let mut stream = TcpStream::connect_timeout(&addr, Duration::from_millis(45)).ok()?;
        let _ = stream.set_read_timeout(Some(Duration::from_millis(90)));
        let _ = stream.set_write_timeout(Some(Duration::from_millis(50)));
        stream
            .write_all(b"GET /data.json HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
            .ok()?;
        let mut resp = Vec::with_capacity(64 * 1024);
        let _ = stream.read_to_end(&mut resp);
        let body_start = resp.windows(4).position(|w| w == b"\r\n\r\n")? + 4;
        let json: serde_json::Value = serde_json::from_slice(&resp[body_start..]).ok()?;

        let mut cpu_temp: Option<f32> = None;
        let mut gpu_temp: Option<f32> = None;
        walk_lhm_tree(&json, false, false, &mut cpu_temp, &mut gpu_temp);
        Some((cpu_temp, gpu_temp))
    }

    fn parse_temp_str(raw: &str) -> Option<f32> {
        let cleaned = raw
            .replace(',', ".")
            .chars()
            .take_while(|c| c.is_ascii_digit() || *c == '.' || *c == '-')
            .collect::<String>();
        let v: f32 = cleaned.parse().ok()?;
        if (5.0..=125.0).contains(&v) {
            Some((v * 10.0).round() / 10.0)
        } else {
            None
        }
    }

    fn walk_lhm_tree(
        node: &serde_json::Value,
        in_cpu: bool,
        in_gpu: bool,
        cpu_temp: &mut Option<f32>,
        gpu_temp: &mut Option<f32>,
    ) {
        let text = node["Text"].as_str().unwrap_or_default();
        let lower = text.to_lowercase();
        let img = node["ImageURL"].as_str().unwrap_or_default().to_lowercase();
        let now_cpu = in_cpu || img.contains("cpu.png") || lower.contains("intel core") || lower.contains("amd ryzen");
        let now_gpu = in_gpu || img.contains("nvidia") || img.contains("ati") || img.contains("amd") && lower.contains("radeon") || lower.contains("geforce");

        if let Some(val) = node["Value"].as_str() {
            if val.contains("°C") || val.contains(" C") {
                if let Some(t) = parse_temp_str(val) {
                    if now_cpu
                        && cpu_temp.is_none()
                        && (lower.contains("package")
                            || lower.contains("tctl")
                            || lower.contains("tdie")
                            || lower.contains("core max")
                            || lower.contains("core average"))
                    {
                        *cpu_temp = Some(t);
                    } else if now_gpu
                        && gpu_temp.is_none()
                        && (lower.contains("gpu core") || lower.contains("temperature"))
                    {
                        *gpu_temp = Some(t);
                    }
                }
            }
        }

        if let Some(children) = node["Children"].as_array() {
            for child in children {
                walk_lhm_tree(child, now_cpu, now_gpu, cpu_temp, gpu_temp);
            }
        }
    }

    pub fn collect_snapshot() -> SystemMetricsSnapshot {
        let cpu_info = get_static_cpu_info();
        let cpu_usage = (read_cpu_usage_percent() * 10.0).round() / 10.0;
        let (ram_used_mb, ram_total_mb, ram_pct) = read_memory();
        let (net_dl, net_ul) = read_network_kbps();
        let disks = read_disks();
        let uptime_seconds = unsafe { GetTickCount64() } / 1000;
        let process_count = read_process_count();

        let mut gpu = read_nvml_gpu();
        let mut cpu_temp_c: Option<f32> = None;
        let mut cpu_temp_source: Option<String> = None;

        if let Some((temp, src)) = read_hwinfo_cpu_temp() {
            cpu_temp_c = Some(temp);
            cpu_temp_source = Some(src);
        } else if let Some((lhm_cpu, lhm_gpu)) = read_lhm_http_sensors() {
            if let Some(t) = lhm_cpu {
                cpu_temp_c = Some(t);
                cpu_temp_source = Some("LibreHardwareMonitor".to_string());
            }
            if gpu.temp_c.is_none() {
                if let Some(gt) = lhm_gpu {
                    gpu.temp_c = Some(gt);
                    gpu.available = true;
                }
            }
        }

        SystemMetricsSnapshot {
            cpu_name: cpu_info.name.clone(),
            cpu_usage_percent: cpu_usage,
            cpu_temp_c,
            cpu_temp_source,
            cpu_cores: cpu_info.cores,
            cpu_freq_mhz: cpu_info.freq_mhz,
            ram_used_mb,
            ram_total_mb,
            ram_usage_percent: (ram_pct * 10.0).round() / 10.0,
            gpu_available: gpu.available,
            gpu_name: gpu.name,
            gpu_usage_percent: gpu.usage_percent,
            gpu_temp_c: gpu.temp_c,
            gpu_vram_used_mb: gpu.vram_used_mb,
            gpu_vram_total_mb: gpu.vram_total_mb,
            gpu_fan_percent: gpu.fan_percent,
            gpu_power_watts: gpu.power_watts,
            gpu_clock_mhz: gpu.clock_mhz,
            net_download_kbps: net_dl,
            net_upload_kbps: net_ul,
            disks,
            uptime_seconds,
            process_count,
            timestamp_ms: chrono::Utc::now().timestamp_millis() as u64,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn snapshot_collects_real_host_metrics() {
        let snap = SystemMonitorPlugin::get_snapshot();
        assert!(snap.cpu_cores >= 1);
        assert!(snap.ram_total_mb > 0);
        assert!((0.0..=100.0).contains(&snap.cpu_usage_percent));
        assert!((0.0..=100.0).contains(&snap.ram_usage_percent));
        assert!(snap.uptime_seconds > 0);
        assert!(!snap.disks.is_empty());
        println!(
            "CPU: {} ({} cores) {:.1}% temp={:?} | RAM: {}/{}MB ({:.1}%) | GPU: {:?} temp={:?} util={:?}% vram={:?}/{:?}MB fan={:?}% power={:?}W | Disks: {}",
            snap.cpu_name,
            snap.cpu_cores,
            snap.cpu_usage_percent,
            snap.cpu_temp_c,
            snap.ram_used_mb,
            snap.ram_total_mb,
            snap.ram_usage_percent,
            snap.gpu_name,
            snap.gpu_temp_c,
            snap.gpu_usage_percent,
            snap.gpu_vram_used_mb,
            snap.gpu_vram_total_mb,
            snap.gpu_fan_percent,
            snap.gpu_power_watts,
            snap.disks.len()
        );
    }
}
