using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.IO;
using System.Linq;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using StreamDockWinUI.Services;

namespace StreamDockWinUI.ViewModels
{
    public sealed class ProActionCategoryOption
    {
        public string Key { get; }
        public string DisplayName { get; }
        public string DefaultProtocolType { get; }

        public ProActionCategoryOption(string key, string displayName, string defaultProtocolType)
        {
            Key = key;
            DisplayName = displayName;
            DefaultProtocolType = defaultProtocolType;
        }

        public override string ToString() => DisplayName;
    }

    public sealed class ProSubActionOption
    {
        public string DisplayName { get; }
        public string ActionType { get; }
        public string ActionValue { get; }

        public ProSubActionOption(string displayName, string actionType, string actionValue)
        {
            DisplayName = displayName;
            ActionType = actionType;
            ActionValue = actionValue;
        }

        public override string ToString() => DisplayName;
    }

    public partial class MainViewModel
    {
        private bool _isSyncingProActionPickers;
        private bool _isUpdatingButtonFromProPickers;

        public int[] AvailableSpanSizes { get; } = new[] { 1, 2, 3, 4 };

        // ==================== PROGRAMA ASIGNADO AL BOTÓN ("ABRIR APP") ====================
        [ObservableProperty]
        private bool _hasAssignedAppForProActions;

        public bool NoAssignedAppNoticeVisible => !HasAssignedAppForProActions;

        [ObservableProperty]
        private string _linkedAppExeName = string.Empty;

        [ObservableProperty]
        private string _linkedAppDisplayName = string.Empty;

        [ObservableProperty]
        private string _linkedAppLaunchPath = string.Empty;

        [ObservableProperty]
        private string _linkedAppInstallDir = string.Empty;

        [ObservableProperty]
        private string _linkedAppTitleHint = string.Empty;

        [ObservableProperty]
        private string _linkedAppPlatformBadge = "Aplicación";

        [ObservableProperty]
        private string _editableTargetExeName = string.Empty;

        // ==================== SELECTOR "🎯 ELEGIR ABIERTO" ====================
        public ObservableCollection<RunningAppOption> RunningAppsForPicker { get; } = new();

        [ObservableProperty]
        private bool _isRunningAppsPickerVisible;

        [ObservableProperty]
        private RunningAppOption? _selectedRunningAppOption;

        public string LinkedAppHeaderText => HasAssignedAppForProActions
            ? string.Format(LocalizationService.Get("Str_LinkedToFormat", "Linked to {0} • {1}"), LinkedAppDisplayName, LinkedAppPlatformBadge)
            : LocalizationService.Get("Str_NoProgramAssigned", "No program assigned yet");

        partial void OnHasAssignedAppForProActionsChanged(bool value)
        {
            OnPropertyChanged(nameof(NoAssignedAppNoticeVisible));
            OnPropertyChanged(nameof(LinkedAppHeaderText));
        }

        partial void OnLinkedAppDisplayNameChanged(string value) => OnPropertyChanged(nameof(LinkedAppHeaderText));
        partial void OnLinkedAppPlatformBadgeChanged(string value) => OnPropertyChanged(nameof(LinkedAppHeaderText));

        partial void OnSelectedRunningAppOptionChanged(RunningAppOption? value)
        {
            if (_isSyncingProActionPickers || value == null || SelectedButton == null) return;
            ApplyTargetProcessOverride(value.ExeName, value.InstallDir, value.WindowTitle, fromLivePicker: true);
        }

        public ObservableCollection<ProActionCategoryOption> AppProActionCategories { get; } = new();

        // ==================== PULSACIÓN LARGA (LONG PRESS) ====================
        [ObservableProperty]
        private ProActionCategoryOption? _selectedLongPressCategory;

        public ObservableCollection<ProSubActionOption> LongPressSubActions { get; } = new();

        [ObservableProperty]
        private ProSubActionOption? _selectedLongPressSubAction;

        public bool HasLongPressAction =>
            HasAssignedAppForProActions &&
            SelectedLongPressCategory != null &&
            SelectedLongPressCategory.Key != "NONE";

        // ==================== DOBLE TOQUE (DOUBLE-TAP) ====================
        [ObservableProperty]
        private ProActionCategoryOption? _selectedDoubleTapCategory;

        public ObservableCollection<ProSubActionOption> DoubleTapSubActions { get; } = new();

        [ObservableProperty]
        private ProSubActionOption? _selectedDoubleTapSubAction;

        public bool HasDoubleTapAction =>
            HasAssignedAppForProActions &&
            SelectedDoubleTapCategory != null &&
            SelectedDoubleTapCategory.Key != "NONE";

