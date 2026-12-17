using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Data;
using System.Windows.Documents;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Shell;
using Adawat.Core;

namespace Adawat.App;

/// <summary>Small builders and shared styles for the controls every Windows window uses.</summary>
public static class UI
{
    public static void RefreshTheme(Application application, Color previousInk, Color previousMuted)
    {
        Styles.Clear();
        InstallGlobalStyles(application);
        foreach (Window window in application.Windows)
        {
            if (window is ToolWindow || window is Adawat.App.Wheel.WheelWindow)
                window.Background = Brushes.Transparent;
            else
                window.Background = Theme.Surface;
            window.Foreground = Theme.Ink;
            window.FlowDirection = Theme.Direction;
            window.FontFamily = Theme.Font;
            RefreshVisualTree(window, previousInk, previousMuted, application);
            if (window is ToolWindow)
            {
                var handle = new WindowInteropHelper(window).Handle;
                if (handle != IntPtr.Zero)
                {
                    var dark = Theme.IsDark ? 1 : 0;
                    Native.DwmSetWindowAttribute(handle, Native.DWMWA_USE_IMMERSIVE_DARK_MODE, ref dark, sizeof(int));
                }
            }
        }
    }

    private static void RefreshVisualTree(DependencyObject root, Color previousInk, Color previousMuted, Application application)
    {
        if (root is Border border && border.Tag is Action refreshBorder)
            refreshBorder();
        if (root is TextBlock rootText)
        {
            if (rootText.Foreground is SolidColorBrush foreground)
            {
                if (foreground.Color == previousInk) rootText.Foreground = Theme.Ink;
                else if (foreground.Color == previousMuted) rootText.Foreground = Theme.Muted;
            }
        }
        if (root is Control control)
        {
            if (control.Foreground is SolidColorBrush foreground)
            {
                if (foreground.Color == previousInk) control.Foreground = Theme.Ink;
                else if (foreground.Color == previousMuted) control.Foreground = Theme.Muted;
            }
            if (control is TextBox || control is ComboBox || control is CheckBox || control is MenuItem)
            {
                control.Foreground = Theme.Ink;
                if (control is ComboBox combo)
                {
                    combo.Style = application.Resources[typeof(ComboBox)] as Style ?? combo.Style;
                    combo.Background = Theme.InputSurface;
                    combo.BorderBrush = Theme.Border;
                    combo.Foreground = Theme.Ink;
                }
            }
            if (control is Button button)
            {
                var primary = button.Tag is true;
                button.Style = ButtonStyle(primary);
                button.ClearValue(Control.ForegroundProperty);
                foreach (var text in FindTextBlocks(button))
                    text.Foreground = primary ? Theme.OnAccent : Theme.Ink;
            }
        }
        for (var index = 0; index < VisualTreeHelper.GetChildrenCount(root); index++)
        {
            RefreshVisualTree(VisualTreeHelper.GetChild(root, index), previousInk, previousMuted, application);
        }
    }

    private static IEnumerable<TextBlock> FindTextBlocks(DependencyObject root)
    {
        if (root is TextBlock text) yield return text;
        for (var index = 0; index < VisualTreeHelper.GetChildrenCount(root); index++)
            foreach (var child in FindTextBlocks(VisualTreeHelper.GetChild(root, index)))
                yield return child;
    }

    public static void InstallGlobalStyles(Application application)
    {
        var resources = application.Resources;
        resources[typeof(TextBox)] = StyleFor(typeof(TextBox),
            new Setter(Control.ForegroundProperty, Theme.Ink),
            new Setter(Control.BackgroundProperty, Theme.InputSurface),
            new Setter(Control.BorderBrushProperty, Theme.Border),
            new Setter(Control.PaddingProperty, new Thickness(4)),
            new Setter(TextBoxBase.CaretBrushProperty, Theme.Accent),
            new Setter(TextBoxBase.SelectionBrushProperty, Theme.AccentSoft));
        resources[typeof(ComboBox)] = ComboBoxStyle();
        resources[typeof(ComboBoxItem)] = ComboBoxItemStyle();
        resources[typeof(CheckBox)] = StyleFor(typeof(CheckBox),
            new Setter(Control.ForegroundProperty, Theme.Ink));
        resources[typeof(Slider)] = StyleFor(typeof(Slider),
            new Setter(Control.ForegroundProperty, Theme.Accent),
            new Setter(Control.BackgroundProperty, Theme.GlassGradient(Theme.IsDark)),
            new Setter(Control.BorderBrushProperty, Theme.RimBrush(Theme.IsDark)));
        resources[typeof(ProgressBar)] = StyleFor(typeof(ProgressBar),
            new Setter(Control.ForegroundProperty, Theme.Accent),
            new Setter(Control.BackgroundProperty, Theme.ButtonFill));
        resources[typeof(ContextMenu)] = ContextMenuStyle();
        resources[typeof(MenuItem)] = MenuItemStyle();
        resources[typeof(Separator)] = SeparatorStyle();
        resources[typeof(ToolTip)] = StyleFor(typeof(ToolTip),
            new Setter(Control.ForegroundProperty, Theme.Ink),
            new Setter(Control.BackgroundProperty, Theme.MenuSurface),
            new Setter(Control.BorderBrushProperty, Theme.MenuBorder),
            new Setter(Control.BorderThicknessProperty, new Thickness(1)),
            new Setter(Control.PaddingProperty, new Thickness(8, 5, 8, 5)),
            new Setter(Control.FontFamilyProperty, Theme.Font));
    }

