package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.lumalab.app.model.ProjectSource
import org.lumalab.app.model.ProjectState
import org.lumalab.app.model.SavedProjectMeta
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Clean, preset-first repository for My Projects.
 *
 * - Scans ONLY Presets (no loose PNG/JPG/PSD files):
 *   1. LumaLab Presets: /storage/emulated/0/LumaLab/presets/ (editable)
 *   2. PixelLab Presets: /storage/emulated/0/pixellab/presets/ and root .plp archives (strictly READ-ONLY)
 * - Uses MANAGE_EXTERNAL_STORAGE (All Files Access) cleanly without legacy SAF folder-linking loops.
 * - Caches decoded thumbnails in a bounded LruCache on Dispatchers.IO.
 */
object MyProjectsRepository {

    const val PRESET_DIR_PREFIX = "preset_dir:"
    const val PRESET_PLP_PREFIX = "preset_plp:"
    const val PRESET_LUMALAB_PREFIX = "preset_lumalab:"
    const val PRESET_DESIGN_PREFIX = "design:"
    private const val PROJECTS_CACHE_FILE = "my_projects_index_v9.tsv"
    private const val PROJECTS_CACHE_HEADER = "LUMALAB_PROJECTS_V1"
    private const val THUMB_CACHE_DIR = "project_thumbs_v3"

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _projectsFlow = MutableStateFlow<List<SavedProjectMeta>>(emptyList())
    val projectsFlow: StateFlow<List<SavedProjectMeta>> = _projectsFlow.asStateFlow()
    private val prewarmStarted = AtomicBoolean(false)
    private val activeVisibleLoads = AtomicInteger(0)

