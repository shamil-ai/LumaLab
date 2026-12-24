# Changelog

All notable changes to **LumaLab** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [v1.0.13] - 2026-12-24

### Fixed & Polished (Smoothness & Bug-Fix Rescue)
- **Clean Launch Intro Order & Compact Splash (`values-v31/themes.xml`, `splash_empty_icon.xml`, `MainActivity.kt`):** Eliminated the static white `L` splash flash via pure `#000000` `windowSplashScreenBackground` + empty 1dp `windowSplashScreenAnimatedIcon`, constrained `logo_animation.mp4` to a compact centered `42%` width, and gated the `"Would you like to recover your last session?"` dialog strictly behind `isSplashFinished == true`.
- **Strict `100%` Min Zoom & Unmistakable Zoom Mode (`CanvasWorkspace.kt`, `TopGlassBar.kt`, `LumaViewModel.kt`):** Locked minimum canvas zoom to `1.0f` (`100%`–`1600%`) with smooth center pan-clamp back to `(0, 0)` at `100%`; styled active `Zoom Mode (🔍)` as high-contrast `#FFFFFF` pill with `#111111` icon/text + dismissible `"Zoom Mode ON · Tap 🔍 to select layers"` hint, muted `#1E1E1E` when OFF, and enabled 2-finger pinch zoom even when `🔍` is OFF.
- **Zero-Freeze Two-Stage 3D Materials & Smooth Metallic Shading (`PhotoshopFilterEngine.kt`, `EmbossEngine.kt`, `MetalGlass3DEngine.kt`, `BottomGlassDock.kt`, `CanvasRenderer.kt`):** Removed synchronous UI-thread 3D/Emboss rendering, added cancellable Stage 1 (`640px` `< 35ms`) -> Stage 2 (`200ms` debounced `1280px`/`1600px`) pipeline, tight bounding-box SDF + raymarched extrusion, dual 3x3 smooth normals & smooth `Mirror Chrome` / `Antique Brass` ramps without banding/halos, and pure Compose gradient `Aa` swatches for zero-lag 71-material scrolling.
- **Zero-Lag 1,200+ My Projects List (`MyProjectsRepository.kt`, `MyProjectsScreen.kt`, `LumaModels.kt`):** `@Immutable` `SavedProjectMeta` keyed by `path` / `source`, bounded `Dispatchers.IO.limitedParallelism(2)` thumbnail decoding inside `LaunchedEffect(meta.path)`, and `96x96` `RGB_565` (~18 KB) thumbnails in an `8 MB` `LruCache`.
- **3D Touch/Drag & `+ AI` Keyboard Polish (`CanvasRenderer.kt`, `CanvasWorkspace.kt`, `MainActivity.kt`, `AiStudioDialog.kt`):** Guaranteed 2D bounding-box hit-test fallback (`>= 32f`, `NaN`-safe) for `3D Rotate` / `3D Shape` / `3D Material` layers, automatic gesture reset on selection/layer-count/tool changes, removed `imePadding()` from the main editor footer so `+ AI` keyboard only lifts the AI sheet, and removed the duplicate AI quick-chip row.

## [v1.0.12] - 2026-12-24

