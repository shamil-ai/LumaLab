# LumaLab — Master UI Parity, Bug Fix & Pro Engine Upgrade Prompt

You are refactoring and upgrading **LumaLab** (`~/LumaLab`, Native Android Kotlin + Jetpack Compose, ARM64 Termux local build — **NO PC, NO GitHub Actions, NO C++/NDK compilation**). Every UI flaw, layout misalignment, rendering bug, and missing PixelLab / Photoshop / Background Eraser / Multi-Page feature below was identified from side-by-side audits.

**Strict Rules:**
- Implement **100% of these specifications** with zero placeholders, zero `TODO` stubs, zero regressions, and zero truncated text.
- Preserve existing working features: PixelLab Classic Dark `#000000` UI, Lightroom Mobile Adjustments (`color filters` / `pro adjust`), Fonts/Stickers browsers, CapCut Shape Masks, and Left Layer Drawer.
- **100% Icon Coverage:** Every single button, tab, category, sub-filter, and menu item must have a crisp vector icon.
- **Termux Build Safety:** Use pure Kotlin Coroutines + prebuilt AAR libraries (`org.opencv:opencv:4.10.0`, offline ML Kit segmentation) with `abiFilters += listOf("arm64-v8a")` — **NEVER add CMake/NDK/JNI compilation**.

---

## 1. GLOBAL UI, WORKSPACE & NAVIGATION FIXES

### 1.1 Canvas Viewport & Light Transparency Checkerboard
- **Outer Workspace Backdrop:** Solid dark matte neutral (`#202020`).
- **Canvas Frame:** Always clearly bordered by a crisp `1.dp` outline (`#444444`) and soft elevation shadow, fitted cleanly edge-to-edge without unintended zoomed-out margins.
- **Transparent Canvas Mode (Tab 4):** Replace the dark charcoal checkerboard with a high-contrast **PixelLab-style Light Checkerboard** (`#FFFFFF` and `#D4D4D4` alternating `8.dp` squares), strictly clipped inside the active canvas bounds (never bleeding outside).

### 1.2 Exact Selection Bounding Box, Text Reflow & Rotation Handles
- **Fix Detached Handle Bug:** Completely remove the stray floating white curved arc (`╰`) near the bottom-left corner and replace heavy blue borders/oversized dots.
- **Bounding Box:** Thin crisp `1.5.dp` white/light-grey border (`#E0E0E0`) with a subtle dark outer stroke so it remains visible on both white and black backgrounds.
- **Touch Usability:** Apply `28.dp` invisible touch hit-slop around every handle so dragging handles never accidentally drags the layer.
- **For `TextLayer` (Exact PixelLab Behavior):**
  1. **Bottom-Left White Circle (`14.dp`):** Dragging proportionally scales `fontSize` without distorting glyphs.
  2. **Right-Center Slim White Pill/Circle (`18.dp x 6.dp` or `14.dp`):** Dragging horizontally adjusts **only `textBoxWidth`**, dynamically word-wrapping multi-line text (Malayalam, Arabic, English via `StaticLayout`) cleanly without stretching characters.
  3. **Bottom-Center Curved Rotate Arc (`◡`):** Neatly anchored and horizontally centered `20.dp` below the bottom edge; rotates smoothly around the layer pivot without detaching.
  4. **Double-Tap on Text:** Opens the classic PixelLab `Text Edit Dialog` (`TT` uppercase toggle, Clear Trash, `CANCEL`, `OK`).
- **For `ImageLayer`, `ShapeLayer`, `BezierLayer`:**
  1. **Bottom-Right White Circle (`14.dp`):** Uniform proportional scale (aspect-ratio locked).
  2. **Left, Right, and Bottom Midpoint Slim White Pills (`18.dp x 6.dp`):** Independent horizontal/vertical stretch.
  3. **Bottom-Center Curved Rotate Handle:** Neatly anchored and centered `20.dp` below the bottom edge, rotating smoothly around the pivot.

