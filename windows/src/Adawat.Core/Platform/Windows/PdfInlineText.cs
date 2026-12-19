using System.Globalization;
using System.Runtime.InteropServices;
using System.Text;
using System.Windows;
using System.Windows.Media;
using PdfSharp.Drawing;
using PdfSharp.Pdf.IO;

namespace Adawat.Core.Pdf;

// Coordinates are in display points, top-left origin, before the editor's additional rotation.
public sealed record PdfTextRun(int Page, int ObjectIndex, string Text, Rect Bounds, double BaselineY,
    string FontName, double FontSize, uint ColorArgb, bool IsRtl, bool Bold, bool Italic, bool Direct,
    double PageWidth, double PageHeight)
{
    public Rect ScreenBounds(double width, double height) => new(Bounds.X * width / PageWidth,
        Bounds.Y * height / PageHeight, Bounds.Width * width / PageWidth, Bounds.Height * height / PageHeight);
}

public sealed record PdfTextEdit(PdfTextRun Run, string Value, PdfTextFormat? Format = null, PdfRemoval Removal = PdfRemoval.None)
{
    public PdfTextFormat Effective => Format ?? PdfInlineText.DefaultFormat(Run, Value);
}

public static partial class PdfInlineText
{
    // PDFtoImage owns PDFium's lifetime. Serialize native operations with thumbnail renders.
    private static T WithDocument<T>(string file, Func<nint,T> action)
    {
        var bytes = File.ReadAllBytes(file);
        lock (PdfOps.RenderGate)
        {
            using var input = new MemoryStream(bytes);
            _ = PDFtoImage.Conversion.GetPageCount(input);
            var pin = GCHandle.Alloc(bytes, GCHandleType.Pinned);
            try
            {
                var doc = FPDF_LoadMemDocument64(pin.AddrOfPinnedObject(), (nuint)bytes.Length, 0);
                if (doc == 0) throw new InvalidDataException("Cannot read PDF text.");
                try { return action(doc); }
                finally { FPDF_CloseDocument(doc); }
            }
            finally { pin.Free(); }
        }
    }

    public static bool HasRtl(string text) => text.Any(c => c is >= '\u0590' and <= '\u08ff'
        or >= '\ufb1d' and <= '\ufdff' or >= '\ufe70' and <= '\ufeff');

    public static IReadOnlyList<PdfTextRun> Read(string file, int index) =>
        WithDocument(file, doc => ReadPage(doc, index));

    private static List<PdfTextRun> ReadPage(nint doc, int index, HashSet<string>? notes = null)
    {
        var page = FPDF_LoadPage(doc, index);
        if (page == 0) throw new InvalidDataException("Cannot load page.");
        var text = FPDFText_LoadPage(page);
        try
        {
            var runs = new List<PdfTextRun>();
            if (text == 0) return runs;
            double width = FPDF_GetPageWidthF(page), height = FPDF_GetPageHeightF(page);
            Point Position(double x, double y)
            {
                if (FPDF_PageToDevice(page, 0, 0, 1000000, 1000000, 0, x, y, out var dx, out var dy) == 0)
                    throw new InvalidDataException("Invalid page coordinates.");
                return new Point(dx * width / 1000000, dy * height / 1000000);
            }
            var count = FPDFPage_CountObjects(page);
            for (int i = 0; i < count; i++)
            {
                var obj = FPDFPage_GetObject(page, i);
                if (FPDFPageObj_GetType(obj) == 5) notes?.Add("Nested forms not editable");
                if (FPDFPageObj_GetType(obj) != 1 || FPDFTextObj_GetTextRenderMode(obj) is 3 or >= 4 ||
                    FPDFPageObj_GetBounds(obj, out var l, out var b, out var r, out var t) == 0 ||
                    FPDFPageObj_GetMatrix(obj, out var matrix) == 0 ||
                    FPDFTextObj_GetFontSize(obj, out var size) == 0) continue;
                var length = FPDFTextObj_GetText(obj, text, null, 0);
                if (length is <= 2 or > 1048576) continue;
                var data = new byte[length];
                if (FPDFTextObj_GetText(obj, text, data, length) != length) continue;
                var value = Encoding.Unicode.GetString(data).TrimEnd('\0');
                if (string.IsNullOrWhiteSpace(value)) continue;
                var origin = Position(matrix.E, matrix.F);
                var axis = Position(matrix.E + matrix.A, matrix.F + matrix.B);
                if (Math.Abs(axis.Y - origin.Y) > .02 || axis.X <= origin.X) { notes?.Add("Rotated text not editable"); continue; }
                var bounds = new Rect(Position(l, t), Position(r, b));
                var em = size * Math.Sqrt(matrix.C * matrix.C + matrix.D * matrix.D);
                if (bounds.Width <= 0 || bounds.Height <= 0 || !double.IsFinite(em) || em <= 0) continue;
                var font = FPDFTextObj_GetFont(obj);
                var nameBytes = new byte[512];
                FPDFFont_GetBaseFontName(font, nameBytes, (nuint)nameBytes.Length);
                var name = Encoding.UTF8.GetString(nameBytes).TrimEnd('\0');
                var flags = FPDFFont_GetFlags(font);
                var bold = FPDFFont_GetWeight(font) >= 600 || name.Contains("Bold", StringComparison.OrdinalIgnoreCase);
                var italic = (flags & 64) != 0 || name.Contains("Oblique", StringComparison.OrdinalIgnoreCase);
                uint color = 0xff000000;
                if (FPDFPageObj_GetFillColor(obj, out var red, out var green, out var blue, out var alpha) != 0)
                    color = alpha << 24 | red << 16 | green << 8 | blue;
                bool direct = !name.Contains('+') && FPDFFont_GetIsEmbedded(font) == 0 &&
                    (name.StartsWith("Helvetica") || name.StartsWith("Times-") || name.StartsWith("Courier"));
                runs.Add(new(index, i, value, bounds, origin.Y, name, em, color, HasRtl(value),
                    bold, italic, direct, width, height));
            }
            return runs;
        }
        finally
        {
            if (text != 0) FPDFText_ClosePage(text);
            FPDF_ClosePage(page);
        }
    }

