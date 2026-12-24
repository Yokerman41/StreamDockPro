using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Globalization;
using System.Linq;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Windows;
using CommunityToolkit.Mvvm.ComponentModel;
using Newtonsoft.Json.Linq;
using StreamDockWinUI.Models;
using StreamDockWinUI.Services;
using Application = System.Windows.Application;

namespace StreamDockWinUI.ViewModels
{
    public class DiskMetricItem
    {
        public string Mount { get; set; } = string.Empty;
        public double UsedGb { get; set; }
        public double TotalGb { get; set; }
        public double UsagePercent { get; set; }
        public string SummaryText => $"{UsedGb:0.0} / {TotalGb:0.0} GB ({Math.Round(UsagePercent)}%)";
        public string AccentHex => UsagePercent >= 90 ? "#FF453A" : (UsagePercent >= 75 ? "#FF9F0A" : "#30D158");
    }

    public partial class MainViewModel
    {
        // ── Floating Deck Connection & Live State ─────────────────────────────────
        [ObservableProperty] private bool _isServerConnected;
        [ObservableProperty] private bool _isTikTokLiveStreaming;
        [ObservableProperty] private bool _isTikTokRecording;
        [ObservableProperty] private bool _isPcMutedLive;
        [ObservableProperty] private bool _isSpotifyMutedLive;

        public bool IsAnyLiveStreaming => IsObsLiveStreaming || IsTikTokLiveStreaming;
        public bool IsAnyRecording => IsObsRecording || IsTikTokRecording;

        public string FloatingHeaderSubtitle =>
            IsServerConnected
                ? (!string.IsNullOrWhiteSpace(ObsCurrentSceneLive)
                    ? $"Stream Dock Pro PC · {ObsCurrentSceneLive}"
                    : "Stream Dock Pro PC")
                : "Reconectando…";

        partial void OnIsServerConnectedChanged(bool value) => OnPropertyChanged(nameof(FloatingHeaderSubtitle));
        partial void OnIsTikTokLiveStreamingChanged(bool value) => OnPropertyChanged(nameof(IsAnyLiveStreaming));
        partial void OnIsTikTokRecordingChanged(bool value) => OnPropertyChanged(nameof(IsAnyRecording));

        // Cached snapshots for unified live tally across OBS, SE.Live, TikTok LIVE Studio, and Audio Mixer
        private JObject? _latestTikTokStatePayload;
        private string _latestDefaultOutputId = string.Empty;
        private string _latestDefaultInputId = string.Empty;
        private readonly Dictionary<string, string> _obsCanvasScenesLive = new(StringComparer.OrdinalIgnoreCase);
        private readonly Dictionary<string, bool> _obsSourceVisibilityLive = new(StringComparer.OrdinalIgnoreCase);
        private readonly Dictionary<string, bool> _obsMultistreamTargetsLive = new(StringComparer.OrdinalIgnoreCase);

        // ── Monitor PC Telemetry Properties ───────────────────────────────────────
        [ObservableProperty] private bool _hasSystemMetrics;
        [ObservableProperty] private string _monitorUpdatedTimeText = "Esperando métricas…";

        [ObservableProperty] private string _cpuModelName = "Procesador";
        [ObservableProperty] private string _cpuBrandBadge = "CPU";
        [ObservableProperty] private string _cpuAccentHex = "#38BDF8";
        [ObservableProperty] private double _cpuUsagePercent;
        [ObservableProperty] private string _cpuUsageText = "0%";
        [ObservableProperty] private string _cpuMetaText = "0 núcleos";
        [ObservableProperty] private string _cpuTempText = string.Empty;
        [ObservableProperty] private bool _hasCpuTemp;
        [ObservableProperty] private string _cpuTempChipBg = "#242428";
        [ObservableProperty] private string _cpuFreqText = string.Empty;
        [ObservableProperty] private bool _hasCpuFreq;
        [ObservableProperty] private string _cpuCoresChipText = "0 cores";

        [ObservableProperty] private bool _gpuAvailable;
        [ObservableProperty] private string _gpuModelName = "GPU";
        [ObservableProperty] private string _gpuBrandBadge = "GPU";
        [ObservableProperty] private string _gpuAccentHex = "#76B900";
        [ObservableProperty] private double _gpuUsagePercent;
        [ObservableProperty] private string _gpuUsageText = "—";
        [ObservableProperty] private string _gpuTempText = string.Empty;
        [ObservableProperty] private bool _hasGpuTemp;
        [ObservableProperty] private string _gpuTempChipBg = "#242428";
        [ObservableProperty] private string _gpuPowerText = string.Empty;
        [ObservableProperty] private bool _hasGpuPower;
        [ObservableProperty] private string _gpuFanText = string.Empty;
        [ObservableProperty] private bool _hasGpuFan;
        [ObservableProperty] private string _gpuClockText = string.Empty;
        [ObservableProperty] private bool _hasGpuClock;
        [ObservableProperty] private bool _hasGpuVram;
        [ObservableProperty] private string _gpuVramText = string.Empty;
        [ObservableProperty] private double _gpuVramPercent;

        [ObservableProperty] private double _ramUsagePercent;
        [ObservableProperty] private string _ramUsageText = "0%";
        [ObservableProperty] private string _ramMetaText = "0.0 / 0.0 GB";

        [ObservableProperty] private string _netDownloadText = "0 KB/s";
        [ObservableProperty] private string _netUploadText = "0 KB/s";
        [ObservableProperty] private string _uptimeText = "0m";
        [ObservableProperty] private string _processCountText = "0";

