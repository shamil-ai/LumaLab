package org.lumalab.app.engine

import android.graphics.*
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lumalab.app.model.EmbossConfig
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

/**
 * Real 3D Emboss Engine using Sobel Height-Map gradients (from alpha + luminance)
 * and Phong Directional Lighting.
 * Uses AGSL RuntimeShader on API 33+ and fast pixel buffer fallback on API 26-32,
 * strictly preserving transparent alpha with zero rectangular glitching.
 */
object EmbossEngine {

    private const val AGSL_EMBOSS_SRC = """
        uniform shader inputTex;
        uniform float2 texSize;
        uniform float3 lightDir;
        uniform float intensity;
        uniform float ambient;
        uniform float specularPow;
        uniform float bevelGain;

        float sampleHeight(float2 uv) {
            float4 c = inputTex.eval(clamp(uv, float2(0.0), texSize - float2(1.0)));
            if (c.a <= 0.001) return 0.0;
            float3 straight = c.rgb / c.a;
            float lum = dot(straight, float3(0.299, 0.587, 0.114));
            return c.a * (0.65 + 0.35 * lum);
        }

        half4 main(float2 fragCoord) {
            half4 base = inputTex.eval(fragCoord);
            if (base.a < 0.01) return base;

            float stepPx = bevelGain;
            float tl = sampleHeight(fragCoord + float2(-stepPx, -stepPx));
            float t  = sampleHeight(fragCoord + float2(0.0,     -stepPx));
            float tr = sampleHeight(fragCoord + float2(stepPx,  -stepPx));
            float l  = sampleHeight(fragCoord + float2(-stepPx,  0.0));
            float r  = sampleHeight(fragCoord + float2(stepPx,   0.0));
            float bl = sampleHeight(fragCoord + float2(-stepPx,  stepPx));
            float b  = sampleHeight(fragCoord + float2(0.0,      stepPx));
            float br = sampleHeight(fragCoord + float2(stepPx,   stepPx));

            float gx = (tr + 2.0 * r + br) - (tl + 2.0 * l + bl);
            float gy = (bl + 2.0 * b + br) - (tl + 2.0 * t + tr);
            float slope = 1.8 * intensity;
            float3 normal = normalize(float3(-gx * slope, -gy * slope, 1.0));

            float diff = max(dot(normal, lightDir), 0.0);
            float3 halfVec = normalize(lightDir + float3(0.0, 0.0, 1.0));
            float spec = pow(max(dot(normal, halfVec), 0.0), specularPow);

            float shade = ambient + diff * (0.65 + 0.55 * intensity);
            float3 straightBase = float3(base.rgb) / float(base.a);
            float3 litRgb = clamp(straightBase * shade + float3(spec * 0.65 * intensity), 0.0, 1.0);
            return half4(half3(litRgb * float(base.a)), base.a);
        }
    """

