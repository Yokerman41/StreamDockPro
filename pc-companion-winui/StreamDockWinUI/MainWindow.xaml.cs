using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Drawing;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Input;
using System.Windows.Interop;
using Microsoft.Win32;
using StreamDockWinUI.Services;
using StreamDockWinUI.ViewModels;
using Forms = System.Windows.Forms;
using DragDropEffects = System.Windows.DragDropEffects;
using DragEventArgs = System.Windows.DragEventArgs;
using DataFormats = System.Windows.DataFormats;
using DataObject = System.Windows.DataObject;
using Point = System.Windows.Point;

namespace StreamDockWinUI
{
    public partial class MainWindow : Window
    {
        private const int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
        private const int DWMWA_WINDOW_CORNER_PREFERENCE = 33;
        private const int DWMWCP_ROUND = 2;

        [DllImport("dwmapi.dll", PreserveSig = true)]
        private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);

        private static readonly string ThemePrefPath = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "StreamDockPro",
            "ui_theme.txt");

        private Point? _dragStartPoint;
        private ButtonModel? _draggedButton;
        private Forms.NotifyIcon? _notifyIcon;
        private Forms.ToolStripMenuItem? _trayOpenItem;
        private Forms.ToolStripMenuItem? _trayAutoStartItem;
        private Forms.ToolStripMenuItem? _trayExitItem;
        private bool _isExplicitExit;
        private bool _isDarkTheme = true;

        private const double TargetWidthRatio = 0.635;
        private const double TargetHeightRatio = 0.650;
        private const double IdealAspectRatio = 1.80;
        private const double ComfortMinWidth = 1140.0;
        private const double ComfortMinHeight = 720.0;
        private const double MaxAdaptiveWidth = 1860.0;
        private const double MaxAdaptiveHeight = 1040.0;
        private const double MaxWorkAreaCoverage = 0.92;

        private bool _hasAppliedAdaptiveInitialBounds;

        public MainWindow()
        {
            InitializeComponent();
            ApplyAdaptiveWindowBounds(SystemParameters.WorkArea, recenter: true);
            InitializeSystemTray();
            LoadSavedTheme();
            LocalizationService.LanguageChanged += OnLanguageChanged;
            SystemEvents.DisplaySettingsChanged += OnDisplaySettingsChanged;
            PreviewKeyDown += MainWindow_PreviewKeyDown;
            SourceInitialized += MainWindow_SourceInitialized;
            StateChanged += MainWindow_StateChanged;
        }

        private void OnLanguageChanged(object? sender, EventArgs e)
        {
            Dispatcher.Invoke(() =>
            {
                UpdateThemeToggleVisual();
                RefreshTrayLocalization();
            });
        }

        private void OnDisplaySettingsChanged(object? sender, EventArgs e)
        {
            Dispatcher.Invoke(() =>
            {
                if (WindowState == WindowState.Maximized) return;
                var workArea = GetCurrentMonitorWorkAreaDip();
                ClampWindowToWorkArea(workArea);
            });
        }

        private void MainWindow_SourceInitialized(object? sender, EventArgs e)
        {
            ApplyNativeWindowChromeAttributes();
            if (!_hasAppliedAdaptiveInitialBounds)
            {
                _hasAppliedAdaptiveInitialBounds = true;
                var workArea = GetCurrentMonitorWorkAreaDip();
                ApplyAdaptiveWindowBounds(workArea, recenter: true);
            }
        }

        /// <summary>
        /// Obtiene el área útil (sin barra de tareas) del monitor actual en DIPs de WPF,
        /// respetando el escalado DPI real de cada pantalla.
        /// </summary>
        private Rect GetCurrentMonitorWorkAreaDip()
        {
            try
            {
                var hwnd = new WindowInteropHelper(this).Handle;
                var screen = hwnd != IntPtr.Zero
                    ? Forms.Screen.FromHandle(hwnd)
                    : Forms.Screen.FromPoint(Forms.Cursor.Position);

                var areaPx = screen.WorkingArea;
                var source = PresentationSource.FromVisual(this);
                if (source?.CompositionTarget != null)
                {
                    var fromDevice = source.CompositionTarget.TransformFromDevice;
                    var topLeft = fromDevice.Transform(new Point(areaPx.Left, areaPx.Top));
                    var bottomRight = fromDevice.Transform(new Point(areaPx.Right, areaPx.Bottom));
                    return new Rect(topLeft, bottomRight);
                }
            }
            catch
            {
                // Fallback a área útil del monitor principal
            }

            return SystemParameters.WorkArea;
        }

        /// <summary>
        /// Calcula un tamaño de ventana proporcional a la pantalla (~63.5% ancho × ~65% alto útil,
        /// relación ~1.80 como referencia en 27" 1440p) y se adapta con seguridad a resoluciones
        /// desde portátiles 768p/1080p hasta monitores 1440p, ultrawide y 4K.
        /// </summary>
        private void ApplyAdaptiveWindowBounds(Rect workArea, bool recenter)
        {
            if (workArea.Width <= 0 || workArea.Height <= 0) return;

            double maxAllowedW = Math.Max(820.0, Math.Floor(workArea.Width * MaxWorkAreaCoverage));
            double maxAllowedH = Math.Max(560.0, Math.Floor(workArea.Height * MaxWorkAreaCoverage));

            double rawH = workArea.Height * TargetHeightRatio;
            double rawW = Math.Min(workArea.Width * TargetWidthRatio, rawH * IdealAspectRatio);

            double targetW = Math.Clamp(
                Math.Max(rawW, ComfortMinWidth),
                820.0,
                Math.Min(maxAllowedW, MaxAdaptiveWidth));
            double targetH = Math.Clamp(
                Math.Max(rawH, ComfortMinHeight),
                560.0,
                Math.Min(maxAllowedH, MaxAdaptiveHeight));

            MinWidth = Math.Min(1020.0, maxAllowedW);
            MinHeight = Math.Min(660.0, maxAllowedH);
            Width = Math.Round(targetW);
            Height = Math.Round(targetH);

            if (recenter)
            {
                Left = Math.Round(workArea.Left + (workArea.Width - Width) / 2.0);
                Top = Math.Round(workArea.Top + (workArea.Height - Height) / 2.0);
            }
        }

        private void ClampWindowToWorkArea(Rect workArea)
        {
            if (workArea.Width <= 0 || workArea.Height <= 0) return;

            double maxAllowedW = Math.Max(820.0, Math.Floor(workArea.Width * MaxWorkAreaCoverage));
            double maxAllowedH = Math.Max(560.0, Math.Floor(workArea.Height * MaxWorkAreaCoverage));

            MinWidth = Math.Min(1020.0, maxAllowedW);
            MinHeight = Math.Min(660.0, maxAllowedH);

            if (Width > workArea.Width) Width = Math.Round(maxAllowedW);
            if (Height > workArea.Height) Height = Math.Round(maxAllowedH);

            if (Left < workArea.Left || Left + Width > workArea.Right)
            {
                Left = Math.Round(workArea.Left + Math.Max(0, (workArea.Width - Width) / 2.0));
            }
            if (Top < workArea.Top || Top + Height > workArea.Bottom)
            {
                Top = Math.Round(workArea.Top + Math.Max(0, (workArea.Height - Height) / 2.0));
            }
        }

        private void ApplyNativeWindowChromeAttributes()
        {
            try
            {
                var hwnd = new WindowInteropHelper(this).Handle;
                if (hwnd == IntPtr.Zero) return;

                int cornerPreference = DWMWCP_ROUND;
                DwmSetWindowAttribute(hwnd, DWMWA_WINDOW_CORNER_PREFERENCE, ref cornerPreference, sizeof(int));

                int darkMode = _isDarkTheme ? 1 : 0;
                DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, ref darkMode, sizeof(int));
            }
            catch
            {
                // Ignorar en versiones de Windows anteriores a Win 11
            }
        }

        private void MainWindow_StateChanged(object? sender, EventArgs e)
        {
            if (RootWindowBorder == null) return;

            if (WindowState == WindowState.Maximized)
            {
                RootWindowBorder.Margin = new Thickness(7);
                RootWindowBorder.CornerRadius = new CornerRadius(0);
                RootWindowBorder.BorderThickness = new Thickness(0);
            }
            else
            {
                RootWindowBorder.Margin = new Thickness(0);
                RootWindowBorder.CornerRadius = new CornerRadius(14);
                RootWindowBorder.BorderThickness = new Thickness(1);
            }
        }

        private void LoadSavedTheme()
        {
            try
            {
                if (File.Exists(ThemePrefPath))
                {
                    var saved = File.ReadAllText(ThemePrefPath).Trim();
                    ApplyTheme(!string.Equals(saved, "light", StringComparison.OrdinalIgnoreCase), persist: false);
                    return;
                }
            }
            catch
            {
            }

            UpdateThemeToggleVisual();
        }

        private void ApplyTheme(bool isDark, bool persist)
        {
            _isDarkTheme = isDark;
            var merged = System.Windows.Application.Current.Resources.MergedDictionaries;
            var themeUri = new Uri(isDark ? "Themes/MacDark.xaml" : "Themes/MacLight.xaml", UriKind.Relative);
            var newDict = new ResourceDictionary { Source = themeUri };

            if (merged.Count > 0)
            {
                merged[0] = newDict;
            }
            else
            {
                merged.Add(newDict);
            }

            UpdateThemeToggleVisual();
            ApplyNativeWindowChromeAttributes();

            if (persist)
            {
                try
                {
                    var dir = Path.GetDirectoryName(ThemePrefPath);
                    if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
                    File.WriteAllText(ThemePrefPath, isDark ? "dark" : "light");
                }
                catch
                {
                }
            }
        }

        private void UpdateThemeToggleVisual()
        {
            if (ThemeToggleButton == null) return;
            ThemeToggleButton.Content = _isDarkTheme ? "☀️" : "🌙";
            ThemeToggleButton.ToolTip = _isDarkTheme
                ? LocalizationService.Get("Str_TooltipThemeLight", "Switch to light mode")
                : LocalizationService.Get("Str_TooltipThemeDark", "Switch to dark mode");
        }

        private void ToggleTheme_Click(object sender, RoutedEventArgs e)
        {
            ApplyTheme(!_isDarkTheme, persist: true);
        }

        private void TrafficClose_Click(object sender, RoutedEventArgs e)
        {
            Close();
        }

        private void TrafficMinimize_Click(object sender, RoutedEventArgs e)
        {
            WindowState = WindowState.Minimized;
        }

        private void TrafficMaximize_Click(object sender, RoutedEventArgs e)
        {
            WindowState = WindowState == WindowState.Maximized
                ? WindowState.Normal
                : WindowState.Maximized;
        }

        private void InitializeSystemTray()
        {
            try
            {
                System.Drawing.Icon? trayIcon = null;
                var iconPath = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "app_icon.ico");
                if (File.Exists(iconPath))
                {
                    trayIcon = new System.Drawing.Icon(iconPath);
                }
                else
                {
                    var exePath = Environment.ProcessPath;
                    if (!string.IsNullOrEmpty(exePath) && File.Exists(exePath))
                    {
                        trayIcon = System.Drawing.Icon.ExtractAssociatedIcon(exePath);
                    }
                }

                var contextMenu = new Forms.ContextMenuStrip();
                _trayOpenItem = new Forms.ToolStripMenuItem(LocalizationService.Get("Str_TrayOpen", "Open Stream Dock Pro"));
                _trayOpenItem.Font = new Font(_trayOpenItem.Font, System.Drawing.FontStyle.Bold);
                _trayOpenItem.Click += (_, _) => RestoreFromTray();

                _trayAutoStartItem = new Forms.ToolStripMenuItem(LocalizationService.Get("Str_TrayAutoStart", "Start automatically with Windows"));
                _trayAutoStartItem.Click += (_, _) =>
                {
                    Dispatcher.Invoke(() =>
                    {
                        if (DataContext is MainViewModel vm)
                        {
                            vm.IsStartWithWindowsEnabled = !vm.IsStartWithWindowsEnabled;
                            _trayAutoStartItem.Checked = vm.IsStartWithWindowsEnabled;
                        }
                    });
                };

                contextMenu.Opening += (_, _) =>
                {
                    RefreshTrayLocalization();
                    if (DataContext is MainViewModel vm && _trayAutoStartItem != null)
                    {
                        _trayAutoStartItem.Checked = vm.IsStartWithWindowsEnabled;
                    }
                };

                _trayExitItem = new Forms.ToolStripMenuItem(LocalizationService.Get("Str_TrayExit", "Exit completely (Stop Server)"));
                _trayExitItem.Click += (_, _) =>
                {
                    _isExplicitExit = true;
                    LocalizationService.LanguageChanged -= OnLanguageChanged;
                    SystemEvents.DisplaySettingsChanged -= OnDisplaySettingsChanged;
                    _notifyIcon?.Dispose();
                    if (DataContext is MainViewModel vm)
                    {
                        vm.Dispose();
                    }
                    App.StopRustServer();
                    System.Windows.Application.Current.Shutdown();
                };

                contextMenu.Items.Add(_trayOpenItem);
                contextMenu.Items.Add(_trayAutoStartItem);
                contextMenu.Items.Add(new Forms.ToolStripSeparator());
                contextMenu.Items.Add(_trayExitItem);

                _notifyIcon = new Forms.NotifyIcon
                {
                    Icon = trayIcon ?? SystemIcons.Application,
                    Text = LocalizationService.Get("Str_TrayTooltip", "Stream Dock Pro (Server Running)"),
                    Visible = true,
                    ContextMenuStrip = contextMenu
                };
                _notifyIcon.DoubleClick += (_, _) => RestoreFromTray();
            }
            catch
            {
            }
        }

        private void RefreshTrayLocalization()
        {
            if (_trayOpenItem != null) _trayOpenItem.Text = LocalizationService.Get("Str_TrayOpen", "Open Stream Dock Pro");
            if (_trayAutoStartItem != null) _trayAutoStartItem.Text = LocalizationService.Get("Str_TrayAutoStart", "Start automatically with Windows");
            if (_trayExitItem != null) _trayExitItem.Text = LocalizationService.Get("Str_TrayExit", "Exit completely (Stop Server)");
            if (_notifyIcon != null)
            {
                var tip = LocalizationService.Get("Str_TrayTooltip", "Stream Dock Pro");
                _notifyIcon.Text = tip.Length > 63 ? tip.Substring(0, 63) : tip;
            }
        }

        private void RestoreFromTray()
        {
            Show();
            WindowState = WindowState.Normal;
            Activate();
        }

        private void MinimizeToTray_Click(object sender, RoutedEventArgs e)
        {
            Hide();
            _notifyIcon?.ShowBalloonTip(
                2000,
                LocalizationService.Get("Str_TrayBalloonTitle", "Stream Dock Pro"),
                LocalizationService.Get("Str_TrayBalloonBody", "Running in the background."),
                Forms.ToolTipIcon.Info
            );
        }

        protected override void OnClosing(CancelEventArgs e)
        {
            if (!_isExplicitExit && _notifyIcon != null)
            {
                e.Cancel = true;
                Hide();
                _notifyIcon.ShowBalloonTip(
                    2000,
                    LocalizationService.Get("Str_TrayBalloonTitle", "Stream Dock Pro"),
                    LocalizationService.Get("Str_TrayBalloonBody", "Running in the background."),
                    Forms.ToolTipIcon.Info
                );
                return;
            }

            LocalizationService.LanguageChanged -= OnLanguageChanged;
            SystemEvents.DisplaySettingsChanged -= OnDisplaySettingsChanged;
            if (DataContext is MainViewModel vm)
            {
                vm.Dispose();
            }
            _notifyIcon?.Dispose();
            base.OnClosing(e);
            if (!e.Cancel)
            {
                System.Windows.Application.Current.Shutdown();
            }
        }

        private void MainWindow_PreviewKeyDown(object sender, System.Windows.Input.KeyEventArgs e)
        {
            if (DataContext is not MainViewModel vm)
                return;

            var key = e.Key == Key.System ? e.SystemKey : e.Key;

            if (!vm.IsRecordingHotkey)
            {
                // Atajos de teclado productivos del Editor (evitando interceptar cuando se escribe en un TextBox)
                bool isTextInputFocused = Keyboard.FocusedElement is System.Windows.Controls.Primitives.TextBoxBase;
                var modifiers = Keyboard.Modifiers;

                if (modifiers == ModifierKeys.Control && key == Key.S)
                {
                    e.Handled = true;
                    _ = vm.SaveButtonConfiguration();
                    return;
                }

                if (!isTextInputFocused)
                {
                    if (modifiers == ModifierKeys.Control && key == Key.C)
                    {
                        e.Handled = true;
                        vm.CopyButton(vm.SelectedButton);
                        return;
                    }
                    if (modifiers == ModifierKeys.Control && key == Key.V && vm.HasClipboardButton)
                    {
                        e.Handled = true;
                        _ = vm.PasteButton(vm.SelectedButton);
                        return;
                    }
                    if (modifiers == ModifierKeys.None && key == Key.Delete && vm.SelectedButton?.IsConfigured == true)
                    {
                        e.Handled = true;
                        _ = vm.DeleteButtonConfiguration();
                        return;
                    }
                    if (modifiers == ModifierKeys.None && key == Key.Escape && vm.MovingButton != null)
                    {
                        e.Handled = true;
                        vm.MovingButton.IsMoving = false;
                        vm.MovingButton = null;
                        vm.StatusMessage = "Movimiento cancelado";
                        return;
                    }
                }
                return;
            }

            e.Handled = true;

            if (key == Key.Escape)
            {
                vm.ToggleHotkeyRecording();
                return;
            }

            // Ignorar si solo se ha presionado una tecla modificadora esperando la tecla final
            if (key == Key.LeftCtrl || key == Key.RightCtrl ||
                key == Key.LeftAlt || key == Key.RightAlt ||
                key == Key.LeftShift || key == Key.RightShift ||
                key == Key.LWin || key == Key.RWin)
            {
                return;
            }

            var parts = new List<string>();
            var mods = Keyboard.Modifiers;
            if (mods.HasFlag(ModifierKeys.Control)) parts.Add("CTRL");
            if (mods.HasFlag(ModifierKeys.Alt)) parts.Add("ALT");
            if (mods.HasFlag(ModifierKeys.Shift)) parts.Add("SHIFT");
            if (mods.HasFlag(ModifierKeys.Windows)) parts.Add("WIN");

            string keyName = key switch
            {
                >= Key.D0 and <= Key.D9 => ((char)('0' + (key - Key.D0))).ToString(),
                >= Key.NumPad0 and <= Key.NumPad9 => ((char)('0' + (key - Key.NumPad0))).ToString(),
                Key.Return => "ENTER",
                Key.Back => "BACKSPACE",
                Key.Space => "SPACE",
                Key.Prior => "PAGEUP",
                Key.Next => "PAGEDOWN",
                _ => key.ToString().ToUpperInvariant()
            };

            parts.Add(keyName);
            vm.ApplyRecordedHotkey(string.Join("+", parts));
        }

        private void Button_PreviewMouseLeftButtonDown(object sender, MouseButtonEventArgs e)
        {
            _dragStartPoint = e.GetPosition(null);
            if (sender is FrameworkElement element && element.DataContext is ButtonModel buttonModel)
            {
                _draggedButton = buttonModel;
            }
        }

        private void Button_PreviewMouseMove(object sender, System.Windows.Input.MouseEventArgs e)
        {
            if (e.LeftButton == MouseButtonState.Pressed && _dragStartPoint.HasValue && _draggedButton != null)
            {
                Point currentPos = e.GetPosition(null);
                Vector diff = _dragStartPoint.Value - currentPos;

                if (Math.Abs(diff.X) > SystemParameters.MinimumHorizontalDragDistance ||
                    Math.Abs(diff.Y) > SystemParameters.MinimumVerticalDragDistance)
                {
                    var btnToDrag = _draggedButton;
                    _dragStartPoint = null;
                    _draggedButton = null;

                    if (sender is DependencyObject depObj)
                    {
                        var data = new DataObject("StreamDockButton", btnToDrag);
                        DragDrop.DoDragDrop(depObj, data, DragDropEffects.Move);
                    }
                }
            }
        }

        private void Button_PreviewMouseLeftButtonUp(object sender, MouseButtonEventArgs e)
        {
            _dragStartPoint = null;
            _draggedButton = null;
        }

        private void Button_PreviewDragEnter(object sender, DragEventArgs e)
        {
            if (sender is FrameworkElement targetEl && targetEl.DataContext is ButtonModel targetBtn)
            {
                if (e.Data.GetDataPresent("StreamDockButton") || e.Data.GetDataPresent(DataFormats.FileDrop))
                {
                    targetBtn.IsDropTarget = true;
                }
            }
        }

        private void Button_PreviewDragLeave(object sender, DragEventArgs e)
        {
            if (sender is FrameworkElement targetEl && targetEl.DataContext is ButtonModel targetBtn)
            {
                targetBtn.IsDropTarget = false;
            }
        }

        private void Button_PreviewDragOver(object sender, DragEventArgs e)
        {
            if (e.Data.GetDataPresent("StreamDockButton"))
            {
                e.Effects = DragDropEffects.Move;
            }
            else if (e.Data.GetDataPresent(DataFormats.FileDrop))
            {
                e.Effects = DragDropEffects.Copy;
            }
            else
            {
                e.Effects = DragDropEffects.None;
            }
            e.Handled = true;
        }

        private async void Button_Drop(object sender, DragEventArgs e)
        {
            if (sender is FrameworkElement dropEl && dropEl.DataContext is ButtonModel dropBtn)
            {
                dropBtn.IsDropTarget = false;
            }

            if (e.Data.GetDataPresent("StreamDockButton"))
            {
                if (e.Data.GetData("StreamDockButton") is ButtonModel sourceBtn &&
                    sender is FrameworkElement targetEl &&
                    targetEl.DataContext is ButtonModel targetBtn &&
                    DataContext is MainViewModel vm)
                {
                    await vm.SwapButtonsDirectAsync(sourceBtn, targetBtn);
                }
                return;
            }

            if (e.Data.GetDataPresent(DataFormats.FileDrop))
            {
                var files = (string[])e.Data.GetData(DataFormats.FileDrop);
                if (files != null && files.Length > 0)
                {
                    var filePath = files[0];
                    var fileName = Path.GetFileNameWithoutExtension(filePath);

                    if (sender is FrameworkElement element && element.DataContext is ButtonModel buttonModel)
                    {
                        buttonModel.Label = fileName;
                        buttonModel.ActionType = "LAUNCH_APP";
                        buttonModel.ActionValue = filePath;
                        buttonModel.BackgroundColor = "#2A2A3C";
                        buttonModel.TryExtractIcon(filePath);

                        if (DataContext is MainViewModel mainViewModel)
                        {
                            mainViewModel.SelectButton(buttonModel);
                            await mainViewModel.SaveButtonConfiguration();
                            mainViewModel.StatusMessage = $"✓ Botón #{buttonModel.Position + 1} configurado con icono e imagen: '{fileName}'";
                        }
                    }
                }
            }
        }
    }
}
