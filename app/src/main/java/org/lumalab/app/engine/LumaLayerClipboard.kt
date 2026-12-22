package org.lumalab.app.engine

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.*
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@Immutable
data class ClipboardSummary(
    val count: Int,
    val sourceCanvasWidth: Int,
    val sourceCanvasHeight: Int,
    val sourceProjectId: String,
    val sourcePageIndex: Int,
    val label: String,
    val timestamp: Long
)

data class ClipboardPayload(
    val summary: ClipboardSummary,
    val layers: List<CanvasLayer>
)

/**
 * App-wide persistent multi-layer clipboard supporting cross-page, cross-canvas, and cross-project Copy/Paste.
 * Snapshots all referenced local images, textures, and masks into cacheDir/layer_clipboard/assets/ on copy,
 * and re-hydrates them into persistent app storage (filesDir/pasted_media/) on paste so clearing or overwriting
 * the clipboard later never breaks pasted layers in any project.
 */
object LumaLayerClipboard {

    private const val CLIPBOARD_DIR = "layer_clipboard"
    private const val CLIPBOARD_FILE = "clipboard.json"
    private const val ASSETS_SUBDIR = "assets"
    private const val PASTED_MEDIA_DIR = "pasted_media"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()

    private val _summary = MutableStateFlow<ClipboardSummary?>(null)
    val summary: StateFlow<ClipboardSummary?> = _summary.asStateFlow()

    @Volatile
    private var cachedPayload: ClipboardPayload? = null

    @Volatile
    private var initialized = false

    fun initializeAsync(context: Context) {
        if (initialized) return
        initialized = true
        val appCtx = context.applicationContext
        scope.launch {
            runCatching {
                ioMutex.withLock {
                    loadFromDiskLocked(appCtx)?.let { payload ->
                        cachedPayload = payload
                        _summary.value = payload.summary
                    }
                }
            }
        }
    }