### 1.3 Strict Zoom Mode (`🔍`), Top Bar, Scale/Ruler & Compact 3-Dot Menu
- **Strict Zoom & Pan Touch Routing (Critical Fix):**
  - Top-bar Zoom button (`🔍`) toggles `isZoomMode: Boolean` (highlights `#2680EB` blue when ON).
  - **When `isZoomMode == true`:** Place a dedicated full-canvas `pointerInput(Unit)` overlay **above** all layer drag/select handlers so layer gestures never steal zoom events. Run `detectTransformGestures` for smooth pinch-to-zoom (`0.5f..8.0f`) and 1/2-finger pan, updating `canvasZoom` and `canvasPan` live (displaying compact `%` readout next to `🔍`).
  - **When `isZoomMode == false`:** Completely detach the zoom/pan overlay so touches route 100% to layer interaction — accidental zooming or canvas drift is impossible.
  - Tapping the `%` readout resets `canvasZoom = 1f`, `canvasPan = Offset.Zero`. When `Auto-Reset Zoom` is enabled in the 3-dot menu, toggling `🔍` OFF automatically snaps back to centered `100%`.
- **Top Bar Layout (Zero Crowding):**
  - **Row 1 (`48.dp`, `#1A1A1A`):** Evenly spaced `22.dp` white vector icons: `+` (Add), Floppy Disk (Save), Share, `”` (Quotes), `⋮` (Overflow Menu).
  - **Row 2 (`44.dp`, `#1E1E1E`):**
    - Left: Compact capsule `[Edit Pencil | Delete Trash]`.
    - Center-Right (evenly spaced, zero clipping): `Undo` (long-press for `Redo`), `Zoom` (`🔍` + compact `%`), `Grid/Snap` (`#`), **`Scale / Ruler`** (graduated ruler icon right beside Grid), and `Layers`.
- **Scale / Ruler Tool with Long-Press Unit Popup:**
  - **Short Tap** on Scale/Ruler icon: Toggles Photoshop-style graduated dark rulers (`#1A1A1A` fill, `#CCCCCC` ticks/numbers, `20.dp` thick) pinned strictly along the **top** and **left** edges of the active canvas, showing live blue guide markers tracking the selected layer's X/Y bounds.
  - **Long Press** on Scale/Ruler icon (OR tapping the top-left ruler corner square): Opens a crisp dark unit menu right beside it with active checkmark (`✓`): `Pixels (px)`, `Inches (in)`, `Centimeters (cm)`, `Millimeters (mm)`, `Points (pt)`, `Picas (pc)`, `Percent (%)`. Recalculates ruler ticks immediately (300 DPI for physical units).
- **Compact 3-Dot Overflow Menu (`⋮`):**
  - Right-aligned, compact width (`220.dp` max, `wrapContentWidth()`), `#222222` surface, `42.dp` row height, `14.sp` crisp single-line text, **zero text truncation**:
    1. `Use Image From Gallery`
    2. `Fullscreen`
    3. `Use Image From Camera`
    4. `Export Image`
    5. `Image Size`
    6. `Recover Autosave`
    7. `Open Project (.plp / .psd / .ai)`
    8. `Auto-Reset Zoom` (compact switch/checkmark on the right)
    9. `About`
    10. `Exit`

### 1.4 Bottom Toolbars, Confirmation Column & Quotes Browser Contrast
- **5-Tab Main Bottom Bar (`52.dp`, `#181818`):** `My Projects/Presets`, `A` (Text), `Hexagon` (Shapes/Image/Stickers/Draw/Bezier/Arrow), `Double-Square` (Background), `Magic Wand` (Pro Adjust/Effects). Active tab shows a clear `#2196F3` or `#FFFFFF` top accent bar/highlight.
- **Standardized Parameter Drawers:** Every PixelLab parameter sheet uses a uniform right-side vertical column (`48.dp` width) with crisp `[✓]` (Apply) and `[×]` (Cancel) icons, plus `-` and `+` fine-step buttons flanking every slider. (Keep Lightroom Hollow-Ring sliders exclusively inside `color filters`, `pro adjust`, and `modern erase`.)
- **Quotes Browser Contrast Fix:** Style Language (`English`, `Malayalam`, `Arabic`, etc.) and Category (`Motivation`, `Success`, `Friendship`, `Happiness`, `Inspiration`, `Positivity`) filter chips with high contrast (`#2C2C2C` fill, `#FFFFFF` text, `#2196F3` or `#4CAF50` active border/icon), plus a clean search bar and smooth scrolling quote cards.

---

## 2. PHOTOSHOP CLIPPING MASK & FULL HIERARCHICAL FILTER SUITE

