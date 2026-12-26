package org.lumalab.app.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * High-precision OpenType / TrueType font classifier:
 * 1. Exact Unicode `cmap` glyph-count script detection (Malayalam, Urdu, Arabic, Hindi, English, Other)
 * 2. Word-boundary / CamelCase tokenized font-name & `name`-table metadata matching (zero false substring hits)
 * 3. `OS/2` PANOSE, weightClass & sFamilyClass structural fallback (folder names used only as last-resort language hint)
 */
object FontClassifier {

    data class FontClassification(
        val language: String,
        val style: String,
        val familyName: String? = null
    )

    private data class SfntMeta(
        val malayalamCount: Int = 0,
        val arabicCount: Int = 0,
        val urduUniqueCount: Int = 0,
        val urduStrictRetroflexCount: Int = 0,
        val hindiCount: Int = 0,
        val latinCount: Int = 0,
        val weightClass: Int = 400,
        val panoseFamilyType: Int = 0,
        val panoseSerifStyle: Int = 0,
        val familyClassMajor: Int = 0,
        val nameHints: String = "",
        val realFamilyName: String? = null
    )

    private val TOKEN_SPLIT_RE = Regex("""(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])|[^a-zA-Z0-9\u0600-\u06FF\u0D00-\u0D7F]+""")

    private val URDU_STRICT_MARKERS = intArrayOf(
        0x0679, // ٹ Tteh
        0x067E, // پ Peh
        0x0686, // چ Tcheh
        0x0688, // ڈ Ddal
        0x0691, // ڑ Rreh
        0x06BA, // ں Noon Ghunna
        0x06BE, // ھ Heh Doachashmee
        0x06C1, // ہ Heh Goal
        0x06D2  // ے Yeh Barree
    )

    private val URDU_RETROFLEX_MARKERS = intArrayOf(
        0x0679, // ٹ
        0x0688, // ڈ
        0x0691, // ڑ
        0x06BA, // ں
        0x06D2  // ے
    )

    private val MALAYALAM_TOKENS = setOf(
        "malayalam", "mal", "fsl", "fml", "mltt", "ml", "fm", "mvm", "fkl", "ksc", "amc", "akb",
        "nupuram", "karthika", "manjari", "gayathri", "rachana", "chilanka", "dyuthi", "anekmalayalam",
        "meera", "anjali", "anjalioldlipi", "suruma", "keraleeyam", "uroob", "raghumalayalam",
        "karumbi", "kalyani", "panchari", "revathi", "revathy", "ambili", "aswathi", "thoolika",
        "scribe", "majid", "kerala", "മലയാളം"
    )

    private val URDU_TOKENS = setOf(
        "urdu", "nastaliq", "nastaleeq", "noori", "jameel", "faiz", "mehr", "alvi",
        "nafees", "bombay", "lahori", "اردو", "نستعليق"
    )

    private val ARABIC_TOKENS = setOf(
        "arabic", "adobearabic", "29lt", "azer", "arab", "ar", "thuluth", "diwani", "kufi", "kufic",
        "naskh", "ruqah", "ruqaa", "riqaa", "khat", "maghribi", "andalus", "amiri", "cairo", "tajawal",
        "almarai", "changa", "scheherazade", "harmattan", "lateef", "reem", "aref",
        "خط", "عربي", "العربي", "الثلث", "ديواني", "النسخ", "الرقعة", "كوفي"
    )

    private val HINDI_TOKENS = setOf(
        "hindi", "devanagari", "krutidev", "kruti", "mangal", "devlys", "chanakya",
        "aparajita", "kokila", "utsaah", "khand", "teko", "mukta", "rozha", "karma"
    )

    private val ENGLISH_TOKENS = setOf(
        "english", "eng", "latin", "roboto", "poppins", "montserrat", "inter",
        "helvetica", "arial", "futura", "avenir", "lato", "gilroy", "nunito",
        "manrope", "playfair", "garamond", "baskerville", "merriweather", "lora"
    )

    private val LIGHT_WEIGHT_TOKENS = setOf("thin", "hairline", "ultralight", "extralight", "light", "book")

