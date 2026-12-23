# Changelog

## v1.3.2 — Global QR shortcut

### Windows, macOS and Linux

- Open the QR generator from anywhere with **Ctrl+Alt+Q** on Windows and Linux, or **Option+Command+Q** on macOS.
- Added the shortcut to the macOS menu bar command and registered it for desktop-wide use.
- Linux supports X11 and GNOME Wayland. Other Wayland desktops do not allow apps to register global shortcuts.
- GNOME Wayland users need one sign-out/sign-in after the app update so GNOME reloads the updated extension.
- Added a new QR generator screenshot at `docs/assets/qr-hotkey.png`.

### Verification

- Windows app build: passed.
- Linux app build: passed.
- GNOME extension JavaScript syntax check: passed.
- The macOS implementation could not be built in the Windows release environment.

## v1.3.1 — Android release

**Windows binaries remain at v1.3.0.** This release adds the Android v1.3.1 PDF editing and Arabic OCR work while preserving the existing Android package ID and signing certificate for in-place updates.

### Android

- Added the PDF Editor to the radial wheel's Tools and refined wheel state rendering and navigation.
- Reworked the PDF editor for phones, tablets, and landscape layouts with a compact command bar, contextual dock, centered canvas, and touch-friendly controls.
- Added inline Arabic and English editing, RTL-aware layout, searchable/selectable Arabic export, font matching, and zoom-aware canvas editing.
- Added offline OCR and searchable text layers for scanned Arabic documents, including the three-page Law 30-90 verification document.
- Retained the eight annotation tools: Highlight, Underline, Strikeout, Freehand Pen, Comment, Text Box, Image, and Signature.
- Improved Arabic mixed-script search, text selection, redaction, and saved-PDF checks.
- Added About-screen attribution for the upstream project and this fork's enhancements.

The Android work builds on changes recorded in commits b1dc1c3, bb95f2e, 0f5026b, e9edd3d, 1054906, and f858f29.

### Repository and release materials

- Refreshed the README, screenshots, social preview artwork, and third-party license inventory.
- Added release and upgrade instructions, test summaries, and known limitations.
- Kept the repository license as GPLv3 and retained upstream attribution to [motalim-ai/adawat](https://github.com/motalim-ai/adawat). Android PDF Editor, Arabic OCR, and release enhancements are credited to Abd Elmadjid Guellil (guellilabdelmadjid02-del).

### Verification

- Android unit tests: 53/53 passed.
- Android emulator scenarios: 13/13 passed.
- Native Arabic search and selection queries: 17/17 passed.
- Windows shared-core baseline: 275/275 passed; Windows source and test logic are unchanged.
- Android upgrade identity and debug signing certificate remain compatible with v1.2.1 and v1.3.0 installs.

### Known limitations

- OCR results may need correction for punctuation, diacritics, bullets, and some numbers.
- PDFium and MuPDF may differ in whole-line ordering for mixed Arabic and Latin text.
- Flattened redaction removes targeted page content but does not sanitize document-wide metadata.
- The Android APK is debug-signed. Windows assets in this release remain v1.3.0 and are unsigned.

## v1.3.0 — Windows release

- Shipped the Windows PDF Editor with eight annotation tools, inline text editing, unified Toolbox and Enhance controls, formatting inspector, undo/redo, Find and Replace, redaction, and preflight warnings.
- Refined the Windows editor with the Obsidian and crimson theme, contextual panels, and updated installer flow.
- Added Arabic-aware text handling and PDF font fallback.

See the [v1.3.0 GitHub release](https://github.com/guellilabdelmadjid02-del/adawat/releases/tag/v1.3.0) for the Windows assets and original release notes.
