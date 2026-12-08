using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Threading.Tasks;

namespace StreamDockWinUI.Services
{
    /// <summary>
    /// Supervisa dispositivos Android conectados por USB y configura `adb reverse tcp:8081 tcp:8081`
    /// únicamente cuando aparecen dispositivos nuevos o tras un refresco periódico de seguridad,
    /// evitando lanzar procesos repetitivos cada pocos segundos.
    /// </summary>
    public sealed class UsbAdbMonitor : IDisposable
    {
        private const int ProcessTimeoutMs = 4000;
        private const int MissingAdbBackoffMs = 60_000;
        private static readonly TimeSpan ReverseRefreshInterval = TimeSpan.FromSeconds(60);

        private readonly object _lifecycleLock = new();
        private CancellationTokenSource? _cts;
        private string? _resolvedAdbPath;

        public void StartUsbAdbMonitor(int pollIntervalMs = 5000)
        {
            lock (_lifecycleLock)
            {
                if (_cts != null && !_cts.IsCancellationRequested)
                {
                    return;
                }
                _cts?.Dispose();
                _cts = new CancellationTokenSource();
                var token = _cts.Token;
                int safeInterval = Math.Max(2000, pollIntervalMs);
                _ = Task.Run(() => PollDevicesLoopAsync(token, safeInterval), token);
            }
        }

        public void Stop()
        {
            lock (_lifecycleLock)
            {
                if (_cts == null) return;
                try { _cts.Cancel(); } catch { }
                _cts.Dispose();
                _cts = null;
            }
        }

        public void Dispose() => Stop();

        private async Task PollDevicesLoopAsync(CancellationToken token, int pollIntervalMs)
        {
            var configuredSerials = new Dictionary<string, DateTime>(StringComparer.Ordinal);

            while (!token.IsCancellationRequested)
            {
                int nextDelayMs = pollIntervalMs;

                try
                {
                    var adbPath = ResolveAdbExecutable();
                    if (adbPath == null)
                    {
                        configuredSerials.Clear();
                        nextDelayMs = MissingAdbBackoffMs;
                    }
                    else
                    {
                        var (exitCode, output) = await RunAdbCommandAsync(adbPath, "devices", token);
                        if (exitCode == 0 && output != null)
                        {
                            var activeSerials = ParseOnlineDeviceSerials(output);
                            var now = DateTime.UtcNow;

                            // Limpiar dispositivos desconectados para re-aplicar reverse si vuelven a conectarse
                            var stale = new List<string>();
                            foreach (var serial in configuredSerials.Keys)
                            {
                                if (!activeSerials.Contains(serial))
                                {
                                    stale.Add(serial);
                                }
                            }
                            foreach (var serial in stale)
                            {
                                configuredSerials.Remove(serial);
                            }

                            bool anyChanged = stale.Count > 0;
                            foreach (var serial in activeSerials)
                            {
                                bool needsSetup = !configuredSerials.TryGetValue(serial, out var lastConfigured)
                                    || (now - lastConfigured) >= ReverseRefreshInterval;

                                if (needsSetup)
                                {
                                    var (revCode, _) = await RunAdbCommandAsync(
                                        adbPath,
                                        $"-s {serial} reverse tcp:8081 tcp:8081",
                                        token);

                                    if (revCode == 0)
                                    {
                                        configuredSerials[serial] = now;
                                        anyChanged = true;
                                    }
                                }
                            }

                            // Si los mismos dispositivos siguen estables, reducimos la frecuencia de sondeo
                            if (activeSerials.Count > 0 && !anyChanged)
                            {
                                nextDelayMs = Math.Max(pollIntervalMs, 10_000);
                            }
                        }
                        else if (exitCode == -2)
                        {
                            // El ejecutable dejó de existir; limpiar caché y hacer backoff
                            _resolvedAdbPath = null;
                            configuredSerials.Clear();
                            nextDelayMs = MissingAdbBackoffMs;
                        }
                    }
                }
                catch (OperationCanceledException)
                {
                    break;
                }
                catch (Exception ex)
                {
                    Debug.WriteLine($"UsbAdbMonitor error: {ex.Message}");
                }

                try
                {
                    await Task.Delay(nextDelayMs, token);
                }
                catch (OperationCanceledException)
                {
                    break;
                }
            }
        }