    private static Style ComboBoxStyle()
    {
        var template = new ControlTemplate(typeof(ComboBox));
        var root = new FrameworkElementFactory(typeof(Grid));
        var border = new FrameworkElementFactory(typeof(Border), "ComboBoxBorder");
        border.SetBinding(Border.BackgroundProperty, TemplatedParent(nameof(Control.Background)));
        border.SetBinding(Border.BorderBrushProperty, TemplatedParent(nameof(Control.BorderBrush)));
        border.SetBinding(Border.BorderThicknessProperty, TemplatedParent(nameof(Control.BorderThickness)));
        border.SetValue(Border.CornerRadiusProperty, new CornerRadius(5));
        root.AppendChild(border);

        var selection = new FrameworkElementFactory(typeof(ContentPresenter), "SelectionBox");
        selection.SetBinding(ContentPresenter.ContentProperty, TemplatedParent("SelectionBoxItem"));
        selection.SetBinding(ContentPresenter.ContentTemplateProperty, TemplatedParent("SelectionBoxItemTemplate"));
        selection.SetBinding(ContentPresenter.ContentTemplateSelectorProperty, TemplatedParent(nameof(ItemsControl.ItemTemplateSelector)));
        selection.SetBinding(ContentPresenter.ContentStringFormatProperty, TemplatedParent(nameof(ItemsControl.ItemStringFormat)));
        selection.SetValue(FrameworkElement.MarginProperty, new Thickness(8, 2, 30, 2));
        selection.SetValue(FrameworkElement.VerticalAlignmentProperty, VerticalAlignment.Center);
        selection.SetBinding(TextElement.ForegroundProperty, TemplatedParent(nameof(Control.Foreground)));
        selection.SetValue(UIElement.IsHitTestVisibleProperty, false);
        root.AppendChild(selection);

        var toggle = new FrameworkElementFactory(typeof(ToggleButton), "DropDownToggle");
        toggle.SetValue(FrameworkElement.WidthProperty, 28.0);
        toggle.SetValue(FrameworkElement.HorizontalAlignmentProperty, HorizontalAlignment.Right);
        toggle.SetValue(UIElement.FocusableProperty, false);
        toggle.SetBinding(ToggleButton.IsCheckedProperty, TemplatedParent("IsDropDownOpen", BindingMode.TwoWay));
        toggle.SetValue(Control.TemplateProperty, ComboBoxToggleTemplate());
        root.AppendChild(toggle);

        var popup = new FrameworkElementFactory(typeof(Popup), "PART_Popup");
        popup.SetValue(Popup.PlacementProperty, PlacementMode.Bottom);
        popup.SetValue(Popup.AllowsTransparencyProperty, true);
        popup.SetValue(Popup.FocusableProperty, false);
        popup.SetValue(Popup.PopupAnimationProperty, PopupAnimation.Fade);
        popup.SetBinding(Popup.PlacementTargetProperty, TemplatedParent());
        popup.SetBinding(Popup.IsOpenProperty, TemplatedParent("IsDropDownOpen", BindingMode.TwoWay));
        var dropBorder = new FrameworkElementFactory(typeof(Border), "DropDownBorder");
        dropBorder.SetValue(Border.BackgroundProperty, Theme.MenuSurface);
        dropBorder.SetValue(Border.BorderBrushProperty, Theme.MenuBorder);
        dropBorder.SetValue(Border.BorderThicknessProperty, new Thickness(1));
        dropBorder.SetValue(Border.CornerRadiusProperty, new CornerRadius(5));
        dropBorder.SetValue(FrameworkElement.MaxHeightProperty, 320.0);
        dropBorder.SetBinding(FrameworkElement.MinWidthProperty, TemplatedParent(nameof(FrameworkElement.ActualWidth)));
        var scroll = new FrameworkElementFactory(typeof(ScrollViewer), "DropDownScrollViewer");
        scroll.SetValue(ScrollViewer.CanContentScrollProperty, true);
        scroll.SetValue(ScrollViewer.VerticalScrollBarVisibilityProperty, ScrollBarVisibility.Auto);
        scroll.SetValue(UIElement.FocusableProperty, false);
        var items = new FrameworkElementFactory(typeof(ItemsPresenter), "ItemsPresenter");
        items.SetValue(KeyboardNavigation.DirectionalNavigationProperty, KeyboardNavigationMode.Contained);
        items.SetValue(KeyboardNavigation.TabNavigationProperty, KeyboardNavigationMode.Contained);
        scroll.AppendChild(items);
        dropBorder.AppendChild(scroll);
        popup.AppendChild(dropBorder);
        root.AppendChild(popup);
        template.VisualTree = root;
        template.Triggers.Add(new Trigger
        {
            Property = UIElement.IsKeyboardFocusWithinProperty,
            Value = true,
            Setters = { new Setter(Control.BorderBrushProperty, Theme.Accent, "ComboBoxBorder") },
        });
        template.Triggers.Add(new Trigger
        {
            Property = UIElement.IsMouseOverProperty,
            Value = true,
            Setters = { new Setter(Control.BorderBrushProperty, Theme.Accent, "ComboBoxBorder") },
        });

        var style = StyleFor(typeof(ComboBox),
            new Setter(Control.ForegroundProperty, Theme.Ink),
            new Setter(Control.BackgroundProperty, Theme.InputSurface),
            new Setter(Control.BorderBrushProperty, Theme.Border),
            new Setter(Control.BorderThicknessProperty, new Thickness(1)),
            new Setter(Control.FontFamilyProperty, Theme.Font),
            new Setter(FrameworkElement.MinHeightProperty, 30.0),
            new Setter(Control.TemplateProperty, template));
        style.Triggers.Add(new Trigger
        {
            Property = UIElement.IsEnabledProperty,
            Value = false,
            Setters = { new Setter(UIElement.OpacityProperty, 0.6) },
        });
        return style;
    }

