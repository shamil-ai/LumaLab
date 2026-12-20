# LumaLab — Complete Fix: Lag Elimination, Status/Nav Bar & OK/Add Visibility, Project Save/Load Reliability, Lightroom -/+ Controls & Natural APK Size

Fix all reported issues in ~/LumaLab (Kotlin + Jetpack Compose, ARM64 Termux build — NO PC, NO GitHub Actions, NO C++/NDK) cleanly without introducing new errors or regressions.

---

## 1. ELIMINATE FULL-APP LAG & MAKE ALL TOOLS RESPONSIVE
1. **Smooth State & Debounced Heavy Operations (`LumaViewModel.kt`, `BottomGlassDock.kt`, `ToolEditors.kt`, `CanvasWorkspace.kt`):**
   - Prevent full-screen or large-list recomposition on every slider drag tick or pointer move event.
   - Keep live slider/gesture values lightweight and responsive, committing heavy state/undo/persistence changes on release (`onValueChangeFinished` / gesture end).
   - Execute expensive filters, blurs, image processing, vector/tracing work, and storage scans off the main UI thread (`Dispatchers.Default` / `Dispatchers.IO`) with `Job` cancellation so rapid drags do not pile up lag.
2. **Safe Bitmap Caching & Zero `IntrinsicSize` Crashes (`BitmapUtils.kt`, `CanvasRenderer.kt`):**
   - Never call `bitmap.recycle()` inside `LruCache.entryRemoved` so visible layers never flicker blank/black.
   - Keep zero `IntrinsicSize.Min` / `IntrinsicSize.Max` wrapping `LazyRow`, `LazyColumn`, `LazyVerticalGrid`, `BoxWithConstraints`, or `TabRow`.
3. **Ensure Every Tool Works Cleanly:**
   - Verify every tool drawer, picker, and editor reads/updates the active target cleanly, commits on `✓` / `OK`, and cancels cleanly on `×` / `CANCEL`.

---

## 2. FIX STATUS BAR OVERLAP, CUTOUT INSETS & HIDDEN `OK` / `Add` BUTTONS
1. **Zero Status Bar / Cutout Overlap on Full-Screen Views & Overlays:**
   - Apply `Modifier.statusBarsPadding()` to every top bar / header and `Modifier.navigationBarsPadding()` to every bottom bar (`My Projects`, `FontPickerDialog`, `ImageCropDialog`, `CustomColorPickerDialog`, `GradientColorDialog`, `ExportBottomSheet`, `ProAdjustSheet`, `FullScreenEraserEditor`, `ModernEraseScreen`).
   - Never let `My Projects` (or any full-screen overlay) draw its top bar underneath the Android status bar clock/icons (`4:50` / battery / signal) as seen in `2333899.jpg`.
2. **Ensure `OK`, `Add`, `CANCEL`, `✓`, and `×` Are Always Reachable & Tappable:**
   - On all dialogs, sheets, and full-screen screens, keep middle content in a scrollable/weighted area (`weight(1f)` or bounded height + `verticalScroll`) and keep confirmation/action buttons (`OK`, `Add`, `CANCEL`, `✓`, `×`) pinned cleanly above `navigationBarsPadding()` and `imePadding()` without being overlapped or clipped.

---

## 3. FIX PROJECT SAVE, LOAD, OVERWRITE, RENAME & `My Projects` VISIBILITY
1. **Reliable Save & Reload (`ProjectSerializer.kt`, `LumaViewModel.kt`, `LumaDialogs.kt`):**
   - Ensure saving a project (`Save` / `Save as project`) actually writes valid project data (`data.plab` + preview thumbnail + metadata) to disk on `Dispatchers.IO` using safe atomic write (temp file -> replace) and immediately refreshes the `My Projects` list and counts (`All`, `LumaLab`, `PixelLab`).
   - Scan both `/storage/emulated/0/LumaLab/presets/` and `/storage/emulated/0/pixellab/presets/` + `/storage/emulated/0/pixellab/*.plp` reliably, and prompt/guide for storage access (`MANAGE_EXTERNAL_STORAGE` with safe fallback) if external storage access is restricted.
   - Ensure opening saved projects and `.plp` files restores canvas size, background, and layers accurately, and `Rename` / `Delete` update storage and UI cleanly.

---

## 4. LIGHTROOM ADJUSTMENTS: ADD `-` AND `+` BUTTONS ON BOTH SIDES (`ProAdjustSheet.kt`)
- On EVERY Lightroom adjustment slider (`Exposure`, `Contrast`, `Highlights`, `Shadows`, `Whites`, `Blacks`, `Clarity`, `Vibrance`, `Saturation`, `Temperature`, `Tint`, `Vignette`, `Sharpen`, `Fade`, etc.):
  * Add a crisp `-` button on the **left** side and a crisp `+` button on the **right** side of the slider.
  * Tapping `-` decreases the value by a sensible step and tapping `+` increases it by a sensible step, clamped strictly within `valueRange`, updating the value display and live preview smoothly.
  * Keep top preview visible and `×` / `Reset` / `✓` controls working cleanly.

---

## 5. NATURAL APK SIZE & RELEASE BUILD
- Build the APK at its **exact natural MB size** required by the app's actual code and assets (do NOT strip bundled fonts/stickers/assets/libraries just to hit an arbitrary MB cap, and do NOT add unnecessary bloat).
- Keep Termux `local.properties` (`sdk.dir=/data/data/com.termux/files/home/android-sdk`), `gradle.properties` (`android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2`, `org.gradle.daemon=false`, `org.gradle.jvmargs=-Xmx2560m -Dfile.encoding=UTF-8`), `arm64-v8a` filter, and `noCompress`.
- Run `gradle assembleRelease --no-daemon`, fix every compile/lint/resource error until `BUILD SUCCESSFUL`.
- Copy `app/build/outputs/apk/release/app-release.apk` to `/storage/emulated/0/Download/LumaLab-CompleteFix-Release.apk` and confirm size with `ls -lh`.
