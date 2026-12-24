use std::fs;
use std::path::Path;

const DPAPI_PREFIX: &str = "dpapi:";

/// Escribe un archivo de forma atómica usando un temporal único (PID + UUID) y reemplazo atómico
/// en Windows (`MoveFileExW` con `MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH`),
/// eliminando la ventana de pérdida de datos de `remove_file` + `rename`.
pub fn write_atomic(path: &Path, content: &str) -> std::io::Result<()> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }

    let file_name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("config.json");
    let unique_tmp = path.with_file_name(format!(
        "{file_name}.{}.{}.tmp",
        std::process::id(),
        uuid::Uuid::new_v4().simple()
    ));

    fs::write(&unique_tmp, content)?;

    #[cfg(windows)]
    {
        if let Err(err) = win_replace_file(&unique_tmp, path) {
            let _ = fs::remove_file(&unique_tmp);
            return Err(err);
        }
        Ok(())
    }

    #[cfg(not(windows))]
    {
        if let Err(err) = fs::rename(&unique_tmp, path) {
            let _ = fs::remove_file(&unique_tmp);
            return Err(err);
        }
        Ok(())
    }
}

/// Cifra un secreto (API key, token, contraseña, PIN) usando Windows DPAPI vinculado
/// a la cuenta de usuario actual. Si ya viene cifrado o está vacío, lo conserva intacto.
pub fn protect_secret(plain: &str) -> String {
    let trimmed = plain.trim();
    if trimmed.is_empty() || trimmed.starts_with(DPAPI_PREFIX) {
        return trimmed.to_string();
    }
    #[cfg(windows)]
    {
        if let Some(encrypted) = dpapi_protect(trimmed.as_bytes()) {
            return format!("{DPAPI_PREFIX}{}", base64_encode(&encrypted));
        }
    }
    trimmed.to_string()
}

/// Descifra un secreto previamente cifrado con `protect_secret`.
/// Si el valor está en texto plano (archivos legacy), lo devuelve sin modificar para 100% retrocompatibilidad.
pub fn unprotect_secret(stored: &str) -> String {
    let trimmed = stored.trim();
    let Some(b64) = trimmed.strip_prefix(DPAPI_PREFIX) else {
        return trimmed.to_string();
    };
    #[cfg(windows)]
    {
        if let Some(raw) = base64_decode(b64) {
            if let Some(plain_bytes) = dpapi_unprotect(&raw) {
                if let Ok(text) = String::from_utf8(plain_bytes) {
                    return text;
                }
            }
        }
    }
    String::new()
}

pub fn protect_opt_secret(opt: Option<&str>) -> Option<String> {
    opt.map(str::trim)
        .filter(|s| !s.is_empty())
        .map(protect_secret)
}

pub fn unprotect_opt_secret(opt: Option<String>) -> Option<String> {
    opt.map(|s| unprotect_secret(&s))
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
}

#[cfg(windows)]
fn win_replace_file(src: &Path, dst: &Path) -> std::io::Result<()> {
    use std::os::windows::ffi::OsStrExt;

    const MOVEFILE_REPLACE_EXISTING: u32 = 0x1;
    const MOVEFILE_WRITE_THROUGH: u32 = 0x8;

    #[link(name = "kernel32")]
    extern "system" {
        fn MoveFileExW(
            lp_existing_file_name: *const u16,
            lp_new_file_name: *const u16,
            dw_flags: u32,
        ) -> i32;
    }

    let src_w: Vec<u16> = src
        .as_os_str()
        .encode_wide()
        .chain(std::iter::once(0))
        .collect();
    let dst_w: Vec<u16> = dst
        .as_os_str()
        .encode_wide()
        .chain(std::iter::once(0))
        .collect();

    let ok = unsafe {
        MoveFileExW(
            src_w.as_ptr(),
            dst_w.as_ptr(),
            MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH,
        )
    };
    if ok != 0 {
        Ok(())
    } else {
        Err(std::io::Error::last_os_error())
    }
}

