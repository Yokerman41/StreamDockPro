using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using System.Windows.Input;
using CommunityToolkit.Mvvm.Input;
using Newtonsoft.Json;
using StreamDockWinUI.Models;
using StreamDockWinUI.Services;
using Application = System.Windows.Application;
using OpenFileDialog = Microsoft.Win32.OpenFileDialog;

namespace StreamDockWinUI.ViewModels
{
    public partial class MainViewModel
    {
        private void LoadObsSettings()
        {
            _isLoadingObsSettings = true;
            try
            {
                var saved = ObsSettingsStorage.Load();
                ObsHost = saved.Host;
                ObsPort = saved.Port.ToString();
                ObsPassword = saved.Password;
            }
            finally
            {
                _isLoadingObsSettings = false;
            }
        }

        private Task SyncObsConfigToServerAsync()
        {
            int portNumber = int.TryParse(ObsPort, out var p) && p > 0 ? p : 4455;
            return _webSocketService.SendMessageAsync(new
            {
                type = "obs_config",
                uuid = SelectedClientUuid,
                payload = new
                {
                    host = ObsHost,
                    port = portNumber,
                    password = ObsPassword
                }
            });
        }

        private void SaveAndSyncObsConfig()
        {
            int portNumber = int.TryParse(ObsPort, out var p) && p > 0 ? p : 4455;
            if (!_isLoadingObsSettings)
            {
                ObsSettingsStorage.Save(new ObsConnectionSettings
                {
                    Host = string.IsNullOrWhiteSpace(ObsHost) ? "127.0.0.1" : ObsHost.Trim(),
                    Port = portNumber,
                    Password = ObsPassword ?? string.Empty
                });
            }

            _ = SyncObsConfigToServerAsync();
        }

        public async Task SwapButtonsDirectAsync(ButtonModel source, ButtonModel target)
        {
            if (source == null || target == null || source == target) return;
            if (source.ProfileId != target.ProfileId) return;

            int fromPos = source.Position;
            int toPos = target.Position;

            source.Position = toPos;
            source.Id = $"btn-{source.ProfileId}-{toPos}";

            target.Position = fromPos;
            target.Id = $"btn-{target.ProfileId}-{fromPos}";

            UpdateVisibleButtons();
            SelectButton(source);
            await SyncFullWorkspace();
            StatusMessage = $"✓ Botón #{fromPos + 1} intercambiado con #{toPos + 1}";
        }

        public void StartMoveButton(ButtonModel? button)
        {
            if (button == null) return;

            foreach (var b in _allButtons)
            {
                b.IsMoving = false;
            }

            MovingButton = button;
            button.IsMoving = true;
            StatusMessage = $"🔄 Modo Mover activado para Botón #{button.Position + 1}: haz clic en otro botón para cambiarlo de posición";
        }

        [RelayCommand]
        public void SelectButton(ButtonModel? button)
        {
            if (button == null) return;

            if (MovingButton != null)
            {
                var source = MovingButton;
                source.IsMoving = false;
                MovingButton = null;

                if (source != button && source.ProfileId == button.ProfileId)
                {
                    int fromPos = source.Position;
                    int toPos = button.Position;

                    source.Position = toPos;
                    source.Id = $"btn-{source.ProfileId}-{toPos}";

                    button.Position = fromPos;
                    button.Id = $"btn-{button.ProfileId}-{fromPos}";

                    UpdateVisibleButtons();
                    _ = SyncFullWorkspace();
                    StatusMessage = $"✓ Botón movido de #{fromPos + 1} a #{toPos + 1}";
                    return;
                }
            }

            SelectButtonInternal(button, inferCategory: true);
            StatusMessage = string.Format(
                Services.LocalizationService.Get("Str_ConfiguringButtonFormat", "Configuring Button #{0}"),
                button.Position + 1);
        }

        private void SelectButtonInternal(ButtonModel button, bool inferCategory)
        {
            foreach (var b in GridButtons)
            {
                b.IsSelected = false;
            }

            button.IsSelected = true;
            SelectedButton = button;
            if (inferCategory)
            {
                SelectedCategoryTab = InferCategoryTab(button);
            }
            OnPropertyChanged(nameof(SelectedButtonAutoSwitchHint));
            OnPropertyChanged(nameof(HasSelectedButtonAutoSwitchHint));
        }

        public bool IsAssignableActionCommand(ICommand? command)
        {
            if (command == null) return false;
            return ReferenceEquals(command, SelectActionPresetCommand)
                || ReferenceEquals(command, ApplyProV3PresetCommand)
                || ReferenceEquals(command, ApplyUrlPresetCommand)
                || ReferenceEquals(command, SelectObsItemCommand)
                || ReferenceEquals(command, SelectTikTokItemCommand)
                || ReferenceEquals(command, ApplyWindowsHotkeyCommand)
                || ReferenceEquals(command, SelectAppPanelCommand)
                || ReferenceEquals(command, SelectNavigateProfileCommand)
                || ReferenceEquals(command, BrowseFileCommand)
                || ReferenceEquals(command, BrowseSoundboardFileCommand)
                || ReferenceEquals(command, BrowseSoundboardFolderCommand)
                || ReferenceEquals(command, ApplyTypedUrlCommand)
                || ReferenceEquals(command, AssignDeviceDefaultButtonCommand)
                || ReferenceEquals(command, AssignDeviceMuteButtonCommand)
                || ReferenceEquals(command, AssignDeviceSliderButtonCommand)
                || ReferenceEquals(command, AssignAppMuteButtonCommand)
                || ReferenceEquals(command, AssignAppSliderButtonCommand);
        }

        public void AssignDraggedActionToButton(ButtonModel target, ICommand command, object? parameter)
        {
            if (target == null || command == null) return;

            var activeCategory = SelectedCategoryTab;
            var typedUrl = ReferenceEquals(command, ApplyTypedUrlCommand)
                ? SelectedButton?.ActionValue
                : null;

            SelectButtonInternal(target, inferCategory: false);

            var prevType = target.ActionType;
            var prevVal = target.ActionValue;
            var prevLabel = target.Label;
            var prevIcon = target.IconName;

            if (ReferenceEquals(command, ApplyTypedUrlCommand))
            {
                if (!string.IsNullOrWhiteSpace(typedUrl))
                {
                    target.ActionValue = typedUrl;
                }
                ApplyTypedUrl();
            }
            else if (command.CanExecute(parameter))
            {
                command.Execute(parameter);
            }

            // Mantener la categoría abierta para permitir arrastrar varias opciones seguidas
            SelectedCategoryTab = activeCategory;

            bool changed = target.ActionType != prevType
                || target.ActionValue != prevVal
                || target.Label != prevLabel
                || target.IconName != prevIcon
                || target.HasUnsavedChanges;

            if (changed)
            {
                MarkButtonUnsaved(target);
                RefreshProfileVolumeBarsState();
                var label = string.IsNullOrWhiteSpace(target.Label) ? $"Botón #{target.Position + 1}" : target.Label;
                var pending = PendingUnsavedCount;
                StatusMessage = pending > 1
                    ? $"✨ '{label}' asignado en posición #{target.Position + 1} • {pending} botones pendientes (pulsa Guardar)"
                    : $"✨ '{label}' asignado en posición #{target.Position + 1} • Pulsa Guardar para sincronizar";
            }
        }

