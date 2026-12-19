using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using Adawat.Core.Pdf;

namespace Adawat.App.Windows;

// Sibling below the annotation canvas. Native page coordinates survive zoom and rotation.
internal sealed class PdfInlineLayer : Canvas
{
    private readonly Border outline = new()
    {
        BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(2), BorderBrush = Brushes.Firebrick,
        Background = new SolidColorBrush(Color.FromArgb(18, 185, 27, 67)),
        IsHitTestVisible = false, Visibility = Visibility.Collapsed
    };
    private readonly Image image;
    private IReadOnlyList<PdfTextRun> runs = [];
    private readonly Dictionary<int, Rect> revisedBounds = [];
    private PdfTextEdit[] edits = [];
    private string file = "";
    private int page = -1;
    private int revision;
    private TextBox? editor;
    private PdfTextRun? editing;
    private BitmapSource? original;
    private BitmapSource? displayed;
    public Action<PdfTextEdit[]>? Changed { get; set; }
    public Action<PdfTextRun?, int, int>? Selection { get; set; }
    public IEnumerable<Rect> Guides => runs.Select(Region);
    public PdfHitMode Mode { get; set; }
    public Action<PdfDetection>? Detected;
    private PdfSpan? hitSpan;
    private Dictionary<int, PdfTextRun[]> lines = [];
    private (PdfTextRun Run, PdfHitMode Mode, Rect Region, PdfSpan[] Spans)? cache;
    public PdfTextFormat? LiveFormat => editing is { } run && editor is { } box
        ? edits.FirstOrDefault(e => e.Run == run)?.Format ?? PdfInlineText.DefaultFormat(run, box.Text)
        : null;
    public bool Editing => editor != null;
    public Action<string>? Error { get; set; }

    public PdfInlineLayer(Image image)
    {
        this.image = image;
        Background = Brushes.Transparent;
        HorizontalAlignment = HorizontalAlignment.Center;
        VerticalAlignment = VerticalAlignment.Center;
        Children.Add(outline);
        MouseLeave += (_, _) => Hover(null);
        MouseMove += (_, e) => { if (editor == null) Hover(Hit(e.GetPosition(this))); };
        MouseLeftButtonDown += async (_, e) =>
        {
            if (editor != null) { Finish(true); return; }
            if (Hit(e.GetPosition(this)) is not { } run) { Selection?.Invoke(null, 0, 0); return; }
            e.Handled = true;
            await Begin(run);
        };
    }

    public void Reset()
    {
        Finish(false);
        revision++;
        page = -1;
        runs = [];
        revisedBounds.Clear();
        original = displayed = null;
        Hover(null);
    }

    public void Present(string path, int index, BitmapSource bitmap, PdfTextEdit[] changes, Canvas overlay)
    {
        Width = overlay.Width;
        Height = overlay.Height;
        RenderTransform = overlay.RenderTransform?.Clone();
        if (page != index || file != path || original != bitmap || edits != changes)
        {
            Finish(false);
            file = path;
            page = index;
            edits = changes;
            original = displayed = bitmap;
            image.Source = bitmap;
            runs = [];
            Hover(null);
            _ = Refresh(++revision, path, index, changes);
        }
        else if (editor != null) Position();
        else image.Source = displayed;
    }

    private async Task Refresh(int ticket, string path, int index, PdfTextEdit[] changes)
    {
        try
        {
            var result = await Task.Run(() => PdfInlineText.Detect(path, index));
            if (ticket != revision) return;
            if (changes.Length > 0)
            {
                var rendered = await Render(path, index, changes);
                if (ticket != revision) return;
                image.Source = displayed = rendered;
            }
            revisedBounds.Clear();
            foreach (var edit in changes)
            {
                var run = edit.Run;
                var pieces = PdfInlineText.Layout(edit.Value, edit.Effective);
                var width = Math.Max(3, pieces.Sum(p => p.Width));
                var ascent = pieces.Count == 0 ? run.FontSize : pieces.Max(p => p.Ascent);
                var height = pieces.Count == 0 ? run.FontSize : pieces.Max(p => p.Height);
                revisedBounds[run.ObjectIndex] = new Rect(edit.Effective.Left(run.Bounds.Left, run.Bounds.Width, width),
                    run.BaselineY - ascent, width, height);
            }
            cache = null;
            hitSpan = null;
            runs = result.Runs.Where(r => !changes.Any(e => e.Run == r && e.Removal != PdfRemoval.None)).ToArray();
            lines.Clear();
            foreach (var line in PdfInlineText.Lines(runs))
                foreach (var member in line) lines[member.ObjectIndex] = line;
            Detected?.Invoke(result with { Runs = runs });
        }
        catch (Exception e)
        {
            if (ticket == revision) Error?.Invoke(e.Message);
        }
    }

