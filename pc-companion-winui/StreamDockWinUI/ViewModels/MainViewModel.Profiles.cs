using System;
using System.Collections.ObjectModel;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using StreamDockWinUI.Models;
using StreamDockWinUI.Services;
using Application = System.Windows.Application;
using OpenFileDialog = Microsoft.Win32.OpenFileDialog;

namespace StreamDockWinUI.ViewModels
{
    public partial class MainViewModel
    {
        partial void OnPcVolumeLevelChanged(int value)
        {
            if (_isRefreshingVolumeSliders) return;
            var (ok, msg) = SpotifyController.SetMasterVolumePercent(value);
            StatusMessage = ok ? $"🎚️ {msg}" : $"⚠️ {msg}";
        }

        private static readonly string[] VoicemeeterDockTargets = { "STRIP0", "STRIP3", "STRIP4", "BUSA1", "BUSA2", "BUSB1" };

        private static string NormalizeVoicemeeterDockTarget(string? raw)
        {
            var norm = raw?.Trim().ToUpperInvariant();
            return VoicemeeterDockTargets.Contains(norm) ? norm! : "STRIP0";
        }

        private static string GetVoicemeeterMuteAction(string target) => NormalizeVoicemeeterDockTarget(target) switch
        {
            "STRIP0" => "VOICEMEETER_TOGGLE:Strip[0].Mute",
            "STRIP3" => "VOICEMEETER_TOGGLE:Strip[3].Mute",
            "STRIP4" => "VOICEMEETER_TOGGLE:Strip[4].Mute",
            "BUSA1" => "VOICEMEETER_OUTPUT_A1",
            "BUSA2" => "VOICEMEETER_OUTPUT_A2",
            "BUSB1" => "VOICEMEETER_OUTPUT_B1",
            _ => "VOICEMEETER_TOGGLE:Strip[0].Mute"
        };

        partial void OnSpotifyVolumeLevelChanged(int value)
        {
            if (_isRefreshingVolumeSliders) return;
            var (ok, msg) = SpotifyController.SetSpotifyVolumeScalar(value / 100f);
            StatusMessage = ok ? $"🎚️ {msg}" : $"⚠️ {msg}";
        }

        partial void OnVoicemeeterVolumeLevelChanged(int value)
        {
            if (_isRefreshingVolumeSliders) return;
            int clamped = Math.Clamp(value, 0, 100);
            var target = NormalizeVoicemeeterDockTarget(VoicemeeterDockTarget);
            _vmTargetLevels[target] = clamped;
            StatusMessage = $"🎛️ Voicemeeter {VoicemeeterDockTargetLabel}: {clamped}%";
            _ = SendVoicemeeterVolumeThrottledAsync(target, clamped);
        }

        private async Task SendVoicemeeterVolumeThrottledAsync(string target, int percent)
        {
            var now = DateTime.UtcNow;
            var elapsedMs = (now - _lastVmSliderSendUtc).TotalMilliseconds;

            _vmSliderTrailingCts?.Cancel();
            _vmSliderTrailingCts?.Dispose();
            _vmSliderTrailingCts = null;

            if (elapsedMs >= 40 || percent == 0 || percent == 100)
            {
                _lastVmSliderSendUtc = now;
                await SendVoicemeeterActionAsync($"VOLUME_SLIDER_VM_{target}:{percent}");
                return;
            }

            var cts = new System.Threading.CancellationTokenSource();
            _vmSliderTrailingCts = cts;
            try
            {
                await Task.Delay(45, cts.Token);
                _lastVmSliderSendUtc = DateTime.UtcNow;
                await SendVoicemeeterActionAsync($"VOLUME_SLIDER_VM_{target}:{percent}");
            }
            catch (TaskCanceledException)
            {
                // Superseded by newer drag value
            }
        }

        private Task<bool> SendVoicemeeterActionAsync(string actionValue)
        {
            return _webSocketService.SendMessageAsync(new
            {
                type = "action",
                uuid = SelectedClientUuid,
                timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                payload = new
                {
                    profile_id = ActiveProfileId,
                    position = -1,
                    action_type = "VOICEMEETER",
                    action_value = actionValue
                }
            });
        }