### Released (Complete v1.0.9–v1.0.12 Cumulative Studio Upgrade)
- **Splash Intro Video (`MainActivity.kt`, `res/raw/logo_animation.mp4`):** Centered `#000000` aspect-ratio-preserving `fitCenter` launch intro with gentle portrait scale boost (`1.42x`), muted playback, `0.8s` tap-to-skip, and async post-splash asset warm-up.
- **Rebuilt Eraser / Remove Studio (`EraserEngine.kt`, `SubjectCutoutEngine.kt`, `FullScreenEraser.kt`, `ProStudioIcons.kt`):** Unified Screen-to-Bitmap `Matrix` inverse transform, dual cursor reticle + 2x loupe, soft feathered `Manual` + `Repair` with `Smart Edge Lock`, `AI-Auto` (`Auto Subject` | `Logo / Solid BG`), 3-mode `Dark -> Light -> Red Mask` switcher, labeled `Invert` / `Reset` / `Done`, and 8 distinct monochrome tools.
- **Agentic `+ AI` Studio (`GeminiApiClient.kt`, `LumaAiTools.kt`, `AiStudioEngine.kt`, `AiStudioDialog.kt`):** `gemini-4-hydrogen` / `gemini-helium` / `gemini-3.8-flash` / `gemini-nano-banana-3` with Android Keystore key protection, live `Test Connection & Models`, 6-turn Function Calling across 16 direct canvas/font/color/3D/image tools, and single-tap `Undo AI Edit`.
- **Universal Infinite-Sharp Zoom (`25%`–`1600%`) & Zero-Lag Engine:** `DeviceTierManager` + `onTrimMemory`, direct vector/blend text rendering, `120ms` settled viewport-tiled 3D/Emboss & EXIF-exact `BitmapRegionDecoder` tiles, and `44dp–48dp` ergonomic touch targets.

## [v1.0.11] - 2026-12-24

### Added & Upgraded (Universal All-Device Engine)
- **Adaptive Device Profiler & Full-Engine Memory Trimming (`DeviceTierManager.kt`, `LumaLabApplication.kt`, `MainActivity.kt`, `BitmapUtils.kt`, `PhotoshopFilterEngine.kt`, `EmbossEngine.kt`, `ProAdjustmentEngine.kt`, `UniversalLayerEffectRenderer.kt`, `MaskRenderer.kt`, `MetalGlass3DEngine.kt`):**
  - Asynchronous GPU `GL_MAX_TEXTURE_SIZE` probing (`<= 4096`) with zero Main-Thread stall on cold start.
  - Unified KB-bounded effect LRU caches across `LOW` (`32 MB` / 1 worker / `1280px` / `1024px` tile), `MID` (`64 MB` / 2 workers / `2048px` / `1536px` tile), and `HIGH` (`112 MB` / 2 workers / `2560px` / `2048px` tile) tiers, with `ComponentCallbacks2.onTrimMemory` hooked cleanly in both `LumaLabApplication` and `MainActivity`.
- **Infinite-Sharp 25%–1600% Zoom & Viewport-Tiled 3D/Effects (`CanvasRenderer.kt`, `CanvasWorkspace.kt`, `TextWrapEngine.kt`, `LumaViewModel.kt`):**
  - Resolution-independent direct vector/subpixel text rendering even with native blend modes (API 29+) and up to 120 layers; `25%–1600%` zoom clamping (`updateZoomPercent`) without UI recomposition (`zoomPercentFlow` isolated to `TopZoomControl`).
  - `120ms` settled viewport-intersection high-DPI rendering for `3D Material` / `Emboss` / `Color Filter` layers (`viewportEffectTileCache`) and EXIF-orientation-exact `BitmapRegionDecoder` tiles (`1.75x+`), both automatically evicted on zoom-out.
  - Zero-allocation `Canvas.onDraw` & `TextWrapEngine.drawInShapeText` scratch paints, cached `StaticLayout` justify modes, cached smoothed draw strokes, and post-splash async pre-warming.
- **Ergonomic Touch Targets & Safe-Area Polish (`CanvasWorkspace.kt`, `LightroomSlider.kt`, `LayerDrawer.kt`, `TopGlassBar.kt`, `values-v28/themes.xml`):**
  - `44dp–48dp` invisible touch targets on sliders, nudge pills, layer checkboxes, row actions, and top bar controls; outward corner handle offsets + interior Move priority for small layers/icons; `shortEdges` display cutout mode and `imePadding()` support.

## [v1.0.10] - 2026-12-24

