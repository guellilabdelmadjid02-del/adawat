"""Build the PDF for PdfChecks -e ui swap and verify the two returned documents.

Run with 'fixture' first. Stage Style.pdf in the debug app's files directory,
run the swap instrumentation, and copy Exact.pdf and Arabic.pdf back alongside
Style.pdf before running 'verify'. Uses PyMuPDF, fontTools and pypdfium2.
"""
import sys
import json
from pathlib import Path
from collections import Counter
import pymupdf as pdf
import pypdfium2 as pdfium

ROOT = Path(__file__).resolve().parents[1] / "build/audit/seamless-edit"


def fixture():
    source = pdf.open()
    page = source.new_page(width=420, height=600)
    page.insert_htmlbox(
        (20, 50, 400, 460),
        '<div dir="rtl" style="text-align:right;font-size:22pt">بحث حول القانون 30-90</div>'
        '<p dir="rtl" style="text-align:right;font-size:17pt">مرحبا بالعالم</p>'
        '<p>Project ID-852</p>',
    )
    doc = pdf.open()
    page = doc.new_page(width=480, height=700)
    page.show_pdf_page(pdf.Rect(30, 50, 450, 650), source, 0)
    page.set_cropbox(pdf.Rect(10, 20, 470, 680))
    doc.subset_fonts()
    for ref, *_ in page.get_xobjects():
        body = doc.xref_stream(ref)
        if b"0 0 0 rg" in body:
            doc.update_stream(ref, body.replace(b"0 0 0 rg", b".10588235 .2117647 .36470588 rg"))
    ref = page.get_contents()[0]
    doc.update_stream(ref, b"q .933333 .913725 .854902 rg 0 0 480 700 re f Q\n" + doc.xref_stream(ref))
    navy = (27/255, 54/255, 93/255)
    gray = (43/255,) * 3
    page.insert_text((41, 249), "BUDGET 2025", fontsize=30, fontname="hebo", color=navy)
    page.insert_text((41, 294), "Review the final amount of 5600.", fontsize=17, color=gray)
    page.insert_text((41, 330), "Payment date: 2025-12-18", fontsize=17, color=gray)
    page.insert_text((41, 379), "Approval 4520", fontsize=16, fontname="hebo", color=navy, fill_opacity=.76)
    ref = page.get_contents()[-1]
    doc.update_stream(ref, doc.xref_stream(ref).replace(b"BT", b"BT 0.7 Tc 1.2 Tw 92 Tz 22 TL"))
    doc.save(ROOT / "Style.pdf", garbage=4, deflate=True)


def delta(a, b):
    return max(abs(x-y) for x, y in zip(a, b))


def render(name, clip, engine):
    path = ROOT / (name + ".pdf")
    if engine == "MuPDF":
        with pdf.open(path) as doc:
            pixels = doc[0].get_pixmap(clip=pdf.Rect(*clip), matrix=pdf.Matrix(3, 3))
            return pixels.width, pixels.height, pixels.samples
    with pdfium.PdfDocument(str(path)) as doc:
        page = doc[0]
        l, t, r, b = clip
        crop = (l, page.get_height()-b, page.get_width()-r, t)
        bmp = page.render(scale=3, crop=crop, rev_byteorder=True)
        raw = bytes(bmp.buffer)
        return bmp.width, bmp.height, b"".join(
            raw[i*bmp.stride:i*bmp.stride+bmp.width*3] for i in range(bmp.height)
        )


def measure(image, area):
    width, height, raw = image
    l, t, r, b = area or (0, 0, width, height)
    hist = Counter(raw[i:i+3] for i in range(0, len(raw), 3))
    bg = hist.most_common(1)[0][0]
    ink = max((c for c in hist if delta(c, bg) > 85), key=hist.get)
    pixels = set()
    for y in range(t, b):
        for x in range(l, r):
            pos = 3*(y*width+x)
            if delta(raw[pos:pos+3], bg) > delta(ink, bg)*.5:
                pixels.add((x, y))
    ys = [y for x, y in pixels]
    # A thickness proxy, not a font weight. Different glyphs have different contours.
    edge = sum((x+dx, y+dy) not in pixels for x, y in pixels
               for dx, dy in [(1, 0), (-1, 0), (0, 1), (0, -1)])
    return bg, ink, max(ys)-min(ys)+1, round(2*len(pixels)/edge, 2)