        private string? ResolveAdbExecutable()
        {
            if (!string.IsNullOrEmpty(_resolvedAdbPath) && File.Exists(_resolvedAdbPath))
            {
                return _resolvedAdbPath;
            }

            // 1. Buscar en PATH
            var pathEnv = Environment.GetEnvironmentVariable("PATH");
            if (!string.IsNullOrEmpty(pathEnv))
            {
                foreach (var dir in pathEnv.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
                {
                    try
                    {
                        var candidate = Path.Combine(dir.Trim(), "adb.exe");
                        if (File.Exists(candidate))
                        {
                            _resolvedAdbPath = candidate;
                            return candidate;
                        }
                    }
                    catch
                    {
                    }
                }
            }

            // 2. Ruta estándar de Android SDK en Windows
            var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            var sdkCandidate = Path.Combine(localAppData, "Android", "Sdk", "platform-tools", "adb.exe");
            if (File.Exists(sdkCandidate))
            {
                _resolvedAdbPath = sdkCandidate;
                return sdkCandidate;
            }

            // 3. ADB incluido por el instalador junto a StreamDockPro.exe
            var bundledCandidates = new[]
            {
                Path.Combine(AppContext.BaseDirectory, "adb", "adb.exe"),
                !string.IsNullOrEmpty(Environment.ProcessPath)
                    ? Path.Combine(Path.GetDirectoryName(Environment.ProcessPath) ?? string.Empty, "adb", "adb.exe")
                    : string.Empty,
                Path.Combine(localAppData, "Programs", "StreamDockPro", "adb", "adb.exe")
            };

            foreach (var candidate in bundledCandidates)
            {
                if (!string.IsNullOrEmpty(candidate) && File.Exists(candidate))
                {
                    _resolvedAdbPath = candidate;
                    return candidate;
                }
            }

            return null;
        }

        private static HashSet<string> ParseOnlineDeviceSerials(string adbOutput)
        {
            var result = new HashSet<string>(StringComparer.Ordinal);
            var lines = adbOutput.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries);
            foreach (var line in lines)
            {
                if (line.EndsWith("\tdevice", StringComparison.Ordinal))
                {
                    var serial = line.Split('\t')[0].Trim();
                    if (!string.IsNullOrEmpty(serial))
                    {
                        result.Add(serial);
                    }
                }
            }
            return result;
        }

        private static async Task<(int ExitCode, string? StdOut)> RunAdbCommandAsync(
            string adbPath,
            string arguments,
            CancellationToken outerToken)
        {
            var processInfo = new ProcessStartInfo
            {
                FileName = adbPath,
                Arguments = arguments,
                WorkingDirectory = Path.GetDirectoryName(adbPath) ?? string.Empty,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
                CreateNoWindow = true
            };

            try
            {
                using var process = Process.Start(processInfo);
                if (process == null) return (-1, null);

                using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(outerToken);
                timeoutCts.CancelAfter(ProcessTimeoutMs);

                var stdOutTask = process.StandardOutput.ReadToEndAsync(timeoutCts.Token);
                var stdErrTask = process.StandardError.ReadToEndAsync(timeoutCts.Token);

                try
                {
                    await process.WaitForExitAsync(timeoutCts.Token);
                    var output = await stdOutTask;
                    _ = await stdErrTask;
                    return (process.ExitCode, output);
                }
                catch (OperationCanceledException) when (!outerToken.IsCancellationRequested)
                {
                    try { if (!process.HasExited) process.Kill(entireProcessTree: true); } catch { }
                    return (-1, null);
                }
            }
            catch (System.ComponentModel.Win32Exception)
            {
                return (-2, null);
            }
        }
    }
}
