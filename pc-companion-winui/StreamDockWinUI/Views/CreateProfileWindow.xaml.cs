using System;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using KeyEventArgs = System.Windows.Input.KeyEventArgs;
using OpenFileDialog = Microsoft.Win32.OpenFileDialog;

namespace StreamDockWinUI.Views
{
    public partial class CreateProfileWindow : Window
    {
        private const int MinGrid = 1;
        private const int MaxGrid = 8;

        public string ProfileName => ProfileNameTextBox.Text.Trim();
        public int GridRows { get; private set; } = 4;
        public int GridCols { get; private set; } = 5;
        public string? AutoSwitchProcess =>
            string.IsNullOrWhiteSpace(AutoProcessTextBox.Text) ? null : AutoProcessTextBox.Text.Trim();

        public CreateProfileWindow(string defaultName, int initialRows = 4, int initialCols = 5)
        {
            InitializeComponent();
            ProfileNameTextBox.Text = defaultName;
            GridRows = Math.Clamp(initialRows, MinGrid, MaxGrid);
            GridCols = Math.Clamp(initialCols, MinGrid, MaxGrid);
            UpdateGridPreview();

            Loaded += (_, _) =>
            {
                ProfileNameTextBox.Focus();
                ProfileNameTextBox.SelectAll();
            };
        }

        private void UpdateGridPreview()
        {
            RowsValueText.Text = GridRows.ToString();
            ColsValueText.Text = GridCols.ToString();

            int total = GridRows * GridCols;
            TotalButtonsBadge.Text = total == 1
                ? Services.LocalizationService.Get("Str_OneButton", "1 button")
                : string.Format(Services.LocalizationService.Get("Str_NButtonsFormat", "{0} buttons"), total);

            PreviewGrid.Rows = GridRows;
            PreviewGrid.Columns = GridCols;
            PreviewGrid.Children.Clear();

            var tileBg = TryFindResource("CardBgBrush") as System.Windows.Media.Brush ?? new SolidColorBrush(System.Windows.Media.Color.FromRgb(42, 42, 52));
            var tileBorder = TryFindResource("SubtleBorderBrush") as System.Windows.Media.Brush ?? new SolidColorBrush(System.Windows.Media.Color.FromRgb(75, 75, 90));

            for (int i = 0; i < total; i++)
            {
                PreviewGrid.Children.Add(new Border
                {
                    Margin = new Thickness(2),
                    CornerRadius = new CornerRadius(4),
                    Background = tileBg,
                    BorderBrush = tileBorder,
                    BorderThickness = new Thickness(1)
                });
            }
        }

        private void Header_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
        {
            if (e.LeftButton == MouseButtonState.Pressed)
            {
                DragMove();
            }
        }

        private void DecreaseRows_Click(object sender, RoutedEventArgs e)
        {
            if (GridRows > MinGrid)
            {
                GridRows--;
                UpdateGridPreview();
            }
        }

        private void IncreaseRows_Click(object sender, RoutedEventArgs e)
        {
            if (GridRows < MaxGrid)
            {
                GridRows++;
                UpdateGridPreview();
            }
        }

        private void DecreaseCols_Click(object sender, RoutedEventArgs e)
        {
            if (GridCols > MinGrid)
            {
                GridCols--;
                UpdateGridPreview();
            }
        }

        private void IncreaseCols_Click(object sender, RoutedEventArgs e)
        {
            if (GridCols < MaxGrid)
            {
                GridCols++;
                UpdateGridPreview();
            }
        }

        private void PresetSize_Click(object sender, RoutedEventArgs e)
        {
            if (sender is FrameworkElement el && el.Tag is string tag)
            {
                var parts = tag.Split('x', 'X');
                if (parts.Length == 2 &&
                    int.TryParse(parts[0], out int r) &&
                    int.TryParse(parts[1], out int c))
                {
                    GridRows = Math.Clamp(r, MinGrid, MaxGrid);
                    GridCols = Math.Clamp(c, MinGrid, MaxGrid);
                    UpdateGridPreview();
                }
            }
        }

        private void BrowseProcess_Click(object sender, RoutedEventArgs e)
        {
            var dlg = new OpenFileDialog
            {
                Title = "Seleccionar programa o juego para Auto-Cambiar a este perfil",
                Filter = "Ejecutables (*.exe)|*.exe|Todos los archivos (*.*)|*.*"
            };
            if (dlg.ShowDialog(this) == true)
            {
                AutoProcessTextBox.Text = Path.GetFileName(dlg.FileName);
            }
        }

        private void Create_Click(object sender, RoutedEventArgs e)
        {
            if (string.IsNullOrWhiteSpace(ProfileNameTextBox.Text))
            {
                System.Windows.MessageBox.Show(
                    this,
                    "Escribe un nombre para el nuevo perfil.",
                    "Nombre requerido",
                    MessageBoxButton.OK,
                    MessageBoxImage.Warning);
                ProfileNameTextBox.Focus();
                return;
            }

            DialogResult = true;
            Close();
        }

        private void Cancel_Click(object sender, RoutedEventArgs e)
        {
            DialogResult = false;
            Close();
        }

        private void Window_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Escape)
            {
                Cancel_Click(sender, e);
            }
            else if (e.Key == Key.Enter)
            {
                Create_Click(sender, e);
            }
        }
    }
}