### Added & Rebuilt
- **Complete Eraser / Background Remover Rebuild (`EraserEngine.kt`, `SubjectCutoutEngine.kt`, `OfflineBgRemover.kt`, `FullScreenEraser.kt`, `ProStudioIcons.kt`):**
  - Unified Screen-to-Bitmap `Matrix` inverse transform (applying `Cursor Offset` in screen Y before inverse-mapping) so strokes never drift under zoom/pan, paired with a dual-cursor reticle (touch dot + scaled monochrome target ring + crosshair).
  - Separate immutable source pixels + 8-bit alpha mask with `Manual` soft feathered brush (`Smooth 0–100%`), `Repair` restore-only brush with **`Smart Edge Lock`** (Sobel + color boundary lock), and 25-step compressed undo/redo.
  - **`AI-Auto`** 2-chip switcher (**`Auto Subject`** | **`Logo / Solid BG`**) with border-connected flood fill + connected-component protection (protects grey/white interior logo details) + edge decontamination + guided filter.
  - Clean labeled Top Bar (`← Eraser`, `Cursor Offset`, **`Invert`**, **`Reset`**, **`Done`**), 1-tap 3-mode background switcher (**`Dark` -> `Light` -> `Red Mask`**), interactive mode sliders (`Tolerance`, `Edge Smooth`, `Size`, `Smooth`, `Feather`), and 8 distinct monochrome bottom icons (dropped duplicate stars).
- **Agentic `+ AI` Studio (`GeminiApiClient.kt`, `LumaAiTools.kt`, `AiStudioEngine.kt`, `AiStudioDialog.kt`, `LumaViewModel.kt`):**
  - Replaced legacy `gemini-2.5-flash` defaults with **`gemini-4-hydrogen`** (default), **`gemini-helium`**, **`gemini-3.8-flash`**, and **`gemini-3.5-flash-lite`** plus resilient fallback chain and **`gemini-nano-banana-3`** / **`gemini-nano-banana-2.1`** / **`gemini-3.1-flash-image`** / **`gemini-3-pro-image`** native image generation/editing.
  - Added Android Keystore AES-GCM private key encryption, live **`Test Connection & Models`** (`GET /v1beta/models`) diagnostics, 6-turn Gemini Function Calling across 16 direct canvas/typography/font/color/3D/image tools, single-tap **`Undo AI Edit`**, and strict monochrome `#262626` UI with **`Design Agent` | `Generate Image` | `Edit Image` | `4K Upscale`** quick chips.
- **Universal All-Device Infinite-Sharp Zoom & Adaptive Engine (`DeviceTierManager.kt`, `BitmapUtils.kt`, `CanvasRenderer.kt`, `CanvasWorkspace.kt`, `TopGlassBar.kt`, `LumaDialogs.kt`):**
  - Automatic `LOW` (`32 MB` / 1 worker / `1280px`), `MID` (`64 MB` / 2 workers / `2048px`), and `HIGH` (`112 MB` / 2 workers / `2560px`) RAM tier profiling hooked into `ComponentCallbacks2.onTrimMemory`.
  - Infinite-resolution direct vector & subpixel text draw (`25%`–`1600%` zoom), viewport frustum culling, hoisted zero-allocation `Paint`/`TextPaint`, `120ms` settled viewport-aware 3D high-DPI rendering, progressive `1.75x+` `BitmapRegionDecoder` region tiles (released on zoom-out), optional haptic snap feedback, 2-finger pinch/undo guard, and post-splash async asset warm-up.

## [v1.0.9] - 2026-12-24

### Added
- **Bundled Full-Screen Launch Intro Video Splash (`MainActivity.kt`, `res/raw/logo_animation.mp4`):** Pure `#000000` edge-to-edge muted `TextureView` + `MediaPlayer` launch intro (never pauses background music) with pre-warmed editor, `200ms` crossfade, `0.8s` tap-to-skip, and `4.5s` safety guard.
- **Linked Multi-Shape Magazine Text Flow (`text frame`) & Dual `In / Out` Object Text Wrap (`LumaModels.kt`, `TextWrapEngine.kt`, `TextWrapAndColumnsPanels.kt`, `BottomGlassDock.kt`, `LayerDrawer.kt`, `ProjectSerializer.kt`):** Dedicated `text frame` tool in Elements; `Out` (Wrap Outside) / `In` (Flow Inside Shape) 2-tab switcher on Shape/Image/Bezier `text wrap` with `Inner Padding`, `Fill / Show Shape`, full typography + Multi-Font Spans, `+ Linked Frame`, `Link Flow (1->2->3)` (also in `LayerDrawer` Multi-Select), and canvas chain badges (`1`, `2`, `3`) hidden during export.

