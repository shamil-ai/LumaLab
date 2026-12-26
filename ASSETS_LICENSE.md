# LumaLab Assets, Stickers & Third-Party License Notice

## 1. Proprietary Stickers, Artwork & UI Assets — Strictly Restricted

**All Rights Reserved.** All bundled visual, graphic, and design assets inside `app/src/main/assets/` and `app/src/main/res/` are **strictly proprietary and protected** under the terms of the sticker creator(s) and LumaLab:

- `app/src/main/assets/pro_stickers/` (all sticker packs, dividers, frames, bokeh, flares, light leaks, particles, patterns, sparkles, clouds, grunge textures, sunbursts, and Y2K accents)
- `app/src/main/assets/3d/` (3D sparkles, glass shapes, holographic, wireframe, and Y2K graphics)
- `app/src/main/assets/backgrounds/` (studio backdrops, textures, gradients)
- `app/src/main/assets/textstyles/` and `app/src/main/assets/presets/`
- `app/src/main/assets/asset_thumbs/` and `app/src/main/assets/asset_index.json`
- `app/src/main/res/` (custom app icons, vector drawables, toolbar icons, launch splash video, and branding)

### Prohibited Actions on Bundled Stickers & Assets
- **Do NOT extract, scrape, unpack, copy, host, or redistribute** any sticker, graphic, icon, background, or preset from the repository or APK.
- **Do NOT reuse** these stickers or assets in any other app, website, template marketplace, sticker pack, or third-party distribution.
- **Permitted Use:** End users may apply these assets **solely inside the official compiled LumaLab Android app** when creating personal or commercial designs.

---

## 2. Third-Party Open-Source Libraries & Optional Local Model Weights

LumaLab gratefully uses the following third-party open-source components and optional on-demand model weights, which remain licensed under their respective original terms:

| Component | Purpose | License |
| --- | --- | --- |
| **OpenCV (`org.opencv:opencv:4.10.0`)** | Image processing, GrabCut segmentation, bilateral/guided filtering, Telea/NS inpainting | Apache License 2.0 |
| **AndroidSVG (`com.caverock:androidsvg-aar:1.4`)** | Vector SVG parsing & rendering | Apache License 2.0 |
| **Tesseract4Android (`cz.adaptech.tesseract4android:4.9.0`) & `tessdata`** | Offline optical character recognition (OCR) | Apache License 2.0 |
| **AndroidX, Jetpack Compose & Kotlin Coroutines** | Android UI, lifecycle & concurrency | Apache License 2.0 |
| **Google ML Kit Selfie Segmentation (`segmentation-selfie`)** | On-device person/subject segmentation | Google APIs Terms of Service |
| **LiteRT-LM & Gemma 4 E2B / E4B (`litert-community`)** *(optional download)* | Optional on-device local LLM weights (`filesDir/ai_models/`) | Apache License 2.0 |
| **Real-ESRGAN x4plus (`xinntao` / Qualcomm AI Hub)** *(optional download)* | Optional on-device tiled 4K upscaler weights | BSD-3-Clause License |
| **Stable Diffusion 1.5 (`Qualcomm AI Hub`)** *(optional download)* | Optional experimental local image weights | CreativeML Open RAIL-M |
| **Bundled / System Open Fonts** (`app/src/main/assets/fonts/`) | Typography rendering | Respective SIL OFL 1.1 / Apache 2.0 font licenses |

> [!IMPORTANT]
> Compliance with third-party open-source licenses applies **only** to those standalone third-party libraries/weights and does **not** grant permission to rebuild, clone, or redistribute LumaLab or extract any proprietary stickers or assets listed in Section 1.
