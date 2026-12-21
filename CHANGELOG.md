# Changelog

All notable changes to **LumaLab** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [v1.0.2] - 2026-12-21

### Added & Upgraded
- **Universal Unbounded Slider Input & Accidental-Back Confirmation:** All sliders across `PixelLabSlider`, `LightroomSlider`, `LayerDrawer`, and `FullScreenEraser` support tapping the numeric pill (`allowUnboundedInput = true`) with render-time bitmap/radius bounds protection; English `BackHandler` confirmation alerts protect all tools and the main editor.
- **PixelLab 3rd-Tab Elements Toolbar & 3×2 Align Grid:** Updated tool strip tiles (`RoundedCornerShape(8.dp)` `#141414`), crisp vector `PathParser` icons for all 6 `ELEMENTS` tools, proportional shape corner radius, and 3-top + 3-bottom Relative Position Alignment Grid first across alignment drawers.
- **Bulletproof GitHub In-App Self-Updater (`GitHubAutoUpdater` & `UpdateDialog`):** Automatic launch & network-restore update detection using APK SHA-256 comparison (handling same-tag re-uploads without loops), 6-hour snooze per release key, SHA-256 verified downloads, `REQUEST_INSTALL_PACKAGES` flow, and manual "Check for Updates".
- **60–120 FPS Gesture Stability & Erase Color Magnifying Loupe:** Eliminated zoom jitter and pointer-transition canvas/layer jumps, stabilized draw-phase viewport transforms, and added a draggable `4.5x` circular pixel loupe with floating `✓` / `✕` buttons directly over the canvas.
- **Multi-Layer Batch Edit & Smooth My Projects Scrolling:** Upgraded batch group move, shared-centroid rotation, uniform group scaling, 3×2 align, duplicate, and opacity with atomic Undo/Redo; keyed `MyProjectsScreen` list items with bounded background thumbnail decoding.
- **60+ Procedural 3D Material & Texture Studio (`MetalGlass3DEngine`):** Expanded LumaLab's 3D engine to **71 procedural 3D materials across 10 families** (`Gold & Metal`, `Wood & Bark`, `Leaf & Nature`, `Stone & Marble`, `Lava, Fire & Rust`, `Glass, Ice & Gem`, `Balloon, Bubble & Clay`, `Cloud, Fur & Fabric`, `Neon & Cyber`, `Paper & Plaster`) supporting **TextLayer**, **ShapeLayer**, and **ImageLayer** with Euclidean SDF bevel/dome/crystal/organic profiles, true 3D extrusion, noise/Voronoi surface shaders, cached 3-column `"Aa"` preview browser, search/category filtering, and 8 unbounded sliders (`Bevel`, `3D Extrusion`, `Gloss`, `Scale`, `Roughness`, `Light Angle`, `Hue/Tint`, and `Image Detail`); added `CMYK Print` tab + `CMYK PDF` (`DeviceCMYK`) / separated `CMYK TIFF`; upgraded `VectorizeEngine` and `.plp` texture round-trip fidelity.
- **Canva-Style AI Image-to-Editable Design Upgrade:** Decomposes both canvas backgrounds and any selected `ImageLayer` into accurately positioned/rotated layers within original z-order, extracting text styles/fonts/gradients/strokes/shadows, subject cutouts, and cleaned backgrounds with live stage progress.

## [v1.0.1] - 2026-12-21

### Fixed & Improved
- **Zero-Blink Async Rendering:** Added Stale-While-Revalidate bitmap caching across `ProAdjustmentEngine`, `PhotoshopFilterEngine`, `EmbossEngine`, and `BitmapUtils` so Images, Stickers, Text, and Shapes never blink or disappear while adjusting sliders.
- **Ultra-Smooth My Projects Scrolling:** Added disk + LRU thumbnail caching, bounded IO decoding with cancellation on fast fling, and damped smooth scrolling for 1,200+ projects.
- **Split-Layer Canvas Drag Cache & Small-Text Hit-Testing:** Eliminated multi-layer drag stutter and expanded touch hit-boxes for small text/shape layers.
- **Disappearing Arabic / `.plp` Text Fix:** Fixed async font invalidation and active-layer rendering during selection and drag.
- **Instant Project Loading Overlay:** Added a centered circular loading indicator when opening large `.ai`, `.psd`, `.plp`, `.lb`, and `.svg` files.

## [1.0.0] - 2026-12-21

### Added
- **Multi-Format Project Browser & Importers:**
  - Unified project browser (`MyProjectsScreen`) supporting `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps`, and `.svg` files with format tabs and `RGB_565` thumbnail caching.
  - Deep link & `ACTION_VIEW` / `ACTION_SEND` file association support for design archives and vector files.
- **Canvas & 3-State Bezier Pen Tool:**
  - High-density multi-layer workspace (`CanvasWorkspace`) with snap guides, configurable rulers (`px`, `dp`, `cm`, `in`), zoom lock, and multi-page artboards.
  - Editable Shape & Bezier Pen Tool with a **3-state node mode cycle** (Sharp Corner → Smooth Symmetric Curve → Broken/Independent Corner) triggered via Convert Point Tool tap or Direct Select double-tap.
  - Hybrid alpha-aware PNG hit-testing paired with tight local bounding boxes so transparent pixels pass touches through to underlying layers.
- **Typography & Magazine Text Wrap:**
  - Async font scanner and classifier (`FontManager`, `FontClassifier`) supporting `★` Favorites, `MY FONTS`, and `RECENT` tabs.
  - Indic/Malayalam grapheme-cluster-safe and RTL Arabic-safe line breaking with live object-aware Magazine Text Wrap around images and shapes.
  - Curved text, multi-span font/color styling, 3D extrusion, inner/outer shadow, emboss, and reflection effects.
- **Offline CV, Vectorization & OCR:**
  - OpenCV `4.10.0` (`arm64-v8a`) image erase, color removal, and GPU/shader color adjustments (`ProAdjustmentEngine`, `PhotoshopFilterEngine`).
  - ML Kit Selfie Segmentation for offline subject cutout with OOM safeguards.
  - Raster-to-SVG tracing (`VectorizeEngine`) and offline Tesseract OCR (`tesseract4android` + bundled `tessdata`).
- **Universal Export Pipeline:**
  - Atomic verified exports for `PNG`, `JPEG`, `WEBP`, `GIF`, `BMP`, `TGA`, `TIFF`, `ICO`, `HEIF`, `PDF` (including vector text & `DeviceCMYK`), `SVG`, `EPS`, `AI`, `PSD`, `PSB`, `PLP`, `PST`, and layered `ZIP`.
- **Open-Source Release & Branding Hygiene:**
  - Standardized MIT licensing (`shamil-ai`), community documentation (`CODE_OF_CONDUCT.md`, `SECURITY.md`, `CONTRIBUTING.md`), trilingual `README.md` (English / മലയാളം / العربية), and clean LumaLab-only branding with zero watermarks.