### Fixed & Upgraded
- **Path-Text (`Text on Path`) Resize Fix (`CanvasWorkspace.kt`, `CanvasRenderer.kt`, `LumaViewModel.kt`):** Captured immutable starting bounds & `>= 24f` axis clamps so resizing a `BezierLayer` with `Text on Path` never collapses flat or squashes glyphs.
- **3D Material Drag & Letter-Split Fix + Ultra-Sharp High-DPI Canvas (`CanvasWorkspace.kt`, `CanvasRenderer.kt`, `PhotoshopFilterEngine.kt`, `MetalGlass3DEngine.kt`):** Body-drag priority on small text boxes + 60fps matrix-only drag; `measureMinWordWidth` & `JUSTIFY_ALL` fix eliminating `"N     ew"` splitting; and 2x–5x supersampled high-DPI rendering (up to `2048px`/`2560px`) with `150ms` debounced zoom crispness.

### Removed
- Removed `text path`, `text wrap`, `columns`, and `to path` from the Text (`A`) toolbar (keeping `Text on Path` inside the Pen Tool).
- Removed `mockup` (`MockupStudioDialog`, `MockupStudioEngine`) and all video/animation editing & MP4 export options (`PosterAnimatorEngine`, `AnimationStudioDialog`, `+ AI` animate commands, `TopGlassBar` & `ExportBottomSheet` MP4 triggers).

## [v1.0.8] - 2026-12-24

### Added
- **Monochrome Studio Re-Theme (`#262626`):** Replaced all bright/AI-blue accents, buttons, sliders, selection bounding boxes, multi-select checkboxes, launcher icon (`ic_launcher_foreground.xml` / `ic_launcher_background.xml`), and README logo (`docs/assets/lumalab-logo.png`) with a unified matte charcoal (`#262626`) and pure crisp white (`#FFFFFF`) studio aesthetic.
- **Photoshop-Grade `Lasso` & `Select` Tools inside Eraser (`EraserSelectionEngine.kt`, `FullScreenEraser.kt`):** Added interactive **Freehand**, **Polygonal**, and OpenCV edge-snapping **Magnetic Lasso** plus GrabCut **Object Selection**, watershed **Quick Selection Brush**, tolerance **Magic Wand**, and **Selection Brush** with animated marching ants and instant **Erase In**, **Erase Out**, **Invert**, and **Feather** (`0–25px`).
- **Dual Text Wrap — `Wrap In` & `Wrap Out` (`TextWrapEngine.kt`, `TextWrapAndColumnsPanels.kt`):** Paragraph text flows around overlapping objects (respecting real transparent PNG contours or bounding boxes) OR cleanly fills inside custom shapes (`Circle`, `Oval`, `Rounded`, `Diamond`, `Hexagon`, `Heart`, `Arch`, `Star`, `Speech`, or picked canvas Shape/Bezier layers) across Malayalam, Arabic RTL, Hindi, Urdu, and Latin scripts.
- **Magazine Multi-Column & Draggable Area Text (`TextWrapEngine.kt`, `CanvasRenderer.kt`, `CanvasWorkspace.kt`):** 1–4 auto-flowing columns with adjustable gutter, optional column divider rule, column balancing, bottom area-frame height handle, overflow indicator badge, and 1-tap `Auto-Fit Font Size`.
- **Full Logo, Product, Print & Device Mockup Studio (`MockupStudioEngine.kt`, `MockupStudioDialog.kt`):** Direct `mockup` tool on canvas layers featuring 20 procedural high-res scenes across `Logo` (8), `Product` (6), `Print` (4), and `Device` (2) with cylindrical/perspective warp, live `Scale`/`Offset`/`Lighting`/studio background controls, `Apply to Canvas`, `Add Layer`, and 2048px `Download HD` (`Pictures/LumaLab/Mockups`).
- **Pen-Editable Vector Nodes for ALL Traced Images (`VectorizeEngine.kt`, `LumaViewModel.kt`, `BottomGlassDock.kt`):** Preserved cubic Bezier control handles (`C`/`Q`) across compound subpaths and multi-color traced `GroupLayer`s, added direct `edit nodes` buttons and `Apply & Edit Nodes` inside Trace, closing-edge Add Anchor Point support, and `Prev Path` / `Next Path` navigation inside `BezierEditorDrawerContent`.

