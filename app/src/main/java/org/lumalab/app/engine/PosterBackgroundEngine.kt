package org.lumalab.app.engine

import android.content.Context
import android.graphics.*
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Immutable
data class OfflinePosterBgPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val previewColor: Int
)

@Immutable
data class OnlinePosterBgResult(
    val id: String,
    val title: String,
    val thumbUrl: String,
    val imageUrl: String,
    val source: String
)

object PosterBackgroundEngine {

    val offlinePresets: List<OfflinePosterBgPreset> = listOf(
        OfflinePosterBgPreset("paper_grain", "Soft Paper Grain", "Minimal texture", 0xFFF4EFE6.toInt()),
        OfflinePosterBgPreset("warm_cream", "Warm Cream Editorial", "Clean editorial", 0xFFEDE4D3.toInt()),
        OfflinePosterBgPreset("corporate_geo", "Corporate Geometric", "Navy & slate grid", 0xFF0F172A.toInt()),
        OfflinePosterBgPreset("pastel_mesh", "Soft Pastel Mesh", "Blush & sky glow", 0xFFE9D5FF.toInt()),
        OfflinePosterBgPreset("dark_matte", "Dark Matte Studio", "Charcoal vignette", 0xFF14161D.toInt()),
        OfflinePosterBgPreset("islamic_geo", "Islamic Geometric", "Subtle gold lattice", 0xFF062C22.toInt()),
        OfflinePosterBgPreset("festival_warm", "Festival Warm Tone", "Amber & crimson", 0xFF451A03.toInt()),
        OfflinePosterBgPreset("cafe_kraft", "Cafe Kraft & Slate", "Artisan warm kraft", 0xFF3E2F23.toInt()),
        OfflinePosterBgPreset("academic_grid", "Academic Clean Grid", "Crisp blueprint", 0xFF1E293B.toInt())
    )

