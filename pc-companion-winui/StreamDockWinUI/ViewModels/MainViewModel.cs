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
        private string _selectedClientUuid = "UUID-AAA-111";

        [ObservableProperty]
        private ObservableCollection<ClientDeviceItem> _connectedClients = new();

        [ObservableProperty]
        private ClientDeviceItem? _selectedClient;

        partial void OnSelectedClientChanged(ClientDeviceItem? value)
        {
            if (value != null)
            {
                SelectedClientUuid = value.Uuid;
                StatusMessage = $"Dispositivo Activo: {value.DisplayName} ({value.Uuid})";
                _ = RequestWorkspaceAsync();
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
            StatusMessage = $"{LocalizationService.Get("Str_LanguageUpdated", "🌐 Language updated.")} ({value.DisplayLabel})";
            _ = _webSocketService.SendMessageAsync(new
            {
                type = "set_language",
                payload = new { lang = LocalizationService.EffectiveCode }
            });
        }

        [ObservableProperty]
        private bool _hasUnsavedChanges;

        public string SaveButtonText
        {
            get
            {
                var saveLabel = LocalizationService.Get("Str_Save", "Save");
                return HasUnsavedChanges ? $"● {saveLabel}" : saveLabel;
            }
        }

        partial void OnHasUnsavedChangesChanged(bool value) => OnPropertyChanged(nameof(SaveButtonText));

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
            HasUnsavedChanges = false;
        }

        private void OnSelectedButtonPropertyChanged(object? sender, System.ComponentModel.PropertyChangedEventArgs e)
        {
            if (e.PropertyName is nameof(ButtonModel.Label)
                or nameof(ButtonModel.BackgroundColor)
                or nameof(ButtonModel.ActionType)
                or nameof(ButtonModel.ActionValue)
                or nameof(ButtonModel.IconName)
                or nameof(ButtonModel.RequireConfirmation)
                or nameof(ButtonModel.IsPushToTalk)
                or nameof(ButtonModel.LongPressActionType)
                or nameof(ButtonModel.LongPressActionValue))
            {
                HasUnsavedChanges = true;
            }
        }

        [ObservableProperty]
        private bool _hasPcVolumeBarInProfile;

        [ObservableProperty]
        private bool _hasSpotifyVolumeBarInProfile;

        public bool HasAnyProfileVolumeBar => HasPcVolumeBarInProfile || HasSpotifyVolumeBarInProfile;

        [ObservableProperty]
        private int _pcVolumeLevel = 80;

        [ObservableProperty]
        private int _spotifyVolumeLevel = 85;

        private bool _isRefreshingVolumeSliders;

        [ObservableProperty]
        private string _statusMessage = "Listo";

        [ObservableProperty]
        private string _obsHost = "127.0.0.1";

        [ObservableProperty]
        private string _obsPort = "4455";

        [ObservableProperty]
        private string _obsPassword = string.Empty;

        [ObservableProperty]
        private string _obsScanStatus = "Presiona 'Escanear Escenas y Fuentes OBS' para sincronizar con OBS Studio";

        [ObservableProperty]
        private bool _isObsScanning = false;

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _obsScenes = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _obsSources = new();

        public bool HasObsScenes => ObsScenes.Count > 0;
        public bool HasObsSources => ObsSources.Count > 0;

        [ObservableProperty]
        private string _tikTokScanStatus = "Abre TikTok LIVE Studio y presiona 'Escanear Escenas y Fuentes TikTok'";

        [ObservableProperty]
        private bool _isTikTokScanning = false;

        [ObservableProperty]
        private bool _isTikTokConnected = false;

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokScenes = new();

        [ObservableProperty]
        private ObservableCollection<ObsPresetItem> _tikTokSources = new();

        public bool HasTikTokScenes => TikTokScenes.Count > 0;
        public bool HasTikTokSources => TikTokSources.Count > 0;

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
            SubscribeWebSocketEvents();
            SaveAndSyncObsConfig();
            StartAutoProfileMonitor();
        }

        public void Dispose()
        {
            _autoSwitchTimer?.Stop();
            _webSocketService.OnMessageReceived -= HandleWebSocketMessage;
            _webSocketService.OnConnected -= HandleWebSocketConnected;
            _webSocketService.Dispose();
        }

        private static string InferCategoryTab(ButtonModel? btn)
        {
            if (btn == null) return "AUDIO_PC";
            var type = btn.ActionType ?? "NONE";
            var val = btn.ActionValue ?? string.Empty;

            return type switch
            {
                "MULTI_ACTION" => "MULTI_ACTION",
                "VOICEMEETER" => "VOICEMEETER",
                _ when val.StartsWith("VOICEMEETER_", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("VOLUME_SLIDER_VM_", StringComparison.OrdinalIgnoreCase) ||
                       val.StartsWith("VM_", StringComparison.OrdinalIgnoreCase) => "VOICEMEETER",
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
            var defaultClient = new ClientDeviceItem("UUID-AAA-111", "Cliente Principal (Android)", "Online");
            ConnectedClients.Add(defaultClient);
            SelectedClient = defaultClient;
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

            SelectButton(GridButtons.First());
        }
    }
}
