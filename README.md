<p align="center">
  <b>Language / ഭാഷ / भाषा / اللغة / زبان:</b>
  <a href="./README.md"><b>🇬🇧 English</b></a> •
  <a href="./README.ml.md"><b>🇮🇳 മലയാളം</b></a> •
  <a href="./README.hi.md"><b>🇮🇳 हिन्दी</b></a> •
  <a href="./README.ar.md"><b>🇸🇦 العربية</b></a> •
  <a href="./README.ur.md"><b>🌐 اردو</b></a>
</p>

<!-- LUMALAB_UPDATED_START -->
> **Last Updated:** `26 Dec 2026, 09:15 PM IST` | **Version:** `v1.0.27` | **APK Size:** `79.0 MB` | **SHA-256:** `pending…`
<!-- LUMALAB_UPDATED_END -->

<div align="center">

<img src="docs/assets/lumalab-logo.png" alt="LumaLab Logo" width="120" height="120" />

# LumaLab

**Mobile-First, Offline-Capable Graphic Design, Typography & Vector Studio for Android**

[![Latest Release](https://img.shields.io/github/v/release/shamil-ai/LumaLab?style=for-the-badge&color=262626)](https://github.com/shamil-ai/LumaLab/releases/latest)
[![License: Proprietary](https://img.shields.io/badge/License-Proprietary%20(All%20Rights%20Reserved)-262626?style=for-the-badge)](LICENSE)
[![Assets: Protected](https://img.shields.io/badge/Stickers%20%26%20Assets-Protected-404040?style=for-the-badge)](ASSETS_LICENSE.md)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-262626?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)

<p>
  <a href="#features">Features</a> ·
  <a href="#license-policy">License &amp; Stickers Policy</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#requirements">Requirements</a> ·
  <a href="#download">Download</a>
</p>

</div>

> [!TIP]
> **Ready to install?** Jump straight to [**GitHub Releases → Latest**](https://github.com/shamil-ai/LumaLab/releases/latest) to download the official `LumaLab` APK and verify it against `checksums.sha256`.

---

<a name="license-policy"></a>
## License, Stickers & Usage Policy

LumaLab is **free for anyone to download and use** via the official compiled Android APK, while its source code, branding, and bundled stickers are strictly protected:

- ✅ **Free to download & use the official app** for personal or commercial graphic design, poster making, and artwork exports.
- ❌ **No rebuilding, cloning, or redistributing the app** (unofficial APKs, rebrands, forks-for-distribution, or mirrors are prohibited without written permission).
- ❌ **Bundled stickers & assets are restricted** and may **NOT** be extracted, copied, hosted, or reused outside the official LumaLab app.

See [**LICENSE**](LICENSE) and [**ASSETS_LICENSE.md**](ASSETS_LICENSE.md) for full proprietary terms and third-party open-source attributions.

---

## Why LumaLab

- **100% Offline-First Studio:** Multi-layer canvas rendering, OpenCV adjustments, ML Kit subject segmentation, SVG/EPS/AI cubic-Bezier vectorization, 3D Metallic/Glass material shaders, and Tesseract OCR run locally on-device with zero forced cloud uploads.
- **Zero Watermarks & Zero Subscriptions:** Every tool, font workflow, AI integration (BYO Free/Paid API key or optional offline local weights), and high-resolution export (`PNG`, `JPEG`, `WEBP`, `PDF` RGB/`DeviceCMYK`, `TIFF`, `SVG`, `EPS`, `AI`, `PSD`, `PSB`, `.llp`/`.plp`) is 100% free inside the official app.
- **Script-Respectful Typography:** Purpose-built line breaking, partial multi-font spans, and shaping for **Malayalam**, **Arabic (RTL)**, **Hindi/Indic**, and **Latin** scripts.

---

<a name="features"></a>
## Key Features & Latest Fixes

- **Strict Button-Gated Zoom Mode (`🔍`) & `100%` Floor:** Pinch-to-zoom and canvas panning activate **only** when the top toolbar `🔍` Zoom button is toggled ON (preventing accidental zooming during layer editing), strictly clamped to `100%–800%` with zero floating banners covering the canvas; toggling `🔍` OFF preserves your zoomed-in detail view, and tapping the zoom pill resets to `100%`.
- **Single-Word Text Side-Pill Wrapping (`GRAND` / `OPENING`):** Dragging left or right text selection side-pills narrows any text layer smoothly down to single-character width with real-time wrapping and 1-step Undo on release.
- **Exact Per-Model AI Studio (`Free` & `Paid` Tabs):** Grouped per-model picker across `Auto Chain`, `Local Offline` (`Gemma 4 E2B/E4B`, `SD 1.5`), `Google Gemini`, `Groq`, `OpenRouter (:free)`, `Mistral`, `Hugging Face`, `Pollinations`, `OpenAI`, `Anthropic Claude`, `xAI Grok`, and `DeepSeek`. Selecting a specific model executes **that exact provider and model ID** with zero silent fallback and displays a live `Executed by: <model>` badge on every response card.
- **Quality-First BG Remove & Smart Patch Erase:** `BestQualityEngineSelector` ranks Cloud BG API, ML Kit + GrabCut HD, Logo Cutout HD, and GrabCut Guided with anti-halo matte cleanup; Spot/Object Erase uses ROI-cropped multi-scale OpenCV NS/Telea + Exemplar Patch SSD texture synthesis.
- **All-RAM Stability (`3GB` to `12GB+`):** Live `totalMem` + `availMem` memory budgeting (`DeviceTierManager`) auto-tunes tile sizes (`192px`/`256px`/`384px`/`512px`), worker threads, and `onTrimMemory` cache cleanup.
- **Complete Vector, Typography & Print Suite:** Multi-page projects, Layer Drawer folders & batch alignment, clickable PDF hyperlinks, 3-state Bezier Pen, Dual `In/Out` magazine text wrap, Universal Document Importer (`.llp`, `.plp`, `.psd`, `.psb`, `.ai`, `.svg`, `.eps`, `.pdf`), 71 procedural 3D materials, and smart `.lpatch` delta updates.

---

<a name="architecture"></a>
## Architecture

```mermaid
flowchart TD
    UI["Jetpack Compose UI (CanvasWorkspace, BottomGlassDock, AiStudioDialog)"] --> VM["ViewModel / State (LumaViewModel, ProjectState)"]
    VM --> Engines["Engines (CanvasRenderer, BestQualityEngineSelector, AiRouter, Importers, OpenCV/ML Kit)"]
    Engines --> Storage["Local Storage (.llp / .plp / .psd / .svg)"]
```

---

<a name="requirements"></a>
## Requirements

| Requirement | Specification |
| --- | --- |
| **Minimum Android** | Android 8.0 Oreo (`minSdk 26`) |
| **Target Android** | Android 15 (`targetSdk 35`) |
| **CPU Architecture** | `arm64-v8a` / `armeabi-v7a` |
| **RAM** | 3 GB+ supported via adaptive `DeviceTierManager` (6 GB+ recommended for multi-layer 4K/8K) |

---

<a name="download"></a>
## Download Official APK

<p align="center">
  <a href="https://github.com/shamil-ai/LumaLab/releases/latest">
    <img src="https://img.shields.io/badge/Download-Official%20LumaLab%20APK-262626?style=for-the-badge&logo=android&logoColor=white" alt="Download LumaLab APK" />
  </a>
</p>

1. Open [**GitHub Releases → Latest**](https://github.com/shamil-ai/LumaLab/releases/latest).
2. Download the latest `LumaLab-v*.apk` and optionally verify against `checksums.sha256`.
3. Existing installs update automatically in-app via `UpdateDialog.kt` using `LPD1` Smart Delta `.lpatch` updates (with full-APK fallback).

> **Support:** **+91 6238986403** • [WhatsApp](https://wa.me/916238986403) • [Telegram](https://t.me/+916238986403)

---

<div align="center">

**LumaLab** — Proprietary Software (**All Rights Reserved**). See [LICENSE](LICENSE) and [ASSETS_LICENSE.md](ASSETS_LICENSE.md).  
Built by [**shamil-ai**](https://github.com/shamil-ai)

</div>
