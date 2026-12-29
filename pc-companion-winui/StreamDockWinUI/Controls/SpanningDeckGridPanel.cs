using System;
using System.Windows;
using System.Windows.Controls;
using Size = System.Windows.Size;

namespace StreamDockWinUI.Controls
{
    /// <summary>
    /// Panel 2D uniforme para el editor de cuadrícula de Stream Dock Pro con soporte
    /// nativo de Row, Column, RowSpan y ColumnSpan en ItemsControl.
    /// </summary>
    public class SpanningDeckGridPanel : System.Windows.Controls.Panel
    {
        public static readonly DependencyProperty RowsProperty =
            DependencyProperty.Register(
                nameof(Rows),
                typeof(int),
                typeof(SpanningDeckGridPanel),
                new FrameworkPropertyMetadata(4, FrameworkPropertyMetadataOptions.AffectsMeasure | FrameworkPropertyMetadataOptions.AffectsArrange));

        public static readonly DependencyProperty ColumnsProperty =
            DependencyProperty.Register(
                nameof(Columns),
                typeof(int),
                typeof(SpanningDeckGridPanel),
                new FrameworkPropertyMetadata(5, FrameworkPropertyMetadataOptions.AffectsMeasure | FrameworkPropertyMetadataOptions.AffectsArrange));

        public static readonly DependencyProperty RowProperty =
            DependencyProperty.RegisterAttached(
                "Row",
                typeof(int),
                typeof(SpanningDeckGridPanel),
                new FrameworkPropertyMetadata(0, FrameworkPropertyMetadataOptions.AffectsParentMeasure | FrameworkPropertyMetadataOptions.AffectsParentArrange));

        public static readonly DependencyProperty ColumnProperty =
            DependencyProperty.RegisterAttached(
                "Column",
                typeof(int),
                typeof(SpanningDeckGridPanel),
                new FrameworkPropertyMetadata(0, FrameworkPropertyMetadataOptions.AffectsParentMeasure | FrameworkPropertyMetadataOptions.AffectsParentArrange));

        public static readonly DependencyProperty RowSpanProperty =
            DependencyProperty.RegisterAttached(
                "RowSpan",
                typeof(int),
                typeof(SpanningDeckGridPanel),
                new FrameworkPropertyMetadata(1, FrameworkPropertyMetadataOptions.AffectsParentMeasure | FrameworkPropertyMetadataOptions.AffectsParentArrange));

        public static readonly DependencyProperty ColumnSpanProperty =
            DependencyProperty.RegisterAttached(
                "ColumnSpan",
                typeof(int),
                typeof(SpanningDeckGridPanel),
                new FrameworkPropertyMetadata(1, FrameworkPropertyMetadataOptions.AffectsParentMeasure | FrameworkPropertyMetadataOptions.AffectsParentArrange));

        public int Rows
        {
            get => (int)GetValue(RowsProperty);
            set => SetValue(RowsProperty, value);
        }

        public int Columns
        {
            get => (int)GetValue(ColumnsProperty);
            set => SetValue(ColumnsProperty, value);
        }

        public static int GetRow(DependencyObject obj) => (int)obj.GetValue(RowProperty);
        public static void SetRow(DependencyObject obj, int value) => obj.SetValue(RowProperty, value);

        public static int GetColumn(DependencyObject obj) => (int)obj.GetValue(ColumnProperty);
        public static void SetColumn(DependencyObject obj, int value) => obj.SetValue(ColumnProperty, value);

        public static int GetRowSpan(DependencyObject obj) => (int)obj.GetValue(RowSpanProperty);
        public static void SetRowSpan(DependencyObject obj, int value) => obj.SetValue(RowSpanProperty, value);

        public static int GetColumnSpan(DependencyObject obj) => (int)obj.GetValue(ColumnSpanProperty);
        public static void SetColumnSpan(DependencyObject obj, int value) => obj.SetValue(ColumnSpanProperty, value);

        protected override Size MeasureOverride(Size availableSize)
        {
            int rows = Math.Max(1, Rows);
            int cols = Math.Max(1, Columns);

            double width = double.IsInfinity(availableSize.Width) ? cols * 110.0 : availableSize.Width;
            double height = double.IsInfinity(availableSize.Height) ? rows * 110.0 : availableSize.Height;
            double cellW = Math.Max(1.0, width / cols);
            double cellH = Math.Max(1.0, height / rows);

            foreach (UIElement child in InternalChildren)
            {
                if (child == null || child.Visibility == Visibility.Collapsed)
                    continue;

                int cs = Math.Clamp(GetColumnSpan(child), 1, cols);
                int rs = Math.Clamp(GetRowSpan(child), 1, rows);
                child.Measure(new Size(cellW * cs, cellH * rs));
            }

            return new Size(width, height);
        }

        protected override Size ArrangeOverride(Size finalSize)
        {
            int rows = Math.Max(1, Rows);
            int cols = Math.Max(1, Columns);

            double cellW = finalSize.Width / cols;
            double cellH = finalSize.Height / rows;

            foreach (UIElement child in InternalChildren)
            {
                if (child == null || child.Visibility == Visibility.Collapsed)
                    continue;

                int r = Math.Clamp(GetRow(child), 0, rows - 1);
                int c = Math.Clamp(GetColumn(child), 0, cols - 1);
                int cs = Math.Clamp(GetColumnSpan(child), 1, cols - c);
                int rs = Math.Clamp(GetRowSpan(child), 1, rows - r);

                double x = c * cellW;
                double y = r * cellH;
                double w = (c + cs >= cols) ? Math.Max(0, finalSize.Width - x) : cs * cellW;
                double h = (r + rs >= rows) ? Math.Max(0, finalSize.Height - y) : rs * cellH;

                child.Arrange(new Rect(x, y, w, h));
            }

            return finalSize;
        }
    }
}