    private val CALLIGRAPHY_TOKENS = setOf(
        "calligraphy", "calligraphic", "caligraphy", "khat", "thuluth", "diwani",
        "nastaliq", "nastaleeq", "naskh", "kufi", "kufic", "ruqah", "ruqaa", "qalam",
        "swash", "chancery", "blackletter", "fraktur", "uncial", "copperplate", "spencerian",
        "الثلث", "ديواني", "النسخ", "الرقعة", "كوفي", "فارسي", "نستعليق"
    )

    private val GRUNGE_TOKENS = setOf(
        "texture", "textured", "grunge", "rough", "distressed", "distress", "eroded",
        "cracked", "crack", "rust", "rusty", "splatter", "dust", "dusty", "scratch",
        "scratched", "vintage", "stamped", "stamp", "weathered", "worn", "brushrough"
    )

    private val DECORATIVE_TOKENS = setOf(
        "outline", "outlined", "shadow", "shadowed", "3d", "retro", "decorative", "decor",
        "ornament", "ornamental", "icon", "icons", "symbol", "symbols", "dingbat", "dingbats",
        "wingding", "wingdings", "emoji", "stencil", "inline", "neon", "glitch", "pixel",
        "pixelated", "comic", "cartoon", "fancy", "bubble", "bubbly", "graffiti", "chrome",
        "metallic", "ribbon", "floral", "woodcut"
    )

    private val SCRIPT_TOKENS = setOf(
        "script", "brush", "hand", "handwritten", "handwriting", "cursive", "signature",
        "chalk", "marker", "pencil", "doodle", "lettering", "autograph", "freestyle", "pen"
    )

    private val TYPOGRAPHY_TOKENS = setOf(
        "typography", "typo", "poster", "editorial", "modern", "geometric", "futuristic",
        "minimal", "minimalist", "grotesk", "grotesque", "condensed", "compressed",
        "extended", "expanded", "headline", "titling", "magazine", "cinema", "cinematic",
        "تايبوغرافي", "طيبوغرافي"
    )

    private val BOLD_DISPLAY_TOKENS = setOf(
        "display", "bold", "extrabold", "ultrabold", "semibold", "demibold", "black",
        "heavy", "fat", "fatface", "chunky", "chunk", "thick", "impact", "blackout",
        "posterbold", "extrabolditalic", "ultra", "jumbo", "mega"
    )

    private val SANS_TOKENS = setOf(
        "sans", "sansserif", "arial", "roboto", "inter", "poppins", "montserrat",
        "helvetica", "futura", "avenir", "proxima", "lato", "gothic", "gilroy",
        "nunito", "manrope", "opensans", "worksans", "dmsans", "plusjakarta", "outfit",
        "satoshi", "urbanist", "raleway", "quicksand", "rubik", "barlow", "mulish", "ubuntu", "figtree"
    )

    private val SERIF_TOKENS = setOf(
        "serif", "slab", "slabserif", "garamond", "bodoni", "didot", "times", "georgia",
        "baskerville", "caslon", "palatino", "playfair", "merriweather", "lora", "cinzel",
        "libre", "crimson", "cormorant", "ebgaramond", "spectral", "ptserif", "notoserif"
    )

    fun classifyFile(file: File): FontClassification {
        val meta = runCatching { parseSfntFromFile(file) }.getOrNull()
        return classifyWithMeta(
            filePath = file.absolutePath,
            fileName = file.nameWithoutExtension,
            meta = meta
        )
    }

    fun classifyBytes(bytes: ByteArray, virtualPath: String, fileName: String): FontClassification {
        val meta = runCatching { parseSfntFromBytes(bytes) }.getOrNull()
        return classifyWithMeta(
            filePath = virtualPath,
            fileName = fileName,
            meta = meta
        )
    }

    fun classifyPathOnly(filePath: String, fileName: String): FontClassification =
        classifyWithMeta(filePath = filePath, fileName = fileName, meta = null)

    private fun tokenize(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        val out = HashSet<String>(16)
        TOKEN_SPLIT_RE.split(raw).forEach { part ->
            val t = part.trim().lowercase()
            if (t.isNotEmpty()) out.add(t)
        }
        return out
    }

