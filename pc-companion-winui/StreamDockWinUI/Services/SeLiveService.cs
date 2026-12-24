using Newtonsoft.Json.Linq;
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Threading;
using System.Windows.Automation;

namespace StreamDockWinUI.Services
{
    public class SeLiveSourceInfo
    {
        public string Name { get; set; } = string.Empty;
        public string ClassName { get; set; } = string.Empty;
        public bool Visible { get; set; } = true;
        public bool Locked { get; set; }
    }

    public class SeLiveSceneInfo
    {
        public string Name { get; set; } = string.Empty;
        public bool Active { get; set; }
        public List<SeLiveSourceInfo> Sources { get; set; } = new();
    }

    public class SeLiveCanvasInfo
    {
        public string Id { get; set; } = string.Empty;
        public string Name { get; set; } = string.Empty;
        public List<SeLiveSceneInfo> Scenes { get; set; } = new();
    }

    public class SeLiveMultistreamTargetInfo
    {
        public string Name { get; set; } = string.Empty;
        public bool Enabled { get; set; }
    }

    public class SeLiveDiscoveryResult
    {
        public bool Installed { get; set; }
        public List<SeLiveCanvasInfo> Canvases { get; set; } = new();
        public List<SeLiveMultistreamTargetInfo> MultistreamTargets { get; set; } = new();
    }

    /// <summary>
    /// Integración nativa con StreamElements SE.Live (Lienzo Vertical, Multi-Canvas y Multi-Streaming)
    /// combinando lectura de configuraciones en disco (compositions/*.json) y Windows UI Automation
    /// sin robar foco ni mover el ratón.
    /// </summary>
    public static class SeLiveService
    {
        private static string? GetMultiStreamingDir()
        {
            var appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
            if (string.IsNullOrWhiteSpace(appData)) return null;
            var dir = Path.Combine(
                appData,
                "obs-studio",
                "plugin_config",
                "obs-streamelements-core",
                "scoped_config_storage",
                "streamelements_multi-streaming"
            );
            return Directory.Exists(dir) ? dir : null;
        }

        public static bool IsInstalled()
        {
            if (GetMultiStreamingDir() != null) return true;
            var appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
            if (string.IsNullOrWhiteSpace(appData)) return false;
            return Directory.Exists(Path.Combine(appData, "obs-studio", "plugin_config", "obs-streamelements-core"));
        }

        public static bool IsSeLiveAction(string actionValue)
        {
            if (string.IsNullOrWhiteSpace(actionValue)) return false;
            var upper = actionValue.Trim().ToUpperInvariant();
            return upper.StartsWith("SELIVE_", StringComparison.Ordinal);
        }

        public static SeLiveDiscoveryResult Discover()
        {
            var result = new SeLiveDiscoveryResult { Installed = IsInstalled() };
            var baseDir = GetMultiStreamingDir();
            if (baseDir != null)
            {
                var compsDir = Path.Combine(baseDir, "compositions");
                if (Directory.Exists(compsDir))
                {
                    foreach (var file in Directory.GetFiles(compsDir, "*.json").OrderBy(f => f))
                    {
                        try
                        {
                            var raw = File.ReadAllText(file).TrimStart('\uFEFF').Trim();
                            var obj = JObject.Parse(raw);
                            bool isNative = obj["isObsNativeComposition"]?.Value<bool>() ?? false;
                            if (isNative) continue;

                            var canvas = new SeLiveCanvasInfo
                            {
                                Id = obj["id"]?.ToString()?.Trim() ?? string.Empty,
                                Name = obj["name"]?.ToString()?.Trim() ?? "Vertical"
                            };

                            if (obj["scenes"] is JArray scenesArr)
                            {
                                foreach (var sToken in scenesArr.OfType<JObject>())
                                {
                                    var sceneName = sToken["name"]?.ToString()?.Trim() ?? string.Empty;
                                    if (string.IsNullOrWhiteSpace(sceneName)) continue;

                                    var scene = new SeLiveSceneInfo
                                    {
                                        Name = sceneName,
                                        Active = sToken["active"]?.Value<bool>() ?? false
                                    };

                                    if (sToken["sources"] is JArray srcArr)
                                    {
                                        var ordered = srcArr.OfType<JObject>()
                                            .Select(src => new
                                            {
                                                Order = src["order"]?.Value<int>() ?? 0,
                                                Info = new SeLiveSourceInfo
                                                {
                                                    Name = src["name"]?.ToString()?.Trim() ?? string.Empty,
                                                    ClassName = src["class"]?.ToString()?.Trim() ?? string.Empty,
                                                    Visible = src["visible"]?.Value<bool>() ?? true,
                                                    Locked = src["locked"]?.Value<bool>() ?? false
                                                }
                                            })
                                            .Where(x => !string.IsNullOrWhiteSpace(x.Info.Name))
                                            .OrderByDescending(x => x.Order)
                                            .Select(x => x.Info);

                                        scene.Sources.AddRange(ordered);
                                    }

                                    canvas.Scenes.Add(scene);
                                }
                            }

                            if (canvas.Scenes.Count > 0)
                            {
                                result.Installed = true;
                                result.Canvases.Add(canvas);
                            }
                        }
                        catch
                        {
                            // Ignorar archivos JSON corruptos o en escritura
                        }
                    }
                }
            }

            // Consultar targets Multi-Streaming en vivo desde UIA si OBS está abierto
            try
            {
                var targets = DiscoverMultistreamTargetsUia();
                if (targets.Count > 0)
                {
                    result.Installed = true;
                    result.MultistreamTargets.AddRange(targets);
                }
            }
            catch
            {
                // UIA opcional durante el escaneo
            }

            return result;
        }

