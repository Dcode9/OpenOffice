<img src="assets/icon.svg" width="64" height="64" alt="OpenOffice">

# OpenOffice for Android

A fast, lightweight, all-in-one native Android document viewer for **Word**, **Excel**, **PowerPoint**, and **PDF** files — built with **Kotlin**, **Jetpack Compose**, and **Material 3 Expressive**.

## Download APK

Grab the latest signed, R8-optimized APK directly from [**GitHub Releases**](https://github.com/Dcode9/OpenOffice/releases/latest).

## Highlights

- **Material 3 Expressive UI**: Built from the ground up with `MaterialExpressiveTheme`, spring-driven `MotionScheme.expressive()`, `LargeFlexibleTopAppBar`, `HorizontalFloatingToolbar`, `ContainedLoadingIndicator`, `LinearWavyProgressIndicator`, connected `ToggleButton` filter groups, `MaterialShapes` format badges, and Material You Dynamic Color (with an emerald `#059669` fallback palette).
- **PDF Viewer (`.pdf`)**: Hardware-accelerated native Android `PdfRenderer` with a bounded LRU bitmap cache, smooth pinch & double-tap zoom (up to 3.5×), Night Reading color inversion, wavy reading progress, and page jump sheet.
- **Word Viewer (`.docx`, `.doc`, `.rtf`, `.txt`)**: Streaming `XmlPullParser` OOXML engine supporting headings, bold/italic/underline/strikethrough/colors/highlights/hyperlinks, lists, tables, embedded images, in-document search highlighting, System/Sepia/Night reading themes, font scaling, and Table of Contents jump sheet.
- **Excel Viewer (`.xlsx`, `.xls`, `.csv`, `.tsv`)**: Lazy-loading multi-sheet spreadsheet viewer with virtualized 2D scrolling, sticky column letters (`A, B, C…`) & row numbers, interactive formula bar (`fx`), auto-sized columns, zoom, and in-sheet search.
- **PowerPoint Viewer (`.pptx`, `.ppt`)**: Spring-physics `HorizontalPager` slide viewer preserving aspect ratios, proportional text/image/table placement, slide thumbnail strip, expandable speaker notes, and fullscreen Presenter Mode.
- **Zero-Bloat & Offline-First**: Pure Kotlin + Android SDK streaming parsers with no bloated native binaries or cloud uploads. Includes a 1-tap **Try samples** pack to generate real `.pdf`, `.docx`, `.xlsx`, and `.pptx` files on device.
- **System Integration**: Full `ACTION_VIEW` intent filters to open Office & PDF files directly from Files, Downloads, Gmail, WhatsApp, or Drive.

## Building from Source

Requires JDK 17 and Android SDK (API 36).

```bash
./gradlew testDebugUnitTest assembleRelease
```

The built APK is output to `app/build/outputs/apk/release/app-release.apk`.
