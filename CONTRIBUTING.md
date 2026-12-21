# Contributing to LumaLab

Thank you for your interest in contributing to **LumaLab**! Whether you are fixing a rendering bug, improving Malayalam/Arabic typography layout, optimizing `.psd`/`.plp`/`.svg` parsers, or refining documentation, your contributions are welcome.

---

## Development Environment Setup

### Option A: Termux / CLI (On-Device Android)

1. Install OpenJDK 17, Gradle, and Git in Termux:
   ```bash
   pkg update && pkg install openjdk-17 gradle git
   ```
2. Clone the repository:
   ```bash
   git clone https://github.com/shamil-ai/LumaLab.git
   cd LumaLab
   ```
3. Configure `local.properties` with your Android SDK path (`sdk.dir=...`).
4. Build the debug APK:
   ```bash
   gradle assembleDebug
   ```

### Option B: Android Studio (Desktop)

1. Install **Android Studio Ladybug (2024.2+)** or newer with **JDK 17** and **Android SDK Platform 35**.
2. Clone and open the `LumaLab` root directory.
3. Let Gradle sync using the version catalog in `gradle/libs.versions.toml` (`AGP 8.7.3`, `Kotlin 2.1.0`, `Compose BOM 2024.12.01`).
4. Select an `arm64-v8a` device or emulator (`minSdk 26`, `targetSdk 35`) and run `app`.

---

## Project Structure

```text
LumaLab/
├── app/
│   ├── build.gradle.kts                  # Android application config (minSdk 26, targetSdk 35, arm64-v8a)
│   └── src/main/
│       ├── AndroidManifest.xml           # Permissions, FileProvider, .lb/.plp/.psd/.ai/.eps/.svg filters
│       ├── assets/                       # Bundled offline resources
│       │   ├── 3d/                       # 3D render presets & bevel materials
│       │   ├── asset_index.json          # Pre-built searchable asset catalog
│       │   ├── asset_thumbs/             # 180px WebP thumbnails for fast picker grids
│       │   ├── backgrounds/              # Studio gradients, textures & minimal backdrops
│       │   ├── fonts/                    # Core bundled font families
│       │   ├── presets/                  # Built-in project templates
│       │   ├── pro_stickers/             # High-res flares, bokeh, halftones, frames & dividers
│       │   ├── stickers/                 # Vector & raster stickers
│       │   ├── tessdata/                 # Offline Tesseract OCR trained data
│       │   ├── textstyles/               # Reusable text style definitions
│       │   └── typography/               # Pre-segmented calligraphic & festival typography PNGs
│       ├── java/org/lumalab/app/
│       │   ├── MainActivity.kt           # Entry activity, SAF/intent handling, root Compose host
│       │   ├── LumaLabApplication.kt     # App bootstrap & OpenCV 4.10.0 native initialization
│       │   ├── CrashReportActivity.kt    # Isolated :crash diagnostic & recovery activity
│       │   ├── model/                    # Data models (ProjectState, Layer types, ExportFormat, BezierNode)
│       │   ├── state/                    # LumaViewModel, undo/redo history, async project state
│       │   ├── engine/                   # Rendering, parsers, exporters & offline CV/OCR engines
│       │   │   ├── CanvasRenderer.kt     # Multi-layer rendering, Malayalam/Arabic text wrap, blend modes
│       │   │   ├── ExportManager.kt      # Atomic export pipeline (PNG/JPG/WEBP/PDF/SVG/EPS/AI/PSD/PLP)
│       │   │   ├── PsdAiImporter.kt      # Adobe PSD/PSB & AI stream importer
│       │   │   ├── SvgEpsImporter.kt     # Hardened SVG & EPS vector importer
│       │   │   ├── SvgExporter.kt        # Vector SVG scene exporter
│       │   │   ├── ProjectSerializer.kt  # .lb / .plp / .pst archive serialization
│       │   │   ├── FontManager.kt        # Async font scanning, classification & Typeface cache
│       │   │   ├── OpenCvEraseEngine.kt  # OpenCV background/color erase & edge refinement
│       │   │   ├── VectorizeEngine.kt    # Raster-to-SVG path tracing
│       │   │   └── CmykPdfWriter.kt      # Print-ready DeviceCMYK PDF 1.4 writer
│       │   └── ui/
│       │       ├── canvas/               # CanvasWorkspace (pan/zoom, hit-testing, 3-state Bezier Pen)
│       │       ├── components/           # TopGlassBar, BottomGlassDock, ToolEditors, LayerDrawer, Dialogs
│       │       ├── icons/                # Vector studio icon definitions
│       │       └── theme/                # Dark studio design tokens & flat controls
│       └── res/                          # Adaptive launcher icons, XML file_paths, drawables, strings
├── scripts/                              # Python asset preparation & build utilities
├── gradle/libs.versions.toml             # Centralized dependency & plugin versions
├── LICENSE
├── SECURITY.md
├── CODE_OF_CONDUCT.md
└── CHANGELOG.md
```

---

## Build & Asset Scripts

All asset tooling lives under `scripts/` and requires Python 3 with `Pillow` and `numpy`:

| Script | Purpose | Output Location |
| --- | --- | --- |
| `scripts/build_asset_index.py` | Generates 180px alpha WebP thumbnails and unified `asset_index.json` catalog | `app/src/main/assets/asset_thumbs/`, `asset_index.json` |
| `scripts/extract_and_clean_typography.py` | Segments 600-DPI typography sheets and cleans edge specks while preserving Malayalam/Arabic diacritics | `app/src/main/assets/typography/` |
| `scripts/generate_studio_backgrounds.py` | Generates lossless dithered HD studio backdrops across 4 categories | `app/src/main/assets/backgrounds/` |
| `scripts/upgrade_pro_stickers_2048.py` | Supersamples frames, dividers, halftones, and patterns to 2048px | `app/src/main/assets/pro_stickers/` |

---

## Pull Request Guidelines

1. **Fork & Branch:** Create a focused feature or fix branch from `main` (e.g., `fix/bezier-handle-snap` or `feat/eps-gradient-import`).
2. **Code Standards:**
   - Follow idiomatic Kotlin and Jetpack Compose state-hoisting patterns.
   - Keep heavy bitmap/file/parser work off `Dispatchers.Main` (`Dispatchers.IO` or `Dispatchers.Default`).
   - Recycle temporary `Bitmap` allocations safely and guard against `OutOfMemoryError` on large canvases.
   - Preserve `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps`, and `.svg` round-trip compatibility.
3. **Zero Unrelated Branding:** Do not introduce third-party watermarks, external promotional links, or hardcoded personal payment banners.
4. **Verify Build:** Ensure `gradle assembleDebug` completes with `BUILD SUCCESSFUL` and zero resource or Kotlin compilation errors before opening a PR.
5. **Clean Commits:** Use clear, descriptive commit messages (e.g., `fix: preserve Malayalam conjuncts during magazine text wrap`).

---

## Issue Checklists

### Bug Report Checklist
- [ ] LumaLab version (e.g., `v1.0.0`) and Android OS version / device model
- [ ] Exact reproduction steps
- [ ] Expected behavior vs. actual behavior
- [ ] Attached crash diagnostic log (if applicable, from `CrashReportActivity` / `Download/lumalab_crash.txt`) or minimal sample file

### Feature Request Checklist
- [ ] Clear description of the design workflow problem being solved
- [ ] Expected UI/UX behavior on mobile screens
- [ ] Confirmation that the feature works offline without mandatory cloud dependencies