        [RelayCommand]
        public void SelectActionType(string? categoryTab)
        {
            if (string.IsNullOrWhiteSpace(categoryTab)) return;

            SelectedCategoryTab = categoryTab;

            if (categoryTab == "SPOTIFY")
            {
                IsSpotifyInstalled = SpotifyController.IsSpotifyInstalled();
            }
            else if (categoryTab == "AUDIO_MIXER")
            {
                _ = RefreshAudioMixerAsync();
            }
            else if (categoryTab == "OBS_SCENE_SWITCH" && ObsScenes.Count == 0 && !IsObsScanning)
            {
                _ = ScanObsWebSocketAsync();
            }
            else if (categoryTab == "TIKTOK_LIVE_STUDIO" && TikTokScenes.Count == 0 && !IsTikTokScanning)
            {
                _ = ScanTikTokLiveStudioAsync();
            }

            // Si el botón aún está vacío (NONE), asignamos el ActionType base sin sobrescribir etiquetas existentes
            if (SelectedButton != null && (SelectedButton.ActionType == "NONE" || string.IsNullOrWhiteSpace(SelectedButton.ActionType) || categoryTab == "MULTI_ACTION" || categoryTab == "OPEN_URL"))
            {
                SelectedButton.ActionType = categoryTab switch
                {
                    "AUDIO_PC" or "SPOTIFY" => "MEDIA_CONTROL",
                    "WINDOWS" => "LAUNCH_APP",
                    _ => categoryTab
                };
                if (categoryTab == "OPEN_URL")
                {
                    if (string.IsNullOrWhiteSpace(SelectedButton.IconName) || SelectedButton.IconName == "none")
                        SelectedButton.IconName = "globe";
                    if (string.IsNullOrWhiteSpace(SelectedButton.Label))
                        SelectedButton.Label = "Abrir Web";
                    HasUnsavedChanges = true;
                }
            }

            StatusMessage = $"Categoría abierta: {categoryTab}";
        }

        private void SyncMacroStepsToActionValue()
        {
            if (SelectedButton == null) return;
            var payload = SelectedButton.MacroSteps.Select(s => new
            {
                action_type = s.ActionType,
                action_value = s.ActionValue,
                delay_ms = s.DelayMs
            }).ToList();
            SelectedButton.ActionType = "MULTI_ACTION";
            SelectedButton.ActionValue = JsonConvert.SerializeObject(payload);
            HasUnsavedChanges = true;
        }

        [RelayCommand]
        public void AddMacroStep()
        {
            if (SelectedButton == null) return;
            var val = NewMacroStepValue?.Trim() ?? string.Empty;
            if (string.IsNullOrWhiteSpace(val))
            {
                StatusMessage = "⚠️ Escribe un comando o valor para el paso de la macro";
                return;
            }
            SelectedButton.MacroSteps.Add(new MacroStepModel
            {
                ActionType = string.IsNullOrWhiteSpace(NewMacroStepType) ? "MEDIA_CONTROL" : NewMacroStepType,
                ActionValue = val,
                DelayMs = Math.Clamp(NewMacroStepDelayMs, 0, 60000)
            });
            if (string.IsNullOrWhiteSpace(SelectedButton.Label))
            {
                SelectedButton.Label = "Multi-Acción";
                SelectedButton.IconName = "stream";
                SelectedButton.BackgroundColor = "#5E5CE6";
            }
            SyncMacroStepsToActionValue();
            NewMacroStepValue = string.Empty;
            StatusMessage = $"⚡ Paso #{SelectedButton.MacroSteps.Count} añadido a la Multi-Acción";
        }

        [RelayCommand]
        public void RemoveMacroStep(MacroStepModel? step)
        {
            if (SelectedButton == null || step == null) return;
            SelectedButton.MacroSteps.Remove(step);
            SyncMacroStepsToActionValue();
            StatusMessage = $"🗑️ Paso eliminado ({SelectedButton.MacroSteps.Count} pasos restantes)";
        }

