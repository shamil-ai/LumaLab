# LumaLab

<p align="center">
  <b>Language / ഭാഷ / اللغة:</b>
  <a href="#english">🇬🇧 English</a> •
  <a href="#malayalam">🇮🇳 മലയാളം</a> •
  <a href="#arabic">🇸🇦 العربية</a>
</p>

---

<a name="english"></a>
## 🇬🇧 English

**LumaLab** is a mobile-first Android graphic design, typography, and poster-editing studio built with **Kotlin** and **Jetpack Compose**, engineered for high-density multi-layer canvas workflows.

### Key Features
- **Multi-Format Project Management:** Unified project browser supporting `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps`, and `.svg` files with format tabs and fast `RGB_565` thumbnail caching.
- **Shape & Vector Pen Tool:** Custom Shape Editor with independent fill/stroke opacity, hollow shapes, blur/glow, gradients, and editable Bezier paths with a **3-state handle cycle** (Sharp Corner → Smooth Curve → Independent/Broken Corner).
- **Typography & Magazine Text Wrap:** Custom font library (`★` favorites, `MY FONTS`, `RECENT`), Indic/Malayalam grapheme-cluster-safe line breaking, and live object-aware text flow around images and shapes.
- **Hybrid PNG Selection:** Alpha/pixel-aware touch hit-testing paired with tight local bounding boxes so transparent areas pass taps through to layers underneath.
- **AI & Offline Processing:** Background removal with memory safeguards, raster-to-SVG vectorization, Tesseract OCR (`tessdata`), and off-main-thread file/image I/O.

### Build & Run (Termux / Gradle)
```bash
git clone https://github.com/shamil-ai/LumaLab.git
cd LumaLab
gradle assembleDebug
```
Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`

---

<a name="malayalam"></a>
## 🇮🇳 മലയാളം

**LumaLab** എന്നത് **Kotlin**, **Jetpack Compose** എന്നിവ ഉപയോഗിച്ച് നിർമ്മിച്ച ഒരു മൊബൈൽ-ഫസ്റ്റ് ആൻഡ്രോയിഡ് ഗ്രാഫിക് ഡിസൈൻ, ടൈപ്പോഗ്രഫി, പോസ്റ്റർ-എഡിറ്റിംഗ് സ്റ്റുഡിയോയാണ്.

### പ്രധാന പ്രത്യേകതകൾ
- **മൾട്ടി-ഫോർമാറ്റ് പ്രോജക്റ്റ് ബ്രൗസർ:** `.lb`, `.plp`, `.psd`, `.psb`, `.ai`, `.eps`, `.svg` ഫയലുകൾ ഒറ്റ സ്ഥലത്ത് തുറക്കാനും നിയന്ത്രിക്കാനുമുള്ള സൗകര്യം, കൂടാതെ വേഗതയേറിയ `RGB_565` തമ്പ്‌നെയിൽ ക്യാഷിംഗ്.
- **അഡ്വാൻസ്ഡ് ഷേപ്പ് & പെൻ ടൂൾ:** ഫിൽ/സ്ട്രോക്ക് ഒപ്പാസിറ്റി, ഗ്രേഡിയന്റ്, ഗ്ലോ/ബ്ലർ എന്നിവയോടെയുള്ള ഷേപ്പ് എഡിറ്ററും, ഡബിൾ-ടാപ്പ് വഴി മാറ്റാവുന്ന **3-സ്റ്റേറ്റ് ബെസിയർ പെൻ ടൂളും** (Sharp Corner → Smooth Curve → Independent/Broken Corner).
- **ടൈപ്പോഗ്രഫിയും ടെക്സ്റ്റ് വാപ്പും:** സ്വന്തം ഫോണ്ട് ലൈബ്രറി (`★` Favorites, `MY FONTS`, `RECENT`), മലയാളം കൂട്ടക്ഷരങ്ങളും വള്ളികളും മുറിയാതെ വരികൾ ക്രമീകരിക്കുന്ന **Text Wrap** സിസ്റ്റം.
- **ഹൈബ്രിഡ് PNG സെലക്ഷൻ:** സുതാര്യമായ (Transparent) PNG ഭാഗങ്ങളിൽ തൊട്ടാൽ അത് ഒഴിവാക്കി അടിയിലുള്ള ടെക്സ്റ്റോ ലെയറോ സെലക്ട് ആകുന്ന പിക്സൽ-അവയർ ഹിറ്റ്-ടെസ്റ്റിംഗ്.
- **AI & ഓഫ്‌ലൈൻ ടൂളുകൾ:** മെമ്മറി സുരക്ഷയുള്ള ബാക്ക്ഗ്രൗണ്ട് റിമൂവൽ, വെക്ടറൈസേഷൻ (SVG), Tesseract OCR (`tessdata`), വേഗതയേറിയ ഓഫ്-മെയിൻ-ത്രെഡ് I/O.

### ബിൽഡ് ചെയ്യാൻ (Termux / Gradle)
```bash
git clone https://github.com/shamil-ai/LumaLab.git
cd LumaLab
gradle assembleDebug
```
APK ലഭിക്കുന്ന സ്ഥലം: `app/build/outputs/apk/debug/app-debug.apk`

---

<a name="arabic"></a>
<div dir="rtl">

## 🇸🇦 العربية

**LumaLab** هو استوديو احترافي لتصميم الجرافيك والخطوط وتحرير الملصقات على نظام أندرويد، مبني باستخدام **Kotlin** و **Jetpack Compose** لتوفير تجربة تحرير متعددة الطبقات وسريعة على الهاتف.

### الميزات الرئيسية
- **إدارة المشاريع متعددة الصيغ:** متصفح مشاريع موحد يدعم ملفات `.lb` و `.plp` و `.psd` و `.psb` و `.ai` و `.eps` و `.svg` مع تخزين مؤقت سريع للصور المصغرة.
- **محرر الأشكال وأداة القلم (Pen Tool):** تحكم مستقل في شفافية التعبئة والحدود، تدرجات لونية، تأثيرات الإضاءة، وتحويل الأشكال إلى مسارات بيزييه (Bezier) مع **3 أوضاع لنقاط التحكم** (زاوية حادة ← منحنى ناعم ← تحكم مستقل).
- **الخطوط والتفاف النص (Text Wrap):** مكتبة خطوط مخصصة (`★` المفضلة، `MY FONTS`، `RECENT`)، مع التفاف ذكي للنص حول الصور والأشكال ودعم كامل للنصوص العربية والمالايالامية.
- **تحديد ذكي لصور PNG:** نظام لمس يعتمد على الشفافية (Alpha Hit-Testing) بحيث يتم تمرير اللمس عبر الأجزاء الشفافة إلى الطبقات الموجودة بالأسفل.
- **معالجة ذكية دون إنترنت:** إزالة الخلفية بحماية ضد استهلاك الذاكرة، تحويل الصور إلى SVG، والتعرف الضوئي على النصوص (OCR) عبر Tesseract.

### طريقة البناء (Termux / Gradle)
```bash
git clone https://github.com/shamil-ai/LumaLab.git
cd LumaLab
gradle assembleDebug
```
مسار ملف APK: `app/build/outputs/apk/debug/app-debug.apk`

</div>

---

<p align="center">
  Developed by <b>shamil-ai</b> • <a href="https://github.com/shamil-ai/LumaLab">GitHub Repository</a>
</p>
