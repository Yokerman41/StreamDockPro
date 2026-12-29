using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Windows.Threading;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using StreamDockWinUI.Models;
using StreamDockWinUI.Services;

namespace StreamDockWinUI.ViewModels
{
    /// <summary>
    /// ViewModel principal del Editor PC. Dividido en archivos parciales por responsabilidad:
    /// - MainViewModel.cs: estado observable, ciclo de vida, IP local y grabación de atajos.
    /// - MainViewModel.Sync.cs: sincronización WebSocket y auto-cambio de perfil.
    /// - MainViewModel.Profiles.cs: gestión de perfiles y barras de volumen del perfil.
    /// - MainViewModel.Actions.cs: configuración, presets, ejecución de botones y escaneo OBS.
    /// </summary>
    public partial class MainViewModel : ObservableObject, IDisposable
    {
        [DllImport("user32.dll")]
        private static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);

        [DllImport("user32.dll")]
        private static extern bool LockWorkStation();

        private const uint KEYEVENTF_KEYUP = 0x0002;

        private readonly WebSocketService _webSocketService;

        [ObservableProperty]
        private string _selectedClientUuid = string.Empty;

        [ObservableProperty]
        private ObservableCollection<ClientDeviceItem> _connectedClients = new();

        public bool HasConnectedClients => ConnectedClients.Count > 0;

        [ObservableProperty]
        private ClientDeviceItem? _selectedClient;

        partial void OnSelectedClientChanged(ClientDeviceItem? value)
        {
            if (value != null)
            {
                SelectedClientUuid = value.Uuid;
                StatusMessage = $"📱 Dispositivo conectado: {value.DisplayName}";
                _ = RequestWorkspaceAsync();
            }
            else
            {
                SelectedClientUuid = string.Empty;
                StatusMessage = LocalizationService.Get(
                    "Str_NoDevicesStatus",
                    "Sin dispositivos conectados. Esperando conexión desde la app Android…");
            }
        }

        [ObservableProperty]
        private ObservableCollection<ButtonModel> _gridButtons = new();

        private List<ButtonModel> _allButtons = new();

        [ObservableProperty]
        private ObservableCollection<ProfileModel> _profiles = new();

        [ObservableProperty]
        private ProfileModel? _selectedProfile;

        [ObservableProperty]
        private string _activeProfileId = string.Empty;

        [ObservableProperty]
        private string _editingProfileName = string.Empty;

        [ObservableProperty]
        private string _editingProfileAutoProcess = string.Empty;

        [ObservableProperty]
        private int _editingProfileRows = 4;

        [ObservableProperty]
        private int _editingProfileCols = 5;

        public int[] AvailableGridSizes { get; } = new[] { 1, 2, 3, 4, 5, 6, 7, 8 };

        public int ActiveGridRows => SelectedProfile?.SafeGridRows ?? 4;
        public int ActiveGridCols => SelectedProfile?.SafeGridCols ?? 5;
        public string ActiveGridDimensionsLabel => $"{ActiveGridRows} × {ActiveGridCols}";

        public void NotifyActiveGridDimensionsChanged()
        {
            OnPropertyChanged(nameof(ActiveGridRows));
            OnPropertyChanged(nameof(ActiveGridCols));
            OnPropertyChanged(nameof(ActiveGridDimensionsLabel));
            RecalculateGridLayout();
        }

        public void RecalculateGridLayout()
        {
            DeckGridLayoutHelper.ApplyLayout(ActiveGridRows, ActiveGridCols, GridButtons);
        }

        [ObservableProperty]
        private bool _isAutoProfileSwitchEnabled = true;

        [ObservableProperty]
        private bool _isStartWithWindowsEnabled;

        private bool _isUpdatingStartWithWindows;

        partial void OnIsStartWithWindowsEnabledChanged(bool value)
        {
            if (_isUpdatingStartWithWindows) return;

            var (success, message) = WindowsStartupService.SetAutoStart(value);
            if (!success)
            {
                _isUpdatingStartWithWindows = true;
                IsStartWithWindowsEnabled = !value;
                _isUpdatingStartWithWindows = false;
                StatusMessage = $"⚠️ {message}";
                return;
            }

            StatusMessage = value
                ? $"🚀 {message}"
                : $"⏸️ {message}";
        }

