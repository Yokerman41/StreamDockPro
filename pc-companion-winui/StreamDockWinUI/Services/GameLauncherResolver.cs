using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using System.Xml.Linq;
using Microsoft.Win32;
using Newtonsoft.Json.Linq;

namespace StreamDockWinUI.Services
{
    public sealed class ResolvedAppTarget
    {
        public string ExeName { get; set; } = string.Empty;
        public string? InstallDir { get; set; }
        public string LaunchPath { get; set; } = string.Empty;
        public string TitleHint { get; set; } = string.Empty;
        public string PlatformBadge { get; set; } = "Aplicación";

        public string BuildTargetSpec()
        {
            var parts = new List<string>();
            if (!string.IsNullOrWhiteSpace(ExeName))
                parts.Add(ExeName.Trim());
            if (!string.IsNullOrWhiteSpace(InstallDir))
                parts.Add($"dir={InstallDir.Trim().TrimEnd('\\')}");
            if (!string.IsNullOrWhiteSpace(TitleHint))
                parts.Add($"title={TitleHint.Trim()}");
            return string.Join(";", parts);
        }

        public string BuildRestartActionValue()
        {
            var spec = BuildTargetSpec();
            var launch = LaunchPath.Trim().Trim('"');
            if (string.IsNullOrWhiteSpace(spec))
                return launch;
            return $"{spec}|{launch}";
        }
    }

    /// <summary>
    /// Resuelve accesos directos (.lnk / .url / .exe) de Epic Games, Steam, Xbox/Game Pass,
    /// Battle.net, Riot Client, Rockstar, EA App y Ubisoft Connect al ejecutable real del juego
    /// y su carpeta de instalación para controlar su ventana/audio sin interferir con otras apps.
    /// </summary>
    public static class GameLauncherResolver
    {
        private static readonly HashSet<string> KnownLauncherExes = new(StringComparer.OrdinalIgnoreCase)
        {
            "epicgameslauncher.exe", "epicwebhelper.exe", "fortnitelauncher.exe",
            "steam.exe", "steamwebhelper.exe",
            "battle.net.exe", "battle.net launcher.exe", "cod launcher.exe",
            "gamelaunchhelper.exe", "gamelauncher.exe", "bootstrap.exe", "bootstrappackagedgame.exe",
            "riotclientservices.exe", "riotclientux.exe", "riotclientuxrender.exe",
            "eadesktop.exe", "ealauncher.exe", "ealaunchhelper.exe", "eabackgroundservice.exe",
            "upc.exe", "uplaywebcore.exe", "ubisoftconnect.exe",
            "launcher.exe", "launcherpatcher.exe", "rockstarservice.exe", "socialclubhelper.exe",
            "playgtav.exe", "playrdr2.exe", "playmaxpayne3.exe",
            "start_protected_game.exe", "easyanticheat_launcher.exe", "easyanticheat_eos.exe",
            "easyanticheat_setup.exe", "vgc.exe", "vgtray.exe", "crashreportclient.exe",
            "valorant.exe"
        };

        public static bool IsWrapperOrLauncherExe(string? exeName)
        {
            if (string.IsNullOrWhiteSpace(exeName)) return false;
            var lower = Path.GetFileName(exeName.Trim()).ToLowerInvariant();
            if (KnownLauncherExes.Contains(lower)) return true;
            return lower.EndsWith("_be.exe", StringComparison.Ordinal)
                || lower.EndsWith("launcher.exe", StringComparison.Ordinal)
                || lower.Contains("easyanticheat", StringComparison.Ordinal)
                || lower.Contains("battleye", StringComparison.Ordinal)
                || lower.Contains("crashreport", StringComparison.Ordinal)
                || lower.Contains("prereq", StringComparison.Ordinal)
                || lower.Contains("redist", StringComparison.Ordinal)
                || lower.Contains("setup", StringComparison.Ordinal)
                || lower.StartsWith("unins", StringComparison.Ordinal);
        }

