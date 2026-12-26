package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.model.*
import java.io.File
import kotlin.math.roundToInt

object ProjectSerializer {
    private const val PROJECTS_DIR = "projects"
    private const val EXT = ".lb"

    internal fun writeTextAtomic(target: File, text: String) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }

    internal fun saveInternalFallback(context: Context, state: ProjectState, rawName: String): String {
        val synced = state.withSyncedActivePage()
        val dir = File(context.filesDir, PROJECTS_DIR).apply { mkdirs() }
        val baseName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "LumaLab_Project" }
        val fileName = if (baseName.endsWith(EXT)) baseName else "$baseName$EXT"
        val outFile = File(dir, fileName)
        val assetsSubDir = File(File(context.filesDir, "project_assets"), synced.projectId.ifBlank { baseName }).apply { mkdirs() }
        val bundled = bundleProjectMediaIntoDir(context, synced, assetsSubDir, "project_assets/${assetsSubDir.name}")
        writeTextAtomic(outFile, toJson(bundled).toString(2))
        renderProjectThumb(synced, File(dir, "${outFile.nameWithoutExtension}.thumb.png"))
        MyProjectsRepository.upsertSavedProjectInMemory(context, fileName, synced, System.currentTimeMillis())
        return fileName
    }

    internal fun decodeLegacyBitmapStringToFile(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val isDataUri = trimmed.startsWith("data:image", ignoreCase = true) && trimmed.contains("base64,")
        val pureB64 = if (isDataUri) trimmed.substringAfter("base64,").trim() else trimmed
        val looksLikeBase64 = isDataUri || (pureB64.length > 220 && !pureB64.contains('/') && !pureB64.contains('\\'))
        if (!looksLikeBase64) return null
        return runCatching {
            val ctx = org.lumalab.app.LumaLabApplication.instance
            val bytes = android.util.Base64.decode(pureB64, android.util.Base64.DEFAULT)
            if (bytes.size < 32) return null
            val md = java.security.MessageDigest.getInstance("MD5").digest(bytes)
            val hash = md.joinToString("") { "%02x".format(it) }.take(16)
            val outDir = File(ctx.filesDir, "images").apply { mkdirs() }
            val ext = PixelLabStorage.detectResourceExtension(bytes).ifBlank { "png" }
            val outFile = File(outDir, "legacy_$hash.$ext")
            if (!outFile.exists() || outFile.length() == 0L) {
                outFile.writeBytes(bytes)
            }
            outFile.absolutePath
        }.getOrNull()
    }

    internal fun resolveMediaPathMultiStrategy(
        context: Context,
        rawPath: String,
        extraSearchDirs: List<File> = emptyList()
    ): String {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith(BitmapUtils.ASSET_PREFIX)) return trimmed
        decodeLegacyBitmapStringToFile(trimmed)?.let { return it }

        val withoutFileScheme = if (trimmed.startsWith("file://", ignoreCase = true)) {
            runCatching { Uri.parse(trimmed).path }.getOrNull() ?: trimmed.removePrefix("file://")
        } else trimmed

        // Direct path check (plus /sdcard/ remap)
        val sdMapped = when {
            withoutFileScheme.startsWith("/sdcard/") -> "/storage/emulated/0/" + withoutFileScheme.removePrefix("/sdcard/")
            withoutFileScheme.startsWith("sdcard/") -> "/storage/emulated/0/" + withoutFileScheme.removePrefix("sdcard/")
            else -> withoutFileScheme
        }
        for (cand in listOf(withoutFileScheme, sdMapped)) {
            val f = File(cand)
            if (f.exists() && f.isFile && f.length() > 0L) return f.absolutePath
        }

        val cleanNoQuery = withoutFileScheme.substringBefore('?').substringBefore('#')
        val baseName = cleanNoQuery.substringAfterLast('/').substringAfterLast('\\')
            .takeIf { it.isNotBlank() && !it.equals("null", true) }
            .orEmpty()
        val plabId = plabResId(cleanNoQuery)
        val plabIdRaw = plabResId(trimmed)

        // Check project/preset-local folders first (relative path, assets/, res/, and plabResId)
        for (dir in extraSearchDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val relCand = File(dir, cleanNoQuery.removePrefix("./").trimStart('/'))
            if (relCand.exists() && relCand.isFile && relCand.length() > 0L) return relCand.absolutePath

            val subDirs = listOf(dir, File(dir, "assets"), File(dir, "res"))
            for (sub in subDirs) {
                if (!sub.exists() || !sub.isDirectory) continue
                if (baseName.isNotEmpty()) {
                    val byBase = File(sub, baseName)
                    if (byBase.exists() && byBase.isFile && byBase.length() > 0L) return byBase.absolutePath
                }
                for (id in listOf(plabId, plabIdRaw)) {
                    val byPlab = File(sub, id)
                    if (byPlab.exists() && byPlab.isFile && byPlab.length() > 0L) return byPlab.absolutePath
                }
            }
        }

        PixelLabStorage.resolvePixelLabResourceFile(cleanNoQuery, extraSearchDirs.firstOrNull())?.let {
            if (it.exists() && it.isFile && it.length() > 0L) return it.absolutePath
        }

        // If content:// URI, try reading via ContentResolver and persisting into filesDir/images/
        if (trimmed.startsWith("content://", ignoreCase = true)) {
            val recovered = runCatching {
                val uri = Uri.parse(trimmed)
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null && bytes.size > 32) {
                    val md = java.security.MessageDigest.getInstance("MD5").digest(bytes)
                    val hash = md.joinToString("") { "%02x".format(it) }.take(16)
                    val ext = PixelLabStorage.detectResourceExtension(bytes).ifBlank { "png" }
                    val outDir = File(context.filesDir, "images").apply { mkdirs() }
                    val outFile = File(outDir, "recovered_$hash.$ext")
                    if (!outFile.exists() || outFile.length() == 0L) outFile.writeBytes(bytes)
                    outFile.absolutePath
                } else null
            }.getOrNull()
            if (recovered != null) return recovered
        }

        // Search app persistent directories + cacheDir by relative path and basename
        val appDirs = listOf(
            File(context.filesDir, "projects"),
            File(context.filesDir, "project_assets"),
            File(context.filesDir, "images"),
            File(context.filesDir, "stickers"),
            File(context.filesDir, "custom_stickers"),
            File(context.filesDir, "ai_upscale"),
            context.cacheDir
        )
        val relFile = File(context.filesDir, cleanNoQuery.trimStart('/'))
        if (relFile.exists() && relFile.isFile && relFile.length() > 0L) return relFile.absolutePath

        if (baseName.isNotEmpty() && !baseName.equals("empty", true)) {
            val decodedUriTail = runCatching { Uri.decode(baseName).substringAfterLast('/') }.getOrDefault(baseName)
            val namesToTry = listOf(baseName, decodedUriTail).distinct()
            for (d in appDirs) {
                if (!d.exists() || !d.isDirectory) continue
                for (n in namesToTry) {
                    val directCand = File(d, n)
                    if (directCand.exists() && directCand.isFile && directCand.length() > 0L) return directCand.absolutePath
                }
                if (d.name == "project_assets") {
                    d.listFiles()?.forEach { sub ->
                        if (sub.isDirectory) {
                            for (n in namesToTry) {
                                val subCand = File(sub, n)
                                if (subCand.exists() && subCand.isFile && subCand.length() > 0L) return subCand.absolutePath
                            }
                        }
                    }
                }
            }
        }
        return trimmed
    }

    internal fun normalizeLegacyMediaPath(raw: String, baseDir: File? = null): String {
        val ctx = runCatching { org.lumalab.app.LumaLabApplication.instance }.getOrNull()
        return if (ctx != null) {
            resolveMediaPathMultiStrategy(ctx, raw, listOfNotNull(baseDir))
        } else {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith(BitmapUtils.ASSET_PREFIX)) return trimmed
            decodeLegacyBitmapStringToFile(trimmed)?.let { return it }
            val f = File(trimmed)
            if (f.exists() && f.isFile) return f.absolutePath
            if (baseDir != null) {
                val rel = File(baseDir, trimmed)
                if (rel.exists() && rel.isFile) return rel.absolutePath
            }
            PixelLabStorage.resolvePixelLabResourceFile(trimmed, baseDir)?.absolutePath ?: trimmed
        }
    }

    internal fun mapProjectMediaPaths(
        state: ProjectState,
        mapper: (String) -> String
    ): ProjectState {
        fun mapOpt(path: String?): String? =
            if (path.isNullOrBlank()) path else mapper(path)

        fun mapBg(bg: CanvasBackground): CanvasBackground =
            if (bg is CanvasBackground.Image && bg.imagePath.isNotBlank()) {
                val next = mapper(bg.imagePath)
                if (next != bg.imagePath) CanvasBackground.Image(next) else bg
            } else bg

        fun mapLayers(layers: List<CanvasLayer>): List<CanvasLayer> = layers.map { l ->
            when (l) {
                is ImageLayer -> l.copy(
                    imagePath = if (l.imagePath.isNotBlank()) mapper(l.imagePath) else l.imagePath,
                    texturePath = mapOpt(l.texturePath),
                    rasterMask = l.rasterMask.copy(maskPath = mapOpt(l.rasterMask.maskPath)),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
                is TextLayer -> l.copy(
                    texturePath = mapOpt(l.texturePath),
                    rasterMask = l.rasterMask.copy(maskPath = mapOpt(l.rasterMask.maskPath)),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
                is ShapeLayer -> l.copy(
                    texturePath = mapOpt(l.texturePath),
                    rasterMask = l.rasterMask.copy(maskPath = mapOpt(l.rasterMask.maskPath)),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
                is DrawingLayer -> l.copy(
                    texturePath = mapOpt(l.texturePath),
                    rasterMask = l.rasterMask.copy(maskPath = mapOpt(l.rasterMask.maskPath)),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
                is BezierLayer -> l.copy(
                    texturePath = mapOpt(l.texturePath),
                    rasterMask = l.rasterMask.copy(maskPath = mapOpt(l.rasterMask.maskPath)),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
                is ArrowLayer -> l.copy(
                    texturePath = mapOpt(l.texturePath),
                    rasterMask = l.rasterMask.copy(maskPath = mapOpt(l.rasterMask.maskPath)),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
                is VectorLayer -> l.copy(
                    texturePath = mapOpt(l.texturePath),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
                is GroupLayer -> l.copy(
                    texturePath = mapOpt(l.texturePath),
                    psFilter = l.psFilter.copy(brushMaskPath = mapOpt(l.psFilter.brushMaskPath))
                )
            }
        }

        fun mapEffects(e: GlobalEffects): GlobalEffects =
            e.copy(filterBrushMaskPath = mapOpt(e.filterBrushMaskPath))

        val synced = state.withSyncedActivePage()
        return synced.copy(
            background = mapBg(synced.background),
            layers = mapLayers(synced.layers),
            globalEffects = mapEffects(synced.globalEffects),
            pages = synced.pages.map { p ->
                p.copy(
                    background = mapBg(p.background),
                    layers = mapLayers(p.layers),
                    globalEffects = mapEffects(p.globalEffects)
                )
            }
        )
    }

    internal fun bundleProjectMediaIntoDir(
        context: Context,
        state: ProjectState,
        assetsDir: File,
        relativePrefix: String = "assets",
        extraSearchDirs: List<File> = emptyList()
    ): ProjectState {
        assetsDir.mkdirs()
        val copiedMap = HashMap<String, String>()
        val cleanPrefix = relativePrefix.trimEnd('/')

        fun bundleSingle(rawPath: String): String {
            val trimmed = rawPath.trim()
            if (trimmed.isEmpty() || trimmed.startsWith(BitmapUtils.ASSET_PREFIX)) return rawPath
            copiedMap[trimmed]?.let { return it }

            val resolved = resolveMediaPathMultiStrategy(context, trimmed, extraSearchDirs)
            val srcFile = File(resolved)
            val bytes: ByteArray? = when {
                srcFile.exists() && srcFile.isFile && srcFile.length() > 0L -> null
                resolved.startsWith("content://", ignoreCase = true) -> runCatching {
                    context.contentResolver.openInputStream(Uri.parse(resolved))?.use { it.readBytes() }
                }.getOrNull()
                else -> null
            }
            if (!srcFile.exists() && (bytes == null || bytes.isEmpty())) {
                return trimmed
            }

            // If file is already inside assetsDir, keep its relative name
            val assetsCanon = runCatching { assetsDir.canonicalPath }.getOrElse { assetsDir.absolutePath }
            val srcCanon = if (srcFile.exists()) runCatching { srcFile.canonicalPath }.getOrElse { srcFile.absolutePath } else ""
            if (srcCanon.startsWith("$assetsCanon/")) {
                val rel = "$cleanPrefix/${srcFile.name}"
                copiedMap[trimmed] = rel
                return rel
            }

            val destName = run {
                val rawBase = srcFile.name.ifBlank { "media.png" }
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                val hashSeed = if (srcFile.exists()) "${srcFile.name}_${srcFile.length()}" else trimmed
                val md = java.security.MessageDigest.getInstance("MD5").digest(hashSeed.toByteArray(Charsets.UTF_8))
                val h8 = md.joinToString("") { "%02x".format(it) }.take(8)
                val ext = if (rawBase.contains('.')) "" else {
                    val sniff = bytes ?: runCatching { srcFile.inputStream().use { ins -> ByteArray(16).also { ins.read(it) } } }.getOrNull()
                    val det = sniff?.let { PixelLabStorage.detectResourceExtension(it) }.orEmpty()
                    if (det.isNotBlank()) ".$det" else ".png"
                }
                if (rawBase.startsWith("${h8}_")) "$rawBase$ext" else "${h8}_$rawBase$ext"
            }
            val destFile = File(assetsDir, destName)
            if (!destFile.exists() || destFile.length() == 0L) {
                runCatching {
                    if (srcFile.exists()) srcFile.copyTo(destFile, overwrite = true)
                    else if (bytes != null) destFile.writeBytes(bytes)
                }
            }
            return if (destFile.exists() && destFile.length() > 0L) {
                "$cleanPrefix/$destName".also { copiedMap[trimmed] = it }
            } else trimmed
        }

        return mapProjectMediaPaths(state, ::bundleSingle)
    }

    private fun coerceLegacyOpaqueBgColor(rawColor: Int): Int = when {
        rawColor == 0 -> 0xFFFFFFFF.toInt()
        (rawColor ushr 24) == 0 -> rawColor or 0xFF000000.toInt()
        else -> rawColor
    }

    internal fun loadInternalFallback(context: Context, fileName: String): ProjectState? {
        val file = getInternalFallbackFile(context, fileName)
        if (!file.exists()) return null
        val text = runCatching { file.readText().trim().removePrefix("\uFEFF") }.getOrNull() ?: return null
        return runCatching { fromJson(JSONObject(text)) }.getOrNull()
    }

    internal fun getInternalFallbackFile(context: Context, fileName: String): File =
        File(File(context.filesDir, PROJECTS_DIR), fileName)

    suspend fun saveProjectInPlace(context: Context, state: ProjectState, sourceKey: String): Boolean =
        MyProjectsRepository.savePresetInPlace(context, state.withSyncedActivePage(), sourceKey) != null

    suspend fun saveProject(context: Context, state: ProjectState, customFileName: String? = null): String? =
        MyProjectsRepository.convertAndSaveAsPreset(context, state.withSyncedActivePage(), customFileName)

    private const val MAX_AUTOSAVE_ENTRIES = 10

    suspend fun saveAutosave(context: Context, state: ProjectState) {
        withContext(Dispatchers.IO) {
            runCatching {
                val synced = state.withSyncedActivePage()
                val jsonText = toJson(synced).toString()
                writeTextAtomic(File(context.filesDir, "autosave.lb"), jsonText)
                if (PixelLabStorage.ensureLumaLabDirs(context)) {
                    val stamp = System.currentTimeMillis().toString()
                    val autoDir = File(PixelLabStorage.LUMALAB_AUTOSAVE_DIR, stamp).apply { mkdirs() }
                    val resDir = File(autoDir, "res").apply { mkdirs() }
                    val assetsDir = File(autoDir, "assets").apply { mkdirs() }
                    val bundled = bundleProjectMediaIntoDir(context, synced, assetsDir, "assets")
                    writeTextAtomic(File(autoDir, "data.plab"), stateToPlabJson(synced, resDir).toString())
                    writeTextAtomic(File(autoDir, "lumalab_ext.json"), toJson(bundled).toString())
                    File(autoDir, "valid").writeText("")

                    // Prune old autosave entries so only the latest 10 remain
                    val allAutoDirs = PixelLabStorage.LUMALAB_AUTOSAVE_DIR.listFiles()
                        ?.filter { it.isDirectory && !it.name.startsWith(".") }
                        ?.sortedByDescending { it.lastModified() }
                        .orEmpty()
                    if (allAutoDirs.size > MAX_AUTOSAVE_ENTRIES) {
                        allAutoDirs.drop(MAX_AUTOSAVE_ENTRIES).forEach { oldDir ->
                            runCatching { oldDir.deleteRecursively() }
                        }
                    }
                }
            }
        }
    }

    suspend fun loadAutosave(context: Context): ProjectState? = withContext(Dispatchers.IO) {
        runCatching {
            val internalFile = File(context.filesDir, "autosave.lb").takeIf { it.exists() } ?: File(context.filesDir, "autosave.lumalab")
            var latestExt: Pair<Long, File>? = null
            if (PixelLabStorage.hasAllFilesAccess(context) && PixelLabStorage.AUTOSAVE_DIR.exists()) {
                PixelLabStorage.AUTOSAVE_DIR.listFiles()?.forEach { dir ->
                    if (!dir.isDirectory) return@forEach
                    val validFile = File(dir, "valid")
                    val extFile = File(dir, "lumalab_ext.json")
                    val plabFile = File(dir, "data.plab")
                    if (validFile.exists() && (extFile.exists() || plabFile.exists())) {
                        val ts = maxOf(dir.lastModified(), extFile.lastModified(), plabFile.lastModified())
                        if (latestExt == null || ts > (latestExt?.first ?: Long.MIN_VALUE)) {
                            latestExt = ts to dir
                        }
                    }
                }
            }
            val internalTs = if (internalFile.exists()) internalFile.lastModified() else -1L
            val extEntry = latestExt
            if (extEntry != null && extEntry.first > internalTs) {
                val extJson = File(extEntry.second, "lumalab_ext.json")
                if (extJson.exists()) {
                    val parsed = fromJson(JSONObject(extJson.readText()))
                    return@runCatching mapProjectMediaPaths(parsed) { p ->
                        resolveMediaPathMultiStrategy(context, p, listOf(extEntry.second))
                    }
                }
                val plab = File(extEntry.second, "data.plab")
                if (plab.exists()) {
                    return@runCatching BundledAssetManager.plabPresetToProjectState(
                        context,
                        PlabPreset("autosave", "Recovered Autosave", null, plab.readText()),
                        extEntry.second
                    )
                }
            }
            if (!internalFile.exists()) null else {
                val parsed = fromJson(JSONObject(internalFile.readText()))
                mapProjectMediaPaths(parsed) { p -> resolveMediaPathMultiStrategy(context, p) }
            }
        }.getOrNull()
    }

    suspend fun loadProject(context: Context, fileName: String): ProjectState? =
        MyProjectsRepository.loadPreset(context, fileName)

    private fun queryUriDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    suspend fun deleteProject(context: Context, fileName: String): Boolean =
        MyProjectsRepository.deletePreset(fileName)

    fun getProjectFile(context: Context, fileName: String): File =
        MyProjectsRepository.resolveSourceFile(context, fileName)
            ?: getInternalFallbackFile(context, fileName)

    suspend fun renameProject(context: Context, oldFileName: String, newTitle: String): String? =
        MyProjectsRepository.renamePreset(context, oldFileName, newTitle)

    fun writePlpZipFromState(state: ProjectState, outZip: File, context: Context): Boolean {
        val synced = state.withSyncedActivePage()
        val uid = java.util.UUID.randomUUID().toString()
        val tmpRootDir = File(context.cacheDir, "plp_stage_$uid").apply { mkdirs() }
        val tmpResDir = File(tmpRootDir, "res").apply { mkdirs() }
        val tmpAssetsDir = File(tmpRootDir, "assets").apply { mkdirs() }
        val thumbTmp = File(context.cacheDir, "plp_thumb_$uid.jpg")
        return try {
            outZip.parentFile?.mkdirs()
            val plabJson = stateToPlabJson(synced, tmpResDir)
            val bundledState = bundleProjectMediaIntoDir(context, synced, tmpAssetsDir, "assets")
            renderProjectThumb(synced, thumbTmp)

            java.util.zip.ZipOutputStream(outZip.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("data.plab"))
                zos.write(plabJson.toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                if (thumbTmp.exists()) {
                    zos.putNextEntry(java.util.zip.ZipEntry("thumb"))
                    thumbTmp.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                zos.putNextEntry(java.util.zip.ZipEntry("lumalab.json"))
                zos.write(toJson(bundledState).toString(2).toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                tmpResDir.listFiles()?.forEach { rf ->
                    if (rf.isFile) {
                        zos.putNextEntry(java.util.zip.ZipEntry("res/${rf.name}"))
                        rf.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                tmpAssetsDir.listFiles()?.forEach { af ->
                    if (af.isFile) {
                        zos.putNextEntry(java.util.zip.ZipEntry("assets/${af.name}"))
                        af.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
            true
        } catch (_: Throwable) {
            outZip.delete()
            false
        } finally {
            tmpRootDir.deleteRecursively()
            thumbTmp.delete()
        }
    }

    fun writePstZipFromState(state: ProjectState, outZip: File, context: Context): Boolean {
        val tmpResDir = File(context.cacheDir, "pst_res_${System.currentTimeMillis()}").apply { mkdirs() }
        val thumbTmp = File(context.cacheDir, "pst_thumb_${System.currentTimeMillis()}.jpg")
        return try {
            val targetText = (state.selectedLayer as? TextLayer)
                ?: state.layers.filterIsInstance<TextLayer>().firstOrNull()
                ?: TextLayer(text = state.projectName.ifBlank { "Sample Text" }, fontSize = 96f)
            val pstJson = textLayerToPlabObject(targetText, state.canvasWidth, state.canvasHeight, tmpResDir)
            renderProjectThumb(state, thumbTmp)

            java.util.zip.ZipOutputStream(outZip.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("data.plab"))
                zos.write(pstJson.toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                if (thumbTmp.exists()) {
                    zos.putNextEntry(java.util.zip.ZipEntry("thumb"))
                    thumbTmp.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                tmpResDir.listFiles()?.forEach { rf ->
                    if (rf.isFile) {
                        zos.putNextEntry(java.util.zip.ZipEntry("res/${rf.name}"))
                        rf.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
            true
        } catch (_: Throwable) {
            outZip.delete()
            false
        } finally {
            tmpResDir.deleteRecursively()
            thumbTmp.delete()
        }
    }

    suspend fun exportProjectAsPlpZip(context: Context, fileName: String): File? = withContext(Dispatchers.IO) {
        val state = loadProject(context, fileName) ?: return@withContext null
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeBase = state.projectName.trim().ifBlank { "LumaLab_Project" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outZip = File(exportsDir, "$safeBase.plp")
        if (!writePlpZipFromState(state, outZip, context)) return@withContext null
        if (PixelLabStorage.ensureLumaLabDirs(context)) {
            val plpDir = PixelLabStorage.LUMALAB_PLP_DIR.apply { mkdirs() }
            val sharedPlp = File(plpDir, "$safeBase.plp")
            outZip.copyTo(sharedPlp, overwrite = true)
            PixelLabStorage.scanFile(context, sharedPlp)
            return@withContext sharedPlp
        }
        outZip
    }

    fun writeLlpZipFromState(state: ProjectState, outZip: File, context: Context): Boolean {
        val synced = state.withSyncedActivePage()
        val uid = java.util.UUID.randomUUID().toString()
        val tmpRootDir = File(context.cacheDir, "llp_stage_$uid").apply { mkdirs() }
        val tmpAssetsDir = File(tmpRootDir, "assets").apply { mkdirs() }
        val tmpFontsDir = File(tmpRootDir, "fonts").apply { mkdirs() }
        val previewTmp = File(context.cacheDir, "llp_preview_$uid.png")
        return try {
            outZip.parentFile?.mkdirs()
            val bundledState = bundleProjectMediaIntoDir(context, synced, tmpAssetsDir, "assets")
            val fontMetaArr = JSONArray()
            val fontRemap = HashMap<String, String>()
            val usedFontKeys = LinkedHashSet<String>()

            fun collectFontsFromLayers(layers: List<CanvasLayer>) {
                for (l in layers) {
                    when (l) {
                        is TextLayer -> {
                            if (l.fontKey.isNotBlank()) usedFontKeys.add(l.fontKey)
                            l.fontSpans.forEach { if (it.fontKey.isNotBlank()) usedFontKeys.add(it.fontKey) }
                        }
                        is BezierLayer -> {
                            if (l.pathFontKey.isNotBlank()) usedFontKeys.add(l.pathFontKey)
                            if (l.inShapeText.fontKey.isNotBlank()) usedFontKeys.add(l.inShapeText.fontKey)
                        }
                        is ShapeLayer -> if (l.inShapeText.fontKey.isNotBlank()) usedFontKeys.add(l.inShapeText.fontKey)
                        is ImageLayer -> if (l.inShapeText.fontKey.isNotBlank()) usedFontKeys.add(l.inShapeText.fontKey)
                        is DrawingLayer -> if (l.inShapeText.fontKey.isNotBlank()) usedFontKeys.add(l.inShapeText.fontKey)
                        is ArrowLayer -> if (l.inShapeText.fontKey.isNotBlank()) usedFontKeys.add(l.inShapeText.fontKey)
                        is VectorLayer -> if (l.inShapeText.fontKey.isNotBlank()) usedFontKeys.add(l.inShapeText.fontKey)
                        is GroupLayer -> Unit
                    }
                }
            }
            collectFontsFromLayers(bundledState.layers)
            bundledState.pages.forEach { collectFontsFromLayers(it.layers) }

            for (fk in usedFontKeys) {
                val metaObj = JSONObject().apply {
                    put("fontKey", fk)
                    put("displayName", FontManager.resolveFontDisplayName(fk))
                    put("isCustom", fk.startsWith("file:"))
                }
                if (fk.startsWith("file:")) {
                    val srcFont = File(fk.removePrefix("file:"))
                    if (srcFont.exists() && srcFont.isFile && srcFont.length() in 128L..(12L * 1024L * 1024L)) {
                        val safeName = srcFont.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val dst = File(tmpFontsDir, safeName)
                        runCatching {
                            srcFont.copyTo(dst, overwrite = true)
                            val relFont = "fonts/$safeName"
                            metaObj.put("bundledPath", relFont)
                            fontRemap[fk] = relFont
                        }
                    }
                }
                fontMetaArr.put(metaObj)
            }

            fun remapFontKeysInLayers(layers: List<CanvasLayer>): List<CanvasLayer> =
                if (fontRemap.isEmpty()) layers else layers.map { l ->
                    when (l) {
                        is TextLayer -> l.copy(
                            fontKey = fontRemap[l.fontKey] ?: l.fontKey,
                            fontSpans = l.fontSpans.map { sp -> sp.copy(fontKey = fontRemap[sp.fontKey] ?: sp.fontKey) }
                        )
                        is BezierLayer -> l.copy(
                            pathFontKey = fontRemap[l.pathFontKey] ?: l.pathFontKey,
                            inShapeText = l.inShapeText.copy(fontKey = fontRemap[l.inShapeText.fontKey] ?: l.inShapeText.fontKey)
                        )
                        is ShapeLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = fontRemap[l.inShapeText.fontKey] ?: l.inShapeText.fontKey))
                        is ImageLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = fontRemap[l.inShapeText.fontKey] ?: l.inShapeText.fontKey))
                        is DrawingLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = fontRemap[l.inShapeText.fontKey] ?: l.inShapeText.fontKey))
                        is ArrowLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = fontRemap[l.inShapeText.fontKey] ?: l.inShapeText.fontKey))
                        is VectorLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = fontRemap[l.inShapeText.fontKey] ?: l.inShapeText.fontKey))
                        is GroupLayer -> l
                    }
                }

            val finalBundleState = bundledState.copy(
                layers = remapFontKeysInLayers(bundledState.layers),
                pages = bundledState.pages.map { p -> p.copy(layers = remapFontKeysInLayers(p.layers)) }
            )
            val projectJson = toJson(finalBundleState).apply {
                put("format", "llp")
                put("appVersion", org.lumalab.app.BuildConfig.VERSION_NAME)
                put("fontMetadata", fontMetaArr)
            }
            renderProjectPreviewPng(synced, previewTmp)

            java.util.zip.ZipOutputStream(outZip.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("project.json"))
                zos.write(projectJson.toString(2).toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                if (previewTmp.exists() && previewTmp.length() > 0L) {
                    zos.putNextEntry(java.util.zip.ZipEntry("preview.png"))
                    previewTmp.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                tmpAssetsDir.listFiles()?.forEach { af ->
                    if (af.isFile) {
                        zos.putNextEntry(java.util.zip.ZipEntry("assets/${af.name}"))
                        af.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }

                tmpFontsDir.listFiles()?.forEach { ff ->
                    if (ff.isFile) {
                        zos.putNextEntry(java.util.zip.ZipEntry("fonts/${ff.name}"))
                        ff.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
            outZip.exists() && outZip.length() > 0L
        } catch (_: Throwable) {
            outZip.delete()
            false
        } finally {
            tmpRootDir.deleteRecursively()
            previewTmp.delete()
        }
    }

    internal fun renderProjectPreviewPng(state: ProjectState, outFile: File) {
        runCatching {
            val scale = minOf(512f / state.canvasWidth.coerceAtLeast(1), 512f / state.canvasHeight.coerceAtLeast(1))
            val tw = (state.canvasWidth * scale).roundToInt().coerceIn(64, 512)
            val th = (state.canvasHeight * scale).roundToInt().coerceIn(64, 512)
            val bmp = BitmapUtils.safeCreateBitmap(tw, th)
            val c = Canvas(bmp)
            c.scale(tw.toFloat() / state.canvasWidth.coerceAtLeast(1), th.toFloat() / state.canvasHeight.coerceAtLeast(1))
            CanvasRenderer.renderProject(c, state, 512, synchronous = true)
            outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    suspend fun parseLlpOrLumaFileToState(
        context: Context,
        file: File,
        displayName: String? = null
    ): ProjectState? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return@withContext null
        val head = ByteArray(4)
        val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
        val isZip = n >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        if (!isZip) {
            if (file.length() > 64L * 1024L * 1024L) return@withContext null
            return@withContext parseLlpOrLumaBytesToState(context, file.readBytes(), displayName ?: file.name)
        }
        val uid = java.util.UUID.randomUUID().toString().take(12)
        val persistentAssetsDir = File(File(context.filesDir, "project_assets"), "llp_$uid").apply { mkdirs() }
        val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
        val extractedImages = HashMap<String, String>()
        val extractedFonts = HashMap<String, String>()
        var projectJsonObj: JSONObject? = null
        try {
            java.util.zip.ZipFile(file).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory || entry.size > 32L * 1024L * 1024L) continue
                    val eName = entry.name.trimStart('/')
                    val base = eName.substringAfterLast('/')
                    when {
                        eName.equals("project.json", true) || eName.equals("lumalab.json", true) ||
                            eName.equals("lumalab_ext.json", true) || eName.endsWith(".luma", true) ||
                            eName.endsWith(".lb", true) || eName.endsWith(".lumalab", true) -> {
                            val txt = zf.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                                .trim().removePrefix("\uFEFF")
                            val j = runCatching { JSONObject(txt) }.getOrNull()
                            if (j != null && (j.has("layers") || j.has("pages"))) {
                                if (projectJsonObj == null || eName.equals("project.json", true)) {
                                    projectJsonObj = j
                                }
                            }
                        }
                        eName.startsWith("fonts/", true) || base.endsWith(".ttf", true) || base.endsWith(".otf", true) -> {
                            val data = zf.getInputStream(entry).use { it.readBytes() }
                            val outFont = File(fontsDir, base)
                            if (!outFont.exists() || outFont.length() == 0L) outFont.writeBytes(data)
                            extractedFonts[eName] = "file:${outFont.absolutePath}"
                            extractedFonts[base] = "file:${outFont.absolutePath}"
                        }
                        eName.equals("preview.png", true) || eName.equals("thumb", true) -> Unit
                        eName.startsWith("assets/", true) || eName.startsWith("res/", true) -> {
                            val data = zf.getInputStream(entry).use { it.readBytes() }
                            val outImg = File(persistentAssetsDir, base)
                            outImg.writeBytes(data)
                            extractedImages[eName] = outImg.absolutePath
                            extractedImages[base] = outImg.absolutePath
                        }
                    }
                }
            }
            val json = projectJsonObj ?: return@withContext null
            val fontMetaArr = json.optJSONArray("fontMetadata")
            if (fontMetaArr != null) {
                for (i in 0 until fontMetaArr.length()) {
                    val mo = fontMetaArr.optJSONObject(i) ?: continue
                    val origKey = mo.optString("fontKey")
                    val bundled = mo.optString("bundledPath")
                    val disp = mo.optString("displayName")
                    if (origKey.isNotBlank() && !extractedFonts.containsKey(origKey)) {
                        val mappedBundled = bundled.takeIf { it.isNotBlank() }?.let { extractedFonts[it] ?: extractedFonts[it.substringAfterLast('/')] }
                        if (mappedBundled != null) {
                            extractedFonts[origKey] = mappedBundled
                        } else if (origKey.startsWith("file:") && !File(origKey.removePrefix("file:")).exists()) {
                            FontManager.resolveFontKeyFuzzy(context, disp.ifBlank { origKey })?.let {
                                extractedFonts[origKey] = it
                            }
                        }
                    }
                }
            }
            val parsed = fromJson(json)
            val remapped = remapExtractedPaths(parsed, extractedImages, extractedFonts)
            val cleanName = remapped.projectName.ifBlank {
                (displayName ?: file.name).substringBeforeLast('.')
            }
            remapped.copy(projectName = cleanName)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun parseLlpOrLumaBytesToState(
        context: Context,
        rawBytes: ByteArray,
        displayName: String?
    ): ProjectState? {
        val rawText = runCatching { rawBytes.toString(Charsets.UTF_8).trim().removePrefix("\uFEFF") }.getOrNull()
        if (!rawText.isNullOrEmpty() && rawText.startsWith("{")) {
            val j = runCatching { JSONObject(rawText) }.getOrNull()
            if (j != null && (j.has("layers") || j.has("canvasWidth") || j.has("pages"))) {
                return runCatching { fromJson(j) }.getOrNull()
            }
        }
        val tmp = File(context.cacheDir, "llp_read_${java.util.UUID.randomUUID()}.llp")
        return try {
            tmp.writeBytes(rawBytes)
            parseLlpOrLumaFileToState(context, tmp, displayName)
        } finally {
            tmp.delete()
        }
    }

    suspend fun parseProjectFromFile(context: Context, file: File): ProjectState? =
        withContext(Dispatchers.IO) {
            try {
                if (!file.exists()) return@withContext null
                if (file.isDirectory) {
                    val projFile = File(file, "project.json").takeIf { it.exists() }
                    if (projFile != null) {
                        val st = runCatching { fromJson(JSONObject(projFile.readText())) }.getOrNull()
                        if (st != null) return@withContext mapProjectMediaPaths(st) { p ->
                            resolveMediaPathMultiStrategy(context, p, listOf(file))
                        }.copy(projectName = st.projectName.ifBlank { file.name })
                    }
                    val extFile = File(file, "lumalab_ext.json")
                    if (extFile.exists()) {
                        val st = runCatching { fromJson(JSONObject(extFile.readText())) }.getOrNull()
                        if (st != null) return@withContext st.copy(projectName = st.projectName.ifBlank { file.name })
                    }
                    val lumalabChild = file.listFiles { f -> f.isFile && f.name.endsWith(EXT, true) }?.firstOrNull()
                    if (lumalabChild != null) {
                        val st = runCatching { fromJson(JSONObject(lumalabChild.readText())) }.getOrNull()
                        if (st != null) return@withContext st.copy(projectName = st.projectName.ifBlank { file.name })
                    }
                    val plabFile = File(file, "data.plab")
                    if (plabFile.exists()) {
                        val st = BundledAssetManager.plabPresetToProjectState(
                            context,
                            PlabPreset(file.name, file.name, File(file, "thumb").takeIf { it.exists() }?.absolutePath, plabFile.readText()),
                            file
                        )
                        return@withContext st.copy(projectName = st.projectName.ifBlank { file.name })
                    }
                    return@withContext null
                }
                val lower = file.name.lowercase()
                if (lower == "data.plab" || lower == "lumalab_ext.json") {
                    val presetDir = file.parentFile
                    val state = parsePlpBytesToState(context, file.readBytes(), presetDir?.name ?: file.nameWithoutExtension, presetDir)
                        ?: return@withContext null
                    val name = state.projectName.ifBlank { presetDir?.name ?: "Imported" }
                    return@withContext state.copy(projectName = name)
                }
                val udiRes = UniversalDocumentImporter.importResultFromFile(context, file, file.name)
                if (udiRes.state != null) {
                    val name = udiRes.state.projectName.ifBlank { file.nameWithoutExtension.ifBlank { "Imported Project" } }
                    return@withContext udiRes.state.copy(projectName = name)
                }
                null
            } catch (t: Throwable) {
                PsdAiImporter.lastImportDiagnostic = t.message ?: t::class.java.simpleName
                null
            }
        }

    suspend fun parseProjectFromUri(context: Context, uri: android.net.Uri, displayName: String?): ProjectState? =
        withContext(Dispatchers.IO) {
            UniversalDocumentImporter.importFromUri(context, uri, displayName)
        }

    suspend fun importProjectFromFile(context: Context, file: File): String? =
        withContext(Dispatchers.IO) {
            val parsed = parseProjectFromFile(context, file) ?: return@withContext null
            val name = parsed.projectName.ifBlank { file.nameWithoutExtension.ifBlank { "Imported Project" } }
            saveProject(context, parsed.copy(projectName = name), name)
        }

    suspend fun importProjectFromUri(context: Context, uri: android.net.Uri, displayName: String?): String? =
        withContext(Dispatchers.IO) {
            val parsed = parseProjectFromUri(context, uri, displayName) ?: return@withContext null
            val name = parsed.projectName.ifBlank { "Imported_Project" }
            saveProject(context, parsed.copy(projectName = name), name)
        }

    suspend fun parsePlpBytesToState(
        context: Context,
        rawBytes: ByteArray,
        displayName: String?,
        presetRootDir: File? = null
    ): ProjectState? {
        return try {
            val rawText = rawBytes.toString(Charsets.UTF_8).trim().removePrefix("\uFEFF")
            runCatching {
                val json = JSONObject(rawText)
                if (json.has("layers") || json.has("canvasWidth") || json.has("pages")) {
                    fromJson(json)
                } else if (json.has("bgWidth") || json.has("objectsBundle") || json.has("objectsIds") ||
                    json.has("objects") || json.has("bgType") || json.has("bgColor") || json.has("textTextString")
                ) {
                    val normJson = if (json.has("textTextString") && !json.has("objectsBundle")) {
                        JSONObject().apply {
                            put("bgWidth", 1080)
                            put("bgHeight", 1080)
                            put("bgType", 2)
                            put("objectsIds", JSONArray().put("text0"))
                            put("objectsBundle", JSONObject().put("text0", json))
                        }.toString()
                    } else rawText
                    BundledAssetManager.plabPresetToProjectState(
                        context,
                        PlabPreset(
                            id = java.util.UUID.randomUUID().toString(),
                            name = (displayName ?: "Imported PLP").substringBeforeLast('.'),
                            thumbAssetPath = null,
                            rawJson = normJson
                        ),
                        presetRootDir
                    )
                } else null
            }.getOrNull() ?: runCatching {
                // .plp ZIP archive containing data.plab / preset.plp / text.plp / lumalab.json + embedded /res/<id>
                val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
                val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
                val resTempDir = File(context.cacheDir, "plp_unpack_${System.currentTimeMillis()}").apply { mkdirs() }
                val extractedImages = HashMap<String, String>()
                val extractedFonts = HashMap<String, String>()
                var jsonCandidate: ProjectState? = null
                var plabCandidate: String? = null

                val tmpZipFile = File(context.cacheDir, "plp_zip_${System.currentTimeMillis()}.plp")
                try {
                    fun processZipEntry(rawEntryName: String, data: ByteArray) {
                        val eName = rawEntryName.trimStart('/')
                        val base = eName.substringAfterLast('/')
                        when {
                            eName.equals("lumalab.json", true) || eName.equals("lumalab_ext.json", true) || (eName.endsWith(".lb", true) || eName.endsWith(".lumalab", true) || eName.endsWith(".luma", true)) -> {
                                val clean = data.toString(Charsets.UTF_8).trim().removePrefix("\uFEFF")
                                val j = runCatching { JSONObject(clean) }.getOrNull()
                                if (j != null && (j.has("layers") || j.has("pages"))) {
                                    jsonCandidate = fromJson(j)
                                }
                            }
                            eName.endsWith(".plab", true) || eName.endsWith(".plp", true) || eName.endsWith(".json", true) -> {
                                val txt = data.toString(Charsets.UTF_8).trim().removePrefix("\uFEFF")
                                val j = runCatching { JSONObject(txt) }.getOrNull()
                                if (j != null && (j.has("bgWidth") || j.has("objectsBundle") || j.has("objectsIds") || j.has("bgType"))) {
                                    plabCandidate = txt
                                } else if (j != null && j.has("textTextString")) {
                                    plabCandidate = JSONObject().apply {
                                        put("bgWidth", 1080)
                                        put("bgHeight", 1080)
                                        put("bgType", 2)
                                        put("objectsIds", JSONArray().put("text0"))
                                        put("objectsBundle", JSONObject().put("text0", j))
                                    }.toString()
                                } else if (j != null && (j.has("layers") || j.has("pages")) && jsonCandidate == null) {
                                    jsonCandidate = fromJson(j)
                                }
                            }
                            base.equals("thumb", true) -> { /* skip thumb */ }
                            else -> {
                                val magicExt = PixelLabStorage.detectResourceExtension(data)
                                val isFont = base.endsWith(".ttf", true) || base.endsWith(".otf", true) ||
                                    magicExt == "ttf" || magicExt == "otf"
                                val isImg = base.endsWith(".png", true) || base.endsWith(".jpg", true) ||
                                    base.endsWith(".jpeg", true) || base.endsWith(".webp", true) ||
                                    base.endsWith(".img", true) ||
                                    magicExt == "png" || magicExt == "jpg" || magicExt == "webp" || magicExt == "heic" ||
                                    (!isFont && run {
                                        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                        android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size, opts)
                                        opts.outWidth > 0 && opts.outHeight > 0
                                    })

                                if (isFont) {
                                    val ext = if (base.contains('.')) base.substringAfterLast('.') else magicExt.ifBlank { "ttf" }
                                    val outFont = File(fontsDir, "${base.substringBeforeLast('.')}.$ext")
                                    outFont.writeBytes(data)
                                    extractedFonts[base] = "file:${outFont.absolutePath}"
                                    extractedFonts[eName] = "file:${outFont.absolutePath}"
                                    val resSub = File(resTempDir, "res").apply { mkdirs() }
                                    File(resSub, base).writeBytes(data)
                                } else if (isImg) {
                                    val ext = if (base.contains('.')) base.substringAfterLast('.') else magicExt.ifBlank { "png" }
                                    val outImg = File(imagesDir, "plp_${java.util.UUID.randomUUID()}_${base.substringBeforeLast('.')}.$ext")
                                    outImg.writeBytes(data)
                                    extractedImages[base] = outImg.absolutePath
                                    extractedImages[eName] = outImg.absolutePath
                                    val resSub = File(resTempDir, "res").apply { mkdirs() }
                                    File(resSub, base).writeBytes(data)
                                }
                            }
                        }
                    }

                    // Prefer ZipFile (reads Central Directory cleanly even when Data Descriptor flag 0x808 is set)
                    var readViaZipFile = false
                    runCatching {
                        tmpZipFile.writeBytes(rawBytes)
                        java.util.zip.ZipFile(tmpZipFile).use { zf ->
                            val entries = zf.entries()
                            while (entries.hasMoreElements()) {
                                val entry = entries.nextElement()
                                if (entry.isDirectory) continue
                                val data = zf.getInputStream(entry).use { it.readBytes() }
                                if (data.size <= 32 * 1024 * 1024) {
                                    processZipEntry(entry.name, data)
                                }
                            }
                        }
                        readViaZipFile = true
                    }
                    if (!readViaZipFile) {
                        java.util.zip.ZipInputStream(rawBytes.inputStream()).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory) {
                                    val data = readZipEntryBounded(zis, 32 * 1024 * 1024)
                                    if (data != null) processZipEntry(entry.name, data)
                                }
                                entry = zis.nextEntry
                            }
                        }
                    }

                    val baseState = jsonCandidate ?: plabCandidate?.let { raw ->
                        BundledAssetManager.plabPresetToProjectState(
                            context,
                            PlabPreset(
                                id = java.util.UUID.randomUUID().toString(),
                                name = (displayName ?: "Imported PLP").substringBeforeLast('.'),
                                thumbAssetPath = null,
                                rawJson = raw
                            ),
                            resTempDir
                        )
                    }
                    if (baseState == null) {
                        PsdAiImporter.lastImportDiagnostic = "No valid data.plab or lumalab.json inside ${displayName ?: "PLP"}"
                    }
                    baseState?.let { remapExtractedPaths(it, extractedImages, extractedFonts) }
                } finally {
                    tmpZipFile.delete()
                    resTempDir.deleteRecursively()
                }
            }.getOrNull()
        } catch (t: Throwable) {
            PsdAiImporter.lastImportDiagnostic = t.message ?: t::class.java.simpleName
            null
        }
    }

    private fun readZipEntryBounded(zis: java.util.zip.ZipInputStream, maxBytes: Int): ByteArray? {
        return try {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16384)
            var total = 0
            while (true) {
                val n = zis.read(buf)
                if (n < 0) break
                if (n == 0) continue
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } catch (_: Throwable) {
            null
        }
    }

    private fun remapExtractedPaths(
        state: ProjectState,
        images: Map<String, String>,
        fonts: Map<String, String>
    ): ProjectState {
        if (images.isEmpty() && fonts.isEmpty()) return state

        fun lookupImg(raw: String): String {
            if (raw.isBlank() || raw.startsWith(BitmapUtils.ASSET_PREFIX)) return raw
            val clean = raw.trim().removePrefix("file:")
            val base = clean.substringAfterLast('/').substringAfterLast('\\')
            val relNoSlash = clean.trimStart('/')
            return images[relNoSlash]
                ?: images[base]
                ?: images[plabResId(clean)]
                ?: images[plabResId(raw)]
                ?: raw
        }

        fun lookupFont(raw: String): String {
            if (raw.isBlank()) return raw
            val clean = raw.removePrefix("file:")
            val base = clean.substringAfterLast('/').substringAfterLast('\\')
            return fonts[clean.trimStart('/')] ?: fonts[base] ?: fonts[plabResId(clean)] ?: raw
        }

        val mediaRemapped = mapProjectMediaPaths(state, ::lookupImg)
        fun remapLayerFonts(layers: List<CanvasLayer>): List<CanvasLayer> = layers.map { l ->
            when (l) {
                is TextLayer -> {
                    val remappedSpans = if (l.fontSpans.isEmpty()) l.fontSpans else l.fontSpans.map { sp ->
                        val nf = lookupFont(sp.fontKey)
                        if (nf != sp.fontKey) sp.copy(fontKey = nf) else sp
                    }
                    val newFontKey = lookupFont(l.fontKey)
                    val updated = l.copy(fontKey = newFontKey, fontSpans = remappedSpans)
                    if (newFontKey != l.fontKey) {
                        val minUnwrapped = CanvasRenderer.measureMinUnwrappedTextWidth(updated)
                        val nextW = maxOf(updated.width, minUnwrapped).coerceAtLeast(32f)
                        val sized = updated.copy(width = nextW)
                        sized.copy(height = CanvasRenderer.measureTextLayerHeight(sized))
                    } else updated
                }
                is BezierLayer -> l.copy(
                    pathFontKey = lookupFont(l.pathFontKey),
                    inShapeText = l.inShapeText.copy(fontKey = lookupFont(l.inShapeText.fontKey))
                )
                is ShapeLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = lookupFont(l.inShapeText.fontKey)))
                is ImageLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = lookupFont(l.inShapeText.fontKey)))
                is DrawingLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = lookupFont(l.inShapeText.fontKey)))
                is ArrowLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = lookupFont(l.inShapeText.fontKey)))
                is VectorLayer -> l.copy(inShapeText = l.inShapeText.copy(fontKey = lookupFont(l.inShapeText.fontKey)))
                else -> l
            }
        }
        return mediaRemapped.copy(
            layers = remapLayerFonts(mediaRemapped.layers),
            pages = mediaRemapped.pages.map { p -> p.copy(layers = remapLayerFonts(p.layers)) }
        )
    }

    fun toJson(state: ProjectState): JSONObject {
        val synced = state.withSyncedActivePage()
        val pages = synced.resolvedPages()
        val activeIdx = synced.currentPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        return JSONObject().apply {
            put("version", 3)
            put("projectId", synced.projectId)
            put("projectName", synced.projectName)
            put("canvasWidth", synced.canvasWidth)
            put("canvasHeight", synced.canvasHeight)
            put("background", backgroundToJson(synced.background))
            put("globalEffects", effectsToJson(synced.globalEffects))
            put("layers", JSONArray().apply {
                synced.layers.forEach { put(layerToJson(it)) }
            })
            put("currentPageIndex", activeIdx)
            put("activePageIndex", activeIdx)
            put("pages", JSONArray().apply {
                pages.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("canvasWidth", p.canvasWidth)
                        put("canvasHeight", p.canvasHeight)
                        put("background", backgroundToJson(p.background))
                        put("globalEffects", effectsToJson(p.globalEffects))
                        put("layers", JSONArray().apply { p.layers.forEach { put(layerToJson(it)) } })
                    })
                }
            })
        }
    }

    fun fromJson(json: JSONObject): ProjectState {
        fun parseLayers(arr: JSONArray?): List<CanvasLayer> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { layerObj ->
                        jsonToLayer(layerObj)?.let { add(it) }
                    }
                }
            }
        }

        val topW = (json.optInt("canvasWidth", 0).takeIf { it > 0 }
            ?: json.optInt("width", 0).takeIf { it > 0 }
            ?: json.optInt("canvas_width", 1080)).coerceIn(100, 4096)
        val topH = (json.optInt("canvasHeight", 0).takeIf { it > 0 }
            ?: json.optInt("height", 0).takeIf { it > 0 }
            ?: json.optInt("canvas_height", 1080)).coerceIn(100, 4096)
        val topBg = parseBackgroundField(json)
        val topEffects = json.optJSONObject("globalEffects")?.let { jsonToEffects(it) } ?: GlobalEffects()
        val topLayers = parseLayers(json.optJSONArray("layers") ?: json.optJSONArray("objects"))

        val pagesArr = json.optJSONArray("pages")
        val rawIdx = when {
            json.has("currentPageIndex") -> json.optInt("currentPageIndex", 0)
            json.has("activePageIndex") -> json.optInt("activePageIndex", 0)
            else -> 0
        }
        val rawParsedPages = if (pagesArr != null && pagesArr.length() > 0) {
            buildList {
                for (i in 0 until pagesArr.length()) {
                    val po = pagesArr.optJSONObject(i) ?: continue
                    val pageBg = parseBackgroundField(po)
                        ?: if (i == rawIdx && topBg != null) topBg else CanvasBackground.SolidColor(0xFFFFFFFF.toInt())
                    val pageLayers = if (po.has("layers")) parseLayers(po.optJSONArray("layers"))
                    else if (i == rawIdx) topLayers else emptyList()
                    add(
                        PageState(
                            id = po.optString("id", java.util.UUID.randomUUID().toString()),
                            name = po.optString("name", "Page ${i + 1}"),
                            canvasWidth = po.optInt("canvasWidth", topW).coerceIn(100, 4096),
                            canvasHeight = po.optInt("canvasHeight", topH).coerceIn(100, 4096),
                            background = pageBg,
                            layers = pageLayers,
                            globalEffects = po.optJSONObject("globalEffects")?.let { jsonToEffects(it) }
                                ?: if (i == rawIdx) topEffects else GlobalEffects()
                        )
                    )
                }
            }
        } else emptyList()

        val curIdx = rawIdx.coerceIn(0, (rawParsedPages.size - 1).coerceAtLeast(0))
        val parsedPages = if (rawParsedPages.isNotEmpty()) {
            rawParsedPages.mapIndexed { idx, p ->
                if (idx == curIdx && p.layers.isEmpty() && topLayers.isNotEmpty()) {
                    p.copy(
                        layers = topLayers,
                        background = if (pagesArr?.optJSONObject(idx)?.has("background") == true) p.background else (topBg ?: p.background)
                    )
                } else p
            }
        } else emptyList()

        val activePage = parsedPages.getOrNull(curIdx)

        return ProjectState(
            projectId = json.optString("projectId", java.util.UUID.randomUUID().toString()),
            projectName = json.optString("projectName", "Untitled LumaLab"),
            canvasWidth = activePage?.canvasWidth ?: topW,
            canvasHeight = activePage?.canvasHeight ?: topH,
            background = activePage?.background ?: topBg ?: CanvasBackground.SolidColor(0xFFFFFFFF.toInt()),
            layers = activePage?.layers ?: topLayers,
            selectedLayerId = null,
            globalEffects = activePage?.globalEffects ?: topEffects,
            pages = parsedPages,
            currentPageIndex = curIdx
        )
    }

    private fun parseBackgroundField(container: JSONObject): CanvasBackground? {
        val bgObj = container.optJSONObject("background")
        if (bgObj != null) return jsonToBackground(bgObj)
        val raw = container.opt("background")
        when (raw) {
            is Number -> return CanvasBackground.SolidColor(coerceLegacyOpaqueBgColor(raw.toInt()))
            is String -> {
                val s = raw.trim()
                if (s.equals("transparent", ignoreCase = true)) return CanvasBackground.Transparent
                if (s.isNotEmpty()) {
                    if (s.startsWith("#")) {
                        val parsed = runCatching { android.graphics.Color.parseColor(s) }.getOrNull()
                        if (parsed != null) return CanvasBackground.SolidColor(coerceLegacyOpaqueBgColor(parsed))
                    }
                    return CanvasBackground.Image(normalizeLegacyMediaPath(s))
                }
            }
        }
        val legacyImgKeys = arrayOf(
            "backgroundImagePath", "backgroundBitmap", "bgImage", "bgPath",
            "backgroundPath", "bgImagePath", "backgroundUri", "backgroundImage",
            "bg_image", "bg_path", "background_image"
        )
        for (k in legacyImgKeys) {
            if (container.has(k)) {
                val v = container.optString(k).trim()
                if (v.isNotEmpty() && !v.equals("null", ignoreCase = true)) {
                    return CanvasBackground.Image(normalizeLegacyMediaPath(v))
                }
            }
        }
        container.optJSONObject("bgPhotoSrc")?.optString("imgSrcPath")?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?.let { return CanvasBackground.Image(normalizeLegacyMediaPath(it)) }
        val legacyColorKeys = arrayOf("backgroundColor", "bgColor", "canvasBackgroundColor", "pageColor", "bg_color")
        for (k in legacyColorKeys) {
            if (container.has(k)) {
                val rawBg = container.opt(k)
                val parsedBg = when (rawBg) {
                    is Number -> coerceLegacyOpaqueBgColor(rawBg.toInt())
                    is String -> runCatching {
                        coerceLegacyOpaqueBgColor(android.graphics.Color.parseColor(rawBg.trim()))
                    }.getOrDefault(0xFFFFFFFF.toInt())
                    else -> 0xFFFFFFFF.toInt()
                }
                return CanvasBackground.SolidColor(parsedBg)
            }
        }
        return null
    }

    private fun backgroundToJson(bg: CanvasBackground): JSONObject = JSONObject().apply {
        when (bg) {
            is CanvasBackground.SolidColor -> {
                put("type", "solid"); put("color", bg.color)
            }
            is CanvasBackground.Gradient -> {
                put("type", "gradient"); put("gradient", gradientToJson(bg.config))
            }
            is CanvasBackground.Transparent -> put("type", "transparent")
            is CanvasBackground.Image -> {
                put("type", "image"); put("imagePath", bg.imagePath)
            }
        }
    }

    private fun jsonToBackground(json: JSONObject): CanvasBackground {
        val normType = json.optString("type").trim().lowercase()
        val imgCandidate = json.optString("imagePath")
            .ifBlank { json.optString("backgroundImagePath") }
            .ifBlank { json.optString("backgroundBitmap") }
            .ifBlank { json.optString("backgroundImage") }
            .ifBlank { json.optString("bgImagePath") }
            .ifBlank { json.optString("bgImage") }
            .ifBlank { json.optString("bg_image") }
            .ifBlank { json.optString("bgPath") }
            .ifBlank { json.optString("bg_path") }
            .ifBlank { json.optString("backgroundPath") }
            .ifBlank { json.optString("path") }
            .ifBlank { json.optString("uri") }
            .ifBlank { json.optString("src") }
            .trim()
            .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        return when {
            normType == "transparent" -> CanvasBackground.Transparent
            normType == "gradient" -> CanvasBackground.Gradient(
                json.optJSONObject("gradient")?.let { jsonToGradient(it) }
                    ?: GradientConfig(0xFF101522.toInt(), 0xFF0A0C12.toInt())
            )
            normType == "image" || normType == "bitmap" || normType == "photo" || imgCandidate != null -> {
                if (imgCandidate != null) CanvasBackground.Image(normalizeLegacyMediaPath(imgCandidate))
                else CanvasBackground.SolidColor(coerceLegacyOpaqueBgColor(json.optInt("color", 0xFFFFFFFF.toInt())))
            }
            normType == "solid" || normType == "solidcolor" || normType == "color" -> {
                val c = if (json.has("color")) json.optInt("color", 0) else json.optInt("backgroundColor", 0)
                CanvasBackground.SolidColor(coerceLegacyOpaqueBgColor(c))
            }
            json.has("gradient") -> CanvasBackground.Gradient(
                json.optJSONObject("gradient")?.let { jsonToGradient(it) }
                    ?: GradientConfig(0xFF101522.toInt(), 0xFF0A0C12.toInt())
            )
            json.has("color") || json.has("backgroundColor") -> {
                val c = if (json.has("color")) json.optInt("color", 0) else json.optInt("backgroundColor", 0)
                CanvasBackground.SolidColor(coerceLegacyOpaqueBgColor(c))
            }
            else -> CanvasBackground.SolidColor(0xFFFFFFFF.toInt())
        }
    }

    private fun gradientToJson(g: GradientConfig): JSONObject = JSONObject().apply {
        put("startColor", g.startColor)
        put("endColor", g.endColor)
        put("type", g.type.name)
        put("angleDegrees", g.angleDegrees.toDouble())
        g.startX?.let { put("startX", it.toDouble()) }
        g.startY?.let { put("startY", it.toDouble()) }
        g.endX?.let { put("endX", it.toDouble()) }
        g.endY?.let { put("endY", it.toDouble()) }
        put("stops", JSONArray().apply {
            g.resolvedStops().forEach { s ->
                put(JSONObject().apply {
                    put("pos", s.position.toDouble())
                    put("color", s.color)
                })
            }
        })
    }

    private fun jsonToGradient(json: JSONObject): GradientConfig {
        val startCol = json.optInt("startColor", 0xFF2680EB.toInt())
        val endCol = json.optInt("endColor", 0xFF38BDF8.toInt())
        val stopsArr = json.optJSONArray("stops")
        val stops = if (stopsArr != null && stopsArr.length() >= 2) {
            buildList {
                for (i in 0 until stopsArr.length()) {
                    val o = stopsArr.optJSONObject(i) ?: continue
                    add(GradientStop(o.optDouble("pos", 0.0).toFloat().coerceIn(0f, 1f), o.optInt("color", startCol)))
                }
            }
        } else {
            listOf(GradientStop(0f, startCol), GradientStop(1f, endCol))
        }
        return GradientConfig(
            startColor = stops.firstOrNull()?.color ?: startCol,
            endColor = stops.lastOrNull()?.color ?: endCol,
            type = runCatching { GradientType.valueOf(json.optString("type", "LINEAR")) }.getOrDefault(GradientType.LINEAR),
            angleDegrees = json.optDouble("angleDegrees", 135.0).toFloat(),
            stops = stops,
            startX = if (json.has("startX")) json.optDouble("startX").toFloat() else null,
            startY = if (json.has("startY")) json.optDouble("startY").toFloat() else null,
            endX = if (json.has("endX")) json.optDouble("endX").toFloat() else null,
            endY = if (json.has("endY")) json.optDouble("endY").toFloat() else null
        )
    }

    private fun shadowToJson(s: ShadowConfig): JSONObject = JSONObject().apply {
        put("enabled", s.enabled); put("color", s.color)
        put("blurRadius", s.blurRadius.toDouble())
        put("offsetX", s.offsetX.toDouble()); put("offsetY", s.offsetY.toDouble())
    }

    private fun jsonToShadow(json: JSONObject?): ShadowConfig {
        if (json == null) return ShadowConfig()
        return ShadowConfig(
            enabled = json.optBoolean("enabled", false),
            color = json.optInt("color", 0xAA000000.toInt()),
            blurRadius = json.optDouble("blurRadius", 12.0).toFloat(),
            offsetX = json.optDouble("offsetX", 4.0).toFloat(),
            offsetY = json.optDouble("offsetY", 6.0).toFloat()
        )
    }

    private fun strokeToJson(s: StrokeConfig): JSONObject = JSONObject().apply {
        put("enabled", s.enabled); put("color", s.color); put("width", s.width.toDouble())
    }

    private fun jsonToStroke(json: JSONObject?): StrokeConfig {
        if (json == null) return StrokeConfig()
        return StrokeConfig(
            enabled = json.optBoolean("enabled", false),
            color = json.optInt("color", 0xFF000000.toInt()),
            width = json.optDouble("width", 4.0).toFloat()
        )
    }

    private fun proAdjToJson(a: ProAdjustments): JSONObject = JSONObject().apply {
        put("exposure", a.exposure.toDouble())
        put("contrast", a.contrast.toDouble())
        put("highlights", a.highlights.toDouble())
        put("shadows", a.shadows.toDouble())
        put("whites", a.whites.toDouble())
        put("blacks", a.blacks.toDouble())
        put("hdrMode", a.hdrMode)
        put("isBnW", a.isBnW)
        put("temperature", a.temperature.toDouble())
        put("tint", a.tint.toDouble())
        put("vibrance", a.vibrance.toDouble())
        put("saturation", a.saturation.toDouble())
        put("hue", a.hue.toDouble())
        put("blurAmount", a.blurAmount.toDouble())
        put("blurFocusX", a.blurFocusX.toDouble())
        put("blurFocusY", a.blurFocusY.toDouble())
        put("blurFocusRange", a.blurFocusRange.toDouble())
        put("texture", a.texture.toDouble())
        put("clarity", a.clarity.toDouble())
        put("dehaze", a.dehaze.toDouble())
        put("vignette", a.vignette.toDouble())
        put("vignetteMidpoint", a.vignetteMidpoint.toDouble())
        put("vignetteFeather", a.vignetteFeather.toDouble())
        put("vignetteRoundness", a.vignetteRoundness.toDouble())
        put("vignetteHighlights", a.vignetteHighlights.toDouble())
        put("grain", a.grain.toDouble())
        put("grainSize", a.grainSize.toDouble())
        put("grainRoughness", a.grainRoughness.toDouble())
        put("sharpening", a.sharpening.toDouble())
        put("sharpenRadius", a.sharpenRadius.toDouble())
        put("sharpenDetail", a.sharpenDetail.toDouble())
        put("sharpenMasking", a.sharpenMasking.toDouble())
        put("noiseReduction", a.noiseReduction.toDouble())
        put("colorNoiseReduction", a.colorNoiseReduction.toDouble())
        put("removeChromaticAberration", a.removeChromaticAberration)
        put("enableLensCorrections", a.enableLensCorrections)
        put("lensDistortion", a.lensDistortion.toDouble())
        put("lensVignette", a.lensVignette.toDouble())
        put("profileId", a.profileId)
        put("profileAmount", a.profileAmount.toDouble())
        if (a.hslMix.isNotEmpty()) {
            put("hslMix", JSONObject().apply {
                a.hslMix.forEach { (band, shift) ->
                    if (!shift.isIdentity()) {
                        put(band.name, JSONObject().apply {
                            put("h", shift.hue.toDouble())
                            put("s", shift.saturation.toDouble())
                            put("l", shift.luminance.toDouble())
                        })
                    }
                }
            })
        }
        if (!a.colorGrading.isIdentity()) {
            fun wheelToJson(w: GradingWheel) = JSONObject().apply {
                put("h", w.hue.toDouble()); put("s", w.saturation.toDouble()); put("l", w.luminance.toDouble())
            }
            put("colorGrading", JSONObject().apply {
                put("shadows", wheelToJson(a.colorGrading.shadows))
                put("midtones", wheelToJson(a.colorGrading.midtones))
                put("highlights", wheelToJson(a.colorGrading.highlights))
                put("global", wheelToJson(a.colorGrading.global))
                put("blending", a.colorGrading.blending.toDouble())
                put("balance", a.colorGrading.balance.toDouble())
            })
        }
        if (a.localMasks.isNotEmpty()) {
            put("localMasks", JSONArray().apply {
                a.localMasks.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id); put("type", m.type.name); put("name", m.name)
                        put("enabled", m.enabled); put("invert", m.invert); put("opacity", m.opacity.toDouble())
                        put("startX", m.startX.toDouble()); put("startY", m.startY.toDouble())
                        put("endX", m.endX.toDouble()); put("endY", m.endY.toDouble())
                        put("radiusX", m.radiusX.toDouble()); put("radiusY", m.radiusY.toDouble())
                        put("feather", m.feather.toDouble()); put("targetColor", m.targetColor)
                        put("colorTolerance", m.colorTolerance.toDouble())
                        put("lumMin", m.lumMin.toDouble()); put("lumMax", m.lumMax.toDouble())
                        put("depthNear", m.depthNear.toDouble()); put("depthFar", m.depthFar.toDouble())
                        put("brushRadiusNorm", m.brushRadiusNorm.toDouble())
                        put("brushPoints", JSONArray().apply {
                            m.brushPoints.forEach { pt ->
                                put(JSONObject().apply { put("x", pt.x.toDouble()); put("y", pt.y.toDouble()) })
                            }
                        })
                        put("exposure", m.exposure.toDouble()); put("contrast", m.contrast.toDouble())
                        put("highlights", m.highlights.toDouble()); put("shadows", m.shadows.toDouble())
                        put("temperature", m.temperature.toDouble()); put("tint", m.tint.toDouble())
                        put("saturation", m.saturation.toDouble()); put("clarity", m.clarity.toDouble())
                        put("dehaze", m.dehaze.toDouble()); put("sharpening", m.sharpening.toDouble())
                    })
                }
            })
        }
        if (!a.toneCurve.isIdentity()) {
            fun ptsToJson(pts: List<CurvePoint>) = JSONArray().apply {
                pts.forEach { pt -> put(JSONObject().apply { put("x", pt.x.toDouble()); put("y", pt.y.toDouble()) }) }
            }
            put("toneCurve", JSONObject().apply {
                put("luma", ptsToJson(a.toneCurve.luma))
                put("red", ptsToJson(a.toneCurve.red))
                put("green", ptsToJson(a.toneCurve.green))
                put("blue", ptsToJson(a.toneCurve.blue))
            })
        }
    }

    private fun jsonToProAdj(json: JSONObject?): ProAdjustments {
        if (json == null) return ProAdjustments()
        val hslMix = json.optJSONObject("hslMix")?.let { obj ->
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val band = runCatching { HslBand.valueOf(k) }.getOrNull() ?: continue
                    val so = obj.optJSONObject(k) ?: continue
                    put(band, HslShift(so.optDouble("h", 0.0).toFloat(), so.optDouble("s", 0.0).toFloat(), so.optDouble("l", 0.0).toFloat()))
                }
            }
        } ?: emptyMap()
        val colorGrading = json.optJSONObject("colorGrading")?.let { cg ->
            fun parseWheel(k: String): GradingWheel {
                val o = cg.optJSONObject(k) ?: return GradingWheel()
                return GradingWheel(o.optDouble("h", 0.0).toFloat(), o.optDouble("s", 0.0).toFloat(), o.optDouble("l", 0.0).toFloat())
            }
            ColorGradingConfig(
                shadows = parseWheel("shadows"),
                midtones = parseWheel("midtones"),
                highlights = parseWheel("highlights"),
                global = parseWheel("global"),
                blending = cg.optDouble("blending", 50.0).toFloat(),
                balance = cg.optDouble("balance", 0.0).toFloat()
            )
        } ?: ColorGradingConfig()
        val localMasks = json.optJSONArray("localMasks")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val mo = arr.optJSONObject(i) ?: continue
                    val mType = runCatching { LrMaskType.valueOf(mo.optString("type", "BRUSH")) }.getOrNull() ?: continue
                    val ptsArr = mo.optJSONArray("brushPoints")
                    val pts = if (ptsArr != null) {
                        buildList {
                            for (j in 0 until ptsArr.length()) {
                                val po = ptsArr.optJSONObject(j) ?: continue
                                add(StrokePoint(po.optDouble("x", 0.5).toFloat(), po.optDouble("y", 0.5).toFloat()))
                            }
                        }
                    } else emptyList()
                    add(
                        LocalMaskAdjustment(
                            id = mo.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                            type = mType,
                            name = mo.optString("name", mType.label),
                            enabled = mo.optBoolean("enabled", true),
                            invert = mo.optBoolean("invert", false),
                            opacity = mo.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
                            startX = mo.optDouble("startX", 0.5).toFloat(),
                            startY = mo.optDouble("startY", 0.15).toFloat(),
                            endX = mo.optDouble("endX", 0.5).toFloat(),
                            endY = mo.optDouble("endY", 0.78).toFloat(),
                            radiusX = mo.optDouble("radiusX", 0.35).toFloat(),
                            radiusY = mo.optDouble("radiusY", 0.35).toFloat(),
                            feather = mo.optDouble("feather", 0.35).toFloat(),
                            targetColor = mo.optInt("targetColor", 0xFF3B82F6.toInt()),
                            colorTolerance = mo.optDouble("colorTolerance", 35.0).toFloat(),
                            lumMin = mo.optDouble("lumMin", 0.0).toFloat(),
                            lumMax = mo.optDouble("lumMax", 100.0).toFloat(),
                            depthNear = mo.optDouble("depthNear", 0.0).toFloat(),
                            depthFar = mo.optDouble("depthFar", 55.0).toFloat(),
                            brushPoints = pts,
                            brushRadiusNorm = mo.optDouble("brushRadiusNorm", 0.08).toFloat(),
                            exposure = mo.optDouble("exposure", 0.0).toFloat(),
                            contrast = mo.optDouble("contrast", 0.0).toFloat(),
                            highlights = mo.optDouble("highlights", 0.0).toFloat(),
                            shadows = mo.optDouble("shadows", 0.0).toFloat(),
                            temperature = mo.optDouble("temperature", 0.0).toFloat(),
                            tint = mo.optDouble("tint", 0.0).toFloat(),
                            saturation = mo.optDouble("saturation", 0.0).toFloat(),
                            clarity = mo.optDouble("clarity", 0.0).toFloat(),
                            dehaze = mo.optDouble("dehaze", 0.0).toFloat(),
                            sharpening = mo.optDouble("sharpening", 0.0).toFloat()
                        )
                    )
                }
            }
        } ?: emptyList()
        return ProAdjustments(
            exposure = json.optDouble("exposure", 0.0).toFloat(),
            contrast = json.optDouble("contrast", 0.0).toFloat(),
            highlights = json.optDouble("highlights", 0.0).toFloat(),
            shadows = json.optDouble("shadows", 0.0).toFloat(),
            whites = json.optDouble("whites", 0.0).toFloat(),
            blacks = json.optDouble("blacks", 0.0).toFloat(),
            hdrMode = json.optBoolean("hdrMode", false),
            isBnW = json.optBoolean("isBnW", false),
            temperature = json.optDouble("temperature", 0.0).toFloat(),
            tint = json.optDouble("tint", 0.0).toFloat(),
            vibrance = json.optDouble("vibrance", 0.0).toFloat(),
            saturation = json.optDouble("saturation", 0.0).toFloat(),
            hue = json.optDouble("hue", 0.0).toFloat(),
            hslMix = hslMix,
            colorGrading = colorGrading,
            blurAmount = json.optDouble("blurAmount", 0.0).toFloat(),
            blurFocusX = json.optDouble("blurFocusX", 0.5).toFloat(),
            blurFocusY = json.optDouble("blurFocusY", 0.5).toFloat(),
            blurFocusRange = json.optDouble("blurFocusRange", 35.0).toFloat(),
            texture = json.optDouble("texture", 0.0).toFloat(),
            clarity = json.optDouble("clarity", 0.0).toFloat(),
            dehaze = json.optDouble("dehaze", 0.0).toFloat(),
            vignette = json.optDouble("vignette", 0.0).toFloat(),
            vignetteMidpoint = json.optDouble("vignetteMidpoint", 50.0).toFloat(),
            vignetteFeather = json.optDouble("vignetteFeather", 50.0).toFloat(),
            vignetteRoundness = json.optDouble("vignetteRoundness", 50.0).toFloat(),
            vignetteHighlights = json.optDouble("vignetteHighlights", 0.0).toFloat(),
            grain = json.optDouble("grain", 0.0).toFloat(),
            grainSize = json.optDouble("grainSize", 25.0).toFloat(),
            grainRoughness = json.optDouble("grainRoughness", 50.0).toFloat(),
            sharpening = json.optDouble("sharpening", 0.0).toFloat(),
            sharpenRadius = json.optDouble("sharpenRadius", 1.0).toFloat(),
            sharpenDetail = json.optDouble("sharpenDetail", 25.0).toFloat(),
            sharpenMasking = json.optDouble("sharpenMasking", 0.0).toFloat(),
            noiseReduction = json.optDouble("noiseReduction", 0.0).toFloat(),
            colorNoiseReduction = json.optDouble("colorNoiseReduction", 25.0).toFloat(),
            removeChromaticAberration = json.optBoolean("removeChromaticAberration", false),
            enableLensCorrections = json.optBoolean("enableLensCorrections", false),
            lensDistortion = json.optDouble("lensDistortion", 0.0).toFloat(),
            lensVignette = json.optDouble("lensVignette", 0.0).toFloat(),
            profileId = json.optString("profileId", "none"),
            profileAmount = json.optDouble("profileAmount", 100.0).toFloat(),
            localMasks = localMasks,
            toneCurve = json.optJSONObject("toneCurve")?.let { tc ->
                fun parsePts(key: String): List<CurvePoint> {
                    val arr = tc.optJSONArray(key) ?: return ToneCurveConfig.defaultCurve()
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            add(CurvePoint(o.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f), o.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f)))
                        }
                    }
                    return if (list.size >= 2) list else ToneCurveConfig.defaultCurve()
                }
                ToneCurveConfig(
                    luma = parsePts("luma"),
                    red = parsePts("red"),
                    green = parsePts("green"),
                    blue = parsePts("blue")
                )
            } ?: ToneCurveConfig()
        )
    }

    private fun shapeMaskToJson(m: ShapeMaskConfig): JSONObject = JSONObject().apply {
        put("type", m.type.name)
        put("centerX", m.centerX.toDouble())
        put("centerY", m.centerY.toDouble())
        put("width", m.width.toDouble())
        put("height", m.height.toDouble())
        put("rotation", m.rotation.toDouble())
        put("feather", m.feather.toDouble())
        put("cornerRadius", m.cornerRadius.toDouble())
        put("invert", m.invert)
    }

    private fun jsonToShapeMask(json: JSONObject?): ShapeMaskConfig {
        if (json == null) return ShapeMaskConfig()
        return ShapeMaskConfig(
            type = runCatching { ShapeMaskType.valueOf(json.optString("type", "NONE")) }.getOrDefault(ShapeMaskType.NONE),
            centerX = json.optDouble("centerX", 0.5).toFloat(),
            centerY = json.optDouble("centerY", 0.5).toFloat(),
            width = json.optDouble("width", 0.76).toFloat(),
            height = json.optDouble("height", 0.76).toFloat(),
            rotation = json.optDouble("rotation", 0.0).toFloat(),
            feather = json.optDouble("feather", 0.14).toFloat(),
            cornerRadius = json.optDouble("cornerRadius", 0.15).toFloat(),
            invert = json.optBoolean("invert", false)
        )
    }

    private fun bezierMaskToJson(m: BezierMaskConfig): JSONObject = JSONObject().apply {
        put("enabled", m.enabled)
        put("isClosed", m.isClosed)
        put("invert", m.invert)
        put("feather", m.feather.toDouble())
        put("points", JSONArray().apply {
            m.points.forEach { pt ->
                put(JSONObject().apply { put("x", pt.x.toDouble()); put("y", pt.y.toDouble()) })
            }
        })
    }

    private fun jsonToBezierMask(json: JSONObject?): BezierMaskConfig {
        if (json == null) return BezierMaskConfig()
        val ptsArr = json.optJSONArray("points")
        val pts = if (ptsArr != null && ptsArr.length() >= 3) {
            buildList {
                for (i in 0 until ptsArr.length()) {
                    val o = ptsArr.optJSONObject(i) ?: continue
                    add(StrokePoint(o.optDouble("x", 0.5).toFloat(), o.optDouble("y", 0.5).toFloat()))
                }
            }
        } else BezierMaskConfig().points
        return BezierMaskConfig(
            enabled = json.optBoolean("enabled", false),
            points = pts.ifEmpty { BezierMaskConfig().points },
            isClosed = json.optBoolean("isClosed", true),
            invert = json.optBoolean("invert", false),
            feather = json.optDouble("feather", 0.04).toFloat()
        )
    }

    private fun rasterMaskToJson(m: RasterMaskConfig): JSONObject = JSONObject().apply {
        put("enabled", m.enabled)
        m.maskPath?.let { put("maskPath", it) }
        put("invert", m.invert)
        put("version", m.version)
    }

    private fun jsonToRasterMask(json: JSONObject?): RasterMaskConfig {
        if (json == null) return RasterMaskConfig()
        return RasterMaskConfig(
            enabled = json.optBoolean("enabled", false),
            maskPath = if (json.has("maskPath")) json.optString("maskPath").takeIf { it.isNotBlank() } else null,
            invert = json.optBoolean("invert", false),
            version = json.optInt("version", 0)
        )
    }

    private fun effectsToJson(e: GlobalEffects): JSONObject = JSONObject().apply {
        put("proAdjustments", proAdjToJson(e.proAdjustments))
        put("vignetteEnabled", e.vignetteEnabled)
        put("vignetteIntensity", e.vignetteIntensity.toDouble())
        put("vignetteRadius", e.vignetteRadius.toDouble())
        put("vignetteFeather", e.vignetteFeather.toDouble())
        put("noiseEnabled", e.noiseEnabled)
        put("noiseIntensity", e.noiseIntensity.toDouble())
        put("noiseSize", e.noiseSize.toDouble())
        put("stripesEnabled", e.stripesEnabled)
        put("stripesIntensity", e.stripesIntensity.toDouble())
        put("stripesSpacing", e.stripesSpacing.toDouble())
        put("stripesAngle", e.stripesAngle.toDouble())
        put("canvasRotation", e.canvasRotation.toDouble())
        put("blurEnabled", e.blurEnabled)
        put("blurType", e.blurType.name)
        put("blurRadius", e.blurRadius.toDouble())
        put("blurSecondary", e.blurSecondary.toDouble())
        put("blurAngle", e.blurAngle.toDouble())
        put("blurCenterX", e.blurCenterX.toDouble())
        put("blurCenterY", e.blurCenterY.toDouble())
        put("blurRadialZoom", e.blurRadialZoom)
        put("glassEnabled", e.glassEnabled)
        put("glassType", e.glassType.name)
        put("glassRefraction", e.glassRefraction.toDouble())
        put("glassFrost", e.glassFrost.toDouble())
        put("glassGloss", e.glassGloss.toDouble())
        put("glassDispersion", e.glassDispersion.toDouble())
        put("glassTintColor", e.glassTintColor)
        put("glassTintOpacity", e.glassTintOpacity.toDouble())
        put("glassScale", e.glassScale.toDouble())
        put("glassAngle", e.glassAngle.toDouble())
        put("glowEnabled", e.glowEnabled)
        put("glowRadius", e.glowRadius.toDouble())
        put("glowIntensity", e.glowIntensity.toDouble())
        put("chromaticEnabled", e.chromaticEnabled)
        put("chromaticShift", e.chromaticShift.toDouble())
        put("chromaticAngle", e.chromaticAngle.toDouble())
        put("filterBrushEnabled", e.filterBrushEnabled)
        e.filterBrushMaskPath?.let { put("filterBrushMaskPath", it) }
        put("filterBrushMaskVersion", e.filterBrushMaskVersion)
    }

    private fun jsonToEffects(json: JSONObject): GlobalEffects = GlobalEffects(
        proAdjustments = jsonToProAdj(json.optJSONObject("proAdjustments")),
        vignetteEnabled = json.optBoolean("vignetteEnabled", false),
        vignetteIntensity = json.optDouble("vignetteIntensity", 0.45).toFloat(),
        vignetteRadius = json.optDouble("vignetteRadius", 0.72).toFloat(),
        vignetteFeather = json.optDouble("vignetteFeather", 50.0).toFloat(),
        noiseEnabled = json.optBoolean("noiseEnabled", false),
        noiseIntensity = json.optDouble("noiseIntensity", 0.18).toFloat(),
        noiseSize = json.optDouble("noiseSize", 25.0).toFloat(),
        stripesEnabled = json.optBoolean("stripesEnabled", false),
        stripesIntensity = json.optDouble("stripesIntensity", 0.20).toFloat(),
        stripesSpacing = json.optDouble("stripesSpacing", 14.0).toFloat(),
        stripesAngle = json.optDouble("stripesAngle", 0.0).toFloat(),
        canvasRotation = json.optDouble("canvasRotation", 0.0).toFloat(),
        blurEnabled = json.optBoolean("blurEnabled", false),
        blurType = runCatching { PhotoshopFilterType.valueOf(json.optString("blurType", "GAUSSIAN_BLUR")) }
            .getOrDefault(PhotoshopFilterType.GAUSSIAN_BLUR),
        blurRadius = json.optDouble("blurRadius", 24.0).toFloat(),
        blurSecondary = json.optDouble("blurSecondary", 100.0).toFloat(),
        blurAngle = json.optDouble("blurAngle", 0.0).toFloat(),
        blurCenterX = json.optDouble("blurCenterX", 50.0).toFloat(),
        blurCenterY = json.optDouble("blurCenterY", 50.0).toFloat(),
        blurRadialZoom = json.optBoolean("blurRadialZoom", true),
        glassEnabled = json.optBoolean("glassEnabled", false),
        glassType = runCatching { PhotoshopFilterType.valueOf(json.optString("glassType", "LIQUID_GLASS")) }
            .getOrDefault(PhotoshopFilterType.LIQUID_GLASS),
        glassRefraction = json.optDouble("glassRefraction", 58.0).toFloat(),
        glassFrost = json.optDouble("glassFrost", 18.0).toFloat(),
        glassGloss = json.optDouble("glassGloss", 58.0).toFloat(),
        glassDispersion = json.optDouble("glassDispersion", 28.0).toFloat(),
        glassTintColor = json.optInt("glassTintColor", 0xFFFFFFFF.toInt()),
        glassTintOpacity = json.optDouble("glassTintOpacity", 16.0).toFloat(),
        glassScale = json.optDouble("glassScale", 36.0).toFloat(),
        glassAngle = json.optDouble("glassAngle", 0.0).toFloat(),
        glowEnabled = json.optBoolean("glowEnabled", false),
        glowRadius = json.optDouble("glowRadius", 32.0).toFloat(),
        glowIntensity = json.optDouble("glowIntensity", 55.0).toFloat(),
        chromaticEnabled = json.optBoolean("chromaticEnabled", false),
        chromaticShift = json.optDouble("chromaticShift", 18.0).toFloat(),
        chromaticAngle = json.optDouble("chromaticAngle", 15.0).toFloat(),
        filterBrushEnabled = json.optBoolean("filterBrushEnabled", false),
        filterBrushMaskPath = if (json.has("filterBrushMaskPath")) json.optString("filterBrushMaskPath").takeIf { it.isNotBlank() } else null,
        filterBrushMaskVersion = json.optInt("filterBrushMaskVersion", 0)
    )

    internal fun layerToJson(layer: CanvasLayer): JSONObject = JSONObject().apply {
        put("id", layer.id)
        put("name", layer.name)
        put("x", layer.x.toDouble()); put("y", layer.y.toDouble())
        put("width", layer.width.toDouble()); put("height", layer.height.toDouble())
        put("scaleX", layer.scaleX.toDouble()); put("scaleY", layer.scaleY.toDouble())
        put("rotation", layer.rotation.toDouble())
        put("opacity", layer.opacity.toDouble())
        put("isVisible", layer.isVisible); put("isLocked", layer.isLocked)
        put("rotateX", layer.rotateX.toDouble()); put("rotateY", layer.rotateY.toDouble())
        put("perspectiveX", layer.perspectiveX.toDouble()); put("perspectiveY", layer.perspectiveY.toDouble())
        put("perspective", JSONObject().apply {
            put("enabled", layer.perspective.enabled)
            put("tlX", layer.perspective.tlX.toDouble()); put("tlY", layer.perspective.tlY.toDouble())
            put("trX", layer.perspective.trX.toDouble()); put("trY", layer.perspective.trY.toDouble())
            put("brX", layer.perspective.brX.toDouble()); put("brY", layer.perspective.brY.toDouble())
            put("blX", layer.perspective.blX.toDouble()); put("blY", layer.perspective.blY.toDouble())
            put("mode", layer.perspective.mode.name)
            if (layer.perspective.meshPoints.size == 32) {
                put("meshPoints", JSONArray().apply { layer.perspective.meshPoints.forEach { put(it.toDouble()) } })
            }
        })
        put("shadow", shadowToJson(layer.shadow))
        put("stroke", strokeToJson(layer.stroke))
        put("emboss", JSONObject().apply {
            put("enabled", layer.emboss.enabled)
            put("lightAngle", layer.emboss.lightAngle.toDouble())
            put("intensity", layer.emboss.intensity.toDouble())
            put("ambient", layer.emboss.ambient.toDouble())
            put("specular", layer.emboss.specular.toDouble())
            put("bevel", layer.emboss.bevel.toDouble())
        })
        put("isClippedToBelow", layer.isClippedToBelow)
        put("blendMode", layer.blendMode.name)
        layer.parentGroupId?.let { put("parentGroupId", it) }
        layer.linkUrl?.takeIf { it.isNotBlank() }?.let { put("linkUrl", it) }
        if (layer.clipPanX != 0f) put("clipPanX", layer.clipPanX.toDouble())
        if (layer.clipPanY != 0f) put("clipPanY", layer.clipPanY.toDouble())
        if (layer.clipZoom != 1f) put("clipZoom", layer.clipZoom.toDouble())
        if (layer.animEntrance != LayerAnimationType.NONE) put("animEntrance", layer.animEntrance.name)
        if (layer.animDurationMs != 600) put("animDurationMs", layer.animDurationMs)
        if (layer.animDelayMs != 0) put("animDelayMs", layer.animDelayMs)

        when (layer) {
            is TextLayer -> {
                put("type", "text")
                put("text", layer.text)
                put("fontKey", layer.fontKey)
                put("fontSize", layer.fontSize.toDouble())
                put("color", layer.color)
                layer.gradient?.let { put("gradient", gradientToJson(it)) }
                put("isBold", layer.isBold); put("isItalic", layer.isItalic)
                put("fontWeight", layer.fontWeight)
                put("isUnderline", layer.isUnderline); put("isStrikethrough", layer.isStrikethrough)
                put("alignment", layer.alignment.name)
                put("verticalAlignment", layer.verticalAlignment.name)
                put("textDirection", layer.textDirection.name)
                put("isVerticalText", layer.isVerticalText)
                put("kerningMode", layer.kerningMode.name)
                put("kerningValue", layer.kerningValue.toDouble())
                put("autoLeading", layer.autoLeading)
                put("horizontalScale", layer.horizontalScale.toDouble())
                put("verticalScale", layer.verticalScale.toDouble())
                put("baselineShift", layer.baselineShift.toDouble())
                put("allCaps", layer.allCaps)
                put("smallCaps", layer.smallCaps)
                put("isSuperscript", layer.isSuperscript)
                put("isSubscript", layer.isSubscript)
                put("ligaturesEnabled", layer.ligaturesEnabled)
                put("stylisticAlternates", layer.stylisticAlternates)
                put("ordinalsEnabled", layer.ordinalsEnabled)
                put("fractionsEnabled", layer.fractionsEnabled)
                put("contextualAlternates", layer.contextualAlternates)
                put("discretionaryLigatures", layer.discretionaryLigatures)
                put("swashEnabled", layer.swashEnabled)
                put("titlingAlternates", layer.titlingAlternates)
                put("fauxBold", layer.fauxBold)
                put("fauxItalic", layer.fauxItalic)
                put("paddingH", layer.paddingH.toDouble())
                put("paddingV", layer.paddingV.toDouble())
                put("antiAliasMode", layer.antiAliasMode.name)
                put("lineSpacing", layer.lineSpacing.toDouble())
                put("letterSpacing", layer.letterSpacing.toDouble())
                put("indentLeft", layer.indentLeft.toDouble())
                put("indentRight", layer.indentRight.toDouble())
                put("indentFirstLine", layer.indentFirstLine.toDouble())
                put("spaceBefore", layer.spaceBefore.toDouble())
                put("spaceAfter", layer.spaceAfter.toDouble())
                put("hyphenate", layer.hyphenate)
                put("hangingIndent", layer.hangingIndent.toDouble())
                put("listStyle", layer.listStyle.name)
                put("dropCapEnabled", layer.dropCapEnabled)
                put("dropCapLines", layer.dropCapLines)
                put("dropCapChars", layer.dropCapChars)
                put("dropCapGap", layer.dropCapGap.toDouble())
                layer.dropCapColor?.let { put("dropCapColor", it) }
                layer.dropCapFontKey?.let { put("dropCapFontKey", it) }
                put("textWrapOptIn", layer.textWrapOptIn)
                put("textWrapMargin", layer.textWrapMargin.toDouble())
                put("innerShadow", shadowToJson(layer.innerShadow))
                put("curveAngle", layer.curveAngle.toDouble())
                put("depth3d", layer.depth3d.toDouble())
                put("is3dTextEnabled", layer.is3dTextEnabled)
                put("is3dOblique", layer.is3dOblique)
                put("obliqueAngle3d", layer.obliqueAngle3d.toDouble())
                put("darken3d", layer.darken3d.toDouble())
                put("color3dMode", layer.color3dMode)
                put("color3d", layer.color3d)
                layer.gradient3d?.let { put("gradient3d", gradientToJson(it)) }
                put("rotate3dX", layer.rotate3dX.toDouble())
                put("rotate3dY", layer.rotate3dY.toDouble())
                put("rotate3dZ", layer.rotate3dZ.toDouble())
                put("light3dEnabled", layer.light3dEnabled)
                put("light3dAngle", layer.light3dAngle.toDouble())
                put("light3dIntensity", layer.light3dIntensity.toDouble())
                put("light3dShadow", layer.light3dShadow.toDouble())
                put("light3dSpecular", layer.light3dSpecular.toDouble())
                put("shadow3dEnabled", layer.shadow3dEnabled)
                put("shadow3dColor", layer.shadow3dColor)
                put("shadow3dOpacity", layer.shadow3dOpacity.toDouble())
                put("shadow3dBlur", layer.shadow3dBlur.toDouble())
                put("shadow3dExpand", layer.shadow3dExpand.toDouble())
                put("reflectionEnabled", layer.reflectionEnabled)
                put("reflectionOpacity", layer.reflectionOpacity.toDouble())
                put("reflectionOffsetY", layer.reflectionOffsetY.toDouble())
                put("shapeMask", shapeMaskToJson(layer.shapeMask))
                put("bezierMask", bezierMaskToJson(layer.bezierMask))
                put("rasterMask", rasterMaskToJson(layer.rasterMask))
                put("paddingLeft", layer.paddingLeft.toDouble())
                put("paddingRight", layer.paddingRight.toDouble())
                put("paddingTop", layer.paddingTop.toDouble())
                put("paddingBottom", layer.paddingBottom.toDouble())
                layer.textBgColor?.let { put("textBgColor", it) }
                layer.textBgGradient?.let { put("textBgGradient", gradientToJson(it)) }
                put("textBgRadius", layer.textBgRadius.toDouble())
                layer.texturePath?.let { put("texturePath", it) }
                put("textureScale", layer.textureScale.toDouble())
                put("textureMaintainRatio", layer.textureMaintainRatio)
                if (layer.psFilter.isActive()) put("psFilter", psFilterToJson(layer.psFilter))
                if (!layer.adjustments.isIdentity()) put("proAdjustments", proAdjToJson(layer.adjustments))
                if (layer.textPathPreset != TextPathPreset.NONE) put("textPathPreset", layer.textPathPreset.name)
                if (layer.textPathIntensity != 50f) put("textPathIntensity", layer.textPathIntensity.toDouble())
                if (layer.textPathOffset != 0f) put("textPathOffset", layer.textPathOffset.toDouble())
                if (layer.autoFitBox) put("autoFitBox", true)
                if (layer.wrapOutActive) put("wrapOutActive", true)
                if (layer.wrapOutSide != WrapOutSide.BOTH) put("wrapOutSide", layer.wrapOutSide.name)
                if (layer.wrapOutContour != WrapOutContour.ALPHA) put("wrapOutContour", layer.wrapOutContour.name)
                if (layer.wrapInEnabled) put("wrapInEnabled", true)
                if (layer.wrapInShape != WrapInShapeType.CIRCLE) put("wrapInShape", layer.wrapInShape.name)
                layer.wrapInTargetLayerId?.let { put("wrapInTargetLayerId", it) }
                if (layer.wrapInPadding != 16f) put("wrapInPadding", layer.wrapInPadding.toDouble())
                if (!layer.wrapInShowBorder) put("wrapInShowBorder", false)
                if (layer.wrapInBorderColor != 0xFFFFFFFF.toInt()) put("wrapInBorderColor", layer.wrapInBorderColor)
                if (layer.wrapInBorderWidth != 2.5f) put("wrapInBorderWidth", layer.wrapInBorderWidth.toDouble())
                if (layer.columnCount != 1) put("columnCount", layer.columnCount)
                if (layer.columnGap != 24f) put("columnGap", layer.columnGap.toDouble())
                if (layer.columnDivider) put("columnDivider", true)
                if (layer.balanceColumns) put("balanceColumns", true)
                if (layer.areaHeight > 0f) put("areaHeight", layer.areaHeight.toDouble())
                if (layer.colorSpans.isNotEmpty()) {
                    put("colorSpans", JSONArray().apply {
                        layer.colorSpans.forEach { sp ->
                            put(JSONObject().apply {
                                put("start", sp.start); put("end", sp.end)
                                sp.color?.let { put("color", it) }
                                sp.gradient?.let { put("gradient", gradientToJson(it)) }
                            })
                        }
                    })
                }
                if (layer.fontSpans.isNotEmpty()) {
                    put("fontSpans", JSONArray().apply {
                        layer.fontSpans.forEach { fp ->
                            put(JSONObject().apply {
                                put("start", fp.start); put("end", fp.end); put("fontKey", fp.fontKey)
                            })
                        }
                    })
                }
            }
            is ImageLayer -> {
                put("type", "image")
                put("imagePath", layer.imagePath)
                put("cropLeft", layer.cropRect.left.toDouble())
                put("cropTop", layer.cropRect.top.toDouble())
                put("cropRight", layer.cropRect.right.toDouble())
                put("cropBottom", layer.cropRect.bottom.toDouble())
                put("cornerRadius", layer.cornerRadius.toDouble())
                layer.colorOverlay?.let { put("colorOverlay", it) }
                layer.colorOverlayGradient?.let { put("colorOverlayGradient", gradientToJson(it)) }
                put("colorOverlayAlpha", layer.colorOverlayAlpha.toDouble())
                put("textureMaintainRatio", layer.textureMaintainRatio)
                put("proAdjustments", proAdjToJson(layer.adjustments))
                put("innerShadow", shadowToJson(layer.innerShadow))
                put("shapeMask", shapeMaskToJson(layer.shapeMask))
                put("bezierMask", bezierMaskToJson(layer.bezierMask))
                put("rasterMask", rasterMaskToJson(layer.rasterMask))
                put("eraseColorEnabled", layer.eraseColorEnabled)
                put("eraseColorRules", JSONArray().apply {
                    layer.eraseColorRules.forEach { r ->
                        put(JSONObject().apply {
                            put("color", r.color); put("tol", r.tolerance.toDouble()); put("sm", r.smoothEdges.toDouble())
                        })
                    }
                })
                layer.texturePath?.let { put("texturePath", it) }
                put("textureScale", layer.textureScale.toDouble())
                if (layer.psFilter.isActive()) put("psFilter", psFilterToJson(layer.psFilter))
                put("layer3d", layer3DToJson(layer.layer3d))
                put("textWrapMode", layer.textWrapMode.name)
                put("textWrapMargin", layer.textWrapMargin.toDouble())
                if (layer.inShapeText.enabled || layer.flowGroupId != null) put("inShapeText", inShapeTextToJson(layer.inShapeText))
                layer.flowGroupId?.let { put("flowGroupId", it) }
                if (layer.flowOrder != 0) put("flowOrder", layer.flowOrder)
            }
            is ShapeLayer -> {
                put("type", "shape")
                put("shapeType", layer.shapeType.name)
                put("fillColor", layer.fillColor)
                layer.fillGradient?.let { put("fillGradient", gradientToJson(it)) }
                put("fillOpacity", layer.fillOpacity.toDouble())
                put("strokeOpacity", layer.strokeOpacity.toDouble())
                put("strokeBlurRadius", layer.strokeBlurRadius.toDouble())
                layer.strokeGradient?.let { put("strokeGradient", gradientToJson(it)) }
                put("strokeCapMode", layer.strokeCapMode)
                put("cornerRadius", layer.cornerRadius.toDouble())
                layer.cornerRadiusPercent?.let { put("cornerRadiusPercent", it.toDouble()) }
                put("depth3d", layer.depth3d.toDouble())
                put("innerShadow", shadowToJson(layer.innerShadow))
                layer.texturePath?.let { put("texturePath", it) }
                put("textureScale", layer.textureScale.toDouble())
                put("textureMaintainRatio", layer.textureMaintainRatio)
                if (layer.psFilter.isActive()) put("psFilter", psFilterToJson(layer.psFilter))
                if (!layer.adjustments.isIdentity()) put("proAdjustments", proAdjToJson(layer.adjustments))
                put("shapeMask", shapeMaskToJson(layer.shapeMask))
                put("bezierMask", bezierMaskToJson(layer.bezierMask))
                put("rasterMask", rasterMaskToJson(layer.rasterMask))
                put("layer3d", layer3DToJson(layer.layer3d))
                put("textWrapMode", layer.textWrapMode.name)
                put("textWrapMargin", layer.textWrapMargin.toDouble())
                if (layer.inShapeText.enabled || layer.flowGroupId != null) put("inShapeText", inShapeTextToJson(layer.inShapeText))
                layer.flowGroupId?.let { put("flowGroupId", it) }
                if (layer.flowOrder != 0) put("flowOrder", layer.flowOrder)
            }
            is DrawingLayer -> {
                put("type", "drawing")
                put("strokes", JSONArray().apply {
                    layer.strokes.forEach { s ->
                        put(JSONObject().apply {
                            put("color", s.color)
                            put("width", s.width.toDouble())
                            put("isEraser", s.isEraser)
                            put("smoothness", s.smoothness.toDouble())
                            put("fillInside", s.fillInside)
                            put("isDashed", s.isDashed)
                            put("isNeon", s.isNeon)
                            put("neonRadius", s.neonRadius.toDouble())
                            put("points", JSONArray().apply {
                                s.points.forEach { pt ->
                                    put(JSONObject().apply {
                                        put("x", pt.x.toDouble()); put("y", pt.y.toDouble())
                                    })
                                }
                            })
                        })
                    }
                })
                writeUniversalLayerProps(this, layer)
            }
            is BezierLayer -> {
                put("type", "bezier")
                put("isClosed", layer.isClosed)
                put("fillColor", layer.fillColor)
                layer.fillGradient?.let { put("fillGradient", gradientToJson(it)) }
                put("fillEnabled", layer.fillEnabled)
                put("textOnPathEnabled", layer.textOnPathEnabled)
                put("pathText", layer.pathText)
                put("pathFontKey", layer.pathFontKey)
                put("pathTextSize", layer.pathTextSize.toDouble())
                put("pathTextColor", layer.pathTextColor)
                put("pathLetterSpacing", layer.pathLetterSpacing.toDouble())
                put("pathHOffset", layer.pathHOffset.toDouble())
                put("pathVOffset", layer.pathVOffset.toDouble())
                put("pathReverse", layer.pathReverse)
                put("pathRibbonWidth", layer.pathRibbonWidth.toDouble())
                put("pathTextBold", layer.pathTextBold)
                put("pathTextItalic", layer.pathTextItalic)
                put("pathShowRibbon", layer.pathShowRibbon)
                layer.pathRibbonColor?.let { put("pathRibbonColor", it) }
                put("pathTextInsideClosed", layer.pathTextInsideClosed)
                if (layer.textWrapMode != TextWrapMode.NONE) put("textWrapMode", layer.textWrapMode.name)
                put("textWrapMargin", layer.textWrapMargin.toDouble())
                if (layer.inShapeText.enabled || layer.flowGroupId != null) put("inShapeText", inShapeTextToJson(layer.inShapeText))
                layer.flowGroupId?.let { put("flowGroupId", it) }
                if (layer.flowOrder != 0) put("flowOrder", layer.flowOrder)
                put("nodes", JSONArray().apply {
                    layer.nodes.forEach { n ->
                        put(JSONObject().apply {
                            put("x", n.x.toDouble()); put("y", n.y.toDouble())
                            put("c1x", n.c1x.toDouble()); put("c1y", n.c1y.toDouble())
                            put("c2x", n.c2x.toDouble()); put("c2y", n.c2y.toDouble())
                            put("isSmooth", n.isSmooth)
                        })
                    }
                })
                writeUniversalLayerProps(this, layer)
            }
            is ArrowLayer -> {
                put("type", "arrow")
                put("headStyle", layer.headStyle.name)
                put("tailStyle", layer.tailStyle.name)
                put("headSize", layer.headSize.toDouble())
                put("shaftThickness", layer.shaftThickness.toDouble())
                put("fillColor", layer.fillColor)
                layer.fillGradient?.let { put("fillGradient", gradientToJson(it)) }
                writeUniversalLayerProps(this, layer)
            }
            is VectorLayer -> {
                put("type", "vector")
                put("sourceWidth", layer.sourceWidth.toDouble())
                put("sourceHeight", layer.sourceHeight.toDouble())
                put("shapeMask", shapeMaskToJson(layer.shapeMask))
                put("bezierMask", bezierMaskToJson(layer.bezierMask))
                put("rasterMask", rasterMaskToJson(layer.rasterMask))
                layer.fillColorOverride?.let { put("fillColorOverride", it) }
                put("paths", JSONArray().apply {
                    layer.paths.forEach { vp ->
                        put(JSONObject().apply {
                            put("d", vp.svgPathData)
                            put("fill", vp.fillColor)
                            vp.strokeColor?.let { put("stroke", it) }
                            put("sw", vp.strokeWidth.toDouble())
                            put("eo", vp.useEvenOdd)
                        })
                    }
                })
                writeUniversalLayerProps(this, layer)
            }
            is GroupLayer -> {
                put("type", "group")
                put("isExpanded", layer.isExpanded)
                writeUniversalLayerProps(this, layer)
            }
        }
    }

    private fun writeUniversalLayerProps(obj: JSONObject, layer: CanvasLayer) {
        val colorOv: Int?
        val colorOvGrad: GradientConfig?
        val colorOvAlpha: Float
        val adj: ProAdjustments
        val innerSh: ShadowConfig
        val eraseEn: Boolean
        val eraseRules: List<EraseColorRule>
        val texPath: String?
        val texScale: Float
        val texMaintain: Boolean
        val flt: PhotoshopFilterConfig
        val l3d: Layer3DConfig
        val sMask: ShapeMaskConfig?
        val bMask: BezierMaskConfig?
        val rMask: RasterMaskConfig?
        when (layer) {
            is DrawingLayer -> {
                colorOv = layer.colorOverlay; colorOvGrad = layer.colorOverlayGradient; colorOvAlpha = layer.colorOverlayAlpha
                adj = layer.adjustments; innerSh = layer.innerShadow; eraseEn = layer.eraseColorEnabled; eraseRules = layer.eraseColorRules
                texPath = layer.texturePath; texScale = layer.textureScale; texMaintain = layer.textureMaintainRatio
                flt = layer.psFilter; l3d = layer.layer3d; sMask = layer.shapeMask; bMask = layer.bezierMask; rMask = layer.rasterMask
            }
            is BezierLayer -> {
                colorOv = layer.colorOverlay; colorOvGrad = layer.colorOverlayGradient; colorOvAlpha = layer.colorOverlayAlpha
                adj = layer.adjustments; innerSh = layer.innerShadow; eraseEn = layer.eraseColorEnabled; eraseRules = layer.eraseColorRules
                texPath = layer.texturePath; texScale = layer.textureScale; texMaintain = layer.textureMaintainRatio
                flt = layer.psFilter; l3d = layer.layer3d; sMask = layer.shapeMask; bMask = layer.bezierMask; rMask = layer.rasterMask
            }
            is ArrowLayer -> {
                colorOv = layer.colorOverlay; colorOvGrad = layer.colorOverlayGradient; colorOvAlpha = layer.colorOverlayAlpha
                adj = layer.adjustments; innerSh = layer.innerShadow; eraseEn = layer.eraseColorEnabled; eraseRules = layer.eraseColorRules
                texPath = layer.texturePath; texScale = layer.textureScale; texMaintain = layer.textureMaintainRatio
                flt = layer.psFilter; l3d = layer.layer3d; sMask = layer.shapeMask; bMask = layer.bezierMask; rMask = layer.rasterMask
            }
            is VectorLayer -> {
                colorOv = layer.colorOverlay; colorOvGrad = layer.colorOverlayGradient; colorOvAlpha = layer.colorOverlayAlpha
                adj = layer.adjustments; innerSh = layer.innerShadow; eraseEn = layer.eraseColorEnabled; eraseRules = layer.eraseColorRules
                texPath = layer.texturePath; texScale = layer.textureScale; texMaintain = layer.textureMaintainRatio
                flt = layer.psFilter; l3d = layer.layer3d; sMask = null; bMask = null; rMask = null
            }
            is GroupLayer -> {
                colorOv = layer.colorOverlay; colorOvGrad = layer.colorOverlayGradient; colorOvAlpha = layer.colorOverlayAlpha
                adj = layer.adjustments; innerSh = layer.innerShadow; eraseEn = layer.eraseColorEnabled; eraseRules = layer.eraseColorRules
                texPath = layer.texturePath; texScale = layer.textureScale; texMaintain = layer.textureMaintainRatio
                flt = layer.psFilter; l3d = layer.layer3d; sMask = null; bMask = null; rMask = null
            }
            else -> return
        }
        colorOv?.let { obj.put("colorOverlay", it) }
        colorOvGrad?.let { obj.put("colorOverlayGradient", gradientToJson(it)) }
        if (colorOvAlpha != 1f) obj.put("colorOverlayAlpha", colorOvAlpha.toDouble())
        if (!adj.isIdentity()) obj.put("proAdjustments", proAdjToJson(adj))
        if (innerSh.enabled) obj.put("innerShadow", shadowToJson(innerSh))
        if (eraseEn) {
            obj.put("eraseColorEnabled", true)
            obj.put("eraseColorRules", JSONArray().apply {
                eraseRules.forEach { r ->
                    put(JSONObject().apply { put("color", r.color); put("tol", r.tolerance.toDouble()); put("sm", r.smoothEdges.toDouble()) })
                }
            })
        }
        texPath?.let { obj.put("texturePath", it) }
        if (texScale != 1f) obj.put("textureScale", texScale.toDouble())
        if (!texMaintain) obj.put("textureMaintainRatio", false)
        if (flt.isActive()) obj.put("psFilter", psFilterToJson(flt))
        if (l3d.enabled) obj.put("layer3d", layer3DToJson(l3d))
        sMask?.let { obj.put("shapeMask", shapeMaskToJson(it)) }
        bMask?.let { obj.put("bezierMask", bezierMaskToJson(it)) }
        rMask?.let { obj.put("rasterMask", rasterMaskToJson(it)) }
    }

    private fun inShapeTextToJson(cfg: ShapeInTextConfig): JSONObject = JSONObject().apply {
        put("enabled", cfg.enabled)
        put("text", cfg.text)
        put("fontKey", cfg.fontKey)
        put("fontSize", cfg.fontSize.toDouble())
        put("color", cfg.color)
        cfg.gradient?.let { put("gradient", gradientToJson(it)) }
        put("isBold", cfg.isBold)
        put("isItalic", cfg.isItalic)
        put("alignment", cfg.alignment.name)
        put("textDirection", cfg.textDirection.name)
        put("lineSpacing", cfg.lineSpacing.toDouble())
        put("letterSpacing", cfg.letterSpacing.toDouble())
        put("innerPadding", cfg.innerPadding.toDouble())
        put("showShape", cfg.showShape)
        if (cfg.fontSpans.isNotEmpty()) {
            put("fontSpans", JSONArray().apply {
                cfg.fontSpans.forEach { fp ->
                    put(JSONObject().apply {
                        put("start", fp.start); put("end", fp.end); put("fontKey", fp.fontKey)
                    })
                }
            })
        }
        if (cfg.colorSpans.isNotEmpty()) {
            put("colorSpans", JSONArray().apply {
                cfg.colorSpans.forEach { cp ->
                    put(JSONObject().apply {
                        put("start", cp.start); put("end", cp.end)
                        cp.color?.let { put("color", it) }
                        cp.gradient?.let { put("gradient", gradientToJson(it)) }
                    })
                }
            })
        }
        if (cfg.shadow.enabled) put("shadow", shadowToJson(cfg.shadow))
        if (cfg.stroke.enabled) put("stroke", strokeToJson(cfg.stroke))
    }

    private fun jsonToInShapeText(json: JSONObject?): ShapeInTextConfig {
        if (json == null) return ShapeInTextConfig()
        val fSpans = json.optJSONArray("fontSpans")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val fk = o.optString("fontKey", "")
                    if (fk.isNotBlank()) add(TextFontSpan(o.optInt("start", 0), o.optInt("end", 0), fk))
                }
            }
        } ?: emptyList()
        val cSpans = json.optJSONArray("colorSpans")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        TextColorSpan(
                            start = o.optInt("start", 0),
                            end = o.optInt("end", 0),
                            color = if (o.has("color")) o.optInt("color") else null,
                            gradient = o.optJSONObject("gradient")?.let { jsonToGradient(it) }
                        )
                    )
                }
            }
        } ?: emptyList()
        return ShapeInTextConfig(
            enabled = json.optBoolean("enabled", false),
            text = json.optString("text", ShapeInTextConfig().text),
            fontKey = json.optString("fontKey", "system:sans-regular"),
            fontSize = json.optDouble("fontSize", 26.0).toFloat(),
            color = json.optInt("color", 0xFFFFFFFF.toInt()),
            gradient = json.optJSONObject("gradient")?.let { jsonToGradient(it) },
            isBold = json.optBoolean("isBold", false),
            isItalic = json.optBoolean("isItalic", false),
            alignment = runCatching { TextAlignMode.valueOf(json.optString("alignment", "LEFT")) }.getOrDefault(TextAlignMode.LEFT),
            textDirection = runCatching { TextDirectionMode.valueOf(json.optString("textDirection", "AUTO")) }.getOrDefault(TextDirectionMode.AUTO),
            lineSpacing = json.optDouble("lineSpacing", 1.18).toFloat(),
            letterSpacing = json.optDouble("letterSpacing", 0.0).toFloat(),
            innerPadding = json.optDouble("innerPadding", 18.0).toFloat(),
            showShape = json.optBoolean("showShape", true),
            fontSpans = fSpans,
            colorSpans = cSpans,
            shadow = jsonToShadow(json.optJSONObject("shadow")),
            stroke = jsonToStroke(json.optJSONObject("stroke"))
        )
    }

    private fun psFilterToJson(f: PhotoshopFilterConfig): JSONObject = JSONObject().apply {
        f.filterType?.let { put("filterType", it.name) }
        put("param1", f.param1.toDouble())
        put("param2", f.param2.toDouble())
        put("param3", f.param3.toDouble())
        put("param4", f.param4.toDouble())
        put("angleDeg", f.angleDeg.toDouble())
        put("scaleVal", f.scaleVal.toDouble())
        put("tintColor", f.tintColor)
        put("tintOpacity", f.tintOpacity.toDouble())
        put("radialZoom", f.radialZoom)
        put("brushMaskEnabled", f.brushMaskEnabled)
        f.brushMaskPath?.let { put("brushMaskPath", it) }
        put("brushMaskVersion", f.brushMaskVersion)
        if (f.focusWindowMode != 0) {
            put("focusWindowMode", f.focusWindowMode)
            put("focusWindowX", f.focusWindowX.toDouble())
            put("focusWindowY", f.focusWindowY.toDouble())
            put("focusWindowW", f.focusWindowW.toDouble())
            put("focusWindowH", f.focusWindowH.toDouble())
            put("focusWindowFeather", f.focusWindowFeather.toDouble())
        }
        if (f.stack.isNotEmpty()) {
            put("stack", JSONArray().apply {
                f.stack.forEach { st ->
                    put(JSONObject().apply {
                        put("filterType", st.filterType.name)
                        put("param1", st.param1.toDouble())
                        put("param2", st.param2.toDouble())
                        put("param3", st.param3.toDouble())
                        put("param4", st.param4.toDouble())
                        put("angleDeg", st.angleDeg.toDouble())
                        put("scaleVal", st.scaleVal.toDouble())
                        put("tintColor", st.tintColor)
                        put("tintOpacity", st.tintOpacity.toDouble())
                        put("radialZoom", st.radialZoom)
                        if (st.focusWindowMode != 0) {
                            put("focusWindowMode", st.focusWindowMode)
                            put("focusWindowX", st.focusWindowX.toDouble())
                            put("focusWindowY", st.focusWindowY.toDouble())
                            put("focusWindowW", st.focusWindowW.toDouble())
                            put("focusWindowH", st.focusWindowH.toDouble())
                            put("focusWindowFeather", st.focusWindowFeather.toDouble())
                        }
                    })
                }
            })
        }
        if (f.material3d.enabled) {
            put("material3d", JSONObject().apply {
                put("enabled", true)
                put("material", f.material3d.material.name)
                put("bevelDepth", f.material3d.bevelDepth.toDouble())
                put("extrusionDepth", f.material3d.extrusionDepth.toDouble())
                put("glossShine", f.material3d.glossShine.toDouble())
                put("textureScale", f.material3d.textureScale.toDouble())
                put("surfaceRoughness", f.material3d.surfaceRoughness.toDouble())
                put("lightAngle", f.material3d.lightAngle.toDouble())
                put("tintHueShift", f.material3d.tintHueShift.toDouble())
                put("preserveImageDetail", f.material3d.preserveImageDetail.toDouble())
            })
        }
        if (f.liquifyOps.isNotEmpty()) {
            put("liquifyOps", JSONArray().apply {
                f.liquifyOps.forEach { op ->
                    put(JSONObject().apply {
                        put("mode", op.mode)
                        put("nx", op.nx.toDouble())
                        put("ny", op.ny.toDouble())
                        put("dx", op.dx.toDouble())
                        put("dy", op.dy.toDouble())
                        put("r", op.radiusNorm.toDouble())
                        put("s", op.strength.toDouble())
                    })
                }
            })
        }
    }

    private fun jsonToPsFilter(json: JSONObject?): PhotoshopFilterConfig {
        if (json == null) return PhotoshopFilterConfig()
        val fType = if (json.has("filterType")) {
            runCatching { PhotoshopFilterType.valueOf(json.optString("filterType")) }.getOrNull()
        } else null
        val opsArr = json.optJSONArray("liquifyOps")
        val ops = if (opsArr != null) {
            buildList {
                for (i in 0 until opsArr.length()) {
                    val o = opsArr.optJSONObject(i) ?: continue
                    add(
                        LiquifyWarpOp(
                            mode = o.optInt("mode", 0),
                            nx = o.optDouble("nx", 0.5).toFloat(),
                            ny = o.optDouble("ny", 0.5).toFloat(),
                            dx = o.optDouble("dx", 0.0).toFloat(),
                            dy = o.optDouble("dy", 0.0).toFloat(),
                            radiusNorm = o.optDouble("r", 0.16).toFloat(),
                            strength = o.optDouble("s", 0.65).toFloat()
                        )
                    )
                }
            }
        } else emptyList()
        val stackArr = json.optJSONArray("stack")
        val stack = if (stackArr != null) {
            buildList {
                for (i in 0 until stackArr.length()) {
                    val o = stackArr.optJSONObject(i) ?: continue
                    val ft = runCatching { PhotoshopFilterType.valueOf(o.optString("filterType")) }.getOrNull() ?: continue
                    add(
                        FilterStackEntry(
                            filterType = ft,
                            param1 = o.optDouble("param1", ft.defaultP1.toDouble()).toFloat(),
                            param2 = o.optDouble("param2", ft.defaultP2.toDouble()).toFloat(),
                            param3 = o.optDouble("param3", 55.0).toFloat(),
                            param4 = o.optDouble("param4", 25.0).toFloat(),
                            angleDeg = o.optDouble("angleDeg", 0.0).toFloat(),
                            scaleVal = o.optDouble("scaleVal", 36.0).toFloat(),
                            tintColor = o.optInt("tintColor", 0xFFFFFFFF.toInt()),
                            tintOpacity = o.optDouble("tintOpacity", 16.0).toFloat(),
                            radialZoom = o.optBoolean("radialZoom", false),
                            focusWindowMode = o.optInt("focusWindowMode", 0),
                            focusWindowX = o.optDouble("focusWindowX", 0.5).toFloat().coerceIn(0f, 1f),
                            focusWindowY = o.optDouble("focusWindowY", 0.42).toFloat().coerceIn(0f, 1f),
                            focusWindowW = o.optDouble("focusWindowW", 0.72).toFloat().coerceIn(0.05f, 1f),
                            focusWindowH = o.optDouble("focusWindowH", 0.24).toFloat().coerceIn(0.05f, 1f),
                            focusWindowFeather = o.optDouble("focusWindowFeather", 18.0).toFloat().coerceIn(0f, 100f)
                        )
                    )
                }
            }
        } else emptyList()
        return PhotoshopFilterConfig(
            filterType = fType,
            param1 = json.optDouble("param1", 50.0).toFloat(),
            param2 = json.optDouble("param2", 50.0).toFloat(),
            param3 = json.optDouble("param3", 55.0).toFloat(),
            param4 = json.optDouble("param4", 25.0).toFloat(),
            angleDeg = json.optDouble("angleDeg", 0.0).toFloat(),
            scaleVal = json.optDouble("scaleVal", 36.0).toFloat(),
            tintColor = json.optInt("tintColor", 0xFFFFFFFF.toInt()),
            tintOpacity = json.optDouble("tintOpacity", 16.0).toFloat(),
            radialZoom = json.optBoolean("radialZoom", false),
            liquifyOps = ops,
            brushMaskEnabled = json.optBoolean("brushMaskEnabled", false),
            brushMaskPath = if (json.has("brushMaskPath")) json.optString("brushMaskPath").takeIf { it.isNotBlank() } else null,
            brushMaskVersion = json.optInt("brushMaskVersion", 0),
            focusWindowMode = json.optInt("focusWindowMode", 0),
            focusWindowX = json.optDouble("focusWindowX", 0.5).toFloat().coerceIn(0f, 1f),
            focusWindowY = json.optDouble("focusWindowY", 0.42).toFloat().coerceIn(0f, 1f),
            focusWindowW = json.optDouble("focusWindowW", 0.72).toFloat().coerceIn(0.05f, 1f),
            focusWindowH = json.optDouble("focusWindowH", 0.24).toFloat().coerceIn(0.05f, 1f),
            focusWindowFeather = json.optDouble("focusWindowFeather", 18.0).toFloat().coerceIn(0f, 100f),
            stack = stack,
            material3d = json.optJSONObject("material3d")?.let { mo ->
                val mType = runCatching { Material3DType.valueOf(mo.optString("material", "GOLD_24K")) }
                    .getOrDefault(Material3DType.GOLD_24K)
                Material3DConfig(
                    enabled = mo.optBoolean("enabled", false),
                    material = mType,
                    bevelDepth = mo.optDouble("bevelDepth", mType.defaultBevel.toDouble()).toFloat(),
                    extrusionDepth = mo.optDouble("extrusionDepth", mType.defaultExtrusion.toDouble()).toFloat(),
                    glossShine = mo.optDouble("glossShine", mType.defaultGloss.toDouble()).toFloat(),
                    textureScale = mo.optDouble("textureScale", mType.defaultScale.toDouble()).toFloat(),
                    surfaceRoughness = mo.optDouble("surfaceRoughness", mType.defaultRoughness.toDouble()).toFloat(),
                    lightAngle = mo.optDouble("lightAngle", 45.0).toFloat(),
                    tintHueShift = mo.optDouble("tintHueShift", 0.0).toFloat(),
                    preserveImageDetail = mo.optDouble("preserveImageDetail", 35.0).toFloat()
                )
            } ?: Material3DConfig()
        )
    }

    internal fun jsonToLayer(json: JSONObject): CanvasLayer? {
        val id = json.optString("id", java.util.UUID.randomUUID().toString())
        val name = json.optString("name", "Layer")
        val x = json.optDouble("x", 540.0).toFloat()
        val y = json.optDouble("y", 540.0).toFloat()
        val width = json.optDouble("width", 400.0).toFloat()
        val height = json.optDouble("height", 400.0).toFloat()
        val scaleX = json.optDouble("scaleX", 1.0).toFloat()
        val scaleY = json.optDouble("scaleY", 1.0).toFloat()
        val rotation = json.optDouble("rotation", 0.0).toFloat()
        val opacity = json.optDouble("opacity", 1.0).toFloat()
        val isVisible = json.optBoolean("isVisible", true)
        val isLocked = json.optBoolean("isLocked", false)
        val rotateX = json.optDouble("rotateX", 0.0).toFloat()
        val rotateY = json.optDouble("rotateY", 0.0).toFloat()
        val perspectiveX = json.optDouble("perspectiveX", 0.0).toFloat()
        val perspectiveY = json.optDouble("perspectiveY", 0.0).toFloat()
        val pObj = json.optJSONObject("perspective")
        val perspective = if (pObj != null) PerspectiveConfig(
            enabled = pObj.optBoolean("enabled", false),
            tlX = pObj.optDouble("tlX", 0.0).toFloat(), tlY = pObj.optDouble("tlY", 0.0).toFloat(),
            trX = pObj.optDouble("trX", 1.0).toFloat(), trY = pObj.optDouble("trY", 0.0).toFloat(),
            brX = pObj.optDouble("brX", 1.0).toFloat(), brY = pObj.optDouble("brY", 1.0).toFloat(),
            blX = pObj.optDouble("blX", 0.0).toFloat(), blY = pObj.optDouble("blY", 1.0).toFloat(),
            mode = runCatching { PerspectiveMode.valueOf(pObj.optString("mode", "FREE_DISTORT")) }
                .getOrDefault(PerspectiveMode.FREE_DISTORT),
            meshPoints = run {
                val arr = pObj.optJSONArray("meshPoints") ?: return@run emptyList()
                buildList {
                    for (i in 0 until arr.length()) add(arr.optDouble(i, 0.0).toFloat())
                }.takeIf { it.size == 32 } ?: emptyList()
            }
        ) else PerspectiveConfig()
        val shadow = jsonToShadow(json.optJSONObject("shadow"))
        val stroke = jsonToStroke(json.optJSONObject("stroke"))
        val embObj = json.optJSONObject("emboss")
        val emboss = if (embObj != null) EmbossConfig(
            enabled = embObj.optBoolean("enabled", false),
            lightAngle = embObj.optDouble("lightAngle", 45.0).toFloat(),
            intensity = embObj.optDouble("intensity", 0.65).toFloat(),
            ambient = embObj.optDouble("ambient", 0.45).toFloat(),
            specular = embObj.optDouble("specular", 0.5).toFloat(),
            bevel = embObj.optDouble("bevel", 0.5).toFloat()
        ) else EmbossConfig()
        val isClippedToBelow = json.optBoolean("isClippedToBelow", false)
        val blendMode = runCatching { LayerBlendMode.valueOf(json.optString("blendMode", "NORMAL")) }
            .getOrDefault(LayerBlendMode.NORMAL)
        val parentGroupId = if (json.has("parentGroupId")) json.optString("parentGroupId").takeIf { it.isNotBlank() } else null
        val linkUrl = if (json.has("linkUrl")) json.optString("linkUrl").takeIf { it.isNotBlank() } else null

        val rawType = json.optString("type").trim().lowercase().replace("_layer", "").removeSuffix("layer")
        val normLayerType = when (rawType) {
            "txt", "label" -> "text"
            "img", "photo", "bitmap", "sticker" -> "image"
            else -> rawType
        }
        val parsed: CanvasLayer? = when (normLayerType) {
            "text" -> TextLayer(
                id = id, name = name, x = x, y = y, width = width, height = height,
                scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective, shadow = shadow, stroke = stroke, emboss = emboss,
                isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                text = json.optString("text").ifBlank { json.optString("content").ifBlank { json.optString("value", "Text") } },
                fontKey = json.optString("fontKey", "system:sans-bold").ifBlank { "system:sans-bold" },
                fontSize = json.optDouble("fontSize", 84.0).toFloat(),
                color = json.optInt("color", 0xFFFFFFFF.toInt()),
                gradient = json.optJSONObject("gradient")?.let { jsonToGradient(it) },
                isBold = json.optBoolean("isBold", true),
                isItalic = json.optBoolean("isItalic", false),
                fontWeight = json.optInt("fontWeight", if (json.optBoolean("isBold", true)) 700 else 400),
                isUnderline = json.optBoolean("isUnderline", false),
                isStrikethrough = json.optBoolean("isStrikethrough", false),
                alignment = runCatching { TextAlignMode.valueOf(json.optString("alignment", "CENTER")) }
                    .getOrDefault(TextAlignMode.CENTER),
                verticalAlignment = runCatching { TextVerticalAlign.valueOf(json.optString("verticalAlignment", "MIDDLE")) }
                    .getOrDefault(TextVerticalAlign.MIDDLE),
                textDirection = runCatching { TextDirectionMode.valueOf(json.optString("textDirection", "AUTO")) }
                    .getOrDefault(TextDirectionMode.AUTO),
                isVerticalText = json.optBoolean("isVerticalText", false),
                kerningMode = runCatching { KerningMode.valueOf(json.optString("kerningMode", "METRICS")) }
                    .getOrDefault(KerningMode.METRICS),
                kerningValue = json.optDouble("kerningValue", 0.0).toFloat(),
                autoLeading = json.optBoolean("autoLeading", true),
                horizontalScale = json.optDouble("horizontalScale", 1.0).toFloat(),
                verticalScale = json.optDouble("verticalScale", 1.0).toFloat(),
                baselineShift = json.optDouble("baselineShift", 0.0).toFloat(),
                allCaps = json.optBoolean("allCaps", false),
                smallCaps = json.optBoolean("smallCaps", false),
                isSuperscript = json.optBoolean("isSuperscript", false),
                isSubscript = json.optBoolean("isSubscript", false),
                ligaturesEnabled = json.optBoolean("ligaturesEnabled", true),
                stylisticAlternates = json.optBoolean("stylisticAlternates", false),
                ordinalsEnabled = json.optBoolean("ordinalsEnabled", false),
                fractionsEnabled = json.optBoolean("fractionsEnabled", false),
                contextualAlternates = json.optBoolean("contextualAlternates", false),
                discretionaryLigatures = json.optBoolean("discretionaryLigatures", false),
                swashEnabled = json.optBoolean("swashEnabled", false),
                titlingAlternates = json.optBoolean("titlingAlternates", false),
                fauxBold = json.optBoolean("fauxBold", false),
                fauxItalic = json.optBoolean("fauxItalic", false),
                paddingH = json.optDouble("paddingH", 0.0).toFloat(),
                paddingV = json.optDouble("paddingV", 0.0).toFloat(),
                antiAliasMode = runCatching { TextAntiAliasMode.valueOf(json.optString("antiAliasMode", "SMOOTH")) }
                    .getOrDefault(TextAntiAliasMode.SMOOTH),
                lineSpacing = json.optDouble("lineSpacing", 1.15).toFloat(),
                letterSpacing = json.optDouble("letterSpacing", 0.0).toFloat(),
                indentLeft = json.optDouble("indentLeft", 0.0).toFloat(),
                indentRight = json.optDouble("indentRight", 0.0).toFloat(),
                indentFirstLine = json.optDouble("indentFirstLine", 0.0).toFloat(),
                spaceBefore = json.optDouble("spaceBefore", 0.0).toFloat(),
                spaceAfter = json.optDouble("spaceAfter", 0.0).toFloat(),
                hyphenate = json.optBoolean("hyphenate", false),
                hangingIndent = json.optDouble("hangingIndent", 0.0).toFloat(),
                listStyle = runCatching { TextListStyle.valueOf(json.optString("listStyle", "NONE")) }.getOrDefault(TextListStyle.NONE),
                dropCapEnabled = json.optBoolean("dropCapEnabled", false),
                dropCapLines = json.optInt("dropCapLines", 3).coerceIn(2, 6),
                dropCapChars = json.optInt("dropCapChars", 1).coerceIn(1, 3),
                dropCapGap = json.optDouble("dropCapGap", 8.0).toFloat(),
                dropCapColor = if (json.has("dropCapColor")) json.optInt("dropCapColor") else null,
                dropCapFontKey = if (json.has("dropCapFontKey")) json.optString("dropCapFontKey").takeIf { it.isNotBlank() } else null,
                textWrapOptIn = json.optBoolean("textWrapOptIn", true),
                textWrapMargin = json.optDouble("textWrapMargin", 0.0).toFloat(),
                innerShadow = jsonToShadow(json.optJSONObject("innerShadow")),
                curveAngle = json.optDouble("curveAngle", 0.0).toFloat(),
                depth3d = json.optDouble("depth3d", 0.0).toFloat(),
                is3dTextEnabled = if (json.has("is3dTextEnabled")) json.optBoolean("is3dTextEnabled", false) else json.optDouble("depth3d", 0.0) > 0.5,
                is3dOblique = json.optBoolean("is3dOblique", false),
                obliqueAngle3d = json.optDouble("obliqueAngle3d", 45.0).toFloat(),
                darken3d = json.optDouble("darken3d", 40.0).toFloat(),
                color3dMode = json.optInt("color3dMode", 0),
                color3d = json.optInt("color3d", 0xFF1E293B.toInt()),
                gradient3d = json.optJSONObject("gradient3d")?.let { jsonToGradient(it) },
                rotate3dX = json.optDouble("rotate3dX", 0.0).toFloat(),
                rotate3dY = json.optDouble("rotate3dY", 0.0).toFloat(),
                rotate3dZ = json.optDouble("rotate3dZ", 0.0).toFloat(),
                light3dEnabled = json.optBoolean("light3dEnabled", true),
                light3dAngle = json.optDouble("light3dAngle", 45.0).toFloat(),
                light3dIntensity = json.optDouble("light3dIntensity", 75.0).toFloat(),
                light3dShadow = json.optDouble("light3dShadow", 55.0).toFloat(),
                light3dSpecular = json.optDouble("light3dSpecular", 35.0).toFloat(),
                shadow3dEnabled = json.optBoolean("shadow3dEnabled", false),
                shadow3dColor = json.optInt("shadow3dColor", 0xFF000000.toInt()),
                shadow3dOpacity = json.optDouble("shadow3dOpacity", 65.0).toFloat(),
                shadow3dBlur = json.optDouble("shadow3dBlur", 12.0).toFloat(),
                shadow3dExpand = json.optDouble("shadow3dExpand", 25.0).toFloat(),
                reflectionEnabled = json.optBoolean("reflectionEnabled", false),
                reflectionOpacity = json.optDouble("reflectionOpacity", 0.35).toFloat(),
                reflectionOffsetY = json.optDouble("reflectionOffsetY", 0.0).toFloat(),
                shapeMask = jsonToShapeMask(json.optJSONObject("shapeMask")),
                bezierMask = jsonToBezierMask(json.optJSONObject("bezierMask")),
                rasterMask = jsonToRasterMask(json.optJSONObject("rasterMask")),
                paddingLeft = json.optDouble("paddingLeft", 16.0).toFloat(),
                paddingRight = json.optDouble("paddingRight", 16.0).toFloat(),
                paddingTop = json.optDouble("paddingTop", 8.0).toFloat(),
                paddingBottom = json.optDouble("paddingBottom", 8.0).toFloat(),
                textBgColor = if (json.has("textBgColor")) json.optInt("textBgColor") else null,
                textBgGradient = json.optJSONObject("textBgGradient")?.let { jsonToGradient(it) },
                textBgRadius = json.optDouble("textBgRadius", 16.0).toFloat(),
                texturePath = if (json.has("texturePath")) json.optString("texturePath") else null,
                textureScale = json.optDouble("textureScale", 1.0).toFloat(),
                textureMaintainRatio = json.optBoolean("textureMaintainRatio", true),
                psFilter = jsonToPsFilter(json.optJSONObject("psFilter")),
                adjustments = jsonToProAdj(json.optJSONObject("proAdjustments")),
                textPathPreset = runCatching { TextPathPreset.valueOf(json.optString("textPathPreset", "NONE")) }
                    .getOrDefault(TextPathPreset.NONE),
                textPathIntensity = json.optDouble("textPathIntensity", 50.0).toFloat(),
                textPathOffset = json.optDouble("textPathOffset", 0.0).toFloat(),
                autoFitBox = json.optBoolean("autoFitBox", false),
                wrapOutActive = json.optBoolean("wrapOutActive", false),
                wrapOutSide = runCatching { WrapOutSide.valueOf(json.optString("wrapOutSide", "BOTH")) }.getOrDefault(WrapOutSide.BOTH),
                wrapOutContour = runCatching { WrapOutContour.valueOf(json.optString("wrapOutContour", "ALPHA")) }.getOrDefault(WrapOutContour.ALPHA),
                wrapInEnabled = json.optBoolean("wrapInEnabled", false),
                wrapInShape = runCatching { WrapInShapeType.valueOf(json.optString("wrapInShape", "CIRCLE")) }.getOrDefault(WrapInShapeType.CIRCLE),
                wrapInTargetLayerId = if (json.has("wrapInTargetLayerId")) json.optString("wrapInTargetLayerId").takeIf { it.isNotBlank() } else null,
                wrapInPadding = json.optDouble("wrapInPadding", 16.0).toFloat(),
                wrapInShowBorder = json.optBoolean("wrapInShowBorder", true),
                wrapInBorderColor = json.optInt("wrapInBorderColor", 0xFFFFFFFF.toInt()),
                wrapInBorderWidth = json.optDouble("wrapInBorderWidth", 2.5).toFloat(),
                columnCount = json.optInt("columnCount", 1).coerceIn(1, 6),
                columnGap = json.optDouble("columnGap", 24.0).toFloat(),
                columnDivider = json.optBoolean("columnDivider", false),
                balanceColumns = json.optBoolean("balanceColumns", false),
                areaHeight = json.optDouble("areaHeight", 0.0).toFloat(),
                colorSpans = run {
                    val arr = json.optJSONArray("colorSpans") ?: return@run emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            add(
                                TextColorSpan(
                                    start = o.optInt("start", 0),
                                    end = o.optInt("end", 0),
                                    color = if (o.has("color")) o.optInt("color") else null,
                                    gradient = o.optJSONObject("gradient")?.let { jsonToGradient(it) }
                                )
                            )
                        }
                    }
                },
                fontSpans = run {
                    val arr = json.optJSONArray("fontSpans") ?: return@run emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val fk = o.optString("fontKey", "")
                            if (fk.isNotBlank()) {
                                add(TextFontSpan(o.optInt("start", 0), o.optInt("end", 0), fk))
                            }
                        }
                    }
                }
            )
            "image" -> ImageLayer(
                id = id, name = name, x = x, y = y, width = width, height = height,
                scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective, shadow = shadow, stroke = stroke, emboss = emboss,
                isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                imagePath = normalizeLegacyMediaPath(
                    json.optString("imagePath")
                        .ifBlank { json.optString("stickerPath") }
                        .ifBlank { json.optString("path") }
                        .ifBlank { json.optString("src") }
                        .ifBlank { json.optString("filePath") }
                        .ifBlank { json.optString("bitmapPath") }
                        .ifBlank { json.optString("bitmap") }
                        .ifBlank { json.optString("imageBitmap") }
                        .ifBlank { json.optString("imageData") }
                        .ifBlank { json.optString("uri") }
                        .ifBlank { json.optString("imageUri") }
                        .ifBlank { json.optString("mediaPath") }
                        .ifBlank { json.optString("assetPath") }
                        .ifBlank { json.optString("imgPath") }
                        .ifBlank { json.optString("image") }
                        .ifBlank { json.optString("resPath") }
                ),
                cropRect = NormalizedRect(
                    left = json.optDouble("cropLeft", 0.0).toFloat(),
                    top = json.optDouble("cropTop", 0.0).toFloat(),
                    right = json.optDouble("cropRight", 1.0).toFloat(),
                    bottom = json.optDouble("cropBottom", 1.0).toFloat()
                ).clamped(),
                cornerRadius = json.optDouble("cornerRadius", 0.0).toFloat(),
                colorOverlay = if (json.has("colorOverlay")) json.optInt("colorOverlay") else null,
                colorOverlayGradient = json.optJSONObject("colorOverlayGradient")?.let { jsonToGradient(it) },
                colorOverlayAlpha = json.optDouble("colorOverlayAlpha", 1.0).toFloat(),
                textureMaintainRatio = json.optBoolean("textureMaintainRatio", true),
                adjustments = jsonToProAdj(json.optJSONObject("proAdjustments")),
                innerShadow = jsonToShadow(json.optJSONObject("innerShadow")),
                shapeMask = jsonToShapeMask(json.optJSONObject("shapeMask")),
                bezierMask = jsonToBezierMask(json.optJSONObject("bezierMask")),
                rasterMask = jsonToRasterMask(json.optJSONObject("rasterMask")),
                eraseColorEnabled = json.optBoolean("eraseColorEnabled", false),
                eraseColorRules = run {
                    val arr = json.optJSONArray("eraseColorRules") ?: return@run listOf(EraseColorRule())
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            add(
                                EraseColorRule(
                                    color = o.optInt("color", 0xFFFFFFFF.toInt()),
                                    tolerance = o.optDouble("tol", 10.0).toFloat(),
                                    smoothEdges = o.optDouble("sm", 0.0).toFloat()
                                )
                            )
                        }
                    }
                    list.ifEmpty { listOf(EraseColorRule()) }
                },
                texturePath = if (json.has("texturePath")) json.optString("texturePath") else null,
                textureScale = json.optDouble("textureScale", 1.0).toFloat(),
                psFilter = jsonToPsFilter(json.optJSONObject("psFilter")),
                layer3d = jsonToLayer3D(json.optJSONObject("layer3d")),
                textWrapMode = runCatching { TextWrapMode.valueOf(json.optString("textWrapMode", "NONE")) }.getOrDefault(TextWrapMode.NONE),
                textWrapMargin = json.optDouble("textWrapMargin", 16.0).toFloat(),
                inShapeText = jsonToInShapeText(json.optJSONObject("inShapeText")),
                flowGroupId = if (json.has("flowGroupId")) json.optString("flowGroupId").ifBlank { null } else null,
                flowOrder = json.optInt("flowOrder", 0)
            )
            "shape" -> ShapeLayer(
                id = id, name = name, x = x, y = y, width = width, height = height,
                scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective, shadow = shadow, stroke = stroke, emboss = emboss,
                isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                shapeType = runCatching { ShapeType.valueOf(json.optString("shapeType", "ROUNDED_RECT")) }
                    .getOrDefault(ShapeType.ROUNDED_RECT),
                fillColor = json.optInt("fillColor", 0xFF2680EB.toInt()),
                fillGradient = json.optJSONObject("fillGradient")?.let { jsonToGradient(it) },
                fillOpacity = json.optDouble("fillOpacity", 1.0).toFloat().coerceIn(0f, 1f),
                strokeOpacity = json.optDouble("strokeOpacity", 1.0).toFloat().coerceIn(0f, 1f),
                strokeBlurRadius = json.optDouble("strokeBlurRadius", 0.0).toFloat().coerceAtLeast(0f),
                strokeGradient = json.optJSONObject("strokeGradient")?.let { jsonToGradient(it) },
                strokeCapMode = json.optInt("strokeCapMode", 0).coerceIn(0, 2),
                cornerRadius = json.optDouble("cornerRadius", 36.0).toFloat(),
                cornerRadiusPercent = if (json.has("cornerRadiusPercent")) json.optDouble("cornerRadiusPercent").toFloat() else null,
                depth3d = json.optDouble("depth3d", 0.0).toFloat(),
                innerShadow = jsonToShadow(json.optJSONObject("innerShadow")),
                texturePath = if (json.has("texturePath")) json.optString("texturePath") else null,
                textureScale = json.optDouble("textureScale", 1.0).toFloat(),
                textureMaintainRatio = json.optBoolean("textureMaintainRatio", true),
                psFilter = jsonToPsFilter(json.optJSONObject("psFilter")),
                adjustments = jsonToProAdj(json.optJSONObject("proAdjustments")),
                layer3d = jsonToLayer3D(json.optJSONObject("layer3d")),
                shapeMask = jsonToShapeMask(json.optJSONObject("shapeMask")),
                bezierMask = jsonToBezierMask(json.optJSONObject("bezierMask")),
                rasterMask = jsonToRasterMask(json.optJSONObject("rasterMask")),
                textWrapMode = runCatching { TextWrapMode.valueOf(json.optString("textWrapMode", "NONE")) }.getOrDefault(TextWrapMode.NONE),
                textWrapMargin = json.optDouble("textWrapMargin", 16.0).toFloat(),
                inShapeText = jsonToInShapeText(json.optJSONObject("inShapeText")),
                flowGroupId = if (json.has("flowGroupId")) json.optString("flowGroupId").ifBlank { null } else null,
                flowOrder = json.optInt("flowOrder", 0)
            )
            "drawing" -> {
                val strokesArr = json.optJSONArray("strokes") ?: JSONArray()
                val strokes = buildList {
                    for (i in 0 until strokesArr.length()) {
                        val sObj = strokesArr.optJSONObject(i) ?: continue
                        val ptsArr = sObj.optJSONArray("points") ?: JSONArray()
                        val pts = buildList {
                            for (j in 0 until ptsArr.length()) {
                                val pObj = ptsArr.optJSONObject(j) ?: continue
                                add(StrokePoint(pObj.optDouble("x", 0.0).toFloat(), pObj.optDouble("y", 0.0).toFloat()))
                            }
                        }
                        add(
                            DrawStroke(
                                points = pts,
                                color = sObj.optInt("color", 0xFFFFFFFF.toInt()),
                                width = sObj.optDouble("width", 12.0).toFloat(),
                                isEraser = sObj.optBoolean("isEraser", false),
                                smoothness = sObj.optDouble("smoothness", 0.5).toFloat(),
                                fillInside = sObj.optBoolean("fillInside", false),
                                isDashed = sObj.optBoolean("isDashed", false),
                                isNeon = sObj.optBoolean("isNeon", false),
                                neonRadius = sObj.optDouble("neonRadius", 12.0).toFloat()
                            )
                        )
                    }
                }
                DrawingLayer(
                    id = id, name = name, x = x, y = y, width = width, height = height,
                    scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                    isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                    perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective, shadow = shadow, stroke = stroke, emboss = emboss,
                    isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                    strokes = strokes
                )
            }
            "bezier" -> {
                val nodesArr = json.optJSONArray("nodes") ?: JSONArray()
                val nodes = buildList {
                    for (i in 0 until nodesArr.length()) {
                        val o = nodesArr.optJSONObject(i) ?: continue
                        val nx = o.optDouble("x", 0.5).toFloat()
                        val ny = o.optDouble("y", 0.5).toFloat()
                        add(
                            BezierNode(
                                x = nx,
                                y = ny,
                                c1x = o.optDouble("c1x", nx.toDouble()).toFloat(),
                                c1y = o.optDouble("c1y", ny.toDouble()).toFloat(),
                                c2x = o.optDouble("c2x", nx.toDouble()).toFloat(),
                                c2y = o.optDouble("c2y", ny.toDouble()).toFloat(),
                                isSmooth = o.optBoolean("isSmooth", true)
                            )
                        )
                    }
                }
                BezierLayer(
                    id = id, name = name, x = x, y = y, width = width, height = height,
                    scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                    isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                    perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective, shadow = shadow, stroke = stroke, emboss = emboss,
                    isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                    nodes = nodes.ifEmpty { BezierLayer().nodes },
                    isClosed = json.optBoolean("isClosed", false),
                    fillColor = json.optInt("fillColor", 0xFF2680EB.toInt()),
                    fillGradient = json.optJSONObject("fillGradient")?.let { jsonToGradient(it) },
                    fillEnabled = json.optBoolean("fillEnabled", false),
                    textOnPathEnabled = json.optBoolean("textOnPathEnabled", false),
                    pathText = json.optString("pathText", "LumaLab Text Path"),
                    pathFontKey = json.optString("pathFontKey", "system:sans-bold"),
                    pathTextSize = json.optDouble("pathTextSize", 42.0).toFloat(),
                    pathTextColor = json.optInt("pathTextColor", 0xFFFFFFFF.toInt()),
                    pathLetterSpacing = json.optDouble("pathLetterSpacing", 0.0).toFloat(),
                    pathHOffset = json.optDouble("pathHOffset", 0.0).toFloat(),
                    pathVOffset = json.optDouble("pathVOffset", 0.0).toFloat(),
                    pathReverse = json.optBoolean("pathReverse", false),
                    pathRibbonWidth = json.optDouble("pathRibbonWidth", 0.0).toFloat(),
                    pathTextBold = json.optBoolean("pathTextBold", true),
                    pathTextItalic = json.optBoolean("pathTextItalic", false),
                    pathShowRibbon = json.optBoolean("pathShowRibbon", true),
                    pathRibbonColor = if (json.has("pathRibbonColor")) json.optInt("pathRibbonColor") else null,
                    pathTextInsideClosed = json.optBoolean("pathTextInsideClosed", false),
                    textWrapMode = runCatching { TextWrapMode.valueOf(json.optString("textWrapMode", "NONE")) }.getOrDefault(TextWrapMode.NONE),
                    textWrapMargin = json.optDouble("textWrapMargin", 16.0).toFloat(),
                    inShapeText = jsonToInShapeText(json.optJSONObject("inShapeText")),
                    flowGroupId = if (json.has("flowGroupId")) json.optString("flowGroupId").ifBlank { null } else null,
                    flowOrder = json.optInt("flowOrder", 0)
                )
            }
            "arrow" -> ArrowLayer(
                id = id, name = name, x = x, y = y, width = width, height = height,
                scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective, shadow = shadow, stroke = stroke, emboss = emboss,
                isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                headStyle = runCatching { ArrowHeadStyle.valueOf(json.optString("headStyle", "TRIANGLE")) }
                    .getOrDefault(ArrowHeadStyle.TRIANGLE),
                tailStyle = runCatching { ArrowTailStyle.valueOf(json.optString("tailStyle", "NONE")) }
                    .getOrDefault(ArrowTailStyle.NONE),
                headSize = json.optDouble("headSize", 68.0).toFloat(),
                shaftThickness = json.optDouble("shaftThickness", 24.0).toFloat(),
                fillColor = json.optInt("fillColor", 0xFFFFFFFF.toInt()),
                fillGradient = json.optJSONObject("fillGradient")?.let { jsonToGradient(it) }
            )
            "vector" -> {
                val pArr = json.optJSONArray("paths") ?: JSONArray()
                val vPaths = buildList {
                    for (i in 0 until pArr.length()) {
                        val o = pArr.optJSONObject(i) ?: continue
                        val d = o.optString("d", "")
                        if (d.isNotBlank()) {
                            add(
                                VectorPathItem(
                                    svgPathData = d,
                                    fillColor = o.optInt("fill", 0xFFFFFFFF.toInt()),
                                    strokeColor = if (o.has("stroke")) o.optInt("stroke") else null,
                                    strokeWidth = o.optDouble("sw", 0.0).toFloat(),
                                    useEvenOdd = o.optBoolean("eo", true)
                                )
                            )
                        }
                    }
                }
                VectorLayer(
                    id = id, name = name, x = x, y = y, width = width, height = height,
                    scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                    isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                    perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective, shadow = shadow, stroke = stroke, emboss = emboss,
                    isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                    paths = vPaths,
                    sourceWidth = json.optDouble("sourceWidth", width.toDouble()).toFloat(),
                    sourceHeight = json.optDouble("sourceHeight", height.toDouble()).toFloat(),
                    fillColorOverride = if (json.has("fillColorOverride")) json.optInt("fillColorOverride") else null,
                    shapeMask = jsonToShapeMask(json.optJSONObject("shapeMask")),
                    bezierMask = jsonToBezierMask(json.optJSONObject("bezierMask")),
                    rasterMask = jsonToRasterMask(json.optJSONObject("rasterMask"))
                )
            }
            "group" -> GroupLayer(
                id = id, name = name, x = x, y = y, width = width, height = height,
                scaleX = scaleX, scaleY = scaleY, rotation = rotation, opacity = opacity,
                isVisible = isVisible, isLocked = isLocked, rotateX = rotateX, rotateY = rotateY,
                perspectiveX = perspectiveX, perspectiveY = perspectiveY, perspective = perspective,
                shadow = shadow, stroke = stroke, emboss = emboss,
                isClippedToBelow = isClippedToBelow, blendMode = blendMode,
                parentGroupId = parentGroupId,
                isExpanded = json.optBoolean("isExpanded", true)
            )
            else -> null
        }
        val withUniv = parsed?.let { readUniversalLayerProps(it, json) }
        return withUniv?.withParentGroup(parentGroupId)?.withCommon(linkUrl = linkUrl)
    }

    private fun readUniversalLayerProps(layer: CanvasLayer, json: JSONObject): CanvasLayer {
        val cPanX = json.optDouble("clipPanX", 0.0).toFloat()
        val cPanY = json.optDouble("clipPanY", 0.0).toFloat()
        val cZoom = json.optDouble("clipZoom", 1.0).toFloat().coerceIn(0.2f, 5f)
        val animType = runCatching { LayerAnimationType.valueOf(json.optString("animEntrance", "NONE")) }
            .getOrDefault(LayerAnimationType.NONE)
        val animDur = json.optInt("animDurationMs", 600).coerceIn(100, 10000)
        val animDel = json.optInt("animDelayMs", 0).coerceIn(0, 10000)

        val colorOv = if (json.has("colorOverlay")) json.optInt("colorOverlay") else null
        val colorOvGrad = json.optJSONObject("colorOverlayGradient")?.let { jsonToGradient(it) }
        val colorOvAlpha = json.optDouble("colorOverlayAlpha", 1.0).toFloat()
        val adj = jsonToProAdj(json.optJSONObject("proAdjustments"))
        val innerSh = jsonToShadow(json.optJSONObject("innerShadow"))
        val eraseEn = json.optBoolean("eraseColorEnabled", false)
        val eraseRules = run {
            val arr = json.optJSONArray("eraseColorRules") ?: return@run listOf(EraseColorRule())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(EraseColorRule(o.optInt("color", 0xFFFFFFFF.toInt()), o.optDouble("tol", 10.0).toFloat(), o.optDouble("sm", 0.0).toFloat()))
                }
            }.ifEmpty { listOf(EraseColorRule()) }
        }
        val texPath = if (json.has("texturePath")) json.optString("texturePath").takeIf { it.isNotBlank() } else null
        val texScale = json.optDouble("textureScale", 1.0).toFloat()
        val texMaintain = json.optBoolean("textureMaintainRatio", true)
        val flt = jsonToPsFilter(json.optJSONObject("psFilter"))
        val l3d = jsonToLayer3D(json.optJSONObject("layer3d"))
        val sMask = if (json.has("shapeMask")) jsonToShapeMask(json.optJSONObject("shapeMask")) else null
        val bMask = if (json.has("bezierMask")) jsonToBezierMask(json.optJSONObject("bezierMask")) else null
        val rMask = if (json.has("rasterMask")) jsonToRasterMask(json.optJSONObject("rasterMask")) else null

        return when (layer) {
            is TextLayer -> layer.copy(clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel)
            is ImageLayer -> layer.copy(clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel)
            is ShapeLayer -> layer.copy(clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel)
            is DrawingLayer -> layer.copy(
                colorOverlay = colorOv, colorOverlayGradient = colorOvGrad, colorOverlayAlpha = colorOvAlpha,
                adjustments = adj, innerShadow = innerSh, eraseColorEnabled = eraseEn, eraseColorRules = eraseRules,
                texturePath = texPath, textureScale = texScale, textureMaintainRatio = texMaintain, psFilter = flt, layer3d = l3d,
                shapeMask = sMask ?: layer.shapeMask, bezierMask = bMask ?: layer.bezierMask, rasterMask = rMask ?: layer.rasterMask,
                clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel
            )
            is BezierLayer -> layer.copy(
                colorOverlay = colorOv, colorOverlayGradient = colorOvGrad, colorOverlayAlpha = colorOvAlpha,
                adjustments = adj, innerShadow = innerSh, eraseColorEnabled = eraseEn, eraseColorRules = eraseRules,
                texturePath = texPath, textureScale = texScale, textureMaintainRatio = texMaintain, psFilter = flt, layer3d = l3d,
                shapeMask = sMask ?: layer.shapeMask, bezierMask = bMask ?: layer.bezierMask, rasterMask = rMask ?: layer.rasterMask,
                clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel
            )
            is ArrowLayer -> layer.copy(
                colorOverlay = colorOv, colorOverlayGradient = colorOvGrad, colorOverlayAlpha = colorOvAlpha,
                adjustments = adj, innerShadow = innerSh, eraseColorEnabled = eraseEn, eraseColorRules = eraseRules,
                texturePath = texPath, textureScale = texScale, textureMaintainRatio = texMaintain, psFilter = flt, layer3d = l3d,
                shapeMask = sMask ?: layer.shapeMask, bezierMask = bMask ?: layer.bezierMask, rasterMask = rMask ?: layer.rasterMask,
                clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel
            )
            is VectorLayer -> layer.copy(
                colorOverlay = colorOv, colorOverlayGradient = colorOvGrad, colorOverlayAlpha = colorOvAlpha,
                adjustments = adj, innerShadow = innerSh, eraseColorEnabled = eraseEn, eraseColorRules = eraseRules,
                texturePath = texPath, textureScale = texScale, textureMaintainRatio = texMaintain, psFilter = flt, layer3d = l3d,
                clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel
            )
            is GroupLayer -> layer.copy(
                colorOverlay = colorOv, colorOverlayGradient = colorOvGrad, colorOverlayAlpha = colorOvAlpha,
                adjustments = adj, innerShadow = innerSh, eraseColorEnabled = eraseEn, eraseColorRules = eraseRules,
                texturePath = texPath, textureScale = texScale, textureMaintainRatio = texMaintain, psFilter = flt, layer3d = l3d,
                clipPanX = cPanX, clipPanY = cPanY, clipZoom = cZoom, animEntrance = animType, animDurationMs = animDur, animDelayMs = animDel
            )
        }
    }

    private fun layer3DToJson(c: Layer3DConfig): JSONObject = JSONObject().apply {
        put("enabled", c.enabled)
        put("isOblique", c.isOblique)
        put("depth", c.depth.toDouble())
        put("colorMode", c.colorMode)
        put("color", c.color)
        c.gradient?.let { put("gradient", gradientToJson(it)) }
        put("darken", c.darken.toDouble())
        put("obliqueAngle", c.obliqueAngle.toDouble())
        put("rotateX", c.rotateX.toDouble())
        put("rotateY", c.rotateY.toDouble())
        put("rotateZ", c.rotateZ.toDouble())
        put("lightEnabled", c.lightEnabled)
        put("lightAngle", c.lightAngle.toDouble())
        put("lightIntensity", c.lightIntensity.toDouble())
        put("lightShadow", c.lightShadow.toDouble())
        put("lightSpecular", c.lightSpecular.toDouble())
    }

    private fun jsonToLayer3D(json: JSONObject?): Layer3DConfig {
        if (json == null) return Layer3DConfig()
        return Layer3DConfig(
            enabled = json.optBoolean("enabled", false),
            isOblique = json.optBoolean("isOblique", false),
            depth = json.optDouble("depth", 12.0).toFloat(),
            colorMode = json.optInt("colorMode", 0),
            color = json.optInt("color", 0xFF1E293B.toInt()),
            gradient = json.optJSONObject("gradient")?.let { jsonToGradient(it) },
            darken = json.optDouble("darken", 40.0).toFloat(),
            obliqueAngle = json.optDouble("obliqueAngle", 45.0).toFloat(),
            rotateX = json.optDouble("rotateX", 0.0).toFloat(),
            rotateY = json.optDouble("rotateY", 0.0).toFloat(),
            rotateZ = json.optDouble("rotateZ", 0.0).toFloat(),
            lightEnabled = json.optBoolean("lightEnabled", true),
            lightAngle = json.optDouble("lightAngle", 45.0).toFloat(),
            lightIntensity = json.optDouble("lightIntensity", 75.0).toFloat(),
            lightShadow = json.optDouble("lightShadow", 55.0).toFloat(),
            lightSpecular = json.optDouble("lightSpecular", 35.0).toFloat()
        )
    }

    private fun toPlabGradientV2(g: GradientConfig): String {
        val stops = g.resolvedStops()
        val typeCode = if (g.type == GradientType.RADIAL) 4 else 3
        val sx = ((g.startX ?: 0.5f) * 100f).roundToInt()
        val sy = ((g.startY ?: 0f) * 100f).roundToInt()
        val ex = ((g.endX ?: 0.5f) * 100f).roundToInt()
        val ey = ((g.endY ?: 1f) * 100f).roundToInt()
        val cols = stops.joinToString("/") { it.color.toString() }
        val poss = stops.joinToString("/") { "%.3f".format(java.util.Locale.US, it.position.coerceIn(0f, 1f)) }
        return "v2;$typeCode;$sx/$sy/$ex/$ey;$cols;$poss"
    }

    private fun plabRefCode(seed: Int): String {
        val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
        val v = (seed.toUInt() xor 0x5A3C9E17u).toLong()
        return buildString(5) {
            var cur = v
            repeat(5) {
                append(alphabet[(cur % alphabet.length).toInt()])
                cur = cur / alphabet.length + 7
            }
        }
    }

    private fun plabResId(seed: String): String {
        val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
        var h = seed.hashCode().toUInt().toLong()
        return buildString(4) {
            repeat(4) {
                append(alphabet[(h % alphabet.length).toInt()])
                h = (h * 31L + 17L) and 0x7FFFFFFFL
            }
        }
    }

    private fun copyResourceForPlab(pathOrKey: String?, resDir: File, presetFolderName: String = "LumaLab"): String? {
        if (pathOrKey.isNullOrBlank()) return null
        if (pathOrKey.startsWith(BitmapUtils.ASSET_PREFIX)) {
            return pathOrKey.removePrefix(BitmapUtils.ASSET_PREFIX)
        }
        val cleanPath = pathOrKey.removePrefix("file:")
        val src = File(cleanPath)
        if (!src.exists() || !src.isFile) return null
        val id = plabResId(cleanPath)
        val dst = File(resDir, id)
        if (!dst.exists()) runCatching { src.copyTo(dst, overwrite = true) }
        return "${resDir.parentFile?.absolutePath ?: "/storage/emulated/0/LumaLab/presets/$presetFolderName"}/res/$id"
    }

    private fun rasterizeVectorOrDrawLayerForPlab(
        layer: CanvasLayer,
        resDir: File,
        presetFolderName: String,
        idx: Int
    ): Triple<String, Float, Float>? {
        return runCatching {
            val tight = CanvasRenderer.computeLocalTightBounds(layer)
            val lw = (tight.width() * kotlin.math.abs(layer.scaleX)).coerceIn(32f, 2048f)
            val lh = (tight.height() * kotlin.math.abs(layer.scaleY)).coerceIn(32f, 2048f)
            val pad = maxOf(layer.stroke.width + 8f, layer.shadow.blurRadius * 2f + maxOf(kotlin.math.abs(layer.shadow.offsetX), kotlin.math.abs(layer.shadow.offsetY)) + 8f, 16f)
            val bw = kotlin.math.ceil(lw + pad * 2f).toInt().coerceIn(32, 2048)
            val bh = kotlin.math.ceil(lh + pad * 2f).toInt().coerceIn(32, 2048)
            val bmp = BitmapUtils.safeCreateBitmap(bw, bh)
            val c = Canvas(bmp)
            c.translate(bw / 2f - tight.centerX() * layer.scaleX, bh / 2f - tight.centerY() * layer.scaleY)
            CanvasRenderer.renderProject(
                c,
                ProjectState(
                    canvasWidth = bw,
                    canvasHeight = bh,
                    background = CanvasBackground.Transparent,
                    layers = listOf(layer.withTransform(x = 0f, y = 0f, rotation = 0f))
                ),
                maxOf(bw, bh),
                synchronous = true
            )
            val id = plabResId("vec_${layer.id}_$idx")
            val dst = File(resDir, id)
            dst.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!bmp.isRecycled) bmp.recycle()
            Triple("${resDir.parentFile?.absolutePath ?: "/storage/emulated/0/LumaLab/presets/$presetFolderName"}/res/$id", bw.toFloat(), bh.toFloat())
        }.getOrNull()
    }

    private fun textLayerToPlabObject(layer: TextLayer, cw: Int, ch: Int, resDir: File?, idx: Int = 0, presetFolderName: String = "LumaLab"): JSONObject {
        val textLen = layer.text.length
        return JSONObject().apply {
            put("textTextString", layer.text)
            put("textTextSize", layer.fontSize.toString())
            put("shapeX", (layer.x - layer.width / 2f).roundToInt())
            put("shapeY", (layer.y - layer.height / 2f).roundToInt())
            put("shapeOldContainerWidth", cw)
            put("shapeOldContainerHeight", ch)
            put("textMaxWidth", layer.width.roundToInt().coerceAtLeast(32))
            put("textReference", plabRefCode(layer.id.hashCode() + idx))
            put("textRotation", layer.rotation.toString())
            put("textRotationX", layer.rotateX.toDouble())
            put("textRotationY", layer.rotateY.toDouble())
            put("textOpacity", (layer.opacity * 100f).roundToInt())
            put("textAlignment", when (layer.alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY, TextAlignMode.JUSTIFY_ALL -> 8388659
                TextAlignMode.RIGHT, TextAlignMode.JUSTIFY_RIGHT -> 8388661
                else -> 17
            })
            put("textJustify", layer.alignment == TextAlignMode.JUSTIFY || layer.alignment == TextAlignMode.JUSTIFY_ALL)
            put("textLetterSpacing", (layer.letterSpacing * 100f).roundToInt())
            put("textLineSpacing", ((layer.lineSpacing - 1f) * 60f).roundToInt())
            put("textBold", if (layer.isBold) JSONObject().put("interval1", JSONObject().put("textsIntervalsStart", 0).put("textsIntervalsEnd", textLen).put("textsIntervalsBool", true)) else JSONObject())
            put("textItalic", if (layer.isItalic) JSONObject().put("interval1", JSONObject().put("textsIntervalsStart", 0).put("textsIntervalsEnd", textLen).put("textsIntervalsBool", true)) else JSONObject())
            put("textUnder", if (layer.isUnderline) JSONObject().put("interval1", JSONObject().put("textsIntervalsStart", 0).put("textsIntervalsEnd", textLen).put("textsIntervalsBool", true)) else JSONObject())
            put("textTextColor", JSONObject().put("interval1", JSONObject().put("textsIntervalsStart", 0).put("textsIntervalsEnd", textLen).put("textsIntervalsColor", layer.color)))
            put("textTextFillType", if (layer.gradient != null) 2 else 1)
            layer.gradient?.let { put("textTextGradientV2", toPlabGradientV2(it)) }
            fun resolveFontRef(fk: String): String = when {
                fk.startsWith(FontManager.ASSET_FONT_PREFIX) -> fk.removePrefix(FontManager.ASSET_FONT_PREFIX)
                fk.startsWith("file:") && resDir != null -> copyResourceForPlab(fk, resDir, presetFolderName) ?: ""
                else -> ""
            }
            val fontIntervals = JSONObject()
            var fontIntervalIdx = 1
            val fontRef = resolveFontRef(layer.fontKey)
            if (fontRef.isNotBlank()) {
                fontIntervals.put("interval${fontIntervalIdx++}", JSONObject().put("textsIntervalsStart", 0).put("textsIntervalsEnd", textLen).put("textsIntervalsFont", fontRef))
            }
            for (fp in layer.fontSpans) {
                val spRef = resolveFontRef(fp.fontKey)
                if (spRef.isNotBlank()) {
                    fontIntervals.put(
                        "interval${fontIntervalIdx++}",
                        JSONObject()
                            .put("textsIntervalsStart", fp.start.coerceIn(0, textLen))
                            .put("textsIntervalsEnd", fp.end.coerceIn(0, textLen))
                            .put("textsIntervalsFont", spRef)
                    )
                }
            }
            if (fontIntervals.length() > 0) {
                put("textTextFont", fontIntervals)
            }
            if (!layer.texturePath.isNullOrBlank() && resDir != null) {
                val texRef = copyResourceForPlab(layer.texturePath, resDir, presetFolderName) ?: layer.texturePath
                val isTexAsset = layer.texturePath.startsWith(BitmapUtils.ASSET_PREFIX)
                put("textTextureEnabled", true)
                put("textTextureImageSrcV2", true)
                put("textTextureImageSrc", JSONObject().apply {
                    put("imgSrcPath", texRef)
                    put("imgSrcSourceType", if (isTexAsset) "assets" else "local_file")
                    put("imgSrcAssetFolder", isTexAsset)
                })
                put("textTextureScale", (layer.textureScale * 100f).roundToInt())
                put("lumalabTextureScale", layer.textureScale.toDouble())
                put("textTextureMaintainAspect", layer.textureMaintainRatio)
            }
            put("textStrokeEnabled", layer.stroke.enabled)
            put("textStrokeColor", layer.stroke.color)
            put("textStrokeWidth", layer.stroke.width.toString())
            put("textStrokeFillType", 1)
            put("textOuterEnabled", layer.shadow.enabled)
            put("textOuterColor", layer.shadow.color)
            put("textOuterRadius", layer.shadow.blurRadius.toString())
            put("textOuterDx", layer.shadow.offsetX.toDouble())
            put("textOuterDy", layer.shadow.offsetY.toDouble())
            put("textInnerEnabled", layer.innerShadow.enabled)
            put("textInnerColor", layer.innerShadow.color)
            put("textInnerRadius", layer.innerShadow.blurRadius.toString())
            put("textInnerDx", layer.innerShadow.offsetX.toString())
            put("textInnerDy", layer.innerShadow.offsetY.toString())
            put("textEmbossEnabled", layer.emboss.enabled)
            put("textEmbossLightAngle", layer.emboss.lightAngle.toDouble())
            put("textEmbossIntensity", (layer.emboss.intensity * 100f).toDouble())
            put("textEmbossAmbient", (layer.emboss.ambient * 100f).toDouble())
            put("textEmbossHardness", (layer.emboss.specular * 100f).toDouble())
            put("textEmbossBevel", (layer.emboss.bevel * 100f).toDouble())
            put("textThreeDEnabled", layer.is3dTextEnabled)
            put("textThreeDViewType", if (layer.is3dOblique) 1 else 0)
            put("textThreeDDepth", layer.depth3d.toDouble())
            put("textThreeDDarken", layer.darken3d.toDouble())
            put("textThreeDDepthColorAutomatic", layer.color3dMode == 0)
            put("textThreeDDepthColorFill", layer.color3d)
            put("textThreeDDepthFillType", if (layer.color3dMode == 2) 2 else 1)
            layer.gradient3d?.let { put("textThreeDDepthGradientFillV2", toPlabGradientV2(it)) }
            put("textThreeDObAn", layer.obliqueAngle3d.toDouble())
            put("textThreeDRotX", layer.rotate3dX.toDouble())
            put("textThreeDRotY", layer.rotate3dY.toDouble())
            put("textThreeDRotZ", layer.rotate3dZ.toDouble())
            put("textThreeDLightingEnabled", layer.light3dEnabled)
            put("textThreeDLightingIntensity", layer.light3dIntensity.toDouble())
            put("textThreeDLightingShadow", layer.light3dShadow.toDouble())
            put("textThreeDLightingSpecularHardness", layer.light3dSpecular.toDouble())
            put("textThreeDShadowEnabled", layer.shadow3dEnabled)
            put("textThreeDShadowColor", layer.shadow3dColor)
            put("textThreeDShadowTransparency", layer.shadow3dOpacity.toDouble())
            put("textThreeDShadowBlur", layer.shadow3dBlur.toDouble())
            put("textThreeDShadowExpand", layer.shadow3dExpand.toDouble())
            put("textReflectionEnabled", layer.reflectionEnabled)
            put("textReflectionOpacity", (layer.reflectionOpacity * 100f).toDouble())
            put("textReflectionOffset", layer.reflectionOffsetY.toDouble())
            put("textTextCurve", layer.curveAngle.toDouble())
            put("textBgEnabled", layer.textBgColor != null || layer.textBgGradient != null)
            layer.textBgColor?.let { put("textBgColor", it) }
            put("textBgFillType", if (layer.textBgGradient != null) 2 else 1)
            layer.textBgGradient?.let { put("textBgGradientV2", toPlabGradientV2(it)) }
            put("textBgBorderRadius", layer.textBgRadius.toDouble())
            put("textBgPaddingLeft", layer.paddingLeft.roundToInt())
            put("textBgPaddingRight", layer.paddingRight.roundToInt())
            put("textBgPaddingTop", layer.paddingTop.roundToInt())
            put("textBgPaddingBottom", layer.paddingBottom.roundToInt())
            put("objectHidden", !layer.isVisible)
            put("objectLocked", layer.isLocked)
        }
    }

    internal fun stateToPlabJson(state: ProjectState, resDir: File): JSONObject {
        val ids = JSONArray()
        val bundle = JSONObject()
        val safePresetDir = state.projectName.trim().ifBlank { "LumaLab_Project" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        state.layers.forEachIndexed { idx, layer ->
            if (layer is GroupLayer) return@forEachIndexed
            when (layer) {
                is TextLayer -> {
                    val key = "text$idx"
                    ids.put(key)
                    bundle.put(key, textLayerToPlabObject(layer, state.canvasWidth, state.canvasHeight, resDir, idx, safePresetDir))
                }
                is ImageLayer -> {
                    val key = "shape$idx"
                    val resRef = copyResourceForPlab(layer.imagePath, resDir, safePresetDir) ?: layer.imagePath
                    val isAsset = layer.imagePath.startsWith(BitmapUtils.ASSET_PREFIX)
                    val effW = (layer.width * kotlin.math.abs(layer.scaleX)).coerceAtLeast(1f)
                    val effH = (layer.height * kotlin.math.abs(layer.scaleY)).coerceAtLeast(1f)
                    val o = JSONObject().apply {
                        put("shapeOldContainerWidth", state.canvasWidth)
                        put("shapeOldContainerHeight", state.canvasHeight)
                        put("shapeWidth", effW.toString())
                        put("shapeHeight", effH.toString())
                        put("shapeX", (layer.x - effW / 2f).roundToInt())
                        put("shapeY", (layer.y - effH / 2f).roundToInt())
                        put("shapeRotation", layer.rotation.toString())
                        put("shapeRotationX", layer.rotateX.toDouble())
                        put("shapeRotationY", layer.rotateY.toDouble())
                        put("shapeOpacity", (layer.opacity * 100f).roundToInt())
                        put("shapeReference", plabRefCode(layer.id.hashCode() + idx))
                        put("shapeImageSrcV2", true)
                        put("shapeImageShapeType", 1)
                        put("shapeImageSrc", JSONObject().apply {
                            put("imgSrcPath", resRef)
                            put("imgSrcSourceType", if (isAsset) "assets" else "local_file")
                            put("imgSrcAssetFolder", isAsset)
                        })
                        put("shapeImageCropInfo", JSONObject().apply {
                            put("cropInfoPorLeft", (layer.cropRect.left * 100000f).roundToInt())
                            put("cropInfoPorTop", (layer.cropRect.top * 100000f).roundToInt())
                            put("cropInfoPorRight", (layer.cropRect.right * 100000f).roundToInt())
                            put("cropInfoPorBottom", (layer.cropRect.bottom * 100000f).roundToInt())
                            put("cropInfCirc", layer.shapeMask.type == ShapeMaskType.CIRCLE)
                            put("cropInfRot", 0)
                        })
                        put("shapeStrokeEnabled", layer.stroke.enabled)
                        put("shapeStrokeColor", layer.stroke.color)
                        put("shapeStrokeWidth", layer.stroke.width.roundToInt())
                        put("shapeShadowEnabled", layer.shadow.enabled)
                        put("shapeOuterEnabled", layer.shadow.enabled)
                        put("shapeShadowColor", layer.shadow.color)
                        put("shapeShadowDx", layer.shadow.offsetX.roundToInt())
                        put("shapeShadowDy", layer.shadow.offsetY.roundToInt())
                        put("shapeShadowRadius", layer.shadow.blurRadius.toString())
                        put("shapeInnerEnabled", layer.innerShadow.enabled)
                        put("shapeInnerColor", layer.innerShadow.color)
                        put("shapeInnerDx", layer.innerShadow.offsetX.roundToInt())
                        put("shapeInnerDy", layer.innerShadow.offsetY.roundToInt())
                        put("shapeInnerRadius", layer.innerShadow.blurRadius.roundToInt())
                        put("shapeColorOverlayEnabled", layer.colorOverlay != null)
                        put("shapeColorOverlayEnabled", layer.colorOverlay != null)
                        put("shapeColorOverlayColor", layer.colorOverlay ?: -1)
                        if (!layer.texturePath.isNullOrBlank()) {
                            val texRef = copyResourceForPlab(layer.texturePath, resDir, safePresetDir) ?: layer.texturePath
                            val isTexAsset = layer.texturePath.startsWith(BitmapUtils.ASSET_PREFIX)
                            put("shapeTextureEnabled", true)
                            put("shapeTextureImageSrc", JSONObject().apply {
                                put("imgSrcPath", texRef)
                                put("imgSrcSourceType", if (isTexAsset) "assets" else "local_file")
                                put("imgSrcAssetFolder", isTexAsset)
                            })
                            put("shapeTextureScale", (layer.textureScale * 100f).roundToInt())
                            put("M3XGT", (layer.textureScale * 10f).roundToInt())
                            put("lumalabTextureScale", layer.textureScale.toDouble())
                            put("shapeTextureMaintainAspect", layer.textureMaintainRatio)
                            put("5cAUm", layer.textureMaintainRatio)
                        }
                        put("shapeEmbossEnabled", layer.emboss.enabled)
                        put("shapeEmbossLightAngle", layer.emboss.lightAngle.roundToInt())
                        put("shapeEmbossIntensity", (layer.emboss.intensity * 100f).roundToInt())
                        put("shapeEmbossAmbient", (layer.emboss.ambient * 100f).roundToInt())
                        put("shapeEmbossHardness", (layer.emboss.specular * 100f).roundToInt())
                        put("shapeEmbossBevel", (layer.emboss.bevel * 100f).roundToInt())
                        put("shapeRemoveColorEnabled", layer.eraseColorEnabled)
                        if (layer.eraseColorEnabled && layer.eraseColorRules.isNotEmpty()) {
                            val r = layer.eraseColorRules.first()
                            put("shapeRemoveColorCT", JSONArray().put(r.color.toString()).put((r.tolerance * 2.55f).roundToInt().toString()))
                            put("shapeRemoveColorBlur", r.smoothEdges.roundToInt())
                        }
                        put("shapePerspectiveEnabled", layer.perspective.enabled)
                        put("shapePerspectiveP1X", (layer.perspective.tlX * 1000f).roundToInt())
                        put("shapePerspectiveP1Y", (layer.perspective.tlY * 1000f).roundToInt())
                        put("shapePerspectiveP2X", (layer.perspective.trX * 1000f).roundToInt())
                        put("shapePerspectiveP2Y", (layer.perspective.trY * 1000f).roundToInt())
                        put("shapePerspectiveP3X", (layer.perspective.brX * 1000f).roundToInt())
                        put("shapePerspectiveP3Y", (layer.perspective.brY * 1000f).roundToInt())
                        put("shapePerspectiveP4X", (layer.perspective.blX * 1000f).roundToInt())
                        put("shapePerspectiveP4Y", (layer.perspective.blY * 1000f).roundToInt())
                        put("shapeThreeDEnabled", layer.layer3d.enabled)
                        put("shapeThreeDDepth", layer.layer3d.depth.roundToInt())
                        put("objectHidden", !layer.isVisible)
                        put("objectLocked", layer.isLocked)
                    }
                    ids.put(key)
                    bundle.put(key, o)
                }
                is ShapeLayer -> {
                    val key = "shape$idx"
                    val c3d = layer.effectiveLayer3DConfig()
                    val code = when (layer.shapeType) {
                        ShapeType.CIRCLE -> 2
                        ShapeType.TRIANGLE -> 3
                        ShapeType.STAR -> 4
                        ShapeType.ARROW -> 5
                        ShapeType.HEART -> 6
                        else -> 1
                    }
                    val effW = (layer.width * kotlin.math.abs(layer.scaleX)).coerceAtLeast(1f)
                    val effH = (layer.height * kotlin.math.abs(layer.scaleY)).coerceAtLeast(1f)
                    val o = JSONObject().apply {
                        put("shapeOldContainerWidth", state.canvasWidth)
                        put("shapeOldContainerHeight", state.canvasHeight)
                        put("shapeWidth", effW.toString())
                        put("shapeHeight", effH.toString())
                        put("shapeX", (layer.x - effW / 2f).roundToInt())
                        put("shapeY", (layer.y - effH / 2f).roundToInt())
                        put("shapeRotation", layer.rotation.toString())
                        put("shapeOpacity", (layer.opacity * 100f).roundToInt())
                        put("shapeReference", plabRefCode(layer.id.hashCode() + idx))
                        put("shapeImageSrcV2", true)
                        put("shapeImageSrc", JSONObject().apply {
                            put("imgSrcPath", "misc/empty")
                            put("imgSrcSourceType", "assets")
                            put("imgSrcAssetFolder", true)
                        })
                        put("shapeImageCropInfo", JSONObject().apply {
                            put("cropInfoPorLeft", 0)
                            put("cropInfoPorTop", 0)
                            put("cropInfoPorRight", 100000)
                            put("cropInfoPorBottom", 100000)
                            put("cropInfCirc", false)
                            put("cropInfRot", 0)
                        })
                        put("shapeImageShapeType", code)
                        put("shapeCornerRadius", layer.cornerRadius.toDouble())
                        put("shapeFillColor", layer.fillColor)
                        put("shapeColorOverlayEnabled", layer.fillGradient == null)
                        put("shapeColorOverlayColor", layer.fillColor)
                        put("shapeFillType", if (layer.fillGradient != null) 2 else 1)
                        layer.fillGradient?.let { put("shapeFillGradientV2", toPlabGradientV2(it)) }
                        if (!layer.texturePath.isNullOrBlank()) {
                            val texRef = copyResourceForPlab(layer.texturePath, resDir, safePresetDir) ?: layer.texturePath
                            val isTexAsset = layer.texturePath.startsWith(BitmapUtils.ASSET_PREFIX)
                            put("shapeTextureEnabled", true)
                            put("shapeTextureImageSrc", JSONObject().apply {
                                put("imgSrcPath", texRef)
                                put("imgSrcSourceType", if (isTexAsset) "assets" else "local_file")
                                put("imgSrcAssetFolder", isTexAsset)
                            })
                            put("shapeTextureScale", (layer.textureScale * 100f).roundToInt())
                            put("M3XGT", (layer.textureScale * 10f).roundToInt())
                            put("lumalabTextureScale", layer.textureScale.toDouble())
                            put("shapeTextureMaintainAspect", layer.textureMaintainRatio)
                            put("5cAUm", layer.textureMaintainRatio)
                        }
                        put("shapeStrokeEnabled", layer.stroke.enabled)
                        put("shapeStrokeColor", layer.stroke.color)
                        put("shapeStrokeWidth", layer.stroke.width.roundToInt())
                        put("shapeShadowEnabled", layer.shadow.enabled)
                        put("shapeOuterEnabled", layer.shadow.enabled)
                        put("shapeShadowColor", layer.shadow.color)
                        put("shapeShadowDx", layer.shadow.offsetX.roundToInt())
                        put("shapeShadowDy", layer.shadow.offsetY.roundToInt())
                        put("shapeShadowRadius", layer.shadow.blurRadius.toString())
                        put("shapeInnerEnabled", layer.innerShadow.enabled)
                        put("shapeInnerColor", layer.innerShadow.color)
                        put("shapeInnerDx", layer.innerShadow.offsetX.roundToInt())
                        put("shapeInnerDy", layer.innerShadow.offsetY.roundToInt())
                        put("shapeInnerRadius", layer.innerShadow.blurRadius.roundToInt())
                        put("shapeThreeDEnabled", c3d.enabled)
                        put("shapeThreeDDepth", c3d.depth.roundToInt())
                        put("objectHidden", !layer.isVisible)
                        put("objectLocked", layer.isLocked)
                    }
                    ids.put(key)
                    bundle.put(key, o)
                }
                else -> {
                    // DrawingLayer / BezierLayer / ArrowLayer / VectorLayer -> rasterize into bundled /res/<id> PNG so official PixelLab renders EVERY layer
                    val raster = rasterizeVectorOrDrawLayerForPlab(layer, resDir, safePresetDir, idx)
                    if (raster != null) {
                        val (resRef, bw, bh) = raster
                        val key = "shape$idx"
                        val tight = CanvasRenderer.computeLocalTightBounds(layer)
                        val cx = layer.x + tight.centerX() * layer.scaleX
                        val cy = layer.y + tight.centerY() * layer.scaleY
                        val o = JSONObject().apply {
                            put("shapeOldContainerWidth", state.canvasWidth)
                            put("shapeOldContainerHeight", state.canvasHeight)
                            put("shapeWidth", bw.toString())
                            put("shapeHeight", bh.toString())
                            put("shapeX", (cx - bw / 2f).roundToInt())
                            put("shapeY", (cy - bh / 2f).roundToInt())
                            put("shapeRotation", layer.rotation.toString())
                            put("shapeOpacity", (layer.opacity * 100f).roundToInt())
                            put("shapeReference", plabRefCode(layer.id.hashCode() + idx))
                            put("shapeImageSrcV2", true)
                            put("shapeImageShapeType", 1)
                            put("shapeImageSrc", JSONObject().apply {
                                put("imgSrcPath", resRef)
                                put("imgSrcSourceType", "local_file")
                                put("imgSrcAssetFolder", false)
                            })
                            put("shapeImageCropInfo", JSONObject().apply {
                                put("cropInfoPorLeft", 0)
                                put("cropInfoPorTop", 0)
                                put("cropInfoPorRight", 100000)
                                put("cropInfoPorBottom", 100000)
                                put("cropInfCirc", false)
                                put("cropInfRot", 0)
                            })
                            put("objectHidden", !layer.isVisible)
                            put("objectLocked", layer.isLocked)
                        }
                        ids.put(key)
                        bundle.put(key, o)
                    }
                }
            }
        }
        return JSONObject().apply {
            put("bgWidth", state.canvasWidth)
            put("bgHeight", state.canvasHeight)
            put("bgActualWidth", state.canvasWidth)
            put("bgActualHeight", state.canvasHeight)
            put("bgRotation", 0)
            put("bgPhotoV2", true)
            put("bgPhotoForcedDim", true)
            put("currTab", 1)
            put("objectsSelectedReference", "0")
            put("bgType", when (state.background) {
                is CanvasBackground.Transparent -> 2
                is CanvasBackground.Gradient -> 3
                is CanvasBackground.Image -> 4
                is CanvasBackground.SolidColor -> 1
            })
            when (val bg = state.background) {
                is CanvasBackground.SolidColor -> put("bgColor", bg.color)
                is CanvasBackground.Gradient -> put("bgGradientV2", toPlabGradientV2(bg.config))
                is CanvasBackground.Image -> {
                    val isAsset = bg.imagePath.startsWith(BitmapUtils.ASSET_PREFIX)
                    val ref = copyResourceForPlab(bg.imagePath, resDir, safePresetDir) ?: bg.imagePath
                    put("bgPhotoSrc", JSONObject().put("imgSrcPath", ref).put("imgSrcSourceType", if (isAsset) "assets" else "local_file").put("imgSrcAssetFolder", isAsset))
                }
                CanvasBackground.Transparent -> Unit
            }
            val adj = state.globalEffects.proAdjustments
            put("effectBrightnessVal", adj.exposure.roundToInt())
            put("effectContrastVal", adj.contrast.roundToInt())
            put("effectHueVal", adj.hue.roundToInt())
            put("effectSaturationVal", adj.saturation.roundToInt())
            put("effectVignetteEnabled", state.globalEffects.vignetteEnabled)
            put("effectVignetteAlpha", (state.globalEffects.vignetteIntensity * 255f).roundToInt().coerceIn(0, 255))
            put("effectNoiseEnabled", state.globalEffects.noiseEnabled)
            put("effectNoiseAlpha", (state.globalEffects.noiseIntensity * 255f).roundToInt().coerceIn(0, 255))
            put("effectStripesEnabled", state.globalEffects.stripesEnabled)
            put("effectStripesAlpha", (state.globalEffects.stripesIntensity * 255f).roundToInt().coerceIn(0, 255))
            put("objectsIds", ids)
            put("objectsBundle", bundle)
        }
    }

    internal fun renderProjectThumb(state: ProjectState, outFile: File) {
        runCatching {
            val scale = minOf(256f / state.canvasWidth.coerceAtLeast(1), 256f / state.canvasHeight.coerceAtLeast(1))
            val tw = (state.canvasWidth * scale).roundToInt().coerceIn(64, 256)
            val th = (state.canvasHeight * scale).roundToInt().coerceIn(64, 256)
            val bmp = BitmapUtils.safeCreateBitmap(tw, th)
            val c = Canvas(bmp)
            if (state.background is CanvasBackground.Transparent) {
                CanvasRenderer.drawThumbCheckerboard(c, tw, th, 16)
            }
            c.scale(tw.toFloat() / state.canvasWidth.coerceAtLeast(1), th.toFloat() / state.canvasHeight.coerceAtLeast(1))
            CanvasRenderer.renderProject(c, state, 256, synchronous = true)
            outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    // === PIXELLAB TWO-WAY TEXT STYLES (read /pixellab/textstyles/, write ONLY to /LumaLab/textstyles/) ===

    fun listUserTextStyles(context: Context): List<PlabTextStyle> {
        val out = ArrayList<PlabTextStyle>()
        val scanDirs = buildList {
            if (PixelLabStorage.hasAllFilesAccess(context)) {
                if (PixelLabStorage.LUMALAB_TEXT_STYLES_DIR.exists()) add(PixelLabStorage.LUMALAB_TEXT_STYLES_DIR)
                if (PixelLabStorage.PIXELLAB_TEXT_STYLES_DIR.exists()) add(PixelLabStorage.PIXELLAB_TEXT_STYLES_DIR)
            }
            val internalDir = File(context.filesDir, "my_styles")
            if (internalDir.exists()) add(internalDir)
        }
        val seenIds = HashSet<String>()
        for (root in scanDirs) {
            root.listFiles()
                ?.filter { it.isDirectory }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { dir ->
                    if (!seenIds.add(dir.name)) return@forEach
                    if (File(dir, "deleted").exists()) return@forEach
                    val plabFile = File(dir, "data.plab")
                    if (!plabFile.exists()) return@forEach
                    val json = runCatching { JSONObject(plabFile.readText()) }.getOrNull() ?: return@forEach
                    val thumb = File(dir, "thumb").takeIf { it.exists() && it.isFile }?.absolutePath
                    out.add(
                        BundledAssetManager.parseTextStyleFromJson(
                            context = context,
                            id = dir.name,
                            name = json.optString("textTextString", dir.name).ifBlank { dir.name },
                            thumbPath = thumb,
                            json = json,
                            presetRootDir = dir,
                            isUserStyle = true,
                            styleDirPath = dir.absolutePath
                        )
                    )
                }
        }
        return out
    }

    suspend fun saveUserTextStyle(context: Context, layer: TextLayer): PlabTextStyle? = withContext(Dispatchers.IO) {
        try {
            val epoch = (System.currentTimeMillis() / 1000L).toString()
            val targetRoot = if (PixelLabStorage.ensureLumaLabDirs(context)) {
                PixelLabStorage.LUMALAB_TEXT_STYLES_DIR
            } else {
                File(context.filesDir, "my_styles").apply { mkdirs() }
            }
            val styleDir = File(targetRoot, epoch).apply { mkdirs() }
            val sampleLayer = layer.copy(
                id = "style_sample",
                x = 160f,
                y = 64f,
                width = 300f,
                height = 110f,
                fontSize = 48f,
                rotation = 0f,
                scaleX = 1f,
                scaleY = 1f,
                text = "Sample"
            )
            val json = textLayerToPlabObject(sampleLayer, 320, 128, null).apply {
                // Keep exact font path/key reference cleanly
                put("textTextFont", JSONObject().put("interval1", JSONObject().put(
                    "textsIntervalsFont",
                    layer.fontKey.removePrefix(FontManager.ASSET_FONT_PREFIX).removePrefix("file:")
                )))
            }
            File(styleDir, "data.plab").writeText(json.toString())

            // Render crisp PNG thumbnail for My Styles gallery card
            val thumbBmp = BitmapUtils.safeCreateBitmap(320, 128)
            val c = Canvas(thumbBmp)
            CanvasRenderer.renderProject(
                c,
                ProjectState(
                    canvasWidth = 320,
                    canvasHeight = 128,
                    background = CanvasBackground.Transparent,
                    layers = listOf(sampleLayer)
                ),
                320
            )
            val thumbFile = File(styleDir, "thumb")
            thumbFile.outputStream().use { thumbBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!thumbBmp.isRecycled) thumbBmp.recycle()

            BundledAssetManager.parseTextStyleFromJson(
                context = context,
                id = epoch,
                name = layer.text.take(20).ifBlank { "Sample" },
                thumbPath = thumbFile.absolutePath,
                json = json,
                presetRootDir = styleDir,
                isUserStyle = true,
                styleDirPath = styleDir.absolutePath
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun deleteUserTextStyle(style: PlabTextStyle): Boolean {
        val path = style.styleDirPath ?: return false
        val dir = File(path)
        if (!dir.exists()) return false
        if (PixelLabStorage.isInsidePixelLab(dir)) {
            // /storage/emulated/0/pixellab/ is strictly read-only
            return false
        }
        return runCatching {
            dir.deleteRecursively()
        }.getOrDefault(false)
    }
}
