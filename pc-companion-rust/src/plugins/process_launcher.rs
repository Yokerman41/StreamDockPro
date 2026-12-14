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
        let trimmed = command_path.trim();
        info!("Launching async process or shortcut: {trimmed}");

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
}
