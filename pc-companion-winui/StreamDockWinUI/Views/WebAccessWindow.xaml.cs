using System.Linq;
using System.Windows;
using System.Windows.Input;
using StreamDockWinUI.ViewModels;
using DataFormats = System.Windows.DataFormats;
using DataObjectPastingEventArgs = System.Windows.DataObjectPastingEventArgs;
using KeyEventArgs = System.Windows.Input.KeyEventArgs;

namespace StreamDockWinUI.Views
{
    public partial class WebAccessWindow : Window
    {
        public WebAccessWindow(MainViewModel viewModel)
        {
            InitializeComponent();
            DataContext = viewModel;
            viewModel.IsEditingWebPin = false;
            viewModel.WebPinValidationError = string.Empty;
        }

        private void Header_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
        {
            if (e.LeftButton == MouseButtonState.Pressed)
            {
                DragMove();
            }
        }

        private void Close_Click(object sender, RoutedEventArgs e)
        {
            Close();
        }

        private void Window_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Escape)
            {
                Close();
            }
        }

        private void PinTextBox_PreviewTextInput(object sender, TextCompositionEventArgs e)
        {
            e.Handled = string.IsNullOrEmpty(e.Text) || !e.Text.All(char.IsDigit);
        }

        private void PinTextBox_Pasting(object sender, DataObjectPastingEventArgs e)
        {
            if (!e.DataObject.GetDataPresent(DataFormats.Text))
            {
                e.CancelCommand();
                return;
            }
            var pasted = e.DataObject.GetData(DataFormats.Text) as string ?? string.Empty;
            if (!pasted.All(char.IsDigit))
            {
                e.CancelCommand();
            }
        }

        private void SetupPinTextBox_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Enter && DataContext is MainViewModel vm && vm.RegisterWebDeviceCommand.CanExecute(null))
            {
                vm.RegisterWebDeviceCommand.Execute(null);
            }
        }

        private void EditPinTextBox_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Enter && DataContext is MainViewModel vm && vm.SaveUpdatedWebPinCommand.CanExecute(null))
            {
                vm.SaveUpdatedWebPinCommand.Execute(null);
            }
        }
    }
}
