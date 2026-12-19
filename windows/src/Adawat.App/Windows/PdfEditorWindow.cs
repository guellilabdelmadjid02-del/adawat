using System.Windows.Controls.Primitives;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using Adawat.Core;
using Adawat.Core.Pdf;
using Microsoft.Win32;

namespace Adawat.App.Windows;

/// <summary>Modern PDF page workspace: toolbar, thumbnail rail, canvas and status bar.</summary>
public static class PdfEditorWindow
{
    private sealed class PageItem
    {
        public required int SourceIndex { get; init; }
        public int Rotation { get; set; }
        public PdfTextEdit[] Edits { get; set; } = [];
        public BitmapSource? Thumbnail { get; set; }
    }

    private sealed record EditorState(List<PageItem> Pages, Dictionary<int, List<PdfOverlay>> Overlays,
        int Current, int[] Selection, bool Enhanced, PdfTextRun? Run, int Overlay, int Start, int Length);

    public static Window Make(IReadOnlyList<string> files)
    {
        var source = files.FirstOrDefault(file =>
            File.Exists(file) && string.Equals(Path.GetExtension(file), ".pdf", StringComparison.OrdinalIgnoreCase));
        var window = new ToolWindow("PDF Editor", Math.Min(1220, SystemParameters.WorkArea.Width - 40));
        FileSystemWatcher? pdfWatcher = null;
        var model = new List<PageItem>();
        var selected = new HashSet<int>();
        var history = new EditorHistory<EditorState>();
        var theme = new ResourceDictionary
        {
            Source = new Uri("/Adawat;component/Windows/PdfEditorTheme.xaml", UriKind.Relative)
        };
        var actionStyle = (Style)theme["EditorAction"];
        var toolbox = new PdfEditorToolbox(theme);
        var accent = (Brush)theme["EditorAccent"];
        var panelBrush = new SolidColorBrush(Color.FromRgb(29, 30, 37));
        var silver = Brushes.Gainsboro;
        bool enhanced = false;
        int activeOverlay = -1, rangeStart = 0, rangeLength = 0;
        PdfTextRun? activeRun = null;
        System.Windows.Shapes.Line Guide() => new()
        {
            Stroke = Brushes.DodgerBlue, StrokeThickness = 1, StrokeDashArray = new DoubleCollection { 4, 3 },
            Visibility = Visibility.Collapsed, IsHitTestVisible = false
        };
        var guideX = Guide();
        var guideY = Guide();
        var thumbnails = new StackPanel();
        var thumbnailScroll = new ScrollViewer
        {
            Width = 188,
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            Background = Theme.Surface,
        };
        thumbnailScroll.Content = thumbnails;

        var canvasImage = new Image { Stretch = Stretch.Uniform, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        var canvasScroll = new ScrollViewer
        {
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            Background = Theme.Surface,
        };
        var canvasHost = new Grid
        {
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        canvasHost.Children.Add(canvasImage);
        canvasScroll.Content = canvasHost;
        var overlayCanvas = new Canvas
        {
            Background = null,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var inline = new PdfInlineLayer(canvasImage);
        canvasHost.Children.Add(inline);
        canvasHost.Children.Add(overlayCanvas);
        var overlayMode = "";
        var overlays = new Dictionary<int, List<PdfOverlay>>();

        var statusFile = UI.Text(source == null ? "No PDF loaded" : Path.GetFileName(source), 11.5, color: Theme.Muted);
        statusFile.TextTrimming = TextTrimming.CharacterEllipsis;
        statusFile.MaxWidth = 420;
        var statusPage = UI.Text("Page 0 / 0", 11.5, color: Theme.Muted);
        var statusZoom = UI.Text("100%", 11.5, color: Theme.Muted);
        var toolbarZoom = UI.Text("100%", 11, FontWeights.SemiBold, Theme.Muted);
        var zoom = 100.0;
        var fitWidth = true;
        var current = -1;
        Action refreshToolbar = () => { };
        var loadToken = new CancellationTokenSource();
        inline.Changed = changes =>
        {
            if (current < 0 || current >= model.Count) return;
            Snapshot();
            model[current].Edits = changes;
            UpdatePreview();
            refreshToolbar();
        };
        inline.Error = message =>
        {
            statusFile.Text = message;
            Log.Write("PDF inline edit failed: " + message);
        };
        window.PreviewKeyDown += (_, e) =>
        {
            var mods = Keyboard.Modifiers;
            if (mods == ModifierKeys.Control && e.Key == Key.S)
            {
                e.Handled = true;
                toolbox.CommitSize();
                Save(false);
                return;
            }
            if (mods == ModifierKeys.Control && e.Key == Key.F)
            {
                e.Handled = true;
                Find();
                return;
            }
            if (Keyboard.FocusedElement is TextBoxBase || toolbox.SizeFocused)
            {
                if (mods == (ModifierKeys.Control | ModifierKeys.Shift) && e.Key == Key.Z &&
                    Keyboard.FocusedElement is TextBoxBase box)
                {
                    if (box.CanRedo) box.Redo();
                    e.Handled = true;
                }
                return;
            }
            if (mods == ModifierKeys.Control && e.Key is Key.Z or Key.Y ||
                mods == (ModifierKeys.Control | ModifierKeys.Shift) && e.Key == Key.Z)
            {
                e.Handled = true;
                Restore(e.Key == Key.Y || mods.HasFlag(ModifierKeys.Shift));
                return;
            }
            if (e.Key == Key.Escape && overlayMode.Length > 0)
            {
                SetOverlayMode("");
                e.Handled = true;
            }
        };
        Action<string>? overlaysRefresh = null;
        overlaysRefresh = pdfPath =>
        {
            if (source != null && string.Equals(pdfPath, source, StringComparison.OrdinalIgnoreCase))
                Application.Current.Dispatcher.InvokeAsync(() => { RenderOverlays(); UpdatePreview(); });
        };
        LiveRefresh.OverlaysChanged += overlaysRefresh;
        window.Closed += (_, _) =>
        {
            inline.Reset();
            loadToken.Cancel();
            pdfWatcher?.Dispose();
            LiveRefresh.OverlaysChanged -= overlaysRefresh;
        };

        void WatchSource(string? path)
        {
            pdfWatcher?.Dispose();
            pdfWatcher = null;
            if (string.IsNullOrEmpty(path) || !File.Exists(path)) return;
            pdfWatcher = LiveRefresh.WatchPdf(path, _ => Application.Current.Dispatcher.InvokeAsync(() =>
            {
                RenderThumbnails();
                UpdatePreview();
            }));
        }

        if (source != null) WatchSource(source);

        EditorState Capture() => new(model.Select(p => new PageItem
        {
            SourceIndex = p.SourceIndex, Thumbnail = p.Thumbnail, Rotation = p.Rotation, Edits = p.Edits
        }).ToList(), overlays.ToDictionary(p => p.Key, p => p.Value.ToList()), current, selected.ToArray(), enhanced,
            activeRun, activeOverlay, rangeStart, rangeLength);

        void Snapshot() => history.Push(Capture());

        void Restore(bool forward)
        {
            inline.Finish(true);
            if (forward ? !history.CanRedo : !history.CanUndo) return;
            var state = forward ? history.Redo(Capture()) : history.Undo(Capture());
            model.Clear();
            model.AddRange(state.Pages);
            overlays = state.Overlays;
            selected.Clear();
            selected.UnionWith(state.Selection);
            current = state.Current;
            enhanced = state.Enhanced;
            activeRun = state.Run;
            activeOverlay = state.Overlay;
            rangeStart = state.Start;
            rangeLength = state.Length;
            ApplyQuality();
            RenderThumbnails();
            UpdatePreview();
            refreshToolbar();
        }

        PdfOverlay? SelectedOverlay()
        {
            if (current < 0 || current >= model.Count || !overlays.TryGetValue(model[current].SourceIndex, out var items))
                return null;
            return activeOverlay >= 0 && activeOverlay < items.Count ? items[activeOverlay] : null;
        }

        PdfTextEdit? SelectedEdit()
        {
            if (activeRun == null || current < 0 || current >= model.Count || activeRun.Page != model[current].SourceIndex)
                return null;
            return model[current].Edits.FirstOrDefault(e => e.Run == activeRun) ?? new(activeRun, activeRun.Text);
        }

        PdfTextFormat FormatOf(PdfOverlay item, PageItem page) =>
            PdfInlineText.OverlayFormat(item, item.Height * (page.Thumbnail?.PixelHeight ?? 1584) / 2d);

        void SyncTools()
        {
            var item = SelectedOverlay();
            var format = item == null ? inline.LiveFormat ?? SelectedEdit()?.Effective : FormatOf(item, model[current]);
            toolbox.Sync(format, item?.Kind.ToString() ?? (rangeLength > 0 ? "Text selection" : "Inline text"),
                rangeStart, enhanced);
        }

        void SelectTarget(PdfTextRun? run = null, int overlay = -1, int start = 0, int length = 0)
        {
            activeRun = run;
            activeOverlay = overlay;
            rangeStart = start;
            rangeLength = length;
            SyncTools();
        }

        void FormatTarget(Func<PdfTextFormat, int, PdfTextFormat> apply)
        {
            inline.Finish(true);
            if (SelectedEdit() is { } edit)
            {
                var next = apply(edit.Effective, edit.Value.Length);
                if (next == edit.Effective) { SyncTools(); return; }
                Snapshot();
                var page = model[current];
                page.Edits = page.Edits.Where(e => e.Run != edit.Run).Append(edit with { Format = next }).ToArray();
            }
            else if (SelectedOverlay() is { } item)
            {
                var page = model[current];
                var previous = FormatOf(item, page);
                var next = apply(previous, item.Text?.Length ?? 0);
                if (previous == next) { SyncTools(); return; }
                Snapshot();
                overlays[page.SourceIndex][activeOverlay] = item with { Format = next };
            }
            else return;
            UpdatePreview();
            refreshToolbar();
        }

        void ApplyQuality()
        {
            canvasHost.UseLayoutRounding = canvasHost.SnapsToDevicePixels = enhanced;
            RenderOptions.SetBitmapScalingMode(canvasImage, enhanced ? BitmapScalingMode.HighQuality : BitmapScalingMode.Unspecified);
            TextOptions.SetTextRenderingMode(canvasHost, enhanced ? TextRenderingMode.Grayscale : TextRenderingMode.Auto);
            TextOptions.SetTextFormattingMode(canvasHost, TextFormattingMode.Ideal);
        }

        void Enhance()
        {
            inline.Finish(true);
            Snapshot();
            enhanced = true;
            ApplyQuality();
            foreach (var page in model)
            {
                page.Edits = page.Edits.Select(e => e with
                {
                    Format = e.Effective.Apply(e.Value.Length, 0, 0, style => style.Polish())
                }).ToArray();
                if (!overlays.TryGetValue(page.SourceIndex, out var items)) continue;
                for (int i = 0; i < items.Count; i++)
                {
                    var item = items[i];
                    if (item.Text != null)
                        items[i] = item with { Format = FormatOf(item, page).Apply(item.Text.Length, 0, 0, s => s.Polish()) };
                }
            }
            UpdatePreview();
            refreshToolbar();
            statusFile.Text = "Polished · snap guides on · hold Alt to bypass";
        }

        inline.Selection = (run, start, count) => SelectTarget(run, -1, start, count);
        toolbox.StyleChanged = change => FormatTarget((format, length) =>
            format.Apply(length, rangeStart, rangeLength, change));
        toolbox.ParagraphChanged = change => FormatTarget((format, _) => change(format));
        toolbox.Polish = Enhance;
        toolbox.ModeChanged = mode => { SetOverlayMode(""); inline.Mode = mode; };
        toolbox.Guides.Click += (_, _) =>
        {
            Snapshot();
            enhanced = toolbox.Guides.IsChecked == true;
            ClearGuides();
            ApplyQuality();
            refreshToolbar();
        };
        toolbox.SelectMode = () => SetOverlayMode("");
        toolbox.Tool = SetOverlayMode;

        void ClearGuides()
        {
            guideX.Visibility = guideY.Visibility = Visibility.Collapsed;
        }

        Point Snap(Point p)
        {
            ClearGuides();
            if (!enhanced || overlayMode is "" or "Pen" || Keyboard.Modifiers.HasFlag(ModifierKeys.Alt)) return p;
            var width = overlayCanvas.Width;
            var height = overlayCanvas.Height;
            var xs = new List<double> { width / 2 };
            var ys = new List<double> { height / 2 };
            foreach (var r in inline.Guides)
            {
                xs.Add(r.Left); xs.Add(r.Right);
                ys.Add(r.Top); ys.Add(r.Bottom);
            }
            if (current >= 0 && overlays.TryGetValue(model[current].SourceIndex, out var items))
                foreach (var item in items) { xs.Add(item.X * width); ys.Add(item.Y * height); }
            var x = xs.MinBy(v => Math.Abs(v - p.X));
            var y = ys.MinBy(v => Math.Abs(v - p.Y));
            if (Math.Abs(p.X - x) <= 5)
            {
                p.X = guideX.X1 = guideX.X2 = x;
                guideX.Y2 = height;
                guideX.Visibility = Visibility.Visible;
            }
            if (Math.Abs(p.Y - y) <= 5)
            {
                p.Y = guideY.Y1 = guideY.Y2 = y;
                guideY.X2 = width;
                guideY.Visibility = Visibility.Visible;
            }
            return p;
        }

        void UpdateStatus()
        {
            var count = model.Count;
            statusFile.Text = source == null ? L10n.T("No PDF loaded") : Path.GetFileName(source);
            statusPage.Text = model.Count == 0
                ? L10n.T("Page 0 / 0")
                : $"{(count == 1 ? $"1 {L10n.T("page")}" : $"{count} {L10n.T("pages")}")}  ·  {L10n.T("Page")} {current + 1} / {count}";
            statusZoom.Text = $"{(int)Math.Round(zoom)}%";
            toolbarZoom.Text = $"{(int)Math.Round(zoom)}%";
        }

        void FitToWidth()
        {
            if (!fitWidth || current < 0 || current >= model.Count || model[current].Thumbnail == null) return;
            var page = model[current].Thumbnail!;
            var available = canvasScroll.ActualWidth - 32;
            if (available <= 0) return;
            zoom = Math.Clamp(available / page.PixelWidth * 100, 25, 400);
            UpdatePreview();
        }

        canvasScroll.Loaded += (_, _) => FitToWidth();
        canvasScroll.SizeChanged += (_, _) => FitToWidth();

        void UpdatePreview()
        {
            if (current < 0 || current >= model.Count)
            {
                inline.Reset();
                canvasImage.Source = null;
                UpdateStatus();
                return;
            }
            var page = model[current];
            if (page.Thumbnail == null) { inline.Reset(); canvasImage.Source = null; }
            if (page.Thumbnail != null)
            {
                canvasImage.Width = page.Thumbnail.PixelWidth * zoom / 100;
                canvasImage.Height = page.Thumbnail.PixelHeight * zoom / 100;
                var rotated = page.Rotation % 180 != 0;
                canvasHost.Width = rotated ? canvasImage.Height : canvasImage.Width;
                canvasHost.Height = rotated ? canvasImage.Width : canvasImage.Height;
                var transform = page.Rotation == 0 ? null : new RotateTransform(page.Rotation,
                    canvasImage.Width / 2, canvasImage.Height / 2);
                canvasImage.LayoutTransform = null;
                canvasImage.RenderTransform = transform;
                overlayCanvas.LayoutTransform = null;
                overlayCanvas.RenderTransform = transform == null ? null : transform.Clone();
                overlayCanvas.Width = canvasImage.Width;
                overlayCanvas.Height = canvasImage.Height;
                inline.Present(source!, page.SourceIndex, page.Thumbnail, page.Edits, overlayCanvas);
            }
            RenderOverlays();
            UpdateStatus();
        }

        void SetOverlayMode(string mode)
        {
            inline.Finish(true);
            inline.IsHitTestVisible = mode.Length == 0;
            overlayMode = mode;
            toolbox.Activate(mode);
            overlayCanvas.Background = mode.Length > 0 ? Brushes.Transparent : null;
            ClearGuides();
            if (mode.Length > 0) SelectTarget();
            RenderOverlays();
            statusFile.Text = mode.Length == 0
                ? (source == null ? L10n.T("No PDF loaded") : Path.GetFileName(source))
                : $"{L10n.T(mode)} — {L10n.T("click page to place")}";
        }

        // Thumbnails are rendered at 144 dpi, or two pixels per PDF point.
        double PointScale() => 2.0 * zoom / 100;
        System.Windows.Shapes.Polyline PenStroke() => new()
        {
            Stroke = Brushes.Yellow, StrokeThickness = 4 * PointScale(),
            IsHitTestVisible = false,
        };

        void RenderOverlays()
        {
            overlayCanvas.Children.Clear();
            ClearGuides();
            overlayCanvas.Children.Add(guideX);
            overlayCanvas.Children.Add(guideY);
            if (current < 0 || current >= model.Count) return;
            var page = model[current];
            if (!overlays.TryGetValue(page.SourceIndex, out var items)) return;
            for (int index = 0; index < items.Count; index++)
            {
                var item = items[index];
                if (item.Kind == PdfOverlayKind.Pen)
                {
                    var stroke = PenStroke();
                    foreach (var point in item.Points)
                        stroke.Points.Add(new System.Windows.Point(point.X * overlayCanvas.Width, point.Y * overlayCanvas.Height));
                    overlayCanvas.Children.Add(stroke);
                    continue;
                }
                var element = item.Kind switch
                {
                    PdfOverlayKind.Underline or PdfOverlayKind.Strikeout => (UIElement)new System.Windows.Shapes.Line
                    {
                        X2 = item.Width * overlayCanvas.Width,
                        Y1 = item.Kind == PdfOverlayKind.Strikeout ? item.Height * overlayCanvas.Height / 2 : 0,
                        Y2 = item.Kind == PdfOverlayKind.Strikeout ? item.Height * overlayCanvas.Height / 2 : 0,
                        Stroke = item.Kind == PdfOverlayKind.Strikeout ? Brushes.Red : Brushes.DeepSkyBlue,
                        StrokeThickness = 2 * PointScale(),
                    },
                    PdfOverlayKind.Comment or PdfOverlayKind.Text or PdfOverlayKind.Signature =>
                        PdfEditorToolbox.Annotation(item, FormatOf(item, page), overlayCanvas.Width, overlayCanvas.Height,
                            PointScale(), activeOverlay == index && overlayMode == ""),
                    PdfOverlayKind.Image => new Border
                    {
                        Width = item.Width * overlayCanvas.Width,
                        Height = item.Height * overlayCanvas.Height,
                        Child = string.IsNullOrWhiteSpace(item.ImagePath) || !File.Exists(item.ImagePath)
                            ? null
                            : new Image
                            {
                                Source = new BitmapImage(new Uri(item.ImagePath)),
                                Stretch = Stretch.Uniform,
                            },
                    },
                    _ => new Border
                    {
                        Width = Math.Max(8, item.Width * overlayCanvas.Width),
                        Height = Math.Max(3, item.Height * overlayCanvas.Height),
                        Background = new SolidColorBrush(Color.FromArgb(120, 255, 235, 59)),
                    },
                };
                element.IsHitTestVisible = overlayMode == "" && item.Text != null;
                if (element.IsHitTestVisible)
                {
                    int captured = index;
                    element.MouseLeftButtonDown += (_, e) =>
                    {
                        e.Handled = true;
                        inline.Finish(true);
                        SelectTarget(null, captured);
                        if (e.ClickCount == 2 && Prompt(item.Kind.ToString(), item.Text ?? "") is { } value && value != item.Text)
                        {
                            Snapshot();
                            items[captured] = item with { Text = value };
                            refreshToolbar();
                        }
                        RenderOverlays();
                    };
                }
                Canvas.SetLeft(element, item.X * overlayCanvas.Width);
                Canvas.SetTop(element, item.Y * overlayCanvas.Height);
                overlayCanvas.Children.Add(element);
            }
        }

        string? Prompt(string title, string initial = "")
        {
            var prompt = new ToolWindow(title, 420);
            var input = new TextBox
            {
                Text = initial,
                Margin = new Thickness(0, 8, 0, 8),
                FontFamily = Theme.Font,
                MinHeight = 28,
            };
            prompt.Body = input;
            string? result = null;
            prompt.Trailing(
                UI.Button("Cancel", prompt.Close),
                UI.Button("OK", () => { result = input.Text; prompt.DialogResult = true; prompt.Close(); }, primary: true));
            prompt.Owner = window;
            return prompt.ShowDialog() == true ? result : null;
        }

        System.Windows.Point? penStart = null;
        System.Windows.Shapes.Polyline? activeStroke = null;
        var penPoints = new List<(double X, double Y)>();
        overlayCanvas.MouseLeftButtonDown += (_, e) =>
        {
            if (overlayMode == "") return;
            window.Focus();
            var p = Snap(e.GetPosition(overlayCanvas));
            ClearGuides();
            var nx = Math.Clamp(p.X / overlayCanvas.ActualWidth, 0, 1);
            var ny = Math.Clamp(p.Y / overlayCanvas.ActualHeight, 0, 1);
            if (overlayMode == "Pen")
            {
                penStart = p;
                penPoints.Clear();
                penPoints.Add((nx, ny));
                activeStroke = PenStroke();
                activeStroke.Points.Add(p);
                overlayCanvas.Children.Add(activeStroke);
                overlayCanvas.CaptureMouse();
                return;
            }
            var kind = overlayMode switch
            {
                "Highlight" => PdfOverlayKind.Highlight,
                "Underline" => PdfOverlayKind.Underline,
                "Strikeout" => PdfOverlayKind.Strikeout,
                "Comment" => PdfOverlayKind.Comment,
                "Text" => PdfOverlayKind.Text,
                "Image" => PdfOverlayKind.Image,
                "Signature" => PdfOverlayKind.Signature,
                _ => PdfOverlayKind.Text,
            };
            string? imagePath = null;
            if (kind == PdfOverlayKind.Image)
            {
                var dialog = new OpenFileDialog { Title = L10n.T("Insert image"), Filter = "Images|*.png;*.jpg;*.jpeg;*.bmp" };
                if (dialog.ShowDialog(window) != true) return;
                imagePath = dialog.FileName;
            }
            var text = kind is PdfOverlayKind.Text or PdfOverlayKind.Comment or PdfOverlayKind.Signature
                ? Prompt(kind == PdfOverlayKind.Signature ? "Signature" : kind == PdfOverlayKind.Comment ? "Comment" : "Text")
                : null;
            if (kind is PdfOverlayKind.Text or PdfOverlayKind.Comment or PdfOverlayKind.Signature && string.IsNullOrEmpty(text)) return;
            Snapshot();
            var sourceIndex = model[current].SourceIndex;
            if (!overlays.TryGetValue(sourceIndex, out var items)) overlays[sourceIndex] = items = new();
            items.Add(new PdfOverlay(kind, nx, ny, kind is PdfOverlayKind.Highlight or PdfOverlayKind.Underline or PdfOverlayKind.Strikeout ? 0.18 : 0.22,
                kind is PdfOverlayKind.Highlight or PdfOverlayKind.Underline or PdfOverlayKind.Strikeout ? 0.025 : 0.08, text, imagePath));
            if (text != null) SelectTarget(null, items.Count - 1);
            RenderOverlays();
            if (source != null) LiveRefresh.NotifyOverlaysChanged(source);
            refreshToolbar();
            statusFile.Text = $"{L10n.T(overlayMode)} — {L10n.T("placed")}";
        };
        overlayCanvas.MouseLeave += (_, _) => ClearGuides();
        overlayCanvas.MouseMove += (_, e) =>
        {
            if (overlayMode != "Pen") { Snap(e.GetPosition(overlayCanvas)); return; }
            if (penStart == null) return;
            var p = e.GetPosition(overlayCanvas);
            activeStroke?.Points.Add(p);
            penPoints.Add((Math.Clamp(p.X / overlayCanvas.ActualWidth, 0, 1), Math.Clamp(p.Y / overlayCanvas.ActualHeight, 0, 1)));
        };
        overlayCanvas.MouseLeftButtonUp += (_, _) =>
        {
            if (overlayMode != "Pen" || penStart == null) return;
            penStart = null;
            overlayCanvas.ReleaseMouseCapture();
            activeStroke = null;
            if (penPoints.Count < 2) { RenderOverlays(); return; }
            Snapshot();
            var sourceIndex = model[current].SourceIndex;
            if (!overlays.TryGetValue(sourceIndex, out var items)) overlays[sourceIndex] = items = new();
            var xs = penPoints.Select(p => p.X);
            var ys = penPoints.Select(p => p.Y);
            var overlay = new PdfOverlay(PdfOverlayKind.Pen, xs.Min(), ys.Min(), xs.Max() - xs.Min(), ys.Max() - ys.Min())
            {
                Points = penPoints.ToArray(),
            };
            items.Add(overlay);
            penPoints.Clear();
            RenderOverlays();
            if (source != null) LiveRefresh.NotifyOverlaysChanged(source);
            refreshToolbar();
            statusFile.Text = $"{L10n.T("Freehand pen")} — {L10n.T("placed")}";
        };

        void RenderThumbnails()
        {
            thumbnails.Children.Clear();
            for (var i = 0; i < model.Count; i++)
            {
                var index = i;
                var card = new Border
                {
                    Margin = new Thickness(8, 3, 8, 3),
                    Padding = new Thickness(4),
                    CornerRadius = new CornerRadius(8),
                    Background = selected.Contains(index) ? new SolidColorBrush(Color.FromRgb(62, 29, 42)) : Theme.Surface,
                    BorderBrush = selected.Contains(index) ? Brushes.Crimson : Theme.Hairline,
                    BorderThickness = new Thickness(selected.Contains(index) ? 2 : 1),
                    Cursor = Cursors.Hand,
                };
                var image = new Image
                {
                    Height = 92,
                    Stretch = Stretch.Uniform,
                    Source = model[index].Edits.Any(e => e.Removal != PdfRemoval.None) ? null : model[index].Thumbnail,
                    HorizontalAlignment = HorizontalAlignment.Center,
                };
                if (model[index].Rotation != 0)
                    image.LayoutTransform = new RotateTransform(model[index].Rotation);
                var stack = new StackPanel();
                if (image.Source == null && model[index].Edits.Any(e => e.Removal != PdfRemoval.None))
                    stack.Children.Add(UI.Text(model[index].Edits.Any(e => e.Removal == PdfRemoval.Flatten)
                        ? "Redacted · flattened" : "Redacted · removed", 12, FontWeights.Bold, Brushes.LightPink).Pad(4, 12));
                else stack.Children.Add(image);
                stack.Children.Add(UI.Text($"{L10n.T("Page")} {index + 1}", 10.5, FontWeights.SemiBold));
                card.Child = stack;
                card.MouseLeftButtonUp += (_, _) =>
                {
                    if (Keyboard.Modifiers.HasFlag(ModifierKeys.Control))
                    {
                        if (!selected.Add(index)) selected.Remove(index);
                    }
                    else
                    {
                        selected.Clear();
                        selected.Add(index);
                    }
                    inline.Finish(true);
                    SelectTarget();
                    current = index;
                    RenderThumbnails();
                    UpdatePreview();
                    refreshToolbar();
                };
                thumbnails.Children.Add(card);
            }
            refreshToolbar();
        }

        async void Load(string file)
        {
            inline.Reset();
            history.Clear();
            SelectTarget();
            overlays.Clear();
            SetOverlayMode("");
            model.Clear();
            selected.Clear();
            current = -1;
            try
            {
                var count = await Task.Run(() => PdfOps.PageCount(file), loadToken.Token);
                for (var i = 0; i < count; i++) model.Add(new PageItem { SourceIndex = i });
                current = count > 0 ? 0 : -1;
                if (current >= 0) selected.Add(current);
                RenderThumbnails();
                UpdatePreview();
                refreshToolbar();
                _ = Application.Current.Dispatcher.InvokeAsync(FitToWidth);
                await Task.Run(async () =>
                {
                    for (var i = 0; i < count; i++)
                    {
                        loadToken.Token.ThrowIfCancellationRequested();
                        using var image = await Task.Run(() => PdfOps.RenderPage(file, i, 144), loadToken.Token);
                        var bytes = image.ToByteArray(ImageMagick.MagickFormat.Png);
                        await Application.Current.Dispatcher.InvokeAsync(() =>
                        {
                            if (loadToken.IsCancellationRequested || source != file) return;
                            var target = model.FirstOrDefault(p => p.SourceIndex == i);
                            if (target == null) return;
                            using var stream = new MemoryStream(bytes);
                            var bitmap = new BitmapImage();
                            bitmap.BeginInit();
                            bitmap.StreamSource = stream;
                            bitmap.CacheOption = BitmapCacheOption.OnLoad;
                            bitmap.EndInit();
                            bitmap.Freeze();
                            target.Thumbnail = bitmap;
                            RenderThumbnails();
                            UpdatePreview();
                            refreshToolbar();
                            if (i == 0) FitToWidth();
                        });
                    }
                }, loadToken.Token);
            }
            catch (OperationCanceledException) { }
            catch (AdawatException e)
            {
                Log.Write($"PDF editor load rejected: {e.Message}");
                statusFile.Text = L10n.T(e.Message);
            }
            catch (Exception e)
            {
                Log.Write(e, "PDF editor load failed");
                statusFile.Text = L10n.T("Could not load PDF");
            }
        }

        void Rotate(int degrees)
        {
            if (selected.Count == 0) return;
            Snapshot();
            foreach (var i in selected) model[i].Rotation = (model[i].Rotation + degrees) % 360;
            RenderThumbnails();
            UpdatePreview();
            refreshToolbar();
        }

        void Delete()
        {
            if (selected.Count == 0) return;
            if (selected.Count == model.Count)
            {
                MessageBox.Show(window, L10n.T("A PDF must contain at least one page."), L10n.T("PDF Editor"),
                    MessageBoxButton.OK, MessageBoxImage.Warning);
                return;
            }
            Snapshot();
            SelectTarget();
            for (var i = model.Count - 1; i >= 0; i--)
                if (selected.Contains(i)) model.RemoveAt(i);
            selected.Clear();
            current = model.Count == 0 ? -1 : Math.Min(current, model.Count - 1);
            if (current >= 0) selected.Add(current);
            RenderThumbnails();
            UpdatePreview();
            refreshToolbar();
        }

        void Move(int offset)
        {
            if (selected.Count != 1) return;
            var i = selected.Single();
            var j = i + offset;
            if (j < 0 || j >= model.Count) return;
            Snapshot();
            (model[i], model[j]) = (model[j], model[i]);
            selected.Clear();
            selected.Add(j);
            current = j;
            RenderThumbnails();
            UpdatePreview();
            refreshToolbar();
        }

        async Task<string> SavePages(string path, IReadOnlyList<PageItem> pages)
        {
            var slots = pages.Select(page => new PageSlot(page.SourceIndex, page.Rotation)).ToList();
            var selectedSources = slots.Select(s => s.Source).ToHashSet();
            var overlaySnapshot = overlays.Where(pair => selectedSources.Contains(pair.Key))
                .ToDictionary(pair => pair.Key, pair => (IReadOnlyList<PdfOverlay>)pair.Value.ToArray());
            var edits = pages.SelectMany(p => p.Edits).ToArray();
            var prepared = edits.Length == 0 ? null : await Task.Run(() => PdfInlineText.Apply(path, edits));
            var generated = await PdfOps.SaveEditor(path, slots, overlaySnapshot, new OperationContext(), prepared);
            Log.Write($"PDF editor persisted overlays: {overlaySnapshot.Sum(pair => pair.Value.Count)}");
            Log.Write($"PDF editor persisted inline edits: {edits.Length}");
            return generated;
        }

        void Redact()
        {
            inline.Finish(true);
            if (SelectedEdit() is not { } edit) { statusFile.Text = "Select a PDF text object first"; return; }
            var content = new StackPanel { Margin = new Thickness(22) };
            var dialog = new Window { Owner = window, Title = "Redact PDF text", Width = 520,
                SizeToContent = SizeToContent.Height, ResizeMode = ResizeMode.NoResize,
                WindowStartupLocation = WindowStartupLocation.CenterOwner, Background = panelBrush, Content = content };
            dialog.Resources.MergedDictionaries.Add(theme);
            content.Children.Add(UI.Text("Remove the entire text object?", 18, FontWeights.SemiBold, Brushes.WhiteSmoke));
            content.Children.Add(new TextBlock { Text = edit.Value, Foreground = Brushes.WhiteSmoke,
                Background = (Brush)theme["EditorPlate"], Padding = new Thickness(12), Margin = new Thickness(0, 14, 0, 14),
                TextTrimming = TextTrimming.CharacterEllipsis, FontSize = 14 });
            content.Children.Add(new TextBlock { TextWrapping = TextWrapping.Wrap, Foreground = silver, LineHeight = 20,
                Text = "Remove text keeps the rest of the page editable. Black out also covers the area and flattens the page, removing selectable text.\n\nOther copies and document metadata are unaffected." });
            var buttons = new UniformGrid { Columns = 3, Margin = new Thickness(0, 18, 0, 0) };
            var choice = PdfRemoval.None;
            foreach (var (label, method) in new[] { ("Cancel", PdfRemoval.None), ("Remove text", PdfRemoval.Remove),
                ("Black out", PdfRemoval.Flatten) })
            {
                var option = new Button { Content = label, Margin = new Thickness(3), Height = 34, Style = actionStyle,
                    IsCancel = method == PdfRemoval.None };
                if (method == PdfRemoval.Flatten) option.Background = accent;
                option.Click += (_, _) => { choice = method; dialog.Close(); };
                buttons.Children.Add(option);
                if (option.IsCancel) dialog.Loaded += (_, _) => option.Focus();
            }
            content.Children.Add(buttons);
            dialog.ShowDialog();
            if (choice == PdfRemoval.None) return;
            Snapshot();
            var page = model[current];
            page.Edits = [.. page.Edits.Where(e => e.Run != edit.Run),
                new(edit.Run, "", null, choice)];
            RenderThumbnails();
            SelectTarget();
            UpdatePreview();
            refreshToolbar();
            statusFile.Text = choice == PdfRemoval.Flatten ? "Redaction pending · page will be flattened on save"
                : "Redaction pending · text will be removed on save";
        }

        void Find()
        {
            inline.Finish(true);
            if (source is not { } file || current < 0) return;
            var panel = new StackPanel { Margin = new Thickness(18) };
            var dialog = new Window { Title = "Find and replace", Owner = window, Width = 540, SizeToContent = SizeToContent.Height, ResizeMode = ResizeMode.NoResize,
                WindowStartupLocation = WindowStartupLocation.CenterOwner, Background = panelBrush, Content = panel };
            var query = new TextBox();
            var replacement = new TextBox();
            dialog.Resources.MergedDictionaries.Add(theme);
            dialog.Loaded += (_, _) => query.Focus();
            dialog.PreviewKeyDown += (_, e) =>
            {
                if (e.Key != Key.Escape) return;
                e.Handled = true;
                dialog.Dispatcher.InvokeAsync(dialog.Close);
            };
            foreach (var field in new[] { query, replacement })
            {
                field.Height = 34;
                field.VerticalContentAlignment = VerticalAlignment.Center;
                field.Foreground = Brushes.WhiteSmoke;
                field.Background = (Brush)theme["EditorPlate"];
            }
            var all = new CheckBox { Content = "Entire document", Foreground = silver, Height = 26,
                VerticalContentAlignment = VerticalAlignment.Center };
            var preview = new Button { Content = "Preview matches" };
            var apply = new Button { Content = "Replace all", IsEnabled = false };
            var results = new ListBox { Height = 174, Background = Theme.InputSurface, Foreground = Theme.Ink };
            preview.Style = apply.Style = actionStyle;
            apply.Background = accent;
            results.BorderBrush = (Brush)theme["EditorPlate"];
            preview.Height = apply.Height = 30;
            var summary = UI.Text("Search within editable PDF text objects", 12, FontWeights.Normal, silver);
            foreach (var element in new FrameworkElement[] { UI.Text("Find", 12, FontWeights.SemiBold, silver), query, UI.Text("Replace with", 12, FontWeights.SemiBold, silver),
                replacement, all, preview, results, summary, apply })
            {
                element.Margin = new Thickness(0, 4, 0, 4);
                panel.Children.Add(element);
            }
            var changes = new List<(PageItem Page, PdfTextEdit Edit)>();
            int version = 0;
            void Clear()
            {
                version++;
                changes.Clear();
                results.Items.Clear();
                apply.IsEnabled = false;
                summary.Text = "Preview before replacing";
            }
            query.TextChanged += (_, _) => Clear();
            replacement.TextChanged += (_, _) => Clear();
            all.Click += (_, _) => Clear();
            preview.Click += async (_, _) =>
            {
                Clear();
                var term = query.Text;
                if (term.Length == 0) return;
                var ticket = version;
                var pages = all.IsChecked == true ? model.ToArray() : new[] { model[current] };
                summary.Text = "Scanning…";
                try
                {
                    foreach (var page in pages)
                    {
                        var runs = await Task.Run(() => PdfInlineText.Read(file, page.SourceIndex));
                        if (version != ticket || !dialog.IsVisible) return;
                        foreach (var run in runs)
                        {
                            var before = page.Edits.FirstOrDefault(e => e.Run == run) ?? new PdfTextEdit(run, run.Text);
                            if (!before.Value.Contains(term, StringComparison.OrdinalIgnoreCase)) continue;
                            var after = PdfInlineText.Replace(before, term, replacement.Text);
                            results.Items.Add($"Page {model.IndexOf(page)+1}   {before.Value}  →  {after.Value}");
                            if (before.Value != after.Value) changes.Add((page, after));
                        }
                    }
                    summary.Text = $"{results.Items.Count} matching objects · {changes.Count} changes";
                    apply.IsEnabled = changes.Count > 0;
                }
                catch (Exception ex) { if (ticket == version) summary.Text = ex.Message; }
            };
            apply.Click += (_, _) =>
            {
                if (source != file || changes.Any(c => !model.Contains(c.Page))) { Clear(); return; }
                Snapshot();
                foreach (var group in changes.GroupBy(c => c.Page))
                {
                    var edits = group.Key.Edits.ToDictionary(e => e.Run);
                    foreach (var change in group) edits[change.Edit.Run] = change.Edit;
                    group.Key.Edits = [.. edits.Values];
                }
                SelectTarget();
                UpdatePreview();
                refreshToolbar();
                dialog.Close();
            };
            dialog.ShowDialog();
        }

        bool Preflight(IReadOnlyList<PageItem> pages)
        {
            var warnings = pages.SelectMany(p => p.Edits).SelectMany(e =>
                PdfInlineText.Preflight(e.Value, e.Effective, e.Format == null ? e.Run.FontName : null))
                .Concat(pages.SelectMany(p => overlays.TryGetValue(p.SourceIndex, out var list)
                    ? list.Where(o => o.Text != null).SelectMany(o => PdfInlineText.Preflight(o.Text!, FormatOf(o, p)))
                    : Enumerable.Empty<string>())).Distinct().ToArray();
            return warnings.Length == 0 || MessageBox.Show(window, string.Join("\n", warnings) + "\n\nContinue saving?",
                "PDF preflight", MessageBoxButton.OKCancel, MessageBoxImage.Warning) == MessageBoxResult.OK;
        }

        async void Save(bool export)
        {
            inline.Finish(true);
            if (model.Count == 0 || source == null)
            {
                statusFile.Text = L10n.T("No PDF loaded");
                Log.Write("PDF editor save skipped: no source or pages");
                return;
            }
            if (!Preflight(model)) return;
            var dialog = new SaveFileDialog
            {
                Title = L10n.T(export ? "Export PDF" : "Save PDF"),
                Filter = "PDF files (*.pdf)|*.pdf",
                FileName = Path.GetFileNameWithoutExtension(source) + (export ? "-export.pdf" : "-edited.pdf"),
            };
            if (dialog.ShowDialog(window) != true) return;
            statusFile.Text = L10n.T("Saving PDF...");
            try
            {
                var generated = await SavePages(source, model);
                await Task.Run(() => File.Copy(generated, dialog.FileName, true));
                statusFile.Text = L10n.T("PDF saved");
                Log.Write($"PDF editor saved: {dialog.FileName}");
            }
            catch (Exception e)
            {
                Log.Write(e, "PDF editor save failed");
                statusFile.Text = L10n.T("Could not save PDF.");
                MessageBox.Show(window, L10n.T("Could not save PDF."), L10n.T("PDF Editor"),
                    MessageBoxButton.OK, MessageBoxImage.Error);
            }
        }

        async Task MergeFiles(IReadOnlyList<string> files)
        {
            try
            {
                var outputs = await PdfOps.Merge(files, new OperationContext());
                source = outputs.FirstOrDefault();
                if (source != null)
                {
                    WatchSource(source);
                    Load(source);
                }
            }
            catch (Exception e)
            {
                Log.Write(e, "PDF merge failed");
                MessageBox.Show(window, L10n.T("Could not merge PDFs."), L10n.T("PDF Editor"),
                    MessageBoxButton.OK, MessageBoxImage.Error);
            }
        }

        async Task ExtractSelected(string file, IReadOnlyList<PageItem> pages)
        {
            if (!Preflight(pages)) return;
            var dialog = new SaveFileDialog
            {
                Title = L10n.T("Extract pages"),
                Filter = "PDF files (*.pdf)|*.pdf",
                FileName = Path.GetFileNameWithoutExtension(file) + "-selected.pdf",
            };
            if (dialog.ShowDialog(window) != true) return;
            try
            {
                var generated = await SavePages(file, pages);
                await Task.Run(() => File.Copy(generated, dialog.FileName, true));
            }
            catch (Exception e)
            {
                Log.Write(e, "PDF split/extract failed");
                MessageBox.Show(window, L10n.T("Could not extract pages."), L10n.T("PDF Editor"),
                    MessageBoxButton.OK, MessageBoxImage.Error);
            }
        }

        void SetZoom(double value)
        {
            fitWidth = false;
            zoom = Math.Clamp(value, 25, 400);
            UpdatePreview();
            canvasScroll.ScrollToHome();
            refreshToolbar();
        }

        Button ToolbarButton(UIElement content, Action action, string help)
        {
            var button = new Button
            {
                Content = content,
                Width = 34,
                Height = 30,
                Margin = new Thickness(2, 0, 2, 0),
                ToolTip = L10n.T(help),
                Cursor = Cursors.Hand,
                Style = actionStyle,
                Foreground = Theme.Ink,
            };
            button.Click += (_, _) => { inline.Finish(true); action(); };
            return button;
        }

        TextBlock ToolGlyph(string glyph) => new()
        {
            Text = glyph,
            FontFamily = new FontFamily("Segoe MDL2 Assets"),
            FontSize = 15,
            Foreground = Brushes.Gainsboro,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var pageActions = new WrapPanel { Width = 164 };
        var toolbar = new StackPanel { Orientation = Orientation.Horizontal, Height = 46, VerticalAlignment = VerticalAlignment.Center };
        var undoButton = ToolbarButton(ToolGlyph("\uE7A7"), () => Restore(false), "Undo (Ctrl+Z)");
        toolbar.Children.Add(undoButton);
        var redoButton = ToolbarButton(ToolGlyph("\uE7A6"), () => Restore(true), "Redo (Ctrl+Y)");
        toolbar.Children.Add(redoButton);
        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        var rotateLeft = ToolbarButton(UI.Text("↶", 19, FontWeights.Normal, Brushes.WhiteSmoke), () => Rotate(270), "Rotate 90 degrees counter-clockwise");
        var rotate180 = ToolbarButton(UI.Text("180°", 11, FontWeights.Normal, Brushes.Silver), () => Rotate(180), "Rotate 180 degrees");
        var rotateRight = ToolbarButton(UI.Text("↷", 19, FontWeights.Normal, Brushes.WhiteSmoke), () => Rotate(90), "Rotate 90 degrees clockwise");
        pageActions.Children.Add(rotateLeft);
        pageActions.Children.Add(rotate180);
        pageActions.Children.Add(rotateRight);
        var moveUp = ToolbarButton(ToolGlyph("\uE70E"), () => Move(-1), "Move page up");
        var moveDown = ToolbarButton(ToolGlyph("\uE70D"), () => Move(1), "Move page down");
        var delete = ToolbarButton(ToolGlyph("\uE74D"), () => Delete(), "Delete selected pages");
        pageActions.Children.Add(moveUp);
        pageActions.Children.Add(moveDown);
        pageActions.Children.Add(delete);
        var zoomOut = ToolbarButton(ToolGlyph("\uE71F"), () => SetZoom(zoom - 25), "Zoom out");
        var zoomIn = ToolbarButton(ToolGlyph("\uE8A3"), () => SetZoom(zoom + 25), "Zoom in");
        toolbar.Children.Add(zoomOut);
        toolbar.Children.Add(toolbarZoom.Pad(4, 0));
        toolbar.Children.Add(zoomIn);
        var fit = ToolbarButton(UI.Text("Fit", 11, FontWeights.Normal, Brushes.Silver), () =>
        {
            if (current < 0 || current >= model.Count || model[current].Thumbnail == null) return;
            fitWidth = true;
            FitToWidth();
        }, "Fit to window");
        toolbar.Children.Add(fit);
        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        var save = ToolbarButton(ToolGlyph("\uE74E"), () => Save(false), "Save PDF");
        var export = ToolbarButton(ToolGlyph("\uEDE1"), () => Save(true), "Export PDF");
        toolbar.Children.Add(save);
        export.Content = "Export";
        export.Width = 65;
        toolbar.Children.Add(export);

        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        pageActions.Children.Add(ToolbarButton(ToolGlyph("\uECCD"), () =>
        {
            var dialog = new OpenFileDialog
            {
                Title = L10n.T("Merge PDFs"),
                Filter = "PDF files (*.pdf)|*.pdf",
                Multiselect = true,
            };
            if (dialog.ShowDialog(window) != true) return;
            _ = MergeFiles([source!, .. dialog.FileNames]);
        }, "Merge PDFs"));
        pageActions.Children.Add(ToolbarButton(ToolGlyph("\uEBD2"), () =>
        {
            if (source == null || selected.Count == 0) return;
            _ = ExtractSelected(source, selected.OrderBy(i => i).Select(i => model[i]).ToList());
        }, "Extract selected pages"));

        void RefreshToolbar()
        {
            var hasSelection = selected.Count > 0;
            SyncTools();
            undoButton.IsEnabled = history.CanUndo;
            redoButton.IsEnabled = history.CanRedo;
            rotateLeft.IsEnabled = hasSelection;
            rotate180.IsEnabled = hasSelection;
            rotateRight.IsEnabled = hasSelection;
            moveUp.IsEnabled = selected.Count == 1 && selected.Single() > 0;
            moveDown.IsEnabled = selected.Count == 1 && selected.Single() < model.Count - 1;
            delete.IsEnabled = hasSelection && selected.Count < model.Count;
            zoomOut.IsEnabled = model.Count > 0 && zoom > 25;
            zoomIn.IsEnabled = model.Count > 0 && zoom < 400;
            fit.IsEnabled = model.Count > 0;
            save.IsEnabled = model.Count > 0;
            export.IsEnabled = model.Count > 0;
        }
        var glass = new LinearGradientBrush(Color.FromRgb(39, 40, 48), Color.FromRgb(22, 23, 30), 90);
        toolbar.Background = glass;
        toolbarZoom.Foreground = silver;
        canvasScroll.Background = new SolidColorBrush(Color.FromRgb(14, 15, 20));
        thumbnailScroll.Background = Brushes.Transparent;
        var dock = new DockPanel();
        var rail = new Border { Width = 190, Background = glass, Child = dock };
        var objects = new ListBox { Height = Math.Clamp(SystemParameters.WorkArea.Height * .29, 154, 298), Margin = new Thickness(5, 0, 5, 6), Background = Brushes.Transparent, BorderThickness = new Thickness(0) };
        var notice = UI.Text("", 11, FontWeights.Normal, Brushes.LightPink);
        notice.TextWrapping = TextWrapping.Wrap;
        void DockChild(UIElement item, Dock side)
        {
            DockPanel.SetDock(item, side);
            dock.Children.Add(item);
        }
        DockChild(UI.Text("PAGES", 11, FontWeights.Bold, silver).Pad(10, 6), Dock.Top);
        pageActions.HorizontalAlignment = HorizontalAlignment.Center;
        pageActions.Margin = new Thickness(0, 0, 0, 6);
        foreach (Button action in pageActions.Children) action.Margin = new Thickness(3, 2, 3, 2);
        DockChild(pageActions, Dock.Top);
        ScrollViewer.SetHorizontalScrollBarVisibility(objects, ScrollBarVisibility.Disabled);
        DockChild(objects, Dock.Bottom);
        DockChild(notice, Dock.Bottom);
        DockChild(UI.Text("OBJECTS", 11, FontWeights.Bold, silver).Pad(10, 6), Dock.Bottom);
        DockChild(new Border { Height = 1, Background = Theme.Hairline }, Dock.Bottom);
        dock.Children.Add(thumbnailScroll);
        PdfDetection? detection = null;
        void Objects()
        {
            objects.Items.Clear();
            if (current < 0 || current >= model.Count) return;
            var page = model[current];
            void Row(string label, Action pick)
            {
                var caption = new TextBlock { Text = label, TextTrimming = TextTrimming.CharacterEllipsis,
                    FontSize = 12, Foreground = silver };
                var item = new ListBoxItem { Content = caption, Foreground = silver, ToolTip = label };
                item.Selected += (_, _) => { SetOverlayMode(""); pick(); RenderOverlays(); };
                objects.Items.Add(item);
            }
            if (overlays.TryGetValue(page.SourceIndex, out var items))
                for (var i = 0; i < items.Count; i++)
                {
                    int index = i;
                    Row($"{items[i].Kind}   {items[i].Text}", () => SelectTarget(null, index));
                }
            if (detection == null) return;
            foreach (var run in detection.Runs.Where(r => r.Page == page.SourceIndex &&
                !page.Edits.Any(e => e.Run == r && e.Removal != PdfRemoval.None)))
                Row(page.Edits.FirstOrDefault(e => e.Run == run)?.Value ?? run.Text, () => SelectTarget(run));
        }
        inline.Detected = result => { detection = result; notice.Text = result.Notice; Objects(); };
        refreshToolbar = () => { RefreshToolbar(); Objects(); };
        RefreshToolbar();
        if (source != null) Load(source);

        Button Command(string label, Action action)
        {
            var button = new Button { Content = label, MinWidth = label.Length * 7 + 24, Height = 30, Margin = new Thickness(3, 0, 3, 0),
                Padding = new Thickness(10, 0, 10, 0), Style = actionStyle, Foreground = silver };
            button.Click += (_, _) => { inline.Finish(true); action(); };
            return button;
        }
        void Toggle(UIElement panel) => panel.Visibility = panel.IsVisible ? Visibility.Collapsed : Visibility.Visible;
        Button PanelButton(string title, UIElement panel)
        {
            var button = Command(title, () => Toggle(panel));
            void Update()
            {
                bool open = panel.Visibility == Visibility.Visible;
                button.Content = title + (open ? "  −" : "  +");
                button.Background = open ? new SolidColorBrush(Color.FromRgb(89, 40, 58)) : (Brush)theme["EditorPlate"];
                button.ToolTip = (open ? "Hide " : "Show ") + title;
            }
            panel.IsVisibleChanged += (_, _) => Update();
            Update();
            return button;
        }
        toolbar.Children.Insert(0, PanelButton("Pages", rail));
        toolbar.Children.Remove(save);
        save.Content = "Save";
        save.Width = 76;
        save.Background = new SolidColorBrush(Color.FromRgb(174, 29, 60));
        save.Foreground = Brushes.White;
        toolbar.Children.Insert(1, save);
        toolbar.Children.Add(PanelButton("Toolbox", toolbox));
        toolbar.Children.Add(Command("Enhance", Enhance));
        toolbar.Children.Add(Command("Find / Replace", Find));
        toolbar.Children.Add(Command("Redact", Redact));
        var body = new DockPanel();
        DockPanel.SetDock(toolbox, Dock.Right);
        body.Children.Add(toolbox);
        DockPanel.SetDock(rail, Dock.Left);
        body.Children.Add(rail);
        body.Children.Add(canvasScroll);

        var statusBar = new Grid { Height = 32, Background = panelBrush };
        statusBar.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        statusBar.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        statusBar.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        statusBar.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        statusBar.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        statusFile.Margin = new Thickness(10, 0, 8, 0);
        statusFile.VerticalAlignment = VerticalAlignment.Center;
        var pageSeparator = new Border { Width = 1, Height = 14, Background = Theme.Hairline, Margin = new Thickness(8, 0, 8, 0), VerticalAlignment = VerticalAlignment.Center };
        var zoomSeparator = new Border { Width = 1, Height = 14, Background = Theme.Hairline, Margin = new Thickness(8, 0, 8, 0), VerticalAlignment = VerticalAlignment.Center };
        statusPage.Margin = new Thickness(0, 0, 0, 0);
        statusPage.VerticalAlignment = VerticalAlignment.Center;
        statusZoom.Margin = new Thickness(0, 0, 10, 0);
        statusZoom.VerticalAlignment = VerticalAlignment.Center;
        Grid.SetColumn(statusFile, 0);
        Grid.SetColumn(pageSeparator, 1);
        Grid.SetColumn(statusPage, 2);
        Grid.SetColumn(zoomSeparator, 3);
        Grid.SetColumn(statusZoom, 4);
        statusBar.Children.Add(statusFile);
        statusBar.Children.Add(pageSeparator);
        statusBar.Children.Add(statusPage);
        statusBar.Children.Add(zoomSeparator);
        statusBar.Children.Add(statusZoom);

        var root = new Grid { SnapsToDevicePixels = true, UseLayoutRounding = true };
        root.Resources.MergedDictionaries.Add(theme);
        statusFile.TextAlignment = TextAlignment.Left;
        statusFile.TextTrimming = TextTrimming.CharacterEllipsis;
        statusFile.HorizontalAlignment = HorizontalAlignment.Stretch;
        var commands = new ScrollViewer { Content = toolbar, VerticalScrollBarVisibility = ScrollBarVisibility.Disabled,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Auto };
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(Math.Clamp(SystemParameters.WorkArea.Height - 230, 440, 705)) });
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        Grid.SetRow(commands, 0);
        Grid.SetRow(body, 1);
        Grid.SetRow(statusBar, 2);
        root.Children.Add(commands);
        root.Children.Add(body);
        root.Children.Add(statusBar);
        window.Body = root;
        UpdateStatus();
        return window;
    }
}