    private static Task<BitmapSource> Render(string path, int index, PdfTextEdit[] changes) =>
        Task.Run<BitmapSource>(() =>
        {
            using var pdf = new MemoryStream(PdfInlineText.Apply(path, changes));
            using var rendered = PdfOps.RenderPage(pdf, index, 144);
            using var png = new MemoryStream(rendered.ToByteArray(ImageMagick.MagickFormat.Png));
            var bitmap = new BitmapImage();
            bitmap.BeginInit();
            bitmap.CacheOption = BitmapCacheOption.OnLoad;
            bitmap.StreamSource = png;
            bitmap.EndInit();
            bitmap.Freeze();
            return bitmap;
        });

    private Rect Region(PdfTextRun run)
    {
        if (!revisedBounds.TryGetValue(run.ObjectIndex, out var rect)) return run.ScreenBounds(Width, Height);
        rect.Scale(Width / run.PageWidth, Height / run.PageHeight);
        return rect;
    }

    private PdfTextRun? Hit(Point point)
    {
        hitSpan = null;
        var run = runs.LastOrDefault(r => Region(r).Contains(point));
        if (run == null) return null;
        var bounds = Region(run);
        if (cache is not { } old || old.Run != run || old.Mode != Mode || old.Region != bounds)
        {
            var edit = edits.FirstOrDefault(e => e.Run == run) ?? new PdfTextEdit(run, run.Text);
            cache = (run, Mode, bounds, PdfInlineText.Spans(edit, Mode, bounds).ToArray());
        }
        hitSpan = cache.Value.Spans.FirstOrDefault(s => s.Bounds.Contains(point));
        return hitSpan == null ? null : run;
    }

    private void Hover(PdfTextRun? run)
    {
        Cursor = run == null ? null : Cursors.IBeam;
        outline.Visibility = run == null ? Visibility.Collapsed : Visibility.Visible;
        if (run == null) return;
        var bounds = hitSpan?.Bounds ?? Region(run);
        if (Mode == PdfHitMode.Line && editor == null && lines.TryGetValue(run.ObjectIndex, out var line))
            foreach (var member in line) bounds.Union(Region(member));
        outline.Width = bounds.Width + 4;
        outline.Height = bounds.Height + 4;
        SetLeft(outline, bounds.Left - 2);
        SetTop(outline, bounds.Top - 2);
    }

