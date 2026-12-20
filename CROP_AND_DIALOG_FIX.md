# LumaLab — Authentic PixelLab Crop-on-Every-Import & Fixed Dialog Action Bars

Target Files (from LUMA_CODE_MAP.md):
- `app/src/main/java/org/lumalab/app/ui/components/LumaDialogs.kt` (`FontPickerDialog` L247, `ImageCropDialog` L1994)
- `app/src/main/java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` (`CustomColorPickerDialog` L71, `GradientColorDialog` L847)
- `app/src/main/java/org/lumalab/app/state/LumaViewModel.kt` (`importImageLayer` L819, `setBackgroundFromUri` L944, `importTextureForSelected` L986, `commitCropResult` L1514)
- `app/src/main/java/org/lumalab/app/MainActivity.kt` (image picker launchers)

## 1. Trigger Crop Screen on EVERY Image Import
- Whenever ANY image is imported from Gallery, Camera, or File Picker—including:
  1. Top bar `+` -> `From Gallery`
  2. Bottom Tab 3 -> `import`
  3. Bottom Tab 3 -> `crop` (re-cropping an existing selected image layer)
  4. Bottom Tab 4 -> `from gallery`, `from camera`, or `crop` (background image)
  5. `texture` -> `Pick Image` (for Text, Shape, or Image texture)
- Route the picked `Uri` / `Bitmap` through `ImageCropDialog` FIRST before adding/updating the layer, background, or texture!

## 2. Exact 3-Row PixelLab Crop UI (`LumaDialogs.kt` -> `ImageCropDialog` L1994)
- Wrap in full-screen `#000000` surface with `DialogProperties(usePlatformDefaultWidth = false)` and `Modifier.fillMaxSize().systemBarsPadding()`.
- **Top Bar (`48.dp`, `#000000`):** Centered `🔍` Zoom toggle icon (plus subtle live `WxH` readout on left and `#` 3x3 grid toggle on right).
- **Center Preview (`Modifier.weight(1f)`):**
  - Displays full image with dimmed outside mask, crisp white crop border, 3x3 rule-of-thirds grid lines, 4 solid white circular corner handles (and 4 midpoint handles when `Free` aspect is active).
  - Supports pinch-to-zoom & pan when `🔍` is toggled ON.
- **Bottom 3-Row Control Dock (`#000000`, always visible above navigation bar):**
  - **Row 1 (Aspect Ratio Presets):** Horizontal scrollable strip with proportional rectangle outline icons above labels: `Free`, `1:1`, `16:9`, `4:3`, `3:2`, `9:16`, `3:4`, `2:3`, `4:5`, `4:6`, `6:8` (active highlighted `#2680EB`).
  - **Row 2 (5 Transform Icons):** `[Rotate 90° CCW]` | `[Rotate 90° CW]` | `[Expand Full Size ⤢]` | `[Lock Aspect Ratio Padlock]` | `[Circle Crop ○]`.
  - **Row 3 (4 Flip & Confirm Icons):** `[Flip Horizontal]` | `[Flip Vertical]` | `[✕ Cancel]` | `[✓ Confirm]`.

## 3. Fix Clipped `CANCEL` / `OK` Buttons in All Full-Screen Dialogs
- In `FontPickerDialog` (`LumaDialogs.kt` L247), `CustomColorPickerDialog` (`ColorAndGradientDialogs.kt` L71), and `GradientColorDialog` (`ColorAndGradientDialogs.kt` L847):
  - Enforce `DialogProperties(usePlatformDefaultWidth = false)` and `Modifier.fillMaxSize().systemBarsPadding()`.
  - Apply `Modifier.weight(1f)` strictly to the middle scrollable list / color wheel / gradient canvas so the bottom `CANCEL` | `OK` action bar (`48.dp`, `#000000`) is ALWAYS pinned cleanly above the Android system navigation bar and never pushed off-screen.
