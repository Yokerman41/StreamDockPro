using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Microsoft.Win32;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;
using StreamDockWinUI.Models;
using StreamDockWinUI.Services;
using Application = System.Windows.Application;

namespace StreamDockWinUI.ViewModels
{
    public partial class AudioSessionItemModel : ObservableObject
    {
        [ObservableProperty] private uint _pid;
        [ObservableProperty] private string _processName = string.Empty;
        [ObservableProperty] private string _displayName = string.Empty;
        [ObservableProperty] private int _volumePercent = 100;
        [ObservableProperty] private bool _muted;
        [ObservableProperty] private double _peakLevel;
        [ObservableProperty] private int _peakPercent;
        [ObservableProperty] private string _deviceId = string.Empty;
        [ObservableProperty] private string _deviceName = string.Empty;
        [ObservableProperty] private bool _isInProfileVolumeDock;

        public bool SuppressVolumeCallback { get; set; }
        public Action<AudioSessionItemModel, int>? VolumeChangedCallback { get; set; }

        public string EffectiveTarget =>
            !string.IsNullOrWhiteSpace(ProcessName) ? ProcessName : DisplayName;
        public string MuteIcon => Muted ? "🔇" : "🔊";
        public string BarToggleText => IsInProfileVolumeDock ? "✓ En barra" : "+ Barra";
        public string DeviceHint => string.IsNullOrWhiteSpace(DeviceName) ? "Salida activa" : DeviceName;

        partial void OnMutedChanged(bool value) => OnPropertyChanged(nameof(MuteIcon));
        partial void OnIsInProfileVolumeDockChanged(bool value) => OnPropertyChanged(nameof(BarToggleText));
        partial void OnDeviceNameChanged(string value) => OnPropertyChanged(nameof(DeviceHint));
        partial void OnVolumePercentChanged(int value)
        {
            if (SuppressVolumeCallback) return;
            VolumeChangedCallback?.Invoke(this, Math.Clamp(value, 0, 100));
        }
    }

    public partial class AudioOutputDeviceModel : ObservableObject
    {
        [ObservableProperty] private string _id = string.Empty;
        [ObservableProperty] private string _name = string.Empty;
        [ObservableProperty] private bool _isDefault;
        [ObservableProperty] private string _flow = "output";
        [ObservableProperty] private int _volumePercent = 100;
        [ObservableProperty] private bool _muted;
        [ObservableProperty] private int _peakPercent;
        [ObservableProperty] private bool _isVirtual;
        [ObservableProperty] private string _deviceKind = "physical_output";
        [ObservableProperty] private bool _isInProfileVolumeDock;

        public bool SuppressVolumeCallback { get; set; }
        public Action<AudioOutputDeviceModel, int>? VolumeChangedCallback { get; set; }

        public bool IsOutput => !string.Equals(Flow, "input", StringComparison.OrdinalIgnoreCase);
        public string KindIcon => IsVirtual ? "🔌" : (IsOutput ? "🔊" : "🎙️");
        public string KindBadge => DeviceKind switch
        {
            "virtual_output" => "CABLE SALIDA",
            "virtual_input" => "CABLE ENTRADA",
            "physical_input" => "ENTRADA",
            _ => "SALIDA"
        };
        public string MuteIcon => Muted ? "🔇" : (IsOutput ? "🔊" : "🎙️");
        public string DefaultButtonText => IsDefault ? "✓ Predet." : "🎯 Usar";
        public string BarToggleText => IsInProfileVolumeDock ? "✓ En barra" : "+ Barra";

        partial void OnMutedChanged(bool value) => OnPropertyChanged(nameof(MuteIcon));
        partial void OnIsDefaultChanged(bool value) => OnPropertyChanged(nameof(DefaultButtonText));
        partial void OnIsInProfileVolumeDockChanged(bool value) => OnPropertyChanged(nameof(BarToggleText));
        partial void OnFlowChanged(string value)
        {
            OnPropertyChanged(nameof(IsOutput));
            OnPropertyChanged(nameof(KindIcon));
            OnPropertyChanged(nameof(MuteIcon));
        }
        partial void OnIsVirtualChanged(bool value) => OnPropertyChanged(nameof(KindIcon));
        partial void OnDeviceKindChanged(string value) => OnPropertyChanged(nameof(KindBadge));
        partial void OnVolumePercentChanged(int value)
        {
            if (SuppressVolumeCallback) return;
            VolumeChangedCallback?.Invoke(this, Math.Clamp(value, 0, 100));
        }
    }

    public class PairingInfoPayload
    {
        public string Host { get; set; } = "127.0.0.1";
        public int Port { get; set; } = 8081;
        public bool TlsEnabled { get; set; }
        public int? TlsPort { get; set; }
        public string? TlsFingerprint { get; set; }
        public string? TlsFingerprintColon { get; set; }
        public bool PinEnabled { get; set; }
        public string? Pin { get; set; }
        public bool RequireApproval { get; set; }
        public string AndroidQrUri { get; set; } = "streamdock://connect?host=127.0.0.1&port=8081";
        public string WebUrl { get; set; } = "http://127.0.0.1:8081/";
        public string McpUrl { get; set; } = "http://127.0.0.1:8081/mcp";
    }

    public class PairingRequestArgs
    {
        public ulong ConnId { get; set; }
        public string Uuid { get; set; } = string.Empty;
        public string DisplayName { get; set; } = string.Empty;
        public string Ip { get; set; } = string.Empty;
        public bool IsWebViewer { get; set; }
        public string VerificationCode { get; set; } = string.Empty;
    }

    public partial class MainViewModel
    {
        public event Action<PairingInfoPayload>? PairingInfoReceived;
        public event Action<PairingRequestArgs>? PairingRequestReceived;

        [ObservableProperty] private string _liveStatusBanner = "PC listo • OBS offline";
        [ObservableProperty] private bool _isObsLiveStreaming;
        [ObservableProperty] private bool _isObsRecording;
        [ObservableProperty] private string _obsCurrentSceneLive = string.Empty;
        [ObservableProperty] private string _nowPlayingBanner = string.Empty;
        [ObservableProperty] private string _defaultAudioOutputName = "Predeterminada";
        [ObservableProperty] private string _defaultAudioInputName = "Predeterminado";
        [ObservableProperty] private bool _isMicMutedLive;
        [ObservableProperty] private int _micVolumePercent = 80;
        [ObservableProperty] private bool _isMicBarInProfile;

        private bool _suppressMicVolumeCallback;
        private readonly Dictionary<string, DateTime> _recentAudioDragUtc = new(StringComparer.OrdinalIgnoreCase);

        [ObservableProperty] private ObservableCollection<AudioSessionItemModel> _audioSessions = new();
        [ObservableProperty] private ObservableCollection<AudioOutputDeviceModel> _audioOutputs = new();
        [ObservableProperty] private ObservableCollection<AudioOutputDeviceModel> _audioInputs = new();
        [ObservableProperty] private ObservableCollection<AudioOutputDeviceModel> _virtualAudioCables = new();
        [ObservableProperty] private ObservableCollection<AudioOutputDeviceModel> _physicalAudioOutputs = new();
        [ObservableProperty] private ObservableCollection<AudioOutputDeviceModel> _physicalAudioInputs = new();

        public bool HasVirtualAudioCables => VirtualAudioCables.Count > 0;
        public bool HasPhysicalAudioOutputs => PhysicalAudioOutputs.Count > 0;
        public bool HasPhysicalAudioInputs => PhysicalAudioInputs.Count > 0;
        public bool HasAudioSessions => AudioSessions.Count > 0;
        public string MicBarToggleText => IsMicBarInProfile ? "✓ Barra Mic" : "+ Barra Mic";
        public string AudioHubSummaryText =>
            $"{VirtualAudioCables.Count} cables virtuales • {PhysicalAudioOutputs.Count} salidas • {PhysicalAudioInputs.Count} micrófonos • {AudioSessions.Count} apps";

        partial void OnIsMicBarInProfileChanged(bool value) => OnPropertyChanged(nameof(MicBarToggleText));
        partial void OnMicVolumePercentChanged(int value)
        {
            if (_suppressMicVolumeCallback) return;
            var clamped = Math.Clamp(value, 0, 100);
            _recentAudioDragUtc["mic:DEFAULT_MIC"] = DateTime.UtcNow;
            _ = _webSocketService.SendMessageAsync(new
            {
                type = "set_mic_volume",
                uuid = SelectedClientUuid,
                payload = new { volume = clamped }
            });
        }

        [ObservableProperty] private string _soundboardMode = "cut";
        [ObservableProperty] private int _soundboardVolume = 85;
        [ObservableProperty] private bool _requirePairingApproval = true;
        [ObservableProperty] private int _activeWebSessionsCount;
        [ObservableProperty] private bool _isWebDeviceRegistered;
        [ObservableProperty] private string _webAccessPin = string.Empty;
        [ObservableProperty] private string _webDeviceName = "🌐 Dispositivo Web";
        [ObservableProperty] private string _webPinInput = string.Empty;
        [ObservableProperty] private string _webPinValidationError = string.Empty;
        [ObservableProperty] private bool _isEditingWebPin;

        public bool HasActiveWebSessions => ActiveWebSessionsCount > 0;
        public System.Windows.Visibility RevokeWebVisibility =>
            HasActiveWebSessions ? System.Windows.Visibility.Visible : System.Windows.Visibility.Collapsed;
        public System.Windows.Visibility WebSetupVisibility =>
            IsWebDeviceRegistered ? System.Windows.Visibility.Collapsed : System.Windows.Visibility.Visible;
        public System.Windows.Visibility WebRegisteredVisibility =>
            IsWebDeviceRegistered ? System.Windows.Visibility.Visible : System.Windows.Visibility.Collapsed;
        public System.Windows.Visibility WebPinDisplayVisibility =>
            (IsWebDeviceRegistered && !IsEditingWebPin) ? System.Windows.Visibility.Visible : System.Windows.Visibility.Collapsed;
        public System.Windows.Visibility WebChangePinVisibility =>
            (IsWebDeviceRegistered && IsEditingWebPin) ? System.Windows.Visibility.Visible : System.Windows.Visibility.Collapsed;
        public System.Windows.Visibility WebPinErrorVisibility =>
            string.IsNullOrWhiteSpace(WebPinValidationError) ? System.Windows.Visibility.Collapsed : System.Windows.Visibility.Visible;

