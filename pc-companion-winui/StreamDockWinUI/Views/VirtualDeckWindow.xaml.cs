using System.Windows;
using System.Windows.Input;
using StreamDockWinUI.ViewModels;

namespace StreamDockWinUI.Views
{
    public partial class VirtualDeckWindow : Window
    {
        private readonly MainViewModel _vm;

        public VirtualDeckWindow(MainViewModel vm)
        {
            InitializeComponent();
            _vm = vm;
            DataContext = vm;
        }

        private void Header_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
        {
            if (e.LeftButton == MouseButtonState.Pressed)
            {
                DragMove();
            }
        }

        private async void TileButton_Click(object sender, RoutedEventArgs e)
        {
            if (sender is FrameworkElement fe && fe.Tag is ButtonModel btn && btn.IsConfigured)
            {
                await _vm.TestSpecificButton(btn);
            }
        }

        private async void StopSfx_Click(object sender, RoutedEventArgs e)
        {
            await _vm.CycleAudioOutputAsync();
        }

        private void Close_Click(object sender, RoutedEventArgs e)
        {
            Hide();
        }
    }
}