## [v1.0.7] - 2026-12-23

### Restored & Fixed
- **Restored Original Malayalam Typography & Clean Centered Icons (`LumaDialogs.kt`, `DesignerIconCatalog.kt`, `StickerTypographyTab.kt`, `CustomAssetLibrary.kt`):** Restored the **Typography** tab strictly to the original 713 bundled Malayalam Typography assets (`v1.0.5`), removed the clipped Travel/Food/Eco icon entries and synthetic multilingual text pills, fixed `fitCenter` + `Offset.Zero` vector preview centering so no icon is clipped at the top edge, and added multi-select PNG/SVG import in **My**.

### Improved
- **Minimal Bottom Toolbar & Smart Organization (`BottomGlassDock.kt`, `LayerDrawer.kt`):** Removed `4k upscale`, `bg remove`, `clip mask`, and `animate` clutter from the main bottom toolbar; integrated upgraded 5-iteration OpenCV GrabCut **Auto Remove BG** (with `Edge Softness`, `Keep/Erase`, `Undo`, `Apply ✓`) directly inside the Remove/Erase drawer; moved **Clip Mask** (`Clip`/`Unclip` toggle, downward-arrow indent indicator, and Pan/Zoom controls) strictly inside **LayerDrawer**.
- **+ AI Smart Command Center (`AiStudioDialog.kt`, `LumaViewModel.kt`, `AiStudioEngine.kt`):** Sending `"upscale 4k"`, `"4k"`, `"make 4k"`, `"4k ആക്കുക"`, or `"enhance quality"` runs the tiled 4K upscaler with inline **Apply to Canvas** and **Download 4K** (`Pictures/LumaLab/4K`) buttons; sending `"animate"`, `"fade animation"`, `"slide animation"`, `"reels video"`, or `"ആനിമേഷൻ"` applies entrance animations with live preview and an inline **Export MP4** button.
- **60fps Smoothness Rescue (`CanvasRenderer.kt`, `UniversalLayerEffectRenderer.kt`, `CanvasWorkspace.kt`, `LumaViewModel.kt`):** Zero-overhead direct GPU fast path when no raster effect is active, structural integer cache keys with bounded `min(maxMemory / 8, 64 MB)` LRU cache and `onTrimMemory` eviction, zero-allocation snap/drag paths, `>= 30s` debounced `Dispatchers.IO` autosave, and `key` + `contentType` on all lazy lists.

## [v1.0.6] - 2026-12-23