    public static byte[] Apply(string file, IReadOnlyList<PdfTextEdit> edits)
    {
        var redraw = new List<PdfTextEdit>();
        var bytes = WithDocument(file, doc =>
        {
            foreach (var group in edits.GroupBy(e => e.Run.Page))
            {
                var originals = ReadPage(doc, group.Key).ToDictionary(r => r.ObjectIndex);
                var page = FPDF_LoadPage(doc, group.Key);
                if (page == 0) throw new InvalidDataException();
                try
                {
                    // Removing an object shifts later indices.
                    foreach (var edit in group.OrderByDescending(e => e.Run.ObjectIndex))
                    {
                        var run = edit.Run;
                        if (!originals.TryGetValue(run.ObjectIndex, out var original) || original != run)
                            throw new InvalidDataException("PDF changed. Reopen before editing.");
                        var obj = FPDFPage_GetObject(page, run.ObjectIndex);
                        if (edit.Removal == PdfRemoval.None && edit.Format == null && run.Direct && !run.IsRtl && edit.Value.Length > 0 &&
                            edit.Value.All(c => c is >= ' ' and <= '~') && FPDFText_SetText(obj, edit.Value) != 0)
                            continue;
                        if (FPDFPage_RemoveObject(page, obj) == 0) throw new InvalidDataException("Text removal failed.");
                        FPDFPageObj_Destroy(obj);
                        if (edit.Value.Length > 0 || edit.Removal == PdfRemoval.Flatten) redraw.Add(edit);
                    }
                    if (FPDFPage_GenerateContent(page) == 0) throw new InvalidDataException("Page rewrite failed.");
                }
                finally { FPDF_ClosePage(page); }
            }
            using var output = new MemoryStream();
            WriteBlock write = (_, buffer, length) =>
            {
                try
                {
                    var chunk = new byte[length];
                    Marshal.Copy(buffer, chunk, 0, chunk.Length);
                    output.Write(chunk);
                    return 1;
                }
                catch { return 0; }
            };
            var writer = new Writer(1, Marshal.GetFunctionPointerForDelegate(write));
            var saved = FPDF_SaveAsCopy(doc, ref writer, 2); // full, non-incremental rewrite
            GC.KeepAlive(write);
            if (saved == 0) throw new InvalidDataException("PDF rewrite failed.");
            return output.ToArray();
        });
        if (redraw.Count == 0) return bytes;
        using var stream = new MemoryStream(bytes);
        using var pdf = PdfReader.Open(stream, PdfDocumentOpenMode.Modify);
        foreach (var group in redraw.GroupBy(e => e.Run.Page))
        {
            var page = pdf.Pages[group.Key];
            using var g = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append);
            foreach (var edit in group)
            {
                if (edit.Removal == PdfRemoval.None) Draw(g, edit);
                else if (edit.Removal == PdfRemoval.Flatten)
                {
                    var b = edit.Run.Bounds;
                    g.DrawRectangle(XBrushes.Black, b.X - 1, b.Y - 1, b.Width + 2, b.Height + 2);
                }
            }
        }
        using var destination = new MemoryStream();
        pdf.Save(destination, false);
        return Flatten(destination.ToArray(), edits.Where(e => e.Removal == PdfRemoval.Flatten).Select(e => e.Run.Page).ToHashSet());
    }

    public static string Family(string name)
    {
        var family = name[(name.LastIndexOf('+') + 1)..].Split('-', ',')[0];
        if (family.StartsWith("Times", StringComparison.OrdinalIgnoreCase)) return "Times New Roman";
        if (family.StartsWith("Courier", StringComparison.OrdinalIgnoreCase)) return "Courier New";
        if (family.EndsWith("MT")) family = family[..^2];
        return Families.Value.GetValueOrDefault(family.Replace(" ", ""), "Arial");
    }

    private static readonly Lazy<Dictionary<string,string>> Families = new(() =>
        Fonts.SystemFontFamilies.GroupBy(f => f.Source.Replace(" ", ""), StringComparer.OrdinalIgnoreCase)
            .ToDictionary(g => g.Key, g => g.First().Source, StringComparer.OrdinalIgnoreCase));

    public static Typeface Face(string name, bool bold, bool italic) => new(new FontFamily(Family(name)),
        italic ? FontStyles.Italic : FontStyles.Normal, bold ? FontWeights.Bold : FontWeights.Normal, FontStretches.Normal);

    public static PdfTextFormat DefaultFormat(PdfTextRun run, string value)
    {
        bool rtl = run.IsRtl || HasRtl(value);
        return new(new(Family(run.FontName), run.FontSize, run.Bold, run.Italic, false, run.ColorArgb),
            rtl ? PdfAlignment.Right : PdfAlignment.Left, rtl);
    }

    public static PdfTextFormat OverlayFormat(PdfOverlay item, double height)
    {
        if (item.Format != null) return item.Format;
        bool note = item.Kind == PdfOverlayKind.Comment;
        bool rtl = HasRtl(item.Text ?? "");
        return new(new("Arial", note ? height * .25 : Math.Max(8, height * .65), note,
            Background: note ? 0xdcffeb3bu : 0), rtl ? PdfAlignment.Right : PdfAlignment.Left, rtl);
    }

    public sealed record Piece(string Text, PdfTextStyle Style, double Offset, double Width, double Ascent, double Height);
    public static List<Piece> Layout(string value, PdfTextFormat format)
    {
        var parts = format.Parts(value.Length);
        var pieces = new List<Piece>();
        double x = 0;
        foreach (var part in format.Rtl ? parts.Reverse() : parts)
        {
            var style = part.Style;
            var text = value.Substring(part.Start, part.Length);
            var metrics = new FormattedText(text, CultureInfo.CurrentCulture,
                format.Rtl ? FlowDirection.RightToLeft : FlowDirection.LeftToRight,
                Face(style.Family, style.Bold, style.Italic), style.Size, Brushes.Black, 1);
            pieces.Add(new(text, style, x, metrics.WidthIncludingTrailingWhitespace, metrics.Baseline, metrics.Height));
            x += metrics.WidthIncludingTrailingWhitespace;
        }
        return pieces;
    }

    private static void Draw(XGraphics g, PdfTextEdit edit) =>
        DrawFormatted(g, edit.Value, edit.Effective, edit.Run.Bounds, edit.Run.BaselineY, false);

    internal static void DrawFormatted(XGraphics g, string value, PdfTextFormat format, Rect rect, double? baseline, bool note)
    {
        var pieces = Layout(value, format);
        if (pieces.Count == 0) return;
        double width = pieces.Sum(p => p.Width);
        double lineHeight = pieces.Max(p => p.Height);
        double inset = note ? 3 : 0;
        double x = format.Left(rect.X + inset, rect.Width - inset * 2, width);
        double y = baseline ?? (rect.Top + (note ? (rect.Height - lineHeight) / 2 : 0) + pieces.Max(p => p.Ascent));
        static XColor ColorOf(uint c) => XColor.FromArgb((int)(c >> 24), (byte)(c >> 16), (byte)(c >> 8), (byte)c);
        if (note && format.Default.Background >> 24 != 0)
            g.DrawRectangle(new XSolidBrush(ColorOf(format.Default.Background)), rect.X, rect.Y, rect.Width, rect.Height);
        foreach (var part in pieces)
        {
            var style = part.Style;
            double left = x + part.Offset;
            var brush = new XSolidBrush(ColorOf(style.Ink));
            if (!note && style.Background >> 24 != 0)
                g.DrawRectangle(new XSolidBrush(ColorOf(style.Background)), left, y - part.Ascent, part.Width, part.Height);
            if (style.Underline)
                g.DrawLine(new XPen(ColorOf(style.Ink), Math.Max(.5, style.Size / 16)), left, y + style.Size * .1,
                    left + part.Width, y + style.Size * .1);
            if (!HasRtl(part.Text))
            {
                var flags = (style.Bold ? XFontStyleEx.Bold : 0) | (style.Italic ? XFontStyleEx.Italic : 0);
                var font = new XFont(Family(style.Family), style.Size, flags, new XPdfFontOptions(PdfSharp.Pdf.PdfFontEncoding.Unicode));
                g.DrawString(part.Text, font, brush, left, y);
            }
            else DrawShaped(g, part, brush, left, y, format.Rtl);
        }
    }

    private static void DrawShaped(XGraphics g, Piece part, XBrush brush, double left, double y, bool rtl)
    {
        var style = part.Style;
        var shaped = new FormattedText(part.Text, CultureInfo.CurrentCulture,
            rtl ? FlowDirection.RightToLeft : FlowDirection.LeftToRight,
            Face(style.Family, style.Bold, style.Italic), style.Size, Brushes.Black, 1);
        var geometry = shaped.BuildGeometry(new Point(left + (rtl ? part.Width : 0), y - shaped.Baseline))
            .GetFlattenedPathGeometry(.03, ToleranceType.Absolute);
        var path = new XGraphicsPath();
        foreach (var figure in geometry.Figures)
        {
            path.StartFigure();
            var last = figure.StartPoint;
            void Line(Point point) { path.AddLine(last.X, last.Y, point.X, point.Y); last = point; }
            foreach (var segment in figure.Segments)
                if (segment is PolyLineSegment poly) foreach (var point in poly.Points) Line(point);
                else if (segment is LineSegment line) Line(line.Point);
            path.CloseFigure();
        }
        if (geometry.Figures.Count > 0) g.DrawPath(brush, path);
    }

    [StructLayout(LayoutKind.Sequential)]
    private readonly record struct Transform(float A, float B, float C, float D, float E, float F);
    [StructLayout(LayoutKind.Sequential)]
    private readonly record struct Writer(int Version, nint Callback);
    [UnmanagedFunctionPointer(CallingConvention.Cdecl)]
    private delegate int WriteBlock(nint writer, nint data, uint length);
    [DllImport("pdfium", ExactSpelling = true)] private static extern nint FPDF_LoadMemDocument64(nint data, nuint size, nint password);
    [DllImport("pdfium", ExactSpelling = true)] private static extern void FPDF_CloseDocument(nint doc);
    [DllImport("pdfium", ExactSpelling = true)] private static extern nint FPDF_LoadPage(nint doc, int index);
    [DllImport("pdfium", ExactSpelling = true)] private static extern void FPDF_ClosePage(nint page);
    [DllImport("pdfium", ExactSpelling = true)] private static extern nint FPDFText_LoadPage(nint page);
    [DllImport("pdfium", ExactSpelling = true)] private static extern void FPDFText_ClosePage(nint text);
    [DllImport("pdfium", ExactSpelling = true)] private static extern float FPDF_GetPageWidthF(nint page);
    [DllImport("pdfium", ExactSpelling = true)] private static extern float FPDF_GetPageHeightF(nint page);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDF_PageToDevice(nint page, int x, int y, int w, int h, int rotation, double px, double py, out int dx, out int dy);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFPage_CountObjects(nint page);
    [DllImport("pdfium", ExactSpelling = true)] private static extern nint FPDFPage_GetObject(nint page, int index);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFPageObj_GetType(nint obj);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFTextObj_GetTextRenderMode(nint obj);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFPageObj_GetBounds(nint obj, out float left, out float bottom, out float right, out float top);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFPageObj_GetMatrix(nint obj, out Transform matrix);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFTextObj_GetFontSize(nint obj, out float size);
    [DllImport("pdfium", ExactSpelling = true)] private static extern uint FPDFTextObj_GetText(nint obj, nint text, [Out] byte[]? data, uint length);
    [DllImport("pdfium", ExactSpelling = true)] private static extern nint FPDFTextObj_GetFont(nint obj);
    [DllImport("pdfium", ExactSpelling = true)] private static extern nuint FPDFFont_GetBaseFontName(nint font, [Out] byte[] data, nuint length);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFFont_GetFlags(nint font);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFFont_GetWeight(nint font);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFFont_GetIsEmbedded(nint font);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFPageObj_GetFillColor(nint obj, out uint r, out uint g, out uint b, out uint a);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFText_SetText(nint obj, [MarshalAs(UnmanagedType.LPWStr)] string text);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFPage_RemoveObject(nint page, nint obj);
    [DllImport("pdfium", ExactSpelling = true)] private static extern void FPDFPageObj_Destroy(nint obj);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDFPage_GenerateContent(nint page);
    [DllImport("pdfium", ExactSpelling = true)] private static extern int FPDF_SaveAsCopy(nint doc, ref Writer writer, uint flags);
}