        [RelayCommand]
        public void ApplyMacroTemplate(string? templateId)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(templateId)) return;
            SelectedButton.MacroSteps.Clear();
            SelectedButton.IconImage = null;
            switch (templateId)
            {
                case "GO_LIVE_MODE":
                    SelectedButton.Label = "Modo Stream";
                    SelectedButton.IconName = "stream";
                    SelectedButton.BackgroundColor = "#FE2C55";
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "OBS_SCENE_SWITCH", ActionValue = "Escena Principal", DelayMs = 200 });
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "MEDIA_CONTROL", ActionValue = "SPOTIFY_MUTE", DelayMs = 150 });
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "TIKTOK_LIVE_STUDIO", ActionValue = "TOGGLE_MIC", DelayMs = 150 });
                    break;
                case "QUICK_BRB":
                    SelectedButton.Label = "Pausa BRB";
                    SelectedButton.IconName = "mute";
                    SelectedButton.BackgroundColor = "#FF9F0A";
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "MEDIA_CONTROL", ActionValue = "VOLUME_MUTE", DelayMs = 120 });
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "TIKTOK_LIVE_STUDIO", ActionValue = "TOGGLE_MIC", DelayMs = 120 });
                    break;
                case "LAUNCH_MUSIC":
                    SelectedButton.Label = "Música ON";
                    SelectedButton.IconName = "play";
                    SelectedButton.BackgroundColor = "#1DB954";
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "MEDIA_CONTROL", ActionValue = "SPOTIFY_OPEN", DelayMs = 600 });
                    SelectedButton.MacroSteps.Add(new MacroStepModel { ActionType = "MEDIA_CONTROL", ActionValue = "SPOTIFY_PLAY_PAUSE", DelayMs = 150 });
                    break;
            }
            SyncMacroStepsToActionValue();
            StatusMessage = $"⚡ Plantilla Multi-Acción '{SelectedButton.Label}' cargada ({SelectedButton.MacroSteps.Count} pasos)";
        }

        [RelayCommand]
        public void SelectColorPreset(string? hexColor)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(hexColor)) return;
            SelectedButton.BackgroundColor = hexColor;
            StatusMessage = $"🎨 Color del botón cambiado a {hexColor}";
        }

        [RelayCommand]
        public void SelectNavigateProfile(ProfileModel? targetProfile)
        {
            if (SelectedButton == null || targetProfile == null) return;
            SelectedButton.ActionType = "NAVIGATE";
            SelectedButton.ActionValue = targetProfile.Id;
            SelectedButton.Label = targetProfile.Name;
            SelectedButton.IconName = "folder";
            SelectedButton.IconImage = null;
            SelectedButton.BackgroundColor = "#4F46E5";
            StatusMessage = $"📄 Botón configurado para ir a la página '{targetProfile.Name}'";
        }

        [RelayCommand]
        public void SelectAppPanel(string? panelId)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(panelId)) return;
            var normalized = panelId.Trim().ToUpperInvariant();
            SelectedButton.ActionType = "NAVIGATE";
            SelectedButton.ActionValue = normalized;
            SelectedButton.IconImage = null;
            SelectedButton.RequireConfirmation = false;

            switch (normalized)
            {
                case "PANEL:QUICK_DECK":
                    SelectedButton.Label = "Quick Deck";
                    SelectedButton.IconName = "bolt";
                    SelectedButton.BackgroundColor = "#2196F3";
                    StatusMessage = "⚡ Botón configurado para abrir el panel Quick Deck en la app";
                    break;
                case "PANEL:PC_MONITOR":
                    SelectedButton.Label = "Monitor PC";
                    SelectedButton.IconName = "chart";
                    SelectedButton.BackgroundColor = "#10B981";
                    StatusMessage = "📊 Botón configurado para abrir el Monitor de PC en la app";
                    break;
                case "PANEL:OBS_STUDIO":
                    SelectedButton.Label = "Panel OBS";
                    SelectedButton.IconName = "obs";
                    SelectedButton.BackgroundColor = "#4F46E5";
                    StatusMessage = "🎥 Botón configurado para abrir el panel OBS Studio en la app";
                    break;
                case "PANEL:TIKTOK_LIVE":
                    SelectedButton.Label = "TikTok LIVE";
                    SelectedButton.IconName = "tiktok";
                    SelectedButton.BackgroundColor = "#FE2C55";
                    StatusMessage = "📱 Botón configurado para abrir el panel TikTok LIVE en la app";
                    break;
                default:
                    SelectedButton.Label = "Panel App";
                    SelectedButton.IconName = "apps";
                    SelectedButton.BackgroundColor = "#4F46E5";
                    StatusMessage = $"📱 Botón configurado para abrir {normalized} en la app";
                    break;
            }
        }

        [RelayCommand]
        public async Task ScanObsWebSocketAsync()
        {
            if (IsObsScanning) return;
            IsObsScanning = true;
            int portNumber = int.TryParse(ObsPort, out var p) ? p : 4455;
            ObsScanStatus = $"Escaneando escenas y fuentes de OBS en ws://{ObsHost}:{portNumber}...";

            try
            {
                // Guardar en disco y sincronizar configuración de OBS con el servidor Rust
                SaveAndSyncObsConfig();

                var scanResult = await ObsWebSocketClient.ScanAsync(ObsHost, portNumber, ObsPassword);

                Application.Current?.Dispatcher?.Invoke(() =>
                {
                    ObsScenes.Clear();
                    ObsSources.Clear();

                    if (scanResult.Success)
                    {
                        foreach (var scene in scanResult.Scenes)
                        {
                            ObsScenes.Add(scene);
                        }
                        foreach (var source in scanResult.Sources)
                        {
                            ObsSources.Add(source);
                        }

                        OnPropertyChanged(nameof(HasObsScenes));
                        OnPropertyChanged(nameof(HasObsSources));
                        SyncProActionPickersFromSelectedButton();

                        ObsScanStatus = scanResult.Message;
                        StatusMessage = scanResult.Message;

                        if (SelectedButton != null &&
                            SelectedButton.ActionType == "OBS_SCENE_SWITCH" &&
                            ObsScenes.Count > 0 &&
                            (string.IsNullOrWhiteSpace(SelectedButton.ActionValue) || SelectedButton.ActionValue == "Escena Principal"))
                        {
                            SelectObsItem(ObsScenes.First());
                        }
                    }
                    else
                    {
                        OnPropertyChanged(nameof(HasObsScenes));
                        OnPropertyChanged(nameof(HasObsSources));
                        ObsScanStatus = scanResult.Message;
                        StatusMessage = scanResult.Message;
                    }
                });
            }
            catch (Exception ex)
            {
                ObsScanStatus = $"Error al escanear OBS: {ex.Message}";
                StatusMessage = ObsScanStatus;
            }
            finally
            {
                IsObsScanning = false;
            }
        }

        [RelayCommand]
        public async Task ScanTikTokLiveStudioAsync()
        {
            if (IsTikTokScanning) return;
            IsTikTokScanning = true;
            TikTokScanStatus = "Buscando TikTok LIVE Studio local (streamdeck_ttls_v1)...";

            try
            {
                bool sent = await _webSocketService.SendMessageAsync(new
                {
                    type = "tiktok_get_state",
                    uuid = SelectedClientUuid,
                    timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                    payload = new { }
                });

                if (!sent)
                {
                    IsTikTokScanning = false;
                    TikTokScanStatus = "⚠️ El servidor local no está conectado. Espera unos segundos y reintenta.";
                    return;
                }

                // Salvaguarda por si no llegara respuesta
                _ = Task.Run(async () =>
                {
                    await Task.Delay(5000);
                    Application.Current?.Dispatcher?.Invoke(() =>
                    {
                        if (IsTikTokScanning)
                        {
                            IsTikTokScanning = false;
                            TikTokScanStatus = "Tiempo de espera agotado al consultar TikTok LIVE Studio.";
                        }
                    });
                });
            }
            catch (Exception ex)
            {
                IsTikTokScanning = false;
                TikTokScanStatus = $"Error al escanear TikTok LIVE Studio: {ex.Message}";
            }
        }

        [RelayCommand]
        public void SelectTikTokItem(ObsPresetItem? item)
        {
            if (SelectedButton == null || item == null) return;

            SelectedButton.ActionType = "TIKTOK_LIVE_STUDIO";
            SelectedButton.ActionValue = item.ActionValue;
            SelectedButton.Label = item.ButtonLabel;
            SelectedButton.IconName = item.ButtonIconName;
            SelectedButton.IconImage = null;
            SelectedButton.BackgroundColor = item.ButtonBgColor;
            SelectedButton.RequireConfirmation = ButtonModel.IsDestructiveAction("TIKTOK_LIVE_STUDIO", item.ActionValue);

            StatusMessage = $"✓ TikTok LIVE seleccionado: {item.Title} ({item.Subtitle})";
        }

        [RelayCommand]
        public void SelectObsItem(ObsPresetItem? item)
        {
            if (SelectedButton == null || item == null) return;

            SelectedButton.ActionType = "OBS_SCENE_SWITCH";
            SelectedButton.ActionValue = item.ActionValue;
            SelectedButton.Label = item.ButtonLabel;
            SelectedButton.IconName = item.ButtonIconName;
            SelectedButton.BackgroundColor = item.ButtonBgColor;
            SelectedButton.RequireConfirmation = ButtonModel.IsDestructiveAction("OBS_SCENE_SWITCH", item.ActionValue);

            StatusMessage = $"✓ OBS seleccionado: {item.Title} ({item.Subtitle})";
        }

        [RelayCommand]
        public void SelectActionPreset(string? presetValue)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(presetValue)) return;

            // Determinar automáticamente el ActionType del protocolo según el preset elegido
            if (presetValue is "PLAY_PAUSE" or "PREV_TRACK" or "NEXT_TRACK" or "VOLUME_UP" or "VOLUME_DOWN" or "VOLUME_MUTE" or "VOLUME_SLIDER_PC" or "VOLUME_SLIDER_SPOTIFY" ||
                presetValue.StartsWith("SPOTIFY_", StringComparison.OrdinalIgnoreCase))
            {
                SelectedButton.ActionType = "MEDIA_CONTROL";
                SelectedButton.IconImage = null;
            }
            else if (presetValue is "WIN_MINIMIZE" or "WIN_MAXIMIZE" or "WIN_CLOSE")
            {
                SelectedButton.ActionType = "LAUNCH_APP";
                SelectedButton.IconImage = null;
            }
            else if (presetValue is "LOCK_WORKSTATION" or "SLEEP" or "SHUTDOWN" or "REBOOT" or "SHOW_DESKTOP")
            {
                SelectedButton.ActionType = "SYSTEM_COMMAND";
                SelectedButton.IconImage = null;
            }
            else if (SelectedCategoryTab == "TIKTOK_LIVE_STUDIO" ||
                     presetValue is "LIVE_START_END" or "LIVE_PAUSE_RESUME" or "TOGGLE_RECORD" or "TOGGLE_MIC" or "TOGGLE_AUDIO"
                         or "HIGHLIGHT" or "RECORDING_GALLERY" or "CO_HOST" or "MULTI_GUEST" or "TREASURE_BOX"
                         or "GOODY_BAG" or "LIVE_GOAL" or "VOTE" or "SAY_HI" or "GUESS_GAME" or "PLAY_TOGETHER"
                         or "TEAM" or "GAME_REWARDS" or "PROMOTE" or "VIEWER_WISHES" or "VIBE" or "SOUND_EFFECT"
                         or "AUDIO_FILTER" or "CAMERA_EFFECTS")
            {
                SelectedButton.ActionType = "TIKTOK_LIVE_STUDIO";
                SelectedButton.IconImage = null;
            }
            else if (presetValue is "Escena Principal" or "START_RECORD" or "PAUSE_RECORD" or "START_STREAM" or "SAVE_REPLAY" or "TOGGLE_MUTE")
            {
                SelectedButton.ActionType = "OBS_SCENE_SWITCH";
                SelectedButton.IconImage = null;
            }
            else if (SelectedCategoryTab == "AUDIO_MIXER" ||
                     presetValue is "CYCLE_AUDIO_OUTPUT" or "CYCLE_AUDIO_INPUT" or "MIC_MUTE_TOGGLE" or "VOLUME_SLIDER_MIC" ||
                     presetValue.StartsWith("SET_AUDIO_OUTPUT:", StringComparison.OrdinalIgnoreCase) ||
                     presetValue.StartsWith("SET_AUDIO_INPUT:", StringComparison.OrdinalIgnoreCase) ||
                     presetValue.StartsWith("DEVICE_MUTE:", StringComparison.OrdinalIgnoreCase) ||
                     presetValue.StartsWith("VOLUME_SLIDER_DEVICE:", StringComparison.OrdinalIgnoreCase) ||
                     presetValue.StartsWith("APP_MUTE:", StringComparison.OrdinalIgnoreCase) ||
                     presetValue.StartsWith("VOLUME_SLIDER_APP:", StringComparison.OrdinalIgnoreCase))
            {
                SelectedButton.ActionType = "AUDIO_MIXER";
                SelectedButton.IconImage = null;
            }
            else if (SelectedCategoryTab == "VOICEMEETER" ||
                     presetValue.StartsWith("VOICEMEETER_", StringComparison.OrdinalIgnoreCase) ||
                     presetValue.StartsWith("VOLUME_SLIDER_VM_", StringComparison.OrdinalIgnoreCase) ||
                     presetValue.StartsWith("VM_", StringComparison.OrdinalIgnoreCase))
            {
                SelectedButton.ActionType = "VOICEMEETER";
                SelectedButton.IconImage = null;
            }
            else if (SelectedCategoryTab == "KEYBOARD_HOTKEY" ||
                     presetValue.Contains('+') ||
                     presetValue is "CTRL+SHIFT+M" or "WIN+SHIFT+S" or "ALT+F4" or "CTRL+C" or "CTRL+V" or "ALT+TAB")
            {
                SelectedButton.ActionType = "KEYBOARD_HOTKEY";
                SelectedButton.IconImage = null;
            }

            SelectedButton.ActionValue = presetValue;

            if (SelectedButton.ActionType == "AUDIO_MIXER")
            {
                SelectedButton.Label = presetValue switch
                {
                    "CYCLE_AUDIO_OUTPUT" => "Ciclar salida",
                    "CYCLE_AUDIO_INPUT" => "Ciclar mic.",
                    "MIC_MUTE_TOGGLE" => "Silenciar mic.",
                    "VOLUME_SLIDER_MIC" => "Barra mic.",
                    _ => presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "CYCLE_AUDIO_OUTPUT" => "cycle",
                    "CYCLE_AUDIO_INPUT" => "mic",
                    "MIC_MUTE_TOGGLE" => "mic_off",
                    "VOLUME_SLIDER_MIC" => "sliders",
                    _ => "mixer"
                };
                SelectedButton.BackgroundColor = presetValue switch
                {
                    "CYCLE_AUDIO_OUTPUT" => "#0284C7",
                    "CYCLE_AUDIO_INPUT" => "#0D9488",
                    "MIC_MUTE_TOGGLE" => "#DC2626",
                    "VOLUME_SLIDER_MIC" => "#EA580C",
                    _ => "#2563EB"
                };
            }
            else if (SelectedButton.ActionType == "VOICEMEETER")
            {
                SelectedButton.Label = presetValue switch
                {
                    "VOICEMEETER_OUTPUT_A1" or "VOICEMEETER_TOGGLE:Bus[0].Mute" => "Salida A1",
                    "VOICEMEETER_OUTPUT_A2" or "VOICEMEETER_TOGGLE:Bus[1].Mute" => "Salida A2",
                    "VOICEMEETER_OUTPUT_A3" or "VOICEMEETER_TOGGLE:Bus[2].Mute" => "Salida A3",
                    "VOICEMEETER_OUTPUT_B1" or "VOICEMEETER_TOGGLE:Bus[3].Mute" => "Salida B1",
                    "VOICEMEETER_OUTPUT_B2" or "VOICEMEETER_TOGGLE:Bus[4].Mute" => "Salida B2",

                    "VOICEMEETER_TOGGLE:Strip[0].Mute" => "Silenciar mic.",
                    "VOICEMEETER_TOGGLE:Strip[0].A1" => "Mic → A1",
                    "VOICEMEETER_TOGGLE:Strip[0].A2" => "Mic → A2",
                    "VOICEMEETER_TOGGLE:Strip[0].A3" => "Mic → A3",
                    "VOICEMEETER_TOGGLE:Strip[0].B1" => "Mic → B1",
                    "VOICEMEETER_TOGGLE:Strip[0].B2" => "Mic → B2",
                    "VOLUME_SLIDER_VM_STRIP0" => "Fader Mic",

                    "VOICEMEETER_TOGGLE:Strip[3].Mute" => "Silenciar VAIO",
                    "VOICEMEETER_TOGGLE:Strip[3].A1" => "VAIO → A1",
                    "VOICEMEETER_TOGGLE:Strip[3].A2" => "VAIO → A2",
                    "VOICEMEETER_TOGGLE:Strip[3].A3" => "VAIO → A3",
                    "VOICEMEETER_TOGGLE:Strip[3].B1" => "VAIO → B1",
                    "VOICEMEETER_TOGGLE:Strip[3].B2" => "VAIO → B2",
                    "VOLUME_SLIDER_VM_STRIP3" => "Fader VAIO",

                    "VOICEMEETER_TOGGLE:Strip[4].Mute" => "Silenciar AUX",
                    "VOICEMEETER_TOGGLE:Strip[4].A1" => "AUX → A1",
                    "VOICEMEETER_TOGGLE:Strip[4].A2" => "AUX → A2",
                    "VOICEMEETER_TOGGLE:Strip[4].A3" => "AUX → A3",
                    "VOICEMEETER_TOGGLE:Strip[4].B1" => "AUX → B1",
                    "VOICEMEETER_TOGGLE:Strip[4].B2" => "AUX → B2",
                    "VOLUME_SLIDER_VM_STRIP4" => "Fader AUX",

                    "VOICEMEETER_RESTART" => "Reiniciar audio",
                    "VOICEMEETER_SHOW" => "Voicemeeter",
                    _ => presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "VOICEMEETER_TOGGLE:Strip[0].Mute" => "mic_off",
                    "VOICEMEETER_TOGGLE:Strip[0].A1" or "VOICEMEETER_TOGGLE:Strip[0].A2" or "VOICEMEETER_TOGGLE:Strip[0].A3" => "mic",
                    "VOICEMEETER_TOGGLE:Strip[0].B1" or "VOICEMEETER_TOGGLE:Strip[0].B2" => "stream",
                    "VOICEMEETER_TOGGLE:Strip[3].B1" or "VOICEMEETER_TOGGLE:Strip[3].B2" => "stream",
                    "VOICEMEETER_TOGGLE:Strip[4].B1" or "VOICEMEETER_TOGGLE:Strip[4].B2" => "stream",
                    "VOICEMEETER_OUTPUT_B1" or "VOICEMEETER_OUTPUT_B2" => "stream",
                    "VOICEMEETER_OUTPUT_A2" => "headphones",
                    "VOICEMEETER_TOGGLE:Strip[3].A1" or "VOICEMEETER_TOGGLE:Strip[3].A2" or "VOICEMEETER_TOGGLE:Strip[3].A3" => "vol_up",
                    "VOICEMEETER_TOGGLE:Strip[4].A1" or "VOICEMEETER_TOGGLE:Strip[4].A2" or "VOICEMEETER_TOGGLE:Strip[4].A3" => "vol_up",
                    "VOLUME_SLIDER_VM_STRIP0" or "VOLUME_SLIDER_VM_STRIP3" or "VOLUME_SLIDER_VM_STRIP4" => "sliders",
                    var s when s.StartsWith("VOICEMEETER_OUTPUT") => "vol_up",
                    var s when s.Contains("Mute") => "mute",
                    "VOICEMEETER_RESTART" => "reboot",
                    "VOICEMEETER_SHOW" => "voicemeeter",
                    _ => "voicemeeter"
                };
                SelectedButton.BackgroundColor = presetValue switch
                {
                    var s when s.Contains("Mute") => "#E74C3C",
                    "VOICEMEETER_OUTPUT_A1" => "#2ECC71",
                    "VOICEMEETER_OUTPUT_A2" => "#3498DB",
                    "VOICEMEETER_OUTPUT_A3" => "#9B59B6",
                    "VOICEMEETER_OUTPUT_B1" or "VOICEMEETER_OUTPUT_B2" => "#E67E22",
                    var s when s.EndsWith(".A1") => "#9B59B6",
                    var s when s.EndsWith(".A2") => "#3498DB",
                    var s when s.EndsWith(".A3") => "#CBA6F7",
                    var s when s.EndsWith(".B1") => "#2ECC71",
                    var s when s.EndsWith(".B2") => "#A6E3A1",
                    var s when s.StartsWith("VOLUME_SLIDER") => "#FFB86C",
                    "VOICEMEETER_RESTART" => "#E67E22",
                    "VOICEMEETER_SHOW" => "#3498DB",
                    _ => "#2A2A3C"
                };
            }
            else if (SelectedButton.ActionType == "MEDIA_CONTROL")
            {
                SelectedButton.Label = presetValue switch
                {
                    "PLAY_PAUSE" => "Play / Pausa",
                    "PREV_TRACK" => "Anterior",
                    "NEXT_TRACK" => "Siguiente",
                    "VOLUME_UP" => "Subir vol.",
                    "VOLUME_DOWN" => "Bajar vol.",
                    "VOLUME_MUTE" => "Silenciar PC",
                    "VOLUME_SLIDER_PC" => "Barra vol. PC",
                    "VOLUME_SLIDER_SPOTIFY" => "Barra Spotify",
                    "SPOTIFY_PLAY_PAUSE" => "Spotify Play",
                    "SPOTIFY_NEXT" => "Spotify sig.",
                    "SPOTIFY_PREV" => "Spotify ant.",
                    "SPOTIFY_VOL_UP" => "Spotify vol. +",
                    "SPOTIFY_VOL_DOWN" => "Spotify vol. −",
                    "SPOTIFY_MUTE" => "Silenciar Spotify",
                    "SPOTIFY_OPEN" => "Spotify",
                    _ => presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "PLAY_PAUSE" => "play_pause",
                    "SPOTIFY_PLAY_PAUSE" => "spotify",
                    "PREV_TRACK" or "SPOTIFY_PREV" => "prev",
                    "NEXT_TRACK" or "SPOTIFY_NEXT" => "next",
                    "VOLUME_SLIDER_PC" or "VOLUME_SLIDER_SPOTIFY" => "sliders",
                    "VOLUME_UP" or "SPOTIFY_VOL_UP" => "vol_up",
                    "VOLUME_DOWN" or "SPOTIFY_VOL_DOWN" => "vol_down",
                    "VOLUME_MUTE" or "SPOTIFY_MUTE" => "mute",
                    "SPOTIFY_OPEN" => "spotify",
                    _ => "audio_pc"
                };
                SelectedButton.BackgroundColor = presetValue switch
                {
                    "VOLUME_MUTE" or "SPOTIFY_MUTE" => "#E74C3C",
                    "VOLUME_UP" => "#2ECC71",
                    "VOLUME_DOWN" => "#E67E22",
                    "VOLUME_SLIDER_PC" => "#7C3AED",
                    "VOLUME_SLIDER_SPOTIFY" => "#1DB954",
                    var s when s.StartsWith("SPOTIFY_") => "#1DB954",
                    _ => "#9B59B6"
                };

                if (presetValue == "SPOTIFY_OPEN")
                {
                    var spotifyExe = SpotifyController.FindSpotifyExecutablePath();
                    if (!string.IsNullOrWhiteSpace(spotifyExe))
                    {
                        SelectedButton.TryExtractIcon(spotifyExe);
                    }
                }
            }
            else if (SelectedButton.ActionType == "SYSTEM_COMMAND")
            {
                SelectedButton.Label = presetValue switch
                {
                    "LOCK_WORKSTATION" => "Bloquear PC",
                    "SLEEP" => "Suspender PC",
                    "SHUTDOWN" => "Apagar PC",
                    "REBOOT" => "Reiniciar PC",
                    "SHOW_DESKTOP" => "Escritorio",
                    _ => presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "LOCK_WORKSTATION" => "lock",
                    "SLEEP" => "sleep",
                    "REBOOT" => "reboot",
                    "SHOW_DESKTOP" => "desktop",
                    _ => "power"
                };
                SelectedButton.BackgroundColor = presetValue == "SHOW_DESKTOP" ? "#3498DB" : "#E74C3C";
            }
            else if (SelectedButton.ActionType == "KEYBOARD_HOTKEY")
            {
                SelectedButton.Label = presetValue switch
                {
                    "CTRL+SHIFT+M" => "Silenciar mic.",
                    "WIN+SHIFT+S" => "Captura",
                    "ALT+F4" => "Cerrar app",
                    "CTRL+C" => "Copiar",
                    "CTRL+V" => "Pegar",
                    "ALT+TAB" => "Cambiar app",
                    _ => presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "CTRL+SHIFT+M" => "mic_off",
                    "WIN+SHIFT+S" => "screenshot",
                    "ALT+F4" => "win_close",
                    _ => "keyboard"
                };
                SelectedButton.BackgroundColor = "#34495E";
            }
            else if (SelectedButton.ActionType == "TIKTOK_LIVE_STUDIO")
            {
                SelectedButton.Label = presetValue switch
                {
                    "LIVE_START_END" => "TikTok LIVE",
                    "LIVE_PAUSE_RESUME" => "Pausar LIVE",
                    "TOGGLE_RECORD" => "Grabar TikTok",
                    "TOGGLE_MIC" => "Silenciar mic.",
                    "TOGGLE_AUDIO" => "Silenciar audio",
                    "HIGHLIGHT" => "Destacado",
                    "RECORDING_GALLERY" => "Galería",
                    "CO_HOST" => "Co-Host",
                    "MULTI_GUEST" => "Multi-Guest",
                    "TREASURE_BOX" => "Cofre",
                    "GOODY_BAG" => "Bolsa regalo",
                    "LIVE_GOAL" => "Meta LIVE",
                    "VOTE" => "Encuesta",
                    "SAY_HI" => "Saludar",
                    "GUESS_GAME" => "Adivinanza",
                    "PLAY_TOGETHER" => "Jugar juntos",
                    "TEAM" => "Equipo",
                    "GAME_REWARDS" => "Recompensas",
                    "PROMOTE" => "Promocionar",
                    "VIEWER_WISHES" => "Deseos",
                    "VIBE" => "Vibe",
                    "SOUND_EFFECT" => "Efecto sonido",
                    "AUDIO_FILTER" => "Filtro audio",
                    "CAMERA_EFFECTS" => "Efectos cám.",
                    _ => presetValue.StartsWith("SCENE:", StringComparison.OrdinalIgnoreCase)
                        ? presetValue.Substring("SCENE:".Length)
                        : presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "LIVE_START_END" => "tiktok",
                    "LIVE_PAUSE_RESUME" => "pause",
                    "TOGGLE_RECORD" => "record",
                    "TOGGLE_MIC" => "mic_off",
                    "TOGGLE_AUDIO" => "mute",
                    "HIGHLIGHT" => "star",
                    "CAMERA_EFFECTS" => "sparkles",
                    "CO_HOST" or "MULTI_GUEST" => "users",
                    "TREASURE_BOX" or "GOODY_BAG" or "VIEWER_WISHES" => "gift",
                    "VOTE" => "chart",
                    "LIVE_GOAL" => "target",
                    "VIBE" => "audio_pc",
                    "SOUND_EFFECT" => "soundboard",
                    "AUDIO_FILTER" => "sliders",
                    _ => "tiktok"
                };
                SelectedButton.BackgroundColor = presetValue switch
                {
                    "LIVE_START_END" => "#FE2C55",
                    "LIVE_PAUSE_RESUME" => "#F59E0B",
                    "TOGGLE_RECORD" => "#E11D48",
                    "TOGGLE_MIC" or "TOGGLE_AUDIO" => "#EF4444",
                    "CO_HOST" or "MULTI_GUEST" => "#06B6D4",
                    "TREASURE_BOX" or "GOODY_BAG" or "LIVE_GOAL" => "#8B5CF6",
                    "VOTE" or "SAY_HI" => "#10B981",
                    _ => "#FE2C55"
                };
            }
            else if (SelectedButton.ActionType == "OBS_SCENE_SWITCH")
            {
                SelectedButton.Label = presetValue switch
                {
                    "Escena Principal" => "OBS",
                    "START_RECORD" => "Grabar",
                    "PAUSE_RECORD" => "Pausar rec.",
                    "START_STREAM" => "Directo",
                    "SAVE_REPLAY" => "Replay",
                    "TOGGLE_MUTE" => "Silenciar mic.",
                    _ => presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "START_RECORD" => "record",
                    "PAUSE_RECORD" => "pause",
                    "START_STREAM" => "stream",
                    "SAVE_REPLAY" => "replay",
                    "TOGGLE_MUTE" => "mic_off",
                    "Escena Principal" => "obs",
                    _ => "layers"
                };
                SelectedButton.BackgroundColor = presetValue switch
                {
                    "START_RECORD" => "#F38BA8",
                    "PAUSE_RECORD" => "#F59E0B",
                    "START_STREAM" => "#A6E3A1",
                    "SAVE_REPLAY" => "#8B5CF6",
                    "TOGGLE_MUTE" => "#FAB387",
                    _ => "#3498DB"
                };
            }
            else if (SelectedButton.ActionType == "LAUNCH_APP")
            {
                SelectedButton.IconImage = null;
                SelectedButton.Label = presetValue switch
                {
                    "WIN_MINIMIZE" => "Minimizar",
                    "WIN_MAXIMIZE" => "Maximizar",
                    "WIN_CLOSE" => "Cerrar ventana",
                    _ => presetValue
                };
                SelectedButton.IconName = presetValue switch
                {
                    "WIN_MINIMIZE" => "win_min",
                    "WIN_MAXIMIZE" => "win_max",
                    "WIN_CLOSE" => "win_close",
                    _ => "rocket"
                };
                SelectedButton.BackgroundColor = presetValue switch
                {
                    "WIN_MINIMIZE" => "#3498DB",
                    "WIN_MAXIMIZE" => "#2ECC71",
                    "WIN_CLOSE" => "#E74C3C",
                    _ => "#2A2A3C"
                };
            }

            SelectedButton.RequireConfirmation = ButtonModel.IsDestructiveAction(SelectedButton.ActionType, SelectedButton.ActionValue);

            if (presetValue == "VOLUME_SLIDER_PC" && SelectedProfile != null)
            {
                SelectedProfile.ShowPcVolumeDock = true;
            }
            else if (presetValue == "VOLUME_SLIDER_SPOTIFY" && SelectedProfile != null)
            {
                SelectedProfile.ShowSpotifyVolumeDock = true;
            }

            RefreshProfileVolumeBarsState();
            if (presetValue is "VOLUME_SLIDER_PC" or "VOLUME_SLIDER_SPOTIFY")
            {
                _ = SyncFullWorkspace();
                StatusMessage = $"🎚️ Barra deslizante «{SelectedButton.Label}» agregada al panel de volumen del perfil";
            }
            else if (SelectedButton.RequireConfirmation)
            {
                StatusMessage = $"🔒 Acción sensible seleccionada: {SelectedButton.Label} (mantener pulsado 1,2 s activado)";
            }
            else
            {
                StatusMessage = $"✓ Acción seleccionada: {SelectedButton.Label} ({presetValue})";
            }
        }

        [RelayCommand]
        public void BrowseFile()
        {
            if (SelectedButton == null) return;

            var dialog = new OpenFileDialog
            {
                Title = "Seleccionar Ejecutable o Acceso Directo",
                Filter = "Aplicaciones y Accesos Directos (*.exe;*.lnk;*.bat)|*.exe;*.lnk;*.bat|Todos los Archivos (*.*)|*.*"
            };

            if (dialog.ShowDialog() == true)
            {
                var filePath = dialog.FileName;
                var fileName = Path.GetFileNameWithoutExtension(filePath);

                SelectedButton.ActionType = "LAUNCH_APP";
                SelectedButton.ActionValue = filePath;
                SelectedButton.Label = fileName;
                SelectedButton.BackgroundColor = "#2A2A3C";
                SelectedButton.TryExtractIcon(filePath);

                StatusMessage = $"✓ Archivo seleccionado: {fileName}";
            }
        }

        [RelayCommand]
        public async Task ExecuteSelectedAction()
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(SelectedButton.ActionValue)) return;

            try
            {
                if (SelectedButton.ActionType == "NAVIGATE")
                {
                    var navTarget = SelectedButton.ActionValue.Trim();
                    if (navTarget.StartsWith("PANEL:", StringComparison.OrdinalIgnoreCase))
                    {
                        StatusMessage = $"📱 '{navTarget}' se abre directamente en la app Android al pulsar la tecla";
                        return;
                    }

                    var targetProfile = Profiles.FirstOrDefault(p =>
                        string.Equals(p.Id, navTarget, StringComparison.OrdinalIgnoreCase) ||
                        string.Equals(p.Name, navTarget, StringComparison.OrdinalIgnoreCase));
                    if (targetProfile != null)
                    {
                        SelectedProfile = targetProfile;
                        StatusMessage = $"📄 Navegado al perfil '{targetProfile.Name}'";
                    }
                    return;
                }

                if (SelectedButton.ActionType == "MEDIA_CONTROL" &&
                    SpotifyController.IsSpotifyAction(SelectedButton.ActionValue))
                {
                    var (ok, msg) = SpotifyController.ExecuteAction(SelectedButton.ActionValue);
                    StatusMessage = ok ? $"▶ Spotify: {msg}" : $"⚠️ Spotify: {msg}";
                    if (ok) await TryTriggerAutoSwitchForButtonAsync(SelectedButton);
                    return;
                }

                if ((SelectedButton.ActionType == "LAUNCH_APP" || SelectedButton.ActionType == "SYSTEM_COMMAND") &&
                    WindowController.IsWindowAction(SelectedButton.ActionValue))
                {
                    var (ok, msg) = WindowController.ExecuteWindowAction(SelectedButton.ActionValue);
                    StatusMessage = ok ? $"▶ Ventana: {msg}" : $"⚠️ Ventana: {msg}";
                    if (ok) await TryTriggerAutoSwitchForButtonAsync(SelectedButton);
                    return;
                }

                if (SelectedButton.ActionType == "OPEN_URL")
                {
                    TestOpenUrl();
                    await TryTriggerAutoSwitchForButtonAsync(SelectedButton);
                    return;
                }

                if (SelectedButton.ActionType == "OBS_SCENE_SWITCH")
                {
                    // Si el servidor local Rust está conectado y es una acción SE.Live, ejecutar vía servidor para
                    // actualizar inmediatamente su caché optimista y propagar el tally verde a todos los clientes.
                    if (_webSocketService.IsConnected && Services.SeLiveService.IsSeLiveAction(SelectedButton.ActionValue))
                    {
                        var sePayload = new
                        {
                            type = "action",
                            uuid = SelectedClientUuid,
                            timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                            payload = new
                            {
                                profile_id = SelectedButton.ProfileId,
                                position = SelectedButton.Position,
                                action_type = SelectedButton.ActionType,
                                action_value = SelectedButton.ActionValue,
                                @event = "tap"
                            }
                        };
                        await _webSocketService.SendMessageAsync(sePayload);
                        StatusMessage = $"▶ OBS / SE.Live ejecutado: {SelectedButton.ActionValue}";
                        await TryTriggerAutoSwitchForButtonAsync(SelectedButton);
                        return;
                    }

                    int portNumber = int.TryParse(ObsPort, out var p) ? p : 4455;
                    var (ok, msg) = await ObsWebSocketClient.ExecuteActionAsync(
                        ObsHost,
                        portNumber,
                        ObsPassword,
                        SelectedButton.ActionValue
                    );
                    StatusMessage = ok ? $"▶ OBS: {msg}" : $"⚠️ OBS: {msg}";
                    if (ok) await TryTriggerAutoSwitchForButtonAsync(SelectedButton);
                    return;
                }

                var actionPayload = new
                {
                    type = "action",
                    uuid = SelectedClientUuid,
                    timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                    payload = new
                    {
                        profile_id = SelectedButton.ProfileId,
                        position = SelectedButton.Position,
                        action_type = SelectedButton.ActionType,
                        action_value = SelectedButton.ActionValue,
                        macro_steps = SelectedButton.MacroSteps.Select(s => new
                        {
                            action_type = s.ActionType,
                            action_value = s.ActionValue,
                            delay_ms = s.DelayMs
                        }).ToList()
                    }
                };

                bool sentToServer = await _webSocketService.SendMessageAsync(actionPayload);
                if (sentToServer)
                {
                    // El servidor Rust es el ejecutor único: evita doble ejecución (Play/Pause doble o abrir la app 2 veces)
                    StatusMessage = $"▶ Ejecutando acción en servidor: {SelectedButton.Label} ({SelectedButton.ActionValue})";
                    return;
                }

                // Fallback local únicamente si el servidor Rust no está disponible
                if (SelectedButton.ActionType == "MEDIA_CONTROL")
                {
                    byte vk = SelectedButton.ActionValue switch
                    {
                        "PLAY_PAUSE" => 0xB3,
                        "NEXT_TRACK" => 0xB0,
                        "PREV_TRACK" => 0xB1,
                        "VOLUME_MUTE" => 0xAD,
                        "VOLUME_DOWN" => 0xAE,
                        "VOLUME_UP" => 0xAF,
                        _ => 0
                    };

                    if (vk != 0)
                    {
                        keybd_event(vk, 0, 0, UIntPtr.Zero);
                        keybd_event(vk, 0, KEYEVENTF_KEYUP, UIntPtr.Zero);
                    }
                }
                else if (SelectedButton.ActionType == "SYSTEM_COMMAND" && SelectedButton.ActionValue == "LOCK_WORKSTATION")
                {
                    LockWorkStation();
                }
                else if (SelectedButton.ActionType == "SYSTEM_COMMAND" && SelectedButton.ActionValue.StartsWith("KILL_PROCESS:"))
                {
                    var pidStr = SelectedButton.ActionValue.Substring("KILL_PROCESS:".Length).Trim();
                    if (int.TryParse(pidStr, out var pid))
                    {
                        try
                        {
                            using var proc = Process.GetProcessById(pid);
                            proc.Kill();
                            StatusMessage = $"✓ Proceso '{proc.ProcessName}' (PID {pid}) finalizado";
                            return;
                        }
                        catch (Exception ex)
                        {
                            StatusMessage = $"⚠️ Error al finalizar proceso: {ex.Message}";
                            return;
                        }
                    }
                }
                else if (SelectedButton.ActionType == "LAUNCH_APP")
                {
                    var val = ShellDropHelper.NormalizeShellLaunchTarget(SelectedButton.ActionValue);
                    if (val.StartsWith("shell:", StringComparison.OrdinalIgnoreCase))
                    {
                        Process.Start(new ProcessStartInfo("explorer.exe", val) { UseShellExecute = true });
                    }
                    else
                    {
                        var processInfo = new ProcessStartInfo
                        {
                            FileName = "cmd.exe",
                            Arguments = $"/C start \"\" \"{val}\"",
                            CreateNoWindow = true,
                            UseShellExecute = false
                        };
                        Process.Start(processInfo);
                    }
                }

                StatusMessage = $"▶ Ejecutado localmente (servidor desconectado): {SelectedButton.Label} ({SelectedButton.ActionValue})";
            }
            catch (Exception ex)
            {
                StatusMessage = $"Error al ejecutar acción: {ex.Message}";
            }
        }

        [RelayCommand]
        public async Task SaveButtonConfiguration()
        {
            var dirtyButtons = _allButtons.Where(b => b.HasUnsavedChanges).ToList();
            if (dirtyButtons.Count == 0 && SelectedButton == null) return;

            if (SelectedButton != null && SelectedCategoryTab == "OPEN_URL" && !string.IsNullOrWhiteSpace(SelectedButton.ActionValue))
            {
                SelectedButton.ActionType = "OPEN_URL";
            }

            var buttonsToNormalize = dirtyButtons.Count > 0
                ? dirtyButtons
                : (SelectedButton != null ? new System.Collections.Generic.List<ButtonModel> { SelectedButton } : new System.Collections.Generic.List<ButtonModel>());

            foreach (var btn in buttonsToNormalize)
            {
                if (string.Equals(btn.ActionType, "OPEN_URL", StringComparison.OrdinalIgnoreCase) &&
                    !string.IsNullOrWhiteSpace(btn.ActionValue))
                {
                    var trimmed = btn.ActionValue.Trim();
                    if (!trimmed.Contains('|') &&
                        !trimmed.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                        !trimmed.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
                    {
                        btn.ActionValue = "https://" + trimmed;
                    }
                }
            }

            // Si hay varios botones modificados (o botones distintos al seleccionado), sincronizamos
            // el Workspace completo de una sola vez para guardar todos en sus posiciones asignadas.
            bool saveBatch = dirtyButtons.Count > 1 ||
                             (dirtyButtons.Count == 1 && SelectedButton != null && !ReferenceEquals(dirtyButtons[0], SelectedButton));

            if (saveBatch)
            {
                int savedCount = dirtyButtons.Count;
                try
                {
                    RefreshProfileVolumeBarsState();
                    await SyncFullWorkspace();
                    StatusMessage = $"✓ {savedCount} botones guardados y sincronizados en sus posiciones";
                }
                catch (Exception ex)
                {
                    StatusMessage = $"Error al sincronizar lote de botones: {ex.Message}";
                }
                return;
            }

            var single = dirtyButtons.FirstOrDefault() ?? SelectedButton;
            if (single == null) return;

            var syncPayload = new
            {
                type = "db_sync",
                uuid = SelectedClientUuid,
                timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                payload = new
                {
                    action = "update_button",
                    button = new
                    {
                        id = single.Id,
                        profile_id = single.ProfileId,
                        position = single.Position,
                        label = single.Label,
                        action_type = single.ActionType,
                        action_value = single.ActionValue,
                        background_color = single.BackgroundColor,
                        icon_name = single.IconName,
                        require_confirmation = single.RequireConfirmation,
                        is_push_to_talk = single.IsPushToTalk,
                        long_press_action_type = single.LongPressActionType,
                        long_press_action_value = single.LongPressActionValue,
                        double_tap_action_type = single.DoubleTapActionType,
                        double_tap_action_value = single.DoubleTapActionValue,
                        toggle_state_enabled = single.ToggleStateEnabled,
                        toggle_label = single.ToggleLabel,
                        toggle_color = single.ToggleColor,
                        toggle_icon = single.ToggleIcon,
                        toggle_action_value = single.ToggleActionValue,
                        col_span = Math.Max(1, single.ColSpan),
                        row_span = Math.Max(1, single.RowSpan),
                        live_widget = single.LiveWidget,
                        folder_auto_return_sec = single.FolderAutoReturnSec,
                        widget_kind = string.IsNullOrWhiteSpace(single.WidgetKind) ? "button" : single.WidgetKind,
                        dial_min = single.DialMin,
                        dial_max = single.DialMax,
                        dial_step = Math.Max(1, single.DialStep),
                        dial_value = single.DialValue,
                        dial_unit = single.DialUnit ?? "%",
                        dial_target = single.DialTarget ?? string.Empty,
                        dial_press_action_type = single.DialPressActionType,
                        dial_press_action_value = single.DialPressActionValue,
                        macro_steps = single.MacroSteps.Select(s => new
                        {
                            action_type = s.ActionType,
                            action_value = s.ActionValue,
                            delay_ms = s.DelayMs
                        }).ToList()
                    }
                }
            };

            try
            {
                RefreshProfileVolumeBarsState();
                RefreshAutoSwitchButtonBindings();
                await _webSocketService.SendMessageAsync(syncPayload);
                single.HasUnsavedChanges = false;
                RefreshUnsavedState();
                StatusMessage = $"✓ Botón #{single.Position + 1} guardado y sincronizado";
            }
            catch (Exception ex)
            {
                StatusMessage = $"Error al sincronizar: {ex.Message}";
            }
        }

        [RelayCommand]
        public void CopyButton(ButtonModel? target)
        {
            var src = target ?? SelectedButton;
            if (src == null || !src.IsConfigured)
            {
                StatusMessage = "⚠️ Selecciona una tecla configurada para copiar";
                return;
            }

            _clipboardButton = new ButtonModel(src.Position, src.Label)
            {
                IconName = src.IconName,
                IconImage = src.IconImage,
                BackgroundColor = src.BackgroundColor,
                ActionType = src.ActionType,
                ActionValue = src.ActionValue,
                RequireConfirmation = src.RequireConfirmation,
                IsPushToTalk = src.IsPushToTalk,
                LongPressActionType = src.LongPressActionType,
                LongPressActionValue = src.LongPressActionValue,
                DoubleTapActionType = src.DoubleTapActionType,
                DoubleTapActionValue = src.DoubleTapActionValue,
                ToggleStateEnabled = src.ToggleStateEnabled,
                ToggleLabel = src.ToggleLabel,
                ToggleColor = src.ToggleColor,
                ToggleIcon = src.ToggleIcon,
                ToggleActionValue = src.ToggleActionValue,
                ColSpan = src.ColSpan,
                RowSpan = src.RowSpan,
                LiveWidget = src.LiveWidget,
                FolderAutoReturnSec = src.FolderAutoReturnSec,
                WidgetKind = src.WidgetKind,
                DialMin = src.DialMin,
                DialMax = src.DialMax,
                DialStep = src.DialStep,
                DialValue = src.DialValue,
                DialUnit = src.DialUnit,
                DialTarget = src.DialTarget,
                DialPressActionType = src.DialPressActionType,
                DialPressActionValue = src.DialPressActionValue,
            };
            foreach (var st in src.MacroSteps)
            {
                _clipboardButton.MacroSteps.Add(new MacroStepModel
                {
                    ActionType = st.ActionType,
                    ActionValue = st.ActionValue,
                    DelayMs = st.DelayMs
                });
            }
            OnPropertyChanged(nameof(HasClipboardButton));
            StatusMessage = $"📋 Tecla '{(string.IsNullOrWhiteSpace(src.Label) ? $"#{src.Position + 1}" : src.Label)}' copiada (Ctrl+V para pegar)";
        }

        [RelayCommand]
        public async Task PasteButton(ButtonModel? target)
        {
            var dest = target ?? SelectedButton;
            if (dest == null || _clipboardButton == null)
            {
                StatusMessage = "⚠️ No hay ninguna tecla copiada en el portapapeles";
                return;
            }

            SelectButton(dest);
            dest.Label = _clipboardButton.Label;
            dest.IconName = _clipboardButton.IconName;
            dest.IconImage = _clipboardButton.IconImage;
            dest.BackgroundColor = _clipboardButton.BackgroundColor;
            dest.ActionType = _clipboardButton.ActionType;
            dest.ActionValue = _clipboardButton.ActionValue;
            dest.RequireConfirmation = _clipboardButton.RequireConfirmation;
            dest.IsPushToTalk = _clipboardButton.IsPushToTalk;
            dest.LongPressActionType = _clipboardButton.LongPressActionType;
            dest.LongPressActionValue = _clipboardButton.LongPressActionValue;
            dest.DoubleTapActionType = _clipboardButton.DoubleTapActionType;
            dest.DoubleTapActionValue = _clipboardButton.DoubleTapActionValue;
            dest.ToggleStateEnabled = _clipboardButton.ToggleStateEnabled;
            dest.ToggleLabel = _clipboardButton.ToggleLabel;
            dest.ToggleColor = _clipboardButton.ToggleColor;
            dest.ToggleIcon = _clipboardButton.ToggleIcon;
            dest.ToggleActionValue = _clipboardButton.ToggleActionValue;
            dest.ColSpan = _clipboardButton.ColSpan;
            dest.RowSpan = _clipboardButton.RowSpan;
            dest.LiveWidget = _clipboardButton.LiveWidget;
            dest.FolderAutoReturnSec = _clipboardButton.FolderAutoReturnSec;
            dest.WidgetKind = _clipboardButton.WidgetKind;
            dest.DialMin = _clipboardButton.DialMin;
            dest.DialMax = _clipboardButton.DialMax;
            dest.DialStep = _clipboardButton.DialStep;
            dest.DialValue = _clipboardButton.DialValue;
            dest.DialUnit = _clipboardButton.DialUnit;
            dest.DialTarget = _clipboardButton.DialTarget;
            dest.DialPressActionType = _clipboardButton.DialPressActionType;
            dest.DialPressActionValue = _clipboardButton.DialPressActionValue;
            dest.MacroSteps.Clear();
            foreach (var st in _clipboardButton.MacroSteps)
            {
                dest.MacroSteps.Add(new MacroStepModel
                {
                    ActionType = st.ActionType,
                    ActionValue = st.ActionValue,
                    DelayMs = st.DelayMs
                });
            }
            SelectedCategoryTab = InferCategoryTab(dest);
            SyncProActionPickersFromSelectedButton();
            RecalculateGridLayout();
            await SaveButtonConfiguration();
            StatusMessage = $"📥 Tecla pegada en posición #{dest.Position + 1}";
        }

        [RelayCommand]
        public async Task DuplicateButton(ButtonModel? target)
        {
            var src = target ?? SelectedButton;
            if (src == null || !src.IsConfigured) return;

            var emptySlot = _allButtons
                .Where(b => b.ProfileId == src.ProfileId)
                .OrderBy(b => b.Position)
                .FirstOrDefault(b => !b.IsConfigured);

            if (emptySlot == null)
            {
                StatusMessage = "⚠️ No hay ranuras vacías en este perfil para duplicar";
                return;
            }

            emptySlot.Label = src.Label;
            emptySlot.IconName = src.IconName;
            emptySlot.IconImage = src.IconImage;
            emptySlot.BackgroundColor = src.BackgroundColor;
            emptySlot.ActionType = src.ActionType;
            emptySlot.ActionValue = src.ActionValue;
            emptySlot.RequireConfirmation = src.RequireConfirmation;
            emptySlot.IsPushToTalk = src.IsPushToTalk;
            emptySlot.LongPressActionType = src.LongPressActionType;
            emptySlot.LongPressActionValue = src.LongPressActionValue;
            emptySlot.MacroSteps.Clear();
            foreach (var st in src.MacroSteps)
            {
                emptySlot.MacroSteps.Add(new MacroStepModel
                {
                    ActionType = st.ActionType,
                    ActionValue = st.ActionValue,
                    DelayMs = st.DelayMs
                });
            }

            SelectButton(emptySlot);
            await SaveButtonConfiguration();
            StatusMessage = $"📑 Tecla duplicada en posición #{emptySlot.Position + 1}";
        }

        [RelayCommand]
        public async Task TestSpecificButton(ButtonModel? target)
        {
            if (target != null) SelectButton(target);
            await ExecuteSelectedAction();
        }

        [RelayCommand]
        public void StartMoveSpecificButton(ButtonModel? target)
        {
            StartMoveButton(target ?? SelectedButton);
        }

        [RelayCommand]
        public async Task DeleteSpecificButton(ButtonModel? target)
        {
            if (target != null) SelectButton(target);
            await DeleteButtonConfiguration();
        }

        [RelayCommand]
        public async Task DeleteButtonConfiguration()
        {
            if (SelectedButton == null) return;

            var target = SelectedButton;
            var removedPosition = target.Position;

            // Borrado no destructivo: vacía solo esta ranura manteniendo intactas las posiciones de los demás botones
            ClearButtonInPlace(target);
            target.HasUnsavedChanges = false;
            RefreshUnsavedState();
            RefreshProfileVolumeBarsState();
            RecalculateGridLayout();
            bool removedLinks = RemoveOrphanAutoSwitchButtonId(target.Id);
            RefreshAutoSwitchButtonBindings();

            var syncPayload = new
            {
                type = "db_sync",
                uuid = SelectedClientUuid,
                timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                payload = new
                {
                    action = "delete_button",
                    button = new
                    {
                        id = target.Id,
                        profile_id = target.ProfileId,
                        position = target.Position,
                        label = "",
                        action_type = "NONE",
                        action_value = "",
                        background_color = "#1E1E2E",
                        icon_name = "none"
                    }
                }
            };

            try
            {
                if (removedLinks)
                {
                    await SyncFullWorkspace();
                }
                else
                {
                    await _webSocketService.SendMessageAsync(syncPayload);
                }
                StatusMessage = $"🗑️ Ranura #{removedPosition + 1} vaciada (los demás botones mantienen su posición)";
            }
            catch (Exception ex)
            {
                StatusMessage = $"Error al vaciar ranura: {ex.Message}";
            }
        }
    }
}
