use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::path::PathBuf;
use tracing::{info, warn};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WebhookRequest {
    #[serde(default = "default_method")]
    pub method: String,
    pub url: String,
    #[serde(default)]
    pub headers: HashMap<String, String>,
    #[serde(default)]
    pub body: Option<serde_json::Value>,
}

fn default_method() -> String {
    "POST".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AiConfig {
    #[serde(default = "default_ai_provider")]
    pub provider: String, // "ollama" | "openai" | "gemini"
    #[serde(default = "default_ai_endpoint")]
    pub endpoint: String,
    #[serde(default)]
    pub api_key: String,
    #[serde(default = "default_ai_model")]
    pub model: String,
}

fn default_ai_provider() -> String {
    "ollama".to_string()
}

fn default_ai_endpoint() -> String {
    "http://127.0.0.1:11434/api/generate".to_string()
}

fn default_ai_model() -> String {
    "llama3.2".to_string()
}

impl Default for AiConfig {
    fn default() -> Self {
        Self {
            provider: default_ai_provider(),
            endpoint: default_ai_endpoint(),
            api_key: String::new(),
            model: default_ai_model(),
        }
    }
}

pub struct WebAutomationPlugin;

impl WebAutomationPlugin {
    pub fn ai_config_path() -> PathBuf {
        let root = std::env::var_os("LOCALAPPDATA")
            .or_else(|| std::env::var_os("APPDATA"))
            .or_else(|| std::env::var_os("HOME"))
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("."));
        root.join("StreamDockPro").join("ai_config.json")
    }

    pub fn load_ai_config() -> AiConfig {
        let mut cfg = std::fs::read_to_string(Self::ai_config_path())
            .ok()
            .and_then(|s| serde_json::from_str::<AiConfig>(&s).ok())
            .unwrap_or_default();
        cfg.api_key = crate::utils::secure_storage::unprotect_secret(&cfg.api_key);
        cfg
    }

    pub fn save_ai_config(cfg: &AiConfig) -> Result<(), String> {
        let path = Self::ai_config_path();
        let mut protected = cfg.clone();
        protected.api_key = crate::utils::secure_storage::protect_secret(&cfg.api_key);
        let json = serde_json::to_string_pretty(&protected).map_err(|e| e.to_string())?;
        crate::utils::secure_storage::write_atomic(&path, &json).map_err(|e| e.to_string())
    }

    /// Parses optional browser prefix (`chrome|youtube.com`) and normalizes URL with `https://`.
    pub fn parse_browser_and_url(raw: &str) -> Result<(Option<String>, String), String> {
        let trimmed = raw.trim();
        if trimmed.is_empty() {
            return Err("URL vacía".to_string());
        }
        let (browser, url) = if let Some((b, u)) = trimmed.split_once('|') {
            let b_clean = b.trim().to_lowercase();
            let u_clean = u.trim();
            if !b_clean.is_empty()
                && !b_clean.contains('/')
                && !b_clean.contains(':')
                && !u_clean.is_empty()
            {
                (Some(b_clean), u_clean.to_string())
            } else {
                (None, trimmed.to_string())
            }
        } else {
            (None, trimmed.to_string())
        };

        let lower = url.to_ascii_lowercase();
        let normalized_url = if lower.starts_with("http://")
            || lower.starts_with("https://")
            || lower.starts_with("file://")
        {
            url
        } else {
            format!("https://{url}")
        };

        Ok((browser, normalized_url))
    }

    /// Opens a URL in the default browser or an explicitly requested browser:
    /// `https://twitch.tv`, `youtube.com`, or `chrome|https://twitch.tv`
    pub fn open_url(raw: &str) -> Result<(), String> {
        let (browser, normalized_url) = Self::parse_browser_and_url(raw)?;
        info!("Opening URL: {normalized_url} (browser={browser:?})");

        #[cfg(windows)]
        {
            use std::ffi::OsStr;
            use std::os::windows::ffi::OsStrExt;

            #[link(name = "shell32")]
            extern "system" {
                fn ShellExecuteW(
                    hwnd: *mut std::ffi::c_void,
                    lp_operation: *const u16,
                    lp_file: *const u16,
                    lp_parameters: *const u16,
                    lp_directory: *const u16,
                    n_show_cmd: i32,
                ) -> isize;
            }

            const SW_SHOWNORMAL: i32 = 1;
            let to_wide = |s: &str| -> Vec<u16> {
                OsStr::new(s).encode_wide().chain(std::iter::once(0)).collect()
            };

            let open_verb = to_wide("open");
            if let Some(b) = browser {
                let exe = match b.as_str() {
                    "chrome" => "chrome.exe",
                    "edge" => "msedge.exe",
                    "firefox" => "firefox.exe",
                    "brave" => "brave.exe",
                    "opera" => "opera.exe",
                    other => other,
                };
                let exe_w = to_wide(exe);
                let url_w = to_wide(&normalized_url);
                let res = unsafe {
                    ShellExecuteW(
                        std::ptr::null_mut(),
                        open_verb.as_ptr(),
                        exe_w.as_ptr(),
                        url_w.as_ptr(),
                        std::ptr::null(),
                        SW_SHOWNORMAL,
                    )
                };
                if res > 32 {
                    return Ok(());
                }
                warn!("ShellExecuteW con navegador '{exe}' devolvió código {res}; usando navegador predeterminado");
            }

            let url_w = to_wide(&normalized_url);
            let res = unsafe {
                ShellExecuteW(
                    std::ptr::null_mut(),
                    open_verb.as_ptr(),
                    url_w.as_ptr(),
                    std::ptr::null(),
                    std::ptr::null(),
                    SW_SHOWNORMAL,
                )
            };
            if res <= 32 {
                return Err(format!("No se pudo abrir la URL en el navegador (código {res})"));
            }
        }
        Ok(())
    }

    /// Sends an HTTP/HTTPS Webhook (Home Assistant, Streamer.bot, IFTTT, n8n, custom API).
    /// Supports JSON object OR pipe format: `POST|https://url|{"key":"val"}|Authorization:Bearer xxx`
    pub fn execute_webhook(raw: &str) -> Result<String, String> {
        let req = Self::parse_webhook(raw)?;
        info!("Executing HTTP webhook: {} {}", req.method, req.url);
        let body_str = req.body.map(|v| match v {
            serde_json::Value::String(s) => s,
            other => other.to_string(),
        });
        Self::http_request(&req.method, &req.url, &req.headers, body_str.as_deref())
    }

    pub fn parse_webhook(raw: &str) -> Result<WebhookRequest, String> {
        let trimmed = raw.trim();
        if trimmed.is_empty() {
            return Err("Webhook vacío".to_string());
        }
        if trimmed.starts_with('{') {
            return serde_json::from_str::<WebhookRequest>(trimmed)
                .map_err(|e| format!("JSON de webhook inválido: {e}"));
        }
        let parts: Vec<&str> = trimmed.split('|').collect();
        if parts.len() == 1 {
            return Ok(WebhookRequest {
                method: "POST".to_string(),
                url: parts[0].trim().to_string(),
                headers: HashMap::new(),
                body: None,
            });
        }
        let first_upper = parts[0].trim().to_uppercase();
        let (method, url_idx) = if matches!(
            first_upper.as_str(),
            "GET" | "POST" | "PUT" | "PATCH" | "DELETE"
        ) {
            (first_upper, 1usize)
        } else {
            ("POST".to_string(), 0usize)
        };
        let url = parts.get(url_idx).map(|s| s.trim()).unwrap_or("").to_string();
        if url.is_empty() {
            return Err("Falta la URL en el webhook".to_string());
        }
        let mut headers = HashMap::new();
        let mut body: Option<serde_json::Value> = None;
        for part in parts.iter().skip(url_idx + 1) {
            let p = part.trim();
            if p.is_empty() {
                continue;
            }
            if p.starts_with('{') || p.starts_with('[') {
                body = serde_json::from_str(p).ok().or_else(|| Some(serde_json::Value::String(p.to_string())));
                headers
                    .entry("Content-Type".to_string())
                    .or_insert_with(|| "application/json".to_string());
            } else if let Some((hk, hv)) = p.split_once(':') {
                if !hk.contains(' ') && !hk.starts_with("http") {
                    headers.insert(hk.trim().to_string(), hv.trim().to_string());
                } else {
                    body = Some(serde_json::Value::String(p.to_string()));
                }
            } else {
                body = Some(serde_json::Value::String(p.to_string()));
            }
        }
        Ok(WebhookRequest {
            method,
            url,
            headers,
            body,
        })
    }

    /// Inserts a text snippet instantly using the Windows clipboard + Ctrl+V (supports accents & emojis).
    /// Prefix `ENTER:` or suffix `\n` will also press Enter afterwards.
    pub fn send_text_snippet(raw: &str) -> Result<(), String> {
        let mut text = raw.to_string();
        let mut press_enter = false;
        if let Some(rest) = text.strip_prefix("SEND_ENTER:") {
            text = rest.to_string();
            press_enter = true;
        }
        if text.is_empty() {
            return Err("Texto rápido vacío".to_string());
        }
        info!("Sending text snippet ({} chars, enter={press_enter})", text.len());

        #[cfg(windows)]
        {
            win_clipboard::set_clipboard_text(&text)?;
            std::thread::sleep(std::time::Duration::from_millis(35));
            crate::plugins::win32_input::Win32InputPlugin::send_hotkey("CTRL+V")?;
            if press_enter {
                std::thread::sleep(std::time::Duration::from_millis(45));
                crate::plugins::win32_input::Win32InputPlugin::send_hotkey("ENTER")?;
            }
        }
        Ok(())
    }

    /// Quick AI Action: copies current selection (or reads clipboard), sends to configured AI provider
    /// (Ollama local / OpenAI / Gemini), and pastes the result back into the active window.
    pub fn execute_ai_prompt(raw: &str) -> Result<String, String> {
        let instruction = raw.trim();
        if instruction.is_empty() {
            return Err("Instrucción de IA vacía".to_string());
        }
        let cfg = Self::load_ai_config();

        #[cfg(windows)]
        let selected_text = {
            let _ = crate::plugins::win32_input::Win32InputPlugin::send_hotkey("CTRL+C");
            std::thread::sleep(std::time::Duration::from_millis(120));
            win_clipboard::get_clipboard_text().unwrap_or_default()
        };
        #[cfg(not(windows))]
        let selected_text = String::new();

        let full_prompt = if selected_text.trim().is_empty() {
            instruction.to_string()
        } else {
            format!("{instruction}\n\nTexto:\n{selected_text}")
        };

        let mut headers = HashMap::new();
        headers.insert("Content-Type".to_string(), "application/json".to_string());

        let (url, body_json) = match cfg.provider.to_lowercase().as_str() {
            "openai" => {
                if cfg.api_key.trim().is_empty() {
                    return Err("Falta api_key en ai_config.json para OpenAI".to_string());
                }
                headers.insert("Authorization".to_string(), format!("Bearer {}", cfg.api_key.trim()));
                let endpoint = if cfg.endpoint.trim().is_empty() {
                    "https://api.openai.com/v1/chat/completions".to_string()
                } else {
                    cfg.endpoint.clone()
                };
                let body = serde_json::json!({
                    "model": cfg.model,
                    "messages": [{"role": "user", "content": full_prompt}]
                });
                (endpoint, body.to_string())
            }
            "gemini" => {
                if cfg.api_key.trim().is_empty() {
                    return Err("Falta api_key en ai_config.json para Gemini".to_string());
                }
                let model = if cfg.model.trim().is_empty() { "gemini-2.0-flash" } else { cfg.model.trim() };
                let endpoint = format!(
                    "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={}",
                    cfg.api_key.trim()
                );
                let body = serde_json::json!({
                    "contents": [{"parts": [{"text": full_prompt}]}]
                });
                (endpoint, body.to_string())
            }
            _ => {
                // Ollama local (zero API key required)
                let endpoint = if cfg.endpoint.trim().is_empty() {
                    "http://127.0.0.1:11434/api/generate".to_string()
                } else {
                    cfg.endpoint.clone()
                };
                let body = serde_json::json!({
                    "model": cfg.model,
                    "prompt": full_prompt,
                    "stream": false
                });
                (endpoint, body.to_string())
            }
        };

        let resp_text = Self::http_request("POST", &url, &headers, Some(&body_json))?;
        let parsed: serde_json::Value = serde_json::from_str(&resp_text)
            .map_err(|e| format!("Respuesta IA no es JSON válido: {e}"))?;

        let answer = parsed
            .get("response")
            .and_then(|v| v.as_str())
            .or_else(|| parsed.pointer("/choices/0/message/content").and_then(|v| v.as_str()))
            .or_else(|| parsed.pointer("/candidates/0/content/parts/0/text").and_then(|v| v.as_str()))
            .unwrap_or("")
            .trim()
            .to_string();

        if answer.is_empty() {
            return Err("La IA devolvió una respuesta vacía".to_string());
        }

        #[cfg(windows)]
        {
            let _ = win_clipboard::set_clipboard_text(&answer);
            std::thread::sleep(std::time::Duration::from_millis(40));
            let _ = crate::plugins::win32_input::Win32InputPlugin::send_hotkey("CTRL+V");
        }
        Ok(answer)
    }

    pub fn http_request(
        method: &str,
        url: &str,
        headers: &HashMap<String, String>,
        body: Option<&str>,
    ) -> Result<String, String> {
        #[cfg(windows)]
        {
            win_http::send(method, url, headers, body)
        }
        #[cfg(not(windows))]
        {
            let _ = (method, url, headers, body);
            Ok(String::new())
        }
    }
}

