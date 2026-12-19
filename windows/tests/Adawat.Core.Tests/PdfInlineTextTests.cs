#if WINDOWS
using Adawat.Core.Pdf;
using PdfSharp.Drawing;
using PdfSharp.Pdf;
using System.Text;

namespace Adawat.Core.Tests;

public class PdfInlineTextTests
{
    private static string Source(string directory, bool subset)
    {
        var path = Path.Combine(directory, "original.pdf");
        if (subset)
        {
            using var pdf = new PdfDocument();
            var page = pdf.AddPage();
            page.Width = XUnit.FromPoint(300);
            page.Height = XUnit.FromPoint(200);
            using (var g = XGraphics.FromPdfPage(page))
            {
                var font = new XFont("Arial", 16, XFontStyleEx.Regular, new XPdfFontOptions(PdfFontEncoding.Unicode));
                g.DrawString("Original", font, XBrushes.Red, 20, 40);
                g.DrawString("Neighbor", font, XBrushes.Black, 20, 90);
            }
            pdf.Save(path);
        }
        else
        {
            const string content = "BT /F1 16 Tf 1 0 0 rg 20 160 Td (Original) Tj ET\nBT /F1 16 Tf 20 110 Td (Neighbor) Tj ET";
            string[] objects = [
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
                $"<< /Length {content.Length} >>\nstream\n{content}\nendstream"
            ];
            var pdf = new StringBuilder("%PDF-1.7\n");
            var offsets = new StringBuilder("xref\n0 6\n0000000000 65535 f \n");
            for (var i = 0; i < objects.Length; i++)
            {
                offsets.Append($"{pdf.Length:D10} 00000 n \n");
                pdf.Append($"{i+1} 0 obj\n{objects[i]}\nendobj\n");
            }
            File.WriteAllText(path, $"{pdf}{offsets}trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n{pdf.Length}\n%%EOF\n", Encoding.ASCII);
        }
        return path;
    }

    [Theory]
    [InlineData(PdfRemoval.Remove)]
    [InlineData(PdfRemoval.Flatten)]
    public async Task RemoveWithoutLeavingOriginalText(PdfRemoval mode)
    {
        var folder = Directory.CreateTempSubdirectory();
        try
        {
            var path = Source(folder.FullName, false);
            var run = PdfInlineText.Detect(path, 0).Runs.First();
            var prepared = PdfInlineText.Apply(path, [new(run, "", Removal: mode)]);
            var saved = await PdfOps.SaveEditor(path, [new PageSlot(0)],
                new Dictionary<int, IReadOnlyList<PdfOverlay>>(), new OperationContext(), prepared);
            Assert.DoesNotContain("Original", Encoding.ASCII.GetString(File.ReadAllBytes(saved)));
            var remaining = PdfInlineText.Detect(saved, 0);
            Assert.DoesNotContain(remaining.Runs, r => r.Text == "Original");
            if (mode == PdfRemoval.Remove) Assert.Contains(remaining.Runs, r => r.Text == "Neighbor");
            else Assert.Contains("OCR", remaining.Notice);
            using var input = File.OpenRead(saved);
            using var image = PDFtoImage.Conversion.ToImage(input, options: new PDFtoImage.RenderOptions(
                Dpi: 72, BackgroundColor: SkiaSharp.SKColors.White));
            Assert.Equal(mode == PdfRemoval.Flatten, image.GetPixel(40, 35).Red < 50);
            // The second BT inherits the first object’s red nonstroking color.
            Assert.Contains(Enumerable.Range(20, 60), x => image.GetPixel(x, 86).Green < 150);
        }
        finally { folder.Delete(true); }
    }

    private static PdfTextRun Sample(string value) => new(0, 0, value, new(0, 0, 300, 15), 13,
        "Arial", 12, 0xff000000, false, false, false, false, 400, 200);

    [Fact]
    public void TokenAndSentenceBounds()
    {
        var run = Sample("AB-23 12/05/2026 3.14. Next!");
        string[] Parts(PdfHitMode mode) => PdfInlineText.Spans(new(run, run.Text), mode, run.Bounds)
            .Select(s => run.Text.Substring(s.Start, s.Length)).ToArray();
        Assert.Equal(["AB-23", "12/05/2026", "3.14", ".", "Next", "!"], Parts(PdfHitMode.Word));
        Assert.Equal(["AB-23 12/05/2026 3.14.", "Next!"], Parts(PdfHitMode.Sentence));
        Assert.Equal([run.Text], Parts(PdfHitMode.Line));
    }

