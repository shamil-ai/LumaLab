# LumaLab — Ultimate Pro Upgrade

Implement ALL 7 sections in ~/LumaLab (Kotlin + Jetpack Compose, ARM64 Termux build — NO PC, NO GitHub, NO C++/NDK).
RULES:
- ZERO `IntrinsicSize.Min`/`Max` over any `SubcomposeLayout` (`LazyRow`, `LazyColumn`, `LazyVerticalGrid`, `BoxWithConstraints`, `TabRow`).
- ZERO heavy I/O, bitmap decode, or OpenCV on the main UI thread (always `Dispatchers.IO` / `Dispatchers.Default`).
- ZERO `bitmap.recycle()` inside `LruCache.entryRemoved` (keep 500-layer zero-blink engine intact).
- Wrap all encoders/decoders, OpenCV, and shaders in `try/catch (Throwable)`.

## 1. DEDICATED `/storage/emulated/0/LumaLab/` STORAGE + PIXELLAB READ COMPATIBILITY
- Save ALL LumaLab projects, styles, autosaves, and exports in `/storage/emulated/0/LumaLab/`:
  * `presets/<projectName>/` (`data.plab`, `res/`, `thumb`, `lumalab_ext.json`)
  * `textstyles/<epochSeconds>/` (`data.plab`, `thumb`)
  * `autosave/<epochSeconds>/` (`data.plab`, `valid`, `lumalab_ext.json`)
  * `exports/` (with `MediaScannerConnection.scanFile` for Gallery)
  * `.cache/`
- `My Projects` and `My Styles` MUST read BOTH `/storage/emulated/0/LumaLab/` AND `/storage/emulated/0/pixellab/` (read-only for PixelLab so original PixelLab files are never overwritten).

## 2. 3-COLUMN `My Projects` CARD GRID + RENAME + MULTI-FORMAT SHARE (`LumaDialogs.kt`)
- Root `Scaffold` overlay (`statusBarsPadding()` + `navigationBarsPadding()`).
- Top Bar (`#0D0D0D`): Back, `"My Projects"`, Search (`🔍`), Import (`+` for `.plp`/`.psd`/`.ai`/`.svg`), plus filter tabs: `All` | `LumaLab` | `PixelLab`.
- `LazyVerticalGrid(columns = GridCells.Fixed(3))` with async `256px` cached thumbnails (`LL` / `PL` pill), project name, and 3 compact icons below title:
  1. **Share:** Opens `"Share '<name>' As"` sheet supporting `.PLP`, `.PSD`, `.AI`, `.EPS`, `.SVG`, `.PDF`, `.ZIP`, `.PNG`, `.JPG`, `.WEBP`, `.TIFF`, `.BMP`, `.GIF`, `.ICO` (generated on `Dispatchers.Default` via `FileProvider`).
  2. **Rename:** Opens `RenameProjectDialog`, validates illegal chars/duplicates, safely renames (or saves renamed copy into `/storage/emulated/0/LumaLab/presets/`), refreshes grid.
  3. **Delete:** With confirmation dialog.

## 3. PHOTOSHOP-STYLE LAYER GROUPS / FOLDERS (`LumaModels.kt`, `LayerDrawer.kt`, `LumaViewModel.kt`, `CanvasRenderer.kt`)
- Add `GroupLayer` (`id`, `name`, `isExpanded`, `parentGroupId`, `isVisible`, `isLocked`, `opacity`, `blendMode`) and `parentGroupId: String? = null` to ALL `CanvasLayer` subclasses (supports multi-level nesting). Persist in `lumalab_ext.json` and map to Photoshop `lsct` markers in `.psd` export.
- Bottom bar `📁+` button creates a group (or wraps multi-selected layers into a new group).
- Drawer shows depth indentation (`depth * 14.dp`), `▼`/`▶` expand/collapse chevron, folder icon, rename, ungroup (keeps children), eye (hides all descendants), lock (locks all descendants), move into/out of group.
- Selecting a `GroupLayer` draws a combined bounding box and drags/scales/rotates all descendants together at 60 FPS using the 3-tier drag cache.

