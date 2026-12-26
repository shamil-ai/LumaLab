package org.lumalab.app.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import org.lumalab.app.model.ExportCategory
import org.lumalab.app.model.ExportFormat
import java.io.File

/**
 * Dedicated LumaLab workspace at /storage/emulated/0/LumaLab/
 * plus STRICTLY READ-ONLY compatibility with /storage/emulated/0/pixellab/.
 */
object PixelLabStorage {

    // === Dedicated LumaLab Workspace (ALL saves, styles, autosaves, exports go here) ===
    val LUMALAB_ROOT_DIR: File
        get() = File(Environment.getExternalStorageDirectory(), "LumaLab")

    val LUMALAB_PRESETS_DIR: File
        get() = File(LUMALAB_ROOT_DIR, "presets")

    val LUMALAB_TEXT_STYLES_DIR: File
        get() = File(LUMALAB_ROOT_DIR, "textstyles")

    val LUMALAB_AUTOSAVE_DIR: File
        get() = File(LUMALAB_ROOT_DIR, "autosave")

    val LUMALAB_PLP_DIR: File
        get() = File(LUMALAB_ROOT_DIR, "plp")

    val LUMALAB_PLP_LEGACY_DIR: File
        get() = File(LUMALAB_ROOT_DIR, "PLP")

    val LUMALAB_EXPORTS_DIR: File
        get() = File(LUMALAB_ROOT_DIR, "exports")

