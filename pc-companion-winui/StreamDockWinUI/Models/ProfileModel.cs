using System;
using System.Collections.ObjectModel;
using System.Windows.Media;
using CommunityToolkit.Mvvm.ComponentModel;
using Newtonsoft.Json;

namespace StreamDockWinUI.Models
{
    public partial class CustomVolumeBarModel : ObservableObject
    {
        [ObservableProperty] private string _id = string.Empty;
        /// <summary>"output" | "input" | "virtual_cable" | "app" | "mic"</summary>
        [ObservableProperty] private string _kind = "output";
        /// <summary>MMDevice ID for output/input/virtual_cable, process name for app, DEFAULT_MIC for mic</summary>
        [ObservableProperty] private string _target = string.Empty;
        [ObservableProperty] private string _label = string.Empty;
        [ObservableProperty] private string _color = "#3B82F6";

        // Runtime live state (not persisted inside profile JSON)
        [property: JsonIgnore] [ObservableProperty] private int _volumePercent = 80;
        [property: JsonIgnore] [ObservableProperty] private bool _muted;
        [property: JsonIgnore] [ObservableProperty] private int _peakPercent;

        [JsonIgnore] public bool SuppressVolumeCallback { get; set; }
        [JsonIgnore] public Action<CustomVolumeBarModel, int>? VolumeChangedCallback { get; set; }

        [JsonIgnore]
        public string ShortLabel
        {
            get
            {
                var clean = (Label ?? string.Empty).Trim();
                if (clean.Length <= 8) return clean;
                return clean[..7] + "…";
            }
        }

        [JsonIgnore]
        public string KindBadge => Kind?.ToLowerInvariant() switch
        {
            "virtual_cable" => "🔌",
            "input" or "mic" => "🎙️",
            "app" => "🎛️",
            _ => "🔊"
        };

        [JsonIgnore]
        public SolidColorBrush AccentBrush
        {
            get
            {
                try
                {
                    var converted = (System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString(
                        string.IsNullOrWhiteSpace(Color) ? "#3B82F6" : Color);
                    var brush = new SolidColorBrush(converted);
                    brush.Freeze();
                    return brush;
                }
                catch
                {
                    var fallback = new SolidColorBrush(System.Windows.Media.Color.FromRgb(0x3B, 0x82, 0xF6));
                    fallback.Freeze();
                    return fallback;
                }
            }
        }

        partial void OnLabelChanged(string value) => OnPropertyChanged(nameof(ShortLabel));
        partial void OnKindChanged(string value) => OnPropertyChanged(nameof(KindBadge));
        partial void OnColorChanged(string value) => OnPropertyChanged(nameof(AccentBrush));

        partial void OnVolumePercentChanged(int value)
        {
            if (SuppressVolumeCallback) return;
            VolumeChangedCallback?.Invoke(this, Math.Clamp(value, 0, 100));
        }
    }

    public class AutoSwitchButtonOption
    {
        public string ButtonId { get; set; } = string.Empty;
        public string ProfileId { get; set; } = string.Empty;
        public string ProfileName { get; set; } = string.Empty;
        public string ButtonLabel { get; set; } = string.Empty;
        public string DisplayText => string.IsNullOrWhiteSpace(ProfileName)
            ? ButtonLabel
            : $"{ProfileName} › {ButtonLabel}";
    }

    public partial class ProfileModel : ObservableObject
    {
        [ObservableProperty]
        private string _id = string.Empty;

        [ObservableProperty]
        private string _name = string.Empty;

        [ObservableProperty]
        private string? _autoSwitchProcess;

        [ObservableProperty]
        private bool _isDefault;

        [ObservableProperty]
        private string _iconName = "home";

        [ObservableProperty]
        private string _backgroundColor = "#1E1E2E";

        [ObservableProperty]
        private int _gridRows = 4;

        [ObservableProperty]
        private int _gridCols = 5;

        [ObservableProperty]
        private bool _showPcVolumeDock;

        [ObservableProperty]
        private bool _showSpotifyVolumeDock;

        [ObservableProperty]
        private bool _showVoicemeeterVolumeDock;

        [ObservableProperty]
        private string _voicemeeterDockTarget = "STRIP0";

        [ObservableProperty]
        private bool _pinnedRowEnabled;

        [ObservableProperty]
        private int _autoReturnSeconds;

        [ObservableProperty]
        private string? _autoReturnProfileId;

        public ObservableCollection<string> AutoSwitchButtonIds { get; } = new();

        public ObservableCollection<CustomVolumeBarModel> CustomVolumeBars { get; } = new();

        public int SafeGridRows => Math.Clamp(GridRows, 1, 8);
        public int SafeGridCols => Math.Clamp(GridCols, 1, 8);
        public int TotalSlots => SafeGridRows * SafeGridCols;
        public string GridSizeLabel => $"{SafeGridRows} × {SafeGridCols}";

        partial void OnGridRowsChanged(int value)
        {
            OnPropertyChanged(nameof(SafeGridRows));
            OnPropertyChanged(nameof(TotalSlots));
            OnPropertyChanged(nameof(GridSizeLabel));
        }

        partial void OnGridColsChanged(int value)
        {
            OnPropertyChanged(nameof(SafeGridCols));
            OnPropertyChanged(nameof(TotalSlots));
            OnPropertyChanged(nameof(GridSizeLabel));
        }

        public ProfileModel() { }

        public ProfileModel(string id, string name)
        {
            _id = id;
            _name = name;
        }
    }
}