    private fun classifyWithMeta(filePath: String, fileName: String, meta: SfntMeta?): FontClassification {
        val parentFolderName = File(filePath).parentFile?.name.orEmpty()
        val nameTokens = tokenize("$fileName ${meta?.nameHints.orEmpty()}")
        val folderTokens = tokenize(parentFolderName)
        val fileNameLower = fileName.lowercase()

        val language = detectLanguage(nameTokens, folderTokens, fileNameLower, meta)
        val style = detectStyle(nameTokens, folderTokens, meta)

        return FontClassification(
            language = language,
            style = style,
            familyName = meta?.realFamilyName ?: meta?.nameHints?.takeIf { it.isNotBlank() }
        )
    }

    private fun detectLanguage(
        nameTokens: Set<String>,
        folderTokens: Set<String>,
        fileNameLower: String,
        meta: SfntMeta?
    ): String {
        val isLegacyFml = fileNameLower.startsWith("fsl") ||
            fileNameLower.startsWith("fml") ||
            fileNameLower.startsWith("fm-") ||
            fileNameLower.startsWith("fm_") ||
            fileNameLower.startsWith("ml-") ||
            fileNameLower.startsWith("ml_") ||
            fileNameLower.startsWith("mltt") ||
            fileNameLower.startsWith("mvm") ||
            fileNameLower.startsWith("fkl") ||
            fileNameLower.startsWith("akb") ||
            fileNameLower.startsWith("shree-mal")

        val nameMal = isLegacyFml || nameTokens.any { it in MALAYALAM_TOKENS }
        val nameUr = nameTokens.any { it in URDU_TOKENS }
        val nameAr = nameTokens.any { it in ARABIC_TOKENS }
        val nameHi = nameTokens.any { it in HINDI_TOKENS }

        val folderMal = folderTokens.any { it in MALAYALAM_TOKENS }
        val folderUr = folderTokens.any { it in URDU_TOKENS }
        val folderAr = folderTokens.any { it in ARABIC_TOKENS }
        val folderHi = folderTokens.any { it in HINDI_TOKENS }

        // Signal 1: True Unicode cmap glyph counts (highest accuracy)
        if (meta != null) {
            when {
                meta.malayalamCount >= 6 -> return "Malayalam"
                meta.hindiCount >= 8 -> return "Hindi"
                meta.arabicCount >= 12 -> {
                    val strictUrdu = nameUr || folderUr ||
                        (!nameAr && !folderAr && meta.urduStrictRetroflexCount >= 3 && meta.urduUniqueCount >= 5)
                    return if (strictUrdu) "Urdu" else "Arabic"
                }
                // Legacy ASCII-mapped non-Unicode fonts (FSL / FML / FM- / ML-TT / KrutiDev)
                nameMal || folderMal -> return "Malayalam"
                nameUr -> return "Urdu"
                nameAr -> return "Arabic"
                nameHi -> return "Hindi"
                folderUr && meta.latinCount > 0 -> return "Urdu"
                folderAr && meta.latinCount > 0 -> return "Arabic"
                folderHi && meta.latinCount > 0 -> return "Hindi"
                meta.latinCount >= 20 -> return "English"
            }
        }

        // Signal 2: Tokenized name/folder fallback
        return when {
            nameMal || folderMal -> "Malayalam"
            nameUr || folderUr -> "Urdu"
            nameAr || folderAr -> "Arabic"
            nameHi || folderHi -> "Hindi"
            nameTokens.any { it in ENGLISH_TOKENS || it in SANS_TOKENS || it in SERIF_TOKENS } -> "English"
            else -> "Other"
        }
    }

