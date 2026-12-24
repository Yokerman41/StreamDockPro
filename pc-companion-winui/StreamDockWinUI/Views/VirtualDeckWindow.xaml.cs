using System;
using System.Collections.Generic;
using System.Collections.Specialized;
using System.ComponentModel;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using System.Windows.Threading;
using Newtonsoft.Json;
using StreamDockWinUI.Models;
using StreamDockWinUI.ViewModels;
using WinForms = System.Windows.Forms;
using Brush = System.Windows.Media.Brush;
using Brushes = System.Windows.Media.Brushes;
using Button = System.Windows.Controls.Button;
using Color = System.Windows.Media.Color;
using ColorConverter = System.Windows.Media.ColorConverter;
using Cursors = System.Windows.Input.Cursors;
using HorizontalAlignment = System.Windows.HorizontalAlignment;
using Image = System.Windows.Controls.Image;
using Point = System.Windows.Point;

namespace StreamDockWinUI.Views
{
    public partial class VirtualDeckWindow : Window
    {
        // ── Win32 No-Focus-Steal Interop ──────────────────────────────────────────
        private const int GWL_EXSTYLE = -20;
        private const int WS_EX_NOACTIVATE = 0x08000000;
        private const int WM_MOUSEACTIVATE = 0x0021;
        private const int MA_NOACTIVATE = 3;
        private const int SW_SHOWNOACTIVATE = 4;

        [DllImport("user32.dll")]
        private static extern int GetWindowLong(IntPtr hWnd, int nIndex);

        [DllImport("user32.dll")]
        private static extern int SetWindowLong(IntPtr hWnd, int nIndex, int dwNewLong);

        [DllImport("user32.dll")]
        private static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

        // ── Layout Persistence Model ──────────────────────────────────────────────
        private sealed class FloatingDeckLayoutState
        {
            public double Left { get; set; } = double.NaN;
            public double Top { get; set; } = double.NaN;
            public double Width { get; set; } = 860;
            public double Height { get; set; } = 540;
            public bool IsFullscreen { get; set; }
            public string? MonitorDeviceName { get; set; }
            public bool IsRotatedGrid { get; set; }
            public bool IsTopmost { get; set; } = true;
            public bool NoFocusSteal { get; set; } = true;
        }

        private static readonly string LayoutPrefPath = System.IO.Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "StreamDockPro",
            "floating_deck_layout.json");

        // ── Fields ────────────────────────────────────────────────────────────────
        private readonly MainViewModel _vm;
        private readonly Action? _toggleThemeAction;
        private readonly Func<bool>? _getIsDarkTheme;

        private string _activeTab = "panel"; // "panel" | "monitor"
        private bool _monitorLive = true;
        private bool _isRotatedGrid;
        private bool _noFocusSteal = true;
        private bool _isFullscreen;
        private Rect _restoreBounds = new(120, 120, 860, 540);
        private string? _savedMonitorDeviceName;
        private bool _layoutLoaded;
        private bool _isApplyingBounds;

        private readonly DispatcherTimer _monitorTimer;
        private readonly DispatcherTimer _panelSyncTimer;
        private readonly DispatcherTimer _toastTimer;
        private DispatcherTimer? _autoReturnTimer;
        private bool _gridRebuildQueued;
        private bool _docksRebuildQueued;

        private Action? _pendingConfirmAction;
        private readonly List<ButtonModel> _subscribedButtons = new();
        private readonly List<CustomVolumeBarModel> _subscribedCustomBars = new();
        private readonly Dictionary<string, DateTime> _lastTapUtc = new();
        private readonly Dictionary<string, DispatcherTimer> _pendingTapTimers = new();

        private Point? _swipeStartPoint;
        private bool _swipeStartedOnInteractive;

        public VirtualDeckWindow(
            MainViewModel vm,
            Action? toggleThemeAction = null,
            Func<bool>? getIsDarkTheme = null)
        {
            InitializeComponent();
            _vm = vm;
            _toggleThemeAction = toggleThemeAction;
            _getIsDarkTheme = getIsDarkTheme;
            DataContext = vm;

            _monitorTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(1500) };
            _monitorTimer.Tick += async (_, _) =>
            {
                if (IsVisible && _activeTab == "monitor" && _monitorLive)
                {
                    await _vm.RequestSystemMetricsAsync();
                }
            };