    val LUMALAB_PSD_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "PSD")

    val LUMALAB_PSB_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "PSB")

    val LUMALAB_AI_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "AI")

    val LUMALAB_SVG_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "SVG")

    val LUMALAB_PDF_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "PDF")

    val LUMALAB_EPS_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "EPS")

    val LUMALAB_ZIP_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "ZIP")

    val LUMALAB_PPTX_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "PPTX")

    val LUMALAB_DOCX_DIR: File
        get() = File(LUMALAB_EXPORTS_DIR, "DOCX")

    val DOWNLOADS_LUMALAB_DIR: File
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "LumaLab")

    val LUMALAB_FONTS_DIR: File
        get() = File(LUMALAB_ROOT_DIR, "fonts")

    val LUMALAB_CACHE_DIR: File
        get() = File(LUMALAB_ROOT_DIR, ".cache")

    // === PixelLab Folder (STRICTLY READ-ONLY — never write, create, or modify!) ===
    val PIXELLAB_ROOT_DIR: File
        get() = File(Environment.getExternalStorageDirectory(), "pixellab")

    val PIXELLAB_PRESETS_DIR: File
        get() = File(PIXELLAB_ROOT_DIR, "presets")

    val PIXELLAB_TEXT_STYLES_DIR: File
        get() = File(PIXELLAB_ROOT_DIR, "textstyles")

    val PIXELLAB_FONTS_DIR: File
        get() = File(PIXELLAB_ROOT_DIR, "fonts")

    // Safe aliases pointing strictly to LumaLab write paths
    val ROOT_DIR: File get() = LUMALAB_ROOT_DIR
    val PRESETS_DIR: File get() = LUMALAB_PRESETS_DIR
    val TEXT_STYLES_DIR: File get() = LUMALAB_TEXT_STYLES_DIR
    val AUTOSAVE_DIR: File get() = LUMALAB_AUTOSAVE_DIR
    val FONTS_DIR: File get() = LUMALAB_FONTS_DIR
    val CACHE_DIR: File get() = LUMALAB_CACHE_DIR

    fun exportDirForFormat(format: ExportFormat): File = when (format) {
        ExportFormat.LLP -> DOWNLOADS_LUMALAB_DIR
        ExportFormat.LUMA -> DOWNLOADS_LUMALAB_DIR
        ExportFormat.PLP -> LUMALAB_PLP_DIR
        ExportFormat.PST -> LUMALAB_TEXT_STYLES_DIR
        ExportFormat.PNG -> File(LUMALAB_EXPORTS_DIR, "PNG")
        ExportFormat.JPEG -> File(LUMALAB_EXPORTS_DIR, "JPG")
        ExportFormat.WEBP -> File(LUMALAB_EXPORTS_DIR, "WEBP")
        ExportFormat.PSD -> LUMALAB_PSD_DIR
        ExportFormat.PSB -> LUMALAB_PSB_DIR
        ExportFormat.AI -> LUMALAB_AI_DIR
        ExportFormat.SVG -> LUMALAB_SVG_DIR
        ExportFormat.PDF, ExportFormat.CMYK_PDF -> LUMALAB_PDF_DIR
        ExportFormat.EPS -> LUMALAB_EPS_DIR
        ExportFormat.PPTX -> LUMALAB_PPTX_DIR
        ExportFormat.DOCX -> LUMALAB_DOCX_DIR
        ExportFormat.ZIP -> LUMALAB_ZIP_DIR
        else -> File(LUMALAB_EXPORTS_DIR, format.extension.uppercase())
    }

    fun isInsidePixelLab(file: File): Boolean {
        val plRoot = runCatching { PIXELLAB_ROOT_DIR.canonicalPath }.getOrElse { PIXELLAB_ROOT_DIR.absolutePath }
        val target = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        return target.equals(plRoot, ignoreCase = true) ||
            target.startsWith("$plRoot/", ignoreCase = true)
    }

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun buildManageStorageIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            }.getOrElse {
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            }
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }
    }

    fun ensureLumaLabDirs(context: Context): Boolean {
        if (!hasAllFilesAccess(context)) return false
        return runCatching {
            LUMALAB_ROOT_DIR.mkdirs()
            LUMALAB_PRESETS_DIR.mkdirs()
            LUMALAB_TEXT_STYLES_DIR.mkdirs()
            LUMALAB_AUTOSAVE_DIR.mkdirs()
            LUMALAB_PLP_DIR.mkdirs()
            LUMALAB_EXPORTS_DIR.mkdirs()
            LUMALAB_CACHE_DIR.mkdirs()
            true
        }.getOrDefault(false)
    }

    fun ensurePixelLabDirs(context: Context): Boolean = ensureLumaLabDirs(context)

    fun resolvePixelLabResourceFile(rawPath: String, presetRootDir: File? = null): File? {
        if (rawPath.isBlank()) return null
        if (presetRootDir != null) {
            val resName = rawPath.substringAfterLast('/')
            if (resName.isNotBlank()) {
                val localRes = File(File(presetRootDir, "res"), resName)
                if (localRes.exists() && localRes.isFile) return localRes
                val directUnderRoot = File(presetRootDir, resName)
                if (directUnderRoot.exists() && directUnderRoot.isFile) return directUnderRoot
            }
        }
        val direct = File(rawPath)
        if (direct.exists() && direct.isFile) return direct

        // Case-insensitive PixelLab / LumaLab folder remap + trailing-space preset fallback
        val normalized = rawPath
            .replace(Regex("/storage/emulated/0/pixellab/", RegexOption.IGNORE_CASE), "/storage/emulated/0/pixellab/")
        val normFile = File(normalized)
        if (normFile.exists() && normFile.isFile) return normFile

        val marker = "/presets/"
        val mIdx = normalized.indexOf(marker, ignoreCase = true)
        if (mIdx >= 0) {
            val rest = normalized.substring(mIdx + marker.length)
            val folderName = rest.substringBefore('/')
            val resName = rest.substringAfterLast('/')
            if (folderName.isNotBlank() && resName.isNotBlank()) {
                val baseDir = PIXELLAB_PRESETS_DIR
                if (baseDir.exists() && baseDir.isDirectory) {
                    val trimmed = folderName.trim()
                    val matchedDir = baseDir.listFiles()?.firstOrNull { d ->
                        d.isDirectory && (d.name.equals(folderName, true) || d.name.trim().equals(trimmed, true))
                    }
                    if (matchedDir != null) {
                        val candRes = File(File(matchedDir, "res"), resName)
                        if (candRes.exists() && candRes.isFile) return candRes
                        val candDirect = File(matchedDir, resName)
                        if (candDirect.exists() && candDirect.isFile) return candDirect
                    }
                }
            }
        }

        return null
    }

    fun detectResourceExtension(bytes: ByteArray): String {
        if (bytes.size >= 4) {
            if ((bytes[0] == 0.toByte() && bytes[1] == 1.toByte() && bytes[2] == 0.toByte() && bytes[3] == 0.toByte()) ||
                (bytes[0] == 't'.code.toByte() && bytes[1] == 'r'.code.toByte() && bytes[2] == 'u'.code.toByte() && bytes[3] == 'e'.code.toByte())
            ) {
                return "ttf"
            }
            if (bytes[0] == 'O'.code.toByte() && bytes[1] == 'T'.code.toByte() && bytes[2] == 'T'.code.toByte() && bytes[3] == 'O'.code.toByte()) {
                return "otf"
            }
            if (bytes[0] == 't'.code.toByte() && bytes[1] == 't'.code.toByte() && bytes[2] == 'c'.code.toByte() && bytes[3] == 'f'.code.toByte()) {
                return "ttc"
            }
            if (bytes[0] == 'w'.code.toByte() && bytes[1] == 'O'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()) {
                return "woff"
            }
            if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
                return "png"
            }
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
                return "jpg"
            }
            if (bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte()
            ) {
                return "webp"
            }
            if (bytes.size >= 12 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
                bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
            ) {
                val brand = String(bytes, 8, 4, Charsets.US_ASCII).lowercase()
                if (brand.startsWith("hei") || brand.startsWith("mif") || brand.startsWith("msf") || brand.startsWith("hevc")) {
                    return "heic"
                }
            }
        }
        return ""
    }

    fun isFontFileHeader(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 12) return false
        return runCatching {
            file.inputStream().use { ins ->
                val buf = ByteArray(12)
                val n = ins.read(buf)
                if (n < 4) return@use false
                val ext = detectResourceExtension(buf)
                ext == "ttf" || ext == "otf"
            }
        }.getOrDefault(false)
    }

    fun scanFile(context: Context, file: File, mimeType: String? = null) {
        runCatching {
            val mimes = mimeType?.let { arrayOf(it) }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), mimes, null)
        }
    }
}
