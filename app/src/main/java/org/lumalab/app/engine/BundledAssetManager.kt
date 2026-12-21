package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuffXfermode
import android.graphics.PorterDuff
import android.graphics.Path
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.LruCache
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.lumalab.app.model.*
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@Immutable
data class AssetMediaItem(
    val id: String,
    val title: String,
    val thumbAssetPath: String, // e.g. "asset:asset_thumbs/typography/..."
    val fullAssetPath: String,  // e.g. "asset:typography/..."
    val category: String = "General"
)

@Immutable
data class PlabTextStyle(
    val id: String,
    val name: String,
    val thumbAssetPath: String?,
    val sampleText: String,
    val color: Int,
    val gradient: GradientConfig?,
    val stroke: StrokeConfig,
    val shadow: ShadowConfig,
    val innerShadow: ShadowConfig,
    val emboss: EmbossConfig,
    val fontKey: String?,
    val opacity: Float,
    val depth3d: Float,
    val isUserStyle: Boolean = false,
    val styleDirPath: String? = null,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val letterSpacing: Float = 0f,
    val lineSpacing: Float = 1.15f,
    val layer3d: Layer3DConfig = Layer3DConfig(),
    val shadow3dEnabled: Boolean = false,
    val shadow3dColor: Int = 0xFF000000.toInt(),
    val shadow3dOpacity: Float = 65f,
    val shadow3dBlur: Float = 12f,
    val shadow3dExpand: Float = 25f,
    val reflectionEnabled: Boolean = false,
    val reflectionOpacity: Float = 0.35f,
    val reflectionOffsetY: Float = 0f,
    val textBgColor: Int? = null,
    val textBgGradient: GradientConfig? = null,
    val textBgRadius: Float = 16f
)

@Immutable
data class PlabPreset(
    val id: String,
    val name: String,
    val thumbAssetPath: String?,
    val rawJson: String
)

object BundledAssetManager {

    private val thumbCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(BitmapUtils.assetThumbCacheSizeKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val assetIoDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(BitmapUtils.ioDecodeParallelism)
    }