### 2.1 Mandatory Photoshop Clipping Mask (`↳`) in Left Layer Drawer
- Add `isClippedToBelow: Boolean = false` to every `Layer` (`ImageLayer`, `TextLayer`, `ShapeLayer`, `BezierLayer`, `DrawingLayer`).
- **Left Layer Drawer UI:**
  - Add a visible **`Clipping Mask` (`↳`)** toggle button directly on each layer card AND inside its quick Edit popup (active `#2680EB` blue; disabled only on the bottom-most layer).
  - When `isClippedToBelow == true`, visually indent the layer card slightly to the right and display a crisp blue bent-downward arrow (`↳`) on its left pointing to the base layer underneath.
- **Canvas & Export Compositing:**
  - Group each base layer with all consecutive `isClippedToBelow == true` layers stacked directly above it.
  - Render the base layer into an offscreen `ARGB_8888` buffer, then composite each clipped upper layer using `PorterDuff.Mode.SRC_IN` (strictly honoring base alpha silhouettes — transparent PNGs, text glyphs, shapes, and Bezier paths) before drawing the group onto the canvas and final export.

### 2.2 Full Photoshop Hierarchical `filter` Engine (BOTH Image & Text Tabs)
Add a dedicated **`filter`** button (crisp sparkle/filter icon) visibly in **Tab 3 (`Image / Shape` selected)** next to `color filters` AND in **Tab 2 (`Text` selected)** next to `emboss` / `shadow`.
- **Two-Level Pure-Black `#000000` Filter Drawer** (crisp vector icon on EVERY category and EVERY sub-filter + live parameter sliders + `✓` Apply / `✕` Cancel / `Reset`):
  1. **`Blur` (All 11):** `Average`, `Blur`, `Blur More`, `Box Blur`, `Gaussian Blur`, `Lens Blur`, `Motion Blur` (Angle + Distance via `Imgproc.filter2D`), `Radial Blur` (Amount + Spin/Zoom), `Shape Blur`, `Smart Blur` (`Imgproc.bilateralFilter`), `Surface Blur`.
  2. **`Blur Gallery`:** `Field Blur`, `Iris Blur` (focus ellipse + radius), `Tilt-Shift` (linear focus band + radius).
  3. **`Distort`:** `Pinch`, `Spherize`, `Twirl`, `Wave`, `Ripple`, `Shear`, `Polar Coordinates` (via `Imgproc.remap`).
  4. **`Noise`:** `Add Noise` (Amount + Gaussian/Uniform + Mono), `Despeckle`, `Dust & Scratches`, `Median` (`Imgproc.medianBlur`), `Reduce Noise`.
  5. **`Pixelate`:** `Mosaic`, `Crystallize`, `Color Halftone`, `Facet`, `Pointillize`.
  6. **`Render`:** `Clouds`, `Difference Clouds`, `Fibers`, `Lens Flare` (draggable center + brightness), `Lighting Effects`.
  7. **`Sharpen`:** `Sharpen`, `Sharpen Edges`, `Sharpen More`, `Unsharp Mask` (Amount, Radius, Threshold), `Smart Sharpen`.
  8. **`Stylize`:** `Diffuse`, `Emboss`, `Find Edges` (`Sobel`/`Laplacian`), `Oil Paint`, `Solarize`, `Wind`, `Tiles`.
  9. **`Liquify`:** Interactive finger-warp (`Push`, `Bloat`, `Pucker`, `Twirl` + Brush Size & Pressure).
  10. **`Other`:** `High Pass` (Radius), `Minimum`, `Maximum`, `Offset` (H/V wrap).
- Run asynchronously on `Dispatchers.Default` using OpenCV / fast pixel buffers; for `TextLayer`, rasterize text with its styling onto a padded offscreen `ARGB_8888` bitmap so filters render identically on live Canvas and full-res Export.

---

## 3. PRO DUAL-ENGINE ERASER (COMPLETE REWRITE — FIX JAGGED BUG)

### 3.1 Fix Jagged Blue Polygon Eraser Bug
- Replace raw polygon/point painting with **interpolated continuous stamp rendering**:
  - Maintain an immutable `originalBitmap` and a mutable `workingAlphaMask` (`ARGB_8888`/`ALPHA_8`) composited via `PorterDuff.Mode.DST_IN` / `CLEAR`.
  - Interpolate touch points with **Quadratic Bezier / Catmull-Rom smoothing** stepping every `max(1f, brushRadius * 0.15f)` px, stamping a soft anti-aliased feathered radial brush bitmap (`Blur/Feather 0–100%`) at 60fps with zero polygon shards.
  - Maintain a memory-efficient **Undo/Redo delta stack** (dirty-rect bitmaps/mask snapshots) with live step counters (`1, 2, 3...`).

