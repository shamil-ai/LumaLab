package org.lumalab.app.engine

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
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
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

enum class LocalModelKind {
    LLM_LITERT,
    IMAGE_SD15,
    UPSCALER_ESRGAN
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
    val statusText: String
)

/**
 * On-demand downloader & integrity manager for local AI weights stored cleanly in `filesDir/ai_models/`.
 * Zero AI weights are ever bundled inside the APK.
 */
object AiModelDownloader {

    private const val PREFS = "lumalab_ai_models_v2"
    private const val KEY_VERIFIED_HASHES = "verified_sha256_map"
    private const val KEY_HF_TOKEN = "optional_hf_token"
    private const val USER_AGENT = "LumaLab-Android/2.0"

    private val _activeDownloads = MutableStateFlow<Map<String, ModelDownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, ModelDownloadProgress>> = _activeDownloads.asStateFlow()

    private val _modelsRevision = MutableStateFlow(0)
    val modelsRevision: StateFlow<Int> = _modelsRevision.asStateFlow()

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
        val m = catalog.firstOrNull { it.id == modelId } ?: return null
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
        val f = modelFile(context, model)
        val part = File(f.parentFile, "${f.name}.part")
        runCatching { if (part.exists()) part.delete() }
        val ok = !f.exists() || f.delete()
        _modelsRevision.update { it + 1 }
        return ok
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
            else -> respMsg?.takeIf { it.isNotBlank() } ?: "Server error"
        }
        val bodySnippet = errBody.trim().take(120)
        return if (bodySnippet.isNotBlank() && !bodySnippet.startsWith("<")) {
            "HTTP $code: $reason — $bodySnippet"
        } else {
            "HTTP $code: $reason"
        }
    }

    private suspend fun downloadFromSingleUrl(
        candidateUrl: String,
        model: AiDownloadableModel,
        partFile: File,
        hfToken: String,
        onProgress: (Float, String) -> Unit
    ) {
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

        if (total <= 0L) {
            val (probeConn, probeFinalUrl) = openFollowingRedirects(resolvedUrl, "GET", "bytes=0-0", hfToken = hfToken)
            try {
                resolvedUrl = probeFinalUrl
                val pCode = probeConn.responseCode
                val cr = probeConn.getHeaderField("Content-Range").orEmpty()
                if (pCode == 206 && cr.contains("/")) {
                    total = cr.substringAfterLast('/').toLongOrNull() ?: -1L
                    acceptsRange = true
                } else if (pCode in 200..299) {
                    total = probeConn.contentLengthLong
                    acceptsRange = (probeConn.getHeaderField("Accept-Ranges") ?: "").contains("bytes", ignoreCase = true)
                } else if (pCode >= 400 && pCode != 416) {
                    val errBody = runCatching { probeConn.errorStream?.bufferedReader()?.readText()?.take(160) }.getOrNull().orEmpty()
                    throw IllegalStateException(formatHttpError(pCode, probeConn.responseMessage, errBody))
                }
            } finally {
                probeConn.disconnect()
            }
        }

        if (total <= 0L) total = model.sizeBytes

        var existingPart = if (partFile.exists() && acceptsRange && partFile.length() > 0L && partFile.length() < total) {
            partFile.length()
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
        try {
            var respCode = conn.responseCode
            if (respCode == 416 && existingPart > 0L) {
                conn.disconnect()
                partFile.delete()
                existingPart = 0L
                connPair = openFollowingRedirects(resolvedUrl, "GET", null, hfToken = hfToken)
                conn = connPair.first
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
            val expectedTotal = if (appending) {
                val rem = conn.contentLengthLong
                if (rem > 0L) existingPart + rem else total
            } else {
                conn.contentLengthLong.takeIf { it > 0L } ?: total
            }

            var downloaded = if (appending) existingPart else 0L
            var lastReportMs = 0L
            var speedStartMs = System.currentTimeMillis()
            var bytesInWindow = 0L
            var speedMbSec = 0.0

            BufferedInputStream(conn.inputStream, 65_536).use { ins ->
                FileOutputStream(partFile, appending).use { fos ->
                    val buf = ByteArray(65_536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = ins.read(buf)
                        if (n <= 0) break
                        fos.write(buf, 0, n)
                        downloaded += n
                        bytesInWindow += n
                        val now = System.currentTimeMillis()
                        val dt = now - speedStartMs
                        if (dt >= 700L) {
                            speedMbSec = (bytesInWindow / (1024.0 * 1024.0)) / (dt / 1000.0)
                            speedStartMs = now
                            bytesInWindow = 0L
                        }
                        if (now - lastReportMs >= 160L || downloaded >= expectedTotal) {
                            lastReportMs = now
                            val frac = (downloaded.toFloat() / expectedTotal.coerceAtLeast(1L).toFloat()).coerceIn(0f, 0.99f)
                            val dlMb = downloaded / (1024.0 * 1024.0)
                            val totMb = expectedTotal / (1024.0 * 1024.0)
                            val txt = String.format(Locale.US, "%.1f / %.1f MB (%.1f MB/s)", dlMb, totMb, speedMbSec)
                            updateProgress(model.id, frac, txt)
                            onProgress(frac, txt)
                        }
                    }
                    fos.flush()
                }
            }
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    suspend fun downloadModel(
        context: Context,
        model: AiDownloadableModel,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val profile = AiDeviceProfiler.probe(appCtx)
        if (profile.totalRamGb < model.minTotalRamGb && model.kind != LocalModelKind.UPSCALER_ESRGAN) {
            return@withContext Result.failure(
                IllegalStateException("Device RAM (${String.format(Locale.US, "%.1f", profile.totalRamGb)} GB) is below ${model.minTotalRamGb} GB minimum for ${model.name}.")
            )
        }
        val needMb = (model.sizeBytes / (1024L * 1024L)) + 150L
        if (profile.freeStorageMb in 1 until needMb) {
            return@withContext Result.failure(
                IllegalStateException("Not enough free storage (${profile.freeStorageMb} MB free, need ~${needMb} MB).")
            )
        }

        val target = modelFile(appCtx, model)
        val partFile = File(target.parentFile, "${target.name}.part")
        val hfToken = getOptionalHfToken(appCtx)
        val urls = (listOf(model.downloadUrl) + model.mirrorUrls).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        try {
            updateProgress(model.id, 0.01f, "Resolving ${model.sizeLabel} download...")
            onProgress(0.01f, "Resolving download...")

            var lastError: Throwable? = null
            var succeeded = false
            for ((idx, candidateUrl) in urls.withIndex()) {
                currentCoroutineContext().ensureActive()
                try {
                    if (idx > 0) {
                        if (partFile.exists()) partFile.delete()
                        updateProgress(model.id, 0.01f, "Trying mirror ${idx + 1}/${urls.size}...")
                        onProgress(0.01f, "Trying mirror ${idx + 1}/${urls.size}...")
                    }
                    downloadFromSingleUrl(candidateUrl, model, partFile, hfToken, onProgress)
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

            if (!partFile.exists() || partFile.length() < 64L * 1024L) {
                throw IllegalStateException("Downloaded file is incomplete or corrupt.")
            }

            updateProgress(model.id, 0.99f, "Verifying SHA-256...")
            onProgress(0.99f, "Verifying SHA-256...")
            val actualSha = computeSha256(partFile)
            if (model.expectedSha256.isNotBlank() && !actualSha.equals(model.expectedSha256, ignoreCase = true)) {
                runCatching { partFile.delete() }
                throw IllegalStateException("SHA-256 verification failed for ${model.name}.")
            }
            if (target.exists()) target.delete()
            if (!partFile.renameTo(target)) {
                partFile.copyTo(target, overwrite = true)
                partFile.delete()
            }
            saveVerifiedSha256(appCtx, model.id, actualSha)
            clearProgress(model.id)
            _modelsRevision.update { it + 1 }
            onProgress(1f, "Ready (${actualSha.take(10)}...)")
            Result.success(target)
        } catch (ce: CancellationException) {
            clearProgress(model.id)
            throw ce
        } catch (t: Throwable) {
            clearProgress(model.id)
            Result.failure(t)
        }
    }

    private fun updateProgress(id: String, p: Float, msg: String) {
        _activeDownloads.update { it + (id to ModelDownloadProgress(id, p, msg)) }
    }

    private fun clearProgress(id: String) {
        _activeDownloads.update { it - id }
    }

    private suspend fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(65_536)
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