#[cfg(windows)]
fn dpapi_protect(data: &[u8]) -> Option<Vec<u8>> {
    use std::ffi::c_void;

    #[repr(C)]
    struct DataBlob {
        cb_data: u32,
        pb_data: *mut u8,
    }

    const CRYPTPROTECT_UI_FORBIDDEN: u32 = 0x1;

    #[link(name = "crypt32")]
    extern "system" {
        fn CryptProtectData(
            p_data_in: *const DataBlob,
            sz_data_descr: *const u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *const c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn LocalFree(h_mem: *mut c_void) -> *mut c_void;
    }

    let mut input = data.to_vec();
    let in_blob = DataBlob {
        cb_data: input.len() as u32,
        pb_data: input.as_mut_ptr(),
    };
    let mut out_blob = DataBlob {
        cb_data: 0,
        pb_data: std::ptr::null_mut(),
    };

    let ok = unsafe {
        CryptProtectData(
            &in_blob,
            std::ptr::null(),
            std::ptr::null(),
            std::ptr::null_mut(),
            std::ptr::null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut out_blob,
        )
    };
    if ok == 0 || out_blob.pb_data.is_null() {
        return None;
    }

    let result = unsafe {
        let slice = std::slice::from_raw_parts(out_blob.pb_data, out_blob.cb_data as usize);
        let vec = slice.to_vec();
        LocalFree(out_blob.pb_data as *mut c_void);
        vec
    };
    Some(result)
}

#[cfg(windows)]
fn dpapi_unprotect(data: &[u8]) -> Option<Vec<u8>> {
    use std::ffi::c_void;

    #[repr(C)]
    struct DataBlob {
        cb_data: u32,
        pb_data: *mut u8,
    }

    const CRYPTPROTECT_UI_FORBIDDEN: u32 = 0x1;

    #[link(name = "crypt32")]
    extern "system" {
        fn CryptUnprotectData(
            p_data_in: *const DataBlob,
            ppsz_data_descr: *mut *mut u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *const c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn LocalFree(h_mem: *mut c_void) -> *mut c_void;
    }

    let mut input = data.to_vec();
    let in_blob = DataBlob {
        cb_data: input.len() as u32,
        pb_data: input.as_mut_ptr(),
    };
    let mut out_blob = DataBlob {
        cb_data: 0,
        pb_data: std::ptr::null_mut(),
    };

    let ok = unsafe {
        CryptUnprotectData(
            &in_blob,
            std::ptr::null_mut(),
            std::ptr::null(),
            std::ptr::null_mut(),
            std::ptr::null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut out_blob,
        )
    };
    if ok == 0 || out_blob.pb_data.is_null() {
        return None;
    }

    let result = unsafe {
        let slice = std::slice::from_raw_parts(out_blob.pb_data, out_blob.cb_data as usize);
        let vec = slice.to_vec();
        LocalFree(out_blob.pb_data as *mut c_void);
        vec
    };
    Some(result)
}

const B64_TABLE: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

pub fn base64_encode(input: &[u8]) -> String {
    let mut out = String::with_capacity(input.len().div_ceil(3) * 4);
    for chunk in input.chunks(3) {
        let b0 = chunk[0] as u32;
        let b1 = if chunk.len() > 1 { chunk[1] as u32 } else { 0 };
        let b2 = if chunk.len() > 2 { chunk[2] as u32 } else { 0 };
        let triple = (b0 << 16) | (b1 << 8) | b2;
        out.push(B64_TABLE[((triple >> 18) & 0x3F) as usize] as char);
        out.push(B64_TABLE[((triple >> 12) & 0x3F) as usize] as char);
        if chunk.len() > 1 {
            out.push(B64_TABLE[((triple >> 6) & 0x3F) as usize] as char);
        } else {
            out.push('=');
        }
        if chunk.len() > 2 {
            out.push(B64_TABLE[(triple & 0x3F) as usize] as char);
        } else {
            out.push('=');
        }
    }
    out
}

pub fn base64_decode(input: &str) -> Option<Vec<u8>> {
    let bytes: Vec<u8> = input
        .bytes()
        .filter(|b| !b.is_ascii_whitespace())
        .collect();
    if !bytes.len().is_multiple_of(4) {
        return None;
    }
    let val = |c: u8| -> Option<u32> {
        match c {
            b'A'..=b'Z' => Some((c - b'A') as u32),
            b'a'..=b'z' => Some((c - b'a' + 26) as u32),
            b'0'..=b'9' => Some((c - b'0' + 52) as u32),
            b'+' => Some(62),
            b'/' => Some(63),
            _ => None,
        }
    };
    let mut out = Vec::with_capacity((bytes.len() / 4) * 3);
    for chunk in bytes.chunks(4) {
        let c0 = val(chunk[0])?;
        let c1 = val(chunk[1])?;
        let pad2 = chunk[2] == b'=';
        let pad3 = chunk[3] == b'=';
        let c2 = if pad2 { 0 } else { val(chunk[2])? };
        let c3 = if pad3 { 0 } else { val(chunk[3])? };
        let triple = (c0 << 18) | (c1 << 12) | (c2 << 6) | c3;
        out.push(((triple >> 16) & 0xFF) as u8);
        if !pad2 {
            out.push(((triple >> 8) & 0xFF) as u8);
        }
        if !pad3 {
            out.push((triple & 0xFF) as u8);
        }
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dpapi_roundtrip_and_legacy_plaintext() {
        assert_eq!(unprotect_secret("legacy-plain-123"), "legacy-plain-123");
        let protected = protect_secret("my-super-secret-token");
        #[cfg(windows)]
        assert!(protected.starts_with("dpapi:"));
        assert_eq!(unprotect_secret(&protected), "my-super-secret-token");
        // Idempotent when already protected
        assert_eq!(protect_secret(&protected), protected);
    }

    #[test]
    fn atomic_write_overwrites_safely() {
        let tmp = std::env::temp_dir().join(format!("sd_atomic_{}.json", uuid::Uuid::new_v4()));
        write_atomic(&tmp, "{\"v\":1}").expect("first write");
        assert_eq!(fs::read_to_string(&tmp).unwrap(), "{\"v\":1}");
        write_atomic(&tmp, "{\"v\":2}").expect("second write");
        assert_eq!(fs::read_to_string(&tmp).unwrap(), "{\"v\":2}");
        let _ = fs::remove_file(&tmp);
    }
}