### 3.2 Background Eraser Pro Layout & 6 Core Modes (`eraser` tool)
- **Top Bar:** `← Eraser` | inline `Cursor Offset` slider (`0px–180px`) | `Selection Mode` lasso icon (Section 3.3) | `Done (✓)`.
- **Dual-Reticle Offset Cursor:** Crisp **red target crosshair circle** at `(touchX, touchY - cursorOffset)` where erasing/repairing happens + subtle **blue/grey finger anchor ring** at actual touch point + lag-free top-left **2x Real-Time Loupe Magnifier** (auto-hides if finger approaches).
- **Middle Action Strip:**
  - Left: `BgColor` cycle button (Light Checkerboard -> Dark Checkerboard -> Pure Black -> Pure White -> Bright Green).
  - Center: Context slider (`Auto-Color`: `Threshold of Similar Color 0–100`, default 50; `Magic`: `Magic Size 10–150` + Edge Sensitivity; `Manual`: `Manual Size 5–150` + `Blur/Feather 0–100`; `Repair`: `Repair Size 5–150` + `Blur/Feather`).
  - Right: `Undo` & `Redo` buttons with live step counts underneath.
- **Bottom 6-Mode Tab Bar:**
  1. **`AI-Auto` (Offline 1-Tap Segmentation):** Bundle offline on-device ML segmentation (`com.google.mlkit:segmentation-selfie` or `subject-segmentation`, zero internet permission) with OpenCV edge-preserving alpha matting (`0..255` soft edges) and GrabCut fallback for non-person objects.
  2. **`Auto-Color`:** Drag red crosshair onto target pixel; on release run fast BFS scanline flood-fill (contiguous/global toggle) removing pixels within CIELAB/RGB `Threshold` + 1–2px feathered edge.
  3. **`Magic` (Edge-Aware Smart Brush):** Samples pixel under center crosshair and uses local Sobel gradient edges + color similarity within brush radius to erase background cleanly while strictly protecting subject boundaries (hair, caps, microphones, clothes).
  4. **`Manual`:** Smooth feathered circular eraser brush.
  5. **`Repair`:** Smooth feathered restore brush painting back from `originalBitmap`.
  6. **`Zoom`:** Dedicated pinch-to-zoom (up to 1000%) & 1-finger pan without accidental strokes.

### 3.3 PixelLab Shape & Lasso Selection Sub-Mode
- Toggled via the dotted lasso icon in Eraser's top bar — 5 icon buttons sharing the same Undo/Redo stack:
  1. `Freehand Lasso`
  2. `Rectangle / Square Selection` (draggable pink translucent overlay + resize handles)
  3. `Circle / Ellipse Selection` (draggable pink translucent oval + resize handles)
  4. `Erase Inside Selection`
  5. `Erase Outside Selection`

---

## 4. TOOL-BY-TOOL FIXES & PIXELLAB / BEZIER PARITY

### 4.1 Bezier Editor — `T` (Text on Path) Button in Right Column
- Inside the Bezier editor's **right vertical confirmation column**, cleanly stack **`✓` | `T` | `✕`** (highlighting `T` in `#2680EB` blue when Text-on-Path is active) and ensure every Bezier toolbar button (`Edit Nodes`, `+ Add Node`, `- Del Node`, `Closed`, etc.) has a crisp vector icon.
- Tapping **`T`** opens **Text on Bezier Path** controls directly in the Bezier drawer:
  - `Edit Text` input, `Font` button (full `Font Dialog`), `Text Color` swatches, sliders for `Text Size`, `Letter Spacing`, `Horizontal Offset`, `Vertical Offset`, `Reverse Direction` toggle, and **`Ribbon Width`** (uses Bezier stroke width/color as a curved editorial ribbon band behind the text!).
  - Render using `android.graphics.Canvas.drawTextOnPath(text, bezierPath, hOffset, vOffset, textPaint)` for open curves/ribbons AND clipped wrapped text for closed shapes — identically on Canvas and Export.

