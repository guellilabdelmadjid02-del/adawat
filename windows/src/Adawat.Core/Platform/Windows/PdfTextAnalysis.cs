using System.Globalization;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Media;
using PdfSharp.Drawing;
using PdfSharp.Pdf;
using PdfSharp.Pdf.IO;

namespace Adawat.Core.Pdf;

public enum PdfHitMode { Line, Word, Sentence }
public enum PdfRemoval { None, Remove, Flatten }
public sealed record PdfDetection(IReadOnlyList<PdfTextRun> Runs, string Notice);
public sealed record PdfSpan(int Start, int Length, Rect Bounds);

public static partial class PdfInlineText
{
    public static PdfDetection Detect(string file, int page) => WithDocument(file, doc =>
    {
        var notes = new HashSet<string>();
        var runs = ReadPage(doc, page, notes);
        if (runs.Count == 0) notes.Add("No editable text · possible scan, OCR needed");
        return new PdfDetection(Lines(runs).SelectMany(line => line).ToArray(), string.Join(" · ", notes));
    });

    public static IEnumerable<PdfTextRun[]> Lines(IEnumerable<PdfTextRun> source)
    {
        var rows = new List<List<PdfTextRun>>();
        foreach (var run in source.OrderBy(r => r.Page).ThenBy(r => r.BaselineY))
        {
            var last = rows.LastOrDefault();
            if (last == null || run.Page != last[0].Page ||
                run.BaselineY - last[0].BaselineY > Math.Max(1, .2 * Math.Min(run.FontSize, last[0].FontSize)))
                rows.Add([run]);
            else last.Add(run);
        }
        foreach (var row in rows)
        {
            var columns = new List<List<PdfTextRun>>();
            foreach (var run in row.OrderBy(r => r.Bounds.Left))
            {
                var previous = columns.LastOrDefault()?.Last();
                if (previous == null || run.Bounds.Left - previous.Bounds.Right > 2 * Math.Max(previous.FontSize, run.FontSize))
                    columns.Add([run]);
                else columns[^1].Add(run);
            }
            foreach (var column in columns) yield return ReadingOrder(column.ToArray());
        }

        static PdfTextRun[] ReadingOrder(PdfTextRun[] ordered)
        {
            if (ordered.Count(r => r.IsRtl) > ordered.Length / 2)
            {
                Array.Reverse(ordered);
                // Preserve logical order within embedded Latin and number sequences.
                for (int i = 0; i < ordered.Length;)
                {
                    if (ordered[i].IsRtl) { i++; continue; }
                    int start = i++;
                    while (i < ordered.Length && !ordered[i].IsRtl) i++;
                    Array.Reverse(ordered, start, i - start);
                }
            }
            return ordered;
        }
    }

    [GeneratedRegex(@"[\p{L}\p{M}\p{N}_]+(?:[./,:@'’+\-٫٬][\p{L}\p{M}\p{N}_]+)*|[^\s]")]
    private static partial Regex Words();
    [GeneratedRegex(@".+?(?:[.!?؟。]+(?=\s|$)|$)")]
    private static partial Regex Sentences();

    public static IEnumerable<PdfSpan> Spans(PdfTextEdit edit, PdfHitMode mode, Rect bounds)
    {
        var value = edit.Value;
        if (mode == PdfHitMode.Line || value.Length == 0)
        {
            yield return new(0, value.Length, bounds);
            yield break;
        }
        var format = edit.Effective;
        var style = format.Default;
        var text = new FormattedText(value, CultureInfo.InvariantCulture,
            format.Rtl ? FlowDirection.RightToLeft : FlowDirection.LeftToRight,
            Face(style.Family, style.Bold, style.Italic), style.Size, Brushes.Black, 1);
        foreach (var part in format.Parts(value.Length))
        {
            var s = part.Style;
            text.SetFontTypeface(Face(s.Family, s.Bold, s.Italic), part.Start, part.Length);
            text.SetFontSize(s.Size, part.Start, part.Length);
        }
        var full = text.BuildHighlightGeometry(default)?.Bounds ?? Rect.Empty;
        if (full.IsEmpty || full.Width <= 0) yield break;
        foreach (Match match in (mode == PdfHitMode.Word ? Words() : Sentences()).Matches(value))
        {
            int start = match.Index + match.Length - match.Value.TrimStart().Length;
            int length = match.Value.Trim().Length;
            if (length == 0) continue;
            var box = text.BuildHighlightGeometry(default, start, length)?.Bounds ?? Rect.Empty;
            if (!box.IsEmpty) yield return new(start, length, new Rect(
                bounds.Left + (box.Left - full.Left) * bounds.Width / full.Width, bounds.Top,
                box.Width * bounds.Width / full.Width, bounds.Height));
        }
    }

