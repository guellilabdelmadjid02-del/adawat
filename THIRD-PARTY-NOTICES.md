# Third-party notices

This edition is based on [Adawat by motalim-ai](https://github.com/motalim-ai/adawat) under GPLv3. The fork's PDF Editor, Arabic OCR, and release enhancements are credited to Abd Elmadjid Guellil (guellilabdelmadjid02-del). This file combines platform distribution notices with resolved dependency, font, model, and native-library license information.

Adawat itself is licensed under the GNU General Public License v3.0 (see `LICENSE`). The Mac app bundle also
carries two command-line tools, each under its own license. They run as separate programs; Adawat calls them
and does not link to them. The Windows and Linux apps' components are listed in [Windows](#windows) and
[Linux](#linux) below.

## FFmpeg 7.1.1 — GPL v3

`Adawat.app/Contents/Resources/Tools/ffmpeg` is a static build of [FFmpeg](https://ffmpeg.org), configured with
`--enable-gpl --enable-version3 --disable-nonfree`, so the binary as a whole is covered by the
[GNU GPL v3](https://www.gnu.org/licenses/gpl-3.0.html). It contains these libraries:

| Library | Version | License | Source |
| --- | --- | --- | --- |
| FFmpeg | 7.1.1 | LGPL 2.1+ / GPL with the options above | https://ffmpeg.org/releases/ffmpeg-7.1.1.tar.xz |
| x264 | stable branch | GPL 2+ | https://code.videolan.org/videolan/x264 |
| x265 | 4.1 | GPL 2+ | https://bitbucket.org/multicoreware/x265_git |
| LAME | 3.100 | LGPL 2+ | https://lame.sourceforge.io |
| Opus | 1.5.2 | BSD 3-Clause | https://opus-codec.org |
| libogg | 1.3.5 | BSD 3-Clause | https://xiph.org/ogg/ |
| libvorbis | 1.3.7 | BSD 3-Clause | https://xiph.org/vorbis/ |
| libvpx | 1.15.0 | BSD 3-Clause | https://chromium.googlesource.com/webm/libvpx |

**Corresponding source.** `scripts/build-ffmpeg.sh` in this repository downloads exactly these sources from the
addresses above and builds the binary that ships. The SHA-256 of each archive used for the release build:

```
733984395e0dbbe5c046abda2dc49a5544e7e0e1e2366bba849222ae9e3a03b1  ffmpeg-7.1.1.tar.xz
740126cb48549ca4e2f09b4ae13beed592d5b54744044e38f28662fd96d0ba56  x264-stable.tar.bz2
a31699c6a89806b74b0151e5e6a7df65de4b49050482fe5ebf8a4379d7af8f29  x265_4.1.tar.gz
ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e  lame-3.100.tar.gz
65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1  opus-1.5.2.tar.gz
0eb4b4b9420a0f51db142ba3f9c64b333f826532dc0f48c6410ae51f4799b664  libogg-1.3.5.tar.gz
0e982409a9c3fc82ee06e08205b1355e5c6aa4c36bca58146ef399621b0ce5ab  libvorbis-1.3.7.tar.gz
e935eded7d81631a538bfae703fd1e293aad1c7fd3407ba00440c95105d2011e  libvpx-1.15.0.tar.gz
```

If you received Adawat as a binary and cannot reach these addresses, open an issue in this repository and the
same archives will be provided.

## cwebp (libwebp 1.6.0) — BSD 3-Clause

`Adawat.app/Contents/Resources/Tools/cwebp` and the libraries next to it in `Tools/lib` come from
[libwebp](https://chromium.googlesource.com/webm/libwebp) and the image libraries it reads with:

| Library | License |
| --- | --- |
| libwebp, libsharpyuv, libwebpdemux | BSD 3-Clause |
| libpng | PNG Reference Library License v2 |
| libjpeg-turbo | IJG License and BSD 3-Clause |
| libtiff | libtiff License (BSD-like) |
| zstd | BSD 3-Clause |
| liblzma (XZ Utils) | 0BSD |

Copyright for each component belongs to its authors. Their full license texts are in the source archives above.

## Windows

The Windows app (`windows/` in this repository) is built with .NET and installed with an Inno Setup installer.
Everything below is redistributable together with Adawat under the GPL v3.

### FFmpeg 8.1 — GPL v3

`tools\ffmpeg.exe` is the `gpl` build of FFmpeg `n8.1.3-18-g46d899d7a0` from
[BtbN/FFmpeg-Builds](https://github.com/BtbN/FFmpeg-Builds), release `autobuild-2026-10-18-13-01`. It is configured
with `--enable-gpl --enable-version3` and without nonfree components, so the binary as a whole is covered by the
[GNU GPL v3](https://www.gnu.org/licenses/gpl-3.0.html). Its license text ships next to it as
`tools\ffmpeg-LICENSE.txt`. It runs as a separate program; Adawat calls it and does not link to it.

**Corresponding source.** FFmpeg at commit `46d899d7a0` (https://github.com/FFmpeg/FFmpeg), and the build scripts
that pin every bundled library and its version at the release tag above
(https://github.com/BtbN/FFmpeg-Builds/tree/autobuild-2026-10-18-13-01). `windows/tools/fetch-ffmpeg.sh` downloads
exactly these archives:

```
76f92392602b95351f4f057b8f6d74815e8c6947a2495c55193bd92f0ea7a2bd  ffmpeg-n8.1.3-18-g46d899d7a0-win64-gpl-8.1.zip
e3e07f7ec8589b47764ef2ba20ab336bba210e62346ef6c21cca7e584b402fb1  ffmpeg-n8.1.3-18-g46d899d7a0-winarm64-gpl-8.1.zip
```

If you received Adawat as a binary and cannot reach these addresses, open an issue in this repository and the
same sources will be provided.

### Libraries

| Component | License | Source |
| --- | --- | --- |
| .NET runtime and WPF | MIT | https://github.com/dotnet/runtime, https://github.com/dotnet/wpf |
| Magick.NET 15 (with ImageMagick and its image libraries) | Apache 2.0 (ImageMagick License) | https://github.com/dlemstra/Magick.NET |
| PDFtoImage 5 | MIT | https://github.com/sungaila/PDFtoImage |
| PDFium (bblanchon.PDFium) | Apache 2.0 / BSD 3-Clause | https://github.com/bblanchon/pdfium-binaries |
| SkiaSharp | MIT | https://github.com/mono/SkiaSharp |
| PDFsharp 6.2.4 | MIT | https://github.com/empira/PDFsharp |
| PdfPig | Apache 2.0 | https://github.com/UglyToad/PdfPig |
| HtmlAgilityPack | MIT | https://github.com/zzzprojects/html-agility-pack |
| DocumentFormat.OpenXml | MIT | https://github.com/dotnet/Open-XML-SDK |
| ClosedXML, ClosedXML.Parser | MIT | https://github.com/ClosedXML/ClosedXML |
| ExcelNumberFormat, RBush | MIT | https://github.com/andersnm/ExcelNumberFormat, https://github.com/viceroypenguin/RBush |
| SixLabors.Fonts | Apache 2.0 | https://github.com/SixLabors/Fonts |
| ExcelDataReader | MIT | https://github.com/ExcelDataReader/ExcelDataReader |
| Markdig | BSD 2-Clause | https://github.com/xoofx/markdig |
| SharpCompress | MIT | https://github.com/adamhathcock/sharpcompress |
| QRCoder | MIT | https://github.com/codebude/QRCoder |
| ZXing.Net | Apache 2.0 | https://github.com/micjahn/ZXing.Net |
| H.NotifyIcon | MIT | https://github.com/HavenDV/H.NotifyIcon |
| Microsoft Edge WebView2 SDK | BSD 3-Clause | https://www.nuget.org/packages/Microsoft.Web.WebView2 |
| WinRT.Runtime (C#/WinRT) | MIT | https://github.com/microsoft/CsWinRT |
| Microsoft.Windows.SDK.NET (Windows API projection, a system library) | Windows SDK License | https://aka.ms/WinSDKLicenseURL |

The installer is made with [Inno Setup](https://jrsoftware.org/isinfo.php), whose license allows installers for
any program. Copyright for each component belongs to its authors; their full license texts are in their sources.

## Linux

The Linux app (`linux/` in this repository) shares its conversions and tools with the Windows app (`Adawat.Core`)
and draws its windows with Avalonia. It ships as a .deb, an .rpm and an AppImage. Everything below is
redistributable together with Adawat under the GPL v3.

### FFmpeg 8.1 — GPL v3 (AppImage only)

The .deb and .rpm use the distribution's own `ffmpeg`. The AppImage carries `usr/lib/adawat/tools/ffmpeg` and
`ffprobe`: the static `gpl` build of FFmpeg `n8.1.3-18-g46d899d7a0` from
[BtbN/FFmpeg-Builds](https://github.com/BtbN/FFmpeg-Builds), release `autobuild-2026-10-18-13-01`, the same build as
the Windows app, configured with `--enable-gpl --enable-version3` and without nonfree components. Its license text
ships next to it as `FFMPEG-LICENSE.txt`. It runs as a separate program; Adawat calls it and does not link to it.

**Corresponding source.** As for Windows above. `linux/tools/fetch-ffmpeg.sh` downloads exactly these archives:

```
7bb1f203048a712b31cd9be4a6cd123c3eadc9fb20b0a6021a851e631e647857  ffmpeg-n8.1.3-18-g46d899d7a0-linux64-gpl-8.1.tar.xz
27043160ea03fb2a7c5197540fcb9bfacf061a77c361200570277231bbff9449  ffmpeg-n8.1.3-18-g46d899d7a0-linuxarm64-gpl-8.1.tar.xz
```

### Libraries, fonts and models

The Linux app uses the libraries listed for Windows above except WPF, H.NotifyIcon, WebView2 and the Windows API
projections, and adds:

| Component | License | Source |
| --- | --- | --- |
| Avalonia 12 (Avalonia.Desktop, X11, Skia, FreeDesktop, Fluent theme) | MIT | https://github.com/AvaloniaUI/Avalonia |
| HarfBuzzSharp | MIT | https://github.com/mono/SkiaSharp |
| Tmds.DBus.Protocol | MIT | https://github.com/tmds/Tmds.DBus |
| ONNX Runtime | MIT | https://github.com/microsoft/onnxruntime |
| Ultra-Light-Fast-Generic-Face-Detector-1MB, RFB-640 model (`models/face-detector.onnx`) | MIT | https://github.com/onnx/models/tree/main/validated/vision/body_analysis/ultraface |
| Noto Sans and Noto Sans Arabic UI fonts | SIL Open Font License 1.1 | https://github.com/notofonts |
| Material Icons Round font | Apache 2.0 | https://github.com/google/material-design-icons |
| AppImage type 2 runtime (AppImage only) | MIT | https://github.com/AppImage/type2-runtime |

Text recognition (Tesseract), PDF printing (WeasyPrint) and Rich Text and presentations (LibreOffice) use the
programs installed on the computer; Adawat runs them and does not ship them. The Adawat GNOME Shell extension in
`linux/gnome-extension` is part of Adawat and under the GPL v3.


## Android

The Android app (`android/`) is written in Kotlin and uses:

| Component | License | Source |
| --- | --- | --- |
| AndroidX (Core, Activity, Lifecycle, Compose, Material 3, ExifInterface, HeifWriter, Print, DocumentFile) | Apache 2.0 | https://developer.android.com/jetpack/androidx |
| Kotlin standard library and kotlinx.coroutines | Apache 2.0 | https://github.com/JetBrains/kotlin |
| ZXing core | Apache 2.0 | https://github.com/zxing/zxing |
| PdfBox-Android | Apache 2.0 | https://github.com/TomRoush/PdfBox-Android |
| AndroidX Media3 (Transformer, Effect, Muxer) | Apache 2.0 | https://github.com/androidx/media |
| LAME 3.100, built into `libadawat-mp3.so` | LGPL 2.0 | https://lame.sourceforge.io |
| libarchive 3.8.9, built into `libadawat-archive.so` | BSD 2-Clause | https://www.libarchive.org |
| xz 5.8.4 (liblzma), in `libadawat-archive.so` | 0BSD | https://tukaani.org/xz |
| bzip2 1.0.8, in `libadawat-archive.so` | BSD-style (bzip2 license) | https://sourceware.org/bzip2 |

The C libraries are not in the repository; `android/tools/fetch-native.sh` downloads them, each pinned by its SHA-256, before the NDK build.

| Component | License | Source |
| --- | --- | --- |
| Tesseract4Android (Tesseract, Leptonica) | Apache 2.0 (Leptonica: BSD 2-Clause) | https://github.com/adaptech-cz/Tesseract4Android |
| tessdata_fast Arabic and English models | Apache 2.0 | https://github.com/tesseract-ocr/tessdata_fast |
| Noto Sans Arabic UI font | SIL Open Font License 1.1 | https://github.com/notofonts |
| Material Icons Round font | Apache 2.0 | https://github.com/google/material-design-icons |
| DejaVu Sans Regular and Bold | Bitstream Vera and Arev terms | [Full notice](android/app/src/main/assets/DejaVu-LICENSE.txt) |
## Resolved package inventories

The following resolved Android and .NET package tables include transitive packages present in the local build and test graphs. Their license entries follow package metadata and upstream project license files; app-specific assets and native components are listed above.
## Android resolved packages

The debug runtime and test graphs include platform constraints. Test indicates a package present only in the unit test graph. Licenses come from package metadata and project-level terms when the local metadata omits a license.

| Maven coordinate | Configuration | License |
|---|---|---|
| androidx.activity:activity-compose:1.13.0 | runtime | Apache-2.0 |
| androidx.activity:activity-ktx:1.13.0 | runtime | Apache-2.0 |
| androidx.activity:activity:1.13.0 | runtime | Apache-2.0 |
| androidx.annotation:annotation-experimental:1.4.1 | runtime | Apache-2.0 |
| androidx.annotation:annotation-jvm:1.10.0 | runtime | Apache-2.0 |
| androidx.annotation:annotation:1.10.0 | runtime | Apache-2.0 |
| androidx.arch.core:core-common:2.2.0 | runtime | Apache-2.0 |
| androidx.arch.core:core-runtime:2.2.0 | runtime | Apache-2.0 |
| androidx.autofill:autofill:1.0.0 | runtime | Apache-2.0 |
| androidx.collection:collection-jvm:1.5.0 | runtime | Apache-2.0 |
| androidx.collection:collection-ktx:1.5.0 | runtime | Apache-2.0 |
| androidx.collection:collection:1.5.0 | runtime | Apache-2.0 |
| androidx.compose.animation:animation-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.animation:animation-core-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.animation:animation-core:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.animation:animation:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.foundation:foundation-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.foundation:foundation-layout-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.foundation:foundation-layout:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.foundation:foundation:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.material3:material3-android:1.4.0 | runtime | Apache-2.0 |
| androidx.compose.material3:material3:1.4.0 | runtime | Apache-2.0 |
| androidx.compose.material:material-ripple-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.material:material-ripple:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime-annotation-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime-annotation:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime-retain-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime-retain:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime-saveable-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime-saveable:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.runtime:runtime:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-geometry-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-geometry:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-graphics-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-graphics:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-text-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-text:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-tooling-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-tooling-data-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-tooling-data:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-tooling-preview-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-tooling-preview:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-tooling:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-unit-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-unit:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-util-android:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui-util:1.12.1 | runtime | Apache-2.0 |
| androidx.compose.ui:ui:1.12.1 | runtime | Apache-2.0 |
| androidx.compose:compose-bom:2026.09.00 | runtime | Apache-2.0 |
| androidx.concurrent:concurrent-futures:1.2.0 | runtime | Apache-2.0 |
| androidx.core:core-ktx:1.19.1 | runtime | Apache-2.0 |
| androidx.core:core-viewtree:1.0.0 | runtime | Apache-2.0 |
| androidx.core:core:1.19.1 | runtime | Apache-2.0 |
| androidx.customview:customview-poolingcontainer:1.0.0 | runtime | Apache-2.0 |
| androidx.customview:customview:1.0.0 | runtime | Apache-2.0 |
| androidx.documentfile:documentfile:1.1.0 | runtime | Apache-2.0 |
| androidx.emoji2:emoji2:1.4.0 | runtime | Apache-2.0 |
| androidx.exifinterface:exifinterface:1.4.2 | runtime | Apache-2.0 |
| androidx.graphics:graphics-path:1.0.1 | runtime | Apache-2.0 |
| androidx.heifwriter:heifwriter:1.1.0 | runtime | Apache-2.0 |
| androidx.interpolator:interpolator:1.0.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-common-java8:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-common-jvm:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-common:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-livedata-core:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-process:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-runtime-android:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-runtime-compose:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-runtime-ktx-android:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-runtime-ktx:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-runtime:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-service:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-viewmodel-android:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-viewmodel-savedstate:2.11.0 | runtime | Apache-2.0 |
| androidx.lifecycle:lifecycle-viewmodel:2.11.0 | runtime | Apache-2.0 |
| androidx.media3:media3-common:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-container:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-database:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-datasource:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-decoder:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-effect:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-exoplayer:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-extractor:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-muxer:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-transformer:1.11.1 | runtime | Apache-2.0 |
| androidx.media3:media3-ui:1.11.1 | runtime | Apache-2.0 |
| androidx.navigationevent:navigationevent-android:1.0.0 | runtime | Apache-2.0 |
| androidx.navigationevent:navigationevent-compose-android:1.0.0 | runtime | Apache-2.0 |
| androidx.navigationevent:navigationevent-compose:1.0.0 | runtime | Apache-2.0 |
| androidx.navigationevent:navigationevent:1.0.0 | runtime | Apache-2.0 |
| androidx.print:print:1.1.0 | runtime | Apache-2.0 |
| androidx.profileinstaller:profileinstaller:1.4.0 | runtime | Apache-2.0 |
| androidx.recyclerview:recyclerview:1.3.0 | runtime | Apache-2.0 |
| androidx.savedstate:savedstate-android:1.4.0 | runtime | Apache-2.0 |
| androidx.savedstate:savedstate-compose-android:1.4.0 | runtime | Apache-2.0 |
| androidx.savedstate:savedstate-compose:1.4.0 | runtime | Apache-2.0 |
| androidx.savedstate:savedstate-ktx:1.4.0 | runtime | Apache-2.0 |
| androidx.savedstate:savedstate:1.4.0 | runtime | Apache-2.0 |
| androidx.startup:startup-runtime:1.1.1 | runtime | Apache-2.0 |
| androidx.tracing:tracing:1.2.0 | runtime | Apache-2.0 |
| androidx.versionedparcelable:versionedparcelable:1.1.1 | runtime | Apache-2.0 |
| androidx.window:window-core-android:1.5.0 | runtime | Apache-2.0 |
| androidx.window:window-core:1.5.0 | runtime | Apache-2.0 |
| androidx.window:window:1.5.0 | runtime | Apache-2.0 |
| com.google.code.findbugs:jsr305:3.0.2 | runtime | Apache-2.0 |
| com.google.errorprone:error_prone_annotations:2.28.0 | runtime | Apache-2.0 |
| com.google.guava:failureaccess:1.0.2 | runtime | Apache-2.0 |
| com.google.guava:guava:33.3.1-android | runtime | Apache-2.0 |
| com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava | runtime | Apache-2.0 |
| com.google.j2objc:j2objc-annotations:3.0.0 | runtime | Apache-2.0 |
| com.google.zxing:core:3.5.4 | runtime | Apache-2.0 |
| com.tom-roush:pdfbox-android:2.0.27.0 | runtime | Apache-2.0 |
| cz.adaptech.tesseract4android:tesseract4android:4.9.0 | runtime | Apache-2.0 |
| junit:junit:4.13.2 | test | Eclipse Public License 1.0 |
| net.sf.kxml:kxml2:2.3.0 | test | BSD-style and public domain (XmlPull) |
| org.bouncycastle:bcpkix-jdk15to18:1.72 | runtime | Bouncy Castle Licence |
| org.bouncycastle:bcprov-jdk15to18:1.72 | runtime | Bouncy Castle Licence |
| org.bouncycastle:bcutil-jdk15to18:1.72 | runtime | Bouncy Castle Licence |
| org.checkerframework:checker-qual:3.43.0 | runtime | MIT |
| org.commonmark:commonmark-ext-gfm-tables:0.30.1 | runtime | BSD-2-Clause |
| org.commonmark:commonmark:0.30.1 | runtime | BSD-2-Clause |
| org.hamcrest:hamcrest-core:1.3 | test | BSD-3-Clause |
| org.jetbrains.kotlin:kotlin-stdlib:2.4.21 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.11.0 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-serialization-bom:1.7.3 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.7.3 | runtime | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-serialization-core:1.7.3 | runtime | Apache-2.0 |
| org.jetbrains:annotations:23.0.0 | runtime | Apache-2.0 |
| org.json:json:20240303 | test | Public domain per artifact POM |
| org.jsoup:jsoup:1.23.2 | runtime | The MIT License |
| org.jspecify:jspecify:1.0.0 | runtime | Apache-2.0 |

## .NET resolved packages

The Windows application, CLI, Core, test and Linux restore graphs include platform-specific and transitive dependencies. The license column identifies the NuGet package. PDFium itself is BSD-3-Clause, distinct from its Apache-2.0 packaging. ImageMagick has its own [ImageMagick license](https://imagemagick.org/script/license.php).

| Package | Version | Package license |
|---|---|---|
| [Avalonia.Angle.Windows.Natives](https://www.nuget.org/packages/Avalonia.Angle.Windows.Natives/2.1.27548.20260419) | 2.1.27548.20260419 | BSD-3-Clause |
| [Avalonia.BuildServices](https://www.nuget.org/packages/Avalonia.BuildServices/11.3.2) | 11.3.2 | MIT |
| [Avalonia.Desktop](https://www.nuget.org/packages/Avalonia.Desktop/12.1.4) | 12.1.4 | MIT |
| [Avalonia.FreeDesktop.AtSpi](https://www.nuget.org/packages/Avalonia.FreeDesktop.AtSpi/12.1.4) | 12.1.4 | MIT |
| [Avalonia.FreeDesktop](https://www.nuget.org/packages/Avalonia.FreeDesktop/12.1.4) | 12.1.4 | MIT |
| [Avalonia.HarfBuzz](https://www.nuget.org/packages/Avalonia.HarfBuzz/12.1.4) | 12.1.4 | MIT |
| [Avalonia.Native](https://www.nuget.org/packages/Avalonia.Native/12.1.4) | 12.1.4 | MIT |
| [Avalonia.Remote.Protocol](https://www.nuget.org/packages/Avalonia.Remote.Protocol/12.1.4) | 12.1.4 | MIT |
| [Avalonia.Skia](https://www.nuget.org/packages/Avalonia.Skia/12.1.4) | 12.1.4 | MIT |
| [Avalonia.Themes.Fluent](https://www.nuget.org/packages/Avalonia.Themes.Fluent/12.1.4) | 12.1.4 | MIT |
| [Avalonia.Win32](https://www.nuget.org/packages/Avalonia.Win32/12.1.4) | 12.1.4 | MIT |
| [Avalonia.X11](https://www.nuget.org/packages/Avalonia.X11/12.1.4) | 12.1.4 | MIT |
| [Avalonia](https://www.nuget.org/packages/Avalonia/12.1.4) | 12.1.4 | MIT |
| [ClosedXML.Parser](https://www.nuget.org/packages/ClosedXML.Parser/2.0.0) | 2.0.0 | MIT |
| [ClosedXML](https://www.nuget.org/packages/ClosedXML/0.105.1) | 0.105.1 | MIT |
| [DocumentFormat.OpenXml.Framework](https://www.nuget.org/packages/DocumentFormat.OpenXml.Framework/3.5.1) | 3.5.1 | MIT |
| [DocumentFormat.OpenXml](https://www.nuget.org/packages/DocumentFormat.OpenXml/3.5.1) | 3.5.1 | MIT |
| [ExcelDataReader](https://www.nuget.org/packages/ExcelDataReader/3.9.0) | 3.9.0 | MIT |
| [ExcelNumberFormat](https://www.nuget.org/packages/ExcelNumberFormat/1.1.0) | 1.1.0 | MIT |
| [H.GeneratedIcons.System.Drawing](https://www.nuget.org/packages/H.GeneratedIcons.System.Drawing/2.4.1) | 2.4.1 | MIT |
| [H.NotifyIcon.Wpf](https://www.nuget.org/packages/H.NotifyIcon.Wpf/2.4.1) | 2.4.1 | MIT |
| [H.NotifyIcon](https://www.nuget.org/packages/H.NotifyIcon/2.4.1) | 2.4.1 | MIT |
| [HarfBuzzSharp.NativeAssets.Linux](https://www.nuget.org/packages/HarfBuzzSharp.NativeAssets.Linux/8.3.1.3) | 8.3.1.3 | MIT |
| [HarfBuzzSharp.NativeAssets.WebAssembly](https://www.nuget.org/packages/HarfBuzzSharp.NativeAssets.WebAssembly/8.3.1.3) | 8.3.1.3 | MIT |
| [HarfBuzzSharp.NativeAssets.Win32](https://www.nuget.org/packages/HarfBuzzSharp.NativeAssets.Win32/8.3.1.3) | 8.3.1.3 | MIT |
| [HarfBuzzSharp.NativeAssets.macOS](https://www.nuget.org/packages/HarfBuzzSharp.NativeAssets.macOS/8.3.1.3) | 8.3.1.3 | MIT |
| [HarfBuzzSharp](https://www.nuget.org/packages/HarfBuzzSharp/8.3.1.3) | 8.3.1.3 | MIT |
| [HtmlAgilityPack](https://www.nuget.org/packages/HtmlAgilityPack/1.13.1) | 1.13.1 | MIT |
| [Magick.NET-Q8-AnyCPU](https://www.nuget.org/packages/Magick.NET-Q8-AnyCPU/15.0.0) | 15.0.0 | Apache-2.0 |
| [Magick.NET.Core](https://www.nuget.org/packages/Magick.NET.Core/15.0.0) | 15.0.0 | Apache-2.0 |
| [Markdig](https://www.nuget.org/packages/Markdig/1.4.1) | 1.4.1 | BSD-2-Clause |
| [MicroCom.Runtime](https://www.nuget.org/packages/MicroCom.Runtime/0.11.6) | 0.11.6 | MIT |
| [Microsoft.ApplicationInsights](https://www.nuget.org/packages/Microsoft.ApplicationInsights/2.23.0) | 2.23.0 | MIT |
| [Microsoft.Bcl.AsyncInterfaces](https://www.nuget.org/packages/Microsoft.Bcl.AsyncInterfaces/6.0.0) | 6.0.0 | MIT |
| [Microsoft.Extensions.DependencyInjection.Abstractions](https://www.nuget.org/packages/Microsoft.Extensions.DependencyInjection.Abstractions/8.0.2) | 8.0.2 | MIT |
| [Microsoft.Extensions.Logging.Abstractions](https://www.nuget.org/packages/Microsoft.Extensions.Logging.Abstractions/8.0.3) | 8.0.3 | MIT |
| [Microsoft.ML.OnnxRuntime.Managed](https://www.nuget.org/packages/Microsoft.ML.OnnxRuntime.Managed/1.31.0) | 1.31.0 | MIT |
| [Microsoft.ML.OnnxRuntime](https://www.nuget.org/packages/Microsoft.ML.OnnxRuntime/1.31.0) | 1.31.0 | MIT |
| [Microsoft.Testing.Extensions.Telemetry](https://www.nuget.org/packages/Microsoft.Testing.Extensions.Telemetry/2.5.2) | 2.5.2 | MIT |
| [Microsoft.Testing.Extensions.TrxReport.Abstractions](https://www.nuget.org/packages/Microsoft.Testing.Extensions.TrxReport.Abstractions/2.5.2) | 2.5.2 | MIT |
| [Microsoft.Testing.Platform.MSBuild](https://www.nuget.org/packages/Microsoft.Testing.Platform.MSBuild/2.5.2) | 2.5.2 | MIT |
| [Microsoft.Testing.Platform](https://www.nuget.org/packages/Microsoft.Testing.Platform/2.5.2) | 2.5.2 | MIT |
| [Microsoft.Web.WebView2](https://www.nuget.org/packages/Microsoft.Web.WebView2/1.0.4258.31) | 1.0.4258.31 | BSD-3-Clause |
| [Microsoft.Win32.Registry](https://www.nuget.org/packages/Microsoft.Win32.Registry/5.0.0) | 5.0.0 | MIT |
| [Microsoft.Win32.SystemEvents](https://www.nuget.org/packages/Microsoft.Win32.SystemEvents/6.0.0) | 6.0.0 | MIT |
| [PDFsharp](https://www.nuget.org/packages/PDFsharp/6.2.4) | 6.2.4 | MIT |
| [PDFtoImage](https://www.nuget.org/packages/PDFtoImage/5.2.1) | 5.2.1 | MIT |
| [PDFtoImage](https://www.nuget.org/packages/PDFtoImage/5.4.0) | 5.4.0 | MIT |
| [PdfPig](https://www.nuget.org/packages/PdfPig/0.1.16) | 0.1.16 | Apache-2.0 |
| [QRCoder](https://www.nuget.org/packages/QRCoder/1.8.1) | 1.8.1 | MIT |
| [RBush.Signed](https://www.nuget.org/packages/RBush.Signed/4.0.0) | 4.0.0 | MIT |
| [SharpCompress](https://www.nuget.org/packages/SharpCompress/1.0.0) | 1.0.0 | MIT |
| [SixLabors.Fonts](https://www.nuget.org/packages/SixLabors.Fonts/1.0.0) | 1.0.0 | Apache-2.0 |
| [SkiaSharp.NativeAssets.Linux.NoDependencies](https://www.nuget.org/packages/SkiaSharp.NativeAssets.Linux.NoDependencies/3.119.2) | 3.119.2 | MIT |
| [SkiaSharp.NativeAssets.Linux.NoDependencies](https://www.nuget.org/packages/SkiaSharp.NativeAssets.Linux.NoDependencies/4.150.1) | 4.150.1 | MIT |
| [SkiaSharp.NativeAssets.Linux](https://www.nuget.org/packages/SkiaSharp.NativeAssets.Linux/3.119.4) | 3.119.4 | MIT |
| [SkiaSharp.NativeAssets.WebAssembly](https://www.nuget.org/packages/SkiaSharp.NativeAssets.WebAssembly/3.119.4) | 3.119.4 | MIT |
| [SkiaSharp.NativeAssets.Win32](https://www.nuget.org/packages/SkiaSharp.NativeAssets.Win32/3.119.2) | 3.119.2 | MIT |
| [SkiaSharp.NativeAssets.Win32](https://www.nuget.org/packages/SkiaSharp.NativeAssets.Win32/3.119.4) | 3.119.4 | MIT |
| [SkiaSharp.NativeAssets.Win32](https://www.nuget.org/packages/SkiaSharp.NativeAssets.Win32/4.150.1) | 4.150.1 | MIT |
| [SkiaSharp.NativeAssets.macOS](https://www.nuget.org/packages/SkiaSharp.NativeAssets.macOS/3.119.2) | 3.119.2 | MIT |
| [SkiaSharp.NativeAssets.macOS](https://www.nuget.org/packages/SkiaSharp.NativeAssets.macOS/3.119.4) | 3.119.4 | MIT |
| [SkiaSharp.NativeAssets.macOS](https://www.nuget.org/packages/SkiaSharp.NativeAssets.macOS/4.150.1) | 4.150.1 | MIT |
| [SkiaSharp](https://www.nuget.org/packages/SkiaSharp/3.119.2) | 3.119.2 | MIT |
| [SkiaSharp](https://www.nuget.org/packages/SkiaSharp/3.119.4) | 3.119.4 | MIT |
| [SkiaSharp](https://www.nuget.org/packages/SkiaSharp/4.150.1) | 4.150.1 | MIT |
| [System.Drawing.Common](https://www.nuget.org/packages/System.Drawing.Common/6.0.0) | 6.0.0 | MIT |
| [System.IO.Packaging](https://www.nuget.org/packages/System.IO.Packaging/10.0.2) | 10.0.2 | MIT |
| [System.Numerics.Tensors](https://www.nuget.org/packages/System.Numerics.Tensors/9.0.0) | 9.0.0 | MIT |
| [System.Security.AccessControl](https://www.nuget.org/packages/System.Security.AccessControl/6.0.1) | 6.0.1 | MIT |
| [System.Security.Cryptography.Pkcs](https://www.nuget.org/packages/System.Security.Cryptography.Pkcs/10.0.16) | 10.0.16 | MIT |
| [System.Security.Cryptography.Pkcs](https://www.nuget.org/packages/System.Security.Cryptography.Pkcs/8.0.1) | 8.0.1 | MIT |
| [Tmds.DBus.Protocol](https://www.nuget.org/packages/Tmds.DBus.Protocol/0.95.1) | 0.95.1 | MIT |
| [ZXing.Net](https://www.nuget.org/packages/ZXing.Net/0.16.11) | 0.16.11 | Apache-2.0 |
| [bblanchon.PDFium.Linux](https://www.nuget.org/packages/bblanchon.PDFium.Linux/147.0.7690) | 147.0.7690 | Apache-2.0 |
| [bblanchon.PDFium.Linux](https://www.nuget.org/packages/bblanchon.PDFium.Linux/152.0.7961) | 152.0.7961 | Apache-2.0 |
| [bblanchon.PDFium.Win32](https://www.nuget.org/packages/bblanchon.PDFium.Win32/147.0.7690) | 147.0.7690 | Apache-2.0 |
| [bblanchon.PDFium.Win32](https://www.nuget.org/packages/bblanchon.PDFium.Win32/152.0.7961) | 152.0.7961 | Apache-2.0 |
| [bblanchon.PDFium.macOS](https://www.nuget.org/packages/bblanchon.PDFium.macOS/147.0.7690) | 147.0.7690 | Apache-2.0 |
| [bblanchon.PDFium.macOS](https://www.nuget.org/packages/bblanchon.PDFium.macOS/152.0.7961) | 152.0.7961 | Apache-2.0 |
| [xunit.analyzers](https://www.nuget.org/packages/xunit.analyzers/2.3.0) | 2.3.0 | Apache-2.0 |
| [xunit.v3.assert](https://www.nuget.org/packages/xunit.v3.assert/4.0.3) | 4.0.3 | Apache-2.0 |
| [xunit.v3.common](https://www.nuget.org/packages/xunit.v3.common/4.0.3) | 4.0.3 | Apache-2.0 |
| [xunit.v3.core.mtp-v2](https://www.nuget.org/packages/xunit.v3.core.mtp-v2/4.0.3) | 4.0.3 | Apache-2.0 |
| [xunit.v3.extensibility.core](https://www.nuget.org/packages/xunit.v3.extensibility.core/4.0.3) | 4.0.3 | Apache-2.0 |
| [xunit.v3.mtp-v2](https://www.nuget.org/packages/xunit.v3.mtp-v2/4.0.3) | 4.0.3 | Apache-2.0 |
| [xunit.v3.runner.common](https://www.nuget.org/packages/xunit.v3.runner.common/4.0.3) | 4.0.3 | Apache-2.0 |
| [xunit.v3.runner.inproc.console](https://www.nuget.org/packages/xunit.v3.runner.inproc.console/4.0.3) | 4.0.3 | Apache-2.0 |
| [xunit.v3](https://www.nuget.org/packages/xunit.v3/4.0.3) | 4.0.3 | Apache-2.0 |