        [ObservableProperty]
        private bool _isRecordingHotkey = false;

        [ObservableProperty]
        private string _localIpDisplay = "127.0.0.1:8081";

        partial void OnLocalIpDisplayChanged(string value)
        {
            OnPropertyChanged(nameof(WebAccessUrl));
            OnPropertyChanged(nameof(WebAccessTooltip));
        }

        private DispatcherTimer? _autoSwitchTimer;
        private string? _lastForegroundProcess;

        private long _workspaceVersion = 1;

        [ObservableProperty]
        private ButtonModel? _selectedButton;

        [ObservableProperty]
        private ButtonModel? _movingButton;

        public IReadOnlyList<LanguageOption> AvailableLanguages => LocalizationService.SupportedOptions;

        [ObservableProperty]
        private LanguageOption _selectedLanguageOption = LocalizationService.SupportedOptions
            .FirstOrDefault(o => string.Equals(o.Code, LocalizationService.SelectedCode, StringComparison.OrdinalIgnoreCase))
            ?? LocalizationService.SupportedOptions[0];

        private bool _isInitializingLanguage;

        partial void OnSelectedLanguageOptionChanged(LanguageOption value)
        {
            if (_isInitializingLanguage || value == null) return;
            LocalizationService.ApplyLanguage(value.Code, persist: true);
            OnPropertyChanged(nameof(SaveButtonText));
            OnPropertyChanged(nameof(RevokeWebButtonText));
            OnPropertyChanged(nameof(WebSessionsSummaryText));
            OnPropertyChanged(nameof(WebAccessTooltip));
            OnPropertyChanged(nameof(LinkedAppHeaderText));
            OnPropertyChanged(nameof(FilteredUrlCountLabel));
            OnPropertyChanged(nameof(AutoSwitchButtonPlaceholderText));
            OnPropertyChanged(nameof(SelectedButtonAutoSwitchHint));
            foreach (var cat in UrlCategories)
            {
                cat.RefreshLocalizedLabel();
            }
            SyncProActionPickersFromSelectedButton();
            StatusMessage = $"{LocalizationService.Get("Str_LanguageUpdated", "🌐 Language updated.")} ({value.DisplayLabel})";
            _ = _webSocketService.SendMessageAsync(new
            {
                type = "set_language",
                payload = new { lang = LocalizationService.EffectiveCode }
            });
        }

        [ObservableProperty]
        private bool _hasUnsavedChanges;

        public int PendingUnsavedCount => _allButtons.Count(b => b.HasUnsavedChanges);

        public string SaveButtonText
        {
            get
            {
                var saveLabel = LocalizationService.Get("Str_Save", "Save");
                var pending = PendingUnsavedCount;
                if (pending > 1) return $"● {saveLabel} ({pending})";
                return (HasUnsavedChanges || pending == 1) ? $"● {saveLabel}" : saveLabel;
            }
        }

        partial void OnHasUnsavedChangesChanged(bool value) => OnPropertyChanged(nameof(SaveButtonText));

        public void MarkButtonUnsaved(ButtonModel? button)
        {
            if (button != null)
            {
                button.HasUnsavedChanges = true;
            }
            HasUnsavedChanges = true;
            OnPropertyChanged(nameof(PendingUnsavedCount));
            OnPropertyChanged(nameof(SaveButtonText));
        }

        public void ClearAllUnsavedFlags()
        {
            foreach (var b in _allButtons)
            {
                b.HasUnsavedChanges = false;
            }
            HasUnsavedChanges = false;
            OnPropertyChanged(nameof(PendingUnsavedCount));
            OnPropertyChanged(nameof(SaveButtonText));
        }

        public void RefreshUnsavedState()
        {
            var pending = PendingUnsavedCount;
            HasUnsavedChanges = pending > 0;
            OnPropertyChanged(nameof(PendingUnsavedCount));
            OnPropertyChanged(nameof(SaveButtonText));
        }

        private ButtonModel? _clipboardButton;

        public bool HasClipboardButton => _clipboardButton != null;

        [ObservableProperty]
        private string _selectedCategoryTab = "AUDIO_PC";

        public bool IsBrowseFileVisible => SelectedCategoryTab == "LAUNCH_APP";