        public void RefreshProfileVolumeBarsState()
        {
            var profileButtons = _allButtons.Where(b => b.ProfileId == ActiveProfileId).ToList();
            bool hasLegacyPc = profileButtons.Any(b =>
                b.ActionType == "MEDIA_CONTROL" &&
                string.Equals(b.ActionValue, "VOLUME_SLIDER_PC", StringComparison.OrdinalIgnoreCase));
            bool hasLegacySpotify = profileButtons.Any(b =>
                b.ActionType == "MEDIA_CONTROL" &&
                string.Equals(b.ActionValue, "VOLUME_SLIDER_SPOTIFY", StringComparison.OrdinalIgnoreCase));

            bool hasPc = (SelectedProfile?.ShowPcVolumeDock ?? false) || hasLegacyPc;
            bool hasSpotify = (SelectedProfile?.ShowSpotifyVolumeDock ?? false) || hasLegacySpotify;
            bool hasVm = SelectedProfile?.ShowVoicemeeterVolumeDock ?? false;
            if (SelectedProfile != null)
            {
                if (hasLegacyPc && !SelectedProfile.ShowPcVolumeDock)
                    SelectedProfile.ShowPcVolumeDock = true;
                if (hasLegacySpotify && !SelectedProfile.ShowSpotifyVolumeDock)
                    SelectedProfile.ShowSpotifyVolumeDock = true;
            }
            var vmTarget = NormalizeVoicemeeterDockTarget(SelectedProfile?.VoicemeeterDockTarget);

            HasPcVolumeBarInProfile = hasPc;
            HasSpotifyVolumeBarInProfile = hasSpotify;
            HasVoicemeeterVolumeBarInProfile = hasVm;
            VoicemeeterDockTarget = vmTarget;
            BindCustomVolumeBarsCallbacks();
            OnPropertyChanged(nameof(ActiveCustomVolumeBars));
            OnPropertyChanged(nameof(HasCustomVolumeBars));
            OnPropertyChanged(nameof(HasAnyProfileVolumeBar));
            UpdateAudioHubBarMembershipFlags();

            _isRefreshingVolumeSliders = true;
            try
            {
                if (hasPc)
                    PcVolumeLevel = SpotifyController.GetMasterVolumePercent();
                if (hasSpotify)
                    SpotifyVolumeLevel = SpotifyController.GetSpotifyVolumePercent();
                if (hasVm)
                {
                    if (_vmTargetLevels.TryGetValue(vmTarget, out int cachedLevel))
                        VoicemeeterVolumeLevel = cachedLevel;
                    IsVoicemeeterTargetMuted = _vmTargetMutes.TryGetValue(vmTarget, out bool muted) && muted;
                }
            }
            finally
            {
                _isRefreshingVolumeSliders = false;
            }

            if (hasVm)
            {
                _ = RequestVoicemeeterStateAsync();
            }
            if (HasCustomVolumeBars)
            {
                _ = RefreshAudioMixerAsync();
            }
        }

        [RelayCommand]
        public void MutePcFromBar()
        {
            keybd_event(0xAD, 0, 0, UIntPtr.Zero);
            keybd_event(0xAD, 0, KEYEVENTF_KEYUP, UIntPtr.Zero);
            StatusMessage = "🔇 Audio Maestro de PC silenciado / reactivado";
        }

        [RelayCommand]
        public void MuteSpotifyFromBar()
        {
            var (ok, msg) = SpotifyController.ExecuteAction("SPOTIFY_MUTE");
            StatusMessage = ok ? $"🔇 {msg}" : $"⚠️ {msg}";
        }

        [RelayCommand]
        public async Task MuteVoicemeeterFromBar()
        {
            var target = NormalizeVoicemeeterDockTarget(VoicemeeterDockTarget);
            var muteAction = GetVoicemeeterMuteAction(target);
            bool sent = await SendVoicemeeterActionAsync(muteAction);
            StatusMessage = sent
                ? $"🔇 Voicemeeter {VoicemeeterDockTargetLabel}: alternando silencio"
                : "⚠️ No se pudo enviar el comando a Voicemeeter (servidor desconectado)";
        }

