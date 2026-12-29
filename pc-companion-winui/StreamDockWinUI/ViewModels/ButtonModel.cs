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

        // Propiedades calculadas de layout 2D para el editor PC (no se serializan)
        [ObservableProperty]
        [property: Newtonsoft.Json.JsonIgnore]
        private int _layoutRow;

        [ObservableProperty]
        [property: Newtonsoft.Json.JsonIgnore]
        private int _layoutCol;

        [ObservableProperty]
        [property: Newtonsoft.Json.JsonIgnore]
        private int _layoutColSpan = 1;

        [ObservableProperty]
        [property: Newtonsoft.Json.JsonIgnore]
        private int _layoutRowSpan = 1;

        [ObservableProperty]
        [property: Newtonsoft.Json.JsonIgnore]
        private bool _isCoveredBySpan;

        [ObservableProperty]
        private string? _liveWidget;

        [ObservableProperty]
        private int _folderAutoReturnSec;

        // Rotary Dial inline properties
        [ObservableProperty]
        private string _widgetKind = "button";

        [ObservableProperty]
        private int _dialMin = 0;

        [ObservableProperty]
        private int _dialMax = 100;

        [ObservableProperty]
        private int _dialStep = 5;

        [ObservableProperty]
        private int _dialValue = 50;

        [ObservableProperty]
        private string _dialUnit = "%";

        [ObservableProperty]
        private string _dialTarget = string.Empty;

        [ObservableProperty]
        private string? _dialPressActionType;

        [ObservableProperty]
        private string? _dialPressActionValue;

        public sealed record DialActionPreset(
            string Key,
            string Display,
            string Target,
            int DefaultMin,
            int DefaultMax,
            int DefaultStep,
            string DefaultUnit,
            string DefaultLabel,
            string DefaultIcon,
            string Hint);

        public static readonly DialActionPreset[] CoherentDialPresets =
        {
            new("SCRUB", "🎬 Edición — Línea de tiempo / Scrub (◀ ↔ ▶)", "SCRUB", -100, 100, 1, "", "Timeline", "fast_forward", "Gira ↺ / ↻ para moverte por la línea de tiempo"),
            new("ZOOM", "🔍 Edición — Zoom (Alejar ↔ Acercar)", "ZOOM", 10, 400, 10, "%", "Zoom", "zoom_in", "Gira ↺ / ↻ para alejar o acercar (Ctrl − / +)"),
            new("SCROLL", "🖱️ Navegación — Scroll vertical (Arriba ↔ Abajo)", "SCROLL", 0, 100, 2, "", "Scroll", "swap_vert", "Gira ↺ / ↻ para desplazarte verticalmente"),
            new("TAB_SWITCH", "🗂️ Navegación — Cambiar pestañas (Ctrl+Tab)", "TAB_SWITCH", 0, 100, 1, "", "Pestañas", "tab", "Gira ↺ / ↻ para cambiar entre pestañas"),
            new("BRUSH_SIZE", "🖌️ Diseño — Tamaño de pincel ([ ↔ ])", "BRUSH_SIZE", 1, 500, 5, "px", "Pincel", "brush", "Gira ↺ / ↻ para ajustar el tamaño del pincel"),
        };

        public static string ParseDialPresetKey(string? target)
        {
            var upper = (target ?? string.Empty).Trim().ToUpperInvariant();
            if (upper == "ZOOM") return "ZOOM";
            if (upper is "SCROLL" or "MOUSE_SCROLL") return "SCROLL";
            if (upper == "TAB_SWITCH") return "TAB_SWITCH";
            if (upper == "BRUSH_SIZE") return "BRUSH_SIZE";
            return "SCRUB";
        }

        public static DialActionPreset FindDialPreset(string? key) =>
            Array.Find(CoherentDialPresets, p => p.Key.Equals(key, StringComparison.OrdinalIgnoreCase))
            ?? CoherentDialPresets[0];

        public bool IsDialCompatible => true;

        public string SuggestedDialTarget => "SCRUB";

        public string DialCompatibilityHint =>
            IsDialWidget
                ? FindDialPreset(DialPresetKey).Hint
                : "Actívalo en cualquier botón para elegir entre Edición, Navegación o Diseño.";

        public string DialPresetKey
        {
            get => ParseDialPresetKey(DialTarget);
            set
            {
                var preset = FindDialPreset(value);
                bool labelIsBlankOrDefault = string.IsNullOrWhiteSpace(Label) ||
                    Array.Exists(CoherentDialPresets, p => p.DefaultLabel.Equals(Label.Trim(), StringComparison.OrdinalIgnoreCase));

                DialTarget = preset.Target;
                DialMin = preset.DefaultMin;
                DialMax = preset.DefaultMax;
                DialStep = preset.DefaultStep;
                DialUnit = preset.DefaultUnit;
                DialValue = Math.Clamp(DialValue, preset.DefaultMin, preset.DefaultMax);
                if (labelIsBlankOrDefault)
                {
                    Label = preset.DefaultLabel;
                }
                if (string.IsNullOrWhiteSpace(IconName) || IconName.Equals("none", StringComparison.OrdinalIgnoreCase))
                {
                    IconName = preset.DefaultIcon;
                }

                NotifyDialMenuPropertiesChanged();
            }
        }

        public bool IsDialWidget
        {
            get => string.Equals(WidgetKind, "dial", StringComparison.OrdinalIgnoreCase);
            set
            {
                if (value)
                {
                    if (!string.Equals(WidgetKind, "dial", StringComparison.OrdinalIgnoreCase))
                        WidgetKind = "dial";

                    var parsedKey = ParseDialPresetKey(DialTarget);
                    if (string.IsNullOrWhiteSpace(DialTarget) ||
                        !Array.Exists(CoherentDialPresets, p => p.Target.Equals(DialTarget.Trim(), StringComparison.OrdinalIgnoreCase)))
                    {
                        DialPresetKey = parsedKey;
                    }

                    var activePreset = FindDialPreset(DialPresetKey);
                    if (string.IsNullOrWhiteSpace(Label))
                        Label = activePreset.DefaultLabel;
                    if (string.IsNullOrWhiteSpace(IconName) || IconName.Equals("none", StringComparison.OrdinalIgnoreCase))
                        IconName = activePreset.DefaultIcon;

                    NotifyDialMenuPropertiesChanged();
                }
                else
                {
                    if (!string.Equals(WidgetKind, "button", StringComparison.OrdinalIgnoreCase))
                        WidgetKind = "button";
                    OnPropertyChanged(nameof(DialCompatibilityHint));
                }
            }
        }

        private void NotifyDialMenuPropertiesChanged()
        {
            OnPropertyChanged(nameof(DialPresetKey));
            OnPropertyChanged(nameof(DialCompatibilityHint));
        }

        partial void OnDialTargetChanged(string value)
        {
            NotifyDialMenuPropertiesChanged();
        }

        public string DialDisplayText => $"{DialValue}{DialUnit}";

        partial void OnWidgetKindChanged(string value)
        {
            OnPropertyChanged(nameof(IsDialWidget));
            OnPropertyChanged(nameof(DialCompatibilityHint));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
            OnPropertyChanged(nameof(IsConfigured));
        }

        partial void OnDialValueChanged(int value)
        {
            OnPropertyChanged(nameof(DialDisplayText));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
        }

        partial void OnDialUnitChanged(string value)
        {
            OnPropertyChanged(nameof(DialDisplayText));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
        }

        [ObservableProperty]
        private bool _isLiveTallyActive;

        /// <summary>"NONE" | "ACTIVE" (green) | "LIVE" (red) | "REC" (amber) | "MUTED" (red)</summary>
        [ObservableProperty]
        private string _liveTallyKind = "NONE";

        [ObservableProperty]
        private string _liveTallyBadge = string.Empty;

        [ObservableProperty]
        private bool _isToggledOn;

        [ObservableProperty]
        private int _audioSliderPercent = 80;

        [ObservableProperty]
        private bool _audioSliderMuted;

        [ObservableProperty]
        private string _liveSubtitle = string.Empty;

        public bool HasLiveSubtitle => !string.IsNullOrWhiteSpace(LiveSubtitle);

        public string EffectiveLabel =>
            ToggleStateEnabled && IsToggledOn && !string.IsNullOrWhiteSpace(ToggleLabel)
                ? ToggleLabel!
                : Label;

        public string EffectiveBackgroundColor =>
            ToggleStateEnabled && IsToggledOn && !string.IsNullOrWhiteSpace(ToggleColor)
                ? ToggleColor!
                : BackgroundColor;

        public string EffectiveContrastForeground
        {
            get
            {
                var bg = EffectiveBackgroundColor;
                if (!IsConfigured || string.IsNullOrWhiteSpace(bg))
                    return "#FFFFFF";
                try
                {
                    var color = (System.Windows.Media.Color)System.Windows.Media.ColorConverter.ConvertFromString(bg);
                    double luminance = (0.299 * color.R + 0.587 * color.G + 0.114 * color.B) / 255.0;
                    return luminance > 0.62 ? "#0F172A" : "#FFFFFF";
                }
                catch
                {
                    return "#FFFFFF";
                }
            }
        }

        public Geometry? EffectiveVectorIconGeometry
        {
            get
            {
                if (HasBitmapIcon) return null;
                var icon = ToggleStateEnabled && IsToggledOn && !string.IsNullOrWhiteSpace(ToggleIcon)
                    ? ToggleIcon!
                    : IconName;
                return VectorIconCatalog.ResolveGeometry(icon, ActionType, ActionValue);
            }
        }

        public bool HasEffectiveVectorIcon => EffectiveVectorIconGeometry != null;

        public bool IsAudioSliderTile
        {
            get
            {
                var v = ActionValue?.Trim().ToUpperInvariant() ?? "";
                return v.StartsWith("VOLUME_SLIDER_DEVICE:", StringComparison.Ordinal) ||
                       v.StartsWith("VOLUME_SLIDER_APP:", StringComparison.Ordinal) ||
                       v == "VOLUME_SLIDER_MIC" ||
                       v.StartsWith("VOLUME_SLIDER_MIC:", StringComparison.Ordinal);
            }
        }

        public double AudioSliderFillFraction => Math.Clamp(AudioSliderPercent, 0, 100) / 100.0;

        public string EffectiveBadgeText
        {
            get
            {
                if (IsDialWidget) return $"🎛️ {DialValue}{DialUnit}";
                if (!string.IsNullOrWhiteSpace(LiveTallyBadge)) return LiveTallyBadge;
                if (IsAudioSliderTile) return AudioSliderMuted ? "MUTE" : $"{Math.Clamp(AudioSliderPercent, 0, 100)}%";
                if (IsPushToTalk) return "PTT";
                if (ToggleStateEnabled) return IsToggledOn ? "ON" : "OFF";
                return ProBadgeText;
            }
        }

        public bool HasEffectiveBadge => !string.IsNullOrWhiteSpace(EffectiveBadgeText);

        public string LiveTallyColorHex => LiveTallyKind switch
        {
            "ACTIVE" => "#30D158",
            "LIVE" => "#FF453A",
            "MUTED" => "#FF453A",
            "REC" => "#FF9F0A",
            _ => "#00000000"
        };

        public bool HasLiveTally => !string.Equals(LiveTallyKind, "NONE", StringComparison.OrdinalIgnoreCase);

        partial void OnLiveTallyKindChanged(string value)
        {
            OnPropertyChanged(nameof(LiveTallyColorHex));
            OnPropertyChanged(nameof(HasLiveTally));
        }

        partial void OnLiveTallyBadgeChanged(string value)
        {
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
        }

        partial void OnLiveSubtitleChanged(string value)
        {
            OnPropertyChanged(nameof(HasLiveSubtitle));
        }

        partial void OnIsToggledOnChanged(bool value)
        {
            OnPropertyChanged(nameof(EffectiveLabel));
            OnPropertyChanged(nameof(EffectiveBackgroundColor));
            OnPropertyChanged(nameof(EffectiveContrastForeground));
            OnPropertyChanged(nameof(EffectiveVectorIconGeometry));
            OnPropertyChanged(nameof(HasEffectiveVectorIcon));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
        }

        partial void OnAudioSliderPercentChanged(int value)
        {
            OnPropertyChanged(nameof(AudioSliderFillFraction));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
        }

        partial void OnAudioSliderMutedChanged(bool value)
        {
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
        }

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
            OnPropertyChanged(nameof(EffectiveLabel));
            OnPropertyChanged(nameof(EffectiveBackgroundColor));
            OnPropertyChanged(nameof(EffectiveContrastForeground));
            OnPropertyChanged(nameof(EffectiveVectorIconGeometry));
            OnPropertyChanged(nameof(HasEffectiveVectorIcon));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
        }

        partial void OnToggleLabelChanged(string? value) => OnPropertyChanged(nameof(EffectiveLabel));
        partial void OnToggleColorChanged(string? value)
        {
            OnPropertyChanged(nameof(EffectiveBackgroundColor));
            OnPropertyChanged(nameof(EffectiveContrastForeground));
        }
        partial void OnToggleIconChanged(string? value)
        {
            OnPropertyChanged(nameof(EffectiveVectorIconGeometry));
            OnPropertyChanged(nameof(HasEffectiveVectorIcon));
        }

        partial void OnLiveWidgetChanged(string? value)
        {
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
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
            IsDialWidget ||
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
            OnPropertyChanged(nameof(EffectiveVectorIconGeometry));
            OnPropertyChanged(nameof(HasEffectiveVectorIcon));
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
            OnPropertyChanged(nameof(EffectiveLabel));
            OnPropertyChanged(nameof(EffectiveContrastForeground));
        }

        partial void OnIconImageChanged(ImageSource? value)
        {
            NotifyVisualIconChanged();
        }

        partial void OnActionTypeChanged(string value)
        {
            OnPropertyChanged(nameof(IsConfigured));
            OnPropertyChanged(nameof(ContrastForeground));
            OnPropertyChanged(nameof(EffectiveContrastForeground));
            OnPropertyChanged(nameof(HasProBadge));
            OnPropertyChanged(nameof(ProBadgeText));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
            OnPropertyChanged(nameof(IsAudioSliderTile));
            NotifyVisualIconChanged();
        }

        partial void OnBackgroundColorChanged(string value)
        {
            OnPropertyChanged(nameof(IsConfigured));
            OnPropertyChanged(nameof(ContrastForeground));
            OnPropertyChanged(nameof(EffectiveBackgroundColor));
            OnPropertyChanged(nameof(EffectiveContrastForeground));
        }

        partial void OnActionValueChanged(string value)
        {
            if (LooksLikeFilePath(value))
            {
                TryExtractIcon(value);
            }
            OnPropertyChanged(nameof(IsAudioSliderTile));
            OnPropertyChanged(nameof(EffectiveBadgeText));
            OnPropertyChanged(nameof(HasEffectiveBadge));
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