    private static ControlTemplate ComboBoxToggleTemplate()
    {
        var template = new ControlTemplate(typeof(ToggleButton));
        var border = new FrameworkElementFactory(typeof(Border), "ToggleBorder");
        border.SetValue(Border.BackgroundProperty, Brushes.Transparent);
        border.SetValue(Border.CornerRadiusProperty, new CornerRadius(0, 5, 5, 0));
        var arrow = new FrameworkElementFactory(typeof(TextBlock), "ComboArrow");
        arrow.SetValue(TextBlock.TextProperty, "");
        arrow.SetValue(TextBlock.FontFamilyProperty, Theme.Icons);
        arrow.SetValue(TextBlock.FontSizeProperty, 10.0);
        arrow.SetValue(TextBlock.ForegroundProperty, Theme.Muted);
        arrow.SetValue(FrameworkElement.HorizontalAlignmentProperty, HorizontalAlignment.Center);
        arrow.SetValue(FrameworkElement.VerticalAlignmentProperty, VerticalAlignment.Center);
        arrow.SetValue(UIElement.IsHitTestVisibleProperty, false);
        border.AppendChild(arrow);
        template.VisualTree = border;
        var hover = new Trigger { Property = UIElement.IsMouseOverProperty, Value = true };
        hover.Setters.Add(new Setter(Border.BackgroundProperty, Theme.MenuItemHover, "ToggleBorder"));
        hover.Setters.Add(new Setter(TextBlock.ForegroundProperty, Theme.Ink, "ComboArrow"));
        template.Triggers.Add(hover);
        var pressed = new Trigger { Property = ButtonBase.IsPressedProperty, Value = true };
        pressed.Setters.Add(new Setter(Border.BackgroundProperty, Theme.SelectedSurface, "ToggleBorder"));
        template.Triggers.Add(pressed);
        return template;
    }