    private async Task Begin(PdfTextRun run)
    {
        var selection = hitSpan;
        int ticket = ++revision;
        try
        {
            // Re-render with this object removed. A white cover would destroy non-white backgrounds.
            var mask = edits.Where(e => e.Run.ObjectIndex != run.ObjectIndex)
                .Append(new PdfTextEdit(run, "")).ToArray();
            var clean = await Render(file, page, mask);
            if (ticket != revision || !IsHitTestVisible || !IsLoaded) return;
            var format = edits.FirstOrDefault(e => e.Run == run)?.Effective ?? PdfInlineText.DefaultFormat(run, run.Text);
            var style = format.At(0);
            var face = PdfInlineText.Face(style.Family, style.Bold, style.Italic);
            var argb = style.Ink;
            var value = edits.FirstOrDefault(e => e.Run.ObjectIndex == run.ObjectIndex)?.Value ?? run.Text;
            var rtl = format.Rtl;
            var box = new TextBox
            {
                Style = null, Text = value, FontFamily = face.FontFamily, FontWeight = face.Weight,
                FontStyle = face.Style, BorderThickness = new Thickness(0), Padding = new Thickness(0),
                Background = new SolidColorBrush(Color.FromArgb((byte)(style.Background >> 24), (byte)(style.Background >> 16),
                    (byte)(style.Background >> 8), (byte)style.Background)), BorderBrush = Brushes.Transparent,
                TextDecorations = style.Underline ? TextDecorations.Underline : null,
                Foreground = new SolidColorBrush(Color.FromArgb((byte)(argb >> 24), (byte)(argb >> 16),
                    (byte)(argb >> 8), (byte)argb)),
                FlowDirection = rtl ? FlowDirection.RightToLeft : FlowDirection.LeftToRight,
                TextAlignment = TextAlignment.Left,
                AcceptsReturn = false, TextWrapping = TextWrapping.NoWrap,
                HorizontalScrollBarVisibility = ScrollBarVisibility.Hidden,
                VerticalScrollBarVisibility = ScrollBarVisibility.Hidden
            };
            box.PreviewKeyDown += (_, e) =>
            {
                if (e.Key is not (Key.Enter or Key.Escape)) return;
                e.Handled = true;
                Finish(e.Key == Key.Enter);
            };
            box.LostKeyboardFocus += (_, _) => { if (editor == box) Finish(true); };
            box.SelectionChanged += (_, _) =>
            {
                if (editor == box) Selection?.Invoke(run, box.SelectionStart, box.SelectionLength);
            };
            box.TextChanged += (_, _) =>
            {
                Position();
                if (editor == box) Selection?.Invoke(run, box.SelectionStart, box.SelectionLength);
            };
            editing = run;
            editor = box;
            image.Source = clean;
            Children.Add(box);
            Position();
            box.Focus();
            if (selection != null) box.Select(selection.Start, selection.Length);
            else box.SelectAll();
            Selection?.Invoke(run, box.SelectionStart, box.SelectionLength);
        }
        catch (Exception e)
        {
            if (ticket == revision) { Finish(false); Error?.Invoke(e.Message); }
        }
    }

    private void Position()
    {
        if (editing is not { } run || editor is not { } box) return;
        var bounds = run.ScreenBounds(Width, Height);
        double scale = Height / run.PageHeight;
        var format = edits.FirstOrDefault(e => e.Run == run)?.Format ?? PdfInlineText.DefaultFormat(run, box.Text);
        var rtl = format.Rtl;
        box.FlowDirection = rtl ? FlowDirection.RightToLeft : FlowDirection.LeftToRight;
        box.FontSize = format.At(0).Size * scale;
        var metrics = new FormattedText(box.Text, System.Globalization.CultureInfo.CurrentCulture,
            box.FlowDirection, new Typeface(box.FontFamily, box.FontStyle, box.FontWeight, box.FontStretch),
            box.FontSize, box.Foreground, VisualTreeHelper.GetDpi(this).PixelsPerDip);
        // Anchor the measured line to its reading edge, including when the user switches scripts.
        box.Width = Math.Max(8, metrics.WidthIncludingTrailingWhitespace + 6);
        box.Height = Math.Max(bounds.Height, box.FontSize * box.FontFamily.LineSpacing + 4);
        SetLeft(box, format.Left(bounds.Left, bounds.Width, box.Width - 4) - 2);
        SetTop(box, run.BaselineY * scale - box.FontFamily.Baseline * box.FontSize);
        // The live width can differ from the original span, especially after changing scripts.
        outline.Visibility = Visibility.Visible;
        outline.Width = box.Width + 4;
        outline.Height = box.Height + 2;
        SetLeft(outline, GetLeft(box) - 2);
        SetTop(outline, GetTop(box) - 1);
        outline.Width = box.Width;
        SetLeft(outline, GetLeft(box));
    }

    public void Finish(bool commit)
    {
        if (editor is not { } box || editing is not { } run) return;
        editor = null;
        editing = null;
        Children.Remove(box);
        Hover(null);
        image.Source = displayed;
        var value = box.Text.ReplaceLineEndings(" ");
        if (!commit) { Selection?.Invoke(run, 0, 0); return; }
        if (value == (edits.FirstOrDefault(e => e.Run == run)?.Value ?? run.Text)) return;
        var updated = edits.Where(e => e.Run.ObjectIndex != run.ObjectIndex).ToList();
        var format = edits.FirstOrDefault(e => e.Run == run)?.Format;
        if (value != run.Text || format != null) updated.Add(new(run, value, format));
        Changed?.Invoke(updated.ToArray());
    }
}