        partial void OnSelectedCategoryTabChanged(string value) => OnPropertyChanged(nameof(IsBrowseFileVisible));

        public string[] AvailableStepActionTypes { get; } = new[]
        {
            "MEDIA_CONTROL",
            "KEYBOARD_HOTKEY",
            "OBS_SCENE_SWITCH",
            "TIKTOK_LIVE_STUDIO",
            "VOICEMEETER",
            "LAUNCH_APP",
            "SYSTEM_COMMAND",
            "NAVIGATE"
        };

        [ObservableProperty]
        private string _newMacroStepType = "MEDIA_CONTROL";

        [ObservableProperty]
        private string _newMacroStepValue = "PLAY_PAUSE";

        [ObservableProperty]
        private int _newMacroStepDelayMs = 200;

        private ButtonModel? _trackedSelectedButton;

        partial void OnSelectedButtonChanged(ButtonModel? value)
        {
            if (_trackedSelectedButton != null)
            {
                _trackedSelectedButton.PropertyChanged -= OnSelectedButtonPropertyChanged;
            }
            _trackedSelectedButton = value;
            if (_trackedSelectedButton != null)
            {
                _trackedSelectedButton.PropertyChanged += OnSelectedButtonPropertyChanged;
            }
            SyncProActionPickersFromSelectedButton();
            RefreshUnsavedState();
        }

        private void OnSelectedButtonPropertyChanged(object? sender, System.ComponentModel.PropertyChangedEventArgs e)
        {
            if (e.PropertyName is nameof(ButtonModel.ActionType)
                or nameof(ButtonModel.ActionValue)
                or nameof(ButtonModel.Label))
            {
                if (!_isUpdatingButtonFromProPickers && !_isSyncingProActionPickers)
                {
                    if (e.PropertyName == nameof(ButtonModel.ActionValue))
                    {
                        RetargetLinkedAppProActionsIfNeeded(sender as ButtonModel ?? _trackedSelectedButton);
                    }
                    SyncProActionPickersFromSelectedButton();
                }
            }
            else if (e.PropertyName is nameof(ButtonModel.LongPressActionType)
                or nameof(ButtonModel.DoubleTapActionType))
            {
                if (!_isUpdatingButtonFromProPickers && !_isSyncingProActionPickers)
                {
                    SyncProActionPickersFromSelectedButton();
                }
            }

            if (e.PropertyName is nameof(ButtonModel.Label)
                or nameof(ButtonModel.BackgroundColor)
                or nameof(ButtonModel.ActionType)
                or nameof(ButtonModel.ActionValue)
                or nameof(ButtonModel.IconName)
                or nameof(ButtonModel.RequireConfirmation)
                or nameof(ButtonModel.IsPushToTalk)
                or nameof(ButtonModel.LongPressActionType)
                or nameof(ButtonModel.LongPressActionValue)
                or nameof(ButtonModel.DoubleTapActionType)
                or nameof(ButtonModel.DoubleTapActionValue)
                or nameof(ButtonModel.ToggleStateEnabled)
                or nameof(ButtonModel.ToggleLabel)
                or nameof(ButtonModel.ToggleColor)
                or nameof(ButtonModel.ToggleIcon)
                or nameof(ButtonModel.ToggleActionValue)
                or nameof(ButtonModel.ColSpan)
                or nameof(ButtonModel.RowSpan)
                or nameof(ButtonModel.LiveWidget)
                or nameof(ButtonModel.FolderAutoReturnSec)
                or nameof(ButtonModel.WidgetKind)
                or nameof(ButtonModel.DialMin)
                or nameof(ButtonModel.DialMax)
                or nameof(ButtonModel.DialStep)
                or nameof(ButtonModel.DialValue)
                or nameof(ButtonModel.DialUnit)
                or nameof(ButtonModel.DialTarget)
                or nameof(ButtonModel.DialPressActionType)
                or nameof(ButtonModel.DialPressActionValue))
            {
                MarkButtonUnsaved(sender as ButtonModel ?? _trackedSelectedButton);
            }

            if (e.PropertyName is nameof(ButtonModel.ColSpan)
                or nameof(ButtonModel.RowSpan)
                or nameof(ButtonModel.ActionType)
                or nameof(ButtonModel.Label)
                or nameof(ButtonModel.IconName)
                or nameof(ButtonModel.BackgroundColor)
                or nameof(ButtonModel.WidgetKind))
            {
                RecalculateGridLayout();
            }
        }