    private static Style ComboBoxItemStyle()
    {
        var template = new ControlTemplate(typeof(ComboBoxItem));
        var border = new FrameworkElementFactory(typeof(Border), "ComboBoxItemBorder");
        border.SetBinding(Border.BackgroundProperty, TemplatedParent(nameof(Control.Background)));
        border.SetBinding(Border.BorderBrushProperty, TemplatedParent(nameof(Control.BorderBrush)));
        border.SetBinding(Border.BorderThicknessProperty, TemplatedParent(nameof(Control.BorderThickness)));
        border.SetValue(Border.CornerRadiusProperty, new CornerRadius(3));
        var content = new FrameworkElementFactory(typeof(ContentPresenter), "ComboBoxItemContent");
        content.SetBinding(ContentPresenter.ContentProperty, TemplatedParent(nameof(ContentControl.Content)));
        content.SetBinding(ContentPresenter.ContentTemplateProperty, TemplatedParent(nameof(ContentControl.ContentTemplate)));
        content.SetBinding(ContentPresenter.ContentTemplateSelectorProperty, TemplatedParent(nameof(ContentControl.ContentTemplateSelector)));
        content.SetBinding(ContentPresenter.ContentStringFormatProperty, TemplatedParent(nameof(ContentControl.ContentStringFormat)));
        content.SetValue(FrameworkElement.MarginProperty, new Thickness(8, 5, 8, 5));
        content.SetValue(FrameworkElement.VerticalAlignmentProperty, VerticalAlignment.Center);
        border.AppendChild(content);
        template.VisualTree = border;

        var style = StyleFor(typeof(ComboBoxItem),
            new Setter(Control.ForegroundProperty, Theme.Ink),
            new Setter(Control.BackgroundProperty, Brushes.Transparent),
            new Setter(Control.BorderThicknessProperty, new Thickness(0)),
            new Setter(Control.HorizontalContentAlignmentProperty, HorizontalAlignment.Stretch),
            new Setter(Control.TemplateProperty, template));
        style.Triggers.Add(new Trigger
        {
            Property = UIElement.IsMouseOverProperty,
            Value = true,
            Setters = { new Setter(Control.BackgroundProperty, Theme.MenuItemHover) },
        });
        style.Triggers.Add(new Trigger
        {
            Property = Selector.IsSelectedProperty,
            Value = true,
            Setters =
            {
                new Setter(Control.BackgroundProperty, Theme.SelectedSurface),
                new Setter(Control.ForegroundProperty, Theme.Ink),
            },
        });
        return style;
    }

    private static Style ContextMenuStyle()
    {
        var template = new ControlTemplate(typeof(ContextMenu));
        var border = new FrameworkElementFactory(typeof(Border), "ContextMenuBorder");
        border.SetBinding(Border.BackgroundProperty, TemplatedParent(nameof(Control.Background)));
        border.SetBinding(Border.BorderBrushProperty, TemplatedParent(nameof(Control.BorderBrush)));
        border.SetBinding(Border.BorderThicknessProperty, TemplatedParent(nameof(Control.BorderThickness)));
        border.SetValue(Border.CornerRadiusProperty, new CornerRadius(8));
        border.SetValue(Border.PaddingProperty, new Thickness(4));
        var items = new FrameworkElementFactory(typeof(ItemsPresenter), "ItemsPresenter");
        items.SetValue(KeyboardNavigation.DirectionalNavigationProperty, KeyboardNavigationMode.Cycle);
        items.SetValue(KeyboardNavigation.TabNavigationProperty, KeyboardNavigationMode.Cycle);
        border.AppendChild(items);
        template.VisualTree = border;

        return StyleFor(typeof(ContextMenu),
            new Setter(Control.ForegroundProperty, Theme.Ink),
            new Setter(Control.BackgroundProperty, Theme.MenuSurface),
            new Setter(Control.BorderBrushProperty, Theme.MenuBorder),
            new Setter(Control.BorderThicknessProperty, new Thickness(1)),
            new Setter(Control.FontFamilyProperty, Theme.Font),
            new Setter(Control.TemplateProperty, template));
    }

    private static Style MenuItemStyle()
    {
        var template = new ControlTemplate(typeof(MenuItem));
        var border = new FrameworkElementFactory(typeof(Border), "MenuItemBorder");
        border.SetBinding(Border.BackgroundProperty, TemplatedParent(nameof(Control.Background)));
        border.SetBinding(Border.BorderBrushProperty, TemplatedParent(nameof(Control.BorderBrush)));
        border.SetBinding(Border.BorderThicknessProperty, TemplatedParent(nameof(Control.BorderThickness)));
        border.SetBinding(Border.PaddingProperty, TemplatedParent(nameof(Control.Padding)));
        border.SetValue(Border.CornerRadiusProperty, new CornerRadius(4));
        var row = new FrameworkElementFactory(typeof(DockPanel));
        row.SetValue(DockPanel.LastChildFillProperty, true);
        var icon = new FrameworkElementFactory(typeof(ContentPresenter), "Icon");
        icon.SetBinding(ContentPresenter.ContentProperty, TemplatedParent("Icon"));
        icon.SetValue(FrameworkElement.WidthProperty, 20.0);
        icon.SetValue(FrameworkElement.MarginProperty, new Thickness(3, 0, 8, 0));
        icon.SetValue(FrameworkElement.VerticalAlignmentProperty, VerticalAlignment.Center);
        icon.SetValue(DockPanel.DockProperty, Dock.Left);
        var header = new FrameworkElementFactory(typeof(ContentPresenter), "Header");
        header.SetValue(ContentPresenter.ContentSourceProperty, "Header");
        header.SetValue(FrameworkElement.VerticalAlignmentProperty, VerticalAlignment.Center);
        row.AppendChild(icon);
        row.AppendChild(header);
        border.AppendChild(row);
        template.VisualTree = border;

        var style = StyleFor(typeof(MenuItem),
            new Setter(Control.ForegroundProperty, Theme.Ink),
            new Setter(Control.BackgroundProperty, Theme.MenuSurface),
            new Setter(Control.BorderBrushProperty, Theme.MenuBorder),
            new Setter(Control.BorderThicknessProperty, new Thickness(0)),
            new Setter(Control.PaddingProperty, new Thickness(8, 6, 10, 6)),
            new Setter(Control.FontFamilyProperty, Theme.Font),
            new Setter(Control.TemplateProperty, template));
        style.Triggers.Add(new Trigger
        {
            Property = MenuItem.IsHighlightedProperty,
            Value = true,
            Setters =
            {
                new Setter(Control.BackgroundProperty, Theme.MenuItemHover),
                new Setter(Control.ForegroundProperty, Theme.Ink),
            },
        });
        style.Triggers.Add(new Trigger
        {
            Property = UIElement.IsEnabledProperty,
            Value = false,
            Setters =
            {
                new Setter(Control.ForegroundProperty, Theme.Muted),
                new Setter(UIElement.OpacityProperty, 0.7),
            },
        });
        return style;
    }