        partial void OnSelectedLongPressCategoryChanged(ProActionCategoryOption? value)
        {
            OnPropertyChanged(nameof(HasLongPressAction));
            if (_isSyncingProActionPickers) return;

            ApplyAppCategorySelection(
                category: value,
                subActions: LongPressSubActions,
                setSelectedSub: sub => SelectedLongPressSubAction = sub,
                writeToButton: (type, val) =>
                {
                    if (SelectedButton == null) return;
                    SelectedButton.LongPressActionType = type;
                    SelectedButton.LongPressActionValue = val;
                });
        }

        partial void OnSelectedLongPressSubActionChanged(ProSubActionOption? value)
        {
            OnPropertyChanged(nameof(HasLongPressAction));
            if (_isSyncingProActionPickers || value == null || SelectedButton == null) return;

            _isUpdatingButtonFromProPickers = true;
            try
            {
                SelectedButton.LongPressActionType = value.ActionType;
                SelectedButton.LongPressActionValue = value.ActionValue;
                StatusMessage = $"⏱️ Acción secundaria: {value.DisplayName}";
            }
            finally
            {
                _isUpdatingButtonFromProPickers = false;
            }
        }

        partial void OnSelectedDoubleTapCategoryChanged(ProActionCategoryOption? value)
        {
            OnPropertyChanged(nameof(HasDoubleTapAction));
            if (_isSyncingProActionPickers) return;

            ApplyAppCategorySelection(
                category: value,
                subActions: DoubleTapSubActions,
                setSelectedSub: sub => SelectedDoubleTapSubAction = sub,
                writeToButton: (type, val) =>
                {
                    if (SelectedButton == null) return;
                    SelectedButton.DoubleTapActionType = type;
                    SelectedButton.DoubleTapActionValue = val;
                });
        }

        partial void OnSelectedDoubleTapSubActionChanged(ProSubActionOption? value)
        {
            OnPropertyChanged(nameof(HasDoubleTapAction));
            if (_isSyncingProActionPickers || value == null || SelectedButton == null) return;

            _isUpdatingButtonFromProPickers = true;
            try
            {
                SelectedButton.DoubleTapActionType = value.ActionType;
                SelectedButton.DoubleTapActionValue = value.ActionValue;
                StatusMessage = $"👆 Doble toque: {value.DisplayName}";
            }
            finally
            {
                _isUpdatingButtonFromProPickers = false;
            }
        }

        private string BuildCurrentTargetSpec()
        {
            var resolved = new ResolvedAppTarget
            {
                ExeName = LinkedAppExeName,
                InstallDir = string.IsNullOrWhiteSpace(LinkedAppInstallDir) ? null : LinkedAppInstallDir,
                LaunchPath = LinkedAppLaunchPath,
                TitleHint = LinkedAppTitleHint
            };
            return resolved.BuildTargetSpec();
        }

        private string BuildCurrentRestartValue()
        {
            var resolved = new ResolvedAppTarget
            {
                ExeName = LinkedAppExeName,
                InstallDir = string.IsNullOrWhiteSpace(LinkedAppInstallDir) ? null : LinkedAppInstallDir,
                LaunchPath = LinkedAppLaunchPath,
                TitleHint = LinkedAppTitleHint
            };
            return resolved.BuildRestartActionValue();
        }

        [RelayCommand]
        public void ToggleRunningAppsPicker()
        {
            if (IsRunningAppsPickerVisible)
            {
                IsRunningAppsPickerVisible = false;
                return;
            }
            RefreshRunningAppsList();
            IsRunningAppsPickerVisible = true;
        }

        [RelayCommand]
        public void RefreshRunningAppsList()
        {
            _isSyncingProActionPickers = true;
            try
            {
                RunningAppsForPicker.Clear();
                SelectedRunningAppOption = null;
                foreach (var app in WindowController.GetRunningControllableApps())
                {
                    RunningAppsForPicker.Add(app);
                }
            }
            finally
            {
                _isSyncingProActionPickers = false;
            }

            if (RunningAppsForPicker.Count == 0)
            {
                StatusMessage = "ℹ️ Abre primero el juego o programa y vuelve a pulsar 'Elegir abierto'";
            }
            else
            {
                StatusMessage = $"🎯 {RunningAppsForPicker.Count} ventanas abiertas detectadas — elige el proceso real del juego";
            }
        }

        [RelayCommand]
        public void ApplyManualTargetExe()
        {
            var typed = EditableTargetExeName?.Trim().Trim('"') ?? string.Empty;
            if (string.IsNullOrWhiteSpace(typed) || SelectedButton == null) return;

            var exeName = typed.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)
                ? Path.GetFileName(typed)
                : $"{Path.GetFileNameWithoutExtension(typed)}.exe";

            ApplyTargetProcessOverride(exeName, LinkedAppInstallDir, LinkedAppTitleHint, fromLivePicker: false);
        }

