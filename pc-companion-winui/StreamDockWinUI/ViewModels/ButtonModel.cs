using System;
using System.Collections.ObjectModel;
using System.Linq;
using System.Windows.Media;
using CommunityToolkit.Mvvm.ComponentModel;
using StreamDockWinUI.Services;

namespace StreamDockWinUI.ViewModels
{
    public partial class MacroStepModel : ObservableObject
    {
        [ObservableProperty]
        private string _actionType = "KEYBOARD_HOTKEY";

        [ObservableProperty]
        private string _actionValue = string.Empty;

        [ObservableProperty]
        private int _delayMs = 150;
    }

    public partial class ButtonModel : ObservableObject
    {
        [ObservableProperty]
        private string _id = string.Empty;

        [ObservableProperty]
        private string _profileId = "prof-default";

        [ObservableProperty]
        private int _position;

        [ObservableProperty]
        private string _label = string.Empty;

        [ObservableProperty]
        private string _iconName = "default";

        [ObservableProperty]
        private ImageSource? _iconImage;

        [ObservableProperty]
        private string _backgroundColor = "#1E1E2E";

        [ObservableProperty]
        private string _actionType = "KEYBOARD_HOTKEY";

        [ObservableProperty]
        private string _actionValue = "CTRL+SHIFT+M";

        [ObservableProperty]
        private bool _requireConfirmation;

        [ObservableProperty]
        private bool _isPushToTalk;

        [ObservableProperty]
        private string? _longPressActionType;

        [ObservableProperty]
        private string? _longPressActionValue;

        [ObservableProperty]
        private string? _doubleTapActionType;

        [ObservableProperty]
        private string? _doubleTapActionValue;

        [ObservableProperty]
        private bool _toggleStateEnabled;

        [ObservableProperty]
        private string? _toggleLabel;

        [ObservableProperty]
        private string? _toggleColor;

        [ObservableProperty]
        private string? _toggleIcon;

        [ObservableProperty]
        private string? _toggleActionValue;

        [ObservableProperty]
        private int _colSpan = 1;

        [ObservableProperty]
        private int _rowSpan = 1;

        [ObservableProperty]
        private string? _liveWidget;

        [ObservableProperty]
        private int _folderAutoReturnSec;

        [ObservableProperty]
        private bool _isLiveTallyActive;

        [ObservableProperty]
        private string _liveSubtitle = string.Empty;

        public ObservableCollection<MacroStepModel> MacroSteps { get; } = new();

        [ObservableProperty]
        private bool _isSelected;

        [ObservableProperty]
        private bool _isMoving;

        [ObservableProperty]
        private bool _isDropTarget;

        [ObservableProperty]
        private bool _hasUnsavedChanges;

        public string SlotNumberDisplay => $"#{Position + 1}";

        public bool HasProBadge =>
            RequireConfirmation || IsPushToTalk || ToggleStateEnabled ||
            ColSpan > 1 || RowSpan > 1 ||
            !string.IsNullOrWhiteSpace(LiveWidget) ||
            string.Equals(ActionType, "MULTI_ACTION", StringComparison.OrdinalIgnoreCase) ||
            (!string.IsNullOrWhiteSpace(LongPressActionType) && !string.IsNullOrWhiteSpace(LongPressActionValue)) ||
            (!string.IsNullOrWhiteSpace(DoubleTapActionType) && !string.IsNullOrWhiteSpace(DoubleTapActionValue));

        public string ProBadgeText
        {
            get
            {
                if (!string.IsNullOrWhiteSpace(LiveWidget)) return "📊";
                if (string.Equals(ActionType, "MULTI_ACTION", StringComparison.OrdinalIgnoreCase)) return "⚡";
                if (ToggleStateEnabled) return "⇄";
                if (IsPushToTalk) return "🎙️";
                if (RequireConfirmation) return "🔒";
                if (!string.IsNullOrWhiteSpace(DoubleTapActionType) && !string.IsNullOrWhiteSpace(DoubleTapActionValue)) return "2T";
                if (!string.IsNullOrWhiteSpace(LongPressActionType) && !string.IsNullOrWhiteSpace(LongPressActionValue)) return "2x";
                if (ColSpan > 1 || RowSpan > 1) return $"{ColSpan}×{RowSpan}";
                return string.Empty;
            }
        }

        public static bool IsDestructiveAction(string? actionType, string? actionValue)
        {
            var type = actionType?.Trim().ToUpperInvariant() ?? "";
            var value = actionValue?.Trim().ToUpperInvariant() ?? "";
            return (type == "SYSTEM_COMMAND" && (value is "SHUTDOWN" or "REBOOT" or "SLEEP" || value.StartsWith("KILL_PROCESS:"))) ||
                   (type == "KEYBOARD_HOTKEY" && value == "ALT+F4") ||
                   (type == "TIKTOK_LIVE_STUDIO" && value == "LIVE_START_END") ||
                   (type == "OBS_SCENE_SWITCH" && value is "START_STREAM" or "STOP_STREAM" or "TOGGLE_STREAM");
        }