#[cfg(windows)]
mod win_clipboard {
    use std::ffi::c_void;

    const CF_UNICODETEXT: u32 = 13;
    const GMEM_MOVEABLE: u32 = 0x0002;

    #[link(name = "user32")]
    extern "system" {
        fn OpenClipboard(hwnd_new_owner: isize) -> i32;
        fn CloseClipboard() -> i32;
        fn EmptyClipboard() -> i32;
        fn SetClipboardData(u_format: u32, h_mem: isize) -> isize;
        fn GetClipboardData(u_format: u32) -> isize;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn GlobalAlloc(u_flags: u32, dw_bytes: usize) -> isize;
        fn GlobalLock(h_mem: isize) -> *mut c_void;
        fn GlobalUnlock(h_mem: isize) -> i32;
    }

    pub fn set_clipboard_text(text: &str) -> Result<(), String> {
        let wide: Vec<u16> = text.encode_utf16().chain(std::iter::once(0)).collect();
        let bytes = wide.len() * 2;
        unsafe {
            if OpenClipboard(0) == 0 {
                return Err("No se pudo abrir el portapapeles de Windows".to_string());
            }
            EmptyClipboard();
            let hmem = GlobalAlloc(GMEM_MOVEABLE, bytes);
            if hmem == 0 {
                CloseClipboard();
                return Err("Error reservando memoria para portapapeles".to_string());
            }
            let ptr = GlobalLock(hmem) as *mut u16;
            if !ptr.is_null() {
                std::ptr::copy_nonoverlapping(wide.as_ptr(), ptr, wide.len());
                GlobalUnlock(hmem);
            }
            let res = SetClipboardData(CF_UNICODETEXT, hmem);
            CloseClipboard();
            if res == 0 {
                return Err("No se pudo escribir texto en el portapapeles".to_string());
            }
        }
        Ok(())
    }