    [Fact]
    public void BaselineGroupsAndOrdersRtl()
    {
        var left = Sample("שלום") with { IsRtl = true };
        var right = left with { Text = "مرحبا", Bounds = new(310, 0, 40, 15), BaselineY = 14 };
        var lines = PdfInlineText.Lines([left, left with { BaselineY = 30 }, right]).ToArray();
        Assert.Equal(2, lines.Length);
        Assert.Equal([right, left], lines[0]);
        Assert.Equal(2, PdfInlineText.Lines([left, right with { Bounds = new(360, 0, 30, 15) }]).Count());
    }

    [Fact]
    public void ReplacementPreservesTrailingStyleAndSkipsRedactions()
    {
        var run = Sample("ABC abc!");
        var format = PdfInlineText.DefaultFormat(run, run.Text).Apply(8, 7, 1, s => s with { Bold = true });
        var before = new PdfTextEdit(run, run.Text, format);
        var after = PdfInlineText.Replace(before, "abc", "x");
        Assert.Equal("x x!", after.Value);
        Assert.True(after.Effective.At(3).Bold);
        Assert.False(after.Effective.At(2).Bold);
        Assert.Equal("", PdfInlineText.Replace(new(run, "", Removal: PdfRemoval.Remove), "ABC", "a").Value);
    }

    [Fact]
    public void WarnOnlyWhenRequired()
    {
        var format = new PdfTextFormat(new("Arial", 12));
        Assert.Empty(PdfInlineText.Preflight("text", format));
        Assert.Equal(2, PdfInlineText.Preflight("مرحبا", format, "AbsentFontAdawat").Count());
    }

    [Theory]
    [InlineData(false, "Updated")]
    [InlineData(true, "Updated")]
    [InlineData(true, "")]
    [InlineData(true, "مرحبا")]
    public async Task ReplaceOnlyTargetAndPreserveOverlay(bool subset, string value)
    {
        var folder = Directory.CreateTempSubdirectory();
        try
        {
            System.Runtime.CompilerServices.RuntimeHelpers.RunClassConstructor(typeof(PdfOps).TypeHandle); // initialize the shared font resolver before creating the fixture
            var path = Source(folder.FullName, subset);
            var run = PdfInlineText.Read(path, 0).Single(r => r.Text == "Original");
            Assert.Equal(!subset, run.Direct);
            Assert.Equal(40, run.BaselineY, 2);
            Assert.Equal(16, run.FontSize, 2);
            Assert.Equal(0xffff0000u, run.ColorArgb);
            Assert.True(run.ScreenBounds(600, 400).Contains(70, 70));
            var prepared = PdfInlineText.Apply(path, [new(run, value)]);
            var overlays = new Dictionary<int, IReadOnlyList<PdfOverlay>>
            {
                [0] = [new(PdfOverlayKind.Underline, .1, .75, .3, .02)]
            };
            var saved = await PdfOps.SaveEditor(path, [new PageSlot(0)], overlays, new OperationContext(), prepared);
            var result = PdfInlineText.Read(saved, 0);
            Assert.DoesNotContain(result, r => r.Text == "Original");
            Assert.Contains(result, r => r.Text == "Neighbor");
            if (value == "Updated") Assert.Contains(result, r => r.Text == value);
            using var stream = File.OpenRead(saved);
            using var bitmap = PDFtoImage.Conversion.ToImage(stream, options: new PDFtoImage.RenderOptions(
                Dpi: 72, BackgroundColor: SkiaSharp.SKColors.White));
            Assert.True(bitmap.GetPixel(60,150).Red < 100);
            var red = Enumerable.Range(0, 100 * 30).Count(i =>
            {
                var pixel = bitmap.GetPixel(10 + i % 100, 20 + i / 100);
                return pixel.Red > 180 && pixel.Green < 120;
            });
            Assert.Equal(value.Length > 0, red > 8);
        }
        finally { folder.Delete(true); }
    }
}
#endif
