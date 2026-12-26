package org.lumalab.app.engine

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.LumaLabApplication
import org.lumalab.app.model.FontEntry
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

object FontManager {
    private const val PREFS = "lumalab_fonts"
    private const val KEY_RECENT = "recent_fonts"
    private const val INDEX_FILE = "my_fonts_index.json"
    private const val FONT_INDEX_JSON_V2 = "font_index_v2.json"
    private const val CUSTOM_INDEX_TSV = "my_fonts_index_v2.tsv"
    private const val BUNDLED_INDEX_TSV = "bundled_fonts_index_v2.tsv"
    private const val CACHE_VERSION_CUSTOM = "LUMALAB_FONT_CACHE_V4"
    private const val CACHE_VERSION_BUNDLED = "LUMALAB_BUNDLED_FONT_CACHE_V3"
    const val ASSET_FONT_PREFIX = "asset:"

    private val SUPPORTED_EXTENSIONS = setOf("ttf", "otf", "ttc", "otc", "woff", "woff2")
    private val SKIP_DIR_NAMES = setOf(
        ".thumbnails", ".cache", ".trash", ".git", ".gradle",
        "android", "data", "obb", "cache", "lost.dir"
    )

    // Generous LRU cache of 256 Typefaces so scrolling 2,000+ fonts stays 60 FPS with zero OOM
    private val typefaceLru = LruCache<String, Typeface>(256)
    @Volatile private var cachedBundledFontsList: List<FontEntry>? = null
    @Volatile private var cachedCustomFontsList: List<FontEntry>? = null
    private val _fontRevision = MutableStateFlow(0)
    val fontRevision: StateFlow<Int> = _fontRevision.asStateFlow()

    fun notifyFontsChanged() {
        _fontRevision.value = _fontRevision.value + 1
    }

    val builtInFonts: List<FontEntry> = listOf(
        FontEntry("system:sans-bold", "Sans Bold", false, "Basic", languageCategory = "English", styleCategory = "Bold / Display"),
        FontEntry("system:sans", "Clean Sans", false, "Basic", languageCategory = "English", styleCategory = "Sans-Serif"),
        FontEntry("system:serif", "Editorial Serif", false, "Basic", languageCategory = "English", styleCategory = "Serif"),
        FontEntry("system:mono", "Mono Tech", false, "Basic", languageCategory = "English", styleCategory = "Typography"),
        FontEntry("system:condensed", "Condensed", false, "Basic", languageCategory = "English", styleCategory = "Typography"),
        FontEntry("system:casual", "Display Casual", false, "Display", languageCategory = "English", styleCategory = "Handwritten / Script")
    )

