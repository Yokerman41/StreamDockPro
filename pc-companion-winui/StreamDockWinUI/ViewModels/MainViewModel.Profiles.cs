using System;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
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

        partial void OnSpotifyVolumeLevelChanged(int value)
        {
            if (_isRefreshingVolumeSliders) return;
            var (ok, msg) = SpotifyController.SetSpotifyVolumeScalar(value / 100f);
            StatusMessage = ok ? $"🎚️ {msg}" : $"⚠️ {msg}";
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

            HasPcVolumeBarInProfile = hasPc;
            HasSpotifyVolumeBarInProfile = hasSpotify;
            OnPropertyChanged(nameof(HasAnyProfileVolumeBar));

            _isRefreshingVolumeSliders = true;
            try
            {
                if (hasPc)
                    PcVolumeLevel = SpotifyController.GetMasterVolumePercent();
                if (hasSpotify)
                    SpotifyVolumeLevel = SpotifyController.GetSpotifyVolumePercent();
            }
            finally
            {
                _isRefreshingVolumeSliders = false;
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
            btn.MacroSteps.Clear();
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

        partial void OnSelectedProfileChanged(ProfileModel? value)
        {
            if (value != null)
            {
                ActiveProfileId = value.Id;
                EditingProfileName = value.Name;
                EditingProfileAutoProcess = value.AutoSwitchProcess ?? string.Empty;
                UpdateVisibleButtons();
            }
            else
            {
                EditingProfileName = string.Empty;
                EditingProfileAutoProcess = string.Empty;
            }
        }

        private void UpdateVisibleButtons()
        {
            Application.Current?.Dispatcher?.Invoke(() =>
            {
                int? previousPosition = SelectedButton?.ProfileId == ActiveProfileId
                    ? SelectedButton?.Position
                    : null;

                GridButtons.Clear();
                var filtered = _allButtons
                    .Where(b => b.ProfileId == ActiveProfileId)
                    .OrderBy(b => b.Position);

                foreach (var btn in filtered)
                {
                    GridButtons.Add(btn);
                }

                RefreshProfileVolumeBarsState();

                if (GridButtons.Any())
                {
                    var toSelect = previousPosition.HasValue
                        ? GridButtons.FirstOrDefault(b => b.Position == previousPosition.Value) ?? GridButtons.First()
                        : GridButtons.First();
                    SelectButton(toSelect);
                }
            });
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
        public async Task CreateProfile()
        {
            var newId = $"prof-{Guid.NewGuid()}";
            var defaultName = $"Nueva Página {Profiles.Count + 1}";
            var newProfile = new ProfileModel(newId, defaultName)
            {
                IsDefault = Profiles.Count == 0,
                IconName = "apps",
                BackgroundColor = "#1E1E2E"
            };

            Application.Current?.Dispatcher?.Invoke(() =>
            {
                // Crear 20 botones vacíos para este nuevo perfil
                for (int i = 0; i < 20; i++)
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
            });

            StatusMessage = $"✓ Perfil '{defaultName}' creado. Puedes editar su nombre en el panel izquierdo.";
            // Sincronizar el workspace completo para incluir el nuevo perfil y sus botones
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

            var autoProc = string.IsNullOrWhiteSpace(EditingProfileAutoProcess)
                ? null
                : EditingProfileAutoProcess.Trim();

            SelectedProfile.Name = trimmed;
            SelectedProfile.AutoSwitchProcess = autoProc;
            EditingProfileName = trimmed;
            EditingProfileAutoProcess = autoProc ?? string.Empty;
            StatusMessage = autoProc != null
                ? $"✓ Perfil '{trimmed}' vinculado automáticamente a '{autoProc}'"
                : $"✓ Nombre del perfil actualizado a '{trimmed}'";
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
                _allButtons.RemoveAll(b => b.ProfileId == deletedId);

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
                        BackgroundColor = "#1E1E2E"
                    };

                    for (int i = 0; i < 20; i++)
                    {
                        _allButtons.Add(new ButtonModel(i, "")
                        {
                            Id = $"btn-{fallbackId}-{i}",
                            ProfileId = fallbackId,
                            ActionType = "NONE",
                            ActionValue = "",
                            BackgroundColor = "#1E1E2E",
                            IconName = "none"
                        });
                    }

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
