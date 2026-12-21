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
  <a href="#english">English</a> |
  <a href="#malayalam">മലയാളം</a> |
  <a href="#arabic">العربية</a>
</p>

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
> **Ready to install?** Jump straight to [**GitHub Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) to download `LumaLab-v1.0.0.apk` and verify it against `checksums.sha256`.

---

## Why LumaLab — Our Promise

Most mobile design apps lock pro-grade typography, vector paths, and layered exports behind subscriptions, cloud-only processing, or intrusive watermarks. **LumaLab** is built for creators who demand desktop-class precision directly on Android:

- **100% Offline-First Studio:** Multi-layer canvas rendering, OpenCV adjustments, ML Kit segmentation, SVG vectorization, and Tesseract OCR run locally on your device—no mandatory internet connection and zero forced cloud uploads.
- **Zero Watermarks & Zero Paywalls:** Export high-resolution `PNG`, `JPEG`, `WEBP`, `PDF` (including `DeviceCMYK`), `SVG`, `EPS`, `AI`, `PSD`, `PSB`, and `.plp` / `.lb` projects completely clean.
- **Script-Respectful Typography:** Purpose-built line breaking and shaping for **Malayalam**, **Arabic (RTL)**, **Indic**, and **Latin** scripts—no broken conjuncts or detached ligatures.

---

<a name="features"></a>
<a name="english"></a>
## 🇬🇧 English — Key Features

- **Multi-Format Project Browser:** Unified workspace browser supporting `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps`, and `.svg` files with format filter tabs and fast `RGB_565` thumbnail caching.
- **Shape & 3-State Bezier Pen Tool:** Parametric Shape Editor with independent fill/stroke opacity, hollow shapes, gradients, blur/glow, and an interactive Bezier Pen Tool featuring a **3-state node cycle** (**Sharp Corner → Smooth Symmetric Curve → Independent/Broken Corner**) via Convert Point tap or Direct Select double-tap.
- **Typography & Magazine Text Wrap:** Custom font library (`★` Favorites, `MY FONTS`, `RECENT`), Indic/Malayalam grapheme-cluster-safe and RTL Arabic-safe line breaking, curved text, 3D extrusion, and live object-aware Magazine Text Wrap around images and shapes.
- **Hybrid Alpha PNG Hit-Testing:** Pixel/alpha-aware touch selection paired with tight local bounding boxes so tapping transparent regions passes seamlessly through to underlying layers.
- **Offline AI & Computer Vision:** On-device background removal (ML Kit Selfie Segmentation & OpenCV `4.10.0`) with OOM safeguards, raster-to-SVG path vectorization, Tesseract OCR (`tessdata`), and off-main-thread file/image I/O.

---

<a name="malayalam"></a>
## 🇮🇳 മലയാളം — പ്രധാന പ്രത്യേകതകൾ

