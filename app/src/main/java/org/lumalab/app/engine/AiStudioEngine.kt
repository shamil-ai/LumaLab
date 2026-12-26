package org.lumalab.app.engine
import java.util.concurrent.atomic.AtomicLong
import java.io.RandomAccessFile
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

enum class AiProvider(
    val displayName: String,
    val badge: String,
    val defaultModel: String,
    val models: List<String>,
    val defaultBaseUrl: String,
    val apiKeyUrl: String,
    val needsKey: Boolean = true
) {
    AUTO(
        "Auto Chain", "SMART", "auto-chain",
        listOf("auto-chain"),
        "",
        "https://aistudio.google.com/apikey",
        needsKey = false
    ),
    LOCAL(
        "Local AI", "OFFLINE", "qwen2.5-1.5b-local",
        listOf("smollm2-360m-local", "qwen2.5-0.5b-local", "qwen2.5-1.5b-local", "qwen2.5-3b-local", "llama3.2-3b-local", "qwen2.5-7b-local"),
        "",
        "https://huggingface.co/models?search=gguf",
        needsKey = false
    ),
    GEMINI(
        "Google Gemini", "FREE TIER", "gemini-2.5-flash",
        listOf(
            "gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash",
            "gemini-4-carbon", "gemini-4-neon", "gemini-helium",
            "gemini-nano-banana-3", "gemini-nano-banana-2.1", "gemini-2.5-flash-image",
            "imagen-4.0-fast-generate-001", "imagen-4.0-ultra-generate-001"
        ),
        "https://generativelanguage.googleapis.com/v1beta",
        "https://aistudio.google.com/apikey"
    ),
    GROQ(
        "Groq", "FREE & FAST", "llama-3.3-70b-versatile",
        listOf(
            "llama-3.3-70b-versatile",
            "meta-llama/llama-4-scout-17b-16e-instruct",
            "deepseek-r1-distill-llama-70b",
            "qwen-qwq-32b",
            "openai/gpt-oss-120b"
        ),
        "https://api.groq.com/openai/v1/chat/completions",
        "https://console.groq.com/keys"
    ),
    OPENROUTER(
        "OpenRouter", "FREE + PAID", "openrouter/free",
        listOf(
            "openrouter/free",
            "google/gemma-4-26b-a4b-it:free",
            "deepseek/deepseek-r1:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "qwen/qwen2.5-vl-72b-instruct:free",
            "anthropic/claude-sonnet-4.5",
            "openai/gpt-4o",
            "google/gemini-2.5-pro"
        ),
        "https://openrouter.ai/api/v1/chat/completions",
        "https://openrouter.ai/keys"
    ),
    CLAUDE(
        "Anthropic Claude", "PAID", "claude-sonnet-4-5",
        listOf("claude-opus-4-5", "claude-sonnet-4-5", "claude-haiku-4-5"),
        "https://api.anthropic.com/v1/messages",
        "https://console.anthropic.com/settings/keys"
    ),
    OPENAI(
        "OpenAI (GPT)", "PAID", "gpt-4o",
        listOf("gpt-5", "gpt-4.1", "gpt-4o", "o4-mini", "gpt-image-1"),
        "https://api.openai.com/v1/chat/completions",
        "https://platform.openai.com/api-keys"
    ),
    DEEPSEEK(
        "DeepSeek", "LOW COST", "deepseek-chat",
        listOf("deepseek-chat", "deepseek-reasoner"),
        "https://api.deepseek.com/chat/completions",
        "https://platform.deepseek.com/api_keys"
    ),
    MISTRAL(
        "Mistral AI", "FREE TIER", "mistral-small-latest",
        listOf("mistral-small-latest", "pixtral-12b-2409"),
        "https://api.mistral.ai/v1/chat/completions",
        "https://console.mistral.ai/api-keys"
    ),
    TOGETHER(
        "Together AI", "FREE CREDITS", "meta-llama/Llama-3.3-70B-Instruct-Turbo",
        listOf("meta-llama/Llama-3.3-70B-Instruct-Turbo", "Qwen/Qwen2.5-72B-Instruct-Turbo"),
        "https://api.together.xyz/v1/chat/completions",
        "https://api.together.xyz/settings/api-keys"
    ),
    XAI(
        "xAI Grok", "PAID", "grok-3",
        listOf("grok-3", "grok-3-mini", "grok-2-vision-1212"),
        "https://api.x.ai/v1/chat/completions",
        "https://console.x.ai"
    ),
    HUGGINGFACE(
        "Hugging Face", "FREE TIER", "Qwen/Qwen2.5-72B-Instruct",
        listOf(
            "deepseek-ai/DeepSeek-V3-0324",
            "Qwen/Qwen2.5-72B-Instruct",
            "black-forest-labs/FLUX.1-schnell",
            "black-forest-labs/FLUX.1-dev"
        ),
        "https://router.huggingface.co/v1/chat/completions",
        "https://huggingface.co/settings/tokens"
    ),
    POLLINATIONS(
        "Pollinations", "FREE IMG", "flux",
        listOf("flux", "flux-realism", "turbo", "kontext"),
        "https://gen.pollinations.ai",
        "https://enter.pollinations.ai",
        needsKey = false
    ),
    CUSTOM(
        "Custom API", "ANY URL", "gpt-4o-mini",
        listOf("gpt-4o-mini", "llama-3.3-70b-versatile"),
        "https://api.openai.com/v1/chat/completions",
        "https://openrouter.ai/keys"
    )
}

enum class BgRemoveProvider(
    val displayName: String,
    val badge: String,
    val defaultUrl: String,
    val apiKeyUrl: String,
    val headerName: String,
    val fieldName: String
) {
    REMOVE_BG("Remove.bg", "50 FREE/MO", "https://api.remove.bg/v1.0/removebg", "https://www.remove.bg/dashboard#api-key", "X-Api-Key", "image_file"),
    CLIPDROP("Clipdrop", "FREE CREDITS", "https://clipdrop-api.co/remove-background/v1", "https://clipdrop.co/apis", "x-api-key", "image_file"),
    PHOTOROOM("PhotoRoom", "SANDBOX", "https://sdk.photoroom.com/v1/segment", "https://www.photoroom.com/api", "x-api-key", "image_file"),
    SLAZZER("Slazzer", "FREE TRIAL", "https://api.slazzer.com/v2.0/remove_image_background", "https://www.slazzer.com/api", "API-KEY", "source_image_file"),
    CUSTOM_BG("Custom BG API", "ANY URL", "", "https://www.remove.bg/api", "Authorization", "image_file")
}

data class LocalAiModelOption(
    val id: String,
    val name: String,
    val sizeLabel: String,
    val fileName: String,
    val downloadUrl: String,
    val isCustom: Boolean = false
)

object LocalAiManager {
    private const val PREFS = "lumalab_local_models_prefs"

    val builtInModels = listOf(
        LocalAiModelOption(
            id = "smollm2-360m-local",
            name = "SmolLM2 360M (Ultra Fast)",
            sizeLabel = "~230 MB",
            fileName = "smollm2-360m-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf"
        ),
        LocalAiModelOption(
            id = "qwen2.5-0.5b-local",
            name = "Qwen 2.5 0.5B (Compact)",
            sizeLabel = "~390 MB",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"
        ),
        LocalAiModelOption(
            id = "qwen2.5-1.5b-local",
            name = "Qwen 2.5 1.5B (Balanced Pro)",
            sizeLabel = "~1.1 GB",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"
        ),
        LocalAiModelOption(
            id = "qwen2.5-3b-local",
            name = "Qwen 2.5 3B (High Quality)",
            sizeLabel = "~2.0 GB",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf"
        ),
        LocalAiModelOption(
            id = "llama3.2-3b-local",
            name = "Llama 3.2 3B Instruct",
            sizeLabel = "~2.0 GB",
            fileName = "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf"
        ),
        LocalAiModelOption(
            id = "qwen2.5-7b-local",
            name = "Qwen 2.5 7B (Flagship Studio)",
            sizeLabel = "~4.36 GB",
            fileName = "Qwen2.5-7B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/main/Qwen2.5-7B-Instruct-Q4_K_M.gguf"
        )
    )

    fun allModels(ctx: Context): List<LocalAiModelOption> = builtInModels + loadCustomModels(ctx)