    private static Style SeparatorStyle()
    {
        var template = new ControlTemplate(typeof(Separator));
        var line = new FrameworkElementFactory(typeof(Border));
        line.SetBinding(Border.BackgroundProperty, TemplatedParent(nameof(Control.Background)));
        line.SetValue(FrameworkElement.HeightProperty, 1.0);
        line.SetValue(FrameworkElement.MarginProperty, new Thickness(8, 3, 8, 3));
        line.SetValue(FrameworkElement.VerticalAlignmentProperty, VerticalAlignment.Center);
        template.VisualTree = line;
        return StyleFor(typeof(Separator),
            new Setter(Control.BackgroundProperty, Theme.MenuBorder),
            new Setter(FrameworkElement.HeightProperty, 9.0),
            new Setter(Control.TemplateProperty, template));
    }

    private static Binding TemplatedParent(string? path = null, BindingMode mode = BindingMode.OneWay)
    {
        var binding = new Binding { RelativeSource = new RelativeSource(RelativeSourceMode.TemplatedParent), Mode = mode };
        if (!string.IsNullOrEmpty(path)) binding.Path = new PropertyPath(path);
        return binding;
    }

    public static TextBlock Text(string text, double size = 13, FontWeight? weight = null, Brush? color = null, bool wrap = false) => new()
    {
        Text = L10n.T(text), FontFamily = Theme.Font, FontSize = size, FontWeight = weight ?? FontWeights.Normal, Foreground = color ?? Theme.Ink,
        TextWrapping = wrap ? TextWrapping.Wrap : TextWrapping.NoWrap, VerticalAlignment = VerticalAlignment.Center,
    };

    public static TextBlock Caption(string text) => Text(text, 11.5, color: Theme.Muted, wrap: true);

    public static TextBlock Icon(string glyph, double size = 13, Brush? color = null) => new()
    {
        Text = glyph, FontFamily = Theme.Icons, FontSize = size, Foreground = color ?? Theme.Ink, VerticalAlignment = VerticalAlignment.Center,
    };

    /// <summary>The soft grey tool button; <paramref name="primary"/> fills it with the accent.</summary>
    public static Button Button(string title, Action click, bool primary = false, string? icon = null)
    {
        var content = new StackPanel { Orientation = Orientation.Horizontal };
        if (icon != null) { content.Children.Add(Icon(icon, 12, primary ? Theme.OnAccent : Theme.Ink)); content.Children.Add(new Border { Width = 6 }); }
        content.Children.Add(Text(title, 13, FontWeights.Medium, primary ? Theme.OnAccent : Theme.Ink));
        var button = new Button { Content = content, Style = ButtonStyle(primary), Cursor = Cursors.Hand, Tag = primary };
        button.Click += (_, _) => click();
        return button;
    }

    public static Button IconButton(string glyph, Action click, string help, double size = 26)
    {
        var button = new Button
        {
            Content = Icon(glyph, 11), Width = size, Height = size, Style = ButtonStyle(false, round: true), ToolTip = L10n.T(help), Cursor = Cursors.Hand, Tag = false,
        };
        button.Click += (_, _) => click();
        return button;
    }

    private static readonly Dictionary<(bool, bool), Style> Styles = new();