### Added
- **Multilingual Typography Stickers & 100+ Commercial Vector Icons (`TypographyStickerCatalog.kt`, `DesignerIconCatalog.kt`):** Dedicated **Typography** tab inside Stickers with `All | Islamic | Arabic | മലയാളം | English | हिन्दी | اردو` filters (90+ 8K tintable calligraphic/display pieces) and **Icons** tab with 100+ categorized SVG icons + cross-script search.
- **Poster Backgrounds Library & Clean Extractor (`PosterBackgroundEngine.kt`, `PosterBgExtractor.kt`):** 9 procedural minimalist poster backgrounds plus free online public search (`Openverse` / `Wikimedia Commons`) with instant `Use as BG` or OCR+GrabCut+TELEA `Clean Text -> BG` reconstruction.
- **Universal Layer Tools & Stacked Group/Merge Popup (`UniversalLayerEffectRenderer.kt`, `LayerDrawer.kt`):** Brought `adjust`, `filter`, `texture`, `color overlay`, `erase color`, `inner shadow`, `3d shape`, and masking uniformly to Vector, Drawing, Bezier, Arrow, Shape, and Group layers; replaced `LayerDrawer` `Select (N)` bar with a 4-button bar + floating color-coded **Group** (`#F59E0B`) / **Merge** (`#06B6D4`) popup.
- **Supercharged AI Studio & Tiled 4K Upscaler (`AiStudioDialog.kt`, `Tiled4KUpscaler.kt`, `OfflineBgRemover.kt`):** Multilingual design chat with inline `"Add Text to Canvas"` & `"Copy"`, instant live Vector Icon Finder (`+ Insert Vector`), memory-safe 512px tiled `INTER_LANCZOS4`+CLAHE 4K Upscaler (`Pictures/LumaLab/4K`), and 1-tap offline OpenCV GrabCut BG remover.
- **Spec-Accurate PSD v1 / PSB v2 Engine (`SpecPsdPsbReader.kt`):** Added 1-bit Bitmap & 8/16-bit Lab decoding, Compression 2 & 3 (ZIP + horizontal delta prediction), and `lfx2`/`lrFX` Drop Shadow & Stroke extraction alongside `TySh`/`lsct`/`SoCo`/`vmsk`.
- **Pro Designer, Print & Workflow Suite (`QrCodeGenerator.kt`, `ColorPaletteExtractor.kt`, `BrandKitManager.kt`, `TextPathConverter.kt`, `BulkGeneratorEngine.kt`, `PdfPrintOptimizer.kt`, `MockupStudioEngine.kt`, `AutoSaveManager.kt`, `MagicResizeEngine.kt`, `TemplateStoreManager.kt`, `PosterAnimatorEngine.kt`):** Vector QR & UPI links, Color Palette Extractor, Brand Kit, Text-to-Vector-Path & Custom Path presets (`Wave`, `Arch`, `Valley`, `S-Curve`, `Circle`) + Auto-Fit box, Clipping Mask pan/zoom, Bulk CSV/tag certificate PDF generator, Smart PDF size targets (`Full Print`, `< 9 MB`, `< 5 MB`, `< 2 MB`), 3mm Print Bleed & crop marks, 4 procedural 3D Mockup previews, atomic crash-recovery Auto-Save, Magic Resize, GitHub Template Store, and native `MediaCodec`/`MediaMuxer` H.264 MP4 animation export (`Movies/LumaLab`).

## [v1.0.5] - 2026-12-23

### Added
- **Live "Internet-On" Auto-Update Listener (`GitHubAutoUpdater.kt`, `MainActivity.kt`):** Registered a `ConnectivityManager.NetworkCallback` listening for `NET_CAPABILITY_INTERNET` + `NET_CAPABILITY_VALIDATED` (`onAvailable`, `onCapabilitiesChanged`, `onLost`) to automatically run silent `Dispatchers.IO` update checks (`Cache-Control: no-cache` + `?t=...`) on launch with net ON, when turning Mobile Data / Wi-Fi ON while using the app, and on `ON_RESUME` after offline or > 30 minutes since the last check.
- **Session-Aware `"Later"` & Update Controls (`TopGlassBar.kt`, `LumaDialogs.kt`, `MainActivity.kt`):** Respects `"Later"` per `tag`/`sha256` for the active session without re-nagging until next app launch or manual `"Check for Updates"` tap; added an **Auto-Check Updates** toggle (ON by default), live checking status, and installed version display in both the `⋮` overflow menu and About dialog alongside clickable `+91 6238986403` WhatsApp support.
- **Multi-Baseline Delta History (`scripts/publish_lumalab_release.sh`):** Preserves up to the last 6 published APK baselines in `~/lumalab_release_history/` (including `v1.0.4`, `v1.0.3`, `v1.0.2`) and generates `.lpatch` deltas for all recent baselines, plus a `delta_manifest.json` release-download fallback when GitHub REST API is rate-limited.

## [v1.0.4] - 2026-12-23

