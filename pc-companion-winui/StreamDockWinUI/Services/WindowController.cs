using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;

namespace StreamDockWinUI.Services
{
    public sealed class RunningAppOption
    {
        public string ExeName { get; }
        public string WindowTitle { get; }
        public string? InstallDir { get; }
        public string DisplayLabel { get; }

        public RunningAppOption(string exeName, string windowTitle, string? installDir)
        {
            ExeName = exeName;
            WindowTitle = windowTitle;
            InstallDir = installDir;
            var shortTitle = windowTitle.Length > 34 ? windowTitle.Substring(0, 34) + "…" : windowTitle;
            DisplayLabel = string.IsNullOrWhiteSpace(shortTitle)
                ? exeName
                : $"{shortTitle} ({exeName})";
        }

        public override string ToString() => DisplayLabel;
    }

    public static class WindowController
    {
        private const int SW_MAXIMIZE = 3;
        private const int SW_MINIMIZE = 6;
        private const int SW_RESTORE = 9;
        private const uint WM_CLOSE = 0x0010;
        private const uint GW_OWNER = 4;
        private const uint PROCESS_QUERY_LIMITED_INFORMATION = 0x1000;

        private delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);

        [DllImport("user32.dll")]
        private static extern IntPtr GetForegroundWindow();

        [DllImport("user32.dll")]
        private static extern bool EnumWindows(EnumWindowsProc lpEnumFunc, IntPtr lParam);

        [DllImport("user32.dll")]
        private static extern bool IsWindowVisible(IntPtr hWnd);

        [DllImport("user32.dll")]
        private static extern bool IsZoomed(IntPtr hWnd);

        [DllImport("user32.dll")]
        private static extern bool IsIconic(IntPtr hWnd);

        [DllImport("user32.dll")]
        private static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

        [DllImport("user32.dll")]
        private static extern bool ShowWindowAsync(IntPtr hWnd, int nCmdShow);

        [DllImport("user32.dll")]
        private static extern bool SetForegroundWindow(IntPtr hWnd);

        [DllImport("user32.dll")]
        private static extern bool BringWindowToTop(IntPtr hWnd);

        [DllImport("user32.dll")]
        private static extern IntPtr GetWindow(IntPtr hWnd, uint uCmd);

        [DllImport("user32.dll")]
        private static extern bool AttachThreadInput(uint idAttach, uint idAttachTo, bool fAttach);

        [DllImport("kernel32.dll")]
        private static extern uint GetCurrentThreadId();

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern IntPtr OpenProcess(uint dwDesiredAccess, bool bInheritHandle, uint dwProcessId);

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern bool QueryFullProcessImageName(IntPtr hProcess, int dwFlags, StringBuilder lpExeName, ref int lpdwSize);

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern bool CloseHandle(IntPtr hObject);

        [DllImport("user32.dll")]
        private static extern bool PostMessage(IntPtr hWnd, uint Msg, IntPtr wParam, IntPtr lParam);

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        private static extern int GetClassName(IntPtr hWnd, StringBuilder lpClassName, int nMaxCount);

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        private static extern int GetWindowText(IntPtr hWnd, StringBuilder lpString, int nMaxCount);

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        private static extern int GetWindowTextLength(IntPtr hWnd);