    pub fn get_clipboard_text() -> Option<String> {
        unsafe {
            if OpenClipboard(0) == 0 {
                return None;
            }
            let hdata = GetClipboardData(CF_UNICODETEXT);
            if hdata == 0 {
                CloseClipboard();
                return None;
            }
            let ptr = GlobalLock(hdata) as *const u16;
            let result = if !ptr.is_null() {
                let mut len = 0usize;
                while *ptr.add(len) != 0 && len < 65_536 {
                    len += 1;
                }
                let slice = std::slice::from_raw_parts(ptr, len);
                Some(String::from_utf16_lossy(slice))
            } else {
                None
            };
            GlobalUnlock(hdata);
            CloseClipboard();
            result
        }
    }
}

#[cfg(windows)]
mod win_http {
    use super::*;
    use std::ffi::c_void;

    const WINHTTP_ACCESS_TYPE_DEFAULT_PROXY: u32 = 0;
    const WINHTTP_FLAG_SECURE: u32 = 0x0080_0000;
    const WINHTTP_ADDREQ_FLAG_ADD: u32 = 0x2000_0000;
    const WINHTTP_ADDREQ_FLAG_REPLACE: u32 = 0x8000_0000;
    const WINHTTP_QUERY_STATUS_CODE: u32 = 19;
    const WINHTTP_QUERY_FLAG_NUMBER: u32 = 0x2000_0000;

