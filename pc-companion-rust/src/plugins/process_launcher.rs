use std::path::Path;
use std::process::Command;
use tracing::info;
use crate::plugins::win32_input::Win32InputPlugin;

pub struct ProcessLauncherPlugin;

impl ProcessLauncherPlugin {
    pub fn launch(command_path: &str) -> Result<(), String> {
        let trimmed = command_path.trim();
        if Win32InputPlugin::is_window_action_command(trimmed) {
            return Win32InputPlugin::execute_window_action(trimmed);
        }
        Self::launch_raw(trimmed)
    }

    pub fn launch_raw(command_path: &str) -> Result<(), String> {
        let trimmed = command_path.trim().trim_matches('"');
        info!("Launching async process or shortcut: {trimmed}");

        // Apps UWP / MSIX / Microsoft Store arrastradas desde el Menú Inicio:
        // - shell:AppsFolder\<AUMID>
        // - AUMID crudo (p.ej. "Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft" o "{GUID}\app.exe")
        // Se lanzan vía explorer.exe directamente para evitar problemas de escape de cmd.exe con '!' o '&'.
        if let Some(shell_uri) = Self::normalize_shell_uri(trimmed) {
            info!("Launching Shell/AppsFolder URI via explorer.exe: {shell_uri}");
            Command::new("explorer.exe")
                .arg(shell_uri)
                .spawn()
                .map_err(|e| e.to_string())?;
            return Ok(());
        }

        let mut cmd = Command::new("cmd");
        cmd.args(["/C", "start", "", trimmed]);
        #[cfg(windows)]
        {
            use std::os::windows::process::CommandExt;
            const CREATE_NO_WINDOW: u32 = 0x08000000;
            cmd.creation_flags(CREATE_NO_WINDOW);
        }
        cmd.spawn().map_err(|e| e.to_string())?;

        Ok(())
    }

    pub fn is_shell_uri(command_path: &str) -> bool {
        command_path.trim().to_ascii_lowercase().starts_with("shell:")
    }

    /// Devuelve `Some("shell:...")` si el comando ya es un URI `shell:` o un AUMID crudo
    /// de Windows Store / MSIX / AppsFolder que no existe como archivo físico en disco.
    pub fn normalize_shell_uri(command_path: &str) -> Option<String> {
        let trimmed = command_path.trim().trim_matches('"');
        if trimmed.is_empty() {
            return None;
        }
        if Self::is_shell_uri(trimmed) {
            return Some(trimmed.to_string());
        }
        if Path::new(trimmed).exists() {
            return None;
        }
        let looks_like_aumid = (trimmed.contains('!')
            && !trimmed.contains('\\')
            && !trimmed.contains('/')
            && !trimmed.contains(' '))
            || (trimmed.starts_with('{') && trimmed.contains("}\\"));
        if looks_like_aumid {
            return Some(format!("shell:AppsFolder\\{trimmed}"));
        }
        None
    }
}

#[cfg(test)]
mod tests {
    use super::ProcessLauncherPlugin;

    #[test]
    fn detects_shell_apps_folder_uris_case_insensitively() {
        assert!(ProcessLauncherPlugin::is_shell_uri(
            "shell:AppsFolder\\Microsoft.WindowsCalculator_8wekyb3d8bbwe!App"
        ));
        assert!(ProcessLauncherPlugin::is_shell_uri("SHELL:AppsFolder\\SpotifyAB.SpotifyMusic!Spotify"));
        assert!(!ProcessLauncherPlugin::is_shell_uri("C:\\Windows\\notepad.exe"));
    }

    #[test]
    fn normalizes_bare_uwp_aumids_and_known_folder_ids_to_shell_apps_folder() {
        assert_eq!(
            ProcessLauncherPlugin::normalize_shell_uri("Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft").as_deref(),
            Some("shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft")
        );
        assert_eq!(
            ProcessLauncherPlugin::normalize_shell_uri("{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\\notepad.exe").as_deref(),
            Some("shell:AppsFolder\\{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\\notepad.exe")
        );
        assert_eq!(
            ProcessLauncherPlugin::normalize_shell_uri("notepad.exe"),
            None
        );
        assert_eq!(
            ProcessLauncherPlugin::normalize_shell_uri("C:\\Program Files\\App\\app.exe"),
            None
        );
    }
}
