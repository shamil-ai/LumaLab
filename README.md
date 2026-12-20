# LumaLab

An Android design and poster-editing application built with **Kotlin** and **Jetpack Compose**, engineered for mobile-first workflows and multi-layer canvas editing (`minSdk 26`, `compileSdk 35`, `targetSdk 35`, `arm64-v8a`).

## Key Features

- **Multi-Format Project Management:** Unified project browser (`MyProjectsScreen`, `MyProjectsRepository`) with format tabs (`All`, `LumaLab`, `PixelLab`, `Photoshop`, `Illustrator`, `Vector`) supporting `.lb`, `.plp`, `.psd` / `.psb`, `.ai` / `.eps`, and `.svg` sources with `RGB_565` thumbnail caching, plus multi-format exports (raster, SVG, CMYK PDF, and project archives).
- **Shape & Vector Editing:** `ShapeLayer` editor with independent fill and stroke opacity (including hollow fills), stroke blur/glow, gradient fills and strokes, stroke cap/join modes, and double-tap conversion of shapes and vector layers to editable Bezier paths (`BezierLayer`) in the Pen Tool.
- **Typography & Text Wrap:** Magazine-style text flow around images, shapes, and vectors (`TextWrapMode`), grapheme-cluster-safe line breaking via `BreakIterator` for Indic/Malayalam conjuncts and emojis, `FontPickerDialog` with `★` (starred favorites), `MY FONTS`, and `RECENT` tabs, and full project serialization (`ProjectSerializer`).
- **Hybrid Selection & Hit-Testing:** `CanvasRenderer.hitTestLayer` pairs tight local bounding boxes with alpha-aware pixel hit-testing for transparent `ImageLayer` content.
- **AI, CV & Offline Processing:** Cutout and background-removal pipeline (`OpenCvEraseEngine`) using ML Kit Selfie Segmentation, OpenCV GrabCut, and RGB guided filtering with `OutOfMemoryError` guards and downsampling, alongside raster-to-SVG vectorization (`VectorizeEngine`), Tesseract OCR (`tessdata`), AI studio integrations (`AiStudioEngine`), and off-main-thread (`Dispatchers.IO`) file/image I/O.

## Project Structure

- `app/src/main/java/org/lumalab/app/` — App entry points (`MainActivity.kt`, `LumaLabApplication.kt`, `CrashReportActivity.kt`)
- `app/src/main/java/org/lumalab/app/model/` — Project, layer, mask, and export models (`LumaModels.kt`)
- `app/src/main/java/org/lumalab/app/state/` — ViewModel and editor state management (`LumaViewModel.kt`)
- `app/src/main/java/org/lumalab/app/engine/` — Canvas rendering, serialization, importers/exporters, font management, OpenCV/ML Kit, and AI engines
- `app/src/main/java/org/lumalab/app/ui/` — Compose workspace (`canvas/`), tool docks/dialogs/browsers (`components/`), custom icons (`icons/`), and theme (`theme/`)
- `app/src/main/assets/` — Bundled `fonts`, `typography`, `textstyles`, `stickers`, `pro_stickers`, `3d`, `backgrounds`, `presets`, and OCR `tessdata`

## Building (Termux / Gradle)

`gradle.properties` configures `android.aapt2FromMavenOverride` for Termux builds (`org.gradle.daemon=false`):

```bash
gradle assembleDebug
```