        private void ClearButtonInPlace(ButtonModel btn)
        {
            btn.Label = "";
            btn.ActionType = "NONE";
            btn.ActionValue = "";
            btn.BackgroundColor = "#1E1E2E";
            btn.IconName = "none";
            btn.IconImage = null;
            btn.RequireConfirmation = false;
            btn.IsPushToTalk = false;
            btn.LongPressActionType = null;
            btn.LongPressActionValue = null;
            btn.DoubleTapActionType = null;
            btn.DoubleTapActionValue = null;
            btn.ToggleStateEnabled = false;
            btn.ToggleLabel = null;
            btn.ToggleColor = null;
            btn.ColSpan = 1;
            btn.RowSpan = 1;
            btn.WidgetKind = "button";
            btn.DialMin = 0;
            btn.DialMax = 100;
            btn.DialStep = 5;
            btn.DialValue = 50;
            btn.DialUnit = "%";
            btn.DialTarget = string.Empty;
            btn.DialPressActionType = null;
            btn.DialPressActionValue = null;
            btn.MacroSteps.Clear();
            if (ReferenceEquals(btn, SelectedButton))
            {
                SyncProActionPickersFromSelectedButton();
            }
        }

        [RelayCommand]
        public async Task RemovePcVolumeBarFromProfile()
        {
            if (SelectedProfile != null)
            {
                SelectedProfile.ShowPcVolumeDock = false;
            }

            foreach (var legacy in _allButtons.Where(b =>
                b.ProfileId == ActiveProfileId &&
                string.Equals(b.ActionValue, "VOLUME_SLIDER_PC", StringComparison.OrdinalIgnoreCase)))
            {
                ClearButtonInPlace(legacy);
            }

            RefreshProfileVolumeBarsState();
            await SyncFullWorkspace();
            StatusMessage = "🎚️ Barra de volumen PC ocultada en este perfil";
        }

        [RelayCommand]
        public async Task RemoveSpotifyVolumeBarFromProfile()
        {
            if (SelectedProfile != null)
            {
                SelectedProfile.ShowSpotifyVolumeDock = false;
            }

            foreach (var legacy in _allButtons.Where(b =>
                b.ProfileId == ActiveProfileId &&
                string.Equals(b.ActionValue, "VOLUME_SLIDER_SPOTIFY", StringComparison.OrdinalIgnoreCase)))
            {
                ClearButtonInPlace(legacy);
            }

            RefreshProfileVolumeBarsState();
            await SyncFullWorkspace();
            StatusMessage = "🟢 Barra de volumen Spotify ocultada en este perfil";
        }

        [RelayCommand]
        public async Task TogglePcVolumeBarInProfile()
        {
            if (SelectedProfile == null) return;
            if (HasPcVolumeBarInProfile)
            {
                await RemovePcVolumeBarFromProfile();
                return;
            }

            SelectedProfile.ShowPcVolumeDock = true;
            RefreshProfileVolumeBarsState();
            await SyncFullWorkspace();
            StatusMessage = "🎚️ Fader de volumen PC activado en el dock del perfil (sin ocupar botones)";
        }

        [RelayCommand]
        public async Task ToggleSpotifyVolumeBarInProfile()
        {
            if (SelectedProfile == null) return;
            if (HasSpotifyVolumeBarInProfile)
            {
                await RemoveSpotifyVolumeBarFromProfile();
                return;
            }

            SelectedProfile.ShowSpotifyVolumeDock = true;
            RefreshProfileVolumeBarsState();
            await SyncFullWorkspace();
            StatusMessage = "🟢 Fader de Spotify activado en el dock del perfil (sin ocupar botones)";
        }

        [RelayCommand]
        public async Task RemoveVoicemeeterVolumeBarFromProfile()
        {
            if (SelectedProfile != null)
            {
                SelectedProfile.ShowVoicemeeterVolumeDock = false;
            }

            RefreshProfileVolumeBarsState();
            await SyncFullWorkspace();
            StatusMessage = "🎛️ Barra de volumen Voicemeeter ocultada en este perfil";
        }

