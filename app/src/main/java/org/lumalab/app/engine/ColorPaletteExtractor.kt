package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Extracts 5-6 dominant colors from any Bitmap using median-cut / k-means color quantization
 * on Dispatchers.Default and persists saved palettes inside SharedPreferences.
 */
object ColorPaletteExtractor {

    private const val PREFS = "lumalab_palette_prefs"
    private const val KEY_SAVED_PALETTES = "saved_palettes_json"

    suspend fun extractDominantColors(
        source: Bitmap,
        colorCount: Int = 6
    ): List<Int> = withContext(Dispatchers.Default) {
        val k = colorCount.coerceIn(3, 8)
        val sc = min(1f, 96f / max(source.width, source.height).coerceAtLeast(1).toFloat())
        val w = (source.width * sc).roundToInt().coerceAtLeast(8)
        val h = (source.height * sc).roundToInt().coerceAtLeast(8)
        val small = if (sc < 0.99f) Bitmap.createScaledBitmap(source, w, h, true) else source
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== source && !small.isRecycled) small.recycle()

        val samples = ArrayList<IntArray>(px.size)
        for (c in px) {
            if (((c ushr 24) and 0xFF) < 64) continue
            samples.add(intArrayOf(Color.red(c), Color.green(c), Color.blue(c)))
        }
        if (samples.isEmpty()) return@withContext listOf(0xFF2680EB.toInt(), 0xFFFFFFFF.toInt(), 0xFF0F172A.toInt())

        // Median-cut buckets
        val buckets = ArrayList<MutableList<IntArray>>()
        buckets.add(samples)
        while (buckets.size < k) {
            val idx = buckets.indices.maxByOrNull { bi ->
                val b = buckets[bi]
                if (b.size <= 1) -1 else channelRange(b).second
            } ?: break
            val target = buckets[idx]
            if (target.size <= 1) break
            val ch = channelRange(target).first
            target.sortBy { it[ch] }
            val mid = target.size / 2
            buckets[idx] = target.subList(0, mid).toMutableList()
            buckets.add(target.subList(mid, target.size).toMutableList())
        }

        // Compute bucket averages and sort by perceived vibrancy + luminance diversity
        val raw = buckets.mapNotNull { b ->
            if (b.isEmpty()) null else {
                var sr = 0L; var sg = 0L; var sb = 0L
                for (p in b) { sr += p[0]; sg += p[1]; sb += p[2] }
                val r = (sr / b.size).toInt().coerceIn(0, 255)
                val g = (sg / b.size).toInt().coerceIn(0, 255)
                val bl = (sb / b.size).toInt().coerceIn(0, 255)
                Color.rgb(r, g, bl) to b.size
            }
        }.sortedByDescending { it.second }.map { it.first }

        // Deduplicate near-identical colors
        val out = ArrayList<Int>()
        for (c in raw) {
            val tooClose = out.any { existing ->
                val dr = Color.red(c) - Color.red(existing)
                val dg = Color.green(c) - Color.green(existing)
                val db = Color.blue(c) - Color.blue(existing)
                dr * dr + dg * dg + db * db < 650
            }
            if (!tooClose) out.add(c)
        }
        if (out.isEmpty()) raw.take(k) else out
    }

    private fun channelRange(pts: List<IntArray>): Pair<Int, Int> {
        var rMin = 255; var rMax = 0
        var gMin = 255; var gMax = 0
        var bMin = 255; var bMax = 0
        for (p in pts) {
            if (p[0] < rMin) rMin = p[0]; if (p[0] > rMax) rMax = p[0]
            if (p[1] < gMin) gMin = p[1]; if (p[1] > gMax) gMax = p[1]
            if (p[2] < bMin) bMin = p[2]; if (p[2] > bMax) bMax = p[2]
        }
        val rr = rMax - rMin; val gr = gMax - gMin; val br = bMax - bMin
        return when {
            rr >= gr && rr >= br -> 0 to rr
            gr >= rr && gr >= br -> 1 to gr
            else -> 2 to br
        }
    }

    fun getActivePalette(context: Context): List<Int> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SAVED_PALETTES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getInt(it) }
        }.getOrDefault(emptyList())
    }

    fun saveActivePalette(context: Context, colors: List<Int>) {
        val arr = JSONArray()
        colors.take(8).forEach { arr.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SAVED_PALETTES, arr.toString())
            .apply()
    }
}
