using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using Adawat.Core.Pdf;

namespace Adawat.App.Windows;

internal sealed class PdfEditorToolbox : Border
{
    private readonly ComboBox fonts = new() { Width = 204, MaxDropDownHeight = 300 };
    private readonly TextBox sizes = new()
    {
        Width = 55, Style = null, TextAlignment = TextAlignment.Center, VerticalContentAlignment = VerticalAlignment.Center,
        Padding = new Thickness(1), Background = Theme.InputSurface, Foreground = Theme.Ink, BorderBrush = Theme.Border
    };
    private readonly StackPanel controls = new();
    private readonly TextBlock target = UI.Text("Select text or a text annotation", 12);
    private readonly Dictionary<string, ToggleButton> toggles = new();
    private readonly ComboBox ink = new() { Width = 99, ToolTip = "Text color" };
    private readonly ComboBox fill = new() { Width = 99, ToolTip = "Highlight / background" };
    private readonly Button enhance = new() { Content = "Enhance All", ToolTip = "Polish text, improve rendering and enable alignment guides" };
    private bool syncing;
    private PdfTextStyle? selected;
    public Action<Func<PdfTextStyle, PdfTextStyle>>? StyleChanged;
    public Action<Func<PdfTextFormat, PdfTextFormat>>? ParagraphChanged;
    public Action<PdfHitMode>? ModeChanged;
    public CheckBox Guides { get; } = new() { Content = "Snap to guides", Foreground = Brushes.WhiteSmoke, Margin = new Thickness(6) };
    public Action? Polish;
    public Action? SelectMode;
    public Action<string>? Tool;
    public bool SizeFocused => sizes.IsKeyboardFocusWithin;

    private readonly Dictionary<string, Button> tools = new();
    public void Activate(string mode)
    {
        foreach (var (name, button) in tools)
            button.Background = name == mode ? new SolidColorBrush(Color.FromRgb(181, 31, 70)) : new SolidColorBrush(Color.FromRgb(51, 53, 65));
    }