        public static ResolvedAppTarget? Resolve(string? rawPathOrCommand, string? buttonLabel = null)
        {
            if (string.IsNullOrWhiteSpace(rawPathOrCommand))
                return null;

            var cleaned = rawPathOrCommand.Trim().Trim('"');
            if (string.IsNullOrWhiteSpace(cleaned) || WindowController.IsWindowAction(cleaned))
                return null;

            string defaultTitle = CleanTitleHint(buttonLabel, cleaned);
            string ext = string.Empty;
            try { ext = Path.GetExtension(cleaned).ToLowerInvariant(); } catch { }

            // 1. Acceso directo .url (Epic Games, Steam, EA, Ubisoft, etc.)
            if (ext == ".url" && File.Exists(cleaned))
            {
                var urlResolved = ResolveUrlShortcut(cleaned, defaultTitle);
                if (urlResolved != null)
                {
                    urlResolved.LaunchPath = cleaned;
                    return urlResolved;
                }
            }

            // 2. Acceso directo .lnk (Xbox, Battle.net, Riot, Rockstar, apps de escritorio)
            string targetPath = cleaned;
            string arguments = string.Empty;
            if (ext == ".lnk" && File.Exists(cleaned))
            {
                var (lnkTarget, lnkArgs) = ReadLnkShortcut(cleaned);
                if (!string.IsNullOrWhiteSpace(lnkTarget))
                    targetPath = lnkTarget;
                arguments = lnkArgs ?? string.Empty;
            }

            // 3. Riot Client con --launch-product=...
            var targetFileName = SafeFileName(targetPath);
            if (targetFileName.Equals("RiotClientServices.exe", StringComparison.OrdinalIgnoreCase) ||
                arguments.Contains("--launch-product=", StringComparison.OrdinalIgnoreCase))
            {
                var riot = ResolveRiotShortcut(cleaned, arguments, defaultTitle);
                if (riot != null) return riot;
            }

            // 4. Battle.net Launcher con --exec="launch ..." o carpeta Call of Duty
            if (targetFileName.Equals("Battle.net.exe", StringComparison.OrdinalIgnoreCase) ||
                targetFileName.Equals("Battle.net Launcher.exe", StringComparison.OrdinalIgnoreCase) ||
                arguments.Contains("--exec=", StringComparison.OrdinalIgnoreCase))
            {
                var bnet = ResolveBattleNetShortcut(cleaned, targetPath, arguments, defaultTitle);
                if (bnet != null) return bnet;
            }

            // 5. Xbox / Game Pass (gamelaunchhelper.exe o MicrosoftGame.config en la carpeta)
            string? targetDir = SafeDirectoryName(targetPath);
            if (!string.IsNullOrWhiteSpace(targetDir) && Directory.Exists(targetDir))
            {
                var xbox = ResolveXboxOrMsStoreFromDir(cleaned, targetDir, defaultTitle);
                if (xbox != null) return xbox;
            }

            // 6. Wrapper / Launcher genérico (Warzone gamelauncher.exe, PlayGTAV.exe, *_BE.exe, start_protected_game.exe, etc.)
            if (!string.IsNullOrWhiteSpace(targetDir) && Directory.Exists(targetDir) &&
                IsWrapperOrLauncherExe(targetFileName))
            {
                var discoveredExe = FindMainGameExeInFolder(targetDir, defaultTitle);
                var safeDir = FilterSafeInstallDir(targetDir);
                if (!string.IsNullOrWhiteSpace(discoveredExe))
                {
                    return new ResolvedAppTarget
                    {
                        ExeName = Path.GetFileName(discoveredExe),
                        InstallDir = safeDir,
                        LaunchPath = cleaned,
                        TitleHint = defaultTitle,
                        PlatformBadge = DetectLauncherPlatformName(targetDir, targetFileName)
                    };
                }
            }

            // 7. Aplicación directa normal (.exe) o fallback limpio
            var exeName = NormalizeExeName(targetPath);
            if (string.IsNullOrWhiteSpace(exeName))
                return null;

            return new ResolvedAppTarget
            {
                ExeName = exeName,
                InstallDir = FilterSafeInstallDir(targetDir),
                LaunchPath = cleaned,
                TitleHint = defaultTitle,
                PlatformBadge = "Aplicación"
            };
        }

