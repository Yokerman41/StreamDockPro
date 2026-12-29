using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Reflection;
using System.Security.Cryptography;
using System.Threading;
using System.Windows;
using StreamDockWinUI.Services;
using Application = System.Windows.Application;
using MessageBox = System.Windows.MessageBox;

namespace StreamDockWinUI
{
    public partial class App : Application
    {
        private const string SingleInstanceMutexName = @"Local\StreamDockPro_SingleInstance_Mutex_v1";
        private const string ActivateInstanceEventName = @"Local\StreamDockPro_ActivateInstance_Event_v1";

        private Mutex? _singleInstanceMutex;
        private bool _ownsSingleInstanceMutex;
        private EventWaitHandle? _activateInstanceEvent;
        private CancellationTokenSource? _activateListenerCts;
        private UsbAdbMonitor? _adbMonitor;
        private static readonly HttpClient LocalControlHttp = new() { Timeout = TimeSpan.FromMilliseconds(500) };

        public static bool StartMinimized { get; private set; }

        protected override void OnStartup(StartupEventArgs e)
        {
            base.OnStartup(e);
            LocalizationService.LoadSavedOrSystemLanguage();

            if (!TryAcquireSingleInstanceLock())
            {
                var title = LocalizationService.Get("Str_AlreadyRunningTitle", "Stream Dock Pro ya está activo");
                var message = LocalizationService.Get(
                    "Str_AlreadyRunningMessage",
                    "Stream Dock Pro ya se encuentra activo en ejecución.\n\nSolo se permite una instancia a la vez. Si estaba oculto en la bandeja del sistema, la ventana principal se restaurará al aceptar.");

                MessageBox.Show(
                    message,
                    title,
                    MessageBoxButton.OK,
                    MessageBoxImage.Warning);

                SignalExistingInstanceToRestore();
                Shutdown(0);
                return;
            }

            StartMinimized = e.Args.Any(arg =>
                string.Equals(arg, WindowsStartupService.MinimizedArgument, StringComparison.OrdinalIgnoreCase) ||
                string.Equals(arg, "--autostart", StringComparison.OrdinalIgnoreCase));

            WindowsStartupService.RefreshAutoStartPathIfEnabled();
            EnsureRustServerRunning();
            StartActivateInstanceListener();

            _adbMonitor = new UsbAdbMonitor();
            _adbMonitor.StartUsbAdbMonitor();

            var mainWindow = new MainWindow();
            MainWindow = mainWindow;
            if (!StartMinimized)
            {
                mainWindow.Show();
            }
        }

        private bool TryAcquireSingleInstanceLock()
        {
            try
            {
                _singleInstanceMutex = new Mutex(initiallyOwned: false, name: SingleInstanceMutexName);
                try
                {
                    _ownsSingleInstanceMutex = _singleInstanceMutex.WaitOne(0, exitContext: false);
                }
                catch (AbandonedMutexException)
                {
                    // La instancia anterior terminó abruptamente; heredamos la propiedad de forma segura
                    _ownsSingleInstanceMutex = true;
                }

                if (!_ownsSingleInstanceMutex)
                {
                    _singleInstanceMutex.Dispose();
                    _singleInstanceMutex = null;
                }

                return _ownsSingleInstanceMutex;
            }
            catch
            {
                // Si el sistema no permite crear el mutex, permitimos arrancar para no bloquear la app
                _ownsSingleInstanceMutex = true;
                return true;
            }
        }

        private static void SignalExistingInstanceToRestore()
        {
            try
            {
                if (EventWaitHandle.TryOpenExisting(ActivateInstanceEventName, out var activateEvent))
                {
                    using (activateEvent)
                    {
                        activateEvent.Set();
                    }
                }
            }
            catch
            {
                // Ignorar si la instancia previa aún no creó el evento
            }
        }

        private void StartActivateInstanceListener()
        {
            try
            {
                _activateInstanceEvent = new EventWaitHandle(false, EventResetMode.AutoReset, ActivateInstanceEventName);
                _activateListenerCts = new CancellationTokenSource();
                var waitHandles = new WaitHandle[] { _activateInstanceEvent, _activateListenerCts.Token.WaitHandle };

                var listenerThread = new Thread(() =>
                {
                    try
                    {
                        while (!_activateListenerCts.IsCancellationRequested)
                        {
                            int signaled = WaitHandle.WaitAny(waitHandles);
                            if (signaled != 0) break;

                            Dispatcher.BeginInvoke(() =>
                            {
                                if (MainWindow is MainWindow mw)
                                {
                                    mw.RestoreFromTray();
                                }
                            });
                        }
                    }
                    catch
                    {
                        // Hilo finalizado al cerrar la aplicación
                    }
                })
                {
                    IsBackground = true,
                    Name = "StreamDockPro.SingleInstanceListener"
                };

                listenerThread.Start();
            }
            catch
            {
                // No bloquear arranque si falla el listener de activación
            }
        }

        protected override void OnExit(ExitEventArgs e)
        {
            // IMPORTANTE: Si esta instancia fue rechazada por ser duplicada, no cerrar el servidor ni recursos de la instancia activa.
            if (!_ownsSingleInstanceMutex)
            {
                base.OnExit(e);
                return;
            }

            try
            {
                _activateListenerCts?.Cancel();
                _activateListenerCts?.Dispose();
                _activateInstanceEvent?.Dispose();
            }
            catch
            {
            }

            _adbMonitor?.Stop();
            StopRustServer();

            try
            {
                _singleInstanceMutex?.ReleaseMutex();
            }
            catch
            {
            }
            finally
            {
                _singleInstanceMutex?.Dispose();
                _singleInstanceMutex = null;
                _ownsSingleInstanceMutex = false;
            }

            base.OnExit(e);
        }

        public static void StopRustServer()
        {
            try
            {
                var running = Process.GetProcessesByName("pc-companion-rust");
                if (running.Length == 0)
                {
                    return;
                }

                // 1. Intentar cierre ordenado vía loopback autenticado para no interrumpir escrituras a disco
                try
                {
                    using var req = new HttpRequestMessage(HttpMethod.Post, "http://127.0.0.1:8081/internal/shutdown");
                    var localToken = Services.WebSocketService.ReadLocalSessionToken();
                    if (!string.IsNullOrEmpty(localToken))
                    {
                        req.Headers.TryAddWithoutValidation("X-StreamDock-Token", localToken);
                    }
                    using var resp = LocalControlHttp.Send(req);
                }
                catch
                {
                }

                // 2. Esperar hasta 900ms a que finalice limpiamente; solo hacer Kill() si sigue vivo
                foreach (var proc in running)
                {
                    try
                    {
                        using (proc)
                        {
                            if (!proc.HasExited && !proc.WaitForExit(900))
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