        private void ApplyTargetProcessOverride(string newExeName, string? newInstallDir, string? newTitleHint, bool fromLivePicker)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(newExeName)) return;

            LinkedAppExeName = newExeName.Trim();
            EditableTargetExeName = LinkedAppExeName;
            if (!string.IsNullOrWhiteSpace(newInstallDir))
                LinkedAppInstallDir = newInstallDir.Trim();
            if (!string.IsNullOrWhiteSpace(newTitleHint))
                LinkedAppTitleHint = newTitleHint.Trim();

            var newSpec = BuildCurrentTargetSpec();
            var newRestart = BuildCurrentRestartValue();

            _isUpdatingButtonFromProPickers = true;
            try
            {
                if (!string.IsNullOrWhiteSpace(SelectedButton.LongPressActionValue))
                {
                    SelectedButton.LongPressActionValue = RetargetSingleAppActionValue(
                        SelectedButton.LongPressActionValue, newSpec, newRestart);
                }
                if (!string.IsNullOrWhiteSpace(SelectedButton.DoubleTapActionValue))
                {
                    SelectedButton.DoubleTapActionValue = RetargetSingleAppActionValue(
                        SelectedButton.DoubleTapActionValue, newSpec, newRestart);
                }
            }
            finally
            {
                _isUpdatingButtonFromProPickers = false;
            }

            IsRunningAppsPickerVisible = false;
            SyncProActionPickersWithCurrentTarget();
            StatusMessage = fromLivePicker
                ? $"🎯 Proceso objetivo vinculado a '{LinkedAppExeName}' (el acceso directo original no cambia)"
                : $"✓ Proceso objetivo actualizado a '{LinkedAppExeName}'";
        }

        private void ApplyAppCategorySelection(
            ProActionCategoryOption? category,
            ObservableCollection<ProSubActionOption> subActions,
            Action<ProSubActionOption?> setSelectedSub,
            Action<string?, string?> writeToButton)
        {
            _isUpdatingButtonFromProPickers = true;
            _isSyncingProActionPickers = true;
            try
            {
                subActions.Clear();

                if (category == null || category.Key == "NONE" || !HasAssignedAppForProActions)
                {
                    setSelectedSub(null);
                    writeToButton(null, null);
                    return;
                }

                var items = BuildSubActionsForLinkedApp(category.Key);
                foreach (var item in items)
                {
                    subActions.Add(item);
                }

                var first = items.FirstOrDefault();
                setSelectedSub(first);

                if (first != null)
                {
                    writeToButton(first.ActionType, first.ActionValue);
                }
                else
                {
                    writeToButton(null, null);
                }
            }
            finally
            {
                _isSyncingProActionPickers = false;
                _isUpdatingButtonFromProPickers = false;
                OnPropertyChanged(nameof(HasLongPressAction));
                OnPropertyChanged(nameof(HasDoubleTapAction));
            }
        }

        /// <summary>
        /// Cuando el usuario asigna otro programa (.exe / .lnk / .url) al mismo botón, actualiza el destino
        /// de las acciones secundarias/doble toque ligadas (WIN_* y APP_MUTE) para que apunten al nuevo programa.
        /// </summary>
        public void RetargetLinkedAppProActionsIfNeeded(ButtonModel? btn)
        {
            if (btn == null || _isUpdatingButtonFromProPickers) return;
            if (!IsLaunchAppButton(btn)) return;

            var resolved = GameLauncherResolver.Resolve(btn.ActionValue, btn.Label);
            if (resolved == null || string.IsNullOrWhiteSpace(resolved.ExeName)) return;

            var newSpec = resolved.BuildTargetSpec();
            var newRestart = resolved.BuildRestartActionValue();

            _isUpdatingButtonFromProPickers = true;
            try
            {
                if (!string.IsNullOrWhiteSpace(btn.LongPressActionValue))
                {
                    var updated = RetargetSingleAppActionValue(btn.LongPressActionValue, newSpec, newRestart);
                    if (updated != btn.LongPressActionValue)
                        btn.LongPressActionValue = updated;
                }

                if (!string.IsNullOrWhiteSpace(btn.DoubleTapActionValue))
                {
                    var updated = RetargetSingleAppActionValue(btn.DoubleTapActionValue, newSpec, newRestart);
                    if (updated != btn.DoubleTapActionValue)
                        btn.DoubleTapActionValue = updated;
                }
            }
            finally
            {
                _isUpdatingButtonFromProPickers = false;
            }
        }

        private static string RetargetSingleAppActionValue(string currentValue, string newTargetSpec, string newRestartValue)
        {
            var trimmed = currentValue.Trim();
            int idx = trimmed.IndexOf(':');
            if (idx <= 0) return currentValue;

            var prefix = trimmed.Substring(0, idx).Trim().ToUpperInvariant();
            return prefix switch
            {
                "WIN_FOCUS" => $"WIN_FOCUS:{newTargetSpec}",
                "WIN_MINIMIZE" => $"WIN_MINIMIZE:{newTargetSpec}",
                "WIN_MAXIMIZE" => $"WIN_MAXIMIZE:{newTargetSpec}",
                "WIN_CLOSE" => $"WIN_CLOSE:{newTargetSpec}",
                "WIN_KILL" => $"WIN_KILL:{newTargetSpec}",
                "WIN_RESTART" => $"WIN_RESTART:{newRestartValue}",
                "APP_MUTE" => $"APP_MUTE:{newTargetSpec}",
                _ => currentValue
            };
        }

        private static bool IsLaunchAppButton(ButtonModel? btn)
        {
            if (btn == null) return false;
            if (!string.Equals(btn.ActionType, "LAUNCH_APP", StringComparison.OrdinalIgnoreCase) &&
                !string.Equals(btn.ActionType, "LAUNCH_SHORTCUT", StringComparison.OrdinalIgnoreCase))
            {
                return false;
            }
            if (string.IsNullOrWhiteSpace(btn.ActionValue)) return false;
            return !WindowController.IsWindowAction(btn.ActionValue);
        }

        private static string GetFriendlyAppDisplayName(ButtonModel btn, string exeName)
        {
            if (!string.IsNullOrWhiteSpace(btn.Label) &&
                !btn.Label.StartsWith("Botón ", StringComparison.OrdinalIgnoreCase))
            {
                return btn.Label.Trim();
            }

            var stem = Path.GetFileNameWithoutExtension(exeName);
            return stem.ToLowerInvariant() switch
            {
                "obs64" or "obs32" or "obs" => "OBS Studio",
                "spotify" => "Spotify",
                "discord" => "Discord",
                "chrome" => "Google Chrome",
                "msedge" => "Microsoft Edge",
                "firefox" => "Firefox",
                "code" => "VS Code",
                "notepad" => "Bloc de Notas",
                "calc" => "Calculadora",
                "explorer" => "Explorador",
                "cod" => "Call of Duty",
                "fortniteclient-win64-shipping" => "Fortnite",
                "valorant-win64-shipping" => "VALORANT",
                _ => string.IsNullOrWhiteSpace(stem) ? exeName : char.ToUpperInvariant(stem[0]) + stem.Substring(1)
            };
        }

        private static string DetectAppIntegrationKind(string exeName)
        {
            var lower = exeName.ToLowerInvariant();
            if (lower is "obs64.exe" or "obs32.exe" or "obs.exe") return "OBS";
            if (lower == "spotify.exe") return "SPOTIFY";
            if (lower.Contains("tiktok")) return "TIKTOK";
            if (lower.Contains("voicemeeter")) return "VOICEMEETER";
            return string.Empty;
        }

        private static (string? ExeName, string? InstallDir, string? TitleHint) ExtractSavedOverrideFromActionValue(string? actionValue)
        {
            if (string.IsNullOrWhiteSpace(actionValue)) return (null, null, null);
            var trimmed = actionValue.Trim();
            int colonIdx = trimmed.IndexOf(':');
            if (colonIdx <= 0) return (null, null, null);

            var prefix = trimmed.Substring(0, colonIdx).Trim().ToUpperInvariant();
            if (prefix is not ("WIN_FOCUS" or "WIN_MINIMIZE" or "WIN_MAXIMIZE" or "WIN_CLOSE" or "WIN_KILL" or "WIN_RESTART" or "APP_MUTE"))
                return (null, null, null);

            var rest = trimmed.Substring(colonIdx + 1).Trim();
            if (prefix == "WIN_RESTART")
            {
                int pipeIdx = rest.IndexOf('|');
                if (pipeIdx > 0) rest = rest.Substring(0, pipeIdx).Trim();
            }

            string? exe = null;
            string? dir = null;
            string? title = null;

            foreach (var rawPart in rest.Split(';'))
            {
                var p = rawPart.Trim().Trim('"');
                if (string.IsNullOrWhiteSpace(p)) continue;
                if (p.StartsWith("dir=", StringComparison.OrdinalIgnoreCase))
                    dir = p.Substring(4).Trim();
                else if (p.StartsWith("title=", StringComparison.OrdinalIgnoreCase))
                    title = p.Substring(6).Trim();
                else if (exe == null)
                    exe = WindowController.ExtractPrimaryExeFromSpec(p);
            }

            return (exe, dir, title);
        }

        public void SyncProActionPickersFromSelectedButton()
        {
            if (_isUpdatingButtonFromProPickers) return;

            _isSyncingProActionPickers = true;
            try
            {
                IsRunningAppsPickerVisible = false;
                AppProActionCategories.Clear();
                LongPressSubActions.Clear();
                DoubleTapSubActions.Clear();

                if (!IsLaunchAppButton(SelectedButton))
                {
                    HasAssignedAppForProActions = false;
                    LinkedAppExeName = string.Empty;
                    EditableTargetExeName = string.Empty;
                    LinkedAppDisplayName = string.Empty;
                    LinkedAppLaunchPath = string.Empty;
                    LinkedAppInstallDir = string.Empty;
                    LinkedAppTitleHint = string.Empty;
                    LinkedAppPlatformBadge = "Aplicación";
                    SelectedLongPressCategory = null;
                    SelectedLongPressSubAction = null;
                    SelectedDoubleTapCategory = null;
                    SelectedDoubleTapSubAction = null;
                    return;
                }

                var btn = SelectedButton!;
                var resolved = GameLauncherResolver.Resolve(btn.ActionValue, btn.Label);
                if (resolved == null || string.IsNullOrWhiteSpace(resolved.ExeName))
                {
                    HasAssignedAppForProActions = false;
                    LinkedAppExeName = string.Empty;
                    EditableTargetExeName = string.Empty;
                    LinkedAppDisplayName = string.Empty;
                    LinkedAppLaunchPath = string.Empty;
                    LinkedAppInstallDir = string.Empty;
                    LinkedAppTitleHint = string.Empty;
                    SelectedLongPressCategory = null;
                    SelectedLongPressSubAction = null;
                    SelectedDoubleTapCategory = null;
                    SelectedDoubleTapSubAction = null;
                    return;
                }

                // Preservar cualquier proceso objetivo personalizado que el usuario ya hubiera elegido con "Elegir abierto"
                var savedOverride = ExtractSavedOverrideFromActionValue(btn.LongPressActionValue);
                if (string.IsNullOrWhiteSpace(savedOverride.ExeName))
                    savedOverride = ExtractSavedOverrideFromActionValue(btn.DoubleTapActionValue);

                HasAssignedAppForProActions = true;
                LinkedAppExeName = !string.IsNullOrWhiteSpace(savedOverride.ExeName)
                    ? savedOverride.ExeName
                    : resolved.ExeName;
                EditableTargetExeName = LinkedAppExeName;
                LinkedAppLaunchPath = resolved.LaunchPath;
                LinkedAppInstallDir = !string.IsNullOrWhiteSpace(savedOverride.InstallDir)
                    ? savedOverride.InstallDir
                    : (resolved.InstallDir ?? string.Empty);
                LinkedAppTitleHint = !string.IsNullOrWhiteSpace(savedOverride.TitleHint)
                    ? savedOverride.TitleHint
                    : resolved.TitleHint;
                LinkedAppPlatformBadge = resolved.PlatformBadge;
                LinkedAppDisplayName = GetFriendlyAppDisplayName(btn, LinkedAppExeName);

                SyncProActionPickersWithCurrentTargetInternal(btn);
            }
            finally
            {
                _isSyncingProActionPickers = false;
                OnPropertyChanged(nameof(HasLongPressAction));
                OnPropertyChanged(nameof(HasDoubleTapAction));
            }
        }

        private void SyncProActionPickersWithCurrentTarget()
        {
            if (SelectedButton == null) return;
            _isSyncingProActionPickers = true;
            try
            {
                SyncProActionPickersWithCurrentTargetInternal(SelectedButton);
            }
            finally
            {
                _isSyncingProActionPickers = false;
                OnPropertyChanged(nameof(HasLongPressAction));
                OnPropertyChanged(nameof(HasDoubleTapAction));
            }
        }

        private void SyncProActionPickersWithCurrentTargetInternal(ButtonModel btn)
        {
            RebuildAppCategories();

            SyncSingleAppProPicker(
                actionType: btn.LongPressActionType,
                actionValue: btn.LongPressActionValue,
                subActions: LongPressSubActions,
                setCategory: cat => SelectedLongPressCategory = cat,
                setSubAction: sub => SelectedLongPressSubAction = sub);

            SyncSingleAppProPicker(
                actionType: btn.DoubleTapActionType,
                actionValue: btn.DoubleTapActionValue,
                subActions: DoubleTapSubActions,
                setCategory: cat => SelectedDoubleTapCategory = cat,
                setSubAction: sub => SelectedDoubleTapSubAction = sub);
        }

        private void RebuildAppCategories()
        {
            AppProActionCategories.Clear();
            var app = LinkedAppDisplayName;

            AppProActionCategories.Add(new("NONE", LocalizationService.Get("Str_ProCatNone", "— None (disabled) —"), ""));
            AppProActionCategories.Add(new("APP_WINDOW", string.Format(LocalizationService.Get("Str_ProCatWindowFormat", "🪟 {0} Window"), app), "LAUNCH_APP"));
            AppProActionCategories.Add(new("APP_AUDIO", string.Format(LocalizationService.Get("Str_ProCatAudioFormat", "🔊 {0} Audio"), app), "MEDIA_CONTROL"));

            var integration = DetectAppIntegrationKind(LinkedAppExeName);
            switch (integration)
            {
                case "OBS":
                    AppProActionCategories.Add(new("APP_OBS", LocalizationService.Get("Str_ProCatObs", "🎥 OBS Studio Controls"), "OBS_SCENE_SWITCH"));
                    break;
                case "SPOTIFY":
                    AppProActionCategories.Add(new("APP_SPOTIFY", LocalizationService.Get("Str_ProCatSpotify", "🟢 Spotify Controls"), "MEDIA_CONTROL"));
                    break;
                case "TIKTOK":
                    AppProActionCategories.Add(new("APP_TIKTOK", LocalizationService.Get("Str_ProCatTikTok", "🎬 TikTok LIVE Controls"), "TIKTOK_LIVE_STUDIO"));
                    break;
                case "VOICEMEETER":
                    AppProActionCategories.Add(new("APP_VOICEMEETER", LocalizationService.Get("Str_ProCatVoicemeeter", "🎛️ Voicemeeter Controls"), "VOICEMEETER"));
                    break;
            }
        }

        private void SyncSingleAppProPicker(
            string? actionType,
            string? actionValue,
            ObservableCollection<ProSubActionOption> subActions,
            Action<ProActionCategoryOption?> setCategory,
            Action<ProSubActionOption?> setSubAction)
        {
            subActions.Clear();

            if (string.IsNullOrWhiteSpace(actionType) ||
                string.Equals(actionType, "NONE", StringComparison.OrdinalIgnoreCase) ||
                string.IsNullOrWhiteSpace(actionValue))
            {
                setCategory(AppProActionCategories.FirstOrDefault());
                setSubAction(null);
                return;
            }

            var categoryKey = ResolveAppProCategoryKey(actionType, actionValue);
            var category = AppProActionCategories.FirstOrDefault(c => c.Key == categoryKey);

            if (category == null)
            {
                setCategory(AppProActionCategories.FirstOrDefault());
                setSubAction(null);
                return;
            }

            setCategory(category);

            var items = BuildSubActionsForLinkedApp(category.Key);
            foreach (var item in items)
            {
                subActions.Add(item);
            }

            var trimmedVal = actionValue.Trim();
            var matched = items.FirstOrDefault(s =>
                string.Equals(s.ActionValue, trimmedVal, StringComparison.OrdinalIgnoreCase));

            if (matched == null && (category.Key == "APP_WINDOW" || category.Key == "APP_AUDIO"))
            {
                var prefix = trimmedVal.Contains(':') ? trimmedVal.Substring(0, trimmedVal.IndexOf(':')).ToUpperInvariant() : trimmedVal.ToUpperInvariant();
                matched = items.FirstOrDefault(s => s.ActionValue.StartsWith(prefix + ":", StringComparison.OrdinalIgnoreCase));
            }

            setSubAction(matched ?? items.FirstOrDefault());
        }

        private static string ResolveAppProCategoryKey(string actionType, string actionValue)
        {
            var type = actionType.Trim().ToUpperInvariant();
            var val = actionValue.Trim().ToUpperInvariant();

            if (val.StartsWith("WIN_FOCUS") || val.StartsWith("WIN_MINIMIZE") ||
                val.StartsWith("WIN_MAXIMIZE") || val.StartsWith("WIN_CLOSE") ||
                val.StartsWith("WIN_KILL") || val.StartsWith("WIN_RESTART"))
            {
                return "APP_WINDOW";
            }
            if (val.StartsWith("APP_MUTE:"))
            {
                return "APP_AUDIO";
            }
            if (type == "OBS_SCENE_SWITCH") return "APP_OBS";
            if (type == "MEDIA_CONTROL" && val.StartsWith("SPOTIFY_")) return "APP_SPOTIFY";
            if (type == "TIKTOK_LIVE_STUDIO") return "APP_TIKTOK";
            if (type == "VOICEMEETER") return "APP_VOICEMEETER";
            return "NONE";
        }

        private List<ProSubActionOption> BuildSubActionsForLinkedApp(string categoryKey)
        {
            var list = new List<ProSubActionOption>();
            var app = LinkedAppDisplayName;
            var targetSpec = BuildCurrentTargetSpec();
            var restartVal = BuildCurrentRestartValue();

            switch (categoryKey)
            {
                case "APP_WINDOW":
                    list.Add(new(string.Format(LocalizationService.Get("Str_ProSubFocusFormat", "🪟 Bring {0} to front"), app), "LAUNCH_APP", $"WIN_FOCUS:{targetSpec}"));
                    list.Add(new(string.Format(LocalizationService.Get("Str_ProSubMinimizeFormat", "🗕 Minimize {0}"), app), "LAUNCH_APP", $"WIN_MINIMIZE:{targetSpec}"));
                    list.Add(new(string.Format(LocalizationService.Get("Str_ProSubMaximizeFormat", "🗖 Maximize / Restore {0}"), app), "LAUNCH_APP", $"WIN_MAXIMIZE:{targetSpec}"));
                    list.Add(new(string.Format(LocalizationService.Get("Str_ProSubCloseFormat", "❌ Close {0}"), app), "LAUNCH_APP", $"WIN_CLOSE:{targetSpec}"));
                    list.Add(new(string.Format(LocalizationService.Get("Str_ProSubKillFormat", "⛔ Force close {0}"), app), "LAUNCH_APP", $"WIN_KILL:{targetSpec}"));
                    list.Add(new(string.Format(LocalizationService.Get("Str_ProSubRestartFormat", "🔄 Restart {0}"), app), "LAUNCH_APP", $"WIN_RESTART:{restartVal}"));
                    break;

                case "APP_AUDIO":
                    list.Add(new(string.Format(LocalizationService.Get("Str_ProSubMuteAudioFormat", "🔇 Mute / Unmute {0} audio"), app), "MEDIA_CONTROL", $"APP_MUTE:{targetSpec}"));
                    break;

                case "APP_OBS":
                    list.Add(new("📡 Iniciar / Detener directo", "OBS_SCENE_SWITCH", "START_STREAM"));
                    list.Add(new("⏺️ Iniciar / Detener grabación", "OBS_SCENE_SWITCH", "START_RECORD"));
                    list.Add(new("⏸️ Pausar / Reanudar grabación", "OBS_SCENE_SWITCH", "PAUSE_RECORD"));
                    list.Add(new("⏪ Guardar Replay", "OBS_SCENE_SWITCH", "SAVE_REPLAY"));
                    list.Add(new("🎙️ Silenciar / Activar mic. OBS", "OBS_SCENE_SWITCH", "TOGGLE_MUTE"));
                    foreach (var scene in ObsScenes)
                    {
                        if (!string.IsNullOrWhiteSpace(scene.ActionValue))
                            list.Add(new($"🎬 Escena: {scene.Title}", "OBS_SCENE_SWITCH", scene.ActionValue));
                    }
                    foreach (var source in ObsSources)
                    {
                        if (!string.IsNullOrWhiteSpace(source.ActionValue))
                            list.Add(new($"👁️ Fuente: {source.Title}", "OBS_SCENE_SWITCH", source.ActionValue));
                    }
                    break;

                case "APP_SPOTIFY":
                    list.Add(new("⏯️ Spotify Play / Pausa", "MEDIA_CONTROL", "SPOTIFY_PLAY_PAUSE"));
                    list.Add(new("🔇 Silenciar Spotify", "MEDIA_CONTROL", "SPOTIFY_MUTE"));
                    list.Add(new("⏭️ Siguiente canción", "MEDIA_CONTROL", "SPOTIFY_NEXT"));
                    list.Add(new("⏮️ Canción anterior", "MEDIA_CONTROL", "SPOTIFY_PREV"));
                    list.Add(new("🔊 Subir volumen Spotify", "MEDIA_CONTROL", "SPOTIFY_VOL_UP"));
                    list.Add(new("🔉 Bajar volumen Spotify", "MEDIA_CONTROL", "SPOTIFY_VOL_DOWN"));
                    break;

                case "APP_TIKTOK":
                    list.Add(new("🎙️ Silenciar / Activar mic.", "TIKTOK_LIVE_STUDIO", "TOGGLE_MIC"));
                    list.Add(new("🔇 Silenciar / Activar audio", "TIKTOK_LIVE_STUDIO", "TOGGLE_AUDIO"));
                    list.Add(new("📡 Iniciar / Finalizar LIVE", "TIKTOK_LIVE_STUDIO", "LIVE_START_END"));
                    list.Add(new("⏸️ Pausar / Reanudar LIVE", "TIKTOK_LIVE_STUDIO", "LIVE_PAUSE_RESUME"));
                    list.Add(new("⏺️ Grabar TikTok", "TIKTOK_LIVE_STUDIO", "TOGGLE_RECORD"));
                    list.Add(new("⭐ Guardar Destacado", "TIKTOK_LIVE_STUDIO", "HIGHLIGHT"));
                    list.Add(new("🎁 Deseos de espectadores", "TIKTOK_LIVE_STUDIO", "VIEWER_WISHES"));
                    foreach (var scene in TikTokScenes)
                    {
                        if (!string.IsNullOrWhiteSpace(scene.ActionValue))
                            list.Add(new($"🎬 Escena: {scene.Title}", "TIKTOK_LIVE_STUDIO", scene.ActionValue));
                    }
                    foreach (var src in TikTokSources)
                    {
                        if (!string.IsNullOrWhiteSpace(src.ActionValue))
                            list.Add(new($"👁️ Fuente: {src.Title}", "TIKTOK_LIVE_STUDIO", src.ActionValue));
                    }
                    foreach (var mic in TikTokMicChannels)
                    {
                        if (!string.IsNullOrWhiteSpace(mic.ActionValue))
                            list.Add(new($"🎙️ Mic: {mic.Title}", "TIKTOK_LIVE_STUDIO", mic.ActionValue));
                    }
                    foreach (var audio in TikTokAudioChannels)
                    {
                        if (!string.IsNullOrWhiteSpace(audio.ActionValue))
                            list.Add(new($"🔊 Audio: {audio.Title}", "TIKTOK_LIVE_STUDIO", audio.ActionValue));
                    }
                    foreach (var sfx in TikTokSoundEffects)
                    {
                        if (!string.IsNullOrWhiteSpace(sfx.ActionValue))
                            list.Add(new($"🎵 SFX: {sfx.Title}", "TIKTOK_LIVE_STUDIO", sfx.ActionValue));
                    }
                    foreach (var vibe in TikTokVibes)
                    {
                        if (!string.IsNullOrWhiteSpace(vibe.ActionValue))
                            list.Add(new($"✨ Vibe: {vibe.Title}", "TIKTOK_LIVE_STUDIO", vibe.ActionValue));
                    }
                    foreach (var vote in TikTokVoteTypes)
                    {
                        if (!string.IsNullOrWhiteSpace(vote.ActionValue))
                            list.Add(new($"📊 Encuesta: {vote.Title}", "TIKTOK_LIVE_STUDIO", vote.ActionValue));
                    }
                    foreach (var camFx in TikTokCameraEffects)
                    {
                        if (!string.IsNullOrWhiteSpace(camFx.ActionValue))
                            list.Add(new($"✨ Cámara: {camFx.Title}", "TIKTOK_LIVE_STUDIO", camFx.ActionValue));
                    }
                    foreach (var filter in TikTokAudioFilters)
                    {
                        if (!string.IsNullOrWhiteSpace(filter.ActionValue))
                            list.Add(new($"🎛️ Filtro: {filter.Title}", "TIKTOK_LIVE_STUDIO", filter.ActionValue));
                    }
                    break;

                case "APP_VOICEMEETER":
                    list.Add(new("🪟 Mostrar Voicemeeter", "VOICEMEETER", "VOICEMEETER_SHOW"));
                    list.Add(new("🔄 Reiniciar motor de audio", "VOICEMEETER", "VOICEMEETER_RESTART"));
                    list.Add(new("🎙️ Silenciar Mic (Strip 0)", "VOICEMEETER", "VOICEMEETER_TOGGLE:Strip[0].Mute"));
                    list.Add(new("🎧 Silenciar Salida A1", "VOICEMEETER", "VOICEMEETER_OUTPUT_A1"));
                    list.Add(new("🎧 Silenciar Salida A2", "VOICEMEETER", "VOICEMEETER_OUTPUT_A2"));
                    list.Add(new("📡 Silenciar Salida B1", "VOICEMEETER", "VOICEMEETER_OUTPUT_B1"));
                    break;
            }

            return list;
        }

        [RelayCommand]
        public void ClearLongPressAction()
        {
            if (SelectedButton == null) return;
            if (AppProActionCategories.Count > 0)
                SelectedLongPressCategory = AppProActionCategories[0];
            else
            {
                SelectedButton.LongPressActionType = null;
                SelectedButton.LongPressActionValue = null;
            }
            StatusMessage = "✓ Acción secundaria (pulsación larga) eliminada";
        }

        [RelayCommand]
        public void ClearDoubleTapAction()
        {
            if (SelectedButton == null) return;
            if (AppProActionCategories.Count > 0)
                SelectedDoubleTapCategory = AppProActionCategories[0];
            else
            {
                SelectedButton.DoubleTapActionType = null;
                SelectedButton.DoubleTapActionValue = null;
            }
            StatusMessage = "✓ Acción de doble toque eliminada";
        }

        [RelayCommand]
        public void SelectToggleColor(string? hexColor)
        {
            if (SelectedButton == null || string.IsNullOrWhiteSpace(hexColor)) return;
            SelectedButton.ToggleColor = hexColor;
            StatusMessage = $"🎨 Color de estado ON cambiado a {hexColor}";
        }
    }
}