- **മൾട്ടി-ഫോർമാറ്റ് പ്രോജക്റ്റ് ബ്രൗസർ:** `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps`, `.svg` ഫയലുകൾ ഒറ്റ സ്ഥലത്ത് തുറക്കാനും നിയന്ത്രിക്കാനുമുള്ള സൗകര്യം, ഫോർമാറ്റ് ടാബുകൾ, വേഗതയേറിയ `RGB_565` തമ്പ്‌നെയിൽ ക്യാഷിംഗ്.
- **ഷേപ്പ് & 3-സ്റ്റേറ്റ് ബെസിയർ പെൻ ടൂൾ:** ഫിൽ/സ്ട്രോക്ക് ഒപ്പാസിറ്റി, ഹോളോ ഷേപ്പുകൾ, ഗ്രേഡിയന്റ്, ഗ്ലോ/ബ്ലർ എന്നിവയോടെയുള്ള ഷേപ്പ് എഡിറ്ററും, ഡബിൾ-ടാപ്പ് വഴി മാറ്റാവുന്ന **3-സ്റ്റേറ്റ് ബെസിയർ പെൻ ടൂളും** (**Sharp Corner → Smooth Curve → Independent/Broken Corner**).
- **ടൈപ്പോഗ്രഫിയും മാഗസിൻ ടെക്സ്റ്റ് വാപ്പും:** സ്വന്തം ഫോണ്ട് ലൈബ്രറി (`★` Favorites, `MY FONTS`, `RECENT`), മലയാളം കൂട്ടക്ഷരങ്ങളും ചിഹ്നങ്ങളും മുറിയാതെ വരികൾ ക്രമീകരിക്കുന്ന **Magazine Text Wrap**, കർവ്ഡ് ടെക്സ്റ്റ്, 3D ഇഫക്റ്റുകൾ.
- **ഹൈബ്രിഡ് ആൽഫ PNG ഹിറ്റ്-ടെസ്റ്റിംഗ്:** സുതാര്യമായ (Transparent) PNG ഭാഗങ്ങളിൽ തൊട്ടാൽ അത് ഒഴിവാക്കി അടിയിലുള്ള ടെക്സ്റ്റോ ലെയറോ കൃത്യമായി സെലക്ട് ആകുന്ന പിക്സൽ-അവയർ ടച്ച് സിസ്റ്റം.
- **ഓഫ്‌ലൈൻ AI & കമ്പ്യൂട്ടർ വിഷൻ:** മെമ്മറി സുരക്ഷയുള്ള ഓഫ്‌ലൈൻ ബാക്ക്ഗ്രൗണ്ട് റിമൂവൽ (OpenCV `4.10.0` & ML Kit), റാസ്റ്റർ-ടു-SVG വെക്ടറൈസേഷൻ, Tesseract OCR (`tessdata`), വാട്ടർമാർക്കുകളില്ലാത്ത എക്സ്പോർട്ട്.

---

<a name="arabic"></a>
<div dir="rtl">

## 🇸🇦 العربية — الميزات الرئيسية

- **متصفح مشاريع متعدد الصيغ:** متصفح موحد يدعم ملفات `.lb` و `.plp` و `.psd` و `.psb` و `.ai` و `.eps` و `.svg` مع تبويبات تصنيف وتخزين مؤقت سريع للصور المصغرة (`RGB_565`).
- **محرر الأشكال وأداة القلم ثلاثية الأوضاع (3-State Bezier Pen):** تحكم مستقل بشفافية التعبئة والحدود، تدرجات لونية، تأثيرات الإضاءة، وأداة قلم بيزييه تدعم **3 أوضاع لنقاط التحكم** (**زاوية حادة ← منحنى ناعم متماثل ← تحكم مستقل**) عبر النقر المزدوج أو أداة التحويل.
- **الخطوط والتفاف النص الاحترافي (Magazine Text Wrap):** مكتبة خطوط متكاملة (`★` المفضلة، `MY FONTS`، `RECENT`) مع التفاف ذكي للنص حول الصور والأشكال ودعم آمن بالكامل لاتجاه RTL في اللغة العربية وتشكيل الحروف والخطوط المالايالامية.
- **تحديد ذكي لصور PNG عبر الشفافية:** نظام لمس يعتمد على قناة Alpha مع حدود محلية دقيقة بحيث يمر اللمس عبر الأجزاء الشفافة نحو الطبقات الموجودة بالأسفل.
- **معالجة ذكية دون إنترنت:** إزالة الخلفية محلياً (OpenCV `4.10.0` و ML Kit) مع حماية الذاكرة، تحويل الصور إلى مسارات SVG، والتعرف الضوئي على النصوص (Tesseract OCR) وتصدير نظيف بدون أي علامات مائية.

</div>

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

1. Open the [**Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) section on GitHub.
2. Download **`LumaLab-v1.0.0.apk`** (and optionally `checksums.sha256` to verify integrity).
3. Verify the checksum (optional):
   ```bash
   sha256sum -c checksums.sha256
   ```
4. Install `LumaLab-v1.0.0.apk` on your Android (`arm64-v8a`) device.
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
| **Total Debug APK / Installed** | Packaged `LumaLab-v1.0.0.apk` / Extracted on-device footprint | **~128 MB APK / ~170 MB installed** |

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