    public static Style ButtonStyle(bool primary, bool round = false)
    {
        if (Styles.TryGetValue((primary, round), out var cached)) return cached;
        var template = new ControlTemplate(typeof(Button));
        var border = new FrameworkElementFactory(typeof(Border), "Back");
        border.SetValue(Border.CornerRadiusProperty, new CornerRadius(round ? 13 : 7));
        border.SetValue(Border.BackgroundProperty, primary ? Theme.Accent : Theme.GlassGradient(Theme.IsDark));
        border.SetValue(Border.BorderBrushProperty, primary ? Brushes.Transparent : Theme.RimBrush(Theme.IsDark));
        border.SetValue(Border.BorderThicknessProperty, primary ? new Thickness(0) : new Thickness(1));
        border.SetValue(Border.PaddingProperty, round ? new Thickness(0) : new Thickness(12, 4, 12, 4));
        border.SetValue(FrameworkElement.MinHeightProperty, 26.0);
        var presenter = new FrameworkElementFactory(typeof(ContentPresenter));
        presenter.SetValue(FrameworkElement.HorizontalAlignmentProperty, HorizontalAlignment.Center);
        presenter.SetValue(FrameworkElement.VerticalAlignmentProperty, VerticalAlignment.Center);
        border.AppendChild(presenter);
        template.VisualTree = border;
        var pressed = new Trigger { Property = ButtonBase.IsPressedProperty, Value = true };
        pressed.Setters.Add(new Setter(Border.BackgroundProperty, primary ? Theme.AccentPressed : Theme.ButtonPressed, "Back"));
        var hover = new Trigger { Property = UIElement.IsMouseOverProperty, Value = true };
        hover.Setters.Add(new Setter(Border.BackgroundProperty, primary ? Theme.AccentHover : Theme.ButtonHover, "Back"));
        var disabled = new Trigger { Property = UIElement.IsEnabledProperty, Value = false };
        disabled.Setters.Add(new Setter(UIElement.OpacityProperty, 0.4));
        template.Triggers.Add(hover);
        template.Triggers.Add(pressed);
        template.Triggers.Add(disabled);
        var style = new Style(typeof(Button));
        style.Setters.Add(new Setter(Control.TemplateProperty, template));
        style.Setters.Add(new Setter(Control.ForegroundProperty, primary ? Theme.OnAccent : Theme.Ink));
        style.Setters.Add(new Setter(Control.FocusVisualStyleProperty, null));
        Styles[(primary, round)] = style;
        return style;
    }

    /// <summary>A row: title at the start, control at the end.</summary>
    public static Grid Row(string title, UIElement control, double minHeight = 30)
    {
        var grid = new Grid { MinHeight = minHeight };
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        var label = Text(title);
        grid.Children.Add(label);
        Grid.SetColumn((UIElement)control, 2);
        grid.Children.Add(control);
        return grid;
    }

    /// <summary>A segmented control: a row of choices, one selected.</summary>
    public static Border Segmented<T>(IReadOnlyList<(T Value, string Title)> options, T selected, Action<T> changed)
    {
        var panel = new UniformGrid { Rows = 1, Columns = options.Count };
        var buttons = new List<Border>();
        var selectedIndex = Math.Max(0, options.Select(o => o.Value).ToList().IndexOf(selected));
        void Select(int index)
        {
            selectedIndex = index;
            for (var i = 0; i < buttons.Count; i++)
            {
                var chosen = i == index;
                buttons[i].Background = chosen ? Theme.SelectedSurface : Brushes.Transparent;
                buttons[i].BorderBrush = chosen ? Theme.Border : Brushes.Transparent;
                buttons[i].BorderThickness = chosen ? new Thickness(1) : new Thickness(0);
                buttons[i].Effect = i == index ? new System.Windows.Media.Effects.DropShadowEffect { BlurRadius = 3, ShadowDepth = 1, Direction = 270, Opacity = 0.15 } : null;
                var text = (TextBlock)buttons[i].Child;
                text.Foreground = Theme.Ink;
                text.FontWeight = chosen ? FontWeights.SemiBold : FontWeights.Normal;
            }
        }
        for (var index = 0; index < options.Count; index++)
        {
            var i = index;
            var cell = new Border { CornerRadius = new CornerRadius(6), Padding = new Thickness(10, 4, 10, 4), Margin = new Thickness(2), Cursor = Cursors.Hand,
                                    Child = new TextBlock { Text = L10n.T(options[index].Title), FontFamily = Theme.Font, FontSize = 12.5, Foreground = Theme.Ink, HorizontalAlignment = HorizontalAlignment.Center } };
            cell.MouseLeftButtonUp += (_, _) => { Select(i); changed(options[i].Value); };
            buttons.Add(cell);
            panel.Children.Add(cell);
        }
        Select(selectedIndex);
        var segmented = new Border { Background = Theme.ButtonFill, CornerRadius = new CornerRadius(8), Child = panel };
        segmented.Tag = (Action)(() => { Select(selectedIndex); segmented.Background = Theme.ButtonFill; });
        return segmented;
    }

    public static CheckBox Check(string title, bool value, Action<bool> changed)
    {
        var box = new CheckBox { Content = Text(title), IsChecked = value, VerticalContentAlignment = VerticalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, FontFamily = Theme.Font };
        box.Checked += (_, _) => changed(true);
        box.Unchecked += (_, _) => changed(false);
        return box;
    }

