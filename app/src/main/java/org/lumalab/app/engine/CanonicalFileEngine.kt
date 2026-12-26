package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathIterator
import android.graphics.PathMeasure
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.graphics.PathParser
import kotlinx.coroutines.ensureActive
import org.lumalab.app.model.*
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Deflater
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// =========================================================================
// 1. SINGLE CANONICAL DOCUMENT COORDINATE MODEL
// =========================================================================

data class CanonicalLayerGeometry(
    val id: String,
    val name: String,
    val type: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val pivotX: Float,
    val pivotY: Float,
    val rotationDeg: Float,
    val scaleX: Float,
    val scaleY: Float,
    val skewX: Float,
    val opacity: Float,
    val fillOpacity: Float,
    val blendMode: LayerBlendMode,
    val visible: Boolean,
    val locked: Boolean,
    val zIndex: Int,
    val parentGroupId: String?,
    val clippingMask: Boolean
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

data class CanonicalDocument(
    val projectName: String,
    val docWidth: Float,
    val docHeight: Float,
    val dpi: Int,
    val colorMode: String,
    val layers: List<CanonicalLayerGeometry>
)

data class ExportOptions(
    val dpi: Int = 300,
    val outlineText: Boolean = true,
    val colorMode: String = "RGB",
    val targetPdfBytes: Long? = null,
    val showBleedCropMarks: Boolean = false,
    val quality: Int = 95,
    val transparentBg: Boolean = false
)

data class PreservedRawBlock(
    val signature: String,
    val key: String,
    val payload: ByteArray
)

/**
 * Stores unrecognized third-party binary blocks (Smart Objects, Adjustment Layers, Warped/3D tags, ICC profiles)
 * across import -> edit -> export so third-party features are not lost on round-trip.
 */
object ThirdPartyBlockStore {
    private val layerBlocks = ConcurrentHashMap<String, List<PreservedRawBlock>>()
    private val projectResources = ConcurrentHashMap<String, List<Pair<Int, ByteArray>>>()

    fun saveLayerBlocks(layerId: String, blocks: List<PreservedRawBlock>) {
        if (blocks.isNotEmpty()) layerBlocks[layerId] = blocks
    }

    fun getLayerBlocks(layerId: String): List<PreservedRawBlock> = layerBlocks[layerId].orEmpty()

    fun saveProjectResources(projectId: String, res: List<Pair<Int, ByteArray>>) {
        if (res.isNotEmpty()) projectResources[projectId] = res
    }

    fun getProjectResources(projectId: String): List<Pair<Int, ByteArray>> = projectResources[projectId].orEmpty()
}

object CanonicalFileEngine {

    // ----- Deterministic Coordinate & Unicode Conversion Helpers -----

    fun pxToPt(px: Float, dpi: Int): Float = px * (72f / dpi.coerceAtLeast(1).toFloat())

    fun ptToPx(pt: Float, dpi: Int): Float = pt * (dpi.coerceAtLeast(1).toFloat() / 72f)

    fun docYToBottomUpY(yDocPt: Float, docHeightPt: Float): Float = docHeightPt - yDocPt

    fun clampNonInvertedBounds(left: Float, top: Float, right: Float, bottom: Float): RectF {
        val l = minOf(left, right)
        val r = maxOf(left, right)
        val t = minOf(top, bottom)
        val b = maxOf(top, bottom)
        return RectF(l, t, r, b)
    }

    fun toCanonicalDocument(state: ProjectState, dpi: Int = 300): CanonicalDocument {
        val dw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val dh = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val mapped = state.layers.mapIndexed { idx, l ->
            val effH = if (l is TextLayer) maxOf(l.height, CanvasRenderer.measureTextLayerHeight(l)) else l.height
            val halfW = (l.width.coerceAtLeast(0f) * abs(l.scaleX)) / 2f
            val halfH = (effH.coerceAtLeast(0f) * abs(l.scaleY)) / 2f
            val bounds = clampNonInvertedBounds(l.x - halfW, l.y - halfH, l.x + halfW, l.y + halfH)
            CanonicalLayerGeometry(
                id = l.id,
                name = l.name.ifBlank { "Layer ${idx + 1}" },
                type = l::class.java.simpleName,
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom,
                pivotX = l.x,
                pivotY = l.y,
                rotationDeg = l.rotation,
                scaleX = l.scaleX,
                scaleY = l.scaleY,
                skewX = l.perspectiveX,
                opacity = l.opacity.coerceIn(0f, 1f),
                fillOpacity = 1f,
                blendMode = l.blendMode,
                visible = l.isVisible,
                locked = l.isLocked,
                zIndex = idx,
                parentGroupId = l.parentGroupId,
                clippingMask = l.isClippedToBelow
            )
        }
        return CanonicalDocument(
            projectName = state.projectName.ifBlank { "Untitled" },
            docWidth = dw,
            docHeight = dh,
            dpi = dpi.coerceIn(72, 2400),
            colorMode = "RGB",
            layers = mapped
        )
    }

    fun encodePdfTextHexUtf16Be(text: String): String {
        val chars = text.toCharArray()
        val sb = StringBuilder(4 + chars.size * 4)
        sb.append("FEFF")
        for (c in chars) {
            sb.append(String.format(Locale.US, "%04X", c.code))
        }
        return sb.toString()
    }

    // =========================================================================
    // 2. ATOMIC TEMP-FILE WRITER + MAGIC VALIDATOR
    // =========================================================================

    suspend fun writeAtomicVerified(
        targetFile: File,
        expectedFormat: ExportFormat,
        writer: suspend (tmpFile: File) -> Unit
    ): Boolean {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmpFile = File(parent, "${targetFile.name}.${System.nanoTime()}.tmp")
        return try {
            coroutineContext.ensureActive()
            writer(tmpFile)
            coroutineContext.ensureActive()
            if (!validateExportedFile(tmpFile, expectedFormat)) {
                throw IllegalStateException("Validation failed for ${expectedFormat.label}: invalid header or truncated output.")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            true
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            if (t is kotlinx.coroutines.CancellationException) throw t
            throw t
        }
    }

    fun validateExportedFile(file: File, format: ExportFormat): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 8L) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val head = ByteArray(minOf(32L, raf.length()).toInt())
                raf.readFully(head)
                val ascii = String(head, Charsets.ISO_8859_1)
                when (format) {
                    ExportFormat.PSD -> ascii.startsWith("8BPS") && head.size >= 6 && head[4] == 0.toByte() && head[5] == 1.toByte()
                    ExportFormat.PSB -> ascii.startsWith("8BPS") && head.size >= 6 && head[4] == 0.toByte() && head[5] == 2.toByte()
                    ExportFormat.PDF, ExportFormat.CMYK_PDF, ExportFormat.AI -> {
                        if (!ascii.startsWith("%PDF-")) return@use false
                        val tailLen = minOf(256L, raf.length()).toInt()
                        raf.seek(raf.length() - tailLen)
                        val tail = ByteArray(tailLen)
                        raf.readFully(tail)
                        String(tail, Charsets.ISO_8859_1).contains("%%EOF")
                    }
                    ExportFormat.EPS -> {
                        if (!ascii.startsWith("%!PS-Adobe")) return@use false
                        val tailLen = minOf(256L, raf.length()).toInt()
                        raf.seek(raf.length() - tailLen)
                        val tail = ByteArray(tailLen)
                        raf.readFully(tail)
                        String(tail, Charsets.ISO_8859_1).contains("%%EOF")
                    }
                    ExportFormat.SVG -> {
                        val fullHead = ByteArray(minOf(512L, raf.length()).toInt())
                        raf.seek(0)
                        raf.readFully(fullHead)
                        String(fullHead, Charsets.UTF_8).contains("<svg", ignoreCase = true)
                    }
                    ExportFormat.LLP, ExportFormat.PLP, ExportFormat.PST, ExportFormat.ZIP,
                    ExportFormat.PPTX, ExportFormat.DOCX -> head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
                    ExportFormat.LUMA -> (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) || ascii.trimStart().startsWith("{")
                    ExportFormat.PNG -> head[0] == 0x89.toByte() && head[1] == 0x50.toByte() && head[2] == 0x4E.toByte() && head[3] == 0x47.toByte()
                    ExportFormat.JPEG -> head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte()
                    else -> file.length() > 16L
                }
            }
        }.getOrDefault(false)
    }

    // =========================================================================
    // 3. DISK-BACKED STREAMING PSD (v1) & 64-BIT PSB (v2) WRITER
    // =========================================================================

    private class StreamingBigEndianWriter(file: File) : AutoCloseable {
        private val raf = RandomAccessFile(file, "rw")
        private val buf = ByteArray(65536)
        private var pos = 0

        val position: Long get() = runCatching { raf.filePointer + pos }.getOrDefault(0L)

        fun flushBuffer() {
            if (pos > 0) {
                raf.write(buf, 0, pos)
                pos = 0
            }
        }

        fun writeByte(v: Int) {
            if (pos >= buf.size) flushBuffer()
            buf[pos++] = (v and 0xFF).toByte()
        }

        fun writeShort(v: Int) {
            writeByte(v ushr 8)
            writeByte(v)
        }

        fun writeInt(v: Int) {
            writeByte(v ushr 24)
            writeByte(v ushr 16)
            writeByte(v ushr 8)
            writeByte(v)
        }

        fun writeLong(v: Long) {
            writeInt((v ushr 32).toInt())
            writeInt(v.toInt())
        }

        fun writeBytes(b: ByteArray, offset: Int = 0, len: Int = b.size) {
            if (len <= 0) return
            if (len >= buf.size) {
                flushBuffer()
                raf.write(b, offset, len)
            } else {
                if (pos + len > buf.size) flushBuffer()
                System.arraycopy(b, offset, buf, pos, len)
                pos += len
            }
        }

        fun writeAscii(s: String) = writeBytes(s.toByteArray(Charsets.US_ASCII))

        fun patchInt(fileOffset: Long, value: Int) {
            flushBuffer()
            val cur = raf.filePointer
            raf.seek(fileOffset)
            raf.writeInt(value)
            raf.seek(cur)
        }

        fun patchLong(fileOffset: Long, value: Long) {
            flushBuffer()
            val cur = raf.filePointer
            raf.seek(fileOffset)
            raf.writeLong(value)
            raf.seek(cur)
        }

        override fun close() {
            flushBuffer()
            raf.close()
        }
    }

    private data class PsdExportNode(
        val id: String,
        val name: String,
        val sourceLayer: CanvasLayer?, // null = background or closing divider
        val isBackground: Boolean,
        val isGroupDivider: Boolean,
        val groupSectionType: Int, // 0=leaf, 1=open group, 2=closed group, 3=closing </Layer group>
        val opacity: Int,
        val fillOpacity: Int,
        val visible: Boolean,
        val locked: Boolean,
        val isClipped: Boolean,
        val blendKey: String
    )

    suspend fun exportPsdOrPsbStreaming(
        state: ProjectState,
        outFile: File,
        outW: Int,
        outH: Int,
        isPsb: Boolean,
        options: ExportOptions = ExportOptions(),
        onProgress: (step: String, fraction: Float) -> Unit = { _, _ -> }
    ) {
        val maxSide = if (isPsb) 300000 else 30000
        val w = outW.coerceIn(1, maxSide)
        val h = outH.coerceIn(1, maxSide)
        val sx = w.toFloat() / state.canvasWidth.coerceAtLeast(1).toFloat()
        val sy = h.toFloat() / state.canvasHeight.coerceAtLeast(1).toFloat()
        val dpi = options.dpi.coerceIn(72, 2400)

        onProgress("Preparing layers", 0.05f)
        coroutineContext.ensureActive()

        // 1. Build ordered bottom-to-top node list (lsct=3 opens group, children, lsct=1/2 closes & names group)
        val nodes = ArrayList<PsdExportNode>()
        if (state.background !is CanvasBackground.Transparent) {
            nodes.add(
                PsdExportNode(
                    id = "__bg__",
                    name = "Background",
                    sourceLayer = null,
                    isBackground = true,
                    isGroupDivider = false,
                    groupSectionType = 0,
                    opacity = 255,
                    fillOpacity = 255,
                    visible = true,
                    locked = true,
                    isClipped = false,
                    blendKey = "norm"
                )
            )
        }
        val byId = state.layers.associateBy { it.id }
        val emitted = HashSet<String>()
        fun collectNode(l: CanvasLayer) {
            if (!emitted.add(l.id)) return
            if (l is GroupLayer) {
                nodes.add(
                    PsdExportNode(
                        id = "${l.id}_end",
                        name = "</Layer group>",
                        sourceLayer = null,
                        isBackground = false,
                        isGroupDivider = true,
                        groupSectionType = 3,
                        opacity = 255,
                        fillOpacity = 255,
                        visible = true,
                        locked = false,
                        isClipped = false,
                        blendKey = "norm"
                    )
                )
                state.layers.filter { it.parentGroupId == l.id }.forEach(::collectNode)
                nodes.add(
                    PsdExportNode(
                        id = l.id,
                        name = l.name,
                        sourceLayer = l,
                        isBackground = false,
                        isGroupDivider = true,
                        groupSectionType = if (l.isExpanded) 1 else 2,
                        opacity = (l.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
                        fillOpacity = 255,
                        visible = l.isVisible,
                        locked = l.isLocked,
                        isClipped = l.isClippedToBelow,
                        blendKey = psdBlendKey(l.blendMode)
                    )
                )
            } else {
                nodes.add(
                    PsdExportNode(
                        id = l.id,
                        name = l.name,
                        sourceLayer = l,
                        isBackground = false,
                        isGroupDivider = false,
                        groupSectionType = 0,
                        opacity = (l.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
                        fillOpacity = 255,
                        visible = l.isVisible,
                        locked = l.isLocked,
                        isClipped = l.isClippedToBelow,
                        blendKey = psdBlendKey(l.blendMode)
                    )
                )
            }
        }
        for (l in state.layers) {
            if (l.parentGroupId == null || byId[l.parentGroupId] == null) collectNode(l)
        }

        // 2. Render & PackBits-encode each layer into compact per-layer temp buffers (streaming bounds)
        data class EncodedLayer(
            val node: PsdExportNode,
            val left: Int,
            val top: Int,
            val right: Int,
            val bottom: Int,
            val channelFiles: List<File> // empty list for dividers/empty layers
        )

        val scratchDir = File(outFile.parentFile ?: File("."), ".psd_tmp_${System.nanoTime()}").apply { mkdirs() }
        val encodedLayers = ArrayList<EncodedLayer>(nodes.size)
        val channelIds = intArrayOf(-1, 0, 1, 2)
        val shifts = intArrayOf(24, 16, 8, 0)

        try {
            nodes.forEachIndexed { idx, node ->
                coroutineContext.ensureActive()
                onProgress("Encoding layer ${idx + 1}/${nodes.size}", 0.1f + 0.5f * ((idx + 1).toFloat() / nodes.size.coerceAtLeast(1)))
                if (node.isGroupDivider) {
                    encodedLayers.add(EncodedLayer(node, 0, 0, 0, 0, emptyList()))
                    return@forEachIndexed
                }
                val layerCap = minOf(1f, 4096f / maxOf(w, h).coerceAtLeast(1).toFloat())
                val bmpW = (w * layerCap).roundToInt().coerceAtLeast(1)
                val bmpH = (h * layerCap).roundToInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                try {
                    val c = Canvas(bmp)
                    c.scale(bmpW.toFloat() / state.canvasWidth.coerceAtLeast(1), bmpH.toFloat() / state.canvasHeight.coerceAtLeast(1))
                    if (node.isBackground) {
                        val bgOnly = state.copy(layers = emptyList(), globalEffects = GlobalEffects())
                        CanvasRenderer.renderProject(c, bgOnly, max(bmpW, bmpH), synchronous = true)
                        val files = encodeBitmapRegionToChannelTempFiles(bmp, 0, 0, bmpW, bmpH, scratchDir, isPsb)
                        encodedLayers.add(EncodedLayer(node, 0, 0, bmpW, bmpH, files))
                    } else if (node.sourceLayer != null) {
                        val singleState = state.copy(
                            background = CanvasBackground.Transparent,
                            layers = listOf(node.sourceLayer.withCommon(opacity = 1f, blendMode = LayerBlendMode.NORMAL)),
                            globalEffects = GlobalEffects()
                        )
                        CanvasRenderer.renderProject(c, singleState, max(bmpW, bmpH), synchronous = true)
                        val rawBounds = findOpaqueBounds(bmp)
                        if (rawBounds == null) {
                            encodedLayers.add(EncodedLayer(node, 0, 0, 0, 0, emptyList()))
                        } else {
                            val clamped = clampNonInvertedBounds(
                                rawBounds.left.toFloat(), rawBounds.top.toFloat(),
                                rawBounds.right.toFloat(), rawBounds.bottom.toFloat()
                            )
                            val bL = clamped.left.toInt().coerceIn(0, bmpW)
                            val bT = clamped.top.toInt().coerceIn(0, bmpH)
                            val bR = clamped.right.toInt().coerceIn(bL, bmpW)
                            val bB = clamped.bottom.toInt().coerceIn(bT, bmpH)
                            val files = encodeBitmapRegionToChannelTempFiles(bmp, bL, bT, bR, bB, scratchDir, isPsb)
                            encodedLayers.add(EncodedLayer(node, bL, bT, bR, bB, files))
                        }
                    } else {
                        encodedLayers.add(EncodedLayer(node, 0, 0, 0, 0, emptyList()))
                    }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            // 3. Stream PSD / PSB structure directly to disk with placeholder length patching
            onProgress("Writing ${if (isPsb) "PSB (64-bit)" else "PSD"} structure", 0.68f)
            coroutineContext.ensureActive()

            StreamingBigEndianWriter(outFile).use { wOut ->
                // Header (26 bytes)
                wOut.writeAscii("8BPS")
                wOut.writeShort(if (isPsb) 2 else 1)
                repeat(6) { wOut.writeByte(0) }
                wOut.writeShort(4) // Channels: RGBA
                wOut.writeInt(h)
                wOut.writeInt(w)
                wOut.writeShort(8) // Bits per channel
                wOut.writeShort(3) // RGB Color mode

                // Color Mode Data Section (4 bytes)
                wOut.writeInt(0)

                // Image Resources Section (0x03ED ResolutionInfo + preserved resources)
                val resBytes = buildImageResourcesBlock(dpi, state.projectId)
                wOut.writeInt(resBytes.size)
                wOut.writeBytes(resBytes)

                // Layer and Mask Information Section
                val layerMaskLenOffset = wOut.position
                if (isPsb) wOut.writeLong(0L) else wOut.writeInt(0)
                val layerMaskStart = wOut.position

                val layerInfoLenOffset = wOut.position
                if (isPsb) wOut.writeLong(0L) else wOut.writeInt(0)
                val layerInfoStart = wOut.position

                // Layer count
                wOut.writeShort(encodedLayers.size)

                // Layer Records
                for (enc in encodedLayers) {
                    val node = enc.node
                    wOut.writeInt(enc.top)
                    wOut.writeInt(enc.left)
                    wOut.writeInt(enc.bottom)
                    wOut.writeInt(enc.right)
                    wOut.writeShort(4)

                    for (ci in 0 until 4) {
                        val chId = channelIds[ci]
                        val chDataLen = 2L + (enc.channelFiles.getOrNull(ci)?.length() ?: 0L)
                        wOut.writeShort(chId)
                        if (isPsb) wOut.writeLong(chDataLen) else wOut.writeInt(chDataLen.toInt())
                    }

                    wOut.writeAscii("8BIM")
                    wOut.writeAscii(node.blendKey)
                    wOut.writeByte(node.opacity)
                    wOut.writeByte(if (node.isClipped) 1 else 0)
                    var flags = 0
                    if (!node.visible) flags = flags or 0x02
                    if (node.locked) flags = flags or 0x08
                    wOut.writeByte(flags)
                    wOut.writeByte(0)

                    // Extra Data Block
                    val extraBytes = buildLayerExtraData(node, enc)
                    wOut.writeInt(extraBytes.size)
                    wOut.writeBytes(extraBytes)
                }

                // Stream Layer Channel Data directly from scratch files (zero full-doc RAM spike)
                val ioBuf = ByteArray(32768)
                for (enc in encodedLayers) {
                    coroutineContext.ensureActive()
                    for (ci in 0 until 4) {
                        wOut.writeShort(1) // PackBits RLE
                        val cf = enc.channelFiles.getOrNull(ci)
                        if (cf != null && cf.exists()) {
                            cf.inputStream().use { ins ->
                                while (true) {
                                    val n = ins.read(ioBuf)
                                    if (n <= 0) break
                                    wOut.writeBytes(ioBuf, 0, n)
                                }
                            }
                        }
                    }
                }

                // Pad LayerInfo section to 2-byte boundary (4-byte safer)
                val rawInfoLen = wOut.position - layerInfoStart
                val infoPad = (4L - (rawInfoLen % 4L)) % 4L
                repeat(infoPad.toInt()) { wOut.writeByte(0) }
                val finalInfoLen = wOut.position - layerInfoStart
                if (isPsb) wOut.patchLong(layerInfoLenOffset, finalInfoLen) else wOut.patchInt(layerInfoLenOffset, finalInfoLen.toInt())

                // Global Layer Mask Info (0)
                wOut.writeInt(0)

                val finalMaskLen = wOut.position - layerMaskStart
                if (isPsb) wOut.patchLong(layerMaskLenOffset, finalMaskLen) else wOut.patchInt(layerMaskLenOffset, finalMaskLen.toInt())

                // 4. Mandatory Merged Composite Image (streamed planar R, G, B, A PackBits RLE)
                onProgress("Writing composite preview", 0.88f)
                coroutineContext.ensureActive()
                val cwSafe = minOf(w, 4096)
                val chSafe = minOf(h, 4096)
                // Keep header & composite dimensions consistent cleanly
                if (cwSafe == w && chSafe == h) {
                    val mergedBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        val c = Canvas(mergedBmp)
                        c.scale(sx, sy)
                        CanvasRenderer.renderProject(c, state, max(w, h), synchronous = true)
                        wOut.writeShort(1) // RLE compression
                        streamMergedCompositeRle(wOut, mergedBmp, w, h, isPsb)
                    } finally {
                        if (!mergedBmp.isRecycled) mergedBmp.recycle()
                    }
                } else {
                    streamLargeCompositeTiledRle(wOut, state, w, h, isPsb)
                }
            }
            onProgress("Finalizing", 1f)
        } finally {
            scratchDir.deleteRecursively()
        }
    }

    private fun buildImageResourcesBlock(dpi: Int, projectId: String): ByteArray {
        val baos = ByteArrayOutputStream()
        fun writeRes(id: Int, data: ByteArray) {
            baos.write("8BIM".toByteArray(Charsets.US_ASCII))
            baos.write((id ushr 8) and 0xFF); baos.write(id and 0xFF)
            baos.write(0); baos.write(0) // empty Pascal name + pad (2 bytes -> even)
            baos.write((data.size ushr 24) and 0xFF)
            baos.write((data.size ushr 16) and 0xFF)
            baos.write((data.size ushr 8) and 0xFF)
            baos.write(data.size and 0xFF)
            baos.write(data)
            if (data.size % 2 != 0) baos.write(0)
        }
        // 0x03ED: ResolutionInfo (16 bytes)
        val resBuf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(dpi shl 16)
            putShort(1) // Pixels per inch
            putShort(1) // Inches
            putInt(dpi shl 16)
            putShort(1) // Pixels per inch
            putShort(1) // Inches
        }.array()
        writeRes(0x03ED, resBuf)
        // Re-emit preserved third-party resources (skip 0x03ED)
        for ((resId, bytes) in ThirdPartyBlockStore.getProjectResources(projectId)) {
            if (resId != 0x03ED) writeRes(resId, bytes)
        }
        return baos.toByteArray()
    }

    private fun buildLayerExtraData(node: PsdExportNode, unused: Any): ByteArray {
        val baos = ByteArrayOutputStream()
        fun writeInt(v: Int) {
            baos.write((v ushr 24) and 0xFF); baos.write((v ushr 16) and 0xFF)
            baos.write((v ushr 8) and 0xFF); baos.write(v and 0xFF)
        }
        fun writeShort(v: Int) {
            baos.write((v ushr 8) and 0xFF); baos.write(v and 0xFF)
        }

        writeInt(0) // Layer mask data len
        writeInt(0) // Blending ranges len

        // Pascal string padded to 4-byte multiple (ASCII safe, full Unicode goes in 'luni')
        val asciiName = node.name.map { if (it.code in 32..126) it.code.toByte() else '?'.code.toByte() }
            .take(255).toByteArray()
        baos.write(asciiName.size and 0xFF)
        baos.write(asciiName)
        val pPad = (4 - ((1 + asciiName.size) % 4)) % 4
        repeat(pPad) { baos.write(0) }

        // 'luni': Full UTF-16BE Unicode Layer Name (supports Malayalam, Arabic, Emoji cleanly!)
        val uChars = node.name.toCharArray()
        val luniContentLen = 4 + uChars.size * 2
        val luniPad = (4 - (luniContentLen % 4)) % 4
        baos.write("8BIMluni".toByteArray(Charsets.US_ASCII))
        writeInt(luniContentLen + luniPad)
        writeInt(uChars.size)
        for (ch in uChars) writeShort(ch.code)
        repeat(luniPad) { baos.write(0) }

        // 'iOpa': Fill opacity
        baos.write("8BIMiOpa".toByteArray(Charsets.US_ASCII))
        writeInt(4)
        baos.write(node.fillOpacity and 0xFF)
        baos.write(0); baos.write(0); baos.write(0)

        // 'lsct': Group divider
        if (node.isGroupDivider) {
            baos.write("8BIMlsct".toByteArray(Charsets.US_ASCII))
            writeInt(12)
            writeInt(node.groupSectionType)
            baos.write("8BIM".toByteArray(Charsets.US_ASCII))
            baos.write(node.blendKey.toByteArray(Charsets.US_ASCII))
        }

        // Preserve any third-party tagged blocks attached to this layer ID
        node.sourceLayer?.id?.let { lid ->
            for (blk in ThirdPartyBlockStore.getLayerBlocks(lid)) {
                baos.write(blk.signature.padEnd(4, ' ').take(4).toByteArray(Charsets.US_ASCII))
                baos.write(blk.key.padEnd(4, ' ').take(4).toByteArray(Charsets.US_ASCII))
                writeInt(blk.payload.size)
                baos.write(blk.payload)
                if (blk.payload.size % 2 != 0) baos.write(0)
            }
        }
        return baos.toByteArray()
    }

    private fun encodeBitmapRegionToChannelTempFiles(
        bmp: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        scratchDir: File,
        isPsb: Boolean
    ): List<File> {
        val rw = (right - left).coerceAtLeast(0)
        val rh = (bottom - top).coerceAtLeast(0)
        if (rw == 0 || rh == 0) return emptyList()
        val px = IntArray(rw * rh)
        bmp.getPixels(px, 0, rw, left, top, rw, rh)
        val shifts = intArrayOf(24, 16, 8, 0) // A, R, G, B
        val outFiles = ArrayList<File>(4)
        val rawRow = ByteArray(rw)

        for ((ci, shift) in shifts.withIndex()) {
            val f = File(scratchDir, "ch_${System.nanoTime()}_$ci.bin")
            val rleRows = ArrayList<ByteArray>(rh)
            for (y in 0 until rh) {
                val off = y * rw
                for (x in 0 until rw) rawRow[x] = ((px[off + x] ushr shift) and 0xFF).toByte()
                rleRows.add(packBits(rawRow))
            }
            StreamingBigEndianWriter(f).use { w ->
                for (r in rleRows) {
                    if (isPsb) w.writeInt(r.size) else w.writeShort(r.size)
                }
                for (r in rleRows) w.writeBytes(r)
            }
            outFiles.add(f)
        }
        return outFiles
    }

    private fun streamMergedCompositeRle(
        wOut: StreamingBigEndianWriter,
        bmp: Bitmap,
        w: Int,
        h: Int,
        isPsb: Boolean
    ) {
        val rowPixels = IntArray(w)
        val shifts = intArrayOf(16, 8, 0, 24) // R, G, B, A
        val tmpRowsFile = File.createTempFile("comp_rle_", ".bin")
        try {
            val counts = IntArray(4 * h)
            var ci = 0
            StreamingBigEndianWriter(tmpRowsFile).use { rleTmp ->
                val raw = ByteArray(w)
                for (shift in shifts) {
                    for (y in 0 until h) {
                        bmp.getPixels(rowPixels, 0, w, 0, y, w, 1)
                        for (x in 0 until w) raw[x] = ((rowPixels[x] ushr shift) and 0xFF).toByte()
                        val rle = packBits(raw)
                        counts[ci++] = rle.size
                        rleTmp.writeBytes(rle)
                    }
                }
            }
            for (c in counts) {
                if (isPsb) wOut.writeInt(c) else wOut.writeShort(c)
            }
            val ioBuf = ByteArray(32768)
            tmpRowsFile.inputStream().use { ins ->
                while (true) {
                    val n = ins.read(ioBuf)
                    if (n <= 0) break
                    wOut.writeBytes(ioBuf, 0, n)
                }
            }
        } finally {
            tmpRowsFile.delete()
        }
    }

    private fun streamLargeCompositeTiledRle(
        wOut: StreamingBigEndianWriter,
        state: ProjectState,
        w: Int,
        h: Int,
        isPsb: Boolean
    ) {
        val previewMax = 2048
        val pw = minOf(w, previewMax)
        val ph = minOf(h, previewMax)
        val scaledBmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(scaledBmp)
            c.scale(pw.toFloat() / state.canvasWidth.coerceAtLeast(1), ph.toFloat() / state.canvasHeight.coerceAtLeast(1))
            CanvasRenderer.renderProject(c, state, previewMax, synchronous = true)
            val outRow = ByteArray(w)
            val srcRowPixels = IntArray(pw)
            val countsFile = File.createTempFile("psb_counts_", ".bin")
            val bodyFile = File.createTempFile("psb_body_", ".bin")
            val shifts = intArrayOf(16, 8, 0, 24)
            try {
                StreamingBigEndianWriter(countsFile).use { cW ->
                    StreamingBigEndianWriter(bodyFile).use { bW ->
                        for (shift in shifts) {
                            for (y in 0 until h) {
                                val sy = ((y.toLong() * ph) / h).toInt().coerceIn(0, ph - 1)
                                scaledBmp.getPixels(srcRowPixels, 0, pw, 0, sy, pw, 1)
                                for (x in 0 until w) {
                                    val sx = ((x.toLong() * pw) / w).toInt().coerceIn(0, pw - 1)
                                    outRow[x] = ((srcRowPixels[sx] ushr shift) and 0xFF).toByte()
                                }
                                val rle = packBits(outRow)
                                if (isPsb) cW.writeInt(rle.size) else cW.writeShort(rle.size)
                                bW.writeBytes(rle)
                            }
                        }
                    }
                }
                wOut.writeShort(1) // RLE compression flag first, then counts table, then compressed row bytes
                val buf = ByteArray(32768)
                countsFile.inputStream().use { ins ->
                    while (true) {
                        val n = ins.read(buf); if (n <= 0) break
                        wOut.writeBytes(buf, 0, n)
                    }
                }
                bodyFile.inputStream().use { ins ->
                    while (true) {
                        val n = ins.read(buf); if (n <= 0) break
                        wOut.writeBytes(buf, 0, n)
                    }
                }
            } finally {
                countsFile.delete()
                bodyFile.delete()
            }
        } finally {
            if (!scaledBmp.isRecycled) scaledBmp.recycle()
        }
    }

    private fun packBits(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size + input.size / 64 + 8)
        var i = 0
        val n = input.size
        while (i < n) {
            var run = 1
            while (i + run < n && run < 128 && input[i + run] == input[i]) run++
            if (run >= 3) {
                out.write((257 - run) and 0xFF)
                out.write(input[i].toInt() and 0xFF)
                i += run
            } else {
                val start = i
                var lit = 0
                while (i < n && lit < 128) {
                    var ahead = 1
                    while (i + ahead < n && ahead < 3 && input[i + ahead] == input[i]) ahead++
                    if (ahead >= 3 && lit > 0) break
                    i++
                    lit++
                }
                out.write((lit - 1) and 0xFF)
                out.write(input, start, lit)
            }
        }
        return out.toByteArray()
    }

    private fun findOpaqueBounds(bmp: Bitmap): Rect? {
        val w = bmp.width; val h = bmp.height
        val rowPx = IntArray(w)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            bmp.getPixels(rowPx, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if (((rowPx[x] ushr 24) and 0xFF) != 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX < minX || maxY < minY) null else Rect(minX, minY, maxX + 1, maxY + 1)
    }

    private fun psdBlendKey(mode: LayerBlendMode): String = when (mode) {
        LayerBlendMode.NORMAL -> "norm"
        LayerBlendMode.MULTIPLY -> "mul "
        LayerBlendMode.SCREEN -> "scrn"
        LayerBlendMode.OVERLAY -> "over"
        LayerBlendMode.DARKEN -> "dark"
        LayerBlendMode.LIGHTEN -> "lite"
        LayerBlendMode.COLOR_DODGE -> "div "
        LayerBlendMode.COLOR_BURN -> "idiv"
        LayerBlendMode.LINEAR_BURN -> "lbrn"
        LayerBlendMode.DARKER_COLOR -> "dkCl"
        LayerBlendMode.LINEAR_DODGE -> "lddg"
        LayerBlendMode.LIGHTER_COLOR -> "lgCl"
        LayerBlendMode.SOFT_LIGHT -> "sLit"
        LayerBlendMode.HARD_LIGHT -> "hLit"
        LayerBlendMode.VIVID_LIGHT -> "vLit"
        LayerBlendMode.LINEAR_LIGHT -> "lLit"
        LayerBlendMode.PIN_LIGHT -> "pLit"
        LayerBlendMode.HARD_MIX -> "hMix"
        LayerBlendMode.DIFFERENCE -> "diff"
        LayerBlendMode.EXCLUSION -> "smud"
        LayerBlendMode.SUBTRACT -> "fsub"
        LayerBlendMode.DIVIDE -> "fdiv"
        LayerBlendMode.HUE -> "hue "
        LayerBlendMode.SATURATION -> "sat "
        LayerBlendMode.COLOR -> "colr"
        LayerBlendMode.LUMINOSITY -> "lum "
        LayerBlendMode.DISSOLVE -> "diss"
        else -> "norm"
    }

    // =========================================================================
    // 4. ENCAPSULATED POSTSCRIPT LEVEL 3 (.EPS) WITH OUTLINE TEXT TOGGLE
    // =========================================================================

    fun exportProjectToEpsLevel3(
        state: ProjectState,
        outW: Int = state.canvasWidth,
        outH: Int = state.canvasHeight,
        options: ExportOptions = ExportOptions()
    ): String {
        val cw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val wPt = pxToPt(outW.toFloat().coerceAtLeast(1f), options.dpi)
        val hPt = pxToPt(outH.toFloat().coerceAtLeast(1f), options.dpi)
        val sxPt = wPt / cw
        val syPt = hPt / ch

        val sb = StringBuilder(32768)
        sb.append("%!PS-Adobe-3.0 EPSF-3.0\n")
        sb.append("%%BoundingBox: 0 0 ${wPt.roundToInt().coerceAtLeast(1)} ${hPt.roundToInt().coerceAtLeast(1)}\n")
        sb.append("%%HiResBoundingBox: 0.00 0.00 ${fmt(wPt)} ${fmt(hPt)}\n")
        sb.append("%%Creator: LumaLab Universal Vector Engine\n")
        sb.append("%%LanguageLevel: 3\n")
        sb.append("%%DocumentData: Clean7Bit\n")
        sb.append("%%EndComments\n")
        sb.append("gsave\n")
        // Explicit Y-axis flip from top-left document coords to bottom-left PostScript origin in exact Points
        sb.append("0 ${fmt(hPt)} translate\n")
        sb.append("${fmt3(sxPt)} ${fmt3(-syPt)} scale\n")
        sb.append("0 0 ${fmt(cw)} ${fmt(ch)} rectclip\n")

        when (val bg = state.background) {
            is CanvasBackground.Transparent -> Unit
            is CanvasBackground.SolidColor -> {
                sb.append("${psRgb(bg.color)} setrgbcolor 0 0 ${fmt(cw)} ${fmt(ch)} rectfill\n")
            }
            is CanvasBackground.Gradient -> {
                val c1 = bg.config.resolvedStops().firstOrNull()?.color ?: bg.config.startColor
                sb.append("${psRgb(c1)} setrgbcolor 0 0 ${fmt(cw)} ${fmt(ch)} rectfill\n")
            }
            is CanvasBackground.Image -> {
                val bmp = BitmapUtils.getCachedBitmap(bg.imagePath, 1280, allowSyncDecode = true)
                if (bmp != null && !bmp.isRecycled) {
                    val srcW = bmp.width.coerceAtLeast(1).toFloat()
                    val srcH = bmp.height.coerceAtLeast(1).toFloat()
                    val scale = maxOf(cw / srcW, ch / srcH)
                    val dw = srcW * scale; val dh = srcH * scale
                    appendPsHighDpiImage(sb, bmp, (cw - dw) / 2f, (ch - dh) / 2f, dw, dh)
                }
            }
        }

        val byId = state.layers.associateBy { it.id }
        for (layer in state.layers) {
            if (layer is GroupLayer || !LayerGroupUtils.isEffectivelyVisible(layer, byId)) continue
            val needsRaster = (!layer.perspective.isIdentity() && layer.perspective.enabled) ||
                layer.opacity < 0.99f ||
                when (layer) {
                    is ImageLayer -> layer.psFilter.isActive() || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                    is ShapeLayer -> layer.psFilter.isActive() || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                    is TextLayer -> layer.psFilter.isActive() || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled || layer.is3dTextEnabled
                    is VectorLayer -> layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                    else -> false
                }
            if (needsRaster) {
                val bounds = PerspectiveWarpEngine.computeExpandedCanvasBounds(
                    layer,
                    if (layer is TextLayer) CanvasRenderer.measureTextLayerHeight(layer) else null
                )
                val bw = bounds.width().roundToInt().coerceIn(8, 2048)
                val bh = bounds.height().roundToInt().coerceIn(8, 2048)
                val lBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                try {
                    val lc = Canvas(lBmp)
                    lc.translate(-bounds.left, -bounds.top)
                    CanvasRenderer.drawLayer(lc, layer, 2048, synchronous = true)
                    sb.append("gsave\n")
                    appendPsHighDpiImage(sb, lBmp, bounds.left, bounds.top, bounds.width(), bounds.height())
                    sb.append("grestore\n")
                } finally {
                    if (!lBmp.isRecycled) lBmp.recycle()
                }
                continue
            }

            sb.append("gsave\n")
            sb.append("${fmt(layer.x)} ${fmt(layer.y)} translate\n")
            if (abs(layer.rotation) > 0.01f) sb.append("${fmt(layer.rotation)} rotate\n")
            if (abs(layer.scaleX - 1f) > 0.001f || abs(layer.scaleY - 1f) > 0.001f) {
                sb.append("${fmt3(layer.scaleX)} ${fmt3(layer.scaleY)} scale\n")
            }
            when (layer) {
                is TextLayer -> {
                    val outlined = buildTextLayerOutlinePath(layer)
                    if (options.outlineText) {
                        appendAndroidPathEps(sb, outlined, layer.color, if (layer.stroke.enabled) layer.stroke else null)
                    } else {
                        val safeTxt = layer.text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
                        sb.append("/Helvetica findfont ${fmt(layer.fontSize)} scalefont setfont\n")
                        sb.append("${psRgb(layer.color)} setrgbcolor gsave 1 -1 scale 0 0 moveto ($safeTxt) show grestore\n")
                    }
                }
                is ShapeLayer -> {
                    val hw = layer.width / 2f; val hh = layer.height / 2f
                    val path = CanvasRenderer.buildShapePath(layer.shapeType, -hw, -hh, hw, hh, layer.cornerRadius)
                    appendAndroidPathEps(sb, path, layer.fillColor, if (layer.stroke.enabled) layer.stroke else null)
                }
                is ArrowLayer -> {
                    val path = SvgExporter.buildArrowOutlinePath(layer)
                    appendAndroidPathEps(sb, path, layer.fillColor, if (layer.stroke.enabled) layer.stroke else null)
                }
                is BezierLayer -> {
                    val path = buildBezierLayerPath(layer)
                    appendAndroidPathEps(sb, path, if (layer.fillEnabled) layer.fillColor else null, if (layer.stroke.enabled) layer.stroke else null)
                }
                is DrawingLayer -> {
                    val hw = layer.width / 2f; val hh = layer.height / 2f
                    for (st in layer.strokes) {
                        if (st.isEraser || st.points.isEmpty()) continue
                        val p = Path()
                        p.moveTo(st.points[0].x - hw, st.points[0].y - hh)
                        for (i in 1 until st.points.size) {
                            val pr = st.points[i - 1]; val cu = st.points[i]
                            p.quadTo(pr.x - hw, pr.y - hh, (pr.x + cu.x) * 0.5f - hw, (pr.y + cu.y) * 0.5f - hh)
                        }
                        if (st.fillInside) p.close()
                        appendAndroidPathEps(sb, p, if (st.fillInside) st.color else null, StrokeConfig(true, st.color, st.width))
                    }
                }
                is VectorLayer -> {
                    val hw = layer.width.coerceAtLeast(1f) / 2f; val hh = layer.height.coerceAtLeast(1f) / 2f
                    val sx = layer.width.coerceAtLeast(1f) / layer.sourceWidth.coerceAtLeast(1f)
                    val sy = layer.height.coerceAtLeast(1f) / layer.sourceHeight.coerceAtLeast(1f)
                    sb.append("gsave ${fmt(-hw)} ${fmt(-hh)} translate ${fmt3(sx)} ${fmt3(sy)} scale\n")
                    for (item in layer.paths) {
                        if (item.svgPathData.isBlank()) continue
                        val path = PathParser.createPathFromPathData(item.svgPathData) ?: continue
                        val fc = layer.fillColorOverride ?: item.fillColor
                        val sc = if (item.strokeColor != null && item.strokeWidth > 0f) StrokeConfig(true, item.strokeColor, item.strokeWidth) else null
                        appendAndroidPathEps(sb, path, fc, sc, item.useEvenOdd)
                    }
                    sb.append("grestore\n")
                }
                is ImageLayer -> {
                    val bmp = BitmapUtils.getCachedBitmap(layer.imagePath, 1024, allowSyncDecode = true)
                    if (bmp != null && !bmp.isRecycled) {
                        appendPsHighDpiImage(sb, bmp, -layer.width / 2f, -layer.height / 2f, layer.width, layer.height)
                    }
                }
                else -> Unit
            }
            sb.append("grestore\n")
        }

        sb.append("grestore\n%%EOF\n")
        return sb.toString()
    }

    private fun appendPsHighDpiImage(sb: StringBuilder, bmp: Bitmap, x: Float, y: Float, w: Float, h: Float) {
        val maxSide = 768
        val scale = min(1f, min(maxSide.toFloat() / bmp.width.coerceAtLeast(1), maxSide.toFloat() / bmp.height.coerceAtLeast(1)))
        val rw = (bmp.width * scale).roundToInt().coerceIn(1, maxSide)
        val rh = (bmp.height * scale).roundToInt().coerceIn(1, maxSide)
        val scaled = if (rw != bmp.width || rh != bmp.height) Bitmap.createScaledBitmap(bmp, rw, rh, true) else bmp
        try {
            val rowPx = IntArray(rw)
            sb.append("gsave\n")
            sb.append("${fmt(x)} ${fmt(y)} translate ${fmt(w)} ${fmt(h)} scale\n")
            sb.append("/picstr ${rw * 3} string def\n")
            sb.append("$rw $rh 8 [$rw 0 0 $rh 0 0] { currentfile picstr readhexstring pop } false 3 colorimage\n")
            for (row in 0 until rh) {
                scaled.getPixels(rowPx, 0, rw, 0, row, rw, 1)
                for (col in 0 until rw) {
                    val c = rowPx[col]
                    sb.append(String.format(Locale.US, "%02x%02x%02x", (c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF))
                }
                sb.append('\n')
            }
            sb.append("grestore\n")
        } finally {
            if (scaled !== bmp && !scaled.isRecycled) scaled.recycle()
        }
    }

    // =========================================================================
    // 5. ADOBE ILLUSTRATOR (.AI) PDF 1.5 CONTAINER WITH /OCG LAYERS & FLATE
    // =========================================================================

    fun exportProjectToAiPdf15(
        state: ProjectState,
        outW: Int = state.canvasWidth,
        outH: Int = state.canvasHeight,
        options: ExportOptions = ExportOptions()
    ): ByteArray {
        val cw = state.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = state.canvasHeight.toFloat().coerceAtLeast(1f)
        val wPt = pxToPt(outW.toFloat().coerceAtLeast(1f), options.dpi).coerceAtLeast(1f)
        val hPt = pxToPt(outH.toFloat().coerceAtLeast(1f), options.dpi).coerceAtLeast(1f)
        val sxPt = wPt / cw
        val syPt = hPt / ch

        val pdfObjects = ArrayList<ByteArray>() // 1-indexed when emitted
        fun addObj(content: ByteArray): Int {
            pdfObjects.add(content)
            return pdfObjects.size
        }
        fun addStrObj(s: String): Int = addObj(s.toByteArray(Charsets.ISO_8859_1))

        val xObjects = LinkedHashMap<String, Int>()
        val extGStates = LinkedHashMap<String, Int>()
        val ocgProps = LinkedHashMap<String, Int>()
        val ocgObjIds = ArrayList<Int>()
        var imgIdx = 0
        var gsIdx = 0
        var ocIdx = 0

        fun addExtGState(alpha: Float, bm: LayerBlendMode): String {
            val name = "/GS${++gsIdx}"
            val pdfBm = when (bm) {
                LayerBlendMode.MULTIPLY -> "Multiply"
                LayerBlendMode.SCREEN -> "Screen"
                LayerBlendMode.OVERLAY -> "Overlay"
                LayerBlendMode.DARKEN -> "Darken"
                LayerBlendMode.LIGHTEN -> "Lighten"
                LayerBlendMode.COLOR_DODGE -> "ColorDodge"
                LayerBlendMode.COLOR_BURN -> "ColorBurn"
                LayerBlendMode.HARD_LIGHT -> "HardLight"
                LayerBlendMode.SOFT_LIGHT -> "SoftLight"
                LayerBlendMode.DIFFERENCE -> "Difference"
                LayerBlendMode.EXCLUSION -> "Exclusion"
                LayerBlendMode.HUE -> "Hue"
                LayerBlendMode.SATURATION -> "Saturation"
                LayerBlendMode.COLOR -> "Color"
                LayerBlendMode.LUMINOSITY -> "Luminosity"
                else -> "Normal"
            }
            val aStr = fmt3(alpha.coerceIn(0f, 1f))
            val id = addStrObj("<< /Type /ExtGState /ca $aStr /CA $aStr /BM /$pdfBm >>")
            extGStates[name] = id
            return name
        }

        fun addLosslessFlateImage(bmp: Bitmap): String {
            val iw = bmp.width.coerceAtLeast(1)
            val ih = bmp.height.coerceAtLeast(1)
            val px = IntArray(iw * ih)
            bmp.getPixels(px, 0, iw, 0, 0, iw, ih)
            val rgbRaw = ByteArray(iw * ih * 3)
            val alphaRaw = ByteArray(iw * ih)
            var hasTransparency = false
            for (i in px.indices) {
                val c = px[i]
                val a = (c ushr 24) and 0xFF
                if (a < 255) hasTransparency = true
                alphaRaw[i] = a.toByte()
                rgbRaw[i * 3] = ((c ushr 16) and 0xFF).toByte()
                rgbRaw[i * 3 + 1] = ((c ushr 8) and 0xFF).toByte()
                rgbRaw[i * 3 + 2] = (c and 0xFF).toByte()
            }
            val smaskId = if (hasTransparency) {
                val aZ = deflateBytes(alphaRaw)
                val hdr = "<< /Type /XObject /Subtype /Image /Width $iw /Height $ih /ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /FlateDecode /Length ${aZ.size} >>\nstream\n"
                addObj(hdr.toByteArray(Charsets.ISO_8859_1) + aZ + "\nendstream".toByteArray(Charsets.ISO_8859_1))
            } else null

            val rgbZ = deflateBytes(rgbRaw)
            val smEntry = if (smaskId != null) "/SMask $smaskId 0 R " else ""
            val hdr = "<< /Type /XObject /Subtype /Image /Width $iw /Height $ih /ColorSpace /DeviceRGB /BitsPerComponent 8 $smEntry/Filter /FlateDecode /Length ${rgbZ.size} >>\nstream\n"
            val id = addObj(hdr.toByteArray(Charsets.ISO_8859_1) + rgbZ + "\nendstream".toByteArray(Charsets.ISO_8859_1))
            val name = "/Im${++imgIdx}"
            xObjects[name] = id
            return name
        }

        val stream = StringBuilder(32768)
        // Flip top-left doc px to bottom-left PDF/AI pt matrix
        stream.append("q\n")
        stream.append("${fmt3(sxPt)} 0 0 ${fmt3(-syPt)} 0 ${fmt(hPt)} cm\n")

        // Background
        when (val bg = state.background) {
            is CanvasBackground.Transparent -> Unit
            is CanvasBackground.SolidColor -> {
                stream.append("${psRgb(bg.color)} rg 0 0 ${fmt(cw)} ${fmt(ch)} re f\n")
            }
            is CanvasBackground.Gradient -> {
                val c1 = bg.config.resolvedStops().firstOrNull()?.color ?: bg.config.startColor
                stream.append("${psRgb(c1)} rg 0 0 ${fmt(cw)} ${fmt(ch)} re f\n")
            }
            is CanvasBackground.Image -> {
                val bmp = BitmapUtils.getCachedBitmap(bg.imagePath, 1600, allowSyncDecode = true)
                if (bmp != null && !bmp.isRecycled) {
                    val im = addLosslessFlateImage(bmp)
                    val s = maxOf(cw / bmp.width.coerceAtLeast(1), ch / bmp.height.coerceAtLeast(1))
                    val dw = bmp.width * s; val dh = bmp.height * s
                    val dx = (cw - dw) / 2f; val dy = (ch - dh) / 2f
                    stream.append("q ${fmt(dw)} 0 0 ${fmt(-dh)} ${fmt(dx)} ${fmt(dy + dh)} cm $im Do Q\n")
                }
            }
        }

        val byId = state.layers.associateBy { it.id }
        for (layer in state.layers) {
            if (layer is GroupLayer) continue
            val vis = LayerGroupUtils.isEffectivelyVisible(layer, byId)
            val ocgNameHex = encodePdfTextHexUtf16Be(layer.name.ifBlank { "Layer" })
            val ocgId = addStrObj("<< /Type /OCG /Name <$ocgNameHex> >>")
            ocgObjIds.add(ocgId)
            val ocKey = "/OC${++ocIdx}"
            ocgProps[ocKey] = ocgId

            stream.append("/OC $ocKey BDC\n")
            if (vis) {
                val gs = addExtGState(layer.opacity, layer.blendMode)
                stream.append("q $gs gs\n")
                val needsRaster = (!layer.perspective.isIdentity() && layer.perspective.enabled) ||
                    when (layer) {
                        is ImageLayer -> layer.psFilter.isActive() || !layer.adjustments.isIdentity() || layer.emboss.enabled || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                        is ShapeLayer -> layer.psFilter.isActive() || layer.emboss.enabled || layer.shapeMask.type != ShapeMaskType.NONE || layer.bezierMask.enabled || layer.rasterMask.enabled
                        is TextLayer -> layer.psFilter.isActive() || layer.emboss.enabled || layer.shadow.enabled || layer.innerShadow.enabled || layer.is3dTextEnabled || layer.gradient != null || !options.outlineText
                        else -> false
                    }

                if (needsRaster) {
                    val bounds = PerspectiveWarpEngine.computeExpandedCanvasBounds(
                        layer,
                        if (layer is TextLayer) CanvasRenderer.measureTextLayerHeight(layer) else null
                    )
                    val bw = bounds.width().roundToInt().coerceIn(8, 2048)
                    val bh = bounds.height().roundToInt().coerceIn(8, 2048)
                    val lBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    try {
                        val lc = Canvas(lBmp)
                        lc.translate(-bounds.left, -bounds.top)
                        CanvasRenderer.drawLayer(lc, layer.withCommon(opacity = 1f, blendMode = LayerBlendMode.NORMAL), 2048, synchronous = true)
                        val im = addLosslessFlateImage(lBmp)
                        stream.append("${fmt(bounds.width())} 0 0 ${fmt(-bounds.height())} ${fmt(bounds.left)} ${fmt(bounds.bottom)} cm $im Do\n")
                    } finally {
                        if (!lBmp.isRecycled) lBmp.recycle()
                    }
                } else {
                    val rad = Math.toRadians(layer.rotation.toDouble())
                    val cosA = cos(rad).toFloat(); val sinA = sin(rad).toFloat()
                    val a = layer.scaleX * cosA
                    val b = layer.scaleX * sinA
                    val c = -layer.scaleY * sinA
                    val d = layer.scaleY * cosA
                    stream.append("${fmt3(a)} ${fmt3(b)} ${fmt3(c)} ${fmt3(d)} ${fmt(layer.x)} ${fmt(layer.y)} cm\n")

                    when (layer) {
                        is TextLayer -> {
                            val outlined = buildTextLayerOutlinePath(layer)
                            appendAndroidPathPdf(stream, outlined, layer.color, if (layer.stroke.enabled) layer.stroke else null)
                        }
                        is ShapeLayer -> {
                            val hw = layer.width / 2f; val hh = layer.height / 2f
                            val p = CanvasRenderer.buildShapePath(layer.shapeType, -hw, -hh, hw, hh, layer.cornerRadius)
                            appendAndroidPathPdf(stream, p, layer.fillColor, if (layer.stroke.enabled) layer.stroke else null)
                        }
                        is ArrowLayer -> {
                            val p = SvgExporter.buildArrowOutlinePath(layer)
                            appendAndroidPathPdf(stream, p, layer.fillColor, if (layer.stroke.enabled) layer.stroke else null)
                        }
                        is BezierLayer -> {
                            val p = buildBezierLayerPath(layer)
                            appendAndroidPathPdf(stream, p, if (layer.fillEnabled) layer.fillColor else null, if (layer.stroke.enabled) layer.stroke else null)
                        }
                        is VectorLayer -> {
                            val hw = layer.width.coerceAtLeast(1f) / 2f; val hh = layer.height.coerceAtLeast(1f) / 2f
                            val sx = layer.width.coerceAtLeast(1f) / layer.sourceWidth.coerceAtLeast(1f)
                            val sy = layer.height.coerceAtLeast(1f) / layer.sourceHeight.coerceAtLeast(1f)
                            stream.append("${fmt3(sx)} 0 0 ${fmt3(sy)} ${fmt(-hw)} ${fmt(-hh)} cm\n")
                            for (item in layer.paths) {
                                if (item.svgPathData.isBlank()) continue
                                val p = PathParser.createPathFromPathData(item.svgPathData) ?: continue
                                val sc = if (item.strokeColor != null && item.strokeWidth > 0f) StrokeConfig(true, item.strokeColor, item.strokeWidth) else null
                                appendAndroidPathPdf(stream, p, layer.fillColorOverride ?: item.fillColor, sc, item.useEvenOdd)
                            }
                        }
                        is ImageLayer -> {
                            val bmp = BitmapUtils.getCachedBitmap(layer.imagePath, 1600, allowSyncDecode = true)
                            if (bmp != null && !bmp.isRecycled) {
                                val im = addLosslessFlateImage(bmp)
                                val hw = layer.width / 2f; val hh = layer.height / 2f
                                stream.append("${fmt(layer.width)} 0 0 ${fmt(-layer.height)} ${fmt(-hw)} ${fmt(hh)} cm $im Do\n")
                            }
                        }
                        else -> Unit
                    }
                }
                stream.append("Q\n")
            }
            stream.append("EMC\n")
        }
        stream.append("Q\n")

        val streamZ = deflateBytes(stream.toString().toByteArray(Charsets.ISO_8859_1))
        val contentId = addObj(
            "<< /Filter /FlateDecode /Length ${streamZ.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1) +
                streamZ + "\nendstream".toByteArray(Charsets.ISO_8859_1)
        )

        val xObjDict = if (xObjects.isEmpty()) "" else "/XObject << ${xObjects.entries.joinToString(" ") { "${it.key} ${it.value} 0 R" }} >> "
        val gsDict = if (extGStates.isEmpty()) "" else "/ExtGState << ${extGStates.entries.joinToString(" ") { "${it.key} ${it.value} 0 R" }} >> "
        val propDict = if (ocgProps.isEmpty()) "" else "/Properties << ${ocgProps.entries.joinToString(" ") { "${it.key} ${it.value} 0 R" }} >> "
        val resStr = "<< $xObjDict$gsDict$propDict>>"

        val pagesPlaceholderId = pdfObjects.size + 1
        val pageId = addStrObj(
            "<< /Type /Page /Parent ${pagesPlaceholderId + 1} 0 R " +
                "/MediaBox [0 0 ${fmt(wPt)} ${fmt(hPt)}] " +
                "/CropBox [0 0 ${fmt(wPt)} ${fmt(hPt)}] " +
                "/ArtBox [0 0 ${fmt(wPt)} ${fmt(hPt)}] " +
                "/Resources $resStr /Contents $contentId 0 R " +
                "/Group << /Type /Group /S /Transparency /CS /DeviceRGB >> >>"
        )
        val pagesId = addStrObj("<< /Type /Pages /Kids [$pageId 0 R] /Count 1 >>")
        val ocRefs = ocgObjIds.joinToString(" ") { "$it 0 R" }
        val ocProp = if (ocgObjIds.isNotEmpty()) {
            "/OCProperties << /OCGs [$ocRefs] /D << /BaseState /ON /Order [$ocRefs] /ON [$ocRefs] >> >>"
        } else ""
        val catalogId = addStrObj("<< /Type /Catalog /Pages $pagesId 0 R $ocProp >>")

        // Assemble final PDF 1.5 with exact byte offsets
        val out = ByteArrayOutputStream(streamZ.size + 4096)
        out.write("%PDF-1.5\n%\u00E2\u00E3\u00CF\u00D3\n".toByteArray(Charsets.ISO_8859_1))
        val offsets = LongArray(pdfObjects.size + 1)
        pdfObjects.forEachIndexed { idx, bytes ->
            val objNum = idx + 1
            offsets[objNum] = out.size().toLong()
            out.write("$objNum 0 obj\n".toByteArray(Charsets.ISO_8859_1))
            out.write(bytes)
            out.write("\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        }
        val xrefOffset = out.size().toLong()
        out.write("xref\n0 ${pdfObjects.size + 1}\n0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
        for (i in 1..pdfObjects.size) {
            out.write(String.format(Locale.US, "%010d 00000 n \n", offsets[i]).toByteArray(Charsets.ISO_8859_1))
        }
        out.write("trailer\n<< /Size ${pdfObjects.size + 1} /Root $catalogId 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    // =========================================================================
    // 6. ROUND-TRIP VERIFICATION UTILITY (EXPORT -> RE-PARSE -> ASSERT)
    // =========================================================================

    data class RoundTripReport(
        val passed: Boolean,
        val summary: String,
        val checks: List<String>
    )

    suspend fun verifyRoundTrip(
        context: Context,
        state: ProjectState,
        format: ExportFormat
    ): RoundTripReport {
        val checks = ArrayList<String>()
        val tmpDir = File(context.cacheDir, "roundtrip_verify").apply { mkdirs() }
        val tmpTarget = File(tmpDir, "verify.${format.extension}")
        return try {
            val w = state.canvasWidth.coerceIn(64, 2048)
            val h = state.canvasHeight.coerceIn(64, 2048)
            writeAtomicVerified(tmpTarget, format) { tmp ->
                when (format) {
                    ExportFormat.PSD -> exportPsdOrPsbStreaming(state, tmp, w, h, isPsb = false)
                    ExportFormat.PSB -> exportPsdOrPsbStreaming(state, tmp, w, h, isPsb = true)
                    ExportFormat.EPS -> tmp.writeText(exportProjectToEpsLevel3(state, w, h), Charsets.UTF_8)
                    ExportFormat.AI -> tmp.writeBytes(exportProjectToAiPdf15(state, w, h))
                    ExportFormat.SVG -> tmp.writeText(SvgExporter.exportProjectToSvg(state, w, h), Charsets.UTF_8)
                    else -> throw IllegalArgumentException("Unsupported round-trip verify format: $format")
                }
            }
            checks.add("Header & atomic commit passed (${tmpTarget.length()} bytes)")

            val parsed = PsdAiImporter.importFromFile(context, tmpTarget, tmpTarget.name)
            if (parsed == null) {
                return RoundTripReport(false, "Re-parse returned null", checks)
            }
            checks.add("Re-parsed OK: ${parsed.layers.size} layers, ${parsed.canvasWidth}x${parsed.canvasHeight}")

            val expectedVis = state.layers.count { it !is GroupLayer } +
                (if (state.background !is CanvasBackground.Transparent && (format == ExportFormat.PSD || format == ExportFormat.PSB)) 1 else 0)
            if (parsed.layers.size < expectedVis && expectedVis > 0) {
                checks.add("Layer count mismatch: expected >= $expectedVis, got ${parsed.layers.size}")
            }

            // Check geometry consistency where names match
            val parsedByName = parsed.layers.associateBy { it.name }
            var geomOk = true
            state.layers.filter { it !is GroupLayer && it.isVisible }.forEach { orig ->
                val match = parsedByName[orig.name] ?: return@forEach
                val dx = abs(orig.x - match.x)
                val dy = abs(orig.y - match.y)
                if (dx > 2.5f || dy > 2.5f) {
                    geomOk = false
                    checks.add("Position drift on '${orig.name}': dx=${fmt(dx)}, dy=${fmt(dy)}")
                }
                if (abs(orig.opacity - match.opacity) > 0.02f) {
                    geomOk = false
                    checks.add("Opacity mismatch on '${orig.name}'")
                }
                if (orig.blendMode != match.blendMode && (format == ExportFormat.PSD || format == ExportFormat.PSB)) {
                    geomOk = false
                    checks.add("Blend mode mismatch on '${orig.name}'")
                }
            }
            if (geomOk) checks.add("Geometry, opacity & blend modes matched cleanly")
            RoundTripReport(geomOk && parsed.layers.isNotEmpty(), if (geomOk) "PASS" else "WARN", checks)
        } catch (t: Throwable) {
            checks.add("Error: ${t.message}")
            RoundTripReport(false, "FAIL: ${t.message}", checks)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    // =========================================================================
    // PATH & STREAM HELPERS
    // =========================================================================

    private fun buildTextLayerOutlinePath(layer: TextLayer): Path {
        val typeface = FontManager.resolveTypeface(layer.fontKey, layer.isBold, layer.isItalic)
        val rawText = layer.text.ifEmpty { " " }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = layer.fontSize
            isUnderlineText = layer.isUnderline
            isStrikeThruText = layer.isStrikethrough
            letterSpacing = if (CanvasRenderer.isCursiveRtlScript(rawText)) 0f else layer.letterSpacing
            textScaleX = layer.horizontalScale
        }
        val availW = (layer.width - layer.paddingH * 2f - layer.indentLeft - layer.indentRight).roundToInt().coerceAtLeast(32)
        val layoutAlign = CanvasRenderer.resolveStaticLayoutAlignment(rawText, layer.alignment)
        val layout = StaticLayout.Builder.obtain(rawText, 0, rawText.length, paint, availW)
            .setAlignment(layoutAlign)
            .setLineSpacing(0f, layer.lineSpacing)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(true)
            .build()
        val combined = Path()
        val linePath = Path()
        val ox = -layer.width / 2f + layer.paddingH + layer.indentLeft
        val oy = -layout.height / 2f - layer.baselineShift
        for (i in 0 until layout.lineCount) {
            val s = layout.getLineStart(i); val e = layout.getLineEnd(i)
            val str = rawText.substring(s, e).trimEnd('\n', '\r')
            if (str.isEmpty()) continue
            linePath.reset()
            paint.getTextPath(str, 0, str.length, ox + layout.getLineLeft(i), oy + layout.getLineBaseline(i), linePath)
            combined.addPath(linePath)
        }
        return combined
    }

    private fun buildBezierLayerPath(layer: BezierLayer): Path {
        val hw = layer.width / 2f; val hh = layer.height / 2f
        fun nx(v: Float) = -hw + v * layer.width
        fun ny(v: Float) = -hh + v * layer.height
        val path = Path()
        val nodes = layer.nodes
        if (nodes.size < 2) return path
        path.moveTo(nx(nodes[0].x), ny(nodes[0].y))
        for (i in 1 until nodes.size) {
            val prev = nodes[i - 1]; val cur = nodes[i]
            path.cubicTo(nx(prev.c2x), ny(prev.c2y), nx(cur.c1x), ny(cur.c1y), nx(cur.x), ny(cur.y))
        }
        if (layer.isClosed && nodes.size >= 3) {
            val last = nodes.last(); val first = nodes.first()
            path.cubicTo(nx(last.c2x), ny(last.c2y), nx(first.c1x), ny(first.c1y), nx(first.x), ny(first.y))
            path.close()
        }
        return path
    }

    private fun appendAndroidPathEps(sb: StringBuilder, path: Path, fillColor: Int?, stroke: StrokeConfig?, useEvenOdd: Boolean = false) {
        if (path.isEmpty) return
        val cmds = extractPathCommands(path, isPdf = false)
        if (fillColor != null && ((fillColor ushr 24) and 0xFF) > 0) {
            sb.append(cmds)
            sb.append("${psRgb(fillColor)} setrgbcolor ${if (useEvenOdd) "eofill" else "fill"}\n")
        }
        if (stroke != null && stroke.enabled && stroke.width > 0f) {
            sb.append(cmds)
            sb.append("${psRgb(stroke.color)} setrgbcolor ${fmt(stroke.width)} setlinewidth 1 setlinecap 1 setlinejoin stroke\n")
        }
    }

    private fun appendAndroidPathPdf(sb: StringBuilder, path: Path, fillColor: Int?, stroke: StrokeConfig?, useEvenOdd: Boolean = false) {
        if (path.isEmpty) return
        val cmds = extractPathCommands(path, isPdf = true)
        val hasFill = fillColor != null && ((fillColor ushr 24) and 0xFF) > 0
        val hasStroke = stroke != null && stroke.enabled && stroke.width > 0f
        if (hasFill && hasStroke && stroke != null) {
            sb.append("${psRgb(fillColor ?: 0)} rg ${psRgb(stroke.color)} RG ${fmt(stroke.width)} w 1 J 1 j\n$cmds${if (useEvenOdd) "B*\n" else "B\n"}")
        } else if (hasFill) {
            sb.append("${psRgb(fillColor ?: 0)} rg\n$cmds${if (useEvenOdd) "f*\n" else "f\n"}")
        } else if (hasStroke && stroke != null) {
            sb.append("${psRgb(stroke.color)} RG ${fmt(stroke.width)} w 1 J 1 j\n$cmds" + "S\n")
        }
    }

    private fun extractPathCommands(path: Path, isPdf: Boolean): String {
        val sb = StringBuilder(if (isPdf) "" else "newpath\n")
        val mv = if (isPdf) "m" else "moveto"
        val ln = if (isPdf) "l" else "lineto"
        val cu = if (isPdf) "c" else "curveto"
        val cl = if (isPdf) "h" else "closepath"

        if (Build.VERSION.SDK_INT >= 34) {
            val iter = path.getPathIterator()
            val pts = FloatArray(8)
            while (iter.hasNext()) {
                when (iter.next(pts, 0)) {
                    PathIterator.VERB_MOVE -> sb.append("${fmt(pts[0])} ${fmt(pts[1])} $mv\n")
                    PathIterator.VERB_LINE -> sb.append("${fmt(pts[2])} ${fmt(pts[3])} $ln\n")
                    PathIterator.VERB_QUAD -> {
                        val cx1 = pts[0] + (2f / 3f) * (pts[2] - pts[0])
                        val cy1 = pts[1] + (2f / 3f) * (pts[3] - pts[1])
                        val cx2 = pts[4] + (2f / 3f) * (pts[2] - pts[4])
                        val cy2 = pts[5] + (2f / 3f) * (pts[3] - pts[5])
                        sb.append("${fmt(cx1)} ${fmt(cy1)} ${fmt(cx2)} ${fmt(cy2)} ${fmt(pts[4])} ${fmt(pts[5])} $cu\n")
                    }
                    PathIterator.VERB_CONIC -> {
                        val w = if (pts[6].isFinite() && pts[6] >= 0f) pts[6] else 0.70710678f
                        val a = (4f * w) / (3f * (1f + w))
                        val cx1 = pts[0] + a * (pts[2] - pts[0])
                        val cy1 = pts[1] + a * (pts[3] - pts[1])
                        val cx2 = pts[4] + a * (pts[2] - pts[4])
                        val cy2 = pts[5] + a * (pts[3] - pts[5])
                        sb.append("${fmt(cx1)} ${fmt(cy1)} ${fmt(cx2)} ${fmt(cy2)} ${fmt(pts[4])} ${fmt(pts[5])} $cu\n")
                    }
                    PathIterator.VERB_CUBIC -> {
                        sb.append("${fmt(pts[2])} ${fmt(pts[3])} ${fmt(pts[4])} ${fmt(pts[5])} ${fmt(pts[6])} ${fmt(pts[7])} $cu\n")
                    }
                    PathIterator.VERB_CLOSE -> sb.append("$cl\n")
                    PathIterator.VERB_DONE -> Unit
                    else -> Unit
                }
            }
        } else {
            val pm = PathMeasure(path, false)
            val pos = FloatArray(2)
            do {
                val len = pm.length
                if (len <= 0.1f) continue
                val steps = (len / 0.9f).roundToInt().coerceIn(4, 160)
                for (i in 0..steps) {
                    if (pm.getPosTan((i.toFloat() / steps) * len, pos, null)) {
                        sb.append("${fmt(pos[0])} ${fmt(pos[1])} ${if (i == 0) mv else ln}\n")
                    }
                }
                if (pm.isClosed) sb.append("$cl\n")
            } while (pm.nextContour())
        }
        return sb.toString()
    }

    private fun deflateBytes(input: ByteArray): ByteArray {
        val def = Deflater(Deflater.BEST_SPEED)
        def.setInput(input)
        def.finish()
        val out = ByteArrayOutputStream(input.size / 2 + 64)
        val buf = ByteArray(16384)
        while (!def.finished()) {
            val count = def.deflate(buf)
            if (count > 0) out.write(buf, 0, count) else break
        }
        def.end()
        return out.toByteArray()
    }

    private fun psRgb(color: Int): String {
        val r = ((color ushr 16) and 0xFF) / 255f
        val g = ((color ushr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        return String.format(Locale.US, "%.3f %.3f %.3f", r, g, b)
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", if (v.isFinite()) v else 0f)
    private fun fmt3(v: Float): String = String.format(Locale.US, "%.3f", if (v.isFinite()) v else 0f)
}