        [RelayCommand]
        public async Task ToggleVoicemeeterVolumeBarInProfile()
        {
            if (SelectedProfile == null) return;
            if (HasVoicemeeterVolumeBarInProfile)
            {
                await RemoveVoicemeeterVolumeBarFromProfile();
                return;
            }

            SelectedProfile.ShowVoicemeeterVolumeDock = true;
            SelectedProfile.VoicemeeterDockTarget = NormalizeVoicemeeterDockTarget(SelectedProfile.VoicemeeterDockTarget);
            RefreshProfileVolumeBarsState();
            await SyncFullWorkspace();
            StatusMessage = $"🎛️ Fader de Voicemeeter ({VoicemeeterDockTargetLabel}) activado en el dock del perfil";
        }

        [RelayCommand]
        public async Task CycleVoicemeeterDockTarget()
        {
            if (SelectedProfile == null) return;
            var current = NormalizeVoicemeeterDockTarget(SelectedProfile.VoicemeeterDockTarget);
            int idx = Array.IndexOf(VoicemeeterDockTargets, current);
            string next = VoicemeeterDockTargets[(idx + 1) % VoicemeeterDockTargets.Length];

            SelectedProfile.VoicemeeterDockTarget = next;
            VoicemeeterDockTarget = next;
            RefreshProfileVolumeBarsState();
            await SyncFullWorkspace();
            StatusMessage = $"🎛️ Canal de barra Voicemeeter cambiado a: {VoicemeeterDockTargetLabel}";
        }

        private void EnsureProfileButtonSlots(ProfileModel profile)
        {
            int totalSlots = profile.TotalSlots;
            _allButtons.RemoveAll(b => b.ProfileId == profile.Id && b.Position >= totalSlots);

            for (int pos = 0; pos < totalSlots; pos++)
            {
                if (!_allButtons.Any(b => b.ProfileId == profile.Id && b.Position == pos))
                {
                    _allButtons.Add(new ButtonModel(pos, "")
                    {
                        Id = $"btn-{profile.Id}-{pos}",
                        ProfileId = profile.Id,
                        ActionType = "NONE",
                        ActionValue = "",
                        BackgroundColor = "#1E1E2E",
                        IconName = "none"
                    });
                }
            }
        }

        partial void OnSelectedProfileChanged(ProfileModel? value)
        {
            if (value != null)
            {
                ActiveProfileId = value.Id;
                EditingProfileName = value.Name;
                EditingProfileAutoProcess = value.AutoSwitchProcess ?? string.Empty;
                EditingProfileRows = value.SafeGridRows;
                EditingProfileCols = value.SafeGridCols;
                EnsureProfileButtonSlots(value);
                NotifyActiveGridDimensionsChanged();
                UpdateVisibleButtons();
            }
            else
            {
                EditingProfileName = string.Empty;
                EditingProfileAutoProcess = string.Empty;
                EditingProfileRows = 4;
                EditingProfileCols = 5;
                NotifyActiveGridDimensionsChanged();
            }
        }

        private void UpdateVisibleButtons()
        {
            Application.Current?.Dispatcher?.Invoke(() =>
            {
                int? previousPosition = SelectedButton?.ProfileId == ActiveProfileId
                    ? SelectedButton?.Position
                    : null;

                int maxSlots = SelectedProfile?.TotalSlots ?? 20;
                GridButtons.Clear();
                var filtered = _allButtons
                    .Where(b => b.ProfileId == ActiveProfileId && b.Position >= 0 && b.Position < maxSlots)
                    .OrderBy(b => b.Position);

                foreach (var btn in filtered)
                {
                    GridButtons.Add(btn);
                }

                NotifyActiveGridDimensionsChanged();
                RefreshProfileVolumeBarsState();
                RefreshAutoSwitchButtonBindings();
                RefreshGridLiveTally();

                if (GridButtons.Any())
                {
                    var toSelect = previousPosition.HasValue
                        ? GridButtons.FirstOrDefault(b => b.Position == previousPosition.Value) ?? GridButtons.First()
                        : GridButtons.First();
                    SelectButton(toSelect);
                }
            });
        }

