package org.lumalab.app.engine

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Immutable
data class RemoteTemplateEntry(
    val id: String,
    val title: String,
    val category: String,
    val width: Int,
    val height: Int,
    val thumbUrl: String,
    val projectUrl: String,
    val previewAccentHex: String = "#2680EB"
)

/**
 * GitHub-Powered Free Template Store:
 * Fetches lightweight templates_index.json from shamil-ai/LumaLab main branch, caches downloaded .lb
 * templates locally, and falls back to built-in offline starter templates if offline.
 */
object TemplateStoreManager {

    private const val INDEX_URL =
        "https://raw.githubusercontent.com/shamil-ai/LumaLab/main/templates/templates_index.json"

    val categories = listOf("All", "Business", "Festival", "Islamic", "Academic", "Offer")

    suspend fun fetchTemplateIndex(context: Context): Result<List<RemoteTemplateEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheFile = File(context.cacheDir, "templates_index_cache.json")
            val rawJson = runCatching {
                val conn = (URL("$INDEX_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val txt = conn.inputStream.bufferedReader().use { it.readText() }
                        if (txt.isNotBlank()) cacheFile.writeText(txt)
                        txt
                    } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull() ?: if (cacheFile.exists()) cacheFile.readText() else null

            if (rawJson.isNullOrBlank()) {
                return@runCatching builtInStarterEntries()
            }
            parseIndexJson(rawJson).ifEmpty { builtInStarterEntries() }
        }
    }