### 4.2 Multi-Color `Erase Color` (Tab 3)
- `Enabled` toggle + Multi-Color Slot Bar: `[ - ]` | `[ + ]` | `[ < ]` `[ 1 (swatch badge) ]` `[ > ]` | `[ Eyedropper ]`.
- Eyedropper opens full-canvas interactive color picker overlay with magnified ring crosshair + `[✓]` / `[×]`.
- Sliders: `Tolerance` (`0..70`, default 10, `-`/`+` steppers) and `Smooth Edges` (`0..5`, soft alpha ramp). Applies ALL active color slots simultaneously in sequence.

### 4.3 Real 3D `Emboss` Engine (Tab 3 & Tab 2)
- Replace weak/broken emboss with a genuine **Sobel Height-Map + Phong Directional Lighting** engine (AGSL `RuntimeShader` on API 33+ with fast Kotlin/OpenCV pixel buffer fallback on API 26–32, strictly preserving transparent alpha with zero rectangular glitching).
- Full PixelLab controls: `Enabled`, interactive circular `Light Angle` dial (`0°–360°`), `Intensity` (`0–100`), `Ambient Light` (`0–100`), `Specular Hardness` (`0–100`), `Bevel` (`0–100`).

### 4.4 Offline `Modern Erase` (`Remove` / `Heal` / `Clone` — Zero Cloud AI)
- Keep Lightroom-styled UI (`Undo`, `Redo`, `Eye`, `Zoom`, `Hold B/A`, `Reset`, `Remove | Heal | Clone`, Hollow-Ring `Size`, `Feather`, `Opacity`).
- **`Remove`:** Upgrade from blurry fill to high-quality **Offline PatchMatch / Criminisi Exemplar Texture-Synthesis + OpenCV `Photo.inpaint` hybrid with Multi-Band/Poisson edge blending** on `Dispatchers.Default` (with subtle progress shimmer) so structural edges (lines, walls, podiums) continue cleanly across removed objects.
- **`Heal`:** Seamless Gradient-Domain Poisson Blending (`OpenCV Photo.seamlessClone(..., Photo.NORMAL_CLONE)`) from draggable source ring or auto-sampled nearby texture.
- **`Clone`:** Dual-reticle precision clone stamp with draggable `+` source crosshair and smooth feathered brush.

### 4.5 Tab 4 (`Background`) `Crop` Tool & Color Picker Parity
- Exact Tab 4 order: `color` | `transparent` | `image size` | **`crop`** | `image` | `from gallery` | `from camera`.
- `crop` activates automatically whenever a background image is applied (dimmed on solid/transparent) and opens the full **PixelLab Crop Sheet**:
  - Top bar: Zoom icon, live pixel dimensions (e.g. `1086x772`), Grid toggle.
  - 8-handle interactive crop box + 3×3 grid.
  - Aspect presets: `Free`, `1:1`, `16:9`, `4:3`, `3:2`, `9:16`, `3:4`, `2:3`, `4:5`, `6:8`.
  - Bottom actions: `Rotate 90° CCW`, `Rotate 90° CW`, `Flip H`, `Flip V`, `Full Size/Reset`, `Lock Aspect (Padlock)`, `Circle Crop`, `×`, `✓`.
- Ensure Tab 4 `color` uses the full dual-tab (`Color` | `Gradient`) picker with recent swatches, `+` custom Hue/SV/Alpha/Hex picker, and custom Linear/Radial multi-stop Gradient editor.

### 4.6 Tab 5 (`Effects`) Instant 90° `Rotate` Fix
- Keep `pro adjust` (Lightroom engine) first in Tab 5.
- Replace the diagonal `-180°..+180°` free-angle slider in Tab 5 `rotate` with **PixelLab's exact 90° Instant Step Rotation**: each tap rotates the background/canvas cleanly by `+90°` clockwise (`0° → 90° → 180° → 270°`), swapping/fitting dimensions properly with **zero white diagonal corners**.
- Keep `vignette`, `noise`, `stripes`, `brightness`, `contrast`, `hue`, `saturation` working smoothly.

---

## 5. MULTI-PAGE WORKSPACE, SAVE DIALOG & `.PLP` / `.PSD` / `.AI` ENGINE

### 5.1 Multi-Page Document & Magazine System
- Add a sleek, non-intrusive **Multi-Page indicator chip** (e.g. `Page 1/1 [+]`) expanding into a horizontal page-thumbnail rail without blocking the canvas:
  - `+ Add Page`, `Duplicate Page`, `Reorder Pages` (move/drag), and `Delete Page`.
  - Switching pages persists layer/background state cleanly with full per-page Undo/Redo history.