    /// <summary>A slider with its value written beside it and a reset arrow.</summary>
    public static StackPanel Slider(double min, double max, double value, Action<double> changed, Func<double, string>? format = null, double? reset = null, double width = 160, double step = 0)
    {
        var slider = new System.Windows.Controls.Slider { Minimum = min, Maximum = max, Value = value, Width = width, VerticalAlignment = VerticalAlignment.Center, IsMoveToPointEnabled = true };
        if (step > 0) { slider.TickFrequency = step; slider.IsSnapToTickEnabled = true; }
        var label = Text(format?.Invoke(value) ?? Math.Round(value).ToString(), 12, color: Theme.Muted);
        label.MinWidth = 48;
        label.TextAlignment = TextAlignment.Right;
        slider.ValueChanged += (_, e) => { label.Text = format?.Invoke(e.NewValue) ?? Math.Round(e.NewValue).ToString(); changed(e.NewValue); };
        var row = new StackPanel { Orientation = Orientation.Horizontal };
        row.Children.Add(slider);
        row.Children.Add(label);
        if (reset is { } r) row.Children.Add(IconButton("", () => slider.Value = r, "Reset", 22));
        return row;
    }

    public static ComboBox Picker<T>(IReadOnlyList<(T Value, string Title)> options, T selected, Action<T> changed)
    {
        var box = new ComboBox { FontFamily = Theme.Font, FontSize = 12.5, MinWidth = 145, VerticalAlignment = VerticalAlignment.Center,
                                 Foreground = Theme.Ink, Background = Theme.InputSurface, BorderBrush = Theme.Border };
        foreach (var option in options) box.Items.Add(L10n.T(option.Title));
        box.SelectedIndex = Math.Max(0, options.Select(o => o.Value).ToList().IndexOf(selected));
        box.SelectionChanged += (_, _) => { if (box.SelectedIndex >= 0) changed(options[box.SelectedIndex].Value); };
        return box;
    }

    public static Border Divider() => new() { Height = 1, Background = Theme.Hairline, Margin = new Thickness(0, 8, 0, 8) };

    public static T Pad<T>(this T element, double all) where T : FrameworkElement { element.Margin = new Thickness(all); return element; }
    public static T Pad<T>(this T element, double horizontal, double vertical) where T : FrameworkElement { element.Margin = new Thickness(horizontal, vertical, horizontal, vertical); return element; }

    private static Style StyleFor(Type targetType, params Setter[] setters)
    {
        var style = new Style(targetType);
        foreach (var setter in setters) style.Setters.Add(setter);
        return style;
    }
}