    private fun parseIndexJson(raw: String): List<RemoteTemplateEntry> {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("templates") ?: JSONArray()
        val out = ArrayList<RemoteTemplateEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").trim()
            val url = o.optString("project_url", "").trim()
            if (id.isBlank() || url.isBlank()) continue
            out.add(
                RemoteTemplateEntry(
                    id = id,
                    title = o.optString("title", id),
                    category = o.optString("category", "Business"),
                    width = o.optInt("width", 1080),
                    height = o.optInt("height", 1080),
                    thumbUrl = o.optString("thumb_url", ""),
                    projectUrl = url,
                    previewAccentHex = o.optString("accent", "#2680EB")
                )
            )
        }
        return out
    }

    suspend fun downloadAndLoadTemplate(context: Context, entry: RemoteTemplateEntry): Result<ProjectState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "template_store").apply { mkdirs() }
                val file = File(dir, "${entry.id}.lb")
                if (entry.projectUrl.startsWith("http")) {
                    runCatching {
                        val conn = (URL("${entry.projectUrl}?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                            connectTimeout = 12_000
                            readTimeout = 20_000
                        }
                        try {
                            if (conn.responseCode in 200..299) {
                                val txt = conn.inputStream.bufferedReader().use { it.readText() }
                                if (txt.contains("\"layers\"")) file.writeText(txt)
                            }
                        } finally {
                            conn.disconnect()
                        }
                    }
                }
                if (file.exists() && file.length() > 80L) {
                    ProjectSerializer.fromJson(JSONObject(file.readText()))
                } else {
                    starterStateForId(entry.id, entry.title, entry.width, entry.height)
                }
            }
        }

    private fun starterStateForId(id: String, title: String, w: Int, h: Int): ProjectState {
        return when (id) {
            "tpl_islamic_eid" -> ProjectState(
                projectName = title,
                canvasWidth = w,
                canvasHeight = h,
                background = CanvasBackground.Gradient(
                    GradientConfig(0xFF064E3B.toInt(), 0xFF022C22.toInt(), GradientType.LINEAR, 180f)
                ),
                layers = listOf(
                    TextLayer(name = "Bismillah", x = w / 2f, y = h * 0.24f, width = w * 0.8f, height = 160f, text = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ", fontSize = 54f, color = 0xFFFDE68A.toInt()),
                    TextLayer(name = "Headline", x = w / 2f, y = h * 0.46f, width = w * 0.84f, height = 200f, text = "EID MUBARAK", fontSize = 110f, color = 0xFFFFFFFF.toInt()),
                    TextLayer(name = "Subtitle", x = w / 2f, y = h * 0.62f, width = w * 0.78f, height = 140f, text = "Wishing you peace, joy & blessings", fontSize = 44f, color = 0xFFA7F3D0.toInt())
                )
            )
            "tpl_academic_cert" -> ProjectState(
                projectName = title,
                canvasWidth = w,
                canvasHeight = h,
                background = CanvasBackground.SolidColor(0xFFFAF7F0.toInt()),
                layers = listOf(
                    ShapeLayer(name = "Border", x = w / 2f, y = h / 2f, width = w * 0.92f, height = h * 0.86f, shapeType = ShapeType.RECTANGLE, fillColor = 0x00FFFFFF, fillOpacity = 0f, stroke = StrokeConfig(true, 0xFFB45309.toInt(), 10f), cornerRadius = 0f),
                    TextLayer(name = "Title", x = w / 2f, y = h * 0.22f, width = w * 0.8f, height = 140f, text = "CERTIFICATE OF EXCELLENCE", fontSize = 68f, color = 0xFF1E293B.toInt()),
                    TextLayer(name = "Recipient", x = w / 2f, y = h * 0.48f, width = w * 0.75f, height = 150f, text = "{{name}}", fontSize = 92f, color = 0xFFB45309.toInt()),
                    TextLayer(name = "Role", x = w / 2f, y = h * 0.65f, width = w * 0.75f, height = 120f, text = "{{role}}", fontSize = 42f, color = 0xFF475569.toInt())
                )
            )
            "tpl_festival_sale" -> ProjectState(
                projectName = title,
                canvasWidth = w,
                canvasHeight = h,
                background = CanvasBackground.Gradient(
                    GradientConfig(0xFF7C2D12.toInt(), 0xFF450A0A.toInt(), GradientType.RADIAL, 90f)
                ),
                layers = listOf(
                    TextLayer(name = "Badge", x = w / 2f, y = h * 0.26f, width = w * 0.7f, height = 120f, text = "LIMITED TIME", fontSize = 48f, color = 0xFFFDE047.toInt()),
                    TextLayer(name = "Main Offer", x = w / 2f, y = h * 0.48f, width = w * 0.86f, height = 220f, text = "MEGA SALE", fontSize = 128f, color = 0xFFFFFFFF.toInt()),
                    TextLayer(name = "Discount", x = w / 2f, y = h * 0.68f, width = w * 0.76f, height = 130f, text = "UP TO 50% OFF", fontSize = 58f, color = 0xFFFDBA74.toInt())
                )
            )
            else -> ProjectState(
                projectName = title,
                canvasWidth = w,
                canvasHeight = h,
                background = CanvasBackground.Gradient(
                    GradientConfig(0xFF0F172A.toInt(), 0xFF1E3A8A.toInt(), GradientType.LINEAR, 135f)
                ),
                layers = listOf(
                    TextLayer(name = "Tag", x = w / 2f, y = h * 0.28f, width = w * 0.75f, height = 100f, text = "SPECIAL OFFER", fontSize = 42f, color = 0xFF60A5FA.toInt()),
                    TextLayer(name = "Headline", x = w / 2f, y = h * 0.48f, width = w * 0.85f, height = 200f, text = "GROW YOUR BRAND", fontSize = 96f, color = 0xFFFFFFFF.toInt()),
                    TextLayer(name = "CTA", x = w / 2f, y = h * 0.70f, width = w * 0.72f, height = 110f, text = "Contact +91 6238986403", fontSize = 38f, color = 0xFFCBD5E1.toInt(), linkUrl = "https://wa.me/916238986403")
                )
            )
        }
    }

    private fun builtInStarterEntries(): List<RemoteTemplateEntry> = listOf(
        RemoteTemplateEntry(
            id = "tpl_business_promo",
            title = "Modern Business Offer",
            category = "Business",
            width = 1080,
            height = 1080,
            thumbUrl = "",
            projectUrl = "https://raw.githubusercontent.com/shamil-ai/LumaLab/main/templates/tpl_business_promo.lb",
            previewAccentHex = "#2563EB"
        ),
        RemoteTemplateEntry(
            id = "tpl_islamic_eid",
            title = "Islamic Eid / Juma Poster",
            category = "Islamic",
            width = 1080,
            height = 1350,
            thumbUrl = "",
            projectUrl = "https://raw.githubusercontent.com/shamil-ai/LumaLab/main/templates/tpl_islamic_eid.lb",
            previewAccentHex = "#059669"
        ),
        RemoteTemplateEntry(
            id = "tpl_festival_sale",
            title = "Festival Mega Sale",
            category = "Festival",
            width = 1080,
            height = 1080,
            thumbUrl = "",
            projectUrl = "https://raw.githubusercontent.com/shamil-ai/LumaLab/main/templates/tpl_festival_sale.lb",
            previewAccentHex = "#D97706"
        ),
        RemoteTemplateEntry(
            id = "tpl_academic_cert",
            title = "Academic Certificate ({{name}})",
            category = "Academic",
            width = 1920,
            height = 1080,
            thumbUrl = "",
            projectUrl = "https://raw.githubusercontent.com/shamil-ai/LumaLab/main/templates/tpl_academic_cert.lb",
            previewAccentHex = "#7C3AED"
        )
    )
}