        // ==========================================
        // Auto-activar perfil al pulsar botones configurados (independiente de .exe)
        // ==========================================
        public ObservableCollection<AutoSwitchButtonOption> AvailableAutoSwitchButtons { get; } = new();
        public ObservableCollection<AutoSwitchButtonOption> LinkedAutoSwitchButtons { get; } = new();

        private bool _isUpdatingAutoSwitchDropdown;

        [ObservableProperty]
        private AutoSwitchButtonOption? _selectedAutoSwitchButtonToAdd;

        public bool HasLinkedAutoSwitchButtons => LinkedAutoSwitchButtons.Count > 0;
        public bool HasAvailableAutoSwitchButtons => AvailableAutoSwitchButtons.Count > 0;

        public string AutoSwitchButtonPlaceholderText => HasAvailableAutoSwitchButtons
            ? LocalizationService.Get("Str_SelectButtonToLink", "+ Vincular botón configurado...")
            : LocalizationService.Get("Str_NoButtonsToLink", "Sin botones disponibles en otros perfiles");

        public string SelectedButtonAutoSwitchHint
        {
            get
            {
                if (SelectedButton == null || string.IsNullOrWhiteSpace(SelectedButton.Id)) return string.Empty;
                var linkedProfiles = Profiles
                    .Where(p => p.Id != SelectedButton.ProfileId &&
                                p.AutoSwitchButtonIds.Contains(SelectedButton.Id))
                    .Select(p => p.Name)
                    .Where(n => !string.IsNullOrWhiteSpace(n))
                    .ToList();
                if (linkedProfiles.Count == 0) return string.Empty;
                var template = LocalizationService.Get("Str_AutoSwitchButtonLinkedHint", "↪ Auto-activa perfil: {0}");
                return string.Format(template, string.Join(", ", linkedProfiles));
            }
        }

        public bool HasSelectedButtonAutoSwitchHint => !string.IsNullOrWhiteSpace(SelectedButtonAutoSwitchHint);

        partial void OnSelectedAutoSwitchButtonToAddChanged(AutoSwitchButtonOption? value)
        {
            if (_isUpdatingAutoSwitchDropdown || value == null) return;
            _ = AddAutoSwitchButton(value);
        }

        private string FormatButtonOptionLabel(ButtonModel btn)
        {
            var label = (btn.Label ?? string.Empty).Trim();
            if (!string.IsNullOrWhiteSpace(label)) return label;
            var val = (btn.ActionValue ?? string.Empty).Trim();
            if (!string.IsNullOrWhiteSpace(val))
            {
                return val.Length > 22 ? val[..21] + "…" : val;
            }
            return $"#{btn.Position + 1}";
        }