        [DllImport("user32.dll")]
        private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);

        private static readonly HashSet<string> IgnoredNonGameShells = new(StringComparer.OrdinalIgnoreCase)
        {
            "chrome.exe", "msedge.exe", "firefox.exe", "brave.exe", "opera.exe", "opera_gx.exe",
            "vivaldi.exe", "arc.exe", "waterfox.exe", "explorer.exe", "streamdockpro.exe",
            "pc-companion-rust.exe", "shellexperiencehost.exe", "searchhost.exe",
            "startmenuexperiencehost.exe", "applicationframehost.exe", "textinputhost.exe", "taskmgr.exe"
        };

        public static string? GetForegroundProcessName()
        {
            try
            {
                IntPtr fg = GetForegroundWindow();
                if (fg == IntPtr.Zero) return null;
                GetWindowThreadProcessId(fg, out uint pid);
                if (pid == 0 || pid == (uint)Environment.ProcessId) return null;
                using var proc = Process.GetProcessById((int)pid);
                return proc.ProcessName;
            }
            catch
            {
                return null;
            }
        }

        /// <summary>
        /// Lista las aplicaciones/juegos actualmente abiertos con ventana visible para el selector "🎯 Elegir abierto".
        /// </summary>
        public static List<RunningAppOption> GetRunningControllableApps()
        {
            uint currentPid = (uint)Environment.ProcessId;
            var byExe = new Dictionary<string, (string Title, string? Dir, bool IsNonShell)>(StringComparer.OrdinalIgnoreCase);

            EnumWindows((hWnd, lParam) =>
            {
                if (!IsControllableUserWindow(hWnd, currentPid)) return true;

                GetWindowThreadProcessId(hWnd, out uint pid);
                var fullPath = GetProcessImagePath(pid);
                if (string.IsNullOrWhiteSpace(fullPath)) return true;

                var exeName = Path.GetFileName(fullPath);
                if (string.IsNullOrWhiteSpace(exeName) ||
                    exeName.Equals("StreamDockPro.exe", StringComparison.OrdinalIgnoreCase) ||
                    exeName.Equals("explorer.exe", StringComparison.OrdinalIgnoreCase))
                {
                    return true;
                }

                var title = GetTitle(hWnd);
                var dir = Path.GetDirectoryName(fullPath);
                bool isNonShell = !IgnoredNonGameShells.Contains(exeName) && !GameLauncherResolver.IsWrapperOrLauncherExe(exeName);

                if (!byExe.ContainsKey(exeName) || (GetWindow(hWnd, GW_OWNER) == IntPtr.Zero && !string.IsNullOrWhiteSpace(title)))
                {
                    byExe[exeName] = (title, dir, isNonShell);
                }
                return true;
            }, IntPtr.Zero);

            return byExe
                .OrderByDescending(kv => kv.Value.IsNonShell)
                .ThenBy(kv => kv.Value.Title, StringComparer.OrdinalIgnoreCase)
                .Select(kv => new RunningAppOption(kv.Key, kv.Value.Title, kv.Value.Dir))
                .ToList();
        }

        public static bool IsWindowAction(string? actionValue)
        {
            if (string.IsNullOrWhiteSpace(actionValue)) return false;
            var val = actionValue.Trim();
            return val.StartsWith("WIN_MINIMIZE", StringComparison.OrdinalIgnoreCase)
                || val.StartsWith("WIN_MAXIMIZE", StringComparison.OrdinalIgnoreCase)
                || val.StartsWith("WIN_CLOSE", StringComparison.OrdinalIgnoreCase)
                || val.StartsWith("WIN_FOCUS", StringComparison.OrdinalIgnoreCase)
                || val.StartsWith("WIN_KILL", StringComparison.OrdinalIgnoreCase)
                || val.StartsWith("WIN_RESTART", StringComparison.OrdinalIgnoreCase);
        }

        public static (bool Success, string Message) ExecuteWindowAction(string actionValue)
        {
            var raw = actionValue?.Trim() ?? string.Empty;
            string commandPart = raw;
            string? targetApp = null;

            int colonIdx = raw.IndexOf(':');
            if (colonIdx > 0)
            {
                commandPart = raw.Substring(0, colonIdx).Trim().ToUpperInvariant();
                targetApp = raw.Substring(colonIdx + 1).Trim().Trim('"');
            }
            else
            {
                commandPart = raw.ToUpperInvariant();
            }

            if (commandPart == "WIN_KILL")
            {
                if (string.IsNullOrWhiteSpace(targetApp))
                    return (false, "WIN_KILL requiere un programa objetivo");

                var match = FindWindowMatchForSpec(targetApp);
                if (match.Hwnd != IntPtr.Zero)
                {
                    try
                    {
                        using var p = Process.GetProcessById((int)match.Pid);
                        p.Kill(entireProcessTree: false);
                        return (true, $"Proceso finalizado: {match.ExeName}");
                    }
                    catch
                    {
                        // Respaldo anti-cheat kernel (EAC/Ricochet/Vanguard): WM_CLOSE limpio
                        PostMessage(match.Hwnd, WM_CLOSE, IntPtr.Zero, IntPtr.Zero);
                        return (true, $"Anti-cheat bloqueó cierre forzado; enviado cierre limpio a {match.ExeName}");
                    }
                }

                var primaryExe = ExtractPrimaryExeFromSpec(targetApp);
                if (!string.IsNullOrWhiteSpace(primaryExe) && !GameLauncherResolver.IsWrapperOrLauncherExe(primaryExe))
                {
                    var procName = Path.GetFileNameWithoutExtension(primaryExe);
                    var procs = Process.GetProcessesByName(procName);
                    if (procs.Length > 0)
                    {
                        foreach (var p in procs)
                        {
                            try { p.Kill(entireProcessTree: false); } catch { }
                            finally { p.Dispose(); }
                        }
                        return (true, $"Proceso finalizado: {primaryExe}");
                    }
                }

                return (false, $"'{primaryExe ?? targetApp}' no está en ejecución");
            }

            if (commandPart == "WIN_RESTART")
            {
                if (string.IsNullOrWhiteSpace(targetApp))
                    return (false, "WIN_RESTART requiere un programa objetivo");

                string closeSpec = targetApp;
                string launchPath = targetApp;
                int pipeIdx = targetApp.IndexOf('|');
                if (pipeIdx > 0)
                {
                    closeSpec = targetApp.Substring(0, pipeIdx).Trim();
                    launchPath = targetApp.Substring(pipeIdx + 1).Trim();
                }

                var match = FindWindowMatchForSpec(closeSpec);
                if (match.Hwnd != IntPtr.Zero)
                {
                    PostMessage(match.Hwnd, WM_CLOSE, IntPtr.Zero, IntPtr.Zero);
                    Thread.Sleep(400);
                    if (FindWindowMatchForSpec(closeSpec).Hwnd != IntPtr.Zero)
                    {
                        try
                        {
                            using var p = Process.GetProcessById((int)match.Pid);
                            p.Kill(entireProcessTree: false);
                        }
                        catch { }
                        Thread.Sleep(250);
                    }
                }

                try
                {
                    Process.Start(new ProcessStartInfo
                    {
                        FileName = launchPath,
                        UseShellExecute = true
                    });
                    return (true, $"Reiniciando {Path.GetFileName(launchPath)}");
                }
                catch (Exception ex)
                {
                    return (false, $"Error al reiniciar: {ex.Message}");
                }
            }

            // Regla estricta: si hay app objetivo, NUNCA caer a la ventana activa del usuario
            IntPtr targetHwnd;
            if (!string.IsNullOrWhiteSpace(targetApp))
            {
                var match = FindWindowMatchForSpec(targetApp);
                targetHwnd = match.Hwnd;
                if (targetHwnd == IntPtr.Zero)
                {
                    var label = ExtractPrimaryExeFromSpec(targetApp) ?? targetApp;
                    return (false, $"'{label}' no tiene ninguna ventana abierta");
                }
            }
            else
            {
                targetHwnd = FindTargetActiveWindow();
                if (targetHwnd == IntPtr.Zero)
                {
                    return (false, "No se encontró ninguna ventana activa disponible");
                }
            }

            string winTitle = GetTitle(targetHwnd);

            switch (commandPart)
            {
                case "WIN_FOCUS":
                    if (IsIconic(targetHwnd))
                    {
                        ShowWindowAsync(targetHwnd, SW_RESTORE);
                        ShowWindow(targetHwnd, SW_RESTORE);
                    }
                    IntPtr fg = GetForegroundWindow();
                    uint fgTid = fg != IntPtr.Zero ? GetWindowThreadProcessId(fg, out _) : 0;
                    uint curTid = GetCurrentThreadId();
                    bool attached = fgTid != 0 && fgTid != curTid && AttachThreadInput(curTid, fgTid, true);
                    BringWindowToTop(targetHwnd);
                    SetForegroundWindow(targetHwnd);
                    if (attached) AttachThreadInput(curTid, fgTid, false);
                    return (true, $"Al frente: '{winTitle}'");

                case "WIN_MINIMIZE":
                    ShowWindowAsync(targetHwnd, SW_MINIMIZE);
                    return (true, $"Ventana minimizada: '{winTitle}'");

                case "WIN_MAXIMIZE":
                    if (IsZoomed(targetHwnd))
                    {
                        ShowWindowAsync(targetHwnd, SW_RESTORE);
                        return (true, $"Ventana restaurada: '{winTitle}'");
                    }
                    else
                    {
                        ShowWindowAsync(targetHwnd, SW_MAXIMIZE);
                        return (true, $"Ventana maximizada: '{winTitle}'");
                    }

                case "WIN_CLOSE":
                    PostMessage(targetHwnd, WM_CLOSE, IntPtr.Zero, IntPtr.Zero);
                    return (true, $"Cerrando ventana: '{winTitle}'");

                default:
                    return (false, $"Acción de ventana desconocida: {commandPart}");
            }
        }

        public static string? ExtractPrimaryExeFromSpec(string? spec)
        {
            if (string.IsNullOrWhiteSpace(spec)) return null;
            var first = spec.Split('|')[0].Split(';')[0].Trim().Trim('"');
            if (first.StartsWith("dir=", StringComparison.OrdinalIgnoreCase) ||
                first.StartsWith("title=", StringComparison.OrdinalIgnoreCase))
                return null;
            var stem = Path.GetFileNameWithoutExtension(first)?.Trim();
            return string.IsNullOrWhiteSpace(stem) ? null : $"{stem}.exe";
        }

        private static (IntPtr Hwnd, uint Pid, string ExeName) FindWindowMatchForSpec(string rawSpec)
        {
            string? targetExe = null;
            string? targetStem = null;
            string? installDir = null;
            string? titleHint = null;

            var parts = rawSpec.Split(';');
            for (int i = 0; i < parts.Length; i++)
            {
                var p = parts[i].Trim().Trim('"');
                if (string.IsNullOrWhiteSpace(p)) continue;

                if (p.StartsWith("dir=", StringComparison.OrdinalIgnoreCase))
                {
                    var d = p.Substring(4).Trim().Trim('"').Replace('/', '\\').TrimEnd('\\');
                    if (d.Length >= 5) installDir = d.ToLowerInvariant() + "\\";
                }
                else if (p.StartsWith("title=", StringComparison.OrdinalIgnoreCase))
                {
                    var t = p.Substring(6).Trim().ToLowerInvariant();
                    if (!string.IsNullOrWhiteSpace(t)) titleHint = t;
                }
                else if (i == 0 || targetExe == null)
                {
                    var stem = Path.GetFileNameWithoutExtension(p)?.Trim().ToLowerInvariant();
                    if (!string.IsNullOrWhiteSpace(stem))
                    {
                        targetStem = stem;
                        targetExe = $"{stem}.exe";
                    }
                }
            }

            uint currentPid = (uint)Environment.ProcessId;
            int bestScore = 0;
            IntPtr bestHwnd = IntPtr.Zero;
            uint bestPid = 0;
            string bestExe = string.Empty;

            EnumWindows((hWnd, lParam) =>
            {
                if (!IsControllableUserWindow(hWnd, currentPid)) return true;

                GetWindowThreadProcessId(hWnd, out uint pid);
                var fullPath = GetProcessImagePath(pid);
                if (string.IsNullOrWhiteSpace(fullPath)) return true;

                var fullLower = fullPath.Replace('/', '\\').ToLowerInvariant();
                var exeLower = Path.GetFileName(fullLower);
                var stemLower = Path.GetFileNameWithoutExtension(exeLower);
                var winTitleLower = GetTitle(hWnd).ToLowerInvariant();
                int ownerBonus = GetWindow(hWnd, GW_OWNER) == IntPtr.Zero ? 5 : 0;

                int score = 0;
                if (targetExe != null && exeLower == targetExe)
                {
                    score = 100 + ownerBonus;
                }
                else if (!IgnoredNonGameShells.Contains(exeLower) && !GameLauncherResolver.IsWrapperOrLauncherExe(exeLower))
                {
                    if (installDir != null && fullLower.StartsWith(installDir, StringComparison.Ordinal))
                        score = 80 + ownerBonus;
                    else if (targetStem != null && targetStem.Length >= 4 &&
                             !GameLauncherResolver.IsWrapperOrLauncherExe($"{targetStem}.exe") &&
                             (stemLower.StartsWith(targetStem, StringComparison.Ordinal) ||
                              stemLower.Contains($"{targetStem}client", StringComparison.Ordinal)))
                        score = 60 + ownerBonus;
                    else if (titleHint != null && titleHint.Length >= 3 && winTitleLower.Contains(titleHint, StringComparison.Ordinal))
                        score = 40 + ownerBonus;
                }

                if (score > bestScore)
                {
                    bestScore = score;
                    bestHwnd = hWnd;
                    bestPid = pid;
                    bestExe = exeLower;
                    if (score >= 105) return false;
                }

                return true;
            }, IntPtr.Zero);

            return (bestHwnd, bestPid, bestExe);
        }

        private static string? GetProcessImagePath(uint pid)
        {
            if (pid == 0) return null;
            IntPtr hProc = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid);
            if (hProc == IntPtr.Zero) return null;
            try
            {
                var sb = new StringBuilder(512);
                int size = sb.Capacity;
                return QueryFullProcessImageName(hProc, 0, sb, ref size) ? sb.ToString() : null;
            }
            finally
            {
                CloseHandle(hProc);
            }
        }

        private static IntPtr FindTargetActiveWindow()
        {
            uint currentPid = (uint)Environment.ProcessId;
            IntPtr fg = GetForegroundWindow();

            if (fg != IntPtr.Zero && IsControllableUserWindow(fg, currentPid))
            {
                return fg;
            }

            IntPtr found = IntPtr.Zero;
            EnumWindows((hWnd, lParam) =>
            {
                if (IsControllableUserWindow(hWnd, currentPid) && !IsIconic(hWnd))
                {
                    found = hWnd;
                    return false;
                }
                return true;
            }, IntPtr.Zero);

            if (found == IntPtr.Zero)
            {
                EnumWindows((hWnd, lParam) =>
                {
                    if (IsControllableUserWindow(hWnd, currentPid))
                    {
                        found = hWnd;
                        return false;
                    }
                    return true;
                }, IntPtr.Zero);
            }

            return found;
        }

        private static bool IsControllableUserWindow(IntPtr hWnd, uint excludePid)
        {
            if (!IsWindowVisible(hWnd))
                return false;

            if (GetWindowTextLength(hWnd) <= 0)
                return false;

            GetWindowThreadProcessId(hWnd, out uint pid);
            if (pid == excludePid)
                return false;

            var sbClass = new StringBuilder(128);
            GetClassName(hWnd, sbClass, sbClass.Capacity);
            var cls = sbClass.ToString();

            if (cls.Equals("Progman", StringComparison.OrdinalIgnoreCase) ||
                cls.Equals("WorkerW", StringComparison.OrdinalIgnoreCase) ||
                cls.Equals("Shell_TrayWnd", StringComparison.OrdinalIgnoreCase) ||
                cls.Equals("Shell_SecondaryTrayWnd", StringComparison.OrdinalIgnoreCase) ||
                cls.Equals("Windows.UI.Core.CoreWindow", StringComparison.OrdinalIgnoreCase))
            {
                return false;
            }

            var title = GetTitle(hWnd);
            if (title.Equals("Program Manager", StringComparison.OrdinalIgnoreCase) ||
                title.Equals("Windows Input Experience", StringComparison.OrdinalIgnoreCase))
            {
                return false;
            }

            return true;
        }

        private static string GetTitle(IntPtr hWnd)
        {
            var sb = new StringBuilder(256);
            GetWindowText(hWnd, sb, sb.Capacity);
            return sb.ToString();
        }
    }
}
