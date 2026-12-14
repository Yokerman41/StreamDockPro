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
    }

    public partial class AudioOutputDeviceModel : ObservableObject
    {
        [ObservableProperty] private string _id = string.Empty;
        [ObservableProperty] private string _name = string.Empty;
        [ObservableProperty] private bool _isDefault;
    }

    public class PairingInfoPayload
    {
        public string Host { get; set; } = "127.0.0.1";
        public int Port { get; set; } = 8081;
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
        [ObservableProperty] private bool _isMicMutedLive;

        [ObservableProperty] private ObservableCollection<AudioSessionItemModel> _audioSessions = new();
        [ObservableProperty] private ObservableCollection<AudioOutputDeviceModel> _audioOutputs = new();

        [ObservableProperty] private string _soundboardMode = "overlap";
        [ObservableProperty] private int _soundboardVolume = 85;
        [ObservableProperty] private bool _requirePairingApproval;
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

        public string RevokeWebButtonText =>
            ActiveWebSessionsCount > 0 ? $"🔒 Revocar Web ({ActiveWebSessionsCount})" : "🔒 Revocar Web";
        public string WebAccessUrl => $"http://{LocalIpDisplay}/";
        public string WebAccessPinFormatted =>
            WebAccessPin.Length == 6
                ? $"{WebAccessPin.Substring(0, 3)} · {WebAccessPin.Substring(3, 3)}"
                : "------";
        public string WebSessionsSummaryText
        {
            get
            {
                if (!IsWebDeviceRegistered)
                    return "Dispositivo Web aún no registrado";
                if (ActiveWebSessionsCount == 0)
                    return "Perfil permanente listo • 0 navegadores conectados";
                return ActiveWebSessionsCount == 1
                    ? "1 navegador autorizado en la red local"
                    : $"{ActiveWebSessionsCount} navegadores autorizados en la red local";
            }
        }
        public string WebAccessTooltip =>
            IsWebDeviceRegistered
                ? $"Dispositivo Web registrado ({WebAccessUrl}) • Ver instrucciones y PIN"
                : $"Registrar Dispositivo Web permanente con PIN de 6 dígitos ({WebAccessUrl})";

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
                SelectedButton.IconName = "🔊";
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
                    SelectedButton.Label = "🎲 " + Path.GetFileName(dlg.SelectedPath);
                SelectedButton.IconName = "🎲";
                SelectedButton.BackgroundColor = "#9333EA";
                HasUnsavedChanges = true;
                StatusMessage = $"🎲 Carpeta aleatoria configurada: {dlg.SelectedPath}";
            }
        }

        [RelayCommand]
        public void ApplyProV3Preset(string? presetKey)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(presetKey)) return;

            switch (presetKey)
            {
                // Soundboard
                case "SB_STOP_ALL":
                    SetBtn("Stop SFX", "🔇", "#DC2626", "SOUNDBOARD", "STOP_ALL");
                    break;

                // Abrir una URL en el navegador
                case "URL_YOUTUBE":
                    SetBtn("YouTube", "▶️", "#DC2626", "OPEN_URL", "https://www.youtube.com");
                    break;
                case "URL_TWITCH":
                    SetBtn("Twitch", "🟣", "#9146FF", "OPEN_URL", "https://www.twitch.tv");
                    break;
                case "URL_TIKTOK":
                    SetBtn("TikTok", "🎵", "#FE2C55", "OPEN_URL", "https://www.tiktok.com");
                    break;
                case "URL_GOOGLE":
                    SetBtn("Google", "🔍", "#2563EB", "OPEN_URL", "https://www.google.com");
                    break;
                case "URL_CHATGPT":
                    SetBtn("ChatGPT", "💬", "#10A37F", "OPEN_URL", "https://chatgpt.com");
                    break;
                case "URL_WHATSAPP":
                    SetBtn("WhatsApp", "📱", "#16A34A", "OPEN_URL", "https://web.whatsapp.com");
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

            SelectedButton.ActionType = "OPEN_URL";
            SelectedButton.ActionValue = raw;
            SelectedButton.LiveWidget = null;
            if (string.IsNullOrWhiteSpace(SelectedButton.IconName) || SelectedButton.IconName == "none")
                SelectedButton.IconName = "🌐";
            if (string.IsNullOrWhiteSpace(SelectedButton.Label))
                SelectedButton.Label = "Abrir Web";
            if (string.IsNullOrWhiteSpace(SelectedButton.BackgroundColor) || SelectedButton.BackgroundColor == "#1E1E2E")
                SelectedButton.BackgroundColor = "#2563EB";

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
            SelectedButton.Label = label;
            SelectedButton.IconName = icon;
            SelectedButton.BackgroundColor = bg;
            SelectedButton.ActionType = actionType;
            SelectedButton.ActionValue = actionValue;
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
                    icon_name = SelectedProfile.IconName,
                    background_color = SelectedProfile.BackgroundColor,
                    grid_rows = SelectedProfile.SafeGridRows,
                    grid_cols = SelectedProfile.SafeGridCols,
                    show_pc_volume_dock = SelectedProfile.ShowPcVolumeDock,
                    show_spotify_volume_dock = SelectedProfile.ShowSpotifyVolumeDock,
                    show_voicemeeter_volume_dock = SelectedProfile.ShowVoicemeeterVolumeDock,
                    voicemeeter_dock_target = SelectedProfile.VoicemeeterDockTarget,
                    pinned_row_enabled = SelectedProfile.PinnedRowEnabled,
                    auto_return_seconds = SelectedProfile.AutoReturnSeconds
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
                            FolderAutoReturnSec = bj["folder_auto_return_sec"]?.Value<int>() ?? 0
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
            if (type == "live_state" && env["payload"] is JObject live)
            {
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    var obs = live["obs"] as JObject;
                    bool streaming = obs?["streaming"]?.Value<bool>() ?? false;
                    bool recording = obs?["recording"]?.Value<bool>() ?? false;
                    string scene = obs?["current_scene"]?.ToString() ?? string.Empty;
                    long streamSec = obs?["stream_duration_sec"]?.Value<long>() ?? 0;
                    long recSec = obs?["record_duration_sec"]?.Value<long>() ?? 0;
                    double cpu = live["cpu_percent"]?.Value<double>() ?? 0;
                    double gpu = live["gpu_percent"]?.Value<double>() ?? 0;
                    string localTime = live["local_time"]?.ToString() ?? "";
                    string defaultOut = live["default_output_name"]?.ToString() ?? "Predeterminada";
                    bool micMuted = live["mic_muted"]?.Value<bool>() ?? false;

                    var np = live["now_playing"] as JObject;
                    string npTitle = np?["title"]?.ToString() ?? "";
                    string npArtist = np?["artist"]?.ToString() ?? "";

                    IsObsLiveStreaming = streaming;
                    IsObsRecording = recording;
                    ObsCurrentSceneLive = scene;
                    DefaultAudioOutputName = defaultOut;
                    IsMicMutedLive = micMuted;
                    NowPlayingBanner = string.IsNullOrWhiteSpace(npTitle) ? "" : $"🎵 {npTitle} — {npArtist}";

                    var obsPart = streaming
                        ? $"🔴 EN VIVO ({FormatTime(streamSec)})"
                        : (recording ? $"⏺ REC ({FormatTime(recSec)})" : (string.IsNullOrWhiteSpace(scene) ? "OBS listo" : $"OBS: {scene}"));
                    LiveStatusBanner = $"{obsPart} • CPU {Math.Round(cpu)}% • GPU {Math.Round(gpu)}% • 🔊 {defaultOut}";

                    // Update live tally & live widget subtitles on visible tiles
                    foreach (var btn in GridButtons)
                    {
                        bool tally = false;
                        var at = btn.ActionType?.ToUpperInvariant() ?? "";
                        var av = btn.ActionValue?.ToUpperInvariant() ?? "";
                        if (at is "OBS_SCENE_SWITCH" or "OBS_CONTROL")
                        {
                            if (av.Contains("STREAM") && streaming) tally = true;
                            else if (av.Contains("RECORD") && recording) tally = true;
                            else if (av.StartsWith("SWITCH_SCENE:") && !string.IsNullOrWhiteSpace(scene) &&
                                     string.Equals(av["SWITCH_SCENE:".Length..], scene, StringComparison.OrdinalIgnoreCase))
                                tally = true;
                        }
                        else if (at == "AUDIO_MIXER" && av == "TOGGLE_MIC_MUTE" && micMuted)
                        {
                            tally = true;
                        }
                        btn.IsLiveTallyActive = tally;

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
                });
                return true;
            }

            if (type == "audio_mixer_state" && env["payload"] is JObject mix)
            {
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    DefaultAudioOutputName = mix["default_output_name"]?.ToString() ?? "Predeterminada";
                    IsMicMutedLive = mix["mic_muted"]?.Value<bool>() ?? false;

                    AudioOutputs.Clear();
                    if (mix["outputs"] is JArray outs)
                    {
                        foreach (var o in outs.OfType<JObject>())
                        {
                            AudioOutputs.Add(new AudioOutputDeviceModel
                            {
                                Id = o["id"]?.ToString() ?? "",
                                Name = o["name"]?.ToString() ?? "",
                                IsDefault = o["is_default"]?.Value<bool>() ?? false
                            });
                        }
                    }

                    AudioSessions.Clear();
                    if (mix["sessions"] is JArray sess)
                    {
                        foreach (var s in sess.OfType<JObject>())
                        {
                            AudioSessions.Add(new AudioSessionItemModel
                            {
                                Pid = s["pid"]?.Value<uint>() ?? 0,
                                ProcessName = s["process_name"]?.ToString() ?? "",
                                DisplayName = s["display_name"]?.ToString() ?? "",
                                VolumePercent = s["volume_percent"]?.Value<int>() ?? 100,
                                Muted = s["muted"]?.Value<bool>() ?? false,
                                PeakLevel = s["peak_level"]?.Value<double>() ?? 0
                            });
                        }
                    }
                });
                return true;
            }

            if (type == "pairing_info" && env["payload"] is JObject pi)
            {
                var info = new PairingInfoPayload
                {
                    Host = pi["host"]?.ToString() ?? "127.0.0.1",
                    Port = pi["port"]?.Value<int>() ?? 8081,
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
                var activeCount = waInfo["active_count"]?.Value<int>() ?? 0;
                var approvedCount = waInfo["approved_count"]?.Value<int>() ?? 0;
                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    bool wasRegistered = IsWebDeviceRegistered;
                    IsWebDeviceRegistered = registered;
                    WebAccessPin = registered ? pin : string.Empty;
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