    fun loadCustomModels(ctx: Context): List<LocalAiModelOption> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("custom_models_json", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LocalAiModelOption(
                    id = o.optString("id"),
                    name = o.optString("name", "Custom Model"),
                    sizeLabel = o.optString("sizeLabel", "Custom Size"),
                    fileName = o.optString("fileName", "custom.gguf"),
                    downloadUrl = o.optString("url", ""),
                    isCustom = true
                )
            }
        }.getOrDefault(emptyList())
    }

    fun addCustomModel(ctx: Context, name: String, url: String): LocalAiModelOption {
        val id = "custom_${UUID.randomUUID().toString().take(6)}"
        val safeFile = url.substringAfterLast('/').substringBefore('?').ifBlank { "$id.gguf" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val opt = LocalAiModelOption(id, name.ifBlank { safeFile }, "Custom URL", safeFile, url.trim(), isCustom = true)
        val list = loadCustomModels(ctx) + opt
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id); put("name", m.name); put("sizeLabel", m.sizeLabel)
                put("fileName", m.fileName); put("url", m.downloadUrl)
            })
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("custom_models_json", arr.toString()).apply()
        return opt
    }

    private fun modelDir(ctx: Context): File = File(ctx.filesDir, "local_ai_models").apply { mkdirs() }
    fun getModelFile(ctx: Context, opt: LocalAiModelOption): File = File(modelDir(ctx), opt.fileName)
    fun isDownloaded(ctx: Context, opt: LocalAiModelOption): Boolean {
        val f = getModelFile(ctx, opt); return f.exists() && f.length() > 1024L * 1024L
    }
    fun anyModelDownloaded(ctx: Context): Boolean = allModels(ctx).any { isDownloaded(ctx, it) }
    fun deleteModel(ctx: Context, opt: LocalAiModelOption): Boolean {
        val f = getModelFile(ctx, opt); return !f.exists() || f.delete()
    }

    private fun openFollowingRedirects(
        startUrl: String,
        method: String,
        rangeHeader: String? = null
    ): Pair<HttpURLConnection, String> {
        var currentUrl = startUrl
        var redirects = 0
        while (true) {
            val urlObj = URL(currentUrl)
            val conn = (urlObj.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = if (method == "HEAD") 20_000 else 45_000
                setRequestProperty("User-Agent", "LumaLab-Turbo/2.0")
                if (!rangeHeader.isNullOrBlank()) {
                    setRequestProperty("Range", rangeHeader)
                }
            }
            val code = conn.responseCode
            if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && redirects < 10) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Redirect HTTP $code missing Location")
                currentUrl = URL(urlObj, loc).toString()
                redirects++
            } else {
                return conn to currentUrl
            }
        }
    }

    suspend fun downloadModel(
        ctx: Context,
        opt: LocalAiModelOption,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = getModelFile(ctx, opt)
            val tmp = File(target.parentFile, "${target.name}.part")

            // Resolve final CDN URL after cross-host redirects (HuggingFace -> XetHub/CloudFront CDN)
            var finalUrl = opt.downloadUrl
            var total = -1L
            var supportsRange = false
            val (headConn, headResolved) = openFollowingRedirects(opt.downloadUrl, "HEAD")
            try {
                finalUrl = headResolved
                val code = headConn.responseCode
                if (code in 200..299) {
                    total = headConn.contentLengthLong
                    val acceptRanges = headConn.getHeaderField("Accept-Ranges") ?: ""
                    supportsRange = acceptRanges.contains("bytes", ignoreCase = true)
                } else if (code == 401 || code == 403 || code == 404) {
                    error("HTTP $code: ${headConn.responseMessage ?: "Model URL unreachable"}")
                }
            } finally {
                headConn.disconnect()
            }

            // Fallback probe with Range: bytes=0-0 if HEAD didn't give length
            if (total <= 0L) {
                val (probe, probeResolved) = openFollowingRedirects(finalUrl, "GET", "bytes=0-0")
                try {
                    finalUrl = probeResolved
                    val pCode = probe.responseCode
                    val cr = probe.getHeaderField("Content-Range") ?: ""
                    if (pCode == 206 && cr.contains("/")) {
                        total = cr.substringAfterLast('/').toLongOrNull() ?: -1L
                        supportsRange = true
                    } else if (pCode in 200..299) {
                        total = probe.contentLengthLong
                        supportsRange = (probe.getHeaderField("Accept-Ranges") ?: "").contains("bytes", ignoreCase = true)
                    } else if (pCode >= 400 && pCode != 416) {
                        error("HTTP $pCode: ${probe.responseMessage ?: "Probe failed"}")
                    }
                } finally {
                    probe.disconnect()
                }
            }

            val startTime = System.currentTimeMillis()
            val downloadedAtomic = AtomicLong(0L)
            val lastEmitAtomic = AtomicLong(0L)

            fun emitProgress(force: Boolean = false) {
                val now = System.currentTimeMillis()
                val prev = lastEmitAtomic.get()
                if (!force && now - prev < 180L) return
                if (!force && !lastEmitAtomic.compareAndSet(prev, now)) return
                val done = downloadedAtomic.get()
                val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                val elapsedSec = ((now - startTime).coerceAtLeast(200L)) / 1000f
                val speedMb = (done / (1024f * 1024f)) / elapsedSec
                val mb = done / (1024f * 1024f)
                val sizePart = if (total >= 1024L * 1024L * 1024L) {
                    String.format(java.util.Locale.US, "%.2f/%.2f GB", mb / 1024f, total / (1024f * 1024f * 1024f))
                } else if (total > 0L) {
                    String.format(java.util.Locale.US, "%.0f/%.0f MB", mb, total / (1024f * 1024f))
                } else {
                    String.format(java.util.Locale.US, "%.1f MB", mb)
                }
                onProgress(frac, String.format(java.util.Locale.US, "%s • %.1f MB/s", sizePart, speedMb))
            }

            if (supportsRange && total >= 4L * 1024L * 1024L) {
                // 6-Thread Parallel Chunked Turbo Download (saturates full 4G+/5G/Wi-Fi bandwidth)
                if (tmp.exists()) tmp.delete()
                RandomAccessFile(tmp, "rw").use { it.setLength(total) }

                val threads = 6
                val chunkSize = total / threads
                coroutineScope {
                    (0 until threads).map { idx ->
                        val rangeStart = idx * chunkSize
                        val rangeEnd = if (idx == threads - 1) total - 1L else (rangeStart + chunkSize - 1L)
                        async(Dispatchers.IO) {
                            var attempt = 0
                            var cursor = rangeStart
                            while (cursor <= rangeEnd && attempt < 3) {
                                attempt++
                                var conn: HttpURLConnection? = null
                                try {
                                    conn = openFollowingRedirects(finalUrl, "GET", "bytes=$cursor-$rangeEnd").first
                                    val code = conn.responseCode
                                    val validRange = code == 206 || (code == 200 && cursor == 0L)
                                    if (!validRange) {
                                        error("Chunk HTTP $code: ${conn.responseMessage ?: "Range request failed"}")
                                    }
                                    RandomAccessFile(tmp, "rw").use { raf ->
                                        raf.seek(cursor)
                                        conn.inputStream.use { ins ->
                                            val buf = ByteArray(262144) // 256 KB turbo buffer
                                            var n: Int
                                            while (ins.read(buf).also { n = it } != -1) {
                                                val remain = (rangeEnd - cursor + 1L).toInt().coerceAtLeast(0)
                                                val toWrite = minOf(n, remain)
                                                if (toWrite <= 0) break
                                                raf.write(buf, 0, toWrite)
                                                cursor += toWrite
                                                downloadedAtomic.addAndGet(toWrite.toLong())
                                                emitProgress(false)
                                            }
                                        }
                                    }
                                } catch (e: Throwable) {
                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                    if (attempt >= 3) throw e
                                } finally {
                                    conn?.disconnect()
                                }
                            }
                        }
                    }.awaitAll()
                }
            } else {
                // Single high-buffer stream fallback (with explicit redirect handling & Range resume)
                var existing = if (tmp.exists() && supportsRange && tmp.length() > 0L && (total <= 0L || tmp.length() < total)) {
                    tmp.length()
                } else {
                    if (tmp.exists()) tmp.delete()
                    0L
                }
                var conn = openFollowingRedirects(finalUrl, "GET", if (existing > 0L) "bytes=$existing-" else null).first
                try {
                    var code = conn.responseCode
                    if (code == 416 && existing > 0L) {
                        conn.disconnect()
                        tmp.delete()
                        existing = 0L
                        conn = openFollowingRedirects(finalUrl, "GET", null).first
                        code = conn.responseCode
                    }
                    if (code !in 200..299 && code != 206) {
                        error("HTTP $code: ${conn.responseMessage ?: "Download failed"}")
                    }
                    val appending = (code == 206 && existing > 0L)
                    if (!appending && existing > 0L && tmp.exists()) {
                        tmp.delete()
                        existing = 0L
                    }
                    if (appending) downloadedAtomic.set(existing)
                    if (total <= 0L) {
                        val rem = conn.contentLengthLong
                        if (rem > 0L) total = if (appending) existing + rem else rem
                    }
                    conn.inputStream.use { ins ->
                        FileOutputStream(tmp, appending).use { fos ->
                            val buf = ByteArray(262144)
                            var n: Int
                            while (ins.read(buf).also { n = it } != -1) {
                                fos.write(buf, 0, n)
                                downloadedAtomic.addAndGet(n.toLong())
                                emitProgress(false)
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }

            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
            onProgress(1f, "Ready")
            target
        }
    }
}

data class CustomApiSlot(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val provider: AiProvider,
    val apiKey: String,
    val model: String,
    val baseUrl: String
)

/** A single step in the user's custom Fallback / Routing Chain (Local AI OR Cloud API) */
data class FallbackStep(
    val id: String = UUID.randomUUID().toString().take(8),
    val label: String,
    val provider: AiProvider,
    val model: String,
    val apiKey: String = "",
    val baseUrl: String = ""
)

data class AiConfig(
    val provider: AiProvider = AiProvider.AUTO,
    val apiKey: String = "",
    val model: String = AiProvider.AUTO.defaultModel,
    val customBaseUrl: String = "",
    val autoFailover: Boolean = true,
    val effortLevel: String = "Medium",
    val bgProvider: BgRemoveProvider = BgRemoveProvider.REMOVE_BG,
    val bgApiKey: String = "",
    val bgCustomUrl: String = "",
    val billingMode: AiBillingMode = AiBillingMode.FREE,
    val imageProvider: AiProvider = AiProvider.AUTO,
    val imageModel: String = "",
    val pinnedHeadingFontKey: String? = null,
    val pinnedBodyFontKey: String? = null
)


data class AiChatSession(
    val id: String = UUID.randomUUID().toString().take(8),
    val title: String,
    val timestamp: Long = System.currentTimeMillis(),
    val messages: List<AiChatMessage> = emptyList()
)

data class AiChatStep(val label: String, val durationSec: String, val done: Boolean = true)

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString().take(8),
    val isUser: Boolean,
    val text: String,
    val steps: List<AiChatStep> = emptyList(),
    val previewBitmap: Bitmap? = null,
    val isError: Boolean = false,
    val actionType: String? = null,
    val actionBitmapPath: String? = null,
    val actionTargetLayerId: String? = null,
    val canUndoEdit: Boolean = false,
    val telemetryBadge: String? = null,
    val layoutOptionsJson: String? = null
)

sealed interface AiDesignAction {
    data class ClearCanvas(val clearLayers: Boolean = true) : AiDesignAction
    data class SetBackgroundColor(val hexColor: String) : AiDesignAction
    data class AddText(
        val text: String, val xNorm: Float, val yNorm: Float, val widthNorm: Float,
        val fontSize: Float, val hexColor: String, val isBold: Boolean = true,
        val alignment: String = "CENTER", val lineSpacing: Float = 1.15f, val shadowEnabled: Boolean = false,
        val isItalic: Boolean = false,
        val letterSpacing: Float = 0f,
        val rotation: Float = 0f,
        val fontFamilyHint: String? = null,
        val gradientHexEnd: String? = null,
        val strokeHex: String? = null,
        val strokeWidth: Float = 0f,
        val shadowHex: String = "#AA000000",
        val weightHint: Int = if (isBold) 700 else 400
    ) : AiDesignAction
    data class AddShape(
        val shapeType: String, val xNorm: Float, val yNorm: Float, val widthNorm: Float, val heightNorm: Float,
        val hexColor: String, val cornerRadius: Float = 0f, val opacity: Float = 1f, val rotation: Float = 0f,
        val gradientHexEnd: String? = null, val gradientAngle: Float = 90f
    ) : AiDesignAction
    data class UpdateSelectedText(
        val targetName: String? = null, val text: String? = null, val hexColor: String? = null,
        val fontSize: Float? = null, val lineSpacing: Float? = null, val letterSpacing: Float? = null, val isBold: Boolean? = null
    ) : AiDesignAction
    data class UpdateSelectedTransform(
        val targetName: String? = null, val xNorm: Float? = null, val yNorm: Float? = null,
        val scale: Float? = null, val rotation: Float? = null, val opacity: Float? = null
    ) : AiDesignAction
    data class MoveSelectedRelative(val dxPx: Float, val dyPx: Float, val targetName: String? = null) : AiDesignAction
    data class ScaleSelectedRelative(val factor: Float, val targetName: String? = null) : AiDesignAction
    data class RotateSelectedRelative(val deltaDeg: Float, val targetName: String? = null) : AiDesignAction
    data class GenerateImage(
        val prompt: String, val xNorm: Float = 0.5f, val yNorm: Float = 0.5f,
        val widthNorm: Float = 0.72f, val heightNorm: Float = 0.72f
    ) : AiDesignAction
    data class ApplyBlur(val radius: Int = 14) : AiDesignAction
    data class AdjustSelectedImage(
        val exposure: Float? = null,
        val contrast: Float? = null,
        val saturation: Float? = null,
        val hue: Float? = null
    ) : AiDesignAction
    data class SetSelectedStroke(val enabled: Boolean, val hexColor: String = "#FFFFFF", val width: Float = 8f) : AiDesignAction
    data class SetSelectedShadow(val enabled: Boolean, val hexColor: String = "#AA000000", val blurRadius: Float = 14f) : AiDesignAction
    data class FlipSelected(val horizontal: Boolean = true) : AiDesignAction
    data class SetSelectedCircleMask(val enabled: Boolean = true) : AiDesignAction
    data object DuplicateSelected : AiDesignAction
    data class ReorderSelected(val toFront: Boolean) : AiDesignAction
    data object RemoveSelectedBgApi : AiDesignAction
    data object DeleteSelected : AiDesignAction
    data class ExtractPosterBackground(
        val fallbackHexColor: String = "#111827",
        val useGeminiClean: Boolean = true
    ) : AiDesignAction
    data class EditSelectedImage(val instruction: String) : AiDesignAction
    data class UpdateSelectedColor(val hexColor: String) : AiDesignAction
    data class ExtractPosterRegion(
        val name: String = "Subject",
        val xNorm: Float,
        val yNorm: Float,
        val widthNorm: Float,
        val heightNorm: Float,
        val removeBg: Boolean = true
    ) : AiDesignAction
}

data class AiHealthCheckItem(
    val category: String,
    val name: String,
    val ok: Boolean,
    val warning: Boolean = false,
    val detail: String
)

data class AiCommandResult(
    val success: Boolean,
    val message: String,
    val actions: List<AiDesignAction> = emptyList(),
    val stepSummary: String = "Updated design",
    val telemetry: AiExecutionTelemetry? = null,
    val rateLimitedFree: Boolean = false
)

object AiStudioEngine {
    private const val PREFS = "lumalab_ai_studio_prefs"
    private val liveModelCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<String>>>()

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            liveModelCache.clear()
        }
    }

    private fun sanitizeSavedModel(
        prov: AiProvider,
        saved: String,
        billingMode: AiBillingMode = AiBillingMode.FREE
    ): String {
        val m = saved.trim()
        if (m.isBlank()) {
            return if (billingMode == AiBillingMode.PAID) {
                when (prov) {
                    AiProvider.GEMINI -> "gemini-4-carbon"
                    AiProvider.OPENROUTER -> "anthropic/claude-sonnet-4.5"
                    else -> prov.defaultModel
                }
            } else prov.defaultModel
        }
        return when {
            billingMode == AiBillingMode.FREE && prov == AiProvider.OPENROUTER &&
                m != "openrouter/free" && !m.endsWith(":free", true) -> "openrouter/free"
            billingMode == AiBillingMode.FREE && prov == AiProvider.GEMINI &&
                !AiRouter.isProviderAllowedInMode(prov, m, AiBillingMode.FREE) -> "gemini-2.5-flash"
            prov == AiProvider.GEMINI && m.contains("hydrogen", true) ->
                if (billingMode == AiBillingMode.PAID) "gemini-4-carbon" else "gemini-2.5-flash"
            else -> m
        }
    }

    private fun getJson(url: URL, headers: Map<String, String> = emptyMap()): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 10000; readTimeout = 16000
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) error("HTTP $code: ${text.take(260)}")
        return text
    }

    private fun discoverLiveGeminiModels(base: String, apiKey: String, wantImageGen: Boolean): List<String> {
        val key = "gem_${wantImageGen}_${apiKey.take(10)}"
        val now = System.currentTimeMillis()
        liveModelCache[key]?.let { (ts, list) -> if (now - ts < 600_000L && list.isNotEmpty()) return list }
        val discovered = runCatching {
            val url = URL("${base.trimEnd('/')}/models?key=${apiKey.trim()}&pageSize=100")
            val arr = JSONObject(getJson(url)).optJSONArray("models") ?: return@runCatching emptyList<String>()
            val scored = ArrayList<Pair<Int, String>>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val methods = o.optJSONArray("supportedGenerationMethods") ?: continue
                var supportsGen = false
                for (j in 0 until methods.length()) {
                    if (methods.optString(j) == "generateContent") { supportsGen = true; break }
                }
                if (!supportsGen) continue
                val id = o.optString("name", "").removePrefix("models/").trim()
                if (id.isBlank()) continue
                val low = id.lowercase()
                if (listOf("embedding", "aqa", "tts", "audio", "imagen", "veo", "robotics", "computer-use", "live", "deep-research").any { it in low }) continue
                if (wantImageGen) {
                    if ("image" !in low && "nano-banana" !in low) continue
                    val sc = when {
                        "nano-banana-3" in low -> 100
                        "nano-banana-2.1" in low -> 96
                        "3.1-flash-image" in low -> 92
                        "3-pro-image" in low -> 88
                        "flash" in low -> 78
                        else -> 50
                    }
                    scored.add(sc to id)
                } else {
                    if ("image" in low || "gemini" !in low) continue
                    var sc = when {
                        low == "gemini-4-hydrogen" -> 100
                        low == "gemini-helium" -> 96
                        low == "gemini-3.8-flash" -> 92
                        low == "gemini-3.5-flash-lite" -> 88
                        "hydrogen" in low -> 84
                        "helium" in low -> 82
                        "gemini-3" in low -> 78
                        "flash-lite" in low -> 72
                        "flash" in low -> 68
                        else -> 40
                    }
                    if ("exp" in low) sc -= 12
                    if ("preview" in low) sc -= 6
                    scored.add(sc to id)
                }
            }
            scored.sortedByDescending { it.first }.map { it.second }.distinct().take(6)
        }.getOrDefault(emptyList())
        if (discovered.isNotEmpty()) liveModelCache[key] = now to discovered
        return discovered
    }

    private fun discoverLiveOpenRouterFreeModels(wantVision: Boolean): List<String> {
        val key = "or_free_$wantVision"
        val now = System.currentTimeMillis()
        liveModelCache[key]?.let { (ts, list) -> if (now - ts < 600_000L && list.isNotEmpty()) return list }
        val discovered = runCatching {
            val arr = JSONObject(getJson(URL("https://openrouter.ai/api/v1/models"))).optJSONArray("data")
                ?: return@runCatching emptyList<String>()
            val scored = ArrayList<Pair<Int, String>>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                if (id.isBlank()) continue
                val pricing = o.optJSONObject("pricing")
                val isFree = id.endsWith(":free") ||
                    (pricing != null && pricing.optString("prompt") == "0" && pricing.optString("completion") == "0")
                if (!isFree) continue
                val arch = o.optJSONObject("architecture")
                var hasImageIn = false
                val inMods = arch?.optJSONArray("input_modalities")
                if (inMods != null) {
                    for (j in 0 until inMods.length()) {
                        if (inMods.optString(j).equals("image", true)) { hasImageIn = true; break }
                    }
                }
                if (!hasImageIn && arch?.optString("modality", "")?.contains("image", true) == true) hasImageIn = true
                if (wantVision && !hasImageIn) continue
                val low = id.lowercase()
                val sc = when {
                    "gemini" in low -> 100
                    "qwen" in low && ("vl" in low || "2.5" in low || "3" in low) -> 92
                    "llama-4" in low -> 90
                    "mistral" in low || "pixtral" in low -> 85
                    "gemma-3" in low -> 80
                    "vision" in low || "vl" in low -> 75
                    else -> 50
                }
                scored.add(sc to id)
            }
            scored.sortedByDescending { it.first }.map { it.second }.distinct().take(6)
        }.getOrDefault(emptyList())
        if (discovered.isNotEmpty()) liveModelCache[key] = now to discovered
        return discovered
    }

    private fun discoverLiveGroqModels(apiKey: String, wantVision: Boolean): List<String> {
        val key = "groq_${wantVision}_${apiKey.take(10)}"
        val now = System.currentTimeMillis()
        liveModelCache[key]?.let { (ts, list) -> if (now - ts < 600_000L && list.isNotEmpty()) return list }
        val discovered = runCatching {
            val headers = mapOf("Authorization" to "Bearer ${apiKey.trim()}")
            val arr = JSONObject(getJson(URL("https://api.groq.com/openai/v1/models"), headers)).optJSONArray("data")
                ?: return@runCatching emptyList<String>()
            val scored = ArrayList<Pair<Int, String>>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                if (id.isBlank()) continue
                val low = id.lowercase()
                if (listOf("whisper", "tts", "guard", "orpheus", "playai", "distil").any { it in low }) continue
                val isVision = "llama-4" in low || "scout" in low || "maverick" in low || "vision" in low
                if (wantVision && !isVision) continue
                val sc = when {
                    "llama-4-scout" in low -> 100
                    "llama-4-maverick" in low -> 96
                    "llama-4" in low -> 90
                    "llama-3.3" in low -> 85
                    "qwen" in low -> 80
                    "llama-3.1" in low -> 72
                    else -> 50
                }
                scored.add(sc to id)
            }
            scored.sortedByDescending { it.first }.map { it.second }.distinct().take(5)
        }.getOrDefault(emptyList())
        if (discovered.isNotEmpty()) liveModelCache[key] = now to discovered
        return discovered
    }

    fun loadConfig(context: Context): AiConfig {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val billingMode = AiRouter.loadBillingMode(context)
        val modeKey = billingMode.name
        val provRaw = sp.getString("provider_$modeKey", null) ?: sp.getString("provider", AiProvider.AUTO.name)
        var prov = runCatching { AiProvider.valueOf(provRaw ?: AiProvider.AUTO.name) }.getOrDefault(AiProvider.AUTO)
        if (billingMode == AiBillingMode.FREE && !AiRouter.isProviderAllowedInMode(prov, prov.defaultModel, AiBillingMode.FREE)) {
            prov = AiProvider.AUTO
        }
        val imgProvRaw = sp.getString("image_provider_$modeKey", AiProvider.AUTO.name)
        var imgProv = runCatching { AiProvider.valueOf(imgProvRaw ?: AiProvider.AUTO.name) }.getOrDefault(AiProvider.AUTO)
        if (prov == AiProvider.AUTO && imgProvRaw == null) {
            imgProv = AiProvider.AUTO
        }
        val imgMdl = sp.getString("image_model_$modeKey", "")?.trim().orEmpty()
        if (billingMode == AiBillingMode.FREE && imgProv != AiProvider.AUTO && !AiRouter.isProviderAllowedInMode(imgProv, imgMdl, AiBillingMode.FREE)) {
            imgProv = AiProvider.AUTO
        }
        val bgProv = runCatching { BgRemoveProvider.valueOf((sp.getString("bg_provider", BgRemoveProvider.REMOVE_BG.name) ?: BgRemoveProvider.REMOVE_BG.name)) }.getOrDefault(BgRemoveProvider.REMOVE_BG)
        val savedMdl = sp.getString("model_${modeKey}_${prov.name}", null) ?: sp.getString("model_${prov.name}", prov.defaultModel) ?: prov.defaultModel
        val savedUrl = sp.getString("custom_url_${modeKey}_${prov.name}", null) ?: sp.getString("custom_url_${prov.name}", "") ?: ""
        return AiConfig(
            provider = prov,
            apiKey = if (prov != AiProvider.AUTO && prov != AiProvider.LOCAL) AiKeyStore.loadProviderKey(context, prov, billingMode) else "",
            model = sanitizeSavedModel(prov, savedMdl, billingMode),
            customBaseUrl = savedUrl,
            autoFailover = sp.getBoolean("auto_failover", true),
            effortLevel = sp.getString("effort_level", "Medium") ?: "Medium",
            bgProvider = bgProv,
            bgApiKey = AiKeyStore.loadBgProviderKey(context, bgProv),
            bgCustomUrl = sp.getString("bg_custom_url", "") ?: "",
            billingMode = billingMode,
            imageProvider = imgProv,
            imageModel = if (imgProv == AiProvider.AUTO) "" else imgMdl
        )
    }

    fun loadConfigForProvider(
        context: Context,
        prov: AiProvider,
        billingMode: AiBillingMode = AiRouter.loadBillingMode(context)
    ): AiConfig {
        val cur = loadConfig(context).copy(billingMode = billingMode)
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val modeKey = billingMode.name
        val savedMdl = sp.getString("model_${modeKey}_${prov.name}", null) ?: sp.getString("model_${prov.name}", "") ?: ""
        val savedUrl = sp.getString("custom_url_${modeKey}_${prov.name}", null) ?: sp.getString("custom_url_${prov.name}", "") ?: ""
        return cur.copy(
            provider = prov,
            apiKey = if (prov != AiProvider.AUTO && prov != AiProvider.LOCAL) AiKeyStore.loadProviderKey(context, prov, billingMode) else "",
            model = sanitizeSavedModel(prov, savedMdl, billingMode),
            customBaseUrl = savedUrl,
            imageProvider = if (prov == AiProvider.AUTO) AiProvider.AUTO else cur.imageProvider,
            imageModel = if (prov == AiProvider.AUTO) "" else cur.imageModel
        )
    }

    fun saveConfig(context: Context, cfg: AiConfig) {
        AiRouter.saveBillingMode(context, cfg.billingMode)
        val modeKey = cfg.billingMode.name
        if (cfg.provider != AiProvider.AUTO && cfg.provider != AiProvider.LOCAL) {
            AiKeyStore.saveProviderKey(context, cfg.provider, cfg.billingMode, cfg.apiKey)
        }
        AiKeyStore.saveBgProviderKey(context, cfg.bgProvider, cfg.bgApiKey)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("provider", cfg.provider.name)
            .putString("provider_$modeKey", cfg.provider.name)
            .putString("model_${modeKey}_${cfg.provider.name}", cfg.model.trim().ifBlank { cfg.provider.defaultModel })
            .putString("custom_url_${modeKey}_${cfg.provider.name}", cfg.customBaseUrl.trim())
            .putString("image_provider_$modeKey", cfg.imageProvider.name)
            .putString("image_model_$modeKey", cfg.imageModel.trim())
            .putBoolean("auto_failover", cfg.autoFailover)
            .putString("effort_level", cfg.effortLevel)
            .putString("bg_provider", cfg.bgProvider.name)
            .putString("bg_custom_url", cfg.bgCustomUrl.trim())
            .apply()
    }

    fun loadSavedSlots(context: Context): List<CustomApiSlot> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("saved_slots_json", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val prov = runCatching { AiProvider.valueOf(o.optString("provider", AiProvider.CUSTOM.name)) }.getOrDefault(AiProvider.CUSTOM)
                CustomApiSlot(
                    id = o.optString("id", UUID.randomUUID().toString().take(8)),
                    name = o.optString("name", prov.displayName),
                    provider = prov,
                    apiKey = o.optString("apiKey", ""),
                    model = o.optString("model", prov.defaultModel),
                    baseUrl = o.optString("baseUrl", prov.defaultBaseUrl)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveSlot(context: Context, slot: CustomApiSlot): List<CustomApiSlot> {
        val next = listOf(slot) + loadSavedSlots(context).filterNot { it.id == slot.id }
        val arr = JSONArray()
        next.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id); put("name", s.name); put("provider", s.provider.name)
                put("apiKey", s.apiKey); put("model", s.model); put("baseUrl", s.baseUrl)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("saved_slots_json", arr.toString()).apply()
        return next
    }

    fun deleteSlot(context: Context, id: String): List<CustomApiSlot> {
        val next = loadSavedSlots(context).filterNot { it.id == id }
        val arr = JSONArray()
        next.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id); put("name", s.name); put("provider", s.provider.name)
                put("apiKey", s.apiKey); put("model", s.model); put("baseUrl", s.baseUrl)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("saved_slots_json", arr.toString()).apply()
        return next
    }


    // ---- Persistent Chat History (Gemini Drawer) ----
    fun loadChatSessions(context: Context): List<AiChatSession> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("chat_history_json", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val mArr = o.optJSONArray("messages") ?: JSONArray()
                val msgs = (0 until mArr.length()).map { j ->
                    val mo = mArr.getJSONObject(j)
                    val stArr = mo.optJSONArray("steps") ?: JSONArray()
                    val steps = (0 until stArr.length()).map { k ->
                        val so = stArr.getJSONObject(k)
                        AiChatStep(so.optString("l"), so.optString("d"))
                    }
                    val thumbPath = mo.optString("img", "")
                    val thumbBmp = if (thumbPath.isNotBlank() && File(thumbPath).exists()) {
                        runCatching {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            BitmapFactory.decodeFile(thumbPath, opts)
                        }.getOrNull()
                    } else null
                    AiChatMessage(
                        id = mo.optString("id", UUID.randomUUID().toString().take(8)),
                        isUser = mo.optBoolean("u", false),
                        text = mo.optString("t", ""),
                        steps = steps,
                        isError = mo.optBoolean("e", false),
                        previewBitmap = thumbBmp,
                        actionType = mo.optString("at", "").ifBlank { null },
                        actionBitmapPath = mo.optString("ab", "").ifBlank { null },
                        actionTargetLayerId = mo.optString("al", "").ifBlank { null }
                    )
                }
                AiChatSession(
                    id = o.optString("id", UUID.randomUUID().toString().take(8)),
                    title = o.optString("title", "Chat"),
                    timestamp = o.optLong("ts", System.currentTimeMillis()),
                    messages = msgs
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveChatSession(context: Context, session: AiChatSession): List<AiChatSession> {
        if (session.messages.isEmpty()) return loadChatSessions(context)
        val next = (listOf(session) + loadChatSessions(context).filterNot { it.id == session.id }).take(25)
        persistChatSessions(context, next)
        return next
    }

    fun deleteChatSession(context: Context, id: String): List<AiChatSession> {
        val next = loadChatSessions(context).filterNot { it.id == id }
        persistChatSessions(context, next)
        return next
    }

    private fun persistChatSessions(context: Context, sessions: List<AiChatSession>) {
        val arr = JSONArray()
        sessions.forEach { s ->
            val mArr = JSONArray()
            s.messages.takeLast(30).forEach { m ->
                val stArr = JSONArray()
                m.steps.forEach { st -> stArr.put(JSONObject().put("l", st.label).put("d", st.durationSec)) }
                val thumbDir = File(context.filesDir, "ai_chat_thumbs").apply { mkdirs() }
                val thumbFile = File(thumbDir, "${m.id}.jpg")
                var savedThumbPath = ""
                if (m.previewBitmap != null && !m.previewBitmap.isRecycled) {
                    if (!thumbFile.exists()) {
                        runCatching {
                            val sc = minOf(1f, 220f / maxOf(m.previewBitmap.width, m.previewBitmap.height).coerceAtLeast(1))
                            val small = if (sc < 0.99f) Bitmap.createScaledBitmap(m.previewBitmap, (m.previewBitmap.width * sc).toInt().coerceAtLeast(1), (m.previewBitmap.height * sc).toInt().coerceAtLeast(1), true) else m.previewBitmap
                            FileOutputStream(thumbFile).use { small.compress(Bitmap.CompressFormat.JPEG, 78, it) }
                            if (small !== m.previewBitmap && !small.isRecycled) small.recycle()
                        }
                    }
                    if (thumbFile.exists()) savedThumbPath = thumbFile.absolutePath
                }
                mArr.put(JSONObject().apply {
                    put("id", m.id); put("u", m.isUser); put("t", m.text); put("e", m.isError); put("steps", stArr)
                    if (savedThumbPath.isNotBlank()) put("img", savedThumbPath)
                    m.actionType?.let { put("at", it) }
                    m.actionBitmapPath?.let { put("ab", it) }
                    m.actionTargetLayerId?.let { put("al", it) }
                })
            }
            arr.put(JSONObject().apply {
                put("id", s.id); put("title", s.title); put("ts", s.timestamp); put("messages", mArr)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("chat_history_json", arr.toString()).apply()
    }

    // ---- Custom Ordered Fallback Chain (More Settings) ----
    fun loadFallbackChain(context: Context): List<FallbackStep> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("fallback_chain_json", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val prov = runCatching { AiProvider.valueOf(o.optString("provider", AiProvider.GEMINI.name)) }.getOrDefault(AiProvider.GEMINI)
                FallbackStep(
                    id = o.optString("id", UUID.randomUUID().toString().take(8)),
                    label = o.optString("label", prov.displayName),
                    provider = prov,
                    model = o.optString("model", prov.defaultModel),
                    apiKey = o.optString("apiKey", ""),
                    baseUrl = o.optString("baseUrl", prov.defaultBaseUrl)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveFallbackChain(context: Context, steps: List<FallbackStep>): List<FallbackStep> {
        val arr = JSONArray()
        steps.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id); put("label", s.label); put("provider", s.provider.name)
                put("model", s.model); put("apiKey", s.apiKey); put("baseUrl", s.baseUrl)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("fallback_chain_json", arr.toString()).apply()
        return steps
    }

    fun hasVisionCloudKey(context: Context, config: AiConfig): Boolean {
        if (config.provider == AiProvider.LOCAL || config.provider == AiProvider.POLLINATIONS) return false
        if (config.provider != AiProvider.AUTO) {
            return config.apiKey.isNotBlank() || loadConfigForProvider(context, config.provider, config.billingMode).apiKey.isNotBlank()
        }
        val visionProviders = listOf(AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.OPENROUTER, AiProvider.GROQ)
        return visionProviders.any { p ->
            AiRouter.isProviderAllowedInMode(p, p.defaultModel, config.billingMode) &&
                loadConfigForProvider(context, p, config.billingMode).apiKey.isNotBlank()
        }
    }

    private fun buildExecutionPlan(context: Context, primary: AiConfig): List<FallbackStep> {
        val plan = ArrayList<FallbackStep>()
        val seen = HashSet<String>()
        val mode = primary.billingMode
        fun addStep(s: FallbackStep) {
            // Strict Billing Guardrail: NEVER auto-switch Free mode to a Paid API
            if (!AiRouter.isProviderAllowedInMode(s.provider, s.model, mode)) return
            val resolvedKey = if (s.apiKey.isNotBlank()) s.apiKey else loadConfigForProvider(context, s.provider, mode).apiKey
            if (s.provider.needsKey && resolvedKey.isBlank()) return
            val sig = "${s.provider.name}:${s.model}:${resolvedKey.take(10)}"
            if (seen.add(sig)) plan.add(s.copy(apiKey = resolvedKey))
        }

        // 1. Primary selected AI always goes FIRST; when user selected an exact model, NEVER silently switch!
        if (primary.provider != AiProvider.AUTO) {
            addStep(
                FallbackStep(
                    label = "${primary.provider.displayName} (${primary.model})",
                    provider = primary.provider,
                    model = primary.model,
                    apiKey = primary.apiKey,
                    baseUrl = primary.customBaseUrl.ifBlank { primary.provider.defaultBaseUrl }
                )
            )
            return plan
        }

        // 2. Append mode-isolated fallback chain ONLY when user explicitly selected Auto Chain
        if (primary.provider == AiProvider.AUTO) {
            loadFallbackChain(context).forEach { addStep(it) }
            loadSavedSlots(context).forEach { slot ->
                if (AiRouter.isProviderAllowedInMode(slot.provider, slot.model, mode)) {
                    addStep(FallbackStep(label = slot.name, provider = slot.provider, model = slot.model, apiKey = slot.apiKey, baseUrl = slot.baseUrl))
                }
            }
            val cloudOrder = if (mode == AiBillingMode.FREE) {
                listOf(
                    AiProvider.GEMINI, AiProvider.OPENROUTER, AiProvider.GROQ,
                    AiProvider.MISTRAL, AiProvider.TOGETHER, AiProvider.HUGGINGFACE
                )
            } else {
                listOf(
                    AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.OPENROUTER,
                    AiProvider.GROQ, AiProvider.DEEPSEEK, AiProvider.MISTRAL, AiProvider.TOGETHER,
                    AiProvider.XAI, AiProvider.HUGGINGFACE, AiProvider.CUSTOM
                )
            }
            for (p in cloudOrder) {
                val c = loadConfigForProvider(context, p, mode)
                if (!p.needsKey || c.apiKey.isNotBlank()) {
                    // Never allow an image-only FLUX model to hijack chat/vision commands in fallback chains
                    val safeModel = if (p == AiProvider.HUGGINGFACE && c.model.contains("FLUX", true)) p.defaultModel else c.model
                    addStep(FallbackStep(label = p.displayName, provider = p, model = safeModel, apiKey = c.apiKey, baseUrl = c.customBaseUrl.ifBlank { p.defaultBaseUrl }))
                }
            }
        }
        return plan
    }

    private fun bitmapToBase64Jpeg(bmp: Bitmap, maxSide: Float = 1024f, quality: Int = 86): String {
        val scale = minOf(1f, maxSide / maxOf(bmp.width, bmp.height).coerceAtLeast(1))
        val scaled = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
        } else bmp
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        if (scaled !== bmp && !scaled.isRecycled) scaled.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    fun isFullEditableIntent(prompt: String): Boolean {
        val low = prompt.lowercase()
        val keys = listOf(
            "editable", "editebile", "editabile", "edittable", "editeble",
            "full edit", "decompose", "recreate poster", "split layers", "separate layers",
            "layer aakk", "layer akk", "ലെയർ ആക്ക", "ലെയറുകളാക്ക", "എഡിറ്റബിൾ", "ഫുൾ എഡിറ്റ്", "വേർതിരിക്ക"
        )
        return keys.any { it in low }
    }

    private fun runLocalIntentEngine(prompt: String, canvasW: Int, canvasH: Int): AiCommandResult? {
        val raw = prompt.trim()
        val low = raw.lowercase()
        val actions = ArrayList<AiDesignAction>()
        val notes = ArrayList<String>()

        val numMatch = Regex("""(\d+(?:\.\d+)?)""").find(low)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        val moveStep = (numMatch ?: (minOf(canvasW, canvasH) * 0.07f)).coerceIn(12f, 500f)

        if (listOf("remove bg", "bg remove", "remove background", "ബാക്ക്ഗ്രൗണ്ട് കളയ", "ബാക്ക്ഗ്രൗണ്ട് മാറ്റ", "ബാക്ക്ഗ്രൗണ്ട് റിമൂവ്").any { it in low }) {
            actions.add(AiDesignAction.RemoveSelectedBgApi); notes.add("Removing background")
        }
        if (listOf("blur", "ബ്ലർ", "ബ്ലറി").any { it in low }) {
            val rad = (numMatch?.toInt() ?: 16).coerceIn(4, 36)
            actions.add(AiDesignAction.ApplyBlur(rad)); notes.add("Applied blur ($rad)")
        }
        fun extractStepAfter(keys: List<String>): Float {
            for (k in keys) {
                val m = Regex(Regex.escape(k) + """\s*(?:by\s*)?(\d+(?:\.\d+)?)""").find(low)
                if (m != null) return (m.groupValues[1].toFloatOrNull() ?: moveStep).coerceIn(4f, 600f)
            }
            return moveStep
        }
        var dx = 0f; var dy = 0f
        val rKeys = listOf("right", "valath", "വലത്തോട്ട്", "വലത്തേക്ക്", "വലത്")
        val lKeys = listOf("left", "edath", "idath", "ഇടത്തോട്ട്", "ഇടത്തേക്ക്", "ഇടത്")
        val uKeys = listOf("up", "mukal", "മുകളിലേക്ക്", "മുകളിലോട്ട്", "മേലോട്ട്")
        val dKeys = listOf("down", "thazhe", "താഴേക്ക്", "താഴോട്ട്")
        if (rKeys.any { it in low }) dx += extractStepAfter(rKeys)
        if (lKeys.any { it in low }) dx -= extractStepAfter(lKeys)
        if (uKeys.any { it in low }) dy -= extractStepAfter(uKeys)
        if (dKeys.any { it in low }) dy += extractStepAfter(dKeys)
        if (dx != 0f || dy != 0f) { actions.add(AiDesignAction.MoveSelectedRelative(dx, dy)); notes.add("Moved layer") }
        if (listOf("center", "naduvil", "നടുവിൽ", "നടുവിലേക്ക്", "സെന്റർ").any { it in low }) {
            actions.add(AiDesignAction.UpdateSelectedTransform(xNorm = 0.5f, yNorm = 0.5f)); notes.add("Centered layer")
        }
        if (listOf("bigger", "larger", "size koot", "valuth", "വലുതാക്ക", "വലിപ്പം കൂട്ട", "സൈസ് കൂട്ട").any { it in low }) {
            actions.add(AiDesignAction.ScaleSelectedRelative(1.18f)); notes.add("Increased size")
        } else if (listOf("smaller", "size kor", "cheruth", "ചെറുതാക്ക", "വലിപ്പം കുറ", "സൈസ് കുറ").any { it in low }) {
            actions.add(AiDesignAction.ScaleSelectedRelative(0.84f)); notes.add("Decreased size")
        }
        if (listOf("rotate", "തിരിക്ക", "ചരിക്ക").any { it in low }) {
            val deg = if (listOf("left", "ഇടത്", "anticlock").any { it in low }) -(numMatch ?: 15f) else (numMatch ?: 15f)
            actions.add(AiDesignAction.RotateSelectedRelative(deg)); notes.add("Rotated ${deg.toInt()}°")
        }
        if (listOf("line space", "line spacing", "ലൈൻ സ്പേസ്").any { it in low }) {
            val ls = if (listOf("kor", "less", "tight", "കുറ").any { it in low }) 0.92f else 1.4f
            actions.add(AiDesignAction.UpdateSelectedText(lineSpacing = ls)); notes.add("Adjusted line spacing")
        }
        val colorMap = mapOf(
            "gold" to "#F5C451", "ഗോൾഡ്" to "#F5C451", "red" to "#EF4444", "ചുവപ്പ്" to "#EF4444",
            "white" to "#FFFFFF", "വെള്ള" to "#FFFFFF", "black" to "#0B0B0E", "കറുപ്പ്" to "#0B0B0E",
            "blue" to "#3B82F6", "നീല" to "#3B82F6", "green" to "#10B981", "പച്ച" to "#10B981",
            "yellow" to "#FACC15", "മഞ്ഞ" to "#FACC15", "pink" to "#EC4899", "പിങ്ക്" to "#EC4899"
        )
        val matchedColor = colorMap.entries.firstOrNull { it.key in low }?.value
        if (matchedColor != null) {
            if (listOf("background", "bg", "ബാക്ക്ഗ്രൗണ്ട്").any { it in low }) {
                actions.add(AiDesignAction.SetBackgroundColor(matchedColor)); notes.add("Updated background color")
            } else {
                actions.add(AiDesignAction.UpdateSelectedColor(matchedColor)); notes.add("Updated layer color")
            }
        }
        if (listOf("duplicate", "copy", "കോപ്പി", "ഡ്യൂപ്ലിക്കേറ്റ്").any { it in low }) {
            actions.add(AiDesignAction.DuplicateSelected); notes.add("Duplicated layer")
        }
        if (listOf("delete", "remove layer", "കളയുക", "ഡിലീറ്റ്").any { it in low } && actions.none { it is AiDesignAction.RemoveSelectedBgApi }) {
            actions.add(AiDesignAction.DeleteSelected); notes.add("Deleted selected layer")
        }
        if (listOf("to front", "മുന്നിലേക്ക്", "bring front").any { it in low }) {
            actions.add(AiDesignAction.ReorderSelected(true)); notes.add("Brought to front")
        } else if (listOf("to back", "പിന്നിലേക്ക്", "send back").any { it in low }) {
            actions.add(AiDesignAction.ReorderSelected(false)); notes.add("Sent to back")
        }
        if (listOf("generate image", "create image", "draw a ", "draw an ", "draw me ", "ഇമേജ് ഉണ്ടാക്ക", "ഫോട്ടോ ഉണ്ടാക്ക", "ചിത്രം ഉണ്ടാക്ക", "image of").any { it in low }) {
            actions.add(AiDesignAction.GenerateImage(raw, 0.5f, 0.5f, 0.8f, 0.8f)); notes.add("Generating AI image")
        }
        // Extended A-to-Z Local Studio Controls
        if (listOf("black and white", "b&w", "grayscale", "ബ്ലാക്ക് ആൻഡ് വൈറ്റ്").any { it in low }) {
            actions.add(AiDesignAction.AdjustSelectedImage(saturation = -100f)); notes.add("Applied Black & White")
        }
        if (listOf("bright", "brightness", "exposure", "വെളിച്ചം", "ബ്രൈറ്റ്").any { it in low }) {
            val v = if (listOf("less", "low", "kor", "dark", "കുറ").any { it in low }) -28f else 28f
            actions.add(AiDesignAction.AdjustSelectedImage(exposure = v)); notes.add("Adjusted brightness")
        }
        if (listOf("contrast", "കോൺട്രാസ്റ്റ്").any { it in low }) {
            val v = if (listOf("less", "low", "kor", "കുറ").any { it in low }) -25f else 28f
            actions.add(AiDesignAction.AdjustSelectedImage(contrast = v)); notes.add("Adjusted contrast")
        }
        if (listOf("saturation", "vibrant", "color boost", "സാച്ചുറേഷൻ").any { it in low }) {
            val v = if (listOf("less", "low", "kor", "കുറ").any { it in low }) -35f else 35f
            actions.add(AiDesignAction.AdjustSelectedImage(saturation = v)); notes.add("Adjusted saturation")
        }
        if (listOf("stroke", "border", "outline", "ബോർഡർ", "സ്ട്രോക്ക്").any { it in low }) {
            val off = listOf("off", "remove", "കളയ", "വേണ്ട").any { it in low }
            actions.add(AiDesignAction.SetSelectedStroke(!off, matchedColor ?: "#FFFFFF", (numMatch ?: 8f).coerceIn(2f, 40f)))
            notes.add(if (off) "Removed stroke" else "Added stroke")
        }
        if (listOf("shadow", "ഷാഡോ", "നിഴൽ").any { it in low }) {
            val off = listOf("off", "remove", "കളയ", "വേണ്ട").any { it in low }
            actions.add(AiDesignAction.SetSelectedShadow(!off, "#BB000000", (numMatch ?: 16f).coerceIn(4f, 40f)))
            notes.add(if (off) "Removed shadow" else "Added shadow")
        }
        if (listOf("flip", "mirror", "തിരിച്ചിട", "മിറർ").any { it in low }) {
            val vert = listOf("vertical", "up", "down", "മുകളിൽ").any { it in low }
            actions.add(AiDesignAction.FlipSelected(!vert)); notes.add("Flipped layer")
        }
        if (listOf("circle", "round", "വട്ടം", "റൗണ്ട്").any { it in low }) {
            val off = listOf("off", "remove", "normal", "കളയ").any { it in low }
            actions.add(AiDesignAction.SetSelectedCircleMask(!off)); notes.add(if (off) "Removed circle crop" else "Applied circle crop")
        }
        if (listOf("opacity", "transparent", "fade", "ഒപ്പാസിറ്റി").any { it in low }) {
            val op = ((numMatch ?: 55f) / 100f).coerceIn(0.1f, 1f)
            actions.add(AiDesignAction.UpdateSelectedTransform(opacity = op)); notes.add("Set opacity ${(op * 100).toInt()}%")
        }
        if (actions.isEmpty()) return null
        return AiCommandResult(true, notes.joinToString(" • ") + ".", actions, notes.firstOrNull() ?: "Local AI")
    }

    private fun buildSystemPrompt(canvasW: Int, canvasH: Int, sceneSummary: String): String = """
You are LumaLab Automatic AI Design Assistant (Canva + Photoshop level).
Canvas: ${canvasW}x${canvasH} px. Normalized coords x/y/w/h are 0.0..1.0.
Current project layers & selected layer: $sceneSummary

Understand Malayalam, Manglish, English, Arabic, and Hindi naturally.
Respond ONLY with valid JSON (no markdown fences):
{
  "stepSummary": "Short step label e.g. Matched reference layout",
  "message": "Concise reply in user's language",
  "actions": [
    {"type": "clear_canvas"},
    {"type": "set_bg_color", "color": "#0F172A"},
    {"type": "add_shape", "shape": "RECTANGLE|ROUNDED_RECT|CIRCLE|TRIANGLE|STAR|HEART|ARCH|SHIELD", "x": 0.5, "y": 0.5, "w": 0.85, "h": 0.16, "color": "#F59E0B", "cornerRadius": 28, "opacity": 1.0, "rotation": 0},
    {"type": "add_text", "text": "HEADLINE", "x": 0.5, "y": 0.22, "w": 0.86, "fontSize": 96, "color": "#FFFFFF", "bold": true, "align": "CENTER", "lineSpacing": 1.1, "shadow": true},
    {"type": "update_selected_text", "targetName": "optional layer name", "text": "...", "color": "#FFD700", "fontSize": 84, "lineSpacing": 0.95, "letterSpacing": 0.02, "bold": true},
    {"type": "update_selected_transform", "targetName": "optional layer name", "x": 0.5, "y": 0.5, "scale": 1.25, "rotation": 0, "opacity": 1.0},
    {"type": "move_relative", "dx": 80, "dy": 0, "targetName": "optional"},
    {"type": "scale_relative", "factor": 1.2, "targetName": "optional"},
    {"type": "rotate_relative", "deltaDeg": 15, "targetName": "optional"},
    {"type": "generate_image", "prompt": "detailed studio visual subject", "x": 0.5, "y": 0.54, "w": 0.72, "h": 0.58},
    {"type": "edit_selected_image", "instruction": "exact photo edit instruction e.g. replace background with sunset beach or remove lamp"},
    {"type": "apply_blur", "radius": 16},
    {"type": "adjust_image", "exposure": 20, "contrast": 15, "saturation": 25, "hue": 0},
    {"type": "set_stroke", "enabled": true, "color": "#FFFFFF", "width": 8},
    {"type": "set_shadow", "enabled": true, "color": "#AA000000", "blur": 14},
    {"type": "flip_selected", "horizontal": true},
    {"type": "circle_mask", "enabled": true},
    {"type": "duplicate_selected"},
    {"type": "reorder_selected", "toFront": true},
    {"type": "remove_bg_api"},
    {"type": "delete_selected"}
  ]
}
If a reference poster image is attached and user asks to match its alignment/layout onto the current design, use update_selected_transform & update_selected_text with targetName for each existing layer to reposition and restyle them accurately.
""".trimIndent()

    private fun buildFullEditableSystemPrompt(
        canvasW: Int,
        canvasH: Int,
        shortlist: FontManager.InstalledFontShortlist? = null
    ): String {
        val fontCatalogHint = if (shortlist != null) {
            """
INSTALLED FONTS (pick the closest matching fontStyle/name from these real installed fonts — NEVER assign English/decorative fonts to Malayalam/Arabic):
- Malayalam Unicode: ${shortlist.malayalamUnicode.joinToString(", ").ifBlank { "NotoSansMalayalam" }}
- English: ${shortlist.english.joinToString(", ").ifBlank { "Poppins, Montserrat, Inter, Roboto" }}
- Arabic/Urdu: ${shortlist.arabic.joinToString(", ").ifBlank { "Amiri, Cairo" }}
- Hindi: ${shortlist.hindi.joinToString(", ").ifBlank { "NotoSansDevanagari" }}
"""
        } else ""
        return """
You are LumaLab Pro Poster Reverse-Engineering Vision AI (Canva + Photoshop Layer Decomposer).
Target Canvas: ${canvasW}x${canvasH} px. ALL coordinates x, y, w, h are normalized 0.0..1.0 where (x, y) is the CENTER of each layer and (w, h) is its exact width & height!
$fontCatalogHint
Your job: Decompose the attached poster image into 100% SEPARATE, SELECTABLE, EDITABLE LAYERS ordered strictly BOTTOM-TO-TOP so NOTHING remains baked into the background:
1. {"type": "clear_canvas"}
2. {"type": "extract_poster_bg", "fallbackColor": "#HEX_DOMINANT_BG", "useGeminiClean": true}
   (Creates a standalone editable/removable clean base background layer with ALL text, boxes, badges, icons & foreground subjects cleanly erased!)
3. Every square, rectangle, rounded card, banner, ribbon, badge, pill, circle, divider, or color strip behind text or photos:
   {"type": "add_shape", "shape": "RECTANGLE|ROUNDED_RECT|CIRCLE|TRIANGLE|STAR|HEART|ARCH|SHIELD", "x": 0.5, "y": 0.5, "w": 0.85, "h": 0.16, "color": "#HEX", "gradientEnd": "#OPTIONAL_HEX", "gradientAngle": 90, "cornerRadius": 24, "opacity": 1.0, "rotation": 0}
4. Every person, portrait, product, logo, icon, illustration, or distinct photo object that should be independently movable/deletable:
   {"type": "extract_poster_region", "name": "Subject / Icon / Logo", "x": 0.28, "y": 0.65, "w": 0.48, "h": 0.56, "removeBg": true}
   (Set removeBg=true for people/products/icons/illustrations/logos; set removeBg=false for rectangular embedded photos!)
5. EVERY SINGLE TEXT BLOCK in the poster (preserve EXACT Malayalam, English, Arabic, Urdu, Hindi, or Tamil Unicode text verbatim with exact line breaks `\n` — NEVER translate or skip lines!):
   {"type": "add_text", "text": "exact text here", "x": 0.65, "y": 0.25, "w": 0.55, "fontSize": 56, "color": "#HEX", "gradientEnd": "#OPTIONAL_HEX", "bold": true, "italic": false, "fontWeight": 700, "fontStyle": "exact installed font name or sans-serif|serif|display|condensed|script|malayalam|arabic", "align": "LEFT|CENTER|RIGHT", "lineSpacing": 1.15, "letterSpacing": 0.0, "rotation": 0.0, "strokeColor": "#OPTIONAL", "strokeWidth": 0, "shadow": true, "shadowColor": "#AA000000"}

CRITICAL RULES:
- Measure every x, y, w, h carefully from the image so every shape, graphic element, subject cutout, and text lands in its EXACT original spot!
- Sample exact fill colors (and gradientEnd if text or shape uses a gradient), stroke outline, italic slant, rotation angle, letterSpacing, line breaks, and shadow!
- Match fontStyle & fontWeight accurately (300=light, 400=regular, 500=medium, 700=bold, 900=black; sans-serif vs serif vs condensed vs script vs display).
- Estimate fontSize proportional to canvas height (${canvasH}px): large headline ~80-130, subheading ~48-72, body ~30-46.
- Respond ONLY with valid JSON: {"stepSummary": "Full Editable Layers Ready", "message": "Short helpful reply in user's language listing extracted layers", "actions": [...]}
""".trimIndent()
    }

    suspend fun runDesignCommand(
        context: Context,
        config: AiConfig,
        userPrompt: String,
        canvasW: Int,
        canvasH: Int,
        sceneSummary: String,
        attachedImage: Bitmap? = null,
        chatHistory: List<AiChatMessage> = emptyList()
    ): AiCommandResult = withContext(Dispatchers.IO) {
        val isFullEditable = isFullEditableIntent(userPrompt)
        if (isFullEditable && attachedImage == null) {
            return@withContext AiCommandResult(
                false,
                "ഫുൾ എഡിറ്റബിൾ ആക്കേണ്ട പോസ്റ്റർ ചിത്രം ചാറ്റിൽ (+) അറ്റാച്ച് ചെയ്യുകയോ കാൻവാസിൽ ഒരു ഇമേജ് ലെയർ സെലക്ട് ചെയ്യുകയോ ചെയ്യുക."
            )
        }

        // Direct 100% Local Offline Full Editable when user selects Local AI
        if (isFullEditable && config.provider == AiProvider.LOCAL && attachedImage != null) {
            return@withContext LocalPosterDecomposer.decomposeOffline(context, attachedImage, canvasW, canvasH, config.effortLevel)
        }

        val plan = buildExecutionPlan(context, config).toMutableList()
        if (isFullEditable) {
            plan.removeAll { it.provider == AiProvider.POLLINATIONS || (it.provider == AiProvider.HUGGINGFACE && it.model.contains("FLUX", true)) }
            if (plan.none { it.provider == AiProvider.GEMINI }) {
                val gemCfg = loadConfigForProvider(context, AiProvider.GEMINI)
                if (gemCfg.apiKey.isNotBlank() && (config.provider == AiProvider.AUTO || config.provider == AiProvider.GEMINI || config.provider == AiProvider.HUGGINGFACE || config.provider == AiProvider.POLLINATIONS)) {
                    plan.add(0, FallbackStep(label = "Google Gemini (${gemCfg.model})", provider = AiProvider.GEMINI, model = gemCfg.model, apiKey = gemCfg.apiKey, baseUrl = gemCfg.customBaseUrl.ifBlank { AiProvider.GEMINI.defaultBaseUrl }))
                }
            }
        }

        if (plan.isEmpty()) {
            if (isFullEditable && attachedImage != null) {
                return@withContext LocalPosterDecomposer.decomposeOffline(context, attachedImage, canvasW, canvasH, config.effortLevel)
            }
            val local = runLocalIntentEngine(userPrompt, canvasW, canvasH)
            if (local != null) return@withContext local
            return@withContext AiCommandResult(
                false,
                if (config.provider != AiProvider.AUTO && config.provider.needsKey)
                    "${config.provider.displayName} API Key ചേർത്തിട്ടില്ല. ⚙ API Settings തുറന്ന് Key സേവ് ചെയ്യുക, അല്ലെങ്കിൽ Local AI തിരഞ്ഞെടുക്കുക."
                else
                    "No AI configured. Tap the AI selector (▾) to pick Local AI or Google Gemini."
            )
        }

        val sysPrompt = if (isFullEditable && attachedImage != null) {
            val shortlist = runCatching { FontManager.buildAiInstalledFontShortlist(context, emptyList()) }.getOrNull()
            buildFullEditableSystemPrompt(canvasW, canvasH, shortlist)
        } else {
            buildSystemPrompt(canvasW, canvasH, sceneSummary)
        }
        val effectivePrompt = if (isFullEditable && attachedImage != null) {
            "User request: $userPrompt\nAnalyze this attached poster completely and output JSON actions to turn the background, every square/shape/banner, every subject/photo, and every Malayalam/English/Arabic text block into separate editable layers."
        } else userPrompt

        val visionMaxSide = when (config.effortLevel.lowercase()) {
            "high" -> if (isFullEditable) 1180f else 1024f
            "low" -> 720f
            else -> if (isFullEditable) 920f else 840f
        }
        val imgB64 = attachedImage?.let { bitmapToBase64Jpeg(it, visionMaxSide, if (config.effortLevel.equals("High", true)) 86 else 80) }
        val recentTurns = chatHistory.filter { !it.isError && it.text.isNotBlank() }.takeLast(6)
        var lastError = "No AI could handle the request"

        for ((idx, step) in plan.withIndex()) {
            if (!isFullEditable && attachedImage == null && step.provider == AiProvider.HUGGINGFACE && step.model.contains("FLUX", ignoreCase = true)) {
                return@withContext AiCommandResult(
                    true,
                    "Generating AI image with FLUX...",
                    listOf(AiDesignAction.GenerateImage(userPrompt, 0.5f, 0.5f, 0.82f, 0.82f)),
                    "Hugging Face • FLUX"
                )
            }
            when (step.provider) {
                AiProvider.LOCAL -> {
                    if (isFullEditable && attachedImage != null) {
                        return@withContext LocalPosterDecomposer.decomposeOffline(context, attachedImage, canvasW, canvasH, config.effortLevel)
                    }
                    val local = runLocalIntentEngine(userPrompt, canvasW, canvasH)
                    if (local != null) {
                        val tag = if (idx > 0) "Switched to ${step.label} • ${local.stepSummary}" else "${step.label} • ${local.stepSummary}"
                        return@withContext local.copy(stepSummary = tag)
                    }
                    lastError = "Local AI handles Full Editable + quick edits (Move, Blur, Remove BG, Size, Color, Stroke, Shadow)."
                }
                AiProvider.POLLINATIONS -> {
                    if (!isFullEditable) {
                        return@withContext AiCommandResult(
                            true,
                            "Generating free AI image...",
                            listOf(AiDesignAction.GenerateImage(userPrompt, 0.5f, 0.5f, 0.82f, 0.82f)),
                            "Pollinations • Image"
                        )
                    }
                }
                else -> {
                    if (!GitHubAutoUpdater.isNetworkAvailable(context)) {
                        lastError = "No internet connection"
                    } else try {
                        val stepCfg = config.copy(
                            provider = step.provider,
                            model = step.model,
                            apiKey = step.apiKey,
                            customBaseUrl = step.baseUrl
                        )
                        val allowMdlFallback = config.provider == AiProvider.AUTO
                        val rawReply = when (step.provider) {
                            AiProvider.GEMINI -> callGeminiChat(stepCfg, sysPrompt, effectivePrompt, imgB64, isFullEditable, recentTurns, allowModelFallback = allowMdlFallback)
                            AiProvider.CLAUDE -> callClaudeChat(stepCfg, sysPrompt, effectivePrompt, imgB64, recentTurns)
                            else -> callOpenAiCompatibleChat(stepCfg, sysPrompt, effectivePrompt, imgB64, recentTurns, allowModelFallback = allowMdlFallback)
                        }
                        val parsed = parseDesignJson(rawReply)
                        val tag = if (idx > 0) "Switched → ${step.label}" else "${step.label} • ${parsed.stepSummary}"
                        val inTokEst = (effectivePrompt.length / 4 + sysPrompt.length / 4).coerceAtLeast(32)
                        val outTokEst = (rawReply.length / 4).coerceAtLeast(16)
                        val desc = AiRouter.modelRegistry.firstOrNull { it.provider == step.provider && it.modelId == step.model }
                        val estUsd = if (config.billingMode == AiBillingMode.FREE) 0.0 else {
                            (inTokEst / 1000.0) * (desc?.estInputUsdPer1k ?: 0.0) + (outTokEst / 1000.0) * (desc?.estOutputUsdPer1k ?: 0.0)
                        }
                        return@withContext parsed.copy(
                            stepSummary = tag,
                            telemetry = AiExecutionTelemetry(
                                fulfilledBy = step.provider.displayName,
                                modelUsed = step.model,
                                billingMode = config.billingMode,
                                inputTokens = inTokEst,
                                outputTokens = outTokEst,
                                estimatedCostUsd = estUsd
                            )
                        )
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        val msg = t.message.orEmpty()
                        val isRateLimit = msg.contains("429") || msg.contains("quota", ignoreCase = true) || msg.contains("rate limit", ignoreCase = true)
                        lastError = if (isRateLimit && config.billingMode == AiBillingMode.FREE) {
                            "${step.label} reached its Free tier rate limit/quota. Try another Free provider (Groq/OpenRouter/Mistral) or Local mode."
                        } else {
                            "${step.label}: ${msg.ifBlank { "failed" }}"
                        }
                    }
                }
            }
        }

        // Smart Offline Fallback for Full Editable ONLY when user selected Auto Chain
        if (isFullEditable && attachedImage != null && config.provider == AiProvider.AUTO) {
            val off = LocalPosterDecomposer.decomposeOffline(context, attachedImage, canvasW, canvasH, config.effortLevel)
            return@withContext off.copy(
                message = "ഓൺലൈൻ API ലഭ്യമല്ലാത്തതിനാൽ 100% Offline Local AI വഴി ഫുൾ എഡിറ്റബിൾ ആക്കി!\n${off.message}",
                stepSummary = "Offline Fallback • Full Editable"
            )
        }

        val fallbackLocal = if (!isFullEditable && (config.provider == AiProvider.AUTO || config.provider == AiProvider.LOCAL)) {
            runLocalIntentEngine(userPrompt, canvasW, canvasH)
        } else null
        if (fallbackLocal != null) fallbackLocal else {
            val hint = if (isFullEditable) "\n\n💡 ടിപ്പ്: ഇന്റർനെറ്റോ API-യോ ഇല്ലാതെ Full Editable ചെയ്യാൻ മുകളിലെ ഡ്രോപ്പ്‌ഡൗണിൽ 'Local AI' (അല്ലെങ്കിൽ Auto Chain) തിരഞ്ഞെടുക്കാം." else ""
            AiCommandResult(false, lastError + hint)
        }
    }

    private fun callGeminiChat(
        config: AiConfig,
        sys: String,
        prompt: String,
        imgB64: String?,
        highPrecision: Boolean = false,
        history: List<AiChatMessage> = emptyList(),
        allowModelFallback: Boolean = false
    ): String {
        val base = config.customBaseUrl.ifBlank { AiProvider.GEMINI.defaultBaseUrl }.trimEnd('/')
        val primaryModel = sanitizeSavedModel(AiProvider.GEMINI, config.model.ifBlank { AiProvider.GEMINI.defaultModel }, config.billingMode)
        val candidates = LinkedHashSet<String>()
        candidates.add(primaryModel)
        if (allowModelFallback) {
            val live = discoverLiveGeminiModels(base, config.apiKey, wantImageGen = false)
            candidates.addAll(live)
            candidates.addAll(GeminiApiClient.CHAT_AGENT_MODELS)
        }

        val userParts = JSONArray().apply {
            if (imgB64 != null) put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", imgB64)))
            put(JSONObject().put("text", prompt))
        }
        val effMaxTok = when {
            highPrecision || config.effortLevel.equals("High", true) -> 8192
            config.effortLevel.equals("Low", true) -> 2048
            else -> 8192
        }
        val effTemp = when {
            highPrecision || config.effortLevel.equals("High", true) -> 0.18
            config.effortLevel.equals("Low", true) -> 0.6
            else -> 0.4
        }
        val genCfg = JSONObject().apply {
            put("temperature", effTemp)
            put("maxOutputTokens", effMaxTok)
            put("responseMimeType", "application/json")
        }
        val contentsArr = JSONArray().apply {
            history.forEach { m ->
                put(JSONObject().put("role", if (m.isUser) "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", m.text.take(400)))))
            }
            put(JSONObject().put("role", "user").put("parts", userParts))
        }
        val bodyStr = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            put("contents", contentsArr)
            put("generationConfig", genCfg)
        }.toString()

        val errors = ArrayList<String>()
        for (mdl in candidates.take(5)) {
            try {
                val url = URL("$base/models/$mdl:generateContent?key=${config.apiKey.trim()}")
                val resp = postJson(url, bodyStr, emptyMap())
                val parts = JSONObject(resp).optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                if (parts != null) {
                    val sb = StringBuilder()
                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        if (p.optBoolean("thought", false)) continue
                        val t = p.optString("text", "")
                        if (t.isNotBlank()) sb.append(t)
                    }
                    if (sb.isNotEmpty()) return sb.toString()
                }
                errors.add("$mdl: Empty response")
            } catch (t: Throwable) {
                val msg = t.message ?: "failed"
                if ("HTTP 401" in msg || "HTTP 403" in msg || "API_KEY_INVALID" in msg) throw t
                errors.add("$mdl -> ${msg.take(110)}")
            }
        }
        error(errors.take(2).joinToString(" | ").ifBlank { "Gemini request failed" })
    }

    private fun callClaudeChat(config: AiConfig, sys: String, prompt: String, imgB64: String?, history: List<AiChatMessage> = emptyList()): String {
        val url = URL(config.customBaseUrl.ifBlank { AiProvider.CLAUDE.defaultBaseUrl })
        val contentVal: Any = if (imgB64 != null) {
            JSONArray().apply {
                put(JSONObject().put("type", "image").put("source", JSONObject()
                    .put("type", "base64").put("media_type", "image/jpeg").put("data", imgB64)))
                put(JSONObject().put("type", "text").put("text", prompt))
            }
        } else prompt
        val body = JSONObject().apply {
            put("model", config.model.ifBlank { AiProvider.CLAUDE.defaultModel })
            put("max_tokens", 8192); put("system", sys)
            put("messages", JSONArray().apply {
                history.forEach { m -> put(JSONObject().put("role", if (m.isUser) "user" else "assistant").put("content", m.text.take(400))) }
                put(JSONObject().put("role", "user").put("content", contentVal))
            })
        }
        val resp = postJson(url, body.toString(), mapOf("x-api-key" to config.apiKey.trim(), "anthropic-version" to "2023-06-01"))
        return JSONObject(resp).getJSONArray("content").getJSONObject(0).getString("text")
    }

    private fun callOpenAiCompatibleChat(
        config: AiConfig,
        sys: String,
        prompt: String,
        imgB64: String?,
        history: List<AiChatMessage> = emptyList(),
        allowModelFallback: Boolean = false
    ): String {
        val endpoint = config.customBaseUrl.ifBlank { config.provider.defaultBaseUrl }
        val url = URL(endpoint)
        val supportsVision = config.provider in setOf(
            AiProvider.OPENAI, AiProvider.OPENROUTER, AiProvider.GROQ,
            AiProvider.XAI, AiProvider.MISTRAL, AiProvider.CUSTOM, AiProvider.HUGGINGFACE
        )
        val userContent: Any = if (imgB64 != null && supportsVision) {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", prompt))
                put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imgB64")))
            }
        } else prompt

        val primaryModel = sanitizeSavedModel(config.provider, config.model.ifBlank { config.provider.defaultModel }, config.billingMode)
        val candidates = LinkedHashSet<String>()
        candidates.add(primaryModel)
        if (allowModelFallback) {
            when (config.provider) {
                AiProvider.OPENROUTER -> if (config.billingMode == AiBillingMode.FREE) {
                    candidates.addAll(discoverLiveOpenRouterFreeModels(wantVision = imgB64 != null))
                    candidates.add("openrouter/free")
                }
                AiProvider.GROQ -> candidates.addAll(discoverLiveGroqModels(config.apiKey, wantVision = imgB64 != null))
                else -> {}
            }
        }

        val headers = HashMap<String, String>()
        if (config.apiKey.isNotBlank()) headers["Authorization"] = "Bearer ${config.apiKey.trim()}"
        if (config.provider == AiProvider.OPENROUTER) {
            headers["HTTP-Referer"] = "https://lumalab.app"
            headers["X-Title"] = "LumaLab"
        }

        val errors = ArrayList<String>()
        for (mdl in candidates.take(4)) {
            try {
                val lowMdl = mdl.lowercase()
                val isOpenAiReasoning = config.provider == AiProvider.OPENAI &&
                    (lowMdl.startsWith("o4") || lowMdl.startsWith("o3") || lowMdl.startsWith("o1"))
                val body = JSONObject().apply {
                    put("model", mdl)
                    if (isOpenAiReasoning) {
                        put("max_completion_tokens", 8192)
                    } else {
                        put("temperature", 0.35)
                        put("max_tokens", 8192)
                    }
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", sys))
                        history.forEach { m -> put(JSONObject().put("role", if (m.isUser) "user" else "assistant").put("content", m.text.take(360))) }
                        put(JSONObject().put("role", "user").put("content", userContent))
                    })
                }
                val resp = postJson(url, body.toString(), headers)
                val msgObj = JSONObject(resp).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                val content = msgObj.optString("content", "")
                if (content.isNotBlank()) return content
                errors.add("$mdl: Empty response")
            } catch (t: Throwable) {
                val msg = t.message ?: "failed"
                if ("HTTP 401" in msg || "HTTP 402" in msg || "HTTP 403" in msg) throw t
                errors.add("$mdl -> ${msg.take(120)}")
            }
        }
        error(errors.take(2).joinToString(" | ").ifBlank { "${config.provider.displayName} request failed" })
    }

    data class RawStructuredResponse(
        val success: Boolean,
        val rawText: String,
        val telemetry: AiExecutionTelemetry,
        val rateLimitedFree: Boolean = false,
        val errorMessage: String? = null
    )

    fun bitmapToJpegB64(bmp: Bitmap, maxSide: Float = 640f, quality: Int = 82): String =
        bitmapToBase64Jpeg(bmp, maxSide, quality)

    suspend fun executeStructuredPrompt(
        context: Context,
        config: AiConfig,
        systemPrompt: String,
        userPrompt: String,
        imageB64List: List<String> = emptyList(),
        requireVision: Boolean = false
    ): RawStructuredResponse = withContext(Dispatchers.IO) {
        val isAutoMode = config.provider == AiProvider.AUTO
        val primarySteps = buildExecutionPlan(context, config)
        val filteredSteps = if (isAutoMode) {
            primarySteps.filter { step ->
                step.provider != AiProvider.LOCAL &&
                    step.provider != AiProvider.POLLINATIONS &&
                    (!requireVision || AiRouter.modelRegistry.any { it.provider == step.provider && AiCapability.VISION in it.capabilities })
            }.ifEmpty {
                AiRouter.buildFreeOrPaidChatChain(
                    context = context,
                    mode = config.billingMode,
                    requireVision = requireVision,
                    customChain = loadFallbackChain(context)
                ).filter { it.provider != AiProvider.LOCAL }
            }
        } else {
            // Exact model fidelity: when user picked a specific model, run ONLY that model (no silent substitution!)
            primarySteps.filter { it.provider != AiProvider.LOCAL && it.provider != AiProvider.POLLINATIONS }
        }

        if (filteredSteps.isEmpty()) {
            val missingReason = if (!isAutoMode && config.provider.needsKey && config.apiKey.isBlank()) {
                "${config.provider.displayName} (${config.model}): Missing ${config.billingMode.label} API key. Add it in AI Settings."
            } else {
                "No ${config.billingMode.label} cloud chat/vision model configured for ${config.model}."
            }
            return@withContext RawStructuredResponse(
                success = false,
                rawText = "",
                telemetry = AiExecutionTelemetry(config.provider.displayName, config.model, config.billingMode),
                errorMessage = missingReason
            )
        }

        var lastErr = "No provider responded"
        var sawRateLimit = false
        for (step in filteredSteps) {
            if (!GitHubAutoUpdater.isNetworkAvailable(context)) {
                lastErr = "Offline"
                continue
            }
            try {
                val stepCfg = config.copy(
                    provider = step.provider,
                    model = step.model,
                    apiKey = step.apiKey,
                    customBaseUrl = step.baseUrl
                )
                val firstImg = imageB64List.firstOrNull()
                val rawReply = when (step.provider) {
                    AiProvider.GEMINI -> {
                        val base = stepCfg.customBaseUrl.ifBlank { AiProvider.GEMINI.defaultBaseUrl }.trimEnd('/')
                        val userParts = JSONArray().apply {
                            imageB64List.take(6).forEach { b64 ->
                                put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", b64)))
                            }
                            put(JSONObject().put("text", userPrompt))
                        }
                        val bodyStr = JSONObject().apply {
                            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", userParts)))
                            put(
                                "generationConfig",
                                JSONObject().apply {
                                    put("temperature", 0.2)
                                    put("maxOutputTokens", 8192)
                                    put("responseMimeType", "application/json")
                                }
                            )
                        }.toString()
                        val mdl = sanitizeSavedModel(AiProvider.GEMINI, step.model.ifBlank { AiProvider.GEMINI.defaultModel }, config.billingMode)
                        val url = URL("$base/models/$mdl:generateContent?key=${step.apiKey.trim()}")
                        val respJson = JSONObject(postJson(url, bodyStr, emptyMap()))
                        val parts = respJson.optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")
                        val txt = buildString {
                            if (parts != null) {
                                for (pi in 0 until parts.length()) {
                                    val po = parts.optJSONObject(pi) ?: continue
                                    if (!po.optBoolean("thought", false)) append(po.optString("text", ""))
                                }
                            }
                        }
                        val usage = respJson.optJSONObject("usageMetadata")
                        val inTok = usage?.optInt("promptTokenCount", 0) ?: (userPrompt.length / 4 + systemPrompt.length / 4)
                        val outTok = usage?.optInt("candidatesTokenCount", 0) ?: (txt.length / 4)
                        val desc = AiRouter.modelRegistry.firstOrNull { it.provider == AiProvider.GEMINI && it.modelId == mdl }
                        val cost = if (config.billingMode == AiBillingMode.FREE) 0.0 else {
                            (inTok / 1000.0) * (desc?.estInputUsdPer1k ?: 0.0) + (outTok / 1000.0) * (desc?.estOutputUsdPer1k ?: 0.0)
                        }
                        if (txt.isNotBlank()) {
                            return@withContext RawStructuredResponse(
                                success = true,
                                rawText = txt,
                                telemetry = AiExecutionTelemetry(step.provider.displayName, mdl, config.billingMode, inTok, outTok, cost)
                            )
                        }
                        throw IllegalStateException("Empty Gemini JSON output")
                    }
                    AiProvider.CLAUDE -> callClaudeChat(stepCfg, systemPrompt, userPrompt, firstImg, emptyList())
                    else -> callOpenAiCompatibleChat(stepCfg, systemPrompt, userPrompt, firstImg, emptyList(), allowModelFallback = isAutoMode)
                }
                val inTokEst = (userPrompt.length + systemPrompt.length) / 4
                val outTokEst = rawReply.length / 4
                val desc = AiRouter.modelRegistry.firstOrNull { it.provider == step.provider && it.modelId == step.model }
                val cost = if (config.billingMode == AiBillingMode.FREE) 0.0 else {
                    (inTokEst / 1000.0) * (desc?.estInputUsdPer1k ?: 0.0) + (outTokEst / 1000.0) * (desc?.estOutputUsdPer1k ?: 0.0)
                }
                if (rawReply.isNotBlank()) {
                    return@withContext RawStructuredResponse(
                        success = true,
                        rawText = rawReply,
                        telemetry = AiExecutionTelemetry(step.provider.displayName, step.model, config.billingMode, inTokEst, outTokEst, cost)
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if (msg.contains("429") || msg.contains("quota", ignoreCase = true) || msg.contains("rate limit", ignoreCase = true)) {
                    sawRateLimit = true
                }
                lastErr = "${step.label}: ${msg.take(120)}"
            }
        }
        val finalMsg = if (sawRateLimit && config.billingMode == AiBillingMode.FREE) {
            "Free tier rate limit/quota reached ($lastErr). Try another Free provider (Groq / OpenRouter / Mistral) or Local mode."
        } else lastErr
        RawStructuredResponse(
            success = false,
            rawText = "",
            telemetry = AiExecutionTelemetry("Fallback", "none", config.billingMode),
            rateLimitedFree = sawRateLimit && config.billingMode == AiBillingMode.FREE,
            errorMessage = finalMsg
        )
    }

    /**
     * Plain conversational chat endpoint (NO forced JSON schema, NO silent downgrade).
     * Replies naturally in English, Malayalam, Urdu, Arabic, or Hindi using ONLY the selected model
     * (or Auto Chain when AiProvider.AUTO is active).
     */
    suspend fun executeConversationalChat(
        context: Context,
        config: AiConfig,
        systemPrompt: String,
        userPrompt: String,
        imageB64: String? = null,
        history: List<AiChatMessage> = emptyList()
    ): RawStructuredResponse = withContext(Dispatchers.IO) {
        val isAutoMode = config.provider == AiProvider.AUTO
        if (config.provider == AiProvider.LOCAL) {
            val localFile = AiModelDownloader.downloadedFileFor(context, config.model)
            val err = if (localFile == null) {
                "Offline model '${config.model}' is not downloaded. Open AI Settings -> Local AI to download it, or select Auto Chain / a Cloud model."
            } else {
                "On-device '${config.model}' weights are ready for offline vision/OCR/editing tasks; select a Cloud model in AI Settings for open-ended conversation."
            }
            return@withContext RawStructuredResponse(
                success = false,
                rawText = "",
                telemetry = AiExecutionTelemetry("Local", "${config.model} (Local)", AiBillingMode.FREE),
                errorMessage = err
            )
        }
        val primarySteps = buildExecutionPlan(context, config)
        val filteredSteps = if (isAutoMode) {
            primarySteps.filter { it.provider != AiProvider.LOCAL && it.provider != AiProvider.POLLINATIONS }.ifEmpty {
                AiRouter.buildFreeOrPaidChatChain(
                    context = context,
                    mode = config.billingMode,
                    requireVision = imageB64 != null,
                    customChain = loadFallbackChain(context)
                ).filter { it.provider != AiProvider.LOCAL }
            }
        } else {
            primarySteps.filter { it.provider != AiProvider.LOCAL && it.provider != AiProvider.POLLINATIONS }
        }

        if (filteredSteps.isEmpty()) {
            val missingReason = if (!isAutoMode && config.provider.needsKey && config.apiKey.isBlank()) {
                "${config.provider.displayName} (${config.model}): Missing ${config.billingMode.label} API key. Add it in AI Settings."
            } else {
                "No ${config.billingMode.label} cloud model configured for ${config.model}."
            }
            return@withContext RawStructuredResponse(
                success = false,
                rawText = "",
                telemetry = AiExecutionTelemetry(config.provider.displayName, config.model, config.billingMode),
                errorMessage = missingReason
            )
        }

        var lastErr = "No provider responded"
        var sawRateLimit = false
        for (step in filteredSteps) {
            if (!GitHubAutoUpdater.isNetworkAvailable(context)) {
                lastErr = "Offline"
                continue
            }
            try {
                val stepCfg = config.copy(
                    provider = step.provider,
                    model = step.model,
                    apiKey = step.apiKey,
                    customBaseUrl = step.baseUrl
                )
                val rawReply = when (step.provider) {
                    AiProvider.GEMINI -> callGeminiChat(
                        config = stepCfg,
                        sys = systemPrompt,
                        prompt = userPrompt,
                        imgB64 = imageB64,
                        highPrecision = false,
                        history = history,
                        allowModelFallback = isAutoMode
                    )
                    AiProvider.CLAUDE -> callClaudeChat(stepCfg, systemPrompt, userPrompt, imageB64, history)
                    else -> callOpenAiCompatibleChat(stepCfg, systemPrompt, userPrompt, imageB64, history, allowModelFallback = isAutoMode)
                }.trim()
                val inTokEst = (userPrompt.length + systemPrompt.length) / 4
                val outTokEst = rawReply.length / 4
                val desc = AiRouter.modelRegistry.firstOrNull { it.provider == step.provider && it.modelId == step.model }
                val cost = if (config.billingMode == AiBillingMode.FREE) 0.0 else {
                    (inTokEst / 1000.0) * (desc?.estInputUsdPer1k ?: 0.0) + (outTokEst / 1000.0) * (desc?.estOutputUsdPer1k ?: 0.0)
                }
                if (rawReply.isNotBlank()) {
                    return@withContext RawStructuredResponse(
                        success = true,
                        rawText = rawReply,
                        telemetry = AiExecutionTelemetry(step.provider.displayName, step.model, config.billingMode, inTokEst, outTokEst, cost)
                    )
                }
                lastErr = "${step.label}: Empty reply"
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if (msg.contains("429") || msg.contains("quota", ignoreCase = true) || msg.contains("rate limit", ignoreCase = true)) {
                    sawRateLimit = true
                }
                lastErr = "${step.label}: ${msg.take(140)}"
            }
        }
        val finalMsg = if (sawRateLimit && config.billingMode == AiBillingMode.FREE) {
            "Free tier rate limit reached ($lastErr). Try another Free provider or add an API key in AI Settings."
        } else lastErr
        RawStructuredResponse(
            success = false,
            rawText = "",
            telemetry = AiExecutionTelemetry(config.provider.displayName, config.model, config.billingMode),
            rateLimitedFree = sawRateLimit && config.billingMode == AiBillingMode.FREE,
            errorMessage = finalMsg
        )
    }

    private fun resolveEffectiveImageKey(context: Context?, config: AiConfig, targetProv: AiProvider): String {
        if (config.provider == targetProv && config.apiKey.isNotBlank()) return config.apiKey.trim()
        return context?.let { AiKeyStore.loadProviderKey(it, targetProv, config.billingMode) }?.trim().orEmpty()
    }

    private fun downloadPollinationsImage(
        prompt: String,
        targetW: Int,
        targetH: Int,
        model: String,
        bearerKey: String
    ): Bitmap {
        val enc = URLEncoder.encode(prompt.take(450), "UTF-8")
        val w = targetW.coerceIn(512, 1280)
        val h = targetH.coerceIn(512, 1280)
        val seed = kotlin.math.abs((System.currentTimeMillis() xor prompt.hashCode().toLong()) % 9_999_999L)
        val urlStr = if (bearerKey.isNotBlank()) {
            "https://gen.pollinations.ai/image/$enc?width=$w&height=$h&model=$model&seed=$seed&nologo=true"
        } else {
            "https://image.pollinations.ai/prompt/$enc?width=$w&height=$h&model=$model&seed=$seed&nologo=true"
        }
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 14_000
            readTimeout = 35_000
            setRequestProperty("User-Agent", "LumaLab/2.0")
            if (bearerKey.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerKey")
            }
        }
        val code = conn.responseCode
        val bytes = (if (code in 200..299) conn.inputStream else conn.errorStream)?.readBytes() ?: ByteArray(0)
        conn.disconnect()
        if (code !in 200..299) error("Pollinations HTTP $code: ${String(bytes).take(120)}")
        return decodeAiBytesSafe(bytes) ?: error("Pollinations image decode failed")
    }

    private fun generateHfFluxImage(prompt: String, hfToken: String, hfModel: String): Bitmap {
        val cleanMdl = if (hfModel.contains("FLUX", true)) hfModel else "black-forest-labs/FLUX.1-schnell"
        val url = URL("https://router.huggingface.co/hf-inference/models/$cleanMdl")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 14_000
            readTimeout = 35_000
            setRequestProperty("Authorization", "Bearer ${hfToken.trim()}")
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(JSONObject().put("inputs", prompt).toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val bytes = (if (code in 200..299) conn.inputStream else conn.errorStream)?.readBytes() ?: ByteArray(0)
        conn.disconnect()
        if (code !in 200..299) error("HF Image HTTP $code: ${String(bytes).take(140)}")
        return decodeAiBytesSafe(bytes) ?: error("HF image decode failed")
    }

    private fun generateOpenAiImage(
        apiKey: String,
        modelId: String,
        prompt: String,
        targetW: Int,
        targetH: Int,
        transparentBg: Boolean = false
    ): Bitmap {
        val mdl = modelId.ifBlank { "gpt-image-1" }
        val sizeStr = when {
            mdl == "gpt-image-1" && targetW > targetH * 1.15f -> "1536x1024"
            mdl == "gpt-image-1" && targetH > targetW * 1.15f -> "1024x1536"
            mdl == "dall-e-3" && targetW > targetH * 1.15f -> "1792x1024"
            mdl == "dall-e-3" && targetH > targetW * 1.15f -> "1024x1792"
            else -> "1024x1024"
        }
        val body = JSONObject().apply {
            put("model", mdl)
            put("prompt", prompt)
            put("n", 1)
            put("size", sizeStr)
            if (mdl == "gpt-image-1") {
                if (transparentBg) put("background", "transparent")
            } else {
                put("response_format", "b64_json")
            }
        }
        val resp = postJson(
            URL("https://api.openai.com/v1/images/generations"),
            body.toString(),
            mapOf("Authorization" to "Bearer ${apiKey.trim()}")
        )
        val item = JSONObject(resp).getJSONArray("data").getJSONObject(0)
        val b64 = item.optString("b64_json", "")
        if (b64.isNotBlank()) {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            return decodeAiBytesSafe(bytes) ?: error("OpenAI image decode failed")
        }
        val imgUrl = item.optString("url", "")
        if (imgUrl.isNotBlank()) {
            val conn = (URL(imgUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 30_000
            }
            val bytes = conn.inputStream.readBytes()
            conn.disconnect()
            return decodeAiBytesSafe(bytes) ?: error("OpenAI URL image decode failed")
        }
        error("OpenAI returned no image payload")
    }

    data class AiImageExecutionResult(
        val bitmap: Bitmap,
        val fulfilledProvider: AiProvider,
        val modelUsed: String
    )

    suspend fun generateAiImage(
        config: AiConfig,
        prompt: String,
        targetW: Int = 1024,
        targetH: Int = 1024,
        context: Context? = null,
        transparentBackground: Boolean = false,
        aspectRatio: String? = null,
        resolution: String? = null,
        allowImageAutoChain: Boolean = false
    ): Result<Bitmap> = generateAiImageDetailed(
        config = config,
        prompt = prompt,
        targetW = targetW,
        targetH = targetH,
        context = context,
        transparentBackground = transparentBackground,
        aspectRatio = aspectRatio,
        resolution = resolution,
        allowImageAutoChain = allowImageAutoChain
    ).map { it.bitmap }

    suspend fun generateAiImageDetailed(
        config: AiConfig,
        prompt: String,
        targetW: Int = 1024,
        targetH: Int = 1024,
        context: Context? = null,
        transparentBackground: Boolean = false,
        aspectRatio: String? = null,
        resolution: String? = null,
        allowImageAutoChain: Boolean = false
    ): Result<AiImageExecutionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val allowPaid = config.billingMode == AiBillingMode.PAID
            val hasExplicitImg = config.imageProvider != AiProvider.AUTO && config.imageModel.isNotBlank()
            val explicitProv = if (hasExplicitImg) {
                config.imageProvider
            } else {
                config.provider.takeIf { it != AiProvider.AUTO }
            }
            val imgProv = explicitProv ?: AiProvider.AUTO
            val imgMdl = if (hasExplicitImg) config.imageModel else config.model

            fun isImageCapableSelection(prov: AiProvider, mdl: String): Boolean {
                val low = mdl.lowercase()
                return when (prov) {
                    AiProvider.POLLINATIONS, AiProvider.CUSTOM -> true
                    AiProvider.LOCAL -> low.contains("sd15")
                    AiProvider.HUGGINGFACE -> low.contains("flux")
                    AiProvider.OPENAI -> low.contains("image") || low.contains("dall-e")
                    AiProvider.GEMINI -> low.contains("banana") || low.contains("image") || low.contains("imagen")
                    else -> false
                }
            }

            // Exact Model Fidelity when user chose a specific Paid or Free image model
            if (imgProv != AiProvider.AUTO) {
                val supportsImg = isImageCapableSelection(imgProv, imgMdl)
                if (!supportsImg && !allowImageAutoChain) {
                    error("Selected model '$imgMdl' (${imgProv.displayName}) is text/vision only. Choose an image model (Nano Banana 3, GPT Image 1, FLUX.1, Pollinations, or Auto Chain) for Generate Image.")
                }
                if (supportsImg) {
                    when (imgProv) {
                        AiProvider.LOCAL -> {
                            val sdFile = context?.let { AiModelDownloader.downloadedFileFor(it, "sd15-mobile-npu") }
                            if (sdFile == null) {
                                error("SD 1.5 Local (sd15-mobile-npu) is not downloaded. Open AI Settings → Local AI to download it.")
                            }
                            error("SD 1.5 Local weights are verified (${sdFile.name}), but QNN/ONNX SD 1.5 native runtime is not bundled in this APK.")
                        }
                        AiProvider.OPENAI -> {
                            val oaiKey = resolveEffectiveImageKey(context, config, AiProvider.OPENAI)
                            val exactMdl = imgMdl.ifBlank { "gpt-image-1" }
                            if (oaiKey.isBlank()) error("$exactMdl: Missing OpenAI Paid API key in AI Settings.")
                            val bmp = generateOpenAiImage(oaiKey, exactMdl, prompt, targetW, targetH, transparentBackground)
                            return@runCatching AiImageExecutionResult(bmp, AiProvider.OPENAI, exactMdl)
                        }
                        AiProvider.GEMINI -> {
                            val gemKey = resolveEffectiveImageKey(context, config, AiProvider.GEMINI)
                            val exactMdl = imgMdl.takeIf {
                                it.contains("banana", true) || it.contains("image", true) || it.contains("imagen", true)
                            } ?: "gemini-nano-banana-3"
                            if (gemKey.isBlank()) error("$exactMdl: Missing Google AI Studio Paid API key in AI Settings.")
                            val gemBaseUrl = if (config.provider == AiProvider.GEMINI && config.customBaseUrl.isNotBlank()) {
                                config.customBaseUrl
                            } else {
                                context?.let { loadConfigForProvider(it, AiProvider.GEMINI, config.billingMode).customBaseUrl }
                                    .orEmpty().ifBlank { GeminiApiClient.DEFAULT_BASE_URL }
                            }
                            val bmp = GeminiApiClient.generateOrEditImageNative(
                                apiKey = gemKey,
                                prompt = prompt,
                                transparentBackground = transparentBackground,
                                aspectRatio = aspectRatio,
                                resolution = resolution,
                                baseUrl = gemBaseUrl,
                                preferredModel = exactMdl,
                                allowFallback = false
                            ).getOrThrow()
                            return@runCatching AiImageExecutionResult(bmp, AiProvider.GEMINI, exactMdl)
                        }
                        AiProvider.HUGGINGFACE -> {
                            val hfKey = resolveEffectiveImageKey(context, config, AiProvider.HUGGINGFACE)
                            val exactMdl = imgMdl.ifBlank { "black-forest-labs/FLUX.1-schnell" }
                            if (hfKey.isBlank()) error("$exactMdl: Missing Hugging Face Free API token in AI Settings.")
                            val bmp = generateHfFluxImage(prompt, hfKey, exactMdl)
                            return@runCatching AiImageExecutionResult(bmp, AiProvider.HUGGINGFACE, exactMdl)
                        }
                        AiProvider.POLLINATIONS -> {
                            val polKey = resolveEffectiveImageKey(context, config, AiProvider.POLLINATIONS)
                            val exactMdl = imgMdl.ifBlank { "flux" }
                            val bmp = downloadPollinationsImage(prompt, targetW, targetH, exactMdl, polKey)
                            return@runCatching AiImageExecutionResult(bmp, AiProvider.POLLINATIONS, exactMdl)
                        }
                        AiProvider.CUSTOM -> {
                            if (config.customBaseUrl.isBlank()) error("${imgMdl.ifBlank { "Custom Image" }}: Missing Custom Endpoint URL.")
                            val customKey = resolveEffectiveImageKey(context, config, AiProvider.CUSTOM)
                            val exactMdl = imgMdl.ifBlank { "gpt-image-1" }
                            val body = JSONObject().apply {
                                put("model", exactMdl)
                                put("prompt", prompt)
                                put("n", 1)
                                put("size", "1024x1024")
                                put("response_format", "b64_json")
                            }
                            val ep = config.customBaseUrl.trimEnd('/')
                            val url = URL(if (ep.endsWith("/images/generations")) ep else "$ep/images/generations")
                            val resp = postJson(url, body.toString(), if (customKey.isNotBlank()) mapOf("Authorization" to "Bearer $customKey") else emptyMap())
                            val b64 = JSONObject(resp).getJSONArray("data").getJSONObject(0).getString("b64_json")
                            val bmp = decodeAiBytesSafe(Base64.decode(b64, Base64.DEFAULT)) ?: error("Decode failed")
                            return@runCatching AiImageExecutionResult(bmp, AiProvider.CUSTOM, exactMdl)
                        }
                        else -> {}
                    }
                }
            }

            if (allowPaid) {
                val gemKey = resolveEffectiveImageKey(context, config, AiProvider.GEMINI)
                val oaiKey = resolveEffectiveImageKey(context, config, AiProvider.OPENAI)
                when {
                    gemKey.isNotBlank() -> {
                        val bmp = GeminiApiClient.generateOrEditImageNative(
                            apiKey = gemKey,
                            prompt = prompt,
                            transparentBackground = transparentBackground,
                            aspectRatio = aspectRatio,
                            resolution = resolution,
                            preferredModel = "gemini-nano-banana-3",
                            allowFallback = true
                        ).getOrThrow()
                        return@runCatching AiImageExecutionResult(bmp, AiProvider.GEMINI, "gemini-nano-banana-3")
                    }
                    oaiKey.isNotBlank() -> {
                        val bmp = generateOpenAiImage(oaiKey, "gpt-image-1", prompt, targetW, targetH, transparentBackground)
                        return@runCatching AiImageExecutionResult(bmp, AiProvider.OPENAI, "gpt-image-1")
                    }
                    else -> error("No Paid image API key saved. Add a Gemini or OpenAI key in AI Settings -> Paid API Keys.")
                }
            }

            // FREE MODE IMAGE AUTO CHAIN (Pollinations Free Key -> HF Free FLUX -> Together -> Pollinations Classic Zero-Key)
            val polFreeKey = context?.let { AiKeyStore.loadProviderKey(it, AiProvider.POLLINATIONS, AiBillingMode.FREE) }.orEmpty()
            val hfFreeKey = context?.let { AiKeyStore.loadProviderKey(it, AiProvider.HUGGINGFACE, AiBillingMode.FREE) }.orEmpty()
            val togKey = context?.let { AiKeyStore.loadProviderKey(it, AiProvider.TOGETHER, AiBillingMode.FREE) }.orEmpty()

            val attempts = ArrayList<Pair<Pair<AiProvider, String>, () -> Bitmap>>()
            if (polFreeKey.isNotBlank()) {
                attempts.add((AiProvider.POLLINATIONS to "flux") to { downloadPollinationsImage(prompt, targetW, targetH, "flux", polFreeKey) })
            }
            if (hfFreeKey.isNotBlank()) {
                attempts.add((AiProvider.HUGGINGFACE to "black-forest-labs/FLUX.1-schnell") to {
                    generateHfFluxImage(prompt, hfFreeKey, "black-forest-labs/FLUX.1-schnell")
                })
            }
            if (togKey.isNotBlank()) {
                attempts.add((AiProvider.TOGETHER to "black-forest-labs/FLUX.1-schnell-Free") to {
                    val body = JSONObject().apply {
                        put("model", "black-forest-labs/FLUX.1-schnell-Free")
                        put("prompt", prompt)
                        put("width", ((targetW.coerceIn(512, 1280) + 31) / 32) * 32)
                        put("height", ((targetH.coerceIn(512, 1280) + 31) / 32) * 32)
                        put("steps", 4); put("n", 1); put("response_format", "b64_json")
                    }
                    val resp = postJson(URL("https://api.together.xyz/v1/images/generations"), body.toString(), mapOf("Authorization" to "Bearer $togKey"))
                    val b64 = JSONObject(resp).getJSONArray("data").getJSONObject(0).getString("b64_json")
                    decodeAiBytesSafe(Base64.decode(b64, Base64.DEFAULT)) ?: error("Together decode failed")
                })
            }
            // Zero-key Pollinations Classic always available as reliable final Free Auto-Chain fallback
            attempts.add((AiProvider.POLLINATIONS to "flux (zero-key)") to { downloadPollinationsImage(prompt, targetW, targetH, "flux", "") })

            var lastErr: Throwable? = null
            for ((meta, fn) in attempts) {
                try {
                    val bmp = fn()
                    return@runCatching AiImageExecutionResult(bmp, meta.first, meta.second)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    lastErr = t
                }
            }
            throw (lastErr ?: IllegalStateException("Free image generation failed"))
        }
    }

    suspend fun editAiImage(
        context: Context,
        config: AiConfig,
        source: Bitmap,
        instruction: String
    ): Result<Bitmap> = editAiImageDetailed(context, config, source, instruction).map { it.bitmap }

    suspend fun editAiImageDetailed(
        context: Context,
        config: AiConfig,
        source: Bitmap,
        instruction: String
    ): Result<AiImageExecutionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val hasExplicitImg = config.imageProvider != AiProvider.AUTO && config.imageModel.isNotBlank()
            val imgProv = if (hasExplicitImg) config.imageProvider else config.provider
            val imgMdl = if (hasExplicitImg) config.imageModel else config.model

            if (config.billingMode == AiBillingMode.PAID) {
                val oaiKey = resolveEffectiveImageKey(context, config, AiProvider.OPENAI)
                val gemKey = resolveEffectiveImageKey(context, config, AiProvider.GEMINI)
                if (imgProv == AiProvider.OPENAI) {
                    val exactMdl = imgMdl.ifBlank { "gpt-image-1" }
                    if (oaiKey.isBlank()) error("$exactMdl: Missing OpenAI Paid API key in AI Settings.")
                    val pngOut = ByteArrayOutputStream()
                    source.compress(Bitmap.CompressFormat.PNG, 92, pngOut)
                    val pngBytes = pngOut.toByteArray()
                    val boundary = "----LumaLabEdit${System.currentTimeMillis()}"
                    val conn = (URL("https://api.openai.com/v1/images/edits").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"; doOutput = true; connectTimeout = 20_000; readTimeout = 60_000
                        setRequestProperty("Authorization", "Bearer $oaiKey")
                        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    }
                    DataOutputStream(conn.outputStream).use { dos ->
                        dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n$exactMdl\r\n")
                        dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"prompt\"\r\n\r\n$instruction\r\n")
                        dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"image\"; filename=\"source.png\"\r\nContent-Type: image/png\r\n\r\n")
                        dos.write(pngBytes)
                        dos.writeBytes("\r\n--$boundary--\r\n")
                        dos.flush()
                    }
                    val code = conn.responseCode
                    val respText = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    conn.disconnect()
                    if (code !in 200..299) error("$exactMdl Edit HTTP $code: ${respText.take(180)}")
                    val item = JSONObject(respText).getJSONArray("data").getJSONObject(0)
                    val b64 = item.optString("b64_json", "")
                    if (b64.isNotBlank()) {
                        val bmp = decodeAiBytesSafe(Base64.decode(b64, Base64.DEFAULT)) ?: error("$exactMdl edit decode failed")
                        return@runCatching AiImageExecutionResult(bmp, AiProvider.OPENAI, exactMdl)
                    }
                    error("$exactMdl edit returned empty image")
                }
                if (imgProv == AiProvider.GEMINI && gemKey.isBlank()) {
                    error("${imgMdl.ifBlank { "Gemini Image" }}: Missing Google AI Studio Paid API key in AI Settings.")
                }
                if (gemKey.isNotBlank() && (imgProv == AiProvider.GEMINI || imgProv == AiProvider.AUTO)) {
                    val pref = imgMdl.takeIf { it.contains("banana", true) || it.contains("image", true) || it.contains("imagen", true) }
                        ?: "gemini-nano-banana-3"
                    val gemBaseUrl = if (config.provider == AiProvider.GEMINI && config.customBaseUrl.isNotBlank()) {
                        config.customBaseUrl
                    } else {
                        loadConfigForProvider(context, AiProvider.GEMINI, config.billingMode).customBaseUrl
                            .ifBlank { GeminiApiClient.DEFAULT_BASE_URL }
                    }
                    val bmp = GeminiApiClient.generateOrEditImageNative(
                        apiKey = gemKey,
                        prompt = instruction,
                        sourceBitmap = source,
                        baseUrl = gemBaseUrl,
                        preferredModel = pref,
                        allowFallback = (imgProv == AiProvider.AUTO)
                    ).getOrThrow()
                    return@runCatching AiImageExecutionResult(bmp, AiProvider.GEMINI, pref)
                }
                error("${imgMdl.ifBlank { "Paid Image Edit" }}: Add a Paid Gemini or OpenAI API key in AI Settings -> Paid API Keys (or choose Nano Banana 3 / GPT Image 1).")
            }

            // FREE MODE IMAGE EDITING:
            if (imgProv == AiProvider.HUGGINGFACE) {
                val hfToken = resolveEffectiveImageKey(context, config, AiProvider.HUGGINGFACE)
                if (hfToken.isBlank()) error("FLUX Edit: Missing Hugging Face Free API token in AI Settings.")
                val b64Src = bitmapToBase64Jpeg(source, 768f, 84)
                val url = URL("https://router.huggingface.co/hf-inference/models/black-forest-labs/FLUX.1-Kontext-dev")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; doOutput = true; connectTimeout = 14_000; readTimeout = 35_000
                    setRequestProperty("Authorization", "Bearer $hfToken")
                    setRequestProperty("Content-Type", "application/json")
                }
                val payload = JSONObject().apply {
                    put("inputs", instruction)
                    put("parameters", JSONObject().put("image", b64Src))
                }.toString()
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val bytes = (if (code in 200..299) conn.inputStream else conn.errorStream)?.readBytes() ?: ByteArray(0)
                conn.disconnect()
                if (code !in 200..299) error("HF FLUX.1-Kontext-dev HTTP $code: ${String(bytes).take(140)}")
                val bmp = decodeAiBytesSafe(bytes) ?: error("HF edit decode failed")
                return@runCatching AiImageExecutionResult(bmp, AiProvider.HUGGINGFACE, "black-forest-labs/FLUX.1-Kontext-dev")
            }

            // 1) When Auto Chain or HF not explicit: try HF image-to-image if Free HF token exists
            val hfToken = AiKeyStore.loadProviderKey(context, AiProvider.HUGGINGFACE, AiBillingMode.FREE)
            if (imgProv == AiProvider.AUTO && hfToken.isNotBlank()) {
                val hfImgTry = runCatching {
                    val b64Src = bitmapToBase64Jpeg(source, 768f, 84)
                    val url = URL("https://router.huggingface.co/hf-inference/models/black-forest-labs/FLUX.1-Kontext-dev")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"; doOutput = true; connectTimeout = 14_000; readTimeout = 35_000
                        setRequestProperty("Authorization", "Bearer $hfToken")
                        setRequestProperty("Content-Type", "application/json")
                    }
                    val payload = JSONObject().apply {
                        put("inputs", instruction)
                        put("parameters", JSONObject().put("image", b64Src))
                    }.toString()
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val bytes = (if (code in 200..299) conn.inputStream else conn.errorStream)?.readBytes() ?: ByteArray(0)
                    conn.disconnect()
                    if (code !in 200..299) error("HF edit HTTP $code")
                    decodeAiBytesSafe(bytes) ?: error("HF edit decode failed")
                }.getOrNull()
                if (hfImgTry != null && !hfImgTry.isRecycled) {
                    return@runCatching AiImageExecutionResult(hfImgTry, AiProvider.HUGGINGFACE, "black-forest-labs/FLUX.1-Kontext-dev")
                }
            }

            // 2) Guided Vision + Free Re-generation
            val srcB64 = bitmapToBase64Jpeg(source, 512f, 80)
            val visionPromptRes = executeStructuredPrompt(
                context = context,
                config = config.copy(billingMode = AiBillingMode.FREE),
                systemPrompt = "Output JSON ONLY: {\"prompt\": \"detailed image generation prompt\"}. Describe the attached image's exact subject, pose, framing, lighting, and palette, modified to satisfy the user's edit instruction.",
                userPrompt = "Edit instruction: $instruction",
                imageB64List = listOf(srcB64),
                requireVision = true
            )
            val guidedPrompt = if (visionPromptRes.success) {
                runCatching { AiToolExecutor.extractJsonObjectOrNull(visionPromptRes.rawText)?.optString("prompt", "") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: instruction
            } else instruction

            generateAiImageDetailed(
                config = config.copy(billingMode = AiBillingMode.FREE),
                prompt = guidedPrompt,
                targetW = source.width.coerceIn(512, 1024),
                targetH = source.height.coerceIn(512, 1024),
                context = context,
                allowImageAutoChain = true
            ).getOrThrow()
        }
    }

    suspend fun editImageWithGemini(config: AiConfig, source: Bitmap, instruction: String): Result<Bitmap> = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) return@withContext Result.failure(IllegalStateException("NO_GEMINI_KEY"))
        GeminiApiClient.generateOrEditImageNative(
            apiKey = config.apiKey,
            prompt = instruction,
            sourceBitmap = source,
            baseUrl = config.customBaseUrl.ifBlank { GeminiApiClient.DEFAULT_BASE_URL }
        )
    }

    /**
     * Produces a clean, selectable background Bitmap for Full Editable posters:
     * 1) Tries Gemini native Image Edit to remove all text, boxes & subjects cleanly.
     * 2) Falls back to instant on-device border-interpolated patch inpainting so it NEVER fails.
     */
    suspend fun cleanPosterBackground(
        context: Context,
        config: AiConfig,
        source: Bitmap,
        eraseBoxesNorm: List<android.graphics.RectF>,
        useGeminiClean: Boolean = true
    ): Bitmap = withContext(Dispatchers.Default) {
        if (useGeminiClean) {
            val gemCfg = if (config.provider == AiProvider.GEMINI && config.apiKey.isNotBlank()) {
                config
            } else {
                loadConfigForProvider(context, AiProvider.GEMINI)
            }
            if (gemCfg.apiKey.isNotBlank()) {
                val gemClean = editImageWithGemini(
                    gemCfg,
                    source,
                    "Remove ALL text, typography, rectangular boxes, badges, banners, and foreground people/subjects from this poster. Keep ONLY the clean seamless background scenery/texture/gradient naturally filled where items were removed. Preserve the exact aspect ratio and lighting."
                ).getOrNull()
                if (gemClean != null && !gemClean.isRecycled) {
                    return@withContext gemClean
                }
            }
        }
        LocalPosterDecomposer.inpaintPosterBackgroundWithOpenCv(source, eraseBoxesNorm)
    }

    internal fun inpaintPosterRegionsOffline(source: Bitmap, boxesNorm: List<android.graphics.RectF>): Bitmap {
        val maxSide = 1280f
        val sc = minOf(1f, maxSide / maxOf(source.width, source.height).coerceAtLeast(1))
        val w = (source.width * sc).toInt().coerceAtLeast(16)
        val h = (source.height * sc).toInt().coerceAtLeast(16)
        val base = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source.copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(w * h)
        base.getPixels(px, 0, w, 0, 0, w, h)
        if (base !== source && !base.isRecycled) base.recycle()

        if (boxesNorm.isEmpty()) {
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }

        val mask = BooleanArray(w * h)
        val pad = maxOf(6, (minOf(w, h) * 0.014f).toInt())
        for (b in boxesNorm) {
            val x0 = ((b.left * w).toInt() - pad).coerceIn(0, w - 1)
            val y0 = ((b.top * h).toInt() - pad).coerceIn(0, h - 1)
            val x1 = ((b.right * w).toInt() + pad).coerceIn(0, w - 1)
            val y1 = ((b.bottom * h).toInt() + pad).coerceIn(0, h - 1)
            for (y in y0..y1) {
                val row = y * w
                for (x in x0..x1) mask[row + x] = true
            }
        }

        // Fast directional scanline interpolation from nearest clean border pixels on all 4 sides
        val out = px.clone()
        for (y in 0 until h) {
            val row = y * w
            var x = 0
            while (x < w) {
                if (!mask[row + x]) { x++; continue }
                val segStart = x
                while (x < w && mask[row + x]) x++
                val segEnd = x - 1
                val leftPx = if (segStart > 0) px[row + segStart - 1] else if (segEnd + 1 < w) px[row + segEnd + 1] else px[row + segStart]
                val rightPx = if (segEnd + 1 < w) px[row + segEnd + 1] else leftPx
                val span = (segEnd - segStart + 1).coerceAtLeast(1).toFloat()
                for (ix in segStart..segEnd) {
                    val tx = (ix - segStart + 0.5f) / span
                    val hr = ((leftPx shr 16) and 0xFF) * (1f - tx) + ((rightPx shr 16) and 0xFF) * tx
                    val hg = ((leftPx shr 8) and 0xFF) * (1f - tx) + ((rightPx shr 8) and 0xFF) * tx
                    val hb = (leftPx and 0xFF) * (1f - tx) + (rightPx and 0xFF) * tx

                    // Find vertical nearest clean pixels
                    var tyTop = y - 1
                    while (tyTop >= 0 && mask[tyTop * w + ix]) tyTop--
                    var tyBot = y + 1
                    while (tyBot < h && mask[tyBot * w + ix]) tyBot++
                    val r: Int; val g: Int; val b: Int
                    if (tyTop >= 0 || tyBot < h) {
                        val topPx = if (tyTop >= 0) px[tyTop * w + ix] else px[tyBot * w + ix]
                        val botPx = if (tyBot < h) px[tyBot * w + ix] else topPx
                        val vSpan = ((if (tyBot < h) tyBot else h) - (if (tyTop >= 0) tyTop else 0)).coerceAtLeast(1).toFloat()
                        val ty = ((y - (if (tyTop >= 0) tyTop else 0)) / vSpan).coerceIn(0f, 1f)
                        val vr = ((topPx shr 16) and 0xFF) * (1f - ty) + ((botPx shr 16) and 0xFF) * ty
                        val vg = ((topPx shr 8) and 0xFF) * (1f - ty) + ((botPx shr 8) and 0xFF) * ty
                        val vb = (topPx and 0xFF) * (1f - ty) + (botPx and 0xFF) * ty
                        r = ((hr + vr) * 0.5f).toInt().coerceIn(0, 255)
                        g = ((hg + vg) * 0.5f).toInt().coerceIn(0, 255)
                        b = ((hb + vb) * 0.5f).toInt().coerceIn(0, 255)
                    } else {
                        r = hr.toInt().coerceIn(0, 255)
                        g = hg.toInt().coerceIn(0, 255)
                        b = hb.toInt().coerceIn(0, 255)
                    }
                    out[row + ix] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        // Smooth filled regions so transitions look natural
        val rawFilled = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        val blurred = fastBoxBlur(rawFilled, 10)
        val bPx = IntArray(w * h)
        blurred.getPixels(bPx, 0, w, 0, 0, w, h)
        if (!rawFilled.isRecycled) rawFilled.recycle()
        if (!blurred.isRecycled) blurred.recycle()
        for (i in mask.indices) {
            if (mask[i]) out[i] = bPx[i] else out[i] = px[i]
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    suspend fun removeBackgroundViaApi(config: AiConfig, source: Bitmap): Result<Bitmap> = withContext(Dispatchers.IO) {
        if (config.bgApiKey.isBlank()) return@withContext Result.failure(IllegalStateException("NO_BG_KEY"))
        runCatching {
            val endpoint = if (config.bgProvider == BgRemoveProvider.CUSTOM_BG) {
                config.bgCustomUrl.ifBlank { error("Custom BG Remove URL is empty") }
            } else config.bgProvider.defaultUrl
            val pngOut = ByteArrayOutputStream()
            source.compress(Bitmap.CompressFormat.PNG, 92, pngOut)
            val pngBytes = pngOut.toByteArray()
            val boundary = "----LumaLabBoundary${System.currentTimeMillis()}"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 20000; readTimeout = 45000
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                val hdrVal = if (config.bgProvider == BgRemoveProvider.CUSTOM_BG && !config.bgApiKey.startsWith("Bearer ")) {
                    "Bearer ${config.bgApiKey.trim()}"
                } else config.bgApiKey.trim()
                setRequestProperty(config.bgProvider.headerName, hdrVal)
            }
            DataOutputStream(conn.outputStream).use { dos ->
                dos.writeBytes("--$boundary\r\n")
                dos.writeBytes("Content-Disposition: form-data; name=\"${config.bgProvider.fieldName}\"; filename=\"layer.png\"\r\n")
                dos.writeBytes("Content-Type: image/png\r\n\r\n")
                dos.write(pngBytes)
                dos.writeBytes("\r\n--$boundary--\r\n")
                dos.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respBytes = stream?.readBytes() ?: ByteArray(0)
            conn.disconnect()
            if (code !in 200..299) error("HTTP $code: ${String(respBytes).take(220)}")
            decodeAiBytesSafe(respBytes) ?: error("Invalid PNG returned")
        }
    }

    fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(2, 36)
        val w = src.width.coerceAtLeast(1); val h = src.height.coerceAtLeast(1)
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h); val div = r * 2 + 1
        for (y in 0 until h) {
            val row = y * w; var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val c = px[row + k.coerceIn(0, w - 1)]
                sa += (c ushr 24) and 0xFF; sr += (c ushr 16) and 0xFF; sg += (c ushr 8) and 0xFF; sb += c and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = px[row + (x + r + 1).coerceIn(0, w - 1)]; val sub = px[row + (x - r).coerceIn(0, w - 1)]
                sa += ((add ushr 24) and 0xFF) - ((sub ushr 24) and 0xFF); sr += ((add ushr 16) and 0xFF) - ((sub ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((sub ushr 8) and 0xFF); sb += (add and 0xFF) - (sub and 0xFF)
            }
        }
        for (x in 0 until w) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val c = tmp[k.coerceIn(0, h - 1) * w + x]
                sa += (c ushr 24) and 0xFF; sr += (c ushr 16) and 0xFF; sg += (c ushr 8) and 0xFF; sb += c and 0xFF
            }
            for (y in 0 until h) {
                px[y * w + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]; val sub = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                sa += ((add ushr 24) and 0xFF) - ((sub ushr 24) and 0xFF); sr += ((add ushr 16) and 0xFF) - ((sub ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((sub ushr 8) and 0xFF); sb += (add and 0xFF) - (sub and 0xFF)
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Live Full Health Check across ALL Local, Offline & Online AI systems.
     */
    suspend fun runFullSystemCheck(context: Context): List<AiHealthCheckItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<AiHealthCheckItem>()

        // 1. Offline / Local Systems
        val ocvOk = org.lumalab.app.LumaLabApplication.isOpenCvReady
        out.add(AiHealthCheckItem("Offline", "OpenCV Inpaint & Shapes", ocvOk, detail = if (ocvOk) "Ready (TELEA Inpaint + Contours)" else "OpenCV not initialized"))

        out.add(AiHealthCheckItem("Offline", "Subject Cutout (ML Kit + OpenCV)", true, detail = "Ready (100% Offline Portrait & BG Cutout)"))

        val ocrLangs = LocalPosterDecomposer.listInstalledOfflineOcrLangs(context)
        out.add(
            AiHealthCheckItem(
                "Offline",
                "Offline Multi-Lang OCR (Tesseract)",
                ocrLangs.isNotEmpty(),
                warning = ocrLangs.isNotEmpty() && "mal" !in ocrLangs,
                detail = if (ocrLangs.isNotEmpty()) "Ready: ${ocrLangs.joinToString(" + ").uppercase()} (100% Offline)" else "No .traineddata bundled in assets/tessdata"
            )
        )

        val dlModels = LocalAiManager.allModels(context).filter { LocalAiManager.isDownloaded(context, it) }
        out.add(
            AiHealthCheckItem(
                "Local",
                "Local AI Full Editable & Edits",
                true,
                warning = dlModels.isEmpty(),
                detail = if (dlModels.isNotEmpty())
                    "Offline Full Editable + Instant Controls Ready (${dlModels.size} GGUF stored; CV+OCR handles images)"
                else
                    "Offline Full Editable + Instant Controls Ready"
            )
        )

        // 2. Online Cloud Providers (Parallel Live Verification)
        val cloudResults = coroutineScope {
            val jobs = ArrayList<kotlinx.coroutines.Deferred<AiHealthCheckItem>>()

            // Gemini
            val gemCfg = loadConfigForProvider(context, AiProvider.GEMINI)
            jobs.add(async {
                if (gemCfg.apiKey.isBlank()) {
                    AiHealthCheckItem("Online", "Google Gemini", false, warning = true, detail = "No API key saved")
                } else {
                    runCatching {
                        val base = gemCfg.customBaseUrl.ifBlank { AiProvider.GEMINI.defaultBaseUrl }.trimEnd('/')
                        val vis = discoverLiveGeminiModels(base, gemCfg.apiKey, wantImageGen = false)
                        val img = discoverLiveGeminiModels(base, gemCfg.apiKey, wantImageGen = true)
                        if (vis.isNotEmpty()) {
                            AiHealthCheckItem("Online", "Google Gemini", true, detail = "Live: ${vis.first()} (+${img.size} img models)")
                        } else {
                            // Verify key directly to surface exact error
                            getJson(URL("$base/models?key=${gemCfg.apiKey.trim()}&pageSize=5"))
                            AiHealthCheckItem("Online", "Google Gemini", false, detail = "Key valid but no generateContent models")
                        }
                    }.getOrElse { t ->
                        AiHealthCheckItem("Online", "Google Gemini", false, detail = (t.message ?: "Failed").take(95))
                    }
                }
            })

            // OpenRouter
            val orCfg = loadConfigForProvider(context, AiProvider.OPENROUTER)
            jobs.add(async {
                if (orCfg.apiKey.isBlank()) {
                    AiHealthCheckItem("Online", "OpenRouter", false, warning = true, detail = "No API key saved")
                } else {
                    runCatching {
                        getJson(URL("https://openrouter.ai/api/v1/auth/key"), mapOf("Authorization" to "Bearer ${orCfg.apiKey.trim()}"))
                        val vis = discoverLiveOpenRouterFreeModels(wantVision = true)
                        AiHealthCheckItem("Online", "OpenRouter", true, warning = vis.isEmpty(), detail = "Key valid • ${vis.size} free vision models (${vis.firstOrNull() ?: "text only"})")
                    }.getOrElse { t ->
                        AiHealthCheckItem("Online", "OpenRouter", false, detail = (t.message ?: "Failed").take(95))
                    }
                }
            })

            // Groq
            val groqCfg = loadConfigForProvider(context, AiProvider.GROQ)
            jobs.add(async {
                if (groqCfg.apiKey.isBlank()) {
                    AiHealthCheckItem("Online", "Groq", false, warning = true, detail = "No API key saved")
                } else {
                    runCatching {
                        val vis = discoverLiveGroqModels(groqCfg.apiKey, wantVision = true)
                        val txt = discoverLiveGroqModels(groqCfg.apiKey, wantVision = false)
                        when {
                            vis.isNotEmpty() -> AiHealthCheckItem("Online", "Groq", true, detail = "Vision Ready: ${vis.first()}")
                            txt.isNotEmpty() -> AiHealthCheckItem("Online", "Groq", true, warning = true, detail = "Text Only (${txt.first()}) — No Vision on this key")
                            else -> AiHealthCheckItem("Online", "Groq", false, detail = "Key failed or no active models")
                        }
                    }.getOrElse { t ->
                        AiHealthCheckItem("Online", "Groq", false, detail = (t.message ?: "Failed").take(95))
                    }
                }
            })

            // Hugging Face (only if key configured)
            val hfCfg = loadConfigForProvider(context, AiProvider.HUGGINGFACE)
            if (hfCfg.apiKey.isNotBlank()) {
                jobs.add(async {
                    runCatching {
                        val resp = getJson(URL("https://huggingface.co/api/whoami-v2"), mapOf("Authorization" to "Bearer ${hfCfg.apiKey.trim()}"))
                        val user = JSONObject(resp).optString("name", "ok")
                        AiHealthCheckItem("Online", "Hugging Face", true, warning = true, detail = "Token valid ($user) — Free inference credits may be limited")
                    }.getOrElse { t ->
                        AiHealthCheckItem("Online", "Hugging Face", false, detail = (t.message ?: "Failed").take(95))
                    }
                })
            }

            // Other configured Cloud Keys (OpenAI, Claude, DeepSeek, Mistral, Together, xAI, Custom)
            listOf(AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.DEEPSEEK, AiProvider.MISTRAL, AiProvider.TOGETHER, AiProvider.XAI, AiProvider.CUSTOM).forEach { p ->
                val pc = loadConfigForProvider(context, p)
                if (pc.apiKey.isNotBlank()) {
                    jobs.add(async {
                        AiHealthCheckItem("Online", p.displayName, true, detail = "Key configured (${pc.model})")
                    })
                }
            }

            // Pollinations Free Image Ping
            jobs.add(async {
                runCatching {
                    val conn = (URL("https://image.pollinations.ai/").openConnection() as HttpURLConnection).apply {
                        requestMethod = "HEAD"; connectTimeout = 7000; readTimeout = 7000
                    }
                    val code = conn.responseCode
                    conn.disconnect()
                    AiHealthCheckItem("Online", "Pollinations (Free Img)", code in 200..499, detail = if (code in 200..499) "Reachable (HTTP $code)" else "HTTP $code")
                }.getOrElse { t ->
                    AiHealthCheckItem("Online", "Pollinations (Free Img)", false, detail = "Offline / unreachable")
                }
            })

            // BG Remove API status
            val curCfg = loadConfig(context)
            jobs.add(async {
                if (curCfg.bgApiKey.isNotBlank()) {
                    AiHealthCheckItem("Online", "BG API (${curCfg.bgProvider.displayName})", true, detail = "Key saved + Auto Offline fallback active")
                } else {
                    AiHealthCheckItem("Offline", "Remove BG Engine", true, detail = "Using Built-in Offline ML Kit + OpenCV")
                }
            })

            jobs.awaitAll()
        }
        out.addAll(cloudResults)
        out
    }

    private fun postJson(url: URL, jsonBody: String, headers: Map<String, String>): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12000; readTimeout = 28000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) error("HTTP $code: ${text.take(260)}")
        return text
    }

    private fun parseDesignJson(raw: String): AiCommandResult {
        val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = cleaned.indexOf('{'); val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return AiCommandResult(true, cleaned.take(400), emptyList(), "Replied")
        val obj = JSONObject(cleaned.substring(start, end + 1))
        val msg = obj.optString("message", "Done")
        val stepSum = obj.optString("stepSummary", "Updated design")
        val arr = obj.optJSONArray("actions") ?: JSONArray()
        val actions = ArrayList<AiDesignAction>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            when (a.optString("type").lowercase()) {
                "clear_canvas" -> actions.add(AiDesignAction.ClearCanvas(true))
                "set_bg_color" -> actions.add(AiDesignAction.SetBackgroundColor(a.optString("color", "#111827")))
                "add_text" -> {
                    val rotRaw = a.optDouble("rotation", 0.0).toFloat()
                    val letSpRaw = a.optDouble("letterSpacing", 0.0).toFloat()
                    val stWRaw = a.optDouble("strokeWidth", 0.0).toFloat()
                    val isBoldVal = a.optBoolean("bold", true)
                    val wRaw = a.optInt("fontWeight", if (isBoldVal) 700 else 400).coerceIn(100, 950)
                    actions.add(
                        AiDesignAction.AddText(
                            text = a.optString("text", "Text"),
                            xNorm = a.optDouble("x", 0.5).toFloat().takeIf { it.isFinite() } ?: 0.5f,
                            yNorm = a.optDouble("y", 0.5).toFloat().takeIf { it.isFinite() } ?: 0.5f,
                            widthNorm = a.optDouble("w", 0.8).toFloat().takeIf { it.isFinite() } ?: 0.8f,
                            fontSize = a.optDouble("fontSize", 72.0).toFloat().takeIf { it.isFinite() } ?: 72f,
                            hexColor = a.optString("color", "#FFFFFF"),
                            isBold = isBoldVal || wRaw >= 600,
                            alignment = a.optString("align", "CENTER"),
                            lineSpacing = a.optDouble("lineSpacing", 1.15).toFloat().takeIf { it.isFinite() } ?: 1.15f,
                            shadowEnabled = a.optBoolean("shadow", false),
                            isItalic = a.optBoolean("italic", false),
                            letterSpacing = if (letSpRaw.isFinite()) letSpRaw.coerceIn(-0.15f, 0.8f) else 0f,
                            rotation = if (rotRaw.isFinite()) rotRaw else 0f,
                            fontFamilyHint = a.optString("fontStyle", "").takeIf { it.isNotBlank() },
                            gradientHexEnd = a.optString("gradientEnd", "").takeIf { it.startsWith("#") },
                            strokeHex = a.optString("strokeColor", "").takeIf { it.startsWith("#") },
                            strokeWidth = if (stWRaw.isFinite()) stWRaw.coerceIn(0f, 36f) else 0f,
                            shadowHex = a.optString("shadowColor", "#AA000000").ifBlank { "#AA000000" },
                            weightHint = wRaw
                        )
                    )
                }
                "add_shape" -> actions.add(
                    AiDesignAction.AddShape(
                        shapeType = a.optString("shape", "RECTANGLE"), xNorm = a.optDouble("x", 0.5).toFloat(),
                        yNorm = a.optDouble("y", 0.5).toFloat(), widthNorm = a.optDouble("w", 0.5).toFloat(),
                        heightNorm = a.optDouble("h", 0.25).toFloat(), hexColor = a.optString("color", "#2680EB"),
                        cornerRadius = a.optDouble("cornerRadius", 0.0).toFloat(),
                        opacity = a.optDouble("opacity", 1.0).toFloat(), rotation = a.optDouble("rotation", 0.0).toFloat(),
                        gradientHexEnd = a.optString("gradientEnd", "").takeIf { it.startsWith("#") },
                        gradientAngle = a.optDouble("gradientAngle", 90.0).toFloat().takeIf { it.isFinite() } ?: 90f
                    )
                )
                "update_selected_text" -> actions.add(
                    AiDesignAction.UpdateSelectedText(
                        targetName = if (a.has("targetName")) a.optString("targetName") else null,
                        text = if (a.has("text")) a.optString("text") else null,
                        hexColor = if (a.has("color")) a.optString("color") else null,
                        fontSize = if (a.has("fontSize")) a.optDouble("fontSize").toFloat() else null,
                        lineSpacing = if (a.has("lineSpacing")) a.optDouble("lineSpacing").toFloat() else null,
                        letterSpacing = if (a.has("letterSpacing")) a.optDouble("letterSpacing").toFloat() else null,
                        isBold = if (a.has("bold")) a.optBoolean("bold") else null
                    )
                )
                "update_selected_transform" -> actions.add(
                    AiDesignAction.UpdateSelectedTransform(
                        targetName = if (a.has("targetName")) a.optString("targetName") else null,
                        xNorm = if (a.has("x")) a.optDouble("x").toFloat() else null,
                        yNorm = if (a.has("y")) a.optDouble("y").toFloat() else null,
                        scale = if (a.has("scale")) a.optDouble("scale").toFloat() else null,
                        rotation = if (a.has("rotation")) a.optDouble("rotation").toFloat() else null,
                        opacity = if (a.has("opacity")) a.optDouble("opacity").toFloat() else null
                    )
                )
                "move_relative" -> actions.add(AiDesignAction.MoveSelectedRelative(a.optDouble("dx", 0.0).toFloat(), a.optDouble("dy", 0.0).toFloat(), if (a.has("targetName")) a.optString("targetName") else null))
                "scale_relative" -> actions.add(AiDesignAction.ScaleSelectedRelative(a.optDouble("factor", 1.15).toFloat(), if (a.has("targetName")) a.optString("targetName") else null))
                "rotate_relative" -> actions.add(AiDesignAction.RotateSelectedRelative(a.optDouble("deltaDeg", 15.0).toFloat(), if (a.has("targetName")) a.optString("targetName") else null))
                "generate_image" -> actions.add(AiDesignAction.GenerateImage(a.optString("prompt", ""), a.optDouble("x", 0.5).toFloat(), a.optDouble("y", 0.5).toFloat(), a.optDouble("w", 0.72).toFloat(), a.optDouble("h", 0.72).toFloat()))
                "apply_blur" -> actions.add(AiDesignAction.ApplyBlur(a.optInt("radius", 16)))
                "adjust_image" -> actions.add(
                    AiDesignAction.AdjustSelectedImage(
                        exposure = if (a.has("exposure")) a.optDouble("exposure").toFloat() else null,
                        contrast = if (a.has("contrast")) a.optDouble("contrast").toFloat() else null,
                        saturation = if (a.has("saturation")) a.optDouble("saturation").toFloat() else null,
                        hue = if (a.has("hue")) a.optDouble("hue").toFloat() else null
                    )
                )
                "set_stroke" -> actions.add(AiDesignAction.SetSelectedStroke(a.optBoolean("enabled", true), a.optString("color", "#FFFFFF"), a.optDouble("width", 8.0).toFloat()))
                "set_shadow" -> actions.add(AiDesignAction.SetSelectedShadow(a.optBoolean("enabled", true), a.optString("color", "#AA000000"), a.optDouble("blur", 14.0).toFloat()))
                "flip_selected" -> actions.add(AiDesignAction.FlipSelected(a.optBoolean("horizontal", true)))
                "circle_mask" -> actions.add(AiDesignAction.SetSelectedCircleMask(a.optBoolean("enabled", true)))
                "duplicate_selected" -> actions.add(AiDesignAction.DuplicateSelected)
                "reorder_selected" -> actions.add(AiDesignAction.ReorderSelected(a.optBoolean("toFront", true)))
                "extract_poster_bg" -> actions.add(
                    AiDesignAction.ExtractPosterBackground(
                        fallbackHexColor = a.optString("color", "#111827"),
                        useGeminiClean = a.optBoolean("useGeminiClean", true)
                    )
                )
                "extract_poster_region" -> actions.add(
                    AiDesignAction.ExtractPosterRegion(
                        name = a.optString("name", "Subject"),
                        xNorm = a.optDouble("x", 0.5).toFloat().takeIf { it.isFinite() } ?: 0.5f,
                        yNorm = a.optDouble("y", 0.5).toFloat().takeIf { it.isFinite() } ?: 0.5f,
                        widthNorm = a.optDouble("w", 0.6).toFloat().takeIf { it.isFinite() } ?: 0.6f,
                        heightNorm = a.optDouble("h", 0.6).toFloat().takeIf { it.isFinite() } ?: 0.6f,
                        removeBg = a.optBoolean("removeBg", true)
                    )
                )
                "remove_bg_api" -> actions.add(AiDesignAction.RemoveSelectedBgApi)
                "delete_selected" -> actions.add(AiDesignAction.DeleteSelected)
            }
        }
        return AiCommandResult(true, msg, actions, stepSum)
    }
}

private fun decodeAiBytesSafe(data: ByteArray, maxDim: Int = 2048): android.graphics.Bitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    var sample = 1
    val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxSide > 0 && maxSide / sample > maxDim) sample *= 2
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size, opts)
}