    @Volatile private var cachedAssetIndex: Map<String, List<AssetMediaItem>>? = null
    @Volatile private var cachedTypography: List<AssetMediaItem>? = null
    @Volatile private var cachedStickers: List<AssetMediaItem>? = null
    @Volatile private var cachedProStickers: List<AssetMediaItem>? = null
    @Volatile private var cachedBackgrounds: List<AssetMediaItem>? = null
    @Volatile private var cachedTextStyles: List<PlabTextStyle>? = null
    @Volatile private var cachedPresets: List<PlabPreset>? = null

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            thumbCache.evictAll()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            thumbCache.trimToSize(thumbCache.maxSize() / 3)
        }
    }

    suspend fun getThumbnailBitmap(assetPath: String, maxDim: Int = 180): Bitmap? = withContext(assetIoDispatcher) {
        val key = "$assetPath@$maxDim"
        thumbCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        val bmp = if (assetPath.startsWith(BitmapUtils.ASSET_PREFIX)) {
            val rel = assetPath.removePrefix(BitmapUtils.ASSET_PREFIX)
            BitmapUtils.decodeAssetSafe(rel, maxDim)
        } else {
            BitmapUtils.decodeFileSafe(assetPath, maxDim)
        } ?: return@withContext null
        thumbCache.put(key, bmp)
        bmp
    }

    private fun loadAssetIndex(context: Context): Map<String, List<AssetMediaItem>>? {
        cachedAssetIndex?.let { return it }
        return synchronized(this) {
            cachedAssetIndex?.let { return@synchronized it }
            val raw = runCatching {
                context.assets.open("asset_index.json").bufferedReader().use { it.readText() }
            }.getOrNull() ?: return@synchronized null
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@synchronized null
            val arr = root.optJSONArray("items") ?: return@synchronized null
            val grouped = HashMap<String, MutableList<AssetMediaItem>>(4)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val tab = obj.optString("tab")
                val category = obj.optString("category", "General").ifBlank { "General" }
                val title = obj.optString("title")
                val thumbPath = obj.optString("thumbPath")
                val fullPath = obj.optString("fullPath")
                if (id.isBlank() || tab.isBlank() || fullPath.isBlank()) continue
                grouped.getOrPut(tab) { ArrayList() }.add(
                    AssetMediaItem(
                        id = id,
                        title = title.ifBlank { id.substringAfterLast('/').substringBeforeLast('.') },
                        thumbAssetPath = thumbPath.ifBlank { fullPath },
                        fullAssetPath = fullPath,
                        category = category
                    )
                )
            }
            cachedAssetIndex = grouped
            grouped
        }
    }

    private fun categoryFromRelPath(relPath: String): String {
        val parts = relPath.split("/")
        return if (parts.size >= 3) {
            parts[1]
                .replace("3D_", "")
                .replace("PRO_", "")
                .replace("LIGHT_", "")
                .replace("ELEMENTS_", "")
                .replace("Malayalam_", "")
                .replace("_", " ")
                .trim()
                .ifBlank { "General" }
        } else "General"
    }

    private fun scanRecursivePngAssets(context: Context, rootFolder: String): List<AssetMediaItem> {
        val am = context.assets
        val out = ArrayList<AssetMediaItem>()
        fun walk(dir: String) {
            val entries = runCatching { am.list(dir) }.getOrNull() ?: return
            for (name in entries.sorted()) {
                val child = if (dir.isEmpty()) name else "$dir/$name"
                val sub = runCatching { am.list(child) }.getOrNull()
                if (sub != null && sub.isNotEmpty()) {
                    walk(child)
                } else if (
                    name.endsWith(".png", ignoreCase = true) ||
                    name.endsWith(".webp", ignoreCase = true) ||
                    name.endsWith(".jpg", ignoreCase = true) ||
                    name.endsWith(".jpeg", ignoreCase = true) ||
                    name.endsWith(".svg", ignoreCase = true)
                ) {
                    if (name.equals("thumb.png", ignoreCase = true)) continue
                    val fullPath = "${BitmapUtils.ASSET_PREFIX}$child"
                    val cleanTitle = name.substringBeforeLast('.').replace('_', ' ')
                    out.add(
                        AssetMediaItem(
                            id = child,
                            title = cleanTitle,
                            thumbAssetPath = fullPath,
                            fullAssetPath = fullPath,
                            category = categoryFromRelPath(child)
                        )
                    )
                }
            }
        }
        walk(rootFolder)
        return out
    }

    suspend fun loadTypography(context: Context): List<AssetMediaItem> = withContext(assetIoDispatcher) {
        cachedTypography?.let { return@withContext it }
        val indexed = loadAssetIndex(context)?.get("typography")
        val list = if (!indexed.isNullOrEmpty()) indexed else scanRecursivePngAssets(context, "typography")
        cachedTypography = list
        list
    }

    suspend fun loadStickers(context: Context): List<AssetMediaItem> = withContext(assetIoDispatcher) {
        cachedStickers?.let { return@withContext it }
        val indexed = loadAssetIndex(context)?.get("stickers")
        val list = if (!indexed.isNullOrEmpty()) indexed else scanRecursivePngAssets(context, "3d")
        cachedStickers = list
        list
    }

    suspend fun loadProStickers(context: Context): List<AssetMediaItem> = withContext(assetIoDispatcher) {
        cachedProStickers?.let { return@withContext it }
        val indexed = loadAssetIndex(context)?.get("pro")
        val list = if (!indexed.isNullOrEmpty()) indexed else scanRecursivePngAssets(context, "pro_stickers")
        cachedProStickers = list
        list
    }

    suspend fun loadBackgrounds(context: Context): List<AssetMediaItem> = withContext(assetIoDispatcher) {
        cachedBackgrounds?.let { return@withContext it }
        val indexed = loadAssetIndex(context)?.get("backgrounds")
        val list = if (!indexed.isNullOrEmpty()) indexed else scanRecursivePngAssets(context, "backgrounds")
        cachedBackgrounds = list
        list
    }

    suspend fun loadTextStyles(context: Context): List<PlabTextStyle> = withContext(assetIoDispatcher) {
        cachedTextStyles ?: parseTextStyles(context).also { cachedTextStyles = it }
    }

    suspend fun loadPresets(context: Context): List<PlabPreset> = withContext(assetIoDispatcher) {
        cachedPresets ?: parsePresets(context).also { cachedPresets = it }
    }

    private fun scanMediaFolder(context: Context, root: String): List<AssetMediaItem> {
        val entries = runCatching { context.assets.list(root) }.getOrNull()?.sorted() ?: return emptyList()
        val list = ArrayList<AssetMediaItem>(entries.size)
        for (entry in entries) {
            val childPath = "$root/$entry"
            if (isImageFile(entry)) {
                val ap = "${BitmapUtils.ASSET_PREFIX}$childPath"
                list.add(AssetMediaItem(id = childPath, title = entry.substringBeforeLast('.'), thumbAssetPath = ap, fullAssetPath = ap))
            } else if (!entry.endsWith(".plab", true) && !entry.endsWith(".json", true)) {
                val subFiles = runCatching { context.assets.list(childPath) }.getOrNull() ?: continue
                if (subFiles.isEmpty()) continue
                val thumbName = subFiles.firstOrNull { it.startsWith("thumb", true) }
                if (thumbName != null) {
                    val fullName = subFiles.firstOrNull {
                        !it.startsWith("thumb", true) && !it.equals("deleted", true) && !it.endsWith(".plab", true)
                    } ?: thumbName
                    val fullAp = "${BitmapUtils.ASSET_PREFIX}$childPath/$fullName"
                    val thumbAp = "${BitmapUtils.ASSET_PREFIX}$childPath/$thumbName"
                    list.add(AssetMediaItem(id = childPath, title = entry, thumbAssetPath = thumbAp, fullAssetPath = fullAp))
                } else {
                    list.addAll(scanMediaFolder(context, childPath))
                }
            }
        }
        return list
    }

    private fun isImageFile(name: String): Boolean {
        val l = name.lowercase()
        return l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".webp") || l.endsWith(".svg")
    }

    /** Resolves PixelLab asset paths only if the asset actually exists in APK assets (returns null if absent). */
    private fun resolveBundledAssetImagePath(context: Context, rawAssetPath: String): String? {
        val clean = rawAssetPath.trimStart('/')
        if (clean.isBlank()) return null
        val assets = context.assets
        if (runCatching { assets.open(clean).use { true } }.getOrDefault(false)) {
            return "${BitmapUtils.ASSET_PREFIX}$clean"
        }
        val stem = clean.substringBeforeLast('.', clean)
        for (ext in listOf("webp", "png", "jpg", "jpeg")) {
            val cand = "$stem.$ext"
            if (cand != clean && runCatching { assets.open(cand).use { true } }.getOrDefault(false)) {
                return "${BitmapUtils.ASSET_PREFIX}$cand"
            }
        }
        val sub = runCatching { assets.list(clean) }.getOrNull()
        if (sub != null && sub.isNotEmpty()) {
            val fullName = sub.firstOrNull {
                !it.startsWith("thumb", true) && !it.equals("deleted", true) && !it.endsWith(".plab", true)
            } ?: sub.firstOrNull { it.startsWith("thumb", true) } ?: sub.first()
            return "${BitmapUtils.ASSET_PREFIX}$clean/$fullName"
        }
        return null
    }

    /** Crops/flips/rotates a PixelLab texture or background image according to cropInfo JSON and caches it in filesDir/images. */
    private fun applyPlabCropToPermanentFile(
        context: Context,
        srcPath: String,
        cropObj: JSONObject?
    ): String {
        // FAST_PATH_NO_CROP_BYPASS: avoid slow Bitmap decode + PNG re-encode when no actual crop is applied
        if (cropObj == null) return srcPath
        val _cL = cropObj.optDouble("cropInfoPorLeft", 0.0)
        val _cT = cropObj.optDouble("cropInfoPorTop", 0.0)
        val _cR = cropObj.optDouble("cropInfoPorRight", 100000.0)
        val _cB = cropObj.optDouble("cropInfoPorBottom", 100000.0)
        val _cCirc = cropObj.optBoolean("cropInfCirc", false)
        val _cRot = cropObj.optDouble("cropInfRot", cropObj.optDouble("cropInfoRot", 0.0))
        val _cFlipH = cropObj.optBoolean("cropInfFlipH", cropObj.optBoolean("mHbGHc", false))
        val _cFlipV = cropObj.optBoolean("cropInfFlipV", cropObj.optBoolean("n7gV4v", false))
        if (!_cCirc && !_cFlipH && !_cFlipV && kotlin.math.abs(_cRot) < 0.1 && _cL <= 100.0 && _cT <= 100.0 && _cR >= 99900.0 && _cB >= 99900.0) {
            return srcPath
        }

        val cLeft = (cropObj.optDouble("cropInfoPorLeft", 0.0) / 100000.0).toFloat().coerceIn(0f, 0.98f)
        val cTop = (cropObj.optDouble("cropInfoPorTop", 0.0) / 100000.0).toFloat().coerceIn(0f, 0.98f)
        val cRight = (cropObj.optDouble("cropInfoPorRight", 100000.0) / 100000.0).toFloat().coerceIn(cLeft + 0.01f, 1f)
        val cBottom = (cropObj.optDouble("cropInfoPorBottom", 100000.0) / 100000.0).toFloat().coerceIn(cTop + 0.01f, 1f)
        val rot = _cRot.toFloat()
        val flipH = _cFlipH
        val flipV = _cFlipV

        val needsTransform = cLeft > 0.005f || cTop > 0.005f || cRight < 0.995f || cBottom < 0.995f ||
            abs(rot) > 0.5f || flipH || flipV || _cCirc
        if (!needsTransform) return srcPath

        return runCatching {
            val sig = "${srcPath}|${cLeft}_${cTop}_${cRight}_${cBottom}_${rot}_${flipH}_${flipV}_${_cCirc}".hashCode().toUInt().toString(16)
            val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
            val outFile = File(imagesDir, "plp_crop_$sig.webp")
            if (outFile.exists() && outFile.length() > 128L) return@runCatching outFile.absolutePath

            val rawBmp: Bitmap? = if (srcPath.startsWith(BitmapUtils.ASSET_PREFIX)) {
                val rel = srcPath.removePrefix(BitmapUtils.ASSET_PREFIX)
                run {
        val bOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(rel).use { BitmapFactory.decodeStream(it, null, bOpts) }
        var sample = 1
        val maxD = maxOf(bOpts.outWidth, bOpts.outHeight)
        while (maxD / sample > 1024) sample *= 2
        val dOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.assets.open(rel).use { BitmapFactory.decodeStream(it, null, dOpts) }
    }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(srcPath, boundsOpts)
                val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                var sample = 1
                while (maxSide / sample > 2048) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(srcPath, opts)
            }
            if (rawBmp == null || rawBmp.width <= 0 || rawBmp.height <= 0) return@runCatching srcPath

            val sx = (cLeft * rawBmp.width).roundToInt().coerceIn(0, rawBmp.width - 1)
            val sy = (cTop * rawBmp.height).roundToInt().coerceIn(0, rawBmp.height - 1)
            val sw = ((cRight - cLeft) * rawBmp.width).roundToInt().coerceIn(1, rawBmp.width - sx)
            val sh = ((cBottom - cTop) * rawBmp.height).roundToInt().coerceIn(1, rawBmp.height - sy)

            val m = Matrix()
            if (flipH || flipV) m.postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
            if (abs(rot) > 0.5f) m.postRotate(rot)

            val cropped = Bitmap.createBitmap(rawBmp, sx, sy, sw, sh, m, true)
            if (cropped !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()
            val finalBmp = if (_cCirc) {
                val cw = cropped.width.coerceAtLeast(1)
                val ch = cropped.height.coerceAtLeast(1)
                val circ = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
                val cc = Canvas(circ)
                val circlePath = android.graphics.Path().apply {
                    addOval(android.graphics.RectF(0f, 0f, cw.toFloat(), ch.toFloat()), android.graphics.Path.Direction.CW)
                }
                cc.clipPath(circlePath)
                cc.drawBitmap(cropped, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                if (!cropped.isRecycled) cropped.recycle()
                circ
            } else cropped
            FileOutputStream(outFile).use {
                val fmt = if (android.os.Build.VERSION.SDK_INT >= 30) {
                    if (_cCirc) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                }
                finalBmp.compress(fmt, 94, it)
            }
            if (!finalBmp.isRecycled) finalBmp.recycle()
            outFile.absolutePath
        }.getOrDefault(srcPath)
    }

    private fun parseTextStyles(context: Context): List<PlabTextStyle> {
        val dirs = runCatching { context.assets.list("textstyles") }.getOrNull()?.sorted() ?: return emptyList()
        val out = ArrayList<PlabTextStyle>(dirs.size)
        for (dir in dirs) {
            val base = "textstyles/$dir"
            val files = runCatching { context.assets.list(base) }.getOrNull() ?: continue
            if ("deleted" in files) continue
            if ("data.plab" !in files) continue
            val raw = runCatching {
                context.assets.open("$base/data.plab").bufferedReader().use { it.readText() }
            }.getOrNull() ?: continue
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: continue

            val thumb = if ("thumb" in files) "${BitmapUtils.ASSET_PREFIX}$base/thumb"
            else files.firstOrNull { it.startsWith("thumb", true) }?.let { "${BitmapUtils.ASSET_PREFIX}$base/$it" }

            out.add(
                parseTextStyleFromJson(
                    context = context,
                    id = dir,
                    name = dir,
                    thumbPath = thumb,
                    json = json,
                    presetRootDir = null,
                    isUserStyle = false,
                    styleDirPath = null
                )
            )
        }
        return out
    }

    private fun sortedIntervalObjects(parent: JSONObject?): List<JSONObject> {
        if (parent == null || parent.length() == 0) return emptyList()
        val entries = ArrayList<Pair<Int, JSONObject>>(parent.length())
        val it = parent.keys()
        while (it.hasNext()) {
            val k = it.next()
            val obj = parent.optJSONObject(k) ?: continue
            val num = Regex("(\\d+)$").find(k)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
            entries.add(num to obj)
        }
        return entries.sortedBy { it.first }.map { it.second }
    }

    private fun intervalFlagEnabled(parent: JSONObject?): Boolean {
        val list = sortedIntervalObjects(parent)
        if (list.isEmpty()) return false
        var enabled = false
        for (sub in list) {
            val s = sub.optInt("textsIntervalsStart", 0)
            val e = sub.optInt("textsIntervalsEnd", 0)
            if (e > s) {
                enabled = sub.optBoolean("textsIntervalsBool", true)
            } else if (sub.has("textsIntervalsBool")) {
                enabled = sub.optBoolean("textsIntervalsBool", false)
            }
        }
        return enabled
    }

    /** Shared PixelLab text-style parser used by both bundled Sample styles and user My Styles. */
    fun parseTextStyleFromJson(
        context: Context,
        id: String,
        name: String,
        thumbPath: String?,
        json: JSONObject,
        presetRootDir: File? = null,
        isUserStyle: Boolean = false,
        styleDirPath: String? = null
    ): PlabTextStyle {
        val fillType = json.optInt("textTextFillType", 1)
        val colorIntervals = sortedIntervalObjects(json.optJSONObject("textTextColor"))
        val rawSolidColor = (colorIntervals.firstOrNull { it.optInt("textsIntervalsEnd", 0) > it.optInt("textsIntervalsStart", 0) } ?: colorIntervals.firstOrNull())?.optInt("textsIntervalsColor", 0xFFFFFFFF.toInt())
            ?: 0xFFFFFFFF.toInt()
        val solidColor = if ((rawSolidColor ushr 24) == 0) 0xFFFFFFFF.toInt() else rawSolidColor
        val grad = if (fillType == 2) parsePlabGradientV2(json.optString("textTextGradientV2")) else null

        val stroke = StrokeConfig(
            enabled = json.optBoolean("textStrokeEnabled", false),
            color = json.optInt("textStrokeColor", 0xFF000000.toInt()),
            width = json.optString("textStrokeWidth", "4.0").toFloatOrNull()
                ?: json.optDouble("textStrokeWidth", 4.0).toFloat()
        )
        val outer = ShadowConfig(
            enabled = json.optBoolean("textOuterEnabled", false),
            color = json.optInt("textOuterColor", 0xAA000000.toInt()),
            blurRadius = json.optString("textOuterRadius", "8.0").toFloatOrNull()
                ?: json.optDouble("textOuterRadius", 8.0).toFloat(),
            offsetX = json.optDouble("textOuterDx", 3.0).toFloat(),
            offsetY = json.optDouble("textOuterDy", 3.0).toFloat()
        )
        val inner = ShadowConfig(
            enabled = json.optBoolean("textInnerEnabled", false),
            color = json.optInt("textInnerColor", 0xAA000000.toInt()),
            blurRadius = json.optString("textInnerRadius", "8.0").toFloatOrNull()
                ?: json.optDouble("textInnerRadius", 8.0).toFloat(),
            offsetX = json.optString("textInnerDx", "0.0").toFloatOrNull()
                ?: json.optDouble("textInnerDx", 0.0).toFloat(),
            offsetY = json.optString("textInnerDy", "0.0").toFloatOrNull()
                ?: json.optDouble("textInnerDy", 0.0).toFloat()
        )
        val emboss = EmbossConfig(
            enabled = json.optBoolean("textEmbossEnabled", false),
            lightAngle = json.optDouble("textEmbossLightAngle", 90.0).toFloat(),
            intensity = (json.optDouble("textEmbossIntensity", 60.0) / 100.0).toFloat().coerceIn(0.1f, 1f),
            ambient = (json.optDouble("textEmbossAmbient", 50.0) / 100.0).toFloat().coerceIn(0.1f, 1f),
            specular = (json.optDouble("textEmbossHardness", 40.0) / 100.0).toFloat().coerceIn(0.1f, 1f),
            bevel = (json.optDouble("textEmbossBevel", 45.0) / 100.0).toFloat().coerceIn(0.05f, 1f)
        )
        val threeDEnabled = json.optBoolean("textThreeDEnabled", false)
        val threeDDepth = json.optDouble("textThreeDDepth", 12.0).toFloat().coerceIn(0f, 100f)
        val layer3d = parsePlabLayer3D(json, "textThreeD", threeDEnabled, threeDDepth)

        val fontIntervals = sortedIntervalObjects(json.optJSONObject("textTextFont"))
        val fontRel = (fontIntervals.firstOrNull { it.optInt("textsIntervalsEnd", 0) > it.optInt("textsIntervalsStart", 0) } ?: fontIntervals.firstOrNull())?.optString("textsIntervalsFont", "")
        val resolvedFontKey = resolveFontRef(context, fontRel, presetRootDir)

        val bgEnabled = json.optBoolean("textBgEnabled", false)
        val bgFillType = json.optInt("textBgFillType", 1)
        val rawBgCol = json.optInt("textBgColor", 0x00000000)
        val textBgColor = if (bgEnabled && bgFillType != 2 && (rawBgCol ushr 24) > 10) rawBgCol else null
        val textBgGrad = if (bgEnabled && bgFillType == 2) parsePlabGradientV2(json.optString("textBgGradientV2")) else null

        val boldInt = if (json.has("textBold")) intervalFlagEnabled(json.optJSONObject("textBold")) else false
        val italicInt = intervalFlagEnabled(json.optJSONObject("textItalic"))
        val underInt = intervalFlagEnabled(json.optJSONObject("textUnder"))

        val rawTextSize = (json.optString("textTextSize", "").toFloatOrNull()
            ?: json.optDouble("textTextSize", 48.0).toFloat()).coerceAtLeast(10f)
        val rawLineSp = json.optDouble("textLineSpacing", 0.0).toFloat()
        val computedLineSpacing = (1.05f + rawLineSp / (rawTextSize * 1.15f)).coerceIn(0.68f, 3.0f)

        val isWordSpacing = json.optBoolean("tLSWrds", false)
        val rawLetterSp = json.optDouble("textLetterSpacing", 0.0).toFloat()
        val computedLetterSpacing = if (isWordSpacing) 0f else (rawLetterSp / 100f).coerceIn(-0.18f, 1.5f)

        val rawOpacityPct = json.optDouble("textOpacity", 100.0).toFloat()
        val safeOpacity = if (rawOpacityPct.isFinite()) (rawOpacityPct / 100f).coerceIn(0f, 1f) else 1f
        return PlabTextStyle(
            id = id,
            name = name,
            thumbAssetPath = thumbPath,
            sampleText = json.optString("textTextString", name).trim().ifBlank { name },
            color = solidColor,
            gradient = grad,
            stroke = stroke,
            shadow = outer,
            innerShadow = inner,
            emboss = emboss,
            fontKey = resolvedFontKey,
            opacity = safeOpacity,
            depth3d = if (threeDEnabled) threeDDepth else 0f,
            isUserStyle = isUserStyle,
            styleDirPath = styleDirPath,
            isBold = boldInt,
            isItalic = italicInt,
            isUnderline = underInt,
            letterSpacing = computedLetterSpacing,
            lineSpacing = computedLineSpacing,
            layer3d = layer3d,
            shadow3dEnabled = json.optBoolean("textThreeDShadowEnabled", false),
            shadow3dColor = json.optInt("textThreeDShadowColor", 0xFF000000.toInt()),
            shadow3dOpacity = json.optDouble("textThreeDShadowTransparency", 65.0).toFloat().coerceIn(0f, 100f),
            shadow3dBlur = json.optDouble("textThreeDShadowBlur", 12.0).toFloat().coerceIn(0f, 35f),
            shadow3dExpand = json.optDouble("textThreeDShadowExpand", 25.0).toFloat().coerceIn(0f, 100f),
            reflectionEnabled = json.optBoolean("textReflectionEnabled", false),
            reflectionOpacity = (json.optDouble("textReflectionOpacity", 35.0) / 100.0).toFloat().coerceIn(0.05f, 1f),
            reflectionOffsetY = json.optDouble("textReflectionOffset", 0.0).toFloat(),
            textBgColor = textBgColor,
            textBgGradient = textBgGrad,
            textBgRadius = json.optDouble("textBgBorderRadius", 16.0).toFloat().coerceIn(0f, 100f)
        )
    }

    private fun parsePresets(context: Context): List<PlabPreset> {
        val dirs = runCatching { context.assets.list("presets") }.getOrNull()?.sorted() ?: return emptyList()
        val out = ArrayList<PlabPreset>(dirs.size)
        for (dir in dirs) {
            val base = "presets/$dir"
            val files = runCatching { context.assets.list(base) }.getOrNull() ?: continue
            if ("deleted" in files || "data.plab" !in files) continue
            val raw = runCatching {
                context.assets.open("$base/data.plab").bufferedReader().use { it.readText() }
            }.getOrNull() ?: continue
            val thumb = if ("thumb" in files) "${BitmapUtils.ASSET_PREFIX}$base/thumb" else null
            out.add(PlabPreset(id = dir, name = dir, thumbAssetPath = thumb, rawJson = raw))
        }
        return out
    }

    fun plabPresetToProjectState(
        context: Context,
        preset: PlabPreset,
        presetRootDir: File? = null
    ): ProjectState {
        val json = runCatching { JSONObject(preset.rawJson) }.getOrNull()
            ?: return ProjectState(projectName = preset.name)

        val bundle = json.optJSONObject("objectsBundle")
        val idsArr = json.optJSONArray("objectsIds")

        // Support single-object PixelLab TextStyle (.pst / textstyles/*/data.plab)
        if (bundle == null && (json.has("textTextString") || json.has("textTextColor") || json.has("textTextFont"))) {
            val txt = json.optString("textTextString", "").ifBlank { preset.name.ifBlank { "Sample Text" } }
            val parsedStyle = parseTextStyleFromJson(context, preset.id, txt, preset.thumbAssetPath, json, presetRootDir)
            val cw = 1080
            val ch = 1080
            val fSize = (json.optDouble("textTextSize", 110.0).toFloat()).coerceIn(24f, 480f)
            val layer = TextLayer(
                id = UUID.randomUUID().toString(),
                name = txt.lineSequence().firstOrNull()?.take(18) ?: "Text",
                x = cw / 2f,
                y = ch / 2f,
                width = cw * 0.8f,
                height = fSize * 1.5f,
                opacity = parsedStyle.opacity,
                text = txt,
                fontKey = parsedStyle.fontKey ?: "system:sans-bold",
                fontSize = fSize,
                color = parsedStyle.color,
                gradient = parsedStyle.gradient,
                isBold = parsedStyle.isBold,
                isItalic = parsedStyle.isItalic,
                isUnderline = parsedStyle.isUnderline,
                lineSpacing = parsedStyle.lineSpacing,
                letterSpacing = parsedStyle.letterSpacing,
                stroke = parsedStyle.stroke,
                shadow = parsedStyle.shadow,
                innerShadow = parsedStyle.innerShadow,
                emboss = parsedStyle.emboss,
                textBgColor = parsedStyle.textBgColor,
                textBgGradient = parsedStyle.textBgGradient,
                textBgRadius = parsedStyle.textBgRadius,
                is3dTextEnabled = parsedStyle.layer3d.enabled,
                is3dOblique = parsedStyle.layer3d.isOblique,
                depth3d = parsedStyle.layer3d.depth,
                obliqueAngle3d = parsedStyle.layer3d.obliqueAngle,
                darken3d = parsedStyle.layer3d.darken,
                color3dMode = parsedStyle.layer3d.colorMode,
                color3d = parsedStyle.layer3d.color,
                gradient3d = parsedStyle.layer3d.gradient,
                rotate3dX = parsedStyle.layer3d.rotateX,
                rotate3dY = parsedStyle.layer3d.rotateY,
                rotate3dZ = parsedStyle.layer3d.rotateZ,
                light3dEnabled = parsedStyle.layer3d.lightEnabled,
                light3dAngle = parsedStyle.layer3d.lightAngle,
                light3dIntensity = parsedStyle.layer3d.lightIntensity,
                light3dShadow = parsedStyle.layer3d.lightShadow,
                light3dSpecular = parsedStyle.layer3d.lightSpecular,
                shadow3dEnabled = parsedStyle.shadow3dEnabled,
                shadow3dColor = parsedStyle.shadow3dColor,
                shadow3dOpacity = parsedStyle.shadow3dOpacity,
                shadow3dBlur = parsedStyle.shadow3dBlur,
                shadow3dExpand = parsedStyle.shadow3dExpand,
                reflectionEnabled = parsedStyle.reflectionEnabled,
                reflectionOpacity = parsedStyle.reflectionOpacity,
                reflectionOffsetY = parsedStyle.reflectionOffsetY
            )
            return ProjectState(
                projectId = UUID.randomUUID().toString(),
                projectName = preset.name,
                canvasWidth = cw,
                canvasHeight = ch,
                background = CanvasBackground.SolidColor(0xFF101522.toInt()),
                layers = listOf(layer),
                selectedLayerId = layer.id
            )
        }

        val orderedKeys = buildList {
            if (idsArr != null && idsArr.length() > 0) {
                for (i in 0 until idsArr.length()) {
                    val k = idsArr.optString(i)
                    if (k.isNotBlank()) add(k)
                }
            } else if (bundle != null) {
                val keysList = mutableListOf<String>()
                val it = bundle.keys()
                while (it.hasNext()) keysList.add(it.next())
                keysList.sortBy { k -> Regex("(\\d+)$").find(k)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE }
                addAll(keysList)
            }
        }

        // Find fallback container dimensions from objects if bgWidth/bgHeight are tiny ratio tokens (e.g. 9x14)
        var firstOldW = 0f
        var firstOldH = 0f
        if (bundle != null) {
            for (k in orderedKeys) {
                val o = bundle.optJSONObject(k) ?: continue
                val ow = o.optDouble("shapeOldContainerWidth", 0.0).toFloat()
                val oh = o.optDouble("shapeOldContainerHeight", 0.0).toFloat()
                if (ow > 10f && oh > 10f) {
                    firstOldW = ow
                    firstOldH = oh
                    break
                }
            }
        }

        val bgW = json.optDouble("bgWidth", 0.0).toFloat()
        val bgH = json.optDouble("bgHeight", 0.0).toFloat()
        val actW = json.optDouble("bgActualWidth", 0.0).toFloat()
        val actH = json.optDouble("bgActualHeight", 0.0).toFloat()

        val preferActual = actW >= 480f && actH >= 480f
        val rawW = when {
            preferActual -> actW
            bgW > 0f && bgH > 0f -> bgW
            actW > 0f && actH > 0f -> actW
            firstOldW > 0f && firstOldH > 0f -> firstOldW
            else -> 1080f
        }
        val rawH = when {
            preferActual -> actH
            bgW > 0f && bgH > 0f -> bgH
            actW > 0f && actH > 0f -> actH
            firstOldW > 0f && firstOldH > 0f -> firstOldH
            else -> 1080f
        }
        val aspect = (rawW / rawH).coerceIn(0.1f, 10f)
        val (canvasW, canvasH) = when {
            rawW in 480f..2048f && rawH in 480f..2048f -> rawW.roundToInt() to rawH.roundToInt()
            firstOldW in 480f..2048f && firstOldH in 480f..2048f && abs((firstOldW / firstOldH) - aspect) < 0.03f ->
                firstOldW.roundToInt() to firstOldH.roundToInt()
            aspect >= 1f -> {
                val tw = if (rawW < 480f) 1440 else rawW.roundToInt().coerceIn(720, 2048)
                val th = (tw / aspect).roundToInt().coerceIn(100, 2048)
                tw to th
            }
            else -> {
                val th = if (rawH < 480f) 1440 else rawH.roundToInt().coerceIn(720, 2048)
                val tw = (th * aspect).roundToInt().coerceIn(100, 2048)
                tw to th
            }
        }
        val canvasAspect = canvasW.toFloat() / canvasH.coerceAtLeast(1).toFloat()

        val bgType = json.optInt("bgType", 1)
        val bgPhotoSrc = json.optJSONObject("bgPhotoSrc")
        val bgPhotoCrop = json.optJSONObject("bgPhotoCrop")
        val imgSrcPath = bgPhotoSrc?.optString("imgSrcPath", "") ?: ""
        val imgSourceType = bgPhotoSrc?.optString("imgSrcSourceType", "") ?: ""

        val bg: CanvasBackground = when {
            bgType == 4 && imgSourceType == "assets" && imgSrcPath.isNotBlank() -> {
                val resolvedAsset = resolveBundledAssetImagePath(context, imgSrcPath)
                if (resolvedAsset != null) {
                    CanvasBackground.Image(applyPlabCropToPermanentFile(context, resolvedAsset, bgPhotoCrop))
                } else {
                    CanvasBackground.SolidColor(json.optInt("bgColor", 0xFF101522.toInt()))
                }
            }
            bgType == 4 && imgSrcPath.isNotBlank() -> {
                val resolved = PixelLabStorage.resolvePixelLabResourceFile(imgSrcPath, presetRootDir)
                if (resolved != null) {
                    CanvasBackground.Image(applyPlabCropToPermanentFile(context, resolved.absolutePath, bgPhotoCrop))
                } else {
                    CanvasBackground.SolidColor(json.optInt("bgColor", 0xFF101522.toInt()))
                }
            }
            bgType == 3 -> {
                val g = parsePlabGradientV2(json.optString("bgGradientV2"))
                if (g != null) CanvasBackground.Gradient(g) else CanvasBackground.SolidColor(0xFF101522.toInt())
            }
            bgType == 2 -> CanvasBackground.Transparent
            else -> CanvasBackground.SolidColor(json.optInt("bgColor", 0xFF101522.toInt()))
        }

        val effects = GlobalEffects(
            proAdjustments = ProAdjustments(
                exposure = (json.optDouble("effectBrightnessVal", 0.0).toFloat() * 0.45f).coerceIn(-100f, 100f),
                contrast = json.optDouble("effectContrastVal", 0.0).toFloat().coerceIn(-100f, 100f),
                saturation = json.optDouble("effectSaturationVal", 0.0).toFloat().coerceIn(-100f, 100f),
                hue = json.optDouble("effectHueVal", 0.0).toFloat().coerceIn(-180f, 180f)
            ),
            vignetteEnabled = json.optBoolean("effectVignetteEnabled", false),
            vignetteIntensity = (json.optDouble("effectVignetteAlpha", 170.0) / 255.0).toFloat().coerceIn(0f, 1f),
            noiseEnabled = json.optBoolean("effectNoiseEnabled", false),
            noiseIntensity = (json.optDouble("effectNoiseAlpha", 50.0) / 255.0).toFloat().coerceIn(0f, 1f),
            stripesEnabled = json.optBoolean("effectStripesEnabled", false),
            stripesIntensity = (json.optDouble("effectStripesAlpha", 90.0) / 255.0).toFloat().coerceIn(0f, 1f),
            canvasRotation = json.optDouble("bgRotation", 0.0).toFloat()
        )

        val layers = mutableListOf<CanvasLayer>()
        if (bundle != null && orderedKeys.isNotEmpty()) {
            for (objKey in orderedKeys) {
                runCatching {
                    val obj = bundle.optJSONObject(objKey) ?: return@runCatching
                    val rawOldW = obj.optDouble("shapeOldContainerWidth", canvasW.toDouble()).toFloat().coerceAtLeast(1f)
                    val rawOldH = obj.optDouble("shapeOldContainerHeight", canvasH.toDouble()).toFloat().coerceAtLeast(1f)

                    // Critical PixelLab fix: when keyboard/bottom sheet was open while saving, PixelLab writes a shrunk
                    // shapeOldContainerHeight (e.g. 687 instead of 1320) while coordinates remain in uniform canvasAspect space!
                    val oldAspect = rawOldW / rawOldH
                    val (effOldW, effOldH) = if (abs(oldAspect - canvasAspect) / canvasAspect > 0.04f) {
                        val expectedHFromW = rawOldW / canvasAspect
                        if (rawOldH < expectedHFromW * 0.96f) {
                            rawOldW to expectedHFromW
                        } else {
                            (rawOldH * canvasAspect) to rawOldH
                        }
                    } else {
                        rawOldW to rawOldH
                    }
                    val sx = canvasW.toFloat() / effOldW
                    val sy = canvasH.toFloat() / effOldH
                    val uniformScale = (sx + sy) * 0.5f

                    val hidden = obj.optBoolean("objectHidden", false)
                    val locked = obj.optBoolean("objectLocked", false)

                    if (obj.has("textTextString")) {
                        val txt = obj.optString("textTextString", "Text")
                        val rawSize = obj.optString("textTextSize", "64.0").toFloatOrNull()
                            ?: obj.optDouble("textTextSize", 64.0).toFloat()
                        val fSize = (rawSize * uniformScale).coerceIn(4f, 1200f)
                        val parsedStyle = parseTextStyleFromJson(context, objKey, txt, null, obj, presetRootDir)
                        val scaledStroke = parsedStyle.stroke.copy(width = parsedStyle.stroke.width * uniformScale)
                        val scaledShadow = parsedStyle.shadow.copy(
                            blurRadius = parsedStyle.shadow.blurRadius * uniformScale,
                            offsetX = parsedStyle.shadow.offsetX * uniformScale,
                            offsetY = parsedStyle.shadow.offsetY * uniformScale
                        )
                        val scaledInner = parsedStyle.innerShadow.copy(
                            blurRadius = parsedStyle.innerShadow.blurRadius * uniformScale,
                            offsetX = parsedStyle.innerShadow.offsetX * uniformScale,
                            offsetY = parsedStyle.innerShadow.offsetY * uniformScale
                        )

                        val alignInt = obj.optInt("textAlignment", 1)
                        val alignMode = when {
                            obj.optBoolean("textJustify", false) -> TextAlignMode.JUSTIFY
                            alignInt == 0 -> TextAlignMode.LEFT
                            alignInt == 1 -> TextAlignMode.CENTER
                            alignInt == 2 -> TextAlignMode.RIGHT
                            (alignInt and 0x07) == 3 -> TextAlignMode.LEFT
                            (alignInt and 0x07) == 5 -> TextAlignMode.RIGHT
                            else -> TextAlignMode.CENTER
                        }

                        val resolvedFont = parsedStyle.fontKey?.takeIf { key -> !key.startsWith("file:") || File(key.removePrefix("file:")).exists() } ?: FontManager.resolveFallbackFontForText(context, txt, parsedStyle.isBold)
                        val maxW = obj.optDouble("textMaxWidth", -1.0).toFloat()
                        val measuredPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = FontManager.resolveTypeface(resolvedFont, parsedStyle.isBold, parsedStyle.isItalic)
                            textSize = fSize
                            isUnderlineText = parsedStyle.isUnderline
                            letterSpacing = if (CanvasRenderer.isCursiveRtlScript(txt)) 0f else parsedStyle.letterSpacing
                        }
                        val layoutAlign = CanvasRenderer.resolveStaticLayoutAlignment(txt, alignMode)
                        val safeTxt = txt.ifEmpty { " " }
                        val availW = if (maxW > 1f) {
                            (maxW * sx).roundToInt().coerceAtLeast(16)
                        } else {
                            (canvasW * 6).coerceAtLeast(4096)
                        }
                        val staticLayout = StaticLayout.Builder.obtain(safeTxt, 0, safeTxt.length, measuredPaint, availW)
                            .setAlignment(layoutAlign)
                            .setLineSpacing(0f, parsedStyle.lineSpacing)
                            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                            .setIncludePad(true)
                            .build()
                        val maxLineW = (0 until staticLayout.lineCount).maxOfOrNull { staticLayout.getLineWidth(it) } ?: fSize
                        val measuredSingleLineW = measuredPaint.measureText(safeTxt)
                        val boxW = if (maxW > 1f) {
                            (maxW * sx).coerceAtLeast(16f)
                        } else {
                            (maxOf(maxLineW, measuredSingleLineW) + 24f).coerceAtLeast(fSize * 0.6f)
                        }

                        val padBgL = obj.optDouble("textBgPaddingLeft", 0.0).toFloat() * sx
                        val padBgR = obj.optDouble("textBgPaddingRight", 0.0).toFloat() * sx
                        val padBgT = obj.optDouble("textBgPaddingTop", 0.0).toFloat() * sy
                        val padBgB = obj.optDouble("textBgPaddingBottom", 0.0).toFloat() * sy

                        val textTexEnabled = if (obj.has("textTextureEnabled")) obj.optBoolean("textTextureEnabled", true) else true
                        val texObj = obj.optJSONObject("textTextureImageSrc")
                        val texCropObj = obj.optJSONObject("textTextureImageCropInfo")
                        val texRawPath = if (textTexEnabled) (texObj?.optString("imgSrcPath", "") ?: "") else ""
                        val texType = texObj?.optString("imgSrcSourceType", "") ?: ""
                        val resolvedTextTexRaw = if (texRawPath.isNotBlank() && texRawPath != "misc/empty") {
                            when {
                                texType == "assets" || texType == "sticker" -> resolveBundledAssetImagePath(context, texRawPath)
                                else -> PixelLabStorage.resolvePixelLabResourceFile(texRawPath, presetRootDir)?.absolutePath
                            }
                        } else null
                        val resolvedTextTex = resolvedTextTexRaw?.let { applyPlabCropToPermanentFile(context, it, texCropObj) }
                        val rawTxtTexScale = obj.optDouble("textTextureScale", 10.0).toFloat()
                        val texScale = if (obj.has("lumalabTextureScale")) {
                            obj.optDouble("lumalabTextureScale", 1.0).toFloat().coerceIn(0.2f, 4f)
                        } else {
                            (if (rawTxtTexScale > 20f) rawTxtTexScale / 100f else rawTxtTexScale / 10f).coerceIn(0.2f, 4f)
                        }
                        val texMaintainRatio = obj.optBoolean("textTextureMaintainAspect", false)

                        val textColorSpans = parsePlabColorIntervals(obj.optJSONObject("textTextColor"))
                        val textFontSpans = parsePlabFontIntervals(context, obj.optJSONObject("textTextFont"), presetRootDir)

                        val textPersp = if (obj.optBoolean("textPerEn", false)) {
                            val cand = PerspectiveConfig(
                                enabled = true,
                                tlX = (obj.optDouble("textPerP1X", 0.0) / 1000.0).toFloat(),
                                tlY = (obj.optDouble("textPerP1Y", 0.0) / 1000.0).toFloat(),
                                trX = (obj.optDouble("textPerP2X", 1000.0) / 1000.0).toFloat(),
                                trY = (obj.optDouble("textPerP2Y", 0.0) / 1000.0).toFloat(),
                                brX = (obj.optDouble("textPerP3X", 1000.0) / 1000.0).toFloat(),
                                brY = (obj.optDouble("textPerP3Y", 1000.0) / 1000.0).toFloat(),
                                blX = (obj.optDouble("textPerP4X", 0.0) / 1000.0).toFloat(),
                                blY = (obj.optDouble("textPerP4Y", 1000.0) / 1000.0).toFloat()
                            )
                            if (PerspectiveWarpEngine.isValidQuad(cand)) cand else PerspectiveConfig()
                        } else PerspectiveConfig()

                        val draftLayer = TextLayer(
                            id = UUID.randomUUID().toString(),
                            name = txt.lineSequence().firstOrNull()?.take(18) ?: "Text",
                            x = canvasW / 2f,
                            y = canvasH / 2f,
                            width = boxW,
                            height = staticLayout.height.toFloat().coerceAtLeast(fSize * 1.15f),
                            rotation = obj.optString("textRotation", "0").toFloatOrNull()
                                ?: obj.optDouble("textRotation", 0.0).toFloat(),
                            rotateX = obj.optDouble("textRotationX", 0.0).toFloat(),
                            rotateY = obj.optDouble("textRotationY", 0.0).toFloat(),
                            perspective = textPersp,
                            opacity = parsedStyle.opacity,
                            isVisible = !hidden,
                            isLocked = locked,
                            text = txt,
                            fontKey = resolvedFont,
                            colorSpans = textColorSpans,
                            fontSpans = textFontSpans,
                            texturePath = resolvedTextTex,
                            textureScale = texScale,
                            textureMaintainRatio = texMaintainRatio,
                            fontSize = fSize,
                            color = parsedStyle.color,
                            gradient = parsedStyle.gradient,
                            isBold = parsedStyle.isBold,
                            isItalic = parsedStyle.isItalic,
                            isUnderline = parsedStyle.isUnderline,
                            alignment = alignMode,
                            verticalAlignment = TextVerticalAlign.TOP,
                            autoLeading = false,
                            lineSpacing = parsedStyle.lineSpacing,
                            letterSpacing = parsedStyle.letterSpacing,
                            paddingH = 0f,
                            paddingV = 0f,
                            paddingLeft = padBgL.coerceAtLeast(0f),
                            paddingRight = padBgR.coerceAtLeast(0f),
                            paddingTop = padBgT.coerceAtLeast(0f),
                            paddingBottom = padBgB.coerceAtLeast(0f),
                            stroke = scaledStroke,
                            shadow = scaledShadow,
                            innerShadow = scaledInner,
                            emboss = parsedStyle.emboss,
                            curveAngle = obj.optDouble("textTextCurve", 0.0).toFloat(),
                            textBgColor = parsedStyle.textBgColor,
                            textBgGradient = parsedStyle.textBgGradient,
                            textBgRadius = parsedStyle.textBgRadius * uniformScale,
                            is3dTextEnabled = parsedStyle.layer3d.enabled,
                            is3dOblique = parsedStyle.layer3d.isOblique,
                            depth3d = parsedStyle.layer3d.depth,
                            obliqueAngle3d = parsedStyle.layer3d.obliqueAngle,
                            darken3d = parsedStyle.layer3d.darken,
                            color3dMode = parsedStyle.layer3d.colorMode,
                            color3d = parsedStyle.layer3d.color,
                            gradient3d = parsedStyle.layer3d.gradient,
                            rotate3dX = parsedStyle.layer3d.rotateX,
                            rotate3dY = parsedStyle.layer3d.rotateY,
                            rotate3dZ = parsedStyle.layer3d.rotateZ,
                            light3dEnabled = parsedStyle.layer3d.lightEnabled,
                            light3dAngle = parsedStyle.layer3d.lightAngle,
                            light3dIntensity = parsedStyle.layer3d.lightIntensity,
                            light3dShadow = parsedStyle.layer3d.lightShadow,
                            light3dSpecular = parsedStyle.layer3d.lightSpecular,
                            shadow3dEnabled = parsedStyle.shadow3dEnabled,
                            shadow3dColor = parsedStyle.shadow3dColor,
                            shadow3dOpacity = parsedStyle.shadow3dOpacity,
                            shadow3dBlur = parsedStyle.shadow3dBlur * uniformScale,
                            shadow3dExpand = parsedStyle.shadow3dExpand,
                            reflectionEnabled = parsedStyle.reflectionEnabled,
                            reflectionOpacity = parsedStyle.reflectionOpacity,
                            reflectionOffsetY = parsedStyle.reflectionOffsetY * sy
                        )

                        val exactBoxH = CanvasRenderer.measureTextLayerHeight(draftLayer).coerceAtLeast(fSize * 1.15f)
                        val rawX = obj.optDouble("shapeX", ((effOldW - boxW / sx) / 2f).toDouble()).toFloat()
                            .let { if (it.isFinite()) it else ((effOldW - boxW / sx) / 2f) }
                        val rawY = obj.optDouble("shapeY", ((effOldH - exactBoxH / sy) / 2f).toDouble()).toFloat()
                            .let { if (it.isFinite()) it else ((effOldH - exactBoxH / sy) / 2f) }
                        val centerX = rawX * sx + boxW / 2f
                        val centerY = rawY * sy + exactBoxH / 2f

                        layers.add(draftLayer.copy(x = centerX, y = centerY, height = exactBoxH))
                    } else if (obj.has("shapeWidth") || obj.has("shapeImageSrc") || obj.has("shapeImageShapeType")) {
                        val rawObjW = (obj.optString("shapeWidth", "").toFloatOrNull()
                            ?: obj.optDouble("shapeWidth", 300.0).toFloat()).coerceAtLeast(1f)
                        val rawObjH = (obj.optString("shapeHeight", "").toFloatOrNull()
                            ?: obj.optDouble("shapeHeight", 300.0).toFloat()).coerceAtLeast(1f)
                        val rawX = obj.optDouble("shapeX", ((effOldW - rawObjW) / 2f).toDouble()).toFloat()
                        val rawY = obj.optDouble("shapeY", ((effOldH - rawObjH) / 2f).toDouble()).toFloat()

                        val maxDimCap = maxOf(canvasW, canvasH).toFloat() * 3.5f
                        val pw = (rawObjW * sx).coerceIn(1f, maxDimCap)
                        val ph = (rawObjH * sy).coerceIn(1f, maxDimCap)
                        val centerX = (rawX + rawObjW / 2f) * sx
                        val centerY = (rawY + rawObjH / 2f) * sy

                        val rot = obj.optString("shapeRotation", "").toFloatOrNull()
                            ?: obj.optDouble("shapeRotation", 0.0).toFloat()
                        val opac = (obj.optDouble("shapeOpacity", 100.0) / 100.0).toFloat().coerceIn(0f, 1f)
                        val strokeW = (obj.optString("shapeStrokeWidth", "").toFloatOrNull()
                            ?: obj.optDouble("shapeStrokeWidth", 4.0).toFloat()) * uniformScale
                        val stroke = StrokeConfig(
                            enabled = obj.optBoolean("shapeStrokeEnabled", false),
                            color = obj.optInt("shapeStrokeColor", 0xFF000000.toInt()),
                            width = strokeW
                        )
                        val shadBlur = (obj.optString("shapeShadowRadius", "").toFloatOrNull()
                            ?: obj.optDouble("shapeShadowRadius", 8.0).toFloat()) * uniformScale
                        val shadow = ShadowConfig(
                            enabled = obj.optBoolean("shapeShadowEnabled", false) || obj.optBoolean("shapeOuterEnabled", false),
                            color = obj.optInt("shapeShadowColor", 0xAA000000.toInt()),
                            blurRadius = shadBlur,
                            offsetX = obj.optDouble("shapeShadowDx", 3.0).toFloat() * sx,
                            offsetY = obj.optDouble("shapeShadowDy", 3.0).toFloat() * sy
                        )
                        val innerBlur = (obj.optString("shapeInnerRadius", "").toFloatOrNull()
                            ?: obj.optDouble("shapeInnerRadius", 8.0).toFloat()) * uniformScale
                        val inner = ShadowConfig(
                            enabled = obj.optBoolean("shapeInnerEnabled", false),
                            color = obj.optInt("shapeInnerColor", 0xAA000000.toInt()),
                            blurRadius = innerBlur,
                            offsetX = obj.optDouble("shapeInnerDx", 0.0).toFloat() * sx,
                            offsetY = obj.optDouble("shapeInnerDy", 0.0).toFloat() * sy
                        )
                        val emb = EmbossConfig(
                            enabled = obj.optBoolean("shapeEmbossEnabled", false),
                            lightAngle = obj.optDouble("shapeEmbossLightAngle", 90.0).toFloat(),
                            intensity = (obj.optDouble("shapeEmbossIntensity", 60.0) / 100.0).toFloat().coerceIn(0.1f, 1f),
                            bevel = (obj.optDouble("shapeEmbossBevel", 45.0) / 100.0).toFloat().coerceIn(0.05f, 1f)
                        )
                        val l3d = parsePlabLayer3D(
                            obj, "shapeThreeD",
                            obj.optBoolean("shapeThreeDEnabled", false),
                            obj.optDouble("shapeThreeDDepth", 12.0).toFloat()
                        )

                        val imgSrcObj = obj.optJSONObject("shapeImageSrc")
                        val sPath = imgSrcObj?.optString("imgSrcPath", "") ?: ""
                        val sType = imgSrcObj?.optString("imgSrcSourceType", "") ?: ""
                        val isShapePlaceholder = sPath.isBlank() || sPath == "misc/empty"
                        val resolvedImagePath = if (isShapePlaceholder) null else when {
                            sType == "assets" || sType == "sticker" -> resolveBundledAssetImagePath(context, sPath)
                            else -> PixelLabStorage.resolvePixelLabResourceFile(sPath, presetRootDir)?.absolutePath
                        }

                        // PixelLab obfuscated Shape/Image Texture keys:
                        // sDFkd3 = texture imgSrc, J4lv1 = texture cropInfo, M3XGT = texture scale (10 = 100%), 5cAUm = maintain ratio
                        val shapeTexObj = obj.optJSONObject("sDFkd3")?.takeIf { it.optString("imgSrcPath", "").isNotBlank() }
                            ?: obj.optJSONObject("shapeTextureImageSrc")?.takeIf { it.optString("imgSrcPath", "").isNotBlank() }
                        val shapeTexCropObj = obj.optJSONObject("J4lv1") ?: obj.optJSONObject("shapeTextureImageCropInfo")
                        val shapeTexEnabled = if (obj.has("shapeTextureEnabled")) obj.optBoolean("shapeTextureEnabled", true) else (shapeTexObj != null)
                        val shapeTexRaw = if (shapeTexEnabled) (shapeTexObj?.optString("imgSrcPath", "") ?: "") else ""
                        val shapeTexType = shapeTexObj?.optString("imgSrcSourceType", "") ?: ""
                        val resolvedShapeTexBase = if (shapeTexRaw.isNotBlank() && shapeTexRaw != "misc/empty") {
                            when {
                                shapeTexType == "assets" || shapeTexType == "sticker" -> resolveBundledAssetImagePath(context, shapeTexRaw)
                                else -> PixelLabStorage.resolvePixelLabResourceFile(shapeTexRaw, presetRootDir)?.absolutePath
                            }
                        } else null
                        val resolvedShapeTex = resolvedShapeTexBase?.let {
                            applyPlabCropToPermanentFile(context, it, shapeTexCropObj)
                        }
                        val shapeTexScale = when {
                            obj.has("lumalabTextureScale") -> obj.optDouble("lumalabTextureScale", 1.0).toFloat().coerceIn(0.2f, 4f)
                            obj.has("M3XGT") -> {
                                val mVal = obj.optDouble("M3XGT", 10.0).toFloat()
                                (if (mVal > 20f) mVal / 100f else mVal / 10f).coerceIn(0.2f, 4f)
                            }
                            obj.has("shapeTextureScale") -> {
                                val sVal = obj.optDouble("shapeTextureScale", 100.0).toFloat()
                                (if (sVal > 20f) sVal / 100f else sVal / 10f).coerceIn(0.2f, 4f)
                            }
                            else -> 1f
                        }
                        val shapeTexMaintain = if (obj.has("5cAUm")) obj.optBoolean("5cAUm", false)
                        else obj.optBoolean("shapeTextureMaintainAspect", false)

                        val cropObj = obj.optJSONObject("shapeImageCropInfo")
                        val cropRect = if (cropObj != null) {
                            NormalizedRect(
                                left = (cropObj.optDouble("cropInfoPorLeft", 0.0) / 100000.0).toFloat(),
                                top = (cropObj.optDouble("cropInfoPorTop", 0.0) / 100000.0).toFloat(),
                                right = (cropObj.optDouble("cropInfoPorRight", 100000.0) / 100000.0).toFloat(),
                                bottom = (cropObj.optDouble("cropInfoPorBottom", 100000.0) / 100000.0).toFloat()
                            ).clamped()
                        } else NormalizedRect()
                        val isCircCrop = cropObj?.optBoolean("cropInfCirc", false) == true

                        // PixelLab Bezier Mask: sBmE43 (enabled), sBmI9O (invert/in-mode), sBmD21 ("0" pts, "BcR2" bounds)
                        val bezierMaskCfg = run {
                            val bmOn = obj.optBoolean("sBmE43", false)
                            val bmObj = obj.optJSONObject("sBmD21")
                            val bmPtsArr = bmObj?.optJSONArray("0")
                            val bmRectArr = bmObj?.optJSONArray("BcR2")
                            if (bmOn && bmPtsArr != null && bmPtsArr.length() >= 6 && bmRectArr != null && bmRectArr.length() == 4) {
                                val bl = bmRectArr.optString(0).toFloatOrNull() ?: 0f
                                val bt = bmRectArr.optString(1).toFloatOrNull() ?: 0f
                                val br = bmRectArr.optString(2).toFloatOrNull() ?: 1f
                                val bb = bmRectArr.optString(3).toFloatOrNull() ?: 1f
                                val bw = (br - bl).coerceAtLeast(1f)
                                val bh = (bb - bt).coerceAtLeast(1f)
                                val pts = ArrayList<StrokePoint>()
                                var idx = 0
                                while (idx + 1 < bmPtsArr.length()) {
                                    val px = bmPtsArr.optString(idx).toFloatOrNull() ?: 0f
                                    val py = bmPtsArr.optString(idx + 1).toFloatOrNull() ?: 0f
                                    pts.add(StrokePoint(((px - bl) / bw).coerceIn(-0.2f, 1.2f), ((py - bt) / bh).coerceIn(-0.2f, 1.2f)))
                                    idx += 2
                                }
                                if (pts.size >= 3) {
                                    BezierMaskConfig(
                                        enabled = true,
                                        points = pts,
                                        invert = !obj.optBoolean("sBmI9O", true),
                                        isClosed = true
                                    )
                                } else BezierMaskConfig()
                            } else BezierMaskConfig()
                        }

                        val rasterMaskCfg = buildPlpEraserRasterMask(context, obj.optJSONObject("shapeBmpErMa"))
                        val flipH = cropObj?.optBoolean("cropInfFlipH", false) == true || obj.optBoolean("shapeFlipH", false)
                        val flipV = cropObj?.optBoolean("cropInfFlipV", false) == true || obj.optBoolean("shapeFlipV", false)
                        val cropRot = cropObj?.optDouble("cropInfRot", 0.0)?.toFloat() ?: 0f
                        val imgScaleX = if (flipH) -1f else 1f
                        val imgScaleY = if (flipV) -1f else 1f

                        val overlayEnabled = obj.optBoolean("shapeColorOverlayEnabled", false)
                        val overlayFillType = obj.optInt("sCOfT", 1)
                        val overlayGrad = if (overlayEnabled && overlayFillType == 2) {
                            parsePlabGradientV2(obj.optString("sCOG"))
                        } else null
                        val overlaySolid = if (overlayEnabled && overlayFillType != 2 && obj.has("shapeColorOverlayColor")) {
                            obj.optInt("shapeColorOverlayColor").takeIf { (it ushr 24) > 0 }
                        } else null

                        val colorFilterOn = if (obj.has("shapeColorFilterEnabled")) {
                            obj.optBoolean("shapeColorFilterEnabled", false)
                        } else true
                        val rawBright = if (obj.has("shapeBrightness")) obj.optDouble("shapeBrightness", 0.0) else obj.optDouble("Erasi", 0.0)
                        val rawContrast = if (obj.has("shapeContrast")) obj.optDouble("shapeContrast", 0.0) else obj.optDouble("gnnMUtYI", 0.0)
                        val rawSat = if (obj.has("shapeSaturation")) obj.optDouble("shapeSaturation", 0.0) else obj.optDouble("DL4VOEC", 0.0)
                        val rawHue = if (obj.has("shapeHue")) obj.optDouble("shapeHue", 0.0) else obj.optDouble("wYdWdLnz", 0.0)
                        val imgBright = if (colorFilterOn) (rawBright.toFloat() * 0.45f).coerceIn(-100f, 100f) else 0f
                        val imgContrast = if (colorFilterOn) rawContrast.toFloat().coerceIn(-100f, 100f) else 0f
                        val imgSat = if (colorFilterOn) rawSat.toFloat().coerceIn(-100f, 100f) else 0f
                        val imgHue = if (colorFilterOn) rawHue.toFloat().coerceIn(-180f, 180f) else 0f
                        val imgAdj = ProAdjustments(
                            exposure = imgBright,
                            contrast = imgContrast,
                            saturation = imgSat,
                            hue = imgHue
                        )

                        val removeColorEnabled = obj.optBoolean("shapeRemoveColorEnabled", false)
                        val eraseRules = if (removeColorEnabled) {
                            val arr = obj.optJSONArray("shapeRemoveColorCT")
                            val sm = obj.optDouble("shapeRemoveColorBlur", 0.0).toFloat().coerceIn(0f, 10f)
                            val parsed = ArrayList<EraseColorRule>()
                            if (arr != null && arr.length() >= 2) {
                                var idx = 0
                                while (idx + 1 < arr.length()) {
                                    val rc = arr.optString(idx).toIntOrNull() ?: 0xFFFFFFFF.toInt()
                                    val rawTol = arr.optString(idx + 1).toFloatOrNull() ?: 20f
                                    // PixelLab tolerance 0..70 maps smoothly to LumaLab 0..100 without shrinking by 2.55x
                                    val tol = if (rawTol <= 75f) (rawTol * 0.95f).coerceIn(4f, 85f) else (rawTol / 2.2f).coerceIn(10f, 95f)
                                    parsed.add(EraseColorRule(color = rc, tolerance = tol, smoothEdges = sm))
                                    idx += 2
                                }
                            }
                            parsed.ifEmpty { listOf(EraseColorRule()) }
                        } else listOf(EraseColorRule())

                        if (resolvedImagePath != null) {
                            // Auto-harvest PLP stickers & PNG elements into user's My Stickers library
                            if (!resolvedImagePath.startsWith(BitmapUtils.ASSET_PREFIX)) {
                                val fCand = java.io.File(resolvedImagePath)
                                val isLikelySticker = sType == "sticker" ||
                                    resolvedImagePath.endsWith(".png", true) ||
                                    resolvedImagePath.endsWith(".webp", true)
                                if (isLikelySticker && fCand.exists() && fCand.length() in 1024L..(3 * 1024 * 1024L)) {
                                    CustomAssetLibrary.saveStickerFromFilePath(
                                        context,
                                        resolvedImagePath,
                                        sPath.substringAfterLast('/').substringBeforeLast('.').ifBlank { "PLP Sticker" },
                                        "plp"
                                    )
                                }
                            }
                            layers.add(
                                ImageLayer(
                                    id = UUID.randomUUID().toString(),
                                    name = sPath.substringAfterLast('/').ifBlank { "Image" },
                                    x = centerX,
                                    y = centerY,
                                    width = pw,
                                    height = ph,
                                    scaleX = imgScaleX,
                                    scaleY = imgScaleY,
                                    rotation = rot + cropRot,
                                    rotateX = obj.optDouble("shapeRotationX", 0.0).toFloat(),
                                    rotateY = obj.optDouble("shapeRotationY", 0.0).toFloat(),
                                    opacity = opac,
                                    isVisible = !hidden,
                                    isLocked = locked,
                                    shadow = shadow,
                                    stroke = stroke,
                                    emboss = emb,
                                    innerShadow = inner,
                                    imagePath = resolvedImagePath,
                                    cropRect = cropRect,
                                    shapeMask = if (isCircCrop) {
                                        ShapeMaskConfig(
                                            type = ShapeMaskType.CIRCLE,
                                            centerX = 0.5f,
                                            centerY = 0.5f,
                                            width = 1f,
                                            height = 1f,
                                            feather = 0f
                                        )
                                    } else ShapeMaskConfig(),
                                    bezierMask = bezierMaskCfg,
                                    rasterMask = rasterMaskCfg,
                                    colorOverlay = if (resolvedShapeTex != null && !overlayEnabled) null else overlaySolid,
                                    colorOverlayGradient = if (resolvedShapeTex != null && !overlayEnabled) null else overlayGrad,
                                    texturePath = resolvedShapeTex,
                                    textureScale = shapeTexScale,
                                    textureMaintainRatio = shapeTexMaintain,
                                    adjustments = imgAdj,
                                    eraseColorEnabled = removeColorEnabled,
                                    eraseColorRules = eraseRules,
                                    perspective = if (obj.optBoolean("shapePerspectiveEnabled", false)) {
                                        PerspectiveConfig(
                                            enabled = true,
                                            tlX = (obj.optDouble("shapePerspectiveP1X", 0.0) / 1000.0).toFloat(),
                                            tlY = (obj.optDouble("shapePerspectiveP1Y", 0.0) / 1000.0).toFloat(),
                                            trX = (obj.optDouble("shapePerspectiveP2X", 1000.0) / 1000.0).toFloat(),
                                            trY = (obj.optDouble("shapePerspectiveP2Y", 0.0) / 1000.0).toFloat(),
                                            brX = (obj.optDouble("shapePerspectiveP3X", 1000.0) / 1000.0).toFloat(),
                                            brY = (obj.optDouble("shapePerspectiveP3Y", 1000.0) / 1000.0).toFloat(),
                                            blX = (obj.optDouble("shapePerspectiveP4X", 0.0) / 1000.0).toFloat(),
                                            blY = (obj.optDouble("shapePerspectiveP4Y", 1000.0) / 1000.0).toFloat()
                                        )
                                    } else PerspectiveConfig(),
                                    layer3d = l3d
                                )
                            )
                        } else if (obj.optJSONObject("DtF6Vu") != null) {
                            buildPlpBezierVectorLayer(obj, objKey, centerX, centerY, pw, ph, rot, opac, !hidden, locked)?.let { layers.add(it) }
                        } else if (obj.optJSONObject("cowrL") != null) {
                            buildPlpArrowVectorLayer(obj, objKey, centerX, centerY, pw, ph, rot, opac, !hidden, locked)?.let { layers.add(it) }
                        } else if (isShapePlaceholder || obj.has("qUDmYrz")) {
                            val shapeMeta = obj.optJSONObject("qUDmYrz")
                            val shapePaint = shapeMeta?.optJSONObject("mrdCt2Pon")
                            val shapeKindStr = shapeMeta?.optString("mfp2JbFB", "")?.lowercase().orEmpty()
                            val shapeCode = obj.optInt("shapeImageShapeType", 1)
                            val metaCornerPct = shapeMeta?.optDouble("2Xskb7", 0.0)?.toFloat() ?: 0f
                            val metaCornerFromPct = (metaCornerPct / 100f) * minOf(pw, ph) * 0.5f
                            val metaCornerRaw = (shapeMeta?.optDouble("UTRQ", 0.0)?.toFloat() ?: 0f) * uniformScale
                            val explicitCorner = obj.optDouble("shapeCornerRadius", 0.0).toFloat() * uniformScale
                            val cornerR = maxOf(explicitCorner, metaCornerRaw, metaCornerFromPct).coerceAtLeast(0f)
                            val mappedShape = when {
                                shapeKindStr in setOf("circle", "oval", "ellipse") || (shapeKindStr.isBlank() && shapeCode == 2) -> ShapeType.CIRCLE
                                shapeKindStr in setOf("half_circle", "semicircle", "semi_circle", "halfcircle") -> ShapeType.SEMI_CIRCLE
                                shapeKindStr in setOf("quarter_circle", "quartercircle", "pie") -> ShapeType.QUARTER_CIRCLE
                                shapeKindStr in setOf("right_triangle", "righttriangle") -> ShapeType.RIGHT_TRIANGLE
                                shapeKindStr == "triangle" || (shapeKindStr.isBlank() && shapeCode == 3) -> ShapeType.TRIANGLE
                                shapeKindStr in setOf("diamond", "rhombus") -> ShapeType.DIAMOND
                                shapeKindStr == "pentagon" -> ShapeType.PENTAGON
                                shapeKindStr == "hexagon" -> ShapeType.HEXAGON
                                shapeKindStr == "octagon" -> ShapeType.OCTAGON
                                shapeKindStr == "trapezoid" -> ShapeType.TRAPEZOID
                                shapeKindStr == "parallelogram" -> ShapeType.PARALLELOGRAM
                                shapeKindStr in setOf("star6", "star_6", "hexagram") -> ShapeType.STAR_6
                                shapeKindStr in setOf("starburst", "burst", "badge", "seal") -> ShapeType.STARBURST
                                shapeKindStr == "star" || (shapeKindStr.isBlank() && shapeCode == 4) -> ShapeType.STAR
                                shapeKindStr in setOf("heart", "love") || (shapeKindStr.isBlank() && shapeCode == 6) -> ShapeType.HEART
                                shapeKindStr in setOf("cross", "plus") -> ShapeType.CROSS
                                shapeKindStr in setOf("double_arrow", "doublearrow") -> ShapeType.DOUBLE_ARROW
                                shapeKindStr == "arrow" -> ShapeType.ARROW
                                shapeKindStr in setOf("speech_bubble", "bubble", "chat", "message", "callout") -> ShapeType.SPEECH_BUBBLE
                                shapeKindStr in setOf("crescent", "moon") -> ShapeType.CRESCENT
                                shapeKindStr in setOf("arch", "arc", "dome", "capsule", "pill") -> ShapeType.ARCH
                                shapeKindStr == "post" -> ShapeType.RECTANGLE
                                shapeKindStr == "shield" -> ShapeType.SHIELD
                                else -> if (cornerR > 0.5f) ShapeType.ROUNDED_RECT else ShapeType.RECTANGLE
                            }
                            val overlayOn = obj.optBoolean("shapeColorOverlayEnabled", false)
                            val fillTypeVal = when {
                                overlayOn && obj.has("sCOfT") -> obj.optInt("sCOfT", 1)
                                obj.has("shapeFillType") -> obj.optInt("shapeFillType", 1)
                                shapePaint != null -> shapePaint.optInt("JrtC", 1)
                                else -> 1
                            }
                            val fillGrad = if (fillTypeVal == 2) {
                                (if (overlayOn) parsePlabGradientV2(obj.optString("sCOG")) else null)
                                    ?: parsePlabGradientV2(obj.optString("shapeFillGradientV2"))
                                    ?: shapePaint?.optString("5CVh")?.let { parsePlabGradientV2(it) }
                                    ?: parsePlabGradientV2(obj.optString("sCOG"))
                            } else null
                            val metaFillAlphaRaw = shapeMeta?.optInt("3GsP", 255) ?: 255
                            val fillOpacRaw = obj.optInt("shapeFillOpacity", shapePaint?.optInt("fillOpacity", 100) ?: 100)
                            val baseFillColor = when {
                                fillOpacRaw <= 0 || metaFillAlphaRaw <= 0 -> 0x00000000
                                overlayOn && obj.has("shapeColorOverlayColor") -> obj.optInt("shapeColorOverlayColor", 0xFFFFFFFF.toInt())
                                obj.has("shapeFillColor") -> obj.optInt("shapeFillColor")
                                shapePaint != null && shapePaint.has("9vwh") -> shapePaint.optInt("9vwh")
                                fillGrad != null || resolvedShapeTex != null -> 0xFFFFFFFF.toInt()
                                isShapePlaceholder -> 0x00000000
                                else -> 0xFFFFFFFF.toInt()
                            }
                            // Apply shape fill opacity (3GsP) only to fill color, keeping stroke visible when fill is hollow!
                            val fillAlphaFrac = (metaFillAlphaRaw / 255f).coerceIn(0f, 1f)
                            val resolvedFillColor = if (baseFillColor == 0) 0x00000000 else {
                                val origA = (baseFillColor ushr 24) and 0xFF
                                val finalA = (origA * fillAlphaFrac).roundToInt().coerceIn(0, 255)
                                (finalA shl 24) or (baseFillColor and 0x00FFFFFF)
                            }
                            val metaStrokeW = (shapePaint?.optDouble("vtf8", 0.0)?.toFloat() ?: 0f) * uniformScale
                            val metaStrokeAlpha = shapeMeta?.optInt("3JaWTe", 255)?.coerceIn(0, 255) ?: 255
                            val effectiveShapeStroke = if (!stroke.enabled && metaStrokeW > 0.2f && metaStrokeAlpha > 0 && shapePaint != null) {
                                val rawSc = shapePaint.optInt("UJ3K", 0xFF000000.toInt())
                                val scA = (((rawSc ushr 24) and 0xFF) * (metaStrokeAlpha / 255f)).roundToInt().coerceIn(0, 255)
                                StrokeConfig(enabled = true, color = (scA shl 24) or (rawSc and 0x00FFFFFF), width = metaStrokeW)
                            } else stroke
                            val effectiveOpac = opac.coerceIn(0f, 1f)
                            layers.add(
                                ShapeLayer(
                                    id = UUID.randomUUID().toString(),
                                    name = mappedShape.displayName,
                                    x = centerX,
                                    y = centerY,
                                    width = pw,
                                    height = ph,
                                    rotation = rot,
                                    rotateX = obj.optDouble("shapeRotationX", 0.0).toFloat(),
                                    rotateY = obj.optDouble("shapeRotationY", 0.0).toFloat(),
                                    opacity = effectiveOpac,
                                    isVisible = !hidden,
                                    isLocked = locked,
                                    shadow = shadow,
                                    stroke = effectiveShapeStroke,
                                    emboss = emb,
                                    innerShadow = inner,
                                    shapeType = mappedShape,
                                    fillColor = resolvedFillColor,
                                    fillGradient = fillGrad,
                                    texturePath = resolvedShapeTex,
                                    textureScale = shapeTexScale,
                                    textureMaintainRatio = shapeTexMaintain,
                                    bezierMask = bezierMaskCfg,
                                    rasterMask = rasterMaskCfg,
                                    cornerRadius = cornerR,
                                    depth3d = if (l3d.enabled) l3d.depth else 0f,
                                    layer3d = l3d
                                )
                            )
                        }
                    }
                } // end runCatching per object
            }
        }

        if (layers.isEmpty()) {
            layers.add(
                TextLayer(
                    name = preset.name,
                    x = canvasW / 2f,
                    y = canvasH / 2f,
                    width = canvasW * 0.75f,
                    height = 200f,
                    text = preset.name.uppercase(),
                    fontSize = 86f
                )
            )
        }

        return ProjectState(
            projectId = UUID.randomUUID().toString(),
            projectName = preset.name,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            background = bg,
            layers = layers,
            selectedLayerId = layers.lastOrNull()?.id,
            globalEffects = effects
        )
    }

    private fun parsePlabLayer3D(
        json: JSONObject,
        prefix: String,
        enabled: Boolean,
        depth: Float
    ): Layer3DConfig {
        val viewType = json.optInt("${prefix}ViewType", 0)
        val colorAuto = json.optBoolean("${prefix}DepthColorAutomatic", true)
        val fillType = json.optInt("${prefix}DepthFillType", 1)
        val mode = when {
            colorAuto -> 0
            fillType == 2 -> 2
            else -> 1
        }
        return Layer3DConfig(
            enabled = enabled,
            isOblique = viewType == 1,
            depth = depth.coerceIn(0f, 100f),
            colorMode = mode,
            color = json.optInt("${prefix}DepthColorFill", 0xFF1E293B.toInt()),
            gradient = if (mode == 2) parsePlabGradientV2(json.optString("${prefix}DepthGradientFillV2")) else null,
            darken = json.optDouble("${prefix}DepthDarken", 40.0).toFloat().coerceIn(0f, 100f),
            obliqueAngle = json.optDouble("${prefix}ObAn", 45.0).toFloat().coerceIn(0f, 360f),
            rotateX = json.optDouble("${prefix}RotX", 0.0).toFloat(),
            rotateY = json.optDouble("${prefix}RotY", 0.0).toFloat(),
            rotateZ = json.optDouble("${prefix}RotZ", 0.0).toFloat(),
            lightEnabled = json.optBoolean("${prefix}LightingEnabled", true),
            lightIntensity = json.optDouble("${prefix}LightingIntensity", 75.0).toFloat().coerceIn(0f, 100f),
            lightShadow = json.optDouble("${prefix}LightingShadow", 55.0).toFloat().coerceIn(0f, 100f),
            lightSpecular = json.optDouble("${prefix}LightingSpecularHardness", 35.0).toFloat().coerceIn(0f, 100f)
        )
    }

    fun parsePlabGradientV2(raw: String): GradientConfig? {
        if (raw.isBlank()) return null
        val parts = raw.split(';')
        if (parts.size < 4) return null
        val colors = parts[3].split('/').mapNotNull { it.toIntOrNull() }
        if (colors.isEmpty()) return null
        val positionsRaw = parts.getOrNull(4)?.split('/')?.mapNotNull { it.toFloatOrNull() } ?: emptyList()
        val stops = if (colors.size >= 2) {
            colors.mapIndexed { idx, col ->
                val p = positionsRaw.getOrNull(idx) ?: (idx.toFloat() / (colors.size - 1))
                GradientStop(p.coerceIn(0f, 1f), col)
            }
        } else {
            emptyList()
        }
        val coords = parts.getOrNull(2)?.split('/')?.mapNotNull { it.toFloatOrNull() }
        val sx = coords?.getOrNull(0)?.div(100f)?.coerceIn(0f, 1f)
        val sy = coords?.getOrNull(1)?.div(100f)?.coerceIn(0f, 1f)
        val ex = coords?.getOrNull(2)?.div(100f)?.coerceIn(0f, 1f)
        val ey = coords?.getOrNull(3)?.div(100f)?.coerceIn(0f, 1f)
        val type = if (parts.getOrNull(1) == "4") GradientType.RADIAL else GradientType.LINEAR
        return GradientConfig(
            startColor = colors.first(),
            endColor = colors.last(),
            type = type,
            angleDegrees = 135f,
            stops = stops,
            startX = sx,
            startY = sy,
            endX = ex,
            endY = ey
        )
    }

    private fun parsePlabColorIntervals(obj: JSONObject?): List<TextColorSpan> {
        val sorted = sortedIntervalObjects(obj)
        if (sorted.isEmpty()) return emptyList()
        val out = ArrayList<TextColorSpan>()
        for (sub in sorted) {
            val s = sub.optInt("textsIntervalsStart", -1)
            val e = sub.optInt("textsIntervalsEnd", -1)
            if (s >= 0 && e > s && sub.has("textsIntervalsColor")) {
                out.add(TextColorSpan(start = s, end = e, color = sub.optInt("textsIntervalsColor")))
            }
        }
        return out
    }

    private fun parsePlabFontIntervals(
        context: Context,
        obj: JSONObject?,
        presetRootDir: File?
    ): List<TextFontSpan> {
        val sorted = sortedIntervalObjects(obj)
        if (sorted.isEmpty()) return emptyList()
        val out = ArrayList<TextFontSpan>()
        for (sub in sorted) {
            val s = sub.optInt("textsIntervalsStart", -1)
            val e = sub.optInt("textsIntervalsEnd", -1)
            val rel = sub.optString("textsIntervalsFont", "")
            val resolved = resolveFontRef(context, rel, presetRootDir)
            if (s >= 0 && e > s && !resolved.isNullOrBlank()) {
                out.add(TextFontSpan(start = s, end = e, fontKey = resolved))
            }
        }
        return out
    }

    private fun resolveFontRef(context: Context, rel: String?, presetRootDir: File?): String? {
        return FontManager.resolveFontKeyFuzzy(context, rel, presetRootDir)
    }

    private fun buildPlpEraserRasterMask(context: Context, erMaObj: JSONObject?): RasterMaskConfig {
        if (erMaObj == null || erMaObj.length() == 0) return RasterMaskConfig()
        return runCatching {
            val strokes = ArrayList<JSONObject>()
            val keys = erMaObj.keys()
            var refBounds: FloatArray? = null
            while (keys.hasNext()) {
                val sObj = erMaObj.optJSONObject(keys.next()) ?: continue
                val ea = sObj.optJSONArray("Ea")
                if (refBounds == null && ea != null && ea.length() >= 4) {
                    val l = ea.optString(0).toFloatOrNull() ?: 0f
                    val t = ea.optString(1).toFloatOrNull() ?: 0f
                    val r = ea.optString(2).toFloatOrNull() ?: 1f
                    val b = ea.optString(3).toFloatOrNull() ?: 1f
                    if (r > l + 1f && b > t + 1f) refBounds = floatArrayOf(l, t, r, b)
                }
                strokes.add(sObj)
            }
            val bounds = refBounds ?: return@runCatching RasterMaskConfig()
            val eaL = bounds[0]; val eaT = bounds[1]
            val eaW = (bounds[2] - eaL).coerceAtLeast(1f)
            val eaH = (bounds[3] - eaT).coerceAtLeast(1f)
            val scale = (512f / maxOf(eaW, eaH)).coerceAtMost(1f)
            val bw = (eaW * scale).roundToInt().coerceIn(32, 512)
            val bh = (eaH * scale).roundToInt().coerceIn(32, 512)
            val sx = bw / eaW; val sy = bh / eaH
            val sig = erMaObj.toString().hashCode().toUInt().toString(16)
            val dir = File(context.filesDir, "masks").apply { mkdirs() }
            val outFile = File(dir, "plp_erma_$sig.png")
            if (outFile.exists() && outFile.length() > 128L) {
                return@runCatching RasterMaskConfig(enabled = true, maskPath = outFile.absolutePath, invert = false)
            }
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            val canvas = Canvas(bmp)
            var drewAny = false
            for (sObj in strokes) {
                val arr = sObj.optJSONObject("PtD")?.optJSONArray("PtD") ?: continue
                if (arr.length() < 4) continue
                val path = Path()
                var hasMove = false; var i = 0
                while (i < arr.length()) {
                    when (arr.optString(i)) {
                        "f" -> i += 2
                        "l", "m" -> {
                            if (i + 3 >= arr.length()) break
                            val isStart = arr.optString(i + 1) == "1" || arr.optString(i) == "m" || !hasMove
                            val px = ((arr.optString(i + 2).toFloatOrNull() ?: 0f) - eaL) * sx
                            val py = ((arr.optString(i + 3).toFloatOrNull() ?: 0f) - eaT) * sy
                            if (isStart) path.moveTo(px, py) else path.lineTo(px, py)
                            hasMove = true; i += 4
                        }
                        "q" -> {
                            if (i + 5 >= arr.length()) break
                            val isStart = arr.optString(i + 1) == "1" || !hasMove
                            val cx = ((arr.optString(i + 2).toFloatOrNull() ?: 0f) - eaL) * sx
                            val cy = ((arr.optString(i + 3).toFloatOrNull() ?: 0f) - eaT) * sy
                            val x = ((arr.optString(i + 4).toFloatOrNull() ?: 0f) - eaL) * sx
                            val y = ((arr.optString(i + 5).toFloatOrNull() ?: 0f) - eaT) * sy
                            if (isStart) { path.moveTo(cx, cy); path.lineTo(x, y); hasMove = true }
                            else path.quadTo(cx, cy, x, y)
                            i += 6
                        }
                        else -> i++
                    }
                }
                if (!hasMove) continue
                val rawEw = (sObj.optString("Ew", "20.0").toFloatOrNull() ?: 20f).coerceAtLeast(1f)
                val eb = sObj.optInt("Eb", 0)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                    strokeWidth = (rawEw * (sx + sy) * 0.5f).coerceAtLeast(1.5f)
                    if (eb == 0) { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR); color = Color.TRANSPARENT }
                    else color = Color.WHITE
                }
                canvas.drawPath(path, paint)
                drewAny = true
            }
            if (!drewAny) { if (!bmp.isRecycled) bmp.recycle(); return@runCatching RasterMaskConfig() }
            FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!bmp.isRecycled) bmp.recycle()
            RasterMaskConfig(enabled = true, maskPath = outFile.absolutePath, invert = false)
        }.getOrDefault(RasterMaskConfig())
    }

    private fun buildPlpBezierVectorLayer(
        obj: JSONObject, objKey: String, centerX: Float, centerY: Float,
        pw: Float, ph: Float, rot: Float, opac: Float, visible: Boolean, locked: Boolean
    ): VectorLayer? {
        val bz = obj.optJSONObject("DtF6Vu") ?: return null
        val ptsArr = bz.optJSONArray("0") ?: return null
        val rectArr = bz.optJSONArray("BcR2")
        val nPts = ptsArr.length() / 2
        if (nPts < 4) return null
        val xs = FloatArray(nPts) { ptsArr.optString(it * 2).toFloatOrNull() ?: 0f }
        val ys = FloatArray(nPts) { ptsArr.optString(it * 2 + 1).toFloatOrNull() ?: 0f }
        val bl = if (rectArr != null && rectArr.length() >= 4) (rectArr.optString(0).toFloatOrNull() ?: 0f) else (xs.minOrNull() ?: 0f)
        val bt = if (rectArr != null && rectArr.length() >= 4) (rectArr.optString(1).toFloatOrNull() ?: 0f) else (ys.minOrNull() ?: 0f)
        val br = if (rectArr != null && rectArr.length() >= 4) (rectArr.optString(2).toFloatOrNull() ?: 1f) else (xs.maxOrNull() ?: 1f)
        val bb = if (rectArr != null && rectArr.length() >= 4) (rectArr.optString(3).toFloatOrNull() ?: 1f) else (ys.maxOrNull() ?: 1f)
        val bw = (br - bl).coerceAtLeast(1f); val bh = (bb - bt).coerceAtLeast(1f)
        val st = bz.optJSONObject("0st")
        val isClosed = (st?.optInt("Kzd2", 0) ?: 0) != 0
        fun fmt(v: Float) = String.format(java.util.Locale.US, "%.2f", v)
        val sb = StringBuilder()
        if (nPts >= 6) {
            val startIdx = if (nPts % 3 == 0) 2 else 0
            sb.append("M${fmt(xs[startIdx] - bl)} ${fmt(ys[startIdx] - bt)}")
            var i = startIdx
            while (i + 3 < nPts) {
                sb.append(" C${fmt(xs[i + 1] - bl)} ${fmt(ys[i + 1] - bt)} ${fmt(xs[i + 2] - bl)} ${fmt(ys[i + 2] - bt)} ${fmt(xs[i + 3] - bl)} ${fmt(ys[i + 3] - bt)}")
                i += 3
            }
            if (isClosed && startIdx == 2) sb.append(" C${fmt(xs[0] - bl)} ${fmt(ys[0] - bt)} ${fmt(xs[1] - bl)} ${fmt(ys[1] - bt)} ${fmt(xs[2] - bl)} ${fmt(ys[2] - bt)} Z")
            else if (isClosed) sb.append(" Z")
        } else {
            sb.append("M${fmt(xs[0] - bl)} ${fmt(ys[0] - bt)}")
            for (i in 1 until nPts) sb.append(" L${fmt(xs[i] - bl)} ${fmt(ys[i] - bt)}")
            if (isClosed) sb.append(" Z")
        }
        val rawFill = st?.optInt("9vwh", 0x00FFFFFF) ?: 0x00FFFFFF
        val fillA = (((rawFill ushr 24) and 0xFF) * ((st?.optInt("Qs16", 255) ?: 255).coerceIn(0, 255) / 255f)).roundToInt().coerceIn(0, 255)
        val fillCol = if (fillA > 0) ((fillA shl 24) or (rawFill and 0x00FFFFFF)) else 0x00000000
        val strokeW = (st?.optDouble("vtf8", 0.0)?.toFloat() ?: 0f).coerceAtLeast(0f)
        val strokeCol = if (strokeW > 0.2f && ((st?.optInt("yMR4", 1) ?: 1) != 0)) (st?.optInt("UJ3K", 0xFF000000.toInt()) ?: 0xFF000000.toInt()) else null
        if (fillA == 0 && strokeCol == null) return null
        return VectorLayer(
            name = "Bezier_$objKey", x = centerX, y = centerY, width = pw, height = ph,
            rotation = rot, opacity = opac, isVisible = visible, isLocked = locked,
            paths = listOf(VectorPathItem(sb.toString(), fillCol, strokeCol, if (strokeCol != null) strokeW else 0f, false)),
            sourceWidth = bw, sourceHeight = bh
        )
    }

    private fun buildPlpArrowVectorLayer(
        obj: JSONObject, objKey: String, centerX: Float, centerY: Float,
        pw: Float, ph: Float, rot: Float, opac: Float, visible: Boolean, locked: Boolean
    ): VectorLayer? {
        val cw = obj.optJSONObject("cowrL") ?: return null
        val q = cw.optJSONArray("7fQv5") ?: return null
        if (q.length() < 4) return null
        val ex = (q.optString(0).toFloatOrNull() ?: 0.85f) * pw
        val ey = (q.optString(1).toFloatOrNull() ?: 0.5f) * ph
        val sx = (q.optString(2).toFloatOrNull() ?: 0.15f) * pw
        val sy = (q.optString(3).toFloatOrNull() ?: 0.5f) * ph
        val dx = ex - sx; val dy = ey - sy
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val ux = dx / len; val uy = dy / len; val nx = -uy; val ny = ux
        val thickPct = (cw.optDouble("W1Ma0Tw", 50.0).toFloat() / 100f).coerceIn(0.08f, 1.5f)
        val shaftHalf = (minOf(pw, ph) * 0.08f * thickPct).coerceIn(2f, maxOf(2f, len * 0.25f))
        val headScale = (cw.optDouble("hXt84b", 100.0).toFloat() / 100f).coerceIn(0.2f, 2f)
        val headLen = (shaftHalf * 3.4f * headScale).coerceIn(10f, maxOf(10f, len * 0.55f))
        val headHalfMin = shaftHalf * 1.2f
        val headHalf = (shaftHalf * 2.2f * headScale).coerceIn(headHalfMin, maxOf(headHalfMin, minOf(pw, ph) * 0.48f))
        val bx = ex - ux * headLen; val by = ey - uy * headLen
        fun fmt(v: Float) = String.format(java.util.Locale.US, "%.2f", v)
        val d = "M${fmt(sx + nx * shaftHalf)} ${fmt(sy + ny * shaftHalf)} L${fmt(bx + nx * shaftHalf)} ${fmt(by + ny * shaftHalf)} " +
            "L${fmt(bx + nx * headHalf)} ${fmt(by + ny * headHalf)} L${fmt(ex)} ${fmt(ey)} " +
            "L${fmt(bx - nx * headHalf)} ${fmt(by - ny * headHalf)} L${fmt(bx - nx * shaftHalf)} ${fmt(by - ny * shaftHalf)} " +
            "L${fmt(sx - nx * shaftHalf)} ${fmt(sy - ny * shaftHalf)} Z"
        val st = cw.optJSONObject("amVtWE")
        val fillCol = st?.optInt("9vwh", 0xFFFFFFFF.toInt()) ?: 0xFFFFFFFF.toInt()
        val strokeW = (st?.optDouble("vtf8", 0.0)?.toFloat() ?: 0f).coerceAtLeast(0f)
        val strokeCol = if (strokeW > 0.2f) st?.optInt("UJ3K", 0xFF000000.toInt()) else null
        return VectorLayer(
            name = "Arrow_$objKey", x = centerX, y = centerY, width = pw, height = ph,
            rotation = rot, opacity = opac, isVisible = visible, isLocked = locked,
            paths = listOf(VectorPathItem(d, fillCol, strokeCol, if (strokeCol != null) strokeW else 0f, false)),
            sourceWidth = pw, sourceHeight = ph
        )
    }
}
