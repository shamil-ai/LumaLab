<p align="center">
  <b>Language / ഭാഷ / भाषा / اللغة / زبان:</b>
  <a href="./README.md"><b>🇬🇧 English</b></a> •
  <a href="./README.ml.md"><b>🇮🇳 മലയാളം</b></a> •
  <a href="./README.hi.md"><b>🇮🇳 हिन्दी</b></a> •
  <a href="./README.ar.md"><b>🇸🇦 العربية</b></a> •
  <a href="./README.ur.md"><b>🌐 اردو</b></a>
</p>

<div align="center">

<img src="docs/assets/lumalab-logo.png" alt="شعار LumaLab" width="120" height="120" />

# LumaLab

**استوديو تصميم جرافيك وخطوط ومتجهات احترافي يعمل دون إنترنت ومصمم أولاً للهواتف على نظام أندرويد**

[![Latest Release](https://img.shields.io/github/v/release/shamil-ai/LumaLab?style=for-the-badge&color=262626)](https://github.com/shamil-ai/LumaLab/releases/latest)
[![License: MIT](https://img.shields.io/github/license/shamil-ai/LumaLab?style=for-the-badge&color=404040)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-262626?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![GitHub Downloads](https://img.shields.io/github/downloads/shamil-ai/LumaLab/total?style=for-the-badge&color=404040)](https://github.com/shamil-ai/LumaLab/releases)

<p>
  <a href="#features">الميزات</a> ·
  <a href="#screenshots">لقطات الشاشة</a> ·
  <a href="#architecture">البنية التقنية</a> ·
  <a href="#requirements">المتطلبات</a> ·
  <a href="#download">التحميل</a> ·
  <a href="#build">البناء من المصدر</a>
</p>

</div>

> [!TIP]
> **جاهز للتثبيت؟** انتقل مباشرةً إلى قسم [**GitHub Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) لتحميل ملف `LumaLab-v1.0.13.apk` والتحقق من سلامته عبر `checksums.sha256`.

---

<div dir="rtl">

## لماذا LumaLab — وعدنا للمبدعين

تقوم معظم تطبيقات التصميم على الهواتف بحجب الخطوط الاحترافية ومسارات المتجهات وتصدير الطبقات خلف اشتراكات مدفوعة أو معالجة سحابية إجبارية أو علامات مائية مزعجة. تم تطوير **LumaLab** للمصممين الذين يريدون دقة برامج سطح المكتب مباشرةً على نظام أندرويد:

- **استوديو يعمل دون إنترنت 100%:** يتم تنفيذ معالجة لوحة الرسم متعددة الطبقات، وتعديلات OpenCV، وعزل الخلفية عبر ML Kit، والتحويل إلى SVG، والتعرف الضوئي على النصوص (Tesseract OCR) محلياً على جهازك بالكامل—دون الحاجة إلى اتصال بالإنترنت ودون أي رفع إجباري إلى السحابة.
- **دون علامات مائية ودون قيود اشتراك:** قم بتصدير مشاريعك بدقة عالية بصيغ `PNG` و `JPEG` و `WEBP` و `PDF` (بما في ذلك `DeviceCMYK`) و `SVG` و `EPS` و `AI` و `PSD` و `PSB` و `.plp` / `.lb` بشكل نظيف تماماً.
- **طباعة تحترم جميع اللغات والخطوط:** نظام متطور لتوزيع الأسطر وتشكيل الحروف خصيصاً للغات **العربية (RTL)** و**المالايالامية** والهندية واللاتينية—دون تقطع في الحروف المتصلة أو انفصال التشكيل.

---

<a name="features"></a>
## الميزات الرئيسية

- **تحديث v1.0.13 للسرعة وإصلاح الأعطال:** شاشة بداية `#000000` دون وميض مع فيديو مدمج بحجم `42%` وتأجيل حوار الاستعادة لما بعد انتهاء الفيديو، وقفل الحد الأدنى للتكبير عند `100%` مع زر `Zoom Mode` واضح باللون الأبيض، ومعالجة غير محجوبة لمواد 3D على مرحلتين، وقائمة `My Projects` بسرعة 60fps لأكثر من 1200 مشروع.
- **إصدار v1.0.12 النهائي:** توسيط شاشة الفيديو الافتتاحية (`#000000` مع تكبير `1.42x` للشاشات العمودية)، وإعادة بناء أداة الممحاة بالكامل (`Smart Edge Lock` و`Logo / Solid BG` و8 أيقونات واضحة)، واستوديو `+ AI` الوكيل (`gemini-4-hydrogen` و`gemini-nano-banana-3` مع 16 أداة مباشرة و`Undo AI Edit`)، وتكبير فائق الدقة `25%–1600%`.
- **تحديث v1.0.11 (محرك جميع الأجهزة):** تهيئة `DeviceTierManager` دون تأخير مع `onTrimMemory` لكل المحركات، تكبير `25%–1600%` حاد للمتجهات والنصوص، بلاطات `120ms` عالية الدقة لتأثيرات 3D و`BitmapRegionDecoder`، أهداف لمس `44dp–48dp`، ودعم كامل لنتوءات الشاشة.
- **تحديث v1.0.10:** إعادة بناء الممحاة (`Smart Edge Lock`، وضع `Logo / Solid BG` | `Auto Subject`، ومعاينة `Dark -> Light -> Red Mask` و8 أيقونات واضحة)؛ وترقية `+ AI` إلى `gemini-4-hydrogen` و`gemini-nano-banana-3` مع استدعاء 16 أداة مباشرة وزر `Undo AI Edit`؛ ومحرك `DeviceTierManager` مع تكبير 25%–1600% حاد للغاية على جميع الأجهزة.
- **تحديث v1.0.9:** شاشة فيديو افتتاحية مدمجة (`#000000` دون إيقاف الموسيقى)، وإطارات النصوص المترابطة (`text frame` + `1→2→3` + `In / Out`)، وإصلاح تحجيم `Text on Path` وسحب `3D Material` وجودة High-DPI فائقة الدقة، مع إزالة خيارات الفيديو والموكاب.
- **تحديث v1.0.7 (الخطوط الأصلية والأداء 60fps):** استعادة جميع ملفات **Malayalam Typography** الأصلية (713) مع أيقونات متمركزة نظيفة، دمج **Auto Remove BG** داخل درج الممحاة، نقل **Clip Mask** داخل **LayerDrawer**، وتشغيل أوامر **4K Upscale** مباشرة عبر **+ AI** مع مسار رسم GPU سريع 60fps.
- **حزمة التصميم المتكاملة (`v1.0.6`):** مكتبة خلفيات البوسترات وأداة إزالة النصوص من الخلفيات، مؤثرات شاملة لجميع طبقات المتجهات والرسم، تكبير 4K الذكي، رمز QR/UPI متجهي، طقم العلامة التجارية (Brand Kit)، تحويل النص إلى مسار ونص على مسار، مولد CSV الجماعي لملفات PDF، ضغط PDF الذكي وعلامات القص 3mm، الحفظ التلقائي ضد الانهيار، متجر القوالب.

- **مجلدات الطبقات، محدّث Play Store الذكي، روابط PDF ومحرك 60fps (`v1.0.4`):** زر **Folder** في التحديد المتعدد ومربعات اختيار زرقاء واضحة ومعاينة حقيقية للمجموعات القابلة للتوسيع (`▸`/`▾`) مع إزالة من المجلد، روابط قابلة للنقر على جميع الطبقات وتصدير PDF تفاعلي (`/Subtype /Link`)، واستمرار الأداة النشطة عند التبديل بين الطبقات، ونافذة `Update Now` / `Later` مع دعم WhatsApp المباشر (`+91 6238986403`).
- **متصفح مشاريع متعدد الصيغ:** متصفح موحد لمساحة العمل يدعم ملفات `.lb` و `.plp` و `.psd` و `.psb` و `.ai` و `.eps` و `.svg` مع تبويبات تصفية حسب الصيغة وتخزين مؤقت سريع للصور المصغرة بصيغة `RGB_565`.
- **محرر الأشكال وأداة القلم ثلاثية الأوضاع (3-State Bezier Pen):** محرر أشكال بارامتري مع تحكم مستقل بشفافية التعبئة والحدود، وأشكال مفرغة، وتدرجات لونية، وتأثيرات التوهج والتمويه، وأداة قلم بيزييه تفاعلية تدعم **دورة من 3 أوضاع لنقاط التحكم** (**زاوية حادة ← منحنى ناعم متماثل ← زاوية مستقلة/مكسورة**) عبر أداة تحويل النقطة أو النقر المزدوج في التحديد المباشر.
- **الخطوط والتفاف النص الاحترافي (Magazine Text Wrap):** مكتبة خطوط مخصصة (`★` المفضلة، `MY FONTS`، `RECENT`)، مع التفاف ذكي وآمن للنص حول الصور والأشكال، ونصوص منحنية، وبثق ثلاثي الأبعاد (3D Extrusion)، ودعم كامل لاتجاه الكتابة من اليمين إلى اليسار (RTL) في العربية وترابط الحروف المالايالامية.
- **تحديد هجين لصور PNG عبر قناة الشفافية:** نظام لمس يعتمد على شفافية البكسلات (Alpha Hit-Testing) مع حدود محلية دقيقة بحيث يمر اللمس في المناطق الشفافة بسلاسة نحو الطبقات الموجودة بالأسفل.
- **ذكاء اصطناعي ورؤية حاسوبية دون إنترنت:** إزالة الخلفية محلياً على الجهاز (عبر ML Kit Selfie Segmentation و OpenCV `4.10.0`) مع حماية الذاكرة من الامتلاء، وتحويل الصور النقطية إلى مسارات SVG، والتعرف الضوئي على النصوص عبر Tesseract OCR (`tessdata`)، ومعالجة كاملة للملفات والصور خارج الخيط الرئيسي (Off-Main-Thread I/O).

---

<a name="screenshots"></a>
## لقطات الشاشة

> ضع لقطات الشاشة داخل المجلد [`docs/screenshots/`](docs/screenshots/README.md) بالأسماء التالية (`home.png` و `canvas_editor.png` و `pen_tool.png` و `text_wrap.png`) ليتم عرضها تلقائياً في المعرض أدناه.

</div>

<p align="center">
  <table>
    <tr>
      <td align="center" width="25%">
        <img src="docs/screenshots/home.png" alt="متصفح المشاريع" width="200" /><br />
        <sub><b>متصفح المشاريع</b><br />(.lb / .plp / .psd / .ai / .svg)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/canvas_editor.png" alt="مساحة عمل التصميم" width="200" /><br />
        <sub><b>مساحة عمل التصميم</b><br />(الطبقات ومحرر الأدوات)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/pen_tool.png" alt="أداة القلم ثلاثية الأوضاع" width="200" /><br />
        <sub><b>أداة القلم (Bezier Pen)</b><br />(حاد / ناعم / مستقل)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/text_wrap.png" alt="التفاف النص الاحترافي" width="200" /><br />
        <sub><b>التفاف النص (Text Wrap)</b><br />(دعم كامل للعربية والمالايالامية)</sub>
      </td>
    </tr>
  </table>
</p>

---

<div dir="rtl">

<a name="architecture"></a>
## البنية التقنية (Architecture)

يتبع تطبيق LumaLab بنية MVVM تفاعلية نظيفة مفصولة عن محركات المعالجة لضمان بقاء استجابة الواجهة بسرعة 60+ إطاراً في الثانية بينما تعمل عمليات الرسم الثقيلة وتحليل الملفات والرؤية الحاسوبية في الخلفية:

</div>

```mermaid
flowchart TD
    UI["Jetpack Compose UI (CanvasWorkspace, ToolEditors)"] --> VM["ViewModel / State (LumaViewModel, ProjectState)"]
    VM --> Engines["Engines (CanvasRenderer, Importers, OpenCV/ML Kit, Tesseract OCR, FontManager)"]
    Engines --> Storage["Local Storage (.lb / .plp / .psd / .svg)"]
```

<div dir="rtl">

- **طبقة الواجهة (`ui/canvas`, `ui/components`):** مساحة عمل مبنية بتقنية Jetpack Compose Material 3 (`CanvasWorkspace` و `TopGlassBar` و `BottomGlassDock` و `ToolEditors` و `LayerDrawer`).
- **طبقة الحالة (`state/LumaViewModel.kt`, `model/LumaModels.kt`):** لقطات حالة غير قابلة للتغيير (`Immutable ProjectState`)، وصفحات عمل متعددة، ومكدس التراجع والإعادة (Undo/Redo)، ومهام خلفية مدعومة بـ Coroutines.
- **طبقة المحركات (`engine/`):** `CanvasRenderer` و `ExportManager` و `PsdAiImporter` و `SvgEpsImporter` و `SvgExporter` و `ProjectSerializer` و `OpenCvEraseEngine` و `VectorizeEngine` و `CmykPdfWriter` و `FontManager` و Tesseract OCR.

---

<a name="requirements"></a>
## متطلبات التشغيل

| المتطلب | المواصفات |
| --- | --- |
| **أدنى إصدار أندرويد** | Android 8.0 Oreo (`minSdk 26`) |
| **إصدار أندرويد المستهدف** | Android 15 (`targetSdk 35`) |
| **معمارية المعالج** | `arm64-v8a` (معالجات ARM 64-bit) |
| **الذاكرة العشوائية (RAM)** | 4 جيجابايت كحد أدنى (يُوصى بـ 6 جيجابايت+ لتحرير ملفات 4K / `.psd` / `.psb` متعددة الطبقات) |
| **المساحة التخزينية الحرة** | حوالي ~150 ميجابايت للتثبيت + ذاكرة مساحة العمل والخطوط المخصصة |

---

<a name="download"></a>
## البدء والتحميل

<p align="center">
  <a href="https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/LumaLab-v1.0.12.apk">
    <img src="https://img.shields.io/badge/Download-LumaLab%20v1.0.12%20APK%20(~165%20MB)-262626?style=for-the-badge&logo=android&logoColor=white" alt="Download LumaLab APK" />
  </a>
</p>

### 📦 ملفات الإصدار (`v1.0.12`)

| الملف | الحجم | تنزيل مباشر |
| :--- | :---: | :--- |
| 📱 **`LumaLab-v1.0.12.apk`** (`arm64-v8a` / `armeabi-v7a`) | ~165 MB | [⬇️ تنزيل APK](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/LumaLab-v1.0.12.apk) |
| ⚡ **`LumaLab-delta-*.lpatch`** (`LPD1`) | ~3–19 MB | [⬇️ Releases Assets](https://github.com/shamil-ai/LumaLab/releases/latest) |
| 🔐 **`checksums.sha256`** | 85 B | [⬇️ تنزيل Checksum](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/checksums.sha256) |
| 🗜️ **`Source code (zip)`** | — | [⬇️ تنزيل ZIP](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.12.zip) |
| 🗜️ **`Source code (tar.gz)`** | — | [⬇️ تنزيل TAR.GZ](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.12.tar.gz) |

> **للدعم أو طلب ميزات جديدة:** **+91 6238986403** ([WhatsApp](https://wa.me/916238986403) • [Telegram](https://t.me/+916238986403))

1. افتح قسم [**Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) على GitHub.
2. قم بتحميل ملف **`LumaLab-v1.0.12.apk`** (ويمكنك أيضاً تحميل `checksums.sha256` للتحقق من سلامة الملف).
3. تحقق من بصمة SHA-256 (اختياري):

</div>

```bash
sha256sum -c checksums.sha256
```

<div dir="rtl">

4. قم بتثبيت `LumaLab-v1.0.12.apk` على جهاز أندرويد بمعالج (`arm64-v8a`).
5. *(اختياري)* امنح صلاحية **الوصول إلى جميع الملفات (All Files Access)** عند الطلب داخل التطبيق لتصفح مشاريع `.plp` و `.psd` و `.ai` و `.svg` الحالية والخطوط المخصصة ضمن مجلد `LumaLab/`.

---

## المحتويات المضمنة وتقديرات الحجم

| المكون | المحتويات | الحجم التقديري |
| --- | --- | --- |
| **التطبيق الأساسي والمحركات المحلية** | واجهة Kotlin/Compose، ومكتبة OpenCV `4.10.0`، وعزل ML Kit، و `androidsvg`، و `tesseract4android` | ~38 MB |
| **حزم الخطوط والتشكيلات الكتابية** | مخطوطات RGBA PNG مقصوصة بدقة دون فقدان الجودة وعائلات خطوط مدمجة | ~27 MB |
| **التعرف الضوئي دون إنترنت (`tessdata`)** | بيانات لغوية مدربة للتعرف على النصوص دون اتصال بالإنترنت | ~11 MB |
| **العناصر ثلاثية الأبعاد والملصقات والتأثيرات** | إطارات وفواصل بدقة 2048px، وتوهجات، ونقاط نصفية، وتسريبات ضوئية، وخامات 3D، وأنماط نصوص، وصور مصغرة | ~30 MB |
| **خلفيات الاستوديو والقوالب** | خلفيات استوديو عالية الدقة دون فقدان الجودة وقوالب `.lb` جاهزة للبدء | ~5 MB |
| **إجمالي ملف APK / الحجم بعد التثبيت** | حزمة `LumaLab-v1.0.12.apk` / المساحة المستخدمة بعد التثبيت على الجهاز | **~165 MB APK / ~210 MB مثبت** |

---

<a name="build"></a>
## البناء من المصدر

يتم بناء LumaLab بسلاسة سواء عبر **Termux (مباشرة على جهاز أندرويد)** أو عبر **Android Studio على الحاسوب**:

</div>

```bash
git clone https://github.com/shamil-ai/LumaLab.git
cd LumaLab
gradle assembleDebug
```

<div dir="rtl">

يتم إنشاء ملف APK النهائي في المسار التالي:

</div>

```text
app/build/outputs/apk/debug/app-debug.apk
```

<div dir="rtl">

راجع ملف [`CONTRIBUTING.md`](CONTRIBUTING.md) لمعرفة تفاصيل إعداد بيئة التطوير، وسكربتات تجهيز الموارد، وإرشادات المساهمة وطلبات الدمج.

</div>

---

<div align="center">

**LumaLab** برنامج مفتوح المصدر مرخص بموجب [رخصة MIT](LICENSE).  
تم تطويره بواسطة [**shamil-ai**](https://github.com/shamil-ai)

</div>