        public ObservableCollection<DiskMetricItem> SystemDisks { get; } = new();

        private const int SparklineHistoryLimit = 30;
        private readonly List<double> _cpuHistory = new();
        private readonly List<double> _gpuHistory = new();
        private readonly List<double> _ramHistory = new();

        public IReadOnlyList<double> CpuHistory => _cpuHistory;
        public IReadOnlyList<double> GpuHistory => _gpuHistory;
        public IReadOnlyList<double> RamHistory => _ramHistory;

        public event Action? SystemMetricsUpdated;
        public event Action<string>? FloatingToastRequested;

        public void NotifyObsChipsChanged()
        {
            OnPropertyChanged(nameof(IsAnyLiveStreaming));
            OnPropertyChanged(nameof(IsAnyRecording));
            OnPropertyChanged(nameof(FloatingHeaderSubtitle));
        }

        public void UpdateTikTokLiveTallySnapshot(JObject payload)
        {
            _latestTikTokStatePayload = payload;
            bool connected = payload["connected"]?.Value<bool>() ?? false;
            int streamStatus = payload["stream_status"]?.Value<int>() ?? 0;
            bool recording = payload["recording"]?.Value<bool>() ?? false;
            IsTikTokLiveStreaming = connected && streamStatus == 1;
            IsTikTokRecording = connected && recording;
            RefreshGridLiveTally();
        }

        public void UpdateAudioMixerTallyIds(string defaultOutId, string defaultInId)
        {
            _latestDefaultOutputId = defaultOutId ?? string.Empty;
            _latestDefaultInputId = defaultInId ?? string.Empty;
            RefreshGridLiveTally();
        }

