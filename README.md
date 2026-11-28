<img src="assets/icon.svg" width="64" height="64" alt="OpenOffice">

# OpenOffice for Android (v2 — Rust Core + Open-Source Renderers)

A fast, offline-first, all-in-one native Android document viewer for **Word**, **Excel / ODS**, **PowerPoint**, and **PDF** files — powered by a compiled **Rust native core (`libopenoffice_core.so`)**, battle-tested **open-source renderers**, **Adaptive Multi-Screen layouts**, and **Material 3 Expressive** UI.

## Download APK

Grab the latest signed, R8-optimized APK directly from [**GitHub Releases**](https://github.com/Dcode9/OpenOffice/releases/latest).

## Architecture & Open-Source Engines

- **Rust Native Core (`rust/openoffice-core`, JNI + 16 KB-aligned `.so` for `arm64-v8a`, `armeabi-v7a`, `x86_64`)**:
  - **Excel / ODS / CSV (`.xlsx`, `.xlsm`, `.xlsb`, `.xls`, `.ods`, `.csv`, `.tsv`)**: Powered by Rust [**calamine**](https://github.com/tafia/calamine) (MIT) + [**csv**](https://github.com/BurntSushi/rust-csv) (MIT/Unlicense) with virtualized 2D scrolling, Freeze Row 1, multi-sheet switching, in-sheet search, and a progressively disclosed Cell Inspector (`fx` formula/value + 1-tap copy).
  - **PDF (`.pdf`)**: Hardware-accelerated native Android `PdfRenderer` + bounded LRU bitmap cache (connected to `ComponentCallbacks2`) paired with Rust [**lopdf**](https://github.com/J-F-Liu/lopdf) (MIT) for metadata, TOC/outline bookmarks, and live full-text search across pages. Includes 2-page book spread on tablets and Light / Warm Sepia / AMOLED Smart Night modes.
  - **Word (`.docx`, `.rtf`, `.txt`)**: Dual-mode engine — **Print Layout** powered by offline [**docx-preview**](https://github.com/VolodymyrBaydalka/docxjs) (Apache-2.0) + [**JSZip**](https://github.com/Stuk/jszip) (MIT) inside a hardened `WebViewAssetLoader` sandbox (`blockNetworkLoads = true`), paired with **Reflow Reading Mode** (Rust `quick-xml` parser, centered `760dp` optimal measure on tablets, headings outline, and System / Sepia / AMOLED themes).
  - **PowerPoint (`.pptx`)**: Rust OOXML engine resolving `ppt/theme/theme*.xml` (`schemeClr`), slide masters, backgrounds, shapes, tables, embedded media, and `notesSlides` into responsive offline HTML5/SVG slides with spring `HorizontalPager`, side-by-side speaker notes on landscape/tablets, thumbnail navigator, and 1-tap fullscreen Presenter Mode.
- **Adaptive Multi-Screen Material 3 Expressive UI**:
  - `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `LargeFlexibleTopAppBar`, `FloatingActionButtonMenu`, connected `ToggleButton` filters, `MaterialShapes` badges, `ContainedLoadingIndicator`, and `LinearWavyProgressIndicator`.
  - **Phones (Portrait)**: Bottom `HorizontalFloatingToolbar` + modal bottom sheets.
  - **Landscape / Foldables / Tablets (`>= 840dp`)**: Right-docked `VerticalFloatingToolbar`, Two-Pane Master-Detail Home, persistent collapsible Outline/TOC rail, side-by-side PowerPoint slides + speaker notes, and PDF 2-page book spread.
  - **System Integration**: `ACTION_VIEW` intent filters, Android `PrintManager` printing, system share, and a 1-tap **Try samples** generator.

## Building from Source

Requires Rust (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`), Android NDK r27c, JDK 17, and Android SDK (API 36).

```bash
# 1. Test & cross-compile Rust native core
cd rust/openoffice-core && cargo test
# 2. Test & build signed Android APK
./gradlew testDebugUnitTest assembleRelease
```