        public static (bool Success, string Message) ExecuteUiaAction(string actionValue)
        {
            var val = actionValue.Trim();
            var discovery = Discover();

            if (val.StartsWith("SELIVE_SCENE:", StringComparison.OrdinalIgnoreCase))
            {
                var rest = val["SELIVE_SCENE:".Length..];
                var parts = rest.Split('|', 2);
                if (parts.Length != 2)
                    return (false, $"Formato inválido: '{val}'");

                var canvasName = parts[0].Trim();
                var sceneName = parts[1].Trim();
                var compId = discovery.Canvases
                    .FirstOrDefault(c => c.Name.Equals(canvasName, StringComparison.OrdinalIgnoreCase))?.Id;

                return SwitchCanvasScene(canvasName, compId, sceneName);
            }

            if (val.StartsWith("SELIVE_SOURCE_TOGGLE:", StringComparison.OrdinalIgnoreCase))
            {
                var rest = val["SELIVE_SOURCE_TOGGLE:".Length..];
                var parts = rest.Split('|', 3);
                if (parts.Length != 3)
                    return (false, $"Formato inválido: '{val}'");

                var canvasName = parts[0].Trim();
                var sceneName = parts[1].Trim();
                var sourceName = parts[2].Trim();
                var compId = discovery.Canvases
                    .FirstOrDefault(c => c.Name.Equals(canvasName, StringComparison.OrdinalIgnoreCase))?.Id;

                return ToggleCanvasSource(canvasName, compId, sceneName, sourceName, lockMode: false);
            }

            if (val.StartsWith("SELIVE_SOURCE_LOCK:", StringComparison.OrdinalIgnoreCase))
            {
                var rest = val["SELIVE_SOURCE_LOCK:".Length..];
                var parts = rest.Split('|', 3);
                if (parts.Length != 3)
                    return (false, $"Formato inválido: '{val}'");

                var canvasName = parts[0].Trim();
                var sceneName = parts[1].Trim();
                var sourceName = parts[2].Trim();
                var compId = discovery.Canvases
                    .FirstOrDefault(c => c.Name.Equals(canvasName, StringComparison.OrdinalIgnoreCase))?.Id;

                return ToggleCanvasSource(canvasName, compId, sceneName, sourceName, lockMode: true);
            }

            if (val.StartsWith("SELIVE_RECORD:", StringComparison.OrdinalIgnoreCase))
            {
                var canvasName = val["SELIVE_RECORD:".Length..].Trim();
                var compId = discovery.Canvases
                    .FirstOrDefault(c => c.Name.Equals(canvasName, StringComparison.OrdinalIgnoreCase))?.Id;
                return InvokeFooterButton(canvasName, compId, isRecordButton: true);
            }

            if (val.StartsWith("SELIVE_REPLAY:", StringComparison.OrdinalIgnoreCase))
            {
                var canvasName = val["SELIVE_REPLAY:".Length..].Trim();
                var compId = discovery.Canvases
                    .FirstOrDefault(c => c.Name.Equals(canvasName, StringComparison.OrdinalIgnoreCase))?.Id;
                return InvokeFooterButton(canvasName, compId, isRecordButton: false);
            }

            if (val.StartsWith("SELIVE_MULTISTREAM_TOGGLE:", StringComparison.OrdinalIgnoreCase))
            {
                var targetName = val["SELIVE_MULTISTREAM_TOGGLE:".Length..].Trim();
                return ToggleMultistreamTarget(targetName);
            }

            return (false, $"Acción SE.Live no reconocida: '{val}'");
        }