        public ButtonModel.DialActionPreset[] AvailableDialActionPresets => ButtonModel.CoherentDialPresets;

        [ObservableProperty]
        private bool _hasPcVolumeBarInProfile;

        [ObservableProperty]
        private bool _hasSpotifyVolumeBarInProfile;

        [ObservableProperty]
        private bool _hasVoicemeeterVolumeBarInProfile;

        private static readonly ObservableCollection<CustomVolumeBarModel> EmptyCustomVolumeBars = new();

        public ObservableCollection<CustomVolumeBarModel> ActiveCustomVolumeBars =>
            SelectedProfile?.CustomVolumeBars ?? EmptyCustomVolumeBars;

        public bool HasCustomVolumeBars => (SelectedProfile?.CustomVolumeBars?.Count ?? 0) > 0;

        public bool HasAnyProfileVolumeBar =>
            HasPcVolumeBarInProfile || HasSpotifyVolumeBarInProfile || HasVoicemeeterVolumeBarInProfile || HasCustomVolumeBars;

        [ObservableProperty]
        private int _pcVolumeLevel = 80;

        [ObservableProperty]
        private int _spotifyVolumeLevel = 85;

        [ObservableProperty]
        private int _voicemeeterVolumeLevel = 80;

        [ObservableProperty]
        private string _voicemeeterDockTarget = "STRIP0";

        public string VoicemeeterDockTargetLabel => VoicemeeterDockTarget?.ToUpperInvariant() switch
        {
            "STRIP0" => "Mic",
            "STRIP3" => "VAIO",
            "STRIP4" => "AUX",
            "BUSA1" => "A1",
            "BUSA2" => "A2",
            "BUSB1" => "B1",
            _ => "Mic"
        };

        partial void OnVoicemeeterDockTargetChanged(string value) =>
            OnPropertyChanged(nameof(VoicemeeterDockTargetLabel));

        [ObservableProperty]
        private bool _isVoicemeeterTargetMuted;

        private bool _isRefreshingVolumeSliders;
        private DateTime _lastVmSliderSendUtc = DateTime.MinValue;
        private System.Threading.CancellationTokenSource? _vmSliderTrailingCts;
        private readonly Dictionary<string, int> _vmTargetLevels = new(StringComparer.OrdinalIgnoreCase);
        private readonly Dictionary<string, bool> _vmTargetMutes = new(StringComparer.OrdinalIgnoreCase);

        [ObservableProperty]
        private string _statusMessage = "Conectando con el servidor local…";

        [ObservableProperty]
        private string _obsHost = "127.0.0.1";

        [ObservableProperty]
        private string _obsPort = "4455";

        [ObservableProperty]
        private string _obsPassword = string.Empty;

        [ObservableProperty]
        private string _obsScanStatus = "Pulsa «Escanear escenas y fuentes OBS» para sincronizar con OBS Studio";

        [ObservableProperty]
        private bool _isObsScanning = false;

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _obsScenes = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _obsSources = new();

        public bool HasObsScenes => ObsScenes.Count > 0;
        public bool HasObsSources => ObsSources.Count > 0;

        [ObservableProperty]
        private string _tikTokScanStatus = "Abre TikTok LIVE Studio y pulsa «Escanear escenas y fuentes de TikTok»";

        [ObservableProperty]
        private bool _isTikTokScanning = false;

        [ObservableProperty]
        private bool _isTikTokConnected = false;

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokScenes = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokSources = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokMicChannels = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokAudioChannels = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokSoundEffects = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokVibes = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokVoteTypes = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokCameraEffects = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokAudioFilters = new();

        public bool HasTikTokScenes => TikTokScenes.Count > 0;
        public bool HasTikTokSources => TikTokSources.Count > 0;
        public bool HasTikTokMicChannels => TikTokMicChannels.Count > 0;
        public bool HasTikTokAudioChannels => TikTokAudioChannels.Count > 0;
        public bool HasTikTokSoundEffects => TikTokSoundEffects.Count > 0;
        public bool HasTikTokVibes => TikTokVibes.Count > 0;
        public bool HasTikTokVoteTypes => TikTokVoteTypes.Count > 0;
        public bool HasTikTokCameraEffects => TikTokCameraEffects.Count > 0;
        public bool HasTikTokAudioFilters => TikTokAudioFilters.Count > 0;