### 5.2 Complete Save / Export Dialog & Multi-Page PDF
- Top **Save (Floppy Disk)** icon opens two-option menu: `Save as Project` | `Save as Image / PDF`.
- **Save Dialog:**
  - **Format:** `PNG` (alpha), `JPG`, `WEBP`, and **`PDF`** (vector/high-res).
  - **Page Scope (when > 1 page):** `All Pages` (compiles sequentially into one multi-page PDF via `android.graphics.pdf.PdfDocument`, or batch-saves `name_1.png`, `name_2.png`...) | `Current Page Only` | `Custom Range (e.g. 1-5)`.
  - **Quality Presets:** `Custom`, `Default` (1x), `Low` (0.5x), `Medium` (0.75x), `High` (1.5x), `Very High` (2x), `Ultra` (4x) dynamically updating `Width` & `Height`.
  - **Custom File Name:** Working toggle + editable filename field.
  - Bottom actions: `SAVE TO GALLERY / STORAGE` (`MediaStore` / `Documents/LumaLab` for PDF) and `SHARE`.

### 5.3 Project Browser, Rename & `.plp` / `.psd` / `.ai` Import-Export
- **Tab 1 (`My Projects`) Project Browser:**
  - Top bar: `[.PLP / Import]` (opens built-in Storage File Picker), `[✓]`, and live `Search projects...`.
  - Project rows: thumbnail, title, **Rename (`✏️`)** (updates DB/folder & `.plp` name immediately), **Share/Export `.plp`** (bundles JSON + embedded fonts/images + multi-page data into standard `.plp` ZIP), and **Delete (`🗑️`)** with confirmation.
  - Opening a project prompts: `"Are you sure you want to open the project? (Any unsaved progress will be lost)"` (`CANCEL` | `OK`).
- **Built-In Storage File Picker:** Full `/storage/emulated/0/` browser with back navigation and `Search files...` filtering `.plp`, `.psd`, `.ai` (with seamless SAF / storage permission fallback).
- **Multi-Format Importers:**
  1. **`.plp` (PixelLab Bi-Directional):** Parse standard `.plp` ZIP archives (`data.plp`/preset + embedded fonts/images) into editable LumaLab layers AND export valid `.plp` archives.
  2. **`.psd` (Photoshop Layered Import):** Pure-Kotlin binary PSD parser reading File Header, Color Mode, Image Resources, and Layer & Mask Information Section — extracting individual raster layers (Raw & PackBits RLE channels -> `ARGB_8888` bitmaps), `(x, y, w, h)` bounds, opacity, visibility, blend modes, and layer names (plus composite fallback).
  3. **`.ai` (Illustrator Import):** Read embedded PDF-compatible streams via Android `PdfRenderer` to import artboards/pages into LumaLab's multi-page canvas at crisp high DPI with transparency preserved.

---

## 6. PERFORMANCE, MEMORY SAFETY & TERMUX RELEASE BUILD

- **Stability & Memory:** Always decode bitmaps as `ARGB_8888` (never `Bitmap.Config.HARDWARE`), offload heavy OpenCV/filter/inpainting/export jobs to `Dispatchers.Default` / `Dispatchers.IO`, recycle temporary bitmaps properly to prevent `OutOfMemoryError`, and keep APK size cleanly under **300 MB** (`noCompress` + `arm64-v8a`).
- **Termux Gradle Configuration:**
  - Preserve `local.properties` (`sdk.dir=/data/data/com.termux/files/home/android-sdk`).
  - Preserve `gradle.properties`:
    `android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2`
    `org.gradle.daemon=false`
    `org.gradle.jvmargs=-Xmx2560m -Dfile.encoding=UTF-8`
- **Build & Delivery:**
  1. Run `gradle assembleRelease --no-daemon` and fix every compile, lint, or resource error until `BUILD SUCCESSFUL`.
  2. Copy `app/build/outputs/apk/release/app-release.apk` to `/storage/emulated/0/Download/LumaLab-MasterPro-Release.apk`.
  3. Verify the final APK exists and report its exact size with `ls -lh /storage/emulated/0/Download/LumaLab-MasterPro-Release.apk`, followed by a concise summary of every implemented module.