### Added
- **Layer Drawer Folder / Group Box & Expandable Tree (`LayerDrawer.kt`, `LumaViewModel.kt`, `CanvasRenderer.kt`):** Added a dedicated **Folder** button in the `Select (N)` multi-select bottom bar (supporting Create New Folder, Add to existing Folder, and separating Folder cleanly from Merge/Flatten), unmistakable bright-blue selected checkboxes with white checkmarks + `All`/`Clear` toggle, crisp Folder Box rows (`FolderOpen`/`FolderIcon`, child count, real composited group thumbnails via `renderGroupThumbnail`), expandable `▸`/`▾` folder browsing, and quick **Remove from Folder** with empty-folder cleanup.
- **Canva-Style Layer Hyperlinks & Clickable PDF Export (`LumaModels.kt`, `BottomGlassDock.kt`, `LayerDrawer.kt`, `PdfLinkAnnotator.kt`, `ExportManager.kt`):** Added `linkUrl` support across all 8 layer types (saved in `.lb` / `.plp` and preserved in Top-Bar Copy/Paste), a dedicated `link` tool drawer (`https://`, `WhatsApp (wa.me)`, `Call (tel:)`, `Email (mailto:)`, `Paste`, `Test Link`, `Remove Link`, `Apply ✓`), link badge indicators in `LayerDrawer`, and real PDF 1.4+ `/Annot /Subtype /Link` URI annotation injection across single-page, multi-page, share, and `DeviceCMYK` PDFs.
- **Persistent Active Tool on Layer Switch (`LumaViewModel.kt`, `CanvasWorkspace.kt`, `BottomGlassDock.kt`):** Switching between layers directly on the canvas or Layer Drawer now commits active edits on Layer A and keeps the open tool drawer bound to Layer B whenever Layer B supports it (`isToolSupportedForLayer`), closing only on background tap or unsupported layer types.
- **Play Store-Style Smart Delta Auto-Updater & Direct WhatsApp Support (`GitHubAutoUpdater.kt`, `DeltaApkPatcher.kt`, `UpdateDialog.kt`, `LumaDialogs.kt`):** Bumped `versionCode = 4` and `versionName = "1.0.4"`, added triple-check update detection (`versionCode`, semantic tag, and `delta_manifest.json` `target_sha256` with CDN cache-busting `?t=...` + `no-cache` headers), `Update Now (size)` / `Later` session prompt, automatic 3-attempt download retry, SHA-256 verification, and clickable `+91 6238986403` WhatsApp support in both Update & About dialogs.

### Fixed
- **Zero-Jump Layer Drag & Hysteresis Magnet Snap (`CanvasWorkspace.kt`):** Captured immutable `moveOriginScreen` when drag slop clears (eliminating first-frame jumps) and added `9.dp` snap-in / `13.dp` snap-out hysteresis so guide snapping never vibrates or sticks.
- **Zero-Recomposition Live Scrubbing (`MainActivity.kt`, `BottomGlassDock.kt`, `CanvasWorkspace.kt`):** Isolated `vm.liveTransform` `StateFlow` collection away from `LumaLabScreen` root and read live transform state strictly inside `Canvas` draw/effects so drags and slider scrubs no longer trigger full-screen recompositions.
- **Compiler Warnings & Edge-Case Bugs:** Resolved `MainActivity.kt` smart-cast warning (`Condition is always 'true'`), pruned `fontSpans`/`colorSpans` when shortening text in `LumaViewModel.updateTextContent`, preserved group visibility/lock flags in `ungroupLayer`, cleaned `multiSelectedIds` on `deleteLayer`, and fixed `OnCanvasEraseLoupeOverlay` initial positioning when `viewportSize` initializes.

### Improved
- **60fps Canvas Render Pipeline (`CanvasRenderer.kt`, `MainActivity.kt`):** Added `textLayoutCache` (`StaticLayout` LRU cache), reused scratch `Paint`/`RectF` objects in `drawTextLayerDirect` and `drawLayerWithBlend`, and debounced `MultiPageRail` background thumbnail rendering (`380ms`) with content-key skip.

## [v1.0.2] - 2026-12-23