    public PdfEditorToolbox(ResourceDictionary theme)
    {
        Width = 250;
        Background = new SolidColorBrush(Color.FromRgb(29, 30, 37));
        BorderBrush = Theme.Hairline;
        BorderThickness = new Thickness(0, 1, 0, 1);
        Padding = new Thickness(10, 6, 10, 6);
        Visibility = Visibility.Visible;
        var rows = new StackPanel();
        Child = new ScrollViewer { Content = rows, VerticalScrollBarVisibility = ScrollBarVisibility.Auto };
        rows.Children.Add(UI.Text("ANNOTATIONS", 11, FontWeights.Bold, Brushes.Silver).Pad(6, 7));
        var top = new UniformGrid { Columns = 2 };
        rows.Children.Add(top);


        void Add(Panel panel, Control control)
        {
            if (control is ButtonBase button)
            {
                button.Style = (Style)theme["EditorAction"];
            }
            control.Height = 29;
            control.Margin = new Thickness(2);
            panel.Children.Add(control);
        }
        var edit = new Button { Content = "Select / Edit", Padding = new Thickness(8, 0, 8, 0) };
        edit.Click += (_, _) => SelectMode?.Invoke();
        tools[""] = edit;
        Add(top, edit);
        enhance.Padding = new Thickness(9, 0, 9, 0);
        enhance.Click += (_, _) => Polish?.Invoke();
        Add(top, enhance);
        var modes = new ComboBox { Width = 118, ItemsSource = Enum.GetValues<PdfHitMode>(), SelectedIndex = 0, ToolTip = "Text hit mode" };
        modes.SelectionChanged += (_, _) => ModeChanged?.Invoke((PdfHitMode)modes.SelectedItem);
        foreach (var name in new[] { "Highlight", "Underline", "Strikeout", "Pen", "Comment", "Text", "Image", "Signature" })
        {
            var button = new Button { Content = name, Padding = new Thickness(6, 0, 6, 0) };
            button.Click += (_, _) => Tool?.Invoke(name);
            tools[name] = button;
            Add(top, button);
        }
        target.Margin = new Thickness(10, 9, 0, 4);
        rows.Children.Add(UI.Text("TEXT  /  PDF POINTS", 11, FontWeights.Bold, Brushes.Silver).Pad(6, 7));
        var modeRow = new DockPanel { Margin = new Thickness(10, 0, 10, 0) };
        DockPanel.SetDock(modes, Dock.Right);
        modeRow.Children.Add(modes);
        modeRow.Children.Add(UI.Text("Select by", 12, FontWeights.Normal, Brushes.Gainsboro));
        rows.Children.Add(modeRow);
        target.Foreground = Brushes.WhiteSmoke;
        rows.Children.Add(target);
        rows.Children.Add(controls);
        rows.Children.Add(Guides);
        fonts.ToolTip = "Font family";
        fonts.ItemsSource = Fonts.SystemFontFamilies.Select(f => f.Source)
            .Where(n => PdfInlineText.Face(n, false, false).TryGetGlyphTypeface(out var face) &&
                face.FontUri.IsFile && Path.GetExtension(face.FontUri.LocalPath).Equals(".ttf", StringComparison.OrdinalIgnoreCase)
                && PdfInlineText.Family(n) == n)
            .Distinct().OrderBy(n => n).ToArray();
        fonts.SelectionChanged += (_, _) =>
        {
            if (!syncing && fonts.SelectedItem is string name) StyleChanged?.Invoke(s => s with { Family = name });
        };
        Add(controls, fonts);
        UniformGrid Group(int columns)
        {
            var group = new UniformGrid { Columns = columns, Width = 208 };
            controls.Children.Add(group);
            return group;
        }
        var sizeRow = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center };
        controls.Children.Add(sizeRow);
        Button Step(string label, double step)
        {
            var button = new Button { Content = UI.Text(label, 16, FontWeights.Bold, Brushes.WhiteSmoke), Style = null, Padding = new Thickness(0), Width = 29, ToolTip = step > 0 ? "Increase size" : "Decrease size" };
            button.Click += (_, _) => StyleChanged?.Invoke(s => s with { Size = Math.Clamp(s.Size + step, 4, 288) });
            return button;
        }
        Add(sizeRow, Step("−", -1));
        sizes.ToolTip = "Font size in points (4–288)";
        var presets = new ComboBox { Width = 63, ToolTip = "Point size presets" };
        presets.ItemsSource = new[] { "pt","6","8","9","10","11","12","14","16","18","20","24","28","32","36","48","60","72","96" };
        presets.SelectedIndex = 0;
        presets.SelectionChanged += (_, _) =>
        {
            if (presets.SelectedIndex <= 0 || syncing) return;
            sizes.Text = (string)presets.SelectedItem;
            CommitSize();
            presets.SelectedIndex = 0;
        };
        sizes.LostKeyboardFocus += (_, _) => CommitSize();
        sizes.PreviewKeyDown += (_, e) =>
        {
            if (e.Key == Key.Enter) { CommitSize(); enhance.Focus(); e.Handled = true; }
            if (e.Key == Key.Escape) { sizes.Text = selected?.Size.ToString("0.##") ?? ""; e.Handled = true; }
        };
        Add(sizeRow, sizes);
        Add(sizeRow, Step("+", 1));
        Add(sizeRow, presets);
        var group = Group(3);
        void Toggle(string name, string tip, Action action)
        {
            var button = new ToggleButton { Content = name, ToolTip = tip, MinWidth = 29, Padding = new Thickness(5,0,5,0) };
            toggles.Add(name, button);
            button.Click += (_, _) => action();
            Add(group, button);
            button.Checked += (_, _) => button.Background = new SolidColorBrush(Color.FromRgb(181, 31, 70));
            button.Unchecked += (_, _) => button.Background = new SolidColorBrush(Color.FromRgb(51, 53, 65));
        }
        Toggle("B", "Bold", () => { var on = selected?.Bold != true; StyleChanged?.Invoke(s => s with { Bold = on }); });
        toggles["B"].FontWeight = FontWeights.Bold;
        Toggle("I", "Italic", () => { var on = selected?.Italic != true; StyleChanged?.Invoke(s => s with { Italic = on }); });
        toggles["I"].FontStyle = FontStyles.Italic;
        Toggle("U", "Underline text", () => { var on = selected?.Underline != true; StyleChanged?.Invoke(s => s with { Underline = on }); });
        toggles["U"].Content = new TextBlock { Text = "U", TextDecorations = TextDecorations.Underline };
        void Palette(ComboBox box, bool background)
        {
            var label = background ? "Fill" : "Ink";
            foreach (var (name, color) in new (string, uint)[] { ("None", 0), ("Black", 0xff000000), ("White", 0xffffffff),
                ("Blue", 0xff185abc), ("Red", 0xffc62828), ("Green", 0xff087751), ("Violet", 0xff6937bd),
                ("Yellow", 0xffffeb59), ("Mint", 0xffb8f4df), ("Sky", 0xffbadeff), ("Rose", 0xffffc4cf) })
            {
                if (color == 0 && !background) continue;
                box.Items.Add(new ComboBoxItem { Content = $"{label} · {name}", Tag = color });
            }
            box.SelectionChanged += (_, _) =>
            {
                if (!syncing && box.SelectedItem is ComboBoxItem { Tag: uint color })
                    StyleChanged?.Invoke(s => background ? s with { Background = color } : s with { Ink = color });
            };
            Add(group, box);
        }
        group = Group(2);
        Palette(ink, false);
        Palette(fill, true);
        group = Group(3);
        foreach (var alignment in Enum.GetValues<PdfAlignment>())
            Toggle(alignment.ToString(), "Align " + alignment, () => ParagraphChanged?.Invoke(f => f with { Alignment = alignment }));
        group = Group(2);
        foreach (var rtl in new[] { false, true })
            Toggle(rtl ? "RTL" : "LTR", rtl ? "Right to left" : "Left to right", () =>
                ParagraphChanged?.Invoke(f => f with { Rtl = rtl, Alignment = rtl ? PdfAlignment.Right : PdfAlignment.Left }));
        Activate("");
        Sync(null, "", 0, false);
    }

    internal static FrameworkElement Annotation(PdfOverlay item, PdfTextFormat format, double width, double height,
        double scale, bool selected)
    {
        var style = format.Default;
        var note = item.Kind == PdfOverlayKind.Comment;
        static Brush Paint(uint argb) => new SolidColorBrush(Color.FromArgb((byte)(argb >> 24), (byte)(argb >> 16),
            (byte)(argb >> 8), (byte)argb));
        var face = PdfInlineText.Face(style.Family, style.Bold, style.Italic);
        var text = new TextBlock
        {
            Text = item.Text, FontFamily = face.FontFamily, FontSize = style.Size * scale,
            FontWeight = face.Weight, FontStyle = face.Style, Foreground = Paint(style.Ink),
            TextDecorations = style.Underline ? TextDecorations.Underline : null,
            Background = note ? null : Paint(style.Background),
            VerticalAlignment = note ? VerticalAlignment.Center : VerticalAlignment.Top,
            FlowDirection = format.Rtl ? FlowDirection.RightToLeft : FlowDirection.LeftToRight
        };
        var container = new Canvas
        {
            Width = item.Width * width, Height = item.Height * height, Background = note ? Paint(style.Background) : Brushes.Transparent,
            ToolTip = "Click to format · double-click to edit", Cursor = Cursors.IBeam,
            FlowDirection = FlowDirection.LeftToRight
        };
        text.Measure(new Size(double.PositiveInfinity, double.PositiveInfinity));
        var inset = note ? 3 * scale : 0;
        Canvas.SetLeft(text, format.Left(inset, container.Width - 2 * inset, text.DesiredSize.Width));
        Canvas.SetTop(text, note ? (container.Height - text.DesiredSize.Height) / 2 : 0);
        container.Children.Add(text);
        if (selected) container.Children.Add(new System.Windows.Shapes.Rectangle
        {
            Width = container.Width, Height = container.Height, Stroke = Brushes.CornflowerBlue,
            StrokeDashArray = new DoubleCollection { 3, 2 }, IsHitTestVisible = false
        });
        return container;
    }

    public void CommitSize()
    {
        if (syncing || selected == null) return;
        if (double.TryParse(sizes.Text, NumberStyles.Float, CultureInfo.CurrentCulture, out var size) && double.IsFinite(size))
        {
            size = Math.Clamp(size, 4, 288);
            if (Math.Abs(selected.Size - size) > .005) StyleChanged?.Invoke(s => s with { Size = size });
        }
        sizes.Text = selected.Size.ToString("0.##");
    }

    public void Sync(PdfTextFormat? format, string label, int start, bool enhanced)
    {
        syncing = true;
        try
        {
            Guides.IsChecked = enhanced;
            enhance.Content = enhanced ? "Polished ✓" : "Enhance All";
            target.Text = format == null ? "Select text or a note" : label;
            controls.IsEnabled = format != null;
            selected = format?.At(start);
            if (selected == null || format == null)
            {
                fonts.SelectedIndex = ink.SelectedIndex = fill.SelectedIndex = -1;
                sizes.Clear();
                foreach (var toggle in toggles.Values) toggle.IsChecked = false;
                return;
            }
            fonts.SelectedItem = selected.Family;
            sizes.Text = selected.Size.ToString("0.##");
            toggles["B"].IsChecked = selected.Bold;
            toggles["I"].IsChecked = selected.Italic;
            toggles["U"].IsChecked = selected.Underline;
            toggles["LTR"].IsChecked = !format.Rtl;
            toggles["RTL"].IsChecked = format.Rtl;
            foreach (var alignment in Enum.GetValues<PdfAlignment>())
                toggles[alignment.ToString()].IsChecked = format.Alignment == alignment;
            void Pick(ComboBox box, uint color, string label)
            {
                var item = box.Items.Cast<ComboBoxItem>().FirstOrDefault(i => (uint)i.Tag == color);
                if (item == null)
                {
                    item = new ComboBoxItem { Content = $"{label} #{color & 0xffffff:X6}", Tag = color };
                    box.Items.Add(item);
                }
                box.SelectedItem = item;
            }
            Pick(ink, selected.Ink, "Ink");
            Pick(fill, selected.Background, "Fill");
        }
        finally { syncing = false; }
    }
}
