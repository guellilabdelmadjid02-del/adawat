using Adawat.Core.Pdf;
using PdfSharp.Pdf;

namespace Adawat.Core.Tests;

public class PdfEditorSaveTests
{
    [Fact]
    public async Task SaveEditorPersistsOverlayOutput()
    {
        var folder = Path.Combine(Path.GetTempPath(), "AdawatPdfEditorTests", Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(folder);
        var source = Path.Combine(folder, "source.pdf");
        using (var pdf = new PdfDocument())
        {
            pdf.AddPage();
            pdf.Save(source);
        }

        try
        {
            var overlays = new Dictionary<int, IReadOnlyList<PdfOverlay>>
            {
                [0] = [new(PdfOverlayKind.Text, 0.2, 0.2, 0.3, 0.08, "Test overlay")]
            };
            var output = await PdfOps.SaveEditor(source, [new PageSlot(0)], overlays, new OperationContext());
            Assert.True(File.Exists(output));
            Assert.True(new FileInfo(output).Length > 100);
        }
        finally
        {
            Directory.Delete(folder, true);
        }
    }

    [Theory]
    [InlineData(0, 0, 120, 60)]
    [InlineData(90, 0, 80, 90)]
    [InlineData(180, 0, 120, 60)]
    [InlineData(270, 0, 80, 90)]
    [InlineData(0, 90, 340, 120)]
    [InlineData(0, 180, 480, 340)]
    [InlineData(0, 270, 60, 480)]
    public async Task UnderlineMatchesCanvas(int sourceAngle, int turn, int x, int y)
    {
        var folder = Directory.CreateTempSubdirectory();
        try
        {
            var source = Path.Combine(folder.FullName, "page.pdf");
            using (var doc = new PdfDocument())
            {
                var page = doc.AddPage();
                page.Width = PdfSharp.Drawing.XUnit.FromPoint(600);
                page.Height = PdfSharp.Drawing.XUnit.FromPoint(400);
                page.Rotate = sourceAngle;
                doc.Save(source);
            }
            var overlays = new Dictionary<int, IReadOnlyList<PdfOverlay>>
            {
                [0] = [new(PdfOverlayKind.Underline, .1, .15, .2, .025)]
            };
            var output = await PdfOps.SaveEditor(source, [new PageSlot(0, turn)], overlays, new OperationContext());
            using var stream = File.OpenRead(output);
            using var bitmap = PDFtoImage.Conversion.ToImage(stream, options: new PDFtoImage.RenderOptions(Dpi: 72));
            var pixel = bitmap.GetPixel(x, y);
            Assert.True(pixel.Blue > 200 && pixel.Red < 100, $"Expected blue at ({x}, {y}), got {pixel}");
        }
        finally { folder.Delete(true); }
    }

    [Fact]
    public async Task EveryOverlayRendersInItsTopLeftCanvasRegion()
    {
        var folder = Directory.CreateTempSubdirectory();
        try
        {
            var source = Path.Combine(folder.FullName, "page.pdf");
            var image = Path.Combine(folder.FullName, "stamp.png");
            using (var stamp = new SkiaSharp.SKBitmap(20, 20))
            {
                stamp.Erase(SkiaSharp.SKColors.Green);
                using var data = stamp.Encode(SkiaSharp.SKEncodedImageFormat.Png, 100);
                File.WriteAllBytes(image, data.ToArray());
            }
            using (var doc = new PdfDocument())
            {
                var page = doc.AddPage();
                page.Width = PdfSharp.Drawing.XUnit.FromPoint(800);
                page.Height = PdfSharp.Drawing.XUnit.FromPoint(500);
                doc.Save(source);
            }
            var items = Enum.GetValues<PdfOverlayKind>().Select((kind, i) =>
            {
                var x = i / 8.0 + .02;
                return new PdfOverlay(kind, x, .2, .08, .06, "Test", image)
                {
                    Points = [(x, .2), (x + .08, .23)]
                };
            }).ToArray();
            var overlays = new Dictionary<int, IReadOnlyList<PdfOverlay>> { [0] = items };
            var output = await PdfOps.SaveEditor(source, [new PageSlot(0)], overlays, new OperationContext());
            using var stream = File.OpenRead(output);
            using var bitmap = PDFtoImage.Conversion.ToImage(stream, options: new PDFtoImage.RenderOptions(
                Dpi: 72, BackgroundColor: SkiaSharp.SKColors.White));
            foreach (var item in items)
            {
                var left = (int)Math.Round(item.X * 800);
                bool HasInk(int top, int bottom)
                {
                    for (var y = top; y < bottom; y++)
                        for (var x = left; x < left + 64; x++)
                            if (bitmap.GetPixel(x, y) != SkiaSharp.SKColors.White) return true;
                    return false;
                }
                Assert.True(HasInk(99, 130), $"Missing {item.Kind} at canvas position");
                if (item.Kind == PdfOverlayKind.Image)
                {
                    Assert.Equal(SkiaSharp.SKColors.White, bitmap.GetPixel(left + 5, 115));
                    Assert.Equal(SkiaSharp.SKColors.Green, bitmap.GetPixel(left + 32, 115));
                    Assert.Equal(SkiaSharp.SKColors.White, bitmap.GetPixel(left + 58, 115));
                }
                if (item.Kind == PdfOverlayKind.Comment)
                {
                    var background = bitmap.GetPixel(left + 55, 105);
                    Assert.True(background.Red > 240 && background.Green > 200 && background.Blue < 130);
                    Assert.Contains(Enumerable.Range(0, 64 * 30), i => bitmap.GetPixel(left + i % 64, 100 + i / 64).Red < 100);
                }
                Assert.False(HasInk(350, 450), $"Mirrored {item.Kind}");
            }
        }
        finally { folder.Delete(true); }
    }
}