    private fun detectStyle(
        nameTokens: Set<String>,
        folderTokens: Set<String>,
        meta: SfntMeta?
    ): String {
        val isExplicitLight = nameTokens.any { it in LIGHT_WEIGHT_TOKENS }
        val hasSans = nameTokens.any { it in SANS_TOKENS }
        val hasSerif = !hasSans && nameTokens.any { it in SERIF_TOKENS }

        // 1. Check strict font-name & SFNT metadata tokens first (ignores misleading download folder names!)
        when {
            nameTokens.any { it in CALLIGRAPHY_TOKENS } -> return "Calligraphy"
            nameTokens.any { it in GRUNGE_TOKENS } -> return "Texture / Grunge"
            nameTokens.any { it in DECORATIVE_TOKENS } -> return "Image / Decorative / Outline"
            nameTokens.any { it in SCRIPT_TOKENS } -> return "Handwritten / Script"
            nameTokens.any { it in TYPOGRAPHY_TOKENS } -> return "Typography"
            !isExplicitLight && nameTokens.any { it in BOLD_DISPLAY_TOKENS } -> return "Bold / Display"
            hasSans -> return "Sans-Serif"
            hasSerif -> return "Serif"
        }

        // 2. Structural OpenType OS/2 PANOSE, sFamilyClass & weightClass classification
        if (meta != null) {
            when {
                meta.panoseFamilyType == 3 || meta.familyClassMajor == 10 -> return "Handwritten / Script"
                meta.panoseFamilyType == 4 || meta.panoseFamilyType == 5 || meta.familyClassMajor == 12 ->
                    return "Image / Decorative / Outline"
                !isExplicitLight && meta.weightClass >= 700 -> return "Bold / Display"
                meta.panoseFamilyType == 2 && meta.panoseSerifStyle in 11..15 -> return "Sans-Serif"
                meta.panoseFamilyType == 2 && meta.panoseSerifStyle in 2..10 -> return "Serif"
                meta.familyClassMajor == 8 -> return "Sans-Serif"
                meta.familyClassMajor in 1..7 -> return "Serif"
            }
        }

        // 3. Immediate parent folder fallback (only when font itself gave no style clue)
        return when {
            folderTokens.any { it in CALLIGRAPHY_TOKENS } -> "Calligraphy"
            folderTokens.any { it in GRUNGE_TOKENS } -> "Texture / Grunge"
            folderTokens.any { it in SCRIPT_TOKENS } -> "Handwritten / Script"
            folderTokens.any { it in TYPOGRAPHY_TOKENS } -> "Typography"
            folderTokens.any { it in SANS_TOKENS } -> "Sans-Serif"
            folderTokens.any { it in SERIF_TOKENS } -> "Serif"
            else -> "Classic / Regular"
        }
    }

