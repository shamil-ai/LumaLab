<p align="center">
  <b>Language / ഭാഷ / भाषा / اللغة / زبان:</b>
  <a href="./README.md"><b>🇬🇧 English</b></a> •
  <a href="./README.ml.md"><b>🇮🇳 മലയാളം</b></a> •
  <a href="./README.hi.md"><b>🇮🇳 हिन्दी</b></a> •
  <a href="./README.ar.md"><b>🇸🇦 العربية</b></a> •
  <a href="./README.ur.md"><b>🌐 اردو</b></a>
</p>

<!-- LUMALAB_UPDATED_START -->
> **Last Updated:** `21 Dec 2026, 04:05 PM IST` | **Version:** `v1.0.1` | **APK Size:** `128.5 MB` | **SHA-256:** `300369932eae…`
<!-- LUMALAB_UPDATED_END -->

<div align="center">

<img src="docs/assets/lumalab-logo.png" alt="LumaLab Logo" width="120" height="120" />

# LumaLab

**Mobile-First, Offline-Capable Graphic Design, Typography & Vector Studio for Android**

[![Latest Release](https://img.shields.io/github/v/release/shamil-ai/LumaLab?style=for-the-badge&color=2680EB)](https://github.com/shamil-ai/LumaLab/releases/latest)
[![License: MIT](https://img.shields.io/github/license/shamil-ai/LumaLab?style=for-the-badge&color=38BDF8)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![GitHub Downloads](https://img.shields.io/github/downloads/shamil-ai/LumaLab/total?style=for-the-badge&color=0EA5E9)](https://github.com/shamil-ai/LumaLab/releases)

<p>
  <a href="#features">Features</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#requirements">Requirements</a> ·
  <a href="#download">Download</a> ·
  <a href="#build">Build</a>
</p>

</div>

> [!TIP]
> **Ready to install?** Jump straight to [**GitHub Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) to download `LumaLab-v1.0.1.apk` and verify it against `checksums.sha256`.

---

## Why LumaLab — Our Promise

Most mobile design apps lock pro-grade typography, vector paths, and layered exports behind subscriptions, cloud-only processing, or intrusive watermarks. **LumaLab** is built for creators who demand desktop-class precision directly on Android:

- **100% Offline-First Studio:** Multi-layer canvas rendering, OpenCV adjustments, ML Kit segmentation, SVG vectorization, and Tesseract OCR run locally on your device—no mandatory internet connection and zero forced cloud uploads.
- **Zero Watermarks & Zero Paywalls:** Export high-resolution `PNG`, `JPEG`, `WEBP`, `PDF` (including `DeviceCMYK`), `SVG`, `EPS`, `AI`, `PSD`, `PSB`, and `.plp` / `.lb` projects completely clean.
- **Script-Respectful Typography:** Purpose-built line breaking and shaping for **Malayalam**, **Arabic (RTL)**, **Indic**, and **Latin** scripts—no broken conjuncts or detached ligatures.

---

<a name="features"></a>
## Key Features

- **Multi-Format Project Browser:** Unified workspace browser supporting `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps`, and `.svg` files with format filter tabs and fast `RGB_565` thumbnail caching.
- **Shape & 3-State Bezier Pen Tool:** Parametric Shape Editor with independent fill/stroke opacity, hollow shapes, gradients, blur/glow, and an interactive Bezier Pen Tool featuring a **3-state node cycle** (**Sharp Corner → Smooth Symmetric Curve → Independent/Broken Corner**) via Convert Point tap or Direct Select double-tap.
- **Typography & Magazine Text Wrap:** Custom font library (`★` Favorites, `MY FONTS`, `RECENT`), Indic/Malayalam grapheme-cluster-safe and RTL Arabic-safe line breaking, curved text, 3D extrusion, and live object-aware Magazine Text Wrap around images and shapes.
- **Hybrid Alpha PNG Hit-Testing:** Pixel/alpha-aware touch selection paired with tight local bounding boxes so tapping transparent regions passes seamlessly through to underlying layers.
- **Offline AI & Computer Vision:** On-device background removal (ML Kit Selfie Segmentation & OpenCV `4.10.0`) with OOM safeguards, raster-to-SVG path vectorization, Tesseract OCR (`tessdata`), and off-main-thread file/image I/O.

---

<a name="screenshots"></a>
## Screenshots

> Drop screenshots into [`docs/screenshots/`](docs/screenshots/README.md) (`home.png`, `canvas_editor.png`, `pen_tool.png`, `text_wrap.png`) to populate the live gallery below.

<p align="center">
  <table>
    <tr>
      <td align="center" width="25%">
        <img src="docs/screenshots/home.png" alt="Project Browser" width="200" /><br />
        <sub><b>Project Browser</b><br />(.lb / .plp / .psd / .ai / .svg)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/canvas_editor.png" alt="Canvas Workspace" width="200" /><br />
        <sub><b>Canvas Workspace</b><br />(Layers &amp; Tool Editors)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/pen_tool.png" alt="3-State Bezier Pen" width="200" /><br />
        <sub><b>Bezier Pen Tool</b><br />(Sharp / Smooth / Independent)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/text_wrap.png" alt="Magazine Text Wrap" width="200" /><br />
        <sub><b>Magazine Text Wrap</b><br />(Malayalam &amp; Arabic Safe)</sub>
      </td>
    </tr>
  </table>
</p>

---

<a name="architecture"></a>
## Architecture

LumaLab follows a clean reactive MVVM + engine separation designed to keep UI interactions at 60+ FPS while heavy rendering, parsing, and computer-vision workloads execute off the main thread:

```mermaid
flowchart TD
    UI["Jetpack Compose UI (CanvasWorkspace, ToolEditors)"] --> VM["ViewModel / State (LumaViewModel, ProjectState)"]
    VM --> Engines["Engines (CanvasRenderer, Importers, OpenCV/ML Kit, Tesseract OCR, FontManager)"]
    Engines --> Storage["Local Storage (.lb / .plp / .psd / .svg)"]
```

- **UI Layer (`ui/canvas`, `ui/components`):** Jetpack Compose Material 3 workspace (`CanvasWorkspace`, `TopGlassBar`, `BottomGlassDock`, `ToolEditors`, `LayerDrawer`).
- **State Layer (`state/LumaViewModel.kt`, `model/LumaModels.kt`):** Immutable `ProjectState` snapshots, multi-page artboards, undo/redo history stacks, and coroutine-backed background tasks.
- **Engine Layer (`engine/`):** `CanvasRenderer`, `ExportManager`, `PsdAiImporter`, `SvgEpsImporter`, `SvgExporter`, `ProjectSerializer`, `OpenCvEraseEngine`, `VectorizeEngine`, `CmykPdfWriter`, `FontManager`, and Tesseract OCR.

---

<a name="requirements"></a>
## Requirements

| Requirement | Specification |
| --- | --- |
| **Minimum Android** | Android 8.0 Oreo (`minSdk 26`) |
| **Target Android** | Android 15 (`targetSdk 35`) |
| **CPU Architecture** | `arm64-v8a` (64-bit ARM) |
| **RAM** | 4 GB minimum (6 GB+ recommended for multi-layer 4K / `.psd` / `.psb` editing) |
| **Free Storage** | ~150 MB for installation + workspace cache & custom fonts |

---

<a name="download"></a>
## Getting Started & Download

<p align="center">
  <a href="https://github.com/shamil-ai/LumaLab/releases/download/v1.0.1/LumaLab-v1.0.1.apk">
    <img src="https://img.shields.io/badge/Download-LumaLab%20v1.0.1%20APK%20(128%20MB)-2563EB?style=for-the-badge&logo=android&logoColor=white" alt="Download LumaLab APK" />
  </a>
</p>

### 📦 Release Assets (`v1.0.1`)

| Asset | Size | Direct Download |
| :--- | :---: | :--- |
| 📱 **`LumaLab-v1.0.1.apk`** (`arm64-v8a`) | 128 MB | [⬇️ Download APK](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.1/LumaLab-v1.0.1.apk) |
| 🔐 **`checksums.sha256`** | 85 B | [⬇️ Download Checksum](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.1/checksums.sha256) |
| 🗜️ **`Source code (zip)`** | — | [⬇️ Download ZIP](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.1.zip) |
| 🗜️ **`Source code (tar.gz)`** | — | [⬇️ Download TAR.GZ](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.1.tar.gz) |



1. Open the [**Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) section on GitHub.
2. Download **`LumaLab-v1.0.1.apk`** (and optionally `checksums.sha256` to verify integrity).
3. Verify the checksum (optional):
   ```bash
   sha256sum -c checksums.sha256
   ```
4. Install `LumaLab-v1.0.1.apk` on your Android (`arm64-v8a`) device.
5. *(Optional)* Grant **All Files Access** inside the app when prompted to browse existing `.plp`, `.psd`, `.ai`, `.svg` projects and custom fonts under `LumaLab/`.

---

## What's Included & Size Estimates

| Component | Contents | Estimated Size |
| --- | --- | --- |
| **Core App & Native Engines** | Kotlin/Compose UI, OpenCV `4.10.0`, ML Kit Segmentation, `androidsvg`, `tesseract4android` | ~38 MB |
| **Typography & Calligraphic Packs** | Pre-segmented lossless RGBA PNG lettering & bundled font families | ~27 MB |
| **Offline OCR (`tessdata`)** | Trained language data for offline text recognition | ~11 MB |
| **3D, Stickers & Pro Overlays** | 2048px frames, dividers, flares, halftones, light leaks, 3D materials, text styles & thumbnails | ~30 MB |
| **Studio Backgrounds & Presets** | Lossless dithered studio backdrops & starter `.lb` templates | ~5 MB |
| **Total Debug APK / Installed** | Packaged `LumaLab-v1.0.1.apk` / Extracted on-device footprint | **~128 MB APK / ~170 MB installed** |

---

<a name="build"></a>
## Building from Source

LumaLab builds cleanly on both **Termux (on-device Android)** and **Desktop Android Studio**:

```bash
git clone https://github.com/shamil-ai/LumaLab.git
cd LumaLab
gradle assembleDebug
```

The compiled debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

See [`CONTRIBUTING.md`](CONTRIBUTING.md) for SDK setup, asset-preparation scripts, and PR guidelines.

---

<div align="center">

**LumaLab** is open-source software licensed under the [MIT License](LICENSE).  
Built by [**shamil-ai**](https://github.com/shamil-ai)

</div>