    #[link(name = "winhttp")]
    extern "system" {
        fn WinHttpOpen(
            psz_agent_w: *const u16,
            dw_access_type: u32,
            psz_proxy_w: *const u16,
            psz_proxy_bypass_w: *const u16,
            dw_flags: u32,
        ) -> *mut c_void;
        fn WinHttpSetTimeouts(
            h_internet: *mut c_void,
            n_resolve_timeout: i32,
            n_connect_timeout: i32,
            n_send_timeout: i32,
            n_receive_timeout: i32,
        ) -> i32;
        fn WinHttpConnect(
            h_session: *mut c_void,
            pswz_server_name: *const u16,
            n_server_port: u16,
            dw_reserved: u32,
        ) -> *mut c_void;
        fn WinHttpOpenRequest(
            h_connect: *mut c_void,
            pwsz_verb: *const u16,
            pwsz_object_name: *const u16,
            pwsz_version: *const u16,
            pwsz_referrer: *const u16,
            ppwsz_accept_types: *const *const u16,
            dw_flags: u32,
        ) -> *mut c_void;
        fn WinHttpAddRequestHeaders(
            h_request: *mut c_void,
            lpsz_headers: *const u16,
            dw_headers_length: u32,
            dw_modifiers: u32,
        ) -> i32;
        fn WinHttpSendRequest(
            h_request: *mut c_void,
            lpsz_headers: *const u16,
            dw_headers_length: u32,
            lp_optional: *const c_void,
            dw_optional_length: u32,
            dw_total_length: u32,
            dw_context: usize,
        ) -> i32;
        fn WinHttpReceiveResponse(h_request: *mut c_void, lp_reserved: *mut c_void) -> i32;
        fn WinHttpQueryHeaders(
            h_request: *mut c_void,
            dw_info_level: u32,
            pwsz_name: *const u16,
            lp_buffer: *mut c_void,
            lpdw_buffer_length: *mut u32,
            lpdw_index: *mut u32,
        ) -> i32;
        fn WinHttpQueryDataAvailable(h_request: *mut c_void, lpdw_number_of_bytes_available: *mut u32) -> i32;
        fn WinHttpReadData(
            h_request: *mut c_void,
            lp_buffer: *mut c_void,
            dw_number_of_bytes_to_read: u32,
            lpdw_number_of_bytes_read: *mut u32,
        ) -> i32;
        fn WinHttpCloseHandle(h_internet: *mut c_void) -> i32;
    }