        public string RevokeWebButtonText
        {
            get
            {
                var label = LocalizationService.Get("Str_RevokeWeb", "🔒 Revoke Web");
                return ActiveWebSessionsCount > 0 ? $"{label} ({ActiveWebSessionsCount})" : label;
            }
        }
        [ObservableProperty]
        private string _serverWebAccessUrl = string.Empty;

        [ObservableProperty]
        private string _serverTlsFingerprintColon = string.Empty;

        partial void OnServerWebAccessUrlChanged(string value)
        {
            OnPropertyChanged(nameof(WebAccessUrl));
            OnPropertyChanged(nameof(WebAccessTooltip));
        }

        public string WebAccessUrl =>
            !string.IsNullOrWhiteSpace(ServerWebAccessUrl)
                ? ServerWebAccessUrl
                : $"http://{LocalIpDisplay}/";
        public string WebAccessPinFormatted =>
            WebAccessPin.Length == 6
                ? $"{WebAccessPin.Substring(0, 3)} · {WebAccessPin.Substring(3, 3)}"
                : "------";
        public string WebSessionsSummaryText
        {
            get
            {
                if (!IsWebDeviceRegistered)
                    return LocalizationService.Get("Str_WebNotRegistered", "Web Device not registered yet");
                if (ActiveWebSessionsCount == 0)
                    return LocalizationService.Get("Str_WebReadyZero", "Permanent profile ready • 0 connected browsers");
                return ActiveWebSessionsCount == 1
                    ? LocalizationService.Get("Str_WebOneAuthorized", "1 authorized browser on local network")
                    : string.Format(LocalizationService.Get("Str_WebManyAuthorizedFormat", "{0} authorized browsers on local network"), ActiveWebSessionsCount);
            }
        }
        public string WebAccessTooltip =>
            IsWebDeviceRegistered
                ? string.Format(LocalizationService.Get("Str_WebTooltipRegisteredFormat", "Web Device registered ({0}) • View instructions & PIN"), WebAccessUrl)
                : string.Format(LocalizationService.Get("Str_WebTooltipUnregisteredFormat", "Register permanent Web Device with 6-digit PIN ({0})"), WebAccessUrl);

        partial void OnActiveWebSessionsCountChanged(int value)
        {
            OnPropertyChanged(nameof(HasActiveWebSessions));
            OnPropertyChanged(nameof(RevokeWebVisibility));
            OnPropertyChanged(nameof(RevokeWebButtonText));
            OnPropertyChanged(nameof(WebSessionsSummaryText));
        }

        partial void OnIsWebDeviceRegisteredChanged(bool value)
        {
            OnPropertyChanged(nameof(WebSetupVisibility));
            OnPropertyChanged(nameof(WebRegisteredVisibility));
            OnPropertyChanged(nameof(WebPinDisplayVisibility));
            OnPropertyChanged(nameof(WebChangePinVisibility));
            OnPropertyChanged(nameof(WebSessionsSummaryText));
            OnPropertyChanged(nameof(WebAccessTooltip));
        }

        partial void OnIsEditingWebPinChanged(bool value)
        {
            OnPropertyChanged(nameof(WebPinDisplayVisibility));
            OnPropertyChanged(nameof(WebChangePinVisibility));
        }

        partial void OnWebAccessPinChanged(string value)
        {
            OnPropertyChanged(nameof(WebAccessPinFormatted));
        }

        partial void OnWebPinInputChanged(string value)
        {
            if (!string.IsNullOrWhiteSpace(WebPinValidationError))
            {
                WebPinValidationError = string.Empty;
            }
        }

        partial void OnWebPinValidationErrorChanged(string value)
        {
            OnPropertyChanged(nameof(WebPinErrorVisibility));
        }

        private static string ExtractSixDigits(string? raw)
        {
            if (string.IsNullOrEmpty(raw)) return string.Empty;
            var chars = raw.Where(char.IsDigit).Take(6).ToArray();
            return new string(chars);
        }

        [RelayCommand]
        public void SuggestWebPin()
        {
            WebPinInput = Random.Shared.Next(0, 1_000_000).ToString("D6");
            WebPinValidationError = string.Empty;
        }

        [RelayCommand]
        public async Task RegisterWebDeviceAsync()
        {
            var cleanPin = ExtractSixDigits(WebPinInput);
            if (cleanPin.Length != 6)
            {
                WebPinValidationError = "El PIN debe tener exactamente 6 dígitos numéricos (0-9).";
                return;
            }

            WebPinValidationError = string.Empty;
            await _webSocketService.SendMessageAsync(new
            {
                type = "register_web_device",
                uuid = SelectedClientUuid,
                payload = new
                {
                    pin = cleanPin,
                    device_name = string.IsNullOrWhiteSpace(WebDeviceName) ? "🌐 Dispositivo Web" : WebDeviceName
                }
            });
            StatusMessage = "💾 Registrando Dispositivo Web permanente...";
        }

        [RelayCommand]
        public void StartEditWebPin()
        {
            WebPinInput = WebAccessPin;
            WebPinValidationError = string.Empty;
            IsEditingWebPin = true;
        }

        [RelayCommand]
        public void CancelEditWebPin()
        {
            IsEditingWebPin = false;
            WebPinValidationError = string.Empty;
            WebPinInput = string.Empty;
        }

        [RelayCommand]
        public async Task SaveUpdatedWebPinAsync()
        {
            var cleanPin = ExtractSixDigits(WebPinInput);
            if (cleanPin.Length != 6)
            {
                WebPinValidationError = "El nuevo PIN debe tener exactamente 6 dígitos numéricos (0-9).";
                return;
            }

            WebPinValidationError = string.Empty;
            await _webSocketService.SendMessageAsync(new
            {
                type = "update_web_pin",
                uuid = SelectedClientUuid,
                payload = new
                {
                    pin = cleanPin,
                    device_name = string.IsNullOrWhiteSpace(WebDeviceName) ? "🌐 Dispositivo Web" : WebDeviceName
                }
            });
            IsEditingWebPin = false;
            StatusMessage = "🔑 Actualizando PIN del Dispositivo Web (tu perfil y botones se conservan)...";
        }

        [RelayCommand]
        public async Task UnregisterWebDeviceAsync()
        {
            var confirm = System.Windows.MessageBox.Show(
                "¿Desactivar el acceso del Dispositivo Web?\n\n" +
                "• Se desconectarán los navegadores activos y el PIN quedará eliminado.\n" +
                "• Tus botones y páginas del Dispositivo Web se conservarán en disco si vuelves a registrarlo más adelante.",
                "Desactivar Dispositivo Web",
                System.Windows.MessageBoxButton.YesNo,
                System.Windows.MessageBoxImage.Question);
            if (confirm != System.Windows.MessageBoxResult.Yes) return;

            IsEditingWebPin = false;
            WebPinInput = string.Empty;
            WebPinValidationError = string.Empty;
            await _webSocketService.SendMessageAsync(new
            {
                type = "unregister_web_device",
                uuid = SelectedClientUuid
            });
            StatusMessage = "🔒 Dispositivo Web desactivado.";
        }

        [RelayCommand]
        public void CopyWebUrl()
        {
            var url = WebAccessUrl;
            try
            {
                System.Windows.Clipboard.SetText(url);
                StatusMessage = $"🌐 URL Web copiada: {url}";
            }
            catch
            {
                StatusMessage = $"🌐 Acceso Web LAN: {url}";
            }
        }

        [RelayCommand]
        public void CopyWebPin()
        {
            if (string.IsNullOrWhiteSpace(WebAccessPin) || WebAccessPin.Length != 6) return;
            try
            {
                System.Windows.Clipboard.SetText(WebAccessPin);
                StatusMessage = $"🔑 PIN permanente Web copiado: {WebAccessPinFormatted}";
            }
            catch
            {
            }
        }