        public static (bool Success, string Message) TryToggleSourceFallback(string sourceName)
        {
            var discovery = Discover();
            foreach (var canvas in discovery.Canvases)
            {
                var orderedScenes = canvas.Scenes.OrderByDescending(s => s.Active);
                foreach (var scene in orderedScenes)
                {
                    if (scene.Sources.Any(s => s.Name.Equals(sourceName, StringComparison.OrdinalIgnoreCase)))
                    {
                        return ToggleCanvasSource(canvas.Name, canvas.Id, scene.Name, sourceName, lockMode: false);
                    }
                }
            }
            return (false, $"Fuente '{sourceName}' no encontrada en SE.Live");
        }

        private static AutomationElement? FindObsWindow()
        {
            var obsProcs = Process.GetProcessesByName("obs64");
            if (obsProcs.Length == 0) obsProcs = Process.GetProcessesByName("obs32");
            foreach (var proc in obsProcs)
            {
                try
                {
                    if (proc.MainWindowHandle != IntPtr.Zero)
                    {
                        return AutomationElement.FromHandle(proc.MainWindowHandle);
                    }
                    var cond = new PropertyCondition(AutomationElement.ProcessIdProperty, proc.Id);
                    var win = AutomationElement.RootElement.FindFirst(TreeScope.Children, cond);
                    if (win != null) return win;
                }
                catch { }
            }
            return null;
        }

        private static AutomationElement? FindDock(AutomationElement obsWin, string? aidSubstring, string titleHint)
        {
            var dockCond = new PropertyCondition(AutomationElement.ClassNameProperty, "QDockWidget");
            foreach (var scope in new[] { TreeScope.Children, TreeScope.Descendants })
            {
                var docks = obsWin.FindAll(scope, dockCond);
                for (int i = 0; i < docks.Count; i++)
                {
                    var d = docks[i];
                    var aid = d.Current.AutomationId ?? string.Empty;
                    var name = d.Current.Name ?? string.Empty;
                    if (!string.IsNullOrWhiteSpace(aidSubstring) &&
                        aid.Contains(aidSubstring, StringComparison.OrdinalIgnoreCase))
                    {
                        return d;
                    }
                    if (name.Equals(titleHint, StringComparison.OrdinalIgnoreCase) ||
                        name.Contains(titleHint, StringComparison.OrdinalIgnoreCase))
                    {
                        return d;
                    }
                }
            }
            return null;
        }

        private static AutomationElement? FindCanvasDock(AutomationElement obsWin, string canvasName, string? compId)
        {
            string? aidHint = !string.IsNullOrWhiteSpace(compId)
                ? $"streamelements_selive_multistreaming_canvas_{compId}"
                : null;
            return FindDock(obsWin, aidHint, $"{canvasName} - StreamElements Canvas");
        }

        private static bool MatchesSceneRow(string rowName, string sceneName)
        {
            return rowName.Equals($"{sceneName} {sceneName}", StringComparison.OrdinalIgnoreCase)
                || rowName.Equals(sceneName, StringComparison.OrdinalIgnoreCase);
        }

