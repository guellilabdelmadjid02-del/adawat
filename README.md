<p align="center">
  <a href="https://github.com/guellilabdelmadjid02-del/adawat/releases/tag/v1.3.2"><img src="docs/assets/hero-banner.png" alt="Adawat — an offline PDF editor for Windows and Android, styled in obsidian and crimson" width="100%"></a>
</p>

<p align="center">
  <a href="https://github.com/guellilabdelmadjid02-del/adawat/releases/tag/v1.3.2"><img alt="Latest release v1.3.2" src="https://img.shields.io/badge/Release-v1.3.2-B7193F?style=for-the-badge"></a>
  <a href="#downloads-and-installation"><img alt="Windows x64 v1.3.2" src="https://img.shields.io/badge/Windows-x64%20v1.3.2-343A46?style=for-the-badge&logo=windows"></a>
  <a href="#downloads-and-installation"><img alt="Android v1.3.1" src="https://img.shields.io/badge/Android-v1.3.1-343A46?style=for-the-badge&logo=android"></a>
</p>

<p align="center">
  <a href="https://github.com/guellilabdelmadjid02-del/adawat/blob/main/LICENSE"><img alt="License GPL 3.0" src="https://img.shields.io/badge/License-GPL--3.0-7A1830?style=for-the-badge"></a>
  <a href="https://github.com/guellilabdelmadjid02-del"><img alt="Copyright 2026 Abd Elmadjid Guellil" src="https://img.shields.io/badge/Enhancements-%C2%A9%202026%20Abd%20Elmadjid%20Guellil-343A46?style=for-the-badge"></a>
</p>

<p align="center">
  An offline PDF editing workflow for Windows and Android.<br>
  Edit Arabic RTL and English text, annotate pages, and make Arabic scans searchable.
</p>

<p align="center">
  <a href="https://github.com/guellilabdelmadjid02-del/adawat/releases/tag/v1.3.2"><strong>Download Adawat v1.3.2</strong></a>
  · <a href="#features">Features</a>
  · <a href="#downloads-and-installation">Install</a>
  · <a href="#license-attribution">License and attribution</a>
</p>

## Product showcase

### Windows · v1.3.2

<p align="center">
  <img src="docs/assets/windows-editor.png" alt="Windows PDF editor with the Obsidian and crimson theme, command bar, page canvas and contextual inspector" width="88%">
</p>
<p align="center"><sub>PDF editing, formatting controls, and the slim command bar.</sub></p>

<p align="center">
  <img src="docs/assets/windows-find.png" alt="Windows Find and Replace panel in Adawat" width="88%">
</p>
<p align="center"><sub>Find and Replace with preview and reversible edits.</sub></p>

<p align="center">
  <img src="docs/assets/qr-hotkey.png" alt="Adawat QR generator open from the new Ctrl+Alt+Q shortcut" width="72%">
</p>
<p align="center"><sub>Open the QR generator anywhere with Ctrl+Alt+Q while Adawat is running.</sub></p>

### Android · v1.3.1

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/assets/android-wheel.png" alt="Android radial wheel with PDF Editor at the top" width="100%"><br><sub>Radial wheel with PDF Editor in Tools.</sub></td>
    <td align="center" width="50%"><img src="docs/assets/android-editor.png" alt="Mobile PDF editor with a single top bar and contextual bottom dock" width="100%"><br><sub>Single command bar and contextual mobile dock.</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/android-arabic.png" alt="Arabic text selected in the mobile PDF editor" width="100%"><br><sub>Arabic RTL text selection and editing.</sub></td>
    <td align="center"><img src="docs/assets/android-english.png" alt="English text selected in the mobile PDF editor" width="100%"><br><sub>English text selection and editing.</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/android-annotate.png" alt="Android annotation tools for PDF pages" width="100%"><br><sub>Eight annotation tools.</sub></td>
    <td align="center"><img src="docs/assets/android-match.png" alt="Arabic text replacement with font matching" width="100%"><br><sub>Font-matched Arabic replacement.</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/android-zoom.png" alt="Pinch zoom in the PDF editor" width="100%"><br><sub>Pinch-to-zoom and precise canvas editing.</sub></td>
    <td align="center"><img src="docs/assets/android-ocr.png" alt="Offline Arabic OCR across a three-page scanned document" width="100%"><br><sub>Offline OCR and searchable text across three pages.</sub></td>
  </tr>
</table>

The [social preview image](docs/assets/social-preview.png) is sized for GitHub. If it is not shown above the repository README, upload it in **Repository Settings → Social preview**.

