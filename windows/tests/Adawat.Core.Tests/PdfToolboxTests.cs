using Adawat.Core.Pdf;

namespace Adawat.Core.Tests;

public class PdfToolboxTests
{
    [Fact]
    public void PartialFormattingPreservesNeighborsAndComposes()
    {
        var plain = new PdfTextFormat(new("Arial", 14));
        var bold = plain.Apply(12, 2, 6, s => s with { Bold = true });
        var italic = bold.Apply(12, 4, 6, s => s with { Italic = true });
        Assert.False(plain.At(4).Bold);
        Assert.True(italic.At(3).Bold);
        Assert.False(italic.At(3).Italic);
        Assert.True(italic.At(6).Bold && italic.At(6).Italic);
        Assert.True(italic.At(9).Italic && !italic.At(9).Bold);
        Assert.Equal(plain.Default, italic.At(10));
        Assert.Equal(12, italic.Parts(12).Sum(p => p.Length));
        Assert.Equal(5, italic.Parts(5).Sum(p => p.Length));
    }

    [Fact]
    public void RedoIsDiscardedWhenEditingAfterUndo()
    {
        var history = new EditorHistory<(string Text, int Count, bool Enhanced)>();
        history.Push(("original", 0, false));
        history.Push(("edited", 1, false));
        var polished = ("edited", 1, true);
        var before = history.Undo(polished);
        Assert.Equal(("edited", 1, false), before);
        Assert.Equal(polished, history.Redo(before));
        history.Push(history.Undo(polished));
        Assert.False(history.CanRedo);
        Assert.True(history.CanUndo);
    }

    [Fact]
    public void PolishAndAlignmentAreStableInPagePoints()
    {
        var style = new PdfTextStyle("Arial", 11.89, Ink: 0xffffffee, Background: 0xffffffdd);
        var result = style.Polish();
        Assert.NotEqual(style.Ink, result.Ink);
        Assert.Equal(result, result.Polish());
        Assert.Equal(12, result.Size);
        var format = new PdfTextFormat(result, PdfAlignment.Center);
        Assert.Equal(50, format.Left(20, 100, 40));
        Assert.Equal(80, (format with { Alignment = PdfAlignment.Right }).Left(20, 100, 40));
    }

#if WINDOWS
    [Fact]
    public async Task StyledTextAndInlineEditsKeepFormattingOnSave()
    {
        var folder = Directory.CreateTempSubdirectory();
        try
        {
            System.Runtime.CompilerServices.RuntimeHelpers.RunClassConstructor(typeof(PdfOps).TypeHandle);
            var input = Path.Combine(folder.FullName, "sample.pdf");
            using (var doc = new PdfSharp.Pdf.PdfDocument())
            {
                var page = doc.AddPage();
                page.Width = PdfSharp.Drawing.XUnit.FromPoint(400);
                page.Height = PdfSharp.Drawing.XUnit.FromPoint(300);
                using (var g = PdfSharp.Drawing.XGraphics.FromPdfPage(page))
                    g.DrawString("Initial", new PdfSharp.Drawing.XFont("Arial", 12), PdfSharp.Drawing.XBrushes.Black, 25, 60);
                doc.Save(input);
            }
            var run = PdfInlineText.Read(input, 0).Single();
            var style = new PdfTextStyle("Arial", 18, true, true, true, 0xff185abc, 0xffffff00);
            var format = new PdfTextFormat(style);
            var prepared = PdfInlineText.Apply(input, [new(run, "Edited", format)]);
            var overlays = new Dictionary<int, IReadOnlyList<PdfOverlay>>
            {
                [0] = [new PdfOverlay(PdfOverlayKind.Text, .1, .5, .6, .12, "Styled") { Format = format with { Alignment = PdfAlignment.Right } }]
            };
            var output = await PdfOps.SaveEditor(input, [new(0)], overlays, new OperationContext(), prepared);
            var saved = PdfInlineText.Read(output, 0);
            var note = saved.Single(r => r.Text == "Styled");
            Assert.True(note.Bounds.Left > 190);
            Assert.Equal(18, note.FontSize, 1);
            Assert.True(note.Bold);
            Assert.Contains(saved, r => r.Text == "Edited" && r.Bold);
            Assert.DoesNotContain(saved, r => r.Text == "Initial");
            using var bitmap = PdfOps.RenderPage(output, 0, 72);
            using var pixels = bitmap.GetPixels();
            var yellow = pixels.GetPixel(26, 45).ToColor()!;
            Assert.True(yellow.R > 230 && yellow.G > 230 && yellow.B < 60);
            // The stroke is centered on the fractional baseline offset. Only the two
            // endpoint columns can be partially covered. Require every full column.
            var metrics = new System.Windows.Media.FormattedText("Edited",
                System.Globalization.CultureInfo.InvariantCulture, System.Windows.FlowDirection.LeftToRight,
                new System.Windows.Media.Typeface(new System.Windows.Media.FontFamily("Arial"),
                    System.Windows.FontStyles.Italic, System.Windows.FontWeights.Bold,
                    System.Windows.FontStretches.Normal), style.Size, System.Windows.Media.Brushes.Black, 1);
            int first = (int)Math.Ceiling(run.Bounds.Left);
            int end = (int)Math.Floor(run.Bounds.Left + metrics.WidthIncludingTrailingWhitespace);
            double center = run.BaselineY + style.Size * .1;
            int top = (int)Math.Floor(center - style.Size / 32);
            int bottom = (int)Math.Ceiling(center + style.Size / 32);
            Assert.True(end > first);
            for (int x = first; x < end; x++)
            {
                bool covered = Enumerable.Range(top, bottom - top).Any(y =>
                {
                    var pixel = pixels.GetPixel(x, y).ToColor()!;
                    return pixel.B > pixel.R && pixel.B > pixel.G;
                });
                Assert.True(covered, $"Missing blue underline in column {x} of [{first}, {end})");
            }
        }
        finally { folder.Delete(true); }
    }
#endif
}