def verify():
    out = []
    for label, name, clip, area in [
        ("Heading", "Exact", (30, 212, 260, 261), None),
        ("Body", "Exact", (30, 269, 318, 305), None),
        ("Number", "Exact", (30, 75, 255, 113), (120, 0, 222, 110)),
        ("Embedded", "Exact", (30, 150, 170, 182), None),
        ("Opacity", "Exact", (30, 350, 210, 390), None),
        ("Arabic", "Arabic", (30, 70, 270, 117), (520, 0, 715, 140)),
    ]:
        for engine in ["MuPDF", "PDFium"]:
            a = render("Style", clip, engine)
            b = render(name, clip, engine)
            assert a[:2] == b[:2]
            width, height = a[:2]
            combined = b"".join(
                a[2][i:i+3*width] + b"\x17\x19\x25"*12 + b[2][i:i+3*width]
                for i in range(0, len(a[2]), 3*width)
            )
            image = pdf.Pixmap(pdf.csRGB, width*2+12, height, combined, False)
            image.save(ROOT / f"{label}-{engine}.png")
            x, y = measure(a, area), measure(b, area)
            color, paper = delta(x[1], y[1]), delta(x[0], y[0])
            assert color <= 2 and paper <= 2
            assert all(delta(row[2][j:j+3], x[0]) <= 2 for row in (a, b)
                       for j in range(0, width*3, 3))
            assert b"\xff\xff\xff" not in b[2]
            assert abs(x[2]-y[2]) <= 2
            out.append([label, engine, color, paper, x[2], y[2], x[3], y[3]])
    for name, expected in [("Exact", ["2026", "6500", "258", "5420"]), ("Arabic", ["بيت"])]:
        path = ROOT / (name + ".pdf")
        with pdf.open(path) as doc, pdfium.PdfDocument(str(path)) as other:
            for key in expected:
                assert key in doc[0].get_text() and key in other[0].get_textpage().get_text_range()
    (ROOT / "metrics.json").write_text(json.dumps(out))


def verify_word():
    """Check the separate Word-export regression fixture, never an arbitrary user PDF."""
    source = "test-c/Word"
    results = []
    for label in ("Word-edited", "Word-colored"):
        for engine in ("MuPDF", "PDFium"):
            clip = (286, 64, 565, 122)
            width, height, before = render(source, clip, engine)
            _, _, after = render("test-c/" + label, clip, engine)
            # Everything to the left of the edited word (including 30-90)
            # must remain byte-identical in each renderer.
            for i in range(0, len(before), width*3):
                assert before[i:i+648*3] == after[i:i+648*3]
            original = measure((width, height, before), (648, 0, 835, 170))
            saved = measure((width, height, after), (648, 0, 835, 170))
            assert delta(original[0], saved[0]) == 0
            if label == "Word-edited":
                assert delta(original[1], saved[1]) <= 2
                assert abs(original[2]-saved[2]) <= 2
            combined = b"".join(
                before[i:i+width*3] + b"\x17\x19\x25"*10 + after[i:i+width*3]
                for i in range(0, len(before), width*3)
            )
            image = pdf.Pixmap(pdf.csRGB, width*2+10, height, combined, False)
            image.save(ROOT / f"test-c/{label}-{engine}.png")
            results.append([label, engine, original[2], saved[2], original[3], saved[3]])
    path = ROOT / "test-c/Word-edited.pdf"
    with pdf.open(path) as doc, pdfium.PdfDocument(str(path)) as other:
        assert "بيت" in doc[0].get_text() and "بيت" in other[0].get_textpage().get_text_range()
    (ROOT / "test-c/word-metrics.json").write_text(json.dumps(results))


if __name__ == "__main__":
    ROOT.mkdir(parents=True, exist_ok=True)
    {"fixture": fixture, "verify": verify, "verify-word": verify_word}[sys.argv[1]]()
