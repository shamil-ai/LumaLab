package org.lumalab.app.engine

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.BezierNode
import java.io.File
import java.util.UUID

data class CustomTexturePreset(val id: String, val name: String, val path: String)

data class CustomStickerPreset(
    val id: String,
    val name: String,
    val path: String,
    val source: String = "custom" // "custom" | "canvas" | "plp" | "psd"
)

data class CustomBrushPreset(
    val id: String,
    val name: String,
    val size: Float = 18f,
    val smoothness: Float = 0.6f,
    val isDashed: Boolean = false,
    val isNeon: Boolean = false,
    val neonRadius: Float = 14f,
    val color: Int = 0xFF38BDF8.toInt()
)

data class CustomPenPreset(
    val id: String,
    val name: String,
    val isClosed: Boolean,
    val nodes: List<BezierNode>
)

object CustomAssetLibrary {
    private fun texDir(ctx: Context) = File(ctx.filesDir, "custom_textures").apply { mkdirs() }
    private fun stickerDir(ctx: Context) = File(ctx.filesDir, "custom_stickers").apply { mkdirs() }
    private fun brushFile(ctx: Context) = File(ctx.filesDir, "custom_brushes.json")
    private fun penFile(ctx: Context) = File(ctx.filesDir, "custom_pen_presets.json")