## Features

| Capability | Windows x64 · v1.3.2 | Android · v1.3.1 |
|---|---|---|
| PDF editing | Inline text editing, formatting inspector, Find and Replace, redaction and preflight | Mobile-first editor with inline editing, Find and Replace, redaction, and preflight |
| Arabic and RTL | Arabic-aware text handling and PDF font fallback | Arabic RTL selection and editing, mixed-script search, searchable Unicode export |
| Scanned PDFs | Edit and annotate PDF pages | Offline Arabic OCR with searchable/selectable text layers across all recognized pages |
| Annotation | Highlight, underline, strikeout, pen, comment, text, image and signature | Eight tools: 01 Highlight · 02 Underline · 03 Strikeout · 04 Freehand Pen · 05 Comment · 06 Text Box · 07 Image · 08 Signature |
| Editing controls | Toolbox, Enhance, formatting inspector, undo/redo and save | Touch-first dock, pinch-to-zoom, undo/redo, save/export and PDF-point formatting |
| Files and privacy | Local processing | Local processing; documents stay on device unless you share or export them |
| Quick QR access | Global **Ctrl+Alt+Q** shortcut | — |

Android Arabic font matching includes measured DejaVu Sans glyph contours as a fallback. That fallback and searchable text improve editing of scanned documents, but recognition and replacement should still be proofread.

## Downloads and installation

Download the latest assets from the [GitHub release](https://github.com/guellilabdelmadjid02-del/adawat/releases/tag/v1.3.2).

### Windows

Download **[Adawat-Setup-x64.exe](https://github.com/guellilabdelmadjid02-del/adawat/releases/download/v1.3.2/Adawat-Setup-x64.exe)** and open it. The installer detects a fresh install, update, or repair, preserves your settings and files, and closes Adawat before replacing its files. Press **Ctrl+Alt+Q** to open the QR generator from anywhere while Adawat is running.

The Windows executable is currently unsigned, so Windows may show a SmartScreen warning. Review the published checksums before running it.

### Android

Download **[Adawat-Android.apk](https://github.com/guellilabdelmadjid02-del/adawat/releases/download/v1.3.2/Adawat-Android.apk)** and open it on Android 10 or later. The Android app is unchanged from v1.3.1. Install over v1.2.1 or v1.3.0 to update in place and keep the existing app data; the package ID and debug signing certificate are unchanged. Android may show the usual prompt for installing an APK downloaded outside Google Play. This APK is debug-signed, not Play Store release-signed.

### Verify SHA-256 on Windows

Run this in PowerShell after downloading an asset:

~~~powershell
Get-FileHash .\Adawat-Android.apk -Algorithm SHA256
Get-FileHash .\Adawat-win-x64-Setup.exe -Algorithm SHA256
~~~

Compare the output with **SHA256SUMS.txt** attached to the release.

## Verification

- Windows shared-core regression suite: **275/275 passed**.
- Android unit tests: **53/53 passed**.
- Android emulator scenarios: **13/13 passed**.
- Native Arabic search and selection checks: **17/17 passed** across the verified PDFium, MuPDF, and Android selection paths.
- The three-page Law 30-90 scan was exported with searchable/selectable Arabic text and checked after save and reopen.

## Known limitations

- OCR can miss or normalize some punctuation, diacritics, bullets, or digits. Proofread extracted text before relying on it.
- PDFium and MuPDF can return mixed Arabic/Latin whole-line text in different BiDi orders, even when phrase and word searches work.
- Some Arabic replacements use a visual fallback when the source font cannot encode the new characters. Searchability of the original text and the replacement rendering are separate checks.
- Redaction export removes the targeted page content/text layer; flattened pages do not sanitize document-wide metadata.
- Windows and Android signing differ: Windows binaries are unsigned and the Android APK is debug-signed.
- Windows is v1.3.2; Android remains v1.3.1.

## License & attribution

Adawat is based on [motalim-ai/adawat](https://github.com/motalim-ai/adawat), licensed under the [GNU General Public License v3.0](LICENSE). The original project's authors retain their copyright. This fork's PDF Editor, Arabic OCR, and release enhancements are credited to **Abd Elmadjid Guellil (guellilabdelmadjid02-del)**. GPLv3 terms apply to the covered work; this project is not proprietary. Third-party components and bundled fonts retain their own licenses, listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

The public repository and official release downloads are available at [guellilabdelmadjid02-del/adawat](https://github.com/guellilabdelmadjid02-del/adawat).