        private static ResolvedAppTarget? ResolveUrlShortcut(string urlFilePath, string defaultTitle)
        {
            string? url = null;
            string? iconFile = null;

            try
            {
                foreach (var rawLine in File.ReadAllLines(urlFilePath))
                {
                    var line = rawLine.Trim();
                    if (line.StartsWith("URL=", StringComparison.OrdinalIgnoreCase))
                        url = line.Substring(4).Trim();
                    else if (line.StartsWith("IconFile=", StringComparison.OrdinalIgnoreCase))
                        iconFile = line.Substring(9).Trim().Trim('"');
                }
            }
            catch
            {
                return null;
            }

            // 1A. Epic Games (com.epicgames.launcher://apps/...)
            if (!string.IsNullOrWhiteSpace(url) &&
                url.StartsWith("com.epicgames.launcher://", StringComparison.OrdinalIgnoreCase))
            {
                var epic = ResolveEpicGame(url, iconFile, defaultTitle);
                if (epic != null) return epic;
            }

            // 1B. Steam (steam://rungameid/<AppID>)
            if (!string.IsNullOrWhiteSpace(url) &&
                url.StartsWith("steam://rungameid/", StringComparison.OrdinalIgnoreCase))
            {
                var appId = url.Substring("steam://rungameid/".Length).Trim().TrimEnd('/');
                var steam = ResolveSteamGame(appId, defaultTitle);
                if (steam != null) return steam;
            }

            // 1C. Cualquier otro .url cuyo IconFile sea directamente un .exe real (ej. Fortnite u otras tiendas)
            if (!string.IsNullOrWhiteSpace(iconFile) &&
                iconFile.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) &&
                File.Exists(iconFile))
            {
                var iconExe = Path.GetFileName(iconFile);
                var iconDir = SafeDirectoryName(iconFile);
                string finalExe = iconExe;
                if (IsWrapperOrLauncherExe(iconExe) && !string.IsNullOrWhiteSpace(iconDir))
                {
                    var better = FindMainGameExeInFolder(iconDir, defaultTitle);
                    if (!string.IsNullOrWhiteSpace(better))
                        finalExe = Path.GetFileName(better);
                }
                return new ResolvedAppTarget
                {
                    ExeName = finalExe,
                    InstallDir = FilterSafeInstallDir(FindGameRootFromBinaries(iconDir)),
                    TitleHint = defaultTitle,
                    PlatformBadge = "Acceso Web / Tienda"
                };
            }

            return null;
        }