    suspend fun getOrRenderOfflineBg(
        context: Context,
        presetId: String,
        width: Int = 1080,
        height: Int = 1080
    ): String? = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "poster_bgs").apply { mkdirs() }
        val w = width.coerceIn(360, 1440)
        val h = height.coerceIn(360, 1440)
        val file = File(dir, "offline_${presetId}_${w}x${h}.png")
        if (file.exists() && file.length() > 1024L) return@withContext file.absolutePath

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        renderPresetToCanvas(canvas, presetId, w.toFloat(), h.toFloat())
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        if (!bmp.isRecycled) bmp.recycle()
        file.absolutePath
    }

    private fun renderPresetToCanvas(c: Canvas, id: String, w: Float, h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (id) {
            "paper_grain" -> {
                c.drawColor(0xFFF5F1E8.toInt())
                addFilmGrain(c, w, h, alpha = 18, seed = 101)
                addSoftVignette(c, w, h, 0x1A5C4D3C)
            }
            "warm_cream" -> {
                p.shader = LinearGradient(0f, 0f, w, h, 0xFFFBF7EE.toInt(), 0xFFE6D8C0.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = null
                p.color = 0x18B45309
                c.drawCircle(w * 0.85f, h * 0.15f, w * 0.36f, p)
                addFilmGrain(c, w, h, alpha = 12, seed = 202)
            }
            "corporate_geo" -> {
                p.shader = LinearGradient(0f, 0f, w, h, 0xFF0F172A.toInt(), 0xFF1E293B.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = null
                p.color = 0x1238BDF8
                c.drawCircle(w * 0.9f, h * 0.1f, w * 0.42f, p)
                p.color = 0x0D60A5FA
                c.drawCircle(w * 0.12f, h * 0.88f, w * 0.34f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = maxOf(1f, w * 0.002f)
                p.color = 0x1494A3B8
                val step = w / 10f
                var gx = step
                while (gx < w) {
                    c.drawLine(gx, 0f, gx, h, p)
                    gx += step
                }
                var gy = step
                while (gy < h) {
                    c.drawLine(0f, gy, w, gy, p)
                    gy += step
                }
            }
            "pastel_mesh" -> {
                c.drawColor(0xFFFDF2F8.toInt())
                drawBlob(c, w * 0.2f, h * 0.25f, w * 0.55f, 0x6693C5FD)
                drawBlob(c, w * 0.82f, h * 0.3f, w * 0.52f, 0x66F9A8D4)
                drawBlob(c, w * 0.48f, h * 0.82f, w * 0.58f, 0x66FDE68A)
                addFilmGrain(c, w, h, alpha = 8, seed = 303)
            }
            "dark_matte" -> {
                p.shader = RadialGradient(w * 0.5f, h * 0.42f, maxOf(w, h) * 0.72f, 0xFF232734.toInt(), 0xFF0B0D12.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                addFilmGrain(c, w, h, alpha = 15, seed = 404)
            }
            "islamic_geo" -> {
                p.shader = LinearGradient(0f, 0f, 0f, h, 0xFF064E3B.toInt(), 0xFF022C22.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = maxOf(1f, w * 0.0022f)
                p.color = 0x26FBBF24
                val cell = w / 6f
                var y = 0f
                while (y <= h + cell) {
                    var x = 0f
                    while (x <= w + cell) {
                        drawEightStar(c, x, y, cell * 0.42f, p)
                        x += cell
                    }
                    y += cell
                }
                addSoftVignette(c, w, h, 0x55000000)
            }
            "festival_warm" -> {
                p.shader = LinearGradient(0f, 0f, w, h, 0xFF7C2D12.toInt(), 0xFF450A0A.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = null
                drawBlob(c, w * 0.5f, h * 0.35f, w * 0.65f, 0x44F59E0B)
                addFilmGrain(c, w, h, alpha = 14, seed = 505)
            }
            "cafe_kraft" -> {
                p.shader = LinearGradient(0f, 0f, w, h, 0xFF4A3728.toInt(), 0xFF281D15.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                addFilmGrain(c, w, h, alpha = 22, seed = 606)
                addSoftVignette(c, w, h, 0x44000000)
            }
            "academic_grid" -> {
                c.drawColor(0xFFF8FAFC.toInt())
                p.style = Paint.Style.STROKE
                p.strokeWidth = maxOf(1f, w * 0.0018f)
                p.color = 0x223B82F6
                val step = w / 16f
                var gx = step
                while (gx < w) {
                    c.drawLine(gx, 0f, gx, h, p)
                    gx += step
                }
                var gy = step
                while (gy < h) {
                    c.drawLine(0f, gy, w, gy, p)
                    gy += step
                }
            }
        }
    }

    private fun drawBlob(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(cx, cy, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
    }

    private fun drawEightStar(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) {
        val path = Path()
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val px = cx + (r * cos(a)).toFloat()
            val py = cy + (r * sin(a)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        c.drawPath(path, p)
    }

    private fun addFilmGrain(c: Canvas, w: Float, h: Float, alpha: Int, seed: Int) {
        val rng = Random(seed)
        val p = Paint()
        val count = 2400
        for (i in 0 until count) {
            val x = rng.nextFloat() * w
            val y = rng.nextFloat() * h
            val bright = rng.nextBoolean()
            p.color = Color.argb(alpha, if (bright) 255 else 0, if (bright) 255 else 0, if (bright) 255 else 0)
            c.drawRect(x, y, x + 2f, y + 2f, p)
        }
    }

    private fun addSoftVignette(c: Canvas, w: Float, h: Float, edgeColor: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            w / 2f, h / 2f, maxOf(w, h) * 0.72f,
            intArrayOf(0x00000000, edgeColor),
            floatArrayOf(0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w, h, p)
    }

    val onlinePresets = listOf("minimal", "paper texture", "abstract poster", "islamic pattern", "nature bokeh")

    suspend fun searchOnlineBackgrounds(query: String): Result<List<OnlinePosterBgResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim().ifBlank { "minimal texture" }
            val encoded = URLEncoder.encode(q, "UTF-8")
            val results = ArrayList<OnlinePosterBgResult>()

            // 1. Try Openverse public no-key image API first
            runCatching {
                val url = "https://api.openverse.org/v1/images/?q=$encoded&page_size=12"
                val json = fetchText(url)
                if (!json.isNullOrBlank()) {
                    val arr = JSONObject(json).optJSONArray("results") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val imgUrl = obj.optString("url", "").trim()
                        val thumb = obj.optString("thumbnail", "").ifBlank { imgUrl }
                        if (imgUrl.startsWith("http")) {
                            results.add(
                                OnlinePosterBgResult(
                                    id = obj.optString("id", "ov_$i"),
                                    title = obj.optString("title", q).ifBlank { q },
                                    thumbUrl = thumb,
                                    imageUrl = imgUrl,
                                    source = "Openverse"
                                )
                            )
                        }
                    }
                }
            }

            // 2. Fallback / supplement via Wikimedia Commons API (no key required)
            if (results.size < 6) {
                runCatching {
                    val wmUrl = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=12&prop=imageinfo&iiprop=url|mime&iiurlwidth=640&format=json"
                    val json = fetchText(wmUrl)
                    if (!json.isNullOrBlank()) {
                        val pages = JSONObject(json).optJSONObject("query")?.optJSONObject("pages")
                        pages?.keys()?.forEach { key ->
                            val page = pages.optJSONObject(key) ?: return@forEach
                            val ii = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@forEach
                            val mime = ii.optString("mime", "")
                            if (!mime.startsWith("image/jpeg") && !mime.startsWith("image/png")) return@forEach
                            val full = ii.optString("url", "")
                            val thumb = ii.optString("thumburl", "").ifBlank { full }
                            if (full.startsWith("http")) {
                                results.add(
                                    OnlinePosterBgResult(
                                        id = "wm_$key",
                                        title = page.optString("title", q).removePrefix("File:"),
                                        thumbUrl = thumb,
                                        imageUrl = full,
                                        source = "Wikimedia"
                                    )
                                )
                            }
                        }
                    }
                }
            }

            results.distinctBy { it.imageUrl }
        }
    }

    suspend fun downloadOnlineImage(context: Context, imageUrl: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "online_bgs").apply { mkdirs() }
            val outFile = File(dir, "bg_${imageUrl.hashCode().toUInt()}.jpg")
            if (outFile.exists() && outFile.length() > 1024L) return@runCatching outFile.absolutePath

            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 25_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "LumaLab-Android/1.0")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
                if (outFile.length() > 512L) outFile.absolutePath else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun fetchText(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 18_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "LumaLab-Android/1.0 (https://github.com/shamil-ai/LumaLab)")
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
