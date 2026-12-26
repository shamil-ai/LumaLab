package org.lumalab.app.engine

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lumalab.app.LumaLabApplication
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

enum class DevicePerformanceTier {
    LOW,
    MID,
    HIGH
}

data class DeviceTierProfile(
    val tier: DevicePerformanceTier,
    val totalRamMb: Long,
    val maxHeapMb: Long,
    val cpuCores: Int,
    val displayDensity: Float,
    val maxGlTextureSize: Int,
    val bitmapLruCapKb: Int,
    val workerConcurrency: Int,
    val maxEffectBitmapEdgePx: Int,
    val maxViewportTileEdgePx: Int,
    val max3dBakeEdgePx: Int,
    val maxWorkingProxyEdgePx: Int
)

/**
 * Lightweight singleton initialized once on app start (zero Main-Thread stall).
 * Classifies every Android device into LOW / MID / HIGH tiers and coordinates
 * cache caps, background concurrency, and aggressive trim on memory pressure.
 */
object DeviceTierManager {

    private val trimListeners = CopyOnWriteArrayList<(Int) -> Unit>()
    private val gpuProbed = AtomicBoolean(false)
    private val profilerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var cachedProfile: DeviceTierProfile? = null
    @Volatile
    private var lastTrimAtMs: Long = 0L
    @Volatile
    private var lastTrimLevel: Int = -1

    val profile: DeviceTierProfile
        get() = cachedProfile ?: init(LumaLabApplication.instance)

    val tier: DevicePerformanceTier get() = profile.tier
    val maxEffectEdgePx: Int get() = profile.maxEffectBitmapEdgePx
    val maxTileEdgePx: Int get() = profile.maxViewportTileEdgePx
    val max3dBakeEdgePx: Int get() = profile.max3dBakeEdgePx
    val maxWorkingProxyEdgePx: Int get() = profile.maxWorkingProxyEdgePx
    val workerConcurrency: Int get() = profile.workerConcurrency
    val bitmapLruCapKb: Int get() = profile.bitmapLruCapKb
    val effectCacheCapKb: Int get() = (profile.bitmapLruCapKb / 2).coerceIn(12 * 1024, 56 * 1024)
    val displayDensity: Float get() = profile.displayDensity
    val isLowRamTier: Boolean get() = profile.tier == DevicePerformanceTier.LOW

    @OptIn(ExperimentalCoroutinesApi::class)
    val effectWorkerDispatcher: CoroutineDispatcher by lazy {
        Dispatchers.Default.limitedParallelism(workerConcurrency.coerceIn(1, 2))
    }

    fun init(context: Context): DeviceTierProfile {
        cachedProfile?.let { return it }
        val built = buildProfile(context, maxGlTexOverride = 4096)
        cachedProfile = built
        if (gpuProbed.compareAndSet(false, true)) {
            profilerScope.launch {
                val hwMax = runCatching { GpuTextureLimits.maxTextureSize.coerceIn(2048, 4096) }.getOrDefault(4096)
                if (hwMax < built.maxGlTextureSize) {
                    cachedProfile = buildProfile(context.applicationContext ?: context, maxGlTexOverride = hwMax)
                }
            }
        }
        return built
    }