        private static ResolvedAppTarget? ResolveEpicGame(string url, string? iconFile, string defaultTitle)
        {
            // Extraer AppName / CatalogNamespace / CatalogItemId de com.epicgames.launcher://apps/<id>?...
            string? targetAppName = null;
            string? targetCatalogItemId = null;
            try
            {
                var idx = url.IndexOf("/apps/", StringComparison.OrdinalIgnoreCase);
                if (idx >= 0)
                {
                    var segment = url.Substring(idx + 6);
                    int qIdx = segment.IndexOf('?');
                    if (qIdx >= 0) segment = segment.Substring(0, qIdx);
                    segment = Uri.UnescapeDataString(segment).Trim('/');
                    var colonParts = segment.Split(':');
                    if (colonParts.Length >= 3)
                    {
                        targetCatalogItemId = colonParts[1];
                        targetAppName = colonParts[2];
                    }
                    else if (colonParts.Length >= 1)
                    {
                        targetAppName = colonParts[^1];
                    }
                }
            }
            catch { }

            // Leer manifiestos oficiales de Epic Games (*.item)
            string manifestsDir = @"C:\ProgramData\Epic\EpicGamesLauncher\Data\Manifests";
            try
            {
                using var key = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\WOW6432Node\Epic Games\EpicGamesLauncher");
                var appDataPath = key?.GetValue("AppDataPath") as string;
                if (!string.IsNullOrWhiteSpace(appDataPath))
                {
                    var candidate = Path.Combine(appDataPath.Trim(), "Manifests");
                    if (Directory.Exists(candidate))
                        manifestsDir = candidate;
                }
            }
            catch { }

            if (Directory.Exists(manifestsDir))
            {
                try
                {
                    foreach (var itemFile in Directory.EnumerateFiles(manifestsDir, "*.item"))
                    {
                        try
                        {
                            var json = JObject.Parse(File.ReadAllText(itemFile));
                            if (json["bIsIncompleteInstall"]?.Value<bool>() == true) continue;

                            var appName = json["AppName"]?.ToString() ?? string.Empty;
                            var itemId = json["CatalogItemId"]?.ToString() ?? string.Empty;
                            var displayName = json["DisplayName"]?.ToString() ?? defaultTitle;

                            bool matches =
                                (!string.IsNullOrWhiteSpace(targetAppName) && appName.Equals(targetAppName, StringComparison.OrdinalIgnoreCase)) ||
                                (!string.IsNullOrWhiteSpace(targetCatalogItemId) && itemId.Equals(targetCatalogItemId, StringComparison.OrdinalIgnoreCase));

                            if (!matches) continue;

                            var installLoc = json["InstallLocation"]?.ToString()?.Trim();
                            var launchExe = json["LaunchExecutable"]?.ToString()?.Trim();
                            string? candidateExePath = (!string.IsNullOrWhiteSpace(installLoc) && !string.IsNullOrWhiteSpace(launchExe))
                                ? Path.Combine(installLoc, launchExe.Replace('/', '\\'))
                                : null;

                            string finalExe = !string.IsNullOrWhiteSpace(candidateExePath)
                                ? Path.GetFileName(candidateExePath)
                                : string.Empty;

                            // Si Epic apunta a FortniteLauncher.exe o start_protected_game.exe, buscar *-Win64-Shipping.exe en InstallLocation
                            if (!string.IsNullOrWhiteSpace(installLoc) && Directory.Exists(installLoc) &&
                                (string.IsNullOrWhiteSpace(finalExe) || IsWrapperOrLauncherExe(finalExe)))
                            {
                                var realExe = FindMainGameExeInFolder(installLoc, displayName);
                                if (!string.IsNullOrWhiteSpace(realExe))
                                    finalExe = Path.GetFileName(realExe);
                            }

                            if (!string.IsNullOrWhiteSpace(finalExe))
                            {
                                return new ResolvedAppTarget
                                {
                                    ExeName = finalExe,
                                    InstallDir = FilterSafeInstallDir(installLoc),
                                    TitleHint = string.IsNullOrWhiteSpace(displayName) ? defaultTitle : displayName,
                                    PlatformBadge = "Epic Games"
                                };
                            }
                        }
                        catch { }
                    }
                }
                catch { }
            }

            // Respaldo: IconFile dentro del .url de Epic (muchas veces es directamente FortniteClient-Win64-Shipping.exe)
            if (!string.IsNullOrWhiteSpace(iconFile) && iconFile.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
            {
                var iconDir = SafeDirectoryName(iconFile);
                var iconExe = Path.GetFileName(iconFile);
                var rootDir = FindGameRootFromBinaries(iconDir);
                if (IsWrapperOrLauncherExe(iconExe) && !string.IsNullOrWhiteSpace(rootDir) && Directory.Exists(rootDir))
                {
                    var better = FindMainGameExeInFolder(rootDir, defaultTitle);
                    if (!string.IsNullOrWhiteSpace(better))
                        iconExe = Path.GetFileName(better);
                }
                return new ResolvedAppTarget
                {
                    ExeName = iconExe,
                    InstallDir = FilterSafeInstallDir(rootDir ?? iconDir),
                    TitleHint = defaultTitle,
                    PlatformBadge = "Epic Games"
                };
            }

            return new ResolvedAppTarget
            {
                ExeName = !string.IsNullOrWhiteSpace(targetAppName) ? $"{targetAppName}.exe" : $"{defaultTitle}.exe",
                TitleHint = defaultTitle,
                PlatformBadge = "Epic Games"
            };
        }

        private static ResolvedAppTarget? ResolveSteamGame(string appId, string defaultTitle)
        {
            if (string.IsNullOrWhiteSpace(appId)) return null;

            string? steamPath = null;
            try
            {
                using var k1 = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\WOW6432Node\Valve\Steam");
                steamPath = k1?.GetValue("InstallPath") as string;
            }
            catch { }
            if (string.IsNullOrWhiteSpace(steamPath))
            {
                try
                {
                    using var k2 = Registry.CurrentUser.OpenSubKey(@"Software\Valve\Steam");
                    steamPath = k2?.GetValue("SteamPath") as string;
                }
                catch { }
            }

            if (string.IsNullOrWhiteSpace(steamPath) || !Directory.Exists(steamPath))
                return null;

            var libraries = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { steamPath.Replace('/', '\\') };
            foreach (var vdfRel in new[] { @"steamapps\libraryfolders.vdf", @"config\libraryfolders.vdf" })
            {
                var vdfPath = Path.Combine(steamPath, vdfRel);
                if (!File.Exists(vdfPath)) continue;
                try
                {
                    var text = File.ReadAllText(vdfPath);
                    foreach (Match m in Regex.Matches(text, "\"path\"\\s+\"([^\"]+)\"", RegexOptions.IgnoreCase))
                    {
                        var lib = m.Groups[1].Value.Replace(@"\\", @"\").Trim();
                        if (Directory.Exists(lib)) libraries.Add(lib);
                    }
                }
                catch { }
            }

            foreach (var lib in libraries)
            {
                var acfPath = Path.Combine(lib, "steamapps", $"appmanifest_{appId}.acf");
                if (!File.Exists(acfPath)) continue;

                try
                {
                    var acf = File.ReadAllText(acfPath);
                    var dirMatch = Regex.Match(acf, "\"installdir\"\\s+\"([^\"]+)\"", RegexOptions.IgnoreCase);
                    var nameMatch = Regex.Match(acf, "\"name\"\\s+\"([^\"]+)\"", RegexOptions.IgnoreCase);
                    var gameName = nameMatch.Success ? nameMatch.Groups[1].Value.Trim() : defaultTitle;

                    if (dirMatch.Success)
                    {
                        var gameRoot = Path.Combine(lib, "steamapps", "common", dirMatch.Groups[1].Value.Trim());
                        if (Directory.Exists(gameRoot))
                        {
                            var mainExe = FindMainGameExeInFolder(gameRoot, gameName);
                            return new ResolvedAppTarget
                            {
                                ExeName = !string.IsNullOrWhiteSpace(mainExe)
                                    ? Path.GetFileName(mainExe)
                                    : $"{SanitizeFileStem(gameName)}.exe",
                                InstallDir = FilterSafeInstallDir(gameRoot),
                                TitleHint = gameName,
                                PlatformBadge = "Steam"
                            };
                        }
                    }
                }
                catch { }
            }

            return null;
        }

        private static ResolvedAppTarget? ResolveXboxOrMsStoreFromDir(string launchPath, string folder, string defaultTitle)
        {
            string? configPath = null;
            var directConfig = Path.Combine(folder, "MicrosoftGame.config");
            if (File.Exists(directConfig))
            {
                configPath = directConfig;
            }
            else
            {
                var parent = SafeDirectoryName(folder);
                if (!string.IsNullOrWhiteSpace(parent))
                {
                    var parentConfig = Path.Combine(parent, "MicrosoftGame.config");
                    if (File.Exists(parentConfig))
                    {
                        configPath = parentConfig;
                        folder = parent;
                    }
                }
            }

            if (configPath != null)
            {
                try
                {
                    var doc = XDocument.Load(configPath);
                    var execs = doc.Descendants("Executable")
                        .Where(e => !string.Equals((string?)e.Attribute("IsDevOnly"), "true", StringComparison.OrdinalIgnoreCase))
                        .ToList();

                    var preferred = execs.FirstOrDefault(e =>
                            string.Equals((string?)e.Attribute("TargetDeviceFamily"), "PC", StringComparison.OrdinalIgnoreCase))
                        ?? execs.FirstOrDefault();

                    var relExe = ((string?)preferred?.Attribute("Name"))?.Trim();
                    string? finalExe = !string.IsNullOrWhiteSpace(relExe) ? Path.GetFileName(relExe) : null;

                    if (string.IsNullOrWhiteSpace(finalExe) || IsWrapperOrLauncherExe(finalExe))
                    {
                        var scanned = FindMainGameExeInFolder(folder, defaultTitle);
                        if (!string.IsNullOrWhiteSpace(scanned))
                            finalExe = Path.GetFileName(scanned);
                    }

                    if (!string.IsNullOrWhiteSpace(finalExe))
                    {
                        return new ResolvedAppTarget
                        {
                            ExeName = finalExe,
                            InstallDir = FilterSafeInstallDir(folder),
                            LaunchPath = launchPath,
                            TitleHint = defaultTitle,
                            PlatformBadge = "Xbox / Game Pass"
                        };
                    }
                }
                catch { }
            }

            // Respaldo: AppxManifest.xml
            var appxPath = Path.Combine(folder, "AppxManifest.xml");
            if (File.Exists(appxPath))
            {
                try
                {
                    var doc = XDocument.Load(appxPath);
                    var appElem = doc.Descendants().FirstOrDefault(e => e.Name.LocalName == "Application");
                    var exeAttr = ((string?)appElem?.Attribute("Executable"))?.Trim();
                    string? finalExe = !string.IsNullOrWhiteSpace(exeAttr) ? Path.GetFileName(exeAttr) : null;
                    if (string.IsNullOrWhiteSpace(finalExe) || IsWrapperOrLauncherExe(finalExe))
                    {
                        var scanned = FindMainGameExeInFolder(folder, defaultTitle);
                        if (!string.IsNullOrWhiteSpace(scanned))
                            finalExe = Path.GetFileName(scanned);
                    }
                    if (!string.IsNullOrWhiteSpace(finalExe))
                    {
                        return new ResolvedAppTarget
                        {
                            ExeName = finalExe,
                            InstallDir = FilterSafeInstallDir(folder),
                            LaunchPath = launchPath,
                            TitleHint = defaultTitle,
                            PlatformBadge = "Microsoft Store / Xbox"
                        };
                    }
                }
                catch { }
            }

            return null;
        }

        private static ResolvedAppTarget? ResolveRiotShortcut(string launchPath, string arguments, string defaultTitle)
        {
            var m = Regex.Match(arguments, @"--launch-product=([^\s""]+)", RegexOptions.IgnoreCase);
            var product = m.Success ? m.Groups[1].Value.Trim().ToLowerInvariant() : defaultTitle.ToLowerInvariant();

            var (exe, title) = product switch
            {
                var p when p.Contains("valorant") => ("VALORANT-Win64-Shipping.exe", "VALORANT"),
                var p when p.Contains("league") => ("League of Legends.exe", "League of Legends"),
                var p when p.Contains("bacon") || p.Contains("runeterra") => ("LoR.exe", "Legends of Runeterra"),
                _ => ("VALORANT-Win64-Shipping.exe", defaultTitle)
            };

            return new ResolvedAppTarget
            {
                ExeName = exe,
                LaunchPath = launchPath,
                TitleHint = title,
                PlatformBadge = "Riot Client"
            };
        }

        private static ResolvedAppTarget? ResolveBattleNetShortcut(string launchPath, string targetPath, string arguments, string defaultTitle)
        {
            var lowerArgs = arguments.ToLowerInvariant();
            var lowerTitle = defaultTitle.ToLowerInvariant();
            string? targetDir = SafeDirectoryName(targetPath);

            // Detección directa por código Battle.net o nombre del juego
            if (lowerArgs.Contains("auks") || lowerArgs.Contains("odin") || lowerArgs.Contains("zeus") ||
                lowerArgs.Contains("fore") || lowerArgs.Contains("lazr") ||
                lowerTitle.Contains("warzone") || lowerTitle.Contains("call of duty") || lowerTitle.Contains("modern warfare"))
            {
                return new ResolvedAppTarget
                {
                    ExeName = "cod.exe",
                    InstallDir = FilterSafeInstallDir(targetDir),
                    LaunchPath = launchPath,
                    TitleHint = "Call of Duty",
                    PlatformBadge = "Battle.net"
                };
            }
            if (lowerArgs.Contains("pro") || lowerTitle.Contains("overwatch"))
            {
                return new ResolvedAppTarget
                {
                    ExeName = "Overwatch.exe",
                    InstallDir = FilterSafeInstallDir(targetDir),
                    LaunchPath = launchPath,
                    TitleHint = "Overwatch",
                    PlatformBadge = "Battle.net"
                };
            }
            if (lowerArgs.Contains("fen") || lowerTitle.Contains("diablo iv"))
            {
                return new ResolvedAppTarget
                {
                    ExeName = "Diablo IV.exe",
                    InstallDir = FilterSafeInstallDir(targetDir),
                    LaunchPath = launchPath,
                    TitleHint = "Diablo IV",
                    PlatformBadge = "Battle.net"
                };
            }
            if (lowerArgs.Contains("wow") || lowerTitle.Contains("warcraft"))
            {
                return new ResolvedAppTarget
                {
                    ExeName = "Wow.exe",
                    InstallDir = FilterSafeInstallDir(targetDir),
                    LaunchPath = launchPath,
                    TitleHint = "World of Warcraft",
                    PlatformBadge = "Battle.net"
                };
            }

            if (!string.IsNullOrWhiteSpace(targetDir) && Directory.Exists(targetDir))
            {
                var discovered = FindMainGameExeInFolder(targetDir, defaultTitle);
                if (!string.IsNullOrWhiteSpace(discovered))
                {
                    return new ResolvedAppTarget
                    {
                        ExeName = Path.GetFileName(discovered),
                        InstallDir = FilterSafeInstallDir(targetDir),
                        LaunchPath = launchPath,
                        TitleHint = defaultTitle,
                        PlatformBadge = "Battle.net"
                    };
                }
            }

            return null;
        }

        private static string? FindMainGameExeInFolder(string rootDir, string titleHint)
        {
            if (string.IsNullOrWhiteSpace(rootDir) || !Directory.Exists(rootDir))
                return null;

            var candidates = new List<(string Path, long Score)>();
            var hintTokens = titleHint.ToLowerInvariant()
                .Split(new[] { ' ', '-', '_', ':', '®', '™' }, StringSplitOptions.RemoveEmptyEntries)
                .Where(t => t.Length >= 3)
                .ToArray();

            void ScanDir(string dir, int depth)
            {
                if (depth > 4) return;
                IEnumerable<string> files;
                try { files = Directory.EnumerateFiles(dir, "*.exe"); }
                catch { return; }

                foreach (var f in files)
                {
                    var name = Path.GetFileName(f);
                    var lower = name.ToLowerInvariant();
                    if (IsWrapperOrLauncherExe(lower)) continue;

                    long score = 0;
                    if (lower.EndsWith("-win64-shipping.exe", StringComparison.Ordinal) ||
                        lower.EndsWith("-wingdk-shipping.exe", StringComparison.Ordinal))
                    {
                        score += 500;
                    }
                    if (lower == "cod.exe" || lower == "gta5_enhanced.exe" || lower == "gta5.exe" ||
                        lower == "rdr2.exe" || lower == "r5apex_dx12.exe" || lower == "r5apex.exe" ||
                        lower == "rainbowsix.exe")
                    {
                        score += 450;
                    }
                    foreach (var tok in hintTokens)
                    {
                        if (lower.Contains(tok, StringComparison.Ordinal))
                            score += 120;
                    }

                    // Los ejecutables de motor 3D suelen ser significativamente más grandes que helpers
                    try
                    {
                        var lenMb = new FileInfo(f).Length / (1024 * 1024);
                        score += Math.Min(lenMb, 200);
                    }
                    catch { }

                    if (depth == 0) score += 40;
                    else if (dir.EndsWith("_retail_", StringComparison.OrdinalIgnoreCase)) score += 80;

                    candidates.Add((f, score));
                }

                if (depth >= 4) return;
                IEnumerable<string> subdirs;
                try { subdirs = Directory.EnumerateDirectories(dir); }
                catch { return; }

                foreach (var sub in subdirs)
                {
                    var subName = Path.GetFileName(sub).ToLowerInvariant();
                    if (subName is "easyanticheat" or "battleye" or "crashreportclient" or "_commonredist" or "redist" or "directx" or "vcredist" or "logs" or "saved")
                        continue;
                    ScanDir(sub, depth + 1);
                }
            }

            ScanDir(rootDir, 0);
            return candidates.OrderByDescending(c => c.Score).FirstOrDefault().Path;
        }

        private static (string? TargetPath, string? Arguments) ReadLnkShortcut(string lnkPath)
        {
            try
            {
                Type? shellType = Type.GetTypeFromProgID("WScript.Shell");
                if (shellType != null)
                {
                    dynamic? shell = Activator.CreateInstance(shellType);
                    if (shell != null)
                    {
                        dynamic shortcut = shell.CreateShortcut(lnkPath);
                        string? targetPath = shortcut.TargetPath as string;
                        string? args = shortcut.Arguments as string;
                        return (targetPath?.Trim().Trim('"'), args?.Trim());
                    }
                }
            }
            catch { }
            return (null, null);
        }

        private static string? FindGameRootFromBinaries(string? dir)
        {
            if (string.IsNullOrWhiteSpace(dir)) return null;
            var cur = dir.TrimEnd('\\', '/');
            for (int i = 0; i < 3; i++)
            {
                var name = Path.GetFileName(cur).ToLowerInvariant();
                if (name is "win64" or "wingdk" or "binaries" or "x64" or "bin" or "_retail_")
                {
                    var parent = SafeDirectoryName(cur);
                    if (string.IsNullOrWhiteSpace(parent)) break;
                    cur = parent;
                }
                else break;
            }
            return cur;
        }

        private static string? FilterSafeInstallDir(string? dir)
        {
            if (string.IsNullOrWhiteSpace(dir)) return null;
            var norm = dir.Trim().Trim('"').Replace('/', '\\').TrimEnd('\\');
            if (norm.Length < 5) return null;
            var lower = norm.ToLowerInvariant();
            if (lower is @"c:\windows" or @"c:\windows\system32" or @"c:\windows\syswow64"
                or @"c:\program files" or @"c:\program files (x86)"
                || lower.EndsWith(@"\desktop") || lower.EndsWith(@"\escritorio")
                || lower.EndsWith(@"\downloads") || lower.EndsWith(@"\descargas")
                || lower.EndsWith(@"\start menu\programs"))
            {
                return null;
            }
            return norm;
        }

        private static string DetectLauncherPlatformName(string dir, string exeName)
        {
            var lowerDir = dir.ToLowerInvariant();
            var lowerExe = exeName.ToLowerInvariant();
            if (lowerDir.Contains("xboxgames") || lowerExe == "gamelaunchhelper.exe") return "Xbox / Game Pass";
            if (lowerDir.Contains("epic games")) return "Epic Games";
            if (lowerDir.Contains("steamapps")) return "Steam";
            if (lowerDir.Contains("riot games")) return "Riot Client";
            if (lowerDir.Contains("rockstar") || lowerExe.StartsWith("playgta") || lowerExe.StartsWith("playrdr")) return "Rockstar";
            if (lowerDir.Contains("ea games") || lowerDir.Contains("origin")) return "EA App";
            if (lowerDir.Contains("ubisoft")) return "Ubisoft Connect";
            return "Juego / Launcher";
        }

        private static string CleanTitleHint(string? buttonLabel, string path)
        {
            if (!string.IsNullOrWhiteSpace(buttonLabel) &&
                !buttonLabel.StartsWith("Botón ", StringComparison.OrdinalIgnoreCase))
            {
                return buttonLabel.Trim();
            }
            try
            {
                return Path.GetFileNameWithoutExtension(path)?.Trim() ?? string.Empty;
            }
            catch
            {
                return string.Empty;
            }
        }

        private static string SafeFileName(string path)
        {
            try { return Path.GetFileName(path) ?? string.Empty; }
            catch { return string.Empty; }
        }

        private static string? SafeDirectoryName(string path)
        {
            try { return Path.GetDirectoryName(path); }
            catch { return null; }
        }

        private static string? NormalizeExeName(string path)
        {
            try
            {
                var stem = Path.GetFileNameWithoutExtension(path)?.Trim();
                return string.IsNullOrWhiteSpace(stem) ? null : $"{stem}.exe";
            }
            catch { return null; }
        }

        private static string SanitizeFileStem(string name)
        {
            var chars = name.Where(c => char.IsLetterOrDigit(c) || c == '_' || c == '-').ToArray();
            return chars.Length > 0 ? new string(chars) : "game";
        }
    }
}
