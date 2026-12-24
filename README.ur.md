<p align="center">
  <b>Language / ഭാഷ / भाषा / اللغة / زبان:</b>
  <a href="./README.md"><b>🇬🇧 English</b></a> •
  <a href="./README.ml.md"><b>🇮🇳 മലയാളം</b></a> •
  <a href="./README.hi.md"><b>🇮🇳 हिन्दी</b></a> •
  <a href="./README.ar.md"><b>🇸🇦 العربية</b></a> •
  <a href="./README.ur.md"><b>🌐 اردو</b></a>
</p>

<div align="center">

<img src="docs/assets/lumalab-logo.png" alt="LumaLab لوگو" width="120" height="120" />

# LumaLab

**اینڈرائیڈ کے لیے موبائل فرسٹ، آف لائن گرافک ڈیزائن، ٹائپوگرافی اور ویکٹر اسٹوڈیو**

[![Latest Release](https://img.shields.io/github/v/release/shamil-ai/LumaLab?style=for-the-badge&color=262626)](https://github.com/shamil-ai/LumaLab/releases/latest)
[![License: MIT](https://img.shields.io/github/license/shamil-ai/LumaLab?style=for-the-badge&color=404040)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-262626?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![GitHub Downloads](https://img.shields.io/github/downloads/shamil-ai/LumaLab/total?style=for-the-badge&color=404040)](https://github.com/shamil-ai/LumaLab/releases)

<p>
  <a href="#features">خصوصیات</a> ·
  <a href="#screenshots">اسکرین شاٹس</a> ·
  <a href="#architecture">تکنیکی ساخت</a> ·
  <a href="#requirements">ضروریات</a> ·
  <a href="#download">ڈاؤن لوڈ</a> ·
  <a href="#build">سورس سے بلڈ</a>
</p>

</div>

> [!TIP]
> **انسٹال کرنے کے لیے تیار ہیں؟** `LumaLab-v1.0.13.apk` ڈاؤن لوڈ کرنے اور `checksums.sha256` سے تصدیق کرنے کے لیے براہِ راست [**GitHub Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) پر جائیں۔

---

<div dir="rtl">

## LumaLab ہی کیوں — ہمارا وعدہ

زیادہ تر موبائل ڈیزائن ایپس پروفیشنل ٹائپوگرافی، ویکٹر پاتھس اور لیئرڈ ایکسپورٹ کو سبسکرپشنز، صرف کلاؤڈ پروسیسنگ یا پریشان کن واٹر مارکس کے پیچھے بند کر دیتی ہیں۔ **LumaLab** ان تخلیق کاروں کے لیے بنایا گیا ہے جو براہِ راست اینڈرائیڈ پر ڈیسک ٹاپ جیسی درستگی چاہتے ہیں:

- **100% آف لائن فرسٹ اسٹوڈیو:** ملٹی لیئر کینواس رینڈرنگ، OpenCV ایڈجسٹمنٹس، ML Kit سیگمینٹیشن، SVG ویکٹرائزیشن اور Tesseract OCR سب کچھ آپ کے اپنے ڈیوائس پر مقامی طور پر چلتا ہے—نہ لازمی انٹرنیٹ کی ضرورت اور نہ ہی زبردستی کلاؤڈ اپ لوڈ۔
- **بغیر واٹر مارک اور بغیر پے وال:** ہائی ریزولیوشن `PNG`، `JPEG`، `WEBP`، `PDF` (بشمول `DeviceCMYK`)، `SVG`، `EPS`، `AI`، `PSD`، `PSB` اور `.plp` / `.lb` پروجیکٹس کو بالکل صاف ایکسپورٹ کریں۔
- **رسم الخط کا احترام کرنے والی ٹائپوگرافی:** **ملیالم**، **عربی/اردو (RTL)**، **انڈک** اور **لاطینی** رسم الخط کے لیے خاص طور پر تیار کردہ لائن بریکنگ اور شیپنگ—نہ ٹوٹے ہوئے حروف اور نہ بکھری ہوئی علامات۔

---

<a name="features"></a>
## اہم خصوصیات

- **v1.0.13 اسموھنس اور بگ فکس اپ ڈیٹ:** بغیر فلیش `#000000` لانچ اسپلیش (`42%` کمپیکٹ انٹرو + ویڈیو کے بعد ہی ریکوری ڈائیلاگ)، `100%–1600%` لاکڈ کم از کم زوم، واضح `#FFFFFF` `Zoom Mode` بٹن اور ہر وقت 2-فنگر پنچ زوم، نان بلاکنگ 2-اسٹیج 3D میٹریل پائپ لائن، اور 1,200+ پروجیکٹس کے لیے 60fps `My Projects` لسٹ۔
- **v1.0.12 پروڈکشن ریلیز:** سینٹرڈ `#000000` لانچ انٹرو ویڈیو (`1.42x` پورٹریٹ اسکیل بوسٹ)، مکمل طور پر نیا Eraser اسٹوڈیو (`Smart Edge Lock`، `Logo / Solid BG` | `Auto Subject`، 8 واضح مونوکروم آئیکنز)، Agentic `+ AI` (`gemini-4-hydrogen` اور `gemini-nano-banana-3` + 16 ڈائریکٹ ٹولز و `Undo AI Edit`)، اور `25%–1600%` الٹرا شارپ زوم۔
- **v1.0.11 یونیورسل آل ڈیوائس انجن:** بغیر اسٹال `DeviceTierManager` اور مکمل `onTrimMemory`، `25%–1600%` ویکٹر-شارپ زوم، `120ms` viewport-tiled 3D/Emboss اور EXIF-درست `BitmapRegionDecoder`، زیرو-ریکمپوزیشن زوم، `44dp–48dp` ٹچ ٹارگٹس اور ڈسپلے کٹ آؤٹ سیف ایریا سپورٹ۔
- **v1.0.10 اپ ڈیٹ:** مکمل طور پر نیا Eraser اسٹوڈیو (`Smart Edge Lock`، `Logo / Solid BG` | `Auto Subject`، `Dark -> Light -> Red Mask`، 8 واضح مونوکروم آئیکنز)؛ `gemini-4-hydrogen` اور `gemini-nano-banana-3` کے ساتھ Agentic `+ AI` (16 ڈائریکٹ کینواس ٹولز + `Undo AI Edit`)؛ اور ہر ڈیوائس پر 25%–1600% الٹرا شارپ زوم و 60–120fps کے لیے `DeviceTierManager`.
- **v1.0.9 اپ ڈیٹ:** میوٹڈ `#000000` لانچ انٹرو ویڈیو اسپلیش (`logo_animation.mp4`)، لنکڈ شیپ ٹیکسٹ فریمز (`text frame` + `1→2→3` + `In / Out`)، `Text on Path` ری سائز فکس، 3D میٹریل ڈریگ اور ہائی-DPI کینواس کوالٹی، اور ماک اپ و ویڈیو/MP4 آپشنز ہٹائے گئے۔
- **یونیفائیڈ v1.0.7 اپ ڈیٹ اور 60fps اسموھنس:** تمام 713 اصل ملیالم ٹائپوگرافی اثاثے اور سینٹرڈ آئیکنز بحال، `My` ٹیب میں ملٹی سلیکٹ PNG/SVG امپورٹ، منیمل باٹم ٹول بار (`Auto Remove BG` ایریزر ڈراؤر میں، `Clip Mask` لیئر ڈراؤر میں، اور `4K Upscale` براہِ راست **+ AI** کمانڈ سے) اور 60fps ڈائریکٹ GPU فاسٹ پاتھ۔
- **الٹیمیٹ پرو اپ گریڈ (`v1.0.6`):** پوسٹر بیک گراؤنڈ لائبریری اور صاف BG ایکسٹریکٹر، تمام بصری لیئرز پر یونیورسل فلٹرز، 4K ٹائلڈ اپ اسکیلر، آف لائن 1-ٹیپ BG ریموور، ویکٹر QR و UPI جنریٹر، برانڈ کٹ، کلر پیلیٹ ایکسٹریکٹر، ٹیکسٹ-ٹو-پاتھ و کرو ٹیکسٹ پری سیٹس، بلک CSV PDF جنریٹر، سمارٹ PDF سائز ٹارگٹس + 3mm پرنٹ بلیڈ، آٹو سیو کریش ریکوری، میجک ری سائز، ٹیمپلیٹ اسٹور۔

- **لیئر فولڈر باکس، Play Store اسمارٹ اپڈیٹر، PDF لنکس اور 60fps انجن (`v1.0.4`):** `Select (N)` بار میں **Folder** بٹن (`Create New Folder` / `Add to Folder`)، واضح نیلے چیک باکسز، حقیقی گروپ تھمب نیلز اور `▸`/`▾` فولڈر ایکسپینڈ، تمام لیئرز پر کلک ایبل `link` ٹول اور حقیقی PDF `/Link` ایکسپورٹ، لیئر تبدیل کرنے پر Persistent Active Tool، `Update Now (size)` / `Later` ڈائیلاگ اور براہِ راست WhatsApp سپورٹ (`+91 6238986403`)۔
- **ملٹی فارمیٹ پروجیکٹ براؤزر:** فارمیٹ فلٹر ٹیبز اور تیز رفتار `RGB_565` تھمب نیل کیشنگ کے ساتھ `.lb`، `.plp`، `.psd`، `.psb`، `.ai`، `.eps` اور `.svg` فائلوں کو سپورٹ کرنے والا یکجا ورک اسپیس براؤزر۔
- **شیپ ایڈیٹر اور 3 اسٹیٹ بیزیئر پین ٹول:** آزاد فل/اسٹروک اوپیسٹی، کھوکھلی شکلیں (hollow shapes)، گریڈیئنٹس، بلر/گلو والا پیرامیٹرک شیپ ایڈیٹر، اور ایک انٹرایکٹو بیزیئر پین ٹول جو Convert Point ٹیپ یا Direct Select ڈبل ٹیپ کے ذریعے **3 اسٹیٹ نوڈ سائیکل** (**شارپ کارنر ← ہموار متوازن کرو ← آزاد/بروکن کارنر**) فراہم کرتا ہے۔
- **ٹائپوگرافی اور میگزین ٹیکسٹ ریپ:** کسٹم فونٹ لائبریری (`★` فیورٹس، `MY FONTS`، `RECENT`)، انڈک/ملیالم گریفیم کلسٹر سیف اور RTL عربی/اردو سیف لائن بریکنگ، کروڈ ٹیکسٹ، 3D ایکسٹروژن اور تصاویر و اشکال کے گرد لائیو آبجیکٹ اویئر میگزین ٹیکسٹ ریپ۔
- **ہائبرڈ الفا PNG ہٹ ٹیسٹنگ:** ٹائٹ لوکل باؤنڈنگ باکسز کے ساتھ پکسل/الفا اویئر ٹچ سلیکشن تاکہ شفاف حصوں پر ٹیپ کرنے سے ٹچ آسانی سے نیچے والی لیئرز تک منتقل ہو سکے۔
- **آف لائن AI اور کمپیوٹر ویژن:** OOM تحفظ کے ساتھ آن ڈیوائس بیک گراؤنڈ ریموول (ML Kit Selfie Segmentation اور OpenCV `4.10.0`)، راسٹر ٹو SVG پاتھ ویکٹرائزیشن، Tesseract OCR (`tessdata`) اور آف مین تھریڈ فائل/امیج I/O۔

---

<a name="screenshots"></a>
## اسکرین شاٹس

> نیچے لائیو گیلری دکھانے کے لیے [`docs/screenshots/`](docs/screenshots/README.md) میں اسکرین شاٹس (`home.png`، `canvas_editor.png`، `pen_tool.png`، `text_wrap.png`) شامل کریں۔

</div>

<p align="center">
  <table>
    <tr>
      <td align="center" width="25%">
        <img src="docs/screenshots/home.png" alt="پروجیکٹ براؤزر" width="200" /><br />
        <sub><b>پروجیکٹ براؤزر</b><br />(.lb / .plp / .psd / .ai / .svg)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/canvas_editor.png" alt="کینواس ورک اسپیس" width="200" /><br />
        <sub><b>کینواس ورک اسپیس</b><br />(لیئرز اور ٹول ایڈیٹرز)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/pen_tool.png" alt="3 اسٹیٹ بیزیئر پین" width="200" /><br />
        <sub><b>بیزیئر پین ٹول</b><br />(شارپ / ہموار / آزاد)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/text_wrap.png" alt="میگزین ٹیکسٹ ریپ" width="200" /><br />
        <sub><b>میگزین ٹیکسٹ ریپ</b><br />(ملیالم اور عربی/اردو محفوظ)</sub>
      </td>
    </tr>
  </table>
</p>

---

<div dir="rtl">

<a name="architecture"></a>
## تکنیکی ساخت (Architecture)

LumaLab ایک صاف ری ایکٹیو MVVM + انجن علیحدگی کے اصول پر کام کرتا ہے جسے UI تعاملات کو 60+ FPS پر برقرار رکھنے کے لیے ڈیزائن کیا گیا ہے جبکہ بھاری رینڈرنگ، پارسنگ اور کمپیوٹر ویژن کے کام مین تھریڈ سے باہر انجام پاتے ہیں:

</div>

```mermaid
flowchart TD
    UI["Jetpack Compose UI (CanvasWorkspace, ToolEditors)"] --> VM["ViewModel / State (LumaViewModel, ProjectState)"]
    VM --> Engines["Engines (CanvasRenderer, Importers, OpenCV/ML Kit, Tesseract OCR, FontManager)"]
    Engines --> Storage["Local Storage (.lb / .plp / .psd / .svg)"]
```

<div dir="rtl">

- **UI لیئر (`ui/canvas`, `ui/components`):** Jetpack Compose Material 3 ورک اسپیس (`CanvasWorkspace`، `TopGlassBar`، `BottomGlassDock`، `ToolEditors`، `LayerDrawer`)۔
- **اسٹیٹ لیئر (`state/LumaViewModel.kt`, `model/LumaModels.kt`):** ناقابلِ تغیر `ProjectState` اسنیپ شاٹس، ملٹی پیج آرٹ بورڈز، ان ڈو/ری ڈو ہسٹری اسٹیکس اور کوروٹین پر مبنی بیک گراؤنڈ ٹاسکس۔
- **انجن لیئر (`engine/`):** `CanvasRenderer`، `ExportManager`، `PsdAiImporter`، `SvgEpsImporter`، `SvgExporter`، `ProjectSerializer`، `OpenCvEraseEngine`، `VectorizeEngine`، `CmykPdfWriter`، `FontManager` اور Tesseract OCR۔

---

<a name="requirements"></a>
## ضروریات

| ضرورت | تفصیل |
| --- | --- |
| **کم از کم اینڈرائیڈ** | Android 8.0 Oreo (`minSdk 26`) |
| **ہدف اینڈرائیڈ** | Android 15 (`targetSdk 35`) |
| **CPU آرکیٹیکچر** | `arm64-v8a` (64-بٹ ARM) |
| **RAM** | کم از کم 4 GB (ملٹی لیئر 4K / `.psd` / `.psb` ایڈیٹنگ کے لیے 6 GB+ تجویز کردہ) |
| **خالی اسٹوریج** | انسٹالیشن + ورک اسپیس کیش اور کسٹم فونٹس کے لیے تقریباً ~150 MB |

---

<a name="download"></a>
## آغاز اور ڈاؤن لوڈ

<p align="center">
  <a href="https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/LumaLab-v1.0.12.apk">
    <img src="https://img.shields.io/badge/Download-LumaLab%20v1.0.12%20APK%20(~165%20MB)-262626?style=for-the-badge&logo=android&logoColor=white" alt="Download LumaLab APK" />
  </a>
</p>

### 📦 ریلیز اثاثے (`v1.0.12`)

| فائل | سائز | براہِ راست ڈاؤن لوڈ |
| :--- | :---: | :--- |
| 📱 **`LumaLab-v1.0.12.apk`** (`arm64-v8a` / `armeabi-v7a`) | ~165 MB | [⬇️ APK ڈاؤن لوڈ کریں](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/LumaLab-v1.0.12.apk) |
| ⚡ **`LumaLab-delta-*.lpatch`** (`LPD1`) | ~3–19 MB | [⬇️ Releases Assets](https://github.com/shamil-ai/LumaLab/releases/latest) |
| 🔐 **`checksums.sha256`** | 85 B | [⬇️ Checksum ڈاؤن لوڈ کریں](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/checksums.sha256) |
| 🗜️ **`Source code (zip)`** | — | [⬇️ ZIP ڈاؤن لوڈ کریں](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.12.zip) |
| 🗜️ **`Source code (tar.gz)`** | — | [⬇️ TAR.GZ ڈاؤن لوڈ کریں](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.12.tar.gz) |

> **مدد یا نئی اپ ڈیٹس کے لیے رابطہ کریں:** **+91 6238986403** ([WhatsApp](https://wa.me/916238986403) • [Telegram](https://t.me/+916238986403))

1. GitHub پر [**Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) سیکشن کھولیں۔
2. **`LumaLab-v1.0.12.apk`** ڈاؤن لوڈ کریں (اور فائل کی درستگی کی تصدیق کے لیے اختیاری طور پر `checksums.sha256` ڈاؤن لوڈ کریں)۔
3. چیک سم کی تصدیق کریں (اختیاری):

</div>

```bash
sha256sum -c checksums.sha256
```

<div dir="rtl">

4. اپنے اینڈرائیڈ (`arm64-v8a`) ڈیوائس پر `LumaLab-v1.0.12.apk` انسٹال کریں۔
5. *(اختیاری)* `LumaLab/` کے تحت موجودہ `.plp`، `.psd`، `.ai`، `.svg` پروجیکٹس اور کسٹم فونٹس براؤز کرنے کے لیے پوچھے جانے پر ایپ کے اندر **All Files Access** کی اجازت دیں۔

---

## شامل مواد اور سائز کے اندازے

| جزو | تفصیلات | اندازاً سائز |
| --- | --- | --- |
| **بنیادی ایپ اور مقامی انجن** | Kotlin/Compose UI، OpenCV `4.10.0`، ML Kit سیگمینٹیشن، `androidsvg`، `tesseract4android` | ~38 MB |
| **ٹائپوگرافی اور خطاطی پیک** | پری سیگمینٹڈ لاس لیس RGBA PNG خطاطی اور بنڈل فونٹ فیملیز | ~27 MB |
| **آف لائن OCR (`tessdata`)** | آف لائن ٹیکسٹ پہچان کے لیے تربیت یافتہ لسانی ڈیٹا | ~11 MB |
| **3D، اسٹیکرز اور پرو اوورلیز** | 2048px فریمز، ڈیوائیڈرز، فلیئرز، ہاف ٹونز، لائٹ لیکس، 3D میٹریلز، ٹیکسٹ اسٹائلز اور تھمب نیلز | ~30 MB |
| **اسٹوڈیو بیک گراؤنڈز اور پری سیٹس** | لاس لیس ڈتھرڈ اسٹوڈیو بیک ڈراپس اور اسٹارٹر `.lb` ٹیمپلیٹس | ~5 MB |
| **کل ڈیبگ APK / انسٹال شدہ** | پیکجڈ `LumaLab-v1.0.12.apk` / ڈیوائس پر انسٹال ہونے کے بعد حجم | **~165 MB APK / ~210 MB انسٹال شدہ** |

---

<a name="build"></a>
## سورس سے بلڈ کرنا

LumaLab **Termux (آن ڈیوائس اینڈرائیڈ)** اور **ڈیسک ٹاپ Android Studio** دونوں پر آسانی سے بلڈ ہوتا ہے:

</div>

```bash
git clone https://github.com/shamil-ai/LumaLab.git
cd LumaLab
gradle assembleDebug
```

<div dir="rtl">

کمپائل شدہ ڈیبگ APK اس مقام پر تیار ہوتا ہے:

</div>

```text
app/build/outputs/apk/debug/app-debug.apk
```

<div dir="rtl">

SDK سیٹ اپ، اثاثہ جاتی اسکرپٹس اور PR رہنما اصولوں کے لیے [`CONTRIBUTING.md`](CONTRIBUTING.md) دیکھیں۔

</div>

---

<div align="center">

**LumaLab** [MIT لائسنس](LICENSE) کے تحت اوپن سورس سافٹ ویئر ہے۔  
[**shamil-ai**](https://github.com/shamil-ai) کی تخلیق

</div>