    private fun parseSfntFromFile(file: File): SfntMeta? {
        if (!file.exists() || !file.isFile || file.length() < 16L) return null
        RandomAccessFile(file, "r").use { raf ->
            val fileLen = raf.length().coerceAtMost(24L * 1024L * 1024L)
            if (fileLen < 16L) return null
            val head = ByteArray(12)
            raf.readFully(head)
            var baseOffset = 0L
            val magic = String(head, 0, 4, Charsets.ISO_8859_1)
            if (magic == "ttcf") {
                if (fileLen < 16L) return null
                raf.seek(12L)
                baseOffset = (raf.readInt().toLong() and 0xFFFFFFFFL)
                if (baseOffset < 0 || baseOffset + 12 > fileLen) return null
                raf.seek(baseOffset)
                raf.readFully(head)
            }
            val bbHead = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN)
            val sfntVersion = bbHead.int
            val validSig = sfntVersion == 0x00010000 ||
                sfntVersion == 0x4F54544F ||
                sfntVersion == 0x74727565 ||
                sfntVersion == 0x74797031
            if (!validSig) return null

            val numTables = (bbHead.short.toInt() and 0xFFFF).coerceIn(0, 128)
            if (baseOffset + 12L + numTables * 16L > fileLen) return null
            val dirBytes = ByteArray(numTables * 16)
            raf.readFully(dirBytes)
            val dirBb = ByteBuffer.wrap(dirBytes).order(ByteOrder.BIG_ENDIAN)

            var cmapOff = -1L; var cmapLen = 0
            var os2Off = -1L; var os2Len = 0
            var nameOff = -1L; var nameLen = 0

            for (i in 0 until numTables) {
                val tag = dirBb.int
                dirBb.int
                val off = dirBb.int.toLong() and 0xFFFFFFFFL
                val len = dirBb.int
                when (tag) {
                    0x636D6170 -> { cmapOff = off; cmapLen = len }
                    0x4F532F32 -> { os2Off = off; os2Len = len }
                    0x6E616D65 -> { nameOff = off; nameLen = len }
                }
            }

            fun readTable(off: Long, len: Int, maxCap: Int): ByteArray? {
                if (off < 0 || len <= 0 || off + len > fileLen) return null
                val capped = len.coerceAtMost(maxCap)
                val buf = ByteArray(capped)
                raf.seek(off)
                raf.readFully(buf)
                return buf
            }

            val cmapBytes = readTable(cmapOff, cmapLen, 1024 * 1024)
            val os2Bytes = readTable(os2Off, os2Len, 256)
            val nameBytes = readTable(nameOff, nameLen, 64 * 1024)
            return buildSfntMeta(cmapBytes, os2Bytes, nameBytes)
        }
    }

    private fun parseSfntFromBytes(bytes: ByteArray): SfntMeta? {
        if (bytes.size < 16) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        var baseOffset = 0
        if (bytes[0] == 't'.code.toByte() && bytes[1] == 't'.code.toByte() &&
            bytes[2] == 'c'.code.toByte() && bytes[3] == 'f'.code.toByte()
        ) {
            baseOffset = bb.getInt(12)
            if (baseOffset < 0 || baseOffset + 12 > bytes.size) return null
        }
        bb.position(baseOffset)
        val sfntVersion = bb.int
        val validSig = sfntVersion == 0x00010000 ||
            sfntVersion == 0x4F54544F ||
            sfntVersion == 0x74727565 ||
            sfntVersion == 0x74797031
        if (!validSig) return null

        val numTables = (bb.short.toInt() and 0xFFFF).coerceIn(0, 128)
        if (baseOffset + 12 + numTables * 16 > bytes.size) return null
        bb.position(baseOffset + 12)

        var cmapBytes: ByteArray? = null
        var os2Bytes: ByteArray? = null
        var nameBytes: ByteArray? = null
        for (i in 0 until numTables) {
            val tag = bb.int
            bb.int
            val off = bb.int
            val len = bb.int
            if (off >= 0 && len > 0 && off + len <= bytes.size) {
                when (tag) {
                    0x636D6170 -> cmapBytes = bytes.copyOfRange(off, off + len.coerceAtMost(1024 * 1024))
                    0x4F532F32 -> os2Bytes = bytes.copyOfRange(off, off + len.coerceAtMost(256))
                    0x6E616D65 -> nameBytes = bytes.copyOfRange(off, off + len.coerceAtMost(64 * 1024))
                }
            }
        }
        return buildSfntMeta(cmapBytes, os2Bytes, nameBytes)
    }

    private fun buildSfntMeta(cmapBytes: ByteArray?, os2Bytes: ByteArray?, nameBytes: ByteArray?): SfntMeta {
        var malCount = 0
        var arCount = 0
        var hiCount = 0
        var latCount = 0
        var urduMask = 0
        var retroMask = 0

        fun accumulateRange(startC: Int, endC: Int) {
            malCount += overlapCount(startC, endC, 0x0D05, 0x0D7F)
            arCount += overlapCount(startC, endC, 0x0621, 0x064A) + overlapCount(startC, endC, 0xFB50, 0xFEFF)
            hiCount += overlapCount(startC, endC, 0x0904, 0x097F)
            latCount += overlapCount(startC, endC, 0x0041, 0x005A) + overlapCount(startC, endC, 0x0061, 0x007A)
            for (idx in URDU_STRICT_MARKERS.indices) {
                val cp = URDU_STRICT_MARKERS[idx]
                if (cp in startC..endC) urduMask = urduMask or (1 shl idx)
            }
            for (idx in URDU_RETROFLEX_MARKERS.indices) {
                val cp = URDU_RETROFLEX_MARKERS[idx]
                if (cp in startC..endC) retroMask = retroMask or (1 shl idx)
            }
        }

        if (cmapBytes != null && cmapBytes.size >= 4) {
            val cbb = ByteBuffer.wrap(cmapBytes).order(ByteOrder.BIG_ENDIAN)
            cbb.short
            val numSub = (cbb.short.toInt() and 0xFFFF).coerceIn(0, 64)
            var bestOff = -1
            var bestPrio = -1
            for (i in 0 until numSub) {
                if (4 + (i + 1) * 8 > cmapBytes.size) break
                val pid = cbb.short.toInt() and 0xFFFF
                val eid = cbb.short.toInt() and 0xFFFF
                val subOff = cbb.int
                if (subOff < 0 || subOff + 4 > cmapBytes.size) continue
                val prio = when {
                    pid == 3 && eid == 10 -> 5
                    pid == 0 && eid == 4 -> 4
                    pid == 3 && eid == 1 -> 3
                    pid == 0 && eid == 3 -> 2
                    pid == 0 -> 1
                    else -> 0
                }
                if (prio > bestPrio) {
                    bestPrio = prio
                    bestOff = subOff
                }
            }
            if (bestOff >= 0 && bestOff + 4 <= cmapBytes.size) {
                val format = cbb.getShort(bestOff).toInt() and 0xFFFF
                if (format == 4 && bestOff + 14 <= cmapBytes.size) {
                    val segCountX2 = cbb.getShort(bestOff + 6).toInt() and 0xFFFF
                    val segCount = segCountX2 / 2
                    val endCodesStart = bestOff + 14
                    val startCodesStart = endCodesStart + segCountX2 + 2
                    if (startCodesStart + segCountX2 <= cmapBytes.size) {
                        for (s in 0 until segCount) {
                            val endC = cbb.getShort(endCodesStart + s * 2).toInt() and 0xFFFF
                            val startC = cbb.getShort(startCodesStart + s * 2).toInt() and 0xFFFF
                            if (startC > endC || startC == 0xFFFF) continue
                            accumulateRange(startC, endC)
                        }
                    }
                } else if (format == 12 && bestOff + 16 <= cmapBytes.size) {
                    val numGroups = cbb.getInt(bestOff + 12).coerceIn(0, 10000)
                    val groupsStart = bestOff + 16
                    for (g in 0 until numGroups) {
                        val pos = groupsStart + g * 12
                        if (pos + 12 > cmapBytes.size) break
                        val startC = cbb.getInt(pos)
                        val endC = cbb.getInt(pos + 4)
                        if (startC < 0 || startC > endC) continue
                        accumulateRange(startC, endC)
                    }
                }
            }
        }

        var weightClass = 400
        var famClassMajor = 0
        var panoseFam = 0
        var panoseSerif = 0
        if (os2Bytes != null && os2Bytes.size >= 42) {
            val obb = ByteBuffer.wrap(os2Bytes).order(ByteOrder.BIG_ENDIAN)
            weightClass = obb.getShort(4).toInt() and 0xFFFF
            famClassMajor = (obb.getShort(30).toInt() shr 8) and 0xFF
            panoseFam = os2Bytes[32].toInt() and 0xFF
            panoseSerif = os2Bytes[33].toInt() and 0xFF
        }

        val (nameHints, realFamily) = parseNameHintsAndFamily(nameBytes)
        return SfntMeta(
            malayalamCount = malCount,
            arabicCount = arCount,
            urduUniqueCount = Integer.bitCount(urduMask),
            urduStrictRetroflexCount = Integer.bitCount(retroMask),
            hindiCount = hiCount,
            latinCount = latCount,
            weightClass = weightClass,
            panoseFamilyType = panoseFam,
            panoseSerifStyle = panoseSerif,
            familyClassMajor = famClassMajor,
            nameHints = nameHints,
            realFamilyName = realFamily
        )
    }

    private fun isValidReadableFontName(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val s = raw.trim()
        if (s.length < 2 || s.length > 80) return false
        val lower = s.lowercase()
        if (lower == "untitled" || lower == "font" || lower == "new" || lower == "regular" || lower == "normal") return false
        return s.any { it.isLetter() }
    }

    private fun parseNameHintsAndFamily(nameBytes: ByteArray?): Pair<String, String?> {
        if (nameBytes == null || nameBytes.size < 6) return "" to null
        val nbb = ByteBuffer.wrap(nameBytes).order(ByteOrder.BIG_ENDIAN)
        nbb.short
        val count = (nbb.short.toInt() and 0xFFFF).coerceIn(0, 128)
        val stringOffset = nbb.short.toInt() and 0xFFFF
        val sb = StringBuilder()
        var id1: String? = null
        var id2: String? = null
        var id4: String? = null
        var id16: String? = null
        var id17: String? = null

        for (i in 0 until count) {
            val recPos = 6 + i * 12
            if (recPos + 12 > nameBytes.size) break
            val pid = nbb.getShort(recPos).toInt() and 0xFFFF
            val nameId = nbb.getShort(recPos + 6).toInt() and 0xFFFF
            val len = nbb.getShort(recPos + 8).toInt() and 0xFFFF
            val off = nbb.getShort(recPos + 10).toInt() and 0xFFFF
            if (nameId in intArrayOf(1, 2, 4, 6, 16, 17) && len in 2..160) {
                val absOff = stringOffset + off
                if (absOff >= 0 && absOff + len <= nameBytes.size) {
                    val str = if (pid == 3 || pid == 0) {
                        String(nameBytes, absOff, len, Charsets.UTF_16BE)
                    } else {
                        String(nameBytes, absOff, len, Charsets.ISO_8859_1)
                    }.replace("\u0000", "").trim()
                    if (str.isNotBlank()) {
                        if (sb.length < 140) {
                            if (sb.isNotEmpty()) sb.append(' ')
                            sb.append(str)
                        }
                        when (nameId) {
                            1 -> if (id1 == null || pid == 3) id1 = str
                            2 -> if (id2 == null || pid == 3) id2 = str
                            4 -> if (id4 == null || pid == 3) id4 = str
                            16 -> if (id16 == null || pid == 3) id16 = str
                            17 -> if (id17 == null || pid == 3) id17 = str
                        }
                    }
                }
            }
        }
        val famBase = id16?.takeIf { isValidReadableFontName(it) } ?: id1?.takeIf { isValidReadableFontName(it) }
        val subBase = id17 ?: id2
        val combinedFam = if (famBase != null) {
            if (!subBase.isNullOrBlank() &&
                !subBase.equals("Regular", ignoreCase = true) &&
                !subBase.equals("Normal", ignoreCase = true) &&
                !famBase.contains(subBase, ignoreCase = true)
            ) "$famBase $subBase" else famBase
        } else null
        val bestName = id4?.takeIf { isValidReadableFontName(it) } ?: combinedFam
        return sb.toString() to bestName
    }

    private val scriptSupportCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun isLegacyAsciiFontName(nameOrPath: String): Boolean {
        val low = nameOrPath.trim().lowercase()
        if (low.isEmpty()) return false
        val tokens = tokenize(low)
        val asciiTokens = setOf(
            "fsl", "fml", "mltt", "mvm", "fkl", "akb",
            "krutidev", "kruti", "devlys", "chanakya"
        )
        if (tokens.any { it in asciiTokens }) return true
        val base = low.substringAfterLast('/').substringAfterLast(':')
        return base.startsWith("fsl") ||
            base.startsWith("fml") ||
            base.startsWith("fm-") ||
            base.startsWith("fm_") ||
            base.startsWith("ml-") ||
            base.startsWith("ml_") ||
            base.startsWith("mltt") ||
            base.startsWith("mvm") ||
            base.startsWith("fkl") ||
            base.startsWith("akb") ||
            base.startsWith("shree-mal")
    }

    fun hasTrueUnicodeScriptGlyphs(
        context: android.content.Context,
        fontKey: String,
        script: String
    ): Boolean {
        if (fontKey.startsWith("system:")) {
            return script.equals("English", ignoreCase = true)
        }
        val cacheKey = "$fontKey|$script"
        scriptSupportCache[cacheKey]?.let { return it }

        if ((script.equals("Malayalam", true) || script.equals("Hindi", true)) && isLegacyAsciiFontName(fontKey)) {
            scriptSupportCache[cacheKey] = false
            return false
        }

        val meta = runCatching {
            when {
                fontKey.startsWith("file:") -> parseSfntFromFile(File(fontKey.removePrefix("file:")))
                fontKey.startsWith("asset:") -> context.assets.open(fontKey.removePrefix("asset:")).use { ins ->
                    parseSfntFromBytes(ins.readBytes())
                }
                else -> null
            }
        }.getOrNull()

        val ok = if (meta != null) {
            when {
                script.equals("Malayalam", true) -> meta.malayalamCount >= 6
                script.equals("Arabic", true) || script.equals("Urdu", true) -> meta.arabicCount >= 12
                script.equals("Hindi", true) -> meta.hindiCount >= 8
                else -> meta.latinCount >= 20
            }
        } else {
            false
        }
        scriptSupportCache[cacheKey] = ok
        return ok
    }

    private fun overlapCount(s1: Int, e1: Int, s2: Int, e2: Int): Int {
        val lo = maxOf(s1, s2)
        val hi = minOf(e1, e2)
        return if (hi >= lo) (hi - lo + 1) else 0
    }
}