        private static (bool Success, string Message) SwitchCanvasScene(string canvasName, string? compId, string sceneName)
        {
            var obsWin = FindObsWindow();
            if (obsWin == null)
                return (false, "OBS Studio no está abierto");

            var dock = FindCanvasDock(obsWin, canvasName, compId);
            if (dock == null)
                return (false, $"Panel '{canvasName} - StreamElements Canvas' no encontrado en OBS");

            var textCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Text);
            var texts = dock.FindAll(TreeScope.Descendants, textCond);
            for (int i = 0; i < texts.Count; i++)
            {
                var el = texts[i];
                if (MatchesSceneRow(el.Current.Name ?? string.Empty, sceneName))
                {
                    var child = TreeWalker.RawViewWalker.GetFirstChild(el);
                    while (child != null)
                    {
                        if (child.Current.ControlType == ControlType.Group &&
                            child.TryGetCurrentPattern(InvokePattern.Pattern, out var pat) &&
                            pat is InvokePattern inv)
                        {
                            inv.Invoke();
                            return (true, $"Escena SE.Live '{sceneName}' activada ({canvasName})");
                        }
                        child = TreeWalker.RawViewWalker.GetNextSibling(child);
                    }
                }
            }

            return (false, $"No se encontró la escena '{sceneName}' en '{canvasName}'");
        }

        private static (bool Success, string Message) ToggleCanvasSource(
            string canvasName,
            string? compId,
            string sceneName,
            string sourceName,
            bool lockMode)
        {
            var obsWin = FindObsWindow();
            if (obsWin == null)
                return (false, "OBS Studio no está abierto");

            var dock = FindCanvasDock(obsWin, canvasName, compId);
            if (dock == null)
                return (false, $"Panel '{canvasName} - StreamElements Canvas' no encontrado en OBS");

            // 1. Localizar fila de escena y expandir si está colapsada
            AutomationElement? sceneRow = null;
            var textCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Text);
            var texts = dock.FindAll(TreeScope.Descendants, textCond);
            for (int i = 0; i < texts.Count; i++)
            {
                if (MatchesSceneRow(texts[i].Current.Name ?? string.Empty, sceneName))
                {
                    sceneRow = texts[i];
                    break;
                }
            }

