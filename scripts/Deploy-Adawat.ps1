# Run after saving open work. -WaitForSave requires a new PDF edit and save.
[CmdletBinding()]
param(
    [switch]$VerifyOnly,
    [switch]$WaitForSave,
    [ValidateRange(1,3600)][int]$TimeoutSeconds = 300
)
$ErrorActionPreference = 'Stop'
$bin = 'C:\Users\GUELLIL\Desktop\adawat\windows\src\Adawat.App\bin\Release\net10.0-windows10.0.22621.0'
$dest = Join-Path $env:LOCALAPPDATA 'Programs\Adawat'
$exe = Join-Path $dest 'Adawat.exe'
$logs = Join-Path $env:APPDATA 'Adawat'
$log = Join-Path $logs 'adawat.log'

function Read-AdawatLog {
    if (Test-Path -LiteralPath $log) {
        $body = Get-Content -LiteralPath $log -Raw -Encoding UTF8
        if ($body -match '%PDF-|\x00') { throw 'PDF header or NUL byte detected in adawat.log.' }
        return [string]$body
    }
    return ''
}

$before = Read-AdawatLog
if (!$VerifyOnly) {
    foreach ($name in 'Adawat.exe','Adawat.dll','Adawat.Core.dll','Adawat.runtimeconfig.json','Adawat.deps.json','PdfSharp.dll','runtimes') {
        if (!(Test-Path -LiteralPath (Join-Path $bin $name))) { throw "Missing Release item $name" }
    }
    $backup = Join-Path $env:LOCALAPPDATA ("AdawatBackups\" + (Get-Date -Format yyyyMMdd-HHmmss-fff))
    New-Item -ItemType Directory -Path $backup | Out-Null
    Copy-Item -LiteralPath $exe -Destination $backup
    if ((Get-FileHash $exe).Hash -ne (Get-FileHash "$backup\Adawat.exe").Hash) { throw 'Backup mismatch' }
    Write-Host "Verified executable backup in $backup"
    $running = @(Get-Process -Name Adawat -ErrorAction SilentlyContinue)
    foreach ($proc in $running) {
        Stop-Process -InputObject $proc -Force
        if (!$proc.WaitForExit(10000)) { throw 'Adawat did not stop' }
    }
    # Copy framework-dependent output and native dependencies, excluding separate RID builds.
    Get-ChildItem -LiteralPath $bin -File | Copy-Item -Destination $dest -Force
    Copy-Item -LiteralPath "$bin\runtimes" -Destination $dest -Recurse -Force
    foreach ($name in 'Adawat.exe','Adawat.dll','Adawat.Core.dll','PdfSharp.dll') {
        if ((Get-FileHash "$bin\$name").Hash -ne (Get-FileHash "$dest\$name").Hash) { throw "Mismatch in $name" }
    }
    $old = Join-Path $logs 'adawat.bak.log'
    if (Test-Path -LiteralPath $old -PathType Leaf) { Remove-Item -LiteralPath $old -Force }
    $before = Read-AdawatLog
    $app = Start-Process -FilePath $exe -WorkingDirectory $dest -PassThru
    $deadline = (Get-Date).AddSeconds(30)
    do {
        Start-Sleep -Milliseconds 500
        if ($app.HasExited) { throw "Adawat exited. Check $log" }
        $body = Read-AdawatLog
        if ($body.StartsWith($before)) { $fresh = $body.Substring($before.Length) } else { $fresh = $body }
        if ((Get-Date) -gt $deadline) { throw "No new startup entry in $log" }
    } until ($fresh -match 'started [0-9]')
    Write-Host "Started Adawat PID $($app.Id). Startup logged in $log"
}
if ($WaitForSave) {
    Write-Host 'Open the PDF editor, edit text or add an overlay, then save a new PDF.'
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        Start-Sleep -Seconds 1
        $body = Read-AdawatLog
        if (!$body.StartsWith($before)) { throw 'Log rotated. Repeat the live check with -VerifyOnly -WaitForSave.' }
        $entries = $body.Substring($before.Length)
        if ($entries -match 'PDF editor save failed') { throw "Save failed. Check $log" }
        if ((Get-Date) -gt $deadline) { throw 'Timed out waiting for a new PDF save.' }
    } until ($entries -match 'PDF editor saved: .+')
} else {
    Write-Host 'Checking the latest recorded save, which may predate deployment.'
    $entries = Read-AdawatLog
}
$count = $inlineCount = $null
$save = $null
foreach ($line in ($entries -split '\r?\n')) {
    if ($line -match 'PDF editor persisted inline edits: (\d+)') { $inlineCount = [int]$Matches[1] }
    if ($line -match 'PDF editor persisted overlays: (\d+)') { $count = [int]$Matches[1] }
    if ($line -match 'PDF editor save failed| started [0-9]') { $count = $inlineCount = $null }
    if ($line -match 'PDF editor saved: (.+)$') {
        $save = $Matches[1].Trim()
        $overlays = $count
        $inlineEdits = $inlineCount
        $record = $line
        $count = $inlineCount = $null
    }
}
if (!$save) { throw "No PDF save found in $log" }
$file = Get-Item -LiteralPath $save
$stream = $file.OpenRead()
try {
    $bytes = New-Object byte[] 8
    $n = $stream.Read($bytes,0,8)
    $header = [Text.Encoding]::ASCII.GetString($bytes)
    if ($n -ne 8 -or $header -cnotmatch '^%PDF-\d\.\d$' -or $stream.Length -le 8) { throw "Invalid PDF header or size in $save" }
    Write-Host "$record`nHeader $header | $($stream.Length) bytes | Logged overlays $overlays | Inline edits $inlineEdits"
} finally { $stream.Dispose() }
if (!($overlays -gt 0 -or $inlineEdits -gt 0)) {
    if ($WaitForSave) { throw 'No overlays or inline edits recorded for this save.' }
    Write-Warning 'No overlays or inline edits recorded for this save.'
}