            _panelSyncTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(2500) };
            _panelSyncTimer.Tick += async (_, _) =>
            {
                if (IsVisible && _activeTab == "panel")
                {
                    await _vm.RefreshFloatingPanelTelemetryAsync();
                }
            };

            _toastTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(2200) };
            _toastTimer.Tick += (_, _) =>
            {
                _toastTimer.Stop();
                ToastBorder.Visibility = Visibility.Collapsed;
            };

            SourceInitialized += OnWindowSourceInitialized;
            Loaded += OnWindowLoaded;
            SizeChanged += OnWindowSizeChanged;
            LocationChanged += OnWindowLocationChanged;
            IsVisibleChanged += OnWindowIsVisibleChanged;
            Closing += OnWindowClosing;

            SubscribeViewModelEvents();
            LoadPersistedLayout();
            UpdateHeaderVisualStates();
            SwitchTab("panel");
        }

        // ── Public Show/Hide & Theme Sync API ─────────────────────────────────────
        public void ShowDeck()
        {
            if (!_layoutLoaded)
            {
                LoadPersistedLayout();
            }

            if (_noFocusSteal)
            {
                ShowActivated = false;
                Show();
                var hwnd = new WindowInteropHelper(this).Handle;
                if (hwnd != IntPtr.Zero)
                {
                    ApplyNoActivateStyle(hwnd, true);
                    ShowWindow(hwnd, SW_SHOWNOACTIVATE);
                }
            }
            else
            {
                ShowActivated = true;
                Show();
                Activate();
            }

            if (_isFullscreen)
            {
                Dispatcher.BeginInvoke(() => ApplyFullscreenToMonitor(_savedMonitorDeviceName), DispatcherPriority.Loaded);
            }

            RebuildProfilePills();
            QueueDeckGridRebuild();
            QueueVolumeDocksRebuild();
            SyncPollingTimers();
            _ = _vm.RefreshFloatingPanelTelemetryAsync();
        }

        public void HideDeck()
        {
            SavePersistedLayout();
            Hide();
            SyncPollingTimers();
        }

        public void SyncThemeVisual(bool isDark)
        {
            ThemeToggleBtn.Content = isDark ? "☀️" : "🌙";
            ThemeToggleBtn.ToolTip = isDark ? "Cambiar a modo claro" : "Cambiar a modo oscuro";
            UpdateHeaderVisualStates();
            RebuildProfilePills();
            QueueDeckGridRebuild();
            QueueVolumeDocksRebuild();
            RedrawAllSparklines();
        }

        // ── Win32 Hook (Zero Focus Steal) ─────────────────────────────────────────
        private void OnWindowSourceInitialized(object? sender, EventArgs e)
        {
            var hwnd = new WindowInteropHelper(this).Handle;
            if (hwnd == IntPtr.Zero) return;

            ApplyNoActivateStyle(hwnd, _noFocusSteal);
            var source = HwndSource.FromHwnd(hwnd);
            source?.AddHook(WndProc);
        }

        private void ApplyNoActivateStyle(IntPtr hwnd, bool enable)
        {
            if (hwnd == IntPtr.Zero) return;
            int exStyle = GetWindowLong(hwnd, GWL_EXSTYLE);
            if (enable)
                exStyle |= WS_EX_NOACTIVATE;
            else
                exStyle &= ~WS_EX_NOACTIVATE;
            SetWindowLong(hwnd, GWL_EXSTYLE, exStyle);
        }

        private IntPtr WndProc(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
        {
            if (msg == WM_MOUSEACTIVATE && _noFocusSteal)
            {
                handled = true;
                return (IntPtr)MA_NOACTIVATE;
            }
            return IntPtr.Zero;
        }

        // ── Lifecycle & Responsive Adjustments ────────────────────────────────────
        private void OnWindowLoaded(object sender, RoutedEventArgs e)
        {
            SyncThemeVisual(_getIsDarkTheme?.Invoke() ?? true);
            RebuildProfilePills();
            RebuildDeckGrid();
            RebuildVolumeDocks();
            UpdateResponsiveMonitorColumns();
            if (_isFullscreen)
            {
                ApplyFullscreenToMonitor(_savedMonitorDeviceName);
            }
        }

        private void OnWindowSizeChanged(object sender, SizeChangedEventArgs e)
        {
            UpdateResponsiveMonitorColumns();
            RedrawAllSparklines();
            if (!_isFullscreen && !_isApplyingBounds && IsLoaded)
            {
                _restoreBounds = new Rect(Left, Top, Width, Height);
            }
        }

        private void OnWindowLocationChanged(object? sender, EventArgs e)
        {
            if (!_isFullscreen && !_isApplyingBounds && IsLoaded && !double.IsNaN(Left) && !double.IsNaN(Top))
            {
                _restoreBounds = new Rect(Left, Top, Width, Height);
            }
        }

        private void OnWindowIsVisibleChanged(object sender, DependencyPropertyChangedEventArgs e)
        {
            SyncPollingTimers();
        }

        private void OnWindowClosing(object? sender, CancelEventArgs e)
        {
            SavePersistedLayout();
            _monitorTimer.Stop();
            _panelSyncTimer.Stop();
            _toastTimer.Stop();
            _autoReturnTimer?.Stop();
            UnsubscribeViewModelEvents();
        }

        private void UpdateResponsiveMonitorColumns()
        {
            int cols = ActualWidth >= 620 ? 2 : 1;
            if (CpuGpuGrid != null) CpuGpuGrid.Columns = cols;
            if (RamNetGrid != null) RamNetGrid.Columns = cols;
        }

        // ── ViewModel Event Wiring ────────────────────────────────────────────────
        private void SubscribeViewModelEvents()
        {
            _vm.PropertyChanged += OnViewModelPropertyChanged;
            _vm.GridButtons.CollectionChanged += OnGridButtonsCollectionChanged;
            _vm.Profiles.CollectionChanged += OnProfilesCollectionChanged;
            _vm.SystemMetricsUpdated += OnSystemMetricsUpdated;
            _vm.FloatingToastRequested += OnFloatingToastRequested;
            RebindButtonSubscriptions();
            RebindCustomVolumeBarSubscriptions();
        }

        private void UnsubscribeViewModelEvents()
        {
            _vm.PropertyChanged -= OnViewModelPropertyChanged;
            _vm.GridButtons.CollectionChanged -= OnGridButtonsCollectionChanged;
            _vm.Profiles.CollectionChanged -= OnProfilesCollectionChanged;
            _vm.SystemMetricsUpdated -= OnSystemMetricsUpdated;
            _vm.FloatingToastRequested -= OnFloatingToastRequested;
            ClearButtonSubscriptions();
            ClearCustomVolumeBarSubscriptions();
        }

        private void OnViewModelPropertyChanged(object? sender, PropertyChangedEventArgs e)
        {
            switch (e.PropertyName)
            {
                case nameof(MainViewModel.SelectedProfile):
                case nameof(MainViewModel.ActiveProfileId):
                    Dispatcher.BeginInvoke(() =>
                    {
                        RebuildProfilePills();
                        RebindCustomVolumeBarSubscriptions();
                        QueueDeckGridRebuild();
                        QueueVolumeDocksRebuild();
                    });
                    break;

                case nameof(MainViewModel.ActiveGridCols):
                case nameof(MainViewModel.ActiveGridRows):
                    QueueDeckGridRebuild();
                    break;

                case nameof(MainViewModel.HasPcVolumeBarInProfile):
                case nameof(MainViewModel.HasSpotifyVolumeBarInProfile):
                case nameof(MainViewModel.HasVoicemeeterVolumeBarInProfile):
                case nameof(MainViewModel.HasCustomVolumeBars):
                case nameof(MainViewModel.PcVolumeLevel):
                case nameof(MainViewModel.SpotifyVolumeLevel):
                case nameof(MainViewModel.VoicemeeterVolumeLevel):
                case nameof(MainViewModel.VoicemeeterDockTargetLabel):
                case nameof(MainViewModel.IsPcMutedLive):
                case nameof(MainViewModel.IsSpotifyMutedLive):
                case nameof(MainViewModel.IsVoicemeeterTargetMuted):
                    QueueVolumeDocksRebuild();
                    break;
            }
        }

        private void OnGridButtonsCollectionChanged(object? sender, NotifyCollectionChangedEventArgs e)
        {
            RebindButtonSubscriptions();
            QueueDeckGridRebuild();
        }

        private void OnProfilesCollectionChanged(object? sender, NotifyCollectionChangedEventArgs e)
        {
            Dispatcher.BeginInvoke(RebuildProfilePills);
        }

        private void OnSystemMetricsUpdated()
        {
            Dispatcher.BeginInvoke(RedrawAllSparklines);
        }

        private void OnFloatingToastRequested(string msg)
        {
            Dispatcher.BeginInvoke(() => ShowToast(msg));
        }

        private void ClearButtonSubscriptions()
        {
            foreach (var b in _subscribedButtons)
                b.PropertyChanged -= OnSingleButtonPropertyChanged;
            _subscribedButtons.Clear();
        }

        private void RebindButtonSubscriptions()
        {
            ClearButtonSubscriptions();
            foreach (var b in _vm.GridButtons)
            {
                b.PropertyChanged += OnSingleButtonPropertyChanged;
                _subscribedButtons.Add(b);
            }
        }

        private void OnSingleButtonPropertyChanged(object? sender, PropertyChangedEventArgs e)
        {
            if (e.PropertyName is nameof(ButtonModel.Label)
                or nameof(ButtonModel.EffectiveLabel)
                or nameof(ButtonModel.BackgroundColor)
                or nameof(ButtonModel.EffectiveBackgroundColor)
                or nameof(ButtonModel.IconName)
                or nameof(ButtonModel.IconImage)
                or nameof(ButtonModel.ActionType)
                or nameof(ButtonModel.ActionValue)
                or nameof(ButtonModel.ColSpan)
                or nameof(ButtonModel.RowSpan)
                or nameof(ButtonModel.LiveTallyKind)
                or nameof(ButtonModel.LiveTallyBadge)
                or nameof(ButtonModel.LiveSubtitle)
                or nameof(ButtonModel.IsToggledOn)
                or nameof(ButtonModel.AudioSliderPercent)
                or nameof(ButtonModel.AudioSliderMuted))
            {
                QueueDeckGridRebuild();
            }
        }

        private void ClearCustomVolumeBarSubscriptions()
        {
            foreach (var bar in _subscribedCustomBars)
                bar.PropertyChanged -= OnCustomBarPropertyChanged;
            _subscribedCustomBars.Clear();
        }

        private void RebindCustomVolumeBarSubscriptions()
        {
            ClearCustomVolumeBarSubscriptions();
            if (_vm.SelectedProfile == null) return;
            foreach (var bar in _vm.SelectedProfile.CustomVolumeBars)
            {
                bar.PropertyChanged += OnCustomBarPropertyChanged;
                _subscribedCustomBars.Add(bar);
            }
        }

        private void OnCustomBarPropertyChanged(object? sender, PropertyChangedEventArgs e)
        {
            if (e.PropertyName is nameof(CustomVolumeBarModel.VolumePercent)
                or nameof(CustomVolumeBarModel.Muted)
                or nameof(CustomVolumeBarModel.Label)
                or nameof(CustomVolumeBarModel.Color))
            {
                QueueVolumeDocksRebuild();
            }
        }

        // ── Header Actions & Tabs ─────────────────────────────────────────────────
        private void Header_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
        {
            if (e.ClickCount == 2)
            {
                ToggleFullscreen();
                return;
            }
            if (e.LeftButton == MouseButtonState.Pressed && !_isFullscreen)
            {
                try { DragMove(); } catch { }
            }
        }

        private void TabPanel_Click(object sender, RoutedEventArgs e) => SwitchTab("panel");
        private void TabMonitor_Click(object sender, RoutedEventArgs e) => SwitchTab("monitor");

        private void SwitchTab(string tab)
        {
            _activeTab = tab == "monitor" ? "monitor" : "panel";
            PanelViewGrid.Visibility = _activeTab == "panel" ? Visibility.Visible : Visibility.Collapsed;
            MonitorViewGrid.Visibility = _activeTab == "monitor" ? Visibility.Visible : Visibility.Collapsed;

            UpdateHeaderVisualStates();
            SyncPollingTimers();

            if (_activeTab == "monitor")
            {
                _ = _vm.RequestSystemMetricsAsync();
                Dispatcher.BeginInvoke(RedrawAllSparklines, DispatcherPriority.Loaded);
            }
            else
            {
                QueueDeckGridRebuild();
                QueueVolumeDocksRebuild();
            }
        }

        private void SyncPollingTimers()
        {
            if (!IsVisible)
            {
                _monitorTimer.Stop();
                _panelSyncTimer.Stop();
                return;
            }

            if (_activeTab == "monitor" && _monitorLive)
            {
                _panelSyncTimer.Stop();
                if (!_monitorTimer.IsEnabled) _monitorTimer.Start();
            }
            else if (_activeTab == "panel")
            {
                _monitorTimer.Stop();
                if (!_panelSyncTimer.IsEnabled) _panelSyncTimer.Start();
            }
            else
            {
                _monitorTimer.Stop();
                _panelSyncTimer.Stop();
            }
        }

        private void RotateLayout_Click(object sender, RoutedEventArgs e)
        {
            _isRotatedGrid = !_isRotatedGrid;
            UpdateHeaderVisualStates();
            RebuildDeckGrid();
            SavePersistedLayout();
            ShowToast(_isRotatedGrid ? "Cuadrícula rotada (modo vertical)" : "Cuadrícula normal (modo horizontal)");
        }

        private void ThemeToggle_Click(object sender, RoutedEventArgs e)
        {
            _toggleThemeAction?.Invoke();
        }

        private void NoFocusToggle_Click(object sender, RoutedEventArgs e)
        {
            _noFocusSteal = !_noFocusSteal;
            var hwnd = new WindowInteropHelper(this).Handle;
            if (hwnd != IntPtr.Zero)
            {
                ApplyNoActivateStyle(hwnd, _noFocusSteal);
            }
            UpdateHeaderVisualStates();
            SavePersistedLayout();
            ShowToast(_noFocusSteal
                ? "🔒 Sin robar foco ACTIVADO (ideal para pantalla táctil)"
                : "🔓 Sin robar foco DESACTIVADO");
        }

        private void TopmostToggle_Click(object sender, RoutedEventArgs e)
        {
            Topmost = !Topmost;
            UpdateHeaderVisualStates();
            SavePersistedLayout();
            ShowToast(Topmost ? "📌 Siempre visible ACTIVADO" : "📌 Siempre visible DESACTIVADO");
        }

        private void FullscreenToggle_Click(object sender, RoutedEventArgs e)
        {
            ToggleFullscreen();
        }

        private void Close_Click(object sender, RoutedEventArgs e)
        {
            HideDeck();
        }

        private void MonitorLiveToggle_Click(object sender, RoutedEventArgs e)
        {
            _monitorLive = !_monitorLive;
            MonitorLiveBtn.Content = _monitorLive ? "● En vivo" : "○ Pausado";
            MonitorLiveBtn.Background = (Brush)FindResource(_monitorLive ? "AppleGreenTintBrush" : "CardBgBrush");
            MonitorLiveBtn.Foreground = (Brush)FindResource(_monitorLive ? "AppleGreenBrush" : "TextSecondaryBrush");
            MonitorLiveBtn.BorderBrush = (Brush)FindResource(_monitorLive ? "AppleGreenBrush" : "HairlineBrush");
            SyncPollingTimers();
        }

        private async void MonitorRefresh_Click(object sender, RoutedEventArgs e)
        {
            await _vm.RequestSystemMetricsAsync();
            ShowToast("Actualizando métricas…");
        }

        private void UpdateHeaderVisualStates()
        {
            var blueBrush = (Brush)FindResource("AppleBlueBrush");
            var blueTint = (Brush)FindResource("AppleBlueTintBrush");
            var cardBg = (Brush)FindResource("CardBgBrush");
            var hairline = (Brush)FindResource("HairlineBrush");
            var textPrimary = (Brush)FindResource("TextPrimaryBrush");
            var textSecondary = (Brush)FindResource("TextSecondaryBrush");

            // Tabs
            bool isPanel = _activeTab == "panel";
            TabPanelBtn.Background = isPanel ? blueBrush : Brushes.Transparent;
            TabPanelBtn.Foreground = isPanel ? Brushes.White : textSecondary;
            TabMonitorBtn.Background = !isPanel ? blueBrush : Brushes.Transparent;
            TabMonitorBtn.Foreground = !isPanel ? Brushes.White : textSecondary;

            // Header action highlights
            ApplyToggleButtonHighlight(RotateLayoutBtn, _isRotatedGrid, blueTint, blueBrush, cardBg, hairline, textPrimary);
            ApplyToggleButtonHighlight(NoFocusBtn, _noFocusSteal, blueTint, blueBrush, cardBg, hairline, textPrimary);
            NoFocusBtn.Content = _noFocusSteal ? "🔒" : "🔓";
            NoFocusBtn.ToolTip = _noFocusSteal
                ? "Sin robar foco (ACTIVO): tocar botones no quita el foco a tu juego o app"
                : "Sin robar foco (DESACTIVADO): la ventana recibe foco normalmente";

            ApplyToggleButtonHighlight(TopmostBtn, Topmost, blueTint, blueBrush, cardBg, hairline, textPrimary);
            ApplyToggleButtonHighlight(FullscreenBtn, _isFullscreen, blueTint, blueBrush, cardBg, hairline, textPrimary);
            FullscreenBtn.Content = _isFullscreen ? "🗗" : "⛶";
            FullscreenBtn.ToolTip = _isFullscreen
                ? "Salir de pantalla completa"
                : "Pantalla completa en este monitor";
        }

        private static void ApplyToggleButtonHighlight(
            Button btn, bool active, Brush tint, Brush accent, Brush defaultBg, Brush defaultBorder, Brush defaultFg)
        {
            btn.Background = active ? tint : defaultBg;
            btn.BorderBrush = active ? accent : defaultBorder;
            btn.Foreground = active ? accent : defaultFg;
        }

        // ── Multi-Monitor Fullscreen & Persistence ────────────────────────────────
        private void ToggleFullscreen()
        {
            if (!_isFullscreen)
            {
                if (!double.IsNaN(Left) && !double.IsNaN(Top) && ActualWidth > 100 && ActualHeight > 100)
                {
                    _restoreBounds = new Rect(Left, Top, ActualWidth, ActualHeight);
                }
                var screen = GetCurrentScreen();
                _savedMonitorDeviceName = screen.DeviceName;
                ApplyFullscreenToMonitor(_savedMonitorDeviceName);
                ShowToast($"Pantalla completa ({GetFriendlyMonitorLabel(screen)})");
            }
            else
            {
                ExitFullscreen();
                ShowToast("Modo ventana");
            }
            SavePersistedLayout();
        }

        private WinForms.Screen GetCurrentScreen()
        {
            var hwnd = new WindowInteropHelper(this).Handle;
            if (hwnd != IntPtr.Zero)
            {
                return WinForms.Screen.FromHandle(hwnd);
            }
            return WinForms.Screen.PrimaryScreen ?? WinForms.Screen.AllScreens.First();
        }

        private static string GetFriendlyMonitorLabel(WinForms.Screen screen)
        {
            int idx = Array.IndexOf(WinForms.Screen.AllScreens, screen);
            return screen.Primary ? $"Monitor {idx + 1} (Principal)" : $"Monitor {idx + 1}";
        }

        private void ApplyFullscreenToMonitor(string? deviceName)
        {
            var screen = WinForms.Screen.AllScreens.FirstOrDefault(s =>
                             string.Equals(s.DeviceName, deviceName, StringComparison.OrdinalIgnoreCase))
                         ?? GetCurrentScreen();

            _savedMonitorDeviceName = screen.DeviceName;
            _isFullscreen = true;
            _isApplyingBounds = true;
            try
            {
                var boundsDip = PixelsToDips(screen.Bounds);
                ResizeMode = ResizeMode.NoResize;
                RootBorder.Margin = new Thickness(0);
                RootBorder.CornerRadius = new CornerRadius(0);
                RootBorder.BorderThickness = new Thickness(0);
                RootBorder.Effect = null;
                HeaderBorder.CornerRadius = new CornerRadius(0);

                Left = boundsDip.Left;
                Top = boundsDip.Top;
                Width = boundsDip.Width;
                Height = boundsDip.Height;
            }
            finally
            {
                _isApplyingBounds = false;
            }
            UpdateHeaderVisualStates();
        }

        private void ExitFullscreen()
        {
            _isFullscreen = false;
            _isApplyingBounds = true;
            try
            {
                ResizeMode = ResizeMode.CanResizeWithGrip;
                RootBorder.Margin = new Thickness(8);
                RootBorder.CornerRadius = new CornerRadius(16);
                RootBorder.BorderThickness = new Thickness(1);
                RootBorder.Effect = new DropShadowEffect
                {
                    BlurRadius = 24,
                    ShadowDepth = 6,
                    Opacity = 0.45,
                    Color = Colors.Black
                };
                HeaderBorder.CornerRadius = new CornerRadius(15, 15, 0, 0);

                var safe = EnsureBoundsOnAnyScreen(_restoreBounds);
                Left = safe.Left;
                Top = safe.Top;
                Width = Math.Max(MinWidth, safe.Width);
                Height = Math.Max(MinHeight, safe.Height);
            }
            finally
            {
                _isApplyingBounds = false;
            }
            UpdateHeaderVisualStates();
        }

        private Rect PixelsToDips(System.Drawing.Rectangle pxRect)
        {
            var source = PresentationSource.FromVisual(this);
            if (source?.CompositionTarget != null)
            {
                var m = source.CompositionTarget.TransformFromDevice;
                var topLeft = m.Transform(new Point(pxRect.Left, pxRect.Top));
                var bottomRight = m.Transform(new Point(pxRect.Right, pxRect.Bottom));
                return new Rect(topLeft, bottomRight);
            }
            return new Rect(pxRect.Left, pxRect.Top, pxRect.Width, pxRect.Height);
        }

        private Rect EnsureBoundsOnAnyScreen(Rect candidate)
        {
            double w = double.IsNaN(candidate.Width) || candidate.Width < MinWidth ? 860 : candidate.Width;
            double h = double.IsNaN(candidate.Height) || candidate.Height < MinHeight ? 540 : candidate.Height;

            if (!double.IsNaN(candidate.Left) && !double.IsNaN(candidate.Top))
            {
                foreach (var screen in WinForms.Screen.AllScreens)
                {
                    var wa = PixelsToDips(screen.WorkingArea);
                    if (candidate.Left + 80 >= wa.Left && candidate.Left <= wa.Right - 80 &&
                        candidate.Top + 40 >= wa.Top && candidate.Top <= wa.Bottom - 60)
                    {
                        return new Rect(candidate.Left, candidate.Top, w, h);
                    }
                }
            }

            var primary = PixelsToDips((WinForms.Screen.PrimaryScreen ?? WinForms.Screen.AllScreens.First()).WorkingArea);
            double x = primary.Left + Math.Max(20, (primary.Width - w) / 2);
            double y = primary.Top + Math.Max(20, (primary.Height - h) / 2);
            return new Rect(x, y, Math.Min(w, primary.Width - 40), Math.Min(h, primary.Height - 40));
        }

        private void LoadPersistedLayout()
        {
            _layoutLoaded = true;
            try
            {
                if (File.Exists(LayoutPrefPath))
                {
                    var json = File.ReadAllText(LayoutPrefPath);
                    var state = JsonConvert.DeserializeObject<FloatingDeckLayoutState>(json);
                    if (state != null)
                    {
                        _isRotatedGrid = state.IsRotatedGrid;
                        _noFocusSteal = state.NoFocusSteal;
                        Topmost = state.IsTopmost;
                        _isFullscreen = state.IsFullscreen;
                        _savedMonitorDeviceName = state.MonitorDeviceName;

                        var safe = EnsureBoundsOnAnyScreen(new Rect(state.Left, state.Top, state.Width, state.Height));
                        _restoreBounds = safe;
                        Left = safe.Left;
                        Top = safe.Top;
                        Width = safe.Width;
                        Height = safe.Height;
                        return;
                    }
                }
            }
            catch
            {
            }

            var def = EnsureBoundsOnAnyScreen(new Rect(double.NaN, double.NaN, 860, 540));
            _restoreBounds = def;
            Left = def.Left;
            Top = def.Top;
            Width = def.Width;
            Height = def.Height;
        }

        private void SavePersistedLayout()
        {
            try
            {
                var screen = GetCurrentScreen();
                var state = new FloatingDeckLayoutState
                {
                    Left = _restoreBounds.Left,
                    Top = _restoreBounds.Top,
                    Width = _restoreBounds.Width,
                    Height = _restoreBounds.Height,
                    IsFullscreen = _isFullscreen,
                    MonitorDeviceName = _isFullscreen ? (_savedMonitorDeviceName ?? screen.DeviceName) : screen.DeviceName,
                    IsRotatedGrid = _isRotatedGrid,
                    IsTopmost = Topmost,
                    NoFocusSteal = _noFocusSteal
                };
                var dir = System.IO.Path.GetDirectoryName(LayoutPrefPath);
                if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
                File.WriteAllText(LayoutPrefPath, JsonConvert.SerializeObject(state, Formatting.Indented));
            }
            catch
            {
            }
        }

        // ── TAB 1: Profile Pill Bar & Swipe Gestures ──────────────────────────────
        private void RebuildProfilePills()
        {
            if (ProfilePillsPanel == null) return;
            ProfilePillsPanel.Children.Clear();

            var profiles = _vm.Profiles;
            if (profiles == null || profiles.Count == 0)
            {
                ProfileBarScroll.Visibility = Visibility.Collapsed;
                return;
            }

            ProfileBarScroll.Visibility = Visibility.Visible;
            var activeId = _vm.SelectedProfile?.Id;
            var blueBrush = (Brush)FindResource("AppleBlueBrush");
            var cardBg = (Brush)FindResource("CardBgBrush");
            var hairline = (Brush)FindResource("HairlineBrush");
            var textSecondary = (Brush)FindResource("TextSecondaryBrush");

            foreach (var prof in profiles)
            {
                bool isActive = string.Equals(prof.Id, activeId, StringComparison.OrdinalIgnoreCase);
                var pill = new Border
                {
                    Background = isActive ? blueBrush : cardBg,
                    BorderBrush = isActive ? blueBrush : hairline,
                    BorderThickness = new Thickness(1),
                    CornerRadius = new CornerRadius(18),
                    Padding = new Thickness(15, 7, 15, 7),
                    Margin = new Thickness(0, 0, 7, 0),
                    MinHeight = 34,
                    Cursor = Cursors.Hand,
                    Tag = prof,
                    Child = new TextBlock
                    {
                        Text = string.IsNullOrWhiteSpace(prof.Name) ? "Perfil" : prof.Name,
                        FontSize = 12.5,
                        FontWeight = isActive ? FontWeights.Bold : FontWeights.SemiBold,
                        Foreground = isActive ? Brushes.White : textSecondary,
                        VerticalAlignment = VerticalAlignment.Center
                    }
                };
                pill.MouseLeftButtonUp += (_, args) =>
                {
                    args.Handled = true;
                    SelectProfileWithOptionalAutoReturn(prof, 0);
                };
                ProfilePillsPanel.Children.Add(pill);
            }
        }

        private void SelectProfileWithOptionalAutoReturn(ProfileModel target, int overrideDelaySec)
        {
            var prev = _vm.SelectedProfile;
            _vm.SelectedProfile = target;

            _autoReturnTimer?.Stop();
            int delaySec = overrideDelaySec > 0 ? overrideDelaySec : target.AutoReturnSeconds;
            if (delaySec > 0)
            {
                var returnBack = !string.IsNullOrWhiteSpace(target.AutoReturnProfileId)
                    ? _vm.Profiles.FirstOrDefault(p => string.Equals(p.Id, target.AutoReturnProfileId, StringComparison.OrdinalIgnoreCase))
                    : prev;

                if (returnBack != null && !string.Equals(returnBack.Id, target.Id, StringComparison.OrdinalIgnoreCase))
                {
                    _autoReturnTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(delaySec) };
                    _autoReturnTimer.Tick += (_, _) =>
                    {
                        _autoReturnTimer.Stop();
                        _vm.SelectedProfile = returnBack;
                    };
                    _autoReturnTimer.Start();
                }
            }
        }

        private void DeckWell_PreviewMouseDown(object sender, MouseButtonEventArgs e)
        {
            _swipeStartedOnInteractive = IsInsideElement(e.OriginalSource as DependencyObject, VolumeDocksScroll)
                                         || IsInsideAudioSliderTile(e.OriginalSource as DependencyObject);
            _swipeStartPoint = _swipeStartedOnInteractive ? null : e.GetPosition(DeckWellBorder);
        }

        private void DeckWell_PreviewMouseUp(object sender, MouseButtonEventArgs e)
        {
            if (_swipeStartPoint == null || _swipeStartedOnInteractive) return;
            var end = e.GetPosition(DeckWellBorder);
            double dx = end.X - _swipeStartPoint.Value.X;
            double dy = end.Y - _swipeStartPoint.Value.Y;
            _swipeStartPoint = null;

            if (Math.Abs(dx) < 75 || Math.Abs(dy) > Math.Abs(dx) * 0.65) return;

            var profiles = _vm.Profiles;
            if (profiles == null || profiles.Count <= 1 || _vm.SelectedProfile == null) return;
            int idx = profiles.IndexOf(_vm.SelectedProfile);
            if (idx < 0) return;

            int nextIdx = dx < 0 ? idx + 1 : idx - 1;
            if (nextIdx >= 0 && nextIdx < profiles.Count)
            {
                var next = profiles[nextIdx];
                SelectProfileWithOptionalAutoReturn(next, 0);
                ShowToast(next.Name);
            }
        }

        private static bool IsInsideElement(DependencyObject? source, DependencyObject? ancestor)
        {
            if (source == null || ancestor == null) return false;
            var cur = source;
            while (cur != null)
            {
                if (ReferenceEquals(cur, ancestor)) return true;
                cur = VisualTreeHelper.GetParent(cur);
            }
            return false;
        }

        private static bool IsInsideAudioSliderTile(DependencyObject? source)
        {
            var cur = source;
            while (cur != null)
            {
                if (cur is FrameworkElement fe && fe.Tag is ButtonModel bm && bm.IsAudioSliderTile)
                    return true;
                cur = VisualTreeHelper.GetParent(cur);
            }
            return false;
        }

        // ── TAB 1: Responsive 1:1 Web Deck Grid Builder ───────────────────────────
        private void QueueDeckGridRebuild()
        {
            if (_gridRebuildQueued) return;
            _gridRebuildQueued = true;
            Dispatcher.BeginInvoke(() =>
            {
                _gridRebuildQueued = false;
                if (_activeTab == "panel")
                    RebuildDeckGrid();
            }, DispatcherPriority.Render);
        }

        private void RebuildDeckGrid()
        {
            if (DeckGridHost == null) return;
            DeckGridHost.Children.Clear();
            DeckGridHost.RowDefinitions.Clear();
            DeckGridHost.ColumnDefinitions.Clear();

            var prof = _vm.SelectedProfile;
            if (prof == null)
            {
                DeckGridHost.Children.Add(new TextBlock
                {
                    Text = "Sin perfiles configurados. Crea uno en Stream Dock Pro.",
                    Foreground = (Brush)FindResource("TextSecondaryBrush"),
                    FontSize = 14,
                    HorizontalAlignment = HorizontalAlignment.Center,
                    VerticalAlignment = VerticalAlignment.Center
                });
                return;
            }

            int baseCols = prof.SafeGridCols;
            int baseRows = prof.SafeGridRows;
            int cols = _isRotatedGrid ? baseRows : baseCols;
            int rows = _isRotatedGrid ? baseCols : baseRows;
            int totalSlots = cols * rows;

            for (int c = 0; c < cols; c++)
                DeckGridHost.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            for (int r = 0; r < rows; r++)
                DeckGridHost.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });

            var byPos = new Dictionary<int, ButtonModel>();
            foreach (var b in _vm.GridButtons)
            {
                byPos[b.Position] = b;
            }

            var occupied = new HashSet<int>();
            bool dense = cols >= 6 || rows >= 6;
            double gap = dense ? 3.5 : 5;

            for (int pos = 0; pos < totalSlots; pos++)
            {
                if (occupied.Contains(pos)) continue;
                int r = pos / cols;
                int c = pos % cols;

                byPos.TryGetValue(pos, out var btn);
                if (btn == null || !btn.IsConfigured)
                {
                    var emptyTile = new Border
                    {
                        Background = (Brush)FindResource("CardBgBrush"),
                        Opacity = 0.28,
                        BorderBrush = (Brush)FindResource("HairlineBrush"),
                        BorderThickness = new Thickness(1),
                        CornerRadius = new CornerRadius(dense ? 9 : 12),
                        Margin = new Thickness(gap)
                    };
                    Grid.SetRow(emptyTile, r);
                    Grid.SetColumn(emptyTile, c);
                    DeckGridHost.Children.Add(emptyTile);
                    continue;
                }

                int colSpan = Math.Min(Math.Max(1, btn.ColSpan), cols - c);
                int rowSpan = Math.Min(Math.Max(1, btn.RowSpan), rows - r);
                for (int dr = 0; dr < rowSpan; dr++)
                {
                    for (int dc = 0; dc < colSpan; dc++)
                    {
                        if (dr != 0 || dc != 0)
                            occupied.Add((r + dr) * cols + (c + dc));
                    }
                }

                var tile = BuildDeckTileElement(btn, dense, gap);
                Grid.SetRow(tile, r);
                Grid.SetColumn(tile, c);
                Grid.SetColumnSpan(tile, colSpan);
                Grid.SetRowSpan(tile, rowSpan);
                DeckGridHost.Children.Add(tile);
            }
        }

        private UIElement BuildDeckTileElement(ButtonModel btn, bool dense, double gap)
        {
            var bgBrush = ParseBrush(btn.EffectiveBackgroundColor, "#242428");
            var fgBrush = ParseBrush(btn.EffectiveContrastForeground, "#FFFFFF");
            bool hasTally = btn.HasLiveTally;
            var tallyBrush = hasTally ? ParseBrush(btn.LiveTallyColorHex, "#30D158") : (Brush)FindResource("TileRimBrush");

            var scale = new ScaleTransform(1.0, 1.0);
            var tileBorder = new Border
            {
                Background = bgBrush,
                BorderBrush = tallyBrush,
                BorderThickness = new Thickness(hasTally ? 2.5 : 1),
                CornerRadius = new CornerRadius(dense ? 10 : 13),
                Margin = new Thickness(gap),
                Cursor = Cursors.Hand,
                ClipToBounds = true,
                RenderTransformOrigin = new Point(0.5, 0.5),
                RenderTransform = scale,
                Tag = btn
            };

            var rootGrid = new Grid();

            // Subtle top glass sheen (Web Deck / macOS keycap feel)
            rootGrid.Children.Add(new Border
            {
                IsHitTestVisible = false,
                VerticalAlignment = VerticalAlignment.Top,
                Height = 28,
                Background = new LinearGradientBrush(
                    Color.FromArgb(34, 255, 255, 255),
                    Color.FromArgb(0, 255, 255, 255),
                    90)
            });

            // Audio Slider Tile vertical fill overlay (1:1 Web Deck .audio-tile-fill)
            Border? sliderFillBar = null;
            TextBlock? badgeTextBlock = null;
            if (btn.IsAudioSliderTile)
            {
                var fillHost = new Grid { IsHitTestVisible = false };
                fillHost.RowDefinitions.Add(new RowDefinition { Height = new GridLength(Math.Max(0.001, 1.0 - btn.AudioSliderFillFraction), GridUnitType.Star) });
                fillHost.RowDefinitions.Add(new RowDefinition { Height = new GridLength(Math.Max(0.001, btn.AudioSliderFillFraction), GridUnitType.Star) });

                sliderFillBar = new Border
                {
                    Background = new SolidColorBrush(btn.AudioSliderMuted
                        ? Color.FromArgb(90, 255, 69, 58)
                        : Color.FromArgb(68, 255, 255, 255)),
                    VerticalAlignment = VerticalAlignment.Stretch
                };
                Grid.SetRow(sliderFillBar, 1);
                fillHost.Children.Add(sliderFillBar);
                fillHost.Tag = "SliderFillHost";
                rootGrid.Children.Add(fillHost);
            }

            // Live Tally Corner Dot (top-left, green/red/amber — 1:1 Android/Web Deck)
            if (hasTally)
            {
                var dot = new Ellipse
                {
                    Width = 9,
                    Height = 9,
                    Fill = tallyBrush,
                    Stroke = new SolidColorBrush(Color.FromArgb(180, 0, 0, 0)),
                    StrokeThickness = 1,
                    HorizontalAlignment = HorizontalAlignment.Left,
                    VerticalAlignment = VerticalAlignment.Top,
                    Margin = new Thickness(7, 7, 0, 0),
                    IsHitTestVisible = false
                };
                rootGrid.Children.Add(dot);
            }

            // Top-right Badge (ACTIVA / LIVE / REC / MUTE / PTT / ON / 80%)
            if (btn.HasEffectiveBadge)
            {
                badgeTextBlock = new TextBlock
                {
                    Text = btn.EffectiveBadgeText,
                    FontSize = dense ? 9 : 10,
                    FontWeight = FontWeights.Bold,
                    Foreground = Brushes.White
                };
                var badgeBg = hasTally
                    ? tallyBrush
                    : (btn.IsAudioSliderTile && btn.AudioSliderMuted
                        ? ParseBrush("#FF453A", "#FF453A")
                        : new SolidColorBrush(Color.FromArgb(145, 0, 0, 0)));

                var badgeBorder = new Border
                {
                    Background = badgeBg,
                    CornerRadius = new CornerRadius(6),
                    Padding = new Thickness(5, 1.5, 5, 1.5),
                    HorizontalAlignment = HorizontalAlignment.Right,
                    VerticalAlignment = VerticalAlignment.Top,
                    Margin = new Thickness(0, 6, 6, 0),
                    IsHitTestVisible = false,
                    Child = badgeTextBlock
                };
                rootGrid.Children.Add(badgeBorder);
            }

            // Center Icon + Label + Optional Live Subtitle
            var contentStack = new StackPanel
            {
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
                Margin = new Thickness(dense ? 4 : 8),
                IsHitTestVisible = false
            };

            if (btn.HasBitmapIcon && btn.IconImage != null)
            {
                contentStack.Children.Add(new Image
                {
                    Source = btn.IconImage,
                    Width = dense ? 26 : 34,
                    Height = dense ? 26 : 34,
                    Stretch = Stretch.Uniform,
                    HorizontalAlignment = HorizontalAlignment.Center,
                    Margin = new Thickness(0, 0, 0, string.IsNullOrWhiteSpace(btn.EffectiveLabel) ? 0 : 4)
                });
            }
            else if (btn.HasEffectiveVectorIcon && btn.EffectiveVectorIconGeometry != null)
            {
                contentStack.Children.Add(new System.Windows.Shapes.Path
                {
                    Data = btn.EffectiveVectorIconGeometry,
                    Fill = fgBrush,
                    Stretch = Stretch.Uniform,
                    Width = dense ? 22 : 28,
                    Height = dense ? 22 : 28,
                    HorizontalAlignment = HorizontalAlignment.Center,
                    Margin = new Thickness(0, 0, 0, string.IsNullOrWhiteSpace(btn.EffectiveLabel) ? 0 : 5)
                });
            }

            if (!string.IsNullOrWhiteSpace(btn.EffectiveLabel))
            {
                contentStack.Children.Add(new TextBlock
                {
                    Text = btn.EffectiveLabel,
                    Foreground = fgBrush,
                    FontSize = dense ? 11 : 12.5,
                    FontWeight = FontWeights.SemiBold,
                    TextAlignment = TextAlignment.Center,
                    TextWrapping = TextWrapping.Wrap,
                    TextTrimming = TextTrimming.CharacterEllipsis,
                    MaxHeight = dense ? 28 : 34,
                    HorizontalAlignment = HorizontalAlignment.Center
                });
            }

            if (btn.HasLiveSubtitle)
            {
                contentStack.Children.Add(new TextBlock
                {
                    Text = btn.LiveSubtitle,
                    Foreground = fgBrush,
                    Opacity = 0.82,
                    FontSize = dense ? 9.5 : 10.5,
                    FontWeight = FontWeights.Medium,
                    TextAlignment = TextAlignment.Center,
                    TextTrimming = TextTrimming.CharacterEllipsis,
                    Margin = new Thickness(0, 2, 0, 0),
                    HorizontalAlignment = HorizontalAlignment.Center
                });
            }

            rootGrid.Children.Add(contentStack);
            tileBorder.Child = rootGrid;

            if (btn.IsAudioSliderTile)
            {
                AttachAudioSliderTileGestures(tileBorder, rootGrid, badgeTextBlock, btn, scale);
            }
            else
            {
                AttachStandardTileGestures(tileBorder, btn, scale);
            }

            return tileBorder;
        }

        private void AttachAudioSliderTileGestures(
            Border tile, Grid rootGrid, TextBlock? badgeTb, ButtonModel btn, ScaleTransform scale)
        {
            double startY = 0;
            bool moved = false;
            DateTime lastSendUtc = DateTime.MinValue;

            void ApplyPointerY(double y, bool forceSend)
            {
                double h = Math.Max(1.0, tile.ActualHeight);
                int pct = Math.Clamp((int)Math.Round((1.0 - (y / h)) * 100.0), 0, 100);
                btn.AudioSliderPercent = pct;
                if (badgeTb != null) badgeTb.Text = $"{pct}%";

                var fillHost = rootGrid.Children.OfType<Grid>().FirstOrDefault(g => Equals(g.Tag, "SliderFillHost"));
                if (fillHost != null && fillHost.RowDefinitions.Count == 2)
                {
                    double frac = pct / 100.0;
                    fillHost.RowDefinitions[0].Height = new GridLength(Math.Max(0.001, 1.0 - frac), GridUnitType.Star);
                    fillHost.RowDefinitions[1].Height = new GridLength(Math.Max(0.001, frac), GridUnitType.Star);
                }

                var now = DateTime.UtcNow;
                if (forceSend || (now - lastSendUtc).TotalMilliseconds >= 45 || pct == 0 || pct == 100)
                {
                    lastSendUtc = now;
                    _ = _vm.SendAudioSliderLevelAsync(btn.ActionValue, pct);
                }
            }

            tile.MouseLeftButtonDown += (_, e) =>
            {
                e.Handled = true;
                startY = e.GetPosition(tile).Y;
                moved = false;
                tile.CaptureMouse();
                scale.ScaleX = 0.97;
                scale.ScaleY = 0.97;
            };

            tile.MouseMove += (_, e) =>
            {
                if (!tile.IsMouseCaptured) return;
                double y = e.GetPosition(tile).Y;
                if (Math.Abs(y - startY) > 8) moved = true;
                if (moved) ApplyPointerY(y, false);
            };

            tile.MouseLeftButtonUp += async (_, e) =>
            {
                if (!tile.IsMouseCaptured) return;
                e.Handled = true;
                double y = e.GetPosition(tile).Y;
                tile.ReleaseMouseCapture();
                scale.ScaleX = 1.0;
                scale.ScaleY = 1.0;

                if (moved)
                {
                    ApplyPointerY(y, true);
                }
                else
                {
                    await _vm.ToggleAudioSliderMuteAsync(btn.ActionValue);
                }
            };

            tile.LostMouseCapture += (_, _) =>
            {
                scale.ScaleX = 1.0;
                scale.ScaleY = 1.0;
            };
        }

        private void AttachStandardTileGestures(Border tile, ButtonModel btn, ScaleTransform scale)
        {
            DispatcherTimer? longPressTimer = null;
            bool longPressed = false;
            bool pttActive = false;
            Point downPoint = new();
            string key = $"{btn.ProfileId}:{btn.Position}";

            tile.MouseLeftButtonDown += (_, e) =>
            {
                downPoint = e.GetPosition(DeckWellBorder);
                scale.ScaleX = 0.95;
                scale.ScaleY = 0.95;
                longPressed = false;

                if (btn.IsPushToTalk)
                {
                    e.Handled = true;
                    pttActive = true;
                    tile.CaptureMouse();
                    _ = _vm.ExecuteFloatingActionAsync(btn, btn.ActionType, btn.ActionValue, "press");
                    return;
                }

                if (!string.IsNullOrWhiteSpace(btn.LongPressActionType) &&
                    !string.IsNullOrWhiteSpace(btn.LongPressActionValue))
                {
                    longPressTimer?.Stop();
                    longPressTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(520) };
                    longPressTimer.Tick += (_, _) =>
                    {
                        longPressTimer.Stop();
                        longPressed = true;
                        scale.ScaleX = 1.0;
                        scale.ScaleY = 1.0;
                        ExecuteTileActionWithChecks(btn, btn.LongPressActionType!, btn.LongPressActionValue!);
                    };
                    longPressTimer.Start();
                }
            };

            void ResetPress(bool sendPttUp)
            {
                scale.ScaleX = 1.0;
                scale.ScaleY = 1.0;
                longPressTimer?.Stop();
                if (pttActive && sendPttUp)
                {
                    pttActive = false;
                    if (tile.IsMouseCaptured) tile.ReleaseMouseCapture();
                    _ = _vm.ExecuteFloatingActionAsync(btn, btn.ActionType, btn.ActionValue, "up");
                }
            }

            tile.MouseLeave += (_, _) =>
            {
                if (!pttActive) ResetPress(false);
            };

            tile.LostMouseCapture += (_, _) => ResetPress(true);

            tile.MouseLeftButtonUp += (_, e) =>
            {
                var upPoint = e.GetPosition(DeckWellBorder);
                double dragDist = Math.Abs(upPoint.X - downPoint.X);

                if (pttActive)
                {
                    e.Handled = true;
                    ResetPress(true);
                    return;
                }

                ResetPress(false);
                if (longPressed || dragDist >= 60) return;

                e.Handled = true;

                bool hasDoubleTap = !string.IsNullOrWhiteSpace(btn.DoubleTapActionType) &&
                                    !string.IsNullOrWhiteSpace(btn.DoubleTapActionValue);
                if (hasDoubleTap)
                {
                    var now = DateTime.UtcNow;
                    if (_lastTapUtc.TryGetValue(key, out var prev) && (now - prev).TotalMilliseconds < 290)
                    {
                        if (_pendingTapTimers.TryGetValue(key, out var pt)) pt.Stop();
                        _lastTapUtc[key] = DateTime.MinValue;
                        ExecuteTileActionWithChecks(btn, btn.DoubleTapActionType!, btn.DoubleTapActionValue!);
                        return;
                    }

                    _lastTapUtc[key] = now;
                    if (_pendingTapTimers.TryGetValue(key, out var oldTimer)) oldTimer.Stop();
                    var singleTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(295) };
                    singleTimer.Tick += (_, _) =>
                    {
                        singleTimer.Stop();
                        ExecuteTileActionWithChecks(btn, btn.ActionType, btn.ActionValue);
                    };
                    _pendingTapTimers[key] = singleTimer;
                    singleTimer.Start();
                }
                else
                {
                    ExecuteTileActionWithChecks(btn, btn.ActionType, btn.ActionValue);
                }
            };
        }

        private void ExecuteTileActionWithChecks(ButtonModel btn, string actionType, string actionValue)
        {
            void Run()
            {
                string finalValue = actionValue;
                if (btn.ToggleStateEnabled &&
                    string.Equals(actionType, btn.ActionType, StringComparison.OrdinalIgnoreCase))
                {
                    btn.IsToggledOn = !btn.IsToggledOn;
                    if (!btn.IsToggledOn && !string.IsNullOrWhiteSpace(btn.ToggleActionValue))
                    {
                        finalValue = btn.ToggleActionValue!;
                    }
                }

                if (string.Equals(actionType, "NAVIGATE", StringComparison.OrdinalIgnoreCase))
                {
                    var nav = finalValue.Trim();
                    if (string.Equals(nav, "PANEL:PC_MONITOR", StringComparison.OrdinalIgnoreCase))
                    {
                        SwitchTab("monitor");
                        return;
                    }
                    var target = _vm.Profiles.FirstOrDefault(p =>
                        string.Equals(p.Id, nav, StringComparison.OrdinalIgnoreCase) ||
                        string.Equals(p.Name, nav, StringComparison.OrdinalIgnoreCase));
                    if (target != null)
                    {
                        SelectProfileWithOptionalAutoReturn(target, btn.FolderAutoReturnSec);
                        ShowToast(target.Name);
                    }
                    return;
                }

                _ = _vm.ExecuteFloatingActionAsync(
                    btn,
                    actionType,
                    finalValue,
                    "press",
                    panel =>
                    {
                        if (string.Equals(panel, "PANEL:PC_MONITOR", StringComparison.OrdinalIgnoreCase))
                            Dispatcher.BeginInvoke(() => SwitchTab("monitor"));
                    });
            }

            if (btn.RequireConfirmation || ButtonModel.IsDestructiveAction(actionType, actionValue))
            {
                ShowConfirmModal(btn.EffectiveLabel, Run);
            }
            else
            {
                Run();
            }
        }

        // ── TAB 1: Side Vertical Touch Volume Fader Docks (1:1 Web Deck) ──────────
        private void QueueVolumeDocksRebuild()
        {
            if (_docksRebuildQueued) return;
            _docksRebuildQueued = true;
            Dispatcher.BeginInvoke(() =>
            {
                _docksRebuildQueued = false;
                if (_activeTab == "panel")
                    RebuildVolumeDocks();
            }, DispatcherPriority.Render);
        }

        private void RebuildVolumeDocks()
        {
            if (VolumeDocksPanel == null) return;
            VolumeDocksPanel.Children.Clear();

            var prof = _vm.SelectedProfile;
            bool showPc = _vm.HasPcVolumeBarInProfile;
            bool showSpotify = _vm.HasSpotifyVolumeBarInProfile;
            bool showVm = _vm.HasVoicemeeterVolumeBarInProfile;
            var customBars = prof?.CustomVolumeBars;
            bool hasCustom = customBars != null && customBars.Count > 0;

            if (!showPc && !showSpotify && !showVm && !hasCustom)
            {
                VolumeDocksScroll.Visibility = Visibility.Collapsed;
                return;
            }

            VolumeDocksScroll.Visibility = Visibility.Visible;

            if (showPc)
            {
                VolumeDocksPanel.Children.Add(CreateVerticalFaderDock(
                    title: "PC",
                    accentHex: "#0A84FF",
                    percent: _vm.PcVolumeLevel,
                    muted: _vm.IsPcMutedLive,
                    onChange: val => _vm.PcVolumeLevel = val,
                    onMute: () =>
                    {
                        _vm.IsPcMutedLive = !_vm.IsPcMutedLive;
                        _vm.MutePcFromBar();
                    }));
            }

            if (showSpotify)
            {
                VolumeDocksPanel.Children.Add(CreateVerticalFaderDock(
                    title: "Spotify",
                    accentHex: "#1DB954",
                    percent: _vm.SpotifyVolumeLevel,
                    muted: _vm.IsSpotifyMutedLive,
                    onChange: val => _vm.SpotifyVolumeLevel = val,
                    onMute: () =>
                    {
                        _vm.IsSpotifyMutedLive = !_vm.IsSpotifyMutedLive;
                        _vm.MuteSpotifyFromBar();
                    }));
            }

            if (showVm)
            {
                VolumeDocksPanel.Children.Add(CreateVerticalFaderDock(
                    title: $"VM {_vm.VoicemeeterDockTargetLabel}",
                    accentHex: "#BF5AF2",
                    percent: _vm.VoicemeeterVolumeLevel,
                    muted: _vm.IsVoicemeeterTargetMuted,
                    onChange: val => _vm.VoicemeeterVolumeLevel = val,
                    onMute: () => _ = _vm.MuteVoicemeeterFromBar(),
                    onTapTitle: () => _ = _vm.CycleVoicemeeterDockTarget()));
            }

            if (hasCustom && customBars != null)
            {
                foreach (var bar in customBars)
                {
                    var captured = bar;
                    VolumeDocksPanel.Children.Add(CreateVerticalFaderDock(
                        title: captured.ShortLabel,
                        accentHex: string.IsNullOrWhiteSpace(captured.Color) ? "#3B82F6" : captured.Color,
                        percent: captured.VolumePercent,
                        muted: captured.Muted,
                        onChange: val => captured.VolumePercent = val,
                        onMute: () => _ = _vm.ToggleCustomVolumeBarMuteAsync(captured)));
                }
            }
        }

        private UIElement CreateVerticalFaderDock(
            string title,
            string accentHex,
            int percent,
            bool muted,
            Action<int> onChange,
            Action onMute,
            Action? onTapTitle = null)
        {
            int clamped = Math.Clamp(percent, 0, 100);
            var accentBrush = ParseBrush(muted ? "#FF453A" : accentHex, "#0A84FF");

            var dock = new Border
            {
                Width = 60,
                Margin = new Thickness(0, 0, 6, 0),
                Padding = new Thickness(6, 8, 6, 8),
                Background = (Brush)FindResource("CardBgBrush"),
                BorderBrush = (Brush)FindResource("HairlineBrush"),
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(12)
            };

            var grid = new Grid();
            grid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            grid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            grid.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
            grid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

            // Title (clickable for Voicemeeter channel cycling)
            var titleTb = new TextBlock
            {
                Text = title,
                FontSize = 10.5,
                FontWeight = FontWeights.SemiBold,
                Foreground = onTapTitle != null ? accentBrush : (Brush)FindResource("TextSecondaryBrush"),
                HorizontalAlignment = HorizontalAlignment.Center,
                TextTrimming = TextTrimming.CharacterEllipsis,
                Cursor = onTapTitle != null ? Cursors.Hand : Cursors.Arrow,
                ToolTip = onTapTitle != null ? "Toca para cambiar canal de Voicemeeter" : title
            };
            if (onTapTitle != null)
            {
                titleTb.MouseLeftButtonUp += (_, e) =>
                {
                    e.Handled = true;
                    onTapTitle();
                };
            }
            Grid.SetRow(titleTb, 0);
            grid.Children.Add(titleTb);

            // Percentage readout
            var valTb = new TextBlock
            {
                Text = $"{clamped}%",
                FontSize = 11.5,
                FontWeight = FontWeights.Bold,
                Foreground = (Brush)FindResource("TextPrimaryBrush"),
                HorizontalAlignment = HorizontalAlignment.Center,
                Margin = new Thickness(0, 2, 0, 6)
            };
            Grid.SetRow(valTb, 1);
            grid.Children.Add(valTb);

            // Vertical Touch Fader Track
            var trackBorder = new Border
            {
                Width = 28,
                MinHeight = 80,
                Background = (Brush)FindResource("SliderWellBgBrush"),
                BorderBrush = (Brush)FindResource("HairlineBrush"),
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(14),
                ClipToBounds = true,
                Cursor = Cursors.Hand,
                HorizontalAlignment = HorizontalAlignment.Center,
                Margin = new Thickness(0, 0, 0, 8)
            };

            var trackGrid = new Grid();
            var topRow = new RowDefinition { Height = new GridLength(Math.Max(0.001, 100 - clamped), GridUnitType.Star) };
            var botRow = new RowDefinition { Height = new GridLength(Math.Max(0.001, clamped), GridUnitType.Star) };
            trackGrid.RowDefinitions.Add(topRow);
            trackGrid.RowDefinitions.Add(botRow);

            var fillRect = new Border
            {
                Background = accentBrush,
                CornerRadius = new CornerRadius(0, 0, 12, 12)
            };
            Grid.SetRow(fillRect, 1);
            trackGrid.Children.Add(fillRect);
            trackBorder.Child = trackGrid;

            DateTime lastSent = DateTime.MinValue;
            void UpdateFromY(double y, bool force)
            {
                double h = Math.Max(1.0, trackBorder.ActualHeight);
                int next = Math.Clamp((int)Math.Round((1.0 - (y / h)) * 100.0), 0, 100);
                topRow.Height = new GridLength(Math.Max(0.001, 100 - next), GridUnitType.Star);
                botRow.Height = new GridLength(Math.Max(0.001, next), GridUnitType.Star);
                valTb.Text = $"{next}%";

                var now = DateTime.UtcNow;
                if (force || (now - lastSent).TotalMilliseconds >= 45 || next == 0 || next == 100)
                {
                    lastSent = now;
                    onChange(next);
                }
            }

            trackBorder.MouseLeftButtonDown += (_, e) =>
            {
                e.Handled = true;
                trackBorder.CaptureMouse();
                UpdateFromY(e.GetPosition(trackBorder).Y, true);
            };
            trackBorder.MouseMove += (_, e) =>
            {
                if (trackBorder.IsMouseCaptured)
                {
                    UpdateFromY(e.GetPosition(trackBorder).Y, false);
                }
            };
            trackBorder.MouseLeftButtonUp += (_, e) =>
            {
                if (trackBorder.IsMouseCaptured)
                {
                    e.Handled = true;
                    UpdateFromY(e.GetPosition(trackBorder).Y, true);
                    trackBorder.ReleaseMouseCapture();
                }
            };

            Grid.SetRow(trackBorder, 2);
            grid.Children.Add(trackBorder);

            // Large Touch Mute Button
            var muteBtn = new Border
            {
                Width = 38,
                Height = 34,
                CornerRadius = new CornerRadius(10),
                Background = muted
                    ? (Brush)FindResource("AppleRedTintBrush")
                    : (Brush)FindResource("DeckWellBgBrush"),
                BorderBrush = muted
                    ? (Brush)FindResource("AppleRedBrush")
                    : (Brush)FindResource("HairlineBrush"),
                BorderThickness = new Thickness(1),
                Cursor = Cursors.Hand,
                HorizontalAlignment = HorizontalAlignment.Center,
                Child = new TextBlock
                {
                    Text = muted ? "🔇" : "🔊",
                    FontSize = 14,
                    HorizontalAlignment = HorizontalAlignment.Center,
                    VerticalAlignment = VerticalAlignment.Center
                }
            };
            muteBtn.MouseLeftButtonUp += (_, e) =>
            {
                e.Handled = true;
                onMute();
            };

            Grid.SetRow(muteBtn, 3);
            grid.Children.Add(muteBtn);

            dock.Child = grid;
            return dock;
        }

        // ── TAB 2: Vector Sparklines (1:1 Web Deck SVG charts) ────────────────────
        private void SparklineCanvas_SizeChanged(object sender, SizeChangedEventArgs e)
        {
            RedrawAllSparklines();
        }

        private void RedrawAllSparklines()
        {
            if (_activeTab != "monitor" || !_vm.HasSystemMetrics) return;
            DrawSparkline(CpuSparklineCanvas, _vm.CpuHistory, _vm.CpuAccentHex);
            if (_vm.GpuAvailable)
                DrawSparkline(GpuSparklineCanvas, _vm.GpuHistory, _vm.GpuAccentHex);
            DrawSparkline(RamSparklineCanvas, _vm.RamHistory, "#BF5AF2");
        }

        private static void DrawSparkline(Canvas? canvas, IReadOnlyList<double> values, string colorHex)
        {
            if (canvas == null) return;
            canvas.Children.Clear();

            double w = canvas.ActualWidth;
            double h = canvas.ActualHeight;
            if (w <= 4 || h <= 4 || values.Count < 2) return;

            var color = ParseColor(colorHex, Colors.DeepSkyBlue);
            const double pad = 4.0;
            var linePoints = new PointCollection(values.Count);
            var areaPoints = new PointCollection(values.Count + 2);

            for (int i = 0; i < values.Count; i++)
            {
                double x = (double)i / (values.Count - 1) * w;
                double clamped = Math.Clamp(values[i], 0, 100);
                double y = h - pad - (clamped / 100.0) * (h - pad * 2);
                var pt = new Point(x, y);
                linePoints.Add(pt);
                areaPoints.Add(pt);
            }
            areaPoints.Add(new Point(w, h));
            areaPoints.Add(new Point(0, h));

            var fillPoly = new Polygon
            {
                Points = areaPoints,
                Fill = new LinearGradientBrush(
                    Color.FromArgb(95, color.R, color.G, color.B),
                    Color.FromArgb(8, color.R, color.G, color.B),
                    90)
            };

            var strokeLine = new Polyline
            {
                Points = linePoints,
                Stroke = new SolidColorBrush(color),
                StrokeThickness = 2.2,
                StrokeLineJoin = PenLineJoin.Round,
                StrokeStartLineCap = PenLineCap.Round,
                StrokeEndLineCap = PenLineCap.Round
            };

            canvas.Children.Add(fillPoly);
            canvas.Children.Add(strokeLine);
        }

        // ── Confirmation Modal & Toast ────────────────────────────────────────────
        private void ShowConfirmModal(string? actionLabel, Action onConfirm)
        {
            _pendingConfirmAction = onConfirm;
            ConfirmTitleText.Text = $"Confirmar: {(string.IsNullOrWhiteSpace(actionLabel) ? "Acción crítica" : actionLabel)}";
            ConfirmOverlay.Visibility = Visibility.Visible;
        }

        private void ConfirmCancel_Click(object sender, RoutedEventArgs e)
        {
            _pendingConfirmAction = null;
            ConfirmOverlay.Visibility = Visibility.Collapsed;
        }

        private void ConfirmOk_Click(object sender, RoutedEventArgs e)
        {
            var action = _pendingConfirmAction;
            _pendingConfirmAction = null;
            ConfirmOverlay.Visibility = Visibility.Collapsed;
            action?.Invoke();
        }

        private void ShowToast(string message)
        {
            if (string.IsNullOrWhiteSpace(message)) return;
            ToastText.Text = message;
            ToastBorder.Visibility = Visibility.Visible;
            _toastTimer.Stop();
            _toastTimer.Start();
        }

        // ── Color Helpers ─────────────────────────────────────────────────────────
        private static Color ParseColor(string? hex, Color fallback)
        {
            if (string.IsNullOrWhiteSpace(hex)) return fallback;
            try
            {
                var trimmed = hex.Trim();
                return (Color)ColorConverter.ConvertFromString(trimmed);
            }
            catch
            {
                return fallback;
            }
        }

        private static SolidColorBrush ParseBrush(string? hex, string fallbackHex)
        {
            var fallback = (Color)ColorConverter.ConvertFromString(fallbackHex);
            var brush = new SolidColorBrush(ParseColor(hex, fallback));
            brush.Freeze();
            return brush;
        }
    }
}