    // ---- Custom Textures ----
    fun listTextures(ctx: Context): List<CustomTexturePreset> {
        return texDir(ctx).listFiles()
            ?.filter { it.isFile && it.length() > 0 }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f -> CustomTexturePreset(f.name, f.nameWithoutExtension.substringBeforeLast('_'), f.absolutePath) }
            ?: emptyList()
    }

    fun importTexture(ctx: Context, uri: Uri, label: String = "Texture"): CustomTexturePreset? {
        return runCatching {
            val bmp = BitmapUtils.decodeBoundedUri(ctx, uri, DeviceTierManager.maxWorkingProxyEdgePx) ?: return null
            val sw = BitmapUtils.ensureSoftwareArgb8888(bmp)
            val id = "${label.replace(Regex("[^A-Za-z0-9_-]"), "_")}_${UUID.randomUUID().toString().take(6)}.png"
            val dst = File(texDir(ctx), id)
            dst.outputStream().use { out -> sw.compress(android.graphics.Bitmap.CompressFormat.PNG, 96, out) }
            if (sw !== bmp && !bmp.isRecycled) bmp.recycle()
            if (!sw.isRecycled) sw.recycle()
            if (dst.exists() && dst.length() > 0) CustomTexturePreset(id, label, dst.absolutePath) else null
        }.getOrNull()
    }

    // ---- Custom Stickers (From Canvas PNG, Gallery, or Auto-Harvested from PLP/PSD) ----
    fun listStickers(ctx: Context): List<CustomStickerPreset> {
        return stickerDir(ctx).listFiles()
            ?.filter { it.isFile && it.length() > 0 }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                val raw = f.nameWithoutExtension
                val parts = raw.split("__")
                val src = if (parts.size >= 2) parts[0] else "custom"
                val label = if (parts.size >= 2) parts[1].substringBeforeLast('_') else raw.substringBeforeLast('_')
                CustomStickerPreset(f.name, label.ifBlank { "Sticker" }, f.absolutePath, src)
            }
            ?: emptyList()
    }

    fun importStickerFromUri(ctx: Context, uri: Uri, label: String = "Sticker"): CustomStickerPreset? {
        return runCatching {
            val cr = ctx.contentResolver
            val mime = cr.getType(uri).orEmpty().lowercase()
            var displayName: String? = null
            runCatching {
                cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) displayName = c.getString(0)
                }
            }
            val rawName = displayName?.takeIf { it.isNotBlank() }
            val isSvg = mime.contains("svg") || rawName?.endsWith(".svg", ignoreCase = true) == true
            val ext = if (isSvg) "svg" else "png"
            val effectiveLabel = rawName?.substringBeforeLast('.')?.replace('_', ' ')?.trim()?.ifBlank { label } ?: label
            val safe = effectiveLabel.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "Sticker" }
            val id = "custom__${safe}_${UUID.randomUUID().toString().take(6)}.$ext"
            val dst = File(stickerDir(ctx), id)
            cr.openInputStream(uri)?.use { ins ->
                dst.outputStream().use { outs -> ins.copyTo(outs) }
            }
            if (dst.exists() && dst.length() > 0) CustomStickerPreset(id, effectiveLabel, dst.absolutePath, "custom") else null
        }.getOrNull()
    }

    fun saveStickerFromFilePath(
        ctx: Context,
        srcPath: String,
        label: String = "Sticker",
        sourceTag: String = "canvas"
    ): CustomStickerPreset? {
        return runCatching {
            val src = File(srcPath)
            if (!src.exists() || src.length() <= 0L) return null
            // Deduplicate auto-harvested stickers by size + source tag to keep library clean
            val safe = label.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "Sticker" }
            val existing = stickerDir(ctx).listFiles()?.firstOrNull {
                it.length() == src.length() && it.name.startsWith("${sourceTag}__${safe}_")
            }
            if (existing != null) {
                return CustomStickerPreset(existing.name, label, existing.absolutePath, sourceTag)
            }
            val id = "${sourceTag}__${safe}_${UUID.randomUUID().toString().take(6)}.png"
            val dst = File(stickerDir(ctx), id)
            src.copyTo(dst, overwrite = true)
            if (dst.exists() && dst.length() > 0) CustomStickerPreset(id, label, dst.absolutePath, sourceTag) else null
        }.getOrNull()
    }

    fun deleteSticker(ctx: Context, id: String): Boolean {
        val f = File(stickerDir(ctx), id)
        return !f.exists() || f.delete()
    }

    // ---- Custom Brushes ----
    fun listBrushes(ctx: Context): List<CustomBrushPreset> {
        val f = brushFile(ctx)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CustomBrushPreset(
                    id = o.optString("id"),
                    name = o.optString("name", "Brush"),
                    size = o.optDouble("size", 18.0).toFloat(),
                    smoothness = o.optDouble("smoothness", 0.6).toFloat(),
                    isDashed = o.optBoolean("isDashed", false),
                    isNeon = o.optBoolean("isNeon", false),
                    neonRadius = o.optDouble("neonRadius", 14.0).toFloat(),
                    color = o.optInt("color", 0xFF38BDF8.toInt())
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveBrush(ctx: Context, preset: CustomBrushPreset): List<CustomBrushPreset> {
        val list = (listOf(preset) + listBrushes(ctx).filterNot { it.id == preset.id }).take(30)
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id); put("name", b.name); put("size", b.size.toDouble())
                put("smoothness", b.smoothness.toDouble()); put("isDashed", b.isDashed)
                put("isNeon", b.isNeon); put("neonRadius", b.neonRadius.toDouble()); put("color", b.color)
            })
        }
        brushFile(ctx).writeText(arr.toString())
        return list
    }

    // ---- Custom Pen Presets ----
    fun listPenPresets(ctx: Context): List<CustomPenPreset> {
        val f = penFile(ctx)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val nArr = o.getJSONArray("nodes")
                val nodes = (0 until nArr.length()).map { j ->
                    val n = nArr.getJSONObject(j)
                    BezierNode(
                        x = n.getDouble("x").toFloat(), y = n.getDouble("y").toFloat(),
                        c1x = n.getDouble("c1x").toFloat(), c1y = n.getDouble("c1y").toFloat(),
                        c2x = n.getDouble("c2x").toFloat(), c2y = n.getDouble("c2y").toFloat(),
                        isSmooth = n.optBoolean("s", true)
                    )
                }
                CustomPenPreset(o.optString("id"), o.optString("name", "Pen Path"), o.optBoolean("closed", false), nodes)
            }
        }.getOrDefault(emptyList())
    }

    fun savePenPreset(ctx: Context, name: String, isClosed: Boolean, nodes: List<BezierNode>): List<CustomPenPreset> {
        val preset = CustomPenPreset(UUID.randomUUID().toString().take(8), name.ifBlank { "Pen Path" }, isClosed, nodes)
        val list = (listOf(preset) + listPenPresets(ctx)).take(30)
        val arr = JSONArray()
        list.forEach { p ->
            val nArr = JSONArray()
            p.nodes.forEach { n ->
                nArr.put(JSONObject().apply {
                    put("x", n.x.toDouble()); put("y", n.y.toDouble())
                    put("c1x", n.c1x.toDouble()); put("c1y", n.c1y.toDouble())
                    put("c2x", n.c2x.toDouble()); put("c2y", n.c2y.toDouble()); put("s", n.isSmooth)
                })
            }
            arr.put(JSONObject().apply {
                put("id", p.id); put("name", p.name); put("closed", p.isClosed); put("nodes", nArr)
            })
        }
        penFile(ctx).writeText(arr.toString())
        return list
    }
}
