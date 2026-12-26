package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class GeminiConnectionReport(
    val ok: Boolean,
    val summary: String,
    val checks: List<Pair<String, Boolean>>,
    val discoveredModels: List<String> = emptyList()
)

data class GeminiAgentTurnResult(
    val success: Boolean,
    val replyText: String,
    val modelUsed: String,
    val executedSteps: List<AiChatStep> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Gemini Client featuring:
 * - Android Keystore AES-GCM private key encryption (delegated to AiKeyStore)
 * - Live /v1beta/models connection diagnostics
 * - Multi-turn Function Calling (tools / function_declarations -> functionResponse, up to 6 turns)
 * - Verified Gemini v1beta model chain: gemini-2.5-flash -> gemini-2.0-flash -> gemini-2.5-pro (Paid)
 * - Image generation & editing (gemini-nano-banana-3, gemini-2.5-flash-image)
 */
object GeminiApiClient {

    const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    const val DEFAULT_MODEL = "gemini-2.5-flash"

    val CHAT_AGENT_MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash",
        "gemini-2.5-pro",
        "gemini-4-carbon",
        "gemini-4-neon",
        "gemini-helium"
    )

    val IMAGE_ENGINE_MODELS = listOf(
        "gemini-nano-banana-3",
        "gemini-nano-banana-2.1",
        "gemini-2.5-flash-image",
        "gemini-2.0-flash-preview-image-generation"
    )

    private const val SECURE_PREFS = "lumalab_ai_secure_prefs"
    private const val LEGACY_PREFS = "lumalab_ai_studio_prefs"
    private const val KEY_ALIAS = "lumalab_gemini_keystore_key"
    private const val KEY_CIPHER_ENTRY = "gemini_api_key_enc"
    private const val KEY_IV_ENTRY = "gemini_api_key_iv"

    private fun getOrCreateSecretKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            kg.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            kg.generateKey()
        }
    }.getOrNull()

    internal fun loadLegacyKeyOnly(context: Context): String {
        val sp = context.getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE)
        val ctStr = sp.getString(KEY_CIPHER_ENTRY, null)
        val ivStr = sp.getString(KEY_IV_ENTRY, null)
        val sk = getOrCreateSecretKey()
        if (!ctStr.isNullOrBlank() && !ivStr.isNullOrBlank() && sk != null) {
            val dec = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, sk, GCMParameterSpec(128, Base64.decode(ivStr, Base64.NO_WRAP)))
                String(cipher.doFinal(Base64.decode(ctStr, Base64.NO_WRAP)), Charsets.UTF_8)
            }.getOrNull()
            if (!dec.isNullOrBlank()) return dec
        }
        val plain = sp.getString("gemini_api_key_plain", null)
        if (!plain.isNullOrBlank()) return plain
        return context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).getString("api_key_GEMINI", "")?.trim().orEmpty()
    }

    fun saveGeminiApiKey(context: Context, rawKey: String) {
        AiKeyStore.saveProviderKey(context, AiProvider.GEMINI, rawKey)
    }

    fun loadGeminiApiKey(context: Context): String =
        AiKeyStore.loadProviderKey(context, AiProvider.GEMINI)

    suspend fun testConnectionAndModels(
        apiKey: String,
        baseUrl: String = DEFAULT_BASE_URL
    ): GeminiConnectionReport = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) {
            return@withContext GeminiConnectionReport(
                ok = false,
                summary = "Paste your Google AI Studio API Key first.",
                checks = listOf("API Key Present" to false)
            )
        }
        val base = baseUrl.ifBlank { DEFAULT_BASE_URL }.trimEnd('/')
        runCatching {
            val resp = httpGet("$base/models?key=$key&pageSize=100")
            val arr = JSONObject(resp).optJSONArray("models") ?: JSONArray()
            val names = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optString("name", "")?.removePrefix("models/")?.trim().orEmpty()
                if (id.isNotBlank()) names.add(id)
            }
            val checks = ArrayList<Pair<String, Boolean>>()
            checks.add("Gemini API Auth Connected (${names.size} models)" to names.isNotEmpty())
            CHAT_AGENT_MODELS.forEach { m ->
                checks.add(m to names.any { it.equals(m, true) || it.contains(m, true) })
            }
            IMAGE_ENGINE_MODELS.forEach { m ->
                checks.add(m to names.any { it.equals(m, true) || it.contains("nano-banana", true) || it.contains("image", true) })
            }
            GeminiConnectionReport(
                ok = true,
                summary = "Connected! ${names.size} Gemini models available.",
                checks = checks,
                discoveredModels = names
            )
        }.getOrElse { err ->
            GeminiConnectionReport(
                ok = false,
                summary = err.message?.take(140) ?: "Connection failed",
                checks = listOf("Gemini API Reachable" to false)
            )
        }
    }

    suspend fun runAgenticLoop(
        apiKey: String,
        selectedModel: String,
        baseUrl: String = DEFAULT_BASE_URL,
        systemPrompt: String,
        userPrompt: String,
        canvasThumbJpegB64: String?,
        attachedImageJpegB64: String?,
        history: List<AiChatMessage>,
        toolDeclarations: JSONArray,
        allowModelFallback: Boolean = false,
        onExecuteTool: suspend (toolName: String, args: JSONObject) -> JSONObject
    ): GeminiAgentTurnResult = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        val exactModel = selectedModel.trim().ifBlank { DEFAULT_MODEL }
        if (key.isBlank()) {
            return@withContext GeminiAgentTurnResult(
                success = false,
                replyText = "",
                modelUsed = exactModel,
                errorMessage = "$exactModel: Missing Google AI Studio API Key. Add it inside AI Settings."
            )
        }
        val base = baseUrl.ifBlank { DEFAULT_BASE_URL }.trimEnd('/')
        val candidateModels = if (allowModelFallback) buildLinkedModelChain(exactModel) else listOf(exactModel)

        val userParts = JSONArray().apply {
            if (!attachedImageJpegB64.isNullOrBlank()) {
                put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", attachedImageJpegB64)))
            }
            if (!canvasThumbJpegB64.isNullOrBlank()) {
                put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", canvasThumbJpegB64)))
            }
            put(JSONObject().put("text", userPrompt))
        }

        val baseContents = JSONArray().apply {
            history.takeLast(6).forEach { msg ->
                if (msg.text.isNotBlank()) {
                    put(
                        JSONObject()
                            .put("role", if (msg.isUser) "user" else "model")
                            .put("parts", JSONArray().put(JSONObject().put("text", msg.text.take(400))))
                    )
                }
            }
            put(JSONObject().put("role", "user").put("parts", userParts))
        }

        val toolsPayload = JSONArray().put(JSONObject().put("functionDeclarations", toolDeclarations))
        val errors = ArrayList<String>()

        for (modelId in candidateModels) {
            try {
                val contents = JSONArray(baseContents.toString())
                val executedSteps = ArrayList<AiChatStep>()
                var finalText = ""

                for (turn in 0 until 6) {
                    val reqBody = JSONObject().apply {
                        put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                        put("contents", contents)
                        put("tools", toolsPayload)
                        put(
                            "generationConfig",
                            JSONObject()
                                .put("temperature", 0.25)
                                .put("maxOutputTokens", 8192)
                        )
                    }.toString()

                    val url = URL("$base/models/$modelId:generateContent?key=$key")
                    val rawResp = httpPost(url, reqBody)
                    val root = JSONObject(rawResp)
                    val content = root.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?: break

                    val parts = content.optJSONArray("parts") ?: break
                    contents.put(JSONObject().put("role", "model").put("parts", parts))

                    val pendingCalls = ArrayList<Pair<String, JSONObject>>()
                    val turnText = StringBuilder()

                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        if (p.optBoolean("thought", false)) continue
                        val fc = p.optJSONObject("functionCall") ?: p.optJSONObject("function_call")
                        if (fc != null) {
                            val fname = fc.optString("name", "").trim()
                            val fargs = fc.optJSONObject("args") ?: JSONObject()
                            if (fname.isNotBlank()) pendingCalls.add(fname to fargs)
                        } else {
                            val t = p.optString("text", "")
                            if (t.isNotBlank()) {
                                if (turnText.isNotEmpty()) turnText.append('\n')
                                turnText.append(t)
                            }
                        }
                    }

                    if (pendingCalls.isEmpty()) {
                        finalText = turnText.toString().trim()
                        break
                    }

                    // Execute all function calls requested in this turn & return functionResponses
                    val responseParts = JSONArray()
                    for ((fn, args) in pendingCalls) {
                        val tStart = System.currentTimeMillis()
                        val fnResult = onExecuteTool(fn, args)
                        val dt = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - tStart) / 1000f)
                        val summaryLabel = fnResult.optString("_chipLabel", "").ifBlank { fn }
                        executedSteps.add(AiChatStep(summaryLabel, dt))
                        responseParts.put(
                            JSONObject().put(
                                "functionResponse",
                                JSONObject()
                                    .put("name", fn)
                                    .put("response", JSONObject().put("result", fnResult))
                            )
                        )
                    }
                    contents.put(JSONObject().put("role", "user").put("parts", responseParts))
                }

                if (finalText.isBlank() && executedSteps.isNotEmpty()) {
                    finalText = "Done! Applied ${executedSteps.size} updates to your design."
                }
                if (finalText.isNotBlank() || executedSteps.isNotEmpty()) {
                    return@withContext GeminiAgentTurnResult(
                        success = true,
                        replyText = finalText,
                        modelUsed = modelId,
                        executedSteps = executedSteps
                    )
                }
                errors.add("$modelId: Empty response")
            } catch (t: Throwable) {
                val msg = t.message ?: "Request failed"
                if ("HTTP 401" in msg || "HTTP 403" in msg || "API_KEY_INVALID" in msg) {
                    return@withContext GeminiAgentTurnResult(
                        success = false,
                        replyText = "",
                        modelUsed = modelId,
                        errorMessage = "Invalid or unauthorized Google AI Studio API Key."
                    )
                }
                errors.add("$modelId: ${msg.take(100)}")
            }
        }

        GeminiAgentTurnResult(
            success = false,
            replyText = "",
            modelUsed = selectedModel,
            errorMessage = errors.take(2).joinToString(" | ").ifBlank { "Gemini agent request failed." }
        )
    }

    suspend fun generateOrEditImageNative(
        apiKey: String,
        prompt: String,
        sourceBitmap: Bitmap? = null,
        transparentBackground: Boolean = false,
        aspectRatio: String? = null,
        resolution: String? = null,
        baseUrl: String = DEFAULT_BASE_URL,
        preferredModel: String? = null,
        allowFallback: Boolean = false
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        val exactName = preferredModel?.trim()?.ifBlank { null }
        if (key.isBlank()) {
            val lbl = exactName ?: "Nano Banana / Imagen"
            return@withContext Result.failure(IllegalStateException("$lbl: Google AI Studio API Key required."))
        }
        runCatching {
            val base = baseUrl.ifBlank { DEFAULT_BASE_URL }.trimEnd('/')
            val pref = exactName.orEmpty()
            // Dedicated Imagen 4 Fast / Ultra (:predict endpoint) when selected & no source image
            if (pref.contains("imagen", ignoreCase = true)) {
                if (sourceBitmap != null) {
                    error("$pref only supports text-to-image generation, not image editing. Select Nano Banana 3 or Gemini 2.5 Flash Image.")
                }
                val predictBody = JSONObject().apply {
                    put("instances", JSONArray().put(JSONObject().put("prompt", prompt.trim())))
                    put(
                        "parameters",
                        JSONObject().apply {
                            put("sampleCount", 1)
                            if (!aspectRatio.isNullOrBlank() && aspectRatio in listOf("1:1", "3:4", "4:3", "9:16", "16:9")) {
                                put("aspectRatio", aspectRatio)
                            }
                        }
                    )
                }.toString()
                val resp = httpPost(URL("$base/models/$pref:predict?key=$key"), predictBody)
                val preds = JSONObject(resp).optJSONArray("predictions")
                val b64 = preds?.optJSONObject(0)?.optString("bytesBase64Encoded", "")
                if (!b64.isNullOrBlank()) {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) return@runCatching bmp
                }
                error("$pref returned no image bytes")
            }

            val models = when {
                pref.isNotBlank() && !pref.contains("imagen", ignoreCase = true) && !allowFallback -> listOf(pref)
                pref.isNotBlank() && !pref.contains("imagen", ignoreCase = true) -> (listOf(pref) + IMAGE_ENGINE_MODELS).distinct()
                else -> IMAGE_ENGINE_MODELS
            }
            val fullPrompt = buildString {
                append(prompt.trim())
                if (transparentBackground) {
                    append(". Render on a pure solid uniform background with crisp isolated subject edges so background removal produces a clean transparent PNG.")
                }
                if (!aspectRatio.isNullOrBlank()) append(" Aspect ratio: $aspectRatio.")
                if (!resolution.isNullOrBlank()) append(" High detail studio quality ($resolution).")
            }
            val parts = JSONArray()
            if (sourceBitmap != null && !sourceBitmap.isRecycled) {
                parts.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().put("mimeType", "image/jpeg").put("data", bitmapToBase64Jpeg(sourceBitmap, 1024f, 88))
                    )
                )
            }
            parts.put(JSONObject().put("text", fullPrompt))

            val validAspect = aspectRatio?.takeIf { it in listOf("1:1", "2:3", "3:2", "3:4", "4:3", "4:5", "5:4", "9:16", "16:9", "21:9") }
            val validSize = resolution?.uppercase()?.takeIf { it in listOf("1K", "2K", "4K") }

            var outBmp: Bitmap? = null
            var lastErr: Throwable? = null
            for (mdl in models) {
                try {
                    val genConfig = JSONObject().apply {
                        put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
                        if (validAspect != null || (validSize != null && mdl.contains("nano-banana-3", true))) {
                            put(
                                "imageConfig",
                                JSONObject().apply {
                                    if (validAspect != null) put("aspectRatio", validAspect)
                                    if (validSize != null && mdl.contains("nano-banana-3", true)) put("imageSize", validSize)
                                }
                            )
                        }
                    }
                    val bodyWithCfg = JSONObject().apply {
                        put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                        put("generationConfig", genConfig)
                    }.toString()

                    val rawResp = try {
                        httpPost(URL("$base/models/$mdl:generateContent?key=$key"), bodyWithCfg)
                    } catch (cfgErr: Throwable) {
                        if (genConfig.has("imageConfig") && cfgErr.message?.contains("HTTP 400") == true) {
                            val basicBody = JSONObject().apply {
                                put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                                put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
                            }.toString()
                            httpPost(URL("$base/models/$mdl:generateContent?key=$key"), basicBody)
                        } else throw cfgErr
                    }

                    val respParts = JSONObject(rawResp).optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts") ?: continue
                    var b64: String? = null
                    for (i in 0 until respParts.length()) {
                        val p = respParts.optJSONObject(i) ?: continue
                        val inl = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
                        if (inl != null && inl.has("data")) {
                            b64 = inl.getString("data")
                            break
                        }
                    }
                    if (!b64.isNullOrBlank()) {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        outBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (outBmp != null) break
                    }
                } catch (t: Throwable) {
                    lastErr = IllegalStateException("$mdl: ${t.message?.take(160) ?: "failed"}", t)
                }
            }
            var finalBmp = outBmp ?: throw (lastErr ?: IllegalStateException("${exactName ?: "Image model"} returned no image"))
            if (transparentBackground) {
                val px = IntArray(finalBmp.width * finalBmp.height).also {
                    finalBmp.getPixels(it, 0, finalBmp.width, 0, 0, finalBmp.width, finalBmp.height)
                }
                val mask = SubjectCutoutEngine.extractAlphaMask(finalBmp, AiCutoutMode.AUTO_SUBJECT, edgeRefine = 1)
                val cut = OpenCvEraseEngine.buildBitmapFromMask(px, mask, finalBmp.width, finalBmp.height)
                if (cut !== finalBmp && !finalBmp.isRecycled) finalBmp.recycle()
                finalBmp = cut
            }
            finalBmp
        }
    }

    private fun buildLinkedModelChain(selected: String): List<String> {
        val clean = selected.trim().ifBlank { DEFAULT_MODEL }
        val linked = LinkedHashSet<String>()
        linked.add(clean)
        linked.addAll(CHAT_AGENT_MODELS)
        return linked.toList()
    }

    fun bitmapToBase64Jpeg(bmp: Bitmap, maxDim: Float = 512f, quality: Int = 82): String {
        val sc = minOf(1f, maxDim / maxOf(bmp.width, bmp.height).coerceAtLeast(1).toFloat())
        val sw = (bmp.width * sc).toInt().coerceAtLeast(1)
        val sh = (bmp.height * sc).toInt().coerceAtLeast(1)
        val scaled = if (sc < 0.99f) Bitmap.createScaledBitmap(bmp, sw, sh, true) else bmp
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        if (scaled !== bmp && !scaled.isRecycled) scaled.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 18000
            setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) error("HTTP $code: ${text.take(220)}")
        return text
    }

    private fun httpPost(url: URL, jsonBody: String): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 45000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) error("HTTP $code: ${text.take(220)}")
        return text
    }
}