    fn to_wide(s: &str) -> Vec<u16> {
        s.encode_utf16().chain(std::iter::once(0)).collect()
    }

    fn split_url(url: &str) -> Result<(bool, String, u16, String), String> {
        let (is_https, rest) = if let Some(r) = url.strip_prefix("https://") {
            (true, r)
        } else if let Some(r) = url.strip_prefix("http://") {
            (false, r)
        } else {
            return Err(format!("La URL debe empezar con http:// o https:// ({url})"));
        };

        let (host_port, path) = match rest.find('/') {
            Some(idx) => (&rest[..idx], &rest[idx..]),
            None => (rest, "/"),
        };

        let (host, port) = if let Some((h, p)) = host_port.rsplit_once(':') {
            if let Ok(port_num) = p.parse::<u16>() {
                (h.to_string(), port_num)
            } else {
                (host_port.to_string(), if is_https { 443 } else { 80 })
            }
        } else {
            (host_port.to_string(), if is_https { 443 } else { 80 })
        };

        if host.is_empty() {
            return Err("Host vacío en URL".to_string());
        }
        Ok((is_https, host, port, path.to_string()))
    }

    pub fn send(
        method: &str,
        url: &str,
        headers: &HashMap<String, String>,
        body: Option<&str>,
    ) -> Result<String, String> {
        let (is_https, host, port, path) = split_url(url)?;
        let agent = to_wide("StreamDockPro/3.0");
        let host_w = to_wide(&host);
        let method_w = to_wide(&method.to_uppercase());
        let path_w = to_wide(&path);

        unsafe {
            let h_session = WinHttpOpen(
                agent.as_ptr(),
                WINHTTP_ACCESS_TYPE_DEFAULT_PROXY,
                std::ptr::null(),
                std::ptr::null(),
                0,
            );
            if h_session.is_null() {
                return Err("WinHttpOpen falló".to_string());
            }
            let _ = WinHttpSetTimeouts(h_session, 5_000, 5_000, 10_000, 20_000);

            let h_connect = WinHttpConnect(h_session, host_w.as_ptr(), port, 0);
            if h_connect.is_null() {
                WinHttpCloseHandle(h_session);
                return Err(format!("No se pudo conectar con {host}:{port}"));
            }

            let flags = if is_https { WINHTTP_FLAG_SECURE } else { 0 };
            let h_request = WinHttpOpenRequest(
                h_connect,
                method_w.as_ptr(),
                path_w.as_ptr(),
                std::ptr::null(),
                std::ptr::null(),
                std::ptr::null(),
                flags,
            );
            if h_request.is_null() {
                WinHttpCloseHandle(h_connect);
                WinHttpCloseHandle(h_session);
                return Err("WinHttpOpenRequest falló".to_string());
            }

            for (k, v) in headers {
                let h_line = to_wide(&format!("{k}: {v}\r\n"));
                let _ = WinHttpAddRequestHeaders(
                    h_request,
                    h_line.as_ptr(),
                    (h_line.len() - 1) as u32,
                    WINHTTP_ADDREQ_FLAG_ADD | WINHTTP_ADDREQ_FLAG_REPLACE,
                );
            }

            let body_bytes = body.map(|b| b.as_bytes()).unwrap_or(&[]);
            let ok = WinHttpSendRequest(
                h_request,
                std::ptr::null(),
                0,
                if body_bytes.is_empty() {
                    std::ptr::null()
                } else {
                    body_bytes.as_ptr() as *const c_void
                },
                body_bytes.len() as u32,
                body_bytes.len() as u32,
                0,
            );
            if ok == 0 || WinHttpReceiveResponse(h_request, std::ptr::null_mut()) == 0 {
                WinHttpCloseHandle(h_request);
                WinHttpCloseHandle(h_connect);
                WinHttpCloseHandle(h_session);
                return Err(format!("Error enviando solicitud HTTP a {url}"));
            }

            let mut status_code: u32 = 0;
            let mut status_len: u32 = std::mem::size_of::<u32>() as u32;
            let _ = WinHttpQueryHeaders(
                h_request,
                WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                std::ptr::null(),
                &mut status_code as *mut u32 as *mut c_void,
                &mut status_len,
                std::ptr::null_mut(),
            );

            let mut response_bytes = Vec::new();
            loop {
                let mut avail: u32 = 0;
                if WinHttpQueryDataAvailable(h_request, &mut avail) == 0 || avail == 0 {
                    break;
                }
                let to_read = avail.min(65_536) as usize;
                let mut chunk = vec![0u8; to_read];
                let mut read_now: u32 = 0;
                if WinHttpReadData(
                    h_request,
                    chunk.as_mut_ptr() as *mut c_void,
                    to_read as u32,
                    &mut read_now,
                ) == 0
                    || read_now == 0
                {
                    break;
                }
                response_bytes.extend_from_slice(&chunk[..read_now as usize]);
                if response_bytes.len() > 512_000 {
                    break;
                }
            }

            WinHttpCloseHandle(h_request);
            WinHttpCloseHandle(h_connect);
            WinHttpCloseHandle(h_session);

            let text = String::from_utf8_lossy(&response_bytes).to_string();
            if status_code >= 400 {
                warn!("HTTP {status_code} from {url}: {text}");
                return Err(format!("HTTP {status_code}: {}", text.chars().take(160).collect::<String>()));
            }
            Ok(text)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_pipe_webhook_with_json_and_auth() {
        let req = WebAutomationPlugin::parse_webhook(
            r#"POST|http://homeassistant.local:8123/api/services/light/toggle|{"entity_id":"light.desk"}|Authorization:Bearer abc123"#,
        )
        .expect("valid webhook");
        assert_eq!(req.method, "POST");
        assert_eq!(req.url, "http://homeassistant.local:8123/api/services/light/toggle");
        assert_eq!(req.headers.get("Authorization").map(String::as_str), Some("Bearer abc123"));
        assert!(req.body.is_some());
    }

    #[test]
    fn parses_browser_and_normalizes_urls() {
        let (b1, u1) = WebAutomationPlugin::parse_browser_and_url("youtube.com/watch?v=abc&t=10").unwrap();
        assert_eq!(b1, None);
        assert_eq!(u1, "https://youtube.com/watch?v=abc&t=10");

        let (b2, u2) = WebAutomationPlugin::parse_browser_and_url("chrome|google.com").unwrap();
        assert_eq!(b2.as_deref(), Some("chrome"));
        assert_eq!(u2, "https://google.com");

        let (b3, u3) = WebAutomationPlugin::parse_browser_and_url("https://twitch.tv/streamdock").unwrap();
        assert_eq!(b3, None);
        assert_eq!(u3, "https://twitch.tv/streamdock");

        assert!(WebAutomationPlugin::parse_browser_and_url("   ").is_err());
    }
}
