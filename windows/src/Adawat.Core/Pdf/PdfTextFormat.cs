using System.Collections.Immutable;

namespace Adawat.Core.Pdf;

public enum PdfAlignment { Left, Center, Right }

public sealed record PdfTextStyle(string Family, double Size, bool Bold = false, bool Italic = false,
    bool Underline = false, uint Ink = 0xff000000, uint Background = 0)
{
    public PdfTextStyle Polish()
    {
        static double Light(uint rgb)
        {
            static double Linear(byte channel)
            {
                double c = channel / 255d;
                return c <= .04045 ? c / 12.92 : Math.Pow((c + .055) / 1.055, 2.4);
            }
            return .2126 * Linear((byte)(rgb >> 16)) + .7152 * Linear((byte)(rgb >> 8)) + .0722 * Linear((byte)rgb);
        }
        var bg = Background >> 24 == 0 ? 1 : Light(Background);
        var fg = Light(Ink);
        var contrast = (Math.Max(bg, fg) + .05) / (Math.Min(bg, fg) + .05);
        return this with
        {
            Size = Math.Clamp(Math.Round(Size * 2) / 2, 6, 144),
            Ink = contrast >= 4.5 ? Ink : bg > .179 ? 0xff111111u : 0xffffffffu
        };
    }
}

public sealed record PdfStyleRange(int Start, int Length, PdfTextStyle Style);

public sealed record PdfTextFormat(PdfTextStyle Default, PdfAlignment Alignment = PdfAlignment.Left,
    bool Rtl = false, ImmutableArray<PdfStyleRange> Ranges = default)
{
    public PdfTextStyle At(int index) => Ranges.IsDefaultOrEmpty ? Default :
        Ranges.FirstOrDefault(r => index >= r.Start && index < r.Start + r.Length)?.Style ?? Default;

    public double Left(double x, double available, double measured) => Alignment switch
    {
        PdfAlignment.Right => x + available - measured,
        PdfAlignment.Center => x + (available - measured) / 2,
        _ => x
    };

    public IEnumerable<PdfStyleRange> Parts(int length)
    {
        var pos = 0;
        if (!Ranges.IsDefaultOrEmpty)
            foreach (var range in Ranges)
            {
                if (range.Start >= length) break;
                if (pos < range.Start) yield return new(pos, range.Start - pos, Default);
                yield return range with { Length = Math.Min(range.Length, length - range.Start) };
                pos = range.Start + range.Length;
            }
        if (pos < length) yield return new(pos, length - pos, Default);
    }

    public PdfTextFormat Apply(int length, int start, int count, Func<PdfTextStyle, PdfTextStyle> change)
    {
        if (count <= 0 || (start == 0 && count >= length))
            return this with { Default = change(Default), Ranges = Ranges.IsDefaultOrEmpty ? default :
                Ranges.Select(r => r with { Style = change(r.Style) }).ToImmutableArray() };
        int end = Math.Min(length, start + count);
        var result = ImmutableArray.CreateBuilder<PdfStyleRange>();
        foreach (var part in Parts(length))
        {
            int a = part.Start, b = a + part.Length;
            var cuts = new[] { a, Math.Clamp(start, a, b), Math.Clamp(end, a, b), b };
            for (int i = 0; i < 3; i++)
            {
                var left = cuts[i];
                if (left == cuts[i + 1]) continue;
                var style = left >= start && left < end ? change(part.Style) : part.Style;
                if (style == Default) continue;
                if (result.Count > 0 && result[^1].Style == style && result[^1].Start + result[^1].Length == left)
                    result[^1] = result[^1] with { Length = cuts[i + 1] - result[^1].Start };
                else result.Add(new(left, cuts[i + 1] - left, style));
            }
        }
        return this with { Ranges = result.ToImmutable() };
    }
}

public sealed class EditorHistory<T>
{
    private readonly Stack<T> undo = new(), redo = new();
    public bool CanUndo => undo.Count != 0;
    public bool CanRedo => redo.Count != 0;
    public void Clear() { undo.Clear(); redo.Clear(); }
    public void Push(T before) { undo.Push(before); redo.Clear(); }
    public T Undo(T current) { redo.Push(current); return undo.Pop(); }
    public T Redo(T current) { undo.Push(current); return redo.Pop(); }
}