        [ObservableProperty]
        private bool _isSpotifyInstalled = SpotifyController.IsSpotifyInstalled();

        private bool _isLoadingObsSettings = false;

        partial void OnObsHostChanged(string value) => SaveAndSyncObsConfig();
        partial void OnObsPortChanged(string value) => SaveAndSyncObsConfig();
        partial void OnObsPasswordChanged(string value) => SaveAndSyncObsConfig();

        public MainViewModel() : this(new WebSocketService())
        {
        }

        public MainViewModel(WebSocketService webSocketService)
        {
            _webSocketService = webSocketService;
            _isUpdatingStartWithWindows = true;
            IsStartWithWindowsEnabled = WindowsStartupService.IsAutoStartEnabled();
            _isUpdatingStartWithWindows = false;
            _isInitializingLanguage = true;
            SelectedLanguageOption = LocalizationService.SupportedOptions
                .FirstOrDefault(o => string.Equals(o.Code, LocalizationService.SelectedCode, StringComparison.OrdinalIgnoreCase))
                ?? LocalizationService.SupportedOptions[0];
            _isInitializingLanguage = false;
            DetectLocalIpAddress();
            LoadObsSettings();
            InitializeClients();
            InitializeWindowsHotkeysCatalog();
            InitializeUrlPresetsCatalog();
            SubscribeWebSocketEvents();
            SaveAndSyncObsConfig();
            StartAutoProfileMonitor();
        }

        public void Dispose()
        {
            _autoSwitchTimer?.Stop();
            _webSocketService.OnMessageReceived -= HandleWebSocketMessage;
            _webSocketService.OnConnected -= HandleWebSocketConnected;
            _webSocketService.OnDisconnected -= HandleWebSocketDisconnected;
            _webSocketService.Dispose();
        }