        public void RefreshAutoSwitchButtonBindings()
        {
            void Update()
            {
                _isUpdatingAutoSwitchDropdown = true;
                try
                {
                    AvailableAutoSwitchButtons.Clear();
                    LinkedAutoSwitchButtons.Clear();
                    SelectedAutoSwitchButtonToAdd = null;

                    if (SelectedProfile != null)
                    {
                        var profileById = Profiles.ToDictionary(p => p.Id, p => p);
                        var buttonById = _allButtons
                            .Where(b => !string.IsNullOrWhiteSpace(b.Id))
                            .GroupBy(b => b.Id)
                            .ToDictionary(g => g.Key, g => g.First());

                        var linkedSet = new System.Collections.Generic.HashSet<string>(StringComparer.Ordinal);
                        foreach (var btnId in SelectedProfile.AutoSwitchButtonIds)
                        {
                            if (string.IsNullOrWhiteSpace(btnId) || !linkedSet.Add(btnId)) continue;
                            if (buttonById.TryGetValue(btnId, out var btn) && btn.ProfileId != SelectedProfile.Id)
                            {
                                var srcProfileName = profileById.TryGetValue(btn.ProfileId, out var srcProf)
                                    ? srcProf.Name
                                    : string.Empty;
                                LinkedAutoSwitchButtons.Add(new AutoSwitchButtonOption
                                {
                                    ButtonId = btn.Id,
                                    ProfileId = btn.ProfileId,
                                    ProfileName = srcProfileName,
                                    ButtonLabel = FormatButtonOptionLabel(btn)
                                });
                            }
                        }

                        foreach (var prof in Profiles)
                        {
                            if (prof.Id == SelectedProfile.Id) continue;
                            var profButtons = _allButtons
                                .Where(b => b.ProfileId == prof.Id &&
                                            b.IsConfigured &&
                                            !string.IsNullOrWhiteSpace(b.Id) &&
                                            !linkedSet.Contains(b.Id))
                                .OrderBy(b => b.Position);
                            foreach (var btn in profButtons)
                            {
                                AvailableAutoSwitchButtons.Add(new AutoSwitchButtonOption
                                {
                                    ButtonId = btn.Id,
                                    ProfileId = prof.Id,
                                    ProfileName = prof.Name,
                                    ButtonLabel = FormatButtonOptionLabel(btn)
                                });
                            }
                        }
                    }

                    OnPropertyChanged(nameof(HasLinkedAutoSwitchButtons));
                    OnPropertyChanged(nameof(HasAvailableAutoSwitchButtons));
                    OnPropertyChanged(nameof(AutoSwitchButtonPlaceholderText));
                    OnPropertyChanged(nameof(SelectedButtonAutoSwitchHint));
                    OnPropertyChanged(nameof(HasSelectedButtonAutoSwitchHint));
                }
                finally
                {
                    _isUpdatingAutoSwitchDropdown = false;
                }
            }

            if (Application.Current?.Dispatcher?.CheckAccess() == false)
                Application.Current.Dispatcher.Invoke(Update);
            else
                Update();
        }

        [RelayCommand]
        public async Task AddAutoSwitchButton(AutoSwitchButtonOption? option)
        {
            if (SelectedProfile == null || option == null || string.IsNullOrWhiteSpace(option.ButtonId)) return;
            if (option.ProfileId == SelectedProfile.Id) return;

            if (!SelectedProfile.AutoSwitchButtonIds.Contains(option.ButtonId))
            {
                SelectedProfile.AutoSwitchButtonIds.Add(option.ButtonId);
                RefreshAutoSwitchButtonBindings();
                StatusMessage = $"✓ Perfil '{SelectedProfile.Name}' se auto-activará al pulsar '{option.DisplayText}'";
                await SyncFullWorkspace();
            }
            else
            {
                RefreshAutoSwitchButtonBindings();
            }
        }

        [RelayCommand]
        public async Task RemoveAutoSwitchButton(AutoSwitchButtonOption? option)
        {
            if (SelectedProfile == null || option == null || string.IsNullOrWhiteSpace(option.ButtonId)) return;

            if (SelectedProfile.AutoSwitchButtonIds.Remove(option.ButtonId))
            {
                RefreshAutoSwitchButtonBindings();
                StatusMessage = $"✓ Vínculo de botón '{option.DisplayText}' eliminado de '{SelectedProfile.Name}'";
                await SyncFullWorkspace();
            }
        }

        public bool RemoveOrphanAutoSwitchButtonId(string? buttonId)
        {
            if (string.IsNullOrWhiteSpace(buttonId)) return false;
            bool changed = false;
            foreach (var prof in Profiles)
            {
                if (prof.AutoSwitchButtonIds.Remove(buttonId))
                {
                    changed = true;
                }
            }
            if (changed) RefreshAutoSwitchButtonBindings();
            return changed;
        }

        public async Task TryTriggerAutoSwitchForButtonAsync(ButtonModel? btn)
        {
            if (btn == null || string.IsNullOrWhiteSpace(btn.Id)) return;
            var target = Profiles.FirstOrDefault(p =>
                p.Id != btn.ProfileId &&
                p.AutoSwitchButtonIds.Contains(btn.Id));
            if (target != null && SelectedProfile?.Id != target.Id)
            {
                SelectedProfile = target;
                StatusMessage = $"🔄 Auto-Perfil activado por botón '{FormatButtonOptionLabel(btn)}' → '{target.Name}'";
                await SyncActiveProfileOnlyAsync(target.Id);
            }
        }

