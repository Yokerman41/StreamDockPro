using System;
using CommunityToolkit.Mvvm.ComponentModel;

namespace StreamDockWinUI.Models
{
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