        [RelayCommand]
        public async Task RevokeWebSessionsAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "revoke_web_sessions",
                uuid = SelectedClientUuid
            });
            ActiveWebSessionsCount = 0;
            StatusMessage = "🔒 Sesiones web activas cerradas. Tu perfil y botones del Dispositivo Web siguen guardados.";
        }

        public Task RequestWebSessionsAsync() =>
            _webSocketService.SendMessageAsync(new { type = "get_web_sessions", uuid = SelectedClientUuid });

        public Task RequestWebAccessInfoAsync() =>
            _webSocketService.SendMessageAsync(new { type = "get_web_access_info", uuid = SelectedClientUuid });

        // AI & Twitch persisted settings exposed to the inspector
        [ObservableProperty] private string _aiProvider = "ollama";
        [ObservableProperty] private string _aiEndpoint = "http://127.0.0.1:11434/api/generate";
        [ObservableProperty] private string _aiModel = "llama3.2";
        [ObservableProperty] private string _aiApiKey = string.Empty;

        [ObservableProperty] private string _twitchClientId = string.Empty;
        [ObservableProperty] private string _twitchOAuthToken = string.Empty;
        [ObservableProperty] private string _twitchBroadcasterId = string.Empty;
        [ObservableProperty] private string _twitchModeratorId = string.Empty;

        public Task RequestPairingInfoAsync() =>
            _webSocketService.SendMessageAsync(new { type = "get_pairing_info", uuid = SelectedClientUuid });

        public Task SetPairingApprovalModeAsync(bool requireApproval)
        {
            RequirePairingApproval = requireApproval;
            return _webSocketService.SendMessageAsync(new
            {
                type = "set_pairing_approval_mode",
                uuid = SelectedClientUuid,
                payload = new { require_approval = requireApproval }
            });
        }

        public Task RespondPairingRequestAsync(ulong connId, bool approved) =>
            _webSocketService.SendMessageAsync(new
            {
                type = "pairing_decision",
                uuid = SelectedClientUuid,
                payload = new { conn_id = connId, approved }
            });

        public Task SetPairingPinAsync(string? pin) =>
            _webSocketService.SendMessageAsync(new
            {
                type = "set_pairing_pin",
                uuid = SelectedClientUuid,
                payload = new { pin = pin ?? string.Empty }
            });

        [RelayCommand]
        public async Task RefreshAudioMixerAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "get_audio_mixer",
                uuid = SelectedClientUuid
            });
        }

        [RelayCommand]
        public async Task CycleAudioOutputAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "cycle_audio_output",
                uuid = SelectedClientUuid
            });
            StatusMessage = "🔊 Cambiando dispositivo de salida de audio...";
        }

        [RelayCommand]
        public async Task SelectAudioOutputAsync(AudioOutputDeviceModel? output)
        {
            if (output == null) return;
            await _webSocketService.SendMessageAsync(new
            {
                type = "set_audio_output",
                uuid = SelectedClientUuid,
                payload = new { device_id = output.Id }
            });
            StatusMessage = $"🔊 Salida cambiada a: {output.Name}";
        }

        [RelayCommand]
        public async Task ToggleMicMuteGlobalAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "toggle_mic_mute",
                uuid = SelectedClientUuid
            });
        }

        [RelayCommand]
        public async Task SelectAudioInputAsync(AudioOutputDeviceModel? input)
        {
            if (input == null) return;
            await _webSocketService.SendMessageAsync(new
            {
                type = "set_audio_input",
                uuid = SelectedClientUuid,
                payload = new { device_id = input.Id }
            });
            StatusMessage = $"🎙️ Entrada cambiada a: {input.Name}";
        }

        [RelayCommand]
        public async Task CycleAudioInputAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "cycle_audio_input",
                uuid = SelectedClientUuid
            });
            StatusMessage = "🎙️ Cambiando micrófono predeterminado...";
        }

        [RelayCommand]
        public async Task ActivateAudioDeviceDefaultAsync(AudioOutputDeviceModel? device)
        {
            if (device == null) return;
            if (device.IsOutput)
                await SelectAudioOutputAsync(device);
            else
                await SelectAudioInputAsync(device);
        }

        [RelayCommand]
        public async Task ToggleDeviceMuteAsync(AudioOutputDeviceModel? device)
        {
            if (device == null || string.IsNullOrWhiteSpace(device.Id)) return;
            await _webSocketService.SendMessageAsync(new
            {
                type = "toggle_device_mute",
                uuid = SelectedClientUuid,
                payload = new { device_id = device.Id }
            });
        }

        [RelayCommand]
        public async Task ToggleAppMuteItemAsync(AudioSessionItemModel? session)
        {
            if (session == null || string.IsNullOrWhiteSpace(session.EffectiveTarget)) return;
            await ToggleAppMuteAsync(session.EffectiveTarget);
        }

        private void OnAudioDeviceSliderChanged(AudioOutputDeviceModel dev, int vol)
        {
            if (string.IsNullOrWhiteSpace(dev.Id)) return;
            _recentAudioDragUtc[$"dev:{dev.Id}"] = DateTime.UtcNow;
            _ = _webSocketService.SendMessageAsync(new
            {
                type = "set_device_volume",
                uuid = SelectedClientUuid,
                payload = new { device_id = dev.Id, volume = vol }
            });
        }

        private void OnAudioSessionSliderChanged(AudioSessionItemModel sess, int vol)
        {
            if (string.IsNullOrWhiteSpace(sess.EffectiveTarget)) return;
            _recentAudioDragUtc[$"app:{sess.EffectiveTarget}"] = DateTime.UtcNow;
            _ = SetAppVolumeAsync(sess.EffectiveTarget, vol);
        }

        private void OnCustomVolumeBarSliderChanged(CustomVolumeBarModel bar, int vol)
        {
            var kind = (bar.Kind ?? "output").ToLowerInvariant();
            if (kind == "mic")
            {
                _recentAudioDragUtc["mic:DEFAULT_MIC"] = DateTime.UtcNow;
                _ = _webSocketService.SendMessageAsync(new
                {
                    type = "set_mic_volume",
                    uuid = SelectedClientUuid,
                    payload = new { volume = vol }
                });
            }
            else if (kind == "app")
            {
                _recentAudioDragUtc[$"app:{bar.Target}"] = DateTime.UtcNow;
                _ = SetAppVolumeAsync(bar.Target, vol);
            }
            else
            {
                _recentAudioDragUtc[$"dev:{bar.Target}"] = DateTime.UtcNow;
                _ = _webSocketService.SendMessageAsync(new
                {
                    type = "set_device_volume",
                    uuid = SelectedClientUuid,
                    payload = new { device_id = bar.Target, volume = vol }
                });
            }
        }

        public void BindCustomVolumeBarsCallbacks()
        {
            if (SelectedProfile == null) return;
            foreach (var bar in SelectedProfile.CustomVolumeBars)
            {
                bar.VolumeChangedCallback = OnCustomVolumeBarSliderChanged;
            }
        }

        private static string ShortAudioLabel(string raw, int maxLen = 18)
        {
            var clean = (raw ?? string.Empty).Trim();
            var paren = clean.IndexOf(" (", StringComparison.Ordinal);
            if (paren >= 3) clean = clean[..paren].Trim();
            if (clean.Length <= maxLen) return clean;
            return clean[..(maxLen - 1)] + "…";
        }

        [RelayCommand]
        public void AssignDeviceDefaultButton(AudioOutputDeviceModel? device)
        {
            if (SelectedButton == null || device == null || string.IsNullOrWhiteSpace(device.Id)) return;
            var actionVal = device.IsOutput ? $"SET_AUDIO_OUTPUT:{device.Id}" : $"SET_AUDIO_INPUT:{device.Id}";
            var icon = device.IsVirtual ? "cable" : (device.IsOutput ? "vol_up" : "mic");
            var color = device.IsVirtual ? "#7C3AED" : (device.IsOutput ? "#0284C7" : "#0D9488");
            SetBtn(ShortAudioLabel(device.Name), icon, color, "AUDIO_MIXER", actionVal);
            HasUnsavedChanges = true;
            StatusMessage = $"✓ Botón creado: activar {device.Name}";
        }

        [RelayCommand]
        public void AssignDeviceMuteButton(AudioOutputDeviceModel? device)
        {
            if (SelectedButton == null || device == null || string.IsNullOrWhiteSpace(device.Id)) return;
            var icon = device.IsOutput ? "mute" : "mic_off";
            var color = device.IsVirtual ? "#9333EA" : "#DC2626";
            SetBtn("Mute " + ShortAudioLabel(device.Name, 12), icon, color, "AUDIO_MIXER", $"DEVICE_MUTE:{device.Id}");
            HasUnsavedChanges = true;
            StatusMessage = $"✓ Botón de silencio creado para {device.Name}";
        }

        [RelayCommand]
        public void AssignDeviceSliderButton(AudioOutputDeviceModel? device)
        {
            if (SelectedButton == null || device == null || string.IsNullOrWhiteSpace(device.Id)) return;
            var icon = device.IsVirtual ? "cable" : "sliders";
            var color = device.IsVirtual ? "#6D28D9" : (device.IsOutput ? "#2563EB" : "#EA580C");
            SetBtn(ShortAudioLabel(device.Name, 14), icon, color, "AUDIO_MIXER", $"VOLUME_SLIDER_DEVICE:{device.Id}");
            HasUnsavedChanges = true;
            StatusMessage = $"🎚️ Botón deslizante creado para {device.Name}";
        }

        [RelayCommand]
        public void AssignAppMuteButton(AudioSessionItemModel? session)
        {
            if (SelectedButton == null || session == null || string.IsNullOrWhiteSpace(session.EffectiveTarget)) return;
            var name = string.IsNullOrWhiteSpace(session.DisplayName) ? session.EffectiveTarget : session.DisplayName;
            SetBtn("Mute " + ShortAudioLabel(name, 12), "mute", "#E11D48", "AUDIO_MIXER", $"APP_MUTE:{session.EffectiveTarget}");
            HasUnsavedChanges = true;
            StatusMessage = $"✓ Botón de silencio creado para {name}";
        }

        [RelayCommand]
        public void AssignAppSliderButton(AudioSessionItemModel? session)
        {
            if (SelectedButton == null || session == null || string.IsNullOrWhiteSpace(session.EffectiveTarget)) return;
            var name = string.IsNullOrWhiteSpace(session.DisplayName) ? session.EffectiveTarget : session.DisplayName;
            SetBtn(ShortAudioLabel(name, 14), "sliders", "#059669", "AUDIO_MIXER", $"VOLUME_SLIDER_APP:{session.EffectiveTarget}");
            HasUnsavedChanges = true;
            StatusMessage = $"🎚️ Botón deslizante creado para {name}";
        }

        [RelayCommand]
        public async Task ToggleDeviceVolumeBarInProfileAsync(AudioOutputDeviceModel? device)
        {
            if (SelectedProfile == null || device == null || string.IsNullOrWhiteSpace(device.Id)) return;
            var existing = SelectedProfile.CustomVolumeBars.FirstOrDefault(b =>
                !string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) &&
                !string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase) &&
                string.Equals(b.Target, device.Id, StringComparison.OrdinalIgnoreCase));

            if (existing != null)
            {
                SelectedProfile.CustomVolumeBars.Remove(existing);
                StatusMessage = $"🗑️ Barra de volumen '{existing.Label}' quitada del perfil";
            }
            else
            {
                var kind = device.IsVirtual ? "virtual_cable" : (device.IsOutput ? "output" : "input");
                var color = device.IsVirtual ? "#A855F7" : (device.IsOutput ? "#3B82F6" : "#F97316");
                var bar = new CustomVolumeBarModel
                {
                    Id = "bar-" + Guid.NewGuid().ToString("N")[..8],
                    Kind = kind,
                    Target = device.Id,
                    Label = ShortAudioLabel(device.Name, 16),
                    Color = color,
                    SuppressVolumeCallback = true,
                    VolumePercent = device.VolumePercent,
                    Muted = device.Muted,
                    PeakPercent = device.PeakPercent
                };
                bar.SuppressVolumeCallback = false;
                bar.VolumeChangedCallback = OnCustomVolumeBarSliderChanged;
                SelectedProfile.CustomVolumeBars.Add(bar);
                StatusMessage = $"🎚️ Barra vertical añadida al perfil: {bar.Label}";
            }

            RefreshProfileVolumeBarsState();
            HasUnsavedChanges = true;
            await SyncFullWorkspace();
        }

        [RelayCommand]
        public async Task ToggleAppVolumeBarInProfileAsync(AudioSessionItemModel? session)
        {
            if (SelectedProfile == null || session == null || string.IsNullOrWhiteSpace(session.EffectiveTarget)) return;
            var existing = SelectedProfile.CustomVolumeBars.FirstOrDefault(b =>
                string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) &&
                string.Equals(b.Target, session.EffectiveTarget, StringComparison.OrdinalIgnoreCase));

            if (existing != null)
            {
                SelectedProfile.CustomVolumeBars.Remove(existing);
                StatusMessage = $"🗑️ Barra de app '{existing.Label}' quitada del perfil";
            }
            else
            {
                var name = string.IsNullOrWhiteSpace(session.DisplayName) ? session.EffectiveTarget : session.DisplayName;
                var bar = new CustomVolumeBarModel
                {
                    Id = "bar-" + Guid.NewGuid().ToString("N")[..8],
                    Kind = "app",
                    Target = session.EffectiveTarget,
                    Label = ShortAudioLabel(name, 16),
                    Color = "#10B981",
                    SuppressVolumeCallback = true,
                    VolumePercent = session.VolumePercent,
                    Muted = session.Muted,
                    PeakPercent = session.PeakPercent
                };
                bar.SuppressVolumeCallback = false;
                bar.VolumeChangedCallback = OnCustomVolumeBarSliderChanged;
                SelectedProfile.CustomVolumeBars.Add(bar);
                StatusMessage = $"🎚️ Barra vertical de app añadida al perfil: {bar.Label}";
            }

            RefreshProfileVolumeBarsState();
            HasUnsavedChanges = true;
            await SyncFullWorkspace();
        }

        [RelayCommand]
        public async Task ToggleMicVolumeBarInProfileAsync()
        {
            if (SelectedProfile == null) return;
            var existing = SelectedProfile.CustomVolumeBars.FirstOrDefault(b =>
                string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase));

            if (existing != null)
            {
                SelectedProfile.CustomVolumeBars.Remove(existing);
                StatusMessage = "🗑️ Barra de micrófono quitada del perfil";
            }
            else
            {
                var bar = new CustomVolumeBarModel
                {
                    Id = "bar-mic-" + Guid.NewGuid().ToString("N")[..6],
                    Kind = "mic",
                    Target = "DEFAULT_MIC",
                    Label = "Mic",
                    Color = "#F97316",
                    SuppressVolumeCallback = true,
                    VolumePercent = MicVolumePercent,
                    Muted = IsMicMutedLive
                };
                bar.SuppressVolumeCallback = false;
                bar.VolumeChangedCallback = OnCustomVolumeBarSliderChanged;
                SelectedProfile.CustomVolumeBars.Add(bar);
                StatusMessage = "🎙️ Barra vertical de Micrófono añadida al perfil";
            }

            RefreshProfileVolumeBarsState();
            HasUnsavedChanges = true;
            await SyncFullWorkspace();
        }

        [RelayCommand]
        public async Task RemoveCustomVolumeBarFromProfileAsync(CustomVolumeBarModel? bar)
        {
            if (SelectedProfile == null || bar == null) return;
            if (SelectedProfile.CustomVolumeBars.Remove(bar))
            {
                RefreshProfileVolumeBarsState();
                HasUnsavedChanges = true;
                StatusMessage = $"🗑️ Barra '{bar.Label}' eliminada del perfil";
                await SyncFullWorkspace();
            }
        }

        [RelayCommand]
        public async Task MuteCustomVolumeBarAsync(CustomVolumeBarModel? bar)
        {
            if (bar == null) return;
            var kind = (bar.Kind ?? "output").ToLowerInvariant();
            if (kind == "mic")
            {
                await ToggleMicMuteGlobalAsync();
            }
            else if (kind == "app")
            {
                await ToggleAppMuteAsync(bar.Target);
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
        }

        public void UpdateAudioHubBarMembershipFlags()
        {
            var bars = SelectedProfile?.CustomVolumeBars;
            IsMicBarInProfile = bars?.Any(b => string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase)) ?? false;

            foreach (var d in AudioOutputs)
                d.IsInProfileVolumeDock = bars?.Any(b => !string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) && !string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase) && string.Equals(b.Target, d.Id, StringComparison.OrdinalIgnoreCase)) ?? false;
            foreach (var d in AudioInputs)
                d.IsInProfileVolumeDock = bars?.Any(b => !string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) && !string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase) && string.Equals(b.Target, d.Id, StringComparison.OrdinalIgnoreCase)) ?? false;
            foreach (var d in VirtualAudioCables)
                d.IsInProfileVolumeDock = bars?.Any(b => !string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) && !string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase) && string.Equals(b.Target, d.Id, StringComparison.OrdinalIgnoreCase)) ?? false;
            foreach (var d in PhysicalAudioOutputs)
                d.IsInProfileVolumeDock = bars?.Any(b => !string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) && !string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase) && string.Equals(b.Target, d.Id, StringComparison.OrdinalIgnoreCase)) ?? false;
            foreach (var d in PhysicalAudioInputs)
                d.IsInProfileVolumeDock = bars?.Any(b => !string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) && !string.Equals(b.Kind, "mic", StringComparison.OrdinalIgnoreCase) && string.Equals(b.Target, d.Id, StringComparison.OrdinalIgnoreCase)) ?? false;
            foreach (var s in AudioSessions)
                s.IsInProfileVolumeDock = bars?.Any(b => string.Equals(b.Kind, "app", StringComparison.OrdinalIgnoreCase) && string.Equals(b.Target, s.EffectiveTarget, StringComparison.OrdinalIgnoreCase)) ?? false;
        }

        private bool IsRecentlyDragged(string key)
        {
            return _recentAudioDragUtc.TryGetValue(key, out var ts) &&
                   (DateTime.UtcNow - ts).TotalMilliseconds < 750;
        }

        private void SyncDeviceCollectionInPlace(
            ObservableCollection<AudioOutputDeviceModel> target,
            List<AudioOutputDeviceModel> incoming)
        {
            var incomingIds = new HashSet<string>(incoming.Select(x => x.Id), StringComparer.OrdinalIgnoreCase);
            for (int i = target.Count - 1; i >= 0; i--)
            {
                if (!incomingIds.Contains(target[i].Id))
                    target.RemoveAt(i);
            }

            for (int idx = 0; idx < incoming.Count; idx++)
            {
                var src = incoming[idx];
                var existing = target.FirstOrDefault(x => string.Equals(x.Id, src.Id, StringComparison.OrdinalIgnoreCase));
                if (existing != null)
                {
                    existing.Name = src.Name;
                    existing.IsDefault = src.IsDefault;
                    existing.Flow = src.Flow;
                    existing.Muted = src.Muted;
                    existing.PeakPercent = src.PeakPercent;
                    existing.IsVirtual = src.IsVirtual;
                    existing.DeviceKind = src.DeviceKind;
                    existing.VolumeChangedCallback = OnAudioDeviceSliderChanged;
                    if (!IsRecentlyDragged($"dev:{existing.Id}"))
                    {
                        existing.SuppressVolumeCallback = true;
                        existing.VolumePercent = src.VolumePercent;
                        existing.SuppressVolumeCallback = false;
                    }
                    int curIdx = target.IndexOf(existing);
                    if (curIdx >= 0 && curIdx != idx && idx < target.Count)
                    {
                        target.Move(curIdx, idx);
                    }
                }
                else
                {
                    src.VolumeChangedCallback = OnAudioDeviceSliderChanged;
                    if (idx <= target.Count) target.Insert(idx, src);
                    else target.Add(src);
                }
            }
        }

        private void SyncSessionCollectionInPlace(
            ObservableCollection<AudioSessionItemModel> target,
            List<AudioSessionItemModel> incoming)
        {
            var incomingKeys = new HashSet<string>(incoming.Select(x => $"{x.Pid}:{x.EffectiveTarget}"), StringComparer.OrdinalIgnoreCase);
            for (int i = target.Count - 1; i >= 0; i--)
            {
                var k = $"{target[i].Pid}:{target[i].EffectiveTarget}";
                if (!incomingKeys.Contains(k))
                    target.RemoveAt(i);
            }

            for (int idx = 0; idx < incoming.Count; idx++)
            {
                var src = incoming[idx];
                var key = $"{src.Pid}:{src.EffectiveTarget}";
                var existing = target.FirstOrDefault(x => string.Equals($"{x.Pid}:{x.EffectiveTarget}", key, StringComparison.OrdinalIgnoreCase));
                if (existing != null)
                {
                    existing.DisplayName = src.DisplayName;
                    existing.Muted = src.Muted;
                    existing.PeakLevel = src.PeakLevel;
                    existing.PeakPercent = src.PeakPercent;
                    existing.DeviceId = src.DeviceId;
                    existing.DeviceName = src.DeviceName;
                    existing.VolumeChangedCallback = OnAudioSessionSliderChanged;
                    if (!IsRecentlyDragged($"app:{existing.EffectiveTarget}"))
                    {
                        existing.SuppressVolumeCallback = true;
                        existing.VolumePercent = src.VolumePercent;
                        existing.SuppressVolumeCallback = false;
                    }
                }
                else
                {
                    src.VolumeChangedCallback = OnAudioSessionSliderChanged;
                    target.Add(src);
                }
            }
        }

        public Task SetAppVolumeAsync(string processName, int volume) =>
            _webSocketService.SendMessageAsync(new
            {
                type = "set_app_volume",
                uuid = SelectedClientUuid,
                payload = new { process_name = processName, volume = Math.Clamp(volume, 0, 100) }
            });

        public Task ToggleAppMuteAsync(string processName) =>
            _webSocketService.SendMessageAsync(new
            {
                type = "toggle_app_mute",
                uuid = SelectedClientUuid,
                payload = new { process_name = processName }
            });

        [RelayCommand]
        public async Task SaveAiConfigAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "save_ai_config",
                uuid = SelectedClientUuid,
                payload = new
                {
                    provider = AiProvider,
                    endpoint = AiEndpoint,
                    model = AiModel,
                    api_key = AiApiKey
                }
            });
            StatusMessage = $"🤖 Configuración de IA guardada ({AiProvider} • {AiModel})";
        }

        [RelayCommand]
        public async Task SaveTwitchConfigAsync()
        {
            await _webSocketService.SendMessageAsync(new
            {
                type = "save_twitch_config",
                uuid = SelectedClientUuid,
                payload = new
                {
                    client_id = TwitchClientId,
                    oauth_token = TwitchOAuthToken,
                    broadcaster_id = TwitchBroadcasterId,
                    moderator_id = TwitchModeratorId
                }
            });
            StatusMessage = "🟣 Credenciales Twitch Helix guardadas";
        }

        [RelayCommand]
        public void BrowseSoundboardFile()
        {
            if (SelectedButton == null) return;
            var dlg = new Microsoft.Win32.OpenFileDialog
            {
                Title = "Seleccionar archivo de audio para Soundboard",
                Filter = "Audio (*.mp3;*.wav;*.ogg;*.m4a;*.wma)|*.mp3;*.wav;*.ogg;*.m4a;*.wma|Todos los archivos (*.*)|*.*"
            };
            if (dlg.ShowDialog() == true)
            {
                SelectedButton.ActionType = "SOUNDBOARD";
                SelectedButton.ActionValue = $"{dlg.FileName}|vol={SoundboardVolume}|mode={SoundboardMode}";
                if (string.IsNullOrWhiteSpace(SelectedButton.Label))
                    SelectedButton.Label = Path.GetFileNameWithoutExtension(dlg.FileName);
                SelectedButton.IconName = "soundboard";
                SelectedButton.BackgroundColor = "#7C3AED";
                HasUnsavedChanges = true;
                StatusMessage = $"🔊 Audio cargado en Soundboard: {Path.GetFileName(dlg.FileName)}";
            }
        }

        [RelayCommand]
        public void BrowseSoundboardFolder()
        {
            if (SelectedButton == null) return;
            using var dlg = new System.Windows.Forms.FolderBrowserDialog
            {
                Description = "Selecciona una carpeta de efectos de sonido (reproducción aleatoria)"
            };
            if (dlg.ShowDialog() == System.Windows.Forms.DialogResult.OK && !string.IsNullOrWhiteSpace(dlg.SelectedPath))
            {
                SelectedButton.ActionType = "SOUNDBOARD";
                SelectedButton.ActionValue = $"RANDOM:{dlg.SelectedPath}|vol={SoundboardVolume}|mode={SoundboardMode}";
                if (string.IsNullOrWhiteSpace(SelectedButton.Label))
                    SelectedButton.Label = Path.GetFileName(dlg.SelectedPath);
                SelectedButton.IconName = "dice";
                SelectedButton.BackgroundColor = "#9333EA";
                HasUnsavedChanges = true;
                StatusMessage = $"🎲 Carpeta aleatoria configurada: {dlg.SelectedPath}";
            }
        }

        // ═══════════════════════════════════════════════════════════════════════
        // CATÁLOGO DE 58 URLs POPULARES (FILTRO POR CATEGORÍA + BUSCADOR)
        // ═══════════════════════════════════════════════════════════════════════

        [ObservableProperty]
        private ObservableCollection<UrlCategoryOption> _urlCategories = new();

        [ObservableProperty]
        private ObservableCollection<UrlPresetItem> _filteredUrlPresets = new();

        [ObservableProperty]
        private string _urlSearchQuery = string.Empty;

        [ObservableProperty]
        private string _selectedUrlCategory = UrlPresetCatalog.CatAll;

        public string FilteredUrlCountLabel => string.Format(
            LocalizationService.Get("Str_UrlCountFormat", "{0} of {1} sites"),
            FilteredUrlPresets.Count,
            UrlPresetCatalog.All.Count);

        partial void OnUrlSearchQueryChanged(string value) => RefreshFilteredUrlPresets();

        partial void OnSelectedUrlCategoryChanged(string value)
        {
            foreach (var cat in UrlCategories)
            {
                cat.IsSelected = string.Equals(cat.Name, value, StringComparison.OrdinalIgnoreCase);
            }
            RefreshFilteredUrlPresets();
        }

        private void InitializeUrlPresetsCatalog()
        {
            UrlCategories.Clear();
            foreach (var catName in UrlPresetCatalog.Categories)
            {
                int count = catName == UrlPresetCatalog.CatAll
                    ? UrlPresetCatalog.All.Count
                    : UrlPresetCatalog.All.Count(x => string.Equals(x.Category, catName, StringComparison.OrdinalIgnoreCase));
                UrlCategories.Add(new UrlCategoryOption(catName, count, catName == SelectedUrlCategory));
            }
            RefreshFilteredUrlPresets();
        }

        private void RefreshFilteredUrlPresets()
        {
            var query = (UrlSearchQuery ?? string.Empty).Trim();
            var activeCat = string.IsNullOrWhiteSpace(SelectedUrlCategory)
                ? UrlPresetCatalog.CatAll
                : SelectedUrlCategory;

            FilteredUrlPresets.Clear();
            foreach (var item in UrlPresetCatalog.All)
            {
                if (!string.Equals(activeCat, UrlPresetCatalog.CatAll, StringComparison.OrdinalIgnoreCase) &&
                    !string.Equals(item.Category, activeCat, StringComparison.OrdinalIgnoreCase))
                {
                    continue;
                }

                if (!string.IsNullOrEmpty(query))
                {
                    bool matches =
                        item.Title.Contains(query, StringComparison.OrdinalIgnoreCase) ||
                        item.ShortHost.Contains(query, StringComparison.OrdinalIgnoreCase) ||
                        item.Category.Contains(query, StringComparison.OrdinalIgnoreCase) ||
                        item.Keywords.Contains(query, StringComparison.OrdinalIgnoreCase);
                    if (!matches) continue;
                }

                FilteredUrlPresets.Add(item);
            }
            OnPropertyChanged(nameof(FilteredUrlCountLabel));
        }

        [RelayCommand]
        public void SelectUrlCategory(string? categoryName)
        {
            if (string.IsNullOrWhiteSpace(categoryName)) return;
            SelectedUrlCategory = categoryName;
        }

        [RelayCommand]
        public void ApplyUrlPreset(UrlPresetItem? preset)
        {
            if (SelectedButton == null || preset == null) return;
            SetBtn(preset.Title, preset.IconKey, preset.BrandColor, "OPEN_URL", preset.Url);
            HasUnsavedChanges = true;
            StatusMessage = $"🌐 Acción aplicada: {preset.Title} ({preset.ShortHost})";
        }

        [RelayCommand]
        public void ApplyProV3Preset(string? presetKey)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(presetKey)) return;

            var urlPreset = UrlPresetCatalog.All.FirstOrDefault(
                p => string.Equals(p.Key, presetKey, StringComparison.OrdinalIgnoreCase));
            if (urlPreset != null)
            {
                ApplyUrlPreset(urlPreset);
                return;
            }

            switch (presetKey)
            {
                // Soundboard
                case "SB_STOP_ALL":
                    SetBtn("Stop SFX", "stop_all", "#DC2626", "SOUNDBOARD", "STOP_ALL");
                    break;
            }

            HasUnsavedChanges = true;
            StatusMessage = $"✓ Acción aplicada: {SelectedButton.Label}";
        }

        [RelayCommand]
        public void ApplyTypedUrl()
        {
            if (SelectedButton == null) return;
            var raw = (SelectedButton.ActionValue ?? string.Empty).Trim();
            if (string.IsNullOrWhiteSpace(raw))
            {
                StatusMessage = "⚠️ Escribe una dirección web (ej. https://www.youtube.com)";
                return;
            }

            // Normalizar URL si no incluye prefijo de navegador ni http/https
            if (!raw.Contains('|') &&
                !raw.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                !raw.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            {
                raw = "https://" + raw;
            }

            var matchedPreset = UrlPresetCatalog.FindMatchForUrl(raw);
            SelectedButton.ActionType = "OPEN_URL";
            SelectedButton.ActionValue = raw;
            SelectedButton.LiveWidget = null;
            SelectedButton.IconImage = null;
            if (string.IsNullOrWhiteSpace(SelectedButton.IconName) || SelectedButton.IconName == "none" || SelectedButton.IconName == "default")
                SelectedButton.IconName = matchedPreset?.IconKey ?? Services.VectorIconCatalog.InferCanonicalKey("OPEN_URL", raw) ?? "globe";
            if (string.IsNullOrWhiteSpace(SelectedButton.Label))
                SelectedButton.Label = matchedPreset?.Title ?? "Abrir Web";
            if (string.IsNullOrWhiteSpace(SelectedButton.BackgroundColor) || SelectedButton.BackgroundColor == "#1E1E2E")
                SelectedButton.BackgroundColor = matchedPreset?.BrandColor ?? "#2563EB";

            HasUnsavedChanges = true;
            StatusMessage = $"🌐 URL asignada al botón: {raw}";
        }

        [RelayCommand]
        public void TestOpenUrl()
        {
            if (SelectedButton == null) return;
            var raw = (SelectedButton.ActionValue ?? string.Empty).Trim();
            if (string.IsNullOrWhiteSpace(raw))
            {
                StatusMessage = "⚠️ Escribe una URL primero para probarla";
                return;
            }

            try
            {
                string? browser = null;
                string url = raw;
                var pipeIdx = raw.IndexOf('|');
                if (pipeIdx > 0 && pipeIdx < raw.Length - 1)
                {
                    var prefix = raw[..pipeIdx].Trim().ToLowerInvariant();
                    var rest = raw[(pipeIdx + 1)..].Trim();
                    if (!prefix.Contains('/') && !prefix.Contains(':') && !string.IsNullOrWhiteSpace(rest))
                    {
                        browser = prefix;
                        url = rest;
                    }
                }

                if (!url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                    !url.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
                {
                    url = "https://" + url;
                }

                if (!string.IsNullOrWhiteSpace(browser))
                {
                    var exe = browser switch
                    {
                        "chrome" => "chrome.exe",
                        "edge" => "msedge.exe",
                        "firefox" => "firefox.exe",
                        "brave" => "brave.exe",
                        "opera" => "opera.exe",
                        _ => browser
                    };
                    System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                    {
                        FileName = exe,
                        Arguments = url,
                        UseShellExecute = true
                    });
                }
                else
                {
                    System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                    {
                        FileName = url,
                        UseShellExecute = true
                    });
                }

                StatusMessage = $"🌐 Abriendo en navegador: {url}";
            }
            catch (Exception ex)
            {
                StatusMessage = $"❌ No se pudo abrir la URL: {ex.Message}";
            }
        }

        private void SetBtn(string label, string icon, string bg, string actionType, string actionValue)
        {
            if (SelectedButton == null) return;
            SelectedButton.IconImage = null;
            SelectedButton.ActionType = actionType;
            SelectedButton.ActionValue = actionValue;
            SelectedButton.Label = label;
            SelectedButton.IconName = icon;
            SelectedButton.BackgroundColor = bg;
            SelectedButton.LiveWidget = null;
        }

        [RelayCommand]
        public void AddConditionalMacroStep(string? kind)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(kind)) return;
            SelectedButton.ActionType = "MULTI_ACTION";
            switch (kind)
            {
                case "WAIT":
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "WAIT", ActionValue = "1000", DelayMs = 0 });
                    break;
                case "IF_OBS_STREAMING":
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "CONDITION", ActionValue = "IF_OBS_STREAMING", DelayMs = 0 });
                    break;
                case "IF_OBS_NOT_STREAMING":
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "CONDITION", ActionValue = "IF_OBS_NOT_STREAMING", DelayMs = 0 });
                    break;
                case "REPEAT":
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "REPEAT", ActionValue = "3", DelayMs = 100 });
                    break;
            }
            SyncMacroStepsToActionValue();
            HasUnsavedChanges = true;
            StatusMessage = $"⚡ Paso de control añadido a la macro: {kind}";
        }

        // Portable Profile Export (.sdprofile)
        [RelayCommand]
        public void ExportSelectedProfile()
        {
            if (SelectedProfile == null)
            {
                StatusMessage = "⚠️ Selecciona un perfil para exportar";
                return;
            }

            var dlg = new Microsoft.Win32.SaveFileDialog
            {
                Title = "Exportar Perfil Portable (.sdprofile)",
                Filter = "Stream Dock Profile (*.sdprofile)|*.sdprofile|JSON (*.json)|*.json",
                FileName = $"{SanitizeFileName(SelectedProfile.Name)}.sdprofile"
            };
            if (dlg.ShowDialog() != true) return;

            var profButtons = _allButtons.Where(b => b.ProfileId == SelectedProfile.Id).OrderBy(b => b.Position).ToList();
            var bundle = new
            {
                format = "streamdock-profile-v3",
                exported_at = DateTimeOffset.UtcNow.ToString("O"),
                profile = new
                {
                    name = SelectedProfile.Name,
                    auto_switch_process = SelectedProfile.AutoSwitchProcess,
                    auto_switch_button_ids = SelectedProfile.AutoSwitchButtonIds
                        .Where(id => !string.IsNullOrWhiteSpace(id))
                        .Distinct(StringComparer.Ordinal)
                        .ToList(),
                    icon_name = SelectedProfile.IconName,
                    background_color = SelectedProfile.BackgroundColor,
                    grid_rows = SelectedProfile.SafeGridRows,
                    grid_cols = SelectedProfile.SafeGridCols,
                    show_pc_volume_dock = SelectedProfile.ShowPcVolumeDock,
                    show_spotify_volume_dock = SelectedProfile.ShowSpotifyVolumeDock,
                    show_voicemeeter_volume_dock = SelectedProfile.ShowVoicemeeterVolumeDock,
                    voicemeeter_dock_target = SelectedProfile.VoicemeeterDockTarget,
                    pinned_row_enabled = SelectedProfile.PinnedRowEnabled,
                    auto_return_seconds = SelectedProfile.AutoReturnSeconds,
                    custom_volume_bars = SelectedProfile.CustomVolumeBars.Select(bar => new
                    {
                        id = bar.Id,
                        kind = bar.Kind,
                        target = bar.Target,
                        label = bar.Label,
                        color = bar.Color
                    }).ToList()
                },
                buttons = profButtons.Select(b => new
                {
                    position = b.Position,
                    label = b.Label,
                    icon_name = b.IconName,
                    action_type = b.ActionType,
                    action_value = b.ActionValue,
                    background_color = b.BackgroundColor,
                    require_confirmation = b.RequireConfirmation,
                    is_push_to_talk = b.IsPushToTalk,
                    long_press_action_type = b.LongPressActionType,
                    long_press_action_value = b.LongPressActionValue,
                    double_tap_action_type = b.DoubleTapActionType,
                    double_tap_action_value = b.DoubleTapActionValue,
                    toggle_state_enabled = b.ToggleStateEnabled,
                    toggle_label = b.ToggleLabel,
                    toggle_color = b.ToggleColor,
                    toggle_icon = b.ToggleIcon,
                    toggle_action_value = b.ToggleActionValue,
                    col_span = b.ColSpan,
                    row_span = b.RowSpan,
                    live_widget = b.LiveWidget,
                    folder_auto_return_sec = b.FolderAutoReturnSec,
                    widget_kind = string.IsNullOrWhiteSpace(b.WidgetKind) ? "button" : b.WidgetKind,
                    dial_min = b.DialMin,
                    dial_max = b.DialMax,
                    dial_step = Math.Max(1, b.DialStep),
                    dial_value = b.DialValue,
                    dial_unit = b.DialUnit ?? "%",
                    dial_target = b.DialTarget ?? string.Empty,
                    dial_press_action_type = b.DialPressActionType,
                    dial_press_action_value = b.DialPressActionValue,
                    macro_steps = b.MacroSteps.Select(s => new
                    {
                        action_type = s.ActionType,
                        action_value = s.ActionValue,
                        delay_ms = s.DelayMs
                    }).ToList()
                }).ToList()
            };

            File.WriteAllText(dlg.FileName, JsonConvert.SerializeObject(bundle, Formatting.Indented));
            StatusMessage = $"📦 Perfil '{SelectedProfile.Name}' exportado a {Path.GetFileName(dlg.FileName)}";
        }

        // Portable Profile Import (.sdprofile)
        [RelayCommand]
        public async Task ImportProfileFromFileAsync()
        {
            var dlg = new Microsoft.Win32.OpenFileDialog
            {
                Title = "Importar Perfil Portable (.sdprofile)",
                Filter = "Stream Dock Profile (*.sdprofile;*.json)|*.sdprofile;*.json"
            };
            if (dlg.ShowDialog() != true) return;

            try
            {
                var root = JObject.Parse(File.ReadAllText(dlg.FileName));
                var pObj = root["profile"] as JObject;
                var bArr = root["buttons"] as JArray;
                if (pObj == null || bArr == null)
                {
                    StatusMessage = "⚠️ El archivo no tiene un formato .sdprofile válido";
                    return;
                }

                var newId = "prof-" + Guid.NewGuid().ToString("N")[..8];
                var profile = new ProfileModel(newId, pObj["name"]?.ToString() ?? "Perfil Importado")
                {
                    AutoSwitchProcess = pObj["auto_switch_process"]?.ToString(),
                    IconName = pObj["icon_name"]?.ToString() ?? "home",
                    BackgroundColor = pObj["background_color"]?.ToString() ?? "#1E1E2E",
                    GridRows = Math.Clamp(pObj["grid_rows"]?.Value<int>() ?? 4, 1, 8),
                    GridCols = Math.Clamp(pObj["grid_cols"]?.Value<int>() ?? 5, 1, 8),
                    ShowPcVolumeDock = pObj["show_pc_volume_dock"]?.Value<bool>() ?? false,
                    ShowSpotifyVolumeDock = pObj["show_spotify_volume_dock"]?.Value<bool>() ?? false,
                    ShowVoicemeeterVolumeDock = pObj["show_voicemeeter_volume_dock"]?.Value<bool>() ?? false,
                    VoicemeeterDockTarget = NormalizeVoicemeeterDockTarget(pObj["voicemeeter_dock_target"]?.ToString()),
                    PinnedRowEnabled = pObj["pinned_row_enabled"]?.Value<bool>() ?? false,
                    AutoReturnSeconds = pObj["auto_return_seconds"]?.Value<int>() ?? 0
                };
                if (pObj["auto_switch_button_ids"] is JArray importedAutoBtnIds)
                {
                    foreach (var idToken in importedAutoBtnIds)
                    {
                        var btnId = idToken?.ToString()?.Trim();
                        if (!string.IsNullOrWhiteSpace(btnId) && !profile.AutoSwitchButtonIds.Contains(btnId))
                        {
                            profile.AutoSwitchButtonIds.Add(btnId);
                        }
                    }
                }
                if (pObj["custom_volume_bars"] is JArray importedBars)
                {
                    foreach (var bObj in importedBars.OfType<JObject>())
                    {
                        var barTarget = bObj["target"]?.ToString() ?? string.Empty;
                        if (string.IsNullOrWhiteSpace(barTarget)) continue;
                        profile.CustomVolumeBars.Add(new CustomVolumeBarModel
                        {
                            Id = bObj["id"]?.ToString() ?? ("bar-" + Guid.NewGuid().ToString("N")[..8]),
                            Kind = bObj["kind"]?.ToString() ?? "output",
                            Target = barTarget,
                            Label = bObj["label"]?.ToString() ?? barTarget,
                            Color = bObj["color"]?.ToString() ?? "#3B82F6"
                        });
                    }
                }
                Profiles.Add(profile);

                int totalSlots = profile.TotalSlots;
                var importedByPos = new Dictionary<int, JObject>();
                foreach (var item in bArr.OfType<JObject>())
                {
                    int pos = item["position"]?.Value<int>() ?? -1;
                    if (pos >= 0 && pos < totalSlots) importedByPos[pos] = item;
                }

                for (int pos = 0; pos < totalSlots; pos++)
                {
                    if (importedByPos.TryGetValue(pos, out var bj))
                    {
                        var btn = new ButtonModel(pos, bj["label"]?.ToString() ?? "")
                        {
                            Id = $"btn-{newId}-{pos}",
                            ProfileId = newId,
                            IconName = bj["icon_name"]?.ToString() ?? "none",
                            ActionType = bj["action_type"]?.ToString() ?? "NONE",
                            ActionValue = bj["action_value"]?.ToString() ?? "",
                            BackgroundColor = bj["background_color"]?.ToString() ?? "#1E1E2E",
                            RequireConfirmation = bj["require_confirmation"]?.Value<bool>() ?? false,
                            IsPushToTalk = bj["is_push_to_talk"]?.Value<bool>() ?? false,
                            LongPressActionType = bj["long_press_action_type"]?.ToString(),
                            LongPressActionValue = bj["long_press_action_value"]?.ToString(),
                            DoubleTapActionType = bj["double_tap_action_type"]?.ToString(),
                            DoubleTapActionValue = bj["double_tap_action_value"]?.ToString(),
                            ToggleStateEnabled = bj["toggle_state_enabled"]?.Value<bool>() ?? false,
                            ToggleLabel = bj["toggle_label"]?.ToString(),
                            ToggleColor = bj["toggle_color"]?.ToString(),
                            ToggleIcon = bj["toggle_icon"]?.ToString(),
                            ToggleActionValue = bj["toggle_action_value"]?.ToString(),
                            ColSpan = Math.Max(1, bj["col_span"]?.Value<int>() ?? 1),
                            RowSpan = Math.Max(1, bj["row_span"]?.Value<int>() ?? 1),
                            LiveWidget = bj["live_widget"]?.ToString(),
                            FolderAutoReturnSec = bj["folder_auto_return_sec"]?.Value<int>() ?? 0,
                            WidgetKind = bj["widget_kind"]?.ToString() ?? "button",
                            DialMin = bj["dial_min"]?.Value<int>() ?? 0,
                            DialMax = bj["dial_max"]?.Value<int>() ?? 100,
                            DialStep = Math.Max(1, bj["dial_step"]?.Value<int>() ?? 5),
                            DialValue = bj["dial_value"]?.Value<int>() ?? 50,
                            DialUnit = bj["dial_unit"]?.ToString() ?? "%",
                            DialTarget = bj["dial_target"]?.ToString() ?? string.Empty,
                            DialPressActionType = bj["dial_press_action_type"]?.ToString(),
                            DialPressActionValue = bj["dial_press_action_value"]?.ToString()
                        };
                        if (bj["macro_steps"] is JArray steps)
                        {
                            foreach (var st in steps)
                            {
                                btn.MacroSteps.Add(new MacroStepModel
                                {
                                    ActionType = st["action_type"]?.ToString() ?? "KEYBOARD_HOTKEY",
                                    ActionValue = st["action_value"]?.ToString() ?? "",
                                    DelayMs = st["delay_ms"]?.Value<int>() ?? 150
                                });
                            }
                        }
                        btn.TryExtractIcon(btn.ActionValue);
                        _allButtons.Add(btn);
                    }
                    else
                    {
                        _allButtons.Add(new ButtonModel(pos, "")
                        {
                            Id = $"btn-{newId}-{pos}",
                            ProfileId = newId,
                            ActionType = "NONE",
                            ActionValue = "",
                            BackgroundColor = "#1E1E2E",
                            IconName = "none"
                        });
                    }
                }

                SelectedProfile = profile;
                await SyncFullWorkspace();
                StatusMessage = $"📥 Perfil '{profile.Name}' importado y sincronizado";
            }
            catch (Exception ex)
            {
                StatusMessage = $"⚠️ Error al importar perfil: {ex.Message}";
            }
        }

        private bool HandleProV3WebSocketMessage(string? type, JObject env)
        {
            if (type == "system_metrics" && env["payload"] is JObject metricsObj)
            {
                HandleSystemMetricsPayload(metricsObj);
                return true;
            }

            if (type == "audio_state" && env["payload"] is JObject audioObj)
            {
                HandleAudioStatePayload(audioObj);
                return true;
            }

            if (type == "live_state" && env["payload"] is JObject live)
            {
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    IsServerConnected = true;
                    var obs = live["obs"] as JObject;
                    bool streaming = obs?["is_streaming"]?.Value<bool>() ?? obs?["streaming"]?.Value<bool>() ?? false;
                    bool recording = obs?["is_recording"]?.Value<bool>() ?? obs?["recording"]?.Value<bool>() ?? false;
                    string scene = obs?["current_scene"]?.ToString() ?? string.Empty;
                    long streamSec = obs?["stream_duration_sec"]?.Value<long>() ?? 0;
                    long recSec = obs?["record_duration_sec"]?.Value<long>() ?? 0;
                    double cpu = live["cpu_percent"]?.Value<double>() ?? 0;
                    double gpu = live["gpu_percent"]?.Value<double>() ?? 0;
                    string localTime = live["local_time"]?.ToString() ?? "";
                    string defaultOut = live["default_output_name"]?.ToString() ?? "Predeterminada";
                    bool micMuted = live["mic_muted"]?.Value<bool>() ?? false;
                    if (live["master_muted"] != null)
                        IsPcMutedLive = live["master_muted"]!.Value<bool>();

                    var np = live["now_playing"] as JObject;
                    string npTitle = np?["title"]?.ToString() ?? "";
                    string npArtist = np?["artist"]?.ToString() ?? "";

                    IsObsLiveStreaming = streaming;
                    IsObsRecording = recording;
                    ObsCurrentSceneLive = scene;

                    // Actualizar estado en vivo multi-canvas / SE.Live (escenas verticales, visibilidad y multistream)
                    _obsCanvasScenesLive.Clear();
                    if (obs?["canvas_scenes"] is JObject cScenes)
                    {
                        foreach (var prop in cScenes.Properties())
                        {
                            var valStr = prop.Value?.ToString() ?? string.Empty;
                            if (!string.IsNullOrWhiteSpace(prop.Name) && !string.IsNullOrWhiteSpace(valStr))
                                _obsCanvasScenesLive[prop.Name] = valStr;
                        }
                    }

                    _obsSourceVisibilityLive.Clear();
                    if (obs?["source_visibility"] is JObject sVis)
                    {
                        foreach (var prop in sVis.Properties())
                        {
                            if (!string.IsNullOrWhiteSpace(prop.Name) && prop.Value?.Type == JTokenType.Boolean)
                                _obsSourceVisibilityLive[prop.Name] = prop.Value.Value<bool>();
                        }
                    }

                    _obsMultistreamTargetsLive.Clear();
                    if (obs?["multistream_targets"] is JObject msTargets)
                    {
                        foreach (var prop in msTargets.Properties())
                        {
                            if (!string.IsNullOrWhiteSpace(prop.Name) && prop.Value?.Type == JTokenType.Boolean)
                                _obsMultistreamTargetsLive[prop.Name] = prop.Value.Value<bool>();
                        }
                    }

                    DefaultAudioOutputName = defaultOut;
                    IsMicMutedLive = micMuted;
                    NowPlayingBanner = string.IsNullOrWhiteSpace(npTitle) ? "" : $"🎵 {npTitle} — {npArtist}";
                    NotifyObsChipsChanged();

                    var obsPart = streaming
                        ? $"🔴 EN VIVO ({FormatTime(streamSec)})"
                        : (recording ? $"⏺ REC ({FormatTime(recSec)})" : (string.IsNullOrWhiteSpace(scene) ? "OBS listo" : $"OBS: {scene}"));
                    LiveStatusBanner = $"{obsPart} • CPU {Math.Round(cpu)}% • GPU {Math.Round(gpu)}% • 🔊 {defaultOut}";

                    // Update live widget subtitles and unified OBS + TikTok + Audio live tally
                    foreach (var btn in GridButtons)
                    {
                        var lw = btn.LiveWidget?.ToUpperInvariant() ?? "";
                        btn.LiveSubtitle = lw switch
                        {
                            "CLOCK" => localTime,
                            "STREAM_TIMER" => streaming ? $"🔴 {FormatTime(streamSec)}" : (recording ? $"⏺ {FormatTime(recSec)}" : "00:00"),
                            "NOW_PLAYING" => string.IsNullOrWhiteSpace(npTitle) ? "Sin música" : npTitle,
                            "CPU_GPU" => $"CPU {Math.Round(cpu)}% · GPU {Math.Round(gpu)}%",
                            "OBS_STATS" => string.IsNullOrWhiteSpace(scene) ? "OBS Offline" : scene,
                            _ => string.Empty
                        };
                    }
                    RefreshGridLiveTally();
                });
                return true;
            }

            if (type == "audio_mixer_state" && env["payload"] is JObject mix)
            {
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    DefaultAudioOutputName = mix["default_output_name"]?.ToString() ?? "Predeterminada";
                    DefaultAudioInputName = mix["default_input_name"]?.ToString() ?? "Predeterminado";
                    IsMicMutedLive = mix["mic_muted"]?.Value<bool>() ?? false;
                    int micVol = mix["mic_volume_percent"]?.Value<int>() ?? 80;
                    if (!IsRecentlyDragged("mic:DEFAULT_MIC"))
                    {
                        _suppressMicVolumeCallback = true;
                        MicVolumePercent = Math.Clamp(micVol, 0, 100);
                        _suppressMicVolumeCallback = false;
                    }

                    AudioOutputDeviceModel ParseDevice(JObject o, string fallbackFlow)
                    {
                        var flow = o["flow"]?.ToString();
                        if (string.IsNullOrWhiteSpace(flow)) flow = fallbackFlow;
                        bool isVirt = o["is_virtual"]?.Value<bool>() ?? false;
                        var kind = o["device_kind"]?.ToString();
                        if (string.IsNullOrWhiteSpace(kind))
                            kind = isVirt ? (flow == "input" ? "virtual_input" : "virtual_output") : (flow == "input" ? "physical_input" : "physical_output");
                        var dev = new AudioOutputDeviceModel
                        {
                            Id = o["id"]?.ToString() ?? "",
                            Name = o["name"]?.ToString() ?? "",
                            IsDefault = o["is_default"]?.Value<bool>() ?? false,
                            Flow = flow,
                            Muted = o["muted"]?.Value<bool>() ?? false,
                            PeakPercent = o["peak_percent"]?.Value<int>() ?? 0,
                            IsVirtual = isVirt,
                            DeviceKind = kind,
                            SuppressVolumeCallback = true,
                            VolumePercent = Math.Clamp(o["volume_percent"]?.Value<int>() ?? 100, 0, 100)
                        };
                        dev.SuppressVolumeCallback = false;
                        return dev;
                    }

                    var parsedOutputs = new List<AudioOutputDeviceModel>();
                    if (mix["outputs"] is JArray outs)
                    {
                        foreach (var o in outs.OfType<JObject>())
                            parsedOutputs.Add(ParseDevice(o, "output"));
                    }

                    var parsedInputs = new List<AudioOutputDeviceModel>();
                    if (mix["inputs"] is JArray ins)
                    {
                        foreach (var i in ins.OfType<JObject>())
                            parsedInputs.Add(ParseDevice(i, "input"));
                    }

                    var parsedVirtual = new List<AudioOutputDeviceModel>();
                    if (mix["virtual_cables"] is JArray vc)
                    {
                        foreach (var v in vc.OfType<JObject>())
                            parsedVirtual.Add(ParseDevice(v, v["flow"]?.ToString() ?? "output"));
                    }
                    else
                    {
                        parsedVirtual.AddRange(parsedOutputs.Where(d => d.IsVirtual));
                        parsedVirtual.AddRange(parsedInputs.Where(d => d.IsVirtual));
                    }

                    var physOuts = parsedOutputs.Where(d => !d.IsVirtual).ToList();
                    var physIns = parsedInputs.Where(d => !d.IsVirtual).ToList();

                    SyncDeviceCollectionInPlace(AudioOutputs, parsedOutputs);
                    SyncDeviceCollectionInPlace(AudioInputs, parsedInputs);
                    SyncDeviceCollectionInPlace(VirtualAudioCables, parsedVirtual);
                    SyncDeviceCollectionInPlace(PhysicalAudioOutputs, physOuts);
                    SyncDeviceCollectionInPlace(PhysicalAudioInputs, physIns);

                    var parsedSessions = new List<AudioSessionItemModel>();
                    if (mix["sessions"] is JArray sess)
                    {
                        foreach (var s in sess.OfType<JObject>())
                        {
                            var proc = s["process_name"]?.ToString();
                            if (string.IsNullOrWhiteSpace(proc)) proc = s["app_name"]?.ToString() ?? "";
                            var disp = s["display_name"]?.ToString();
                            if (string.IsNullOrWhiteSpace(disp)) disp = proc;
                            int peakPct = s["peak_percent"]?.Value<int>() ?? (int)Math.Round((s["peak_level"]?.Value<double>() ?? 0.0) * 100.0);
                            var item = new AudioSessionItemModel
                            {
                                Pid = s["pid"]?.Value<uint>() ?? 0,
                                ProcessName = proc,
                                DisplayName = disp,
                                Muted = s["muted"]?.Value<bool>() ?? false,
                                PeakPercent = Math.Clamp(peakPct, 0, 100),
                                PeakLevel = s["peak_level"]?.Value<double>() ?? (peakPct / 100.0),
                                DeviceId = s["device_id"]?.ToString() ?? "",
                                DeviceName = s["device_name"]?.ToString() ?? "",
                                SuppressVolumeCallback = true,
                                VolumePercent = Math.Clamp(s["volume_percent"]?.Value<int>() ?? 100, 0, 100)
                            };
                            item.SuppressVolumeCallback = false;
                            parsedSessions.Add(item);
                        }
                    }
                    SyncSessionCollectionInPlace(AudioSessions, parsedSessions);

                    // Sync live volume/mute/peak into the active profile's custom vertical volume bars
                    if (SelectedProfile != null && SelectedProfile.CustomVolumeBars.Count > 0)
                    {
                        var allDevices = parsedOutputs.Concat(parsedInputs).ToList();
                        foreach (var bar in SelectedProfile.CustomVolumeBars)
                        {
                            bar.VolumeChangedCallback = OnCustomVolumeBarSliderChanged;
                            var kind = (bar.Kind ?? "output").ToLowerInvariant();
                            if (kind == "mic")
                            {
                                bar.Muted = IsMicMutedLive;
                                if (!IsRecentlyDragged("mic:DEFAULT_MIC"))
                                {
                                    bar.SuppressVolumeCallback = true;
                                    bar.VolumePercent = MicVolumePercent;
                                    bar.SuppressVolumeCallback = false;
                                }
                            }
                            else if (kind == "app")
                            {
                                var matchSess = parsedSessions.FirstOrDefault(s =>
                                    string.Equals(s.EffectiveTarget, bar.Target, StringComparison.OrdinalIgnoreCase) ||
                                    string.Equals(s.DisplayName, bar.Target, StringComparison.OrdinalIgnoreCase));
                                if (matchSess != null)
                                {
                                    bar.Muted = matchSess.Muted;
                                    bar.PeakPercent = matchSess.PeakPercent;
                                    if (!IsRecentlyDragged($"app:{bar.Target}"))
                                    {
                                        bar.SuppressVolumeCallback = true;
                                        bar.VolumePercent = matchSess.VolumePercent;
                                        bar.SuppressVolumeCallback = false;
                                    }
                                }
                            }
                            else
                            {
                                var matchDev = allDevices.FirstOrDefault(d =>
                                    string.Equals(d.Id, bar.Target, StringComparison.OrdinalIgnoreCase) ||
                                    string.Equals(d.Name, bar.Target, StringComparison.OrdinalIgnoreCase));
                                if (matchDev != null)
                                {
                                    bar.Muted = matchDev.Muted;
                                    bar.PeakPercent = matchDev.PeakPercent;
                                    if (!IsRecentlyDragged($"dev:{bar.Target}"))
                                    {
                                        bar.SuppressVolumeCallback = true;
                                        bar.VolumePercent = matchDev.VolumePercent;
                                        bar.SuppressVolumeCallback = false;
                                    }
                                }
                            }
                        }
                    }

                    UpdateAudioHubBarMembershipFlags();
                    UpdateAudioMixerTallyIds(
                        mix["default_output_id"]?.ToString() ?? string.Empty,
                        mix["default_input_id"]?.ToString() ?? string.Empty);
                    OnPropertyChanged(nameof(HasVirtualAudioCables));
                    OnPropertyChanged(nameof(HasPhysicalAudioOutputs));
                    OnPropertyChanged(nameof(HasPhysicalAudioInputs));
                    OnPropertyChanged(nameof(HasAudioSessions));
                    OnPropertyChanged(nameof(AudioHubSummaryText));
                });
                return true;
            }

            if (type == "pairing_info" && env["payload"] is JObject pi)
            {
                var info = new PairingInfoPayload
                {
                    Host = pi["host"]?.ToString() ?? "127.0.0.1",
                    Port = pi["port"]?.Value<int>() ?? 8081,
                    TlsEnabled = pi["tls_enabled"]?.Value<bool>() ?? false,
                    TlsPort = pi["tls_port"]?.Value<int?>(),
                    TlsFingerprint = pi["tls_fingerprint"]?.ToString(),
                    TlsFingerprintColon = pi["tls_fingerprint_colon"]?.ToString(),
                    PinEnabled = pi["pin_enabled"]?.Value<bool>() ?? false,
                    Pin = pi["pin"]?.ToString(),
                    RequireApproval = pi["require_approval"]?.Value<bool>() ?? false,
                    AndroidQrUri = pi["android_qr_uri"]?.ToString() ?? "",
                    WebUrl = pi["web_url"]?.ToString() ?? "",
                    McpUrl = pi["mcp_url"]?.ToString() ?? ""
                };
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    RequirePairingApproval = info.RequireApproval;
                    if (!string.IsNullOrWhiteSpace(info.WebUrl))
                        ServerWebAccessUrl = info.WebUrl;
                    if (!string.IsNullOrWhiteSpace(info.TlsFingerprintColon))
                        ServerTlsFingerprintColon = info.TlsFingerprintColon;
                    PairingInfoReceived?.Invoke(info);
                });
                return true;
            }

            if (type == "pairing_request" && env["payload"] is JObject pr)
            {
                var req = new PairingRequestArgs
                {
                    ConnId = pr["conn_id"]?.Value<ulong>() ?? 0,
                    Uuid = pr["uuid"]?.ToString() ?? "",
                    DisplayName = pr["display_name"]?.ToString() ?? "Nuevo dispositivo",
                    Ip = pr["ip"]?.ToString() ?? "",
                    IsWebViewer = pr["is_web_viewer"]?.Value<bool>() ?? false,
                    VerificationCode = pr["verification_code"]?.ToString() ?? ""
                };
                Application.Current?.Dispatcher?.Invoke(() => PairingRequestReceived?.Invoke(req));
                return true;
            }

            if (type == "web_sessions_updated" && env["payload"] is JObject wsInfo)
            {
                var activeCount = wsInfo["active_count"]?.Value<int>() ?? 0;
                var approvedCount = wsInfo["approved_count"]?.Value<int>() ?? 0;
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    ActiveWebSessionsCount = Math.Max(activeCount, approvedCount);
                });
                return true;
            }

            if (type == "web_access_info" && env["payload"] is JObject waInfo)
            {
                var registered = waInfo["registered"]?.Value<bool>() ?? false;
                var pin = waInfo["pin"]?.ToString() ?? "";
                var deviceName = waInfo["device_name"]?.ToString() ?? "🌐 Dispositivo Web";
                var serverUrl = waInfo["url"]?.ToString() ?? "";
                var tlsFpColon = waInfo["tls_fingerprint_colon"]?.ToString() ?? "";
                var activeCount = waInfo["active_count"]?.Value<int>() ?? 0;
                var approvedCount = waInfo["approved_count"]?.Value<int>() ?? 0;
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    bool wasRegistered = IsWebDeviceRegistered;
                    IsWebDeviceRegistered = registered;
                    WebAccessPin = registered ? pin : string.Empty;
                    if (!string.IsNullOrWhiteSpace(serverUrl))
                    {
                        ServerWebAccessUrl = serverUrl;
                    }
                    if (!string.IsNullOrWhiteSpace(tlsFpColon))
                    {
                        ServerTlsFingerprintColon = tlsFpColon;
                    }
                    if (!string.IsNullOrWhiteSpace(deviceName))
                    {
                        WebDeviceName = deviceName;
                    }
                    ActiveWebSessionsCount = Math.Max(activeCount, approvedCount);
                    WebPinValidationError = string.Empty;
                    if (registered)
                    {
                        IsEditingWebPin = false;
                        WebPinInput = string.Empty;
                        if (!wasRegistered)
                        {
                            StatusMessage = "✅ Dispositivo Web registrado permanentemente. Ya aparece en Dispositivos Conectados.";
                        }
                    }
                });
                return true;
            }

            if (type == "web_access_error" && env["payload"] is JObject waErr)
            {
                var errMsg = waErr["message"]?.ToString() ?? "Error al guardar la configuración web.";
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    WebPinValidationError = errMsg;
                    StatusMessage = $"⚠️ {errMsg}";
                });
                return true;
            }

            if (type == "ai_config" && env["payload"] is JObject ai)
            {
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    AiProvider = ai["provider"]?.ToString() ?? "ollama";
                    AiEndpoint = ai["endpoint"]?.ToString() ?? "http://127.0.0.1:11434/api/generate";
                    AiModel = ai["model"]?.ToString() ?? "llama3.2";
                    AiApiKey = ai["api_key"]?.ToString() ?? "";
                });
                return true;
            }

            if (type == "twitch_config" && env["payload"] is JObject tw)
            {
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    TwitchClientId = tw["client_id"]?.ToString() ?? "";
                    TwitchOAuthToken = tw["oauth_token"]?.ToString() ?? "";
                    TwitchBroadcasterId = tw["broadcaster_id"]?.ToString() ?? "";
                    TwitchModeratorId = tw["moderator_id"]?.ToString() ?? "";
                });
                return true;
            }

            return false;
        }

        private static string FormatTime(long totalSeconds)
        {
            if (totalSeconds < 0) totalSeconds = 0;
            var ts = TimeSpan.FromSeconds(totalSeconds);
            return ts.TotalHours >= 1 ? ts.ToString(@"h\:mm\:ss") : ts.ToString(@"mm\:ss");
        }

        private static string SanitizeFileName(string name)
        {
            foreach (var c in Path.GetInvalidFileNameChars())
                name = name.Replace(c, '_');
            return string.IsNullOrWhiteSpace(name) ? "perfil" : name.Trim();
        }
    }
}