        private static string InferCategoryTab(ButtonModel? btn)
        {
            if (btn == null) return "AUDIO_PC";
            var type = btn.ActionType ?? "NONE";
            var val = btn.ActionValue ?? string.Empty;

            return type switch
            {
                "AUDIO_MIXER" => "AUDIO_MIXER",
                "SOUNDBOARD" => "SOUNDBOARD",
                "OPEN_URL" => "OPEN_URL",
                "VOICEMEETER" => "VOICEMEETER",
                _ when val.StartsWith("VOICEMEETER_", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("VOLUME_SLIDER_VM_", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("VM_", StringComparison.OrdinalIgnoreCase) => "VOICEMEETER",
                _ when val.StartsWith("CYCLE_AUDIO_", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("SET_AUDIO_", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("DEVICE_MUTE:", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("DEVICE_VOL:", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("VOLUME_SLIDER_DEVICE:", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("APP_MUTE:", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("APP_VOL:", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("VOLUME_SLIDER_APP:", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("MIC_MUTE_TOGGLE", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("MIC_SET_VOL:", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("VOLUME_SLIDER_MIC", StringComparison.OrdinalIgnoreCase) => "AUDIO_MIXER",
                "MEDIA_CONTROL" when val.StartsWith("SPOTIFY_", StringComparison.OrdinalIgnoreCase) || val.StartsWith("VOLUME_SLIDER_SPOTIFY", StringComparison.OrdinalIgnoreCase) => "SPOTIFY",
                "MEDIA_CONTROL" => "AUDIO_PC",
                "LAUNCH_APP" when WindowController.IsWindowAction(val) => "WINDOWS",
                "SYSTEM_COMMAND" when string.Equals(val, "SHOW_DESKTOP", StringComparison.OrdinalIgnoreCase) => "WINDOWS",
                "LAUNCH_APP" or "LAUNCH_SHORTCUT" => "LAUNCH_APP",
                "KEYBOARD_HOTKEY" => "KEYBOARD_HOTKEY",
                "OBS_SCENE_SWITCH" => "OBS_SCENE_SWITCH",
                "TIKTOK_LIVE_STUDIO" => "TIKTOK_LIVE_STUDIO",
                "NAVIGATE" => "NAVIGATE",
                "SYSTEM_COMMAND" => "SYSTEM_COMMAND",
                "STREAMER_BOT_ACTION" => "STREAMER_BOT_ACTION",
                _ => "AUDIO_PC"
            };
        }

        public void DetectLocalIpAddress()
        {
            try
            {
                string? bestIp = null;
                foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                    var props = ni.GetIPProperties();
                    if (props.GatewayAddresses.Count == 0) continue;

                    foreach (var ua in props.UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(ua.Address))
                        {
                            bestIp = ua.Address.ToString();
                            break;
                        }
                    }
                    if (bestIp != null) break;
                }

                if (bestIp == null)
                {
                    bestIp = Dns.GetHostEntry(Dns.GetHostName())
                        .AddressList
                        .FirstOrDefault(ip => ip.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(ip))
                        ?.ToString() ?? "127.0.0.1";
                }

                LocalIpDisplay = $"{bestIp}:8081";
            }
            catch
            {
                LocalIpDisplay = "127.0.0.1:8081";
            }
        }

        [RelayCommand]
        public void CopyLocalIp()
        {
            try
            {
                System.Windows.Clipboard.SetText(LocalIpDisplay);
                StatusMessage = $"📋 Dirección IP copiada al portapapeles: {LocalIpDisplay} (introdúcela en la pestaña Config de la App)";
            }
            catch
            {
            }
        }

        [RelayCommand]
        public void ToggleHotkeyRecording()
        {
            IsRecordingHotkey = !IsRecordingHotkey;
            StatusMessage = IsRecordingHotkey
                ? "🔴 Grabando atajo: presiona cualquier combinación de teclas en tu teclado..."
                : "Grabación de atajo cancelada";
        }

        public void ApplyRecordedHotkey(string hotkeyString)
        {
            IsRecordingHotkey = false;
            if (SelectedButton == null || string.IsNullOrWhiteSpace(hotkeyString)) return;

            SelectedButton.ActionType = "KEYBOARD_HOTKEY";
            SelectedButton.ActionValue = hotkeyString;
            if (string.IsNullOrWhiteSpace(SelectedButton.Label) || SelectedButton.Label.StartsWith("Botón"))
            {
                SelectedButton.Label = hotkeyString;
            }
            if (string.IsNullOrWhiteSpace(SelectedButton.IconName) || SelectedButton.IconName == "none")
            {
                SelectedButton.IconName = "keyboard";
            }
            StatusMessage = $"⌨️ Atajo capturado automáticamente: {hotkeyString}";
        }

        private void InitializeClients()
        {
            ConnectedClients.Clear();
            SelectedClient = null;
            OnPropertyChanged(nameof(HasConnectedClients));
        }

        private void InitializeGrid()
        {
            GridButtons.Clear();
            for (int i = 0; i < 20; i++)
            {
                var label = i switch
                {
                    0 => "Bloc de Notas",
                    1 => "Línea de Comandos",
                    2 => "Explorador",
                    3 => "Calculadora",
                    _ => $"Botón {i + 1}"
                };

                var actionType = i switch
                {
                    0 => "LAUNCH_APP",
                    1 => "LAUNCH_APP",
                    2 => "LAUNCH_APP",
                    3 => "LAUNCH_APP",
                    _ => "KEYBOARD_HOTKEY"
                };

                var actionVal = i switch
                {
                    0 => @"C:\Windows\System32\notepad.exe",
                    1 => @"C:\Windows\System32\cmd.exe",
                    2 => @"C:\Windows\explorer.exe",
                    3 => @"C:\Windows\System32\calc.exe",
                    _ => "ALT+F1"
                };

                var bgColor = i switch
                {
                    0 => "#2A2A3C",
                    1 => "#2A2A3C",
                    2 => "#2A2A3C",
                    3 => "#2A2A3C",
                    _ => "#1E1E2E"
                };

                var btn = new ButtonModel(i, label)
                {
                    ActionType = actionType,
                    ActionValue = actionVal,
                    BackgroundColor = bgColor
                };

                btn.TryExtractIcon(actionVal);
                GridButtons.Add(btn);
            }

            RecalculateGridLayout();
            SelectButton(GridButtons.First());
        }
    }
}