/// <summary>
/// The frame every tool window shares: a round close button and centred title on top, the tool's controls in the middle,
/// and a bar of actions at the bottom (secondary at the start, primary at the end). Windows 11 draws the rounded corners and shadow.
/// </summary>
public class ToolWindow : Window
{
    private readonly ContentControl _body = new();
    private readonly DockPanel _footer = new() { LastChildFill = false, Margin = new Thickness(16, 0, 16, 0), Height = 52 };
    private readonly StackPanel _leading = new() { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
    private readonly StackPanel _trailing = new() { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
    private readonly Border _glassSurface;
    private readonly Action<Adawat.Core.ThemeMode, bool> _themeChanged;
    private readonly Action<double> _glassOpacityChanged;

    public ToolWindow(string title, double width)
    {
        Title = L10n.T(title);
        Width = width;
        WindowStyle = WindowStyle.None;
        SizeToContent = SizeToContent.Height;
        ResizeMode = ResizeMode.NoResize;
        WindowStartupLocation = WindowStartupLocation.CenterScreen;
        AllowsTransparency = true;
        Background = Brushes.Transparent;
        FontFamily = Theme.Font;
        FlowDirection = Theme.Direction;
        Icon = new System.Windows.Media.Imaging.BitmapImage(new Uri("pack://application:,,,/Assets/Adawat.ico"));
        WindowChrome.SetWindowChrome(this, new WindowChrome { CaptionHeight = 44, ResizeBorderThickness = new Thickness(0), GlassFrameThickness = new Thickness(0, 0, 0, 1), UseAeroCaptionButtons = false });
        var header = new Grid { Height = 44 };
        header.Children.Add(new TextBlock { Text = Title, FontFamily = Theme.Font, FontSize = 15, FontWeight = FontWeights.SemiBold, Foreground = Theme.Ink, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center });
        var close = new Button
        {
            Width = 26,
            Height = 26,
            Background = Brushes.Transparent,
            BorderBrush = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            Cursor = Cursors.Hand,
            ToolTip = L10n.T("Close"),
            Content = new TextBlock
            {
                Text = "×",
                FontFamily = new FontFamily("Segoe UI"),
                FontSize = 18,
                FontWeight = FontWeights.Normal,
                Foreground = Theme.Ink,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
            },
        };
        close.Click += (_, _) => Close();
        close.HorizontalAlignment = HorizontalAlignment.Left;
        close.VerticalAlignment = VerticalAlignment.Center;
        close.Margin = new Thickness(12, 0, 0, 0);
        close.Foreground = Theme.Ink;
        close.Background = Brushes.Transparent;
        close.BorderBrush = Brushes.Transparent;
        close.BorderThickness = new Thickness(0);
        Panel.SetZIndex(close, 100);
        WindowChrome.SetIsHitTestVisibleInChrome(close, true);
        header.Children.Add(close);
        DockPanel.SetDock(_leading, Dock.Left);
        DockPanel.SetDock(_trailing, Dock.Right);
        _footer.Children.Add(_leading);
        _footer.Children.Add(_trailing);
        var stack = new DockPanel { LastChildFill = true };
        DockPanel.SetDock(header, Dock.Top);
        stack.Children.Add(header);
        var line1 = new Border { Height = 1, Background = Theme.Hairline };
        DockPanel.SetDock(line1, Dock.Top);
        stack.Children.Add(line1);
        DockPanel.SetDock(_footer, Dock.Bottom);
        stack.Children.Add(_footer);
        var line2 = new Border { Height = 1, Background = Theme.Hairline };
        DockPanel.SetDock(line2, Dock.Bottom);
        stack.Children.Add(line2);
        _body.Margin = new Thickness(16);
        stack.Children.Add(_body);
        _glassSurface = new Border
        {
            Child = stack,
            Background = Theme.GlassGradient(Theme.IsDark),
            BorderBrush = Theme.RimBrush(Theme.IsDark),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(12),
        };
        Content = _glassSurface;
        KeyDown += (_, e) => { if (e.Key == Key.Escape) Close(); };
        SourceInitialized += (_, _) =>
        {
            var handle = new WindowInteropHelper(this).Handle;
            Native.RoundCorners(handle);
            ApplyThemeToChrome(handle);
            Native.ApplyGlassBackdrop(handle, acrylic: true);
        };
        _themeChanged = (_, _) =>
        {
            if (Dispatcher.HasShutdownStarted || Dispatcher.HasShutdownFinished) return;
            Dispatcher.BeginInvoke(new Action(() =>
            {
                if (!IsLoaded) return;
                _glassSurface.Background = Theme.GlassGradient(Theme.IsDark);
                _glassSurface.BorderBrush = Theme.RimBrush(Theme.IsDark);
                FlowDirection = Theme.Direction;
                FontFamily = Theme.Font;
                ApplyThemeToChrome(new WindowInteropHelper(this).Handle);
                Native.ApplyGlassBackdrop(new WindowInteropHelper(this).Handle, acrylic: true);
            }));
        };
        Theme.ThemeChanged += _themeChanged;
        _glassOpacityChanged = _ =>
        {
            if (Dispatcher.HasShutdownStarted || Dispatcher.HasShutdownFinished) return;
            Dispatcher.BeginInvoke(new Action(() =>
            {
                if (IsLoaded)
                {
                    _glassSurface.Background = Theme.GlassGradient(Theme.IsDark);
                    _glassSurface.BorderBrush = Theme.RimBrush(Theme.IsDark);
                    Native.ApplyGlassBackdrop(new WindowInteropHelper(this).Handle, acrylic: true);
                }
            }));
        };
        Theme.GlassOpacityChanged += _glassOpacityChanged;
        Closed += (_, _) =>
        {
            // ToolWindow instances are application-long surfaces and should not retain closed windows.
            Theme.ThemeChanged -= _themeChanged;
            Theme.GlassOpacityChanged -= _glassOpacityChanged;
        };
    }

    public UIElement Body { set => _body.Content = value; }

    public void Leading(params UIElement[] items) { foreach (var item in items) { if (item is FrameworkElement f) f.Margin = new Thickness(0, 0, 8, 0); _leading.Children.Add(item); } }

    public void Trailing(params UIElement[] items) { foreach (var item in items) { if (item is FrameworkElement f) f.Margin = new Thickness(8, 0, 0, 0); _trailing.Children.Add(item); } }

    private static void ApplyThemeToChrome(IntPtr handle)
    {
        if (handle == IntPtr.Zero) return;
        var dark = Theme.IsDark ? 1 : 0;
        Native.DwmSetWindowAttribute(handle, Native.DWMWA_USE_IMMERSIVE_DARK_MODE, ref dark, sizeof(int));
    }

    /// <summary>Shows the window in front, as tool windows open from a drop while another app has focus.</summary>
    public void Present()
    {
        Show();
        Activate();
        Topmost = true;
        Topmost = false;
        Focus();
    }
}
