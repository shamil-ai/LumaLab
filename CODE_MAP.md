# LumaLab Code Map (Files, Screens, Dialogs & Exact Line Numbers)

**Total Kotlin Files:** 34

---

## 1. Quick Locator: Dialogs, Pickers & Bottom Action Bars

- `java/org/lumalab/app/engine/BundledAssetManager.kt` : **L326** → `fun parsePlabGradientV2`
- `java/org/lumalab/app/engine/CanvasRenderer.kt` : **L1878** → `fun buildGradientShader`
- `java/org/lumalab/app/engine/OpenCvEraseEngine.kt` : **L24** → `object OpenCvEraseEngine`
- `java/org/lumalab/app/engine/OpenCvEraseEngine.kt` : **L237** → `fun computeSobelGradientMap`
- `java/org/lumalab/app/engine/OpenCvEraseEngine.kt` : **L472** → `fun applySelectionEraseToMask`
- `java/org/lumalab/app/engine/PhotoshopFilterEngine.kt` : **L20** → `object PhotoshopFilterEngine`
- `java/org/lumalab/app/engine/PhotoshopFilterEngine.kt` : **L60** → `fun applyFilter`
- `java/org/lumalab/app/engine/PhotoshopFilterEngine.kt` : **L86** → `fun applySingleFilter`
- `java/org/lumalab/app/engine/ProAdjustmentEngine.kt` : **L138** → `fun applyEraseColorRulesSync`
- `java/org/lumalab/app/engine/ProjectSerializer.kt` : **L440** → `fun gradientToJson`
- `java/org/lumalab/app/engine/ProjectSerializer.kt` : **L459** → `fun jsonToGradient`
- `java/org/lumalab/app/engine/ProjectSerializer.kt` : **L809** → `fun psFilterToJson`
- `java/org/lumalab/app/engine/ProjectSerializer.kt` : **L831** → `fun jsonToPsFilter`
- `java/org/lumalab/app/model/LumaModels.kt` : **L71** → `class FilterCategory`
- `java/org/lumalab/app/model/LumaModels.kt` : **L84** → `class PhotoshopFilterType`
- `java/org/lumalab/app/model/LumaModels.kt` : **L170** → `class PhotoshopFilterConfig`
- `java/org/lumalab/app/model/LumaModels.kt` : **L180** → `class GradientType`
- `java/org/lumalab/app/model/LumaModels.kt` : **L184** → `class GradientStop`
- `java/org/lumalab/app/model/LumaModels.kt` : **L189** → `class GradientConfig`
- `java/org/lumalab/app/model/LumaModels.kt` : **L221** → `class EraseColorRule`
- `java/org/lumalab/app/model/LumaModels.kt` : **L488** → `class Gradient`
- `java/org/lumalab/app/state/LumaViewModel.kt` : **L473** → `fun setLayerDrawerOpen`
- `java/org/lumalab/app/state/LumaViewModel.kt` : **L477** → `fun toggleLayerDrawer`
- `java/org/lumalab/app/state/LumaViewModel.kt` : **L1514** → `fun commitCropResult`
- `java/org/lumalab/app/ui/components/BottomGlassDock.kt` : **L2024** → `@Composable fun EraseColorDrawerContent`
- `java/org/lumalab/app/ui/components/BottomGlassDock.kt` : **L2437** → `@Composable fun EraseCtrlBox`
- `java/org/lumalab/app/ui/components/BottomGlassDock.kt` : **L2451** → `@Composable fun PhotoshopFilterDrawerContent`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L68** → `* - Bottom-right CANCEL / OK`
- `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L71** → `@Composable fun CustomColorPickerDialog`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L248** → `// Bottom-right CANCEL and OK`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L265** → `text = "CANCEL",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L281** → `text = "OK",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L407** → `Text("CANCEL", color = LumaColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L420** → `Text("OK", color = okCol, fontSize = 13.sp, fontWeight = FontWeight.Bold)`
- `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L428** → `@Composable fun ColorPickerGradientBar`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L844** → `* - Bottom-right: `CANCEL` and `OK``
- `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L847** → `@Composable fun GradientColorDialog`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L1189** → `// Bottom-right CANCEL and OK`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L1205** → `Text("CANCEL", color = LumaColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight`
  - *(button/inset)* `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L1232** → `Text("OK", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)`
- `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` : **L1257** → `class GradientPresetPreview`
- `java/org/lumalab/app/ui/components/FullScreenEraser.kt` : **L56** → `class EraserProMode`
- `java/org/lumalab/app/ui/components/FullScreenEraser.kt` : **L65** → `class EraserBgStyle`
- `java/org/lumalab/app/ui/components/FullScreenEraser.kt` : **L80** → `@Composable fun FullScreenEraserEditor`
- `java/org/lumalab/app/ui/components/LayerDrawer.kt` : **L52** → `@Composable fun SlideOutLayerDrawer`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L107** → `cancelLabel: String = "CANCEL",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L108** → `okLabel: String = "OK",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L244** → `* - Fixed bottom bar: CANCEL (left half) | OK (right half)`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L247** → `@Composable fun FontPickerDialog`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L558** → `// Fixed bottom bar: CANCEL (left half) | OK (right half)`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L573** → `Text("CANCEL", color = LumaColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L583** → `Text("OK", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L664** → `@Composable fun FontPickerRow`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L886** → `@Composable fun ProjectBrowserDialog`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1163** → `cancelLabel = "CANCEL",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1164** → `okLabel = "OK",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1188** → `cancelLabel = "CANCEL",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1214** → `cancelLabel = "CANCEL",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1671** → `"OK",`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1697** → `PixelLabDialogActions(cancelLabel = "CANCEL", okLabel = "SAVE", onCancel = onDismiss, onOk`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1702** → `class ImageSizeUnit`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1709** → `class ImageSizePresetOption`
  - *(button/inset)* `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1729** → `* - Side-by-side underlined Width and Height inputs + bottom-right flat CANCEL and OK`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1732** → `@Composable fun ImageSizeDialog`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1980** → `class CropAspectPreset`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L1994** → `@Composable fun ImageCropDialog`
- `java/org/lumalab/app/ui/components/LumaDialogs.kt` : **L2362** → `@Composable fun CropBottomBtn`
- `java/org/lumalab/app/ui/components/ModernEraseScreen.kt` : **L46** → `class ModernEraseMode`
- `java/org/lumalab/app/ui/components/ModernEraseScreen.kt` : **L52** → `class ErasePin`
- `java/org/lumalab/app/ui/components/ModernEraseScreen.kt` : **L68** → `@Composable fun ModernEraseScreen`
- `java/org/lumalab/app/ui/components/ToolEditors.kt` : **L335** → `@Composable fun ColorOrGradientSelector`

---
## 2. Complete File & Function Map

### `java/org/lumalab/app/LumaLabApplication.kt` (34 lines)

- **L7** — `class LumaLabApplication`

### `java/org/lumalab/app/MainActivity.kt` (930 lines)

- **L60** — `class MainActivity`
- **L87** — `@Composable fun LumaLabScreen`
- **L138** — `fun triggerShare`
- **L149** — `fun applyMaskShapeToSelected`
- **L159** — `fun applyMaskBezierToSelected`
- **L817** — `@Composable fun MultiPageRail`
- **L914** — `@Composable fun SmallPageActionBtn`

### `java/org/lumalab/app/engine/BitmapUtils.kt` (221 lines)

- **L18** — `object BitmapUtils`
- **L32** — `fun getCachedBitmap`
- **L48** — `fun putCachedBitmap`
- **L54** — `fun evictCache`
- **L96** — `fun decodeAssetSafe`
- **L119** — `fun decodeFileSafe`
- **L156** — `fun ensureSoftwareArgb8888`
- **L170** — `fun calculateInSampleSize`
- **L182** — `fun applyExifOrientation`
- **L207** — `fun downscaleIfNeeded`

### `java/org/lumalab/app/engine/BlendModeEngine.kt` (260 lines)

- **L13** — `object BlendModeEngine`
- **L19** — `fun toNativeBlendMode`
- **L53** — `fun requiresPixelBuffer`
- **L60** — `fun compositePixelBlend`
- **L173** — `fun blendChannel`
- **L212** — `fun lum`
- **L214** — `fun sat`
- **L216** — `fun setLum`
- **L221** — `fun clipColor`
- **L241** — `fun setSat`

### `java/org/lumalab/app/engine/BuiltInPresets.kt` (258 lines)

- **L6** — `class PosterPreset`
- **L15** — `object BuiltInPresets`

### `java/org/lumalab/app/engine/BundledAssetManager.kt` (343 lines)

- **L12** — `class AssetMediaItem`
- **L19** — `class PlabTextStyle`
- **L35** — `class PlabPreset`
- **L42** — `object BundledAssetManager`
- **L86** — `fun scanMediaFolder`
- **L109** — `fun isImageFile`
- **L114** — `fun parseTextStyles`
- **L186** — `fun parsePresets`
- **L202** — `fun plabPresetToProjectState`
- **L326** — `fun parsePlabGradientV2`
- **L338** — `fun resolveAssetFontPath`

### `java/org/lumalab/app/engine/CanvasRenderer.kt` (2016 lines)

- **L17** — `object CanvasRenderer`
- **L33** — `fun renderProject`
- **L112** — `fun buildGlobalPreviewKey`
- **L116** — `class LayerClipGroup`
- **L121** — `fun groupLayersForClipping`
- **L138** — `fun renderBaseComposition`
- **L198** — `fun drawBackgroundLayer`
- **L227** — `fun drawLayerWithBlend`
- **L248** — `fun drawClippingGroupOnCanvas`
- **L290** — `fun renderGroupsIntoBitmap`
- **L330** — `fun compositeSingleLayerOntoBitmap`
- **L367** — `fun prepareAdjustmentPreviewBitmap`
- **L405** — `fun renderCompositeForPreview`
- **L417** — `fun renderLayerThumbnail`
- **L432** — `fun renderBackgroundBitmap`
- **L444** — `fun renderLayerToBitmap`
- **L460** — `fun renderProjectThumbnail`
- **L476** — `fun mergeLayersToBitmap`
- **L528** — `fun hitTestLayer`
- **L547** — `fun drawBackground`
- **L586** — `fun drawLayer`
- **L649** — `fun buildTextureShader`
- **L679** — `fun measureTextLayerHeight`
- **L709** — `fun drawTextLayer`
- **L753** — `fun drawTextLayerDirect`
- **L897** — `fun buildStatic`
- **L972** — `class SolidColorSpan`
- **L979** — `class ShaderSpan`
- **L985** — `class CustomTypefaceSpan`
- **L991** — `fun drawTextInnerShadow`
- **L1033** — `fun drawCurvedText`
- **L1078** — `fun drawImageLayer`
- **L1256** — `fun drawShapeLayer`
- **L1297** — `fun drawShapeLayerDirect`
- **L1379** — `fun drawDrawingLayer`
- **L1455** — `fun smoothStrokePoints`
- **L1476** — `fun drawBezierLayer`
- **L1482** — `fun nx`
- **L1483** — `fun ny`
- **L1606** — `fun drawArrowLayer`
- **L1743** — `fun drawOverlayEffects`
- **L1801** — `fun buildShapePath`
- **L1878** — `fun buildGradientShader`
- **L1933** — `fun buildQuickColorMatrix`

### `java/org/lumalab/app/engine/EmbossEngine.kt` (175 lines)

- **L14** — `object EmbossEngine`
- **L60** — `fun applyEmboss`
- **L71** — `fun applyEmbossAgsl`
- **L96** — `fun applyEmbossCpu`

### `java/org/lumalab/app/engine/ExportManager.kt` (347 lines)

- **L27** — `class ExportResult`
- **L33** — `object ExportManager`
- **L36** — `fun parsePageIndices`
- **L220** — `fun createCameraTempUri`
- **L226** — `fun renderScaledBitmap`
- **L246** — `fun exportImageToMediaStore`
- **L301** — `fun savePdfDocument`
- **L339** — `fun clampDimensions`

### `java/org/lumalab/app/engine/FontManager.kt` (226 lines)

- **L16** — `object FontManager`
- **L33** — `fun listBundledFonts`
- **L46** — `fun scanAssetFontDir`
- **L67** — `fun categorizeFontFolder`
- **L83** — `fun listUserCustomFonts`
- **L100** — `fun getRecentFontKeys`
- **L105** — `fun recordRecentFont`
- **L116** — `fun importFontFromUri`
- **L145** — `fun importFontsFromFolderUri`
- **L173** — `fun getCachedBaseTypefaceOrNull`
- **L175** — `fun resolveTypeface`
- **L186** — `fun resolveBaseTypeface`
- **L214** — `fun resolveDisplayName`

### `java/org/lumalab/app/engine/MaskRenderer.kt` (192 lines)

- **L11** — `object MaskRenderer`
- **L18** — `fun drawWithMasks`
- **L50** — `fun applyShapeMask`
- **L154** — `fun applyBezierMask`

### `java/org/lumalab/app/engine/OpenCvEraseEngine.kt` (860 lines)

- **L24** — `object OpenCvEraseEngine`
- **L29** — `fun createRadialBrushMask`
- **L59** — `fun stampInterpolatedBrush`
- **L147** — `fun stampMagicBrush`
- **L237** — `fun computeSobelGradientMap`
- **L281** — `fun colorDist`
- **L472** — `fun applySelectionEraseToMask`
- **L502** — `fun buildBitmapFromMask`
- **L514** — `fun applyBrushStroke`
- **L697** — `fun injectExemplarMicroTexture`

### `java/org/lumalab/app/engine/PhotoshopFilterEngine.kt` (1198 lines)

- **L20** — `object PhotoshopFilterEngine`
- **L31** — `fun getOrRequestPreview`
- **L60** — `fun applyFilter`
- **L86** — `fun applySingleFilter`
- **L183** — `fun cvBlur`
- **L197** — `fun cvGaussian`
- **L211** — `fun cvMedian`
- **L225** — `fun applyLensBlur`
- **L277** — `fun applyMotionBlur`
- **L308** — `fun applyRadialBlur`
- **L353** — `fun applyShapeBlur`
- **L382** — `fun applySmartBlur`
- **L407** — `fun applySurfaceBlur`
- **L411** — `fun applyIrisBlur`
- **L434** — `fun applyTiltShift`
- **L461** — `fun applyRemapDistort`
- **L565** — `fun applyLiquifyOps`
- **L639** — `fun applyAddNoise`
- **L658** — `fun applyDustAndScratches`
- **L676** — `fun applyMosaic`
- **L707** — `fun applyCrystallize`
- **L747** — `fun applyHalftone`
- **L774** — `fun applyFacet`
- **L791** — `fun applyPointillize`
- **L811** — `fun applyClouds`
- **L836** — `fun buildCloudNoise`
- **L861** — `fun applyFibers`
- **L884** — `fun applyLensFlare`
- **L921** — `fun applyLightingFx`
- **L947** — `fun applyUnsharp`
- **L967** — `fun applySharpenEdges`
- **L987** — `fun applyDiffuse`
- **L1003** — `fun applyStylizeEmboss`
- **L1017** — `fun lum`
- **L1030** — `fun applyFindEdges`
- **L1040** — `fun lum`
- **L1054** — `fun applyOilPaint`
- **L1073** — `fun applySolarize`
- **L1090** — `fun applyWind`
- **L1111** — `fun applyTiles`
- **L1140** — `fun applyHighPass`
- **L1158** — `fun applyMorphology`
- **L1173** — `fun applyOffsetWrap`
- **L1187** — `fun downscale`

### `java/org/lumalab/app/engine/ProAdjustmentEngine.kt` (756 lines)

- **L21** — `object ProAdjustmentEngine`
- **L33** — `fun getOrRequestLayerPreview`
- **L80** — `fun getOrRequestGlobalPreview`
- **L117** — `fun applyLayerPipeline`
- **L138** — `fun applyEraseColorRulesSync`
- **L199** — `fun clearCache`
- **L206** — `fun computeAutoAdjustments`
- **L254** — `fun applyAdjustments`
- **L521** — `fun precomputeWheelTint`
- **L533** — `fun applyOpenCvSpatialOps`
- **L636** — `fun buildFritschCarlsonEvaluator`
- **L701** — `fun buildCurveLut`
- **L708** — `fun applyProfileToPixel`
- **L726** — `fun computeRgbHistogram`
- **L748** — `fun downscaleProxy`

### `java/org/lumalab/app/engine/ProjectSerializer.kt` (1117 lines)

- **L11** — `object ProjectSerializer`
- **L15** — `fun listSavedProjects`
- **L81** — `fun deleteProject`
- **L86** — `fun getProjectFile`
- **L90** — `fun renameProject`
- **L297** — `fun remapExtractedPaths`
- **L303** — `fun remapBg`
- **L308** — `fun remapLayers`
- **L332** — `fun toJson`
- **L362** — `fun fromJson`
- **L363** — `fun parseLayers`
- **L414** — `fun backgroundToJson`
- **L429** — `fun jsonToBackground`
- **L440** — `fun gradientToJson`
- **L459** — `fun jsonToGradient`
- **L486** — `fun shadowToJson`
- **L492** — `fun jsonToShadow`
- **L503** — `fun strokeToJson`
- **L507** — `fun jsonToStroke`
- **L516** — `fun proAdjToJson`
- **L545** — `fun jsonToProAdj`
- **L577** — `fun shapeMaskToJson`
- **L589** — `fun jsonToShapeMask`
- **L604** — `fun effectsToJson`
- **L618** — `fun jsonToEffects`
- **L632** — `fun layerToJson`
- **L809** — `fun psFilterToJson`
- **L831** — `fun jsonToPsFilter`
- **L864** — `fun jsonToLayer`

### `java/org/lumalab/app/engine/PsdAiImporter.kt` (550 lines)

- **L25** — `object PsdAiImporter`
- **L120** — `class PsdChannelInfo`
- **L121** — `class PsdLayerRecord`
- **L341** — `fun decodePsdChannel`
- **L384** — `fun decodeFlattenedPsdComposite`
- **L435** — `fun unpackBits`
- **L457** — `fun assemblePsdLayerBitmap`
- **L521** — `fun mapPsdBlendMode`

### `java/org/lumalab/app/model/LumaModels.kt` (1071 lines)

- **L5** — `class BottomTab`
- **L13** — `class TextAlignMode`
- **L17** — `class RulerUnit`
- **L27** — `class BlendCategory`
- **L36** — `class LayerBlendMode`
- **L71** — `class FilterCategory`
- **L84** — `class PhotoshopFilterType`
- **L160** — `class LiquifyWarpOp`
- **L170** — `class PhotoshopFilterConfig`
- **L177** — `fun isActive`
- **L180** — `class GradientType`
- **L184** — `class GradientStop`
- **L189** — `class GradientConfig`
- **L203** — `fun resolvedStops`
- **L208** — `class TextColorSpan`
- **L215** — `class TextFontSpan`
- **L221** — `class EraseColorRule`
- **L227** — `class ShadowConfig`
- **L235** — `class StrokeConfig`
- **L241** — `class EmbossConfig`
- **L250** — `class NormalizedRect`
- **L256** — `fun clamped`
- **L266** — `class CurvePoint`
- **L268** — `class CurveChannel`
- **L275** — `class ToneCurveConfig`
- **L281** — `fun pointsFor`
- **L288** — `fun withChannel`
- **L295** — `fun isIdentity`
- **L301** — `fun defaultCurve`
- **L310** — `class HslBand`
- **L321** — `class HslShift`
- **L326** — `fun isIdentity`
- **L329** — `class GradingWheel`
- **L334** — `fun isIdentity`
- **L337** — `class ColorGradingConfig`
- **L345** — `fun isIdentity`
- **L348** — `class ProAdjustments`
- **L400** — `fun isIdentity`
- **L412** — `fun hasFastMatrixOnly`
- **L424** — `class ShapeMaskType`
- **L434** — `class ShapeMaskConfig`
- **L446** — `class BezierMaskConfig`
- **L459** — `class ShapeType`
- **L469** — `class StrokePoint`
- **L474** — `class DrawStroke`
- **L486** — `interface CanvasBackground`
- **L487** — `class SolidColor`
- **L488** — `class Gradient`
- **L489** — `object Transparent`
- **L490** — `class Image`
- **L493** — `class GlobalEffects`
- **L507** — `class GridConfig`
- **L515** — `interface CanvasLayer`
- **L538** — `fun withTransform`
- **L546** — `fun withCommon`
- **L562** — `fun duplicateLayer`
- **L565** — `class TextLayer`
- **L644** — `class ImageLayer`
- **L704** — `class ShapeLayer`
- **L758** — `class DrawingLayer`
- **L803** — `class BezierNode`
- **L813** — `class BezierLayer`
- **L876** — `class ArrowHeadStyle`
- **L885** — `class ArrowTailStyle`
- **L893** — `class ArrowLayer`
- **L943** — `class PageState`
- **L961** — `class ProjectState`
- **L983** — `fun resolvedPages`
- **L999** — `fun pageProjectState`
- **L1016** — `class ExportPageScope`
- **L1022** — `class CanvasSizePreset`
- **L1030** — `class ExportFormat`
- **L1037** — `class ExportQuality`
- **L1047** — `class FontEntry`
- **L1054** — `class SavedProjectMeta`
- **L1063** — `class StickerPreset`

### `java/org/lumalab/app/state/LumaViewModel.kt` (1736 lines)

- **L20** — `class ToolKey`
- **L41** — `class LumaUiState`
- **L111** — `class LumaViewModel`
- **L146** — `fun activePageId`
- **L150** — `fun curUndoStack`
- **L153** — `fun curRedoStack`
- **L161** — `fun preloadBundledAssets`
- **L185** — `fun refreshLibraries`
- **L201** — `fun pushHistory`
- **L214** — `fun syncUndoFlags`
- **L220** — `fun beginGestureBatch`
- **L224** — `fun endGestureBatch`
- **L230** — `fun commitProjectChange`
- **L238** — `fun undo`
- **L248** — `fun redo`
- **L258** — `fun setActiveTab`
- **L269** — `fun toggleTool`
- **L294** — `fun applyToolDrawer`
- **L303** — `fun cancelToolDrawer`
- **L312** — `fun toggleZoomMode`
- **L328** — `fun resetZoomTo100`
- **L339** — `fun toggleAutoResetZoom`
- **L343** — `fun toggleRuler`
- **L347** — `fun setRulerUnit`
- **L351** — `fun updateZoomPercent`
- **L355** — `fun toggleGrid`
- **L359** — `fun toggleMagnetSnap`
- **L365** — `fun setGridCounts`
- **L383** — `fun addHorizontalGuide`
- **L394** — `fun addVerticalGuide`
- **L405** — `fun selectGuide`
- **L409** — `fun moveGuide`
- **L424** — `fun removeSelectedGuide`
- **L448** — `fun centerSelectedGuide`
- **L463** — `fun resetGuides`
- **L473** — `fun setLayerDrawerOpen`
- **L477** — `fun toggleLayerDrawer`
- **L481** — `fun toggleFullscreen`
- **L485** — `fun enterDrawMode`
- **L509** — `fun exitDrawMode`
- **L522** — `fun updateBrushSettings`
- **L546** — `fun setBezierEditMode`
- **L550** — `fun setBezierTextMode`
- **L559** — `fun applyBezierPathFont`
- **L571** — `fun updateSelectedTextBox`
- **L588** — `fun selectBezierNode`
- **L592** — `fun openBezierCreator`
- **L631** — `fun openArrowCreator`
- **L662** — `fun openStickerDrawer`
- **L674** — `fun commitDrawStroke`
- **L690** — `fun undoLastDrawStroke`
- **L704** — `fun selectLayer`
- **L718** — `fun addTextLayer`
- **L743** — `fun openTextEditor`
- **L747** — `fun closeTextEditor`
- **L751** — `fun updateTextContent`
- **L766** — `fun addShapeLayer`
- **L786** — `fun addImageAssetLayer`
- **L819** — `fun importImageLayer`
- **L864** — `fun commitEditedImageBitmap`
- **L891** — `fun applyColorRemoveToSelected`
- **L915** — `fun applyPlabTextStyle`
- **L932** — `fun applyPlabPreset`
- **L944** — `fun setBackgroundFromUri`
- **L958** — `fun setBackground`
- **L962** — `fun setCanvasSize`
- **L986** — `fun importTextureForSelected`
- **L1007** — `fun updateSelectedLayerTransform`
- **L1029** — `fun updateSelectedLayer`
- **L1036** — `fun updateSelectedText`
- **L1040** — `fun updateSelectedShape`
- **L1044** — `fun updateSelectedImage`
- **L1048** — `fun updateSelectedBezier`
- **L1052** — `fun updateSelectedArrow`
- **L1056** — `fun updateGlobalEffects`
- **L1062** — `fun applyFontSelection`
- **L1084** — `fun duplicateLayer`
- **L1095** — `fun openToolForLayer`
- **L1101** — `fun openProAdjust`
- **L1114** — `fun closeProAdjust`
- **L1123** — `fun toggleLayerClippingMask`
- **L1135** — `fun deleteLayer`
- **L1144** — `fun batchDeleteLayers`
- **L1154** — `fun batchMoveLayers`
- **L1165** — `fun batchToggleVisibility`
- **L1178** — `fun batchToggleLock`
- **L1190** — `fun batchScaleLayers`
- **L1206** — `fun batchRotateLayers`
- **L1219** — `fun batchAlignRelative`
- **L1250** — `fun toggleLayerVisibility`
- **L1260** — `fun toggleLayerLock`
- **L1270** — `fun bringToFront`
- **L1280** — `fun sendToBack`
- **L1291** — `fun moveLayerOrder`
- **L1305** — `fun mergeLayers`
- **L1350** — `fun applyPreset`
- **L1356** — `fun saveProject`
- **L1372** — `fun loadProject`
- **L1394** — `fun recoverAutosave`
- **L1407** — `fun togglePageRail`
- **L1411** — `fun addPage`
- **L1427** — `fun duplicateCurrentPage`
- **L1443** — `fun switchToPage`
- **L1453** — `fun deletePage`
- **L1466** — `fun movePage`
- **L1483** — `fun rotateCanvas90Step`
- **L1503** — `fun addLiquifyOp`
- **L1514** — `fun commitCropResult`
- **L1550** — `fun deleteSavedProject`
- **L1558** — `fun renameSavedProject`
- **L1566** — `fun importProjectFromFile`
- **L1580** — `fun importProjectFile`
- **L1601** — `fun importCustomFont`
- **L1616** — `fun importFontsFromFolder`
- **L1630** — `fun exportProject`
- **L1652** — `fun setDialogFlags`
- **L1702** — `fun showMessage`
- **L1706** — `fun consumeSnackbar`
- **L1710** — `fun alignSelectedRelative`

### `java/org/lumalab/app/ui/canvas/CanvasWorkspace.kt` (1332 lines)

- **L50** — `class ActiveHandle`
- **L62** — `@Composable fun CanvasWorkspace`
- **L155** — `fun canvasToScreen`
- **L249** — `fun toCanvas`
- **L254** — `fun toScreen`
- **L278** — `fun nodeScr`
- **L1134** — `fun DrawScope`
- **L1158** — `fun computeBottomCenterRotateHandle`
- **L1169** — `fun DrawScope`
- **L1187** — `fun pxToUnit`
- **L1197** — `fun unitToPx`
- **L1207** — `fun pickMajorStep`
- **L1213** — `fun fmtLabel`
- **L1299** — `fun computeLayerScreenCorners`
- **L1322** — `fun layerShapeMask`
- **L1328** — `fun layerBezierMask`

### `java/org/lumalab/app/ui/components/BottomGlassDock.kt` (2589 lines)

- **L62** — `@Composable fun BottomGlassDock`
- **L400** — `@Composable fun DualMaskPanel`
- **L514** — `@Composable fun BottomTabItem`
- **L547** — `@Composable fun ToolStripButton`
- **L581** — `@Composable fun ToolStripVectorButton`
- **L615** — `@Composable fun PresetsTabStrip`
- **L672** — `@Composable fun TextToolsStrip`
- **L741** — `@Composable fun ElementToolsStrip`
- **L849** — `@Composable fun BackgroundToolsStrip`
- **L887** — `@Composable fun EffectsToolsStrip`
- **L915** — `@Composable fun DrawModeFlatStrip`
- **L1034** — `@Composable fun ToolParameterContent`
- **L1338** — `fun setInner`
- **L1732** — `@Composable fun StickerEmojiDrawerContent`
- **L1818** — `@Composable fun BezierEditorDrawerContent`
- **L1948** — `@Composable fun ArrowEditorDrawerContent`
- **L2024** — `@Composable fun EraseColorDrawerContent`
- **L2037** — `fun updateRule`
- **L2137** — `@Composable fun TextFormatPanelContent`
- **L2147** — `fun cycleCase`
- **L2167** — `fun toggleBullets`
- **L2179** — `fun toggleNumbered`
- **L2276** — `@Composable fun FormatIconBtn`
- **L2296** — `@Composable fun BlendingModesPanelContent`
- **L2372** — `@Composable fun PosArrowBtn`
- **L2386** — `@Composable fun RelPosIconBtn`
- **L2437** — `@Composable fun EraseCtrlBox`
- **L2451** — `@Composable fun PhotoshopFilterDrawerContent`
- **L2459** — `fun categoryIcon`

### `java/org/lumalab/app/ui/components/ColorAndGradientDialogs.kt` (1300 lines)

- **L55** — `class EyedropperSource`
- **L71** — `@Composable fun CustomColorPickerDialog`
- **L332** — `@Composable fun HexColorInputDialog`
- **L428** — `@Composable fun ColorPickerGradientBar`
- **L493** — `@Composable fun HueSaturationWheel`
- **L501** — `fun handleTouch`
- **L565** — `@Composable fun CanvasEyedropperDialog`
- **L578** — `@Composable fun CanvasEyedropperDialog`
- **L751** — `fun computeImageRect`
- **L847** — `@Composable fun GradientColorDialog`
- **L866** — `fun applyDirectionPreset`
- **L1257** — `class GradientPresetPreview`
- **L1266** — `@Composable fun GradStopToolBtn`
- **L1279** — `fun DrawScope`
- **L1283** — `fun DrawScope`

### `java/org/lumalab/app/ui/components/ExportBottomSheet.kt` (314 lines)

- **L37** — `@Composable fun ExportBottomSheet`
- **L65** — `fun applyQuality`

### `java/org/lumalab/app/ui/components/FullScreenEraser.kt` (914 lines)

- **L56** — `class EraserProMode`
- **L65** — `class EraserBgStyle`
- **L73** — `class LassoShape`
- **L80** — `@Composable fun FullScreenEraserEditor`
- **L147** — `fun syncWorkingBitmapFromMask`
- **L158** — `fun pushUndoSnapshot`
- **L164** — `fun performUndo`
- **L171** — `fun performRedo`
- **L178** — `fun runAiAutoCut`
- **L308** — `fun scrToBmp`
- **L316** — `fun rawScrToBmp`
- **L816** — `@Composable fun UndoRedoCounterPair`
- **L847** — `@Composable fun SelectionActionBtn`
- **L868** — `fun androidx`
- **L888** — `fun buildNativeSelectionPath`

### `java/org/lumalab/app/ui/components/GridControlBar.kt` (87 lines)

- **L22** — `@Composable fun FloatingGridControlBar`
- **L66** — `@Composable fun GridFlatBtn`

### `java/org/lumalab/app/ui/components/LayerDrawer.kt` (805 lines)

- **L49** — `class BatchActionPanel`
- **L52** — `@Composable fun SlideOutLayerDrawer`
- **L340** — `@Composable fun DrawerBottomIconBtn`
- **L359** — `@Composable fun DrawerBottomVectorBtn`
- **L378** — `@Composable fun BatchGridPopupBtn`
- **L396** — `@Composable fun LayerItemCard`
- **L663** — `@Composable fun GridSquareIconBtn`
- **L682** — `@Composable fun LayerPopupItem`
- **L696** — `@Composable fun BatchTransformMiniDialog`
- **L778** — `@Composable fun BatchIconBtn`
- **L792** — `@Composable fun BatchIconTextChip`

### `java/org/lumalab/app/ui/components/LightroomSlider.kt` (179 lines)

- **L32** — `@Composable fun LightroomSlider`

### `java/org/lumalab/app/ui/components/LumaDialogs.kt` (2378 lines)

- **L81** — `@Composable fun PixelLabUnderlinedField`
- **L106** — `@Composable fun PixelLabDialogActions`
- **L154** — `@Composable fun TextEditDialog`
- **L227** — `interface FontListItem`
- **L229** — `class Header`
- **L232** — `class Row`
- **L247** — `@Composable fun FontPickerDialog`
- **L591** — `@Composable fun TeardropFontSelectionBar`
- **L642** — `fun drawTeardrop`
- **L664** — `@Composable fun FontPickerRow`
- **L702** — `@Composable fun StickerEmojiBrowserDialog`
- **L755** — `@Composable fun BackgroundGalleryDialog`
- **L792** — `@Composable fun TextStylesBrowserDialog`
- **L842** — `@Composable fun AsyncAssetThumbCard`
- **L870** — `class ProjectSortMode`
- **L886** — `@Composable fun ProjectBrowserDialog`
- **L1230** — `@Composable fun StorageFilePickerDialog`
- **L1403** — `@Composable fun GridSettingsDialog`
- **L1438** — `class QuoteEntry`
- **L1472** — `@Composable fun QuotesPickerDialog`
- **L1649** — `@Composable fun AboutLumaLabDialog`
- **L1683** — `@Composable fun SaveProjectDialog`
- **L1702** — `class ImageSizeUnit`
- **L1709** — `class ImageSizePresetOption`
- **L1732** — `@Composable fun ImageSizeDialog`
- **L1755** — `fun pxToUnitStr`
- **L1762** — `fun unitValToPx`
- **L1969** — `fun gcd`
- **L1980** — `class CropAspectPreset`
- **L1994** — `@Composable fun ImageCropDialog`
- **L2031** — `fun applyAspect`
- **L2362** — `@Composable fun CropBottomBtn`

### `java/org/lumalab/app/ui/components/ModernEraseScreen.kt` (604 lines)

- **L46** — `class ModernEraseMode`
- **L52** — `class ErasePin`
- **L68** — `@Composable fun ModernEraseScreen`
- **L119** — `fun pushUndo`
- **L286** — `fun scrToBmp`

### `java/org/lumalab/app/ui/components/ProAdjustSheet.kt` (1417 lines)

- **L58** — `class LrAdjustTool`
- **L69** — `class ColorSubOverlay`
- **L71** — `class LrProfileItem`
- **L91** — `@Composable fun ProAdjustOverlay`
- **L177** — `fun pushAdj`
- **L187** — `fun updateLive`
- **L194** — `fun onSliderStart`
- **L197** — `fun onSliderFinish`
- **L745** — `fun setWheel`
- **L1037** — `fun isToolEdited`
- **L1054** — `@Composable fun FullCanvasToneCurveOverlay`
- **L1204** — `@Composable fun LiveHistogramBox`
- **L1238** — `@Composable fun LrGradingTouchWheel`
- **L1246** — `fun handle`
- **L1281** — `@Composable fun LrColorChip`
- **L1318** — `@Composable fun LrDonePill`
- **L1334** — `@Composable fun LrToggleRow`
- **L1354** — `fun DrawScope`

### `java/org/lumalab/app/ui/components/ToolEditors.kt` (693 lines)

- **L55** — `fun recordRecentCustomColor`
- **L102** — `@Composable fun PixelLabSlider`
- **L241** — `@Composable fun PixelLabToggleRow`
- **L275** — `@Composable fun ColorSwatchStrip`
- **L335** — `@Composable fun ColorOrGradientSelector`
- **L587** — `@Composable fun TextSelectionRangeBar`
- **L637** — `fun drawTeardrop`
- **L659** — `@Composable fun EmbossLightDial`

### `java/org/lumalab/app/ui/components/TopGlassBar.kt` (482 lines)

- **L36** — `@Composable fun TopGlassBar`
- **L410** — `@Composable fun TopFlatIconBtn`
- **L435** — `@Composable fun FlatMenuRow`
- **L448** — `@Composable fun CompactOverflowRow`

### `java/org/lumalab/app/ui/icons/LumaLabIcons.kt` (995 lines)

- **L13** — `object LumaLabIcons`
- **L15** — `fun icon`
- **L34** — `fun filledIcon`

### `java/org/lumalab/app/ui/icons/PixelLabIcon.kt` (26 lines)

- **L13** — `@Composable fun PixelLabIcon`

### `java/org/lumalab/app/ui/theme/LumaTheme.kt` (188 lines)

- **L22** — `object LumaColors`
- **L68** — `@Composable fun LumaLabTheme`
- **L76** — `@Composable fun FlatHDivider`
- **L86** — `@Composable fun FlatVDivider`
- **L96** — `@Composable fun PixelLabDialogBox`
- **L110** — `@Composable fun PixelLabFlatButton`
- **L147** — `@Composable fun PixelLabRedCapHeader`
