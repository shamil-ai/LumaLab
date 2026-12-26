package org.lumalab.app.engine

import android.graphics.*
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextPaint as AndroidTextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.util.LruCache
import androidx.core.graphics.PathParser
import kotlinx.coroutines.launch
import org.lumalab.app.LumaLabApplication
import org.lumalab.app.model.*
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size as CvSize
import org.opencv.imgproc.Imgproc
import kotlin.math.*
import kotlin.random.Random

object CanvasRenderer {

    private val compositeScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + DeviceTierManager.effectWorkerDispatcher)
    private val pendingComposites = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val activeCompositeJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val lastImageCompositeByLayerId = java.util.concurrent.ConcurrentHashMap<String, Pair<Bitmap, RectF>>()
    private val viewportEffectScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + DeviceTierManager.effectWorkerDispatcher)
    private val pendingViewportEffectTiles = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val activeViewportEffectJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val viewportEffectTileCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 3).coerceIn(4 * 1024, 24 * 1024)) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val smoothedStrokeCache = LruCache<Int, List<StrokePoint>>(128)

    private class ScratchDrawObjects {
        val matrix = Matrix()
        val camMatrix = Matrix()
        val perspMatrix = Matrix()
        val camera = Camera()
        val rectF = RectF()
        val rectF2 = RectF()
        val rectF3 = RectF()
        val shapeRectF = RectF()
        val rect = Rect()
        val rect2 = Rect()
        val path = Path()
        val path2 = Path()
        val float8Src = FloatArray(8)
        val float8Dst = FloatArray(8)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val paint2 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val paint3 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        val textPaint2 = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        val textPaint3 = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        val textPaint4 = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        val clearXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        val srcInXfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val srcAtopXfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        val dstInXfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        val dstOutXfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    private inline fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback

    private val scratchDraw = ThreadLocal.withInitial(::ScratchDrawObjects)
    private val shapePathCache = LruCache<String, Path>(128)
    private val activeViewportZoom = ThreadLocal.withInitial { 1f }
    private val activeDisplayDensity = ThreadLocal.withInitial { 2.5f }
    private val activeVisibleCanvasRect = ThreadLocal<RectF?>()
    private val activeZoomSettled = ThreadLocal.withInitial { true }
    private val activeProjectLayers = ThreadLocal<List<CanvasLayer>?>()

    fun evictViewportEffectTiles() {
        viewportEffectTileCache.evictAll()
    }

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            textHeightCache.evictAll()
            textTightBoundsCache.evictAll()
            textLayoutCache.evictAll()
            shapePathCache.evictAll()
            svgPathCache.evictAll()
            viewportEffectTileCache.evictAll()
            smoothedStrokeCache.evictAll()
            lastImageCompositeByLayerId.clear()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            textHeightCache.trimToSize(128)
            textTightBoundsCache.trimToSize(128)
            textLayoutCache.trimToSize(48)
            shapePathCache.trimToSize(48)
            svgPathCache.trimToSize(64)
            viewportEffectTileCache.evictAll()
            smoothedStrokeCache.trimToSize(48)
        }
    }

    data class ThreeTierDragCache(
        val layerId: String,
        val baseScaleX: Float,
        val baseScaleY: Float,
        val belowBitmap: Bitmap,
        val aboveBitmap: Bitmap,
        val activeBitmap: Bitmap,
        val activeLocalRect: RectF,
        val activeBlendMode: LayerBlendMode,
        val canvasWidth: Int,
        val canvasHeight: Int,
        val isGlassLiquid: Boolean = false,
        val glassConfig: PhotoshopFilterConfig? = null,
        val liveBackdropSmall: Bitmap? = null,
        val liveShapeSmall: Bitmap? = null,
        val liveOutSmall: Bitmap? = null,
        val belowShader: BitmapShader? = null,
        val contentKey: Any? = null
    ) {
        val shaderMatrix = Matrix()
        val liveDstRect = RectF()
        val livePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val liveShaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        fun recycle() {
            if (!belowBitmap.isRecycled) belowBitmap.recycle()
            if (!aboveBitmap.isRecycled) aboveBitmap.recycle()
            if (!activeBitmap.isRecycled) activeBitmap.recycle()
            liveBackdropSmall?.let { if (!it.isRecycled) it.recycle() }
            liveShapeSmall?.let { if (!it.isRecycled) it.recycle() }
            liveOutSmall?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    fun buildThreeTierDragCache(
        state: ProjectState,
        activeLayerId: String,
        maxDim: Int = 1440,
        contentKey: Any? = null
    ): ThreeTierDragCache? {
        val activeIdx = state.layers.indexOfFirst { it.id == activeLayerId }
        if (activeIdx < 0) return null
        val activeLayer = state.layers[activeIdx]
        if (!activeLayer.isVisible) return null

        val w = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val h = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val maxSide = maxOf(w, h)
        val scale = (maxDim.toFloat() / maxSide).coerceAtMost(1f)
        val cw = (w * scale).roundToInt().coerceIn(32, maxDim)
        val ch = (h * scale).roundToInt().coerceIn(32, maxDim)
        val sx = cw / w
        val sy = ch / h

        if (activeLayer is GroupLayer) {
            val byId = state.layers.associateBy { it.id }
            val movingSet = LayerGroupUtils.collectDescendantIds(activeLayer.id, state.layers) + activeLayer.id
            val visibleMembers = state.layers.filter {
                it.id in movingSet && it !is GroupLayer && LayerGroupUtils.isEffectivelyVisible(it, byId)
            }
            if (visibleMembers.isEmpty()) return null
            if (visibleMembers.any { it.blendMode != LayerBlendMode.NORMAL || psFilterOf(it)?.isGlassLiquid() == true }) {
                return null
            }
            val firstIdx = state.layers.indexOfFirst { it.id in movingSet }
            val lastIdx = state.layers.indexOfLast { it.id in movingSet }
            if (firstIdx < 0 || lastIdx < firstIdx) return null
            if ((firstIdx..lastIdx).any { state.layers[it].id !in movingSet }) return null
            if (state.layers.getOrNull(firstIdx)?.isClippedToBelow == true) return null
            if (state.layers.getOrNull(lastIdx + 1)?.isClippedToBelow == true) return null
            val belowLayers = state.layers.subList(0, firstIdx)
            val aboveLayers = state.layers.subList(lastIdx + 1, state.layers.size)
            if (aboveLayers.any { it.isVisible && (it.blendMode != LayerBlendMode.NORMAL || psFilterOf(it)?.isGlassLiquid() == true) }) {
                return null
            }

            val prevLayers = activeProjectLayers.get()
            activeProjectLayers.set(state.layers)
            try {
                val belowBmp = BitmapUtils.safeCreateBitmap(cw, ch)
                val belowState = state.copy(layers = belowLayers)
                val belowCanvas = Canvas(belowBmp)
                belowCanvas.save()
                belowCanvas.scale(sx, sy)
                renderBaseComposition(belowCanvas, belowState, maxDim, synchronous = false)
                belowCanvas.restore()

                val aboveBmp = BitmapUtils.safeCreateBitmap(cw, ch)
                if (aboveLayers.any { it.isVisible }) {
                    val aboveCanvas = Canvas(aboveBmp)
                    aboveCanvas.save()
                    aboveCanvas.scale(sx, sy)
                    val aboveGroups = groupLayersForClipping(aboveLayers)
                    for (group in aboveGroups) {
                        if (!group.base.isVisible) continue
                        val visClipped = group.clipped.filter { it.isVisible }
                        if (visClipped.isEmpty()) {
                            drawLayerWithBlend(aboveCanvas, group.base, w, h, maxDim, synchronous = false)
                        } else {
                            drawClippingGroupOnCanvas(aboveCanvas, group.base, visClipped, w, h, maxDim, synchronous = false)
                        }
                    }
                    aboveCanvas.restore()
                }

                val rad = -Math.toRadians(activeLayer.rotation.toDouble())
                val cs = cos(rad).toFloat()
                val sn = sin(rad).toFloat()
                var halfW = activeLayer.width.coerceAtLeast(32f) * abs(activeLayer.scaleX).coerceAtLeast(0.05f) * 0.5f
                var halfH = activeLayer.height.coerceAtLeast(32f) * abs(activeLayer.scaleY).coerceAtLeast(0.05f) * 0.5f
                var maxShadowPad = 180f
                for (m in visibleMembers) {
                    val corners = computeWorldTightCorners(m)
                    for (c in corners) {
                        val dx = c.x - activeLayer.x
                        val dy = c.y - activeLayer.y
                        val lx = dx * cs - dy * sn
                        val ly = dx * sn + dy * cs
                        halfW = maxOf(halfW, abs(lx))
                        halfH = maxOf(halfH, abs(ly))
                    }
                    val psM = psFilterOf(m)
                    val fPad = if (psM != null && psM.isActive()) maxOf(psM.param1 * 1.6f, psM.param2 * 1.2f, 64f) else 0f
                    maxShadowPad = maxOf(
                        maxShadowPad,
                        m.shadow.blurRadius * 2.5f + abs(m.shadow.offsetX) + abs(m.shadow.offsetY) + m.stroke.width * 2.5f + fPad + 96f
                    )
                }
                val pad = maxShadowPad.coerceAtMost(480f)
                val totalW = halfW * 2f + pad * 2f
                val totalH = halfH * 2f + pad * 2f
                val actScale = (maxDim.toFloat() / maxOf(totalW, totalH).coerceAtLeast(1f)).coerceAtMost(1f)
                val aw = (totalW * actScale).roundToInt().coerceIn(32, maxDim)
                val ah = (totalH * actScale).roundToInt().coerceIn(32, maxDim)
                val activeBmp = BitmapUtils.safeCreateBitmap(aw, ah)
                val activeCanvas = Canvas(activeBmp)
                activeCanvas.translate(aw / 2f, ah / 2f)
                activeCanvas.scale(aw / totalW, ah / totalH)
                activeCanvas.rotate(-activeLayer.rotation)
                activeCanvas.translate(-activeLayer.x, -activeLayer.y)
                val resolvedMembers = visibleMembers.map { m ->
                    m.withCommon(isVisible = true, opacity = LayerGroupUtils.effectiveOpacity(m, byId))
                }
                val memberClipGroups = ArrayList<LayerClipGroup>()
                var mi = 0
                while (mi < resolvedMembers.size) {
                    val base = resolvedMembers[mi]
                    val clipped = ArrayList<CanvasLayer>()
                    var mj = mi + 1
                    while (mj < resolvedMembers.size && resolvedMembers[mj].isClippedToBelow) {
                        clipped.add(resolvedMembers[mj])
                        mj++
                    }
                    memberClipGroups.add(LayerClipGroup(base, clipped))
                    mi = mj
                }
                for (mg in memberClipGroups) {
                    val hasHeavyFx = psFilterOf(mg.base)?.isActive() == true ||
                        mg.base.emboss.enabled ||
                        adjustmentsOf(mg.base)?.isIdentity() == false ||
                        mg.clipped.any { psFilterOf(it)?.isActive() == true || it.emboss.enabled }
                    if (mg.clipped.isEmpty()) {
                        drawLayer(activeCanvas, mg.base, maxDim, synchronous = !hasHeavyFx)
                    } else {
                        drawClippingGroupOnCanvas(activeCanvas, mg.base, mg.clipped, w, h, maxDim, synchronous = !hasHeavyFx)
                    }
                }
                val baseSX = if (abs(activeLayer.scaleX) < 0.05f) 1f else activeLayer.scaleX
                val baseSY = if (abs(activeLayer.scaleY) < 0.05f) 1f else activeLayer.scaleY
                return ThreeTierDragCache(
                    layerId = activeLayerId,
                    baseScaleX = baseSX,
                    baseScaleY = baseSY,
                    belowBitmap = belowBmp,
                    aboveBitmap = aboveBmp,
                    activeBitmap = activeBmp,
                    activeLocalRect = RectF(-totalW / 2f, -totalH / 2f, totalW / 2f, totalH / 2f),
                    activeBlendMode = LayerBlendMode.NORMAL,
                    canvasWidth = state.canvasWidth,
                    canvasHeight = state.canvasHeight,
                    isGlassLiquid = false,
                    glassConfig = null,
                    liveBackdropSmall = null,
                    liveShapeSmall = null,
                    liveOutSmall = null,
                    belowShader = null,
                    contentKey = contentKey
                )
            } finally {
                activeProjectLayers.set(prevLayers)
            }
        }

        // Clipping-group layers or layers clipped-to-below stay on normal path for exact alpha masking
        val nextClipped = state.layers.getOrNull(activeIdx + 1)?.isClippedToBelow == true
        if (activeLayer.isClippedToBelow || nextClipped) return null
        val aboveLayers = state.layers.subList(activeIdx + 1, state.layers.size)
        if (aboveLayers.any { it.isVisible && (it.blendMode != LayerBlendMode.NORMAL || psFilterOf(it)?.isGlassLiquid() == true) }) {
            return null
        }
        val psCfgCheck = psFilterOf(activeLayer)
        if (psCfgCheck?.isGlassLiquid() == true && adjustmentsOf(activeLayer)?.isIdentity() == false) {
            return null
        }

        val belowLayers = state.layers.subList(0, activeIdx)

        val prevLayers = activeProjectLayers.get()
        activeProjectLayers.set(state.layers)
        try {
        val psCfg = psFilterOf(activeLayer)
        val glassCfg = psCfg?.takeIf { it.isGlassLiquid() }
        val isCustomPixelBlend = activeLayer.blendMode != LayerBlendMode.NORMAL
        val needLiveCompositeBuffers = glassCfg != null || isCustomPixelBlend
        val useRgb565Below = state.background !is CanvasBackground.Transparent && !needLiveCompositeBuffers
        val belowBmp = if (useRgb565Below) {
            Bitmap.createBitmap(cw.coerceIn(1, 4096), ch.coerceIn(1, 4096), Bitmap.Config.RGB_565)
        } else {
            BitmapUtils.safeCreateBitmap(cw, ch)
        }
        val belowState = state.copy(layers = belowLayers)
        val belowCanvas = Canvas(belowBmp)
        belowCanvas.save()
        belowCanvas.scale(sx, sy)
        renderBaseComposition(belowCanvas, belowState, maxDim, synchronous = false)
        belowCanvas.restore()

        val aboveBmp = BitmapUtils.safeCreateBitmap(cw, ch)
        if (aboveLayers.any { it.isVisible }) {
            val aboveCanvas = Canvas(aboveBmp)
            aboveCanvas.save()
            aboveCanvas.scale(sx, sy)
            val aboveGroups = groupLayersForClipping(aboveLayers)
            for (group in aboveGroups) {
                if (!group.base.isVisible) continue
                val visClipped = group.clipped.filter { it.isVisible }
                if (visClipped.isEmpty()) {
                    drawLayerWithBlend(aboveCanvas, group.base, w, h, maxDim, synchronous = false)
                } else {
                    drawClippingGroupOnCanvas(aboveCanvas, group.base, visClipped, w, h, maxDim, synchronous = false)
                }
            }
            aboveCanvas.restore()
        }

        // Render active layer once at max `maxDim` in its local unrotated space (using cached proxies/filters!)
        val rawEffH = if (activeLayer is TextLayer) {
            maxOf(activeLayer.height, measureTextLayerHeight(activeLayer))
        } else {
            activeLayer.height
        }.coerceAtLeast(32f)
        val baseSX = if (abs(activeLayer.scaleX) < 0.05f) 1f else activeLayer.scaleX
        val baseSY = if (abs(activeLayer.scaleY) < 0.05f) 1f else activeLayer.scaleY
        val tightBounds = computeLocalTightBounds(activeLayer)
        val tightW = maxOf(abs(tightBounds.left), abs(tightBounds.right)) * 2f * abs(baseSX)
        val tightH = maxOf(abs(tightBounds.top), abs(tightBounds.bottom)) * 2f * abs(baseSY)
        val effW = maxOf(activeLayer.width.coerceAtLeast(32f) * abs(baseSX), tightW)
        val effH = maxOf(rawEffH * abs(baseSY), tightH)
        val filterPad = if (psCfg != null && psCfg.isActive()) {
            maxOf(psCfg.param1 * 1.6f, psCfg.param2 * 1.2f, 64f)
        } else 0f
        val pad = maxOf(
            if (glassCfg != null) 64f else 180f,
            activeLayer.shadow.blurRadius * 2.5f + abs(activeLayer.shadow.offsetX) + abs(activeLayer.shadow.offsetY) +
                activeLayer.stroke.width * 2.5f + filterPad + 96f
        ).coerceAtMost(480f)
        val totalW = effW + pad * 2f
        val totalH = effH + pad * 2f
        val actScale = (maxDim.toFloat() / maxOf(totalW, totalH).coerceAtLeast(1f)).coerceAtMost(1f)
        val aw = (totalW * actScale).roundToInt().coerceIn(32, maxDim)
        val ah = (totalH * actScale).roundToInt().coerceIn(32, maxDim)
        val activeBmp = BitmapUtils.safeCreateBitmap(aw, ah)
        val activeCanvas = Canvas(activeBmp)
        activeCanvas.translate(aw / 2f, ah / 2f)
        activeCanvas.scale(aw / totalW, ah / totalH)
        val renderTarget = if (glassCfg != null) {
            stripPsFilterForShapeSilhouette(activeLayer).withTransform(x = 0f, y = 0f, rotation = 0f)
        } else {
            activeLayer.withTransform(x = 0f, y = 0f, rotation = 0f)
        }
        val hasHeavyActiveFx = glassCfg == null && (
            psCfg?.isActive() == true ||
                activeLayer.emboss.enabled ||
                adjustmentsOf(activeLayer)?.isIdentity() == false ||
                activeLayer is ImageLayer
            )
        drawLayer(activeCanvas, renderTarget, maxDim, synchronous = !hasHeavyActiveFx)

        val liveMax = if (glassCfg != null) 220 else 640
        val liveScale = (liveMax.toFloat() / maxOf(totalW, totalH).coerceAtLeast(1f)).coerceAtMost(1f)
        val liveW = (totalW * liveScale).roundToInt().coerceIn(24, liveMax)
        val liveH = (totalH * liveScale).roundToInt().coerceIn(24, liveMax)

        val liveBgSmall = if (needLiveCompositeBuffers) BitmapUtils.safeCreateBitmap(liveW, liveH) else null
        val liveShapeSmall = if (needLiveCompositeBuffers) BitmapUtils.safeCreateBitmap(liveW, liveH) else null
        val liveOutSmall = if (needLiveCompositeBuffers) BitmapUtils.safeCreateBitmap(liveW, liveH) else null
        val shader = if (needLiveCompositeBuffers) {
            BitmapShader(belowBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        } else null

        return ThreeTierDragCache(
            layerId = activeLayerId,
            baseScaleX = baseSX,
            baseScaleY = baseSY,
            belowBitmap = belowBmp,
            aboveBitmap = aboveBmp,
            activeBitmap = activeBmp,
            activeLocalRect = RectF(-totalW / 2f, -totalH / 2f, totalW / 2f, totalH / 2f),
            activeBlendMode = activeLayer.blendMode,
            canvasWidth = state.canvasWidth,
            canvasHeight = state.canvasHeight,
            isGlassLiquid = glassCfg != null,
            glassConfig = glassCfg,
            liveBackdropSmall = liveBgSmall,
            liveShapeSmall = liveShapeSmall,
            liveOutSmall = liveOutSmall,
            belowShader = shader,
            contentKey = contentKey
        )
        } finally {
            activeProjectLayers.set(prevLayers)
        }
    }

    fun renderWithDragCache(
        canvas: Canvas,
        state: ProjectState,
        cache: ThreeTierDragCache,
        liveX: Float,
        liveY: Float,
        liveScaleX: Float,
        liveScaleY: Float,
        liveRotation: Float
    ) {
        val w = state.canvasWidth.toFloat()
        val h = state.canvasHeight.toFloat()
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val sc = canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
        val blitPaint = scratch.paint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        }

        // Tier 1: Below background + layers
        if (!cache.belowBitmap.isRecycled) {
            canvas.drawBitmap(cache.belowBitmap, null, dst, blitPaint)
        }

        // Tier 2: Matrix-transformed active layer (ALWAYS filtered/processed; Glass & ALL non-Normal blends sample live backdrop!)
        if (!cache.activeBitmap.isRecycled) {
            val safeBaseSX = if (!cache.baseScaleX.isFinite() || abs(cache.baseScaleX) < 0.001f) 1f else cache.baseScaleX
            val safeBaseSY = if (!cache.baseScaleY.isFinite() || abs(cache.baseScaleY) < 0.001f) 1f else cache.baseScaleY
            val relSX = (if (liveScaleX.isFinite()) liveScaleX else safeBaseSX) / safeBaseSX
            val relSY = (if (liveScaleY.isFinite()) liveScaleY else safeBaseSY) / safeBaseSY
            val liveBgSmall = cache.liveBackdropSmall
            val liveShSmall = cache.liveShapeSmall
            val liveOutSmall = cache.liveOutSmall
            val belowShader = cache.belowShader

            if ((cache.isGlassLiquid || cache.activeBlendMode != LayerBlendMode.NORMAL) &&
                liveBgSmall != null && liveShSmall != null && liveOutSmall != null &&
                belowShader != null && !cache.belowBitmap.isRecycled
            ) {
                // Compute unclipped world-space AABB of the transformed active layer
                val lr = cache.activeLocalRect
                val rad = Math.toRadians(liveRotation.toDouble())
                val cs = cos(rad).toFloat()
                val sn = sin(rad).toFloat()
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                fun addCorner(lx0: Float, ly0: Float) {
                    val lx = lx0 * relSX
                    val ly = ly0 * relSY
                    val wx = liveX + lx * cs - ly * sn
                    val wy = liveY + lx * sn + ly * cs
                    if (wx < minX) minX = wx
                    if (wy < minY) minY = wy
                    if (wx > maxX) maxX = wx
                    if (wy > maxY) maxY = wy
                }
                addCorner(lr.left, lr.top)
                addCorner(lr.right, lr.top)
                addCorner(lr.right, lr.bottom)
                addCorner(lr.left, lr.bottom)

                val boxW = (maxX - minX).coerceAtLeast(2f)
                val boxH = (maxY - minY).coerceAtLeast(2f)
                val sw = liveBgSmall.width.toFloat()
                val sh = liveBgSmall.height.toFloat()
                val uScaleX = sw / boxW
                val uScaleY = sh / boxH

                // Sample belowBitmap into liveBgSmall with CLAMP (clean off-canvas edges, zero stale ghost!)
                val bw = cache.belowBitmap.width.toFloat().coerceAtLeast(1f)
                val bh = cache.belowBitmap.height.toFloat().coerceAtLeast(1f)
                cache.shaderMatrix.reset()
                cache.shaderMatrix.setScale(w / bw, h / bh)
                cache.shaderMatrix.postTranslate(-minX, -minY)
                cache.shaderMatrix.postScale(uScaleX, uScaleY)
                belowShader.setLocalMatrix(cache.shaderMatrix)
                cache.liveShaderPaint.shader = belowShader
                liveBgSmall.eraseColor(0)
                Canvas(liveBgSmall).drawRect(0f, 0f, sw, sh, cache.liveShaderPaint)

                // Transform activeBitmap into liveShSmall at the exact live world pose
                liveShSmall.eraseColor(0)
                val scC = Canvas(liveShSmall)
                scC.save()
                scC.scale(uScaleX, uScaleY)
                scC.translate(-minX + liveX, -minY + liveY)
                scC.rotate(liveRotation)
                scC.scale(relSX, relSY)
                scC.drawBitmap(cache.activeBitmap, null, lr, cache.livePaint)
                scC.restore()

                cache.liveDstRect.set(minX, minY, maxX, maxY)
                if (cache.isGlassLiquid && cache.glassConfig != null) {
                    PhotoshopFilterEngine.applyGlassLiquidLiveFastInto(
                        shapeSource = liveShSmall,
                        backdropSnapshot = liveBgSmall,
                        outBitmap = liveOutSmall,
                        config = cache.glassConfig
                    )
                    if (cache.activeBlendMode == LayerBlendMode.NORMAL) {
                        canvas.drawBitmap(liveOutSmall, null, cache.liveDstRect, cache.livePaint)
                    } else {
                        BlendModeEngine.compositePixelBlend(liveBgSmall, liveOutSmall, cache.activeBlendMode)
                        canvas.drawBitmap(liveBgSmall, null, cache.liveDstRect, cache.livePaint)
                    }
                } else {
                    // Photoshop pixel-buffer blend mode live preview
                    BlendModeEngine.compositePixelBlend(liveBgSmall, liveShSmall, cache.activeBlendMode)
                    canvas.drawBitmap(liveBgSmall, null, cache.liveDstRect, cache.livePaint)
                }
            } else {
                val activePaint = scratch.paint2.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                }
                canvas.save()
                canvas.translate(liveX, liveY)
                canvas.rotate(liveRotation)
                canvas.scale(relSX, relSY)
                canvas.drawBitmap(cache.activeBitmap, null, cache.activeLocalRect, activePaint)
                canvas.restore()
            }
        }

        // Tier 3: Above layers
        if (!cache.aboveBitmap.isRecycled) {
            dst.set(0f, 0f, w, h)
            canvas.drawBitmap(cache.aboveBitmap, null, dst, blitPaint)
        }
        canvas.restoreToCount(sc)
    }

    fun renderWithDragCacheLiveLayer(
        canvas: Canvas,
        state: ProjectState,
        cache: ThreeTierDragCache,
        liveLayer: CanvasLayer
    ) {
        val prevLayers = activeProjectLayers.get()
        activeProjectLayers.set(state.layers)
        try {
            val w = state.canvasWidth.toFloat()
            val h = state.canvasHeight.toFloat()
            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val sc = canvas.save()
            canvas.clipRect(0f, 0f, w, h)
            val dst = scratch.rectF2.apply { set(0f, 0f, w, h) }
            val blitPaint = scratch.paint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
            }
            if (liveLayer.blendMode != LayerBlendMode.NORMAL && !cache.belowBitmap.isRecycled) {
                val cw = cache.belowBitmap.width.coerceAtLeast(16)
                val ch = cache.belowBitmap.height.coerceAtLeast(16)
                val compBmp = cache.belowBitmap.copy(Bitmap.Config.ARGB_8888, true)
                val sx = cw / w.coerceAtLeast(1f)
                val sy = ch / h.coerceAtLeast(1f)
                compositeSingleLayerOntoBitmap(compBmp, liveLayer, w, h, sx, sy, 1080, synchronous = psFilterOf(liveLayer)?.isActive() != true)
                canvas.drawBitmap(compBmp, null, dst, blitPaint)
                if (!compBmp.isRecycled) compBmp.recycle()
            } else {
                if (!cache.belowBitmap.isRecycled) {
                    canvas.drawBitmap(cache.belowBitmap, null, dst, blitPaint)
                }
                drawLayer(canvas, liveLayer, 1080, synchronous = psFilterOf(liveLayer)?.isActive() != true)
            }
            if (!cache.aboveBitmap.isRecycled) {
                dst.set(0f, 0f, w, h)
                canvas.drawBitmap(cache.aboveBitmap, null, dst, blitPaint)
            }
            canvas.restoreToCount(sc)
        } finally {
            activeProjectLayers.set(prevLayers)
        }
    }

    private val noiseBitmap: Bitmap by lazy {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val rng = Random(4242)
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val a = rng.nextInt(140)
            pixels[i] = Color.argb(a, v, v, v)
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        bmp
    }

    private val noiseShader: BitmapShader by lazy {
        BitmapShader(noiseBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    fun renderProject(
        canvas: Canvas,
        state: ProjectState,
        bitmapMaxDim: Int = BitmapUtils.MAX_PREVIEW_DIM,
        synchronous: Boolean = bitmapMaxDim > BitmapUtils.MAX_PREVIEW_DIM,
        viewportZoom: Float = 1f,
        visibleCanvasRect: RectF? = null,
        displayDensity: Float = 2.5f,
        isZoomSettled: Boolean = true
    ) {
        val prevZoom = activeViewportZoom.get() ?: 1f
        val prevDens = activeDisplayDensity.get() ?: 2.5f
        val prevVisRect = activeVisibleCanvasRect.get()
        val prevSettled = activeZoomSettled.get() ?: true
        val prevLayers = activeProjectLayers.get()
        activeViewportZoom.set(if (viewportZoom.isFinite() && viewportZoom > 0.1f) viewportZoom else 1f)
        activeDisplayDensity.set(if (displayDensity.isFinite() && displayDensity > 0.5f) displayDensity else 2.5f)
        activeVisibleCanvasRect.set(visibleCanvasRect)
        activeZoomSettled.set(isZoomSettled)
        activeProjectLayers.set(state.layers)
        try {
            renderProjectInternal(canvas, state, bitmapMaxDim, synchronous)
        } finally {
            activeViewportZoom.set(prevZoom)
            activeDisplayDensity.set(prevDens)
            activeVisibleCanvasRect.set(prevVisRect)
            activeZoomSettled.set(prevSettled)
            activeProjectLayers.set(prevLayers)
        }
    }

    private fun renderProjectInternal(
        canvas: Canvas,
        state: ProjectState,
        bitmapMaxDim: Int,
        synchronous: Boolean
    ) {
        val w = state.canvasWidth.toFloat()
        val h = state.canvasHeight.toFloat()
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        renderBaseComposition(canvas, state, bitmapMaxDim, synchronous)
        canvas.restore()
    }

    /**
     * Renders ONLY the Background layer with all 5th-tab (Magic Wand) GlobalEffects applied
     * (Brightness, Contrast, Hue, Saturation, Tone Curves, Vignette, Noise, Stripes, Rotate, Blur, etc.).
     * Foreground layers remain completely unaffected.
     */
    fun renderBackgroundWithEffects(
        canvas: Canvas,
        state: ProjectState,
        bitmapMaxDim: Int,
        synchronous: Boolean
    ) {
        val w = state.canvasWidth.toFloat()
        val h = state.canvasHeight.toFloat()
        val effects = state.globalEffects
        val adj = effects.proAdjustments

        val hasGlobalPostFx = effects.blurEnabled || effects.glassEnabled || effects.glowEnabled || effects.chromaticEnabled
        val hasGlobalFilter = !adj.isIdentity() || hasGlobalPostFx || effects.vignetteEnabled || effects.noiseEnabled || effects.stripesEnabled
        if (effects.filterBrushEnabled && hasGlobalFilter) {
            val maskBmp = MaskRenderer.getOrLoadMaskBitmap(effects.filterBrushMaskPath)
            val maxSide = maxOf(w, h).coerceAtLeast(1f)
            val targetMax = if (synchronous || bitmapMaxDim > BitmapUtils.MAX_PREVIEW_DIM) bitmapMaxDim.toFloat() else 1080f
            val scaleDown = (targetMax / maxSide).coerceAtMost(1f)
            val rw = (w * scaleDown).roundToInt().coerceIn(32, 2048)
            val rh = (h * scaleDown).roundToInt().coerceIn(32, 2048)
            val unfilteredBmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            val filteredBmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            try {
                val uc = Canvas(unfilteredBmp)
                uc.scale(rw / w, rh / h)
                drawBackgroundLayer(uc, state.background, effects.canvasRotation, w, h, bitmapMaxDim)

                if (maskBmp != null && !maskBmp.isRecycled) {
                    val fc = Canvas(filteredBmp)
                    fc.scale(rw / w, rh / h)
                    val noBrushState = state.copy(globalEffects = effects.copy(filterBrushEnabled = false))
                    renderBackgroundWithEffects(fc, noBrushState, bitmapMaxDim, synchronous = synchronous)
                    val composited = MaskRenderer.compositeFilteredWithBrushMask(unfilteredBmp, filteredBmp, maskBmp)
                    canvas.save()
                    canvas.clipRect(0f, 0f, w, h)
                    val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                    val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
                    val blitP = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
                    canvas.drawBitmap(composited, null, dst, blitP)
                    canvas.restore()
                    if (composited !== unfilteredBmp && !composited.isRecycled) composited.recycle()
                } else {
                    val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                    val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
                    val blitP = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
                    canvas.save()
                    canvas.clipRect(0f, 0f, w, h)
                    canvas.drawBitmap(unfilteredBmp, null, dst, blitP)
                    canvas.restore()
                }
            } finally {
                if (!unfilteredBmp.isRecycled) unfilteredBmp.recycle()
                if (!filteredBmp.isRecycled) filteredBmp.recycle()
            }
            return
        }

        if (hasGlobalPostFx) {
            val useFastMatrixOnPostFx = !adj.isIdentity() && adj.hasFastMatrixOnly()
            val overlayEffectsForPostFx = if (!adj.isIdentity() && !useFastMatrixOnPostFx) {
                effects.copy(proAdjustments = adj.copy(vignette = 0f, grain = 0f))
            } else effects
            if (synchronous || bitmapMaxDim > BitmapUtils.MAX_PREVIEW_DIM) {
                val scaleDown = if (maxOf(w, h) > bitmapMaxDim) bitmapMaxDim / maxOf(w, h) else 1f
                val rw = (w * scaleDown).roundToInt().coerceAtLeast(16)
                val rh = (h * scaleDown).roundToInt().coerceAtLeast(16)
                val baseBmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                val baseCanvas = Canvas(baseBmp)
                if (useFastMatrixOnPostFx) {
                    val cmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        colorFilter = ColorMatrixColorFilter(buildQuickColorMatrix(adj))
                    }
                    baseCanvas.saveLayer(0f, 0f, rw.toFloat(), rh.toFloat(), cmPaint)
                }
                baseCanvas.scale(rw / w, rh / h)
                drawBackgroundLayer(baseCanvas, state.background, effects.canvasRotation, w, h, bitmapMaxDim)
                if (useFastMatrixOnPostFx) baseCanvas.restore()
                val adjBmp = if (!adj.isIdentity() && !useFastMatrixOnPostFx) {
                    ProAdjustmentEngine.applyAdjustments(baseBmp, adj, bitmapMaxDim).also {
                        if (it !== baseBmp && !baseBmp.isRecycled) baseBmp.recycle()
                    }
                } else baseBmp
                val postBmp = PhotoshopFilterEngine.applyGlobalPostEffects(adjBmp, effects, bitmapMaxDim)
                if (postBmp !== adjBmp && !adjBmp.isRecycled) adjBmp.recycle()

                val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
                val blitP = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
                canvas.save()
                canvas.clipRect(0f, 0f, w, h)
                canvas.drawBitmap(postBmp, null, dst, blitP)
                if (!postBmp.isRecycled) postBmp.recycle()
                drawOverlayEffects(canvas, overlayEffectsForPostFx, w, h)
                canvas.restore()
                return
            } else {
                val contentKey = buildGlobalPreviewKey(state) + "|${adj.hashCode()}"
                val fxBmp = PhotoshopFilterEngine.getOrRequestGlobalPostFx(
                    cacheKey = contentKey,
                    renderBaseBitmap = {
                        val maxSide = maxOf(w, h).coerceAtLeast(1f)
                        val s = (960f / maxSide).coerceAtMost(1f)
                        val rw = (w * s).roundToInt().coerceAtLeast(16)
                        val rh = (h * s).roundToInt().coerceAtLeast(16)
                        val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                        val c = Canvas(bmp)
                        if (useFastMatrixOnPostFx) {
                            val cmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                colorFilter = ColorMatrixColorFilter(buildQuickColorMatrix(adj))
                            }
                            c.saveLayer(0f, 0f, rw.toFloat(), rh.toFloat(), cmPaint)
                        }
                        c.scale(rw / w, rh / h)
                        drawBackgroundLayer(c, state.background, effects.canvasRotation, w, h, 960)
                        if (useFastMatrixOnPostFx) c.restore()
                        if (!adj.isIdentity() && !useFastMatrixOnPostFx) {
                            ProAdjustmentEngine.applyAdjustments(bmp, adj, 960).also { res ->
                                if (res !== bmp && !bmp.isRecycled) bmp.recycle()
                            }
                        } else bmp
                    },
                    effects = effects
                )
                if (fxBmp != null && !fxBmp.isRecycled) {
                    val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                    val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
                    val blitP = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
                    canvas.save()
                    canvas.clipRect(0f, 0f, w, h)
                    canvas.drawBitmap(fxBmp, null, dst, blitP)
                    drawOverlayEffects(canvas, overlayEffectsForPostFx, w, h)
                    canvas.restore()
                    return
                }
            }
        }

        if (!adj.isIdentity() && !adj.hasFastMatrixWithOverlayOnly()) {
            val overlayEffectsNoDup = effects.copy(proAdjustments = adj.copy(vignette = 0f, grain = 0f))
            if (synchronous || bitmapMaxDim > BitmapUtils.MAX_PREVIEW_DIM) {
                val scaleDown = if (maxOf(w, h) > bitmapMaxDim) bitmapMaxDim / maxOf(w, h) else 1f
                val rw = (w * scaleDown).roundToInt().coerceAtLeast(16)
                val rh = (h * scaleDown).roundToInt().coerceAtLeast(16)
                val baseBmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                val baseCanvas = Canvas(baseBmp)
                baseCanvas.scale(rw / w, rh / h)
                drawBackgroundLayer(baseCanvas, state.background, effects.canvasRotation, w, h, bitmapMaxDim)
                val processed = ProAdjustmentEngine.applyAdjustments(baseBmp, adj, bitmapMaxDim)
                if (processed !== baseBmp && !baseBmp.isRecycled) baseBmp.recycle()

                val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
                val blitP = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
                canvas.save()
                canvas.clipRect(0f, 0f, w, h)
                canvas.drawBitmap(processed, null, dst, blitP)
                if (!processed.isRecycled) processed.recycle()
                drawOverlayEffects(canvas, overlayEffectsNoDup, w, h)
                canvas.restore()
                return
            } else {
                val contentKey = buildGlobalPreviewKey(state)
                val previewBmp = ProAdjustmentEngine.getOrRequestGlobalPreview(
                    cacheKey = contentKey,
                    renderBaseBitmap = {
                        val maxSide = maxOf(w, h).coerceAtLeast(1f)
                        val s = (720f / maxSide).coerceAtMost(1f)
                        val rw = (w * s).roundToInt().coerceAtLeast(16)
                        val rh = (h * s).roundToInt().coerceAtLeast(16)
                        val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                        val c = Canvas(bmp)
                        c.scale(rw / w, rh / h)
                        drawBackgroundLayer(c, state.background, effects.canvasRotation, w, h, 720)
                        bmp
                    },
                    adjustments = adj
                )
                if (previewBmp != null && !previewBmp.isRecycled) {
                    val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                    val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
                    val blitP = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
                    canvas.save()
                    canvas.clipRect(0f, 0f, w, h)
                    canvas.drawBitmap(previewBmp, null, dst, blitP)
                    drawOverlayEffects(canvas, overlayEffectsNoDup, w, h)
                    canvas.restore()
                    return
                }
            }
        }

        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val hasMatrix = !adj.isIdentity() && adj.hasFastMatrixWithOverlayOnly() &&
            !(adj.exposure == 0f && adj.contrast == 0f && adj.hue == 0f && adj.saturation == 0f &&
                adj.temperature == 0f && adj.tint == 0f && adj.whites == 0f && adj.blacks == 0f && !adj.isBnW)
        val layerSaveCount = if (hasMatrix) {
            val cmPaint = scratch.paint2.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                colorFilter = ColorMatrixColorFilter(buildQuickColorMatrix(adj))
            }
            canvas.saveLayer(0f, 0f, w, h, cmPaint)
        } else {
            canvas.save()
        }

        canvas.clipRect(0f, 0f, w, h)
        drawBackgroundLayer(canvas, state.background, effects.canvasRotation, w, h, bitmapMaxDim, synchronous)
        canvas.restoreToCount(layerSaveCount)

        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        drawOverlayEffects(canvas, effects, w, h)
        canvas.restore()
    }

    private fun buildGlobalPreviewKey(state: ProjectState): String {
        return "${state.canvasWidth}x${state.canvasHeight}|${state.background.hashCode()}|${state.globalEffects.canvasRotation}"
    }

    private data class LayerClipGroup(
        val base: CanvasLayer,
        val clipped: List<CanvasLayer>
    )

    private fun groupLayersForClipping(layers: List<CanvasLayer>): List<LayerClipGroup> {
        val byId = layers.associateBy { it.id }
        val resolved = layers.mapNotNull { l ->
            if (l is GroupLayer) return@mapNotNull null
            val effVisible = LayerGroupUtils.isEffectivelyVisible(l, byId)
            val effOpacity = LayerGroupUtils.effectiveOpacity(l, byId)
            if (effVisible == l.isVisible && effOpacity == l.opacity) l
            else l.withCommon(isVisible = effVisible, opacity = effOpacity)
        }
        val groups = ArrayList<LayerClipGroup>()
        var i = 0
        while (i < resolved.size) {
            val base = resolved[i]
            val clipped = ArrayList<CanvasLayer>()
            var j = i + 1
            while (j < resolved.size && resolved[j].isClippedToBelow) {
                clipped.add(resolved[j])
                j++
            }
            groups.add(LayerClipGroup(base, clipped))
            i = j
        }
        return groups
    }

    fun canRenderDirectVectorFast(state: ProjectState): Boolean {
        if (state.layers.size > 120) return false
        val eff = state.globalEffects
        if (eff.blurEnabled || eff.glassEnabled || eff.glowEnabled || eff.chromaticEnabled) return false
        val supportsNativeBlend = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        return state.layers.none { l ->
            if (!l.isVisible) return@none false
            val ps = psFilterOf(l)
            val hasBlockingFilter = ps != null && ps.isActive()
            hasBlockingFilter ||
                embossOf(l)?.enabled == true ||
                adjustmentsOf(l)?.isIdentity() == false ||
                UniversalLayerEffectRenderer.hasActiveUniversalEffects(l) ||
                (!supportsNativeBlend && l.blendMode != LayerBlendMode.NORMAL)
        }
    }

    private fun isLayerOutsideVisibleRect(layer: CanvasLayer, visRect: RectF?): Boolean {
        if (visRect == null) return false
        val flowId = when (layer) {
            is ShapeLayer -> layer.flowGroupId
            is ImageLayer -> layer.flowGroupId
            is BezierLayer -> layer.flowGroupId
            else -> null
        }
        if (flowId != null) return false
        val rawH = if (layer is TextLayer) maxOf(layer.height, measureTextLayerHeight(layer)) else layer.height
        val effW = abs(layer.width * layer.scaleX)
        val effH = abs(rawH * layer.scaleY)
        val pad = maxOf(
            180f,
            layer.shadow.blurRadius * 2.5f + abs(layer.shadow.offsetX) + abs(layer.shadow.offsetY) + layer.stroke.width * 2.5f + 64f
        )
        val r = hypot(effW * 0.5f, effH * 0.5f) + pad
        return layer.x + r < visRect.left || layer.x - r > visRect.right ||
            layer.y + r < visRect.top || layer.y - r > visRect.bottom
    }

    private fun computeLocalVisibleIntersection(
        layer: CanvasLayer,
        halfLocalW: Float,
        halfLocalH: Float,
        visRect: RectF,
        padLocal: Float,
        outLocal: RectF
    ): Boolean {
        val sx = layer.scaleX.finiteOr(1f).let { if (abs(it) < 0.01f) 0.01f else it }
        val sy = layer.scaleY.finiteOr(1f).let { if (abs(it) < 0.01f) 0.01f else it }
        val rad = -Math.toRadians(layer.rotation.finiteOr(0f).toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        var minLx = Float.POSITIVE_INFINITY
        var minLy = Float.POSITIVE_INFINITY
        var maxLx = Float.NEGATIVE_INFINITY
        var maxLy = Float.NEGATIVE_INFINITY
        for (cornerIdx in 0 until 4) {
            val wx = if ((cornerIdx and 1) == 0) visRect.left else visRect.right
            val wy = if ((cornerIdx and 2) == 0) visRect.top else visRect.bottom
            val dx = wx - layer.x
            val dy = wy - layer.y
            val lx = (dx * cs - dy * sn) / sx
            val ly = (dx * sn + dy * cs) / sy
            if (lx < minLx) minLx = lx
            if (ly < minLy) minLy = ly
            if (lx > maxLx) maxLx = lx
            if (ly > maxLy) maxLy = ly
        }
        val l = (minLx - padLocal).coerceIn(-halfLocalW, halfLocalW)
        val t = (minLy - padLocal).coerceIn(-halfLocalH, halfLocalH)
        val r = (maxLx + padLocal).coerceIn(-halfLocalW, halfLocalW)
        val b = (maxLy + padLocal).coerceIn(-halfLocalH, halfLocalH)
        if (r - l < 4f || b - t < 4f) return false
        outLocal.set(l, t, r, b)
        return true
    }

    private fun renderBaseComposition(
        canvas: Canvas,
        state: ProjectState,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        val w = state.canvasWidth.toFloat()
        val h = state.canvasHeight.toFloat()
        val effects = state.globalEffects
        val groups = groupLayersForClipping(state.layers)
        val visibleLayers = groups.flatMap { g ->
            if (!g.base.isVisible) emptyList() else listOf(g.base) + g.clipped.filter { it.isVisible }
        }
        val supportsNativeBlend = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val needsPixelBuffer = visibleLayers.any {
            psFilterOf(it)?.isGlassLiquid() == true || (!supportsNativeBlend && it.blendMode != LayerBlendMode.NORMAL)
        }
        val needsNativeBlendIsolation = false

        if (needsPixelBuffer) {
            val maxSide = maxOf(w, h).coerceAtLeast(1f)
            val targetMax = minOf(maxSide.roundToInt(), bitmapMaxDim.coerceAtLeast(256))
            val scale = (targetMax / maxSide).coerceAtMost(1f)
            val rw = (w * scale).roundToInt().coerceAtLeast(16)
            val rh = (h * scale).roundToInt().coerceAtLeast(16)
            val compBmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            val compCanvas = Canvas(compBmp)
            val sx = rw / w
            val sy = rh / h
            compCanvas.save()
            compCanvas.scale(sx, sy)
            renderBackgroundWithEffects(compCanvas, state, bitmapMaxDim, synchronous = true)
            compCanvas.restore()

            renderGroupsIntoBitmap(compBmp, groups, w, h, sx, sy, bitmapMaxDim, synchronous)

            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
            val blitP = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
            canvas.save()
            canvas.clipRect(0f, 0f, w, h)
            canvas.drawBitmap(compBmp, null, dst, blitP)
            canvas.restore()
            if (!compBmp.isRecycled) compBmp.recycle()
            return
        }

        val outerSave = if (needsNativeBlendIsolation) {
            canvas.saveLayer(0f, 0f, w, h, null)
        } else {
            canvas.save()
        }
        canvas.clipRect(0f, 0f, w, h)
        renderBackgroundWithEffects(canvas, state, bitmapMaxDim, synchronous)

        val visRect = activeVisibleCanvasRect.get()
        for (group in groups) {
            if (!group.base.isVisible) continue
            val visibleClipped = group.clipped.filter { it.isVisible }
            if (visibleClipped.isEmpty()) {
                if (!synchronous && isLayerOutsideVisibleRect(group.base, visRect)) continue
                drawLayerWithBlend(canvas, group.base, w, h, bitmapMaxDim, synchronous)
            } else {
                drawClippingGroupOnCanvas(canvas, group.base, visibleClipped, w, h, bitmapMaxDim, synchronous)
            }
        }
        canvas.restoreToCount(outerSave)
    }

    private fun drawBackgroundLayer(
        canvas: Canvas,
        bg: CanvasBackground,
        canvasRotation: Float,
        w: Float,
        h: Float,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        val normRot = ((canvasRotation % 360f) + 360f) % 360f
        if (abs(normRot) > 0.5f) {
            canvas.save()
            canvas.rotate(normRot, w / 2f, h / 2f)
            val isQuarterTurn = abs(normRot - 90f) < 1f || abs(normRot - 270f) < 1f
            if (isQuarterTurn) {
                val offset = (w - h) / 2f
                canvas.translate(offset, -offset)
                drawBackground(canvas, bg, h, w, bitmapMaxDim, synchronous)
            } else {
                val rad = Math.toRadians(normRot.toDouble())
                val cover = (abs(cos(rad)) + abs(sin(rad))).toFloat().coerceAtLeast(1f)
                canvas.scale(cover, cover, w / 2f, h / 2f)
                drawBackground(canvas, bg, w, h, bitmapMaxDim, synchronous)
            }
            canvas.restore()
        } else {
            drawBackground(canvas, bg, w, h, bitmapMaxDim, synchronous)
        }
    }


    private fun drawLayerWithBlend(
        canvas: Canvas,
        layer: CanvasLayer,
        canvasW: Float,
        canvasH: Float,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        if (layer.blendMode == LayerBlendMode.NORMAL) {
            drawLayer(canvas, layer, bitmapMaxDim, synchronous)
            return
        }
        val nativeBlend = BlendModeEngine.toNativeBlendMode(layer.blendMode)
        if (nativeBlend != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val blendPaint = scratch.paint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                blendMode = nativeBlend
            }
            val sc = canvas.saveLayer(0f, 0f, canvasW, canvasH, blendPaint)
            try {
                drawLayer(canvas, layer, bitmapMaxDim, synchronous)
            } finally {
                blendPaint.blendMode = null
                canvas.restoreToCount(sc)
            }
        } else {
            drawLayer(canvas, layer, bitmapMaxDim, synchronous)
        }
    }


    private fun drawClippingGroupOnCanvas(
        canvas: Canvas,
        base: CanvasLayer,
        clipped: List<CanvasLayer>,
        w: Float,
        h: Float,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        try {
            val maxSide = maxOf(w, h).coerceAtLeast(1f)
            val targetMax = minOf(maxSide.roundToInt(), bitmapMaxDim.coerceAtLeast(256))
            val scale = (targetMax / maxSide).coerceAtMost(1f)
            val rw = (w * scale).roundToInt().coerceIn(16, 4096)
            val rh = (h * scale).roundToInt().coerceIn(16, 4096)
            val sx = rw / w.coerceAtLeast(1f)
            val sy = rh / h.coerceAtLeast(1f)

            val baseBmp = BitmapUtils.safeCreateBitmap(rw, rh)
            val baseCanvas = Canvas(baseBmp)
            baseCanvas.scale(sx, sy)
            drawLayer(baseCanvas, base, bitmapMaxDim, synchronous)

            val compBmp = baseBmp.copy(Bitmap.Config.ARGB_8888, true)
            for (clipLayer in clipped) {
                val effClip = applyClipPanZoomTransform(clipLayer)
                compositeSingleLayerOntoBitmap(compBmp, effClip, w, h, sx, sy, bitmapMaxDim, synchronous)
            }

            // Mask composite strictly to the base layer's alpha channel (Photoshop Clipping Mask)
            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val maskCanvas = Canvas(compBmp)
            val maskPaint = scratch.paint2.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                xfermode = scratch.dstInXfermode
            }
            maskCanvas.drawBitmap(baseBmp, 0f, 0f, maskPaint)
            if (!baseBmp.isRecycled) baseBmp.recycle()

            val drawPaint = scratch.paint3.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                xfermode = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    blendMode = if (base.blendMode != LayerBlendMode.NORMAL) {
                        BlendModeEngine.toNativeBlendMode(base.blendMode)
                    } else null
                }
            }
            val dst = scratch.rectF.apply { set(0f, 0f, w, h) }
            canvas.drawBitmap(compBmp, null, dst, drawPaint)
            if (!compBmp.isRecycled) compBmp.recycle()
        } catch (_: Throwable) {
            runCatching { drawLayer(canvas, base, bitmapMaxDim, synchronous) }
        }
    }


    private fun renderGroupsIntoBitmap(
        dstBmp: Bitmap,
        groups: List<LayerClipGroup>,
        canvasW: Float,
        canvasH: Float,
        sx: Float,
        sy: Float,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        for (group in groups) {
            if (!group.base.isVisible) continue
            val visibleClipped = group.clipped.filter { it.isVisible }
            if (visibleClipped.isEmpty()) {
                compositeSingleLayerOntoBitmap(dstBmp, group.base, canvasW, canvasH, sx, sy, bitmapMaxDim, synchronous)
            } else {
                val baseBmp = Bitmap.createBitmap(dstBmp.width, dstBmp.height, Bitmap.Config.ARGB_8888)
                val bc = Canvas(baseBmp)
                bc.scale(sx, sy)
                drawLayer(bc, group.base, bitmapMaxDim, synchronous)

                val groupComp = baseBmp.copy(Bitmap.Config.ARGB_8888, true)
                for (clipLayer in visibleClipped) {
                    val effClip = applyClipPanZoomTransform(clipLayer)
                    compositeSingleLayerOntoBitmap(groupComp, effClip, canvasW, canvasH, sx, sy, bitmapMaxDim, synchronous)
                }
                val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                val mc = Canvas(groupComp)
                val maskP = scratch.paint2.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG
                    xfermode = scratch.dstInXfermode
                }
                mc.drawBitmap(baseBmp, 0f, 0f, maskP)
                if (!baseBmp.isRecycled) baseBmp.recycle()

                if (group.base.blendMode == LayerBlendMode.NORMAL) {
                    val blitP = scratch.paint3.apply {
                        reset()
                        flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                    }
                    Canvas(dstBmp).drawBitmap(groupComp, 0f, 0f, blitP)
                } else {
                    BlendModeEngine.compositePixelBlend(dstBmp, groupComp, group.base.blendMode)
                }
                if (!groupComp.isRecycled) groupComp.recycle()
            }
        }
    }


    private fun psFilterOf(layer: CanvasLayer): PhotoshopFilterConfig? = when (layer) {
        is ImageLayer -> layer.psFilter
        is ShapeLayer -> layer.psFilter
        is TextLayer -> layer.psFilter
        else -> null
    }

    private fun adjustmentsOf(layer: CanvasLayer): ProAdjustments? = when (layer) {
        is ImageLayer -> layer.adjustments
        is ShapeLayer -> layer.adjustments
        is TextLayer -> layer.adjustments
        else -> null
    }

    private fun embossOf(layer: CanvasLayer): EmbossConfig? = when (layer) {
        is ImageLayer -> layer.emboss
        is ShapeLayer -> layer.emboss
        is TextLayer -> layer.emboss
        else -> null
    }

    private fun layer3dOf(layer: CanvasLayer): Layer3DConfig? = when (layer) {
        is ImageLayer -> layer.layer3d
        is ShapeLayer -> layer.layer3d
        else -> null
    }

    private fun stripPsFilterForShapeSilhouette(layer: CanvasLayer): CanvasLayer = when (layer) {
        is ImageLayer -> layer.copy(psFilter = PhotoshopFilterConfig(), adjustments = ProAdjustments(), blendMode = LayerBlendMode.NORMAL)
        is ShapeLayer -> layer.copy(psFilter = PhotoshopFilterConfig(), adjustments = ProAdjustments(), blendMode = LayerBlendMode.NORMAL)
        is TextLayer -> layer.copy(psFilter = PhotoshopFilterConfig(), adjustments = ProAdjustments(), blendMode = LayerBlendMode.NORMAL)
        else -> layer
    }

    private fun compositeSingleLayerOntoBitmap(
        dstBmp: Bitmap,
        layer: CanvasLayer,
        canvasW: Float,
        canvasH: Float,
        sx: Float,
        sy: Float,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        val glassCfg = psFilterOf(layer)?.takeIf { it.isGlassLiquid() }
        if (glassCfg != null) {
            val bounds = PerspectiveWarpEngine.computeExpandedCanvasBounds(
                layer,
                if (layer is TextLayer) measureTextLayerHeight(layer) else null
            )
            val ux0 = if (bounds.left.isFinite()) floor(bounds.left * sx).roundToInt() else 0
            val uy0 = if (bounds.top.isFinite()) floor(bounds.top * sy).roundToInt() else 0
            val ux1 = (if (bounds.right.isFinite()) ceil(bounds.right * sx).roundToInt() else dstBmp.width).coerceAtLeast(ux0 + 4)
            val uy1 = (if (bounds.bottom.isFinite()) ceil(bounds.bottom * sy).roundToInt() else dstBmp.height).coerceAtLeast(uy0 + 4)
            val rawW = (ux1 - ux0).coerceAtLeast(4)
            val rawH = (uy1 - uy0).coerceAtLeast(4)
            val cropScale = (minOf(bitmapMaxDim, 1024).toFloat() / maxOf(rawW, rawH).coerceAtLeast(1)).coerceAtMost(1f)
            val cw = (rawW * cropScale).roundToInt().coerceIn(4, 1024)
            val ch = (rawH * cropScale).roundToInt().coerceIn(4, 1024)
            val subSX = cw.toFloat() / rawW.toFloat()
            val subSY = ch.toFloat() / rawH.toFloat()

            // Render unclipped full silhouette in exact local frame so canvas edge overhang never shifts bevel/Lens SDF!
            val shapeCrop = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
            val shapeC = Canvas(shapeCrop)
            shapeC.scale(subSX, subSY)
            shapeC.translate(-ux0.toFloat(), -uy0.toFloat())
            shapeC.scale(sx, sy)
            drawLayer(shapeC, stripPsFilterForShapeSilhouette(layer), bitmapMaxDim, synchronous)

            // Sample backdrop into bgCrop using TileMode.CLAMP so off-canvas edges sample border pixels cleanly (zero black bars)
            val bgCrop = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
            val bgShader = BitmapShader(dstBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val bgM = Matrix()
            bgM.setTranslate(-ux0.toFloat(), -uy0.toFloat())
            bgM.postScale(subSX, subSY)
            bgShader.setLocalMatrix(bgM)
            Canvas(bgCrop).drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = bgShader })

            val glassCrop = if (synchronous || bitmapMaxDim > BitmapUtils.MAX_PREVIEW_DIM) {
                PhotoshopFilterEngine.applyFilter(shapeCrop, glassCfg, maxDim = bitmapMaxDim, backdropSnapshot = bgCrop)
            } else {
                var bgHash = 17
                val bwc = bgCrop.width.coerceAtLeast(1)
                val bhc = bgCrop.height.coerceAtLeast(1)
                for (syi in 0..3) {
                    val py = ((syi + 0.5f) * bhc / 4f).toInt().coerceIn(0, bhc - 1)
                    for (sxi in 0..3) {
                        val px = ((sxi + 0.5f) * bwc / 4f).toInt().coerceIn(0, bwc - 1)
                        bgHash = 31 * bgHash + bgCrop.getPixel(px, py)
                    }
                }
                val bgSig = "${dstBmp.width}x${dstBmp.height}|$ux0,$uy0,${rawW}x$rawH|$bgHash"
                val strippedForKey = when (layer) {
                    is ImageLayer -> layer.copy(
                        blendMode = LayerBlendMode.NORMAL,
                        adjustments = ProAdjustments(),
                        psFilter = layer.psFilter.copy(brushMaskEnabled = false, brushMaskPath = null, brushMaskVersion = 0)
                    )
                    is TextLayer -> layer.copy(
                        blendMode = LayerBlendMode.NORMAL,
                        adjustments = ProAdjustments(),
                        psFilter = layer.psFilter.copy(brushMaskEnabled = false, brushMaskPath = null, brushMaskVersion = 0)
                    )
                    is ShapeLayer -> layer.copy(
                        blendMode = LayerBlendMode.NORMAL,
                        adjustments = ProAdjustments(),
                        psFilter = layer.psFilter.copy(brushMaskEnabled = false, brushMaskPath = null, brushMaskVersion = 0)
                    )
                    else -> layer
                }
                PhotoshopFilterEngine.getOrRequestGlassPreview(
                    targetKey = "glass_${layer.id}",
                    sourceKey = "${strippedForKey.hashCode()}|$bgSig",
                    shapeMaskBmp = shapeCrop,
                    backdropBmp = bgCrop,
                    config = glassCfg
                )
            }

            val maskedCrop = if (glassCfg.brushMaskEnabled && glassCrop !== shapeCrop) {
                val maskBmp = MaskRenderer.getOrLoadMaskBitmap(glassCfg.brushMaskPath)
                if (maskBmp != null) MaskRenderer.compositeFilteredWithBrushMask(shapeCrop, glassCrop, maskBmp) else glassCrop
            } else glassCrop

            val layerAdj = adjustmentsOf(layer)
            val finalCrop = if (layerAdj != null && !layerAdj.isIdentity() && !maskedCrop.isRecycled) {
                if (synchronous || bitmapMaxDim > BitmapUtils.MAX_PREVIEW_DIM) {
                    ProAdjustmentEngine.applyAdjustments(maskedCrop, layerAdj, bitmapMaxDim)
                } else {
                    ProAdjustmentEngine.getOrRequestLayerPreview(
                        layerId = "adj_glass_${layer.id}",
                        sourceKey = "glass_${layer.id}_${glassCfg.hashCode()}_${maskedCrop.width}x${maskedCrop.height}_${maskedCrop.generationId}",
                        sourceBitmap = maskedCrop,
                        adjustments = layerAdj,
                        eraseColorEnabled = false,
                        eraseColorRules = emptyList()
                    )
                }
            } else maskedCrop

            val unclippedDst = RectF(ux0.toFloat(), uy0.toFloat(), ux1.toFloat(), uy1.toFloat())
            val paintBlit = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) blendMode = null
            }
            if (layer.blendMode == LayerBlendMode.NORMAL) {
                Canvas(dstBmp).drawBitmap(finalCrop, null, unclippedDst, paintBlit)
            } else {
                val outFull = Bitmap.createBitmap(dstBmp.width, dstBmp.height, Bitmap.Config.ARGB_8888)
                Canvas(outFull).drawBitmap(finalCrop, null, unclippedDst, paintBlit)
                BlendModeEngine.compositePixelBlend(dstBmp, outFull, layer.blendMode)
                if (!outFull.isRecycled) outFull.recycle()
            }

            if (!shapeCrop.isRecycled) shapeCrop.recycle()
            if (!bgCrop.isRecycled) bgCrop.recycle()
            if (synchronous && glassCrop !== shapeCrop && glassCrop !== maskedCrop && glassCrop !== finalCrop && !glassCrop.isRecycled) glassCrop.recycle()
            if (maskedCrop !== glassCrop && maskedCrop !== shapeCrop && maskedCrop !== finalCrop && !maskedCrop.isRecycled) maskedCrop.recycle()
            if (finalCrop !== maskedCrop && finalCrop !== glassCrop && finalCrop !== shapeCrop &&
                (synchronous || bitmapMaxDim > BitmapUtils.MAX_PREVIEW_DIM) && !finalCrop.isRecycled) {
                finalCrop.recycle()
            }
            return
        }

        if (layer.blendMode == LayerBlendMode.NORMAL) {
            val c = Canvas(dstBmp)
            c.save()
            c.scale(sx, sy)
            drawLayer(c, layer, bitmapMaxDim, synchronous)
            c.restore()
            return
        }
        val srcBmp = Bitmap.createBitmap(dstBmp.width, dstBmp.height, Bitmap.Config.ARGB_8888)
        val sc = Canvas(srcBmp)
        sc.scale(sx, sy)
        drawLayer(sc, layer, bitmapMaxDim, synchronous)
        BlendModeEngine.compositePixelBlend(dstBmp, srcBmp, layer.blendMode)
        if (!srcBmp.isRecycled) srcBmp.recycle()
    }

    /**
     * Produces a guaranteed non-recycled ARGB_8888 bitmap (<= 720px) for Lightroom Adjustments.
     */
    fun prepareAdjustmentPreviewBitmap(state: ProjectState, forLayer: Boolean): Bitmap? {
        if (forLayer) {
            val sel = state.selectedLayer ?: return null
            if (sel is ImageLayer && !sel.emboss.enabled && !sel.psFilter.isActive()) {
                val raw = BitmapUtils.getCachedBitmap(sel.imagePath, 720)
                    ?: BitmapUtils.getCachedBitmap(sel.imagePath)
                    ?: return null
                if (raw.isRecycled) return null
                val safeRaw = BitmapUtils.ensureSoftwareArgb8888(raw)
                val crop = sel.cropRect.clamped()
                val sx = (crop.left * safeRaw.width).roundToInt().coerceIn(0, safeRaw.width - 1)
                val sy = (crop.top * safeRaw.height).roundToInt().coerceIn(0, safeRaw.height - 1)
                val sw = ((crop.right - crop.left) * safeRaw.width).roundToInt().coerceIn(1, safeRaw.width - sx)
                val sh = ((crop.bottom - crop.top) * safeRaw.height).roundToInt().coerceIn(1, safeRaw.height - sy)
                val cropped = Bitmap.createBitmap(safeRaw, sx, sy, sw, sh)
                val maxSide = maxOf(cropped.width, cropped.height).coerceAtLeast(1)
                val scaled = if (maxSide <= 720) {
                    cropped.copy(Bitmap.Config.ARGB_8888, true)
                } else {
                    val r = 720f / maxSide
                    Bitmap.createScaledBitmap(
                        cropped,
                        (cropped.width * r).roundToInt().coerceAtLeast(16),
                        (cropped.height * r).roundToInt().coerceAtLeast(16),
                        true
                    )
                }
                if (cropped !== scaled && !cropped.isRecycled) cropped.recycle()
                return if (sel.eraseColorEnabled && sel.eraseColorRules.isNotEmpty()) {
                    val erased = ProAdjustmentEngine.applyEraseColorRulesSync(scaled, sel.eraseColorRules)
                    if (erased !== scaled && !scaled.isRecycled) scaled.recycle()
                    erased
                } else {
                    scaled
                }
            }
            if (sel is ImageLayer || sel is ShapeLayer || sel is TextLayer) {
                val preAdjLayer = when (sel) {
                    is ImageLayer -> sel.copy(adjustments = ProAdjustments(), blendMode = LayerBlendMode.NORMAL)
                    is ShapeLayer -> sel.copy(adjustments = ProAdjustments(), blendMode = LayerBlendMode.NORMAL)
                    is TextLayer -> sel.copy(adjustments = ProAdjustments(), blendMode = LayerBlendMode.NORMAL)
                    else -> sel
                }
                val previewState = state.copy(layers = listOf(preAdjLayer))
                return runCatching { renderCompositeForPreview(previewState, 720) }.getOrNull()
            }
            return null
        }
        return runCatching { renderCompositeForPreview(state, 720) }.getOrNull()
    }

    fun renderCompositeForPreview(state: ProjectState, maxDim: Int = 720): Bitmap {
        val maxSide = maxOf(state.canvasWidth, state.canvasHeight).coerceAtLeast(1)
        val s = (maxDim.toFloat() / maxSide).coerceAtMost(1f)
        val rw = (state.canvasWidth * s).roundToInt().coerceAtLeast(32)
        val rh = (state.canvasHeight * s).roundToInt().coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(rw / state.canvasWidth.toFloat(), rh / state.canvasHeight.toFloat())
        renderBaseComposition(c, state, maxDim)
        return bmp
    }

    fun renderLayerThumbnail(layer: CanvasLayer, sizePx: Int = 96): Bitmap {
        val safeSize = sizePx.coerceIn(1, 2048)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = (layer.width * abs(layer.scaleX)).coerceAtLeast(1f)
        val h = (layer.height * abs(layer.scaleY)).coerceAtLeast(1f)
        val scale = (sizePx * 0.78f) / maxOf(w, h)
        canvas.save()
        canvas.translate(sizePx / 2f, sizePx / 2f)
        canvas.scale(scale, scale)
        canvas.translate(-layer.x, -layer.y)
        drawLayer(canvas, layer.withTransform(rotation = 0f), 128, synchronous = true)
        canvas.restore()
        return bmp
    }

    fun renderGroupThumbnail(
        group: GroupLayer,
        allLayers: List<CanvasLayer>,
        sizePx: Int = 96
    ): Bitmap {
        val safeSize = sizePx.coerceIn(1, 2048)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val descIds = LayerGroupUtils.collectDescendantIds(group.id, allLayers)
        val allMembers = allLayers.filter { it.id in descIds && it !is GroupLayer }
        val members = allMembers.filter { it.isVisible }.ifEmpty { allMembers }
        if (members.isEmpty()) return bmp

        val aabb = computeGroupWorldAabb(group, allLayers)
        val spanW = aabb.width().coerceAtLeast(1f)
        val spanH = aabb.height().coerceAtLeast(1f)
        val scale = (safeSize * 0.80f) / maxOf(spanW, spanH)
        val canvas = Canvas(bmp)
        canvas.save()
        canvas.translate(safeSize / 2f, safeSize / 2f)
        canvas.scale(scale, scale)
        canvas.translate(-aabb.centerX(), -aabb.centerY())
        for (m in members) {
            drawLayer(canvas, m, 128, synchronous = true)
        }
        canvas.restore()
        return bmp
    }

    fun renderBackgroundBitmap(state: ProjectState, maxDim: Int = 720): Bitmap {
        val maxSide = maxOf(state.canvasWidth, state.canvasHeight).coerceAtLeast(1)
        val s = (maxDim.toFloat() / maxSide).coerceAtMost(1f)
        val w = (state.canvasWidth * s).roundToInt().coerceAtLeast(32)
        val h = (state.canvasHeight * s).roundToInt().coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(w.toFloat() / state.canvasWidth, h.toFloat() / state.canvasHeight)
        drawBackground(c, state.background, state.canvasWidth.toFloat(), state.canvasHeight.toFloat(), maxDim)
        return bmp
    }

    fun renderLayerToBitmap(layer: CanvasLayer, canvasWidth: Int, canvasHeight: Int, maxDim: Int = 720): Bitmap {
        if (layer is ImageLayer) {
            val raw = BitmapUtils.getCachedBitmap(layer.imagePath, maxDim)
            if (raw != null && !raw.isRecycled) return raw
        }
        val maxSide = maxOf(canvasWidth, canvasHeight).coerceAtLeast(1)
        val s = (maxDim.toFloat() / maxSide).coerceAtMost(1f)
        val w = (canvasWidth * s).roundToInt().coerceAtLeast(32)
        val h = (canvasHeight * s).roundToInt().coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(w.toFloat() / canvasWidth, h.toFloat() / canvasHeight)
        drawLayer(c, layer, maxDim)
        return bmp
    }

    fun drawThumbCheckerboard(canvas: Canvas, width: Int, height: Int, cellPx: Int = 12) {
        val lightPaint = Paint().apply { color = Color.rgb(241, 245, 249) }
        val darkPaint = Paint().apply { color = Color.rgb(203, 213, 225) }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), lightPaint)
        var row = 0
        var y = 0
        while (y < height) {
            var col = row and 1
            var x = 0
            while (x < width) {
                if ((col and 1) == 1) {
                    canvas.drawRect(
                        x.toFloat(),
                        y.toFloat(),
                        (x + cellPx).coerceAtMost(width).toFloat(),
                        (y + cellPx).coerceAtMost(height).toFloat(),
                        darkPaint
                    )
                }
                x += cellPx
                col++
            }
            y += cellPx
            row++
        }
    }

    fun renderProjectThumbnail(state: ProjectState, sizePx: Int = 192): Bitmap {
        val bmp = BitmapUtils.safeCreateBitmap(sizePx, sizePx)
        val c = Canvas(bmp)
        if (state.background is CanvasBackground.Transparent) {
            drawThumbCheckerboard(c, sizePx, sizePx, (sizePx / 12).coerceIn(8, 20))
        }
        val cw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val scale = maxOf(sizePx / cw, sizePx / ch)
        val drawW = cw * scale
        val drawH = ch * scale
        c.save()
        c.translate((sizePx - drawW) / 2f, (sizePx - drawH) / 2f)
        c.scale(scale, scale)
        renderProject(c, state, 256, synchronous = true)
        c.restore()
        return bmp
    }

    fun mergeLayersToBitmap(
        layers: List<CanvasLayer>,
        canvasWidth: Int,
        canvasHeight: Int
    ): Pair<Bitmap, RectF> {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        for (layer in layers) {
            val hw = (layer.width * abs(layer.scaleX)) / 2f + 48f
            val hh = (layer.height * abs(layer.scaleY)) / 2f + 48f
            val rad = Math.toRadians(layer.rotation.toDouble())
            val cos = abs(cos(rad)).toFloat()
            val sin = abs(sin(rad)).toFloat()
            val rotW = hw * cos + hh * sin
            val rotH = hw * sin + hh * cos
            minX = minOf(minX, layer.x - rotW)
            minY = minOf(minY, layer.y - rotH)
            maxX = maxOf(maxX, layer.x + rotW)
            maxY = maxOf(maxY, layer.y + rotH)
        }

        val cwMax = canvasWidth.toFloat().coerceAtLeast(16f)
        val chMax = canvasHeight.toFloat().coerceAtLeast(16f)
        minX = minX.coerceIn(0f, (cwMax - 16f).coerceAtLeast(0f))
        minY = minY.coerceIn(0f, (chMax - 16f).coerceAtLeast(0f))
        maxX = maxX.coerceIn(minX + 16f, cwMax)
        maxY = maxY.coerceIn(minY + 16f, chMax)

        val outW = (maxX - minX).roundToInt().coerceIn(32, BitmapUtils.MAX_PREVIEW_DIM)
        val outH = (maxY - minY).roundToInt().coerceIn(32, BitmapUtils.MAX_PREVIEW_DIM)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val groups = groupLayersForClipping(layers)
        val hasSpecial = layers.any { it.isClippedToBelow || it.blendMode != LayerBlendMode.NORMAL }
        if (!hasSpecial) {
            val canvas = Canvas(bmp)
            canvas.translate(-minX, -minY)
            for (layer in layers) {
                if (layer.isVisible) drawLayer(canvas, layer, BitmapUtils.MAX_PREVIEW_DIM, synchronous = true)
            }
            return bmp to RectF(minX, minY, maxX, maxY)
        }
        val shiftedGroups = groups.map { g ->
            LayerClipGroup(
                base = g.base.withTransform(x = g.base.x - minX, y = g.base.y - minY),
                clipped = g.clipped.map { c -> c.withTransform(x = c.x - minX, y = c.y - minY) }
            )
        }
        renderGroupsIntoBitmap(bmp, shiftedGroups, outW.toFloat(), outH.toFloat(), 1f, 1f, BitmapUtils.MAX_PREVIEW_DIM, synchronous = true)
        return bmp to RectF(minX, minY, maxX, maxY)
    }

    private fun imageRenderTightKey(layer: ImageLayer, crop: NormalizedRect): String =
        buildString(96) {
            append("img_r|").append(layer.id).append('|').append(layer.imagePath).append('|')
            append(crop.left).append(',').append(crop.top).append(',').append(crop.right).append(',').append(crop.bottom).append('|')
            append(layer.eraseColorEnabled).append('|')
            if (layer.eraseColorEnabled) append(layer.eraseColorRules.hashCode()).append('|')
            append(layer.emboss.enabled).append('|')
            if (layer.emboss.enabled) append(layer.emboss.hashCode()).append('|')
            append(layer.psFilter.isActive()).append('|')
            if (layer.psFilter.isActive()) append(layer.psFilter.hashCode())
        }

    private fun textRenderTightKey(layer: TextLayer): String =
        "txt_r|${layer.id}|${textVisualKey(layer, 0, 0)}|${layer.emboss.hashCode()}|${layer.psFilter.hashCode()}"

    fun hasCachedText3DTightBounds(layer: TextLayer): Boolean {
        if (!layer.psFilter.isActive() && !layer.emboss.enabled && !layer.is3dTextEnabled) return false
        return BitmapUtils.getCachedRenderedTightBounds(textRenderTightKey(layer)) != null
    }

    /**
     * Computes exact tight visible local bounds (before layer scaleX/scaleY and rotation, centered at layer.x/y)
     * across ALL layer types by trimming transparent image margins (`alpha > 12`), rendered 3D/effect outputs,
     * vector/bezier vertices, and stroke widths.
     */
    fun computeLocalTightBounds(layer: CanvasLayer): RectF {
        val hw = (layer.width.coerceAtLeast(1f)) / 2f
        val hh = ((if (layer is TextLayer) maxOf(layer.height, measureTextLayerHeight(layer)) else layer.height).coerceAtLeast(1f)) / 2f
        return when (layer) {
            is ImageLayer -> {
                val crop = layer.cropRect.clamped()
                val hasRenderEffects = layer.eraseColorEnabled || layer.emboss.enabled || layer.psFilter.isActive()
                val renderAlpha = if (hasRenderEffects) {
                    BitmapUtils.getCachedRenderedTightBounds(imageRenderTightKey(layer, crop))
                } else null
                val rawAlpha = renderAlpha ?: BitmapUtils.getCachedAlphaTightBounds(layer.imagePath, allowAsync = true)
                var u0 = 0f
                var v0 = 0f
                var u1 = 1f
                var v1 = 1f
                if (rawAlpha != null) {
                    val cw = (crop.right - crop.left).coerceAtLeast(0.001f)
                    val ch = (crop.bottom - crop.top).coerceAtLeast(0.001f)
                    u0 = ((rawAlpha.left - crop.left) / cw).coerceIn(0f, 0.99f)
                    v0 = ((rawAlpha.top - crop.top) / ch).coerceIn(0f, 0.99f)
                    u1 = ((rawAlpha.right - crop.left) / cw).coerceIn(minOf(u0 + 0.01f, 1f), 1f)
                    v1 = ((rawAlpha.bottom - crop.top) / ch).coerceIn(minOf(v0 + 0.01f, 1f), 1f)
                }
                if (layer.shapeMask.type != ShapeMaskType.NONE && !layer.shapeMask.invert) {
                    val ml = (layer.shapeMask.centerX - layer.shapeMask.width / 2f).coerceIn(0f, 0.99f)
                    val mt = (layer.shapeMask.centerY - layer.shapeMask.height / 2f).coerceIn(0f, 0.99f)
                    val mr = (layer.shapeMask.centerX + layer.shapeMask.width / 2f).coerceIn(minOf(ml + 0.01f, 1f), 1f)
                    val mb = (layer.shapeMask.centerY + layer.shapeMask.height / 2f).coerceIn(minOf(mt + 0.01f, 1f), 1f)
                    val iu0 = maxOf(u0, ml)
                    val iv0 = maxOf(v0, mt)
                    val iu1 = minOf(u1, mr)
                    val iv1 = minOf(v1, mb)
                    if (iu1 > iu0 + 0.005f && iv1 > iv0 + 0.005f) {
                        u0 = iu0; v0 = iv0; u1 = iu1; v1 = iv1
                    }
                }
                val w = hw * 2f
                val h = hh * 2f
                var l = -hw + u0 * w
                var t = -hh + v0 * h
                var r = -hw + u1 * w
                var b = -hh + v1 * h
                // Only add compact fallback margin while first 3D frame hasn't cached alpha bounds yet
                if (renderAlpha == null) {
                    val mat3dCfg = layer.psFilter.resolveEffectiveMaterial3D()
                    if (mat3dCfg != null) {
                        val bevelPad = (mat3dCfg.bevelDepth * 0.12f).coerceIn(1f, 6f)
                        val extPad = (mat3dCfg.extrusionDepth * 0.18f + bevelPad).coerceIn(2f, 14f)
                        l -= bevelPad
                        t -= bevelPad
                        r += extPad
                        b += extPad
                    }
                }
                if (layer.stroke.enabled && layer.stroke.width > 0f) {
                    val sp = layer.stroke.width.coerceAtLeast(0f)
                    l -= sp; t -= sp; r += sp; b += sp
                }
                RectF(l, t, r, b)
            }
            is DrawingLayer -> {
                val nonEraser = layer.strokes.filter { !it.isEraser && it.points.isNotEmpty() }
                if (nonEraser.isEmpty()) {
                    RectF(-hw, -hh, hw, hh)
                } else {
                    var minX = Float.POSITIVE_INFINITY
                    var minY = Float.POSITIVE_INFINITY
                    var maxX = Float.NEGATIVE_INFINITY
                    var maxY = Float.NEGATIVE_INFINITY
                    for (s in nonEraser) {
                        val r = s.width * 0.5f + (if (s.isNeon) s.neonRadius else 0f) + 2f
                        for (pt in s.points) {
                            val lx = pt.x - hw
                            val ly = pt.y - hh
                            if (lx - r < minX) minX = lx - r
                            if (ly - r < minY) minY = ly - r
                            if (lx + r > maxX) maxX = lx + r
                            if (ly + r > maxY) maxY = ly + r
                        }
                    }
                    if (!minX.isFinite() || maxX <= minX || maxY <= minY) {
                        RectF(-hw, -hh, hw, hh)
                    } else {
                        RectF(minX, minY, maxX, maxY)
                    }
                }
            }
            is ShapeLayer -> {
                if (layer.shapeType == ShapeType.RECTANGLE || layer.shapeType == ShapeType.ROUNDED_RECT || layer.shapeType == ShapeType.CIRCLE) {
                    RectF(-hw, -hh, hw, hh)
                } else {
                    val p = buildShapePath(layer.shapeType, -hw, -hh, hw, hh, layer.cornerRadius)
                    val out = RectF()
                    p.computeBounds(out, true)
                    if (out.width() >= 2f && out.height() >= 2f) out else RectF(-hw, -hh, hw, hh)
                }
            }
            is BezierLayer -> {
                val rawOut = if (layer.nodes.size < 2) {
                    RectF(-hw, -hh, hw, hh)
                } else {
                    val w = hw * 2f
                    val h = hh * 2f
                    fun nx(v: Float) = -hw + v * w
                    fun ny(v: Float) = -hh + v * h
                    val path = Path()
                    val nodes = layer.nodes
                    path.moveTo(nx(nodes[0].x), ny(nodes[0].y))
                    for (i in 1 until nodes.size) {
                        val prev = nodes[i - 1]
                        val curr = nodes[i]
                        path.cubicTo(nx(prev.c2x), ny(prev.c2y), nx(curr.c1x), ny(curr.c1y), nx(curr.x), ny(curr.y))
                    }
                    if (layer.isClosed && nodes.size >= 3) {
                        val last = nodes.last(); val first = nodes.first()
                        path.cubicTo(nx(last.c2x), ny(last.c2y), nx(first.c1x), ny(first.c1y), nx(first.x), ny(first.y))
                        path.close()
                    }
                    val out = RectF()
                    path.computeBounds(out, true)
                    val strokePad = if (layer.stroke.enabled) layer.stroke.width * 0.5f + 2f else 2f
                    val pathTextPad = if (layer.textOnPathEnabled) {
                        layer.pathTextSize.coerceIn(10f, 320f) * 0.85f + abs(layer.pathVOffset) + layer.pathRibbonWidth * 0.5f + 8f
                    } else 0f
                    out.inset(-(strokePad + pathTextPad * 0.25f), -(strokePad + pathTextPad))
                    out
                }
                if (rawOut.width() < 24f) {
                    val cx = rawOut.centerX()
                    rawOut.left = cx - 12f; rawOut.right = cx + 12f
                }
                if (rawOut.height() < 24f) {
                    val cy = rawOut.centerY()
                    rawOut.top = cy - 12f; rawOut.bottom = cy + 12f
                }
                rawOut
            }
            is ArrowLayer -> {
                val headHalfH = (layer.headSize.coerceIn(16f, maxOf(16f, (hw * 2f) * 0.9f)) * 0.72f).coerceAtMost(hh)
                val shaftHalf = (layer.shaftThickness / 2f).coerceIn(2f, maxOf(2f, hh * 0.7f))
                val pad = if (layer.stroke.enabled) layer.stroke.width * 0.5f else 0f
                val maxY = maxOf(headHalfH, shaftHalf) + pad
                RectF(-hw - pad, -maxY, hw + pad, maxY)
            }
            is VectorLayer -> {
                if (layer.paths.isEmpty()) {
                    RectF(-hw, -hh, hw, hh)
                } else {
                    val srcW = layer.sourceWidth.coerceAtLeast(1f)
                    val srcH = layer.sourceHeight.coerceAtLeast(1f)
                    val sx = (hw * 2f) / srcW
                    val sy = (hh * 2f) / srcH
                    val union = RectF()
                    val tmp = RectF()
                    var hasAny = false
                    for (item in layer.paths) {
                        if (item.svgPathData.isBlank()) continue
                        val p = parseSvgPathCached(item.svgPathData, item.useEvenOdd)
                        p.computeBounds(tmp, true)
                        if (tmp.width() > 0f || tmp.height() > 0f) {
                            val l = -hw + tmp.left * sx
                            val t = -hh + tmp.top * sy
                            val r = -hw + tmp.right * sx
                            val b = -hh + tmp.bottom * sy
                            if (!hasAny) {
                                union.set(l, t, r, b)
                                hasAny = true
                            } else {
                                union.union(l, t, r, b)
                            }
                        }
                    }
                    if (hasAny && union.width() >= 4f && union.height() >= 4f) union else RectF(-hw, -hh, hw, hh)
                }
            }
            is TextLayer -> {
                val base = computeTextLocalTightBounds(layer, hw, hh)
                val expanded = expandTextBoundsFor3DAndEffects(layer, base)
                if (layer.psFilter.isActive() || layer.emboss.enabled || layer.is3dTextEnabled) {
                    val cached = BitmapUtils.getCachedRenderedTightBounds(textRenderTightKey(layer))
                    if (cached != null &&
                        cached.width() >= base.width() * 0.65f &&
                        cached.height() >= base.height() * 0.65f
                    ) {
                        return RectF(cached).apply { union(base) }
                    }
                }
                expanded
            }
            else -> RectF(-hw, -hh, hw, hh)
        }
    }

    private val whitespaceRegex = Regex("\\s+")
    private val textHeightCache = LruCache<String, Float>(512)
    private val textTightBoundsCache = LruCache<String, RectF>(512)
    private val textLayoutCache = LruCache<String, StaticLayout>(128)
    @Volatile private var lastObservedFontRev: Int = -1

    private fun syncFontRevisionCaches() {
        val rev = FontManager.fontRevision.value
        if (rev != lastObservedFontRev) {
            lastObservedFontRev = rev
            textHeightCache.evictAll()
            textTightBoundsCache.evictAll()
            textLayoutCache.evictAll()
        }
    }

    private fun textMeasureCacheKey(layer: TextLayer, includeBoxAlign: Boolean): String {
        syncFontRevisionCaches()
        val tfHash = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight).hashCode()
        return buildString(112) {
            append(layer.text.hashCode()).append('|').append(layer.text.length).append('|')
            append(tfHash).append('|').append(layer.fontWeight).append('|').append(layer.fontSize).append('|').append(layer.width).append('|')
            append(layer.lineSpacing).append('|').append(layer.letterSpacing).append('|')
            append(layer.kerningMode.ordinal).append('|').append(layer.kerningValue).append('|')
            append(layer.autoLeading).append('|').append(layer.alignment.ordinal).append('|')
            append(layer.textDirection.ordinal).append('|')
            append(layer.isVerticalText).append('|').append(layer.verticalScale).append('|')
            append(layer.horizontalScale).append('|').append(layer.allCaps).append('|').append(layer.smallCaps).append('|')
            append(layer.isSuperscript).append('|').append(layer.isSubscript).append('|')
            append(layer.ordinalsEnabled).append('|').append(layer.fractionsEnabled).append('|')
            append(layer.paddingH).append('|').append(layer.paddingV).append('|')
            append(layer.indentLeft).append('|').append(layer.indentRight).append('|').append(layer.indentFirstLine).append('|')
            append(layer.spaceBefore).append('|').append(layer.spaceAfter).append('|')
            append(layer.curveAngle).append('|').append(layer.listStyle.ordinal).append('|').append(layer.hangingIndent).append('|')
            append(layer.dropCapEnabled).append('|').append(layer.dropCapLines).append('|').append(layer.dropCapChars).append('|').append(layer.dropCapGap).append('|')
            append(layer.fauxBold).append('|').append(layer.fauxItalic).append('|').append(layer.hyphenate).append('|')
            append(layer.wrapOutActive).append('|').append(layer.wrapOutSide.ordinal).append('|').append(layer.wrapOutContour.ordinal).append('|')
            append(layer.wrapInEnabled).append('|').append(layer.wrapInShape.ordinal).append('|').append(layer.wrapInTargetLayerId).append('|').append(layer.wrapInPadding).append('|')
            append(layer.columnCount).append('|').append(layer.columnGap).append('|').append(layer.columnDivider).append('|').append(layer.balanceColumns).append('|').append(layer.areaHeight)
            append('|').append(layer.textPathPreset.ordinal).append('|').append(layer.texturePath)
            if (includeBoxAlign) {
                append('|').append(layer.height).append('|').append(layer.verticalAlignment.ordinal).append('|')
                append(layer.baselineShift).append('|').append(layer.antiAliasMode.ordinal).append('|')
                append(layer.stroke.enabled).append('|').append(layer.stroke.width).append('|')
                append(layer.textBgColor != null || layer.textBgGradient != null).append('|')
                append(layer.paddingLeft).append('|').append(layer.paddingRight).append('|')
                append(layer.paddingTop).append('|').append(layer.paddingBottom).append('|')
                append(layer.fontSpans.hashCode())
            }
        }
    }

    private data class TextBoxVerticalMetrics(
        val boxH: Float,
        val contentTopY: Float,
        val availW: Int,
        val boxLeft: Float,
        val vScale: Float,
        val lineHeight: Float,
        val effLeading: Float,
        val totalHeight: Float
    )

    private fun computeTextBoxVerticalMetrics(
        layer: TextLayer,
        unscaledLayoutH: Float,
        fillPaint: AndroidTextPaint
    ): TextBoxVerticalMetrics {
        val fm = fillPaint.fontMetrics
        val vScale = layer.verticalScale.finiteOr(1f).coerceIn(0.25f, 3f)
        val effLeading = (if (layer.autoLeading) 1.15f else layer.lineSpacing.finiteOr(1.15f)).coerceIn(0.4f, 6f)
        val lineHeight = (fm.descent - fm.ascent) * effLeading
        val safeLayerW = layer.width.finiteOr(320f).coerceAtLeast(32f)
        val padH = layer.paddingH.finiteOr(0f)
        val indL = layer.indentLeft.finiteOr(0f)
        val indR = layer.indentRight.finiteOr(0f)
        val availW = (safeLayerW - padH * 2f - indL - indR).roundToInt().coerceAtLeast(32)
        val minBoxL = -safeLayerW / 2f
        val maxBoxL = maxOf(minBoxL, safeLayerW / 2f - availW)
        val boxLeft = (-safeLayerW / 2f + padH + indL).coerceIn(minBoxL, maxBoxL)
        val scaledContentH = unscaledLayoutH * vScale
        val boxH = if (layer.areaHeight > 0f) {
            val naturalAutoH = (scaledContentH + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
                .coerceAtLeast(lineHeight + layer.paddingV * 2f)
            if (layer.flowGroupId.isNullOrBlank()) maxOf(layer.areaHeight, naturalAutoH)
            else layer.areaHeight.coerceAtLeast(lineHeight + layer.paddingV * 2f)
        } else if (layer.columnCount > 1) {
            measureTextLayerHeight(layer)
        } else {
            val baseH = maxOf(layer.height, scaledContentH + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
                .coerceAtLeast(lineHeight + layer.paddingV * 2f)
            if (layer.wrapInEnabled) maxOf(safeLayerW * 0.85f, baseH) else baseH
        }
        val availTop = -boxH / 2f + layer.paddingV + layer.spaceBefore
        val availBot = boxH / 2f - layer.paddingV - layer.spaceAfter
        val scriptShift = when {
            layer.isSuperscript -> -layer.fontSize * 0.32f
            layer.isSubscript -> layer.fontSize * 0.16f
            else -> 0f
        }
        val contentTopY = if (layer.areaHeight > 0f || layer.wrapInEnabled || layer.columnCount > 1) {
            availTop - layer.baselineShift + scriptShift
        } else {
            when (layer.verticalAlignment) {
                TextVerticalAlign.TOP, TextVerticalAlign.JUSTIFY_TOP, TextVerticalAlign.JUSTIFY_ALL -> availTop
                TextVerticalAlign.MIDDLE, TextVerticalAlign.JUSTIFY_CENTER -> (availTop + availBot - scaledContentH) / 2f
                TextVerticalAlign.BOTTOM, TextVerticalAlign.JUSTIFY_BOTTOM -> availBot - scaledContentH
            } - layer.baselineShift + scriptShift
        }
        return TextBoxVerticalMetrics(boxH, contentTopY, availW, boxLeft, vScale, lineHeight, effLeading, scaledContentH)
    }

    private fun expandTextBoundsFor3DAndEffects(layer: TextLayer, baseRect: RectF): RectF {
        val out = RectF(baseRect)
        if (layer.is3dTextEnabled && layer.depth3d > 0.5f) {
            val steps = (layer.depth3d * 1.4f).roundToInt().coerceIn(2, 90)
            if (layer.is3dOblique) {
                val obRad = Math.toRadians(layer.obliqueAngle3d.toDouble())
                val dist = steps * 0.72f
                val dx = cos(obRad).toFloat() * dist
                val dy = sin(obRad).toFloat() * dist
                out.union(baseRect.left + dx, baseRect.top + dy, baseRect.right + dx, baseRect.bottom + dy)
            } else {
                val s = (1f - (layer.depth3d / 100f) * 0.30f).coerceIn(0.62f, 1f)
                val dy = steps * 0.32f
                out.union(baseRect.left * s, baseRect.top * s + dy, baseRect.right * s, baseRect.bottom * s + dy)
            }
        }
        if (layer.is3dTextEnabled && (layer.rotate3dX != 0f || layer.rotate3dY != 0f || layer.rotate3dZ != 0f)) {
            val cam = Camera()
            val m = Matrix()
            cam.save()
            cam.setLocation(0f, 0f, -14f)
            cam.rotateX(layer.rotate3dX)
            cam.rotateY(layer.rotate3dY)
            cam.rotateZ(layer.rotate3dZ)
            cam.getMatrix(m)
            cam.restore()
            val pts = floatArrayOf(
                out.left, out.top,
                out.right, out.top,
                out.right, out.bottom,
                out.left, out.bottom
            )
            m.mapPoints(pts)
            val l = minOf(pts[0], pts[2], pts[4], pts[6])
            val t = minOf(pts[1], pts[3], pts[5], pts[7])
            val r = maxOf(pts[0], pts[2], pts[4], pts[6])
            val b = maxOf(pts[1], pts[3], pts[5], pts[7])
            if (l.isFinite() && t.isFinite() && r.isFinite() && b.isFinite()) {
                out.set(l, t, r, b)
            }
        }
        if (layer.reflectionEnabled && layer.reflectionOpacity > 0.01f) {
            val refH = (baseRect.height() * 0.68f).coerceAtLeast(16f)
            out.bottom = maxOf(out.bottom, baseRect.bottom + 10f + layer.reflectionOffsetY + refH)
        }
        val mat3dCfg = layer.psFilter.resolveEffectiveMaterial3D()
        if (mat3dCfg != null) {
            val bevelPad = (mat3dCfg.bevelDepth * 0.14f).coerceIn(1f, 8f)
            val extPad = (mat3dCfg.extrusionDepth * 0.22f + bevelPad).coerceIn(2f, 18f)
            out.left -= bevelPad
            out.top -= bevelPad
            out.right += extPad
            out.bottom += extPad
        }
        return out
    }

    fun computeTextBaseTightBounds(layer: TextLayer): RectF {
        val hw = (layer.width.coerceAtLeast(1f)) / 2f
        val hh = (maxOf(layer.height, measureTextLayerHeight(layer)).coerceAtLeast(1f)) / 2f
        return computeTextLocalTightBounds(layer, hw, hh)
    }

    private fun computeTextLocalTightBounds(layer: TextLayer, hw: Float, hh: Float): RectF {
        val key = textMeasureCacheKey(layer, includeBoxAlign = true)
        textTightBoundsCache.get(key)?.let { return RectF(it) }
        val res = computeTextLocalTightBoundsUncached(layer, hw, hh)
        textTightBoundsCache.put(key, RectF(res))
        return res
    }

    private fun computeTextLocalTightBoundsUncached(layer: TextLayer, hw: Float, hh: Float): RectF {
        if (abs(layer.curveAngle) > 0.5f) {
            return computeCurvedTextBounds(layer)
        }
        return try {
            val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
            val formatted = buildFormattedText(layer)
            val rawText = formatted.toString()
            val fillPaint = AndroidTextPaint(Paint.ANTI_ALIAS_FLAG)
            configureTextPaintForLayer(fillPaint, layer, typeface)
            val fm = fillPaint.fontMetrics
            val vScale = layer.verticalScale.coerceIn(0.25f, 3f)
            val effLeading = if (layer.autoLeading) 1.15f else layer.lineSpacing
            val lineHeight = (fm.descent - fm.ascent) * effLeading
            val safeLayerW = if (layer.width.isFinite()) layer.width.coerceAtLeast(32f) else 320f
            val availW = (safeLayerW - layer.paddingH * 2f - layer.indentLeft - layer.indentRight).roundToInt().coerceAtLeast(32)
            val minBoxL = -safeLayerW / 2f
            val maxBoxL = maxOf(minBoxL, safeLayerW / 2f - availW)
            val boxLeft = (-safeLayerW / 2f + layer.paddingH + layer.indentLeft)
                .coerceIn(minBoxL, maxBoxL)
            val strokePad = if (layer.stroke.enabled && layer.stroke.width > 0f) layer.stroke.width else 0f
            val italicOverhang = if (layer.isItalic || layer.fauxItalic) layer.fontSize * 0.14f else 0f

            if (layer.isVerticalText) {
                val cols = rawText.split('\n')
                val colStep = (fillPaint.textSize * 1.18f).coerceAtLeast(16f)
                val charStep = (fillPaint.textSize * effLeading).coerceAtLeast(16f)
                val maxChars = (cols.maxOfOrNull { splitVisualClusters(it).size } ?: 1).coerceAtLeast(1)
                val contentW = (cols.size * colStep).coerceAtMost(availW.toFloat())
                val contentH = maxChars * charStep * vScale
                val boxH = maxOf(layer.height, contentH + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
                val availTop = -boxH / 2f + layer.paddingV + layer.spaceBefore + layer.indentFirstLine
                val availBot = (boxH / 2f - layer.paddingV - layer.spaceAfter).coerceAtLeast(availTop + charStep * vScale)
                val totalAvailH = (availBot - availTop).coerceAtLeast(charStep * vScale)
                val startX = when (layer.alignment) {
                    TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> boxLeft + colStep * 0.5f
                    TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> boxLeft + (availW - contentW) / 2f + colStep * 0.5f
                    TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> boxLeft + availW - contentW + colStep * 0.5f
                }
                var minX = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                val chRect = Rect()
                cols.forEachIndexed { colIdx, colStr ->
                    val cx = (startX + colIdx * colStep).coerceIn(boxLeft, boxLeft + availW)
                    val nChars = colStr.length
                    if (nChars == 0) return@forEachIndexed
                    val isLastCol = colIdx == cols.lastIndex
                    val colNaturalH = nChars * charStep * vScale
                    val stretchThisCol = when (layer.verticalAlignment) {
                        TextVerticalAlign.JUSTIFY_ALL -> nChars > 1
                        TextVerticalAlign.JUSTIFY_TOP, TextVerticalAlign.JUSTIFY_CENTER, TextVerticalAlign.JUSTIFY_BOTTOM ->
                            (!isLastCol || cols.size > 1) && nChars > 1 && !isLastCol
                        else -> false
                    }
                    val effCharStep = if (stretchThisCol && nChars > 1) {
                        ((totalAvailH - charStep * vScale * 0.15f) / (nChars - 1).toFloat()).coerceAtLeast(charStep * vScale * 0.6f)
                    } else {
                        charStep * vScale
                    }
                    val colStartY = if (stretchThisCol) {
                        availTop - layer.baselineShift
                    } else {
                        when (layer.verticalAlignment) {
                            TextVerticalAlign.TOP, TextVerticalAlign.JUSTIFY_TOP, TextVerticalAlign.JUSTIFY_ALL -> availTop
                            TextVerticalAlign.MIDDLE, TextVerticalAlign.JUSTIFY_CENTER -> availTop + (totalAvailH - colNaturalH) / 2f
                            TextVerticalAlign.BOTTOM, TextVerticalAlign.JUSTIFY_BOTTOM -> availBot - colNaturalH
                        } - layer.baselineShift
                    }
                    colStr.forEachIndexed { chIdx, ch ->
                        val baselineY = colStartY + if (stretchThisCol) {
                            chIdx * effCharStep + charStep * vScale * 0.85f
                        } else {
                            (chIdx + 0.85f) * effCharStep
                        }
                        val chStr = ch.toString()
                        val halfChW = (fillPaint.measureText(chStr) * 0.5f).coerceAtLeast(fillPaint.textSize * 0.25f)
                        fillPaint.getTextBounds(chStr, 0, 1, chRect)
                        val chTop = if (!chRect.isEmpty) baselineY + chRect.top else baselineY - fillPaint.textSize * 0.78f
                        val chBot = if (!chRect.isEmpty) baselineY + chRect.bottom else baselineY + fillPaint.textSize * 0.18f
                        if (cx - halfChW < minX) minX = cx - halfChW
                        if (cx + halfChW > maxX) maxX = cx + halfChW
                        if (chTop < minY) minY = chTop
                        if (chBot > maxY) maxY = chBot
                    }
                }
                if (!minX.isFinite() || maxX <= minX || maxY <= minY) {
                    RectF(-hw, -hh, hw, hh)
                } else {
                    RectF(
                        minX - strokePad,
                        minY - strokePad,
                        maxX + italicOverhang + strokePad,
                        maxY + strokePad
                    )
                }
            } else {
                val spannable = SpannableString(formatted)
                val len = spannable.length
                applyPhysicalParagraphAlignSpans(spannable, layer.alignment, layer.textDirection)
                applyParagraphIndentSpans(spannable, layer, fillPaint)
                val layoutAlign = resolveStaticLayoutAlignment(spannable, layer.alignment, layer.textDirection)
                val dirHeuristic = resolveTextDirectionHeuristic(layer.textDirection)
                val hyphFreq = if (layer.hyphenate && !isComplexUnicodeScript(rawText)) {
                    Layout.HYPHENATION_FREQUENCY_FULL
                } else {
                    Layout.HYPHENATION_FREQUENCY_NONE
                }
                val isJustifyMode = layer.alignment == TextAlignMode.JUSTIFY ||
                    layer.alignment == TextAlignMode.JUSTIFY_CENTER ||
                    layer.alignment == TextAlignMode.JUSTIFY_RIGHT ||
                    layer.alignment == TextAlignMode.JUSTIFY_ALL
                val tempBuilder = StaticLayout.Builder.obtain(spannable, 0, len, AndroidTextPaint(fillPaint), availW)
                    .setAlignment(layoutAlign)
                    .setLineSpacing(0f, effLeading)
                    .setTextDirection(dirHeuristic)
                    .setIncludePad(true)
                    .setHyphenationFrequency(hyphFreq)
                if (isJustifyMode) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        tempBuilder.setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                    } else {
                        @Suppress("WrongConstant")
                        tempBuilder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                    }
                }
                val tempLayout = tempBuilder.build()
                val unscaledHeight = if (layer.columnCount > 1) {
                    val cols = layer.columnCount.coerceIn(1, 20)
                    val gap = layer.columnGap.coerceIn(4f, 80f)
                    val colW = ((availW - (cols - 1) * gap) / cols).roundToInt().coerceAtLeast(24)
                    val colLayout = StaticLayout.Builder.obtain(spannable, 0, len, AndroidTextPaint(fillPaint), colW)
                        .setAlignment(layoutAlign)
                        .setLineSpacing(0f, effLeading)
                        .setTextDirection(dirHeuristic)
                        .setIncludePad(true)
                        .setHyphenationFrequency(hyphFreq)
                        .build()
                    val colLineH = ((fillPaint.fontMetrics.descent - fillPaint.fontMetrics.ascent) * effLeading).coerceAtLeast(fillPaint.textSize * 0.9f)
                    val linesPerCol = kotlin.math.ceil(colLayout.lineCount.toFloat() / cols.toFloat()).toInt().coerceAtLeast(1)
                    (linesPerCol * colLineH).coerceAtLeast(lineHeight)
                } else {
                    tempLayout.height.toFloat().coerceAtLeast(lineHeight)
                }
                val vMetrics = computeTextBoxVerticalMetrics(layer, unscaledHeight, fillPaint)
                val scaledContentH = vMetrics.totalHeight
                val contentTopY = vMetrics.contentTopY

                val isAnyJustify = isJustifyMode
                val lineCount = tempLayout.lineCount
                var minLX = Float.POSITIVE_INFINITY
                var maxRX = Float.NEGATIVE_INFINITY
                var minTY = Float.POSITIVE_INFINITY
                var maxBY = Float.NEGATIVE_INFINITY
                val inkRect = Rect()
                for (i in 0 until lineCount) {
                    val s = tempLayout.getLineStart(i).coerceIn(0, rawText.length)
                    val e = tempLayout.getLineEnd(i).coerceIn(s, rawText.length)
                    val isLastParaLine = (i == lineCount - 1) || (e > s && rawText[e - 1] == '\n')
                    val trimmed = rawText.substring(s, e).trimEnd('\n', '\r', ' ')
                    if (trimmed.isEmpty() && lineCount > 1) continue

                    val shouldStretch = isAnyJustify && ((layer.alignment == TextAlignMode.JUSTIFY_ALL) || !isLastParaLine)
                    val lX: Float
                    val rX: Float
                    if (shouldStretch && trimmed.isNotEmpty()) {
                        lX = 0f
                        rX = availW.toFloat()
                    } else {
                        lX = tempLayout.getLineLeft(i)
                        rX = tempLayout.getLineRight(i)
                    }
                    val baseline = tempLayout.getLineBaseline(i).toFloat()
                    if (trimmed.isNotEmpty() && !isComplexUnicodeScript(trimmed)) {
                        fillPaint.getTextBounds(trimmed, 0, trimmed.length, inkRect)
                    } else {
                        inkRect.setEmpty()
                    }
                    val metricTop = minOf(tempLayout.getLineTop(i).toFloat(), baseline + fm.ascent)
                    val metricBot = maxOf(tempLayout.getLineBottom(i).toFloat(), baseline + fm.descent)
                    val tY = if (!inkRect.isEmpty) minOf(metricTop, baseline + inkRect.top) else metricTop
                    val bY = if (!inkRect.isEmpty) maxOf(metricBot, baseline + inkRect.bottom) else metricBot

                    if (lX < minLX) minLX = lX
                    if (rX > maxRX) maxRX = rX
                    if (tY < minTY) minTY = tY
                    if (bY > maxBY) maxBY = bY
                }
                if (!minLX.isFinite() || maxRX <= minLX || maxBY <= minTY) {
                    RectF(-hw, -hh, hw, hh)
                } else if (layer.columnCount > 1) {
                    var tightL = boxLeft - strokePad
                    var tightR = boxLeft + availW + italicOverhang + strokePad
                    var tightT = contentTopY - strokePad
                    var tightB = contentTopY + scaledContentH + strokePad
                    if (layer.textBgColor != null || layer.textBgGradient != null) {
                        val padL = layer.paddingLeft.coerceAtLeast(0f)
                        val padR = layer.paddingRight.coerceAtLeast(0f)
                        val padT = layer.paddingTop.coerceAtLeast(0f)
                        val padB = layer.paddingBottom.coerceAtLeast(0f)
                        tightL = minOf(tightL, boxLeft - padL)
                        tightR = maxOf(tightR, boxLeft + availW + padR)
                        tightT = minOf(tightT, contentTopY - padT)
                        tightB = maxOf(tightB, contentTopY + scaledContentH + padB)
                    }
                    RectF(tightL, tightT, tightR, tightB)
                } else {
                    var tightL = boxLeft + minLX - strokePad
                    var tightR = boxLeft + maxRX + italicOverhang + strokePad
                    var tightT = contentTopY + minTY * vScale - strokePad
                    var tightB = contentTopY + maxBY * vScale + strokePad

                    if (layer.textBgColor != null || layer.textBgGradient != null) {
                        val maxLineW = (0 until lineCount).maxOfOrNull { tempLayout.getLineWidth(it) }?.coerceAtLeast(12f) ?: 12f
                        val padL = layer.paddingLeft.coerceAtLeast(0f)
                        val padR = layer.paddingRight.coerceAtLeast(0f)
                        val padT = layer.paddingTop.coerceAtLeast(0f)
                        val padB = layer.paddingBottom.coerceAtLeast(0f)
                        val bgW = if (layer.alignment == TextAlignMode.JUSTIFY || layer.alignment == TextAlignMode.JUSTIFY_ALL) availW.toFloat() else maxLineW
                        val bgLeft = when (layer.alignment) {
                            TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> boxLeft - padL
                            TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> boxLeft + (availW - bgW) / 2f - padL
                            TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> boxLeft + availW - bgW - padL
                        }
                        val bgRight = bgLeft + bgW + padL + padR
                        val bgTop = contentTopY - padT
                        val bgBottom = contentTopY + scaledContentH + padB
                        tightL = minOf(tightL, bgLeft)
                        tightR = maxOf(tightR, bgRight)
                        tightT = minOf(tightT, bgTop)
                        tightB = maxOf(tightB, bgBottom)
                    }
                    if (tightR - tightL < 16f) {
                        val midX = (tightL + tightR) * 0.5f
                        tightL = midX - 8f; tightR = midX + 8f
                    }
                    if (tightB - tightT < 16f) {
                        val midY = (tightT + tightB) * 0.5f
                        tightT = midY - 8f; tightB = midY + 8f
                    }
                    RectF(tightL, tightT, tightR, tightB)
                }
            }
        } catch (_: Throwable) {
            RectF(-hw, -hh, hw, hh)
        }
    }

    /**
     * Returns sorted character indices in `layer.text` where the canvas StaticLayout soft-wraps
     * onto a new visual line (excluding explicit '\n' breaks already present in `layer.text`).
     */
    fun getCanvasSoftWrapBreaks(layer: TextLayer): IntArray {
        if (layer.text.isEmpty() || layer.isVerticalText || abs(layer.curveAngle) > 0.5f) return IntArray(0)
        return try {
            val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
            val formatted = buildFormattedText(layer)
            val rawText = formatted.toString()
            val fillPaint = AndroidTextPaint(Paint.ANTI_ALIAS_FLAG)
            configureTextPaintForLayer(fillPaint, layer, typeface)
            val fm = fillPaint.fontMetrics
            val effLeading = (if (layer.autoLeading) 1.15f else layer.lineSpacing.finiteOr(1.15f)).coerceIn(0.4f, 6f)
            val safeLayerW = layer.width.finiteOr(320f).coerceAtLeast(32f)
            val availW = (safeLayerW - layer.paddingH * 2f - layer.indentLeft - layer.indentRight).roundToInt().coerceAtLeast(32)
            val spannable = SpannableString(formatted)
            val len = spannable.length
            applyPhysicalParagraphAlignSpans(spannable, layer.alignment, layer.textDirection)
            applyParagraphIndentSpans(spannable, layer, fillPaint)
            val layoutAlign = resolveStaticLayoutAlignment(spannable, layer.alignment, layer.textDirection)
            val dirHeuristic = resolveTextDirectionHeuristic(layer.textDirection)
            val hyphFreq = if (layer.hyphenate && !isComplexUnicodeScript(rawText)) {
                Layout.HYPHENATION_FREQUENCY_FULL
            } else {
                Layout.HYPHENATION_FREQUENCY_NONE
            }
            val effW = if (layer.columnCount > 1) {
                val cols = layer.columnCount.coerceIn(1, 20)
                val gap = layer.columnGap.coerceIn(4f, 80f)
                ((availW - (cols - 1) * gap) / cols).roundToInt().coerceAtLeast(24)
            } else availW
            val layout = StaticLayout.Builder.obtain(spannable, 0, len, fillPaint, effW)
                .setAlignment(layoutAlign)
                .setLineSpacing(0f, effLeading)
                .setTextDirection(dirHeuristic)
                .setIncludePad(true)
                .setHyphenationFrequency(hyphFreq)
                .build()
            if (layout.lineCount <= 1) return IntArray(0)
            val prefixDiff = (rawText.length - layer.text.length).coerceAtLeast(0)
            val out = ArrayList<Int>(layout.lineCount - 1)
            for (i in 0 until layout.lineCount - 1) {
                val rawEnd = layout.getLineEnd(i).coerceIn(0, rawText.length)
                if (rawEnd > 0 && rawText[rawEnd - 1] == '\n') continue
                val origEnd = (rawEnd - prefixDiff).coerceIn(1, layer.text.length)
                if (origEnd < layer.text.length && layer.text[origEnd - 1] != '\n') {
                    if (out.isEmpty() || out.last() != origEnd) out.add(origEnd)
                }
            }
            out.toIntArray()
        } catch (_: Throwable) {
            IntArray(0)
        }
    }

    /** Returns `[TL, TR, BR, BL]` world canvas coordinates of the layer's tight visible bounds. */
    fun computeWorldTightCorners(layer: CanvasLayer, includeTextSelectionPad: Boolean = false): List<PointF> {
        if (layer.perspective.enabled && !layer.perspective.isIdentity()) {
            val measuredH = if (layer is TextLayer) maxOf(layer.height, measureTextLayerHeight(layer)) else null
            if (layer.perspective.mode == PerspectiveMode.FREE_WARP && layer.perspective.meshPoints.size == 32) {
                val b = PerspectiveWarpEngine.computeExpandedCanvasBounds(layer, measuredH)
                return listOf(PointF(b.left, b.top), PointF(b.right, b.top), PointF(b.right, b.bottom), PointF(b.left, b.bottom))
            }
            val lw = layer.width.finiteOr(100f) * layer.scaleX.finiteOr(1f)
            val lh = (measuredH ?: layer.height).finiteOr(100f) * layer.scaleY.finiteOr(1f)
            val rad = Math.toRadians(layer.rotation.finiteOr(0f).toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            fun pCorner(nx: Float, ny: Float): PointF {
                val lx = (nx - 0.5f) * lw
                val ly = (ny - 0.5f) * lh
                return PointF(layer.x + lx * cosA - ly * sinA, layer.y + lx * sinA + ly * cosA)
            }
            val p = layer.perspective
            return listOf(
                pCorner(p.tlX, p.tlY),
                pCorner(p.trX, p.trY),
                pCorner(p.brX, p.brY),
                pCorner(p.blX, p.blY)
            )
        }
        val local = computeLocalTightBounds(layer)
        val padX = if (includeTextSelectionPad && layer is TextLayer && !hasCachedText3DTightBounds(layer)) {
            (layer.fontSize * 0.05f).coerceIn(3f, 7f)
        } else if (includeTextSelectionPad && layer is TextLayer) 1.5f else 0f
        val padY = if (includeTextSelectionPad && layer is TextLayer && !hasCachedText3DTightBounds(layer)) {
            (layer.fontSize * 0.04f).coerceIn(3f, 5f)
        } else if (includeTextSelectionPad && layer is TextLayer) 1.5f else 0f
        val x0 = (local.left - padX) * layer.scaleX
        val x1 = (local.right + padX) * layer.scaleX
        val y0 = (local.top - padY) * layer.scaleY
        val y1 = (local.bottom + padY) * layer.scaleY
        val l = minOf(x0, x1)
        val r = maxOf(x0, x1)
        val t = minOf(y0, y1)
        val b = maxOf(y0, y1)
        val pts = floatArrayOf(l, t, r, t, r, b, l, b)
        val rX = layer.rotateX.finiteOr(0f)
        val rY = layer.rotateY.finiteOr(0f)
        if (rX != 0f || rY != 0f) {
            val cam = Camera()
            val camM = Matrix()
            cam.save()
            cam.setLocation(0f, 0f, -12f)
            cam.rotateX(rX)
            cam.rotateY(rY)
            cam.getMatrix(camM)
            cam.restore()
            camM.mapPoints(pts)
        }
        val rad = Math.toRadians(layer.rotation.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        fun mapPt(lx: Float, ly: Float) = PointF(
            layer.x + lx * cosA - ly * sinA,
            layer.y + lx * sinA + ly * cosA
        )
        return listOf(
            mapPt(pts[0], pts[1]),
            mapPt(pts[2], pts[3]),
            mapPt(pts[4], pts[5]),
            mapPt(pts[6], pts[7])
        )
    }

    fun computeGroupWorldAabb(group: GroupLayer, layers: List<CanvasLayer>): RectF {
        val descIds = LayerGroupUtils.collectDescendantIds(group.id, layers)
        val members = layers.filter { it.id in descIds && it !is GroupLayer }
        if (members.isEmpty()) return computeWorldTightAabb(group)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (m in members) {
            val b = computeWorldTightAabb(m)
            minX = minOf(minX, b.left)
            minY = minOf(minY, b.top)
            maxX = maxOf(maxX, b.right)
            maxY = maxOf(maxY, b.bottom)
        }
        return if (minX.isFinite() && minY.isFinite() && maxX.isFinite() && maxY.isFinite()) {
            RectF(minX, minY, maxX, maxY)
        } else {
            computeWorldTightAabb(group)
        }
    }

    fun computeWorldTightAabb(layer: CanvasLayer): RectF {
        if (layer.perspective.enabled && !layer.perspective.isIdentity()) {
            val measuredH = if (layer is TextLayer) maxOf(layer.height, measureTextLayerHeight(layer)) else null
            return PerspectiveWarpEngine.computeExpandedCanvasBounds(layer, measuredH)
        }
        val corners = computeWorldTightCorners(layer)
        var minX = corners[0].x
        var minY = corners[0].y
        var maxX = corners[0].x
        var maxY = corners[0].y
        for (i in 1 until corners.size) {
            val c = corners[i]
            if (c.x < minX) minX = c.x
            if (c.y < minY) minY = c.y
            if (c.x > maxX) maxX = c.x
            if (c.y > maxY) maxY = c.y
        }
        return RectF(minX, minY, maxX, maxY)
    }

    /** Clamps scale magnitude to `>= minMag` while preserving horizontal/vertical flip sign. */
    fun clampSignedScale(scale: Float, minMag: Float = 0.02f): Float {
        val safe = if (scale.isFinite()) scale else 1f
        return if (safe < 0f) -abs(safe).coerceAtLeast(minMag) else safe.coerceAtLeast(minMag)
    }

    /**
     * Computes `(x, y)` for [layer] scaled to `(newScaleX, newScaleY)` so its visual Top-Left
     * corner remains locked at its exact pre-resize world-space canvas coordinates (even when rotated or flipped).
     */
    fun computeTopLeftAnchoredPosition(
        layer: CanvasLayer,
        newScaleX: Float,
        newScaleY: Float,
        rotationDeg: Float = layer.rotation
    ): Pair<Float, Float> {
        val local = computeLocalTightBounds(layer)
        val oldL = minOf(local.left * layer.scaleX, local.right * layer.scaleX)
        val oldT = minOf(local.top * layer.scaleY, local.bottom * layer.scaleY)
        val newL = minOf(local.left * newScaleX, local.right * newScaleX)
        val newT = minOf(local.top * newScaleY, local.bottom * newScaleY)
        val dxLocal = oldL - newL
        val dyLocal = oldT - newT
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        return (layer.x + dxLocal * cs - dyLocal * sn) to (layer.y + dxLocal * sn + dyLocal * cs)
    }

    /**
     * Shifts [newLayerAtOldPos] so its world-space tight corner [anchorCornerIndex]
     * (`0=TL, 1=TR, 2=BR, 3=BL`) matches [oldLayer]'s exact world-space corner.
     */
    fun computeCornerAnchoredPositionAfterResize(
        oldLayer: CanvasLayer,
        newLayerAtOldPos: CanvasLayer,
        anchorCornerIndex: Int = 0
    ): Pair<Float, Float> {
        val oldCorners = computeWorldTightCorners(oldLayer)
        val newCorners = computeWorldTightCorners(newLayerAtOldPos)
        val idx = anchorCornerIndex.coerceIn(0, 3)
        val dx = oldCorners[idx].x - newCorners[idx].x
        val dy = oldCorners[idx].y - newCorners[idx].y
        return (newLayerAtOldPos.x + dx) to (newLayerAtOldPos.y + dy)
    }

    private fun isOpaqueImageHit(layer: ImageLayer, localX: Float, localY: Float): Boolean {
        val bmp = BitmapUtils.getCachedBitmap(layer.imagePath, BitmapUtils.MAX_PREVIEW_DIM, allowSyncDecode = false)
            ?: return true // Fallback to box hit while bitmap is still loading
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return true
        val sx = layer.scaleX.takeIf { abs(it) > 0.001f } ?: 1f
        val sy = layer.scaleY.takeIf { abs(it) > 0.001f } ?: 1f
        val unscaledX = localX / sx
        val unscaledY = localY / sy
        val w = layer.width.coerceAtLeast(1f)
        val h = layer.height.coerceAtLeast(1f)
        val u = (unscaledX + w * 0.5f) / w
        val v = (unscaledY + h * 0.5f) / h
        if (u < -0.06f || u > 1.06f || v < -0.06f || v > 1.06f) return false

        val crop = layer.cropRect.clamped()
        val imgU = (crop.left + u.coerceIn(0f, 1f) * (crop.right - crop.left)).coerceIn(0f, 1f)
        val imgV = (crop.top + v.coerceIn(0f, 1f) * (crop.bottom - crop.top)).coerceIn(0f, 1f)
        val cx = (imgU * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
        val cy = (imgV * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)

        // Forgiving ~12px touch radius in preview bitmap space so thin strokes/typography stay easy to grab
        val rad = (maxOf(bmp.width, bmp.height) / 72).coerceIn(3, 14)
        val step = (rad / 3).coerceAtLeast(1)
        var dy = -rad
        while (dy <= rad) {
            val py = (cy + dy).coerceIn(0, bmp.height - 1)
            var dx = -rad
            while (dx <= rad) {
                val px = (cx + dx).coerceIn(0, bmp.width - 1)
                if (((bmp.getPixel(px, py) ushr 24) and 0xFF) > 20) return true
                dx += step
            }
            dy += step
        }
        return false
    }

    fun hitTestLayer(
        layers: List<CanvasLayer>,
        canvasX: Float,
        canvasY: Float,
        minHitSizeCanvas: Float = 44f
    ): CanvasLayer? {
        val byId = layers.associateBy { it.id }
        val minHit = minHitSizeCanvas.coerceIn(8f, 72f)
        val tightPad = (minHit * 0.25f).coerceIn(4f, 14f)
        val outerPad = (minHit * 0.50f).coerceIn(8f, 24f)
        var firstExpandedSmallHit: CanvasLayer? = null

        fun pointInQuad(px: Float, py: Float, q: List<PointF>, pad: Float): Boolean {
            if (q.size != 4) return false
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (c in q) {
                if (c.x < minX) minX = c.x
                if (c.y < minY) minY = c.y
                if (c.x > maxX) maxX = c.x
                if (c.y > maxY) maxY = c.y
            }
            if (px < minX - pad || px > maxX + pad || py < minY - pad || py > maxY + pad) return false
            var pos = 0; var neg = 0
            for (i in 0 until 4) {
                val a = q[i]; val b = q[(i + 1) % 4]
                val cross = (b.x - a.x) * (py - a.y) - (b.y - a.y) * (px - a.x)
                if (cross >= 0f) pos++ else neg++
                if (pos > 0 && neg > 0) {
                    // Check distance to edge segment within pad
                    val ex = b.x - a.x; val ey = b.y - a.y
                    val lenSq = ex * ex + ey * ey
                    val t = if (lenSq > 1e-4f) (((px - a.x) * ex + (py - a.y) * ey) / lenSq).coerceIn(0f, 1f) else 0f
                    val dx = px - (a.x + t * ex); val dy = py - (a.y + t * ey)
                    if (dx * dx + dy * dy <= pad * pad) return true
                }
            }
            return pos == 4 || neg == 4
        }

        for (layer in layers.asReversed()) {
            if (layer is GroupLayer) continue
            if (!LayerGroupUtils.isEffectivelyVisible(layer, byId) || LayerGroupUtils.isEffectivelyLocked(layer, byId)) continue
            val isSmallExpandable = layer is TextLayer || layer is ShapeLayer

            if (layer.perspective.enabled && !layer.perspective.isIdentity()) {
                val measuredH = if (layer is TextLayer) maxOf(layer.height, measureTextLayerHeight(layer)) else null
                val bounds = runCatching {
                    PerspectiveWarpEngine.computeExpandedCanvasBounds(layer, measuredH)
                }.getOrNull()
                if (bounds != null &&
                    bounds.left.isFinite() && bounds.top.isFinite() &&
                    bounds.right.isFinite() && bounds.bottom.isFinite()
                ) {
                    if (bounds.width() < 32f) {
                        val cx = bounds.centerX()
                        bounds.left = cx - 16f; bounds.right = cx + 16f
                    }
                    if (bounds.height() < 32f) {
                        val cy = bounds.centerY()
                        bounds.top = cy - 16f; bounds.bottom = cy + 16f
                    }
                    val isTightHit = canvasX in (bounds.left - tightPad)..(bounds.right + tightPad) &&
                        canvasY in (bounds.top - tightPad)..(bounds.bottom + tightPad)
                    if (isTightHit) return layer
                    bounds.inset(-outerPad, -outerPad)
                    if (isSmallExpandable) {
                        val extraW = ((minHit - bounds.width()) * 0.5f).coerceAtLeast(0f)
                        val extraH = ((minHit - bounds.height()) * 0.5f).coerceAtLeast(0f)
                        bounds.inset(-extraW, -extraH)
                    }
                    if (bounds.contains(canvasX, canvasY)) {
                        if (isSmallExpandable) {
                            if (firstExpandedSmallHit == null) firstExpandedSmallHit = layer
                        } else {
                            return firstExpandedSmallHit ?: layer
                        }
                    }
                    continue
                }
            }

            val l3d = layer3dOf(layer)
            val has3dCamera = layer.rotateX.finiteOr(0f) != 0f ||
                layer.rotateY.finiteOr(0f) != 0f ||
                (layer is TextLayer && layer.is3dTextEnabled && (layer.rotate3dX != 0f || layer.rotate3dY != 0f || layer.rotate3dZ != 0f)) ||
                (l3d?.enabled == true && (l3d.rotateX != 0f || l3d.rotateY != 0f || l3d.rotateZ != 0f))

            if (has3dCamera) {
                val quad = computeWorldTightCorners(layer, includeTextSelectionPad = layer is TextLayer)
                if (pointInQuad(canvasX, canvasY, quad, tightPad)) return layer
                if (pointInQuad(canvasX, canvasY, quad, outerPad)) {
                    if (isSmallExpandable) {
                        if (firstExpandedSmallHit == null) firstExpandedSmallHit = layer
                    } else {
                        return firstExpandedSmallHit ?: layer
                    }
                }
                continue
            }

            val lxPos = layer.x.finiteOr(0f)
            val lyPos = layer.y.finiteOr(0f)
            val lRot = layer.rotation.finiteOr(0f)
            val sx = layer.scaleX.finiteOr(1f).let { if (abs(it) < 0.01f) 0.01f else it }
            val sy = layer.scaleY.finiteOr(1f).let { if (abs(it) < 0.01f) 0.01f else it }
            val dx = canvasX - lxPos
            val dy = canvasY - lyPos
            val rad = -Math.toRadians(lRot.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val localX = dx * cosA - dy * sinA
            val localY = dx * sinA + dy * cosA
            val localTight = computeLocalTightBounds(layer)
            val rawTightL = minOf(localTight.left * sx, localTight.right * sx).finiteOr(-16f)
            val rawTightR = maxOf(localTight.left * sx, localTight.right * sx).finiteOr(16f)
            val rawTightT = minOf(localTight.top * sy, localTight.bottom * sy).finiteOr(-16f)
            val rawTightB = maxOf(localTight.top * sy, localTight.bottom * sy).finiteOr(16f)
            val tightL = if (rawTightR - rawTightL < 32f) (rawTightL + rawTightR) * 0.5f - 16f else rawTightL
            val tightR = if (rawTightR - rawTightL < 32f) (rawTightL + rawTightR) * 0.5f + 16f else rawTightR
            val tightT = if (rawTightB - rawTightT < 32f) (rawTightT + rawTightB) * 0.5f - 16f else rawTightT
            val tightB = if (rawTightB - rawTightT < 32f) (rawTightT + rawTightB) * 0.5f + 16f else rawTightB

            val has3dTransform = l3d?.enabled == true || (layer is TextLayer && layer.is3dTextEnabled)

            if (layer is ImageLayer) {
                val l = tightL - outerPad
                val r = tightR + outerPad
                val t = tightT - outerPad
                val b = tightB + outerPad
                if (localX in l..r && localY in t..b && (has3dTransform || isOpaqueImageHit(layer, localX, localY))) {
                    return firstExpandedSmallHit ?: layer
                }
                continue
            }

            val mat3dPad = maxOf(
                if (psFilterOf(layer)?.material3d?.enabled == true) {
                    (psFilterOf(layer)!!.material3d.extrusionDepth * 0.35f + 16f).coerceIn(12f, 48f)
                } else 0f,
                if (l3d?.enabled == true) (l3d.depth * 0.5f + 12f).coerceIn(12f, 48f) else 0f,
                if (layer is TextLayer && layer.is3dTextEnabled) (layer.depth3d * 0.5f + 12f).coerceIn(12f, 48f) else 0f
            )
            val isTightHit = localX in (tightL - tightPad - mat3dPad)..(tightR + tightPad + mat3dPad) &&
                localY in (tightT - tightPad - mat3dPad)..(tightB + tightPad + mat3dPad)
            if (isTightHit) return layer

            var l = tightL - outerPad - mat3dPad
            var r = tightR + outerPad + mat3dPad
            var t = tightT - outerPad - mat3dPad
            var b = tightB + outerPad + mat3dPad
            if (isSmallExpandable) {
                val curW = r - l
                val curH = b - t
                if (curW < minHit) {
                    val extra = (minHit - curW) * 0.5f
                    l -= extra; r += extra
                }
                if (curH < minHit) {
                    val extra = (minHit - curH) * 0.5f
                    t -= extra; b += extra
                }
            }
            if (localX in l..r && localY in t..b) {
                if (isSmallExpandable) {
                    if (firstExpandedSmallHit == null) firstExpandedSmallHit = layer
                } else {
                    return firstExpandedSmallHit ?: layer
                }
            }
        }
        return firstExpandedSmallHit
    }

    private fun drawBackground(
        canvas: Canvas,
        bg: CanvasBackground,
        w: Float,
        h: Float,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        when (bg) {
            is CanvasBackground.Transparent -> Unit
            is CanvasBackground.SolidColor -> {
                val p = scratch.fillPaint.apply {
                    reset()
                    style = Paint.Style.FILL
                    color = bg.color
                }
                canvas.drawRect(0f, 0f, w, h, p)
            }
            is CanvasBackground.Gradient -> {
                val p = scratch.fillPaint.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG
                    style = Paint.Style.FILL
                    shader = buildGradientShader(bg.config, 0f, 0f, w, h)
                }
                canvas.drawRect(0f, 0f, w, h, p)
            }
            is CanvasBackground.Image -> {
                val bgDim = if (synchronous) bitmapMaxDim else minOf(bitmapMaxDim, DeviceTierManager.maxWorkingProxyEdgePx)
                val shouldSyncAsset = synchronous || bg.imagePath.startsWith(BitmapUtils.ASSET_PREFIX)
                val bmp = BitmapUtils.getCachedBitmap(
                    path = bg.imagePath,
                    maxDim = bgDim,
                    allowSyncDecode = shouldSyncAsset,
                    preferRgb565 = !synchronous
                )
                if (bmp != null && !bmp.isRecycled) {
                    val srcW = bmp.width.toFloat()
                    val srcH = bmp.height.toFloat()
                    val scale = maxOf(w / srcW, h / srcH)
                    val drawW = srcW * scale
                    val drawH = srcH * scale
                    val left = (w - drawW) / 2f
                    val top = (h - drawH) / 2f
                    val dst = scratch.rectF.apply { set(left, top, left + drawW, top + drawH) }
                    val p = scratch.paint.apply {
                        reset()
                        flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                    }
                    canvas.drawBitmap(bmp, null, dst, p)
                } else if (bg.imagePath.contains("new_project_cover", ignoreCase = true) ||
                    (!bg.imagePath.startsWith(BitmapUtils.ASSET_PREFIX) && !java.io.File(bg.imagePath).exists())
                ) {
                    canvas.drawColor(0xFFFFFFFF.toInt())
                } else {
                    canvas.drawColor(0xFF161616.toInt())
                }
            }
        }
    }


    fun drawLayer(
        canvas: Canvas,
        layer: CanvasLayer,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        val safeBitmapMaxDim = bitmapMaxDim.coerceAtLeast(32)
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val safeW = layer.width.finiteOr(100f).coerceAtLeast(1f)
        val hw = safeW / 2f
        val hh = if (layer is TextLayer) {
            maxOf(layer.height.finiteOr(64f), measureTextLayerHeight(layer)).coerceAtLeast(1f) / 2f
        } else {
            layer.height.finiteOr(100f).coerceAtLeast(1f) / 2f
        }

        val saveCount = canvas.save()
        canvas.translate(layer.x.finiteOr(0f), layer.y.finiteOr(0f))
        canvas.rotate(layer.rotation.finiteOr(0f))

        val rX = layer.rotateX.finiteOr(0f)
        val rY = layer.rotateY.finiteOr(0f)
        if (rX != 0f || rY != 0f) {
            val cam = scratch.camera
            cam.save()
            cam.setLocation(0f, 0f, -12f)
            cam.rotateX(rX)
            cam.rotateY(rY)
            scratch.camMatrix.reset()
            cam.getMatrix(scratch.camMatrix)
            cam.restore()
            canvas.concat(scratch.camMatrix)
        }

        val isFreeWarpMesh = layer.perspective.enabled &&
            layer.perspective.mode == PerspectiveMode.FREE_WARP &&
            layer.perspective.meshPoints.size == 32 &&
            layer !is GroupLayer

        if (isFreeWarpMesh) {
            val effH = hh * 2f
            val pad = maxOf(
                layer.shadow.blurRadius.finiteOr(0f) * 2f + abs(layer.shadow.offsetX.finiteOr(0f)) + abs(layer.shadow.offsetY.finiteOr(0f)),
                layer.stroke.width.finiteOr(0f) * 2f,
                24f
            ).coerceAtMost(120f)
            val maxWarpDim = maxOf(32, minOf(safeBitmapMaxDim, 1440))
            val srcW = (safeW + pad * 2f).roundToInt().coerceIn(32, maxWarpDim)
            val srcH = (effH + pad * 2f).roundToInt().coerceIn(32, maxWarpDim)
            val offBmp = Bitmap.createBitmap(srcW, srcH, Bitmap.Config.ARGB_8888)
            val offC = Canvas(offBmp)
            val sxOff = srcW.toFloat() / (layer.width + pad * 2f).coerceAtLeast(1f)
            val syOff = srcH.toFloat() / (effH + pad * 2f).coerceAtLeast(1f)
            offC.translate(srcW / 2f, srcH / 2f)
            offC.scale(sxOff, syOff)
            try {
                when (layer) {
                    is TextLayer -> MaskRenderer.drawWithMasksSoftware(offC, layer.width, effH, layer.shapeMask, layer.bezierMask, layer.rasterMask) { tc ->
                        drawTextLayer(tc, layer, bitmapMaxDim, synchronous)
                    }
                    is ImageLayer -> MaskRenderer.drawWithMasksSoftware(offC, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { tc ->
                        drawImageLayer(tc, layer, bitmapMaxDim, synchronous)
                    }
                    is ShapeLayer -> MaskRenderer.drawWithMasksSoftware(offC, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { tc ->
                        drawShapeLayer(tc, layer, bitmapMaxDim, synchronous)
                    }
                    is VectorLayer -> MaskRenderer.drawWithMasksSoftware(offC, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { tc ->
                        drawUniversalOrDirect(tc, layer, bitmapMaxDim, synchronous) { drawVectorLayer(it, layer) }
                    }
                    is DrawingLayer -> MaskRenderer.drawWithMasksSoftware(offC, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { tc ->
                        drawUniversalOrDirect(tc, layer, bitmapMaxDim, synchronous) { drawDrawingLayer(it, layer) }
                    }
                    is BezierLayer -> MaskRenderer.drawWithMasksSoftware(offC, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { tc ->
                        drawUniversalOrDirect(tc, layer, bitmapMaxDim, synchronous) { drawBezierLayer(it, layer) }
                    }
                    is ArrowLayer -> MaskRenderer.drawWithMasksSoftware(offC, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { tc ->
                        drawUniversalOrDirect(tc, layer, bitmapMaxDim, synchronous) { drawArrowLayer(it, layer) }
                    }
                    else -> Unit
                }
                val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                val drawPaint = scratch.paint.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                    alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
                }
                PerspectiveWarpEngine.drawBitmapWithPerspectiveOrWarp(
                    canvas = canvas,
                    localBmp = offBmp,
                    boxW = layer.width + pad * 2f,
                    boxH = effH + pad * 2f,
                    scaleX = layer.scaleX,
                    scaleY = layer.scaleY,
                    perspective = layer.perspective,
                    paint = drawPaint
                )
            } catch (t: Throwable) {
                android.util.Log.w("CanvasRenderer", "drawLayer(perspective) failed for ${layer::class.simpleName}", t)
            } finally {
                if (!offBmp.isRecycled) offBmp.recycle()
            }
            canvas.restoreToCount(saveCount)
            return
        }

        val safeScaleX = layer.scaleX.finiteOr(1f).let { if (abs(it) < 0.001f) 0.001f else it }
        val safeScaleY = layer.scaleY.finiteOr(1f).let { if (abs(it) < 0.001f) 0.001f else it }
        canvas.scale(safeScaleX, safeScaleY)

        if (layer.perspective.enabled && !layer.perspective.isIdentity()) {
            val p = layer.perspective
            val w = hw * 2f
            val h = hh * 2f
            val src4 = scratch.float8Src
            src4[0] = -hw; src4[1] = -hh; src4[2] = hw; src4[3] = -hh
            src4[4] = hw; src4[5] = hh; src4[6] = -hw; src4[7] = hh
            val dst4 = scratch.float8Dst
            dst4[0] = -hw + p.tlX.finiteOr(0f) * w; dst4[1] = -hh + p.tlY.finiteOr(0f) * h
            dst4[2] = -hw + p.trX.finiteOr(1f) * w; dst4[3] = -hh + p.trY.finiteOr(0f) * h
            dst4[4] = -hw + p.brX.finiteOr(1f) * w; dst4[5] = -hh + p.brY.finiteOr(1f) * h
            dst4[6] = -hw + p.blX.finiteOr(0f) * w; dst4[7] = -hh + p.blY.finiteOr(1f) * h
            scratch.perspMatrix.reset()
            if (scratch.perspMatrix.setPolyToPoly(src4, 0, dst4, 0, 4)) {
                canvas.concat(scratch.perspMatrix)
            }
        } else if (layer.perspectiveX.finiteOr(0f) != 0f || layer.perspectiveY.finiteOr(0f) != 0f) {
            val px = layer.perspectiveX.finiteOr(0f).coerceIn(-0.45f, 0.45f) * hw
            val py = layer.perspectiveY.finiteOr(0f).coerceIn(-0.45f, 0.45f) * hh
            val src = scratch.float8Src
            src[0] = -hw; src[1] = -hh; src[2] = hw; src[3] = -hh
            src[4] = hw; src[5] = hh; src[6] = -hw; src[7] = hh
            val dst = scratch.float8Dst
            dst[0] = -hw + px; dst[1] = -hh + py
            dst[2] = hw - px; dst[3] = -hh - py
            dst[4] = hw + px; dst[5] = hh + py
            dst[6] = -hw - px; dst[7] = hh - py
            scratch.perspMatrix.reset()
            if (scratch.perspMatrix.setPolyToPoly(src, 0, dst, 0, 4)) {
                canvas.concat(scratch.perspMatrix)
            }
        }

        val safeOpacity = layer.opacity.finiteOr(1f).coerceIn(0f, 1f)
        if (safeOpacity < 0.995f) {
            val alpha = (safeOpacity * 255f).toInt()
            if (layer.perspective.enabled) {
                canvas.saveLayerAlpha(null, alpha)
            } else {
                val extraTextPad = if (layer is TextLayer) {
                    maxOf(
                        abs(layer.paddingLeft.finiteOr(0f)),
                        abs(layer.paddingRight.finiteOr(0f)),
                        abs(layer.paddingTop.finiteOr(0f)),
                        abs(layer.paddingBottom.finiteOr(0f)),
                        0f
                    )
                } else 0f
                val margin = maxOf(320f, extraTextPad + 96f).coerceAtMost(960f)
                canvas.saveLayerAlpha(-hw - margin, -hh - margin, hw + margin, hh + margin, alpha)
            }
        }

        try {
            when (layer) {
                is TextLayer -> {
                    val effH = hh * 2f
                    MaskRenderer.drawWithMasksSoftware(canvas, layer.width, effH, layer.shapeMask, layer.bezierMask, layer.rasterMask) { targetC ->
                        drawTextLayer(targetC, layer, bitmapMaxDim, synchronous)
                    }
                }
                is ImageLayer -> {
                    MaskRenderer.drawWithMasksSoftware(canvas, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { targetC ->
                        drawImageLayer(targetC, layer, bitmapMaxDim, synchronous)
                    }
                }
                is ShapeLayer -> {
                    MaskRenderer.drawWithMasksSoftware(canvas, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { targetC ->
                        drawShapeLayer(targetC, layer, bitmapMaxDim, synchronous)
                    }
                }
                is DrawingLayer -> MaskRenderer.drawWithMasksSoftware(canvas, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { targetC ->
                    drawUniversalOrDirect(targetC, layer, bitmapMaxDim, synchronous) { drawDrawingLayer(it, layer) }
                }
                is BezierLayer -> MaskRenderer.drawWithMasksSoftware(canvas, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { targetC ->
                    drawUniversalOrDirect(targetC, layer, bitmapMaxDim, synchronous) { drawBezierLayer(it, layer) }
                }
                is ArrowLayer -> MaskRenderer.drawWithMasksSoftware(canvas, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { targetC ->
                    drawUniversalOrDirect(targetC, layer, bitmapMaxDim, synchronous) { drawArrowLayer(it, layer) }
                }
                is VectorLayer -> {
                    MaskRenderer.drawWithMasksSoftware(canvas, layer.width, layer.height, layer.shapeMask, layer.bezierMask, layer.rasterMask) { targetC ->
                        drawUniversalOrDirect(targetC, layer, bitmapMaxDim, synchronous) { drawVectorLayer(it, layer) }
                    }
                }
                is GroupLayer -> { /* Folder container; children render in layer order */ }
            }
            if (layer is ShapeLayer || layer is BezierLayer || layer is ImageLayer) {
                TextWrapEngine.drawInShapeText(canvas, layer, activeProjectLayers.get() ?: emptyList())
            }
        } catch (t: Throwable) {
            // Prevent malformed parameters or recycled bitmaps from crashing live preview/export
            android.util.Log.w("CanvasRenderer", "drawLayer failed for ${layer::class.simpleName}", t)
        }

        canvas.restoreToCount(saveCount)
    }

    fun buildTextureShader(
        texturePath: String?,
        textureScale: Float,
        targetW: Float,
        targetH: Float,
        maintainRatio: Boolean = true,
        centered: Boolean = true,
        layerScaleX: Float = 1f,
        layerScaleY: Float = 1f
    ): Shader? {
        if (texturePath.isNullOrBlank()) return null
        val bmp = BitmapUtils.getCachedBitmap(texturePath, 1024, allowSyncDecode = true) ?: return null
        if (bmp.isRecycled) return null
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        val userScale = textureScale.coerceIn(0.2f, 4f)
        val tileMode = if (userScale < 0.98f) Shader.TileMode.REPEAT else Shader.TileMode.CLAMP
        val shader = BitmapShader(bmp, tileMode, tileMode)
        val absLsx = abs(layerScaleX).let { if (it.isFinite() && it > 0.01f) it else 1f }
        val absLsy = abs(layerScaleY).let { if (it.isFinite() && it > 0.01f) it else 1f }
        val sx: Float
        val sy: Float
        if (maintainRatio) {
            val effW = targetW * absLsx
            val effH = targetH * absLsy
            val base = maxOf(effW / bw, effH / bh) * userScale
            sx = base / absLsx
            sy = base / absLsy
        } else {
            sx = (targetW / bw) * userScale
            sy = (targetH / bh) * userScale
        }
        val m = scratchDraw.get()?.matrix ?: Matrix()
        m.reset()
        m.setScale(sx, sy)
        if (centered) {
            m.postTranslate(-(bw * sx) / 2f, -(bh * sy) / 2f)
        } else {
            m.postTranslate((targetW - bw * sx) / 2f, (targetH - bh * sy) / 2f)
        }
        shader.setLocalMatrix(m)
        return shader
    }

    fun isComplexUnicodeScript(text: CharSequence): Boolean {
        for (i in 0 until text.length) {
            val ch = text[i].code
            // Arabic, Hebrew, Syriac, Thaana + Indic (Devanagari, Malayalam, Tamil, etc.) + Thai/Lao/Myanmar/Khmer + Arabic Presentation Forms
            if (ch in 0x0590..0x08FF || ch in 0x0900..0x109F || ch in 0x1780..0x17FF || ch in 0xFB50..0xFEFF) {
                return true
            }
        }
        return false
    }

    /** True for cursive/connected RTL scripts (Arabic, Urdu, Persian, Syriac) where Paint.letterSpacing breaks glyph joining. */
    fun isCursiveRtlScript(text: CharSequence): Boolean {
        for (i in 0 until text.length) {
            val ch = text[i].code
            if (ch in 0x0600..0x077F || ch in 0x08A0..0x08FF || ch in 0xFB50..0xFDFF || ch in 0xFE70..0xFEFF) {
                return true
            }
        }
        return false
    }

    private fun resolveTextDirectionHeuristic(direction: TextDirectionMode): android.text.TextDirectionHeuristic = when (direction) {
        TextDirectionMode.LTR -> TextDirectionHeuristics.LTR
        TextDirectionMode.RTL -> TextDirectionHeuristics.RTL
        TextDirectionMode.AUTO -> TextDirectionHeuristics.FIRSTSTRONG_LTR
    }

    /** True if the paragraph's direction is RTL (explicit RTL override or first strong directional RTL char). */
    fun isParagraphRtl(
        text: CharSequence,
        start: Int = 0,
        end: Int = text.length,
        direction: TextDirectionMode = TextDirectionMode.AUTO
    ): Boolean {
        if (direction == TextDirectionMode.LTR) return false
        if (direction == TextDirectionMode.RTL) return true
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        if (s >= e) return false
        return TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, s, e - s)
    }

    /** Maps physical Left/Center/Right/Justify to StaticLayout Alignment accounting for RTL paragraphs. */
    fun resolveStaticLayoutAlignment(
        text: CharSequence,
        alignment: TextAlignMode,
        direction: TextDirectionMode = TextDirectionMode.AUTO
    ): Layout.Alignment {
        val rtl = isParagraphRtl(text, direction = direction)
        return when (alignment) {
            TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL ->
                if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER ->
                Layout.Alignment.ALIGN_CENTER
            TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT ->
                if (rtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
        }
    }

    /** Applies per-paragraph physical AlignmentSpan so even mixed English + Arabic + Malayalam lines align identically. */
    fun applyPhysicalParagraphAlignSpans(
        spannable: SpannableString,
        alignment: TextAlignMode,
        direction: TextDirectionMode = TextDirectionMode.AUTO
    ) {
        val len = spannable.length
        if (len == 0) return
        val str = spannable.toString()
        var pStart = 0
        while (pStart <= len) {
            val nl = str.indexOf('\n', pStart)
            val pEnd = if (nl == -1) len else nl + 1
            if (pEnd > pStart) {
                val rtl = isParagraphRtl(str, pStart, if (nl == -1) len else nl, direction)
                val align = when (alignment) {
                    TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL ->
                        if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
                    TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER ->
                        Layout.Alignment.ALIGN_CENTER
                    TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT ->
                        if (rtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
                }
                spannable.setSpan(
                    android.text.style.AlignmentSpan.Standard(align),
                    pStart,
                    pEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (nl == -1) break
            pStart = nl + 1
        }
    }

    private fun isIndicViramaOrJoiner(code: Int): Boolean {
        return code == 0x200D || code == 0x200C ||
            code == 0x0D4D || // Malayalam Chandrakala
            code == 0x094D || // Devanagari Halant
            code == 0x09CD || // Bengali
            code == 0x0A4D || // Gurmukhi
            code == 0x0ACD || // Gujarati
            code == 0x0B4D || // Oriya
            code == 0x0BCD || // Tamil
            code == 0x0C4D || // Telugu
            code == 0x0CCD || // Kannada
            code == 0x0DCA    // Sinhala
    }

    private val visualClusterCache = LruCache<String, List<String>>(64)

    /** Splits text into visual grapheme/akshara clusters so Malayalam conjuncts (ക്ക, ക്ഷ, ന്റ), matras (കാ), and emojis never split. */
    fun splitVisualClusters(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        if (text.length <= 2000) {
            visualClusterCache.get(text)?.let { return it }
        }
        val bi = java.text.BreakIterator.getCharacterInstance()
        bi.setText(text)
        val raw = ArrayList<String>()
        var start = bi.first()
        var end = bi.next()
        while (end != java.text.BreakIterator.DONE) {
            raw.add(text.substring(start, end))
            start = end
            end = bi.next()
        }
        val merged = ArrayList<String>(raw.size)
        var i = 0
        while (i < raw.size) {
            val sb = StringBuilder(raw[i])
            while (i + 1 < raw.size) {
                val lastCp = Character.codePointBefore(sb, sb.length)
                val nextFirstCp = Character.codePointAt(raw[i + 1], 0)
                if (isIndicViramaOrJoiner(lastCp) || nextFirstCp == 0x200D) {
                    i++
                    sb.append(raw[i])
                } else {
                    break
                }
            }
            merged.add(sb.toString())
            i++
        }
        if (text.length <= 2000) {
            visualClusterCache.put(text, merged)
        }
        return merged
    }

    private fun configureTextPaintForLayer(paint: TextPaint, layer: TextLayer, typeface: Typeface) {
        paint.typeface = typeface
        val needsWeightFakeBold = layer.fontWeight >= 600 &&
            !typeface.isBold &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || typeface.weight < 550)
        paint.isFakeBoldText = layer.fauxBold || (layer.isBold && !typeface.isBold) || needsWeightFakeBold
        paint.textSkewX = if (layer.fauxItalic || (layer.isItalic && !typeface.isItalic)) -0.25f else 0f
        val scriptScale = if (layer.isSuperscript || layer.isSubscript) 0.62f else 1f
        paint.textSize = (layer.fontSize.finiteOr(32f) * scriptScale).coerceAtLeast(4f)
        paint.textScaleX = layer.horizontalScale.finiteOr(1f).coerceIn(0.25f, 3f)
        paint.isUnderlineText = layer.isUnderline
        paint.isStrikeThruText = layer.isStrikethrough
        val isComplexScript = isComplexUnicodeScript(layer.text)
        val opticalAdj = if (layer.kerningMode == KerningMode.OPTICAL) -0.015f else 0f
        // Keep letterSpacing = 0 on Arabic/Malayalam/Indic so conjuncts, viramas, and cursive ligatures never break.
        val rawSpacing = layer.letterSpacing.finiteOr(0f) + opticalAdj + (layer.kerningValue.finiteOr(0f) / 1000f)
        paint.letterSpacing = if (isComplexScript) 0f else rawSpacing.coerceIn(-0.5f, 5f)
        paint.fontFeatureSettings = if (isComplexScript) null else buildString {
            append(if (layer.ligaturesEnabled) "'liga' 1, 'clig' 1" else "'liga' 0, 'clig' 0")
            append(if (layer.kerningMode == KerningMode.METRICS) ", 'kern' 1" else ", 'kern' 0")
            append(if (layer.contextualAlternates || layer.stylisticAlternates) ", 'calt' 1" else ", 'calt' 0")
            if (layer.discretionaryLigatures) append(", 'dlig' 1")
            if (layer.swashEnabled) append(", 'swsh' 1, 'cswh' 1")
            if (layer.stylisticAlternates) append(", 'salt' 1")
            if (layer.titlingAlternates) append(", 'titl' 1")
            if (layer.ordinalsEnabled) append(", 'ordn' 1")
            if (layer.fractionsEnabled) append(", 'frac' 1")
        }
        paint.isAntiAlias = true
        paint.isSubpixelText = true
        paint.isLinearText = true
        when (layer.antiAliasMode) {
            TextAntiAliasMode.CRISP -> {
                paint.isFilterBitmap = true
                paint.hinting = Paint.HINTING_ON
            }
            TextAntiAliasMode.SHARP -> {
                paint.isFilterBitmap = false
                paint.hinting = Paint.HINTING_ON
            }
            TextAntiAliasMode.SMOOTH -> {
                paint.isFilterBitmap = true
                paint.hinting = Paint.HINTING_OFF
            }
            TextAntiAliasMode.STRONG -> {
                paint.isFilterBitmap = true
                paint.hinting = Paint.HINTING_ON
            }
        }
    }

    private fun extractLeadingGraphemes(text: String, count: Int): Pair<String, String> {
        if (text.isEmpty() || count <= 0) return "" to text
        val clusters = splitVisualClusters(text)
        if (clusters.isEmpty()) return "" to text
        val take = count.coerceAtMost(clusters.size)
        val head = clusters.subList(0, take).joinToString("")
        val tail = if (take < clusters.size) clusters.subList(take, clusters.size).joinToString("") else ""
        return head to tail
    }

    private fun applyListStylePrefix(raw: String, style: TextListStyle): String {
        if (style == TextListStyle.NONE) return raw
        var idx = 1
        return raw.split('\n').joinToString("\n") { line ->
            val trimmed = line.trimStart()
            if (trimmed.isEmpty()) line
            else when (style) {
                TextListStyle.BULLET -> if (trimmed.startsWith("• ")) line else "• $trimmed"
                TextListStyle.NUMBERED -> {
                    val prefix = "${idx++}. "
                    if (trimmed.matches(Regex("^\\d+\\.\\s+.*"))) line else "$prefix$trimmed"
                }
                TextListStyle.NONE -> line
            }
        }
    }

    private val commonUnicodeFractions = mapOf(
        "1/2" to "½", "1/4" to "¼", "3/4" to "¾",
        "1/3" to "⅓", "2/3" to "⅔",
        "1/5" to "⅕", "2/5" to "⅖", "3/5" to "⅗", "4/5" to "⅘",
        "1/6" to "⅙", "5/6" to "⅚",
        "1/8" to "⅛", "3/8" to "⅜", "5/8" to "⅝", "7/8" to "⅞"
    )

    private fun buildFormattedText(layer: TextLayer): SpannableString {
        var raw = applyListStylePrefix(layer.text.ifEmpty { " " }, layer.listStyle)
        val loc = java.util.Locale.getDefault()
        if (layer.fractionsEnabled) {
            raw = Regex("(?<!\\d)(\\d+/\\d+)(?!\\d)").replace(raw) { m ->
                commonUnicodeFractions[m.value] ?: m.value.replace('/', '⁄')
            }
        }

        val sb = android.text.SpannableStringBuilder()
        if (layer.allCaps) {
            sb.append(raw.uppercase(loc))
        } else if (layer.smallCaps) {
            raw.forEach { ch ->
                if (ch.isLowerCase() && ch.code < 0x0590) {
                    val start = sb.length
                    sb.append(ch.uppercaseChar())
                    sb.setSpan(android.text.style.RelativeSizeSpan(0.75f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else {
                    sb.append(ch)
                }
            }
        } else {
            sb.append(raw)
        }

        val strNow = sb.toString()
        if (layer.ordinalsEnabled) {
            val ordRegex = Regex("\\b(\\d+)(st|nd|rd|th)\\b", RegexOption.IGNORE_CASE)
            ordRegex.findAll(strNow).forEach { m ->
                val sufRange = m.groups[2]?.range ?: return@forEach
                sb.setSpan(android.text.style.SuperscriptSpan(), sufRange.first, sufRange.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(android.text.style.RelativeSizeSpan(0.65f), sufRange.first, sufRange.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (layer.fractionsEnabled) {
            val fracRegex = Regex("(?<!\\d)(\\d+)⁄(\\d+)(?!\\d)")
            fracRegex.findAll(strNow).forEach { m ->
                val numRange = m.groups[1]?.range
                val denRange = m.groups[2]?.range
                if (numRange != null) {
                    sb.setSpan(android.text.style.SuperscriptSpan(), numRange.first, numRange.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(android.text.style.RelativeSizeSpan(0.65f), numRange.first, numRange.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (denRange != null) {
                    sb.setSpan(android.text.style.SubscriptSpan(), denRange.first, denRange.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(android.text.style.RelativeSizeSpan(0.65f), denRange.first, denRange.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        val ss = SpannableString.valueOf(sb)
        applyTextFontSpans(ss, layer)
        return ss
    }

    fun applyTextFontSpansPublic(spannable: android.text.Spannable, layer: TextLayer) {
        applyTextFontSpans(spannable, layer)
    }

    private fun applyTextFontSpans(spannable: android.text.Spannable, layer: TextLayer) {
        if (layer.fontSpans.isEmpty()) return
        val len = spannable.length
        if (len <= 0) return
        val prefixShift = if (layer.listStyle == TextListStyle.NONE) {
            0
        } else {
            val rawWithPrefix = applyListStylePrefix(layer.text.ifEmpty { " " }, layer.listStyle)
            (rawWithPrefix.length - layer.text.length).coerceAtLeast(0)
        }
        for (fp in layer.fontSpans) {
            val s = (fp.start + prefixShift).coerceIn(0, len)
            val e = (fp.end + prefixShift).coerceIn(0, len)
            if (s >= e) continue
            val tf = FontManager.resolveTypeface(fp.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
            spannable.setSpan(
                CustomTypefaceSpan(
                    tf = tf,
                    isBold = layer.isBold,
                    isItalic = layer.isItalic,
                    fontWeight = layer.fontWeight,
                    fauxBold = layer.fauxBold,
                    fauxItalic = layer.fauxItalic
                ),
                s,
                e,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    fun measureTextLayerHeight(layer: TextLayer): Float {
        val key = textMeasureCacheKey(layer, includeBoxAlign = false)
        textHeightCache.get(key)?.let { return it }
        val res = measureTextLayerHeightUncached(layer)
        textHeightCache.put(key, res)
        return res
    }

    private fun measureTextLayerHeightUncached(layer: TextLayer): Float {
        if (abs(layer.curveAngle) > 0.5f) {
            val b = computeCurvedTextBounds(layer)
            return b.height().coerceAtLeast(layer.fontSize * 1.25f)
        }
        val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
        val formatted = buildFormattedText(layer)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        configureTextPaintForLayer(paint, layer, typeface)
        val vScale = layer.verticalScale.coerceIn(0.25f, 3f)
        val effLeading = if (layer.autoLeading) 1.15f else layer.lineSpacing
        if (layer.isVerticalText) {
            val cols = formatted.toString().split('\n')
            val maxChars = (cols.maxOfOrNull { splitVisualClusters(it).size } ?: 1).coerceAtLeast(1)
            val charStep = paint.textSize * effLeading
            val contentH = maxChars * charStep * vScale
            return (contentH + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
                .coerceAtLeast(layer.fontSize * 1.25f)
        }
        val availW = (layer.width - layer.paddingH * 2f - layer.indentLeft - layer.indentRight).roundToInt().coerceAtLeast(32)
        applyPhysicalParagraphAlignSpans(formatted, layer.alignment, layer.textDirection)
        applyParagraphIndentSpans(formatted, layer, paint)
        val layoutAlign = resolveStaticLayoutAlignment(formatted, layer.alignment, layer.textDirection)
        val dirHeuristic = resolveTextDirectionHeuristic(layer.textDirection)
        val hyphFreq = if (layer.hyphenate && !isComplexUnicodeScript(formatted)) Layout.HYPHENATION_FREQUENCY_FULL else Layout.HYPHENATION_FREQUENCY_NONE
        val builder = StaticLayout.Builder.obtain(formatted, 0, formatted.length, paint, availW)
            .setAlignment(layoutAlign)
            .setLineSpacing(0f, effLeading)
            .setTextDirection(dirHeuristic)
            .setIncludePad(true)
            .setHyphenationFrequency(hyphFreq)
        if (layer.alignment == TextAlignMode.JUSTIFY ||
            layer.alignment == TextAlignMode.JUSTIFY_CENTER ||
            layer.alignment == TextAlignMode.JUSTIFY_RIGHT ||
            layer.alignment == TextAlignMode.JUSTIFY_ALL
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
            } else {
                @Suppress("WrongConstant")
                builder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
            }
        }
        if (layer.areaHeight > 0f) {
            val layoutH = builder.build().height
            val naturalH = (layoutH * vScale + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
                .coerceAtLeast(layer.fontSize * 1.25f)
            return if (layer.flowGroupId.isNullOrBlank()) {
                maxOf(layer.areaHeight.coerceAtLeast(layer.fontSize * 1.25f), naturalH)
            } else {
                layer.areaHeight.coerceAtLeast(layer.fontSize * 1.25f)
            }
        }
        if (layer.columnCount > 1) {
            val cols = layer.columnCount.coerceIn(1, 20)
            val gap = layer.columnGap.coerceIn(4f, 80f)
            val colW = ((availW - (cols - 1) * gap) / cols).roundToInt().coerceAtLeast(24)
            val colLayout = StaticLayout.Builder.obtain(formatted, 0, formatted.length, paint, colW)
                .setAlignment(layoutAlign)
                .setLineSpacing(0f, effLeading)
                .setTextDirection(dirHeuristic)
                .setIncludePad(true)
                .setHyphenationFrequency(hyphFreq)
                .build()
            val lineH = ((paint.fontMetrics.descent - paint.fontMetrics.ascent) * effLeading).coerceAtLeast(paint.textSize * 0.9f)
            val linesPerCol = ceil(colLayout.lineCount.toFloat() / cols.toFloat()).toInt().coerceAtLeast(1)
            val estMultiH = (linesPerCol * lineH * vScale + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
                .coerceAtLeast(layer.fontSize * 1.25f)
            return estMultiH
        }
        val layout = builder.build()
        val naturalH = (layout.height * vScale + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
            .coerceAtLeast(layer.fontSize * 1.25f)
        return if (layer.wrapInEnabled) maxOf(layer.width * 0.85f, naturalH) else naturalH
    }

    fun autoFitTextFontSize(layer: TextLayer, allLayers: List<CanvasLayer>): Float {
        val availW = (layer.width - layer.paddingH * 2f - layer.indentLeft - layer.indentRight).coerceAtLeast(32f)
        val boxH = if (layer.areaHeight > 0f) layer.areaHeight else maxOf(layer.height, measureTextLayerHeight(layer))
        var lo = 8f
        var hi = layer.fontSize.coerceIn(10f, 320f)
        var best = lo
        repeat(9) {
            val mid = (lo + hi) * 0.5f
            val probe = layer.copy(fontSize = mid)
            val typeface = FontManager.resolveTypeface(probe.fontKey, probe.isBold, probe.isItalic, probe.fontWeight)
            val formatted = buildFormattedText(probe)
            val paint = AndroidTextPaint(Paint.ANTI_ALIAS_FLAG)
            configureTextPaintForLayer(paint, probe, typeface)
            val effLeading = if (probe.autoLeading) 1.15f else probe.lineSpacing
            val lineH = (paint.fontMetrics.descent - paint.fontMetrics.ascent) * effLeading
            val sp = SpannableString(formatted)
            applyPhysicalParagraphAlignSpans(sp, probe.alignment, probe.textDirection)
            applyParagraphIndentSpans(sp, probe, paint)
            val layoutAlign = resolveStaticLayoutAlignment(sp, probe.alignment, probe.textDirection)
            val dirH = resolveTextDirectionHeuristic(probe.textDirection)
            val obstacles = if (probe.textWrapOptIn || probe.wrapOutActive) {
                TextWrapEngine.collectObstacles(probe, allLayers, -probe.width / 2f + probe.paddingH + probe.indentLeft, -boxH / 2f + probe.paddingV) {
                    computeWorldTightCorners(it)
                }
            } else emptyList()
            val targetLayer = allLayers.firstOrNull { it.id == probe.wrapInTargetLayerId }
            val res = TextWrapEngine.flowMagazineText(
                canvas = null,
                layer = probe,
                spannable = sp,
                fillPaint = paint,
                strokePaint = null,
                availW = availW,
                boxH = (boxH - probe.paddingV * 2f).coerceAtLeast(lineH),
                lineHeight = lineH,
                effLeading = effLeading,
                layoutAlign = layoutAlign,
                dirHeuristic = dirH,
                obstacles = obstacles,
                targetWrapInLayer = targetLayer,
                dryRun = true
            )
            if (!res.overflows) {
                best = mid
                lo = mid
            } else {
                hi = mid
            }
        }
        return best
    }

    /** Computes tight selection bounding box (width, height) hugging rendered text lines cleanly. */
    fun measureTextLayerTightSize(layer: TextLayer): Pair<Float, Float> {
        if (abs(layer.curveAngle) > 0.5f) {
            val b = computeCurvedTextBounds(layer)
            return b.width().coerceAtLeast(48f) to b.height().coerceAtLeast(layer.fontSize * 1.25f)
        }
        return try {
            val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
            val formatted = buildFormattedText(layer)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
            configureTextPaintForLayer(paint, layer, typeface)
            val availW = (layer.width - layer.paddingH * 2f - layer.indentLeft - layer.indentRight).roundToInt().coerceAtLeast(32)
            applyPhysicalParagraphAlignSpans(formatted, layer.alignment, layer.textDirection)
            val layoutAlign = resolveStaticLayoutAlignment(formatted, layer.alignment, layer.textDirection)
            val effLeading = if (layer.autoLeading) 1.15f else layer.lineSpacing
            val layout = StaticLayout.Builder.obtain(formatted, 0, formatted.length, paint, availW)
                .setAlignment(layoutAlign)
                .setLineSpacing(0f, effLeading)
                .setTextDirection(resolveTextDirectionHeuristic(layer.textDirection))
            .setIncludePad(true)
                .build()
            val maxLineW = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: layer.fontSize
            val tightW = (maxLineW + layer.paddingH * 2f + layer.indentLeft + layer.indentRight + 12f).coerceIn(48f, layer.width.coerceAtLeast(64f))
            val tightH = (layout.height * layer.verticalScale.coerceIn(0.25f, 3f) + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
                .coerceAtLeast(layer.fontSize * 1.2f)
            tightW to tightH
        } catch (_: Throwable) {
            layer.width.coerceAtLeast(64f) to layer.height.coerceAtLeast(48f)
        }
    }

    /** Minimum box width needed so explicit lines never auto-wrap when text size grows. */
    fun measureMinUnwrappedTextWidth(layer: TextLayer): Float {
        return try {
            val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
            configureTextPaintForLayer(paint, layer, typeface)
            val lines = buildFormattedText(layer).toString().split('\n')
            val maxLine = lines.maxOfOrNull { paint.measureText(it) } ?: layer.fontSize
            (maxLine + layer.paddingH * 2f + layer.indentLeft + layer.indentRight + 16f).coerceAtLeast(80f)
        } catch (_: Throwable) {
            layer.width.coerceAtLeast(80f)
        }
    }

    /** Minimum box width based on widest single word so wrapping never breaks mid-word into single-letter columns. */
    fun measureMinWordWidth(layer: TextLayer): Float {
        return try {
            val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
            configureTextPaintForLayer(paint, layer, typeface)
            val str = buildFormattedText(layer).toString()
            var maxWord = layer.fontSize
            var i = 0
            val len = str.length
            while (i < len) {
                while (i < len && Character.isWhitespace(str[i])) i++
                if (i >= len) break
                var j = i
                while (j < len && !Character.isWhitespace(str[j])) j++
                val w = paint.measureText(str, i, j)
                if (w > maxWord) maxWord = w
                i = j
            }
            (maxWord + layer.paddingH * 2f + layer.indentLeft + layer.indentRight + 16f)
                .coerceAtLeast(layer.fontSize * 1.4f)
        } catch (_: Throwable) {
            (layer.fontSize * 1.4f).coerceAtLeast(48f)
        }
    }


    private fun applyLayer3DCamera(canvas: Canvas, cfg: Layer3DConfig) {
        if (cfg.rotateX != 0f || cfg.rotateY != 0f || cfg.rotateZ != 0f) {
            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val cam = scratch.camera
            cam.save()
            cam.setLocation(0f, 0f, -14f)
            cam.rotateX(cfg.rotateX)
            cam.rotateY(cfg.rotateY)
            cam.rotateZ(cfg.rotateZ)
            scratch.camMatrix.reset()
            cam.getMatrix(scratch.camMatrix)
            cam.restore()
            canvas.concat(scratch.camMatrix)
        }
    }


    private fun computeLayer3DColor(cfg: Layer3DConfig, baseFallbackColor: Int): Int {
        val baseExtrudeColor = when (cfg.colorMode) {
            1 -> cfg.color
            2 -> cfg.gradient?.resolvedStops()?.firstOrNull()?.color ?: cfg.color
            else -> baseFallbackColor
        }
        val darkFrac = (cfg.darken / 100f).coerceIn(0f, 0.95f)
        val lightFactor = if (cfg.lightEnabled) {
            val radL = Math.toRadians(cfg.lightAngle.toDouble())
            val lightDot = (cos(radL) * 0.5 + sin(radL) * 0.5).toFloat().coerceIn(-1f, 1f)
            val inten = (cfg.lightIntensity / 100f).coerceIn(0f, 1f)
            val shad = (cfg.lightShadow / 100f).coerceIn(0f, 1f)
            (1f - darkFrac * (0.5f + 0.5f * shad) + lightDot * 0.25f * inten).coerceIn(0.12f, 1.15f)
        } else {
            (1f - darkFrac * 0.72f).coerceIn(0.15f, 1f)
        }
        val r0 = (baseExtrudeColor shr 16) and 0xFF
        val g0 = (baseExtrudeColor shr 8) and 0xFF
        val b0 = baseExtrudeColor and 0xFF
        val a0 = ((baseExtrudeColor ushr 24) and 0xFF).coerceAtLeast(180)
        return Color.argb(
            a0,
            (r0 * lightFactor).roundToInt().coerceIn(0, 255),
            (g0 * lightFactor).roundToInt().coerceIn(0, 255),
            (b0 * lightFactor).roundToInt().coerceIn(0, 255)
        )
    }

    private fun applyParagraphIndentSpans(spannable: SpannableString, layer: TextLayer, paint: TextPaint) {
        val len = spannable.length
        if (len == 0) return
        val firstPx = layer.indentFirstLine.roundToInt().coerceAtLeast(0)
        val listAutoHang = when (layer.listStyle) {
            TextListStyle.BULLET -> paint.measureText("• ").roundToInt().coerceAtLeast(16)
            TextListStyle.NUMBERED -> paint.measureText("1. ").roundToInt().coerceAtLeast(20)
            TextListStyle.NONE -> 0
        }
        val restPx = maxOf(layer.hangingIndent.roundToInt().coerceAtLeast(0), listAutoHang)
        if (firstPx == 0 && restPx == 0) return
        val str = spannable.toString()
        var pStart = 0
        while (pStart <= len) {
            val nl = str.indexOf('\n', pStart)
            val pEnd = if (nl == -1) len else nl + 1
            if (pEnd > pStart) {
                spannable.setSpan(
                    android.text.style.LeadingMarginSpan.Standard(firstPx, restPx),
                    pStart,
                    pEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (nl == -1) break
            pStart = nl + 1
        }
    }

    private fun textVisualKey(layer: TextLayer, maxDim: Int, scaleQ: Int = 100): String {
        return "txt_base|${layer.id}|$maxDim|$scaleQ|${layer.text.hashCode()}|${layer.fontKey}|${layer.fontWeight}|${layer.fontSize}|${layer.width}|${layer.height}|" +
            "${layer.color}|${layer.gradient?.hashCode()}|${layer.alignment}|${layer.verticalAlignment}|${layer.textDirection}|${layer.isVerticalText}|" +
            "${layer.kerningMode}|${layer.kerningValue}|${layer.autoLeading}|${layer.horizontalScale}|${layer.verticalScale}|${layer.baselineShift}|" +
            "${layer.allCaps}|${layer.smallCaps}|${layer.isSuperscript}|${layer.isSubscript}|${layer.ligaturesEnabled}|" +
            "${layer.contextualAlternates}|${layer.discretionaryLigatures}|${layer.swashEnabled}|${layer.titlingAlternates}|" +
            "${layer.fauxBold}|${layer.fauxItalic}|${layer.stylisticAlternates}|${layer.ordinalsEnabled}|${layer.fractionsEnabled}|${layer.antiAliasMode}|" +
            "${layer.isBold}|${layer.isItalic}|${layer.isUnderline}|${layer.isStrikethrough}|${layer.letterSpacing}|${layer.lineSpacing}|" +
            "${layer.indentLeft}|${layer.indentRight}|${layer.indentFirstLine}|${layer.spaceBefore}|${layer.spaceAfter}|${layer.hyphenate}|${layer.hangingIndent}|${layer.listStyle}|" +
            "${layer.dropCapEnabled}|${layer.dropCapLines}|${layer.dropCapChars}|${layer.dropCapGap}|${layer.textWrapOptIn}|${layer.textWrapMargin}|${layer.curveAngle}|" +
            "${layer.wrapOutActive}|${layer.wrapOutSide}|${layer.wrapOutContour}|${layer.wrapInEnabled}|${layer.wrapInShape}|${layer.wrapInTargetLayerId}|" +
            "${layer.wrapInPadding}|${layer.wrapInShowBorder}|${layer.wrapInBorderColor}|${layer.wrapInBorderWidth}|" +
            "${layer.columnCount}|${layer.columnGap}|${layer.columnDivider}|${layer.balanceColumns}|${layer.areaHeight}|${layer.ignoreTextWrap}|${layer.flowGroupId}|${layer.flowOrder}|" +
            "${layer.paddingH}|${layer.paddingV}|${layer.paddingLeft}|${layer.paddingRight}|${layer.paddingTop}|${layer.paddingBottom}|" +
            "${layer.textBgColor}|${layer.textBgGradient?.hashCode()}|${layer.textBgRadius}|${layer.texturePath}|${layer.textureScale}|" +
            "${layer.textureMaintainRatio}|${layer.stroke.hashCode()}|${layer.shadow.hashCode()}|${layer.innerShadow.hashCode()}|" +
            "${layer.colorSpans.hashCode()}|${layer.fontSpans.hashCode()}|${layer.depth3d}|${layer.is3dTextEnabled}|${layer.is3dOblique}|" +
            "${layer.obliqueAngle3d}|${layer.darken3d}|${layer.color3dMode}|${layer.color3d}|${layer.gradient3d?.hashCode()}|" +
            "${layer.rotate3dX}|${layer.rotate3dY}|${layer.rotate3dZ}|${layer.light3dEnabled}|${layer.light3dAngle}|" +
            "${layer.light3dIntensity}|${layer.light3dShadow}|${layer.light3dSpecular}|${layer.shadow3dEnabled}|" +
            "${layer.shadow3dColor}|${layer.shadow3dOpacity}|${layer.shadow3dBlur}|${layer.shadow3dExpand}|" +
            "${layer.reflectionEnabled}|${layer.reflectionOpacity}|${layer.reflectionOffsetY}"
    }

    private fun drawTextLayer(
        canvas: Canvas,
        layer: TextLayer,
        bitmapMaxDim: Int = BitmapUtils.MAX_PREVIEW_DIM,
        synchronous: Boolean = false
    ) {
        val safeMaxDim = bitmapMaxDim.coerceAtLeast(32)
        val isSyncCheck = synchronous || safeMaxDim > BitmapUtils.MAX_PREVIEW_DIM
        val isLargePlainCached = !isSyncCheck &&
            (layer.text.length >= 120 || layer.columnCount > 1 || layer.is3dTextEnabled) &&
            !layer.wrapOutActive && !layer.wrapInEnabled && layer.flowGroupId.isNullOrBlank()
        if (layer.psFilter.isActive() || layer.emboss.enabled || !layer.adjustments.isIdentity() || isLargePlainCached) {
            val mat3dCfg = layer.psFilter.resolveEffectiveMaterial3D()
            val bgPad = maxOf(
                abs(layer.paddingLeft.finiteOr(0f)),
                abs(layer.paddingRight.finiteOr(0f)),
                abs(layer.paddingTop.finiteOr(0f)),
                abs(layer.paddingBottom.finiteOr(0f)),
                0f
            )
            val extPad = if (mat3dCfg != null || layer.is3dTextEnabled) {
                maxOf(
                    (mat3dCfg?.extrusionDepth ?: 0f) * 0.75f + (mat3dCfg?.bevelDepth ?: 0f) * 0.35f,
                    layer.depth3d * 0.75f,
                    layer.fontSize * 0.38f,
                    28f
                )
            } else 0f
            val glyphPad = maxOf(layer.fontSize * 0.25f, 18f)
            val pad = maxOf(
                24f,
                layer.shadow.blurRadius.finiteOr(0f) * 2.0f + maxOf(abs(layer.shadow.offsetX.finiteOr(0f)), abs(layer.shadow.offsetY.finiteOr(0f))) +
                    layer.stroke.width.finiteOr(0f) * 2.0f + bgPad + extPad + glyphPad
            ).coerceAtMost(280f)

            // Tight Glyph Bounding Box ONLY (never recursive 3D bounds or giant full-canvas box)
            val tight = computeTextBaseTightBounds(layer)
            val measuredH = maxOf(layer.height.finiteOr(64f), measureTextLayerHeight(layer)).coerceAtLeast(48f)
            val extraRefH = if (layer.reflectionEnabled) measuredH * 0.75f + abs(layer.reflectionOffsetY.finiteOr(0f)) + 32f else 0f
            val tightCx = (tight.left + tight.right) * 0.5f
            val tightCy = (tight.top + tight.bottom) * 0.5f
            val baseW = tight.width().finiteOr(120f).coerceAtLeast(24f)
            val baseH = (tight.height().finiteOr(48f) + extraRefH * 2f).coerceAtLeast(24f)
            val totalW = baseW + pad * 2f
            val totalH = baseH + pad * 2f
            val maxSide = maxOf(totalW, totalH).coerceAtLeast(1f)
            val dispDensity = (activeDisplayDensity.get() ?: 2.5f).coerceIn(2.0f, 3.0f)
            // Decouple cache key & render scale from x, y, rotation, scaleX/Y, and zoom so dragging/selecting never re-bakes 3D/effects
            val desiredScale = dispDensity.coerceIn(2.0f, 3.0f)
            val isSync = synchronous || safeMaxDim > BitmapUtils.MAX_PREVIEW_DIM
            val tierCap = if (isSync) {
                maxOf(safeMaxDim, DeviceTierManager.maxEffectEdgePx)
            } else if (mat3dCfg != null) {
                DeviceTierManager.max3dBakeEdgePx
            } else {
                DeviceTierManager.maxEffectEdgePx
            }
            val capDim = tierCap.coerceAtMost(GpuTextureLimits.maxTextureSize)
            val scale = minOf(desiredScale, capDim.toFloat() / maxSide).coerceAtLeast(0.25f)
            val bw = (totalW * scale).roundToInt().coerceIn(32, capDim)
            val bh = (totalH * scale).roundToInt().coerceIn(32, capDim)

            val suppressShadowFor3D = mat3dCfg != null
            val baseKey = textVisualKey(layer, capDim, (scale * 20f).roundToInt()) + if (suppressShadowFor3D) "|noSh" else ""
            val offBmp = if (!isSync) {
                BitmapUtils.getProcessedLayer(baseKey) ?: BitmapUtils.safeCreateBitmap(bw, bh).also { created ->
                    val offCanvas = Canvas(created)
                    offCanvas.translate(bw / 2f - tightCx * scale, bh / 2f - tightCy * scale)
                    offCanvas.scale(scale, scale)
                    drawTextLayerDirect(offCanvas, layer, suppressDropShadow = suppressShadowFor3D)
                    BitmapUtils.putProcessedLayer(baseKey, created)
                }
            } else {
                BitmapUtils.safeCreateBitmap(bw, bh).also { created ->
                    val offCanvas = Canvas(created)
                    offCanvas.translate(bw / 2f - tightCx * scale, bh / 2f - tightCy * scale)
                    offCanvas.scale(scale, scale)
                    drawTextLayerDirect(offCanvas, layer, suppressDropShadow = suppressShadowFor3D)
                }
            }

            var processed = offBmp
            var locallyCreated: Bitmap? = if (isSync) offBmp else null

            if (layer.emboss.enabled) {
                val emb = if (isSync) {
                    EmbossEngine.applyEmboss(processed, layer.emboss)
                } else {
                    EmbossEngine.getOrRequestPreview("emb_txt_${layer.id}", baseKey, processed, layer.emboss, maxCapPx = capDim)
                }
                if (emb !== processed) {
                    locallyCreated?.takeIf { !it.isRecycled }?.recycle()
                    locallyCreated = if (isSync) emb else null
                    processed = emb
                }
            }
            if (layer.psFilter.isActive()) {
                val isPureMat3d = mat3dCfg != null && (
                    (layer.psFilter.material3d.enabled && layer.psFilter.resolvedStack().isEmpty()) ||
                        layer.psFilter.isPureVectorMaterial3D()
                    )
                val fil = if (isSync) {
                    PhotoshopFilterEngine.applyFilter(processed, layer.psFilter, capDim)
                } else if (isPureMat3d && mat3dCfg != null) {
                    MetalGlass3DEngine.getOrRequestMaterial3DPreview(
                        targetKey = "m3d_txt_${layer.id}",
                        visualContentKey = "${baseKey}_${layer.emboss.hashCode()}",
                        sourceBitmap = processed,
                        backdropSnapshot = null,
                        cfg = mat3dCfg,
                        tintColor = layer.psFilter.tintColor,
                        tintOpacity = layer.psFilter.tintOpacity
                    )
                } else {
                    PhotoshopFilterEngine.getOrRequestPreview("txt_${layer.id}", "${baseKey}_${layer.emboss.hashCode()}", processed, layer.psFilter, maxCapPx = capDim)
                }
                if (fil !== processed) {
                    val finalBmp = if (layer.psFilter.brushMaskEnabled) {
                        val maskBmp = MaskRenderer.getOrLoadMaskBitmap(layer.psFilter.brushMaskPath)
                        MaskRenderer.compositeFilteredWithBrushMask(
                            original = processed,
                            filtered = fil,
                            maskBitmap = maskBmp,
                            padFracX = pad / totalW,
                            padFracY = (pad + extraRefH) / totalH
                        )
                    } else fil
                    if (finalBmp !== fil && isSync && !fil.isRecycled) fil.recycle()
                    locallyCreated?.takeIf { !it.isRecycled }?.recycle()
                    locallyCreated = if (isSync || finalBmp !== fil) finalBmp else null
                    processed = finalBmp
                }
            }
            if (!layer.adjustments.isIdentity() && !processed.isRecycled) {
                val adjBmp = if (isSync) {
                    ProAdjustmentEngine.applyAdjustments(processed, layer.adjustments, bitmapMaxDim)
                } else {
                    val adjSrcKey = "${baseKey}_${layer.emboss.hashCode()}_${layer.psFilter.hashCode()}_${processed.width}x${processed.height}_${processed.generationId}"
                    ProAdjustmentEngine.getOrRequestLayerPreview("adj_txt_${layer.id}", adjSrcKey, processed, layer.adjustments, false, emptyList())
                }
                if (adjBmp !== processed) {
                    locallyCreated?.takeIf { !it.isRecycled }?.recycle()
                    locallyCreated = if (isSync) adjBmp else null
                    processed = adjBmp
                }
            }
            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val dst = scratch.rectF.apply {
                set(tightCx - totalW / 2f, tightCy - totalH / 2f, tightCx + totalW / 2f, tightCy + totalH / 2f)
            }
            if ((layer.psFilter.isActive() || layer.emboss.enabled || layer.is3dTextEnabled) && !processed.isRecycled) {
                val rKey = textRenderTightKey(layer)
                val readyForScan = mat3dCfg == null || processed !== offBmp
                if (readyForScan && BitmapUtils.getCachedRenderedTightBounds(rKey) == null) {
                    val norm = BitmapUtils.computeAlphaTightBoundsSync(processed)
                    val tl = (dst.left + norm.left * totalW - 1.5f)
                    val tt = (dst.top + norm.top * totalH - 1.5f)
                    val tr = (dst.left + norm.right * totalW + 1.5f)
                    val tb = (dst.top + norm.bottom * totalH + 1.5f)
                    if (tr > tl + 4f && tb > tt + 4f) {
                        BitmapUtils.putCachedRenderedTightBounds(rKey, RectF(tl, tt, tr, tb))
                        BitmapUtils.notifyAsyncUpdate()
                    }
                }
            }
            val p = scratch.paint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
            }
            canvas.drawBitmap(processed, null, dst, p)

            if (isSync) {
                locallyCreated?.takeIf { !it.isRecycled }?.recycle()
            }
            return
        }
        drawTextLayerDirect(canvas, layer)
    }

    private fun drawStaticLayoutWithJustify(
        canvas: Canvas,
        layout: StaticLayout,
        sourceText: CharSequence,
        paint: AndroidTextPaint,
        availW: Float,
        alignment: TextAlignMode,
        extraComplexWordSpacing: Float = 0f,
        direction: TextDirectionMode = TextDirectionMode.AUTO,
        firstLineIndent: Float = 0f,
        hangingIndent: Float = 0f
    ) {
        val isAnyJustify = alignment == TextAlignMode.JUSTIFY ||
            alignment == TextAlignMode.JUSTIFY_CENTER ||
            alignment == TextAlignMode.JUSTIFY_RIGHT ||
            alignment == TextAlignMode.JUSTIFY_ALL
        val hasComplexWordSpacing = abs(extraComplexWordSpacing) > 0.5f && isComplexUnicodeScript(sourceText)
        val spanned = sourceText as? Spanned
        val hasStyleSpans = spanned != null &&
            spanned.getSpans(0, spanned.length, android.text.style.CharacterStyle::class.java).isNotEmpty()
        if ((!isAnyJustify && !hasComplexWordSpacing) || (hasStyleSpans && !hasComplexWordSpacing)) {
            layout.draw(canvas)
            return
        }
        val plainStr = sourceText.toString()
        val lineCount = layout.lineCount
        val baseSpaceW = paint.measureText(" ").coerceAtLeast(paint.textSize * 0.22f)

        fun physicalAlignedX(lineW: Float, indent: Float): Float = when (alignment) {
            TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> ((availW - lineW) / 2f).coerceIn(0f, availW)
            TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> (availW - lineW - indent).coerceIn(0f, availW)
            else -> indent.coerceIn(0f, (availW - lineW).coerceAtLeast(0f))
        }

        for (i in 0 until lineCount) {
            val start = layout.getLineStart(i)
            val end = layout.getLineEnd(i)
            if (start >= end || start < 0 || end > plainStr.length) continue
            val isFirstParaLine = (i == 0) || (start > 0 && plainStr[start - 1] == '\n')
            val isLastParaLine = (i == lineCount - 1) || (end > start && plainStr[end - 1] == '\n')
            val lineIndent = if (isFirstParaLine) firstLineIndent.coerceAtLeast(0f) else hangingIndent.coerceAtLeast(0f)
            val trimmed = plainStr.substring(start, end).trimEnd('\n', '\r', ' ')
            if (trimmed.isEmpty()) continue
            val baseline = layout.getLineBaseline(i).toFloat()
            val lineRtl = when (direction) {
                TextDirectionMode.LTR -> false
                TextDirectionMode.RTL -> true
                TextDirectionMode.AUTO -> layout.getParagraphDirection(i) == Layout.DIR_RIGHT_TO_LEFT || isParagraphRtl(trimmed)
            }
            val shouldStretch = isAnyJustify && ((alignment == TextAlignMode.JUSTIFY_ALL) || !isLastParaLine)
            val effAvailW = (availW - lineIndent).coerceAtLeast(16f)

            if (!shouldStretch) {
                val words = trimmed.trim().split(whitespaceRegex).filter { it.isNotEmpty() }
                if (hasComplexWordSpacing && words.size > 1) {
                    val wordWidths = words.map { paint.measureText(it) }
                    val gap = (baseSpaceW + extraComplexWordSpacing).coerceAtLeast(baseSpaceW * 0.35f)
                    val totalW = wordWidths.sum() + gap * (words.size - 1)
                    val startX = physicalAlignedX(totalW, lineIndent)
                    if (lineRtl) {
                        var cx = startX + totalW
                        words.forEachIndexed { wIdx, w ->
                            cx -= wordWidths[wIdx]
                            canvas.drawText(w, cx, baseline, paint)
                            cx -= gap
                        }
                    } else {
                        var cx = startX
                        words.forEachIndexed { wIdx, w ->
                            canvas.drawText(w, cx, baseline, paint)
                            cx += wordWidths[wIdx] + gap
                        }
                    }
                } else {
                    val lineW = paint.measureText(trimmed)
                    canvas.drawText(trimmed, physicalAlignedX(lineW, lineIndent), baseline, paint)
                }
            } else {
                val words = trimmed.trim().split(whitespaceRegex).filter { it.isNotEmpty() }
                if (words.size > 1) {
                    val wordWidths = words.map { paint.measureText(it) }
                    val sumWords = wordWidths.sum()
                    val gap = ((effAvailW - sumWords) / (words.size - 1)).coerceAtLeast(baseSpaceW * 0.55f)
                    if (lineRtl) {
                        var cursorX = availW - lineIndent
                        words.forEachIndexed { wIdx, w ->
                            cursorX -= wordWidths[wIdx]
                            canvas.drawText(w, cursorX, baseline, paint)
                            cursorX -= gap
                        }
                    } else {
                        var cursorX = lineIndent
                        words.forEachIndexed { wIdx, w ->
                            canvas.drawText(w, cursorX, baseline, paint)
                            cursorX += wordWidths[wIdx] + gap
                        }
                    }
                } else {
                    val lineW = paint.measureText(trimmed)
                    canvas.drawText(trimmed, physicalAlignedX(lineW, lineIndent), baseline, paint)
                }
            }
        }
    }

    private fun drawTextLayerDirect(canvas: Canvas, layer: TextLayer, suppressDropShadow: Boolean = false) {
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
        val formatted = buildFormattedText(layer)
        val rawText = formatted.toString()

        val fillPaint = scratch.textPaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        }
        configureTextPaintForLayer(fillPaint, layer, typeface)
        fillPaint.color = layer.color
        if (layer.antiAliasMode == TextAntiAliasMode.STRONG) {
            fillPaint.style = Paint.Style.FILL_AND_STROKE
            fillPaint.strokeWidth = (fillPaint.textSize * 0.015f).coerceIn(0.3f, 1.4f)
            fillPaint.strokeJoin = Paint.Join.ROUND
            fillPaint.strokeCap = Paint.Cap.ROUND
        }

        val fm = fillPaint.fontMetrics
        val vScale = layer.verticalScale.finiteOr(1f).coerceIn(0.25f, 3f)
        val effLeading = (if (layer.autoLeading) 1.15f else layer.lineSpacing.finiteOr(1.15f)).coerceIn(0.4f, 6f)
        val lineHeight = (fm.descent - fm.ascent) * effLeading
        val safeLayerW = layer.width.finiteOr(320f).coerceAtLeast(32f)
        val padH = layer.paddingH.finiteOr(0f)
        val indL = layer.indentLeft.finiteOr(0f)
        val indR = layer.indentRight.finiteOr(0f)
        val availW = (safeLayerW - padH * 2f - indL - indR).roundToInt().coerceAtLeast(32)
        val minBoxL = -safeLayerW / 2f
        val maxBoxL = maxOf(minBoxL, safeLayerW / 2f - availW)
        val boxLeft = (-safeLayerW / 2f + padH + indL)
            .coerceIn(minBoxL, maxBoxL)
        applyPhysicalParagraphAlignSpans(formatted, layer.alignment, layer.textDirection)
        val layoutAlign = resolveStaticLayoutAlignment(formatted, layer.alignment, layer.textDirection)

        val mat3dCfg: Material3DConfig? = null

        if (abs(layer.curveAngle) > 0.5f) {
            val lines = rawText.split('\n')
            val bounds = computeCurvedTextBounds(layer, lines, fillPaint, lineHeight)
            val texShader = buildTextureShader(layer.texturePath, layer.textureScale, bounds.width().coerceAtLeast(64f), bounds.height().coerceAtLeast(64f), layer.textureMaintainRatio)
            if (texShader != null) fillPaint.shader = texShader else layer.gradient?.let {
                fillPaint.shader = buildGradientShader(it, bounds.left, bounds.top, bounds.right, bounds.bottom)
            }
            if (!suppressDropShadow && layer.shadow.enabled) {
                fillPaint.setShadowLayer(layer.shadow.blurRadius.coerceAtLeast(0.5f), layer.shadow.offsetX, layer.shadow.offsetY, layer.shadow.color)
            }
            val strokePaint = if (layer.stroke.enabled && layer.stroke.width > 0f) {
                scratch.textPaint3.apply {
                    set(fillPaint)
                    shader = null
                    clearShadowLayer()
                    style = Paint.Style.STROKE
                    strokeWidth = layer.stroke.width * 2f
                    strokeJoin = Paint.Join.ROUND
                    strokeCap = Paint.Cap.ROUND
                    color = layer.stroke.color
                }
            } else null
            drawCurvedText(canvas, layer, formatted, lines, fillPaint, strokePaint, lineHeight)
            return
        }

        if (layer.textPathPreset != TextPathPreset.NONE) {
            drawPresetTextOnPath(canvas, layer, rawText, fillPaint)
            return
        }

        // Vertical Text layout mode (top-to-bottom columns using visual clusters so Malayalam/Indic conjuncts & emojis stay intact)
        if (layer.isVerticalText) {
            val cols = rawText.split('\n').map { splitVisualClusters(it) }
            val colStep = (fillPaint.textSize * 1.18f).coerceAtLeast(16f)
            val charStep = (fillPaint.textSize * effLeading).coerceAtLeast(16f)
            val maxChars = (cols.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
            val contentW = (cols.size * colStep).coerceAtMost(availW.toFloat())
            val contentH = maxChars * charStep * vScale
            val boxH = maxOf(layer.height, contentH + layer.paddingV * 2f + layer.spaceBefore + layer.spaceAfter)
            val availTop = -boxH / 2f + layer.paddingV + layer.spaceBefore + layer.indentFirstLine
            val availBot = (boxH / 2f - layer.paddingV - layer.spaceAfter).coerceAtLeast(availTop + charStep * vScale)
            val totalAvailH = (availBot - availTop).coerceAtLeast(charStep * vScale)
            val startX = when (layer.alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> boxLeft + colStep * 0.5f
                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> boxLeft + (availW - contentW) / 2f + colStep * 0.5f
                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> boxLeft + availW - contentW + colStep * 0.5f
            }

            val texShader = buildTextureShader(layer.texturePath, layer.textureScale, layer.width, boxH, layer.textureMaintainRatio)
            if (texShader != null) fillPaint.shader = texShader else layer.gradient?.let { fillPaint.shader = buildGradientShader(it, -layer.width / 2f, -boxH / 2f, layer.width / 2f, boxH / 2f) }
            if (layer.shadow.enabled) fillPaint.setShadowLayer(layer.shadow.blurRadius.coerceAtLeast(0.5f), layer.shadow.offsetX, layer.shadow.offsetY, layer.shadow.color)
            fillPaint.textAlign = Paint.Align.CENTER
            val strokePaintV = if (layer.stroke.enabled && layer.stroke.width > 0f) {
                scratch.textPaint3.apply {
                    set(fillPaint)
                    shader = null
                    clearShadowLayer()
                    style = Paint.Style.STROKE
                    strokeWidth = layer.stroke.width * 2f
                    strokeJoin = Paint.Join.ROUND
                    strokeCap = Paint.Cap.ROUND
                    color = layer.stroke.color
                }
            } else null

            canvas.save()
            canvas.clipRect(-layer.width / 2f, -boxH / 2f, layer.width / 2f, boxH / 2f)
            cols.forEachIndexed { colIdx, colClusters ->
                val cx = (startX + colIdx * colStep).coerceIn(boxLeft, boxLeft + availW)
                val nChars = colClusters.size
                if (nChars == 0) return@forEachIndexed
                val isLastCol = colIdx == cols.lastIndex
                val colNaturalH = nChars * charStep * vScale
                val stretchThisCol = when (layer.verticalAlignment) {
                    TextVerticalAlign.JUSTIFY_ALL -> nChars > 1
                    TextVerticalAlign.JUSTIFY_TOP, TextVerticalAlign.JUSTIFY_CENTER, TextVerticalAlign.JUSTIFY_BOTTOM ->
                        (!isLastCol || cols.size > 1) && nChars > 1 && !(isLastCol)
                    else -> false
                }
                val effCharStep = if (stretchThisCol && nChars > 1) {
                    ((totalAvailH - charStep * vScale * 0.15f) / (nChars - 1).toFloat()).coerceAtLeast(charStep * vScale * 0.6f)
                } else {
                    charStep * vScale
                }
                val colStartY = if (stretchThisCol) {
                    availTop - layer.baselineShift
                } else {
                    when (layer.verticalAlignment) {
                        TextVerticalAlign.TOP, TextVerticalAlign.JUSTIFY_TOP, TextVerticalAlign.JUSTIFY_ALL -> availTop
                        TextVerticalAlign.MIDDLE, TextVerticalAlign.JUSTIFY_CENTER -> availTop + (totalAvailH - colNaturalH) / 2f
                        TextVerticalAlign.BOTTOM, TextVerticalAlign.JUSTIFY_BOTTOM -> availBot - colNaturalH
                    } - layer.baselineShift
                }
                colClusters.forEachIndexed { chIdx, chStr ->
                    val baselineY = colStartY + if (stretchThisCol) {
                        chIdx * effCharStep + charStep * vScale * 0.85f
                    } else {
                        (chIdx + 0.85f) * effCharStep
                    }
                    if (strokePaintV != null) canvas.drawText(chStr, cx, baselineY, strokePaintV)
                    canvas.drawText(chStr, cx, baselineY, fillPaint)
                }
            }
            canvas.restore()
            return
        }

        val spannable = SpannableString(formatted)
        val len = spannable.length
        applyPhysicalParagraphAlignSpans(spannable, layer.alignment, layer.textDirection)
        applyParagraphIndentSpans(spannable, layer, fillPaint)
        val dirHeuristic = resolveTextDirectionHeuristic(layer.textDirection)
        val hyphFreq = if (layer.hyphenate && !isComplexUnicodeScript(rawText)) {
            Layout.HYPHENATION_FREQUENCY_FULL
        } else {
            Layout.HYPHENATION_FREQUENCY_NONE
        }
        val hw = layer.width / 2f
        val isJustifyMode = layer.alignment == TextAlignMode.JUSTIFY ||
            layer.alignment == TextAlignMode.JUSTIFY_CENTER ||
            layer.alignment == TextAlignMode.JUSTIFY_RIGHT ||
            layer.alignment == TextAlignMode.JUSTIFY_ALL
        val layoutCacheKey = "${textMeasureCacheKey(layer, includeBoxAlign = false)}|$availW|${layer.fontSpans.hashCode()}|j=$isJustifyMode"
        val tempLayout = textLayoutCache.get(layoutCacheKey) ?: run {
            // Own dedicated TextPaint per cached StaticLayout so concurrent or subsequent color/shader changes never leak across layers
            val lp = AndroidTextPaint(fillPaint)
            val b = StaticLayout.Builder.obtain(
                SpannableString(spannable), 0, len, lp, availW
            )
                .setAlignment(layoutAlign)
                .setLineSpacing(0f, effLeading)
                .setTextDirection(dirHeuristic)
                .setIncludePad(true)
                .setHyphenationFrequency(hyphFreq)
            if (isJustifyMode) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    b.setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                } else {
                    @Suppress("WrongConstant")
                    b.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                }
            }
            b.build().also { textLayoutCache.put(layoutCacheKey, it) }
        }
        val unscaledHeight = tempLayout.height.toFloat().coerceAtLeast(lineHeight)
        val vMetrics = computeTextBoxVerticalMetrics(layer, unscaledHeight, fillPaint)
        val boxH = vMetrics.boxH
        val hh = boxH / 2f
        val contentTopY = vMetrics.contentTopY
        val totalHeight = vMetrics.totalHeight
        val maxLineW = (0 until tempLayout.lineCount).maxOfOrNull { tempLayout.getLineWidth(it) }?.coerceAtLeast(12f) ?: 12f

        // Optional tight text background box
        if (layer.textBgColor != null || layer.textBgGradient != null) {
            val padL = layer.paddingLeft.finiteOr(0f)
            val padR = layer.paddingRight.finiteOr(0f)
            val padT = layer.paddingTop.finiteOr(0f)
            val padB = layer.paddingBottom.finiteOr(0f)
            val bgW = if (layer.alignment == TextAlignMode.JUSTIFY || layer.alignment == TextAlignMode.JUSTIFY_ALL) availW.toFloat() else maxLineW
            val bgLeft = when (layer.alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> boxLeft - padL
                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> boxLeft + (availW - bgW) / 2f - padL
                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> boxLeft + availW - bgW - padL
            }
            val bgRight = bgLeft + bgW + padL + padR
            val bgTop = contentTopY - padT
            val bgBottom = contentTopY + totalHeight + padB
            if (bgRight > bgLeft + 0.5f && bgBottom > bgTop + 0.5f) {
                val scratchBg = scratchDraw.get() ?: ScratchDrawObjects()
                val bgRect = scratchBg.rectF2.apply { set(bgLeft, bgTop, bgRight, bgBottom) }
                val bgPaint = scratchBg.fillPaint.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG
                    style = Paint.Style.FILL
                    if (layer.textBgGradient != null) {
                        shader = buildGradientShader(layer.textBgGradient, bgLeft, bgTop, bgRight, bgBottom)
                    } else {
                        color = layer.textBgColor ?: 0
                    }
                }
                val maxBgR = (minOf(bgRect.width(), bgRect.height()) / 2f).coerceAtLeast(0f)
                val safeBgRadius = layer.textBgRadius.finiteOr(0f).coerceIn(0f, maxBgR)
                canvas.drawRoundRect(bgRect, safeBgRadius, safeBgRadius, bgPaint)
                bgPaint.shader = null
            }
        }

        val texShader = if (mat3dCfg == null) {
            buildTextureShader(
                layer.texturePath,
                layer.textureScale,
                availW.toFloat(),
                unscaledHeight,
                layer.textureMaintainRatio,
                centered = false,
                layerScaleX = layer.scaleX,
                layerScaleY = layer.scaleY
            )
        } else null
        if (mat3dCfg == null) {
            if (texShader != null) {
                fillPaint.shader = texShader
            } else {
                layer.gradient?.let { grad ->
                    fillPaint.shader = buildGradientShader(grad, 0f, 0f, availW.toFloat(), totalHeight)
                }
                for (sp in layer.colorSpans) {
                    val s = sp.start.coerceIn(0, len)
                    val e = sp.end.coerceIn(0, len)
                    if (s >= e) continue
                    if (sp.gradient != null) {
                        val shader = buildGradientShader(sp.gradient, 0f, 0f, availW.toFloat(), totalHeight)
                        spannable.setSpan(ShaderSpan(shader), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    } else if (sp.color != null) {
                        spannable.setSpan(SolidColorSpan(sp.color), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
            }
            if (!suppressDropShadow && layer.shadow.enabled) {
                fillPaint.setShadowLayer(
                    layer.shadow.blurRadius.coerceAtLeast(0.5f),
                    layer.shadow.offsetX,
                    layer.shadow.offsetY,
                    layer.shadow.color
                )
            }
        }

        val strokePaint = if (layer.stroke.enabled && layer.stroke.width > 0f) {
            scratch.textPaint3.apply {
                set(fillPaint)
                shader = null
                clearShadowLayer()
                style = Paint.Style.STROKE
                strokeWidth = layer.stroke.width * 2f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = layer.stroke.color
                if (!suppressDropShadow && mat3dCfg == null && layer.shadow.enabled) {
                    setShadowLayer(
                        layer.shadow.blurRadius.coerceAtLeast(0.5f),
                        layer.shadow.offsetX,
                        layer.shadow.offsetY,
                        layer.shadow.color
                    )
                }
            }
        } else null

        fun buildStatic(paint: AndroidTextPaint, text: CharSequence): StaticLayout {
            val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, availW)
                .setAlignment(layoutAlign)
                .setLineSpacing(0f, effLeading)
                .setTextDirection(dirHeuristic)
                .setIncludePad(true)
                .setHyphenationFrequency(hyphFreq)
            if (isJustifyMode) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                } else {
                    @Suppress("WrongConstant")
                    builder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                }
            }
            return builder.build()
        }

        val fillLayout = if (mat3dCfg == null && layer.colorSpans.isEmpty()) {
            tempLayout.also { it.paint.set(fillPaint) }
        } else if (mat3dCfg != null) {
            tempLayout
        } else {
            buildStatic(scratch.textPaint2.apply { set(fillPaint) }, spannable)
        }

        if (layer.shadow3dEnabled) {
            val expandFrac = (layer.shadow3dExpand / 100f).coerceIn(0f, 1f)
            val rx = (maxLineW.coerceAtLeast(hw * 0.7f) * (0.48f + expandFrac * 0.42f)).coerceAtLeast(24f)
            val ry = (10f + expandFrac * 26f).coerceAtLeast(8f)
            val cy = fillLayout.height / 2f + 14f
            val sAlpha = ((layer.shadow3dOpacity.coerceIn(0f, 100f) / 100f) * 255f).roundToInt().coerceIn(0, 255)
            val s3Paint = scratch.shadowPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = (sAlpha shl 24) or (layer.shadow3dColor and 0x00FFFFFF)
                if (layer.shadow3dBlur > 0.5f) {
                    maskFilter = BlurMaskFilter(layer.shadow3dBlur.coerceIn(0.5f, 40f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            val ovalRect = scratch.rectF.apply { set(-rx, cy - ry, rx, cy + ry) }
            canvas.drawOval(ovalRect, s3Paint)
        }

        val cfg3d = layer.toLayer3DConfig()
        val has3dText = cfg3d.enabled && cfg3d.depth > 0.5f
        canvas.save()
        if (cfg3d.enabled) {
            applyLayer3DCamera(canvas, cfg3d)
        }

        if (has3dText) {
            val steps = (cfg3d.depth * 1.4f).roundToInt().coerceIn(2, 90)
            val autoColor = layer.gradient?.resolvedStops()?.firstOrNull()?.color ?: layer.color
            val extPaint = scratch.textPaint4.apply {
                set(fillPaint)
                shader = null
                clearShadowLayer()
                if (cfg3d.colorMode == 2 && cfg3d.gradient != null) {
                    shader = buildGradientShader(cfg3d.gradient, 0f, 0f, availW.toFloat(), totalHeight)
                } else {
                    color = computeLayer3DColor(cfg3d, autoColor)
                }
            }
            val extSpan = SpannableString(rawText).also {
                applyTextFontSpans(it, layer)
                applyPhysicalParagraphAlignSpans(it, layer.alignment, layer.textDirection)
            }
            val extLayout = buildStatic(extPaint, extSpan)
            val extComplexWs = if (isComplexUnicodeScript(rawText)) layer.letterSpacing * fillPaint.textSize * 0.85f else 0f
            val obRad = Math.toRadians(cfg3d.obliqueAngle.toDouble())
            val obDx = cos(obRad).toFloat()
            val obDy = sin(obRad).toFloat()

            for (d in steps downTo 1) {
                val t = d.toFloat() / steps.toFloat()
                canvas.save()
                if (cfg3d.isOblique) {
                    val dist = d * 0.72f
                    canvas.translate(boxLeft + obDx * dist, contentTopY + obDy * dist)
                } else {
                    val s = (1f - t * (cfg3d.depth / 100f) * 0.30f).coerceIn(0.62f, 1f)
                    canvas.scale(s, s)
                    canvas.translate(boxLeft, contentTopY + d * 0.32f)
                }
                canvas.scale(1f, vScale)
                drawStaticLayoutWithJustify(
                    canvas, extLayout, extSpan, extPaint, availW.toFloat(), layer.alignment,
                    extComplexWs, layer.textDirection, layer.indentFirstLine, layer.hangingIndent
                )
                canvas.restore()
            }
        }

        canvas.save()
        canvas.translate(boxLeft, contentTopY)
        canvas.scale(1f, vScale)

        val allLayers = activeProjectLayers.get() ?: emptyList()
        val isLinkedTextBox = !layer.flowGroupId.isNullOrBlank()
        val linkedTextChain = if (isLinkedTextBox) TextWrapEngine.resolveLinkedTextChain(allLayers, layer.flowGroupId!!) else emptyList()
        val effectiveLayerForText = if (linkedTextChain.size > 1) {
            val master = linkedTextChain.first()
            if (master.id == layer.id) layer else layer.copy(
                text = master.text,
                fontSpans = master.fontSpans,
                colorSpans = master.colorSpans
            )
        } else layer
        val wrapObstaclesV2 = if (!layer.ignoreTextWrap && (layer.textWrapOptIn || layer.wrapOutActive)) {
            TextWrapEngine.collectObstacles(layer, allLayers, boxLeft, contentTopY) { computeWorldTightCorners(it) }
        } else emptyList()
        val usesFlowEngine = layer.columnCount > 1 || layer.areaHeight > 0f || layer.wrapInEnabled ||
            layer.wrapOutActive || isLinkedTextBox ||
            rawText.contains(TextWrapEngine.CHAR_COLUMN_BREAK) ||
            rawText.contains(TextWrapEngine.CHAR_BOX_BREAK) ||
            (wrapObstaclesV2.isNotEmpty() && !layer.dropCapEnabled)
        if (usesFlowEngine) {
            val contentAreaH = (boxH - layer.paddingV * 2f - layer.spaceBefore - layer.spaceAfter).coerceAtLeast(lineHeight)
            val targetWrapInLayer = allLayers.firstOrNull { it.id == layer.wrapInTargetLayerId }
            val flowSpannable = if (effectiveLayerForText !== layer) {
                SpannableString(buildFormattedText(effectiveLayerForText)).also { sp ->
                    applyPhysicalParagraphAlignSpans(sp, layer.alignment, layer.textDirection)
                    applyParagraphIndentSpans(sp, layer, fillPaint)
                }
            } else spannable
            val startOff = if (linkedTextChain.size > 1) {
                TextWrapEngine.computeStartOffsetForLinkedTextLayer(
                    target = layer,
                    allLayers = allLayers,
                    spannable = flowSpannable,
                    fillPaint = scratch.textPaint2.apply { set(fillPaint) },
                    lineHeight = lineHeight,
                    effLeading = effLeading,
                    layoutAlign = layoutAlign,
                    dirHeuristic = dirHeuristic,
                    obstaclesForBox = { box, bLeft, cTopY ->
                        if (box.ignoreTextWrap) emptyList()
                        else TextWrapEngine.collectObstacles(box, allLayers, bLeft, cTopY) { computeWorldTightCorners(it) }
                    }
                ).first
            } else 0
            if (mat3dCfg != null) {
                MetalGlass3DEngine.drawVectorMaterial3DText(
                    canvas = canvas,
                    basePaint = fillPaint,
                    strokePaint = strokePaint,
                    cfg = mat3dCfg,
                    boundsL = 0f,
                    boundsT = 0f,
                    boundsR = availW.toFloat(),
                    boundsB = contentAreaH,
                    textLength = flowSpannable.length,
                    hasShadow = layer.shadow.enabled,
                    shadowBlur = layer.shadow.blurRadius,
                    shadowDx = layer.shadow.offsetX,
                    shadowDy = layer.shadow.offsetY,
                    shadowColor = layer.shadow.color
                ) { passPaint, _ ->
                    TextWrapEngine.flowMagazineText(
                        canvas = canvas,
                        layer = effectiveLayerForText,
                        spannable = flowSpannable,
                        fillPaint = passPaint,
                        strokePaint = null,
                        availW = availW.toFloat(),
                        boxH = contentAreaH,
                        lineHeight = lineHeight,
                        effLeading = effLeading,
                        layoutAlign = layoutAlign,
                        dirHeuristic = dirHeuristic,
                        obstacles = wrapObstaclesV2,
                        targetWrapInLayer = targetWrapInLayer,
                        dryRun = false,
                        startOffset = startOff
                    )
                }
            } else {
                TextWrapEngine.flowMagazineText(
                    canvas = canvas,
                    layer = effectiveLayerForText,
                    spannable = flowSpannable,
                    fillPaint = scratch.textPaint2.apply { set(fillPaint) },
                    strokePaint = strokePaint,
                    availW = availW.toFloat(),
                    boxH = contentAreaH,
                    lineHeight = lineHeight,
                    effLeading = effLeading,
                    layoutAlign = layoutAlign,
                    dirHeuristic = dirHeuristic,
                    obstacles = wrapObstaclesV2,
                    targetWrapInLayer = targetWrapInLayer,
                    dryRun = false,
                    startOffset = startOff
                )
            }
        } else {
            TextWrapEngine.updateOverflowFlag(layer.id, false)
            val wrapObstacles = if (!layer.ignoreTextWrap && layer.textWrapOptIn) collectLocalWrapObstacles(layer, boxLeft, contentTopY) else emptyList()
            if (layer.dropCapEnabled || wrapObstacles.isNotEmpty() || layer.hangingIndent > 0.5f) {
                if (mat3dCfg != null) {
                    MetalGlass3DEngine.drawVectorMaterial3DText(
                        canvas = canvas,
                        basePaint = fillPaint,
                        strokePaint = strokePaint,
                        cfg = mat3dCfg,
                        boundsL = 0f,
                        boundsT = 0f,
                        boundsR = availW.toFloat(),
                        boundsB = totalHeight.coerceAtLeast(lineHeight),
                        textLength = rawText.length,
                        hasShadow = layer.shadow.enabled,
                        shadowBlur = layer.shadow.blurRadius,
                        shadowDx = layer.shadow.offsetX,
                        shadowDy = layer.shadow.offsetY,
                        shadowColor = layer.shadow.color
                    ) { passPaint, _ ->
                        drawMagazineFlowText(
                            canvas = canvas,
                            layer = layer,
                            rawText = rawText,
                            fillPaint = passPaint,
                            strokePaint = null,
                            availW = availW.toFloat(),
                            lineHeight = lineHeight,
                            obstacles = wrapObstacles
                        )
                    }
                } else {
                    drawMagazineFlowText(
                        canvas = canvas,
                        layer = layer,
                        rawText = rawText,
                        fillPaint = scratch.textPaint2.apply { set(fillPaint) },
                        strokePaint = strokePaint,
                        availW = availW.toFloat(),
                        lineHeight = lineHeight,
                        obstacles = wrapObstacles
                    )
                }
            } else if (mat3dCfg != null) {
                val extraComplexWs = if (isComplexUnicodeScript(rawText)) layer.letterSpacing * fillPaint.textSize * 0.85f else 0f
                val shaderB = tempLayout.height.toFloat().coerceAtLeast(lineHeight)
                MetalGlass3DEngine.drawVectorMaterial3DText(
                    canvas = canvas,
                    basePaint = fillPaint,
                    strokePaint = strokePaint,
                    cfg = mat3dCfg,
                    boundsL = 0f,
                    boundsT = 0f,
                    boundsR = availW.toFloat(),
                    boundsB = shaderB,
                    textLength = rawText.length,
                    hasShadow = layer.shadow.enabled,
                    shadowBlur = layer.shadow.blurRadius,
                    shadowDx = layer.shadow.offsetX,
                    shadowDy = layer.shadow.offsetY,
                    shadowColor = layer.shadow.color
                ) { passPaint, _ ->
                    fillLayout.paint.set(passPaint)
                    drawStaticLayoutWithJustify(
                        canvas, fillLayout, spannable, passPaint, availW.toFloat(), layer.alignment,
                        extraComplexWs, layer.textDirection, layer.indentFirstLine, layer.hangingIndent
                    )
                }
            } else {
                val extraComplexWs = if (isComplexUnicodeScript(rawText)) layer.letterSpacing * fillPaint.textSize * 0.85f else 0f
                if (strokePaint != null) {
                    val strokeLayoutKey = "$layoutCacheKey|st=${layer.stroke.width}"
                    val strokeLayout = textLayoutCache.get(strokeLayoutKey) ?: run {
                        buildStatic(AndroidTextPaint(strokePaint), spannable).also {
                            textLayoutCache.put(strokeLayoutKey, it)
                        }
                    }
                    strokeLayout.paint.set(strokePaint)
                    drawStaticLayoutWithJustify(
                        canvas, strokeLayout, spannable, strokePaint, availW.toFloat(), layer.alignment,
                        extraComplexWs, layer.textDirection, layer.indentFirstLine, layer.hangingIndent
                    )
                }
                drawStaticLayoutWithJustify(
                    canvas, fillLayout, spannable, scratch.textPaint2.apply { set(fillPaint) }, availW.toFloat(), layer.alignment,
                    extraComplexWs, layer.textDirection, layer.indentFirstLine, layer.hangingIndent
                )
            }
        }
        canvas.restore()
        canvas.restore()

        if (layer.innerShadow.enabled) {
            val lines = (0 until fillLayout.lineCount).map { i ->
                rawText.substring(fillLayout.getLineStart(i), fillLayout.getLineEnd(i)).trimEnd('\n')
            }
            val firstBaseline = contentTopY - fm.ascent * vScale
            val innerAnchorX = when (layer.alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> boxLeft
                TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> boxLeft + availW / 2f
                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> boxLeft + availW
            }
            val innerPaint = scratch.textPaint4.apply {
                set(fillPaint)
                textAlign = when (layer.alignment) {
                    TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> Paint.Align.LEFT
                    TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> Paint.Align.CENTER
                    TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> Paint.Align.RIGHT
                }
            }
            drawTextInnerShadow(
                canvas, layer, lines, innerPaint, innerAnchorX, firstBaseline, lineHeight * vScale, hw, hh,
                spannable = if (layer.fontSpans.isNotEmpty()) spannable else null,
                boxLeft = boxLeft,
                contentTopY = contentTopY,
                vScale = vScale,
                availW = availW,
                layoutAlign = layoutAlign,
                effLeading = effLeading,
                dirHeuristic = dirHeuristic,
                hyphFreq = hyphFreq
            )
        }

        if (layer.reflectionEnabled && layer.reflectionOpacity > 0.01f) {
            val refW = availW.coerceIn(16, 2048)
            val refH = fillLayout.height.coerceIn(16, 2048)
            val refBmp = BitmapUtils.safeCreateBitmap(refW, refH)
            val refCanvas = Canvas(refBmp)
            val refPaint = AndroidTextPaint(fillPaint).apply { clearShadowLayer() }
            val refLayout = buildStatic(refPaint, spannable)
            drawStaticLayoutWithJustify(refCanvas, refLayout, spannable, refPaint, availW.toFloat(), layer.alignment)

            val topAlpha = (layer.reflectionOpacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                shader = LinearGradient(
                    0f, refH.toFloat(), 0f, 0f,
                    intArrayOf(Color.argb(topAlpha, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.9f),
                    Shader.TileMode.CLAMP
                )
            }
            refCanvas.drawRect(0f, 0f, refW.toFloat(), refH.toFloat(), fadePaint)

            val refScaleY = 0.68f * vScale
            canvas.save()
            canvas.translate(boxLeft, contentTopY + totalHeight + 10f + layer.reflectionOffsetY + refH * refScaleY)
            canvas.scale(1f, -refScaleY)
            canvas.drawBitmap(refBmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
            if (!refBmp.isRecycled) refBmp.recycle()
        }
    }


    private data class LocalWrapObstacle(
        val rect: RectF,
        val mode: TextWrapMode,
        val margin: Float,
        val imagePath: String? = null,
        val shapeType: ShapeType? = null
    )

    private fun collectLocalWrapObstacles(
        textLayer: TextLayer,
        boxLeft: Float,
        contentTopY: Float
    ): List<LocalWrapObstacle> {
        val all = activeProjectLayers.get() ?: return emptyList()
        val out = ArrayList<LocalWrapObstacle>()
        val rad = -Math.toRadians(textLayer.rotation.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val invSx = 1f / (textLayer.scaleX.takeIf { abs(it) > 0.01f } ?: 1f)
        val invSy = 1f / (textLayer.scaleY.takeIf { abs(it) > 0.01f } ?: 1f)

        val textIdx = all.indexOfFirst { it.id == textLayer.id }
        for ((otherIdx, other) in all.withIndex()) {
            if (other.id == textLayer.id || !other.isVisible) continue
            val (wMode, wMargin, imgPath, shpType) = when (other) {
                is ImageLayer -> listOf(other.textWrapMode, other.textWrapMargin, other.imagePath, null)
                is ShapeLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, other.shapeType)
                is VectorLayer -> listOf(other.textWrapMode, other.textWrapMargin, null, null)
                is BezierLayer -> listOf(TextWrapMode.NONE, 0f, null, null)
                else -> continue
            }
            val rawMode = wMode as TextWrapMode
            val mode = if (rawMode != TextWrapMode.NONE) {
                rawMode
            } else if (textLayer.textWrapMargin > 0.5f && textIdx >= 0 && otherIdx > textIdx) {
                TextWrapMode.BOUNDING_BOX
            } else {
                continue
            }
            val margin = ((wMargin as Float) + textLayer.textWrapMargin).coerceIn(0f, 200f)
            val worldCorners = computeWorldTightCorners(other)
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (pt in worldCorners) {
                val dx = pt.x - textLayer.x
                val dy = pt.y - textLayer.y
                val lx = (dx * cosA - dy * sinA) * invSx - boxLeft
                val ly = (dx * sinA + dy * cosA) * invSy - contentTopY
                if (lx < minX) minX = lx
                if (ly < minY) minY = ly
                if (lx > maxX) maxX = lx
                if (ly > maxY) maxY = ly
            }
            if (maxX > minX && maxY > minY) {
                val r = RectF(minX - margin, minY - margin, maxX + margin, maxY + margin)
                out.add(LocalWrapObstacle(r, mode, margin, imgPath as String?, shpType as ShapeType?))
            }
        }
        return out
    }

    private fun computeObstacleBandX(obs: LocalWrapObstacle, yTop: Float, yBot: Float): Pair<Float, Float>? {
        val r = obs.rect
        if (yBot <= r.top || yTop >= r.bottom) return null
        if (obs.mode == TextWrapMode.BOUNDING_BOX || obs.mode == TextWrapMode.JUMP_OBJECT) {
            return r.left to r.right
        }
        // OBJECT_SHAPE: contour scanline for Circle/Ellipse or PNG alpha silhouette
        val midY = ((yTop + yBot) * 0.5f).coerceIn(r.top, r.bottom)
        val innerTop = r.top + obs.margin
        val innerBot = r.bottom - obs.margin
        val innerL = r.left + obs.margin
        val innerR = r.right - obs.margin
        val innerW = (innerR - innerL).coerceAtLeast(1f)
        val innerH = (innerBot - innerTop).coerceAtLeast(1f)
        val normY = ((midY - innerTop) / innerH).coerceIn(0f, 1f)

        if (obs.shapeType == ShapeType.CIRCLE) {
            val dy = (normY - 0.5f) * 2f
            val half = sqrt((1f - dy * dy).coerceAtLeast(0f)) * (innerW * 0.5f)
            val cx = (innerL + innerR) * 0.5f
            return (cx - half - obs.margin) to (cx + half + obs.margin)
        }
        if (!obs.imagePath.isNullOrBlank()) {
            val bmp = BitmapUtils.getCachedBitmap(obs.imagePath, 256, allowSyncDecode = false)
            if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                val py = (normY * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
                var leftPx = bmp.width
                var rightPx = -1
                val step = (bmp.width / 64).coerceAtLeast(1)
                var px = 0
                while (px < bmp.width) {
                    if (((bmp.getPixel(px, py) ushr 24) and 0xFF) > 20) {
                        if (px < leftPx) leftPx = px
                        if (px > rightPx) rightPx = px
                    }
                    px += step
                }
                if (rightPx >= leftPx) {
                    val l = innerL + (leftPx.toFloat() / bmp.width) * innerW - obs.margin
                    val ri = innerL + ((rightPx + step).coerceAtMost(bmp.width).toFloat() / bmp.width) * innerW + obs.margin
                    return l to ri
                }
                return null
            }
        }
        return r.left to r.right
    }

    private fun drawMagazineFlowText(
        canvas: Canvas,
        layer: TextLayer,
        rawText: String,
        fillPaint: AndroidTextPaint,
        strokePaint: AndroidTextPaint?,
        availW: Float,
        lineHeight: Float,
        obstacles: List<LocalWrapObstacle>
    ) {
        val fm = fillPaint.fontMetrics
        val ascent = -fm.ascent
        var bodyText = rawText
        var dropRect: RectF? = null

        if (layer.dropCapEnabled && rawText.isNotBlank()) {
            val (dropStr, restStr) = extractLeadingGraphemes(rawText.trimStart(), layer.dropCapChars.coerceIn(1, 3))
            if (dropStr.isNotEmpty()) {
                val lines = layer.dropCapLines.coerceIn(2, 6)
                val targetH = lineHeight * lines * 0.92f
                val dcTypeface = FontManager.resolveTypeface(layer.dropCapFontKey ?: layer.fontKey, true, layer.isItalic)
                val dcFill = AndroidTextPaint(fillPaint).apply {
                    typeface = dcTypeface
                    textSize = (targetH * 1.05f).coerceAtLeast(layer.fontSize * 1.5f)
                    if (layer.dropCapColor != null) {
                        shader = null
                        color = layer.dropCapColor
                    }
                }
                val dcBounds = Rect()
                dcFill.getTextBounds(dropStr, 0, dropStr.length, dcBounds)
                val dcW = maxOf(dcFill.measureText(dropStr), dcBounds.width().toFloat())
                val dcBaseline = -dcBounds.top.toFloat().coerceAtMost(0f) + 2f
                strokePaint?.let { sp ->
                    val dcStroke = AndroidTextPaint(sp).apply {
                        typeface = dcTypeface
                        textSize = dcFill.textSize
                    }
                    canvas.drawText(dropStr, 0f, dcBaseline, dcStroke)
                }
                canvas.drawText(dropStr, 0f, dcBaseline, dcFill)
                dropRect = RectF(0f, 0f, dcW + layer.dropCapGap.coerceAtLeast(4f), lineHeight * lines - 2f)
                bodyText = restStr
            }
        }

        val paragraphs = bodyText.split('\n')
        var cursorY = 0f
        var paraIndex = 0
        for (para in paragraphs) {
            var remaining = para
            var lineInPara = 0
            if (remaining.isEmpty()) {
                cursorY += lineHeight
                paraIndex++
                continue
            }
            var safety = 0
            while (remaining.isNotEmpty() && safety < 400) {
                safety++
                val lineTop = cursorY
                val lineBot = cursorY + lineHeight

                // Check JUMP_OBJECT obstacles
                var jumped = false
                for (obs in obstacles) {
                    if (obs.mode == TextWrapMode.JUMP_OBJECT && lineBot > obs.rect.top && lineTop < obs.rect.bottom) {
                        cursorY = obs.rect.bottom + 2f
                        jumped = true
                        break
                    }
                }
                if (jumped) continue

                var segLeft = if (lineInPara == 0) layer.indentFirstLine.coerceAtLeast(0f) else layer.hangingIndent.coerceAtLeast(0f)
                var segRight = availW

                // Apply Drop Cap reservation on first paragraph
                if (paraIndex == 0 && dropRect != null && lineTop < dropRect.bottom) {
                    segLeft = maxOf(segLeft, dropRect.right)
                }

                // Subtract obstacle horizontal bands; pick widest remaining span on this line
                var spans = listOf(segLeft to segRight)
                for (obs in obstacles) {
                    if (obs.mode == TextWrapMode.JUMP_OBJECT) continue
                    val band = computeObstacleBandX(obs, lineTop, lineBot) ?: continue
                    val nextSpans = ArrayList<Pair<Float, Float>>()
                    for ((a, b) in spans) {
                        if (band.second <= a || band.first >= b) {
                            nextSpans.add(a to b)
                        } else {
                            if (band.first > a + 24f) nextSpans.add(a to band.first)
                            if (band.second < b - 24f) nextSpans.add(band.second to b)
                        }
                    }
                    spans = nextSpans
                }

                if (spans.isEmpty()) {
                    cursorY += lineHeight
                    continue
                }

                // Render sequentially across each available span on this line
                for ((sL, sR) in spans) {
                    if (remaining.isEmpty()) break
                    val maxW = (sR - sL).coerceAtLeast(16f)
                    val trimmed = remaining.trimStart()
                    if (trimmed.isEmpty()) { remaining = ""; break }
                    var count = fillPaint.breakText(trimmed, true, maxW, null)
                    if (count <= 0) count = 1
                    if (count < trimmed.length) {
                        val spIdx = trimmed.lastIndexOf(' ', count)
                        if (spIdx > 0) {
                            count = spIdx
                        } else {
                            // Never split Malayalam/Indic conjuncts, virama (്), matras, or ZWJ/ZWNJ mid-cluster
                            while (count < trimmed.length) {
                                val ch = trimmed[count]
                                val prev = trimmed[count - 1]
                                val isClusterJoin = prev == '്' || prev == '‍' ||
                                    ch == '‌' || ch == '‍' ||
                                    (ch in 'ഀ'..'ഃ') || (ch in 'ാ'..'ൎ') || (ch in 'ൗ'..'ൣ') ||
                                    Character.getType(ch) == Character.NON_SPACING_MARK.toInt() ||
                                    Character.getType(ch) == Character.COMBINING_SPACING_MARK.toInt()
                                if (isClusterJoin) count++ else break
                            }
                        }
                    }
                    val lineStr = trimmed.substring(0, count).trimEnd()
                    remaining = trimmed.substring(count).trimStart()
                    val lineW = fillPaint.measureText(lineStr)
                    val drawX = when (layer.alignment) {
                        TextAlignMode.CENTER, TextAlignMode.JUSTIFY_CENTER -> sL + ((maxW - lineW) * 0.5f).coerceAtLeast(0f)
                        TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> sL + (maxW - lineW).coerceAtLeast(0f)
                        else -> sL
                    }
                    val baseline = cursorY + ascent
                    strokePaint?.let { canvas.drawText(lineStr, drawX, baseline, it) }
                    canvas.drawText(lineStr, drawX, baseline, fillPaint)
                }
                cursorY += lineHeight
                lineInPara++
            }
            paraIndex++
        }
    }

    private class SolidColorSpan(private val colorInt: Int) : CharacterStyle(), UpdateAppearance {
        override fun updateDrawState(tp: AndroidTextPaint) {
            tp.shader = null
            tp.color = colorInt
        }
    }


    private class ShaderSpan(private val shader: Shader) : CharacterStyle(), UpdateAppearance {
        override fun updateDrawState(tp: AndroidTextPaint) {
            tp.shader = shader
        }
    }


    private class CustomTypefaceSpan(
        private val tf: Typeface,
        private val isBold: Boolean = false,
        private val isItalic: Boolean = false,
        private val fontWeight: Int = 400,
        private val fauxBold: Boolean = false,
        private val fauxItalic: Boolean = false
    ) : android.text.style.MetricAffectingSpan() {
        private fun apply(tp: AndroidTextPaint) {
            tp.typeface = tf
            val needsWeightFakeBold = fontWeight >= 600 &&
                !tf.isBold &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || tf.weight < 550)
            tp.isFakeBoldText = fauxBold || (isBold && !tf.isBold) || needsWeightFakeBold
            tp.textSkewX = if (fauxItalic || (isItalic && !tf.isItalic)) -0.25f else 0f
        }

        override fun updateMeasureState(tp: AndroidTextPaint) = apply(tp)
        override fun updateDrawState(tp: AndroidTextPaint) = apply(tp)
    }


    private fun drawTextInnerShadow(
        canvas: Canvas,
        layer: TextLayer,
        lines: List<String>,
        basePaint: TextPaint,
        anchorX: Float,
        firstBaseline: Float,
        lineHeight: Float,
        hw: Float,
        hh: Float,
        spannable: SpannableString? = null,
        boxLeft: Float = 0f,
        contentTopY: Float = 0f,
        vScale: Float = 1f,
        availW: Int = 100,
        layoutAlign: Layout.Alignment = Layout.Alignment.ALIGN_CENTER,
        effLeading: Float = 1.15f,
        dirHeuristic: android.text.TextDirectionHeuristic = TextDirectionHeuristics.FIRSTSTRONG_LTR,
        hyphFreq: Int = Layout.HYPHENATION_FREQUENCY_NONE
    ) {
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val margin = maxOf(40f, layer.innerShadow.blurRadius.finiteOr(0f) * 2f + maxOf(abs(layer.innerShadow.offsetX.finiteOr(0f)), abs(layer.innerShadow.offsetY.finiteOr(0f))))
        val sc = canvas.saveLayer(-hw - margin, -hh - margin, hw + margin, hh + margin, null)
        val fillShadowPaint = scratch.textPaint.apply {
            set(basePaint)
            shader = null
            clearShadowLayer()
            color = layer.innerShadow.color
            style = Paint.Style.FILL
        }
        val cutoutPaint = scratch.textPaint2.apply {
            set(basePaint)
            shader = null
            clearShadowLayer()
            color = Color.WHITE
            style = Paint.Style.FILL
            xfermode = scratch.dstOutXfermode
            if (layer.innerShadow.blurRadius > 0.5f) {
                maskFilter = BlurMaskFilter((layer.innerShadow.blurRadius * 0.65f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        val clipMaskPaint = scratch.textPaint3.apply {
            set(basePaint)
            shader = null
            clearShadowLayer()
            color = Color.WHITE
            style = Paint.Style.FILL
            xfermode = scratch.dstInXfermode
        }
        val ox = layer.innerShadow.offsetX.finiteOr(0f)
        val oy = layer.innerShadow.offsetY.finiteOr(0f)
        if (spannable != null && availW > 0) {
            fun drawSpanned(paint: TextPaint, dx: Float, dy: Float) {
                val slPaint = scratch.textPaint4.apply { set(paint); textAlign = Paint.Align.LEFT }
                val sl = StaticLayout.Builder.obtain(spannable, 0, spannable.length, slPaint, availW)
                    .setAlignment(layoutAlign)
                    .setLineSpacing(0f, effLeading)
                    .setTextDirection(dirHeuristic)
                    .setIncludePad(true)
                    .setHyphenationFrequency(hyphFreq)
                    .build()
                canvas.save()
                canvas.translate(boxLeft + dx, contentTopY + dy)
                canvas.scale(1f, vScale)
                sl.draw(canvas)
                canvas.restore()
            }
            drawSpanned(fillShadowPaint, 0f, 0f)
            drawSpanned(cutoutPaint, ox, oy)
            drawSpanned(clipMaskPaint, 0f, 0f)
        } else {
            lines.forEachIndexed { idx, line ->
                canvas.drawText(line, anchorX, firstBaseline + idx * lineHeight, fillShadowPaint)
            }
            lines.forEachIndexed { idx, line ->
                canvas.drawText(line, anchorX + ox, firstBaseline + idx * lineHeight + oy, cutoutPaint)
            }
            lines.forEachIndexed { idx, line ->
                canvas.drawText(line, anchorX, firstBaseline + idx * lineHeight, clipMaskPaint)
            }
        }
        canvas.restoreToCount(sc)
    }

    private data class CurvedArcGeometry(
        val baseRadius: Float,
        val centerOffsetY: Float,
        val sweepDeg: Float,
        val absSweepDeg: Float
    )

    private fun computeCurvedArcGeometry(
        layer: TextLayer,
        lines: List<String>,
        fillPaint: TextPaint,
        lineHeight: Float
    ): CurvedArcGeometry {
        val vScale = layer.verticalScale.coerceIn(0.25f, 3f)
        val sweepDeg = layer.curveAngle.coerceIn(-360f, 360f)
        val absSweepDeg = abs(sweepDeg).coerceAtLeast(0.5f)
        val sweepRad = Math.toRadians(absSweepDeg.toDouble()).toFloat()
        val maxLineW = lines.maxOfOrNull { fillPaint.measureText(it) }
            ?.coerceAtLeast(fillPaint.textSize * 0.8f) ?: 100f
        val baseRadius = maxOf(maxLineW / sweepRad, lineHeight * 0.65f * vScale)
        val halfSweepRad = minOf(sweepRad * 0.5f, Math.PI.toFloat())
        val centerOffsetY = baseRadius * (1f + cos(halfSweepRad)) * 0.5f * (if (sweepDeg >= 0f) 1f else -1f)
        return CurvedArcGeometry(baseRadius, centerOffsetY, sweepDeg, absSweepDeg)
    }

    private fun buildCurvedLineArcPath(
        geom: CurvedArcGeometry,
        lineIdx: Int,
        lineCount: Int,
        lineHeight: Float,
        vScale: Float
    ): Path {
        val lineOffset = (lineIdx - (lineCount - 1) * 0.5f) * lineHeight * vScale
        val minR = (lineHeight * 0.35f * vScale).coerceAtLeast(16f)
        val lineRadius = if (geom.sweepDeg >= 0f) {
            (geom.baseRadius - lineOffset).coerceAtLeast(minR)
        } else {
            (geom.baseRadius + lineOffset).coerceAtLeast(minR)
        }
        val rect = RectF(
            -lineRadius,
            geom.centerOffsetY - lineRadius,
            lineRadius,
            geom.centerOffsetY + lineRadius
        )
        val arcPath = Path()
        if (geom.sweepDeg >= 0f) {
            val startAngle = -90f - geom.absSweepDeg * 0.5f
            if (geom.absSweepDeg >= 359.5f) {
                arcPath.addArc(rect, startAngle, 180f)
                arcPath.arcTo(rect, startAngle + 180f, geom.absSweepDeg - 180f, false)
            } else {
                arcPath.addArc(rect, startAngle, geom.absSweepDeg)
            }
        } else {
            val startAngle = 90f + geom.absSweepDeg * 0.5f
            if (geom.absSweepDeg >= 359.5f) {
                arcPath.addArc(rect, startAngle, -180f)
                arcPath.arcTo(rect, startAngle - 180f, -(geom.absSweepDeg - 180f), false)
            } else {
                arcPath.addArc(rect, startAngle, -geom.absSweepDeg)
            }
        }
        return arcPath
    }

    private fun computeCurvedTextBounds(layer: TextLayer): RectF {
        val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic, layer.fontWeight)
        val formatted = buildFormattedText(layer)
        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        configureTextPaintForLayer(fillPaint, layer, typeface)
        val fm = fillPaint.fontMetrics
        val effLeading = if (layer.autoLeading) 1.15f else layer.lineSpacing
        val lineHeight = (fm.descent - fm.ascent) * effLeading
        val lines = formatted.toString().split('\n')
        return computeCurvedTextBounds(layer, lines, fillPaint, lineHeight)
    }

    private fun computeCurvedTextBounds(
        layer: TextLayer,
        lines: List<String>,
        fillPaint: TextPaint,
        lineHeight: Float
    ): RectF {
        val vScale = layer.verticalScale.coerceIn(0.25f, 3f)
        val geom = computeCurvedArcGeometry(layer, lines, fillPaint, lineHeight)
        val union = RectF()
        val tmp = RectF()
        lines.indices.forEach { idx ->
            val p = buildCurvedLineArcPath(geom, idx, lines.size, lineHeight, vScale)
            p.computeBounds(tmp, true)
            if (idx == 0) union.set(tmp) else union.union(tmp)
        }
        val strokePad = if (layer.stroke.enabled && layer.stroke.width > 0f) layer.stroke.width else 0f
        val padY = (fillPaint.descent() - fillPaint.ascent()) * 0.55f * vScale + strokePad + 4f
        val padX = fillPaint.textSize * 0.35f + strokePad + 4f
        union.inset(-padX, -padY)
        return union
    }

    private fun drawCurvedText(
        canvas: Canvas,
        layer: TextLayer,
        formatted: CharSequence,
        lines: List<String>,
        fillPaint: TextPaint,
        strokePaint: TextPaint?,
        lineHeight: Float
    ) {
        val vScale = layer.verticalScale.coerceIn(0.25f, 3f)
        val geom = computeCurvedArcGeometry(layer, lines, fillPaint, lineHeight)
        val vOffset = -(fillPaint.ascent() + fillPaint.descent()) * 0.5f

        val spanned = formatted as? android.text.Spanned
        val hasSpans = spanned != null &&
            spanned.getSpans(0, spanned.length, android.text.style.CharacterStyle::class.java).isNotEmpty()
        var charCursor = 0

        lines.forEachIndexed { lineIdx, lineText ->
            val lineStart = charCursor
            val lineEnd = lineStart + lineText.length
            charCursor = lineEnd + 1
            if (lineText.isEmpty()) return@forEachIndexed

            val arcPath = buildCurvedLineArcPath(geom, lineIdx, lines.size, lineHeight, vScale)
            val pathLen = PathMeasure(arcPath, false).length

            if (!hasSpans || spanned == null) {
                val (align, hOffset) = when (layer.alignment) {
                    TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> Paint.Align.LEFT to 0f
                    TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> Paint.Align.RIGHT to pathLen
                    else -> Paint.Align.CENTER to pathLen * 0.5f
                }
                strokePaint?.let {
                    it.textAlign = align
                    canvas.drawTextOnPath(lineText, arcPath, hOffset, vOffset, it)
                }
                fillPaint.textAlign = align
                canvas.drawTextOnPath(lineText, arcPath, hOffset, vOffset, fillPaint)
            } else {
                val totalW = fillPaint.measureText(lineText)
                var runH = when (layer.alignment) {
                    TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> 0f
                    TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> (pathLen - totalW).coerceAtLeast(0f)
                    else -> ((pathLen - totalW) * 0.5f).coerceAtLeast(0f)
                }
                var pos = lineStart
                while (pos < lineEnd) {
                    val nextTransition = spanned.nextSpanTransition(pos, lineEnd, android.text.style.CharacterStyle::class.java)
                    val seg = lineText.substring(pos - lineStart, nextTransition - lineStart)
                    val runFill = TextPaint(fillPaint)
                    val spans = spanned.getSpans(pos, nextTransition, android.text.style.CharacterStyle::class.java)
                    spans.forEach { sp ->
                        when (sp) {
                            is android.text.style.MetricAffectingSpan -> sp.updateMeasureState(runFill)
                            else -> sp.updateDrawState(runFill)
                        }
                    }
                    runFill.textAlign = Paint.Align.LEFT
                    strokePaint?.let { spPaint ->
                        val runStroke = TextPaint(spPaint).apply {
                            typeface = runFill.typeface
                            textSize = runFill.textSize
                            isFakeBoldText = runFill.isFakeBoldText
                            textSkewX = runFill.textSkewX
                            isUnderlineText = runFill.isUnderlineText
                            isStrikeThruText = runFill.isStrikeThruText
                            textAlign = Paint.Align.LEFT
                        }
                        canvas.drawTextOnPath(seg, arcPath, runH, vOffset, runStroke)
                    }
                    canvas.drawTextOnPath(seg, arcPath, runH, vOffset, runFill)
                    runH += runFill.measureText(seg)
                    pos = nextTransition
                }
            }
        }
    }


    private fun drawImageLayer(
        canvas: Canvas,
        layer: ImageLayer,
        bitmapMaxDim: Int,
        synchronous: Boolean = false
    ) {
        val hw = layer.width.coerceAtLeast(1f) / 2f
        val hh = layer.height.coerceAtLeast(1f) / 2f
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val dst = scratch.rectF.apply { set(-hw, -hh, hw, hh) }
        val cornerR = (if (layer.cornerRadius.isFinite()) layer.cornerRadius else 0f).coerceIn(0f, minOf(hw, hh).coerceAtLeast(0f))
        val isSync = synchronous
        val vpZoom = activeViewportZoom.get() ?: 1f

        // Infinite-zoom direct vector rendering for SVG assets via AndroidSVG
        if (layer.imagePath.endsWith(".svg", ignoreCase = true) &&
            layer.adjustments.isIdentity() &&
            (!layer.eraseColorEnabled || layer.eraseColorRules.isEmpty()) &&
            !layer.emboss.enabled &&
            !layer.psFilter.isActive() &&
            layer.texturePath.isNullOrBlank() &&
            layer.colorOverlay == null &&
            layer.colorOverlayGradient == null &&
            cornerR <= 0.5f &&
            !layer.shadow.enabled &&
            !(layer.stroke.enabled && layer.stroke.width > 0f) &&
            !layer.innerShadow.enabled &&
            !layer.layer3d.enabled
        ) {
            val svg = BitmapUtils.getCachedSvg(layer.imagePath, allowSyncDecode = isSync)
            if (svg != null) {
                val (natW, natH) = BitmapUtils.getSvgNativeDimensions(svg)
                val crop = layer.cropRect.clamped()
                canvas.save()
                canvas.clipRect(-hw, -hh, hw, hh)
                val cropW = (crop.right - crop.left).coerceAtLeast(0.001f)
                val cropH = (crop.bottom - crop.top).coerceAtLeast(0.001f)
                canvas.translate(-hw - (crop.left / cropW) * layer.width, -hh - (crop.top / cropH) * layer.height)
                canvas.scale((layer.width / cropW) / natW.toFloat(), (layer.height / cropH) / natH.toFloat())
                runCatching {
                    val vb = svg.documentViewBox
                    if (vb == null || vb.width() <= 0f || vb.height() <= 0f) {
                        svg.setDocumentViewBox(0f, 0f, natW.toFloat(), natH.toFloat())
                    }
                    svg.documentWidth = natW.toFloat()
                    svg.documentHeight = natH.toFloat()
                    svg.renderToCanvas(canvas)
                }
                canvas.restore()
                return
            }
        }

        val requestDim = if (isSync) bitmapMaxDim else BitmapUtils.computeLayerProxyDim(layer, vpZoom)

        val rawBmp = BitmapUtils.getCachedBitmap(layer.imagePath, requestDim, allowSyncDecode = isSync)
        if (rawBmp != null && !rawBmp.isRecycled && rawBmp.width > 0 && rawBmp.height > 0) {
            val raw = rawBmp
            val adj = layer.adjustments
            val hasErase = layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()
            val eraseSig = if (hasErase) "${layer.eraseColorRules.hashCode()}" else "0"
            // Step 1: Erase Color ALWAYS runs first synchronously on source pixels (cached strictly by image+rules, never transform)
            var bmp: Bitmap = if (hasErase) {
                ProAdjustmentEngine.getOrApplyEraseColorSync(layer.imagePath, raw, layer.eraseColorRules, requestDim, isSync = isSync)
            } else {
                raw
            }
            var locallyOwnedBmp: Bitmap? = null

            // Step 2: Emboss & Photoshop Filters / 3D Materials run before Layer Adjust
            if (layer.emboss.enabled) {
                val emb = if (isSync) {
                    EmbossEngine.applyEmboss(bmp, layer.emboss)
                } else {
                    val embKey = "${layer.imagePath}_${eraseSig}_${bmp.width}x${bmp.height}_${bmp.generationId}"
                    EmbossEngine.getOrRequestPreview("emb_img_${layer.id}", embKey, bmp, layer.emboss)
                }
                if (emb !== bmp) {
                    locallyOwnedBmp?.takeIf { !it.isRecycled }?.recycle()
                    locallyOwnedBmp = if (isSync) emb else null
                    bmp = emb
                }
            }
            if (layer.psFilter.isActive()) {
                val isPureMat3d = layer.psFilter.material3d.enabled && layer.psFilter.resolvedStack().isEmpty()
                val fil = if (isSync) {
                    PhotoshopFilterEngine.applyFilter(bmp, layer.psFilter, bitmapMaxDim)
                } else if (isPureMat3d) {
                    val srcKey = "${layer.imagePath}_${eraseSig}_${layer.emboss.hashCode()}_${bmp.width}x${bmp.height}"
                    MetalGlass3DEngine.getOrRequestMaterial3DPreview(
                        targetKey = "m3d_img_${layer.id}",
                        visualContentKey = srcKey,
                        sourceBitmap = bmp,
                        backdropSnapshot = null,
                        cfg = layer.psFilter.material3d,
                        tintColor = layer.psFilter.tintColor,
                        tintOpacity = layer.psFilter.tintOpacity
                    )
                } else {
                    val srcKey = "${layer.imagePath}_${eraseSig}_${layer.emboss.hashCode()}_${bmp.width}x${bmp.height}_${bmp.generationId}"
                    PhotoshopFilterEngine.getOrRequestPreview("img_${layer.id}", srcKey, bmp, layer.psFilter)
                }
                if (fil !== bmp) {
                    val finalBmp = if (layer.psFilter.brushMaskEnabled) {
                        val maskBmp = MaskRenderer.getOrLoadMaskBitmap(layer.psFilter.brushMaskPath)
                        MaskRenderer.compositeFilteredWithBrushMask(bmp, fil, maskBmp)
                    } else fil
                    if (finalBmp !== fil && isSync && !fil.isRecycled) fil.recycle()
                    locallyOwnedBmp?.takeIf { !it.isRecycled }?.recycle()
                    locallyOwnedBmp = if (isSync || finalBmp !== fil) finalBmp else null
                    bmp = finalBmp
                }
            }

            // Step 3: Layer Adjust (ProAdjustments) ALWAYS runs AFTER Filters & 3D Materials.
            // Use fast GPU ColorMatrixColorFilter identically on BOTH preview and export for 1:1 WYSIWYG parity.
            val useFastMatrix = !adj.isIdentity() && GpuAdjustShaderEngine.canUseInstantMatrix(adj)
            val canLiveGpu = !isSync && !hasErase && !adj.isIdentity() && !layer.emboss.enabled && !layer.psFilter.isActive()
            val useLiveAgsl = canLiveGpu && !useFastMatrix && canvas.isHardwareAccelerated &&
                !layer.layer3d.enabled && GpuAdjustShaderEngine.canUseGpuAgslShader(adj)

            if (!adj.isIdentity() && !useFastMatrix && !useLiveAgsl) {
                val adjBmp = if (isSync) {
                    ProAdjustmentEngine.applyAdjustments(bmp, adj, bitmapMaxDim)
                } else {
                    val adjKey = "${layer.imagePath}_${eraseSig}_${layer.emboss.hashCode()}_${layer.psFilter.hashCode()}_${bmp.width}x${bmp.height}_${bmp.generationId}"
                    ProAdjustmentEngine.getOrRequestLayerPreview(layer.id, adjKey, bmp, adj, false, emptyList())
                }
                if (adjBmp !== bmp) {
                    locallyOwnedBmp?.takeIf { !it.isRecycled }?.recycle()
                    locallyOwnedBmp = if (isSync) adjBmp else null
                    bmp = adjBmp
                }
            }

            if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
                locallyOwnedBmp?.takeIf { !it.isRecycled }?.recycle()
                return
            }

            val crop = layer.cropRect.clamped()
            if ((hasErase || layer.emboss.enabled || layer.psFilter.isActive()) && bmp !== raw && !bmp.isRecycled) {
                val rKey = imageRenderTightKey(layer, crop)
                if (BitmapUtils.getCachedRenderedTightBounds(rKey) == null) {
                    BitmapUtils.computeAndCacheRenderedTightBounds(rKey, bmp)
                    BitmapUtils.notifyAsyncUpdate()
                }
            }
            val src = scratch.rect.apply {
                set(
                    (crop.left * bmp.width).roundToInt().coerceIn(0, bmp.width - 1),
                    (crop.top * bmp.height).roundToInt().coerceIn(0, bmp.height - 1),
                    (crop.right * bmp.width).roundToInt().coerceIn(1, bmp.width),
                    (crop.bottom * bmp.height).roundToInt().coerceIn(1, bmp.height)
                )
            }
            val fastMatrixFilter = if (useFastMatrix) GpuAdjustShaderEngine.buildFastColorMatrix(adj) else null
            val hasTexture = !layer.texturePath.isNullOrBlank()
            val hasColorOverlay = layer.colorOverlay != null || layer.colorOverlayGradient != null
            val hasStroke = layer.stroke.enabled && layer.stroke.width > 0f
            val needsBuffer = hasTexture || hasColorOverlay || cornerR > 0.5f ||
                layer.shadow.enabled || hasStroke || layer.innerShadow.enabled
            val paint = scratch.paint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                if (fastMatrixFilter != null && !needsBuffer) {
                    colorFilter = fastMatrixFilter
                }
            }

            val useLiveAgslAdjusted = canLiveGpu && !useFastMatrix && !needsBuffer &&
                canvas.isHardwareAccelerated && !layer.layer3d.enabled && GpuAdjustShaderEngine.canUseGpuAgslShader(adj)
            if (!useLiveAgslAdjusted && !adj.isIdentity() && !useFastMatrix && useLiveAgsl) {
                val adjBmp = if (!isSync) {
                    val adjKey = "${layer.imagePath}_${eraseSig}_${layer.emboss.hashCode()}_${layer.psFilter.hashCode()}_${bmp.width}x${bmp.height}_${bmp.generationId}"
                    ProAdjustmentEngine.getOrRequestLayerPreview(layer.id, adjKey, bmp, adj, false, emptyList())
                } else {
                    ProAdjustmentEngine.applyAdjustments(bmp, adj, bitmapMaxDim)
                }
                if (adjBmp !== bmp) {
                    locallyOwnedBmp?.takeIf { !it.isRecycled }?.recycle()
                    locallyOwnedBmp = if (isSync) adjBmp else null
                    bmp = adjBmp
                }
            }

            if (useLiveAgslAdjusted) {
                if (GpuAdjustShaderEngine.drawBitmapWithGpuAgsl(canvas, bmp, src, dst, paint, adj)) {
                    locallyOwnedBmp?.takeIf { !it.isRecycled }?.recycle()
                    return
                }
            }

            if (needsBuffer) {
                val strokePadWorld = if (hasStroke) layer.stroke.width.coerceIn(1f, 96f) + 4f else 0f
                val shadowPadWorld = if (layer.shadow.enabled) {
                    (layer.shadow.blurRadius.coerceAtLeast(0f) * 2.2f +
                        maxOf(abs(layer.shadow.offsetX), abs(layer.shadow.offsetY)) + 8f).coerceAtMost(180f)
                } else 0f
                val innerPadWorld = if (layer.innerShadow.enabled) 4f else 0f
                val padWorld = maxOf(strokePadWorld, shadowPadWorld, innerPadWorld)

                val compositeKey = if (!isSync) {
                    "img_comp|${layer.id}|$bitmapMaxDim|${System.identityHashCode(bmp)}|${bmp.generationId}|" +
                        "${layer.width}|${layer.height}|${crop.hashCode()}|$cornerR|${layer.texturePath}|" +
                        "${layer.textureScale}|${layer.textureMaintainRatio}|${layer.colorOverlay}|" +
                        "${layer.colorOverlayGradient?.hashCode()}|${layer.colorOverlayAlpha}|" +
                        "${layer.shadow.hashCode()}|${layer.stroke.hashCode()}|${layer.innerShadow.hashCode()}|" +
                        "${if (fastMatrixFilter != null) adj.hashCode() else 0}"
                } else ""

                val totalW = layer.width.coerceAtLeast(1f) + padWorld * 2f
                val totalH = layer.height.coerceAtLeast(1f) + padWorld * 2f
                val compositeDst = scratch.rectF2.apply { set(-hw - padWorld, -hh - padWorld, hw + padWorld, hh + padWorld) }

                if (!isSync) {
                    val cachedComposite = BitmapUtils.getProcessedLayer(compositeKey)
                    if (cachedComposite != null) {
                        lastImageCompositeByLayerId[layer.id] = cachedComposite to RectF(compositeDst)
                        drawImageBitmapWithOptional3D(
                            canvas, cachedComposite, null, compositeDst, paint, layer.layer3d
                        )
                        return
                    }
                    // Stale-while-revalidate: draw last valid composited bitmap (preserving shadow/stroke/overlay/corner)
                    // while Dispatchers.Default builds the new composite so sliders never blink to raw/blank!
                    val staleEntry = lastImageCompositeByLayerId[layer.id]?.takeIf { !it.first.isRecycled }
                    if (staleEntry != null) {
                        drawImageBitmapWithOptional3D(
                            canvas, staleEntry.first, null, staleEntry.second, paint, layer.layer3d
                        )
                    } else {
                        drawImageBitmapWithOptional3D(canvas, bmp, src, dst, paint, layer.layer3d)
                    }
                    if (pendingComposites.putIfAbsent(compositeKey, true) == null) {
                        val bmpSnap = bmp
                        val srcCopy = Rect(src)
                        val dstSnap = RectF(compositeDst)
                        activeCompositeJobs[layer.id]?.cancel()
                        activeCompositeJobs[layer.id] = compositeScope.launch {
                            try {
                                kotlinx.coroutines.delay(45)
                                val built = buildImageCompositeBitmap(
                                    bmp = bmpSnap,
                                    src = srcCopy,
                                    layer = layer,
                                    crop = crop,
                                    cornerR = cornerR,
                                    padWorld = padWorld,
                                    bitmapMaxDim = bitmapMaxDim,
                                    hasTexture = hasTexture,
                                    hasColorOverlay = hasColorOverlay,
                                    hasStroke = hasStroke,
                                    adjColorFilter = fastMatrixFilter
                                )
                                if (built != null && !built.isRecycled) {
                                    lastImageCompositeByLayerId[layer.id] = built to dstSnap
                                    BitmapUtils.putProcessedLayer(compositeKey, built)
                                    BitmapUtils.notifyAsyncUpdate()
                                }
                            } finally {
                                pendingComposites.remove(compositeKey)
                            }
                        }
                    }
                    return
                }

                val compBmp = buildImageCompositeBitmap(
                    bmp = bmp,
                    src = src,
                    layer = layer,
                    crop = crop,
                    cornerR = cornerR,
                    padWorld = padWorld,
                    bitmapMaxDim = bitmapMaxDim,
                    hasTexture = hasTexture,
                    hasColorOverlay = hasColorOverlay,
                    hasStroke = hasStroke,
                    adjColorFilter = fastMatrixFilter
                )
                if (compBmp != null) {
                    drawImageBitmapWithOptional3D(
                        canvas, compBmp, null, compositeDst, paint, layer.layer3d
                    )
                    if (!compBmp.isRecycled) compBmp.recycle()
                }
            } else {
                drawImageBitmapWithOptional3D(
                    canvas, bmp, src, dst, paint, layer.layer3d
                )
                // Progressive zoomed-in BitmapRegionDecoder crisp tile overlay (non-blocking)
                if (!isSync && vpZoom > 1.75f && layer.perspective.let { !it.enabled || it.isIdentity() } &&
                    !layer.layer3d.enabled && adj.isIdentity() && !hasErase &&
                    !layer.psFilter.isActive() && !layer.emboss.enabled
                ) {
                    val visRect = activeVisibleCanvasRect.get()
                    val cropW = (crop.right - crop.left).coerceAtLeast(0.001f)
                    val cropH = (crop.bottom - crop.top).coerceAtLeast(0.001f)
                    val localVis = scratch.rectF3
                    val visNorm = if (visRect != null) {
                        if (!computeLocalVisibleIntersection(layer, hw, hh, visRect, 0f, localVis)) {
                            null
                        } else {
                            val u0 = ((localVis.left + hw) / layer.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val v0 = ((localVis.top + hh) / layer.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val u1 = ((localVis.right + hw) / layer.width.coerceAtLeast(1f)).coerceIn(u0, 1f)
                            val v1 = ((localVis.bottom + hh) / layer.height.coerceAtLeast(1f)).coerceIn(v0, 1f)
                            RectF(
                                crop.left + u0 * cropW,
                                crop.top + v0 * cropH,
                                crop.left + u1 * cropW,
                                crop.top + v1 * cropH
                            )
                        }
                    } else {
                        RectF(crop.left, crop.top, crop.right, crop.bottom)
                    }
                    if (visNorm != null && visNorm.width() > 0.005f && visNorm.height() > 0.005f) {
                        val lw = (layer.width * abs(layer.scaleX)).coerceAtLeast(1f)
                        val lh = (layer.height * abs(layer.scaleY)).coerceAtLeast(1f)
                        val dispDens = (activeDisplayDensity.get() ?: 2.5f).coerceIn(1f, 4f)
                        val rawTileW = lw * vpZoom * dispDens * (visNorm.width() / cropW)
                        val rawTileH = lh * vpZoom * dispDens * (visNorm.height() / cropH)
                        val maxTileEdge = DeviceTierManager.maxTileEdgePx
                        val targetTileW = if (rawTileW.isFinite()) rawTileW.roundToInt().coerceIn(64, maxTileEdge) else 512
                        val targetTileH = if (rawTileH.isFinite()) rawTileH.roundToInt().coerceIn(64, maxTileEdge) else 512
                        val tileHit = if (activeZoomSettled.get() == true) {
                            BitmapUtils.getOrRequestZoomRegionTile(
                                path = layer.imagePath,
                                visibleNormRect = visNorm,
                                targetScreenPxW = targetTileW,
                                targetScreenPxH = targetTileH,
                                currentDisplayMaxDim = maxOf(bmp.width, bmp.height)
                            )
                        } else null
                        if (tileHit != null) {
                            val (tileBmp, tileNorm) = tileHit
                            val dL = -hw + ((tileNorm.left - crop.left) / cropW) * layer.width
                            val dT = -hh + ((tileNorm.top - crop.top) / cropH) * layer.height
                            val dR = -hw + ((tileNorm.right - crop.left) / cropW) * layer.width
                            val dB = -hh + ((tileNorm.bottom - crop.top) / cropH) * layer.height
                            val tileDst = scratch.rectF2.apply { set(dL, dT, dR, dB) }
                            val tClip = tileDst.intersect(-hw, -hh, hw, hh)
                            if (tClip || (dR > -hw && dL < hw && dB > -hh && dT < hh)) {
                                tileDst.set(dL, dT, dR, dB)
                                canvas.save()
                                canvas.clipRect(-hw, -hh, hw, hh)
                                GpuTextureLimits.drawTiledBitmap(canvas, tileBmp, tileDst, paint, scratch.rect, scratch.rectF)
                                canvas.restore()
                            }
                        }
                    }
                }
            }

            locallyOwnedBmp?.takeIf { !it.isRecycled }?.recycle()
        } else {
            // Never draw opaque #232734 grey/black blocks for missing assets or async-decoding images
        }
    }


    private fun buildImageCompositeBitmap(
        bmp: Bitmap,
        src: Rect,
        layer: ImageLayer,
        crop: NormalizedRect,
        cornerR: Float,
        padWorld: Float,
        bitmapMaxDim: Int,
        hasTexture: Boolean,
        hasColorOverlay: Boolean,
        hasStroke: Boolean,
        adjColorFilter: ColorFilter? = null
    ): Bitmap? {
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return null
        val safeMaxDim = bitmapMaxDim.coerceAtLeast(16)
        val totalW = layer.width.finiteOr(100f).coerceAtLeast(1f) + padWorld * 2f
        val totalH = layer.height.finiteOr(100f).coerceAtLeast(1f) + padWorld * 2f
        val bufScale = minOf(1f, safeMaxDim.toFloat() / maxOf(totalW, totalH).coerceAtLeast(1f))
        val bw = (layer.width.finiteOr(100f).coerceAtLeast(1f) * bufScale).roundToInt().coerceIn(16, safeMaxDim)
        val bh = (layer.height.finiteOr(100f).coerceAtLeast(1f) * bufScale).roundToInt().coerceIn(16, safeMaxDim)
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val paint = scratch.paint3.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        }
        val imgPaint = scratch.paint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
            colorFilter = adjColorFilter
        }
        val offBmp = BitmapUtils.safeCreateBitmap(bw, bh)
        val offCanvas = Canvas(offBmp)
        val offRect = scratch.rectF2.apply { set(0f, 0f, bw.toFloat(), bh.toFloat()) }
        offCanvas.drawBitmap(bmp, src, offRect, imgPaint)

        if (hasTexture) {
            val texShader = buildTextureShader(
                layer.texturePath,
                layer.textureScale,
                bw.toFloat(),
                bh.toFloat(),
                layer.textureMaintainRatio,
                centered = true,
                layerScaleX = layer.scaleX,
                layerScaleY = layer.scaleY
            )
            if (texShader != null) {
                val texPaint = scratch.paint2.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG
                    shader = texShader
                    xfermode = scratch.srcInXfermode
                }
                offCanvas.save()
                offCanvas.translate(bw / 2f, bh / 2f)
                offCanvas.drawRect(-bw / 2f, -bh / 2f, bw / 2f, bh / 2f, texPaint)
                offCanvas.restore()
            }
        }
        if (hasColorOverlay) {
            val overlayPaint = scratch.paint2.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                xfermode = scratch.srcInXfermode
                val baseAlpha = if (layer.colorOverlayGradient != null) {
                    shader = buildGradientShader(layer.colorOverlayGradient, 0f, 0f, bw.toFloat(), bh.toFloat())
                    255
                } else {
                    val c = layer.colorOverlay ?: 0
                    color = c
                    (c ushr 24) and 0xFF
                }
                alpha = (baseAlpha * layer.colorOverlayAlpha.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
            }
            offCanvas.drawRect(offRect, overlayPaint)
        }
        if (cornerR > 0.5f) {
            val scaledR = cornerR * (bw.toFloat() / layer.width.coerceAtLeast(1f))
            val maskPaint = scratch.paint2.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                color = Color.WHITE
                xfermode = scratch.dstInXfermode
            }
            val roundPaint = scratch.fillPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = Color.WHITE
            }
            val roundBmp = BitmapUtils.safeCreateBitmap(bw, bh)
            Canvas(roundBmp).drawRoundRect(offRect, scaledR, scaledR, roundPaint)
            offCanvas.drawBitmap(roundBmp, 0f, 0f, maskPaint)
            if (!roundBmp.isRecycled) roundBmp.recycle()
        }

        val padPx = (padWorld * bufScale).roundToInt().coerceAtLeast(0)
        val compW = (bw + padPx * 2).coerceIn(16, bitmapMaxDim + 360)
        val compH = (bh + padPx * 2).coerceIn(16, bitmapMaxDim + 360)
        val compBmp = BitmapUtils.safeCreateBitmap(compW, compH)
        val compCanvas = Canvas(compBmp)
        val imgOriginX = padPx.toFloat()
        val imgOriginY = padPx.toFloat()

        val alphaSilhouette: Bitmap? = if (layer.shadow.enabled || hasStroke || layer.innerShadow.enabled) {
            offBmp.extractAlpha()
        } else null

        if (layer.shadow.enabled && alphaSilhouette != null && !alphaSilhouette.isRecycled) {
            val blurScaled = (layer.shadow.blurRadius * bufScale).coerceIn(0f, 64f)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = layer.shadow.color
                if (blurScaled > 0.5f) {
                    maskFilter = BlurMaskFilter(blurScaled.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            compCanvas.drawBitmap(
                alphaSilhouette,
                imgOriginX + layer.shadow.offsetX * bufScale,
                imgOriginY + layer.shadow.offsetY * bufScale,
                shadowPaint
            )
        }

        if (hasStroke && alphaSilhouette != null && !alphaSilhouette.isRecycled) {
            val strokePx = (layer.stroke.width * bufScale).coerceIn(1f, 96f)
            val strokePad = ceil(strokePx).toInt().coerceIn(2, 100)
            val contourBmp = buildAlphaContourStrokeBitmap(alphaSilhouette, bw, bh, strokePad, strokePx, layer.stroke.color)
            compCanvas.drawBitmap(contourBmp, imgOriginX - strokePad, imgOriginY - strokePad, paint)
            if (!contourBmp.isRecycled) contourBmp.recycle()
        }

        compCanvas.drawBitmap(offBmp, imgOriginX, imgOriginY, paint)

        if (layer.innerShadow.enabled && alphaSilhouette != null && !alphaSilhouette.isRecycled) {
            // Contour-accurate inner shadow strictly following non-transparent alpha edges
            val isShadow = BitmapUtils.safeCreateBitmap(bw, bh)
            val isCanvas = Canvas(isShadow)
            isCanvas.drawColor(layer.innerShadow.color)
            val blurS = (layer.innerShadow.blurRadius * bufScale).coerceIn(0.5f, 64f)
            val punchPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.WHITE
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                maskFilter = BlurMaskFilter(blurS.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
            }
            isCanvas.drawBitmap(
                alphaSilhouette,
                layer.innerShadow.offsetX * bufScale,
                layer.innerShadow.offsetY * bufScale,
                punchPaint
            )
            val clipInPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.WHITE
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            isCanvas.drawBitmap(alphaSilhouette, 0f, 0f, clipInPaint)
            compCanvas.drawBitmap(isShadow, imgOriginX, imgOriginY, paint)
            if (!isShadow.isRecycled) isShadow.recycle()
        }

        if (alphaSilhouette != null && !alphaSilhouette.isRecycled) alphaSilhouette.recycle()

        if (!offBmp.isRecycled) offBmp.recycle()
        return compBmp
    }

    internal fun drawImageBitmapWithOptional3D(
        canvas: Canvas,
        bmp: Bitmap,
        src: Rect?,
        dst: RectF,
        paint: Paint,
        cfg3d: Layer3DConfig
    ) {
        if (bmp.isRecycled) return
        if (!cfg3d.enabled) {
            if (src == null) {
                val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                GpuTextureLimits.drawTiledBitmap(canvas, bmp, dst, paint, scratch.rect, scratch.rectF2)
            } else {
                canvas.drawBitmap(bmp, src, dst, paint)
            }
            return
        }
        canvas.save()
        applyLayer3DCamera(canvas, cfg3d)
        if (cfg3d.depth > 0.5f) {
            val steps = (cfg3d.depth * 1.1f).roundToInt().coerceIn(2, 64)
            val extColor = computeLayer3DColor(cfg3d, 0xFF1E293B.toInt())
            val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(extColor, PorterDuff.Mode.SRC_ATOP)
            }
            val obRad = Math.toRadians(cfg3d.obliqueAngle.toDouble())
            val obDx = cos(obRad).toFloat()
            val obDy = sin(obRad).toFloat()
            for (d in steps downTo 1) {
                val t = d.toFloat() / steps.toFloat()
                canvas.save()
                if (cfg3d.isOblique) {
                    val dist = d * 0.72f
                    canvas.translate(obDx * dist, obDy * dist)
                } else {
                    val s = (1f - t * (cfg3d.depth / 100f) * 0.30f).coerceIn(0.62f, 1f)
                    canvas.scale(s, s)
                    canvas.translate(0f, d * 0.32f)
                }
                canvas.drawBitmap(bmp, src, dst, slicePaint)
                canvas.restore()
            }
        }
        canvas.drawBitmap(bmp, src, dst, paint)
        canvas.restore()
    }

    private fun buildAlphaContourStrokeBitmap(
        alphaSilhouette: Bitmap,
        bw: Int,
        bh: Int,
        pad: Int,
        strokeRadiusPx: Float,
        strokeColor: Int
    ): Bitmap {
        val sw = (bw + pad * 2).coerceAtLeast(1)
        val sh = (bh + pad * 2).coerceAtLeast(1)
        val out = BitmapUtils.safeCreateBitmap(sw, sh)
        val strokeA = (strokeColor ushr 24) and 0xFF
        val strokeRgb = strokeColor and 0x00FFFFFF

        if (LumaLabApplication.isOpenCvReady && out.width == sw && out.height == sh) {
            val tmpArgb = BitmapUtils.safeCreateBitmap(sw, sh)
            Canvas(tmpArgb).drawBitmap(
                alphaSilhouette,
                pad.toFloat(),
                pad.toFloat(),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            )
            val rgba = Mat()
            val alphaCh = Mat()
            val dilated = Mat()
            val smoothed = Mat()
            val kDim = (strokeRadiusPx.roundToInt() * 2 + 1).coerceIn(3, 199)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, CvSize(kDim.toDouble(), kDim.toDouble()))
            try {
                Utils.bitmapToMat(tmpArgb, rgba)
                org.opencv.core.Core.extractChannel(rgba, alphaCh, 3)
                Imgproc.dilate(alphaCh, dilated, kernel)
                Imgproc.GaussianBlur(dilated, smoothed, CvSize(3.0, 3.0), 0.75)
                val maskBytes = ByteArray(sw * sh)
                smoothed.get(0, 0, maskBytes)
                val px = IntArray(sw * sh)
                for (i in px.indices) {
                    val m = maskBytes[i].toInt() and 0xFF
                    if (m > 0) {
                        val a = (m * strokeA) / 255
                        px[i] = (a shl 24) or strokeRgb
                    }
                }
                out.setPixels(px, 0, sw, 0, 0, sw, sh)
                return out
            } catch (_: Throwable) {
                // Fall through to ring stamp fallback
            } finally {
                rgba.release(); alphaCh.release(); dilated.release(); smoothed.release(); kernel.release()
                if (!tmpArgb.isRecycled) tmpArgb.recycle()
            }
        }

        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = strokeColor }
        val steps = 24
        for (i in 0 until steps) {
            val ang = (2.0 * PI * i) / steps
            val dx = (cos(ang) * strokeRadiusPx).toFloat()
            val dy = (sin(ang) * strokeRadiusPx).toFloat()
            c.drawBitmap(alphaSilhouette, pad + dx, pad + dy, p)
        }
        c.drawBitmap(alphaSilhouette, pad.toFloat(), pad.toFloat(), p)
        return out
    }

    private fun shapeVisualKey(layer: ShapeLayer, maxDim: Int, scaleQ: Int = 100): String {
        return "shp_base|${layer.id}|$maxDim|$scaleQ|${layer.shapeType}|${layer.width}|${layer.height}|" +
            "${layer.fillColor}|${layer.fillGradient?.hashCode()}|${layer.cornerRadius}|${layer.cornerRadiusPercent}|${layer.texturePath}|" +
            "${layer.textureScale}|${layer.textureMaintainRatio}|${layer.stroke.hashCode()}|${layer.shadow.hashCode()}|" +
            "${layer.innerShadow.hashCode()}|${layer.depth3d}|${layer.layer3d.hashCode()}|${layer.fillOpacity}|${layer.strokeOpacity}|" +
            "${layer.strokeBlurRadius}|${layer.strokeGradient.hashCode()}|${layer.strokeCapMode}|${layer.inShapeText.showShape}"
    }

    private fun drawShapeLayer(
        canvas: Canvas,
        layer: ShapeLayer,
        bitmapMaxDim: Int = BitmapUtils.MAX_PREVIEW_DIM,
        synchronous: Boolean = false
    ) {
        val safeMaxDim = bitmapMaxDim.coerceAtLeast(32)
        if (!layer.psFilter.isActive() && !layer.emboss.enabled && layer.adjustments.isIdentity() &&
            UniversalLayerEffectRenderer.hasActiveUniversalEffects(layer)
        ) {
            UniversalLayerEffectRenderer.drawWithUniversalEffects(canvas, layer, bitmapMaxDim, synchronous) {
                drawShapeLayerDirect(it, layer)
            }
            return
        }
        if (layer.psFilter.isActive() || layer.emboss.enabled || !layer.adjustments.isIdentity()) {
            val fPad = if (layer.psFilter.isActive()) maxOf(layer.psFilter.param1.finiteOr(0f) * 1.4f, layer.psFilter.param2.finiteOr(0f), 48f) else 0f
            val extPad = if (layer.psFilter.material3d.enabled) layer.psFilter.material3d.extrusionDepth * 0.75f + layer.psFilter.material3d.bevelDepth * 0.35f else 0f
            val pad = maxOf(
                72f,
                layer.shadow.blurRadius.finiteOr(0f) * 2.2f + maxOf(abs(layer.shadow.offsetX.finiteOr(0f)), abs(layer.shadow.offsetY.finiteOr(0f))) +
                    layer.stroke.width.finiteOr(0f) * 2.2f + layer.strokeBlurRadius.finiteOr(0f) * 2.2f + fPad + extPad + 24f
            ).coerceAtMost(360f)
            val totalW = layer.width.finiteOr(100f).coerceAtLeast(32f) + pad * 2f
            val totalH = layer.height.finiteOr(100f).coerceAtLeast(32f) + pad * 2f
            val maxSide = maxOf(totalW, totalH).coerceAtLeast(1f)
            val dispDensity = (activeDisplayDensity.get() ?: 2.5f).coerceIn(2.0f, 3.0f)
            val desiredScale = dispDensity.coerceIn(2.0f, 3.0f)
            val isSync = synchronous || safeMaxDim > BitmapUtils.MAX_PREVIEW_DIM
            val mat3dShapeCfg = layer.psFilter.resolveEffectiveMaterial3D()
            val tierCap = if (isSync) {
                maxOf(safeMaxDim, DeviceTierManager.maxEffectEdgePx)
            } else if (mat3dShapeCfg != null) {
                DeviceTierManager.max3dBakeEdgePx
            } else {
                DeviceTierManager.maxEffectEdgePx
            }
            val capDim = tierCap.coerceAtMost(GpuTextureLimits.maxTextureSize)
            val scale = minOf(desiredScale, capDim.toFloat() / maxSide).coerceAtLeast(0.25f)
            val bw = (totalW * scale).roundToInt().coerceIn(32, capDim)
            val bh = (totalH * scale).roundToInt().coerceIn(32, capDim)

            val baseKey = shapeVisualKey(layer, capDim, (scale * 20f).roundToInt())
            val offBmp = if (!isSync) {
                BitmapUtils.getProcessedLayer(baseKey) ?: BitmapUtils.safeCreateBitmap(bw, bh).also { created ->
                    val offCanvas = Canvas(created)
                    offCanvas.translate(bw / 2f, bh / 2f)
                    offCanvas.scale(scale, scale)
                    drawShapeLayerDirect(offCanvas, layer)
                    BitmapUtils.putProcessedLayer(baseKey, created)
                }
            } else {
                BitmapUtils.safeCreateBitmap(bw, bh).also { created ->
                    val offCanvas = Canvas(created)
                    offCanvas.translate(bw / 2f, bh / 2f)
                    offCanvas.scale(scale, scale)
                    drawShapeLayerDirect(offCanvas, layer)
                }
            }

            var processed = offBmp
            var locallyCreated: Bitmap? = if (isSync) offBmp else null

            if (layer.emboss.enabled) {
                val emb = if (isSync) {
                    EmbossEngine.applyEmboss(processed, layer.emboss)
                } else {
                    EmbossEngine.getOrRequestPreview("emb_shp_${layer.id}", baseKey, processed, layer.emboss, maxCapPx = capDim)
                }
                if (emb !== processed) {
                    locallyCreated?.takeIf { !it.isRecycled }?.recycle()
                    locallyCreated = if (isSync) emb else null
                    processed = emb
                }
            }
            if (layer.psFilter.isActive()) {
                val isPureMat3d = layer.psFilter.material3d.enabled && layer.psFilter.resolvedStack().isEmpty()
                val fil = if (isSync) {
                    PhotoshopFilterEngine.applyFilter(processed, layer.psFilter, capDim)
                } else if (isPureMat3d) {
                    MetalGlass3DEngine.getOrRequestMaterial3DPreview(
                        targetKey = "m3d_shp_${layer.id}",
                        visualContentKey = "${baseKey}_${layer.emboss.hashCode()}",
                        sourceBitmap = processed,
                        backdropSnapshot = null,
                        cfg = layer.psFilter.material3d,
                        tintColor = layer.psFilter.tintColor,
                        tintOpacity = layer.psFilter.tintOpacity
                    )
                } else {
                    PhotoshopFilterEngine.getOrRequestPreview("shp_${layer.id}", "${baseKey}_${layer.emboss.hashCode()}", processed, layer.psFilter, maxCapPx = capDim)
                }
                if (fil !== processed) {
                    val finalBmp = if (layer.psFilter.brushMaskEnabled) {
                        val maskBmp = MaskRenderer.getOrLoadMaskBitmap(layer.psFilter.brushMaskPath)
                        MaskRenderer.compositeFilteredWithBrushMask(
                            original = processed,
                            filtered = fil,
                            maskBitmap = maskBmp,
                            padFracX = pad / totalW,
                            padFracY = pad / totalH
                        )
                    } else fil
                    if (finalBmp !== fil && isSync && !fil.isRecycled) fil.recycle()
                    locallyCreated?.takeIf { !it.isRecycled }?.recycle()
                    locallyCreated = if (isSync || finalBmp !== fil) finalBmp else null
                    processed = finalBmp
                }
            }
            if (!layer.adjustments.isIdentity() && !processed.isRecycled) {
                val adjBmp = if (isSync) {
                    ProAdjustmentEngine.applyAdjustments(processed, layer.adjustments, bitmapMaxDim)
                } else {
                    val adjSrcKey = "${baseKey}_${layer.emboss.hashCode()}_${layer.psFilter.hashCode()}_${processed.width}x${processed.height}_${processed.generationId}"
                    ProAdjustmentEngine.getOrRequestLayerPreview("adj_shp_${layer.id}", adjSrcKey, processed, layer.adjustments, false, emptyList())
                }
                if (adjBmp !== processed) {
                    locallyCreated?.takeIf { !it.isRecycled }?.recycle()
                    locallyCreated = if (isSync) adjBmp else null
                    processed = adjBmp
                }
            }
            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val dst = scratch.rectF.apply { set(-totalW / 2f, -totalH / 2f, totalW / 2f, totalH / 2f) }
            val p = scratch.paint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
            }
            canvas.drawBitmap(processed, null, dst, p)

            if (isSync) {
                locallyCreated?.takeIf { !it.isRecycled }?.recycle()
            }
            return
        }
        drawShapeLayerDirect(canvas, layer)
    }

    private fun drawShapeLayerDirect(canvas: Canvas, layer: ShapeLayer) {
        if (layer.inShapeText.enabled && !layer.inShapeText.showShape) return
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val hw = layer.width.coerceAtLeast(1f) / 2f
        val hh = layer.height.coerceAtLeast(1f) / 2f
        val sxAbs = abs(layer.scaleX).let { if (it.isFinite() && it > 0.01f) it else 1f }
        val syAbs = abs(layer.scaleY).let { if (it.isFinite() && it > 0.01f) it else 1f }
        val rawRad = layer.effectiveCornerRadiusPx()
        val (rxLocal, ryLocal) = if (abs(sxAbs - syAbs) > 0.01f && (layer.shapeType == ShapeType.RECTANGLE || layer.shapeType == ShapeType.ROUNDED_RECT)) {
            val maxLocalRad = minOf(hw, hh).coerceAtLeast(1f)
            val radFrac = if (layer.cornerRadiusPercent != null) {
                (layer.cornerRadiusPercent.coerceIn(0f, 100f) / 100f)
            } else {
                (rawRad / maxLocalRad).coerceIn(0f, 1f)
            }
            val visMinHalf = (minOf(hw * sxAbs, hh * syAbs)).coerceAtLeast(0f)
            val rVis = radFrac * visMinHalf
            (rVis / sxAbs) to (rVis / syAbs)
        } else {
            rawRad to rawRad
        }
        val path = buildShapePath(layer.shapeType, -hw, -hh, hw, hh, rxLocal, ryLocal)

        if (layer.shadow.enabled) {
            val shadowPaint = scratch.shadowPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = layer.shadow.color
                if (layer.shadow.blurRadius > 0.5f) {
                    maskFilter = BlurMaskFilter(layer.shadow.blurRadius.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            canvas.save()
            canvas.translate(layer.shadow.offsetX, layer.shadow.offsetY)
            canvas.drawPath(path, shadowPaint)
            canvas.restore()
        }

        val cfg3d = layer.effectiveLayer3DConfig()
        canvas.save()
        if (cfg3d.enabled) {
            applyLayer3DCamera(canvas, cfg3d)
        }
        if (cfg3d.enabled && cfg3d.depth > 0.5f) {
            val steps = (cfg3d.depth * 1.4f).roundToInt().coerceIn(2, 90)
            val autoColor = layer.fillGradient?.resolvedStops()?.firstOrNull()?.color ?: layer.fillColor
            val depthPaint = scratch.fillPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                if (cfg3d.colorMode == 2 && cfg3d.gradient != null) {
                    shader = buildGradientShader(cfg3d.gradient, -hw, -hh, hw, hh)
                } else {
                    color = computeLayer3DColor(cfg3d, autoColor)
                }
            }
            val obRad = Math.toRadians(cfg3d.obliqueAngle.toDouble())
            val obDx = cos(obRad).toFloat()
            val obDy = sin(obRad).toFloat()
            for (d in steps downTo 1) {
                val t = d.toFloat() / steps.toFloat()
                canvas.save()
                if (cfg3d.isOblique) {
                    val dist = d * 0.72f
                    canvas.translate(obDx * dist, obDy * dist)
                } else {
                    val s = (1f - t * (cfg3d.depth / 100f) * 0.30f).coerceIn(0.62f, 1f)
                    canvas.scale(s, s)
                    canvas.translate(0f, d * 0.32f)
                }
                canvas.drawPath(path, depthPaint)
                canvas.restore()
            }
        }

        val texShader = buildTextureShader(
            layer.texturePath,
            layer.textureScale,
            layer.width,
            layer.height,
            layer.textureMaintainRatio,
            centered = true,
            layerScaleX = layer.scaleX,
            layerScaleY = layer.scaleY
        )
        val fillAlphaFrac = layer.fillOpacity.coerceIn(0f, 1f)
        if (fillAlphaFrac > 0.004f) {
            val fillPaint = scratch.fillPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                when {
                    texShader != null -> {
                        shader = texShader
                        alpha = (fillAlphaFrac * 255f).roundToInt().coerceIn(0, 255)
                    }
                    layer.fillGradient != null -> {
                        shader = buildGradientShader(layer.fillGradient, -hw, -hh, hw, hh)
                        alpha = (fillAlphaFrac * 255f).roundToInt().coerceIn(0, 255)
                    }
                    else -> {
                        color = layer.fillColor
                        val baseA = Color.alpha(layer.fillColor)
                        alpha = (baseA * fillAlphaFrac).roundToInt().coerceIn(0, 255)
                    }
                }
            }
            canvas.drawPath(path, fillPaint)
        }

        if (layer.innerShadow.enabled) {
            val ox = layer.innerShadow.offsetX.finiteOr(0f)
            val oy = layer.innerShadow.offsetY.finiteOr(0f)
            val blurR = layer.innerShadow.blurRadius.finiteOr(0f)
            val margin = maxOf(32f, blurR * 2f + maxOf(abs(ox), abs(oy)))
            val sc = canvas.saveLayer(-hw - margin, -hh - margin, hw + margin, hh + margin, null)
            val fillShadowPaint = scratch.fillPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = layer.innerShadow.color
            }
            canvas.drawPath(path, fillShadowPaint)
            val cutoutPaint = scratch.strokePaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = Color.WHITE
                xfermode = scratch.dstOutXfermode
                if (blurR > 0.5f) {
                    maskFilter = BlurMaskFilter((blurR * 0.7f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            canvas.save()
            canvas.translate(ox, oy)
            canvas.drawPath(path, cutoutPaint)
            canvas.restore()
            val clipMaskPaint = scratch.shadowPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = Color.WHITE
                xfermode = scratch.dstInXfermode
            }
            canvas.drawPath(path, clipMaskPaint)
            canvas.restoreToCount(sc)
        }

        val stAlphaFrac = layer.strokeOpacity.coerceIn(0f, 1f)
        if (layer.stroke.enabled && layer.stroke.width > 0f && stAlphaFrac > 0.004f) {
            val strokePaint = scratch.strokePaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.STROKE
                strokeWidth = layer.stroke.width
                when (layer.strokeCapMode) {
                    1 -> { strokeJoin = Paint.Join.MITER; strokeCap = Paint.Cap.BUTT }
                    2 -> { strokeJoin = Paint.Join.BEVEL; strokeCap = Paint.Cap.SQUARE }
                    else -> { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
                }
                if (layer.strokeGradient != null) {
                    shader = buildGradientShader(layer.strokeGradient, -hw, -hh, hw, hh)
                    alpha = (stAlphaFrac * 255f).roundToInt().coerceIn(0, 255)
                } else {
                    color = layer.stroke.color
                    val baseA = Color.alpha(layer.stroke.color)
                    alpha = (baseA * stAlphaFrac).roundToInt().coerceIn(0, 255)
                }
                if (layer.strokeBlurRadius > 0.5f) {
                    maskFilter = BlurMaskFilter(layer.strokeBlurRadius.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            canvas.drawPath(path, strokePaint)
        }
        canvas.restore()
    }

    fun drawDrawingLayer(canvas: Canvas, layer: DrawingLayer) {
        if (layer.strokes.isEmpty()) return
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        val tight = computeLocalTightBounds(layer)
        val hasShadow = layer.shadow.enabled
        val hasStroke = layer.stroke.enabled && layer.stroke.width > 0f
        if (hasShadow || hasStroke) {
            val pad = maxOf(
                if (hasStroke) layer.stroke.width + 8f else 0f,
                if (hasShadow) layer.shadow.blurRadius * 2.2f + maxOf(abs(layer.shadow.offsetX), abs(layer.shadow.offsetY)) + 8f else 0f,
                16f
            ).coerceAtMost(140f)
            val w = (tight.width() + pad * 2f).roundToInt().coerceIn(32, 1600)
            val h = (tight.height() + pad * 2f).roundToInt().coerceIn(32, 1600)
            val sx = w / (tight.width() + pad * 2f).coerceAtLeast(1f)
            val sy = h / (tight.height() + pad * 2f).coerceAtLeast(1f)
            val strokesBmp = BitmapUtils.safeCreateBitmap(w, h)
            val sc = Canvas(strokesBmp)
            sc.scale(sx, sy)
            sc.translate(-(tight.left - pad), -(tight.top - pad))
            drawDrawingStrokesRaw(sc, layer, hw, hh)
            val sil = strokesBmp.extractAlpha()
            if (hasShadow && !sil.isRecycled) {
                val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                val sp = scratch.shadowPaint.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
                    color = layer.shadow.color
                    if (layer.shadow.blurRadius > 0.5f) {
                        maskFilter = BlurMaskFilter((layer.shadow.blurRadius * minOf(sx, sy)).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                    }
                }
                val dstS = scratch.rectF.apply {
                    set(
                        tight.left - pad + layer.shadow.offsetX,
                        tight.top - pad + layer.shadow.offsetY,
                        tight.right + pad + layer.shadow.offsetX,
                        tight.bottom + pad + layer.shadow.offsetY
                    )
                }
                canvas.drawBitmap(sil, null, dstS, sp)
            }
            if (hasStroke && !sil.isRecycled) {
                val scratch = scratchDraw.get() ?: ScratchDrawObjects()
                val stPx = (layer.stroke.width * minOf(sx, sy)).coerceIn(1f, 96f)
                val stPad = ceil(stPx).toInt().coerceIn(2, 100)
                val contour = buildAlphaContourStrokeBitmap(sil, w, h, stPad, stPx, layer.stroke.color)
                val extraW = stPad / sx
                val extraH = stPad / sy
                val dstC = scratch.rectF.apply {
                    set(tight.left - pad - extraW, tight.top - pad - extraH, tight.right + pad + extraW, tight.bottom + pad + extraH)
                }
                val p = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
                canvas.drawBitmap(contour, null, dstC, p)
                if (!contour.isRecycled) contour.recycle()
            }
            if (!sil.isRecycled) sil.recycle()
            val scratch = scratchDraw.get() ?: ScratchDrawObjects()
            val dstB = scratch.rectF.apply { set(tight.left - pad, tight.top - pad, tight.right + pad, tight.bottom + pad) }
            val pB = scratch.paint.apply { reset(); flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG }
            canvas.drawBitmap(strokesBmp, null, dstB, pB)
            if (!strokesBmp.isRecycled) strokesBmp.recycle()
            return
        }
        val sc = canvas.saveLayer(tight.left, tight.top, tight.right, tight.bottom, null)
        drawDrawingStrokesRaw(canvas, layer, hw, hh)
        canvas.restoreToCount(sc)
    }

    private fun drawDrawingStrokesRaw(canvas: Canvas, layer: DrawingLayer, hw: Float, hh: Float) {
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val paint = scratch.strokePaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        for (stroke in layer.strokes) {
            if (stroke.points.isEmpty()) continue
            paint.strokeWidth = stroke.width
            paint.pathEffect = if (stroke.isDashed && !stroke.isEraser) {
                DashPathEffect(floatArrayOf(stroke.width * 2.2f, stroke.width * 1.6f), 0f)
            } else null

            if (stroke.isEraser) {
                paint.color = Color.TRANSPARENT
                paint.xfermode = scratch.clearXfermode
                paint.maskFilter = null
            } else {
                paint.color = stroke.color
                paint.xfermode = null
                paint.maskFilter = if (stroke.isNeon && stroke.neonRadius > 0.5f) {
                    BlurMaskFilter(stroke.neonRadius.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                } else null
            }

            if (stroke.points.size == 1) {
                val p = stroke.points[0]
                paint.style = Paint.Style.FILL
                canvas.drawCircle(p.x - hw, p.y - hh, stroke.width / 2f, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val pts = if (stroke.smoothness > 0.1f && stroke.points.size > 3) {
                    smoothStrokePoints(stroke.points, stroke.smoothness)
                } else stroke.points
                val path = scratch.path.apply { reset() }
                val first = pts[0]
                path.moveTo(first.x - hw, first.y - hh)
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]
                    val curr = pts[i]
                    val midX = ((prev.x + curr.x) / 2f) - hw
                    val midY = ((prev.y + curr.y) / 2f) - hh
                    path.quadTo(prev.x - hw, prev.y - hh, midX, midY)
                }
                val last = pts.last()
                path.lineTo(last.x - hw, last.y - hh)
                if (stroke.fillInside && !stroke.isEraser) {
                    path.close()
                    val fillP = scratch.fillPaint.apply {
                        reset()
                        flags = Paint.ANTI_ALIAS_FLAG
                        style = Paint.Style.FILL
                        color = stroke.color
                        alpha = (Color.alpha(stroke.color) * 0.45f).roundToInt().coerceIn(24, 255)
                    }
                    canvas.drawPath(path, fillP)
                }
                if (stroke.isNeon && !stroke.isEraser) {
                    val glowP = scratch.shadowPaint.apply {
                        reset()
                        flags = Paint.ANTI_ALIAS_FLAG
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        color = stroke.color
                        strokeWidth = stroke.width * 1.55f
                        maskFilter = BlurMaskFilter(stroke.neonRadius.coerceAtLeast(4f), BlurMaskFilter.Blur.NORMAL)
                    }
                    canvas.drawPath(path, glowP)
                    paint.maskFilter = null
                    paint.color = Color.WHITE
                }
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun smoothStrokePoints(pts: List<StrokePoint>, smoothness: Float): List<StrokePoint> {
        val key = pts.hashCode() * 31 + smoothness.toRawBits()
        smoothedStrokeCache.get(key)?.let { return it }
        val passes = if (smoothness > 0.7f) 2 else 1
        var cur = pts
        val weight = (smoothness * 0.35f).coerceIn(0.05f, 0.4f)
        repeat(passes) {
            val next = ArrayList<StrokePoint>(cur.size)
            next.add(cur.first())
            for (i in 1 until cur.lastIndex) {
                val p0 = cur[i - 1]
                val p1 = cur[i]
                val p2 = cur[i + 1]
                val avgX = (p0.x + p2.x) * 0.5f
                val avgY = (p0.y + p2.y) * 0.5f
                next.add(StrokePoint(p1.x * (1f - weight) + avgX * weight, p1.y * (1f - weight) + avgY * weight))
            }
            next.add(cur.last())
            cur = next
        }
        smoothedStrokeCache.put(key, cur)
        return cur
    }

    private fun drawBezierLayer(canvas: Canvas, layer: BezierLayer) {
        if (layer.nodes.size < 2) return
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        val path = scratch.path.apply { reset() }
        val nodes = layer.nodes
        fun nx(v: Float) = -hw + v * layer.width
        fun ny(v: Float) = -hh + v * layer.height

        path.moveTo(nx(nodes[0].x), ny(nodes[0].y))
        for (i in 1 until nodes.size) {
            val prev = nodes[i - 1]
            val curr = nodes[i]
            path.cubicTo(
                nx(prev.c2x), ny(prev.c2y),
                nx(curr.c1x), ny(curr.c1y),
                nx(curr.x), ny(curr.y)
            )
        }
        if (layer.isClosed && nodes.size >= 3) {
            val last = nodes.last()
            val first = nodes.first()
            path.cubicTo(
                nx(last.c2x), ny(last.c2y),
                nx(first.c1x), ny(first.c1y),
                nx(first.x), ny(first.y)
            )
            path.close()
        }

        if (layer.shadow.enabled && (!layer.inShapeText.enabled || layer.inShapeText.showShape)) {
            val sp = scratch.shadowPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = if (layer.fillEnabled && layer.isClosed) Paint.Style.FILL else Paint.Style.STROKE
                strokeWidth = layer.stroke.width
                color = layer.shadow.color
                if (layer.shadow.blurRadius > 0.5f) {
                    maskFilter = BlurMaskFilter(layer.shadow.blurRadius.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            canvas.save()
            canvas.translate(layer.shadow.offsetX, layer.shadow.offsetY)
            canvas.drawPath(path, sp)
            canvas.restore()
        }

        if (layer.fillEnabled && (!layer.inShapeText.enabled || layer.inShapeText.showShape)) {
            val fp = scratch.fillPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                if (layer.fillGradient != null) {
                    shader = buildGradientShader(layer.fillGradient, -hw, -hh, hw, hh)
                } else {
                    color = layer.fillColor
                }
            }
            canvas.drawPath(path, fp)
        }

        if (layer.stroke.enabled && layer.stroke.width > 0f &&
            (!layer.textOnPathEnabled || layer.pathShowRibbon) &&
            (!layer.inShapeText.enabled || layer.inShapeText.showShape)
        ) {
            val stP = scratch.strokePaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.STROKE
                strokeWidth = layer.stroke.width
                color = layer.stroke.color
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path, stP)
        }

        // Curved editorial ribbon band behind text when pathShowRibbon && pathRibbonWidth > 0
        if (layer.textOnPathEnabled && layer.pathShowRibbon && layer.pathRibbonWidth > 0.5f) {
            val ribP = scratch.strokePaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.STROKE
                strokeWidth = layer.pathRibbonWidth
                color = layer.pathRibbonColor ?: if (layer.fillEnabled) layer.fillColor else layer.stroke.color
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path, ribP)
        }

        // Section 3: Text on Bezier Path (drawTextOnPath for open/ribbon, clipped wrapped text for closed inside-shape)
        if (layer.textOnPathEnabled && layer.pathText.isNotBlank() && nodes.size >= 2) {
            val textPaint = scratch.textPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
                typeface = FontManager.resolveTypeface(layer.pathFontKey, isBold = layer.pathTextBold, isItalic = layer.pathTextItalic)
                textSize = layer.pathTextSize.coerceIn(10f, 320f)
                color = layer.pathTextColor
                letterSpacing = layer.pathLetterSpacing
                textAlign = Paint.Align.CENTER
            }
            if (!layer.isClosed || !layer.pathTextInsideClosed) {
                val textPath = if (layer.pathReverse) {
                    scratch.path2.apply {
                        reset()
                        val revNodes = nodes.asReversed()
                        moveTo(nx(revNodes[0].x), ny(revNodes[0].y))
                        for (i in 1 until revNodes.size) {
                            val prev = revNodes[i - 1]
                            val curr = revNodes[i]
                            cubicTo(
                                nx(prev.c1x), ny(prev.c1y),
                                nx(curr.c2x), ny(curr.c2y),
                                nx(curr.x), ny(curr.y)
                            )
                        }
                        if (layer.isClosed && revNodes.size >= 3) {
                            val last = revNodes.last()
                            val first = revNodes.first()
                            cubicTo(
                                nx(last.c1x), ny(last.c1y),
                                nx(first.c2x), ny(first.c2y),
                                nx(first.x), ny(first.y)
                            )
                        }
                    }
                } else path
                val pm = PathMeasure(textPath, false)
                val pathLen = pm.length
                val resolvedHOffset = (layer.pathHOffset / 100f) * (pathLen * 0.45f)
                if (pathLen > 2f) {
                    canvas.drawTextOnPath(layer.pathText, textPath, resolvedHOffset, layer.pathVOffset, textPaint)
                }
            } else {
                canvas.save()
                canvas.clipPath(path)
                val availW = (layer.width * 0.78f).roundToInt().coerceAtLeast(48)
                val layoutPaint = scratch.textPaint2.apply {
                    set(textPaint)
                    textAlign = Paint.Align.LEFT
                }
                val layout = StaticLayout.Builder.obtain(layer.pathText, 0, layer.pathText.length, layoutPaint, availW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .setIncludePad(true)
                    .build()
                canvas.translate(-availW / 2f + layer.pathHOffset, -layout.height / 2f + layer.pathVOffset)
                layout.draw(canvas)
                canvas.restore()
            }
        }
    }


    private val svgPathCache = LruCache<String, Path>(256)

    fun parseSvgPathCached(svgData: String, evenOdd: Boolean = true): Path {
        val key = "${if (evenOdd) "eo" else "nz"}|${svgData.hashCode()}|${svgData.length}"
        svgPathCache.get(key)?.let { return it }
        val p = runCatching { PathParser.createPathFromPathData(svgData) }.getOrNull() ?: Path()
        p.fillType = if (evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
        svgPathCache.put(key, p)
        return p
    }

    private fun applyClipPanZoomTransform(clipLayer: CanvasLayer): CanvasLayer {
        if (clipLayer.clipPanX == 0f && clipLayer.clipPanY == 0f && abs(clipLayer.clipZoom - 1f) <= 0.005f) {
            return clipLayer
        }
        return clipLayer.withTransform(
            x = clipLayer.x + clipLayer.clipPanX,
            y = clipLayer.y + clipLayer.clipPanY,
            scaleX = clipLayer.scaleX * clipLayer.clipZoom.coerceIn(0.25f, 4f),
            scaleY = clipLayer.scaleY * clipLayer.clipZoom.coerceIn(0.25f, 4f)
        )
    }

    private fun drawUniversalOrDirect(
        canvas: Canvas,
        layer: CanvasLayer,
        bitmapMaxDim: Int,
        synchronous: Boolean,
        drawDirect: (Canvas) -> Unit
    ) {
        if (UniversalLayerEffectRenderer.hasActiveUniversalEffects(layer)) {
            UniversalLayerEffectRenderer.drawWithUniversalEffects(canvas, layer, bitmapMaxDim, synchronous, drawDirect)
        } else {
            drawDirect(canvas)
        }
    }

    private fun drawPresetTextOnPath(
        canvas: Canvas,
        layer: TextLayer,
        rawText: String,
        fillPaint: TextPaint
    ) {
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val hw = layer.width.coerceAtLeast(120f) / 2f
        val hh = layer.height.coerceAtLeast(80f) / 2f
        val amp = (hh * 0.65f * (layer.textPathIntensity / 100f)).coerceAtLeast(12f)
        val path = scratch.path.apply { reset() }
        when (layer.textPathPreset) {
            TextPathPreset.WAVE -> {
                path.moveTo(-hw, 0f)
                path.cubicTo(-hw * 0.33f, -amp, hw * 0.33f, amp, hw, 0f)
            }
            TextPathPreset.ARCH -> {
                path.moveTo(-hw, amp * 0.5f)
                path.quadTo(0f, -amp * 1.4f, hw, amp * 0.5f)
            }
            TextPathPreset.VALLEY -> {
                path.moveTo(-hw, -amp * 0.5f)
                path.quadTo(0f, amp * 1.4f, hw, -amp * 0.5f)
            }
            TextPathPreset.S_CURVE -> {
                path.moveTo(-hw, amp * 0.55f)
                path.cubicTo(-hw * 0.2f, -amp * 1.1f, hw * 0.2f, amp * 1.1f, hw, -amp * 0.55f)
            }
            TextPathPreset.CIRCLE -> {
                val r = minOf(hw, hh).coerceAtLeast(48f) * (0.55f + 0.45f * (layer.textPathIntensity / 100f))
                path.addCircle(0f, 0f, r, Path.Direction.CW)
            }
            TextPathPreset.NONE -> return
        }
        val pm = PathMeasure(path, false)
        val hOff = (layer.textPathOffset / 100f) * pm.length * 0.5f
        val texShader = buildTextureShader(layer.texturePath, layer.textureScale, layer.width, layer.height, layer.textureMaintainRatio)
        if (texShader != null) fillPaint.shader = texShader else layer.gradient?.let {
            fillPaint.shader = buildGradientShader(it, -hw, -hh, hw, hh)
        }
        fillPaint.textAlign = Paint.Align.CENTER
        if (layer.shadow.enabled) {
            fillPaint.setShadowLayer(layer.shadow.blurRadius.coerceAtLeast(0.5f), layer.shadow.offsetX, layer.shadow.offsetY, layer.shadow.color)
        }
        val singleLine = rawText.replace('\n', ' ')
        if (layer.stroke.enabled && layer.stroke.width > 0f) {
            val stP = scratch.textPaint3.apply {
                set(fillPaint)
                shader = null
                clearShadowLayer()
                style = Paint.Style.STROKE
                strokeWidth = layer.stroke.width * 2f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = layer.stroke.color
            }
            canvas.drawTextOnPath(singleLine, path, hOff, 0f, stP)
        }
        canvas.drawTextOnPath(singleLine, path, hOff, 0f, fillPaint)
    }

    fun autoFitFontSizeForTextLayer(layer: TextLayer): Float {
        if (layer.text.isBlank()) return layer.fontSize
        val boxH = layer.height.coerceAtLeast(40f)
        var lo = 12f
        var hi = minOf(400f, boxH * 0.9f).coerceAtLeast(16f)
        var best = layer.fontSize.coerceIn(lo, hi)
        repeat(10) {
            val mid = (lo + hi) * 0.5f
            val h = measureTextLayerHeight(layer.copy(fontSize = mid))
            if (h <= boxH * 0.94f) {
                best = mid
                lo = mid
            } else {
                hi = mid
            }
        }
        return best
    }

    fun drawVectorLayer(canvas: Canvas, layer: VectorLayer) {
        if (layer.paths.isEmpty()) return
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val hw = layer.width.coerceAtLeast(1f) / 2f
        val hh = layer.height.coerceAtLeast(1f) / 2f
        val srcW = layer.sourceWidth.coerceAtLeast(1f)
        val srcH = layer.sourceHeight.coerceAtLeast(1f)
        val sx = layer.width.coerceAtLeast(1f) / srcW
        val sy = layer.height.coerceAtLeast(1f) / srcH

        canvas.save()
        canvas.translate(-hw, -hh)
        canvas.scale(sx, sy)

        val fillPaint = scratch.fillPaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG
            style = Paint.Style.FILL
        }
        val strokePaint = scratch.strokePaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val sp = if (layer.shadow.enabled) {
            scratch.shadowPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = layer.shadow.color
                if (layer.shadow.blurRadius > 0.5f) {
                    maskFilter = BlurMaskFilter((layer.shadow.blurRadius / maxOf(sx, sy)).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
            }
        } else null

        for (item in layer.paths) {
            if (item.svgPathData.isBlank()) continue
            val p = parseSvgPathCached(item.svgPathData, item.useEvenOdd)
            if (sp != null) {
                canvas.save()
                canvas.translate(layer.shadow.offsetX / sx, layer.shadow.offsetY / sy)
                canvas.drawPath(p, sp)
                canvas.restore()
            }
            fillPaint.color = layer.fillColorOverride ?: item.fillColor
            canvas.drawPath(p, fillPaint)
            if (item.strokeColor != null && item.strokeWidth > 0f) {
                strokePaint.color = item.strokeColor
                strokePaint.strokeWidth = item.strokeWidth
                canvas.drawPath(p, strokePaint)
            }
            if (layer.stroke.enabled && layer.stroke.width > 0f) {
                strokePaint.color = layer.stroke.color
                strokePaint.strokeWidth = layer.stroke.width / ((sx + sy) * 0.5f).coerceAtLeast(0.05f)
                canvas.drawPath(p, strokePaint)
            }
        }
        canvas.restore()
    }

    private fun drawArrowLayer(canvas: Canvas, layer: ArrowLayer) {
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val hw = layer.width / 2f
        val hh = layer.height / 2f
        val shaftHalf = (layer.shaftThickness / 2f).coerceIn(2f, maxOf(2f, hh * 0.7f))
        val headSize = layer.headSize.coerceIn(16f, maxOf(16f, hw * 0.9f))
        val headHalfH = (headSize * 0.72f).coerceAtMost(hh)

        val leftX = -hw
        val rightX = hw
        val headBaseX = if (layer.headStyle == ArrowHeadStyle.NONE) rightX else (rightX - headSize).coerceAtLeast(leftX + 12f)
        val tailEndX = when (layer.tailStyle) {
            ArrowTailStyle.NONE -> leftX
            ArrowTailStyle.REVERSE_ARROW -> (leftX + headSize * 0.85f).coerceAtMost(headBaseX - 8f)
            ArrowTailStyle.FEATHER -> (leftX + headSize * 0.7f).coerceAtMost(headBaseX - 8f)
            ArrowTailStyle.CIRCLE -> (leftX + shaftHalf * 2.2f).coerceAtMost(headBaseX - 8f)
            ArrowTailStyle.DIAMOND -> (leftX + headSize * 0.65f).coerceAtMost(headBaseX - 8f)
        }

        val arrowPath = scratch.path.apply { reset() }
        val openHeadPath = scratch.path2.apply { reset() }

        // Build closed shaft + head/tail silhouette
        if (layer.headStyle == ArrowHeadStyle.OPEN) {
            // Open chevron head + straight shaft
            arrowPath.addRect(tailEndX, -shaftHalf, rightX - layer.shaftThickness * 0.35f, shaftHalf, Path.Direction.CW)
            openHeadPath.moveTo(headBaseX, -headHalfH)
            openHeadPath.lineTo(rightX, 0f)
            openHeadPath.lineTo(headBaseX, headHalfH)
        } else {
            arrowPath.moveTo(tailEndX, -shaftHalf)
            arrowPath.lineTo(headBaseX, -shaftHalf)
            when (layer.headStyle) {
                ArrowHeadStyle.TRIANGLE -> {
                    arrowPath.lineTo(headBaseX, -headHalfH)
                    arrowPath.lineTo(rightX, 0f)
                    arrowPath.lineTo(headBaseX, headHalfH)
                    arrowPath.lineTo(headBaseX, shaftHalf)
                }
                ArrowHeadStyle.STEALTH -> {
                    val notchX = headBaseX + headSize * 0.25f
                    arrowPath.lineTo(headBaseX - headSize * 0.1f, -headHalfH)
                    arrowPath.lineTo(rightX, 0f)
                    arrowPath.lineTo(headBaseX - headSize * 0.1f, headHalfH)
                    arrowPath.lineTo(notchX, shaftHalf)
                }
                ArrowHeadStyle.DIAMOND -> {
                    val midX = (headBaseX + rightX) / 2f
                    arrowPath.lineTo(midX, -headHalfH * 0.8f)
                    arrowPath.lineTo(rightX, 0f)
                    arrowPath.lineTo(midX, headHalfH * 0.8f)
                    arrowPath.lineTo(headBaseX, shaftHalf)
                }
                ArrowHeadStyle.CIRCLE -> {
                    arrowPath.lineTo(headBaseX, shaftHalf)
                }
                ArrowHeadStyle.NONE, ArrowHeadStyle.OPEN -> {
                    arrowPath.lineTo(rightX, -shaftHalf)
                    arrowPath.lineTo(rightX, shaftHalf)
                }
            }
            arrowPath.lineTo(tailEndX, shaftHalf)
            when (layer.tailStyle) {
                ArrowTailStyle.NONE, ArrowTailStyle.CIRCLE -> arrowPath.close()
                ArrowTailStyle.FEATHER -> {
                    arrowPath.lineTo(leftX, headHalfH * 0.72f)
                    arrowPath.lineTo(leftX + (tailEndX - leftX) * 0.38f, 0f)
                    arrowPath.lineTo(leftX, -headHalfH * 0.72f)
                    arrowPath.close()
                }
                ArrowTailStyle.DIAMOND -> {
                    val midX = (leftX + tailEndX) / 2f
                    arrowPath.lineTo(midX, headHalfH * 0.65f)
                    arrowPath.lineTo(leftX, 0f)
                    arrowPath.lineTo(midX, -headHalfH * 0.65f)
                    arrowPath.close()
                }
                ArrowTailStyle.REVERSE_ARROW -> {
                    arrowPath.lineTo(tailEndX, headHalfH * 0.9f)
                    arrowPath.lineTo(leftX, 0f)
                    arrowPath.lineTo(tailEndX, -headHalfH * 0.9f)
                    arrowPath.close()
                }
            }
            if (layer.headStyle == ArrowHeadStyle.CIRCLE) {
                arrowPath.addCircle(rightX - headSize * 0.45f, 0f, headSize * 0.45f, Path.Direction.CW)
            }
            if (layer.tailStyle == ArrowTailStyle.CIRCLE) {
                arrowPath.addCircle(leftX + shaftHalf * 1.4f, 0f, shaftHalf * 1.4f, Path.Direction.CW)
            }
        }

        if (layer.shadow.enabled) {
            val sp = scratch.shadowPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                color = layer.shadow.color
                if (layer.shadow.blurRadius > 0.5f) {
                    maskFilter = BlurMaskFilter(layer.shadow.blurRadius.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            canvas.save()
            canvas.translate(layer.shadow.offsetX, layer.shadow.offsetY)
            canvas.drawPath(arrowPath, sp)
            canvas.restore()
        }

        val fillPaint = scratch.fillPaint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG
            style = Paint.Style.FILL
            if (layer.fillGradient != null) {
                shader = buildGradientShader(layer.fillGradient, -hw, -hh, hw, hh)
            } else {
                color = layer.fillColor
            }
        }
        canvas.drawPath(arrowPath, fillPaint)

        if (layer.headStyle == ArrowHeadStyle.OPEN) {
            val openP = scratch.strokePaint.apply {
                set(fillPaint)
                style = Paint.Style.STROKE
                strokeWidth = layer.shaftThickness.coerceAtLeast(4f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(openHeadPath, openP)
        }

        if (layer.stroke.enabled && layer.stroke.width > 0f) {
            val strokeP = scratch.strokePaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.STROKE
                color = layer.stroke.color
                strokeWidth = layer.stroke.width
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawPath(arrowPath, strokeP)
        }
    }


    private fun drawOverlayEffects(
        canvas: Canvas,
        effects: GlobalEffects,
        w: Float,
        h: Float
    ) {
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val adj = effects.proAdjustments
        val vigEnabled = effects.vignetteEnabled || adj.vignette != 0f
        if (vigEnabled) {
            val intensity = if (effects.vignetteEnabled) effects.vignetteIntensity else (abs(adj.vignette) / 100f)
            if (intensity > 0.002f) {
                val radMult = if (effects.vignetteEnabled) effects.vignetteRadius else (adj.vignetteMidpoint / 100f).coerceIn(0.3f, 1.1f)
                val featherFrac = if (effects.vignetteEnabled) (effects.vignetteFeather / 100f).coerceIn(0f, 1f) else (adj.vignetteFeather / 100f).coerceIn(0f, 1f)
                val featherStop = (0.78f - featherFrac * 0.52f).coerceIn(0.08f, 0.90f)
                val radius = (maxOf(w, h) * radMult).coerceAtLeast(20f)
                val edgeAlpha = (intensity.coerceIn(0f, 1f) * 235f).roundToInt().coerceIn(0, 255)
                val edgeColor = if (adj.vignette > 0f && !effects.vignetteEnabled) {
                    Color.argb(edgeAlpha, 255, 255, 255)
                } else {
                    Color.argb(edgeAlpha, 0, 0, 0)
                }
                val paint = scratch.fillPaint.apply {
                    reset()
                    flags = Paint.ANTI_ALIAS_FLAG
                    style = Paint.Style.FILL
                    shader = RadialGradient(
                        w / 2f, h / 2f, radius,
                        intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edgeColor),
                        floatArrayOf(0f, featherStop, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w, h, paint)
            }
        }

        val noiseOn = effects.noiseEnabled || adj.grain > 0f
        if (noiseOn) {
            val intensity = if (effects.noiseEnabled) effects.noiseIntensity else (adj.grain / 100f)
            if (intensity > 0.002f) {
                val normUnit = (maxOf(w, h) / 1080f).coerceIn(0.5f, 2.5f)
                val noiseScale = ((0.6f + (effects.noiseSize / 100f) * 2.2f) * normUnit).coerceIn(0.4f, 6f)
                scratch.matrix.reset()
                scratch.matrix.setScale(noiseScale, noiseScale)
                noiseShader.setLocalMatrix(scratch.matrix)
                val paint = scratch.paint2.apply {
                    reset()
                    alpha = (intensity.coerceIn(0f, 1f) * 190f).roundToInt().coerceIn(0, 255)
                    shader = noiseShader
                }
                canvas.drawRect(0f, 0f, w, h, paint)
            }
        }

        if (effects.stripesEnabled && effects.stripesIntensity > 0.002f) {
            val normUnit = (maxOf(w, h) / 1080f).coerceIn(0.5f, 2.5f)
            val spacing = (effects.stripesSpacing.coerceIn(4f, 64f) * normUnit).coerceAtLeast(3f)
            val stripeCol = Color.argb((effects.stripesIntensity.coerceIn(0f, 1f) * 150f).roundToInt().coerceIn(0, 255), 255, 255, 255)
            val stripeShader = LinearGradient(
                0f, 0f, 0f, spacing,
                intArrayOf(stripeCol, stripeCol, Color.TRANSPARENT, Color.TRANSPARENT),
                floatArrayOf(0f, 0.28f, 0.2801f, 1f),
                Shader.TileMode.REPEAT
            )
            scratch.matrix.reset()
            scratch.matrix.setRotate(effects.stripesAngle, w / 2f, h / 2f)
            stripeShader.setLocalMatrix(scratch.matrix)
            val paint = scratch.fillPaint.apply {
                reset()
                flags = Paint.ANTI_ALIAS_FLAG
                style = Paint.Style.FILL
                shader = stripeShader
            }
            canvas.drawRect(0f, 0f, w, h, paint)
        }
    }


    fun buildShapePath(
        shapeType: ShapeType,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadius: Float = 32f,
        cornerRadiusY: Float = cornerRadius
    ): Path {
        val key = "${shapeType.ordinal}|${(left * 10f).roundToInt()}|${(top * 10f).roundToInt()}|${(right * 10f).roundToInt()}|${(bottom * 10f).roundToInt()}|${(cornerRadius * 10f).roundToInt()}|${(cornerRadiusY * 10f).roundToInt()}"
        shapePathCache.get(key)?.let { return it }
        val path = Path()
        val scratch = scratchDraw.get() ?: ScratchDrawObjects()
        val tmpRect = scratch.shapeRectF
        val w = (right - left).coerceAtLeast(0f)
        val h = (bottom - top).coerceAtLeast(0f)
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f

        when (shapeType) {
            ShapeType.RECTANGLE -> {
                if (cornerRadius > 0.5f || cornerRadiusY > 0.5f) {
                    val rx = (if (cornerRadius.isFinite()) cornerRadius else 0f).coerceIn(0f, (w / 2f).coerceAtLeast(0f))
                    val ry = (if (cornerRadiusY.isFinite()) cornerRadiusY else 0f).coerceIn(0f, (h / 2f).coerceAtLeast(0f))
                    tmpRect.set(left, top, right, bottom)
                    path.addRoundRect(tmpRect, rx, ry, Path.Direction.CW)
                } else {
                    path.addRect(left, top, right, bottom, Path.Direction.CW)
                }
            }
            ShapeType.ROUNDED_RECT -> {
                val rx = (if (cornerRadius.isFinite()) cornerRadius else 0f).coerceIn(0f, (w / 2f).coerceAtLeast(0f))
                val ry = (if (cornerRadiusY.isFinite()) cornerRadiusY else 0f).coerceIn(0f, (h / 2f).coerceAtLeast(0f))
                tmpRect.set(left, top, right, bottom)
                path.addRoundRect(tmpRect, rx, ry, Path.Direction.CW)
            }
            ShapeType.CIRCLE -> {
                tmpRect.set(left, top, right, bottom)
                path.addOval(tmpRect, Path.Direction.CW)
            }
            ShapeType.TRIANGLE -> {
                path.moveTo(cx, top)
                path.lineTo(right, bottom)
                path.lineTo(left, bottom)
                path.close()
            }
            ShapeType.STAR -> {
                val outerR = minOf(w, h) / 2f
                val innerR = outerR * 0.42f
                for (i in 0 until 10) {
                    val angle = Math.toRadians(-90.0 + i * 36.0)
                    val r = if (i % 2 == 0) outerR else innerR
                    val px = cx + (cos(angle) * r).toFloat()
                    val py = cy + (sin(angle) * r).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.HEART -> {
                path.moveTo(cx, bottom - h * 0.12f)
                path.cubicTo(
                    left - w * 0.08f, cy + h * 0.15f,
                    left + w * 0.04f, top + h * 0.02f,
                    cx, top + h * 0.28f
                )
                path.cubicTo(
                    right - w * 0.04f, top + h * 0.02f,
                    right + w * 0.08f, cy + h * 0.15f,
                    cx, bottom - h * 0.12f
                )
                path.close()
            }
            ShapeType.SEMI_CIRCLE -> {
                tmpRect.set(left, top, right, top + h * 2f)
                path.addArc(tmpRect, 180f, 180f)
                path.close()
            }
            ShapeType.QUARTER_CIRCLE -> {
                path.moveTo(left, bottom)
                path.lineTo(left, top)
                tmpRect.set(left - w, top, right, bottom + h)
                path.arcTo(tmpRect, -90f, 90f, false)
                path.close()
            }
            ShapeType.RIGHT_TRIANGLE -> {
                path.moveTo(left, top)
                path.lineTo(right, bottom)
                path.lineTo(left, bottom)
                path.close()
            }
            ShapeType.DIAMOND -> {
                path.moveTo(cx, top)
                path.lineTo(right, cy)
                path.lineTo(cx, bottom)
                path.lineTo(left, cy)
                path.close()
            }
            ShapeType.PENTAGON, ShapeType.HEXAGON, ShapeType.OCTAGON -> {
                val sides = when (shapeType) {
                    ShapeType.PENTAGON -> 5
                    ShapeType.HEXAGON -> 6
                    else -> 8
                }
                val rx = w / 2f
                val ry = h / 2f
                val startDeg = if (sides == 8) -67.5 else -90.0
                for (i in 0 until sides) {
                    val ang = Math.toRadians(startDeg + i * (360.0 / sides))
                    val px = cx + (cos(ang) * rx).toFloat()
                    val py = cy + (sin(ang) * ry).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.TRAPEZOID -> {
                path.moveTo(left + w * 0.2f, top)
                path.lineTo(right - w * 0.2f, top)
                path.lineTo(right, bottom)
                path.lineTo(left, bottom)
                path.close()
            }
            ShapeType.PARALLELOGRAM -> {
                path.moveTo(left + w * 0.22f, top)
                path.lineTo(right, top)
                path.lineTo(right - w * 0.22f, bottom)
                path.lineTo(left, bottom)
                path.close()
            }
            ShapeType.STAR_6, ShapeType.STARBURST -> {
                val pts = if (shapeType == ShapeType.STAR_6) 6 else 12
                val outerRx = w / 2f
                val outerRy = h / 2f
                val innerRatio = if (shapeType == ShapeType.STAR_6) 0.52f else 0.72f
                for (i in 0 until pts * 2) {
                    val ang = Math.toRadians(-90.0 + i * (180.0 / pts))
                    val r = if (i % 2 == 0) 1f else innerRatio
                    val px = cx + (cos(ang) * outerRx * r).toFloat()
                    val py = cy + (sin(ang) * outerRy * r).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.CROSS -> {
                val tW = w * 0.34f
                val tH = h * 0.34f
                val x1 = cx - tW / 2f; val x2 = cx + tW / 2f
                val y1 = cy - tH / 2f; val y2 = cy + tH / 2f
                path.moveTo(x1, top); path.lineTo(x2, top); path.lineTo(x2, y1)
                path.lineTo(right, y1); path.lineTo(right, y2); path.lineTo(x2, y2)
                path.lineTo(x2, bottom); path.lineTo(x1, bottom); path.lineTo(x1, y2)
                path.lineTo(left, y2); path.lineTo(left, y1); path.lineTo(x1, y1)
                path.close()
            }
            ShapeType.ARROW -> {
                val shaftTop = cy - h * 0.18f
                val shaftBottom = cy + h * 0.18f
                val headStart = left + w * 0.56f
                path.moveTo(left, shaftTop)
                path.lineTo(headStart, shaftTop)
                path.lineTo(headStart, top)
                path.lineTo(right, cy)
                path.lineTo(headStart, bottom)
                path.lineTo(headStart, shaftBottom)
                path.lineTo(left, shaftBottom)
                path.close()
            }
            ShapeType.DOUBLE_ARROW -> {
                val shaftTop = cy - h * 0.18f
                val shaftBottom = cy + h * 0.18f
                val lHead = left + w * 0.28f
                val rHead = right - w * 0.28f
                path.moveTo(left, cy)
                path.lineTo(lHead, top); path.lineTo(lHead, shaftTop)
                path.lineTo(rHead, shaftTop); path.lineTo(rHead, top)
                path.lineTo(right, cy)
                path.lineTo(rHead, bottom); path.lineTo(rHead, shaftBottom)
                path.lineTo(lHead, shaftBottom); path.lineTo(lHead, bottom)
                path.close()
            }
            ShapeType.SPEECH_BUBBLE -> {
                val bodyBottom = bottom - h * 0.22f
                val r = minOf(w, bodyBottom - top) * 0.22f
                tmpRect.set(left, top, right, bodyBottom)
                path.addRoundRect(tmpRect, r, r, Path.Direction.CW)
                path.moveTo(left + w * 0.22f, bodyBottom - 2f)
                path.lineTo(left + w * 0.14f, bottom)
                path.lineTo(left + w * 0.40f, bodyBottom - 2f)
                path.close()
            }
            ShapeType.CRESCENT -> {
                val outer = scratch.path.apply { reset(); tmpRect.set(left, top, right, bottom); addOval(tmpRect, Path.Direction.CW) }
                val cut = scratch.path2.apply { reset(); tmpRect.set(left + w * 0.28f, top - h * 0.06f, right + w * 0.22f, bottom - h * 0.06f); addOval(tmpRect, Path.Direction.CW) }
                path.op(outer, cut, Path.Op.DIFFERENCE)
            }
            ShapeType.ARCH -> {
                val archH = minOf(h * 0.5f, w * 0.5f)
                path.moveTo(left, bottom)
                path.lineTo(left, top + archH)
                tmpRect.set(left, top, right, top + archH * 2f)
                path.arcTo(tmpRect, 180f, 180f, false)
                path.lineTo(right, bottom)
                path.close()
            }
            ShapeType.SHIELD -> {
                path.moveTo(cx, top)
                path.lineTo(right, top + h * 0.18f)
                path.lineTo(right, top + h * 0.52f)
                path.cubicTo(right, bottom - h * 0.16f, cx + w * 0.18f, bottom - h * 0.06f, cx, bottom)
                path.cubicTo(cx - w * 0.18f, bottom - h * 0.06f, left, bottom - h * 0.16f, left, top + h * 0.52f)
                path.lineTo(left, top + h * 0.18f)
                path.close()
            }
        }
        shapePathCache.put(key, path)
        return path
    }

    fun buildGradientShader(
        config: GradientConfig,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Shader {
        val rawStops = config.resolvedStops()
        val stops = when {
            rawStops.isEmpty() -> listOf(
                GradientStop(0f, 0xFF000000.toInt()),
                GradientStop(1f, 0xFFFFFFFF.toInt())
            )
            rawStops.size == 1 -> listOf(
                rawStops[0].copy(position = 0f),
                rawStops[0].copy(position = 1f)
            )
            else -> rawStops
        }
        val colors = IntArray(stops.size) { stops[it].color }
        val positions = FloatArray(stops.size) {
            val p = stops[it].position
            if (p.isFinite()) p.coerceIn(0f, 1f) else (it.toFloat() / (stops.size - 1).coerceAtLeast(1))
        }
        val bw = (right - left).coerceAtLeast(1f)
        val bh = (bottom - top).coerceAtLeast(1f)
        val hasExplicitCoords = config.startX != null && config.startY != null && config.endX != null && config.endY != null

        return when (config.type) {
            GradientType.RADIAL -> {
                if (hasExplicitCoords) {
                    val sx = left + (config.startX ?: 0.5f) * bw
                    val sy = top + (config.startY ?: 0.5f) * bh
                    val ex = left + (config.endX ?: 1f) * bw
                    val ey = top + (config.endY ?: 0.5f) * bh
                    val rawR = hypot(ex - sx, ey - sy)
                    val r = if (rawR.isFinite() && rawR >= 2f) rawR else maxOf(bw, bh) * 0.68f
                    RadialGradient(sx, sy, r.coerceAtLeast(1f), colors, positions, Shader.TileMode.CLAMP)
                } else {
                    val cx = (left + right) / 2f
                    val cy = (top + bottom) / 2f
                    val r = (maxOf(bw, bh) * 0.68f).let { if (it.isFinite()) it else 10f }.coerceAtLeast(1f)
                    RadialGradient(cx, cy, r, colors, positions, Shader.TileMode.CLAMP)
                }
            }
            GradientType.LINEAR, GradientType.REFLECTED -> {
                val tileMode = if (config.type == GradientType.REFLECTED) Shader.TileMode.MIRROR else Shader.TileMode.CLAMP
                var sx: Float
                var sy: Float
                var ex: Float
                var ey: Float
                if (hasExplicitCoords) {
                    sx = left + (config.startX ?: 0f) * bw
                    sy = top + (config.startY ?: 0f) * bh
                    ex = left + (config.endX ?: 1f) * bw
                    ey = top + (config.endY ?: 1f) * bh
                    if (config.type == GradientType.REFLECTED) {
                        ex = sx + (ex - sx) * 0.5f
                        ey = sy + (ey - sy) * 0.5f
                    }
                } else {
                    val cx = (left + right) / 2f
                    val cy = (top + bottom) / 2f
                    val rad = Math.toRadians(config.angleDegrees.toDouble())
                    val mult = if (config.type == GradientType.REFLECTED) 0.25f else 0.5f
                    val dx = cos(rad).toFloat() * (bw * mult)
                    val dy = sin(rad).toFloat() * (bh * mult)
                    sx = cx - dx
                    sy = cy - dy
                    ex = cx + dx
                    ey = cy + dy
                }
                if (abs(ex - sx) < 0.5f && abs(ey - sy) < 0.5f) {
                    ey = sy + 1f
                }
                LinearGradient(sx, sy, ex, ey, colors, positions, tileMode)
            }
        }
    }


    fun buildQuickColorMatrix(e: ProAdjustments): ColorMatrix = GpuAdjustShaderEngine.buildColorMatrix(e)
}
