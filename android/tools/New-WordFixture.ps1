# Optional Microsoft Word integration fixture. Never use a personal document here.
# Copy the resulting Word.pdf into the test app's files directory, run PdfChecks
# with -e ui word and retrieve Word-edited.pdf and Word-colored.pdf alongside it.
# Verify with python android/tools/check-fidelity.py verify-word.
$ErrorActionPreference = 'Stop'
$folder = Join-Path $PSScriptRoot '../build/audit/seamless-edit/test-c'
New-Item -ItemType Directory -Force -Path $folder | Out-Null
$output = Join-Path (Resolve-Path $folder).Path 'Word.pdf'
if (Test-Path -LiteralPath $output) { throw "Fixture already exists at $output" }
$word = New-Object -ComObject Word.Application
try {
    $word.Visible = $false
    $word.DisplayAlerts = 0
    $doc = $word.Documents.Add()
    try {
        $doc.PageSetup.PageWidth = 612
        $doc.PageSetup.PageHeight = 792
        $doc.PageSetup.TopMargin = 70.8
        $doc.PageSetup.RightMargin = 70.8
        $sel = $word.Selection
        $sel.RtlPara()
        $sel.Font.NameBi = "Traditional Arabic"
        $sel.Font.SizeBi = 30
        $sel.Font.BoldBi = -1
        $sel.Font.Color = 0x5D361B
        $sel.TypeText("بحث حول القانون 30-90")
        $sel.TypeParagraph()
        $sel.Font.NameBi = "Arial"
        $sel.Font.SizeBi = 20
        $sel.Font.BoldBi = 0
        $sel.Font.Color = 0x2B2B2B
        $sel.TypeText("نموذج تجريبي لاختبار تحرير النص العربي")
        $sel.TypeParagraph()
        $sel.TypeText("رقم الملف 2025-12-18")
        $doc.ExportAsFixedFormat($output, 17)
    } finally {
        $doc.Close(0)
    }
} finally {
    $word.Quit(0)
}
Get-Item -LiteralPath $output
