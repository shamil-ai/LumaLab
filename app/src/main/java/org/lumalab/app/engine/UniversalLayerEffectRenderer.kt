package org.lumalab.app.engine

import android.content.ComponentCallbacks2
import android.graphics.*
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lumalab.app.model.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Unified Universal Effects Renderer for ALL non-text visual layers (VectorLayer, DrawingLayer,
 * BezierLayer, ArrowLayer, ShapeLayer).
 * - Fast path: if no raster-only effect is active, native crisp vector rendering runs directly.
 * - Effect path: renders base layer into a visual-only cached bitmap (keyed purely by structural
 *   integer hash, NEVER by x/y/scale/rotation) with bounded LRU cache + Stale-While-Revalidate.
 */
object UniversalLayerEffectRenderer {

    private data class EffectCacheKey(
        val layerIdHash: Int,
        val bw: Int,
        val bh: Int,
        val visualHash: Int
    )

    private val maxCacheKb: Int by lazy {
        val maxMemKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(16 * 1024)
        minOf(maxMemKb / 8, 64 * 1024).coerceAtLeast(8 * 1024)
    }

    private val effectCache: LruCache<EffectCacheKey, Bitmap> by lazy {
        object : LruCache<EffectCacheKey, Bitmap>(maxCacheKb) {
            override fun sizeOf(key: EffectCacheKey, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    private class ScratchRenderObjs {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dst = RectF()
    }

    private val scratchObjs = ThreadLocal.withInitial(::ScratchRenderObjs)
    private val staleByLayerId = ConcurrentHashMap<String, Bitmap>()
    private val pendingKeys = ConcurrentHashMap<EffectCacheKey, Boolean>()
    private val jobsByLayerId = ConcurrentHashMap<String, Job>()
    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun onTrimMemory(level: Int = ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            effectCache.evictAll()
            staleByLayerId.clear()
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            effectCache.trimToSize(effectCache.maxSize() / 3)
        }
    }

    fun hasActiveUniversalEffects(layer: CanvasLayer): Boolean {
        return when (layer) {
            is VectorLayer -> hasAny(
                layer.psFilter, layer.adjustments, layer.eraseColorEnabled, layer.eraseColorRules,
                layer.eraserStrokes, layer.emboss, layer.layer3d, layer.texturePath,
                layer.colorOverlay, layer.colorOverlayGradient, layer.innerShadow, layer.cropRect
            )
            is DrawingLayer -> hasAny(
                layer.psFilter, layer.adjustments, layer.eraseColorEnabled, layer.eraseColorRules,
                layer.eraserStrokes, layer.emboss, layer.layer3d, layer.texturePath,
                layer.colorOverlay, layer.colorOverlayGradient, layer.innerShadow, layer.cropRect
            )
            is BezierLayer -> hasAny(
                layer.psFilter, layer.adjustments, layer.eraseColorEnabled, layer.eraseColorRules,
                layer.eraserStrokes, layer.emboss, layer.layer3d, layer.texturePath,
                layer.colorOverlay, layer.colorOverlayGradient, layer.innerShadow, layer.cropRect
            )
            is ArrowLayer -> hasAny(
                layer.psFilter, layer.adjustments, layer.eraseColorEnabled, layer.eraseColorRules,
                layer.eraserStrokes, layer.emboss, layer.layer3d, layer.texturePath,
                layer.colorOverlay, layer.colorOverlayGradient, layer.innerShadow, layer.cropRect
            )
            is ShapeLayer -> (layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()) ||
                layer.eraserStrokes.isNotEmpty() ||
                layer.colorOverlay != null || layer.colorOverlayGradient != null ||
                !isIdentityCrop(layer.cropRect)
            else -> false
        }
    }

    private fun isIdentityCrop(c: NormalizedRect): Boolean =
        c.left <= 0.005f && c.top <= 0.005f && c.right >= 0.995f && c.bottom >= 0.995f

    private fun hasAny(
        psFilter: PhotoshopFilterConfig,
        adjustments: ProAdjustments,
        eraseColorEnabled: Boolean,
        eraseColorRules: List<EraseColorRule>,
        eraserStrokes: List<DrawStroke>,
        emboss: EmbossConfig,
        layer3d: Layer3DConfig,
        texturePath: String?,
        colorOverlay: Int?,
        colorOverlayGradient: GradientConfig?,
        innerShadow: ShadowConfig,
        cropRect: NormalizedRect
    ): Boolean {
        return psFilter.isActive() ||
            !adjustments.isIdentity() ||
            (eraseColorEnabled && eraseColorRules.isNotEmpty()) ||
            eraserStrokes.isNotEmpty() ||
            emboss.enabled ||
            layer3d.enabled ||
            !texturePath.isNullOrBlank() ||
            colorOverlay != null ||
            colorOverlayGradient != null ||
            innerShadow.enabled ||
            !isIdentityCrop(cropRect)
    }

    fun drawWithUniversalEffects(
        canvas: Canvas,
        layer: CanvasLayer,
        bitmapMaxDim: Int,
        synchronous: Boolean,
        drawBaseLocal: (Canvas) -> Unit
    ) {
        val w = layer.width.coerceAtLeast(8f)
        val h = layer.height.coerceAtLeast(8f)
        val hw = w / 2f
        val hh = h / 2f

        val cap = if (synchronous) bitmapMaxDim.coerceIn(128, 4096) else minOf(bitmapMaxDim, 1024).coerceIn(128, 1024)
        val scale = minOf(1f, cap.toFloat() / maxOf(w, h))
        val bw = (w * scale).roundToInt().coerceIn(32, cap)
        val bh = (h * scale).roundToInt().coerceIn(32, cap)

        val key = buildVisualCacheKey(layer, bw, bh)
        val scratch = scratchObjs.get() ?: ScratchRenderObjs()
        val dst = scratch.dst.apply { set(-hw, -hh, hw, hh) }
        val paint = scratch.paint.apply {
            reset()
            flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        }

        if (synchronous) {
            val built = buildEffectBitmap(layer, bw, bh, drawBaseLocal)
            if (built != null && !built.isRecycled) {
                canvas.drawBitmap(built, null, dst, paint)
                built.recycle()
            } else {
                drawBaseLocal(canvas)
            }
            return
        }

        val cached = effectCache.get(key)
        if (cached != null && !cached.isRecycled) {
            staleByLayerId[layer.id] = cached
            canvas.drawBitmap(cached, null, dst, paint)
            return
        }

        val stale = staleByLayerId[layer.id]?.takeIf { !it.isRecycled }
        if (stale != null) {
            canvas.drawBitmap(stale, null, dst, paint)
        } else {
            drawBaseLocal(canvas)
        }

        if (pendingKeys.putIfAbsent(key, true) == null) {
            jobsByLayerId[layer.id]?.cancel()
            jobsByLayerId[layer.id] = workerScope.launch {
                try {
                    val built = buildEffectBitmap(layer, bw, bh, drawBaseLocal)
                    if (built != null && !built.isRecycled) {
                        staleByLayerId[layer.id] = built
                        effectCache.put(key, built)
                        BitmapUtils.notifyAsyncUpdate()
                    }
                } finally {
                    pendingKeys.remove(key)
                }
            }
        }
    }

    private fun mixHash(h: Int, v: Int): Int = h * 31 + v

    private fun buildVisualCacheKey(layer: CanvasLayer, bw: Int, bh: Int): EffectCacheKey {
        var vh = 17
        when (layer) {
            is VectorLayer -> {
                vh = mixHash(vh, layer.paths.hashCode())
                vh = mixHash(vh, layer.fillColorOverride ?: 0)
                vh = mixHash(vh, layer.psFilter.hashCode())
                vh = mixHash(vh, layer.adjustments.hashCode())
                vh = mixHash(vh, if (layer.eraseColorEnabled) 1 else 0)
                vh = mixHash(vh, layer.eraseColorRules.hashCode())
                vh = mixHash(vh, layer.eraserStrokes.hashCode())
                vh = mixHash(vh, layer.emboss.hashCode())
                vh = mixHash(vh, layer.layer3d.hashCode())
                vh = mixHash(vh, layer.texturePath?.hashCode() ?: 0)
                vh = mixHash(vh, layer.textureScale.toRawBits())
                vh = mixHash(vh, layer.colorOverlay ?: 0)
                vh = mixHash(vh, layer.colorOverlayGradient?.hashCode() ?: 0)
                vh = mixHash(vh, layer.cropRect.hashCode())
            }
            is DrawingLayer -> {
                vh = mixHash(vh, layer.strokes.hashCode())
                vh = mixHash(vh, layer.psFilter.hashCode())
                vh = mixHash(vh, layer.adjustments.hashCode())
                vh = mixHash(vh, if (layer.eraseColorEnabled) 1 else 0)
                vh = mixHash(vh, layer.eraseColorRules.hashCode())
                vh = mixHash(vh, layer.eraserStrokes.hashCode())
                vh = mixHash(vh, layer.emboss.hashCode())
                vh = mixHash(vh, layer.layer3d.hashCode())
                vh = mixHash(vh, layer.texturePath?.hashCode() ?: 0)
                vh = mixHash(vh, layer.colorOverlay ?: 0)
                vh = mixHash(vh, layer.cropRect.hashCode())
            }
            is BezierLayer -> {
                vh = mixHash(vh, layer.nodes.hashCode())
                vh = mixHash(vh, layer.fillColor)
                vh = mixHash(vh, layer.pathText.hashCode())
                vh = mixHash(vh, layer.psFilter.hashCode())
                vh = mixHash(vh, layer.adjustments.hashCode())
                vh = mixHash(vh, if (layer.eraseColorEnabled) 1 else 0)
                vh = mixHash(vh, layer.eraseColorRules.hashCode())
                vh = mixHash(vh, layer.eraserStrokes.hashCode())
                vh = mixHash(vh, layer.emboss.hashCode())
                vh = mixHash(vh, layer.layer3d.hashCode())
                vh = mixHash(vh, layer.texturePath?.hashCode() ?: 0)
                vh = mixHash(vh, layer.colorOverlay ?: 0)
                vh = mixHash(vh, layer.cropRect.hashCode())
            }
            is ArrowLayer -> {
                vh = mixHash(vh, layer.headStyle.ordinal)
                vh = mixHash(vh, layer.tailStyle.ordinal)
                vh = mixHash(vh, layer.fillColor)
                vh = mixHash(vh, layer.psFilter.hashCode())
                vh = mixHash(vh, layer.adjustments.hashCode())
                vh = mixHash(vh, if (layer.eraseColorEnabled) 1 else 0)
                vh = mixHash(vh, layer.eraseColorRules.hashCode())
                vh = mixHash(vh, layer.eraserStrokes.hashCode())
                vh = mixHash(vh, layer.emboss.hashCode())
                vh = mixHash(vh, layer.layer3d.hashCode())
                vh = mixHash(vh, layer.texturePath?.hashCode() ?: 0)
                vh = mixHash(vh, layer.colorOverlay ?: 0)
                vh = mixHash(vh, layer.cropRect.hashCode())
            }
            is ShapeLayer -> {
                vh = mixHash(vh, layer.shapeType.ordinal)
                vh = mixHash(vh, layer.fillColor)
                vh = mixHash(vh, layer.psFilter.hashCode())
                vh = mixHash(vh, layer.adjustments.hashCode())
                vh = mixHash(vh, if (layer.eraseColorEnabled) 1 else 0)
                vh = mixHash(vh, layer.eraseColorRules.hashCode())
                vh = mixHash(vh, layer.eraserStrokes.hashCode())
                vh = mixHash(vh, layer.emboss.hashCode())
                vh = mixHash(vh, layer.layer3d.hashCode())
                vh = mixHash(vh, layer.texturePath?.hashCode() ?: 0)
                vh = mixHash(vh, layer.colorOverlay ?: 0)
                vh = mixHash(vh, layer.cropRect.hashCode())
            }
            else -> vh = layer.hashCode()
        }
        return EffectCacheKey(layer.id.hashCode(), bw, bh, vh)
    }

    private fun buildEffectBitmap(
        layer: CanvasLayer,
        bw: Int,
        bh: Int,
        drawBaseLocal: (Canvas) -> Unit
    ): Bitmap? {
        return runCatching {
            val base = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val c = Canvas(base)
            c.translate(bw / 2f, bh / 2f)
            c.scale(bw / layer.width.coerceAtLeast(1f), bh / layer.height.coerceAtLeast(1f))
            drawBaseLocal(c)

            var cur = base
            val eraser = when (layer) {
                is VectorLayer -> layer.eraserStrokes
                is DrawingLayer -> layer.eraserStrokes
                is BezierLayer -> layer.eraserStrokes
                is ArrowLayer -> layer.eraserStrokes
                is ShapeLayer -> layer.eraserStrokes
                else -> emptyList()
            }
            if (eraser.isNotEmpty()) {
                val ep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                }
                val ec = Canvas(cur)
                for (st in eraser) {
                    if (st.points.size < 2) continue
                    ep.strokeWidth = st.width * (bw / layer.width.coerceAtLeast(1f))
                    val p = Path()
                    st.points.forEachIndexed { i, pt ->
                        val px = pt.x * bw
                        val py = pt.y * bh
                        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                    }
                    ec.drawPath(p, ep)
                }
            }

            val eraseOn = when (layer) {
                is VectorLayer -> layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()
                is DrawingLayer -> layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()
                is BezierLayer -> layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()
                is ArrowLayer -> layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()
                is ShapeLayer -> layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()
                else -> false
            }
            if (eraseOn) {
                val rules = when (layer) {
                    is VectorLayer -> layer.eraseColorRules
                    is DrawingLayer -> layer.eraseColorRules
                    is BezierLayer -> layer.eraseColorRules
                    is ArrowLayer -> layer.eraseColorRules
                    is ShapeLayer -> layer.eraseColorRules
                    else -> emptyList()
                }
                val next = ProAdjustmentEngine.getOrApplyEraseColorSync("u_${layer.id}", cur, rules, maxOf(bw, bh), isSync = true)
                if (next !== cur) {
                    if (!cur.isRecycled) cur.recycle()
                    cur = next
                }
            }

            val overlay = when (layer) {
                is VectorLayer -> layer.colorOverlay
                is DrawingLayer -> layer.colorOverlay
                is BezierLayer -> layer.colorOverlay
                is ArrowLayer -> layer.colorOverlay
                is ShapeLayer -> layer.colorOverlay
                else -> null
            }
            val overlayGrad = when (layer) {
                is VectorLayer -> layer.colorOverlayGradient
                is DrawingLayer -> layer.colorOverlayGradient
                is BezierLayer -> layer.colorOverlayGradient
                is ArrowLayer -> layer.colorOverlayGradient
                is ShapeLayer -> layer.colorOverlayGradient
                else -> null
            }
            val texPath = when (layer) {
                is VectorLayer -> layer.texturePath
                is DrawingLayer -> layer.texturePath
                is BezierLayer -> layer.texturePath
                is ArrowLayer -> layer.texturePath
                is ShapeLayer -> layer.texturePath
                else -> null
            }
            if (!texPath.isNullOrBlank()) {
                val texShader = CanvasRenderer.buildTextureShader(texPath, 1f, bw.toFloat(), bh.toFloat(), true, centered = false)
                if (texShader != null) {
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = texShader
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                    }
                    Canvas(cur).drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), tp)
                }
            } else if (overlayGrad != null || overlay != null) {
                val op = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                    if (overlayGrad != null) {
                        shader = CanvasRenderer.buildGradientShader(overlayGrad, 0f, 0f, bw.toFloat(), bh.toFloat())
                    } else if (overlay != null) {
                        color = overlay
                    }
                }
                Canvas(cur).drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), op)
            }

            if (layer.emboss.enabled) {
                val emb = EmbossEngine.applyEmboss(cur, layer.emboss)
                if (emb !== cur) {
                    if (!cur.isRecycled) cur.recycle()
                    cur = emb
                }
            }

            val psFilter = when (layer) {
                is VectorLayer -> layer.psFilter
                is DrawingLayer -> layer.psFilter
                is BezierLayer -> layer.psFilter
                is ArrowLayer -> layer.psFilter
                is ShapeLayer -> layer.psFilter
                else -> PhotoshopFilterConfig()
            }
            if (psFilter.isActive()) {
                val fil = PhotoshopFilterEngine.applyFilter(cur, psFilter, maxOf(bw, bh))
                if (fil !== cur) {
                    if (!cur.isRecycled) cur.recycle()
                    cur = fil
                }
            }

            val adj = when (layer) {
                is VectorLayer -> layer.adjustments
                is DrawingLayer -> layer.adjustments
                is BezierLayer -> layer.adjustments
                is ArrowLayer -> layer.adjustments
                is ShapeLayer -> layer.adjustments
                else -> ProAdjustments()
            }
            if (!adj.isIdentity()) {
                val adjBmp = ProAdjustmentEngine.applyAdjustments(cur, adj, maxOf(bw, bh))
                if (adjBmp !== cur) {
                    if (!cur.isRecycled) cur.recycle()
                    cur = adjBmp
                }
            }

            val l3d = when (layer) {
                is VectorLayer -> layer.layer3d
                is DrawingLayer -> layer.layer3d
                is BezierLayer -> layer.layer3d
                is ArrowLayer -> layer.layer3d
                is ShapeLayer -> layer.effectiveLayer3DConfig()
                else -> Layer3DConfig()
            }
            if (l3d.enabled) {
                val out3d = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val c3d = Canvas(out3d)
                val dst3d = RectF(0f, 0f, bw.toFloat(), bh.toFloat())
                CanvasRenderer.drawImageBitmapWithOptional3D(c3d, cur, null, dst3d, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG), l3d)
                if (!cur.isRecycled) cur.recycle()
                cur = out3d
            }

            cur
        }.getOrNull()
    }
}
