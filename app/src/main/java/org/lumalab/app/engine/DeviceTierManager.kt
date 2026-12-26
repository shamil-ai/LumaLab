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

enum class DevicePerformanceTier {
    LOW,
    MID,
    HIGH
}

enum class RamSafetyClass(
    val label: String,
    val baseTilePx: Int,
    val llmContextTokens: Int
) {
    LOW_3GB("<= 3 GB RAM", 192, 1024),
    MID_4GB("4 GB RAM", 192, 1024),
    UPPER_6GB("6 GB RAM", 256, 2048),
    HIGH_8GB("8 GB RAM", 384, 2048),
    ULTRA_12GB("10–12+ GB RAM", 512, 4096)
}

data class LiveMemoryBudget(
    val totalRamMb: Long,
    val availRamMb: Long,
    val isLowMemory: Boolean,
    val ramClass: RamSafetyClass,
    val adaptiveTilePx: Int,
    val safeWorkerThreads: Int,
    val llmContextTokens: Int
)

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
 * Classifies every Android device into LOW / MID / HIGH tiers and fine-grained RAM classes
 * (`<=3GB`, `4GB`, `6GB`, `8GB`, `12GB+`), queries live `availMem` before heavy ops,
 * and coordinates cache caps + aggressive memory trim on pressure.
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
                bitmapLruCapKb = 24 * 1024,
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
                bitmapLruCapKb = 56 * 1024,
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
                bitmapLruCapKb = 96 * 1024,
                workerConcurrency = 2,
                maxEffectBitmapEdgePx = 2560.coerceAtMost(maxGlTex),
                maxViewportTileEdgePx = 2048.coerceAtMost(maxGlTex),
                max3dBakeEdgePx = 1500.coerceAtMost(maxGlTex),
                maxWorkingProxyEdgePx = 2048.coerceAtMost(maxGlTex)
            )
        }
    }

    /**
     * Queries BOTH total device RAM and live available RAM via ActivityManager.MemoryInfo,
     * automatically tuning tile sizes, worker threads, and LLM context size.
     */
    fun queryLiveMemoryBudget(context: Context = LumaLabApplication.instance): LiveMemoryBudget {
        val am = runCatching {
            context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        val memInfo = ActivityManager.MemoryInfo()
        val ok = runCatching { am?.getMemoryInfo(memInfo); true }.getOrDefault(false)
        val totalMb = if (ok && memInfo.totalMem > 0L) memInfo.totalMem / (1024L * 1024L) else profile.totalRamMb
        val availMb = if (ok && memInfo.availMem > 0L) memInfo.availMem / (1024L * 1024L) else 1024L
        val isLowMem = (ok && memInfo.lowMemory) || runCatching { am?.isLowRamDevice == true }.getOrDefault(false)

        val ramClass = when {
            totalMb <= 3300L -> RamSafetyClass.LOW_3GB
            totalMb <= 4700L -> RamSafetyClass.MID_4GB
            totalMb <= 6800L -> RamSafetyClass.UPPER_6GB
            totalMb <= 9400L -> RamSafetyClass.HIGH_8GB
            else -> RamSafetyClass.ULTRA_12GB
        }

        // Clamp tile size downward if live free RAM is under pressure
        val adaptiveTile = when {
            isLowMem || availMb < 650L -> 192
            availMb < 1050L -> minOf(ramClass.baseTilePx, 256)
            availMb < 1600L -> minOf(ramClass.baseTilePx, 384)
            else -> ramClass.baseTilePx
        }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val safeThreads = minOf(4, maxOf(1, cores / 2))
        val safeCtx = when {
            isLowMem || availMb < 900L -> minOf(ramClass.llmContextTokens, 1024)
            availMb < 1800L -> minOf(ramClass.llmContextTokens, 2048)
            else -> ramClass.llmContextTokens
        }

        return LiveMemoryBudget(
            totalRamMb = totalMb,
            availRamMb = availMb,
            isLowMemory = isLowMem,
            ramClass = ramClass,
            adaptiveTilePx = adaptiveTile,
            safeWorkerThreads = safeThreads,
            llmContextTokens = safeCtx
        )
    }

    fun adaptiveTileSizePx(context: Context = LumaLabApplication.instance): Int =
        queryLiveMemoryBudget(context).adaptiveTilePx

    fun adaptiveLlmThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return minOf(4, maxOf(1, cores / 2))
    }

    fun adaptiveLlmContextTokens(context: Context = LumaLabApplication.instance): Int =
        queryLiveMemoryBudget(context).llmContextTokens

    /**
     * Checks live available RAM before a heavy operation; trims caches automatically if memory is tight.
     */
    fun ensureMemoryForHeavyOperation(
        context: Context,
        requiredAvailMb: Long
    ): Pair<Boolean, String> {
        var budget = queryLiveMemoryBudget(context)
        if (budget.isLowMemory || budget.availRamMb < requiredAvailMb) {
            onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
            System.gc()
            budget = queryLiveMemoryBudget(context)
        }
        if (budget.isLowMemory || budget.availRamMb < (requiredAvailMb * 0.75).toLong().coerceAtLeast(120L)) {
            return false to "Low available RAM (${budget.availRamMb} MB free, need ~${requiredAvailMb} MB). Close background apps and retry."
        }
        return true to "OK (${budget.ramClass.label} • ${budget.availRamMb} MB free)"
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
        runCatching { BestQualityEngineSelector.onTrimMemory(level) }
        runCatching { AiStudioEngine.onTrimMemory(level) }
        trimListeners.forEach { listener ->
            runCatching { listener(level) }
        }
    }

    fun computeTierScaledCap(requestedEdge: Int, isTile: Boolean = false): Int {
        val tierCap = if (isTile) maxTileEdgePx else maxEffectEdgePx
        return requestedEdge.coerceIn(128, tierCap)
    }
}