        partial void OnRequireConfirmationChanged(bool value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnIsPushToTalkChanged(bool value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnLongPressActionTypeChanged(string? value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnLongPressActionValueChanged(string? value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnDoubleTapActionTypeChanged(string? value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnDoubleTapActionValueChanged(string? value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnToggleStateEnabledChanged(bool value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnLiveWidgetChanged(string? value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
            OnPropertyChanged(nameof(IsConfigured));
        }

        partial void OnColSpanChanged(int value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        partial void OnRowSpanChanged(int value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
        }

        public bool IsConfigured =>
            (!string.IsNullOrWhiteSpace(ActionType) && ActionType != "NONE") ||
            !string.IsNullOrWhiteSpace(Label) ||
            (!string.IsNullOrWhiteSpace(IconName) && IconName != "none" && IconName != "default") ||
            (!string.IsNullOrWhiteSpace(BackgroundColor) &&
             !BackgroundColor.Equals("#1E1E2E", StringComparison.OrdinalIgnoreCase) &&
             !BackgroundColor.Equals("#1A1B26", StringComparison.OrdinalIgnoreCase));

        public string ContrastForeground
        {
            get
            {
                if (!IsConfigured || string.IsNullOrWhiteSpace(BackgroundColor))
                    return "#FFFFFF";
                try
                {
                    var color = (System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString(BackgroundColor);
                    double luminance = (0.299 * color.R + 0.587 * color.G + 0.114 * color.B) / 255.0;
                    return luminance > 0.62 ? "#0F172A" : "#FFFFFF";
                }
                catch
                {
                    return "#FFFFFF";
                }
            }
        }

        public bool HasBitmapIcon => IconImage != null;

        public Geometry? VectorIconGeometry =>
            HasBitmapIcon ? null : VectorIconCatalog.ResolveGeometry(IconName, ActionType, ActionValue);

        public bool HasVectorIcon => VectorIconGeometry != null;

        private void NotifyVisualIconChanged()
        {
            OnPropertyChanged(nameof(HasBitmapIcon));
            OnPropertyChanged(nameof(VectorIconGeometry));
            OnPropertyChanged(nameof(HasVectorIcon));
        }

        public ButtonModel(int position, string label)
        {
            _id = $"btn-{position}";
            _position = position;
            _label = label;
        }

        private bool _suppressIconNameDecode;

        partial void OnPositionChanged(int value) => OnPropertyChanged(nameof(SlotNumberDisplay));

        partial void OnLabelChanged(string value)
        {
            OnPropertyChanged(nameof(IsConfigured));
            OnPropertyChanged(nameof(ContrastForeground));
        }

        partial void OnIconImageChanged(ImageSource? value)
        {
            NotifyVisualIconChanged();
        }

        partial void OnActionTypeChanged(string value)
        {
            OnPropertyChanged(nameof(IsConfigured));
            OnPropertyChanged(nameof(ContrastForeground));
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
            NotifyVisualIconChanged();
        }

        partial void OnBackgroundColorChanged(string value)
        {
            OnPropertyChanged(nameof(IsConfigured));
            OnPropertyChanged(nameof(ContrastForeground));
        }

        partial void OnActionValueChanged(string value)
        {
            if (LooksLikeFilePath(value))
            {
                TryExtractIcon(value);
            }
            NotifyVisualIconChanged();
        }

        private static bool LooksLikeFilePath(string? value)
        {
            if (string.IsNullOrWhiteSpace(value)) return false;
            var v = value.Trim().Trim('"');
            if (v.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                v.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            {
                return false;
            }
            return v.StartsWith("shell:", StringComparison.OrdinalIgnoreCase) ||
                   ShellDropHelper.LooksLikeBareAumid(v) ||
                   v.Contains('\\') || v.Contains('/') ||
                   v.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) ||
                   v.EndsWith(".lnk", StringComparison.OrdinalIgnoreCase) ||
                   v.EndsWith(".url", StringComparison.OrdinalIgnoreCase) ||
                   v.EndsWith(".ico", StringComparison.OrdinalIgnoreCase) ||
                   v.EndsWith(".png", StringComparison.OrdinalIgnoreCase);
        }

        partial void OnIconNameChanged(string value)
        {
            if (!_suppressIconNameDecode &&
                !string.IsNullOrWhiteSpace(value) &&
                value.StartsWith(IconExtractor.Base64PngPrefix, StringComparison.OrdinalIgnoreCase))
            {
                var decoded = IconExtractor.Base64PngToImageSource(value);
                if (decoded != null)
                {
                    IconImage = decoded;
                }
            }
            else if (!_suppressIconNameDecode &&
                     !string.IsNullOrWhiteSpace(value) &&
                     !value.StartsWith(IconExtractor.Base64PngPrefix, StringComparison.OrdinalIgnoreCase))
            {
                if (IconImage != null && !LooksLikeFilePath(ActionValue))
                {
                    IconImage = null;
                }
            }

            OnPropertyChanged(nameof(IsConfigured));
            NotifyVisualIconChanged();
        }

        public void ApplyExtractedBitmap(System.Windows.Media.Imaging.BitmapSource? bitmap)
        {
            if (bitmap == null) return;
            IconImage = bitmap;
            var base64Png = IconExtractor.BitmapSourceToBase64Png(bitmap);
            if (!string.IsNullOrEmpty(base64Png))
            {
                _suppressIconNameDecode = true;
                try
                {
                    IconName = base64Png;
                }
                finally
                {
                    _suppressIconNameDecode = false;
                }
            }
        }

        public void TryExtractIcon(string path)
        {
            if (LooksLikeFilePath(path))
            {
                var bitmap = IconExtractor.ExtractBitmapFromFile(path);
                if (bitmap != null)
                {
                    ApplyExtractedBitmap(bitmap);
                    return;
                }
            }

            if (IconImage == null &&
                !string.IsNullOrWhiteSpace(IconName) &&
                IconName.StartsWith(IconExtractor.Base64PngPrefix, StringComparison.OrdinalIgnoreCase))
            {
                IconImage = IconExtractor.Base64PngToImageSource(IconName);
            }
        }
    }
}
