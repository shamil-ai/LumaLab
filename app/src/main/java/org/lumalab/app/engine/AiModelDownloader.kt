package org.lumalab.app.engine

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

enum class LocalModelKind {
    LLM_LITERT,
    IMAGE_SD15,
    UPSCALER_ESRGAN
}

enum class ModelDownloadState {
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    ERROR
}

@Immutable
data class AiDownloadableModel(
    val id: String,
    val name: String,
    val kind: LocalModelKind,
    val sizeBytes: Long,
    val sizeLabel: String,
    val minTotalRamGb: Double,
    val maxTotalRamGbExclusive: Double = Double.MAX_VALUE,
    val minLiveAvailRamMb: Long,
    val fileName: String,
    val downloadUrl: String,
    val mirrorUrls: List<String> = emptyList(),
    val expectedSha256: String = "",
    val licenseNote: String,
    val isExperimental: Boolean = false,
    val backendNote: String = "LiteRT-LM / CPU"
)

@Immutable
data class ModelDownloadProgress(
    val modelId: String,
    val progress: Float,
    val statusText: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val state: ModelDownloadState = ModelDownloadState.DOWNLOADING,
    val errorMessage: String? = null
)

/**
 * On-demand multi-connection downloader & integrity manager for local AI weights stored cleanly in `filesDir/ai_models/`.
 * Zero AI weights are ever bundled inside the APK.
 */
object AiModelDownloader {

    private const val PREFS = "lumalab_ai_models_v2"
    private const val KEY_VERIFIED_HASHES = "verified_sha256_map"
    private const val KEY_HF_TOKEN = "optional_hf_token"
    private const val USER_AGENT = "LumaLab-Android/2.0"

    private const val BUFFER_BYTES = 262_144 // 256 KB
    private const val META_FLUSH_INTERVAL_BYTES = 524_288L // 512 KB
    private const val UI_UPDATE_INTERVAL_MS = 350L
    private const val MULTIPART_MIN_BYTES = 8L * 1024L * 1024L // 8 MB

    private data class SegmentCheckpoint(
        val start: Long,
        val end: Long,
        val cursor: Long
    )

    private data class DownloadMeta(
        val modelId: String,
        val candidateUrl: String,
        val resolvedUrl: String,
        val totalBytes: Long,
        val acceptsRanges: Boolean,
        val isMultiPart: Boolean,
        val paused: Boolean,
        val singleCursor: Long,
        val segments: List<SegmentCheckpoint>,
        val updatedAtMs: Long
    )

    private class ActiveDownloadHandle(
        val job: Job,
        val pauseRequested: AtomicBoolean = AtomicBoolean(false),
        val stopRequested: AtomicBoolean = AtomicBoolean(false)
    )

    private class ParallelRangeRejectedException(val httpCode: Int, message: String) : Exception(message)

    private val _activeDownloads = MutableStateFlow<Map<String, ModelDownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, ModelDownloadProgress>> = _activeDownloads.asStateFlow()

    private val _modelsRevision = MutableStateFlow(0)
    val modelsRevision: StateFlow<Int> = _modelsRevision.asStateFlow()

    private val activeHandles = ConcurrentHashMap<String, ActiveDownloadHandle>()
    private val metaWriteLock = Any()

