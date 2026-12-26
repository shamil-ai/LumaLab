package org.lumalab.app.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.compose.runtime.Immutable
import java.io.File
import java.util.Locale

enum class LocalAiRamTier(val label: String, val summary: String) {
    CLOUD_AND_CV_ONLY(
        label = "< 5.5 GB Tier",
        summary = "On-device BG removal, tiled 4K upscale & cloud AI only (local LLMs hidden to prevent OOM)"
    ),
    TIER_8GB_E2B(
        label = "8 GB Tier (Gemma 4 E2B)",
        summary = "Supports Gemma 4 E2B (LiteRT-LM) for fast offline editing & optional experimental SD 1.5"
    ),
    TIER_12GB_E4B(
        label = "12 GB+ Tier (Gemma 4 E4B)",
        summary = "Supports Gemma 4 E2B & Gemma 4 E4B (LiteRT-LM) + experimental SD 1.5"
    )
}

@Immutable
data class AiDeviceProfile(
    val totalRamMb: Long,
    val totalRamGb: Double,
    val availRamMb: Long,
    val isLowMemoryNow: Boolean,
    val freeStorageMb: Long,
    val socModel: String,
    val hardware: String,
    val abi: String,
    val isSnapdragonNpuEligible: Boolean,
    val localRamTier: LocalAiRamTier
) {
    val canRunAnyLocalLlm: Boolean get() = localRamTier != LocalAiRamTier.CLOUD_AND_CV_ONLY
    val canRunE4b: Boolean get() = localRamTier == LocalAiRamTier.TIER_12GB_E4B
    val tierDisplayBadge: String
        get() = String.format(Locale.US, "%.1f GB RAM • %s", totalRamGb, localRamTier.label)
}

/**
 * Hardware profiler for safe on-device AI model gating.
 * - Treats totalMem >= 7.0 GB as the 8 GB device class (Android reports ~7.1-7.6 GB on 8 GB devices).
 * - Checks live availMem right before any local model load to prevent OOM crashes.
 */
object AiDeviceProfiler {

    private const val GB_BYTES = 1024.0 * 1024.0 * 1024.0
    private const val MB_BYTES = 1024L * 1024L

    fun probe(context: Context): AiDeviceProfile {
        val am = runCatching {
            context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        val memInfo = ActivityManager.MemoryInfo()
        val hasMem = runCatching { am?.getMemoryInfo(memInfo); true }.getOrDefault(false)
        val totalBytes = if (hasMem && memInfo.totalMem > 0L) memInfo.totalMem else 4L * 1024L * 1024L * 1024L
        val availBytes = if (hasMem && memInfo.availMem > 0L) memInfo.availMem else 1024L * 1024L * 1024L
        val totalGb = totalBytes.toDouble() / GB_BYTES
        val totalMb = totalBytes / MB_BYTES
        val availMb = availBytes / MB_BYTES

        // Normalize 7.0+ GB physical reporting cleanly into >=5.5 GB / 8GB class, >=11.0 GB into 12GB+ class
        val tier = when {
            totalGb >= 11.0 -> LocalAiRamTier.TIER_12GB_E4B
            totalGb >= 5.5 -> LocalAiRamTier.TIER_8GB_E2B
            else -> LocalAiRamTier.CLOUD_AND_CV_ONLY
        }

        val freeStorageMb = runCatching {
            val dir = File(context.filesDir, "ai_models").apply { mkdirs() }
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes / MB_BYTES
        }.getOrDefault(0L)

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { Build.SOC_MODEL }.getOrDefault("").orEmpty()
        } else ""
        val hardware = Build.HARDWARE.orEmpty()
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val socCombined = "$socModel $hardware ${Build.BOARD}".lowercase(Locale.US)
        val isSnapdragonNpu = (socCombined.contains("qcom") || socCombined.contains("sm8") ||
            socCombined.contains("sm7") || socCombined.contains("snapdragon") ||
            socCombined.contains("taro") || socCombined.contains("kalama") ||
            socCombined.contains("pineapple") || socCombined.contains("sun")) && abi.contains("arm64")

        return AiDeviceProfile(
            totalRamMb = totalMb,
            totalRamGb = totalGb,
            availRamMb = availMb,
            isLowMemoryNow = hasMem && memInfo.lowMemory,
            freeStorageMb = freeStorageMb,
            socModel = socModel.ifBlank { hardware.ifBlank { "Android SoC" } },
            hardware = hardware,
            abi = abi,
            isSnapdragonNpuEligible = isSnapdragonNpu,
            localRamTier = tier
        )
    }

    /**
     * Checks live available RAM & free storage right before allocating/loading a local model.
     * Prevents OOM crashes by blocking safely when free RAM is below threshold.
     */
    fun checkSafeToLoadLocalModel(
        context: Context,
        requiredRamMb: Long,
        minTotalGb: Double
    ): Pair<Boolean, String> {
        val prof = probe(context)
        if (prof.totalRamGb < minTotalGb) {
            return false to String.format(
                Locale.US,
                "Blocked: this model requires >= %.1f GB RAM (device reports %.1f GB).",
                minTotalGb,
                prof.totalRamGb
            )
        }
        if (prof.isLowMemoryNow || prof.availRamMb < requiredRamMb) {
            return false to "Low free RAM (${prof.availRamMb} MB free, need ${requiredRamMb} MB). Close background apps or switch to Free Cloud mode."
        }
        return true to "OK (${prof.availRamMb} MB free RAM, ${prof.socModel})"
    }
}
