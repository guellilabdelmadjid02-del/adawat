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
        public BitmapSource? Thumbnail { get; set; }
    }

    public static Window Make(IReadOnlyList<string> files)
    {
        var source = files.FirstOrDefault(file =>
            File.Exists(file) && string.Equals(Path.GetExtension(file), ".pdf", StringComparison.OrdinalIgnoreCase));
        var window = new ToolWindow("PDF Editor", 980);
        FileSystemWatcher? pdfWatcher = null;
        var model = new List<PageItem>();
        var selected = new HashSet<int>();
        var undo = new Stack<List<PageItem>>();
        var redo = new Stack<List<PageItem>>();
        var thumbnails = new StackPanel();
        var thumbnailScroll = new ScrollViewer
        {
            Width = 176,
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
            IsHitTestVisible = false,
            Background = Brushes.Transparent,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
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
        Action<string>? overlaysRefresh = null;
        overlaysRefresh = pdfPath =>
        {
            if (source != null && string.Equals(pdfPath, source, StringComparison.OrdinalIgnoreCase))
                Application.Current.Dispatcher.InvokeAsync(() => { RenderOverlays(); UpdatePreview(); });
        };
        LiveRefresh.OverlaysChanged += overlaysRefresh;
        window.Closed += (_, _) =>
        {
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

        void Snapshot()
        {
            undo.Push(model.Select(page => new PageItem
            {
                SourceIndex = page.SourceIndex,
                Rotation = page.Rotation,
                Thumbnail = page.Thumbnail,
            }).ToList());
            redo.Clear();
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
                canvasImage.Source = null;
                UpdateStatus();
                return;
            }
            var page = model[current];
            canvasImage.Source = page.Thumbnail;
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
            }
            RenderOverlays();
            UpdateStatus();
        }

        void SetOverlayMode(string mode)
        {
            overlayMode = mode;
            overlayCanvas.IsHitTestVisible = mode.Length > 0;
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
            if (current < 0 || current >= model.Count) return;
            var page = model[current];
            if (!overlays.TryGetValue(page.SourceIndex, out var items)) return;
            foreach (var item in items)
            {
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
                    PdfOverlayKind.Comment => new Border
                    {
                        Width = item.Width * overlayCanvas.Width,
                        Height = item.Height * overlayCanvas.Height,
                        Background = new SolidColorBrush(Color.FromArgb(220, 255, 235, 59)),
                        ToolTip = item.Text,
                        Child = new TextBlock
                        {
                            Text = item.Text, FontFamily = new FontFamily("Arial"), FontWeight = FontWeights.Bold,
                            FontSize = item.Height * overlayCanvas.Height * 0.25, Foreground = Brushes.Black,
                            VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(3 * PointScale(), 0, 0, 0),
                        },
                    },
                    PdfOverlayKind.Text or PdfOverlayKind.Signature => new TextBlock
                    {
                        Text = item.Text,
                        FontSize = Math.Max(8, item.Height * overlayCanvas.Height * 0.65),
                        Foreground = Brushes.Black,
                    },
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
                element.IsHitTestVisible = false;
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
            var p = e.GetPosition(overlayCanvas);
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
            var sourceIndex = model[current].SourceIndex;
            if (!overlays.TryGetValue(sourceIndex, out var items)) overlays[sourceIndex] = items = new();
            items.Add(new PdfOverlay(kind, nx, ny, kind is PdfOverlayKind.Highlight or PdfOverlayKind.Underline or PdfOverlayKind.Strikeout ? 0.18 : 0.22,
                kind is PdfOverlayKind.Highlight or PdfOverlayKind.Underline or PdfOverlayKind.Strikeout ? 0.025 : 0.08, text, imagePath));
            RenderOverlays();
            if (source != null) LiveRefresh.NotifyOverlaysChanged(source);
            refreshToolbar();
            statusFile.Text = $"{L10n.T(overlayMode)} — {L10n.T("placed")}";
        };
        overlayCanvas.MouseMove += (_, e) =>
        {
            if (overlayMode != "Pen" || penStart == null) return;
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
                    Background = selected.Contains(index) ? Theme.AccentSoft : Theme.Surface,
                    BorderBrush = selected.Contains(index) ? Theme.Accent : Theme.Hairline,
                    BorderThickness = new Thickness(selected.Contains(index) ? 2 : 1),
                    Cursor = Cursors.Hand,
                };
                var image = new Image
                {
                    Height = 92,
                    Stretch = Stretch.Uniform,
                    Source = model[index].Thumbnail,
                    HorizontalAlignment = HorizontalAlignment.Center,
                };
                if (model[index].Rotation != 0)
                    image.LayoutTransform = new RotateTransform(model[index].Rotation);
                var stack = new StackPanel();
                stack.Children.Add(image);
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
                            if (loadToken.IsCancellationRequested || i >= model.Count) return;
                            using var stream = new MemoryStream(bytes);
                            var bitmap = new BitmapImage();
                            bitmap.BeginInit();
                            bitmap.StreamSource = stream;
                            bitmap.CacheOption = BitmapCacheOption.OnLoad;
                            bitmap.EndInit();
                            bitmap.Freeze();
                            model[i].Thumbnail = bitmap;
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

        async void Save(bool export)
        {
            if (model.Count == 0 || source == null)
            {
                statusFile.Text = L10n.T("No PDF loaded");
                Log.Write("PDF editor save skipped: no source or pages");
                return;
            }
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
                var slots = model.Select(page => new PageSlot(page.SourceIndex, page.Rotation)).ToList();
                var overlaySnapshot = overlays.ToDictionary(pair => pair.Key, pair => (IReadOnlyList<PdfOverlay>)pair.Value);
                var generated = await PdfOps.SaveEditor(source, slots, overlaySnapshot, new OperationContext());
                Log.Write($"PDF editor persisted overlays: {overlaySnapshot.Sum(pair => pair.Value.Count)}");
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
            var dialog = new SaveFileDialog
            {
                Title = L10n.T("Extract pages"),
                Filter = "PDF files (*.pdf)|*.pdf",
                FileName = Path.GetFileNameWithoutExtension(file) + "-selected.pdf",
            };
            if (dialog.ShowDialog(window) != true) return;
            try
            {
                var slots = pages.Select(page => new PageSlot(page.SourceIndex, page.Rotation)).ToList();
                await PdfOps.Organize(file, slots, false, new OperationContext());
                var generated = Output.PathFor(file, "pdf", "organized");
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
                Style = UI.ButtonStyle(false, true),
                Foreground = Theme.Ink,
            };
            button.Click += (_, _) => action();
            return button;
        }

        TextBlock ToolGlyph(string glyph) => new()
        {
            Text = glyph,
            FontFamily = new FontFamily("Segoe MDL2 Assets"),
            FontSize = 15,
            Foreground = Theme.Ink,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var toolbar = new StackPanel { Orientation = Orientation.Horizontal, Height = 38, VerticalAlignment = VerticalAlignment.Center };
        var undoButton = ToolbarButton(ToolGlyph("\uE7A7"), () =>
        {
            if (undo.Count == 0) return;
            redo.Push(model.Select(page => new PageItem { SourceIndex = page.SourceIndex, Rotation = page.Rotation, Thumbnail = page.Thumbnail }).ToList());
            model.Clear();
            model.AddRange(undo.Pop());
            selected.Clear();
            current = model.Count == 0 ? -1 : Math.Min(current, model.Count - 1);
            if (current >= 0) selected.Add(current);
            RenderThumbnails();
            UpdatePreview();
            refreshToolbar();
        }, "Undo / Reset");
        toolbar.Children.Add(undoButton);
        var redoButton = ToolbarButton(ToolGlyph("\uE7A6"), () =>
        {
            if (redo.Count == 0) return;
            undo.Push(model.Select(page => new PageItem { SourceIndex = page.SourceIndex, Rotation = page.Rotation, Thumbnail = page.Thumbnail }).ToList());
            model.Clear();
            model.AddRange(redo.Pop());
            selected.Clear();
            current = model.Count == 0 ? -1 : Math.Min(current, model.Count - 1);
            if (current >= 0) selected.Add(current);
            RenderThumbnails();
            UpdatePreview();
            refreshToolbar();
        }, "Redo");
        toolbar.Children.Add(redoButton);
        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        var rotateLeft = ToolbarButton(ToolGlyph("\uE7AD"), () => Rotate(270), "Rotate 90 degrees counter-clockwise");
        var rotate180 = ToolbarButton(ToolGlyph("180"), () => Rotate(180), "Rotate 180 degrees");
        var rotateRight = ToolbarButton(ToolGlyph("\uE7AD"), () => Rotate(90), "Rotate 90 degrees clockwise");
        toolbar.Children.Add(rotateLeft);
        toolbar.Children.Add(rotate180);
        toolbar.Children.Add(rotateRight);
        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        var moveUp = ToolbarButton(ToolGlyph("\uE70E"), () => Move(-1), "Move page up");
        var moveDown = ToolbarButton(ToolGlyph("\uE70D"), () => Move(1), "Move page down");
        var delete = ToolbarButton(ToolGlyph("\uE74D"), () => Delete(), "Delete selected pages");
        toolbar.Children.Add(moveUp);
        toolbar.Children.Add(moveDown);
        toolbar.Children.Add(delete);
        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        var zoomOut = ToolbarButton(ToolGlyph("\uE71F"), () => SetZoom(zoom - 25), "Zoom out");
        var zoomIn = ToolbarButton(ToolGlyph("\uE8A3"), () => SetZoom(zoom + 25), "Zoom in");
        toolbar.Children.Add(zoomOut);
        toolbar.Children.Add(toolbarZoom.Pad(4, 0));
        toolbar.Children.Add(zoomIn);
        var fit = ToolbarButton(ToolGlyph("⊙"), () =>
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
        toolbar.Children.Add(export);

        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uE8D4"), () => SetOverlayMode("Highlight"), "Highlight"));
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uE8A4"), () => SetOverlayMode("Underline"), "Underline"));
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uE8A5"), () => SetOverlayMode("Strikeout"), "Strikeout"));
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uE90A"), () => SetOverlayMode("Comment"), "Comment"));
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uED0C"), () => SetOverlayMode("Text"), "Text box"));
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uEE56"), () => SetOverlayMode("Pen"), "Freehand pen"));
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uEB9F"), () => SetOverlayMode("Image"), "Insert image"));
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uE8D1"), () => SetOverlayMode("Signature"), "Type or draw signature"));
        toolbar.Children.Add(new Border { Width = 1, Height = 22, Background = Theme.Hairline, Margin = new Thickness(5, 0, 5, 0) });
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uECCD"), () =>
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
        toolbar.Children.Add(ToolbarButton(ToolGlyph("\uEBD2"), () =>
        {
            if (source == null || selected.Count == 0) return;
            _ = ExtractSelected(source, selected.OrderBy(i => i).Select(i => model[i]).ToList());
        }, "Extract selected pages"));

        void RefreshToolbar()
        {
            var hasSelection = selected.Count > 0;
            undoButton.IsEnabled = undo.Count > 0;
            redoButton.IsEnabled = redo.Count > 0;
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
        refreshToolbar = RefreshToolbar;
        RefreshToolbar();
        if (source != null) Load(source);

        var rail = new Border
        {
            Width = 176,
            BorderBrush = Theme.Hairline,
            BorderThickness = new Thickness(0, 0, 1, 0),
            Background = Theme.Surface,
            Child = thumbnailScroll,
        };
        var workspace = new Grid { Height = 610 };
        workspace.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(176) });
        workspace.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        Grid.SetColumn(rail, 0);
        Grid.SetColumn(canvasScroll, 1);
        workspace.Children.Add(rail);
        workspace.Children.Add(canvasScroll);

        var statusBar = new Grid { Height = 30 };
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

        var root = new Grid();
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(610) });
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        Grid.SetRow(toolbar, 0);
        Grid.SetRow(workspace, 1);
        Grid.SetRow(statusBar, 2);
        root.Children.Add(toolbar);
        root.Children.Add(workspace);
        root.Children.Add(statusBar);
        window.Body = root;
        UpdateStatus();
        return window;
    }
}