    private fun buildProfile(context: Context, maxGlTexOverride: Int): DeviceTierProfile {
        val am = runCatching {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        val memInfo = ActivityManager.MemoryInfo()
        val hasMemInfo = runCatching { am?.getMemoryInfo(memInfo); true }.getOrDefault(false)
        val totalRamMb = if (hasMemInfo && memInfo.totalMem > 0L) {
            memInfo.totalMem / (1024L * 1024L)
        } else 4096L

        val isLowRamFlag = runCatching { am?.isLowRamDevice == true }.getOrDefault(false)
        val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).coerceAtLeast(128L)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val density = context.resources.displayMetrics.density.coerceIn(1f, 4.5f)
        // Clamped safely <= 4096 across all GPU drivers
        val maxGlTex = maxGlTexOverride.coerceIn(2048, 4096)

        val tier = when {
            isLowRamFlag || totalRamMb <= 2300L || maxHeapMb <= 256L -> DevicePerformanceTier.LOW
            totalRamMb <= 4600L || maxHeapMb < 384L -> DevicePerformanceTier.MID
            else -> DevicePerformanceTier.HIGH
        }

        return when (tier) {
            DevicePerformanceTier.LOW -> DeviceTierProfile(
                tier = tier,
                totalRamMb = totalRamMb,
                maxHeapMb = maxHeapMb,
                cpuCores = cpuCores,
                displayDensity = density,
                maxGlTextureSize = maxGlTex,
                bitmapLruCapKb = 24 * 1024, // 24 MB strict <=2GB RAM budget
                workerConcurrency = 1,
                maxEffectBitmapEdgePx = 1024.coerceAtMost(maxGlTex),
                maxViewportTileEdgePx = 768.coerceAtMost(maxGlTex),
                max3dBakeEdgePx = 640.coerceAtMost(maxGlTex),
                maxWorkingProxyEdgePx = 896.coerceAtMost(maxGlTex)
            )
            DevicePerformanceTier.MID -> DeviceTierProfile(
                tier = tier,
                totalRamMb = totalRamMb,
                maxHeapMb = maxHeapMb,
                cpuCores = cpuCores,
                displayDensity = density,
                maxGlTextureSize = maxGlTex,
                bitmapLruCapKb = 56 * 1024, // 56 MB 3-4GB RAM budget
                workerConcurrency = 2,
                maxEffectBitmapEdgePx = 1600.coerceAtMost(maxGlTex),
                maxViewportTileEdgePx = 1280.coerceAtMost(maxGlTex),
                max3dBakeEdgePx = 1024.coerceAtMost(maxGlTex),
                maxWorkingProxyEdgePx = 1280.coerceAtMost(maxGlTex)
            )
            DevicePerformanceTier.HIGH -> DeviceTierProfile(
                tier = tier,
                totalRamMb = totalRamMb,
                maxHeapMb = maxHeapMb,
                cpuCores = cpuCores,
                displayDensity = density,
                maxGlTextureSize = maxGlTex,
                bitmapLruCapKb = 96 * 1024, // 96 MB 6GB+ RAM budget
                workerConcurrency = 2,
                maxEffectBitmapEdgePx = 2560.coerceAtMost(maxGlTex),
                maxViewportTileEdgePx = 2048.coerceAtMost(maxGlTex),
                max3dBakeEdgePx = 1500.coerceAtMost(maxGlTex),
                maxWorkingProxyEdgePx = 2048.coerceAtMost(maxGlTex)
            )
        }
    }

    fun registerTrimListener(listener: (Int) -> Unit) {
        if (!trimListeners.contains(listener)) trimListeners.add(listener)
    }

    fun unregisterTrimListener(listener: (Int) -> Unit) {
        trimListeners.remove(listener)
    }

    fun onTrimMemory(level: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        if (level == lastTrimLevel && (now - lastTrimAtMs) < 180L) return
        lastTrimAtMs = now
        lastTrimLevel = level
        runCatching { BitmapUtils.onTrimMemory(level) }
        runCatching { BundledAssetManager.onTrimMemory(level) }
        runCatching { MyProjectsRepository.onTrimMemory(level) }
        runCatching { CanvasRenderer.onTrimMemory(level) }
        runCatching { UniversalLayerEffectRenderer.onTrimMemory(level) }
        runCatching { PhotoshopFilterEngine.onTrimMemory(level) }
        runCatching { EmbossEngine.onTrimMemory(level) }
        runCatching { ProAdjustmentEngine.onTrimMemory(level) }
        runCatching { MetalGlass3DEngine.onTrimMemory(level) }
        runCatching { MaskRenderer.onTrimMemory(level) }
        trimListeners.forEach { listener ->
            runCatching { listener(level) }
        }
    }

    fun computeTierScaledCap(requestedEdge: Int, isTile: Boolean = false): Int {
        val tierCap = if (isTile) maxTileEdgePx else maxEffectEdgePx
        return requestedEdge.coerceIn(128, tierCap)
    }
}