    suspend fun copyLayers(
        context: Context,
        project: ProjectState,
        layerIds: Set<String>
    ): ClipboardSummary? = withContext(Dispatchers.IO) {
        if (layerIds.isEmpty()) return@withContext null
        val appCtx = context.applicationContext
        ioMutex.withLock {
            // Expand any selected GroupLayer to include all descendants so group hierarchy stays intact
            val expandedIds = LinkedHashSet<String>(layerIds)
            for (l in project.layers) {
                if (l is GroupLayer && l.id in layerIds) {
                    expandedIds.addAll(LayerGroupUtils.collectDescendantIds(l.id, project.layers))
                }
            }
            // Preserve exact bottom-to-top z-order from project.layers
            val ordered = project.layers.filter { it.id in expandedIds }
            if (ordered.isEmpty()) return@withContext null

            val rootDir = File(appCtx.cacheDir, CLIPBOARD_DIR).apply { mkdirs() }
            val assetsDir = File(rootDir, ASSETS_SUBDIR).apply { mkdirs() }
            val activeAssetNames = HashSet<String>()

            val rewritten = ordered.map { layer ->
                rewriteLayerPaths(layer) { rawPath ->
                    copyAssetIntoDir(appCtx, rawPath, assetsDir, activeAssetNames)
                }
            }

            // Clean up stale assets no longer referenced by this new clipboard snapshot
            assetsDir.listFiles()?.forEach { f ->
                if (f.name !in activeAssetNames) {
                    runCatching { f.delete() }
                }
            }

            val nonGroupCount = rewritten.count { it !is GroupLayer }.coerceAtLeast(rewritten.size)
            val label = when {
                nonGroupCount == 1 -> rewritten.firstOrNull { it !is GroupLayer }?.name?.take(24)?.ifBlank { "1 layer" } ?: "1 layer"
                else -> "$nonGroupCount layers"
            }
            val now = System.currentTimeMillis()
            val summary = ClipboardSummary(
                count = nonGroupCount,
                sourceCanvasWidth = project.canvasWidth.coerceAtLeast(1),
                sourceCanvasHeight = project.canvasHeight.coerceAtLeast(1),
                sourceProjectId = project.projectId,
                sourcePageIndex = project.currentPageIndex,
                label = label,
                timestamp = now
            )

            val rootJson = JSONObject().apply {
                put("version", 1)
                put("count", summary.count)
                put("sourceCanvasWidth", summary.sourceCanvasWidth)
                put("sourceCanvasHeight", summary.sourceCanvasHeight)
                put("sourceProjectId", summary.sourceProjectId)
                put("sourcePageIndex", summary.sourcePageIndex)
                put("label", summary.label)
                put("timestamp", summary.timestamp)
                put("layers", JSONArray().apply {
                    rewritten.forEach { l -> put(ProjectSerializer.layerToJson(l)) }
                })
            }

            val outFile = File(rootDir, CLIPBOARD_FILE)
            val tmpFile = File(rootDir, "$CLIPBOARD_FILE.${System.nanoTime()}.tmp")
            tmpFile.writeText(rootJson.toString(), Charsets.UTF_8)
            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }

            val payload = ClipboardPayload(summary, rewritten)
            cachedPayload = payload
            _summary.value = summary
            initialized = true
            summary
        }
    }

    suspend fun readForPaste(context: Context): ClipboardPayload? = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        ioMutex.withLock {
            val base = cachedPayload ?: loadFromDiskLocked(appCtx)?.also {
                cachedPayload = it
                _summary.value = it.summary
            } ?: return@withContext null

            if (base.layers.isEmpty()) return@withContext null

            // Re-hydrate clipboard assets into persistent filesDir/pasted_media/ so subsequent clipboard clears never break pasted layers
            val persistentMediaDir = File(appCtx.filesDir, PASTED_MEDIA_DIR).apply { mkdirs() }
            val rehydrated = base.layers.map { layer ->
                rewriteLayerPaths(layer) { rawPath ->
                    copyAssetIntoDir(appCtx, rawPath, persistentMediaDir, null)
                }
            }
            ClipboardPayload(base.summary, rehydrated)
        }
    }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        ioMutex.withLock {
            cachedPayload = null
            _summary.value = null
            val rootDir = File(appCtx.cacheDir, CLIPBOARD_DIR)
            runCatching { rootDir.deleteRecursively() }
        }
    }

    private fun loadFromDiskLocked(context: Context): ClipboardPayload? {
        val file = File(File(context.cacheDir, CLIPBOARD_DIR), CLIPBOARD_FILE)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val arr = json.optJSONArray("layers") ?: return@runCatching null
            val layers = ArrayList<CanvasLayer>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                ProjectSerializer.jsonToLayer(obj)?.let { layers.add(it) }
            }
            if (layers.isEmpty()) return@runCatching null
            val nonGroupCount = layers.count { it !is GroupLayer }.coerceAtLeast(layers.size)
            val summary = ClipboardSummary(
                count = json.optInt("count", nonGroupCount).coerceAtLeast(1),
                sourceCanvasWidth = json.optInt("sourceCanvasWidth", 1080).coerceAtLeast(1),
                sourceCanvasHeight = json.optInt("sourceCanvasHeight", 1080).coerceAtLeast(1),
                sourceProjectId = json.optString("sourceProjectId", ""),
                sourcePageIndex = json.optInt("sourcePageIndex", 0),
                label = json.optString("label", "$nonGroupCount layers"),
                timestamp = json.optLong("timestamp", System.currentTimeMillis())
            )
            ClipboardPayload(summary, layers)
        }.getOrNull()
    }

    private inline fun rewriteLayerPaths(
        layer: CanvasLayer,
        copyPath: (String) -> String
    ): CanvasLayer = when (layer) {
        is ImageLayer -> layer.copy(
            imagePath = copyPath(layer.imagePath),
            texturePath = layer.texturePath?.let { copyPath(it) },
            rasterMask = layer.rasterMask.copy(maskPath = layer.rasterMask.maskPath?.let { copyPath(it) }),
            psFilter = layer.psFilter.copy(brushMaskPath = layer.psFilter.brushMaskPath?.let { copyPath(it) })
        )
        is TextLayer -> layer.copy(
            fontKey = copyFontIfLocalFile(layer.fontKey, copyPath),
            fontSpans = layer.fontSpans.map { it.copy(fontKey = copyFontIfLocalFile(it.fontKey, copyPath)) },
            texturePath = layer.texturePath?.let { copyPath(it) },
            rasterMask = layer.rasterMask.copy(maskPath = layer.rasterMask.maskPath?.let { copyPath(it) }),
            psFilter = layer.psFilter.copy(brushMaskPath = layer.psFilter.brushMaskPath?.let { copyPath(it) })
        )
        is ShapeLayer -> layer.copy(
            texturePath = layer.texturePath?.let { copyPath(it) },
            rasterMask = layer.rasterMask.copy(maskPath = layer.rasterMask.maskPath?.let { copyPath(it) }),
            psFilter = layer.psFilter.copy(brushMaskPath = layer.psFilter.brushMaskPath?.let { copyPath(it) })
        )
        is VectorLayer -> layer.copy(
            rasterMask = layer.rasterMask.copy(maskPath = layer.rasterMask.maskPath?.let { copyPath(it) })
        )
        else -> layer
    }

    private inline fun copyFontIfLocalFile(fontKey: String, copyPath: (String) -> String): String {
        if (fontKey.isBlank() ||
            fontKey.startsWith("system:") ||
            fontKey.startsWith("asset:") ||
            fontKey.startsWith("res:")
        ) {
            return fontKey
        }
        val f = File(fontKey)
        return if (f.exists() && f.isFile) copyPath(fontKey) else fontKey
    }

    private fun copyAssetIntoDir(
        context: Context,
        rawPath: String,
        targetDir: File,
        trackNames: MutableSet<String>?
    ): String {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty() ||
            trimmed.startsWith("asset:", ignoreCase = true) ||
            trimmed.startsWith("system:", ignoreCase = true) ||
            trimmed.startsWith("res:", ignoreCase = true)
        ) {
            return rawPath
        }
        return runCatching {
            val bytes: ByteArray?
            val ext: String
            if (trimmed.startsWith("content://", ignoreCase = true)) {
                val uri = Uri.parse(trimmed)
                bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ext = "png"
            } else {
                val cleanPath = if (trimmed.startsWith("file://", ignoreCase = true)) {
                    Uri.parse(trimmed).path ?: trimmed
                } else trimmed
                val srcFile = File(cleanPath)
                if (!srcFile.exists() || !srcFile.isFile || srcFile.length() <= 0L) {
                    return@runCatching rawPath
                }
                // If already inside targetDir, keep as-is and track it
                if (srcFile.parentFile?.absolutePath == targetDir.absolutePath) {
                    trackNames?.add(srcFile.name)
                    return@runCatching srcFile.absolutePath
                }
                bytes = srcFile.readBytes()
                ext = srcFile.extension.takeIf { it.isNotBlank() && it.length <= 6 } ?: "bin"
            }
            if (bytes == null || bytes.isEmpty()) return@runCatching rawPath
            val hash = sha256Short(bytes)
            val fileName = "clip_$hash.$ext"
            val dstFile = File(targetDir, fileName)
            if (!dstFile.exists() || dstFile.length() != bytes.size.toLong()) {
                val tmp = File(targetDir, "$fileName.${UUID.randomUUID().toString().take(6)}.tmp")
                tmp.writeBytes(bytes)
                if (dstFile.exists()) dstFile.delete()
                if (!tmp.renameTo(dstFile)) {
                    tmp.copyTo(dstFile, overwrite = true)
                    tmp.delete()
                }
            }
            trackNames?.add(fileName)
            dstFile.absolutePath
        }.getOrDefault(rawPath)
    }

    private fun sha256Short(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString(24) {
            for (i in 0 until 12) {
                append(((digest[i].toInt() and 0xFF) or 0x100).toString(16).substring(1))
            }
        }
    }
}