### Added
- **Smart Delta Patch Auto-Updater (`DeltaApkPatcher.kt` + `delta_manifest.json`):** Play Store-style `LPD1` ZIP-aware incremental `.lpatch` updates downloading only changed MBs (~4–19 MB instead of full ~165 MB APK) with SHA-256 verification and automatic full-APK fallback.
- **Multilingual In-App Update Dialog (`UpdateDialog.kt`):** Release notes selector supporting **English, Malayalam, Arabic (RTL), and Hindi** plus clickable support chips (`+91 6238986403` — WhatsApp, Telegram, Call).
- **12-Button Dual Batch Alignment (`Rel Pos`):** Vertically scrollable multi-select `Rel Pos` dock with top 6 Canva-style **Align Elements (Selection)** buttons and bottom 6 PixelLab-style **Align to Page (Canvas)** buttons under separate subheadings, plus single-tap Undo.
- **Top-Bar Cross-Project Copy & Paste (`LumaLayerClipboard.kt`):** Copy 1 or multiple layers from the top bar or Layer Drawer 3×3 Batch Grid and Paste cleanly across pages, blank canvases, or saved projects with live item count badge and embedded asset persistence.
- **Partial-Selection Multi-Font Spans & Persistent `RECENT` Fonts:** Per-range font styling inside a single `TextLayer` across preview, canvas, 3D/effects, 8K export, save/load, and copy/paste, plus a persistent `RECENT` font tab.
- **Proportional 8K Export Presets & CMYK Print Support:** `2K`, `4K`, `Ultra 4x`, `6K`, and `8K UHD` aspect-ratio-preserving presets with manual Aspect Ratio Lock (`🔒`), CMYK PDF (`DeviceCMYK`), CMYK TIFF, PSD/PSB, EPS, AI, SVG, and multi-page export.
- **Group (Editable) vs Merge (Flatten) Dialog & 60+ 3D Materials:** 2-option Layer Drawer combine dialog with full `Ungroup` support and 71 procedural 3D Material/Texture styles (`MetalGlass3DEngine.kt`).

### Fixed
- **Top-Left Anchored Resizing Across All Layers:** Locked each layer's visual top-left corner (`CanvasRenderer.computeTopLeftAnchoredPosition` & `computeCornerAnchoredPositionAfterResize`) across `TEXT_SIZE` (`size`), `LAYER_SIZE` (`Rel Size`), on-canvas corner/edge handles (keeping opposite corners/edges fixed), and baseline-locked Multi-Select Batch `Rel Size` (`batchScaleToFactor`) with signed flip-scale preservation and zero slider drift.
- **Multi-Page Blank Page & Drag Reorder:** Tapping `+` always creates a truly blank white page (separate from Duplicate Page), with smooth long-press drag-and-drop page reordering and `pageId`-keyed thumbnails.
- **Ultra-Thin Shadowed Grid & Ruler Guides:** Crisp razor-thin white grid lines with subtle dark shadow, thin draggable ruler guides with delete/clear actions, and automatic `selectedGuide` clearing when Grid Edit Mode turns off.
- **PixelLab-Exact `Erase Color` & Compositing Pipeline:** Multi-rule `Erase Color` UI (`Enabled`, `+ / < / (1) / pipette / color / > / -`, `tolerance` `0–70`, `smooth edges` `0–10`, thin white-ringed magnifying loupe), deterministic `EraseColor → Emboss → Filter/3D Materials → Layer Adjust → Mask → BlendMode` pipeline, and alpha-aware blending without layer disappearance.
- **Layer Drawer Multi-Select & Tool Lock Hygiene:** Auto-clear multi-select on `✓`/`✕`, manual-only 3×3 Batch menu expansion, strict outside-canvas tool lock, and mandatory English Back confirmation dialogs.

### Improved
- **Persistent Toolbar Scroll & Zoom Lock:** Preserved horizontal scroll position across bottom toolbars, added PixelLab-style Zoom Lock toggle (`🔍`), 4-side Shape edge-resize handles with proportional corner radius, and extracted `LumaLayerDrawerHost` / `LumaBatchBarHost` in `MainActivity.kt` to keep Compose bytecode well below JVM method limits.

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
