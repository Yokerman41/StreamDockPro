using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using System.Windows.Threading;
using CommunityToolkit.Mvvm.Input;
using Newtonsoft.Json.Linq;
using StreamDockWinUI.Models;
using StreamDockWinUI.Services;
using Application = System.Windows.Application;

namespace StreamDockWinUI.ViewModels
{
    public partial class MainViewModel
    {
        private async Task RequestWorkspaceAsync()
        {
            if (string.IsNullOrWhiteSpace(SelectedClientUuid)) return;
            try
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "get_workspace",
                    uuid = SelectedClientUuid
                });
            }
            catch (Exception ex)
            {
                Debug.WriteLine($"Error requesting workspace: {ex.Message}");
            }
        }

        private void StartAutoProfileMonitor()
        {
            _autoSwitchTimer = new DispatcherTimer
            {
                Interval = TimeSpan.FromMilliseconds(1500)
            };
            _autoSwitchTimer.Tick += async (_, _) =>
            {
                await CheckForegroundAppForAutoProfileAsync();
                if (SelectedCategoryTab == "AUDIO_MIXER" || HasCustomVolumeBars)
                {
                    await RefreshAudioMixerAsync();
                }
            };
            _autoSwitchTimer.Start();
        }

        private async Task CheckForegroundAppForAutoProfileAsync()
        {
            if (!IsAutoProfileSwitchEnabled || Profiles.Count <= 1) return;

            var procName = WindowController.GetForegroundProcessName();
            if (string.IsNullOrWhiteSpace(procName) ||
                string.Equals(procName, _lastForegroundProcess, StringComparison.OrdinalIgnoreCase))
            {
                return;
            }

            _lastForegroundProcess = procName;

            var matched = Profiles.FirstOrDefault(p =>
                !string.IsNullOrWhiteSpace(p.AutoSwitchProcess) &&
                (string.Equals(Path.GetFileNameWithoutExtension(p.AutoSwitchProcess.Trim()), procName, StringComparison.OrdinalIgnoreCase) ||
                 procName.Contains(Path.GetFileNameWithoutExtension(p.AutoSwitchProcess.Trim()), StringComparison.OrdinalIgnoreCase)));

            if (matched != null && SelectedProfile?.Id != matched.Id)
            {
                SelectedProfile = matched;
                StatusMessage = $"🔄 Auto-Perfil activado por '{procName}.exe' → '{matched.Name}'";
                await SyncActiveProfileOnlyAsync(matched.Id);
            }
        }

        private async Task SyncActiveProfileOnlyAsync(string profileId)
        {
            if (string.IsNullOrWhiteSpace(profileId) || string.IsNullOrWhiteSpace(SelectedClientUuid)) return;
            await _webSocketService.SendMessageAsync(new
            {
                type = "set_active_profile",
                uuid = SelectedClientUuid,
                timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                payload = new
                {
                    active_profile_id = profileId
                }
            });
        }

        private void SubscribeWebSocketEvents()
        {
            _webSocketService.OnMessageReceived += HandleWebSocketMessage;
            _webSocketService.OnConnected += HandleWebSocketConnected;
            _webSocketService.OnDisconnected += HandleWebSocketDisconnected;
            _webSocketService.StartAutoReconnect();
            _ = RequestClientListAsync();
        }

        private void HandleWebSocketConnected()
        {
            Application.Current?.Dispatcher?.Invoke(() => IsServerConnected = true);
            _ = Task.Run(async () =>
            {
                await SyncObsConfigToServerAsync();
                await RequestClientListAsync();
                await RequestVoicemeeterStateAsync();
                await RefreshAudioMixerAsync();
                await _webSocketService.SendMessageAsync(new { type = "get_ai_config" });
                await _webSocketService.SendMessageAsync(new { type = "get_twitch_config" });
                await RequestWebAccessInfoAsync();
                if (!string.IsNullOrWhiteSpace(SelectedClientUuid))
                {
                    await RequestWorkspaceAsync();
                }
            });
        }

        private void HandleWebSocketDisconnected()
        {
            Application.Current?.Dispatcher?.Invoke(() => IsServerConnected = false);
        }

        private async Task RequestVoicemeeterStateAsync()
        {
            try
            {
                await _webSocketService.SendMessageAsync(new
                {
                    type = "voicemeeter_get_state",
                    uuid = SelectedClientUuid
                });
            }
            catch (Exception ex)
            {
                Debug.WriteLine($"Error requesting Voicemeeter state: {ex.Message}");
            }
        }

        private async Task SyncFullWorkspace()
        {
            if (string.IsNullOrWhiteSpace(SelectedClientUuid)) return;
            _workspaceVersion++;
            var syncPayload = new
            {
                type = "db_sync",
                uuid = SelectedClientUuid,
                timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                payload = new
                {
                    workspace = new
                    {
                        client_uuid = SelectedClientUuid,
                        version = _workspaceVersion,
                        active_profile_id = ActiveProfileId,
                        grid_rows = ActiveGridRows,
                        grid_cols = ActiveGridCols,
                        profiles = Profiles.Select(p => new
                        {
                            id = p.Id,
                            name = p.Name,
                            auto_switch_process = p.AutoSwitchProcess,
                            auto_switch_button_ids = p.AutoSwitchButtonIds
                                .Where(id => !string.IsNullOrWhiteSpace(id))
                                .Distinct(StringComparer.Ordinal)
                                .ToList(),
                            is_default = p.IsDefault,
                            icon_name = p.IconName,
                            background_color = p.BackgroundColor,
                            grid_rows = p.SafeGridRows,
                            grid_cols = p.SafeGridCols,
                            show_pc_volume_dock = p.ShowPcVolumeDock || _allButtons.Any(b =>
                                b.ProfileId == p.Id &&
                                b.ActionType == "MEDIA_CONTROL" &&
                                string.Equals(b.ActionValue, "VOLUME_SLIDER_PC", StringComparison.OrdinalIgnoreCase)),
                            show_spotify_volume_dock = p.ShowSpotifyVolumeDock || _allButtons.Any(b =>
                                b.ProfileId == p.Id &&
                                b.ActionType == "MEDIA_CONTROL" &&
                                string.Equals(b.ActionValue, "VOLUME_SLIDER_SPOTIFY", StringComparison.OrdinalIgnoreCase)),
                            show_voicemeeter_volume_dock = p.ShowVoicemeeterVolumeDock,
                            voicemeeter_dock_target = NormalizeVoicemeeterDockTarget(p.VoicemeeterDockTarget),
                            pinned_row_enabled = p.PinnedRowEnabled,
                            auto_return_seconds = p.AutoReturnSeconds,
                            auto_return_profile_id = p.AutoReturnProfileId,
                            custom_volume_bars = p.CustomVolumeBars.Select(bar => new
                            {
                                id = bar.Id,
                                kind = bar.Kind,
                                target = bar.Target,
                                label = bar.Label,
                                color = bar.Color
                            }).ToList()
                        }),
                        buttons = _allButtons.Select(b => new
                        {
                            id = b.Id,
                            profile_id = b.ProfileId,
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
                            col_span = Math.Max(1, b.ColSpan),
                            row_span = Math.Max(1, b.RowSpan),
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
                        })
                    }
                }
            };

            await _webSocketService.SendMessageAsync(syncPayload);
            ClearAllUnsavedFlags();
        }

        [RelayCommand]
        public async Task RefreshClientList()
        {
            StatusMessage = "🔄 Actualizando lista de dispositivos conectados...";
            bool sent = await _webSocketService.SendMessageAsync(new { type = "get_client_list" });
            if (!sent)
            {
                StatusMessage = "⚠️ Servidor local aún iniciando o desconectado. Reintentando...";
            }
        }

        private async Task RequestClientListAsync()
        {
            try
            {
                await _webSocketService.SendMessageAsync(new { type = "get_client_list" });
            }
            catch (Exception ex)
            {
                Debug.WriteLine($"Error requesting client list: {ex.Message}");
            }
        }

        private void HandleWebSocketMessage(string json)
        {
            try
            {
                var env = JObject.Parse(json);
                var type = env["type"]?.ToString();

                if (HandleProV3WebSocketMessage(type, env)) return;

                if (type == "client_list")
                {
                    var payload = env["payload"] as JArray;
                    if (payload != null)
                    {
                        Application.Current?.Dispatcher?.Invoke(() =>
                        {
                            var onlineUuids = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

                            foreach (var item in payload)
                            {
                                var uuid = item["uuid"]?.ToString();
                                var name = item["display_name"]?.ToString() ?? "Dispositivo Android";
                                var status = item["status"]?.ToString() ?? "Offline";

                                if (string.IsNullOrWhiteSpace(uuid)) continue;
                                if (!string.Equals(status, "Online", StringComparison.OrdinalIgnoreCase)) continue;

                                onlineUuids.Add(uuid);

                                var existing = ConnectedClients.FirstOrDefault(c =>
                                    string.Equals(c.Uuid, uuid, StringComparison.OrdinalIgnoreCase));
                                if (existing != null)
                                {
                                    existing.DisplayName = name;
                                    existing.Status = "Online";
                                }
                                else
                                {
                                    ConnectedClients.Add(new ClientDeviceItem(uuid, name, "Online"));
                                }
                            }

                            // Eliminar del selector cualquier dispositivo que se haya desconectado
                            for (int i = ConnectedClients.Count - 1; i >= 0; i--)
                            {
                                if (!onlineUuids.Contains(ConnectedClients[i].Uuid))
                                {
                                    ConnectedClients.RemoveAt(i);
                                }
                            }

                            OnPropertyChanged(nameof(HasConnectedClients));

                            if (SelectedClient == null || !ConnectedClients.Contains(SelectedClient))
                            {
                                SelectedClient = ConnectedClients.FirstOrDefault();
                            }
                        });
                    }
                }
                else if (type == "tiktok_state")
                {
                    var payload = env["payload"] as JObject;
                    if (payload != null)
                    {
                        Application.Current?.Dispatcher?.Invoke(() =>
                        {
                            IsTikTokScanning = false;
                            bool connected = payload["connected"]?.Value<bool>() ?? false;
                            bool running = payload["running"]?.Value<bool>() ?? false;
                            string? activeScene = payload["active_scene"]?.ToString();
                            string? errorMsg = payload["error"]?.ToString();
                            int streamStatus = payload["stream_status"]?.Value<int>() ?? 0;
                            bool recording = payload["recording"]?.Value<bool>() ?? false;
                            bool micMuted = payload["mic_muted"]?.Value<bool>() ?? false;
                            bool audioMuted = payload["audio_muted"]?.Value<bool>() ?? false;
                            string? currentSound = payload["current_sound"]?.ToString();
                            string? playingVibe = payload["playing_vibe"]?.ToString();
                            bool viewerWishesOngoing = payload["viewer_wishes_ongoing"]?.Value<bool>() ?? false;

                            IsTikTokConnected = connected;
                            UpdateTikTokLiveTallySnapshot(payload);
                            TikTokScenes.Clear();
                            TikTokSources.Clear();
                            TikTokMicChannels.Clear();
                            TikTokAudioChannels.Clear();
                            TikTokSoundEffects.Clear();
                            TikTokVibes.Clear();
                            TikTokVoteTypes.Clear();
                            TikTokCameraEffects.Clear();
                            TikTokAudioFilters.Clear();

                            if (connected)
                            {
                                var scenesArr = payload["scenes"] as JArray;
                                if (scenesArr != null)
                                {
                                    foreach (var sObj in scenesArr)
                                    {
                                        var sceneName = sObj["name"]?.ToString() ?? string.Empty;
                                        if (string.IsNullOrWhiteSpace(sceneName)) continue;

                                        bool isActive = string.Equals(sceneName, activeScene, StringComparison.OrdinalIgnoreCase);
                                        TikTokScenes.Add(new ObsPresetItem
                                        {
                                            Title = sceneName,
                                            Subtitle = isActive ? "Escena activa en TikTok LIVE" : "Cambiar escena TikTok",
                                            ActionValue = $"SCENE:{sceneName}",
                                            IconEmoji = isActive ? "🔴" : "🎬",
                                            AccentColor = "#FE2C55",
                                            ButtonLabel = sceneName,
                                            ButtonIconName = "layers",
                                            ButtonBgColor = "#FE2C55"
                                        });

                                        var sourcesArr = sObj["sources"] as JArray;
                                        if (sourcesArr != null)
                                        {
                                            foreach (var srcObj in sourcesArr)
                                            {
                                                var label = srcObj["label"]?.ToString() ?? string.Empty;
                                                var value = srcObj["value"]?.ToString() ?? string.Empty;
                                                bool visible = srcObj["visible"]?.Value<bool>() ?? true;
                                                if (string.IsNullOrWhiteSpace(label) || string.IsNullOrWhiteSpace(value)) continue;

                                                TikTokSources.Add(new ObsPresetItem
                                                {
                                                    Title = label,
                                                    Subtitle = $"Escena: {sceneName} • {(visible ? "Visible" : "Oculta")}",
                                                    ActionValue = $"SOURCE_TOGGLE:{sceneName}|{value}|{label}",
                                                    IconEmoji = visible ? "👁️" : "🙈",
                                                    AccentColor = "#25F4EE",
                                                    ButtonLabel = label,
                                                    ButtonIconName = "eye",
                                                    ButtonBgColor = "#1F2937"
                                                });
                                            }
                                        }
                                    }
                                }

                                // Micrófonos detectados en TikTok LIVE Studio
                                if (payload["mic_list"] is JArray micArr)
                                {
                                    foreach (var mObj in micArr)
                                    {
                                        var id = mObj["id"]?.ToString() ?? string.Empty;
                                        var name = mObj["name"]?.ToString() ?? string.Empty;
                                        if (string.IsNullOrWhiteSpace(id) || string.IsNullOrWhiteSpace(name)) continue;
                                        int vol = mObj["volume"]?.Value<int>() ?? 0;
                                        bool muted = mObj["muted"]?.Value<bool>() ?? false;

                                        TikTokMicChannels.Add(new ObsPresetItem
                                        {
                                            Title = name,
                                            Subtitle = $"Mic • {vol}%{(muted ? " • Silenciado" : "")}",
                                            ActionValue = $"MIC_MUTE:{id}|{name}",
                                            IconEmoji = muted ? "🔇" : "🎙️",
                                            AccentColor = "#EF4444",
                                            ButtonLabel = name,
                                            ButtonIconName = "mic_off",
                                            ButtonBgColor = "#DC2626"
                                        });
                                    }
                                }

                                // Canales de audio detectados en TikTok LIVE Studio
                                if (payload["audio_list"] is JArray audioArr)
                                {
                                    foreach (var aObj in audioArr)
                                    {
                                        var id = aObj["id"]?.ToString() ?? string.Empty;
                                        var name = aObj["name"]?.ToString() ?? string.Empty;
                                        if (string.IsNullOrWhiteSpace(id) || string.IsNullOrWhiteSpace(name)) continue;
                                        int vol = aObj["volume"]?.Value<int>() ?? 0;
                                        bool muted = aObj["muted"]?.Value<bool>() ?? false;

                                        TikTokAudioChannels.Add(new ObsPresetItem
                                        {
                                            Title = name,
                                            Subtitle = $"Audio • {vol}%{(muted ? " • Silenciado" : "")}",
                                            ActionValue = $"AUDIO_MUTE:{id}|{name}",
                                            IconEmoji = muted ? "🔇" : "🔊",
                                            AccentColor = "#F97316",
                                            ButtonLabel = name,
                                            ButtonIconName = "mute",
                                            ButtonBgColor = "#EA580C"
                                        });
                                    }
                                }

                                // Soundboard nativo (sound_effects)
                                if (payload["sound_effects"] is JArray sfxArr)
                                {
                                    foreach (var sToken in sfxArr)
                                    {
                                        var soundName = sToken?.ToString()?.Trim() ?? string.Empty;
                                        if (string.IsNullOrWhiteSpace(soundName)) continue;
                                        bool isPlaying = string.Equals(soundName, currentSound, StringComparison.OrdinalIgnoreCase);

                                        TikTokSoundEffects.Add(new ObsPresetItem
                                        {
                                            Title = soundName,
                                            Subtitle = isPlaying ? "Reproduciendo ahora" : "Soundboard nativo TikTok",
                                            ActionValue = $"SOUND_EFFECT:{soundName}",
                                            IconEmoji = "🎵",
                                            AccentColor = "#EAB308",
                                            ButtonLabel = soundName,
                                            ButtonIconName = "soundboard",
                                            ButtonBgColor = "#CA8A04"
                                        });
                                    }
                                }

                                // Vibes nativos (vibes)
                                if (payload["vibes"] is JArray vibesArr)
                                {
                                    foreach (var vObj in vibesArr)
                                    {
                                        var id = vObj["id"]?.ToString() ?? string.Empty;
                                        var name = vObj["name"]?.ToString() ?? string.Empty;
                                        if (string.IsNullOrWhiteSpace(id) || string.IsNullOrWhiteSpace(name)) continue;
                                        bool isActive = string.Equals(id, playingVibe, StringComparison.OrdinalIgnoreCase);

                                        TikTokVibes.Add(new ObsPresetItem
                                        {
                                            Title = name,
                                            Subtitle = isActive ? "Vibe activo" : "Vibe / Ambiente LIVE",
                                            ActionValue = $"VIBE:{id}|{name}",
                                            IconEmoji = "✨",
                                            AccentColor = "#A855F7",
                                            ButtonLabel = name,
                                            ButtonIconName = "audio_pc",
                                            ButtonBgColor = "#7E22CE"
                                        });
                                    }
                                }

                                // Tipos de encuesta (vote_types)
                                if (payload["vote_types"] is JArray voteArr)
                                {
                                    foreach (var vToken in voteArr)
                                    {
                                        var voteType = vToken?.ToString()?.Trim() ?? string.Empty;
                                        if (string.IsNullOrWhiteSpace(voteType)) continue;

                                        TikTokVoteTypes.Add(new ObsPresetItem
                                        {
                                            Title = voteType,
                                            Subtitle = "Encuesta en directo TikTok",
                                            ActionValue = $"VOTE:{voteType}",
                                            IconEmoji = "📊",
                                            AccentColor = "#22C55E",
                                            ButtonLabel = voteType,
                                            ButtonIconName = "chart",
                                            ButtonBgColor = "#15803D"
                                        });
                                    }
                                }

                                // Efectos de cámara (camera_sources x camera_effect_categories)
                                var camSources = payload["camera_sources"] as JArray;
                                var camCategories = payload["camera_effect_categories"] as JArray;
                                if (camSources != null && camCategories != null && camSources.Count > 0)
                                {
                                    int camItemLimit = 60;
                                    foreach (var camObj in camSources)
                                    {
                                        if (TikTokCameraEffects.Count >= camItemLimit) break;
                                        var camVal = camObj["value"]?.ToString() ?? string.Empty;
                                        var camLabel = camObj["label"]?.ToString() ?? camVal;
                                        var activeEffectId = camObj["active_effect_id"]?.ToString() ?? string.Empty;
                                        if (string.IsNullOrWhiteSpace(camVal)) continue;

                                        foreach (var catObj in camCategories)
                                        {
                                            if (TikTokCameraEffects.Count >= camItemLimit) break;
                                            var catKey = catObj["key"]?.ToString() ?? string.Empty;
                                            var catName = catObj["name"]?.ToString() ?? catKey;
                                            if (string.IsNullOrWhiteSpace(catKey)) continue;

                                            if (catObj["effects"] is JArray effArr)
                                            {
                                                foreach (var effObj in effArr)
                                                {
                                                    if (TikTokCameraEffects.Count >= camItemLimit) break;
                                                    var effVal = effObj["value"]?.ToString() ?? string.Empty;
                                                    var effLabel = effObj["label"]?.ToString() ?? effVal;
                                                    if (string.IsNullOrWhiteSpace(effVal)) continue;
                                                    bool isActive = !string.IsNullOrWhiteSpace(activeEffectId) &&
                                                                    string.Equals(activeEffectId, effVal, StringComparison.OrdinalIgnoreCase);

                                                    TikTokCameraEffects.Add(new ObsPresetItem
                                                    {
                                                        Title = effLabel,
                                                        Subtitle = camSources.Count > 1
                                                            ? $"{camLabel} • {catName}{(isActive ? " • Activo" : "")}"
                                                            : $"{catName}{(isActive ? " • Activo" : "")}",
                                                        ActionValue = $"CAMERA_EFFECT:{camVal}|{catKey}|{effVal}|{effLabel}",
                                                        IconEmoji = isActive ? "🌟" : "✨",
                                                        AccentColor = "#EC4899",
                                                        ButtonLabel = effLabel,
                                                        ButtonIconName = "sparkles",
                                                        ButtonBgColor = "#BE185D"
                                                    });
                                                }
                                            }
                                        }
                                    }
                                }

                                // Filtros de audio (Plantillas / EQ / Reverberación)
                                if (payload["audio_filters"] is JObject filtersObj)
                                {
                                    var devicesArr = filtersObj["devices"] as JArray;
                                    var categoriesArr = filtersObj["categories"] as JArray;
                                    var activeByDev = filtersObj["active_by_device"] as JObject;
                                    if (devicesArr != null && categoriesArr != null)
                                    {
                                        int filterItemLimit = 60;
                                        foreach (var devObj in devicesArr)
                                        {
                                            if (TikTokAudioFilters.Count >= filterItemLimit) break;
                                            var devVal = devObj["value"]?.ToString() ?? string.Empty;
                                            var devLabel = devObj["label"]?.ToString() ?? devVal;
                                            if (string.IsNullOrWhiteSpace(devVal)) continue;
                                            var devActiveMap = activeByDev?[devVal] as JObject;

                                            foreach (var catObj in categoriesArr)
                                            {
                                                if (TikTokAudioFilters.Count >= filterItemLimit) break;
                                                var filterType = catObj["filter_type"]?.ToString() ?? string.Empty;
                                                if (string.IsNullOrWhiteSpace(filterType)) continue;
                                                var activePreset = devActiveMap?[filterType]?.ToString();

                                                if (catObj["presets"] is JArray presetsArr)
                                                {
                                                    foreach (var pToken in presetsArr)
                                                    {
                                                        if (TikTokAudioFilters.Count >= filterItemLimit) break;
                                                        var preset = pToken?.ToString()?.Trim() ?? string.Empty;
                                                        if (string.IsNullOrWhiteSpace(preset)) continue;
                                                        bool isActive = string.Equals(preset, activePreset, StringComparison.OrdinalIgnoreCase);

                                                        TikTokAudioFilters.Add(new ObsPresetItem
                                                        {
                                                            Title = preset,
                                                            Subtitle = devicesArr.Count > 1
                                                                ? $"{devLabel} • {filterType}{(isActive ? " • Activo" : "")}"
                                                                : $"{filterType}{(isActive ? " • Activo" : "")}",
                                                            ActionValue = $"AUDIO_FILTER:{devVal}|{filterType}|{preset}",
                                                            IconEmoji = isActive ? "🎛️" : "🎚️",
                                                            AccentColor = "#0EA5E9",
                                                            ButtonLabel = preset,
                                                            ButtonIconName = "sliders",
                                                            ButtonBgColor = "#0369A1"
                                                        });
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                string liveLabel = streamStatus switch
                                {
                                    2 => "EN VIVO",
                                    1 => "PAUSADO",
                                    _ => "Offline"
                                };
                                int mixerCount = TikTokMicChannels.Count + TikTokAudioChannels.Count;
                                int extraCount = TikTokSoundEffects.Count + TikTokVibes.Count + TikTokCameraEffects.Count + TikTokAudioFilters.Count;
                                TikTokScanStatus =
                                    $"✓ Conectado ({liveLabel}{(recording ? " • REC" : "")}{(micMuted ? " • Mic Mute" : "")}{(audioMuted ? " • Audio Mute" : "")}{(viewerWishesOngoing ? " • Deseos" : "")}) — {TikTokScenes.Count} escenas, {TikTokSources.Count} fuentes, {mixerCount} canales, {extraCount} FX";
                                StatusMessage = $"TikTok LIVE Studio: {TikTokScanStatus}";
                            }
                            else
                            {
                                TikTokScanStatus = !string.IsNullOrWhiteSpace(errorMsg)
                                    ? errorMsg
                                    : (running
                                        ? "TikTok LIVE Studio detectado, pero no respondió el canal Stream Deck."
                                        : "TikTok LIVE Studio no está abierto. Ábrelo y vuelve a escanear.");
                            }

                            OnPropertyChanged(nameof(HasTikTokScenes));
                            OnPropertyChanged(nameof(HasTikTokSources));
                            OnPropertyChanged(nameof(HasTikTokMicChannels));
                            OnPropertyChanged(nameof(HasTikTokAudioChannels));
                            OnPropertyChanged(nameof(HasTikTokSoundEffects));
                            OnPropertyChanged(nameof(HasTikTokVibes));
                            OnPropertyChanged(nameof(HasTikTokVoteTypes));
                            OnPropertyChanged(nameof(HasTikTokCameraEffects));
                            OnPropertyChanged(nameof(HasTikTokAudioFilters));
                            SyncProActionPickersFromSelectedButton();
                        });
                    }
                }
                else if (type == "voicemeeter_state")
                {
                    var payload = env["payload"] as JObject;
                    if (payload != null && (payload["connected"]?.Value<bool>() ?? false))
                    {
                        Application.Current?.Dispatcher?.Invoke(() =>
                        {
                            var stripsArr = payload["strips"] as JArray;
                            if (stripsArr != null)
                            {
                                foreach (var sObj in stripsArr)
                                {
                                    int idx = sObj["index"]?.Value<int>() ?? -1;
                                    double gainDb = sObj["gain_db"]?.Value<double>() ?? 0.0;
                                    bool mute = sObj["mute"]?.Value<bool>() ?? false;
                                    int pct = Math.Clamp((int)Math.Round((gainDb + 60.0) / 60.0 * 100.0), 0, 100);
                                    if (idx >= 0)
                                    {
                                        string key = $"STRIP{idx}";
                                        _vmTargetLevels[key] = pct;
                                        _vmTargetMutes[key] = mute;
                                    }
                                }
                            }

                            var busesArr = payload["buses"] as JArray;
                            if (busesArr != null)
                            {
                                foreach (var bObj in busesArr)
                                {
                                    int idx = bObj["index"]?.Value<int>() ?? -1;
                                    double gainDb = bObj["gain_db"]?.Value<double>() ?? 0.0;
                                    bool mute = bObj["mute"]?.Value<bool>() ?? false;
                                    int pct = Math.Clamp((int)Math.Round((gainDb + 60.0) / 60.0 * 100.0), 0, 100);
                                    string? key = idx switch
                                    {
                                        0 => "BUSA1",
                                        1 => "BUSA2",
                                        2 => "BUSA3",
                                        3 => "BUSB1",
                                        4 => "BUSB2",
                                        _ => null
                                    };
                                    if (key != null)
                                    {
                                        _vmTargetLevels[key] = pct;
                                        _vmTargetMutes[key] = mute;
                                    }
                                }
                            }

                            var activeTarget = NormalizeVoicemeeterDockTarget(VoicemeeterDockTarget);
                            if ((DateTime.UtcNow - _lastVmSliderSendUtc).TotalMilliseconds > 400)
                            {
                                _isRefreshingVolumeSliders = true;
                                try
                                {
                                    if (_vmTargetLevels.TryGetValue(activeTarget, out int livePct))
                                        VoicemeeterVolumeLevel = livePct;
                                    if (_vmTargetMutes.TryGetValue(activeTarget, out bool liveMute))
                                        IsVoicemeeterTargetMuted = liveMute;
                                }
                                finally
                                {
                                    _isRefreshingVolumeSliders = false;
                                }
                            }
                        });
                    }
                }
                else if (type == "set_active_profile")
                {
                    var msgUuid = env["uuid"]?.ToString();
                    if (msgUuid != SelectedClientUuid) return;
                    var profileId = env["payload"]?["active_profile_id"]?.ToString();
                    if (!string.IsNullOrWhiteSpace(profileId))
                    {
                        Application.Current?.Dispatcher?.Invoke(() =>
                        {
                            var match = Profiles.FirstOrDefault(p => p.Id == profileId);
                            if (match != null && SelectedProfile?.Id != match.Id)
                            {
                                SelectedProfile = match;
                            }
                        });
                    }
                }
                else if (type == "dial_state_update")
                {
                    var payload = env["payload"] as JObject;
                    if (payload != null)
                    {
                        var buttonId = payload["button_id"]?.ToString();
                        var valToken = payload["value"];
                        if (!string.IsNullOrWhiteSpace(buttonId) && valToken != null)
                        {
                            var nextVal = valToken.Value<int>();
                            Application.Current?.Dispatcher?.Invoke(() =>
                            {
                                var match = _allButtons.FirstOrDefault(b => b.Id == buttonId);
                                if (match != null)
                                {
                                    var maxV = match.DialMax > match.DialMin ? match.DialMax : match.DialMin + 100;
                                    match.DialValue = Math.Clamp(nextVal, match.DialMin, maxV);
                                }
                            });
                        }
                    }
                }
                else if (type == "db_sync" || type == "register_ack")
                {
                    var msgUuid = env["uuid"]?.ToString();
                    if (msgUuid != SelectedClientUuid) return;

                    var payload = env["payload"] as JObject;
                    if (payload != null)
                    {
                        Application.Current?.Dispatcher?.Invoke(() =>
                        {
                            // Caso 1: Actualización de Workspace completo
                            if (payload.ContainsKey("workspace") || type == "register_ack")
                            {
                                var ws = payload["workspace"] ?? payload;
                                var incomingVersion = ws["version"]?.Value<long?>();
                                if (incomingVersion.HasValue && incomingVersion.Value > _workspaceVersion)
                                {
                                    _workspaceVersion = incomingVersion.Value;
                                }

                                // Cargar Perfiles (con sus filas y columnas propias)
                                var wsRows = Math.Clamp(ws["grid_rows"]?.Value<int>() ?? 4, 1, 8);
                                var wsCols = Math.Clamp(ws["grid_cols"]?.Value<int>() ?? 5, 1, 8);
                                var profilesJson = ws["profiles"] as JArray;
                                if (profilesJson != null)
                                {
                                    Profiles.Clear();
                                    foreach (var pJson in profilesJson)
                                    {
                                        var pRows = Math.Clamp(pJson["grid_rows"]?.Value<int>() ?? wsRows, 1, 8);
                                        var pCols = Math.Clamp(pJson["grid_cols"]?.Value<int>() ?? wsCols, 1, 8);
                                        var p = new ProfileModel(pJson["id"]?.ToString() ?? "", pJson["name"]?.ToString() ?? "")
                                        {
                                            AutoSwitchProcess = pJson["auto_switch_process"]?.ToString(),
                                            IsDefault = pJson["is_default"]?.Value<bool>() ?? false,
                                            IconName = pJson["icon_name"]?.ToString() ?? "home",
                                            BackgroundColor = pJson["background_color"]?.ToString() ?? "#1E1E2E",
                                            GridRows = pRows,
                                            GridCols = pCols,
                                            ShowPcVolumeDock = pJson["show_pc_volume_dock"]?.Value<bool>() ?? false,
                                            ShowSpotifyVolumeDock = pJson["show_spotify_volume_dock"]?.Value<bool>() ?? false,
                                            ShowVoicemeeterVolumeDock = pJson["show_voicemeeter_volume_dock"]?.Value<bool>() ?? false,
                                            VoicemeeterDockTarget = NormalizeVoicemeeterDockTarget(pJson["voicemeeter_dock_target"]?.ToString()),
                                            PinnedRowEnabled = pJson["pinned_row_enabled"]?.Value<bool>() ?? false,
                                            AutoReturnSeconds = pJson["auto_return_seconds"]?.Value<int>() ?? 0,
                                            AutoReturnProfileId = pJson["auto_return_profile_id"]?.ToString()
                                        };
                                        if (pJson["auto_switch_button_ids"] is JArray autoBtnIdsArr)
                                        {
                                            foreach (var idToken in autoBtnIdsArr)
                                            {
                                                var btnId = idToken?.ToString()?.Trim();
                                                if (!string.IsNullOrWhiteSpace(btnId) && !p.AutoSwitchButtonIds.Contains(btnId))
                                                {
                                                    p.AutoSwitchButtonIds.Add(btnId);
                                                }
                                            }
                                        }
                                        if (pJson["custom_volume_bars"] is JArray customBarsArr)
                                        {
                                            foreach (var bObj in customBarsArr.OfType<JObject>())
                                            {
                                                var barTarget = bObj["target"]?.ToString() ?? string.Empty;
                                                if (string.IsNullOrWhiteSpace(barTarget)) continue;
                                                p.CustomVolumeBars.Add(new CustomVolumeBarModel
                                                {
                                                    Id = bObj["id"]?.ToString() ?? ("bar-" + Guid.NewGuid().ToString("N")[..8]),
                                                    Kind = bObj["kind"]?.ToString() ?? "output",
                                                    Target = barTarget,
                                                    Label = bObj["label"]?.ToString() ?? barTarget,
                                                    Color = bObj["color"]?.ToString() ?? "#3B82F6"
                                                });
                                            }
                                        }
                                        Profiles.Add(p);
                                    }
                                }

                                // Determinar Perfil Activo
                                ActiveProfileId = ws["active_profile_id"]?.ToString() ?? string.Empty;
                                SelectedProfile = Profiles.FirstOrDefault(p => p.Id == ActiveProfileId) ?? Profiles.FirstOrDefault();
                                EditingProfileName = SelectedProfile?.Name ?? string.Empty;
                                EditingProfileRows = SelectedProfile?.SafeGridRows ?? 4;
                                EditingProfileCols = SelectedProfile?.SafeGridCols ?? 5;

                                // Cargar Todos los Botones (garantizando las celdas de cada perfil según GridRows × GridCols)
                                var buttonsJson = ws["buttons"] as JArray;
                                _allButtons.Clear();
                                var incomingButtons = new List<ButtonModel>();
                                bool anyIconUpgraded = false;
                                if (buttonsJson != null)
                                {
                                    foreach (var btnJson in buttonsJson)
                                    {
                                        var previousIcon = btnJson["icon_name"]?.ToString() ?? "none";
                                        var btn = new ButtonModel(btnJson["position"]?.Value<int>() ?? 0, btnJson["label"]?.ToString() ?? "")
                                        {
                                            Id = btnJson["id"]?.ToString() ?? "",
                                            ProfileId = btnJson["profile_id"]?.ToString() ?? "",
                                            ActionType = btnJson["action_type"]?.ToString() ?? "NONE",
                                            ActionValue = btnJson["action_value"]?.ToString() ?? "",
                                            BackgroundColor = btnJson["background_color"]?.ToString() ?? "#1E1E2E",
                                            IconName = previousIcon,
                                            RequireConfirmation = btnJson["require_confirmation"]?.Value<bool>() ?? false,
                                            IsPushToTalk = btnJson["is_push_to_talk"]?.Value<bool>() ?? false,
                                            LongPressActionType = btnJson["long_press_action_type"]?.ToString(),
                                            LongPressActionValue = btnJson["long_press_action_value"]?.ToString(),
                                            DoubleTapActionType = btnJson["double_tap_action_type"]?.ToString(),
                                            DoubleTapActionValue = btnJson["double_tap_action_value"]?.ToString(),
                                            ToggleStateEnabled = btnJson["toggle_state_enabled"]?.Value<bool>() ?? false,
                                            ToggleLabel = btnJson["toggle_label"]?.ToString(),
                                            ToggleColor = btnJson["toggle_color"]?.ToString(),
                                            ToggleIcon = btnJson["toggle_icon"]?.ToString(),
                                            ToggleActionValue = btnJson["toggle_action_value"]?.ToString(),
                                            ColSpan = Math.Max(1, btnJson["col_span"]?.Value<int>() ?? 1),
                                            RowSpan = Math.Max(1, btnJson["row_span"]?.Value<int>() ?? 1),
                                            LiveWidget = btnJson["live_widget"]?.ToString(),
                                            FolderAutoReturnSec = btnJson["folder_auto_return_sec"]?.Value<int>() ?? 0,
                                            WidgetKind = btnJson["widget_kind"]?.ToString() ?? "button",
                                            DialMin = btnJson["dial_min"]?.Value<int>() ?? 0,
                                            DialMax = btnJson["dial_max"]?.Value<int>() ?? 100,
                                            DialStep = Math.Max(1, btnJson["dial_step"]?.Value<int>() ?? 5),
                                            DialValue = btnJson["dial_value"]?.Value<int>() ?? 50,
                                            DialUnit = btnJson["dial_unit"]?.ToString() ?? "%",
                                            DialTarget = btnJson["dial_target"]?.ToString() ?? string.Empty,
                                            DialPressActionType = btnJson["dial_press_action_type"]?.ToString(),
                                            DialPressActionValue = btnJson["dial_press_action_value"]?.ToString()
                                        };
                                        if (btnJson["macro_steps"] is JArray stepsArr)
                                        {
                                            foreach (var st in stepsArr)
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
                                        if (btn.IconName != previousIcon)
                                        {
                                            anyIconUpgraded = true;
                                        }
                                        incomingButtons.Add(btn);
                                    }
                                }

                                foreach (var prof in Profiles)
                                {
                                    int profSlots = prof.TotalSlots;
                                    for (int pos = 0; pos < profSlots; pos++)
                                    {
                                        var match = incomingButtons.FirstOrDefault(b => b.ProfileId == prof.Id && b.Position == pos);
                                        if (match != null)
                                        {
                                            _allButtons.Add(match);
                                        }
                                        else
                                        {
                                            _allButtons.Add(new ButtonModel(pos, "")
                                            {
                                                Id = $"btn-{prof.Id}-{pos}",
                                                ProfileId = prof.Id,
                                                ActionType = "NONE",
                                                ActionValue = "",
                                                BackgroundColor = "#1E1E2E",
                                                IconName = "none"
                                            });
                                        }
                                    }
                                }
                                NotifyActiveGridDimensionsChanged();
                                UpdateVisibleButtons();
                                ClearAllUnsavedFlags();
                                if (anyIconUpgraded)
                                {
                                    _ = SyncFullWorkspace();
                                }
                            }
                            // Caso 2: Actualización o eliminación de un solo botón
                            else if (payload.ContainsKey("button"))
                            {
                                var btnJson = payload["button"];
                                if (btnJson != null)
                                {
                                    var action = payload["action"]?.ToString();
                                    var pos = btnJson["position"]?.Value<int>() ?? -1;
                                    var profId = btnJson["profile_id"]?.ToString();

                                    var existing = _allButtons.FirstOrDefault(b => b.Position == pos && b.ProfileId == profId);
                                    if (existing != null)
                                    {
                                        existing.Label = btnJson["label"]?.ToString() ?? "";
                                        existing.ActionType = btnJson["action_type"]?.ToString() ?? "NONE";
                                        existing.ActionValue = btnJson["action_value"]?.ToString() ?? "";
                                        existing.BackgroundColor = btnJson["background_color"]?.ToString() ?? "#1E1E2E";
                                        existing.IconName = btnJson["icon_name"]?.ToString() ?? "none";
                                        existing.RequireConfirmation = btnJson["require_confirmation"]?.Value<bool>() ?? false;
                                        existing.IsPushToTalk = btnJson["is_push_to_talk"]?.Value<bool>() ?? false;
                                        existing.LongPressActionType = btnJson["long_press_action_type"]?.ToString();
                                        existing.LongPressActionValue = btnJson["long_press_action_value"]?.ToString();
                                        existing.DoubleTapActionType = btnJson["double_tap_action_type"]?.ToString();
                                        existing.DoubleTapActionValue = btnJson["double_tap_action_value"]?.ToString();
                                        existing.ToggleStateEnabled = btnJson["toggle_state_enabled"]?.Value<bool>() ?? false;
                                        existing.ToggleLabel = btnJson["toggle_label"]?.ToString();
                                        existing.ToggleColor = btnJson["toggle_color"]?.ToString();
                                        existing.ToggleIcon = btnJson["toggle_icon"]?.ToString();
                                        existing.ToggleActionValue = btnJson["toggle_action_value"]?.ToString();
                                        existing.ColSpan = Math.Max(1, btnJson["col_span"]?.Value<int>() ?? 1);
                                        existing.RowSpan = Math.Max(1, btnJson["row_span"]?.Value<int>() ?? 1);
                                        existing.LiveWidget = btnJson["live_widget"]?.ToString();
                                        existing.FolderAutoReturnSec = btnJson["folder_auto_return_sec"]?.Value<int>() ?? 0;
                                        existing.WidgetKind = btnJson["widget_kind"]?.ToString() ?? "button";
                                        existing.DialMin = btnJson["dial_min"]?.Value<int>() ?? 0;
                                        existing.DialMax = btnJson["dial_max"]?.Value<int>() ?? 100;
                                        existing.DialStep = Math.Max(1, btnJson["dial_step"]?.Value<int>() ?? 5);
                                        existing.DialValue = btnJson["dial_value"]?.Value<int>() ?? 50;
                                        existing.DialUnit = btnJson["dial_unit"]?.ToString() ?? "%";
                                        existing.DialTarget = btnJson["dial_target"]?.ToString() ?? string.Empty;
                                        existing.DialPressActionType = btnJson["dial_press_action_type"]?.ToString();
                                        existing.DialPressActionValue = btnJson["dial_press_action_value"]?.ToString();
                                        existing.MacroSteps.Clear();
                                        if (btnJson["macro_steps"] is JArray singleSteps)
                                        {
                                            foreach (var st in singleSteps)
                                            {
                                                existing.MacroSteps.Add(new MacroStepModel
                                                {
                                                    ActionType = st["action_type"]?.ToString() ?? "KEYBOARD_HOTKEY",
                                                    ActionValue = st["action_value"]?.ToString() ?? "",
                                                    DelayMs = st["delay_ms"]?.Value<int>() ?? 150
                                                });
                                            }
                                        }

                                        if (action == "delete_button" || (existing.ActionType == "NONE" && existing.IconName == "none" && string.IsNullOrWhiteSpace(existing.Label) && !existing.IsDialWidget && existing.ColSpan <= 1 && existing.RowSpan <= 1))
                                        {
                                            existing.IconImage = null;
                                            existing.RequireConfirmation = false;
                                            existing.IsPushToTalk = false;
                                            existing.LongPressActionType = null;
                                            existing.LongPressActionValue = null;
                                            existing.DoubleTapActionType = null;
                                            existing.DoubleTapActionValue = null;
                                            existing.ToggleStateEnabled = false;
                                            existing.ToggleLabel = null;
                                            existing.ToggleColor = null;
                                            existing.ColSpan = 1;
                                            existing.RowSpan = 1;
                                            existing.WidgetKind = "button";
                                            existing.DialMin = 0;
                                            existing.DialMax = 100;
                                            existing.DialStep = 5;
                                            existing.DialValue = 50;
                                            existing.DialUnit = "%";
                                            existing.DialTarget = string.Empty;
                                            existing.DialPressActionType = null;
                                            existing.DialPressActionValue = null;
                                            existing.MacroSteps.Clear();
                                        }
                                        else
                                        {
                                            existing.TryExtractIcon(existing.ActionValue);
                                        }
                                    }

                                    if (profId == ActiveProfileId)
                                    {
                                        UpdateVisibleButtons();
                                        SyncProActionPickersFromSelectedButton();
                                    }
                                    else
                                    {
                                        RefreshAutoSwitchButtonBindings();
                                    }
                                }
                            }
                        });
                    }
                }
            }
            catch (Exception ex)
            {
                Debug.WriteLine($"Error parsing WebSocket message in ViewModel: {ex.Message}");
            }
        }
    }
}
