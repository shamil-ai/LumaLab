<p align="center">
  <b>Language / ഭാഷ / भाषा / اللغة / زبان:</b>
  <a href="./README.md"><b>🇬🇧 English</b></a> •
  <a href="./README.ml.md"><b>🇮🇳 മലയാളം</b></a> •
  <a href="./README.hi.md"><b>🇮🇳 हिन्दी</b></a> •
  <a href="./README.ar.md"><b>🇸🇦 العربية</b></a> •
  <a href="./README.ur.md"><b>🌐 اردو</b></a>
</p>

<div align="center">

<img src="docs/assets/lumalab-logo.png" alt="LumaLab लोगो" width="120" height="120" />

# LumaLab

**Android के लिए मोबाइल-फ़र्स्ट, ऑफ़लाइन-सक्षम ग्राफ़िक डिज़ाइन, टाइपोग्राफ़ी और वेक्टर स्टूडियो**

[![Latest Release](https://img.shields.io/github/v/release/shamil-ai/LumaLab?style=for-the-badge&color=262626)](https://github.com/shamil-ai/LumaLab/releases/latest)
[![License: MIT](https://img.shields.io/github/license/shamil-ai/LumaLab?style=for-the-badge&color=404040)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-262626?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![GitHub Downloads](https://img.shields.io/github/downloads/shamil-ai/LumaLab/total?style=for-the-badge&color=404040)](https://github.com/shamil-ai/LumaLab/releases)

<p>
  <a href="#features">मुख्य विशेषताएँ</a> ·
  <a href="#screenshots">स्क्रीनशॉट</a> ·
  <a href="#architecture">आर्किटेक्चर</a> ·
  <a href="#requirements">आवश्यकताएँ</a> ·
  <a href="#download">डाउनलोड</a> ·
  <a href="#build">बिल्ड</a>
</p>

</div>

> [!TIP]
> **इंस्टॉल करने के लिए तैयार हैं?** `LumaLab-v1.0.13.apk` डाउनलोड करने और `checksums.sha256` से सत्यापित करने के लिए सीधे [**GitHub Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) पर जाएँ।

---

## LumaLab ही क्यों — हमारा वादा

ज़्यादातर मोबाइल डिज़ाइन ऐप्स प्रो-ग्रेड टाइपोग्राफ़ी, वेक्टर पाथ और लेयर्ड एक्सपोर्ट को सब्सक्रिप्शन, केवल क्लाउड प्रोसेसिंग या परेशान करने वाले वॉटरमार्क के पीछे लॉक कर देते हैं। **LumaLab** उन क्रिएटर्स के लिए बनाया गया है जो सीधे Android पर डेस्कटॉप-स्तरीय सटीकता चाहते हैं:

- **100% ऑफ़लाइन-फ़र्स्ट स्टूडियो:** मल्टी-लेयर कैनवास रेंडरिंग, OpenCV एडजस्टमेंट्स, ML Kit सेगमेंटेशन, SVG वेक्टराइज़ेशन और Tesseract OCR सब कुछ आपके डिवाइस पर लोकल रूप से चलता है—न अनिवार्य इंटरनेट कनेक्शन की ज़रूरत और न ही जबरन क्लाउड अपलोड।
- **शून्य वॉटरमार्क और शून्य पेवॉल:** उच्च-रिज़ॉल्यूशन `PNG`, `JPEG`, `WEBP`, `PDF` (`DeviceCMYK` सहित), `SVG`, `EPS`, `AI`, `PSD`, `PSB` और `.plp` / `.lb` प्रोजेक्ट्स को पूरी तरह साफ़ एक्सपोर्ट करें।
- **लिपि-सम्मानजनक टाइपोग्राफ़ी:** **मलयालम**, **अरबी (RTL)**, **इंडिक** और **लैटिन** लिपियों के लिए विशेष रूप से निर्मित लाइन ब्रेकिंग और शेपिंग—न टूटे हुए संयुक्ताक्षर और न ही अलग हुए मात्रा-चिह्न।

---

<a name="features"></a>
## मुख्य विशेषताएँ

- **v1.0.13 स्मूथनेस व बग-फ़िक्स अपडेट:** बिना फ़्लैश `#000000` लॉन्च स्प्लैश (`42%` कॉम्पैक्ट इंट्रो + वीडियो के बाद ही रिकवरी डायलॉग), `100%–1600%` लॉक्ड मिनिमम ज़ूम, स्पष्ट `#FFFFFF` `Zoom Mode` पिल व कभी भी 2-फ़िंगर पिंच ज़ूम, नॉन-ब्लॉकिंग 2-स्टेज 3D मटीरियल पाइपलाइन, और 1,200+ प्रोजेक्ट्स के लिए 60fps `My Projects` लिस्ट।
- **v1.0.12 प्रोडक्शन रिलीज़:** सेंटर्ड `#000000` लॉन्च इंट्रो वीडियो (`1.42x` पोर्ट्रेट स्केल बूस्ट), नया Eraser स्टूडियो (`Smart Edge Lock`, `Logo / Solid BG` | `Auto Subject`, 8 अलग मोनोक्रोम टूल्स), Agentic `+ AI` (`gemini-4-hydrogen` व `gemini-nano-banana-3` + 16 डायरेक्ट टूल्स व `Undo AI Edit`), और `25%–1600%` इनफ़िनिट-शार्प ज़ूम।
- **v1.0.11 यूनिवर्सल ऑल-डिवाइस इंजन:** बिना रुकावट `DeviceTierManager` व पूर्ण `onTrimMemory`, `25%–1600%` वेक्टर-शार्प ज़ूम, `120ms` viewport-tiled 3D/Emboss व EXIF-सटीक `BitmapRegionDecoder`, ज़ीरो-रीकंपोज़िशन ज़ूम, `44dp–48dp` टच टारगेट और डिस्प्ले-कटआउट सेफ-एरिया सपोर्ट।
- **v1.0.10 अपडेट:** नया Eraser स्टूडियो (`Smart Edge Lock`, `Logo / Solid BG` | `Auto Subject`, `Dark -> Light -> Red Mask`, 8 अलग मोनोक्रोम आइकन); `gemini-4-hydrogen` व `gemini-nano-banana-3` आधारित Agentic `+ AI` (16 डायरेक्ट टूल्स + `Undo AI Edit`); तथा सभी डिवाइस पर 25%–1600% शार्प ज़ूम और 60–120fps परफॉर्मेंस के लिए `DeviceTierManager`.
- **v1.0.9 अपडेट:** म्यूटेड `#000000` लॉन्च इंट्रो वीडियो स्प्लैश (`logo_animation.mp4`), लिंक्ड शेप टेक्स्ट फ़्रेम (`text frame` + `1→2→3` + `In / Out` रैप), `Text on Path` रीसाइज़ फ़िक्स, 3D मटीरियल ड्रैग व हाई-DPI कैनवास क्वालिटी, तथा मॉकअप व वीडियो/MP4 क्लटर हटाया गया।
- **यूनिफाइड v1.0.7 अपडेट व 60fps स्मूदनेस:** सभी 713 मूल मलयालम टाइपोग्राफी एसेट्स और साफ़ सेंटर्ड आइकन बहाल, `My` टैब में मल्टी-सेलेक्ट PNG/SVG इम्पोर्ट, मिनिमल बॉटम टूलबार (`Auto Remove BG` इरेज़र ड्रॉअर में, `Clip Mask` लेयर ड्रॉअर में, और `4K Upscale` सीधे **+ AI** कमांड से) तथा 60fps डायरेक्ट GPU फ़ास्ट-पाथ।
- **अल्टीमेट प्रो अपग्रेड (`v1.0.6`):** पोस्टर बैकग्राउंड लाइब्रेरी और टेक्स्ट-रिमूवल एक्सट्रैक्टर, सभी विज़ुअल लेयर्स पर यूनिवर्सल फ़िल्टर, 4K टाइल्ड अपस्केलर, ऑफ़लाइन 1-टैप BG रिमूवर, वेक्टर QR व UPI जनरेटर, ब्रांड किट, कलर पैलेट एक्सट्रैक्टर, टेक्स्ट-टू-पाथ व कर्व टेक्स्ट प्रीसेट, बल्क CSV PDF जनरेटर, स्मार्ट PDF साइज टारगेट + 3mm प्रिंट ब्लीड, ऑटो-सेव क्रैश रिकवरी, मैजिक रीसाइज़, टेम्पलेट स्टोर।

- **लेयर फोल्डर बॉक्स, Play Store स्मार्ट अपडेटर, PDF लिंक और 60fps इंजन (`v1.0.4`):** `Select (N)` बार में **Folder** बटन (`Create New Folder` / `Add to Folder`), स्पष्ट नीले चेकबॉक्स, असली ग्रुप थंबनेल, `▸`/`▾` फोल्डर एक्सपैंड और **Remove from Folder**, सभी लेयर्स पर क्लिक करने योग्य `link` टूल + रियल PDF `/Link` एक्सपोर्ट, लेयर बदलने पर Persistent Active Tool, `Update Now (size)` / `Later` और डायरेक्ट WhatsApp सपोर्ट (`+91 6238986403`)।
- **मल्टी-फ़ॉर्मेट प्रोजेक्ट ब्राउज़र:** फ़ॉर्मेट फ़िल्टर टैब और तेज़ `RGB_565` थंबनेल कैशिंग के साथ `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps` और `.svg` फ़ाइलों को सपोर्ट करने वाला एकीकृत वर्कस्पेस ब्राउज़र।
- **शेप और 3-स्टेट बेज़ियर पेन टूल:** स्वतंत्र फ़िल/स्ट्रोक अपारदर्शिता (opacity), खोखले आकार (hollow shapes), ग्रेडिएंट्स, ब्लर/ग्लो वाला पैरामेट्रिक शेप एडिटर, और एक इंटरैक्टिव बेज़ियर पेन टूल जिसमें Convert Point टैप या Direct Select डबल-टैप के ज़रिए **3-स्टेट नोड साइकिल** (**शार्प कॉर्नर → स्मूथ सिमेट्रिक कर्व → स्वतंत्र/ब्रोकन कॉर्नर**) मिलता है।
- **टाइपोग्राफ़ी और मैगज़ीन टेक्स्ट रैप:** कस्टम फ़ॉन्ट लाइब्रेरी (`★` फ़ेवरेट्स, `MY FONTS`, `RECENT`), इंडिक/मलयालम ग्रैफ़ीम-क्लस्टर-सेफ़ और RTL अरबी-सेफ़ लाइन ब्रेकिंग, कर्व्ड टेक्स्ट, 3D एक्सट्रूज़न और इमेज व आकारों के चारों ओर लाइव ऑब्जेक्ट-अवेयर मैगज़ीन टेक्स्ट रैप।
- **हाइब्रिड अल्फ़ा PNG हिट-टेस्टिंग:** टाइट लोकल बाउंडिंग बॉक्स के साथ पिक्सेल/अल्फ़ा-अवेयर टच सिलेक्शन, ताकि पारदर्शी हिस्सों पर टैप करने पर टच आसानी से नीचे की लेयर्स तक पहुँच सके।
- **ऑफ़लाइन AI और कंप्यूटर विज़न:** OOM सुरक्षा उपायों के साथ ऑन-डिवाइस बैकग्राउंड रिमूवल (ML Kit Selfie Segmentation और OpenCV `4.10.0`), रास्टर-टू-SVG पाथ वेक्टराइज़ेशन, Tesseract OCR (`tessdata`) और ऑफ़-मेन-थ्रेड फ़ाइल/इमेज I/O।

---

<a name="screenshots"></a>
## स्क्रीनशॉट

> नीचे लाइव गैलरी दिखाने के लिए [`docs/screenshots/`](docs/screenshots/README.md) में स्क्रीनशॉट (`home.png`, `canvas_editor.png`, `pen_tool.png`, `text_wrap.png`) रखें।

<p align="center">
  <table>
    <tr>
      <td align="center" width="25%">
        <img src="docs/screenshots/home.png" alt="प्रोजेक्ट ब्राउज़र" width="200" /><br />
        <sub><b>प्रोजेक्ट ब्राउज़र</b><br />(.lb / .plp / .psd / .ai / .svg)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/canvas_editor.png" alt="कैनवास वर्कस्पेस" width="200" /><br />
        <sub><b>कैनवास वर्कस्पेस</b><br />(लेयर्स और टूल एडिटर्स)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/pen_tool.png" alt="3-स्टेट बेज़ियर पेन" width="200" /><br />
        <sub><b>बेज़ियर पेन टूल</b><br />(शार्प / स्मूथ / स्वतंत्र)</sub>
      </td>
      <td align="center" width="25%">
        <img src="docs/screenshots/text_wrap.png" alt="मैगज़ीन टेक्स्ट रैप" width="200" /><br />
        <sub><b>मैगज़ीन टेक्स्ट रैप</b><br />(मलयालम और अरबी सुरक्षित)</sub>
      </td>
    </tr>
  </table>
</p>

---

<a name="architecture"></a>
## आर्किटेक्चर

LumaLab एक स्वच्छ रिएक्टिव MVVM + इंजन सेपरेशन का पालन करता है, जिसे UI इंटरैक्शन को 60+ FPS पर बनाए रखने के लिए डिज़ाइन किया गया है, जबकि भारी रेंडरिंग, पार्सिंग और कंप्यूटर-विज़न कार्य मेन थ्रेड से बाहर चलते हैं:

```mermaid
flowchart TD
    UI["Jetpack Compose UI (CanvasWorkspace, ToolEditors)"] --> VM["ViewModel / State (LumaViewModel, ProjectState)"]
    VM --> Engines["Engines (CanvasRenderer, Importers, OpenCV/ML Kit, Tesseract OCR, FontManager)"]
    Engines --> Storage["Local Storage (.lb / .plp / .psd / .svg)"]
```

- **UI लेयर (`ui/canvas`, `ui/components`):** Jetpack Compose Material 3 वर्कस्पेस (`CanvasWorkspace`, `TopGlassBar`, `BottomGlassDock`, `ToolEditors`, `LayerDrawer`)।
- **स्टेट लेयर (`state/LumaViewModel.kt`, `model/LumaModels.kt`):** इम्यूटेबल `ProjectState` स्नैपशॉट्स, मल्टी-पेज आर्टबोर्ड्स, अनडू/रीडू हिस्ट्री स्टैक्स और कोरूटीन-समर्थित बैकग्राउंड टास्क्स।
- **इंजन लेयर (`engine/`):** `CanvasRenderer`, `ExportManager`, `PsdAiImporter`, `SvgEpsImporter`, `SvgExporter`, `ProjectSerializer`, `OpenCvEraseEngine`, `VectorizeEngine`, `CmykPdfWriter`, `FontManager` और Tesseract OCR।

---

<a name="requirements"></a>
## आवश्यकताएँ

| आवश्यकता | विवरण |
| --- | --- |
| **न्यूनतम Android** | Android 8.0 Oreo (`minSdk 26`) |
| **लक्ष्य Android** | Android 15 (`targetSdk 35`) |
| **CPU आर्किटेक्चर** | `arm64-v8a` (64-बिट ARM) |
| **RAM** | न्यूनतम 4 GB (मल्टी-लेयर 4K / `.psd` / `.psb` एडिटिंग के लिए 6 GB+ अनुशंसित) |
| **खाली स्टोरेज** | इंस्टॉलेशन + वर्कस्पेस कैश और कस्टम फ़ॉन्ट्स के लिए ~150 MB |

---

<a name="download"></a>
## शुरुआत और डाउनलोड

<p align="center">
  <a href="https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/LumaLab-v1.0.12.apk">
    <img src="https://img.shields.io/badge/Download-LumaLab%20v1.0.12%20APK%20(~165%20MB)-262626?style=for-the-badge&logo=android&logoColor=white" alt="Download LumaLab APK" />
  </a>
</p>

### 📦 रिलीज़ एसेट्स (`v1.0.12`)

| एसेट | आकार | सीधा डाउनलोड |
| :--- | :---: | :--- |
| 📱 **`LumaLab-v1.0.12.apk`** (`arm64-v8a` / `armeabi-v7a`) | ~165 MB | [⬇️ APK डाउनलोड करें](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/LumaLab-v1.0.12.apk) |
| ⚡ **`LumaLab-delta-*.lpatch`** (`LPD1`) | ~3–19 MB | [⬇️ Releases Assets](https://github.com/shamil-ai/LumaLab/releases/latest) |
| 🔐 **`checksums.sha256`** | 85 B | [⬇️ Checksum डाउनलोड करें](https://github.com/shamil-ai/LumaLab/releases/download/v1.0.12/checksums.sha256) |
| 🗜️ **`Source code (zip)`** | — | [⬇️ ZIP डाउनलोड करें](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.12.zip) |
| 🗜️ **`Source code (tar.gz)`** | — | [⬇️ TAR.GZ डाउनलोड करें](https://github.com/shamil-ai/LumaLab/archive/refs/tags/v1.0.12.tar.gz) |

> **सहायता या नए फीचर के लिए संपर्क करें:** **+91 6238986403** ([WhatsApp](https://wa.me/916238986403) • [Telegram](https://t.me/+916238986403))

1. GitHub पर [**Releases → Assets**](https://github.com/shamil-ai/LumaLab/releases/latest) अनुभाग खोलें।
2. **`LumaLab-v1.0.12.apk`** डाउनलोड करें (और फ़ाइल की अखंडता सत्यापित करने के लिए वैकल्पिक रूप से `checksums.sha256` डाउनलोड करें)।
3. चेकसम सत्यापित करें (वैकल्पिक):
   ```bash
   sha256sum -c checksums.sha256
   ```
4. अपने Android (`arm64-v8a`) डिवाइस पर `LumaLab-v1.0.12.apk` इंस्टॉल करें।
5. *(वैकल्पिक)* `LumaLab/` के अंतर्गत मौजूदा `.plp`, `.psd`, `.ai`, `.svg` प्रोजेक्ट्स और कस्टम फ़ॉन्ट्स ब्राउज़ करने के लिए पूछे जाने पर ऐप के अंदर **All Files Access** की अनुमति दें।

---

## क्या शामिल है और आकार अनुमान

| घटक | सामग्री | अनुमानित आकार |
| --- | --- | --- |
| **कोर ऐप और नेटिव इंजन** | Kotlin/Compose UI, OpenCV `4.10.0`, ML Kit सेगमेंटेशन, `androidsvg`, `tesseract4android` | ~38 MB |
| **टाइपोग्राफ़ी और कैलिग्राफ़िक पैक** | प्री-सेगमेंटेड लॉसलेस RGBA PNG लेटरिंग और बंडल्ड फ़ॉन्ट फ़ैमिलीज़ | ~27 MB |
| **ऑफ़लाइन OCR (`tessdata`)** | ऑफ़लाइन टेक्स्ट पहचान के लिए प्रशिक्षित भाषा डेटा | ~11 MB |
| **3D, स्टिकर्स और प्रो ओवरले** | 2048px फ़्रेम, डिवाइडर, फ़्लेयर्स, हाफ़टोन, लाइट लीक्स, 3D मटीरियल, टेक्स्ट स्टाइल और थंबनेल | ~30 MB |
| **स्टूडियो बैकग्राउंड और प्रीसेट** | लॉसलेस डिथर्ड स्टूडियो बैकड्रॉप्स और स्टार्टर `.lb` टेम्पलेट्स | ~5 MB |
| **कुल डीबग APK / इंस्टॉल्ड** | पैकेज्ड `LumaLab-v1.0.12.apk` / डिवाइस पर एक्सट्रैक्टेड आकार | **~165 MB APK / ~210 MB इंस्टॉल्ड** |

---

<a name="build"></a>
## सोर्स से बिल्ड करना

LumaLab **Termux (ऑन-डिवाइस Android)** और **डेस्कटॉप Android Studio** दोनों पर आसानी से बिल्ड होता है:

```bash
git clone https://github.com/shamil-ai/LumaLab.git
cd LumaLab
gradle assembleDebug
```

संकलित डीबग APK यहाँ जनरेट होता है:

```text
app/build/outputs/apk/debug/app-debug.apk
```

SDK सेटअप, एसेट-तैयारी स्क्रिप्ट्स और PR दिशानिर्देशों के लिए [`CONTRIBUTING.md`](CONTRIBUTING.md) देखें।

---

<div align="center">

**LumaLab** [MIT लाइसेंस](LICENSE) के तहत लाइसेंस प्राप्त ओपन-सोर्स सॉफ़्टवेयर है।  
[**shamil-ai**](https://github.com/shamil-ai) द्वारा निर्मित

</div>