    val catalog: List<AiDownloadableModel> = listOf(
        AiDownloadableModel(
            id = "gemma-4-e2b-litert",
            name = "Gemma 4 E2B (LiteRT-LM)",
            kind = LocalModelKind.LLM_LITERT,
            sizeBytes = 2_481_831_936L,
            sizeLabel = "~2.31 GB",
            minTotalRamGb = 5.5,
            minLiveAvailRamMb = 1_650L,
            fileName = "gemma-4-E2B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            mirrorUrls = listOf(
                "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it-gpu.litertlm"
            ),
            licenseNote = "Apache-2.0 (litert-community / Un-gated)",
            backendNote = "LiteRT-LM GPU / XNNPACK CPU"
        ),
        AiDownloadableModel(
            id = "gemma-4-e4b-litert",
            name = "Gemma 4 E4B (LiteRT-LM)",
            kind = LocalModelKind.LLM_LITERT,
            sizeBytes = 3_486_040_064L,
            sizeLabel = "~3.25 GB",
            minTotalRamGb = 11.0,
            minLiveAvailRamMb = 3_100L,
            fileName = "gemma-4-E4B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
            mirrorUrls = listOf(
                "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it-gpu.litertlm"
            ),
            licenseNote = "Apache-2.0 (litert-community / Un-gated)",
            backendNote = "LiteRT-LM GPU / XNNPACK CPU (12 GB+ RAM)"
        ),
        AiDownloadableModel(
            id = "sd15-mobile-npu",
            name = "Stable Diffusion 1.5 (512×512 Experimental)",
            kind = LocalModelKind.IMAGE_SD15,
            sizeBytes = 710_960_187L,
            sizeLabel = "~678 MB",
            minTotalRamGb = 5.5,
            minLiveAvailRamMb = 1_900L,
            fileName = "stable_diffusion_v1_5-qnn_w8a16.zip",
            downloadUrl = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/stable_diffusion_v1_5/releases/v0.70.0/stable_diffusion_v1_5-qnn_context_binary-w8a16-qualcomm_qcs8550_proxy.zip",
            mirrorUrls = listOf(
                "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/stable_diffusion_v1_5/releases/v0.70.0/stable_diffusion_v1_5-precompiled_qnn_onnx-w8a16-qualcomm_qcs8550_proxy.zip"
            ),
            licenseNote = "CreativeML Open RAIL-M License (Qualcomm AI Hub)",
            isExperimental = true,
            backendNote = "Snapdragon QNN NPU / GPU / CPU fallback"
        ),
        AiDownloadableModel(
            id = "realesrgan-x4plus-int8",
            name = "Real-ESRGAN x4plus (Tiled 4K Weights)",
            kind = LocalModelKind.UPSCALER_ESRGAN,
            sizeBytes = 13_526_741L,
            sizeLabel = "~12.9 MB",
            minTotalRamGb = 1.8,
            minLiveAvailRamMb = 220L,
            fileName = "real_esrgan_x4plus-tflite-w8a8.zip",
            downloadUrl = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/real_esrgan_x4plus/releases/v0.70.0/real_esrgan_x4plus-tflite-w8a8.zip",
            mirrorUrls = listOf(
                "https://huggingface.co/ar-dev99/Real-ESRGAN-x4plus.tflite/resolve/main/Real-ESRGAN-x4plus.tflite",
                "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/real_esrgan_x4plus/releases/v0.70.0/real_esrgan_x4plus-tflite-float.zip"
            ),
            licenseNote = "BSD-3-Clause (xinntao / Qualcomm AI Hub)",
            backendNote = "Tiled TFLite / OpenCV fallback"
        )
    )

    fun modelById(modelId: String): AiDownloadableModel? = catalog.firstOrNull { it.id == modelId }

    fun getOptionalHfToken(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_HF_TOKEN, "")?.trim().orEmpty()

    fun saveOptionalHfToken(context: Context, token: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_HF_TOKEN, token.trim()).apply()
    }

    fun modelsRootDir(context: Context): File =
        File(context.applicationContext.filesDir, "ai_models").apply { mkdirs() }

    fun modelFile(context: Context, model: AiDownloadableModel): File =
        File(modelsRootDir(context), model.fileName)

    fun partFile(context: Context, model: AiDownloadableModel): File =
        File(modelsRootDir(context), "${model.fileName}.part")

    fun metaFile(context: Context, model: AiDownloadableModel): File =
        File(modelsRootDir(context), "${model.fileName}.meta")

    fun availableForProfile(profile: AiDeviceProfile): List<AiDownloadableModel> =
        catalog.filter { m ->
            when (m.kind) {
                LocalModelKind.LLM_LITERT -> profile.totalRamGb >= m.minTotalRamGb
                LocalModelKind.IMAGE_SD15 -> profile.totalRamGb >= m.minTotalRamGb
                LocalModelKind.UPSCALER_ESRGAN -> true
            }
        }

    fun isDownloaded(context: Context, model: AiDownloadableModel): Boolean {
        val f = modelFile(context, model)
        return f.exists() && f.isFile && f.length() > 256L * 1024L
    }

    fun downloadedFileFor(context: Context, modelId: String): File? {
        val m = modelById(modelId) ?: return null
        val f = modelFile(context, m)
        return if (isDownloaded(context, m)) f else null
    }

    fun getVerifiedSha256(context: Context, modelId: String): String {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VERIFIED_HASHES, "{}") ?: "{}"
        return runCatching { JSONObject(raw).optString(modelId, "") }.getOrDefault("")
    }

    private fun saveVerifiedSha256(context: Context, modelId: String, sha: String) {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(sp.getString(KEY_VERIFIED_HASHES, "{}") ?: "{}") }
            .getOrElse { JSONObject() }
        obj.put(modelId, sha)
        sp.edit().putString(KEY_VERIFIED_HASHES, obj.toString()).apply()
    }

    fun deleteModel(context: Context, model: AiDownloadableModel): Boolean {
        requestStop(context, model.id)
        val f = modelFile(context, model)
        cleanupPartAndMeta(context, model)
        val ok = !f.exists() || f.delete()
        _modelsRevision.update { it + 1 }
        return ok
    }

    fun isDownloading(modelId: String): Boolean =
        activeHandles[modelId]?.job?.isActive == true

    fun restorePausedStates(context: Context) {
        val appCtx = context.applicationContext
        val restored = HashMap<String, ModelDownloadProgress>()
        for (model in catalog) {
            if (isDownloaded(appCtx, model)) {
                cleanupPartAndMeta(appCtx, model)
                continue
            }
            if (activeHandles[model.id]?.job?.isActive == true) continue
            val existingUi = _activeDownloads.value[model.id]
            if (existingUi != null && existingUi.state == ModelDownloadState.PAUSED) continue

            val part = partFile(appCtx, model)
            val meta = readMeta(metaFile(appCtx, model))
            if (part.exists() && meta != null) {
                val tot = meta.totalBytes.takeIf { it > 0L } ?: model.sizeBytes
                val dl = computeDownloadedFromMeta(meta, part).coerceIn(0L, tot)
                if (dl > 0L || meta.paused) {
                    val frac = (dl.toFloat() / tot.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
                    restored[model.id] = ModelDownloadProgress(
                        modelId = model.id,
                        progress = frac,
                        statusText = formatPausedStatus(dl, tot, frac),
                        downloadedBytes = dl,
                        totalBytes = tot,
                        speedBytesPerSec = 0.0,
                        state = ModelDownloadState.PAUSED
                    )
                }
            }
        }
        if (restored.isNotEmpty()) {
            _activeDownloads.update { current ->
                val merged = current.toMutableMap()
                for ((id, prog) in restored) {
                    if (id !in merged || merged[id]?.state == ModelDownloadState.PAUSED) {
                        merged[id] = prog
                    }
                }
                merged
            }
        }
    }

    fun requestPause(context: Context, modelId: String) {
        val appCtx = context.applicationContext
        val handle = activeHandles[modelId]
        if (handle != null && handle.job.isActive) {
            handle.pauseRequested.set(true)
            handle.job.cancel()
        } else {
            val model = modelById(modelId) ?: return
            val part = partFile(appCtx, model)
            val meta = readMeta(metaFile(appCtx, model))
            if (meta != null && part.exists()) {
                writeMeta(metaFile(appCtx, model), meta.copy(paused = true, updatedAtMs = System.currentTimeMillis()))
                val tot = meta.totalBytes.takeIf { it > 0L } ?: model.sizeBytes
                val dl = computeDownloadedFromMeta(meta, part).coerceIn(0L, tot)
                val frac = (dl.toFloat() / tot.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
                _activeDownloads.update {
                    it + (modelId to ModelDownloadProgress(
                        modelId = modelId,
                        progress = frac,
                        statusText = formatPausedStatus(dl, tot, frac),
                        downloadedBytes = dl,
                        totalBytes = tot,
                        speedBytesPerSec = 0.0,
                        state = ModelDownloadState.PAUSED
                    ))
                }
            }
        }
    }

    fun requestStop(context: Context, modelId: String) {
        val appCtx = context.applicationContext
        val handle = activeHandles.remove(modelId)
        if (handle != null) {
            handle.stopRequested.set(true)
            handle.job.cancel()
        }
        modelById(modelId)?.let { cleanupPartAndMeta(appCtx, it) }
        clearProgress(modelId)
    }

    private fun cleanupPartAndMeta(context: Context, model: AiDownloadableModel) {
        runCatching { partFile(context, model).takeIf { it.exists() }?.delete() }
        runCatching { metaFile(context, model).takeIf { it.exists() }?.delete() }
        runCatching {
            val tmpMeta = File(modelsRootDir(context), "${model.fileName}.meta.tmp")
            if (tmpMeta.exists()) tmpMeta.delete()
        }
    }

    private fun isRedirectCode(code: Int): Boolean =
        code == 301 || code == 302 || code == 303 || code == 307 || code == 308

    private fun openFollowingRedirects(
        startUrl: String,
        method: String,
        rangeHeader: String? = null,
        hfToken: String = ""
    ): Pair<HttpURLConnection, String> {
        var currentUrl = startUrl
        var redirects = 0
        while (true) {
            val urlObj = URL(currentUrl)
            val hc = (urlObj.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = 25_000
                readTimeout = if (method == "HEAD") 20_000 else 45_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept-Encoding", "identity")
                if (hfToken.isNotBlank() && urlObj.host.endsWith("huggingface.co", ignoreCase = true)) {
                    setRequestProperty("Authorization", "Bearer $hfToken")
                }
                if (!rangeHeader.isNullOrBlank()) {
                    setRequestProperty("Range", rangeHeader)
                }
            }
            val code = hc.responseCode
            if (isRedirectCode(code) && redirects < 10) {
                val loc = hc.getHeaderField("Location")
                hc.disconnect()
                if (loc.isNullOrBlank()) {
                    throw IllegalStateException("Redirect (HTTP $code) missing Location header")
                }
                currentUrl = URL(urlObj, loc).toString()
                redirects++
            } else {
                return hc to currentUrl
            }
        }
    }

    private fun formatHttpError(code: Int, respMsg: String?, errBody: String): String {
        val reason = when (code) {
            401, 403 -> "Access denied or gated model (HTTP $code)"
            404 -> "File not found on mirror (HTTP 404)"
            416 -> "Resume range invalid (HTTP 416)"
            429 -> "Rate limited (HTTP 429)"
            else -> respMsg?.takeIf { it.isNotBlank() } ?: "Server error"
        }
        val bodySnippet = errBody.trim().take(120)
        return if (bodySnippet.isNotBlank() && !bodySnippet.startsWith("<")) {
            "HTTP $code: $reason — $bodySnippet"
        } else {
            "HTTP $code: $reason"
        }
    }

    private fun formatDownloadingStatus(downloaded: Long, total: Long, speedBytesPerSec: Double): String {
        val dlMb = downloaded / (1024.0 * 1024.0)
        val totMb = total / (1024.0 * 1024.0)
        val speedMb = speedBytesPerSec / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f / %.1f MB • %.1f MB/s", dlMb, totMb, speedMb)
    }

    private fun formatPausedStatus(downloaded: Long, total: Long, frac: Float): String {
        val dlMb = downloaded / (1024.0 * 1024.0)
        val totMb = total / (1024.0 * 1024.0)
        val pct = (frac * 100f).toInt().coerceIn(0, 99)
        return String.format(Locale.US, "Paused • %.1f / %.1f MB (%d%%)", dlMb, totMb, pct)
    }

    private fun computeDownloadedFromMeta(meta: DownloadMeta, partFile: File): Long {
        if (meta.isMultiPart && meta.segments.isNotEmpty()) {
            return meta.segments.sumOf { (it.cursor - it.start).coerceAtLeast(0L) }
        }
        return if (partFile.exists()) maxOf(meta.singleCursor, partFile.length()) else meta.singleCursor
    }

    private fun readMeta(metaFile: File): DownloadMeta? {
        if (!metaFile.exists() || !metaFile.isFile) return null
        return runCatching {
            val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
            val segArr = obj.optJSONArray("segments")
            val segments = ArrayList<SegmentCheckpoint>()
            if (segArr != null) {
                for (i in 0 until segArr.length()) {
                    val s = segArr.optJSONObject(i) ?: continue
                    segments.add(
                        SegmentCheckpoint(
                            start = s.getLong("start"),
                            end = s.getLong("end"),
                            cursor = s.getLong("cursor")
                        )
                    )
                }
            }
            DownloadMeta(
                modelId = obj.optString("modelId", ""),
                candidateUrl = obj.optString("candidateUrl", ""),
                resolvedUrl = obj.optString("resolvedUrl", ""),
                totalBytes = obj.optLong("totalBytes", -1L),
                acceptsRanges = obj.optBoolean("acceptsRanges", false),
                isMultiPart = obj.optBoolean("isMultiPart", false),
                paused = obj.optBoolean("paused", false),
                singleCursor = obj.optLong("singleCursor", 0L),
                segments = segments,
                updatedAtMs = obj.optLong("updatedAtMs", 0L)
            )
        }.getOrNull()
    }

    private fun writeMeta(metaFile: File, meta: DownloadMeta) {
        synchronized(metaWriteLock) {
            runCatching {
                metaFile.parentFile?.mkdirs()
                val obj = JSONObject().apply {
                    put("modelId", meta.modelId)
                    put("candidateUrl", meta.candidateUrl)
                    put("resolvedUrl", meta.resolvedUrl)
                    put("totalBytes", meta.totalBytes)
                    put("acceptsRanges", meta.acceptsRanges)
                    put("isMultiPart", meta.isMultiPart)
                    put("paused", meta.paused)
                    put("singleCursor", meta.singleCursor)
                    put("updatedAtMs", meta.updatedAtMs)
                    val arr = JSONArray()
                    for (seg in meta.segments) {
                        arr.put(JSONObject().apply {
                            put("start", seg.start)
                            put("end", seg.end)
                            put("cursor", seg.cursor)
                        })
                    }
                    put("segments", arr)
                }
                val tmp = File(metaFile.parentFile, "${metaFile.name}.tmp")
                tmp.writeText(obj.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(metaFile)) {
                    tmp.copyTo(metaFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    private suspend fun probeUrl(
        candidateUrl: String,
        hfToken: String
    ): Triple<String, Long, Boolean> {
        var resolvedUrl = candidateUrl
        var total = -1L
        var acceptsRange = false

        val (headConn, headFinalUrl) = openFollowingRedirects(candidateUrl, "HEAD", hfToken = hfToken)
        try {
            resolvedUrl = headFinalUrl
            val hCode = headConn.responseCode
            if (hCode in 200..299) {
                total = headConn.contentLengthLong
                acceptsRange = (headConn.getHeaderField("Accept-Ranges") ?: "").contains("bytes", ignoreCase = true)
            } else if (hCode == 404 || hCode == 401 || hCode == 403) {
                val errBody = runCatching { headConn.errorStream?.bufferedReader()?.readText()?.take(160) }.getOrNull().orEmpty()
                throw IllegalStateException(formatHttpError(hCode, headConn.responseMessage, errBody))
            }
        } finally {
            headConn.disconnect()
        }

        if (total <= 0L || !acceptsRange) {
            val (probeConn, probeFinalUrl) = openFollowingRedirects(resolvedUrl, "GET", "bytes=0-0", hfToken = hfToken)
            try {
                resolvedUrl = probeFinalUrl
                val pCode = probeConn.responseCode
                val cr = probeConn.getHeaderField("Content-Range").orEmpty()
                if (pCode == 206 && cr.contains("/")) {
                    val crTotal = cr.substringAfterLast('/').toLongOrNull() ?: -1L
                    if (crTotal > 0L) total = crTotal
                    acceptsRange = true
                } else if (pCode in 200..299) {
                    if (total <= 0L) total = probeConn.contentLengthLong
                    acceptsRange = acceptsRange ||
                        (probeConn.getHeaderField("Accept-Ranges") ?: "").contains("bytes", ignoreCase = true)
                } else if (pCode >= 400 && pCode != 416) {
                    val errBody = runCatching { probeConn.errorStream?.bufferedReader()?.readText()?.take(160) }.getOrNull().orEmpty()
                    throw IllegalStateException(formatHttpError(pCode, probeConn.responseMessage, errBody))
                }
            } finally {
                probeConn.disconnect()
            }
        }

        return Triple(resolvedUrl, total, acceptsRange)
    }

    private suspend fun downloadSingleStream(
        candidateUrl: String,
        resolvedUrl: String,
        model: AiDownloadableModel,
        partFile: File,
        metaFile: File,
        totalHint: Long,
        acceptsRange: Boolean,
        initialContiguousBytes: Long,
        hfToken: String,
        handle: ActiveDownloadHandle,
        onProgressUpdate: (ModelDownloadProgress) -> Unit
    ) {
        var existingPart = if (acceptsRange && partFile.exists() && partFile.length() > 0L) {
            if (initialContiguousBytes in 1L until totalHint) {
                // Truncate sparse multipart tail cleanly if falling back from multipart
                runCatching { RandomAccessFile(partFile, "rw").use { it.setLength(initialContiguousBytes) } }
                initialContiguousBytes
            } else if (totalHint <= 0L || partFile.length() < totalHint) {
                partFile.length()
            } else {
                partFile.delete()
                0L
            }
        } else {
            if (partFile.exists()) partFile.delete()
            0L
        }

        var connPair = openFollowingRedirects(
            startUrl = resolvedUrl,
            method = "GET",
            rangeHeader = if (existingPart > 0L) "bytes=$existingPart-" else null,
            hfToken = hfToken
        )
        var conn = connPair.first
        var activeResolvedUrl = connPair.second
        var downloaded = existingPart
        var expectedTotal = if (totalHint > 0L) totalHint else model.sizeBytes

        try {
            var respCode = conn.responseCode
            if (respCode == 416 && existingPart > 0L) {
                conn.disconnect()
                partFile.delete()
                existingPart = 0L
                connPair = openFollowingRedirects(resolvedUrl, "GET", null, hfToken = hfToken)
                conn = connPair.first
                activeResolvedUrl = connPair.second
                respCode = conn.responseCode
            }
            if (respCode !in 200..299 && respCode != 206) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText()?.take(180) }.getOrNull().orEmpty()
                throw IllegalStateException(formatHttpError(respCode, conn.responseMessage, errBody))
            }
            val appending = (respCode == 206 && existingPart > 0L)
            if (!appending && existingPart > 0L && partFile.exists()) {
                partFile.delete()
                existingPart = 0L
            }
            expectedTotal = if (appending) {
                val rem = conn.contentLengthLong
                if (rem > 0L) existingPart + rem else expectedTotal
            } else {
                conn.contentLengthLong.takeIf { it > 0L } ?: expectedTotal
            }

            downloaded = if (appending) existingPart else 0L
            var lastReportMs = 0L
            var speedStartMs = SystemClock.uptimeMillis()
            var bytesInWindow = 0L
            var speedBytesPerSec = 0.0
            var bytesSinceMeta = 0L

            fun buildMeta(paused: Boolean) = DownloadMeta(
                modelId = model.id,
                candidateUrl = candidateUrl,
                resolvedUrl = activeResolvedUrl,
                totalBytes = expectedTotal,
                acceptsRanges = acceptsRange,
                isMultiPart = false,
                paused = paused,
                singleCursor = downloaded,
                segments = emptyList(),
                updatedAtMs = System.currentTimeMillis()
            )

            writeMeta(metaFile, buildMeta(paused = false))

            try {
                BufferedInputStream(conn.inputStream, BUFFER_BYTES).use { ins ->
                    FileOutputStream(partFile, appending).use { fos ->
                        val buf = ByteArray(BUFFER_BYTES)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = ins.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                            downloaded += n
                            bytesInWindow += n
                            bytesSinceMeta += n

                            if (bytesSinceMeta >= META_FLUSH_INTERVAL_BYTES) {
                                bytesSinceMeta = 0L
                                fos.flush()
                                writeMeta(metaFile, buildMeta(paused = false))
                            }

                            val now = SystemClock.uptimeMillis()
                            val dt = now - speedStartMs
                            if (dt >= 700L) {
                                val instant = bytesInWindow / (dt / 1000.0)
                                speedBytesPerSec = if (speedBytesPerSec <= 0.0) instant else (0.4 * instant + 0.6 * speedBytesPerSec)
                                speedStartMs = now
                                bytesInWindow = 0L
                            }
                            if (now - lastReportMs >= UI_UPDATE_INTERVAL_MS || downloaded >= expectedTotal) {
                                lastReportMs = now
                                val frac = (downloaded.toFloat() / expectedTotal.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
                                val prog = ModelDownloadProgress(
                                    modelId = model.id,
                                    progress = frac,
                                    statusText = formatDownloadingStatus(downloaded, expectedTotal, speedBytesPerSec),
                                    downloadedBytes = downloaded,
                                    totalBytes = expectedTotal,
                                    speedBytesPerSec = speedBytesPerSec,
                                    state = ModelDownloadState.DOWNLOADING
                                )
                                _activeDownloads.update { it + (model.id to prog) }
                                onProgressUpdate(prog)
                            }
                        }
                        fos.flush()
                    }
                }
            } catch (ce: CancellationException) {
                if (!handle.stopRequested.get()) {
                    writeMeta(metaFile, buildMeta(paused = true))
                    val frac = (downloaded.toFloat() / expectedTotal.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
                    val pausedProg = ModelDownloadProgress(
                        modelId = model.id,
                        progress = frac,
                        statusText = formatPausedStatus(downloaded, expectedTotal, frac),
                        downloadedBytes = downloaded,
                        totalBytes = expectedTotal,
                        speedBytesPerSec = 0.0,
                        state = ModelDownloadState.PAUSED
                    )
                    _activeDownloads.update { it + (model.id to pausedProg) }
                    onProgressUpdate(pausedProg)
                }
                throw ce
            }
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private suspend fun downloadMultiPart(
        candidateUrl: String,
        resolvedUrl: String,
        model: AiDownloadableModel,
        partFile: File,
        metaFile: File,
        totalBytes: Long,
        existingMeta: DownloadMeta?,
        hfToken: String,
        handle: ActiveDownloadHandle,
        onProgressUpdate: (ModelDownloadProgress) -> Unit
    ) {
        val numParts = if (totalBytes >= 32L * 1024L * 1024L) 6 else 4

        val canResumeSegments = existingMeta != null &&
            existingMeta.isMultiPart &&
            existingMeta.totalBytes == totalBytes &&
            existingMeta.segments.size == numParts &&
            partFile.exists() &&
            partFile.length() == totalBytes

        val segments: List<SegmentCheckpoint> = if (canResumeSegments) {
            existingMeta!!.segments
        } else {
            if (partFile.exists() && partFile.length() != totalBytes) {
                partFile.delete()
            }
            RandomAccessFile(partFile, "rw").use { it.setLength(totalBytes) }
            val chunkSize = totalBytes / numParts
            (0 until numParts).map { idx ->
                val s = idx * chunkSize
                val e = if (idx == numParts - 1) totalBytes - 1L else s + chunkSize - 1L
                SegmentCheckpoint(start = s, end = e, cursor = s)
            }
        }

        val cursors = AtomicLongArray(numParts)
        var initialDownloaded = 0L
        for (i in 0 until numParts) {
            val c = segments[i].cursor.coerceIn(segments[i].start, segments[i].end + 1L)
            cursors.set(i, c)
            initialDownloaded += (c - segments[i].start).coerceAtLeast(0L)
        }

        val downloadedAtomic = AtomicLong(initialDownloaded)
        val bytesSinceMetaAtomic = AtomicLong(0L)
        val lastReportMsAtomic = AtomicLong(0L)
        val speedWindowStartMs = AtomicLong(SystemClock.uptimeMillis())
        val bytesInSpeedWindow = AtomicLong(0L)
        val smoothedSpeedHolder = object { @Volatile var value = 0.0 }

        fun snapshotMeta(paused: Boolean): DownloadMeta {
            val segs = (0 until numParts).map { i ->
                SegmentCheckpoint(
                    start = segments[i].start,
                    end = segments[i].end,
                    cursor = cursors.get(i)
                )
            }
            return DownloadMeta(
                modelId = model.id,
                candidateUrl = candidateUrl,
                resolvedUrl = resolvedUrl,
                totalBytes = totalBytes,
                acceptsRanges = true,
                isMultiPart = true,
                paused = paused,
                singleCursor = cursors.get(0),
                segments = segs,
                updatedAtMs = System.currentTimeMillis()
            )
        }

        fun maybeEmitProgress(force: Boolean = false) {
            val now = SystemClock.uptimeMillis()
            val prev = lastReportMsAtomic.get()
            if (!force && now - prev < UI_UPDATE_INTERVAL_MS) return
            if (!force && !lastReportMsAtomic.compareAndSet(prev, now)) return

            val dl = downloadedAtomic.get().coerceIn(0L, totalBytes)
            val wStart = speedWindowStartMs.get()
            val dt = now - wStart
            if (dt >= 700L && speedWindowStartMs.compareAndSet(wStart, now)) {
                val wBytes = bytesInSpeedWindow.getAndSet(0L)
                val instant = wBytes / (dt / 1000.0)
                val prevSp = smoothedSpeedHolder.value
                smoothedSpeedHolder.value = if (prevSp <= 0.0) instant else (0.4 * instant + 0.6 * prevSp)
            }
            val curSpeed = smoothedSpeedHolder.value
            val frac = (dl.toFloat() / totalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
            val prog = ModelDownloadProgress(
                modelId = model.id,
                progress = frac,
                statusText = formatDownloadingStatus(dl, totalBytes, curSpeed),
                downloadedBytes = dl,
                totalBytes = totalBytes,
                speedBytesPerSec = curSpeed,
                state = ModelDownloadState.DOWNLOADING
            )
            _activeDownloads.update { it + (model.id to prog) }
            onProgressUpdate(prog)
        }

        writeMeta(metaFile, snapshotMeta(paused = false))
        maybeEmitProgress(force = true)

        try {
            coroutineScope {
                (0 until numParts).map { idx ->
                    val seg = segments[idx]
                    async(Dispatchers.IO) {
                        var attempt = 0
                        while (cursors.get(idx) <= seg.end) {
                            currentCoroutineContext().ensureActive()
                            attempt++
                            val curCursor = cursors.get(idx)
                            var conn: HttpURLConnection? = null
                            try {
                                conn = openFollowingRedirects(
                                    startUrl = resolvedUrl,
                                    method = "GET",
                                    rangeHeader = "bytes=$curCursor-${seg.end}",
                                    hfToken = hfToken
                                ).first
                                val code = conn.responseCode
                                if (code == 416 || code == 429 || code == 200) {
                                    throw ParallelRangeRejectedException(code, "Server rejected parallel range (HTTP $code)")
                                }
                                if (code != 206) {
                                    val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText()?.take(160) }.getOrNull().orEmpty()
                                    throw IllegalStateException(formatHttpError(code, conn.responseMessage, errBody))
                                }

                                RandomAccessFile(partFile, "rw").use { raf ->
                                    raf.seek(curCursor)
                                    BufferedInputStream(conn.inputStream, BUFFER_BYTES).use { ins ->
                                        val buf = ByteArray(BUFFER_BYTES)
                                        var localCursor = curCursor
                                        while (localCursor <= seg.end) {
                                            currentCoroutineContext().ensureActive()
                                            val n = ins.read(buf)
                                            if (n <= 0) break
                                            val remain = (seg.end - localCursor + 1L)
                                            val toWrite = minOf(n.toLong(), remain).toInt()
                                            if (toWrite <= 0) break
                                            raf.write(buf, 0, toWrite)
                                            localCursor += toWrite
                                            cursors.set(idx, localCursor)
                                            downloadedAtomic.addAndGet(toWrite.toLong())
                                            bytesInSpeedWindow.addAndGet(toWrite.toLong())

                                            val flushedCounter = bytesSinceMetaAtomic.addAndGet(toWrite.toLong())
                                            if (flushedCounter >= META_FLUSH_INTERVAL_BYTES) {
                                                bytesSinceMetaAtomic.set(0L)
                                                writeMeta(metaFile, snapshotMeta(paused = false))
                                            }
                                            maybeEmitProgress(force = false)
                                        }
                                    }
                                }
                                attempt = 0
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (rej: ParallelRangeRejectedException) {
                                throw rej
                            } catch (t: Throwable) {
                                if (attempt >= 3) throw t
                                delay(450L * attempt)
                            } finally {
                                runCatching { conn?.disconnect() }
                            }
                        }
                    }
                }.awaitAll()
            }
            writeMeta(metaFile, snapshotMeta(paused = false))
        } catch (ce: CancellationException) {
            if (!handle.stopRequested.get()) {
                writeMeta(metaFile, snapshotMeta(paused = true))
                val dl = downloadedAtomic.get().coerceIn(0L, totalBytes)
                val frac = (dl.toFloat() / totalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
                val pausedProg = ModelDownloadProgress(
                    modelId = model.id,
                    progress = frac,
                    statusText = formatPausedStatus(dl, totalBytes, frac),
                    downloadedBytes = dl,
                    totalBytes = totalBytes,
                    speedBytesPerSec = 0.0,
                    state = ModelDownloadState.PAUSED
                )
                _activeDownloads.update { it + (model.id to pausedProg) }
                onProgressUpdate(pausedProg)
            }
            throw ce
        } catch (rej: ParallelRangeRejectedException) {
            // Smooth fallback to single-stream Range resume preserving contiguous prefix from segment 0
            val contiguousPrefix = (cursors.get(0) - segments[0].start).coerceAtLeast(0L)
            downloadSingleStream(
                candidateUrl = candidateUrl,
                resolvedUrl = resolvedUrl,
                model = model,
                partFile = partFile,
                metaFile = metaFile,
                totalHint = totalBytes,
                acceptsRange = rej.httpCode != 200,
                initialContiguousBytes = if (rej.httpCode == 200) 0L else contiguousPrefix,
                hfToken = hfToken,
                handle = handle,
                onProgressUpdate = onProgressUpdate
            )
        }
    }

    suspend fun downloadModel(
        context: Context,
        model: AiDownloadableModel,
        onProgress: (Float, String) -> Unit = { _, _ -> },
        onDetailedProgress: (ModelDownloadProgress) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val profile = AiDeviceProfiler.probe(appCtx)
        if (profile.totalRamGb < model.minTotalRamGb && model.kind != LocalModelKind.UPSCALER_ESRGAN) {
            return@withContext Result.failure(
                IllegalStateException("Device RAM (${String.format(Locale.US, "%.1f", profile.totalRamGb)} GB) is below ${model.minTotalRamGb} GB minimum for ${model.name}.")
            )
        }

        val target = modelFile(appCtx, model)
        if (isDownloaded(appCtx, model)) {
            cleanupPartAndMeta(appCtx, model)
            clearProgress(model.id)
            return@withContext Result.success(target)
        }

        val part = partFile(appCtx, model)
        val meta = metaFile(appCtx, model)
        val existingMeta = readMeta(meta)
        val alreadyOnDisk = existingMeta?.let { computeDownloadedFromMeta(it, part) } ?: 0L
        val needMb = (((model.sizeBytes - alreadyOnDisk).coerceAtLeast(0L)) / (1024L * 1024L)) + 150L
        if (profile.freeStorageMb in 1 until needMb) {
            return@withContext Result.failure(
                IllegalStateException("Not enough free storage (${profile.freeStorageMb} MB free, need ~${needMb} MB).")
            )
        }

        val currentJob = currentCoroutineContext()[Job]!!
        val handle = ActiveDownloadHandle(currentJob)
        activeHandles.put(model.id, handle)?.let { prev ->
            prev.stopRequested.set(false)
            prev.job.cancel()
        }

        val hfToken = getOptionalHfToken(appCtx)
        val urls = (listOf(model.downloadUrl) + model.mirrorUrls).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val orderedUrls = if (existingMeta != null && existingMeta.candidateUrl in urls) {
            listOf(existingMeta.candidateUrl) + urls.filter { it != existingMeta.candidateUrl }
        } else {
            urls
        }

        fun pushState(prog: ModelDownloadProgress) {
            _activeDownloads.update { it + (model.id to prog) }
            onProgress(prog.progress, prog.statusText)
            onDetailedProgress(prog)
        }

        try {
            val initTotal = existingMeta?.totalBytes?.takeIf { it > 0L } ?: model.sizeBytes
            val initFrac = (alreadyOnDisk.toFloat() / initTotal.coerceAtLeast(1L).toFloat()).coerceIn(0.01f, 0.99f)
            pushState(
                ModelDownloadProgress(
                    modelId = model.id,
                    progress = initFrac,
                    statusText = if (alreadyOnDisk > 0L) "Resuming ${model.sizeLabel}..." else "Connecting (${model.sizeLabel})...",
                    downloadedBytes = alreadyOnDisk,
                    totalBytes = initTotal,
                    state = ModelDownloadState.DOWNLOADING
                )
            )

            var lastError: Throwable? = null
            var succeeded = false
            for ((idx, candidateUrl) in orderedUrls.withIndex()) {
                currentCoroutineContext().ensureActive()
                try {
                    if (idx > 0) {
                        cleanupPartAndMeta(appCtx, model)
                        pushState(
                            ModelDownloadProgress(
                                modelId = model.id,
                                progress = 0.01f,
                                statusText = "Trying mirror ${idx + 1}/${orderedUrls.size}...",
                                downloadedBytes = 0L,
                                totalBytes = model.sizeBytes,
                                state = ModelDownloadState.DOWNLOADING
                            )
                        )
                    }

                    val (resolvedUrl, probedTotal, acceptsRange) = probeUrl(candidateUrl, hfToken)
                    val total = if (probedTotal > 0L) probedTotal else model.sizeBytes

                    if (acceptsRange && total >= MULTIPART_MIN_BYTES) {
                        downloadMultiPart(
                            candidateUrl = candidateUrl,
                            resolvedUrl = resolvedUrl,
                            model = model,
                            partFile = part,
                            metaFile = meta,
                            totalBytes = total,
                            existingMeta = existingMeta?.takeIf { it.candidateUrl == candidateUrl },
                            hfToken = hfToken,
                            handle = handle,
                            onProgressUpdate = { prog ->
                                onProgress(prog.progress, prog.statusText)
                                onDetailedProgress(prog)
                            }
                        )
                    } else {
                        downloadSingleStream(
                            candidateUrl = candidateUrl,
                            resolvedUrl = resolvedUrl,
                            model = model,
                            partFile = part,
                            metaFile = meta,
                            totalHint = total,
                            acceptsRange = acceptsRange,
                            initialContiguousBytes = existingMeta?.takeIf { it.candidateUrl == candidateUrl }?.singleCursor ?: 0L,
                            hfToken = hfToken,
                            handle = handle,
                            onProgressUpdate = { prog ->
                                onProgress(prog.progress, prog.statusText)
                                onDetailedProgress(prog)
                            }
                        )
                    }
                    succeeded = true
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    lastError = t
                }
            }

            if (!succeeded) {
                throw lastError ?: IllegalStateException("All download mirrors failed.")
            }

            if (!part.exists() || part.length() < 64L * 1024L) {
                throw IllegalStateException("Downloaded file is incomplete or corrupt.")
            }

            val finalSize = part.length()
            pushState(
                ModelDownloadProgress(
                    modelId = model.id,
                    progress = 0.99f,
                    statusText = "Verifying SHA-256...",
                    downloadedBytes = finalSize,
                    totalBytes = finalSize,
                    state = ModelDownloadState.VERIFYING
                )
            )

            val actualSha = computeSha256(part)
            if (model.expectedSha256.isNotBlank() && !actualSha.equals(model.expectedSha256, ignoreCase = true)) {
                cleanupPartAndMeta(appCtx, model)
                throw IllegalStateException("SHA-256 verification failed for ${model.name}.")
            }

            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            meta.takeIf { it.exists() }?.delete()

            saveVerifiedSha256(appCtx, model.id, actualSha)
            clearProgress(model.id)
            _modelsRevision.update { it + 1 }
            onProgress(1f, "Ready (${actualSha.take(10)}...)")
            Result.success(target)
        } catch (ce: CancellationException) {
            if (handle.stopRequested.get()) {
                cleanupPartAndMeta(appCtx, model)
                clearProgress(model.id)
            }
            throw ce
        } catch (t: Throwable) {
            val existingNow = readMeta(meta)
            val dlNow = existingNow?.let { computeDownloadedFromMeta(it, part) } ?: 0L
            val totNow = existingNow?.totalBytes?.takeIf { it > 0L } ?: model.sizeBytes
            val errProg = ModelDownloadProgress(
                modelId = model.id,
                progress = (dlNow.toFloat() / totNow.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f),
                statusText = t.message ?: "Download failed",
                downloadedBytes = dlNow,
                totalBytes = totNow,
                state = ModelDownloadState.ERROR,
                errorMessage = t.message ?: "Download failed"
            )
            _activeDownloads.update { it + (model.id to errProg) }
            onDetailedProgress(errProg)
            Result.failure(t)
        } finally {
            activeHandles.remove(model.id, handle)
        }
    }

    private fun clearProgress(id: String) {
        _activeDownloads.update { it - id }
    }

    private suspend fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_BYTES)
        file.inputStream().use { ins ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(Locale.US, it) }
    }
}