    private val engineScope = CoroutineScope(SupervisorJob() + DeviceTierManager.effectWorkerDispatcher)
    private val embossCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>((DeviceTierManager.effectCacheCapKb / 2).coerceIn(6 * 1024, 28 * 1024)) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val embossInstantCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(2 * 1024) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int =
                (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val lastReady = ConcurrentHashMap<String, Bitmap>()
    private val pendingKeys = ConcurrentHashMap<String, String>()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _embossRevision = MutableStateFlow(0)
    val embossRevision: StateFlow<Int> = _embossRevision.asStateFlow()

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            embossCache.evictAll()
            embossInstantCache.evictAll()
            lastReady.clear()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            embossInstantCache.evictAll()
            embossCache.trimToSize(embossCache.maxSize() / 3)
            if (DeviceTierManager.isLowRamTier) lastReady.clear()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            embossCache.trimToSize(embossCache.maxSize() / 2)
        }
    }

    fun getOrRequestPreview(
        targetKey: String,
        sourceKey: String,
        sourceBitmap: Bitmap,
        config: EmbossConfig,
        maxCapPx: Int = DeviceTierManager.maxEffectEdgePx
    ): Bitmap {
        if (!config.enabled || sourceBitmap.isRecycled || sourceBitmap.width <= 0 || sourceBitmap.height <= 0) {
            return sourceBitmap
        }
        val fullKey = "$targetKey|$sourceKey|${config.hashCode()}"
        embossCache.get(fullKey)?.takeIf { !it.isRecycled }?.let {
            lastReady[targetKey] = it
            return it
        }
        val fastHit = embossInstantCache.get(fullKey)?.takeIf { !it.isRecycled }
        if (fastHit != null) {
            lastReady[targetKey] = fastHit
        }
        if (pendingKeys[targetKey] != fullKey) {
            pendingKeys[targetKey] = fullKey
            activeJobs[targetKey]?.cancel()
            val safeSrc = BitmapUtils.ensureSoftwareArgb8888(sourceBitmap)
            val maxSide = maxOf(safeSrc.width, safeSrc.height).coerceAtLeast(1)
            val cap = maxCapPx.coerceIn(256, DeviceTierManager.maxEffectEdgePx)
            val hdCap = if (DeviceTierManager.tier == DevicePerformanceTier.HIGH) minOf(cap, 1600) else minOf(cap, 1280)
            val scaled = if (maxSide > hdCap) {
                val r = hdCap.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    safeSrc,
                    (safeSrc.width * r).roundToInt().coerceAtLeast(1),
                    (safeSrc.height * r).roundToInt().coerceAtLeast(1),
                    true
                )
            } else {
                safeSrc.copy(Bitmap.Config.ARGB_8888, false)
            }
            if (safeSrc !== sourceBitmap && safeSrc !== scaled && !safeSrc.isRecycled) {
                safeSrc.recycle()
            }
            activeJobs[targetKey] = engineScope.launch(Dispatchers.Default) {
                try {
                    if (embossInstantCache.get(fullKey) == null) {
                        ensureActive()
                        if (pendingKeys[targetKey] != fullKey) return@launch
                        val sMax = maxOf(scaled.width, scaled.height).coerceAtLeast(1)
                        val fastIn = if (sMax > 640) {
                            val r = 640f / sMax
                            Bitmap.createScaledBitmap(scaled, (scaled.width * r).roundToInt().coerceAtLeast(4), (scaled.height * r).roundToInt().coerceAtLeast(4), true)
                        } else scaled
                        val fastOut = applyEmboss(fastIn, config)
                        if (fastIn !== scaled && fastIn !== fastOut && !fastIn.isRecycled) fastIn.recycle()
                        ensureActive()
                        if (pendingKeys[targetKey] == fullKey && !fastOut.isRecycled) {
                            embossInstantCache.put(fullKey, fastOut)
                            if (hdCap <= 640) embossCache.put(fullKey, fastOut)
                            lastReady[targetKey] = fastOut
                            _embossRevision.value = _embossRevision.value + 1
                        }
                    }
                    if (hdCap > 640 && isActive && pendingKeys[targetKey] == fullKey) {
                        delay(200)
                        ensureActive()
                        if (pendingKeys[targetKey] != fullKey) return@launch
                        val out = applyEmboss(scaled, config)
                        ensureActive()
                        if (pendingKeys[targetKey] == fullKey && !out.isRecycled) {
                            embossCache.put(fullKey, out)
                            lastReady[targetKey] = out
                            _embossRevision.value = _embossRevision.value + 1
                        } else if (out !== scaled && !out.isRecycled) {
                            out.recycle()
                        }
                    }
                } finally {
                    if (!scaled.isRecycled) scaled.recycle()
                    pendingKeys.remove(targetKey, fullKey)
                }
            }
        }
        return fastHit
            ?: lastReady[targetKey]?.takeIf { cached ->
                !cached.isRecycled && cached.width > 0 && cached.height > 0 && sourceBitmap.width > 0 && sourceBitmap.height > 0 &&
                    kotlin.math.abs(cached.width.toFloat() / cached.height.coerceAtLeast(1) - sourceBitmap.width.toFloat() / sourceBitmap.height.coerceAtLeast(1)) < 0.35f
            }
            ?: sourceBitmap
    }

    fun applyEmboss(source: Bitmap, config: EmbossConfig): Bitmap {
        if (!config.enabled || source.isRecycled || source.width <= 0 || source.height <= 0) return source
        val safeSrc = BitmapUtils.ensureSoftwareArgb8888(source)
        val out = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { applyEmbossAgsl(safeSrc, config) }.getOrNull() ?: applyEmbossCpu(safeSrc, config)
        } else {
            applyEmbossCpu(safeSrc, config)
        }
        if (safeSrc !== source && safeSrc !== out && !safeSrc.isRecycled) {
            safeSrc.recycle()
        }
        return out
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun applyEmbossAgsl(source: Bitmap, config: EmbossConfig): Bitmap {
        if (source.isRecycled) return applyEmbossCpu(source, config)
        return try {
            val w = source.width.coerceIn(1, 4096)
            val h = source.height.coerceIn(1, 4096)
            val safeSource = BitmapUtils.ensureSoftwareArgb8888(source)
            val shader = RuntimeShader(AGSL_EMBOSS_SRC)
            val bmpShader = BitmapShader(safeSource, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setInputShader("inputTex", bmpShader)
            shader.setFloatUniform("texSize", w.toFloat(), h.toFloat())

            val rad = Math.toRadians(config.lightAngle.toDouble())
            val lx = cos(rad).toFloat() * 0.78f
            val ly = sin(rad).toFloat() * 0.78f
            val lz = 0.625f
            shader.setFloatUniform("lightDir", lx, ly, lz)
            shader.setFloatUniform("intensity", config.intensity.coerceIn(0.05f, 1.5f))
            shader.setFloatUniform("ambient", (0.25f + config.ambient * 0.75f).coerceIn(0.1f, 1.1f))
            shader.setFloatUniform("specularPow", (4f + config.specular * 36f).coerceIn(4f, 48f))
            shader.setFloatUniform("bevelGain", (1.0f + config.bevel * 4.0f).coerceIn(1f, 6f))

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            out
        } catch (_: Throwable) {
            applyEmbossCpu(source, config)
        }
    }

    private fun applyEmbossCpu(source: Bitmap, config: EmbossConfig): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val heightMap = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = ((c ushr 24) and 0xFF) / 255f
            if (a < 0.01f) continue
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            heightMap[i] = a * (0.65f + 0.35f * lum)
        }

        val safeAngle = if (config.lightAngle.isFinite()) config.lightAngle else 45f
        val safeIntensity = (if (config.intensity.isFinite()) config.intensity else 0.65f).coerceIn(0.05f, 1.5f)
        val safeAmbient = (if (config.ambient.isFinite()) config.ambient else 0.45f).coerceIn(0f, 1f)
        val safeSpecular = (if (config.specular.isFinite()) config.specular else 0.5f).coerceIn(0f, 1f)
        val safeBevel = (if (config.bevel.isFinite()) config.bevel else 0.5f).coerceIn(0f, 1f)

        val rad = Math.toRadians(safeAngle.toDouble())
        val lx = cos(rad).toFloat() * 0.78f
        val ly = sin(rad).toFloat() * 0.78f
        val lz = 0.625f
        val hx = lx; val hy = ly; val hz = lz + 1f
        val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-4f)
        val nhx = hx / hLen; val nhy = hy / hLen; val nhz = hz / hLen

        val step = (1 + safeBevel * 3.5f).roundToInt().coerceIn(1, 5)
        val slope = 1.85f * safeIntensity
        val amb = (0.25f + safeAmbient * 0.75f).coerceIn(0.1f, 1.1f)
        val specPow = (4f + safeSpecular * 36f).coerceIn(4f, 48f)
        val specGain = 0.65f * safeIntensity

        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ym = (y - step).coerceAtLeast(0)
            val yp = (y + step).coerceAtMost(h - 1)
            val row = y * w
            for (x in 0 until w) {
                val c = pixels[row + x]
                val aInt = (c ushr 24) and 0xFF
                if (aInt < 3) {
                    out[row + x] = c
                    continue
                }
                val xm = (x - step).coerceAtLeast(0)
                val xp = (x + step).coerceAtMost(w - 1)

                val tl = heightMap[ym * w + xm]
                val t = heightMap[ym * w + x]
                val tr = heightMap[ym * w + xp]
                val l = heightMap[row + xm]
                val r = heightMap[row + xp]
                val bl = heightMap[yp * w + xm]
                val b = heightMap[yp * w + x]
                val br = heightMap[yp * w + xp]

                val gx = (tr + 2f * r + br) - (tl + 2f * l + bl)
                val gy = (bl + 2f * b + br) - (tl + 2f * t + tr)

                val nx = -gx * slope
                val ny = -gy * slope
                val nLen = sqrt(nx * nx + ny * ny + 1f)
                val uNx = nx / nLen
                val uNy = ny / nLen
                val uNz = 1f / nLen

                val diff = maxOf(0f, uNx * lx + uNy * ly + uNz * lz)
                val nDotH = maxOf(0f, uNx * nhx + uNy * nhy + uNz * nhz)
                val spec = nDotH.pow(specPow) * specGain

                val shade = amb + diff * (0.65f + 0.55f * safeIntensity)
                val rr = (((c shr 16) and 0xFF) * shade + spec * 255f).roundToInt().coerceIn(0, 255)
                val gg = (((c shr 8) and 0xFF) * shade + spec * 255f).roundToInt().coerceIn(0, 255)
                val bb = ((c and 0xFF) * shade + spec * 255f).roundToInt().coerceIn(0, 255)
                out[row + x] = (aInt shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}
