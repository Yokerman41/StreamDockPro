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
            _autoSwitchTimer.Tick += async (_, _) => await CheckForegroundAppForAutoProfileAsync();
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
            if (string.IsNullOrWhiteSpace(profileId)) return;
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
            _webSocketService.StartAutoReconnect();
            _ = RequestClientListAsync();
        }

        private void HandleWebSocketConnected()
        {
            _ = Task.Run(async () =>
            {
                await SyncObsConfigToServerAsync();
                await RequestClientListAsync();
                if (!string.IsNullOrWhiteSpace(SelectedClientUuid))
                {
                    await RequestWorkspaceAsync();
                }
            });
        }

        private async Task SyncFullWorkspace()
        {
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
                        grid_rows = 5,
                        grid_cols = 4,
                        profiles = Profiles.Select(p => new
                        {
                            id = p.Id,
                            name = p.Name,
                            auto_switch_process = p.AutoSwitchProcess,
                            is_default = p.IsDefault,
                            icon_name = p.IconName,
                            background_color = p.BackgroundColor,
                            show_pc_volume_dock = p.ShowPcVolumeDock,
                            show_spotify_volume_dock = p.ShowSpotifyVolumeDock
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

                if (type == "client_list")
                {
                    var payload = env["payload"] as JArray;
                    if (payload != null)
                    {
                        Application.Current?.Dispatcher?.Invoke(() =>
                        {
                            foreach (var item in payload)
                            {
                                var uuid = item["uuid"]?.ToString();
                                var name = item["display_name"]?.ToString() ?? "Android Client";
                                var status = item["status"]?.ToString() ?? "Online";

                                if (!string.IsNullOrEmpty(uuid))
                                {
                                    var existing = ConnectedClients.FirstOrDefault(c => c.Uuid == uuid);
                                    if (existing != null)
                                    {
                                        existing.DisplayName = name;
                                        existing.Status = status;
                                    }
                                    else
                                    {
                                        var newClient = new ClientDeviceItem(uuid, name, status);
                                        ConnectedClients.Add(newClient);
                                    }
                                }
                            }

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

                            IsTikTokConnected = connected;
                            TikTokScenes.Clear();
                            TikTokSources.Clear();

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
                                            ButtonIconName = "tv",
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
                                                    ButtonIconName = "apps",
                                                    ButtonBgColor = "#1F2937"
                                                });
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
                                TikTokScanStatus =
                                    $"✓ Conectado ({liveLabel}{(recording ? " • REC" : "")}{(micMuted ? " • Mic Mute" : "")}{(audioMuted ? " • Audio Mute" : "")}) — {TikTokScenes.Count} escenas, {TikTokSources.Count} fuentes";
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

                                // Cargar Perfiles
                                var profilesJson = ws["profiles"] as JArray;
                                if (profilesJson != null)
                                {
                                    Profiles.Clear();
                                    foreach (var pJson in profilesJson)
                                    {
                                        var p = new ProfileModel(pJson["id"]?.ToString() ?? "", pJson["name"]?.ToString() ?? "")
                                        {
                                            AutoSwitchProcess = pJson["auto_switch_process"]?.ToString(),
                                            IsDefault = pJson["is_default"]?.Value<bool>() ?? false,
                                            IconName = pJson["icon_name"]?.ToString() ?? "home",
                                            BackgroundColor = pJson["background_color"]?.ToString() ?? "#1E1E2E",
                                            ShowPcVolumeDock = pJson["show_pc_volume_dock"]?.Value<bool>() ?? false,
                                            ShowSpotifyVolumeDock = pJson["show_spotify_volume_dock"]?.Value<bool>() ?? false
                                        };
                                        Profiles.Add(p);
                                    }
                                }

                                // Determinar Perfil Activo
                                ActiveProfileId = ws["active_profile_id"]?.ToString() ?? string.Empty;
                                SelectedProfile = Profiles.FirstOrDefault(p => p.Id == ActiveProfileId) ?? Profiles.FirstOrDefault();
                                EditingProfileName = SelectedProfile?.Name ?? string.Empty;

                                // Cargar Todos los Botones (garantizando las 20 celdas por perfil)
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
                                            LongPressActionValue = btnJson["long_press_action_value"]?.ToString()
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
                                    for (int pos = 0; pos < 20; pos++)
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
                                UpdateVisibleButtons();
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

                                        if (action == "delete_button" || (existing.ActionType == "NONE" && existing.IconName == "none"))
                                        {
                                            existing.IconImage = null;
                                            existing.RequireConfirmation = false;
                                            existing.IsPushToTalk = false;
                                            existing.LongPressActionType = null;
                                            existing.LongPressActionValue = null;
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
