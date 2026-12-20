# LumaLab — Automatic Full-Phone `MY FONTS` Auto-Scanner (All Formats) + Font Dialog Status Bar Fix

Upgrade `FontManager.kt`, `LumaDialogs.kt` (`FontPickerDialog`), and `LumaViewModel.kt` in ~/LumaLab (Kotlin + Jetpack Compose, ARM64 Termux build, NO PC/GitHub/NDK).
Keep ZERO `IntrinsicSize` over `SubcomposeLayout`, ZERO main-thread I/O, and 60 FPS performance.

---

## 1. AUTOMATIC FULL-DEVICE FONT AUTO-SCANNER (`FontManager.kt`)
Make `MY FONTS` automatically discover and load EVERY font file anywhere on the phone's storage WITHOUT requiring the user to tap import or install:
1. **Recursive Internal Storage Scan on `Dispatchers.IO`:**
   - Walk `/storage/emulated/0/` recursively (plus explicit checks for `/storage/emulated/0/Fonts`, `/storage/emulated/0/Download`, `/storage/emulated/0/Documents`, `/storage/emulated/0/pixellab`, `/storage/emulated/0/LumaLab`, `/storage/emulated/0/Telegram`, `/storage/emulated/0/WhatsApp`, `/storage/emulated/0/Android/media`).
   - **Smart Fast Exclusions:** Skip heavy/restricted system directories (`/storage/emulated/0/Android/data`, `/storage/emulated/0/Android/obb`, `.thumbnails`, `.cache`, `.Trash`, `.git`) and guard every `listFiles()` call with `try/catch (Throwable)` so scanning finishes rapidly without freezing or crashing.
   - **MediaStore Fallback:** If `MANAGE_EXTERNAL_STORAGE` is not granted yet, also query `MediaStore.Files` for matching font extensions AND display a compact `"Grant All Files Access to load all phone fonts"` banner inside `MY FONTS` (which opens `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`).
   - **Deduplication & Sorting:** Deduplicate identical fonts by `(lowercaseFilename, fileSizeBytes)` so copies don't clutter the list, and sort cleanly alphabetically (or newest-first option).
   - **Auto-Run Triggers:** Warm-start the scan automatically on `Dispatchers.IO` when LumaLab launches AND refresh incrementally in the background whenever the user opens `MY FONTS`. Persist a lightweight cache index (`my_fonts_index.json` in app filesDir) so subsequent opens of `MY FONTS` show all fonts instantaneously (`< 50ms`) while silently checking for newly downloaded fonts in the background!

---

## 2. ALL FONT FORMATS SUPPORT (`.ttf`, `.otf`, `.ttc`, `.otc`, `.woff`, `.woff2`)
Detect EVERY font file case-insensitively matching `.ttf`, `.otf`, `.ttc`, `.otc`, `.woff`, `.woff2`:
1. **Native Android Formats (`.ttf`, `.otf`, `.ttc`, `.otc`):**
   - Load directly using `Typeface.createFromFile(file)` (and `Typeface.Builder(file).setTtcIndex(0).build()` on API 26+ for `.ttc`/`.otc` font collections).
2. **Pure-Kotlin `.woff` (WOFF 1.0) Automatic Converter:**
   - Implement a lightweight pure-Kotlin WOFF 1.0 -> SFNT (`.ttf`/`.otf`) unpacker using standard `java.util.zip.Inflater` (parses the 44-byte WOFF header + 20-byte table directory entries, inflates compressed tables, writes standard SFNT header + padded tables with `origChecksum`) into `File(context.cacheDir, "decoded_fonts/${hash}.ttf")` so ANY `.woff` font on the phone renders natively on Canvas, Preview, and Export!
3. **`.woff2` & Corrupt Font Guard:**
   - Attempt native `Typeface.Builder(file).build()` inside `try/catch (Throwable)`; if Android cannot decode a `.woff2` or corrupt file natively, skip/flag it cleanly WITHOUT ever crashing or hanging `FontPickerDialog`!
4. **Keep Manual `+File` and `+Folder` Buttons Working Too:**
   - Keep `+File` (also supporting picking `.zip` font packs and auto-extracting fonts inside `/storage/emulated/0/LumaLab/fonts/`) and `+Folder` working alongside the automatic scanner, plus add a compact `↻` Rescan button next to the search bar.

---

## 3. ZERO-LAG 60 FPS `MY FONTS` UI & STATUS BAR OVERLAP FIX (`LumaDialogs.kt`)
1. **Fix Top Status Bar / Camera Punch-Hole Overlap (`FontPickerDialog`):**
   - Currently `"Font Dialog"` and the `"SHAMIL"` preview overlap the Android status bar clock and camera cutout!
   - Apply `Modifier.statusBarsPadding()` strictly to the `topBar` container of `FontPickerDialog` so `"Font Dialog"`, the `"SHAMIL"` teardrop preview, and the `FONTS | MY FONTS | RECENT` tabs sit cleanly BELOW the status bar and camera hole, while keeping `CANCEL | OK` cleanly pinned at the bottom above `navigationBarsPadding()`.
2. **Smooth 60 FPS Scrolling Even with 2,000+ Phone Fonts:**
   - Show the live count in the tab or header (e.g., `MY FONTS (342)`).
   - While the very first scan is running, show a sleek compact horizontal progress bar (`Scanning phone fonts... (128 found)`) that streams discovered fonts live into the `LazyColumn` instead of showing `"No custom fonts yet"`.
   - Load each row's `Typeface` asynchronously on `Dispatchers.IO` into a generous `LruCache<String, Typeface>(256)` so scrolling through hundreds/thousands of Malayalam, Arabic, and English fonts stays 100% 60 FPS with zero jank.
   - Show clean font name (without extension) rendered in its actual typeface, plus a subtle muted subtitle showing format badge & folder (e.g. `TTF • Download/Malayalam Fonts`).
   - Make `search...` filter smoothly by BOTH font name AND parent folder name.
   - Selecting any auto-loaded font applies it immediately to the `TextLayer` (or selected teardrop character span), saves its absolute path in `TextLayer.fontPath` / `Recent Fonts`, and renders crisply on Canvas, Vector PDF, SVG, and Image Export!

---

## 4. BUILD & DELIVER RELEASE APK
1. Preserve Termux `local.properties` (`sdk.dir=/data/data/com.termux/files/home/android-sdk`), `gradle.properties` (`android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2`, `org.gradle.daemon=false`, `org.gradle.jvmargs=-Xmx2560m -Dfile.encoding=UTF-8`), `arm64-v8a` filter, and `noCompress`.
2. Run `gradle assembleRelease --no-daemon`, fix every compile/lint error until `BUILD SUCCESSFUL`.
3. Copy `app/build/outputs/apk/release/app-release.apk` to `/storage/emulated/0/Download/LumaLab-AutoFonts-Release.apk` and verify with `ls -lh`.
