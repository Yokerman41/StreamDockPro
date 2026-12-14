using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Security.Cryptography;
using System.Windows;
using StreamDockWinUI.Services;
using Application = System.Windows.Application;

namespace StreamDockWinUI
{
    public partial class App : Application
    {
        private UsbAdbMonitor? _adbMonitor;

        public static bool StartMinimized { get; private set; }

        protected override void OnStartup(StartupEventArgs e)
        {
            base.OnStartup(e);
            StartMinimized = e.Args.Any(arg =>
                string.Equals(arg, WindowsStartupService.MinimizedArgument, StringComparison.OrdinalIgnoreCase) ||
                string.Equals(arg, "--autostart", StringComparison.OrdinalIgnoreCase));

            WindowsStartupService.RefreshAutoStartPathIfEnabled();
            LocalizationService.LoadSavedOrSystemLanguage();
            EnsureRustServerRunning();

            _adbMonitor = new UsbAdbMonitor();
            _adbMonitor.StartUsbAdbMonitor();

            var mainWindow = new MainWindow();
            MainWindow = mainWindow;
            if (!StartMinimized)
            {
                mainWindow.Show();
            }
        }

        protected override void OnExit(ExitEventArgs e)
        {
            _adbMonitor?.Stop();
            StopRustServer();
            base.OnExit(e);
        }

        public static void StopRustServer()
        {
            try
            {
                foreach (var proc in Process.GetProcessesByName("pc-companion-rust"))
                {
                    try
                    {
                        using (proc)
                        {
                            if (!proc.HasExited)
                            {
                                proc.Kill();
                                proc.WaitForExit(1500);
                            }
                        }
                    }
                    catch
                    {
                    }
                }
            }
            catch
            {
            }
        }

        private static void EnsureRustServerRunning()
        {
            try
            {
                if (Process.GetProcessesByName("pc-companion-rust").Any())
                {
                    return;
                }

                var baseDir = AppDomain.CurrentDomain.BaseDirectory;
                var processDir = !string.IsNullOrEmpty(Environment.ProcessPath)
                    ? Path.GetDirectoryName(Environment.ProcessPath)
                    : null;

                // Preferir el binario firmado side-by-side (MSIX / Inno Setup) antes de extraer recursos embebidos
                var sideBySidePaths = new[]
                {
                    !string.IsNullOrEmpty(processDir) ? Path.Combine(processDir, "pc-companion-rust.exe") : null,
                    Path.Combine(baseDir, "pc-companion-rust.exe")
                };

                var serverExe = sideBySidePaths.FirstOrDefault(p => !string.IsNullOrEmpty(p) && File.Exists(p));
                if (string.IsNullOrEmpty(serverExe))
                {
                    var extractedServerPath = ExtractEmbeddedRustServerIfNeeded();
                    var fallbackPaths = new[]
                    {
                        extractedServerPath,
                        Path.GetFullPath(Path.Combine(baseDir, @"..\..\..\..\..\pc-companion-rust\target\release\pc-companion-rust.exe")),
                        Path.GetFullPath(Path.Combine(baseDir, @"..\..\..\..\..\pc-companion-rust\target\debug\pc-companion-rust.exe"))
                    };
                    serverExe = fallbackPaths.FirstOrDefault(p => !string.IsNullOrEmpty(p) && File.Exists(p));
                }

                if (!string.IsNullOrEmpty(serverExe))
                {
                    Process.Start(new ProcessStartInfo
                    {
                        FileName = serverExe,
                        WorkingDirectory = Path.GetDirectoryName(serverExe) ?? baseDir,
                        CreateNoWindow = true,
                        UseShellExecute = false,
                        WindowStyle = ProcessWindowStyle.Hidden
                    });
                }
            }
            catch
            {
                // Ignore if server cannot be auto-started
            }
        }

        private static string? ExtractEmbeddedRustServerIfNeeded()
        {
            try
            {
                var assembly = Assembly.GetExecutingAssembly();
                using var stream = assembly.GetManifestResourceStream("pc-companion-rust.exe");
                if (stream == null)
                {
                    return null;
                }

                var serverDir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "StreamDockPro",
                    "server"
                );
                Directory.CreateDirectory(serverDir);
                var targetExe = Path.Combine(serverDir, "pc-companion-rust.exe");

                var embeddedBytes = new byte[stream.Length];
                stream.ReadExactly(embeddedBytes);

                bool shouldWrite = !File.Exists(targetExe);
                if (!shouldWrite)
                {
                    var existingInfo = new FileInfo(targetExe);
                    if (existingInfo.Length != embeddedBytes.Length)
                    {
                        shouldWrite = true;
                    }
                    else
                    {
                        var embeddedHash = SHA256.HashData(embeddedBytes);
                        using var existingFs = File.OpenRead(targetExe);
                        var existingHash = SHA256.HashData(existingFs);
                        shouldWrite = !embeddedHash.SequenceEqual(existingHash);
                    }
                }

                if (shouldWrite)
                {
                    try
                    {
                        StopRustServer();
                        File.WriteAllBytes(targetExe, embeddedBytes);
                    }
                    catch
                    {
                        // If locked by running process, existing binary is fine
                    }
                }

                return targetExe;
            }
            catch
            {
                return null;
            }
        }
    }
}
