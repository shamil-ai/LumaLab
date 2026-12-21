package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.lumalab.app.model.ProjectSource
import org.lumalab.app.model.ProjectState
import org.lumalab.app.model.SavedProjectMeta
import java.io.BufferedReader
import java.io.BufferedWriter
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
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext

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
    private const val THUMB_CACHE_DIR = "project_thumbs"

    private val thumbLru by lazy {
        object : LruCache<String, Bitmap>(BitmapUtils.projectThumbCacheSizeKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val thumbDecodeDispatcher = Dispatchers.IO.limitedParallelism(3)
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
            thumbLru.evictAll()
            parsedPresetCache.evictAll()
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            thumbLru.trimToSize(thumbLru.maxSize() / 3)
            parsedPresetCache.trimToSize(2)
        }
    }

    fun getCachedThumbnailSync(meta: SavedProjectMeta): Bitmap? {
        val cacheKey = thumbCacheKey(meta)
        return thumbLru.get(cacheKey)?.takeIf { !it.isRecycled }
    }

    private fun decodeThumbFast(path: String, maxDim: Int = 220): Bitmap? {
        return runCatching {
            val f = File(path)
            if (!f.exists() || !f.isFile) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (w > maxDim * 2 || h > maxDim * 2) {
                w /= 2; h /= 2; sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
                inMutable = false
            }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()
    }
    private val ignoredSystemDirs = setOf(".cache", ".thumbnails", ".nomedia", ".tmp", "res", "autosave", "textstyles", "fonts", "exports")

    private fun sanitizeField(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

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
                            if (fileName.isNotBlank()) {
                                val src = ProjectSource.entries.firstOrNull { it.name == parts[4] } ?: ProjectSource.LUMALAB
                                val ts = parts[2].toLongOrNull() ?: 0L
                                val preformatted = if (parts.size >= 8 && parts[7].isNotBlank()) parts[7] else formatProjectDate(ts)
                                out.add(
                                    SavedProjectMeta(
                                        fileName = fileName,
                                        projectName = parts[1],
                                        updatedAtMs = ts,
                                        canvasWidth = 1080,
                                        canvasHeight = 1080,
                                        layerCount = 0,
                                        thumbPath = parts[3].ifBlank { null },
                                        isExternalPlab = src == ProjectSource.PIXELLAB,
                                        source = src,
                                        sourcePath = parts[5].ifBlank { null },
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
                if (dir.name.lowercase() in ignoredSystemDirs) return false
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
                val isPlp = lower.endsWith(".plp")
                val isLumalab = lower.endsWith(".lb") || lower.endsWith(".lumalab")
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
                if (dir.name.lowercase() in ignoredSystemDirs) return
                val entries = dir.listFiles() ?: return
                for (entry in entries) {
                    try {
                        if (entry.isDirectory) {
                            if (entry.name.lowercase() in ignoredSystemDirs) continue
                            val registeredAsPreset = addPresetDir(entry, source)
                            if (!registeredAsPreset) {
                                scanRecursive(entry, source, includeLumalabFiles, depth + 1)
                            }
                        } else if (entry.isFile) {
                            val lower = entry.name.lowercase()
                            if (lower.endsWith(".plp") || (includeLumalabFiles && (lower.endsWith(".lb") || lower.endsWith(".lumalab") || lower.endsWith(".psd") || lower.endsWith(".psb") || lower.endsWith(".ai") || lower.endsWith(".eps") || lower.endsWith(".svg")))) {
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
        out
    }

    suspend fun loadThumbnail(context: Context, meta: SavedProjectMeta): Bitmap? = withContext(thumbDecodeDispatcher) {
        coroutineContext.ensureActive()
        val cacheKey = thumbCacheKey(meta)
        thumbLru.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        if (missingThumbKeys.contains(cacheKey)) return@withContext null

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
            val fastBmp = decodeThumbFast(cachedDiskFile.absolutePath, 200)
            if (fastBmp != null && !fastBmp.isRecycled) {
                thumbLru.put(cacheKey, fastBmp)
                return@withContext fastBmp
            }
        }

        coroutineContext.ensureActive()
        val decoded = runCatching {
            val directPath = meta.thumbPath?.takeIf { File(it).exists() }
            if (directPath != null) {
                decodeThumbFast(directPath, 200)?.also { bmp ->
                    saveThumbToDiskCache(cachedDiskFile, bmp)
                }
            } else if (meta.fileName.startsWith(PRESET_PLP_PREFIX)) {
                val plpFile = File(meta.fileName.removePrefix(PRESET_PLP_PREFIX))
                extractThumbFromPlp(plpFile, cachedDiskFile, missingMarkerFile)?.let { extracted ->
                    decodeThumbFast(extracted.absolutePath, 200)
                }
            } else {
                null
            }
        }.getOrNull()

        if (decoded != null && !decoded.isRecycled) {
            thumbLru.put(cacheKey, decoded)
            return@withContext decoded
        }

        if (meta.fileName.startsWith(PRESET_LUMALAB_PREFIX)) {
            coroutineContext.ensureActive()
            val state = loadPreset(context, meta.fileName) ?: run {
                missingThumbKeys.add(cacheKey)
                return@withContext null
            }
            coroutineContext.ensureActive()
            val rendered = runCatching { CanvasRenderer.renderProjectThumbnail(state, 180) }.getOrNull()
            if (rendered != null && !rendered.isRecycled) {
                saveThumbToDiskCache(cachedDiskFile, rendered)
                thumbLru.put(cacheKey, rendered)
                return@withContext rendered
            }
        }

        missingThumbKeys.add(cacheKey)
        null
    }

    private fun saveThumbToDiskCache(targetFile: File, bmp: Bitmap) {
        if (bmp.isRecycled || targetFile.exists() && targetFile.length() > 0L) return
        runCatching {
            val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
            FileOutputStream(tmp).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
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
                    if (n == "thumb" || n.endsWith("/thumb") || n == "thumb.png" || n == "thumb.jpg") {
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

                    val extFile = File(presetDir, "lumalab_ext.json")
                    if (extFile.exists() && extFile.length() > 0L) {
                        val parsedExt = runCatching { ProjectSerializer.fromJson(JSONObject(extFile.readText())) }.getOrNull()
                        if (parsedExt != null) return@withContext parsedExt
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
                    ProjectSerializer.fromJson(JSONObject(lumFile.readText()))
                }
                else -> ProjectSerializer.loadInternalFallback(context, fileKey)
            }
        } catch (t: Throwable) {
            PsdAiImporter.lastImportDiagnostic = "Failed opening preset '$fileKey': ${t.message}"
            null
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
        saveStateIntoPresetDir(namedState, presetDir)
        thumbLru.evictAll()
        parsedPresetCache.evictAll()
        "$PRESET_DIR_PREFIX${presetDir.absolutePath}"
    }

    suspend fun savePresetInPlace(context: Context, state: ProjectState, sourceKey: String): String? =
        withContext(Dispatchers.IO) {
            if (sourceKey.startsWith(PRESET_DIR_PREFIX)) {
                val dir = File(sourceKey.removePrefix(PRESET_DIR_PREFIX))
                if (!PixelLabStorage.isInsidePixelLab(dir)) {
                    dir.mkdirs()
                    saveStateIntoPresetDir(state, dir)
                    thumbLru.evictAll()
        parsedPresetCache.evictAll()
                    return@withContext sourceKey
                }
            }
            convertAndSaveAsPreset(context, state, state.projectName)
        }

    private fun saveStateIntoPresetDir(state: ProjectState, presetDir: File) {
        val resDir = File(presetDir, "res").apply { mkdirs() }
        runCatching {
            val plabJson = ProjectSerializer.stateToPlabJson(state, resDir)
            ProjectSerializer.writeTextAtomic(File(presetDir, "data.plab"), plabJson.toString())
        }
        val extJson = ProjectSerializer.toJson(state).toString(2)
        ProjectSerializer.writeTextAtomic(File(presetDir, "lumalab_ext.json"), extJson)
        ProjectSerializer.renderProjectThumb(state, File(presetDir, "thumb"))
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
                thumbLru.evictAll()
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
                thumbLru.evictAll()
        parsedPresetCache.evictAll()
                "$PRESET_PLP_PREFIX${newFile.absolutePath}"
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
                if (ok) thumbLru.evictAll()
        parsedPresetCache.evictAll()
                ok
            }
            fileKey.startsWith(PRESET_PLP_PREFIX) -> {
                val f = File(fileKey.removePrefix(PRESET_PLP_PREFIX))
                if (PixelLabStorage.isInsidePixelLab(f)) return@withContext false
                val ok = f.exists() && f.delete()
                if (ok) thumbLru.evictAll()
        parsedPresetCache.evictAll()
                ok
            }
            fileKey.startsWith(PRESET_LUMALAB_PREFIX) -> {
                val f = File(fileKey.removePrefix(PRESET_LUMALAB_PREFIX))
                val ok = f.exists() && f.delete()
                if (ok) thumbLru.evictAll()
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