        [RelayCommand]
        public void BrowseProfileProcess()
        {
            if (SelectedProfile == null) return;
            var dialog = new OpenFileDialog
            {
                Title = "Seleccionar Programa o Juego para Auto-Cambiar a este Perfil",
                Filter = "Ejecutables (*.exe)|*.exe|Todos los Archivos (*.*)|*.*"
            };
            if (dialog.ShowDialog() == true)
            {
                var exeName = Path.GetFileName(dialog.FileName);
                EditingProfileAutoProcess = exeName;
                SelectedProfile.AutoSwitchProcess = exeName;
                _ = SaveProfileName();
            }
        }

        [RelayCommand]
        public Task CreateProfile()
        {
            var defaultName = $"Nueva Página {Profiles.Count + 1}";
            return CreateProfileWithGridAsync(defaultName, 4, 5, null);
        }

        public async Task CreateProfileWithGridAsync(string name, int rows, int cols, string? autoSwitchProcess = null)
        {
            var safeRows = Math.Clamp(rows, 1, 8);
            var safeCols = Math.Clamp(cols, 1, 8);
            var totalSlots = safeRows * safeCols;
            var cleanName = string.IsNullOrWhiteSpace(name) ? $"Nueva Página {Profiles.Count + 1}" : name.Trim();
            var cleanAutoProc = string.IsNullOrWhiteSpace(autoSwitchProcess) ? null : autoSwitchProcess.Trim();

            var newId = $"prof-{Guid.NewGuid()}";
            var newProfile = new ProfileModel(newId, cleanName)
            {
                IsDefault = Profiles.Count == 0,
                IconName = "apps",
                BackgroundColor = "#1E1E2E",
                GridRows = safeRows,
                GridCols = safeCols,
                AutoSwitchProcess = cleanAutoProc
            };

            Application.Current?.Dispatcher?.Invoke(() =>
            {
                for (int i = 0; i < totalSlots; i++)
                {
                    var btn = new ButtonModel(i, "")
                    {
                        Id = $"btn-{newId}-{i}",
                        ProfileId = newId,
                        ActionType = "NONE",
                        ActionValue = "",
                        BackgroundColor = "#1E1E2E",
                        IconName = "none"
                    };
                    _allButtons.Add(btn);
                }

                Profiles.Add(newProfile);
                SelectedProfile = newProfile;
                EditingProfileName = newProfile.Name;
                EditingProfileAutoProcess = newProfile.AutoSwitchProcess ?? string.Empty;
                EditingProfileRows = safeRows;
                EditingProfileCols = safeCols;
                NotifyActiveGridDimensionsChanged();
            });

            StatusMessage = $"✓ Perfil '{cleanName}' ({safeRows} × {safeCols} · {totalSlots} botones) creado y sincronizado.";
            await SyncFullWorkspace();
        }

