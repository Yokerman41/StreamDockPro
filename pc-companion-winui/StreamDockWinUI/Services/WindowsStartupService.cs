using System;
using System.Diagnostics;
using System.IO;
using Microsoft.Win32;

namespace StreamDockWinUI.Services
{
    /// <summary>
    /// Gestiona el inicio automático de Stream Dock Pro con Windows mediante
    /// HKCU\Software\Microsoft\Windows\CurrentVersion\Run (sin requerir permisos de administrador).
    /// </summary>
    public static class WindowsStartupService
    {
        private const string RunRegistryPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
        private const string AppRegistryValueName = "StreamDockPro";
        public const string MinimizedArgument = "--minimized";

        public static bool IsAutoStartEnabled()
        {
            try
            {
                using var key = Registry.CurrentUser.OpenSubKey(RunRegistryPath, writable: false);
                var existing = key?.GetValue(AppRegistryValueName) as string;
                return !string.IsNullOrWhiteSpace(existing);
            }
            catch
            {
                return false;
            }
        }

        public static (bool Success, string Message) SetAutoStart(bool enable)
        {
            try
            {
                using var key = Registry.CurrentUser.OpenSubKey(RunRegistryPath, writable: true)
                    ?? Registry.CurrentUser.CreateSubKey(RunRegistryPath, writable: true);

                if (key == null)
                {
                    return (false, LocalizationService.Get("Str_StartupError", "Could not update Windows auto-start setting."));
                }

                if (enable)
                {
                    var exePath = GetCurrentExecutablePath();
                    if (string.IsNullOrWhiteSpace(exePath))
                    {
                        return (false, LocalizationService.Get("Str_StartupError", "Could not update Windows auto-start setting."));
                    }

                    key.SetValue(AppRegistryValueName, BuildStartupCommand(exePath), RegistryValueKind.String);
                    return (true, LocalizationService.Get("Str_StartupEnabled", "Auto-start with Windows enabled."));
                }
                else
                {
                    if (key.GetValue(AppRegistryValueName) != null)
                    {
                        key.DeleteValue(AppRegistryValueName, throwOnMissingValue: false);
                    }
                    return (true, LocalizationService.Get("Str_StartupDisabled", "Auto-start with Windows disabled."));
                }
            }
            catch (Exception ex)
            {
                return (false, $"{LocalizationService.Get("Str_StartupError", "Error")}: {ex.Message}");
            }
        }

        /// <summary>
        /// Si el usuario ya tenía activado el inicio automático y movió/actualizó el ejecutable,
        /// mantiene la ruta del Registro apuntando al binario actual.
        /// </summary>
        public static void RefreshAutoStartPathIfEnabled()
        {
            try
            {
                if (!IsAutoStartEnabled()) return;

                var exePath = GetCurrentExecutablePath();
                if (string.IsNullOrWhiteSpace(exePath)) return;

                var fileName = Path.GetFileName(exePath);
                if (string.Equals(fileName, "dotnet.exe", StringComparison.OrdinalIgnoreCase))
                {
                    return;
                }

                var expectedCommand = BuildStartupCommand(exePath);
                using var key = Registry.CurrentUser.OpenSubKey(RunRegistryPath, writable: true);
                var currentCommand = key?.GetValue(AppRegistryValueName) as string;
                if (!string.Equals(currentCommand, expectedCommand, StringComparison.OrdinalIgnoreCase))
                {
                    key?.SetValue(AppRegistryValueName, expectedCommand, RegistryValueKind.String);
                }
            }
            catch
            {
                // Ignorar errores silenciosamente durante el arranque
            }
        }

        private static string BuildStartupCommand(string exePath)
        {
            return $"\"{exePath}\" {MinimizedArgument}";
        }

        private static string? GetCurrentExecutablePath()
        {
            var processPath = Environment.ProcessPath;
            if (!string.IsNullOrWhiteSpace(processPath) && File.Exists(processPath))
            {
                return processPath;
            }

            try
            {
                var mainModulePath = Process.GetCurrentProcess().MainModule?.FileName;
                if (!string.IsNullOrWhiteSpace(mainModulePath) && File.Exists(mainModulePath))
                {
                    return mainModulePath;
                }
            }
            catch
            {
            }

            return null;
        }
    }
}