            if (sceneRow != null)
            {
                var btnCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Button);
                var rowBtns = sceneRow.FindAll(TreeScope.Descendants, btnCond);
                for (int i = 0; i < rowBtns.Count; i++)
                {
                    if (rowBtns[i].TryGetCurrentPattern(ExpandCollapsePattern.Pattern, out var expObj) &&
                        expObj is ExpandCollapsePattern exp &&
                        exp.Current.ExpandCollapseState == ExpandCollapseState.Collapsed)
                    {
                        exp.Expand();
                        Thread.Sleep(120);
                        break;
                    }
                }
            }

            var targetNames = lockMode
                ? new[] { $"Lock {sourceName}", $"Unlock {sourceName}" }
                : new[] { $"Hide {sourceName}", $"Show {sourceName}" };

            var searchRoots = sceneRow != null
                ? new[] { sceneRow, dock }
                : new[] { dock };

            foreach (var root in searchRoots)
            {
                var btnCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Button);
                var btns = root.FindAll(TreeScope.Descendants, btnCond);
                for (int i = 0; i < btns.Count; i++)
                {
                    var b = btns[i];
                    var bn = b.Current.Name ?? string.Empty;
                    if (targetNames.Any(t => bn.Equals(t, StringComparison.OrdinalIgnoreCase)) &&
                        b.TryGetCurrentPattern(TogglePattern.Pattern, out var tpObj) &&
                        tpObj is TogglePattern tp)
                    {
                        bool wasOn = tp.Current.ToggleState == ToggleState.On;
                        tp.Toggle();
                        string verb = lockMode
                            ? (wasOn ? "desbloqueada" : "bloqueada")
                            : (wasOn ? "ocultada" : "mostrada");
                        return (true, $"Fuente '{sourceName}' {verb} ({canvasName})");
                    }
                }
            }

            return (false, $"No se encontró la fuente '{sourceName}' en '{sceneName}' ({canvasName})");
        }

        private static (bool Success, string Message) InvokeFooterButton(string canvasName, string? compId, bool isRecordButton)
        {
            var obsWin = FindObsWindow();
            if (obsWin == null)
                return (false, "OBS Studio no está abierto");

            var dock = FindCanvasDock(obsWin, canvasName, compId);
            if (dock == null)
                return (false, $"Panel '{canvasName} - StreamElements Canvas' no encontrado en OBS");

            var dockRect = dock.Current.BoundingRectangle;
            double threshold = dockRect.Bottom - 58;
            var btnCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Button);
            var btns = dock.FindAll(TreeScope.Descendants, btnCond);

            var footerBtns = new List<(double Left, AutomationElement Elem)>();
            for (int i = 0; i < btns.Count; i++)
            {
                var b = btns[i];
                var r = b.Current.BoundingRectangle;
                var aid = b.Current.AutomationId ?? string.Empty;
                if (r.Top >= threshold && r.Width > 8 && r.Width <= 48 && r.Height > 8 && r.Height <= 48 &&
                    !aid.Contains("qt_dockwidget", StringComparison.OrdinalIgnoreCase))
                {
                    footerBtns.Add((r.Left, b));
                }
            }

            footerBtns.Sort((a, b) => a.Left.CompareTo(b.Left));
            if (footerBtns.Count < 2)
                return (false, $"No se encontraron controles inferiores en '{canvasName}'");

            var target = isRecordButton ? footerBtns[^1].Elem : footerBtns[^2].Elem;
            if (target.TryGetCurrentPattern(InvokePattern.Pattern, out var pat) && pat is InvokePattern inv)
            {
                inv.Invoke();
                return (true, isRecordButton
                    ? $"Grabación alternada en '{canvasName}' (SE.Live)"
                    : $"Replay/Clip disparado en '{canvasName}' (SE.Live)");
            }

            return (false, "El botón inferior de SE.Live no soporta InvokePattern");
        }

        private static (bool Success, string Message) ToggleMultistreamTarget(string targetName)
        {
            var obsWin = FindObsWindow();
            if (obsWin == null)
                return (false, "OBS Studio no está abierto");

            var dock = FindDock(obsWin, "streamelements_obslive_widgets_multistreaming", "StreamElements Multi-Streaming");
            if (dock == null)
                return (false, "Panel 'StreamElements Multi-Streaming' no encontrado en OBS");

            var itemCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.ListItem);
            var items = dock.FindAll(TreeScope.Descendants, itemCond);
            for (int i = 0; i < items.Count; i++)
            {
                var item = items[i];
                var name = item.Current.Name ?? string.Empty;
                if (name.Equals(targetName, StringComparison.OrdinalIgnoreCase) ||
                    name.Contains(targetName, StringComparison.OrdinalIgnoreCase))
                {
                    var btnCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Button);
                    var btns = item.FindAll(TreeScope.Descendants, btnCond);
                    for (int j = 0; j < btns.Count; j++)
                    {
                        if (btns[j].TryGetCurrentPattern(TogglePattern.Pattern, out var tpObj) &&
                            tpObj is TogglePattern tp)
                        {
                            bool wasOn = tp.Current.ToggleState == ToggleState.On;
                            tp.Toggle();
                            return (true, $"Destino '{targetName}' {(wasOn ? "desactivado" : "activado")}");
                        }
                    }
                }
            }

            return (false, $"No se encontró el destino '{targetName}' en Multi-Streaming");
        }

        private static List<SeLiveMultistreamTargetInfo> DiscoverMultistreamTargetsUia()
        {
            var list = new List<SeLiveMultistreamTargetInfo>();
            var obsWin = FindObsWindow();
            if (obsWin == null) return list;

            var dock = FindDock(obsWin, "streamelements_obslive_widgets_multistreaming", "StreamElements Multi-Streaming");
            if (dock == null) return list;

            var itemCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.ListItem);
            var items = dock.FindAll(TreeScope.Descendants, itemCond);
            int dupIdx = 0;
            for (int i = 0; i < items.Count; i++)
            {
                var rawName = items[i].Current.Name?.Trim() ?? string.Empty;
                if (string.IsNullOrWhiteSpace(rawName)) continue;

                var btnCond = new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Button);
                var btns = items[i].FindAll(TreeScope.Descendants, btnCond);
                for (int j = 0; j < btns.Count; j++)
                {
                    if (btns[j].TryGetCurrentPattern(TogglePattern.Pattern, out var tpObj) &&
                        tpObj is TogglePattern tp)
                    {
                        var name = list.Any(x => x.Name.Equals(rawName, StringComparison.OrdinalIgnoreCase))
                            ? $"{rawName} #{++dupIdx}"
                            : rawName;
                        list.Add(new SeLiveMultistreamTargetInfo
                        {
                            Name = name,
                            Enabled = tp.Current.ToggleState == ToggleState.On
                        });
                        break;
                    }
                }
            }
            return list;
        }
    }
}