    public static PdfTextEdit Replace(PdfTextEdit edit, string query, string replacement)
    {
        ArgumentException.ThrowIfNullOrEmpty(query);
        if (edit.Removal != PdfRemoval.None) return edit;
        var value = edit.Value;
        var format = edit.Format;
        int pos = 0;
        while ((pos = value.IndexOf(query, pos, StringComparison.OrdinalIgnoreCase)) >= 0)
        {
            if (format != null && !format.Ranges.IsDefaultOrEmpty)
            {
                int delta = replacement.Length - query.Length;
                var spans = new List<PdfStyleRange>();
                foreach (var part in format.Parts(value.Length))
                {
                    int end = part.Start + part.Length;
                    if (part.Start < pos) spans.Add(part with { Length = Math.Min(pos, end) - part.Start });
                    int after = Math.Max(pos + query.Length, part.Start);
                    if (after < end) spans.Add(new(after + delta, end - after, part.Style));
                }
                if (replacement.Length > 0) spans.Add(new(pos, replacement.Length, format.At(pos)));
                format = format with { Ranges = [.. spans.OrderBy(s => s.Start)] };
            }
            value = value.Remove(pos, query.Length).Insert(pos, replacement);
            pos += replacement.Length;
        }
        return edit with { Value = value, Format = format };
    }

    public static IEnumerable<string> Preflight(string value, PdfTextFormat format, string? original = null)
    {
        if (value.Length == 0) yield break;
        if (HasRtl(value)) yield return "Arabic or RTL text may use vector outlines and lose searchability.";
        foreach (var name in format.Parts(value.Length).Select(p => p.Style.Family).Append(original).OfType<string>().Distinct())
        {
            var key = name[(name.LastIndexOf('+') + 1)..].Split('-', ',')[0].Replace(" ", "");
            if (Family(name) == "Arial" && !key.Equals("Helvetica", StringComparison.OrdinalIgnoreCase)
                && !key.Equals("ArialMT", StringComparison.OrdinalIgnoreCase) && !Families.Value.ContainsKey(key))
                yield return $"Missing font {name} · Arial substituted";
        }
    }

    private static byte[] Flatten(byte[] bytes, HashSet<int> pages)
    {
        if (pages.Count == 0) return bytes;
        using var input = new MemoryStream(bytes);
        using var src = PdfReader.Open(input, PdfDocumentOpenMode.Import);
        using var output = new PdfDocument();
        for (int i = 0; i < src.PageCount; i++)
        {
            if (!pages.Contains(i)) { output.AddPage(src.Pages[i]); continue; }
            using var stream = new MemoryStream(bytes);
            using var bitmap = PdfOps.RenderPage(stream, i, 216);
            using var png = new MemoryStream(bitmap.ToByteArray(ImageMagick.MagickFormat.Png));
            using var image = XImage.FromStream(png);
            var page = output.AddPage();
            var source = src.Pages[i];
            bool swap = source.Rotate % 180 != 0;
            page.Width = swap ? source.Height : source.Width;
            page.Height = swap ? source.Width : source.Height;
            using var g = XGraphics.FromPdfPage(page);
            g.DrawImage(image, 0, 0, page.Width.Point, page.Height.Point);
        }
        using var destination = new MemoryStream();
        output.Save(destination, false);
        return destination.ToArray();
    }
}