    private fun getAppVersionTag(context: Context): String {
        return runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else pi.versionCode.toLong()
            "${code}_${pi.lastUpdateTime}"
        }.getOrDefault("v1")
    }

    fun listBundledFonts(context: Context): List<FontEntry> {
        cachedBundledFontsList?.let { return it }
        val versionTag = "${CACHE_VERSION_BUNDLED}|${getAppVersionTag(context)}"
        val cacheFile = File(context.filesDir, BUNDLED_INDEX_TSV)
        val cached = runCatching {
            loadFontIndexTsv(cacheFile, expectedHeader = versionTag, isCustom = false)
        }.getOrDefault(emptyList())

        val groupOrder = listOf("Basic", "Display", "Modern", "Poster", "Signature", "Fancy", "Malayalam", "Arabic", "Other")
        val combined = if (cached.isNotEmpty()) {
            builtInFonts + cached
        } else {
            val scannedAssets = ArrayList<FontEntry>(1800)
            scanAssetFontDir(context, "fonts", scannedAssets)
            val sortedAssets = scannedAssets.sortedWith(
                compareBy<FontEntry>(
                    { val idx = groupOrder.indexOf(it.folderGroup); if (idx >= 0) idx else 99 },
                    { it.displayName.lowercase() }
                )
            )
            saveFontIndexTsv(cacheFile, versionTag, sortedAssets)
            builtInFonts + sortedAssets
        }

        // Sort combined list together so builtInFonts ("Basic", "Display") merge contiguously
        // with asset folder groups of the same name (never splitting "Basic" into two headers).
        return combined
            .distinctBy { it.key }
            .sortedWith(
                compareBy<FontEntry>(
                    { val idx = groupOrder.indexOf(it.folderGroup); if (idx >= 0) idx else 99 },
                    { it.isCustom },
                    { it.displayName.lowercase() }
                )
            ).also { cachedBundledFontsList = it }
    }

    private fun scanAssetFontDir(context: Context, dirPath: String, out: MutableList<FontEntry>) {
        val entries = runCatching { context.assets.list(dirPath) }.getOrNull() ?: return
        val category = categorizeFontFolder(dirPath)
        for (name in entries) {
            val fullPath = "$dirPath/$name"
            if (name.endsWith(".ttf", true) || name.endsWith(".otf", true)) {
                val baseName = name.substringBeforeLast('.')
                val clean = baseName.replace('_', ' ').replace('-', ' ').trim()
                val cls = runCatching {
                    context.assets.open(fullPath).use { ins ->
                        FontClassifier.classifyBytes(ins.readBytes(), fullPath, baseName)
                    }
                }.getOrElse {
                    FontClassifier.classifyPathOnly(fullPath, baseName)
                }
                out.add(
                    FontEntry(
                        key = "$ASSET_FONT_PREFIX$fullPath",
                        displayName = clean.ifBlank { name },
                        isCustom = false,
                        folderGroup = category,
                        formatLabel = name.substringAfterLast('.', "").uppercase(),
                        languageCategory = cls.language,
                        styleCategory = cls.style
                    )
                )
            } else if (!name.contains('.')) {
                scanAssetFontDir(context, fullPath, out)
            }
        }
    }

    private fun categorizeFontFolder(path: String): String {
        val lower = path.lowercase()
        return when {
            lower.contains("basic") || lower.contains("standard") -> "Basic"
            lower.contains("malayalam") || lower.contains("fml") || lower.contains("mltt") ||
                lower.contains("mvm") || lower.contains("scribe") || lower.contains("majid") -> "Malayalam"
            lower.contains("خط") || lower.contains("پښتو") || lower.contains("arabic") -> "Arabic"
            lower.contains("poster") || lower.contains("bold") || lower.contains("logo") ||
                lower.contains("shapes") || lower.contains("number") -> "Display"
            lower.contains("modern") || lower.contains("english") || lower.contains("100+") -> "Modern"
            lower.contains("signature") -> "Signature"
            lower.contains("fancy") || lower.contains("ssf") -> "Fancy"
            else -> "Display"
        }
    }

    private fun sanitizeField(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun loadFontIndexTsv(file: File, expectedHeader: String, isCustom: Boolean): List<FontEntry> {
        if (!file.exists()) return emptyList()
        return try {
            BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 65536).use { reader ->
                val header = reader.readLine() ?: return emptyList()
                if (header != expectedHeader) return emptyList()
                val out = ArrayList<FontEntry>(8192)
                var line = reader.readLine()
                while (line != null) {
                    if (line.isNotEmpty()) {
                        val parts = line.split('\t')
                        if (parts.size >= 7) {
                            val key = parts[0]
                            if (key.isNotBlank()) {
                                out.add(
                                    FontEntry(
                                        key = key,
                                        displayName = parts[1],
                                        isCustom = isCustom,
                                        folderGroup = parts[2],
                                        formatLabel = parts[3],
                                        folderSubtitle = parts[4],
                                        languageCategory = parts[5].ifBlank { "Other" },
                                        styleCategory = parts[6].ifBlank { "Classic / Regular" },
                                        lastModifiedMs = parts.getOrNull(7)?.toLongOrNull() ?: 0L,
                                        fileSizeBytes = parts.getOrNull(8)?.toLongOrNull() ?: 0L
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

    private fun saveFontIndexTsv(file: File, header: String, fonts: List<FontEntry>) {
        runCatching {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            BufferedWriter(OutputStreamWriter(FileOutputStream(tmp), Charsets.UTF_8), 65536).use { writer ->
                writer.write(header)
                writer.newLine()
                for (f in fonts) {
                    writer.write(sanitizeField(f.key))
                    writer.write('\t'.code)
                    writer.write(sanitizeField(f.displayName))
                    writer.write('\t'.code)
                    writer.write(sanitizeField(f.folderGroup))
                    writer.write('\t'.code)
                    writer.write(sanitizeField(f.formatLabel))
                    writer.write('\t'.code)
                    writer.write(sanitizeField(f.folderSubtitle))
                    writer.write('\t'.code)
                    writer.write(sanitizeField(f.languageCategory))
                    writer.write('\t'.code)
                    writer.write(sanitizeField(f.styleCategory))
                    writer.write('\t'.code)
                    writer.write(f.lastModifiedMs.toString())
                    writer.write('\t'.code)
                    writer.write(f.fileSizeBytes.toString())
                    writer.newLine()
                }
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun watchedFontDirectories(context: Context): List<File> {
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val dirs = ArrayList<File>(12)
        dirs.add(File(context.filesDir, "fonts"))
        if (PixelLabStorage.hasAllFilesAccess(context) && extRoot != null) {
            dirs.add(PixelLabStorage.LUMALAB_FONTS_DIR)
            dirs.add(PixelLabStorage.PIXELLAB_FONTS_DIR)
            dirs.add(File(extRoot, "Fonts"))
            dirs.add(File(extRoot, "Download"))
            dirs.add(File(extRoot, "Documents"))
            dirs.add(File(extRoot, "pixellab"))
            dirs.add(File(extRoot, "LumaLab"))
            dirs.add(File(extRoot, "Telegram"))
            dirs.add(File(extRoot, "WhatsApp"))
        }
        return dirs
    }

    fun haveCustomFontDirectoriesChanged(context: Context): Boolean {
        val jsonFile = File(context.filesDir, FONT_INDEX_JSON_V2)
        if (!jsonFile.exists() || jsonFile.length() < 32L) return true
        return runCatching {
            val root = JSONObject(jsonFile.readText(Charsets.UTF_8))
            if (root.optString("cacheVersion") != CACHE_VERSION_CUSTOM) return@runCatching true
            val mtimes = root.optJSONObject("dirMtimes") ?: return@runCatching true
            for (d in watchedFontDirectories(context)) {
                val prev = mtimes.optLong(d.absolutePath, -1L)
                val cur = if (d.exists()) d.lastModified() else 0L
                if (prev != cur) return@runCatching true
            }
            false
        }.getOrDefault(true)
    }

    fun loadCachedCustomFontsIndex(context: Context): List<FontEntry> {
        cachedCustomFontsList?.let { return it }

        // 1. Primary fast JSON index (<20ms)
        val jsonV2File = File(context.filesDir, FONT_INDEX_JSON_V2)
        if (jsonV2File.exists() && jsonV2File.length() > 16L) {
            val parsed = runCatching {
                val root = JSONObject(jsonV2File.readText(Charsets.UTF_8))
                if (root.optString("cacheVersion") != CACHE_VERSION_CUSTOM) return@runCatching emptyList()
                val arr = root.optJSONArray("fonts") ?: return@runCatching emptyList()
                val list = ArrayList<FontEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val key = obj.optString("key").ifBlank {
                        val p = obj.optString("path")
                        if (p.isNotBlank()) "file:$p" else ""
                    }
                    if (key.isBlank()) continue
                    list.add(
                        FontEntry(
                            key = key,
                            displayName = obj.optString("displayName"),
                            isCustom = true,
                            folderGroup = obj.optString("folderGroup", "My Fonts"),
                            formatLabel = obj.optString("formatLabel", ""),
                            folderSubtitle = obj.optString("folderSubtitle", ""),
                            languageCategory = obj.optString("language", obj.optString("languageCategory", "Other")).ifBlank { "Other" },
                            styleCategory = obj.optString("style", obj.optString("styleCategory", "Classic / Regular")).ifBlank { "Classic / Regular" },
                            lastModifiedMs = obj.optLong("mtime", obj.optLong("lastModifiedMs", 0L)),
                            fileSizeBytes = obj.optLong("size", obj.optLong("fileSizeBytes", 0L))
                        )
                    )
                }
                list
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) {
                cachedCustomFontsList = parsed
                return parsed
            }
        }

        // 2. Fallback TSV index
        val tsvFile = File(context.filesDir, CUSTOM_INDEX_TSV)
        val tsvList = loadFontIndexTsv(tsvFile, expectedHeader = CACHE_VERSION_CUSTOM, isCustom = true)
        if (tsvList.isNotEmpty()) {
            cachedCustomFontsList = tsvList
            return tsvList
        }

        // Fallback migration from legacy JSON cache without slow File.exists() syscalls
        return try {
            val file = File(context.filesDir, INDEX_FILE)
            if (!file.exists()) return emptyList()
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val list = ArrayList<FontEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key")
                if (key.isBlank()) continue
                val dispName = obj.optString("displayName")
                val path = key.removePrefix("file:")
                val cls = FontClassifier.classifyPathOnly(path, dispName)
                list.add(
                    FontEntry(
                        key = key,
                        displayName = dispName,
                        isCustom = true,
                        folderGroup = obj.optString("folderGroup", "My Fonts"),
                        formatLabel = obj.optString("formatLabel", ""),
                        folderSubtitle = obj.optString("folderSubtitle", ""),
                        languageCategory = obj.optString("languageCategory").ifBlank { cls.language },
                        styleCategory = obj.optString("styleCategory").ifBlank { cls.style },
                        lastModifiedMs = obj.optLong("lastModifiedMs", 0L),
                        fileSizeBytes = obj.optLong("fileSizeBytes", 0L)
                    )
                )
            }
            if (list.isNotEmpty()) cachedCustomFontsList = list
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveCachedCustomFontsIndex(context: Context, fonts: List<FontEntry>) {
        cachedCustomFontsList = fonts
        saveFontIndexTsv(File(context.filesDir, CUSTOM_INDEX_TSV), CACHE_VERSION_CUSTOM, fonts)
        runCatching {
            val dirMtimes = JSONObject()
            for (d in watchedFontDirectories(context)) {
                dirMtimes.put(d.absolutePath, if (d.exists()) d.lastModified() else 0L)
            }
            val arr = JSONArray()
            for (f in fonts) {
                arr.put(
                    JSONObject().apply {
                        put("key", f.key)
                        put("path", f.key.removePrefix("file:"))
                        put("displayName", f.displayName)
                        put("language", f.languageCategory)
                        put("style", f.styleCategory)
                        put("mtime", f.lastModifiedMs)
                        put("size", f.fileSizeBytes)
                        put("folderGroup", f.folderGroup)
                        put("formatLabel", f.formatLabel)
                        put("folderSubtitle", f.folderSubtitle)
                    }
                )
            }
            val root = JSONObject().apply {
                put("version", 2)
                put("cacheVersion", CACHE_VERSION_CUSTOM)
                put("dirMtimes", dirMtimes)
                put("fonts", arr)
            }
            val target = File(context.filesDir, FONT_INDEX_JSON_V2)
            val tmp = File(context.filesDir, "$FONT_INDEX_JSON_V2.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun listUserCustomFonts(context: Context): List<FontEntry> {
        val cached = loadCachedCustomFontsIndex(context)
        if (cached.isNotEmpty()) return cached
        return scanAllDeviceFontsBlocking(context)
    }

    @Volatile
    private var fuzzyFontIndex: Map<String, String>? = null

    /** Verifies actual supported script inside a font using Paint.hasGlyph() instead of guessing from filename. */
    private fun detectLanguageByGlyph(tf: Typeface?, fallbackLang: String): String {
        if (tf == null) return fallbackLang
        return runCatching {
            val p = Paint().apply { typeface = tf; textSize = 24f }
            val hasMal = p.hasGlyph("\u0D05") && p.hasGlyph("\u0D15") && p.hasGlyph("\u0D2E")
            val hasArab = p.hasGlyph("\u0628") && p.hasGlyph("\u0639") && p.hasGlyph("\u0645")
            val hasHindi = p.hasGlyph("\u0905") && p.hasGlyph("\u0915") && p.hasGlyph("\u092E")
            val hasTamil = p.hasGlyph("\u0B85") && p.hasGlyph("\u0B95") && p.hasGlyph("\u0BAE")
            val hasLatin = p.hasGlyph("A") && p.hasGlyph("a") && p.hasGlyph("M")
            when {
                hasMal -> "Malayalam"
                hasArab -> "Arabic"
                hasHindi -> "Hindi"
                hasTamil -> "Tamil"
                hasLatin -> "English"
                else -> fallbackLang.ifBlank { "Other" }
            }
        }.getOrDefault(fallbackLang)
    }

    /** Guarantees a valid working font for imported PLP text even if the original font is missing on device. */
    fun resolveFallbackFontForText(context: Context, text: String, isBold: Boolean): String {
        val defaultSys = if (isBold) "system:sans-bold" else "system:sans"
        if (text.isBlank()) return defaultSys
        var hasArab = false
        var hasMal = false
        for (ch in text) {
            val code = ch.code
            if (code in 0x0600..0x06FF || code in 0x0750..0x077F || code in 0xFB50..0xFEFF) { hasArab = true; break }
            if (code in 0x0D00..0x0D7F) { hasMal = true; break }
        }
        val targetLang = when {
            hasArab -> "Arabic"
            hasMal -> "Malayalam"
            else -> return defaultSys
        }
        val customMatch = loadCachedCustomFontsIndex(context).firstOrNull {
            it.languageCategory.equals(targetLang, ignoreCase = true)
        }?.key
        if (customMatch != null) return customMatch
        val bundledMatch = listBundledFonts(context).firstOrNull {
            it.languageCategory.equals(targetLang, ignoreCase = true)
        }?.key
        return bundledMatch ?: defaultSys
    }

    private fun normalizeFontToken(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun getOrBuildFuzzyFontIndex(context: Context): Map<String, String> {
        fuzzyFontIndex?.let { return it }
        val map = LinkedHashMap<String, String>(2048)

        fun indexKey(rawName: String, fontKey: String) {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            val noExt = base.substringBeforeLast('.')
            val lowerBase = base.lowercase()
            val lowerNoExt = noExt.lowercase()
            val norm = normalizeFontToken(noExt)
            if (lowerBase.isNotBlank() && !map.containsKey(lowerBase)) map[lowerBase] = fontKey
            if (lowerNoExt.isNotBlank() && !map.containsKey(lowerNoExt)) map[lowerNoExt] = fontKey
            if (norm.isNotBlank() && !map.containsKey(norm)) map[norm] = fontKey
        }

        // 1. User custom fonts (cached index first so it's instant, plus PixelLab/LumaLab font folders)
        val custom = loadCachedCustomFontsIndex(context)
        for (entry in custom) {
            val pathOrName = entry.key.removePrefix("file:")
            indexKey(pathOrName, entry.key)
            indexKey(entry.displayName, entry.key)
        }

        // 2. Quick recursive scan of PixelLab/fonts & LumaLab/fonts in case new fonts were added
        fun scanFontFolderQuick(dir: File, depth: Int) {
            if (!dir.exists() || !dir.isDirectory || depth <= 0) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (f.isDirectory) {
                    if (!shouldSkipDir(f)) scanFontFolderQuick(f, depth - 1)
                } else if (f.isFile && f.extension.lowercase() in SUPPORTED_EXTENSIONS) {
                    indexKey(f.name, "file:${f.absolutePath}")
                }
            }
        }
        scanFontFolderQuick(PixelLabStorage.LUMALAB_FONTS_DIR, 2)
        scanFontFolderQuick(PixelLabStorage.PIXELLAB_FONTS_DIR, 2)
        val extRoot = android.os.Environment.getExternalStorageDirectory()
        scanFontFolderQuick(File(extRoot, "fonts/all"), 2)
        scanFontFolderQuick(File(extRoot, "pixellabgood/assets/fonts"), 2)
        scanFontFolderQuick(File(extRoot, "fonnnn"), 2)

        // 3. Bundled asset fonts + system fonts
        for (entry in listBundledFonts(context)) {
            val rel = entry.key.removePrefix(ASSET_FONT_PREFIX)
            indexKey(rel, entry.key)
            indexKey(entry.displayName, entry.key)
        }

        fuzzyFontIndex = map
        return map
    }

    /**
     * Resolves a font reference from .plp, .pst, .psd, .svg, .pdf, or .ai to a valid LumaLab fontKey.
     * Supports embedded preset resources, asset fonts, exact/recursive local .ttf/.otf files,
     * and fuzzy normalized font-name matching against the cached font index.
     */
    fun resolveFontKeyFuzzy(context: Context, rawRef: String?, presetRootDir: File? = null): String? {
        if (rawRef.isNullOrBlank()) return null
        val trimmed = rawRef.trim()
        if (trimmed.startsWith("system:") || trimmed.startsWith(ASSET_FONT_PREFIX) || trimmed.startsWith("file:")) {
            if (trimmed.startsWith("file:")) {
                val f = File(trimmed.removePrefix("file:"))
                if (f.exists() && f.isFile) return trimmed
            } else {
                return trimmed
            }
        }

        // 1. Direct asset path
        if (!trimmed.startsWith("/")) {
            val exists = runCatching { context.assets.open(trimmed).use { true } }.getOrDefault(false)
            if (exists) return "$ASSET_FONT_PREFIX$trimmed"
        }

        // 2. Preset root /res/<id> or direct file path
        val resolvedRes = PixelLabStorage.resolvePixelLabResourceFile(trimmed, presetRootDir)
        if (resolvedRes != null && resolvedRes.exists() && resolvedRes.isFile) {
            // Auto-add bundled project font into permanent My Fonts folder if valid
            val savedPermanent = runCatching {
                val ext = resolvedRes.extension.lowercase()
                if (ext in SUPPORTED_EXTENSIONS || resolvedRes.length() > 4096L) {
                    val fontsDir = if (PixelLabStorage.ensureLumaLabDirs(context)) {
                        PixelLabStorage.LUMALAB_FONTS_DIR.apply { mkdirs() }
                    } else File(context.filesDir, "fonts").apply { mkdirs() }
                    val safeName = resolvedRes.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val finalName = if (ext in SUPPORTED_EXTENSIONS) safeName else "$safeName.ttf"
                    val dst = File(fontsDir, finalName)
                    if (!dst.exists() || dst.length() != resolvedRes.length()) {
                        resolvedRes.copyTo(dst, overwrite = true)
                    }
                    if (dst.exists() && dst.length() > 0L) dst else null
                } else null
            }.getOrNull()
            return "file:${(savedPermanent ?: resolvedRes).absolutePath}"
        }

        // 3. Lookup against cached fuzzy font index
        val index = getOrBuildFuzzyFontIndex(context)
        val fileName = trimmed.substringAfterLast('/').substringAfterLast('\\')
        val noExt = fileName.substringBeforeLast('.')
        val norm = normalizeFontToken(noExt)

        index[fileName.lowercase()]?.let { return it }
        index[noExt.lowercase()]?.let { return it }
        if (norm.isNotBlank()) {
            index[norm]?.let { return it }
            // Substring / prefix fuzzy fallback for PostScript names like "Poppins-SemiBold" or "MontserratBold"
            if (norm.length >= 4) {
                var bestKey: String? = null
                var bestScore = Int.MAX_VALUE
                for ((k, v) in index) {
                    if (k.length >= 4 && (k.contains(norm) || norm.contains(k))) {
                        val diff = kotlin.math.abs(k.length - norm.length)
                        if (diff < bestScore) {
                            bestScore = diff
                            bestKey = v
                        }
                    }
                }
                if (bestKey != null) return bestKey
            }
        }

        // 4. Smart Language & Style fallback when exact font is not installed
        val lower = trimmed.lowercase()
        val isArabicHint = listOf("arab", "naskh", "kufi", "ruqaa", "amiri", "cairo", "tajawal", "thuluth", "diwani", "hacen", "ge_ss", "ae_", "alm", "noto_naskh", "scheherazade", "reem").any { it in lower }
        if (isArabicHint) {
            index.entries.firstOrNull { (k, _) ->
                listOf("arab", "amiri", "cairo", "kufi", "naskh", "tajawal", "thuluth", "hacen").any { it in k }
            }?.value?.let { return it }
        }
        val isMalayalamHint = listOf("mal", "manjari", "gayathri", "chilanka", "meera", "karumbi", "rachana", "anek", "ml_", "fkl", "dyuthi", "suruma").any { it in lower }
        if (isMalayalamHint) {
            index.entries.firstOrNull { (k, _) ->
                listOf("mal", "manjari", "gayathri", "meera", "rachana", "anek", "fkl").any { it in k }
            }?.value?.let { return it }
        }
        return when {
            lower.contains("mono") || lower.contains("courier") || lower.contains("consolas") -> "system:mono"
            lower.contains("serif") || lower.contains("times") || lower.contains("georgia") || lower.contains("playfair") || lower.contains("garamond") -> "system:serif"
            lower.contains("script") || lower.contains("cursive") || lower.contains("hand") || lower.contains("brush") || lower.contains("callig") || lower.contains("lobster") -> "system:serif"
            lower.contains("bold") || lower.contains("black") || lower.contains("heavy") || lower.contains("extra") || lower.contains("poster") || lower.contains("impact") -> "system:sans-bold"
            lower.contains("serif") && !lower.contains("sans") || lower.contains("times") || lower.contains("georgia") -> "system:serif"
            lower.contains("condensed") -> "system:condensed"
            lower.contains("casual") || lower.contains("comic") -> "system:casual"
            lower.contains("bold") || lower.contains("black") || lower.contains("heavy") -> "system:sans-bold"
            else -> null
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val fontScanDispatcher = Dispatchers.IO.limitedParallelism(1)

    suspend fun scanAllDeviceFonts(
        context: Context,
        onProgress: (partial: List<FontEntry>, foundCount: Int) -> Unit = { _, _ -> }
    ): List<FontEntry> = withContext(fontScanDispatcher) {
        val result = scanAllDeviceFontsBlocking(context, onProgress)
        saveCachedCustomFontsIndex(context, result)
        fuzzyFontIndex = null
        notifyFontsChanged()
        result
    }

    private fun scanAllDeviceFontsBlocking(
        context: Context,
        onProgress: ((partial: List<FontEntry>, foundCount: Int) -> Unit)? = null
    ): List<FontEntry> {
        // Load existing v2 TSV index for incremental sync (reuses classification if size+mtime unchanged)
        val cachedList = loadFontIndexTsv(
            File(context.filesDir, CUSTOM_INDEX_TSV),
            expectedHeader = CACHE_VERSION_CUSTOM,
            isCustom = true
        )
        val cachedByKey = HashMap<String, FontEntry>(cachedList.size.coerceAtLeast(16))
        for (c in cachedList) {
            cachedByKey[c.key] = c
        }
        val hasWarmCache = cachedByKey.isNotEmpty()

        val dedupKeys = HashSet<String>(cachedList.size.coerceAtLeast(512))
        val collected = ArrayList<FontEntry>(cachedList.size.coerceAtLeast(512))
        val visitedDirs = HashSet<String>(1024)
        var lastEmitCount = 0

        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val extRootPath = extRoot?.absolutePath?.trimEnd('/') ?: "/storage/emulated/0"

        fun makeFolderSubtitle(file: File): String {
            val parent = file.parentFile?.absolutePath ?: return "Internal"
            return when {
                parent.startsWith(context.filesDir.absolutePath) -> "LumaLab Imported"
                parent.startsWith(extRootPath) -> parent.removePrefix(extRootPath).trimStart('/').ifBlank { "Internal Storage" }
                else -> file.parentFile?.name ?: "Storage"
            }
        }

        fun isCrypticFontStem(stem: String): Boolean {
            val s = stem.trim()
            if (s.length <= 5) return true
            if (s.all { it.isDigit() || it == '_' || it == '-' }) return true
            val digits = s.count { it.isDigit() }
            val uppers = s.count { it.isUpperCase() }
            val lowers = s.count { it.isLowerCase() }
            // Random hash/short codes like 0hJQ, 0k4p, 11h3, a9B2xQ
            if (s.length <= 10 && digits > 0 && uppers > 0 && lowers > 0 && !s.contains(' ')) return true
            return false
        }

        fun chooseReadableDisplayName(fileStem: String, sfntFamily: String?): String {
            val cleanStem = fileStem.replace('_', ' ').replace('-', ' ').trim()
            val fam = sfntFamily?.trim()
            if (!fam.isNullOrBlank()) {
                if (isCrypticFontStem(fileStem)) return fam
                if (fam.contains(' ') && !cleanStem.contains(' ') && fam.length > cleanStem.length) return fam
            }
            return cleanStem.ifBlank { fam ?: fileStem }
        }

        fun tryAddFontFile(f: File) {
            try {
                if (!f.isFile || !f.canRead()) return
                val size = f.length()
                if (size < 64L || size > 40L * 1024L * 1024L) return
                val ext = f.extension.lowercase()
                val isSupportedExt = ext in SUPPORTED_EXTENSIONS
                if (!isSupportedExt && !PixelLabStorage.isFontFileHeader(f)) return

                // Deduplicate identical fonts across folders by (lowercaseFilename, fileSizeBytes)
                val dedupId = "${f.name.lowercase()}|$size"
                if (!dedupKeys.add(dedupId)) return

                val key = "file:${f.absolutePath}"
                val mtime = f.lastModified()
                val prev = cachedByKey[key]

                val entry = if (
                    prev != null &&
                    prev.fileSizeBytes == size &&
                    prev.lastModifiedMs == mtime &&
                    prev.languageCategory.isNotBlank() &&
                    prev.styleCategory.isNotBlank()
                ) {
                    prev
                } else {
                    val fmtLabel = if (isSupportedExt) ext.uppercase() else "TTF"
                    val subtitle = makeFolderSubtitle(f)
                    val cls = FontClassifier.classifyFile(f)
                    val readableName = chooseReadableDisplayName(f.nameWithoutExtension, cls.familyName).ifBlank { f.name }
                    FontEntry(
                        key = key,
                        displayName = readableName,
                        isCustom = true,
                        folderGroup = "My Fonts",
                        formatLabel = fmtLabel,
                        folderSubtitle = subtitle,
                        languageCategory = cls.language,
                        styleCategory = cls.style,
                        lastModifiedMs = mtime,
                        fileSizeBytes = size
                    )
                }

                collected.add(entry)
                if (onProgress != null && collected.size - lastEmitCount >= 250) {
                    lastEmitCount = collected.size
                    val partial = if (hasWarmCache) emptyList() else collected.sortedBy { it.displayName.lowercase() }
                    onProgress(partial, collected.size)
                }
            } catch (_: Throwable) {
            }
        }

        fun shouldSkipDir(dir: File): Boolean {
            val name = dir.name.lowercase()
            if (name.startsWith(".")) return true
            if (name in SKIP_DIR_NAMES) return true
            val abs = dir.absolutePath.lowercase()
            if (abs == "$extRootPath/android/data".lowercase() || abs == "$extRootPath/android/obb".lowercase()) {
                return true
            }
            return false
        }

        fun walkDir(dir: File, depthLeft: Int) {
            if (depthLeft < 0) return
            try {
                if (!dir.exists() || !dir.isDirectory) return
                val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
                if (!visitedDirs.add(canonical)) return
                val children = dir.listFiles() ?: return
                for (child in children) {
                    if (child.isFile) {
                        tryAddFontFile(child)
                    } else if (child.isDirectory && !shouldSkipDir(child)) {
                        walkDir(child, depthLeft - 1)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        // 1. App-private imported fonts
        walkDir(File(context.filesDir, "fonts").apply { mkdirs() }, 3)

        // 2. Priority external folders first so user's downloaded fonts appear immediately
        if (PixelLabStorage.hasAllFilesAccess(context) && extRoot != null) {
            val priorityDirs = listOf(
                PixelLabStorage.LUMALAB_FONTS_DIR,
                PixelLabStorage.PIXELLAB_FONTS_DIR,
                File(extRoot, "Fonts"),
                File(extRoot, "Download"),
                File(extRoot, "Documents"),
                File(extRoot, "pixellab"),
                File(extRoot, "LumaLab"),
                File(extRoot, "Telegram"),
                File(extRoot, "WhatsApp"),
                File(extRoot, "Android/media")
            )
            for (pd in priorityDirs) {
                walkDir(pd, 5)
            }
            // 3. Full recursive scan of /storage/emulated/0/
            walkDir(extRoot, 7)
        } else {
            // MediaStore fallback when All-Files Access is not yet granted
            scanMediaStoreFonts(context, ::tryAddFontFile)
        }

        return collected.sortedBy { it.displayName.lowercase() }
    }

    private fun scanMediaStoreFonts(context: Context, onFile: (File) -> Unit) {
        try {
            val uri = MediaStore.Files.getContentUri("external")
            @Suppress("DEPRECATION")
            val projection = arrayOf(MediaStore.MediaColumns.DATA)
            val selection = "(" +
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.ttf' OR " +
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.otf' OR " +
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.ttc' OR " +
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.otc' OR " +
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.woff' OR " +
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.woff2'" +
                ")"
            context.contentResolver.query(uri, projection, selection, null, null)?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (dataIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(dataIdx) ?: continue
                        onFile(File(path))
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun getRecentFontKeys(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECENT, "") ?: ""
        return raw.split('|').filter { it.isNotBlank() }.distinct()
    }

    fun recordRecentFont(context: Context, fontKey: String) {
        if (fontKey.isBlank()) return
        val current = getRecentFontKeys(context).toMutableList()
        current.remove(fontKey)
        current.add(0, fontKey)
        val trimmed = current.take(40)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT, trimmed.joinToString("|"))
            .apply()
    }

    fun buildFallbackEntryForKey(fontKey: String): FontEntry? {
        if (fontKey.isBlank()) return null
        builtInFonts.firstOrNull { it.key == fontKey }?.let { return it }
        return when {
            fontKey.startsWith("file:") -> {
                val path = fontKey.removePrefix("file:")
                val f = File(path)
                if (!f.exists() || !f.isFile) return null
                FontEntry(
                    key = fontKey,
                    displayName = resolveFontDisplayName(fontKey),
                    isCustom = true,
                    folderGroup = f.parentFile?.name ?: "My Fonts",
                    formatLabel = f.extension.uppercase(),
                    folderSubtitle = f.parentFile?.name ?: ""
                )
            }
            fontKey.startsWith(ASSET_FONT_PREFIX) -> {
                FontEntry(
                    key = fontKey,
                    displayName = resolveFontDisplayName(fontKey),
                    isCustom = false,
                    folderGroup = "Bundled"
                )
            }
            else -> null
        }
    }

    fun importFontFromUri(context: Context, uri: Uri): FontEntry? {
        val displayName = resolveDisplayName(context, uri) ?: "CustomFont_${System.currentTimeMillis()}.ttf"
        if (displayName.endsWith(".zip", ignoreCase = true)) {
            return importFontZipFromUri(context, uri)
        }
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val ext = safeName.substringAfterLast('.', "").lowercase()
        val finalName = if (ext in SUPPORTED_EXTENSIONS) safeName else "$safeName.ttf"
        val fontsDir = if (PixelLabStorage.ensureLumaLabDirs(context)) {
            PixelLabStorage.LUMALAB_FONTS_DIR.apply { mkdirs() }
        } else {
            File(context.filesDir, "fonts").apply { mkdirs() }
        }
        val outFile = File(fontsDir, finalName)
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            } ?: return null
            val tf = loadFontFileSafe(context, outFile) ?: run {
                outFile.delete()
                return null
            }
            val key = "file:${outFile.absolutePath}"
            typefaceLru.put(key, tf)
            fuzzyFontIndex = null
            notifyFontsChanged()
            val cls = FontClassifier.classifyFile(outFile)
            FontEntry(
                key = key,
                displayName = outFile.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                isCustom = true,
                folderGroup = "My Fonts",
                formatLabel = outFile.extension.uppercase().ifBlank { "TTF" },
                folderSubtitle = fontsDir.name,
                languageCategory = cls.language,
                styleCategory = cls.style,
                lastModifiedMs = outFile.lastModified(),
                fileSizeBytes = outFile.length()
            )
        } catch (_: Throwable) {
            outFile.delete()
            null
        }
    }

    private fun importFontZipFromUri(context: Context, uri: Uri): FontEntry? {
        val targetDir = if (PixelLabStorage.ensureLumaLabDirs(context)) {
            PixelLabStorage.LUMALAB_FONTS_DIR.apply { mkdirs() }
        } else {
            File(context.filesDir, "fonts").apply { mkdirs() }
        }
        var firstEntry: FontEntry? = null
        return try {
            context.contentResolver.openInputStream(uri)?.use { ins ->
                ZipInputStream(ins).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val name = File(entry.name).name
                            val ext = name.substringAfterLast('.', "").lowercase()
                            if (ext in SUPPORTED_EXTENSIONS && !name.startsWith(".")) {
                                val outFile = File(targetDir, name.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
                                FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                                if (firstEntry == null) {
                                    val tf = loadFontFileSafe(context, outFile)
                                    if (tf != null) {
                                        val key = "file:${outFile.absolutePath}"
                                        typefaceLru.put(key, tf)
                                        fuzzyFontIndex = null
                                        notifyFontsChanged()
                                        val cls = FontClassifier.classifyFile(outFile)
                                        firstEntry = FontEntry(
                                            key = key,
                                            displayName = outFile.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                                            isCustom = true,
                                            folderGroup = "My Fonts",
                                            formatLabel = ext.uppercase(),
                                            folderSubtitle = targetDir.name,
                                            languageCategory = cls.language,
                                            styleCategory = cls.style,
                                            lastModifiedMs = outFile.lastModified(),
                                            fileSizeBytes = outFile.length()
                                        )
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            firstEntry
        } catch (_: Throwable) {
            firstEntry
        }
    }

    fun importFontsFromFolderUri(context: Context, treeUri: Uri): Int {
        var count = 0
        try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext in SUPPORTED_EXTENSIONS || ext == "zip") {
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        if (importFontFromUri(context, fileUri) != null) count++
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return count
    }

    suspend fun loadTypefaceAsync(fontKey: String): Typeface = withContext(Dispatchers.IO) {
        val wasCached = typefaceLru.get(fontKey) != null
        val loaded = resolveBaseTypeface(fontKey)
        if (!wasCached && typefaceLru.get(fontKey) != null) {
            notifyFontsChanged()
        }
        loaded
    }

    /**
     * Decodes ONLY the specific font keys needed by the active project in parallel on Dispatchers.IO.
     * Each individual font is isolated in runCatching so a missing/corrupt font never stalls loading.
     */
    suspend fun preloadTypefacesParallel(
        fontKeys: Collection<String>,
        notify: Boolean = true
    ) {
        val unique = fontKeys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && typefaceLru.get(it) == null }
            .distinct()
            .toList()
        if (unique.isEmpty()) return
        val anyLoaded = AtomicBoolean(false)
        coroutineScope {
            unique.map { key ->
                async(Dispatchers.IO) {
                    runCatching {
                        resolveBaseTypeface(key)
                        if (typefaceLru.get(key) != null) {
                            anyLoaded.set(true)
                        }
                    }
                }
            }.awaitAll()
        }
        if (notify && anyLoaded.get()) {
            notifyFontsChanged()
        }
    }

    private val fontDisplayNameCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun resolveFontDisplayName(fontKey: String): String {
        if (fontKey.isBlank()) return "Default"
        fontDisplayNameCache[fontKey]?.let { return it }
        val resolved = when {
            fontKey.startsWith("system:") -> {
                builtInFonts.firstOrNull { it.key == fontKey }?.displayName
                    ?: fontKey.removePrefix("system:")
            }
            fontKey.startsWith("file:") -> {
                val path = fontKey.removePrefix("file:")
                val f = java.io.File(path)
                val ttfName = if (f.exists() && f.isFile) readTtfDisplayName(f) else null
                ttfName?.takeIf { it.isNotBlank() }
                    ?: path.substringAfterLast('/').substringBeforeLast('.').ifBlank { fontKey }
            }
            fontKey.startsWith(ASSET_FONT_PREFIX) -> {
                val rel = fontKey.removePrefix(ASSET_FONT_PREFIX)
                rel.substringAfterLast('/').substringBeforeLast('.').ifBlank { fontKey }
            }
            else -> fontKey.substringAfter(':').substringAfterLast('/').substringBeforeLast('.').ifBlank { fontKey }
        }
        fontDisplayNameCache[fontKey] = resolved
        return resolved
    }

    private fun readTtfDisplayName(file: java.io.File): String? = runCatching {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val fileLen = raf.length()
            if (fileLen < 12L) return@use null
            raf.skipBytes(4)
            val numTables = raf.readUnsignedShort().coerceAtMost(64)
            raf.skipBytes(6)
            var nameOffset = -1L
            val tagBytes = ByteArray(4)
            for (i in 0 until numTables) {
                if (raf.filePointer + 16L > fileLen) break
                raf.readFully(tagBytes)
                val tag = String(tagBytes, java.nio.charset.StandardCharsets.US_ASCII)
                raf.skipBytes(4)
                val offset = raf.readInt().toLong() and 0xFFFFFFFFL
                raf.skipBytes(4)
                if (tag == "name") {
                    nameOffset = offset
                    break
                }
            }
            if (nameOffset < 0L || nameOffset + 6L > fileLen) return@use null
            raf.seek(nameOffset)
            raf.readUnsignedShort()
            val count = raf.readUnsignedShort().coerceAtMost(256)
            val stringStorageOff = raf.readUnsignedShort().toLong()
            var fullName: String? = null
            var family: String? = null
            var subfamily: String? = null
            for (i in 0 until count) {
                if (raf.filePointer + 12L > fileLen) break
                val platformId = raf.readUnsignedShort()
                raf.readUnsignedShort()
                val langId = raf.readUnsignedShort()
                val nameId = raf.readUnsignedShort()
                val strLen = raf.readUnsignedShort()
                val strOff = raf.readUnsignedShort().toLong()
                val nextRec = raf.filePointer
                if ((nameId == 4 || nameId == 1 || nameId == 2) && strLen in 1..256) {
                    val strPos = nameOffset + stringStorageOff + strOff
                    if (strPos >= 0L && strPos + strLen <= fileLen) {
                        raf.seek(strPos)
                        val buf = ByteArray(strLen)
                        raf.readFully(buf)
                        val cs = if (platformId == 3 || platformId == 0) {
                            java.nio.charset.StandardCharsets.UTF_16BE
                        } else {
                            java.nio.charset.StandardCharsets.ISO_8859_1
                        }
                        val s = String(buf, cs).replace("\u0000", "").trim()
                        if (s.isNotBlank()) {
                            val isWinEn = (platformId == 3 && langId == 0x0409)
                            when (nameId) {
                                4 -> if (fullName == null || isWinEn) fullName = s
                                1 -> if (family == null || isWinEn) family = s
                                2 -> if (subfamily == null || isWinEn) subfamily = s
                            }
                        }
                    }
                    raf.seek(nextRec)
                }
            }
            fullName ?: when {
                family != null && subfamily != null &&
                    !subfamily.equals("Regular", ignoreCase = true) &&
                    !family.contains(subfamily, ignoreCase = true) -> "$family $subfamily"
                else -> family
            }
        }
    }.getOrNull()

    fun getCachedBaseTypefaceOrNull(fontKey: String): Typeface? = typefaceLru.get(fontKey)

    fun resolveTypeface(
        fontKey: String,
        isBold: Boolean,
        isItalic: Boolean,
        fontWeight: Int = if (isBold) 700 else 400
    ): Typeface {
        val base = resolveBaseTypeface(fontKey)
        val effWeight = if (fontWeight != 400) fontWeight.coerceIn(100, 900) else if (isBold) 700 else 400
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P && effWeight != 400 && effWeight != 700) {
            return Typeface.create(base, effWeight, isItalic)
        }
        val boldEffective = isBold || effWeight >= 600
        val style = when {
            boldEffective && isItalic -> Typeface.BOLD_ITALIC
            boldEffective -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, style)
    }

    private fun resolveBaseTypeface(fontKey: String): Typeface {
        typefaceLru.get(fontKey)?.let { return it }
        var cacheLoaded = true
        val loaded = when {
            fontKey.startsWith(ASSET_FONT_PREFIX) -> {
                val relPath = fontKey.removePrefix(ASSET_FONT_PREFIX)
                runCatching {
                    Typeface.createFromAsset(LumaLabApplication.instance.assets, relPath)
                }.getOrElse {
                    cacheLoaded = false
                    Typeface.SANS_SERIF
                }
            }
            fontKey.startsWith("file:") -> {
                val path = fontKey.removePrefix("file:")
                val f = File(path)
                val tf = if (f.exists()) loadFontFileSafe(LumaLabApplication.instance, f) else null
                if (tf != null) {
                    tf
                } else {
                    cacheLoaded = false
                    Typeface.SANS_SERIF
                }
            }
            fontKey == "system:sans-bold" -> Typeface.create("sans-serif", Typeface.BOLD)
            fontKey == "system:sans" -> Typeface.SANS_SERIF
            fontKey == "system:serif" -> Typeface.SERIF
            fontKey == "system:mono" -> Typeface.MONOSPACE
            fontKey == "system:condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            fontKey == "system:casual" -> Typeface.create("casual", Typeface.NORMAL)
            else -> Typeface.SANS_SERIF
        }
        if (cacheLoaded) {
            typefaceLru.put(fontKey, loaded)
        }
        return loaded
    }

    private fun loadFontFileSafe(context: Context, file: File): Typeface? {
        return try {
            val ext = file.extension.lowercase()
            when (ext) {
                "woff" -> {
                    val decoded = decodeWoffToCachedTtf(context, file) ?: return null
                    Typeface.createFromFile(decoded)
                }
                "ttc", "otc" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Typeface.Builder(file).setTtcIndex(0).build()
                    } else {
                        Typeface.createFromFile(file)
                    }
                }
                "woff2" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Typeface.Builder(file).build()
                    } else {
                        Typeface.createFromFile(file)
                    }
                }
                else -> Typeface.createFromFile(file)
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Pure-Kotlin WOFF 1.0 -> SFNT (.ttf/.otf) converter using standard Inflater.
     * Caches decoded SFNT in cacheDir/decoded_fonts/<hash>.ttf so Canvas, Preview, and Export render natively.
     */
    private fun decodeWoffToCachedTtf(context: Context, woffFile: File): File? {
        return try {
            val outDir = File(context.cacheDir, "decoded_fonts").apply { mkdirs() }
            val hash = "${woffFile.absolutePath.hashCode()}_${woffFile.length()}_${woffFile.lastModified()}"
            val outFile = File(outDir, "$hash.ttf")
            if (outFile.exists() && outFile.length() > 64) return outFile

            val bytes = woffFile.readBytes()
            if (bytes.size < 44) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val sig = buf.int
            if (sig != 0x774F4646) return null // 'wOFF'
            val flavor = buf.int
            buf.int // total length
            val numTables = buf.short.toInt() and 0xFFFF
            buf.short // reserved
            val totalSfntSize = buf.int
            if (numTables <= 0 || numTables > 256 || totalSfntSize <= 0 || bytes.size < 44 + numTables * 20) {
                return null
            }

            // Skip remaining 24 bytes of 44-byte WOFF header
            buf.position(44)

            data class WoffTable(
                val tag: Int,
                val offset: Int,
                val compLength: Int,
                val origLength: Int,
                val origChecksum: Int
            )

            val tables = ArrayList<WoffTable>(numTables)
            for (i in 0 until numTables) {
                tables.add(
                    WoffTable(
                        tag = buf.int,
                        offset = buf.int,
                        compLength = buf.int,
                        origLength = buf.int,
                        origChecksum = buf.int
                    )
                )
            }

            // Compute SFNT searchRange, entrySelector, rangeShift
            var maxPow2 = 1
            var entrySelector = 0
            while (maxPow2 * 2 <= numTables) {
                maxPow2 *= 2
                entrySelector++
            }
            val searchRange = maxPow2 * 16
            val rangeShift = numTables * 16 - searchRange

            val sfntHeaderSize = 12 + numTables * 16
            var currentOffset = sfntHeaderSize
            val tablePayloads = ArrayList<ByteArray>(numTables)
            val tableOffsets = IntArray(numTables)

            for (i in 0 until numTables) {
                val t = tables[i]
                if (t.offset < 0 || t.compLength < 0 || t.offset + t.compLength > bytes.size) return null
                val rawData = if (t.compLength < t.origLength) {
                    val inflater = Inflater()
                    try {
                        inflater.setInput(bytes, t.offset, t.compLength)
                        val out = ByteArray(t.origLength)
                        val inflated = inflater.inflate(out)
                        if (inflated != t.origLength) return null
                        out
                    } finally {
                        inflater.end()
                    }
                } else {
                    bytes.copyOfRange(t.offset, t.offset + t.origLength)
                }
                tableOffsets[i] = currentOffset
                tablePayloads.add(rawData)
                currentOffset += ((rawData.size + 3) and 3.inv())
            }

            val baos = ByteArrayOutputStream(currentOffset)
            val dos = DataOutputStream(baos)
            dos.writeInt(flavor)
            dos.writeShort(numTables)
            dos.writeShort(searchRange)
            dos.writeShort(entrySelector)
            dos.writeShort(rangeShift)

            for (i in 0 until numTables) {
                val t = tables[i]
                dos.writeInt(t.tag)
                dos.writeInt(t.origChecksum)
                dos.writeInt(tableOffsets[i])
                dos.writeInt(t.origLength)
            }
            for (payload in tablePayloads) {
                dos.write(payload)
                val pad = (4 - (payload.size % 4)) % 4
                repeat(pad) { dos.writeByte(0) }
            }
            dos.flush()
            outFile.writeBytes(baos.toByteArray())
            outFile
        } catch (_: Throwable) {
            null
        }
    }

    data class InstalledFontShortlist(
        val malayalamUnicode: List<String>,
        val english: List<String>,
        val arabic: List<String>,
        val hindi: List<String>
    )

    fun buildAiInstalledFontShortlist(context: Context, installedFonts: List<FontEntry>): InstalledFontShortlist {
        val pool = if (installedFonts.isNotEmpty()) installedFonts else (loadCachedCustomFontsIndex(context) + listBundledFonts(context))
        val mal = pool.filter { entry ->
            (entry.languageCategory.equals("Malayalam", true) || entry.folderGroup.contains("Malayalam", true) ||
                entry.displayName.contains("Malayalam", true)) &&
                !FontClassifier.isLegacyAsciiFontName(entry.displayName) &&
                !FontClassifier.isLegacyAsciiFontName(entry.key) &&
                FontClassifier.hasTrueUnicodeScriptGlyphs(context, entry.key, "Malayalam")
        }.sortedByDescending {
            it.styleCategory.contains("Bold", true) || it.displayName.contains("Bold", true) || it.styleCategory.contains("Calligraphy", true)
        }.map { it.displayName }.distinct().take(18)

        val eng = pool.filter { entry ->
            entry.languageCategory.equals("English", true) ||
                entry.folderGroup in listOf("Display", "Modern", "Signature", "Basic")
        }.sortedByDescending {
            it.styleCategory.contains("Bold", true) || it.styleCategory.contains("Sans", true) || it.styleCategory.contains("Script", true)
        }.map { it.displayName }.distinct().take(18)

        val arb = pool.filter { entry ->
            (entry.languageCategory.equals("Arabic", true) || entry.languageCategory.equals("Urdu", true) ||
                entry.folderGroup.contains("Arabic", true)) &&
                FontClassifier.hasTrueUnicodeScriptGlyphs(context, entry.key, "Arabic")
        }.sortedByDescending {
            it.styleCategory.contains("Calligraphy", true) || it.styleCategory.contains("Bold", true)
        }.map { it.displayName }.distinct().take(14)

        val hin = pool.filter { entry ->
            entry.languageCategory.equals("Hindi", true) &&
                !FontClassifier.isLegacyAsciiFontName(entry.displayName) &&
                FontClassifier.hasTrueUnicodeScriptGlyphs(context, entry.key, "Hindi")
        }.map { it.displayName }.distinct().take(12)

        return InstalledFontShortlist(
            malayalamUnicode = mal,
            english = eng,
            arabic = arb,
            hindi = hin
        )
    }

    /**
     * Smart script + style + weight font matcher for AI poster decomposition & layout generation.
     * Strictly enforces Unicode script safety (never assigns legacy ASCII FSL/FML/ML-TT fonts to Unicode Malayalam/Hindi)
     * and avoids random decorative/grunge display fonts unless explicitly requested.
     */
    fun matchSmartPosterFont(
        context: Context,
        installedFonts: List<FontEntry>,
        text: String,
        fontHint: String? = null,
        isBold: Boolean = false,
        isItalic: Boolean = false,
        weightHint: Int = if (isBold) 700 else 400,
        pinnedFontKey: String? = null
    ): String {
        val poolAll = if (installedFonts.isNotEmpty()) installedFonts else (loadCachedCustomFontsIndex(context) + listBundledFonts(context))
        val hasMalayalam = text.any { it in '\u0D00'..'\u0D7F' }
        val hasArabic = text.any { it in '\u0600'..'\u06FF' || it in '\uFE70'..'\uFEFF' }
        val hasHindi = text.any { it in '\u0900'..'\u097F' }
        val targetScript = when {
            hasMalayalam -> "Malayalam"
            hasArabic -> "Arabic"
            hasHindi -> "Hindi"
            else -> "English"
        }

        fun isFontSafeForScript(entry: FontEntry): Boolean {
            if (FontClassifier.isLegacyAsciiFontName(entry.displayName) || FontClassifier.isLegacyAsciiFontName(entry.key)) {
                return false
            }
            if (targetScript == "English") {
                if (entry.key.startsWith("system:")) return true
                if (entry.languageCategory in setOf("Malayalam", "Arabic", "Urdu", "Hindi")) return false
                if (entry.folderGroup in setOf("Malayalam", "Arabic")) return false
                return true
            }
            return FontClassifier.hasTrueUnicodeScriptGlyphs(context, entry.key, targetScript)
        }

        if (!pinnedFontKey.isNullOrBlank()) {
            val pinned = poolAll.firstOrNull { it.key == pinnedFontKey }
            if (pinned != null && isFontSafeForScript(pinned)) return pinned.key
            if (targetScript == "English" && pinnedFontKey.startsWith("system:")) return pinnedFontKey
        }

        val safePool = poolAll.filter { isFontSafeForScript(it) }
        val lowHint = fontHint.orEmpty().lowercase(java.util.Locale.US)
        val cleanHint = fontHint?.trim().orEmpty()
        val normHint = lowHint.replace(Regex("[^a-z0-9]"), "")

        // Exact / named font match if hint names a real font (not generic style token)
        val genericHints = setOf(
            "", "sans", "sansserif", "sansbold", "serif", "display", "condensed",
            "script", "handwritten", "malayalam", "arabic", "urdu", "hindi", "english",
            "thin", "light", "regular", "medium", "semibold", "bold", "black", "heavy"
        )
        if (cleanHint.isNotBlank() && normHint !in genericHints) {
            safePool.firstOrNull { it.displayName.equals(cleanHint, ignoreCase = true) }?.let { return it.key }
            safePool.firstOrNull {
                val n = it.displayName.lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9]"), "")
                n.isNotEmpty() && (n == normHint || n.contains(normHint) || normHint.contains(n))
            }?.let { return it.key }
        }

        val wantsSerif = "serif" in lowHint && "sans" !in lowHint
        val wantsScript = "script" in lowHint || "signature" in lowHint || "hand" in lowHint || "calligraph" in lowHint
        val wantsCondensed = "condens" in lowHint || "narrow" in lowHint || "compress" in lowHint
        val wantsMono = "mono" in lowHint
        val wantsDisplay = "display" in lowHint || "poster" in lowHint
        val targetWeight = when {
            "black" in lowHint || "heavy" in lowHint || weightHint >= 850 -> 900
            "extrabold" in lowHint || weightHint >= 800 -> 800
            "bold" in lowHint || isBold || weightHint >= 650 -> 700
            "semibold" in lowHint || weightHint >= 580 -> 600
            "medium" in lowHint || weightHint >= 480 -> 500
            "light" in lowHint || weightHint in 250..350 -> 300
            "thin" in lowHint || weightHint in 100..249 -> 200
            else -> 400
        }

        fun inferWeight(f: FontEntry): Int {
            val s = "${f.displayName} ${f.styleCategory}".lowercase(java.util.Locale.US)
            return when {
                "black" in s || "heavy" in s || "ultra" in s -> 900
                "extrabold" in s -> 800
                "bold" in s -> 700
                "semibold" in s || "demibold" in s -> 600
                "medium" in s -> 500
                "thin" in s || "hairline" in s -> 200
                "light" in s -> 300
                else -> 400
            }
        }

        val decorativeBad = setOf("fancy", "grunge", "distress", "outline", "shadow", "3d", "comic", "cartoon", "horror", "pixel", "glitch", "dingbat", "icon", "stencil", "bubble")
        val cleanSansFavorites = setOf("poppins", "montserrat", "inter", "roboto", "lato", "opensans", "dmsans", "plusjakarta", "outfit", "urbanist", "barlow", "rubik", "cleansans", "sansbold")

        val best = safePool.maxByOrNull { f ->
            val dn = "${f.displayName} ${f.styleCategory} ${f.folderGroup}".lowercase(java.util.Locale.US)
            val normName = f.displayName.lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9]"), "")
            var score = 0

            val fw = inferWeight(f)
            score -= kotlin.math.abs(fw - targetWeight) / 45

            if (isItalic && ("italic" in dn || "oblique" in dn)) score += 8
            if (!isItalic && ("italic" in dn || "oblique" in dn)) score -= 6

            when {
                wantsScript -> {
                    if ("script" in dn || "signature" in dn || "handwritten" in dn || "calligraph" in dn) score += 28
                    else score -= 12
                }
                wantsSerif -> {
                    if ("serif" in dn && "sans" !in dn) score += 28
                    else score -= 14
                }
                wantsCondensed -> {
                    if ("condens" in dn || "narrow" in dn || "oswald" in dn || "bebas" in dn) score += 28
                    else score -= 10
                }
                wantsMono -> {
                    if ("mono" in dn) score += 28 else score -= 10
                }
                wantsDisplay -> {
                    if ("display" in dn || "bold" in dn || "poster" in dn || "montserrat" in dn || "oswald" in dn) score += 18
                    if (decorativeBad.any { it in dn }) score -= 24
                }
                else -> {
                    if ("sans" in dn || cleanSansFavorites.any { it in normName }) score += 22
                    if (cleanSansFavorites.any { it in normName }) score += 10
                    if (decorativeBad.any { it in dn }) score -= 45
                    if ("fancy" in f.folderGroup.lowercase(java.util.Locale.US)) score -= 35
                    if ("signature" in f.folderGroup.lowercase(java.util.Locale.US)) score -= 25
                }
            }
            if (f.key.startsWith("system:")) score += 4
            score
        }

        if (best != null) return best.key
        return when {
            targetScript != "English" -> if (targetWeight >= 600) "system:sans-bold" else "system:sans"
            wantsSerif -> "system:serif"
            wantsCondensed -> "system:condensed"
            wantsMono -> "system:mono"
            targetWeight >= 600 -> "system:sans-bold"
            else -> "system:sans"
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (_: Throwable) {
            null
        }
    }
}

// TOP_LEVEL_SHOULD_SKIP_DIR
private fun shouldSkipDir(dir: java.io.File): Boolean {
    val n = dir.name.lowercase()
    return n.startsWith(".") || n == "android" || n == "cache" || n == "thumbnails" || n == "obb"
}

private fun shouldSkipDir(name: String): Boolean {
    val n = name.lowercase()
    return n.startsWith(".") || n == "android" || n == "cache" || n == "thumbnails" || n == "obb"
}