        public void RefreshGridLiveTally()
        {
            if (GridButtons == null || GridButtons.Count == 0) return;

            var tt = _latestTikTokStatePayload;
            bool ttConnected = tt?["connected"]?.Value<bool>() ?? false;
            string ttActiveScene = tt?["active_scene"]?.ToString() ?? string.Empty;
            int ttStreamStatus = tt?["stream_status"]?.Value<int>() ?? 0;
            bool ttRecording = tt?["recording"]?.Value<bool>() ?? false;
            bool ttMicMuted = tt?["mic_muted"]?.Value<bool>() ?? false;
            bool ttAudioMuted = tt?["audio_muted"]?.Value<bool>() ?? false;
            string ttCurrentSound = tt?["current_sound"]?.ToString() ?? string.Empty;
            string ttPlayingVibe = tt?["playing_vibe"]?.ToString() ?? string.Empty;
            bool ttViewerWishes = tt?["viewer_wishes_ongoing"]?.Value<bool>() ?? false;
            string ttActiveCamEffect = tt?["active_effect_id"]?.ToString() ?? string.Empty;
            string ttActiveAudioFilter = tt?["active_audio_filter"]?.ToString() ?? string.Empty;

            // Build quick lookup of TikTok source visibility and mic/audio mute states
            var ttSourceVisible = new Dictionary<string, bool>(StringComparer.OrdinalIgnoreCase);
            var ttMicMuteByName = new Dictionary<string, bool>(StringComparer.OrdinalIgnoreCase);
            var ttAudioMuteByName = new Dictionary<string, bool>(StringComparer.OrdinalIgnoreCase);

            if (ttConnected && tt != null)
            {
                if (tt["scenes"] is JArray scenesArr)
                {
                    foreach (var sObj in scenesArr.OfType<JObject>())
                    {
                        var sName = sObj["name"]?.ToString() ?? string.Empty;
                        if (sObj["sources"] is JArray srcs)
                        {
                            foreach (var src in srcs.OfType<JObject>())
                            {
                                var val = src["value"]?.ToString() ?? string.Empty;
                                var lbl = src["label"]?.ToString() ?? string.Empty;
                                bool vis = src["visible"]?.Value<bool>() ?? true;
                                if (!string.IsNullOrWhiteSpace(val))
                                    ttSourceVisible[$"{sName}|{val}"] = vis;
                                if (!string.IsNullOrWhiteSpace(lbl))
                                    ttSourceVisible[$"{sName}|label:{lbl}"] = vis;
                            }
                        }
                    }
                }
                if (tt["mic_list"] is JArray mics)
                {
                    foreach (var m in mics.OfType<JObject>())
                    {
                        var name = m["name"]?.ToString() ?? m["label"]?.ToString() ?? string.Empty;
                        var id = m["id"]?.ToString() ?? m["value"]?.ToString() ?? string.Empty;
                        bool muted = m["muted"]?.Value<bool>() ?? false;
                        if (!string.IsNullOrWhiteSpace(name)) ttMicMuteByName[name] = muted;
                        if (!string.IsNullOrWhiteSpace(id)) ttMicMuteByName[id] = muted;
                    }
                }
                if (tt["audio_list"] is JArray auds)
                {
                    foreach (var a in auds.OfType<JObject>())
                    {
                        var name = a["name"]?.ToString() ?? a["label"]?.ToString() ?? string.Empty;
                        var id = a["id"]?.ToString() ?? a["value"]?.ToString() ?? string.Empty;
                        bool muted = a["muted"]?.Value<bool>() ?? false;
                        if (!string.IsNullOrWhiteSpace(name)) ttAudioMuteByName[name] = muted;
                        if (!string.IsNullOrWhiteSpace(id)) ttAudioMuteByName[id] = muted;
                    }
                }
            }

            foreach (var btn in GridButtons)
            {
                var at = btn.ActionType?.Trim().ToUpperInvariant() ?? string.Empty;
                var rawAv = btn.ActionValue?.Trim() ?? string.Empty;
                var av = rawAv.ToUpperInvariant();

                string tallyKind = "NONE";
                string tallyBadge = string.Empty;

                // 1) OBS Studio + StreamElements SE.Live Multi-Canvas Live Tally
                if (at is "OBS_SCENE_SWITCH" or "OBS_CONTROL")
                {
                    if ((av == "START_STREAM" || av == "STOP_STREAM" || av == "TOGGLE_STREAM") && IsObsLiveStreaming)
                    {
                        tallyKind = "LIVE";
                        tallyBadge = "LIVE";
                    }
                    else if ((av == "START_RECORD" || av == "STOP_RECORD" || av == "TOGGLE_RECORD") && IsObsRecording)
                    {
                        tallyKind = "REC";
                        tallyBadge = "REC";
                    }
                    else if (av.StartsWith("SELIVE_SCENE:", StringComparison.Ordinal))
                    {
                        var parts = rawAv["SELIVE_SCENE:".Length..].Split('|', 2);
                        if (parts.Length == 2)
                        {
                            var canvasName = parts[0].Trim();
                            var sceneName = parts[1].Trim();
                            if (_obsCanvasScenesLive.TryGetValue(canvasName, out var activeCanvasScene) &&
                                string.Equals(activeCanvasScene, sceneName, StringComparison.OrdinalIgnoreCase))
                            {
                                tallyKind = "ACTIVE";
                                tallyBadge = "ACTIVA";
                            }
                        }
                    }
                    else if (av.StartsWith("SELIVE_SOURCE_TOGGLE:", StringComparison.Ordinal))
                    {
                        var key = rawAv["SELIVE_SOURCE_TOGGLE:".Length..].Trim();
                        if (_obsSourceVisibilityLive.TryGetValue(key, out bool vis) && vis)
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ON";
                        }
                    }
                    else if (av.StartsWith("SOURCE_TOGGLE:", StringComparison.Ordinal))
                    {
                        var key = rawAv["SOURCE_TOGGLE:".Length..].Trim();
                        if (_obsSourceVisibilityLive.TryGetValue(key, out bool vis) && vis)
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ON";
                        }
                        else
                        {
                            // Fallback tally si una fuente legacy apunta a una fuente de SE.Live
                            var parts = key.Split('|', 2);
                            if (parts.Length == 2)
                            {
                                var srcTail = "|" + parts[1].Trim();
                                var matched = _obsSourceVisibilityLive.FirstOrDefault(kv =>
                                    kv.Key.EndsWith(srcTail, StringComparison.OrdinalIgnoreCase));
                                if (!string.IsNullOrEmpty(matched.Key) && matched.Value)
                                {
                                    tallyKind = "ACTIVE";
                                    tallyBadge = "ON";
                                }
                            }
                        }
                    }
                    else if (av.StartsWith("SELIVE_MULTISTREAM_TOGGLE:", StringComparison.Ordinal))
                    {
                        var targetName = rawAv["SELIVE_MULTISTREAM_TOGGLE:".Length..].Trim();
                        if (_obsMultistreamTargetsLive.TryGetValue(targetName, out bool enabled) && enabled)
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ON";
                        }
                    }
                    else if (!string.IsNullOrWhiteSpace(ObsCurrentSceneLive))
                    {
                        var targetScene = av.StartsWith("SWITCH_SCENE:", StringComparison.Ordinal)
                            ? rawAv["SWITCH_SCENE:".Length..].Trim()
                            : (av.StartsWith("SCENE:", StringComparison.Ordinal)
                                ? rawAv["SCENE:".Length..].Trim()
                                : rawAv);
                        if (!string.IsNullOrWhiteSpace(targetScene) &&
                            !av.StartsWith("SELIVE_", StringComparison.Ordinal) &&
                            string.Equals(targetScene, ObsCurrentSceneLive, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ACTIVA";
                        }
                    }
                }
                // 2) TikTok LIVE Studio Live Tally
                else if (at == "TIKTOK_LIVE_STUDIO" && ttConnected)
                {
                    if (av == "LIVE_START_END" && ttStreamStatus == 1)
                    {
                        tallyKind = "LIVE";
                        tallyBadge = "LIVE";
                    }
                    else if (av == "RECORD" && ttRecording)
                    {
                        tallyKind = "REC";
                        tallyBadge = "REC";
                    }
                    else if (av.StartsWith("SCENE:", StringComparison.Ordinal))
                    {
                        var targetScene = rawAv["SCENE:".Length..].Trim();
                        if (!string.IsNullOrWhiteSpace(ttActiveScene) &&
                            string.Equals(targetScene, ttActiveScene, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ACTIVA";
                        }
                    }
                    else if (av.StartsWith("SOURCE_TOGGLE:", StringComparison.Ordinal))
                    {
                        var parts = rawAv["SOURCE_TOGGLE:".Length..].Split('|');
                        if (parts.Length >= 2)
                        {
                            var key = $"{parts[0].Trim()}|{parts[1].Trim()}";
                            if (ttSourceVisible.TryGetValue(key, out bool vis) && vis)
                            {
                                tallyKind = "ACTIVE";
                                tallyBadge = "ON";
                            }
                        }
                    }
                    else if (av == "MIC_MUTE" || av.StartsWith("MIC_MUTE:", StringComparison.Ordinal))
                    {
                        bool muted = ttMicMuted;
                        if (av.StartsWith("MIC_MUTE:", StringComparison.Ordinal))
                        {
                            var micKey = rawAv["MIC_MUTE:".Length..].Trim();
                            if (ttMicMuteByName.TryGetValue(micKey, out bool specific))
                                muted = specific;
                        }
                        if (muted)
                        {
                            tallyKind = "MUTED";
                            tallyBadge = "MUTE";
                        }
                    }
                    else if (av == "AUDIO_MUTE" || av.StartsWith("AUDIO_MUTE:", StringComparison.Ordinal))
                    {
                        bool muted = ttAudioMuted;
                        if (av.StartsWith("AUDIO_MUTE:", StringComparison.Ordinal))
                        {
                            var audKey = rawAv["AUDIO_MUTE:".Length..].Trim();
                            if (ttAudioMuteByName.TryGetValue(audKey, out bool specific))
                                muted = specific;
                        }
                        if (muted)
                        {
                            tallyKind = "MUTED";
                            tallyBadge = "MUTE";
                        }
                    }
                    else if (av.StartsWith("SOUND_EFFECT:", StringComparison.Ordinal))
                    {
                        var sfxId = rawAv["SOUND_EFFECT:".Length..].Split('|')[0].Trim();
                        if (!string.IsNullOrWhiteSpace(ttCurrentSound) &&
                            string.Equals(sfxId, ttCurrentSound, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "PLAY";
                        }
                    }
                    else if (av.StartsWith("VIBE:", StringComparison.Ordinal))
                    {
                        var vibeId = rawAv["VIBE:".Length..].Split('|')[0].Trim();
                        if (!string.IsNullOrWhiteSpace(ttPlayingVibe) &&
                            string.Equals(vibeId, ttPlayingVibe, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ON";
                        }
                    }
                    else if (av == "VIEWER_WISHES" && ttViewerWishes)
                    {
                        tallyKind = "ACTIVE";
                        tallyBadge = "ON";
                    }
                    else if (av.StartsWith("CAMERA_EFFECT:", StringComparison.Ordinal))
                    {
                        var effId = rawAv["CAMERA_EFFECT:".Length..].Split('|')[0].Trim();
                        if (!string.IsNullOrWhiteSpace(ttActiveCamEffect) &&
                            string.Equals(effId, ttActiveCamEffect, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ON";
                        }
                    }
                    else if (av.StartsWith("AUDIO_FILTER:", StringComparison.Ordinal))
                    {
                        var fltId = rawAv["AUDIO_FILTER:".Length..].Split('|')[0].Trim();
                        if (!string.IsNullOrWhiteSpace(ttActiveAudioFilter) &&
                            string.Equals(fltId, ttActiveAudioFilter, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ON";
                        }
                    }
                }
                // 3) Audio Mixer & Mic Live Tally + Audio Slider Tile Levels
                else if (at == "AUDIO_MIXER" || av.Contains("MIC_MUTE") || btn.IsAudioSliderTile)
                {
                    if ((av == "TOGGLE_MIC_MUTE" || av.Contains("MIC_MUTE")) && !btn.IsAudioSliderTile && IsMicMutedLive)
                    {
                        tallyKind = "MUTED";
                        tallyBadge = "MUTE";
                    }
                    else if (av.StartsWith("DEVICE_MUTE:", StringComparison.Ordinal))
                    {
                        var target = rawAv["DEVICE_MUTE:".Length..].Trim();
                        var dev = AudioOutputs.Concat(AudioInputs).FirstOrDefault(d =>
                            string.Equals(d.Id, target, StringComparison.OrdinalIgnoreCase) ||
                            string.Equals(d.Name, target, StringComparison.OrdinalIgnoreCase));
                        if (dev?.Muted == true)
                        {
                            tallyKind = "MUTED";
                            tallyBadge = "MUTE";
                        }
                    }
                    else if (av.StartsWith("APP_MUTE:", StringComparison.Ordinal))
                    {
                        var target = rawAv["APP_MUTE:".Length..].Trim();
                        var sess = AudioSessions.FirstOrDefault(s =>
                            string.Equals(s.EffectiveTarget, target, StringComparison.OrdinalIgnoreCase) ||
                            string.Equals(s.DisplayName, target, StringComparison.OrdinalIgnoreCase));
                        if (sess?.Muted == true)
                        {
                            tallyKind = "MUTED";
                            tallyBadge = "MUTE";
                        }
                    }
                    else if (av.StartsWith("SET_AUDIO_OUTPUT:", StringComparison.Ordinal))
                    {
                        var id = rawAv["SET_AUDIO_OUTPUT:".Length..].Trim();
                        if (!string.IsNullOrWhiteSpace(_latestDefaultOutputId) &&
                            string.Equals(id, _latestDefaultOutputId, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ACTIVO";
                        }
                    }
                    else if (av.StartsWith("SET_AUDIO_INPUT:", StringComparison.Ordinal))
                    {
                        var id = rawAv["SET_AUDIO_INPUT:".Length..].Trim();
                        if (!string.IsNullOrWhiteSpace(_latestDefaultInputId) &&
                            string.Equals(id, _latestDefaultInputId, StringComparison.OrdinalIgnoreCase))
                        {
                            tallyKind = "ACTIVE";
                            tallyBadge = "ACTIVO";
                        }
                    }

                    if (btn.IsAudioSliderTile)
                    {
                        if (av == "VOLUME_SLIDER_MIC" || av.StartsWith("VOLUME_SLIDER_MIC:", StringComparison.Ordinal))
                        {
                            if (!IsRecentlyDragged("mic:DEFAULT_MIC"))
                                btn.AudioSliderPercent = MicVolumePercent;
                            btn.AudioSliderMuted = IsMicMutedLive;
                        }
                        else if (av.StartsWith("VOLUME_SLIDER_DEVICE:", StringComparison.Ordinal))
                        {
                            var target = rawAv["VOLUME_SLIDER_DEVICE:".Length..].Trim();
                            var dev = AudioOutputs.Concat(AudioInputs).FirstOrDefault(d =>
                                string.Equals(d.Id, target, StringComparison.OrdinalIgnoreCase) ||
                                string.Equals(d.Name, target, StringComparison.OrdinalIgnoreCase));
                            if (dev != null)
                            {
                                if (!IsRecentlyDragged($"dev:{target}"))
                                    btn.AudioSliderPercent = dev.VolumePercent;
                                btn.AudioSliderMuted = dev.Muted;
                            }
                        }
                        else if (av.StartsWith("VOLUME_SLIDER_APP:", StringComparison.Ordinal))
                        {
                            var target = rawAv["VOLUME_SLIDER_APP:".Length..].Trim();
                            var sess = AudioSessions.FirstOrDefault(s =>
                                string.Equals(s.EffectiveTarget, target, StringComparison.OrdinalIgnoreCase) ||
                                string.Equals(s.DisplayName, target, StringComparison.OrdinalIgnoreCase));
                            if (sess != null)
                            {
                                if (!IsRecentlyDragged($"app:{target}"))
                                    btn.AudioSliderPercent = sess.VolumePercent;
                                btn.AudioSliderMuted = sess.Muted;
                            }
                        }
                    }
                }

                btn.LiveTallyKind = tallyKind;
                btn.LiveTallyBadge = tallyBadge;
                btn.IsLiveTallyActive = tallyKind != "NONE";
            }
        }

        // ── Direct Floating Deck Action Dispatch (1:1 Web Deck behavior) ──────────
        public async Task<bool> ExecuteFloatingActionAsync(
            ButtonModel btn,
            string? actionTypeOverride = null,
            string? actionValueOverride = null,
            string eventKind = "press",
            Action<string>? onNavigateSpecialPanel = null)
        {
            var type = (actionTypeOverride ?? btn.ActionType ?? string.Empty).Trim();
            var value = (actionValueOverride ?? btn.ActionValue ?? string.Empty).Trim();
            if (string.IsNullOrWhiteSpace(type) || string.Equals(type, "NONE", StringComparison.OrdinalIgnoreCase))
                return false;

            if (string.Equals(type, "NAVIGATE", StringComparison.OrdinalIgnoreCase))
            {
                if (!string.Equals(eventKind, "press", StringComparison.OrdinalIgnoreCase))
                    return true;

                if (value.StartsWith("PANEL:", StringComparison.OrdinalIgnoreCase))
                {
                    onNavigateSpecialPanel?.Invoke(value);
                    return true;
                }

                var targetProfile = Profiles.FirstOrDefault(p =>
                    string.Equals(p.Id, value, StringComparison.OrdinalIgnoreCase) ||
                    string.Equals(p.Name, value, StringComparison.OrdinalIgnoreCase));
                if (targetProfile != null)
                {
                    SelectedProfile = targetProfile;
                    FloatingToastRequested?.Invoke($"Perfil: {targetProfile.Name}");
                }
                return true;
            }

            var payloadObj = new Dictionary<string, object?>
            {
                ["profile_id"] = btn.ProfileId,
                ["position"] = btn.Position,
                ["action_type"] = type,
                ["action_value"] = value,
                ["event"] = eventKind
            };

            if (string.Equals(type, "MULTI_ACTION", StringComparison.OrdinalIgnoreCase) && btn.MacroSteps.Count > 0)
            {
                payloadObj["macro_steps"] = btn.MacroSteps.Select(s => new
                {
                    action_type = s.ActionType,
                    action_value = s.ActionValue,
                    delay_ms = s.DelayMs
                }).ToList();
            }

            var sent = await _webSocketService.SendMessageAsync(new
            {
                type = "action",
                uuid = string.IsNullOrWhiteSpace(SelectedClientUuid) ? "PC-FLOATING-DECK" : SelectedClientUuid,
                timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                payload = payloadObj
            });

            if (sent)
            {
                if (string.Equals(eventKind, "press", StringComparison.OrdinalIgnoreCase))
                {
                    await TryTriggerAutoSwitchForButtonAsync(btn);
                }
                return true;
            }

            // Local fallback when Rust WebSocket server is temporarily offline
            if (string.Equals(type, "MEDIA_CONTROL", StringComparison.OrdinalIgnoreCase) &&
                SpotifyController.IsSpotifyAction(value))
            {
                var (ok, msg) = SpotifyController.ExecuteAction(value);
                if (!ok) FloatingToastRequested?.Invoke(msg);
                return ok;
            }

            if ((string.Equals(type, "LAUNCH_APP", StringComparison.OrdinalIgnoreCase) ||
                 string.Equals(type, "SYSTEM_COMMAND", StringComparison.OrdinalIgnoreCase)) &&
                WindowController.IsWindowAction(value))
            {
                var (ok, msg) = WindowController.ExecuteWindowAction(value);
                if (!ok) FloatingToastRequested?.Invoke(msg);
                return ok;
            }

            if (string.Equals(type, "OBS_SCENE_SWITCH", StringComparison.OrdinalIgnoreCase))
            {
                int portNumber = int.TryParse(ObsPort, out var p) ? p : 4455;
                var (ok, msg) = await ObsWebSocketClient.ExecuteActionAsync(ObsHost, portNumber, ObsPassword, value);
                if (!ok) FloatingToastRequested?.Invoke(msg);
                return ok;
            }

            FloatingToastRequested?.Invoke("Servidor local desconectado");
            return false;
        }

        public async Task SendAudioSliderLevelAsync(string actionValue, int percent)
        {
            var raw = (actionValue ?? string.Empty).Trim();
            var upper = raw.ToUpperInvariant();
            int clamped = Math.Clamp(percent, 0, 100);

            if (upper == "VOLUME_SLIDER_MIC" || upper.StartsWith("VOLUME_SLIDER_MIC:", StringComparison.Ordinal))
            {
                _recentAudioDragUtc["mic:DEFAULT_MIC"] = DateTime.UtcNow;
                await _webSocketService.SendMessageAsync(new
                {
                    type = "set_mic_volume",
                    uuid = SelectedClientUuid,
                    payload = new { volume = clamped }
                });
            }
            else if (upper.StartsWith("VOLUME_SLIDER_DEVICE:", StringComparison.Ordinal))
            {
                var target = raw["VOLUME_SLIDER_DEVICE:".Length..].Trim();
                _recentAudioDragUtc[$"dev:{target}"] = DateTime.UtcNow;
                await _webSocketService.SendMessageAsync(new
                {
                    type = "set_device_volume",
                    uuid = SelectedClientUuid,
                    payload = new { device_id = target, volume = clamped }
                });
            }
            else if (upper.StartsWith("VOLUME_SLIDER_APP:", StringComparison.Ordinal))
            {
                var target = raw["VOLUME_SLIDER_APP:".Length..].Trim();
                _recentAudioDragUtc[$"app:{target}"] = DateTime.UtcNow;
                await SetAppVolumeAsync(target, clamped);
            }
        }

        public async Task ToggleAudioSliderMuteAsync(string actionValue)
        {
            var raw = (actionValue ?? string.Empty).Trim();
            var upper = raw.ToUpperInvariant();

            if (upper == "VOLUME_SLIDER_MIC" || upper.StartsWith("VOLUME_SLIDER_MIC:", StringComparison.Ordinal))
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "toggle_mic_mute",
                    uuid = SelectedClientUuid,
                    payload = new { }
                });
            }
            else if (upper.StartsWith("VOLUME_SLIDER_DEVICE:", StringComparison.Ordinal))
            {
                var target = raw["VOLUME_SLIDER_DEVICE:".Length..].Trim();
                await _webSocketService.SendMessageAsync(new
                {
                    type = "toggle_device_mute",
                    uuid = SelectedClientUuid,
                    payload = new { device_id = target }
                });
            }
            else if (upper.StartsWith("VOLUME_SLIDER_APP:", StringComparison.Ordinal))
            {
                var target = raw["VOLUME_SLIDER_APP:".Length..].Trim();
                await _webSocketService.SendMessageAsync(new
                {
                    type = "toggle_app_mute",
                    uuid = SelectedClientUuid,
                    payload = new { process_name = target }
                });
            }
        }

        public async Task ToggleCustomVolumeBarMuteAsync(CustomVolumeBarModel? bar)
        {
            if (bar == null) return;
            var kind = (bar.Kind ?? "output").ToLowerInvariant();
            if (kind == "mic")
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "toggle_mic_mute",
                    uuid = SelectedClientUuid,
                    payload = new { }
                });
            }
            else if (kind == "app")
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "toggle_app_mute",
                    uuid = SelectedClientUuid,
                    payload = new { process_name = bar.Target }
                });
            }
            else
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "toggle_device_mute",
                    uuid = SelectedClientUuid,
                    payload = new { device_id = bar.Target }
                });
            }
            bar.Muted = !bar.Muted;
        }

        public async Task RequestSystemMetricsAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "get_system_metrics",
                uuid = string.IsNullOrWhiteSpace(SelectedClientUuid) ? "PC-FLOATING-DECK" : SelectedClientUuid,
                timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                payload = new { }
            });
        }

        public async Task RefreshFloatingPanelTelemetryAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "get_live_state",
                uuid = string.IsNullOrWhiteSpace(SelectedClientUuid) ? "PC-FLOATING-DECK" : SelectedClientUuid,
                payload = new { }
            });

            if (HasPcVolumeBarInProfile || HasSpotifyVolumeBarInProfile)
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "get_audio_state",
                    uuid = SelectedClientUuid,
                    payload = new { }
                });
            }
            if (HasVoicemeeterVolumeBarInProfile)
            {
                await RequestVoicemeeterStateAsync();
            }
            if (HasCustomVolumeBars || GridButtons.Any(b => b.IsAudioSliderTile || string.Equals(b.ActionType, "AUDIO_MIXER", StringComparison.OrdinalIgnoreCase)))
            {
                await RefreshAudioMixerAsync();
            }
            if (GridButtons.Any(b => string.Equals(b.ActionType, "TIKTOK_LIVE_STUDIO", StringComparison.OrdinalIgnoreCase)))
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "tiktok_get_state",
                    uuid = SelectedClientUuid,
                    payload = new { }
                });
            }
        }

        private void HandleAudioStatePayload(JObject payload)
        {
            Application.Current?.Dispatcher?.Invoke(() =>
            {
                if (payload["pc_volume_percent"] != null)
                {
                    _isRefreshingVolumeSliders = true;
                    PcVolumeLevel = Math.Clamp(payload["pc_volume_percent"]!.Value<int>(), 0, 100);
                    _isRefreshingVolumeSliders = false;
                }
                if (payload["pc_muted"] != null)
                    IsPcMutedLive = payload["pc_muted"]!.Value<bool>();

                if (payload["spotify_volume_percent"] != null)
                {
                    _isRefreshingVolumeSliders = true;
                    SpotifyVolumeLevel = Math.Clamp(payload["spotify_volume_percent"]!.Value<int>(), 0, 100);
                    _isRefreshingVolumeSliders = false;
                }
                if (payload["spotify_muted"] != null)
                    IsSpotifyMutedLive = payload["spotify_muted"]!.Value<bool>();
            });
        }

        private void HandleSystemMetricsPayload(JObject m)
        {
            Application.Current?.Dispatcher?.Invoke(() =>
            {
                HasSystemMetrics = true;
                MonitorUpdatedTimeText = $"Stream Dock Pro PC · {DateTime.Now:HH:mm:ss}";

                // CPU
                string rawCpu = m["cpu_name"]?.ToString() ?? "Procesador";
                var (cpuBadge, cpuAccent) = DetectCpuBrand(rawCpu);
                double cpuPct = Math.Clamp(m["cpu_usage_percent"]?.Value<double>() ?? 0, 0, 100);
                uint cpuCores = m["cpu_cores"]?.Value<uint>() ?? 0;
                uint cpuFreq = m["cpu_freq_mhz"]?.Value<uint>() ?? 0;
                double? cpuTemp = m["cpu_temp_c"]?.Type == JTokenType.Null ? null : m["cpu_temp_c"]?.Value<double?>();

                CpuModelName = CleanHardwareName(rawCpu);
                CpuBrandBadge = cpuBadge;
                CpuAccentHex = cpuAccent;
                CpuUsagePercent = cpuPct;
                CpuUsageText = $"{Math.Round(cpuPct)}%";
                string ghz = cpuFreq > 0 ? $"{cpuFreq / 1000.0:0.00} GHz" : string.Empty;
                CpuMetaText = string.IsNullOrEmpty(ghz) ? $"{cpuCores} núcleos" : $"{cpuCores} núcleos · {ghz}";
                CpuCoresChipText = $"🧩 {cpuCores} cores";
                HasCpuFreq = !string.IsNullOrEmpty(ghz);
                CpuFreqText = $"⚡ {ghz}";
                HasCpuTemp = cpuTemp.HasValue;
                if (cpuTemp.HasValue)
                {
                    CpuTempText = $"🌡️ {Math.Round(cpuTemp.Value)}°C";
                    CpuTempChipBg = TempChipBgHex(cpuTemp.Value);
                }
                PushMetricHistory(_cpuHistory, cpuPct);

                // GPU
                bool gpuAvail = m["gpu_available"]?.Value<bool>() ?? false;
                GpuAvailable = gpuAvail;
                if (gpuAvail)
                {
                    string rawGpu = m["gpu_name"]?.ToString() ?? "GPU";
                    var (gpuBadge, gpuAccent) = DetectGpuBrand(rawGpu);
                    double? gpuPct = m["gpu_usage_percent"]?.Type == JTokenType.Null ? null : m["gpu_usage_percent"]?.Value<double?>();
                    double? gpuTemp = m["gpu_temp_c"]?.Type == JTokenType.Null ? null : m["gpu_temp_c"]?.Value<double?>();
                    double? gpuPower = m["gpu_power_watts"]?.Type == JTokenType.Null ? null : m["gpu_power_watts"]?.Value<double?>();
                    uint? gpuFan = m["gpu_fan_percent"]?.Type == JTokenType.Null ? null : m["gpu_fan_percent"]?.Value<uint?>();
                    uint? gpuClock = m["gpu_clock_mhz"]?.Type == JTokenType.Null ? null : m["gpu_clock_mhz"]?.Value<uint?>();
                    ulong? vramUsed = m["gpu_vram_used_mb"]?.Type == JTokenType.Null ? null : m["gpu_vram_used_mb"]?.Value<ulong?>();
                    ulong? vramTotal = m["gpu_vram_total_mb"]?.Type == JTokenType.Null ? null : m["gpu_vram_total_mb"]?.Value<ulong?>();

                    GpuModelName = CleanHardwareName(rawGpu);
                    GpuBrandBadge = gpuBadge;
                    GpuAccentHex = gpuAccent;
                    GpuUsagePercent = gpuPct.HasValue ? Math.Clamp(gpuPct.Value, 0, 100) : 0;
                    GpuUsageText = gpuPct.HasValue ? $"{Math.Round(gpuPct.Value)}%" : "—";

                    HasGpuTemp = gpuTemp.HasValue;
                    if (gpuTemp.HasValue)
                    {
                        GpuTempText = $"🌡️ {Math.Round(gpuTemp.Value)}°C";
                        GpuTempChipBg = TempChipBgHex(gpuTemp.Value);
                    }
                    HasGpuPower = gpuPower.HasValue;
                    if (gpuPower.HasValue) GpuPowerText = $"⚡ {Math.Round(gpuPower.Value)} W";
                    HasGpuFan = gpuFan.HasValue;
                    if (gpuFan.HasValue) GpuFanText = $"🌀 {gpuFan.Value}%";
                    HasGpuClock = gpuClock.HasValue;
                    if (gpuClock.HasValue) GpuClockText = $"⏱️ {gpuClock.Value} MHz";

                    HasGpuVram = vramUsed.HasValue && vramTotal.HasValue && vramTotal.Value > 0;
                    if (HasGpuVram)
                    {
                        double usedGb = vramUsed!.Value / 1024.0;
                        double totalGb = vramTotal!.Value / 1024.0;
                        double pct = Math.Clamp((double)vramUsed.Value / vramTotal.Value * 100.0, 0, 100);
                        GpuVramPercent = pct;
                        GpuVramText = $"{usedGb:0.0} / {totalGb:0.0} GB ({Math.Round(pct)}%)";
                    }
                    if (gpuPct.HasValue) PushMetricHistory(_gpuHistory, gpuPct.Value);
                }

                // RAM
                ulong ramUsedMb = m["ram_used_mb"]?.Value<ulong>() ?? 0;
                ulong ramTotalMb = m["ram_total_mb"]?.Value<ulong>() ?? 0;
                double ramPct = Math.Clamp(m["ram_usage_percent"]?.Value<double>() ?? 0, 0, 100);
                RamUsagePercent = ramPct;
                RamUsageText = $"{Math.Round(ramPct)}%";
                RamMetaText = $"{ramUsedMb / 1024.0:0.0} GB en uso de {ramTotalMb / 1024.0:0.0} GB";
                PushMetricHistory(_ramHistory, ramPct);

                // Network & System
                double rxKbps = m["net_download_kbps"]?.Value<double>() ?? 0;
                double txKbps = m["net_upload_kbps"]?.Value<double>() ?? 0;
                ulong uptimeSec = m["uptime_seconds"]?.Value<ulong>() ?? 0;
                uint procCount = m["process_count"]?.Value<uint>() ?? 0;

                NetDownloadText = FormatNetworkSpeed(rxKbps);
                NetUploadText = FormatNetworkSpeed(txKbps);
                UptimeText = FormatUptime(uptimeSec);
                ProcessCountText = procCount.ToString(CultureInfo.InvariantCulture);

                // Disks
                SystemDisks.Clear();
                if (m["disks"] is JArray disksArr)
                {
                    foreach (var d in disksArr.OfType<JObject>())
                    {
                        SystemDisks.Add(new DiskMetricItem
                        {
                            Mount = d["mount"]?.ToString() ?? "?",
                            UsedGb = d["used_gb"]?.Value<double>() ?? 0,
                            TotalGb = d["total_gb"]?.Value<double>() ?? 0,
                            UsagePercent = Math.Clamp(d["usage_percent"]?.Value<double>() ?? 0, 0, 100)
                        });
                    }
                }

                SystemMetricsUpdated?.Invoke();
            });
        }

        private static void PushMetricHistory(List<double> list, double val)
        {
            list.Add(Math.Clamp(val, 0, 100));
            if (list.Count > SparklineHistoryLimit)
                list.RemoveAt(0);
        }

        private static (string badge, string accent) DetectCpuBrand(string name)
        {
            var lower = (name ?? string.Empty).ToLowerInvariant();
            if (lower.Contains("amd") || lower.Contains("ryzen") || lower.Contains("threadripper") || lower.Contains("epyc"))
                return ("AMD", "#ED1C24");
            if (lower.Contains("intel") || lower.Contains("core") || lower.Contains("xeon") || lower.Contains("pentium"))
                return ("INTEL", "#00A6FF");
            return ("CPU", "#38BDF8");
        }

        private static (string badge, string accent) DetectGpuBrand(string name)
        {
            var lower = (name ?? string.Empty).ToLowerInvariant();
            if (lower.Contains("nvidia") || lower.Contains("geforce") || lower.Contains("rtx") || lower.Contains("gtx") || lower.Contains("quadro"))
                return ("NVIDIA", "#76B900");
            if (lower.Contains("amd") || lower.Contains("radeon") || lower.Contains("rx "))
                return ("AMD", "#ED1C24");
            if (lower.Contains("intel") || lower.Contains("arc") || lower.Contains("uhd") || lower.Contains("iris"))
                return ("INTEL", "#00A6FF");
            return ("GPU", "#38BDF8");
        }

        private static string CleanHardwareName(string raw)
        {
            if (string.IsNullOrWhiteSpace(raw)) return "Desconocido";
            var cleaned = Regex.Replace(raw, @"\(R\)|\(TM\)|CPU|Processor|with Radeon Graphics", "", RegexOptions.IgnoreCase);
            return Regex.Replace(cleaned, @"\s+", " ").Trim();
        }

        private static string TempChipBgHex(double tempC)
        {
            if (tempC >= 85) return "#38FF453A";
            if (tempC >= 75) return "#38FF9F0A";
            return "#242428";
        }

        private static string FormatNetworkSpeed(double kbps)
        {
            if (kbps >= 1024.0) return $"{kbps / 1024.0:0.00} MB/s";
            return $"{Math.Round(kbps)} KB/s";
        }

        private static string FormatUptime(ulong sec)
        {
            ulong d = sec / 86400;
            ulong h = (sec % 86400) / 3600;
            ulong m = (sec % 3600) / 60;
            if (d > 0) return $"{d}d {h}h {m}m";
            if (h > 0) return $"{h}h {m}m";
            return $"{m}m";
        }
    }
}