## 4. PIXELLAB-EXACT FREE 4-CORNER `Perspective` TOOL (`CanvasWorkspace.kt`, `CanvasRenderer.kt`, `BottomGlassDock.kt`)
- `PerspectiveConfig(enabled, tlX, tlY, trX, trY, brX, brY, blX, blY)` on `ImageLayer`, `TextLayer`, `ShapeLayer`, `VectorLayer`.
- When `ToolKey.PERSPECTIVE` is active: hide blue box, draw warped 4×4 perspective grid mesh via `Matrix.setPolyToPoly`, draw 4 hollow circular corner handles (`20.dp` visual, `40.dp` hit target) freely draggable in ANY direction with auto-enable and non-collinear guard.
- Render live 60 FPS warped bitmap via `Matrix.setPolyToPoly` (cached local layer bitmap, no re-rasterizing during drag).
- Compact `#000000` drawer: centered `Enabled :` toggle + centered `Reset (↺)` square button + right `✓`/`×`.
- Keep normal `TextLayer` selection box tight (`4.dp` max padding) with white circular handles and curved smile rotate handle (`◡`).

## 5. ZERO-LAG `Image Trace` / `Convert to Vector` IN TAB 3 (`VectorizeEngine.kt`, `BottomGlassDock.kt`)
- Tab 3 (`Image`) `image trace` tool: OpenCV (`CV_8UC3` bilateral -> `Core.kmeans` -> `findContours(RETR_CCOMP)` -> `approxPolyDP` -> smooth Bézier curves) strictly on `Dispatchers.Default` with `300ms` debounce and max `640px` live preview.
- Presets: `Color Vector` | `Logo B&W` | `Silhouette` | `Line Art` + `Colors (2–24)`, `Smoothness (1–100)`, `Remove Background`.
- Actions: `Apply` (`✓` as infinitely sharp `VectorLayer`) and `Save Vector` (`.SVG` / `.EPS` / `.AI` to `/storage/emulated/0/LumaLab/exports/`).

## 6. UNIVERSAL `Export As` — ALL WORLDWIDE FORMATS (`ExportManager.kt`, `UniversalExporters.kt`, `SvgExporter.kt`, `ExportBottomSheet.kt`)
- Inspect and complete `SvgExporter.kt` (partially edited before quota cut off) and implement pure-Kotlin offline exporters in `UniversalExporters.kt`:
  * **Image:** `PNG`, `JPG`, `WEBP`, `BMP` (32-bit), `TIFF` (Baseline RGBA + DPI), `GIF` (256-color GIF89a), `ICO` (PNG-embedded), `TGA` (32-bit), `HEIF`/`AVIF` (where supported).
  * **Vector & Print (Infinite Zoom Sharpness):** True Vector `PDF` (`PdfDocument.Page.canvas` with `getTextPath`/`drawPath`), `SVG`, `EPS` (PostScript Level 2/3 vector paths + raster streams), `AI` (Vector PDF stream with Illustrator metadata).
  * **Project & Layers:** Real multi-layer `PSD` (`8BPS` header, per-layer bounds/RGBA channels/opacity/blend modes/`lsct` groups + merged composite), `PLP`, `ZIP` (individual layer PNGs + `manifest.json`).
- Organize `ExportBottomSheet` into 3 tabs (`Image` | `Vector & Print` | `Project & Layers`) with quality/resolution presets and pinned `Save to LumaLab` + `Share` buttons above `navigationBarsPadding()`.

## 7. BUILD & VERIFY
- Confirm ZERO `IntrinsicSize` crashes over `SubcomposeLayout`.
- Keep Termux `local.properties` (`sdk.dir=/data/data/com.termux/files/home/android-sdk`), `gradle.properties` (`android.aapt2FromMavenOverride=/data/data/com.termux/files/home/android-sdk/build-tools/...` or `/data/data/com.termux/files/usr/bin/aapt2`, `org.gradle.daemon=false`, `org.gradle.jvmargs=-Xmx2560m -Dfile.encoding=UTF-8`), `arm64-v8a` filter, and `noCompress`.
- Run `gradle assembleRelease --no-daemon`, fix all errors until `BUILD SUCCESSFUL`, copy `app/build/outputs/apk/release/app-release.apk` to `/storage/emulated/0/Download/LumaLab-UltimatePro-Release.apk`, and verify with `ls -lh`.