    private val thumbCacheKb: Int get() = BitmapUtils.projectThumbCacheSizeKb.coerceIn(4 * 1024, 8 * 1024)
    private val projectThumbnailCache by lazy {
        object : LruCache<String, ImageBitmap>(thumbCacheKb) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                ((value.width * value.height * 2) / 1024).coerceAtLeast(1)
        }
    }
    @Volatile
    var isScrollInProgress: Boolean = false
    @Volatile
    private var prewarmWindowJob: Job? = null
    @OptIn(ExperimentalCoroutinesApi::class)
    private val thumbDecodeDispatcher = Dispatchers.IO.limitedParallelism(2)
    private val fallbackRenderSemaphore = Semaphore(2)
    private val missingThumbKeys = ConcurrentHashMap.newKeySet<String>()
    private val dateFormatterLocal = ThreadLocal.withInitial {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    }

    private fun formatProjectDate(ts: Long): String {
        if (ts <= 0L) return ""
        return runCatching {
            (dateFormatterLocal.get() ?: SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()))
                .format(Date(ts))
        }.getOrDefault("")
    }

    private fun thumbCacheKey(meta: SavedProjectMeta): String = "${meta.path}@${meta.updatedAtMs}"

    private fun thumbDiskHash(path: String, lastModified: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest("$path|$lastModified".toByteArray(Charsets.UTF_8))
        val hex = CharArray(32)
        val digits = "0123456789abcdef"
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[b ushr 4]
            hex[i * 2 + 1] = digits[b and 0x0F]
        }
        return String(hex)
    }

    private fun projectThumbDir(context: Context): File =
        File(context.cacheDir, THUMB_CACHE_DIR).apply { if (!exists()) mkdirs() }

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            projectThumbnailCache.evictAll()
            parsedPresetCache.evictAll()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            projectThumbnailCache.trimToSize(projectThumbnailCache.maxSize() / 3)
            parsedPresetCache.trimToSize(2)
        }
    }

    fun getCachedThumbnailSync(meta: SavedProjectMeta): Bitmap? = null

    fun getCachedImageBitmapSync(meta: SavedProjectMeta): ImageBitmap? {
        return projectThumbnailCache.get(thumbCacheKey(meta))
    }

    suspend fun loadImageBitmapThumbnail(
        context: Context,
        meta: SavedProjectMeta,
        highPriority: Boolean = true,
        allowFallbackRender: Boolean = true
    ): ImageBitmap? {
        val cacheKey = thumbCacheKey(meta)
        projectThumbnailCache.get(cacheKey)?.let { return it }
        return withContext(thumbDecodeDispatcher) {
            coroutineContext.ensureActive()
            projectThumbnailCache.get(cacheKey)?.let { return@withContext it }
            val bmp = loadThumbnail(context, meta, highPriority = highPriority, allowFallbackRender = allowFallbackRender)
                ?: return@withContext null
            if (bmp.isRecycled) return@withContext null
            projectThumbnailCache.get(cacheKey) ?: bmp.asImageBitmap().also { projectThumbnailCache.put(cacheKey, it) }
        }
    }

    fun prewarmAsync(context: Context) {
        if (!prewarmStarted.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        repoScope.launch {
            delay(220)
            val cached = runCatching { loadCachedPresetsIndex(appCtx) }.getOrDefault(emptyList())
            if (cached.isNotEmpty() && _projectsFlow.value.isEmpty()) {
                _projectsFlow.value = cached
            }
            if (cached.isNotEmpty()) {
                prewarmThumbnails(appCtx, cached.take(25))
            }
            val live = runCatching { scanAllPresets(appCtx) }.getOrNull()
            if (!live.isNullOrEmpty()) {
                prewarmThumbnails(appCtx, live.take(25))
            }
        }
    }

    fun prewarmVisibleWindow(context: Context, items: List<SavedProjectMeta>, firstVisibleIndex: Int) {
        if (items.isEmpty() || isScrollInProgress) return
        val appCtx = context.applicationContext
        val start = firstVisibleIndex.coerceAtLeast(0)
        val end = (start + 18).coerceAtMost(items.size)
        if (start >= end) return
        val slice = items.subList(start, end).toList()
        prewarmWindowJob?.cancel()
        prewarmWindowJob = repoScope.launch {
            delay(80)
            if (isScrollInProgress) return@launch
            prewarmThumbnails(appCtx, slice)
        }
    }

    private suspend fun prewarmThumbnails(context: Context, items: List<SavedProjectMeta>) {
        for (meta in items) {
            coroutineContext.ensureActive()
            if (isScrollInProgress) return
            while (activeVisibleLoads.get() > 0) {
                delay(30)
            }
            if (getCachedImageBitmapSync(meta) != null) continue
            runCatching { loadImageBitmapThumbnail(context, meta, highPriority = false, allowFallbackRender = true) }
        }
    }

    private fun invalidateThumbForPath(path: String) {
        val prefix = "$path@"
        projectThumbnailCache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { projectThumbnailCache.remove(it) }
        missingThumbKeys.removeIf { it.startsWith(prefix) }
    }

    private fun downsampleTo96Rgb565(src: Bitmap, maxDim: Int = 96): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val scale = if (maxOf(w, h) > maxDim) maxDim.toFloat() / maxOf(w, h).toFloat() else 1f
        val tw = (w * scale).roundToInt().coerceIn(1, maxDim)
        val th = (h * scale).roundToInt().coerceIn(1, maxDim)
        if (tw == w && th == h && src.config == Bitmap.Config.RGB_565 && !src.hasAlpha()) {
            return src
        }
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.RGB_565)
        val c = Canvas(out)
        c.drawColor(Color.rgb(18, 20, 26))
        c.drawBitmap(src, null, android.graphics.Rect(0, 0, tw, th), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        if (src !== out && !src.isRecycled) src.recycle()
        return out
    }

    private fun decodeThumbFast(path: String, maxDim: Int = 96): Bitmap? {
        return runCatching {
            val f = File(path)
            if (!f.exists() || !f.isFile) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (w / 2 >= maxDim && h / 2 >= maxDim) {
                w /= 2; h /= 2; sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
                inMutable = false
            }
            val raw = BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
            downsampleTo96Rgb565(raw, maxDim)
        }.getOrNull()
    }
    private val ignoredSystemDirs = setOf(".cache", ".thumbnails", ".nomedia", ".tmp", "res", "autosave", "textstyles", "fonts", "exports")

    private fun sanitizeField(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    fun isJunkOrApkName(name: String): Boolean {
        val low = name.trim().lowercase()
        return low.isEmpty() ||
            low.startsWith(".") ||
            low.contains(".apk") ||
            low.contains(".lpatch") ||
            low.contains(".tmp") ||
            low.contains(".bak") ||
            low.contains(".part") ||
            low.contains("staged_")
    }

    private fun isJunkProjectMeta(fileName: String, projectName: String, sourcePath: String?): Boolean {
        val fnTail = fileName.substringAfter(':').substringAfterLast('/')
        val spTail = sourcePath?.substringAfterLast('/').orEmpty()
        return isJunkOrApkName(projectName) ||
            isJunkOrApkName(fnTail) ||
            (spTail.isNotEmpty() && isJunkOrApkName(spTail))
    }

    fun loadCachedPresetsIndex(context: Context): List<SavedProjectMeta> {
        return try {
            val file = File(context.filesDir, PROJECTS_CACHE_FILE)
            if (!file.exists()) return emptyList()
            BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 65536).use { reader ->
                val header = reader.readLine() ?: return emptyList()
                if (header != PROJECTS_CACHE_HEADER) return emptyList()
                val out = ArrayList<SavedProjectMeta>(1280)
                var line = reader.readLine()
                while (line != null) {
                    if (line.isNotEmpty()) {
                        val parts = line.split('\t')
                        if (parts.size >= 7) {
                            val fileName = parts[0]
                            val projectName = parts[1]
                            val sourcePath = parts[5].ifBlank { null }
                            if (fileName.isNotBlank() && !isJunkProjectMeta(fileName, projectName, sourcePath)) {
                                val src = ProjectSource.entries.firstOrNull { it.name == parts[4] } ?: ProjectSource.LUMALAB
                                val ts = parts[2].toLongOrNull() ?: 0L
                                val preformatted = if (parts.size >= 8 && parts[7].isNotBlank()) parts[7] else formatProjectDate(ts)
                                out.add(
                                    SavedProjectMeta(
                                        fileName = fileName,
                                        projectName = projectName,
                                        updatedAtMs = ts,
                                        canvasWidth = 1080,
                                        canvasHeight = 1080,
                                        layerCount = 0,
                                        thumbPath = parts[3].ifBlank { null },
                                        isExternalPlab = src == ProjectSource.PIXELLAB,
                                        source = src,
                                        sourcePath = sourcePath,
                                        formattedDate = preformatted
                                    )
                                )
                            }
                        }
                    }
                    line = reader.readLine()
                }
                out
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveCachedPresetsIndex(context: Context, presets: List<SavedProjectMeta>) {
        runCatching {
            val file = File(context.filesDir, PROJECTS_CACHE_FILE)
            val tmp = File(context.filesDir, "$PROJECTS_CACHE_FILE.tmp")
            BufferedWriter(OutputStreamWriter(FileOutputStream(tmp), Charsets.UTF_8), 65536).use { w ->
                w.write(PROJECTS_CACHE_HEADER)
                w.newLine()
                for (p in presets) {
                    w.write(sanitizeField(p.fileName))
                    w.write('\t'.code)
                    w.write(sanitizeField(p.projectName))
                    w.write('\t'.code)
                    w.write(p.updatedAtMs.toString())
                    w.write('\t'.code)
                    w.write(sanitizeField(p.thumbPath.orEmpty()))
                    w.write('\t'.code)
                    w.write(p.source.name)
                    w.write('\t'.code)
                    w.write(sanitizeField(p.sourcePath.orEmpty()))
                    w.write('\t'.code)
                    w.write("1")
                    w.write('\t'.code)
                    w.write(sanitizeField(p.formattedDate))
                    w.newLine()
                }
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun buildScanDiagnostic(context: Context): String {
        val allAccess = PixelLabStorage.hasAllFilesAccess(context)
        return if (allAccess) "Storage ready • Tap Refresh (↻) to rescan" else "Grant All Files Access to load projects"
    }

    suspend fun scanAllPresets(context: Context): List<SavedProjectMeta> = withContext(BitmapUtils.decodeDispatcher) {
        val out = ArrayList<SavedProjectMeta>(1280)
        val seenCanonical = HashSet<String>(2048)

        fun resolveThumbFile(dir: File): File? {
            val candidates = arrayOf("thumb", "thumb.png", "thumb.jpg", "thumb.jpeg", "thumb.webp", "preview.png", "preview.jpg")
            for (name in candidates) {
                val f = File(dir, name)
                if (f.exists() && f.isFile && f.length() > 0L) return f
            }
            return null
        }

        fun addPresetDir(dir: File, source: ProjectSource): Boolean {
            return try {
                if (isJunkOrApkName(dir.name) || dir.name.lowercase() in ignoredSystemDirs) return false
                if (!dir.exists() || !dir.isDirectory) return false
                val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }.lowercase()
                if (canonical in seenCanonical) return true
                if (File(dir, "deleted").exists()) return false

                val dataPlab = File(dir, "data.plab").takeIf { it.isFile && it.length() > 0L }
                val extJson = if (dataPlab == null) File(dir, "lumalab_ext.json").takeIf { it.isFile && it.length() > 0L } else null
                val presetPlp = if (dataPlab == null && extJson == null) File(dir, "preset.plp").takeIf { it.isFile && it.length() > 0L } else null
                val textPlp = if (dataPlab == null && extJson == null && presetPlp == null) File(dir, "text.plp").takeIf { it.isFile && it.length() > 0L } else null
                val anyPlab = if (dataPlab == null && extJson == null && presetPlp == null && textPlp == null) {
                    dir.listFiles { f -> f.isFile && (f.name.endsWith(".plab", true) || f.name.endsWith(".plp", true)) && f.length() > 0L }?.firstOrNull()
                } else null

                val marker = dataPlab ?: extJson ?: presetPlp ?: textPlp ?: anyPlab ?: return false
                if (!seenCanonical.add(canonical)) return true

                val thumbFile = resolveThumbFile(dir)
                val displayName = dir.name.trim().ifBlank { "Untitled Preset" }
                val ts = maxOf(marker.lastModified(), dir.lastModified())

                out.add(
                    SavedProjectMeta(
                        fileName = "$PRESET_DIR_PREFIX${dir.absolutePath}",
                        projectName = displayName,
                        updatedAtMs = ts,
                        canvasWidth = 1080,
                        canvasHeight = 1080,
                        layerCount = 0,
                        thumbPath = thumbFile?.absolutePath,
                        isExternalPlab = source == ProjectSource.PIXELLAB,
                        source = source,
                        sourcePath = dir.absolutePath,
                        formattedDate = formatProjectDate(ts)
                    )
                )
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun addPresetFile(file: File, source: ProjectSource) {
            try {
                if (!file.exists() || !file.isFile || file.length() == 0L) return
                val lower = file.name.lowercase()
                if (isJunkOrApkName(lower)) return
                val isPlp = lower.endsWith(".plp")
                val isLumalab = lower.endsWith(".llp") || lower.endsWith(".lb") || lower.endsWith(".lumalab") || lower.endsWith(".luma")
                val isPsd = lower.endsWith(".psd") || lower.endsWith(".psb")
                val isAi = lower.endsWith(".ai") || lower.endsWith(".eps")
                val isSvg = lower.endsWith(".svg")
                if (!isPlp && !isLumalab && !isPsd && !isAi && !isSvg) return
                val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }.lowercase()
                if (!seenCanonical.add(canonical)) return

                val resolvedSource = when {
                    isPsd -> ProjectSource.PHOTOSHOP
                    isAi -> ProjectSource.ILLUSTRATOR
                    isSvg -> ProjectSource.VECTOR
                    else -> source
                }
                val prefix = when {
                    isPlp -> PRESET_PLP_PREFIX
                    isLumalab -> PRESET_LUMALAB_PREFIX
                    else -> PRESET_DESIGN_PREFIX
                }
                val displayName = file.nameWithoutExtension.trim().ifBlank { file.name }
                val ts = file.lastModified()
                out.add(
                    SavedProjectMeta(
                        fileName = "$prefix${file.absolutePath}",
                        projectName = displayName,
                        updatedAtMs = ts,
                        canvasWidth = 1080,
                        canvasHeight = 1080,
                        layerCount = 0,
                        thumbPath = null,
                        isExternalPlab = resolvedSource == ProjectSource.PIXELLAB,
                        source = resolvedSource,
                        sourcePath = file.absolutePath,
                        formattedDate = formatProjectDate(ts)
                    )
                )
            } catch (_: Throwable) {
            }
        }

        fun scanRecursive(dir: File, source: ProjectSource, includeLumalabFiles: Boolean, depth: Int = 0) {
            if (depth > 8) return
            try {
                if (!dir.exists() || !dir.isDirectory) return
                if (isJunkOrApkName(dir.name) || dir.name.lowercase() in ignoredSystemDirs) return
                val entries = dir.listFiles() ?: return
                for (entry in entries) {
                    try {
                        if (isJunkOrApkName(entry.name)) continue
                        if (entry.isDirectory) {
                            if (entry.name.lowercase() in ignoredSystemDirs) continue
                            val registeredAsPreset = addPresetDir(entry, source)
                            if (!registeredAsPreset) {
                                scanRecursive(entry, source, includeLumalabFiles, depth + 1)
                            }
                        } else if (entry.isFile) {
                            val lower = entry.name.lowercase()
                            if (lower.endsWith(".plp") || (includeLumalabFiles && (lower.endsWith(".llp") || lower.endsWith(".lb") || lower.endsWith(".lumalab") || lower.endsWith(".luma") || lower.endsWith(".psd") || lower.endsWith(".psb") || lower.endsWith(".ai") || lower.endsWith(".eps") || lower.endsWith(".svg")))) {
                                addPresetFile(entry, source)
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }
            } catch (_: Throwable) {
            }
        }

        val visitedScanRoots = HashSet<String>(16)

        fun scanRootOnce(dir: File, source: ProjectSource, includeLumalabFiles: Boolean) {
            try {
                if (!dir.exists() || !dir.isDirectory) return
                val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }.lowercase()
                if (!visitedScanRoots.add(canonical)) return
                scanRecursive(dir, source, includeLumalabFiles)
            } catch (_: Throwable) {
            }
        }

        // 1. LumaLab roots (/storage/emulated/0/LumaLab/{presets,plp,PLP} + app-internal projects)
        val extRoot = android.os.Environment.getExternalStorageDirectory()
        val lumaCandidates = listOf(
            PixelLabStorage.LUMALAB_PRESETS_DIR,
            PixelLabStorage.LUMALAB_PLP_DIR,
            PixelLabStorage.LUMALAB_PLP_LEGACY_DIR,
            PixelLabStorage.DOWNLOADS_LUMALAB_DIR,
            File(extRoot, "LumaLab/presets"),
            File(extRoot, "LumaLab/plp"),
            File(extRoot, "LumaLab/PLP"),
            File("/storage/emulated/0/LumaLab/presets"),
            File("/storage/emulated/0/LumaLab/plp"),
            File(context.filesDir, "projects")
        )
        for (dir in lumaCandidates) {
            scanRootOnce(dir, ProjectSource.LUMALAB, includeLumalabFiles = true)
        }

        // 2. PixelLab roots (/storage/emulated/0/PixelLab/presets + root .plp/presets, strictly READ-ONLY)
        val pixelPresetsCandidates = listOf(
            File("/storage/emulated/0/PixelLab/presets"),
            File("/storage/emulated/0/pixellab/presets"),
            PixelLabStorage.PIXELLAB_PRESETS_DIR,
            File(extRoot, "PixelLab/presets"),
            File(extRoot, "pixellab/presets")
        )
        for (dir in pixelPresetsCandidates) {
            scanRootOnce(dir, ProjectSource.PIXELLAB, includeLumalabFiles = false)
        }
        val visitedPlRoots = HashSet<String>(8)
        val pixelRootCandidates = listOf(
            File("/storage/emulated/0/PixelLab"),
            File("/storage/emulated/0/pixellab"),
            PixelLabStorage.PIXELLAB_ROOT_DIR,
            File(extRoot, "PixelLab"),
            File(extRoot, "pixellab")
        )
        for (plRoot in pixelRootCandidates) {
            try {
                if (!plRoot.exists() || !plRoot.isDirectory) continue
                val canonicalRoot = runCatching { plRoot.canonicalPath }.getOrElse { plRoot.absolutePath }.lowercase()
                if (!visitedPlRoots.add(canonicalRoot)) continue
                plRoot.listFiles()?.forEach { child ->
                    try {
                        if (child.isFile && child.name.endsWith(".plp", true)) {
                            addPresetFile(child, ProjectSource.PIXELLAB)
                        } else if (child.isDirectory && !child.name.equals("presets", true) &&
                            child.name.lowercase() !in ignoredSystemDirs
                        ) {
                            addPresetDir(child, ProjectSource.PIXELLAB)
                        }
                    } catch (_: Throwable) {
                    }
                }
            } catch (_: Throwable) {
            }
        }

        // 3. Dedicated Photoshop (.psd/.psb), Illustrator (.ai/.eps), and Vector (.svg) folders
        val designDirs = listOf(
            PixelLabStorage.LUMALAB_PSD_DIR,
            PixelLabStorage.LUMALAB_AI_DIR,
            PixelLabStorage.LUMALAB_SVG_DIR,
            File(extRoot, "LumaLab/psd"),
            File(extRoot, "LumaLab/PSD"),
            File(extRoot, "LumaLab/ai"),
            File(extRoot, "LumaLab/AI"),
            File(extRoot, "LumaLab/svg"),
            File(extRoot, "LumaLab/SVG"),
            File(extRoot, "LumaLab/eps")
        )
        for (d in designDirs) {
            scanRootOnce(d, ProjectSource.LUMALAB, includeLumalabFiles = true)
        }
        val dlDir = File(extRoot, "Download")
        if (dlDir.exists() && dlDir.isDirectory) {
            runCatching {
                dlDir.listFiles()?.forEach { f ->
                    if (f.isFile) {
                        val low = f.name.lowercase()
                        if (low.endsWith(".psd") || low.endsWith(".psb") || low.endsWith(".ai") || low.endsWith(".eps") || low.endsWith(".svg")) {
                            addPresetFile(f, ProjectSource.LUMALAB)
                        }
                    }
                }
            }
        }

        for (idx in out.indices) {
            val item = out[idx]
            if (item.source == ProjectSource.LUMALAB && item.fileName.startsWith(PRESET_DIR_PREFIX)) {
                val lowName = item.projectName.lowercase()
                val dirPath = item.fileName.removePrefix(PRESET_DIR_PREFIX)
                val marker = runCatching { File(dirPath, "source_format.txt").takeIf { it.exists() }?.readText()?.trim()?.lowercase() }.getOrNull()
                val detected = when {
                    marker == "psd" || marker == "psb" || lowName.endsWith("_psd") || lowName.contains(".psd") || lowName.contains("photoshop") -> ProjectSource.PHOTOSHOP
                    marker == "ai" || marker == "eps" || lowName.endsWith("_ai") || lowName.contains(".ai") || lowName.contains("illustrator") -> ProjectSource.ILLUSTRATOR
                    marker == "svg" || lowName.endsWith("_svg") || lowName.contains(".svg") -> ProjectSource.VECTOR
                    else -> null
                }
                if (detected != null) {
                    out[idx] = item.copy(source = detected)
                }
            }
        }

        out.sortByDescending { it.updatedAtMs }
        saveCachedPresetsIndex(context, out)
        val prev = _projectsFlow.value
        val changed = prev.size != out.size || prev.indices.any { i ->
            prev[i].path != out[i].path ||
                prev[i].updatedAtMs != out[i].updatedAtMs ||
                prev[i].thumbPath != out[i].thumbPath
        }
        if (changed || prev.isEmpty()) {
            _projectsFlow.value = out
        }
        out
    }

    suspend fun loadThumbnail(
        context: Context,
        meta: SavedProjectMeta,
        highPriority: Boolean = true,
        allowFallbackRender: Boolean = true
    ): Bitmap? = withContext(thumbDecodeDispatcher) {
        coroutineContext.ensureActive()
        val cacheKey = thumbCacheKey(meta)
        if (missingThumbKeys.contains(cacheKey)) return@withContext null

        if (highPriority) activeVisibleLoads.incrementAndGet()
        try {
            val thumbDir = projectThumbDir(context)
            val diskHash = thumbDiskHash(meta.path, meta.updatedAtMs)
            val cachedDiskFile = File(thumbDir, "$diskHash.thumb")
            val missingMarkerFile = File(thumbDir, "$diskHash.none")

            if (missingMarkerFile.exists()) {
                missingThumbKeys.add(cacheKey)
                return@withContext null
            }

            if (cachedDiskFile.exists() && cachedDiskFile.length() > 0L) {
                coroutineContext.ensureActive()
                val fastBmp = decodeThumbFast(cachedDiskFile.absolutePath, 96)
                if (fastBmp != null && !fastBmp.isRecycled) {
                    projectThumbnailCache.put(cacheKey, fastBmp.asImageBitmap())
                    return@withContext fastBmp
                }
            }

            coroutineContext.ensureActive()
            val directPath = meta.thumbPath?.takeIf { File(it).exists() }
            if (directPath != null) {
                val bmp = runCatching { decodeThumbFast(directPath, 96) }.getOrNull()
                if (bmp != null && !bmp.isRecycled) {
                    saveThumbToDiskCache(cachedDiskFile, bmp)
                    projectThumbnailCache.put(cacheKey, bmp.asImageBitmap())
                    return@withContext bmp
                }
            }

            if (!allowFallbackRender || isScrollInProgress) {
                return@withContext null
            }

            if (meta.fileName.startsWith(PRESET_PLP_PREFIX)) {
                coroutineContext.ensureActive()
                val plpFile = File(meta.fileName.removePrefix(PRESET_PLP_PREFIX))
                val extracted = extractThumbFromPlp(plpFile, cachedDiskFile, missingMarkerFile)
                coroutineContext.ensureActive()
                val bmp = extracted?.let { decodeThumbFast(it.absolutePath, 96) }
                if (bmp != null && !bmp.isRecycled) {
                    projectThumbnailCache.put(cacheKey, bmp.asImageBitmap())
                    return@withContext bmp
                }
                // Fallback if .plp lacks embedded thumb (serialized via semaphore + cancellable before JSON parse)
                coroutineContext.ensureActive()
                val rendered = fallbackRenderSemaphore.withPermit {
                    if (isScrollInProgress) return@withPermit null
                    coroutineContext.ensureActive()
                    val state = runCatching { loadPreset(context, meta.fileName) }.getOrNull()
                    if (state != null) {
                        coroutineContext.ensureActive()
                        runCatching { CanvasRenderer.renderProjectThumbnail(state, 96) }.getOrNull()
                    } else null
                }?.let { downsampleTo96Rgb565(it, 96) }
                if (rendered != null && !rendered.isRecycled) {
                    saveThumbToDiskCache(cachedDiskFile, rendered)
                    projectThumbnailCache.put(cacheKey, rendered.asImageBitmap())
                    return@withContext rendered
                }
            }

            if (meta.fileName.startsWith(PRESET_LUMALAB_PREFIX) || meta.fileName.startsWith(PRESET_DIR_PREFIX)) {
                coroutineContext.ensureActive()
                val rawPath = meta.sourcePath ?: meta.path
                val rawFile = File(rawPath)
                if (rawFile.isFile && rawFile.name.endsWith(".llp", true)) {
                    val extracted = extractThumbFromPlp(rawFile, cachedDiskFile, missingMarkerFile)
                    coroutineContext.ensureActive()
                    val bmp = extracted?.let { decodeThumbFast(it.absolutePath, 96) }
                    if (bmp != null && !bmp.isRecycled) {
                        projectThumbnailCache.put(cacheKey, bmp.asImageBitmap())
                        return@withContext bmp
                    }
                }
                val sidecarThumb = rawFile.let { f ->
                    if (f.isFile) File(f.parentFile, "${f.nameWithoutExtension}.thumb.png").takeIf { it.exists() && it.length() > 0L }
                    else null
                }
                if (sidecarThumb != null) {
                    val sidecarBmp = decodeThumbFast(sidecarThumb.absolutePath, 96)
                    if (sidecarBmp != null && !sidecarBmp.isRecycled) {
                        saveThumbToDiskCache(cachedDiskFile, sidecarBmp)
                        projectThumbnailCache.put(cacheKey, sidecarBmp.asImageBitmap())
                        return@withContext sidecarBmp
                    }
                }
                coroutineContext.ensureActive()
                val rendered = fallbackRenderSemaphore.withPermit {
                    if (isScrollInProgress) return@withPermit null
                    coroutineContext.ensureActive()
                    val state = runCatching { loadPreset(context, meta.fileName) }.getOrNull()
                    if (state != null) {
                        coroutineContext.ensureActive()
                        runCatching { CanvasRenderer.renderProjectThumbnail(state, 96) }.getOrNull()
                    } else null
                }?.let { downsampleTo96Rgb565(it, 96) }
                if (rendered != null && !rendered.isRecycled) {
                    saveThumbToDiskCache(cachedDiskFile, rendered)
                    projectThumbnailCache.put(cacheKey, rendered.asImageBitmap())
                    return@withContext rendered
                }
            }

            if (meta.fileName.startsWith(PRESET_DESIGN_PREFIX)) {
                val designFile = File(meta.fileName.removePrefix(PRESET_DESIGN_PREFIX))
                if (designFile.exists() && designFile.isFile) {
                    val low = designFile.name.lowercase()
                    val generated: Bitmap? = fallbackRenderSemaphore.withPermit {
                        if (isScrollInProgress) return@withPermit null
                        coroutineContext.ensureActive()
                        when {
                            low.endsWith(".psd") || low.endsWith(".psb") -> {
                                extractPsdEmbeddedThumb(designFile, 96) ?: run {
                                    val st = loadPreset(context, meta.fileName)
                                    if (st != null) runCatching { CanvasRenderer.renderProjectThumbnail(st, 96) }.getOrNull() else null
                                }
                            }
                            low.endsWith(".ai") -> {
                                renderPdfThumb(designFile, 96) ?: run {
                                    val st = loadPreset(context, meta.fileName)
                                    if (st != null) runCatching { CanvasRenderer.renderProjectThumbnail(st, 96) }.getOrNull() else null
                                }
                            }
                            low.endsWith(".eps") -> {
                                val st = loadPreset(context, meta.fileName)
                                if (st != null) runCatching { CanvasRenderer.renderProjectThumbnail(st, 96) }.getOrNull() else null
                            }
                            low.endsWith(".svg") -> {
                                renderSvgThumb(designFile, 96) ?: run {
                                    val st = loadPreset(context, meta.fileName)
                                    if (st != null) runCatching { CanvasRenderer.renderProjectThumbnail(st, 96) }.getOrNull() else null
                                }
                            }
                            else -> null
                        }
                    }?.let { downsampleTo96Rgb565(it, 96) }
                    if (generated != null && !generated.isRecycled) {
                        saveThumbToDiskCache(cachedDiskFile, generated)
                        projectThumbnailCache.put(cacheKey, generated.asImageBitmap())
                        return@withContext generated
                    }
                }
            }

            if (!isScrollInProgress) {
                missingThumbKeys.add(cacheKey)
                runCatching { missingMarkerFile.createNewFile() }
            }
            null
        } catch (_: OutOfMemoryError) {
            projectThumbnailCache.trimToSize(projectThumbnailCache.maxSize() / 4)
            null
        } finally {
            if (highPriority) activeVisibleLoads.decrementAndGet()
        }
    }

    private fun extractPsdEmbeddedThumb(psdFile: File, maxDim: Int = 192): Bitmap? {
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(psdFile), 16384)).use { dis ->
                val sig = ByteArray(4)
                dis.readFully(sig)
                if (sig[0] != '8'.code.toByte() || sig[1] != 'B'.code.toByte() ||
                    sig[2] != 'P'.code.toByte() || sig[3] != 'S'.code.toByte()
                ) return@runCatching null

                val version = dis.readUnsignedShort()
                if (version != 1 && version != 2) return@runCatching null
                skipExact(dis, 20) // 6 reserved + 2 channels + 4 H + 4 W + 2 depth + 2 colorMode

                val colorModeLen = dis.readInt().toLong() and 0xFFFFFFFFL
                if (colorModeLen > 0L) skipExact(dis, colorModeLen)

                val resLen = dis.readInt().toLong() and 0xFFFFFFFFL
                if (resLen <= 12L || resLen > 32L * 1024L * 1024L) return@runCatching null

                var remaining = resLen
                val blockSig = ByteArray(4)
                while (remaining >= 12L) {
                    dis.readFully(blockSig)
                    remaining -= 4L
                    if (blockSig[0] != '8'.code.toByte() || blockSig[1] != 'B'.code.toByte() ||
                        blockSig[2] != 'I'.code.toByte() || blockSig[3] != 'M'.code.toByte()
                    ) break

                    val resId = dis.readUnsignedShort()
                    remaining -= 2L

                    val nameLen = dis.readUnsignedByte()
                    remaining -= 1L
                    val nameTotalPad = if (((1 + nameLen) and 1) == 1) nameLen + 1 else nameLen
                    if (nameTotalPad > 0) {
                        skipExact(dis, nameTotalPad.toLong())
                        remaining -= nameTotalPad.toLong()
                    }
                    if (remaining < 4L) break

                    val dataSize = dis.readInt().toLong() and 0xFFFFFFFFL
                    remaining -= 4L
                    val paddedSize = if ((dataSize and 1L) == 1L) dataSize + 1L else dataSize
                    if (dataSize < 0L || paddedSize > remaining) break

                    if ((resId == 1036 || resId == 1033) && dataSize > 28L && dataSize <= 8L * 1024L * 1024L) {
                        val format = dis.readInt()
                        val width = dis.readInt()
                        val height = dis.readInt()
                        skipExact(dis, 16L) // widthBytes(4) + totalSize(4) + compressedSize(4) + bpp(2) + planes(2)
                        val payloadLen = (dataSize - 28L).toInt()
                        val payload = ByteArray(payloadLen)
                        dis.readFully(payload)
                        val decoded = if (format == 1) {
                            val opts = BitmapFactory.Options().apply {
                                inPreferredConfig = Bitmap.Config.RGB_565
                                if (maxOf(width, height) > maxDim * 2) {
                                    inSampleSize = (maxOf(width, height) / maxDim).coerceAtLeast(1)
                                }
                            }
                            BitmapFactory.decodeByteArray(payload, 0, payload.size, opts)
                        } else if (format == 0 && width in 1..1024 && height in 1..1024 && payloadLen >= width * height * 3) {
                            val pixels = IntArray(width * height)
                            val isBgr = (resId == 1033)
                            var p = 0
                            for (i in pixels.indices) {
                                val c0 = payload[p++].toInt() and 0xFF
                                val c1 = payload[p++].toInt() and 0xFF
                                val c2 = payload[p++].toInt() and 0xFF
                                val r = if (isBgr) c2 else c0
                                val g = c1
                                val b = if (isBgr) c0 else c2
                                pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                            Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
                        } else null
                        if (decoded != null && !decoded.isRecycled) return@runCatching decoded
                        if (paddedSize > dataSize) skipExact(dis, 1L)
                        remaining -= paddedSize
                    } else {
                        skipExact(dis, paddedSize)
                        remaining -= paddedSize
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun skipExact(dis: DataInputStream, count: Long) {
        var left = count
        while (left > 0L) {
            val skipped = dis.skip(left)
            if (skipped <= 0L) {
                if (dis.read() == -1) break
                left -= 1L
            } else {
                left -= skipped
            }
        }
    }

    private fun renderPdfThumb(file: File, sizePx: Int = 192): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) return null
            page = renderer.openPage(0)
            val pw = page.width.coerceAtLeast(1)
            val ph = page.height.coerceAtLeast(1)
            val scale = minOf(sizePx.toFloat() / pw, sizePx.toFloat() / ph)
            val tw = (pw * scale).roundToInt().coerceIn(32, sizePx)
            val th = (ph * scale).roundToInt().coerceIn(32, sizePx)
            val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { page?.close() }
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    private fun renderSvgThumb(file: File, sizePx: Int = 192): Bitmap? {
        return runCatching {
            val svg = FileInputStream(file).use { SVG.getFromInputStream(it) } ?: return@runCatching null
            val vb = svg.documentViewBox
            val natW = (if (vb != null && vb.width() > 0f) vb.width() else svg.documentWidth).takeIf { it > 0f } ?: 256f
            val natH = (if (vb != null && vb.height() > 0f) vb.height() else svg.documentHeight).takeIf { it > 0f } ?: 256f
            if (vb == null || vb.width() <= 0f || vb.height() <= 0f) {
                svg.setDocumentViewBox(0f, 0f, natW, natH)
            }
            svg.documentWidth = natW
            svg.documentHeight = natH
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.rgb(241, 245, 249))
            val pad = sizePx * 0.08f
            val avail = sizePx - pad * 2f
            val s = minOf(avail / natW, avail / natH)
            val dw = natW * s
            val dh = natH * s
            c.save()
            c.translate((sizePx - dw) / 2f, (sizePx - dh) / 2f)
            c.scale(s, s)
            svg.renderToCanvas(c)
            c.restore()
            bmp
        }.getOrNull()
    }

    private fun saveThumbToDiskCache(targetFile: File, bmp: Bitmap) {
        if (bmp.isRecycled || targetFile.exists() && targetFile.length() > 0L) return
        runCatching {
            val toSave = if (bmp.hasAlpha()) {
                val flat = Bitmap.createBitmap(bmp.width.coerceAtLeast(1), bmp.height.coerceAtLeast(1), Bitmap.Config.RGB_565)
                val c = Canvas(flat)
                c.drawColor(Color.rgb(30, 41, 59))
                c.drawBitmap(bmp, 0f, 0f, null)
                flat
            } else bmp
            val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    toSave.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
            } finally {
                if (toSave !== bmp && !toSave.isRecycled) toSave.recycle()
            }
            if (!tmp.renameTo(targetFile)) {
                tmp.copyTo(targetFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun extractThumbFromPlp(plpFile: File, outThumb: File, missingMarker: File): File? {
        if (!plpFile.exists() || !plpFile.isFile) return null
        if (outThumb.exists() && outThumb.length() > 0L) return outThumb
        if (missingMarker.exists()) return null

        return runCatching {
            ZipFile(plpFile).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val n = entry.name.trimStart('/').lowercase()
                    if (n == "thumb" || n.endsWith("/thumb") || n == "thumb.png" || n == "thumb.jpg" ||
                        n == "preview.png" || n == "preview.jpg"
                    ) {
                        val tmp = File(outThumb.parentFile, "${outThumb.name}.tmp")
                        zf.getInputStream(entry).use { ins ->
                            tmp.outputStream().use { outs -> ins.copyTo(outs) }
                        }
                        if (tmp.exists() && tmp.length() > 0L) {
                            if (!tmp.renameTo(outThumb)) {
                                tmp.copyTo(outThumb, overwrite = true)
                                tmp.delete()
                            }
                            return@runCatching outThumb
                        } else {
                            tmp.delete()
                        }
                    }
                }
            }
            missingMarker.createNewFile()
            null
        }.getOrNull()
    }

    private val parsedPresetCache = android.util.LruCache<String, Pair<Long, ProjectState>>(6)

    private fun computePresetStamp(fileKey: String): Long {
        val rawPath = when {
            fileKey.startsWith(PRESET_DIR_PREFIX) -> fileKey.removePrefix(PRESET_DIR_PREFIX)
            fileKey.startsWith(PRESET_PLP_PREFIX) -> fileKey.removePrefix(PRESET_PLP_PREFIX)
            fileKey.startsWith(PRESET_LUMALAB_PREFIX) -> fileKey.removePrefix(PRESET_LUMALAB_PREFIX)
            else -> return -1L
        }
        val f = File(rawPath)
        if (!f.exists()) return -1L
        return if (f.isDirectory) {
            maxOf(
                f.lastModified(),
                File(f, "lumalab_ext.json").lastModified(),
                File(f, "data.plab").lastModified(),
                File(f, "preset.plp").lastModified()
            )
        } else {
            f.lastModified() xor (f.length() shl 12)
        }
    }

    suspend fun loadPreset(context: Context, fileKey: String): ProjectState? = withContext(Dispatchers.IO) {
        val stamp = computePresetStamp(fileKey)
        if (stamp > 0L) {
            parsedPresetCache.get(fileKey)?.let { (cachedStamp, cachedState) ->
                if (cachedStamp == stamp) return@withContext cachedState
            }
        }
        val loaded = loadPresetUncached(context, fileKey)
        if (loaded != null && stamp > 0L) {
            parsedPresetCache.put(fileKey, stamp to loaded)
        }
        loaded
    }

    private suspend fun loadPresetUncached(context: Context, fileKey: String): ProjectState? = withContext(Dispatchers.IO) {
        try {
            when {
                fileKey.startsWith(PRESET_DESIGN_PREFIX) -> {
                    val designFile = File(fileKey.removePrefix(PRESET_DESIGN_PREFIX))
                    if (!designFile.exists() || !designFile.isFile) return@withContext null
                    PsdAiImporter.importFromFile(context, designFile, designFile.nameWithoutExtension)
                }
                fileKey.startsWith(PRESET_DIR_PREFIX) -> {
                    val presetDir = File(fileKey.removePrefix(PRESET_DIR_PREFIX))
                    if (!presetDir.exists() || !presetDir.isDirectory) return@withContext null

                    val extFile = File(presetDir, "lumalab_ext.json").takeIf { it.exists() && it.length() > 0L }
                        ?: File(presetDir, "lumalab.json").takeIf { it.exists() && it.length() > 0L }
                    if (extFile != null) {
                        val parsedExt = runCatching {
                            val raw = extFile.readText(Charsets.UTF_8).trim().removePrefix("\uFEFF")
                            ProjectSerializer.fromJson(JSONObject(raw))
                        }.getOrNull()
                        if (parsedExt != null) {
                            val resolved = resolvePresetDirectoryPaths(context, parsedExt, presetDir)
                            return@withContext healMissingMediaFromPlabSibling(context, resolved, presetDir)
                        }
                    }

                    val plpChild = File(presetDir, "preset.plp").takeIf { it.exists() && it.isFile }
                        ?: File(presetDir, "text.plp").takeIf { it.exists() && it.isFile }
                        ?: presetDir.listFiles { f -> f.isFile && f.name.endsWith(".plp", true) }?.firstOrNull()
                    if (plpChild != null) {
                        val fastParsed = ProjectSerializer.parsePlpBytesToState(context, plpChild.readBytes(), presetDir.name, presetDir)
                        if (fastParsed != null) return@withContext fastParsed
                    }

                    val plabFile = File(presetDir, "data.plab").takeIf { it.exists() && it.isFile }
                        ?: presetDir.listFiles { f -> f.isFile && f.name.endsWith(".plab", true) }?.firstOrNull()
                        ?: return@withContext null
                    BundledAssetManager.plabPresetToProjectState(
                        context = context,
                        preset = PlabPreset(
                            id = presetDir.name,
                            name = presetDir.name,
                            thumbAssetPath = File(presetDir, "thumb").takeIf { it.exists() }?.absolutePath,
                            rawJson = plabFile.readText()
                        ),
                        presetRootDir = presetDir
                    )
                }
                fileKey.startsWith(PRESET_PLP_PREFIX) -> {
                    val plpFile = File(fileKey.removePrefix(PRESET_PLP_PREFIX))
                    if (!plpFile.exists() || !plpFile.isFile) return@withContext null
                    PsdAiImporter.importFromFile(context, plpFile, plpFile.nameWithoutExtension)
                        ?: ProjectSerializer.parsePlpBytesToState(context, plpFile.readBytes(), plpFile.nameWithoutExtension, plpFile.parentFile)
                }
                fileKey.startsWith(PRESET_LUMALAB_PREFIX) -> {
                    val lumFile = File(fileKey.removePrefix(PRESET_LUMALAB_PREFIX))
                    if (!lumFile.exists() || !lumFile.isFile) return@withContext null
                    val parsed = ProjectSerializer.parseProjectFromFile(context, lumFile) ?: return@withContext null
                    resolvePresetDirectoryPaths(context, parsed, lumFile.parentFile ?: PixelLabStorage.LUMALAB_ROOT_DIR)
                }
                else -> {
                    val parsed = ProjectSerializer.loadInternalFallback(context, fileKey) ?: return@withContext null
                    resolvePresetDirectoryPaths(context, parsed, File(context.filesDir, "projects"))
                }
            }
        } catch (t: Throwable) {
            PsdAiImporter.lastImportDiagnostic = "Failed opening preset '$fileKey': ${t.message}"
            null
        }
    }

    fun upsertSavedProjectInMemory(
        context: Context,
        fileKey: String,
        state: ProjectState,
        updatedAtMs: Long = System.currentTimeMillis()
    ) {
        runCatching {
            val cleanTitle = state.projectName.trim().ifBlank { "Untitled Project" }
            val (sourcePath, thumbFile) = when {
                fileKey.startsWith(PRESET_DIR_PREFIX) -> {
                    val dir = File(fileKey.removePrefix(PRESET_DIR_PREFIX))
                    dir.absolutePath to File(dir, "thumb").takeIf { it.exists() && it.isFile }
                }
                fileKey.startsWith(PRESET_LUMALAB_PREFIX) -> {
                    val f = File(fileKey.removePrefix(PRESET_LUMALAB_PREFIX))
                    f.absolutePath to null
                }
                fileKey.startsWith(PRESET_PLP_PREFIX) -> {
                    val f = File(fileKey.removePrefix(PRESET_PLP_PREFIX))
                    f.absolutePath to null
                }
                fileKey.startsWith(PRESET_DESIGN_PREFIX) -> {
                    val f = File(fileKey.removePrefix(PRESET_DESIGN_PREFIX))
                    f.absolutePath to null
                }
                else -> {
                    val f = ProjectSerializer.getInternalFallbackFile(context, fileKey)
                    val t = File(f.parentFile ?: File(context.filesDir, "projects"), "${f.nameWithoutExtension}.thumb.png")
                        .takeIf { it.exists() && it.isFile }
                    f.absolutePath to t
                }
            }
            if (isJunkProjectMeta(fileKey, cleanTitle, sourcePath)) return
            val meta = SavedProjectMeta(
                fileName = fileKey,
                projectName = cleanTitle,
                updatedAtMs = updatedAtMs,
                canvasWidth = state.canvasWidth,
                canvasHeight = state.canvasHeight,
                layerCount = state.layers.size,
                thumbPath = thumbFile?.absolutePath,
                isExternalPlab = false,
                source = ProjectSource.LUMALAB,
                sourcePath = sourcePath,
                formattedDate = formatProjectDate(updatedAtMs)
            )
            val cacheKey = thumbCacheKey(meta)
            missingThumbKeys.remove(cacheKey)
            if (thumbFile != null && thumbFile.exists()) {
                val bmp = BitmapFactory.decodeFile(thumbFile.absolutePath)
                if (bmp != null && !bmp.isRecycled) {
                    projectThumbnailCache.put(cacheKey, bmp.asImageBitmap())
                }
            }
            val prev = _projectsFlow.value
            val next = buildList(prev.size + 1) {
                add(meta)
                prev.forEach { item ->
                    if (item.fileName != fileKey && item.path != sourcePath) {
                        add(item)
                    }
                }
            }
            _projectsFlow.value = next
            saveCachedPresetsIndex(context, next)
        }
    }

    /**
     * Converts and saves ANY project/imported file (.psd, .psb, .plp, .ai, .svg, etc.)
     * into a PixelLab-compatible Preset folder inside /storage/emulated/0/LumaLab/presets/<name>/.
     */
    suspend fun convertAndSaveAsPreset(
        context: Context,
        state: ProjectState,
        desiredName: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val cleanName = (desiredName ?: state.projectName).trim().ifBlank { "LumaLab_Preset" }
        val safeFolder = cleanName.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().ifBlank { "LumaLab_Preset" }
        val namedState = state.copy(projectName = cleanName)

        if (!PixelLabStorage.ensureLumaLabDirs(context)) {
            return@withContext ProjectSerializer.saveInternalFallback(context, namedState, cleanName)
        }

        val presetDir = File(PixelLabStorage.LUMALAB_PRESETS_DIR, safeFolder).apply { mkdirs() }
        saveStateIntoPresetDir(context, namedState, presetDir)
        invalidateThumbForPath(presetDir.absolutePath)
        parsedPresetCache.evictAll()
        val key = "$PRESET_DIR_PREFIX${presetDir.absolutePath}"
        upsertSavedProjectInMemory(context, key, namedState, System.currentTimeMillis())
        key
    }

    suspend fun savePresetInPlace(context: Context, state: ProjectState, sourceKey: String): String? =
        withContext(Dispatchers.IO) {
            if (sourceKey.startsWith(PRESET_DIR_PREFIX)) {
                val dir = File(sourceKey.removePrefix(PRESET_DIR_PREFIX))
                if (!PixelLabStorage.isInsidePixelLab(dir)) {
                    dir.mkdirs()
                    saveStateIntoPresetDir(context, state, dir)
                    invalidateThumbForPath(dir.absolutePath)
                    parsedPresetCache.evictAll()
                    upsertSavedProjectInMemory(context, sourceKey, state, System.currentTimeMillis())
                    return@withContext sourceKey
                }
            }
            convertAndSaveAsPreset(context, state, state.projectName)
        }

    private fun isExistingMediaRef(path: String): Boolean {
        if (path.isBlank()) return false
        if (path.startsWith(BitmapUtils.ASSET_PREFIX)) return true
        val f = File(path)
        return f.exists() && f.isFile && f.length() > 0L
    }

    private fun healMissingMediaFromPlabSibling(context: Context, state: ProjectState, presetDir: File): ProjectState {
        val bgMissing = state.background is org.lumalab.app.model.CanvasBackground.Image &&
            !isExistingMediaRef((state.background as org.lumalab.app.model.CanvasBackground.Image).imagePath)
        val hasMissingImgLayer = state.layers.any { l ->
            l is org.lumalab.app.model.ImageLayer && !isExistingMediaRef(l.imagePath)
        }
        if (!bgMissing && !hasMissingImgLayer) return state
        val plabFile = File(presetDir, "data.plab").takeIf { it.exists() && it.isFile } ?: return state
        val plabState = runCatching {
            BundledAssetManager.plabPresetToProjectState(
                context = context,
                preset = PlabPreset(presetDir.name, presetDir.name, null, plabFile.readText()),
                presetRootDir = presetDir
            )
        }.getOrNull() ?: return state

        val nextBg = if (bgMissing && plabState.background is org.lumalab.app.model.CanvasBackground.Image) {
            plabState.background
        } else state.background

        val plabImages = plabState.layers.filterIsInstance<org.lumalab.app.model.ImageLayer>()
        var imgCursor = 0
        val nextLayers = state.layers.map { l ->
            if (l is org.lumalab.app.model.ImageLayer) {
                val cand = if (!isExistingMediaRef(l.imagePath)) {
                    plabImages.firstOrNull { it.name == l.name && isExistingMediaRef(it.imagePath) }
                        ?: plabImages.getOrNull(imgCursor)?.takeIf { isExistingMediaRef(it.imagePath) }
                } else null
                imgCursor++
                if (cand != null) l.copy(imagePath = cand.imagePath) else l
            } else l
        }
        return state.copy(background = nextBg, layers = nextLayers)
    }

    private fun resolvePresetDirectoryPaths(context: Context, state: ProjectState, presetDir: File): ProjectState {
        val searchDirs = listOf(presetDir, PixelLabStorage.LUMALAB_ROOT_DIR)
        return ProjectSerializer.mapProjectMediaPaths(state) { raw ->
            ProjectSerializer.resolveMediaPathMultiStrategy(context, raw, searchDirs)
        }
    }

    private fun saveStateIntoPresetDir(context: Context, state: ProjectState, presetDir: File) {
        val synced = state.withSyncedActivePage()
        val resDir = File(presetDir, "res").apply { mkdirs() }
        val assetsDir = File(presetDir, "assets").apply { mkdirs() }
        runCatching {
            val plabJson = ProjectSerializer.stateToPlabJson(synced, resDir)
            ProjectSerializer.writeTextAtomic(File(presetDir, "data.plab"), plabJson.toString())
        }
        val bundled = ProjectSerializer.bundleProjectMediaIntoDir(context, synced, assetsDir, "assets", listOf(presetDir))
        val extJson = ProjectSerializer.toJson(bundled).toString(2)
        ProjectSerializer.writeTextAtomic(File(presetDir, "lumalab_ext.json"), extJson)
        ProjectSerializer.renderProjectThumb(synced, File(presetDir, "thumb"))
        presetDir.setLastModified(System.currentTimeMillis())
    }

    suspend fun renamePreset(context: Context, fileKey: String, newTitle: String): String? = withContext(Dispatchers.IO) {
        val cleanTitle = newTitle.trim().ifBlank { return@withContext null }
        if (cleanTitle.contains(Regex("[/\\\\:*?\"<>|]"))) return@withContext null
        val safeFolder = cleanTitle.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().ifBlank { return@withContext null }

        when {
            fileKey.startsWith(PRESET_DIR_PREFIX) -> {
                val oldDir = File(fileKey.removePrefix(PRESET_DIR_PREFIX))
                if (!oldDir.exists()) return@withContext null
                if (PixelLabStorage.isInsidePixelLab(oldDir)) {
                    // Read-only PixelLab preset: clone renamed copy into LumaLab/presets/
                    val loaded = loadPreset(context, fileKey) ?: return@withContext null
                    return@withContext convertAndSaveAsPreset(context, loaded.copy(projectName = cleanTitle), cleanTitle)
                }
                val newDir = File(oldDir.parentFile ?: PixelLabStorage.LUMALAB_PRESETS_DIR, safeFolder)
                if (oldDir.absolutePath != newDir.absolutePath) {
                    if (newDir.exists() || !oldDir.renameTo(newDir)) return@withContext null
                }
                val extFile = File(newDir, "lumalab_ext.json")
                if (extFile.exists()) {
                    runCatching {
                        val j = JSONObject(extFile.readText())
                        j.put("projectName", cleanTitle)
                        extFile.writeText(j.toString(2))
                    }
                }
                invalidateThumbForPath(oldDir.absolutePath)
                invalidateThumbForPath(newDir.absolutePath)
        parsedPresetCache.evictAll()
                "$PRESET_DIR_PREFIX${newDir.absolutePath}"
            }
            fileKey.startsWith(PRESET_PLP_PREFIX) -> {
                val plpFile = File(fileKey.removePrefix(PRESET_PLP_PREFIX))
                if (!plpFile.exists()) return@withContext null
                if (PixelLabStorage.isInsidePixelLab(plpFile)) {
                    val loaded = loadPreset(context, fileKey) ?: return@withContext null
                    return@withContext convertAndSaveAsPreset(context, loaded.copy(projectName = cleanTitle), cleanTitle)
                }
                val newFile = File(plpFile.parentFile ?: PixelLabStorage.LUMALAB_PRESETS_DIR, "$safeFolder.plp")
                if (newFile.exists() || !plpFile.renameTo(newFile)) return@withContext null
                invalidateThumbForPath(plpFile.absolutePath)
                invalidateThumbForPath(newFile.absolutePath)
        parsedPresetCache.evictAll()
                "$PRESET_PLP_PREFIX${newFile.absolutePath}"
            }
            fileKey.startsWith(PRESET_LUMALAB_PREFIX) -> {
                val lumFile = File(fileKey.removePrefix(PRESET_LUMALAB_PREFIX))
                if (!lumFile.exists()) return@withContext null
                val ext = lumFile.extension.ifBlank { "llp" }
                val newFile = File(lumFile.parentFile ?: PixelLabStorage.DOWNLOADS_LUMALAB_DIR, "$safeFolder.$ext")
                if (newFile.exists() || !lumFile.renameTo(newFile)) return@withContext null
                invalidateThumbForPath(lumFile.absolutePath)
                invalidateThumbForPath(newFile.absolutePath)
                parsedPresetCache.evictAll()
                "$PRESET_LUMALAB_PREFIX${newFile.absolutePath}"
            }
            else -> null
        }
    }

    suspend fun deletePreset(fileKey: String): Boolean = withContext(Dispatchers.IO) {
        when {
            fileKey.startsWith(PRESET_DIR_PREFIX) -> {
                val dir = File(fileKey.removePrefix(PRESET_DIR_PREFIX))
                if (PixelLabStorage.isInsidePixelLab(dir)) return@withContext false
                val ok = dir.exists() && dir.deleteRecursively()
                if (ok) invalidateThumbForPath(dir.absolutePath)
        parsedPresetCache.evictAll()
                ok
            }
            fileKey.startsWith(PRESET_PLP_PREFIX) -> {
                val f = File(fileKey.removePrefix(PRESET_PLP_PREFIX))
                if (PixelLabStorage.isInsidePixelLab(f)) return@withContext false
                val ok = f.exists() && f.delete()
                if (ok) invalidateThumbForPath(f.absolutePath)
        parsedPresetCache.evictAll()
                ok
            }
            fileKey.startsWith(PRESET_LUMALAB_PREFIX) -> {
                val f = File(fileKey.removePrefix(PRESET_LUMALAB_PREFIX))
                val ok = f.exists() && f.delete()
                if (ok) invalidateThumbForPath(f.absolutePath)
        parsedPresetCache.evictAll()
                ok
            }
            else -> false
        }
    }

    suspend fun deletePresets(fileKeys: Collection<String>): Int = withContext(Dispatchers.IO) {
        var count = 0
        for (k in fileKeys) {
            if (deletePreset(k)) count++
        }
        count
    }

    fun resolveSourceFile(context: Context, fileKey: String): File? = when {
        fileKey.startsWith(PRESET_DIR_PREFIX) -> File(fileKey.removePrefix(PRESET_DIR_PREFIX))
        fileKey.startsWith(PRESET_PLP_PREFIX) -> File(fileKey.removePrefix(PRESET_PLP_PREFIX))
        fileKey.startsWith(PRESET_LUMALAB_PREFIX) -> File(fileKey.removePrefix(PRESET_LUMALAB_PREFIX))
        else -> ProjectSerializer.getInternalFallbackFile(context, fileKey)
    }
}