        [RelayCommand]
        public async Task SaveProfileName()
        {
            if (SelectedProfile == null) return;

            var trimmed = EditingProfileName?.Trim() ?? string.Empty;
            if (string.IsNullOrWhiteSpace(trimmed))
            {
                StatusMessage = "⚠️ El nombre del perfil no puede estar vacío";
                EditingProfileName = SelectedProfile.Name;
                return;
            }

            var newRows = Math.Clamp(EditingProfileRows, 1, 8);
            var newCols = Math.Clamp(EditingProfileCols, 1, 8);
            var newTotal = newRows * newCols;
            var gridChanged = newRows != SelectedProfile.SafeGridRows || newCols != SelectedProfile.SafeGridCols;

            if (gridChanged && newTotal < SelectedProfile.TotalSlots)
            {
                int hiddenConfigured = _allButtons.Count(b =>
                    b.ProfileId == SelectedProfile.Id &&
                    b.Position >= newTotal &&
                    b.IsConfigured);
                if (hiddenConfigured > 0)
                {
                    var confirm = System.Windows.MessageBox.Show(
                        $"Reducir la cuadrícula a {newRows} × {newCols} ({newTotal} botones) eliminará {hiddenConfigured} botón(es) configurado(s) fuera del nuevo rango.\n\n¿Deseas continuar?",
                        "Reducir tamaño de cuadrícula",
                        System.Windows.MessageBoxButton.YesNo,
                        System.Windows.MessageBoxImage.Warning);
                    if (confirm != System.Windows.MessageBoxResult.Yes)
                    {
                        EditingProfileRows = SelectedProfile.SafeGridRows;
                        EditingProfileCols = SelectedProfile.SafeGridCols;
                        return;
                    }
                }
            }

            var autoProc = string.IsNullOrWhiteSpace(EditingProfileAutoProcess)
                ? null
                : EditingProfileAutoProcess.Trim();

            SelectedProfile.Name = trimmed;
            SelectedProfile.AutoSwitchProcess = autoProc;
            SelectedProfile.GridRows = newRows;
            SelectedProfile.GridCols = newCols;
            EditingProfileName = trimmed;
            EditingProfileAutoProcess = autoProc ?? string.Empty;
            EditingProfileRows = newRows;
            EditingProfileCols = newCols;

            if (gridChanged)
            {
                EnsureProfileButtonSlots(SelectedProfile);
                NotifyActiveGridDimensionsChanged();
                UpdateVisibleButtons();
            }

            StatusMessage = gridChanged
                ? $"✓ Perfil '{trimmed}' actualizado a {newRows} × {newCols} ({newTotal} botones)"
                : (autoProc != null
                    ? $"✓ Perfil '{trimmed}' vinculado automáticamente a '{autoProc}'"
                    : $"✓ Nombre del perfil actualizado a '{trimmed}'");
            await SyncFullWorkspace();
        }

        [RelayCommand]
        public async Task DeleteProfile(ProfileModel? profileParameter = null)
        {
            var target = profileParameter ?? SelectedProfile;
            if (target == null) return;

            var deletedId = target.Id;
            var deletedName = target.Name;

            Application.Current?.Dispatcher?.Invoke(() =>
            {
                // Eliminar únicamente los botones que pertenecen a este perfil sin tocar los demás perfiles
                var removedBtnIds = _allButtons
                    .Where(b => b.ProfileId == deletedId && !string.IsNullOrWhiteSpace(b.Id))
                    .Select(b => b.Id)
                    .ToHashSet(StringComparer.Ordinal);
                _allButtons.RemoveAll(b => b.ProfileId == deletedId);

                foreach (var prof in Profiles)
                {
                    for (int i = prof.AutoSwitchButtonIds.Count - 1; i >= 0; i--)
                    {
                        if (removedBtnIds.Contains(prof.AutoSwitchButtonIds[i]))
                        {
                            prof.AutoSwitchButtonIds.RemoveAt(i);
                        }
                    }
                }

                int removedIndex = Profiles.IndexOf(target);
                Profiles.Remove(target);

                // Si se borró el último perfil existente, crear uno limpio por defecto
                if (Profiles.Count == 0)
                {
                    var fallbackId = $"prof-{Guid.NewGuid()}";
                    var fallbackProfile = new ProfileModel(fallbackId, "Principal")
                    {
                        IsDefault = true,
                        IconName = "home",
                        BackgroundColor = "#1E1E2E",
                        GridRows = 4,
                        GridCols = 5
                    };

                    EnsureProfileButtonSlots(fallbackProfile);
                    Profiles.Add(fallbackProfile);
                    SelectedProfile = fallbackProfile;
                }
                else
                {
                    if (!Profiles.Any(p => p.IsDefault))
                    {
                        Profiles[0].IsDefault = true;
                    }

                    if (SelectedProfile == null || SelectedProfile.Id == deletedId)
                    {
                        int nextIndex = Math.Clamp(removedIndex, 0, Profiles.Count - 1);
                        SelectedProfile = Profiles[nextIndex];
                    }
                }

                UpdateVisibleButtons();
            });

            StatusMessage = $"🗑️ Perfil '{deletedName}' y todos sus botones fueron eliminados";
            await SyncFullWorkspace();
        }
    }
}
