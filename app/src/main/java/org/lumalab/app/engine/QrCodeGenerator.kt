package org.lumalab.app.engine

import android.graphics.Color
import org.lumalab.app.model.VectorLayer
import org.lumalab.app.model.VectorPathItem
import java.util.UUID

enum class QrPresetType(val label: String) {
    URL("Website URL"),
    WHATSAPP("WhatsApp"),
    UPI("UPI Pay"),
    PHONE("Phone"),
    LOCATION("Location"),
    TEXT("Plain Text")
}

/**
 * Pure-Kotlin ISO 18004 QR Code Matrix Encoder (Byte mode, ECC Level M, Versions 1..10)
 * generating razor-sharp SVG VectorLayer with optional rounded modules & clickable linkUrl!
 */
object QrCodeGenerator {

    fun buildPayload(
        type: QrPresetType,
        mainInput: String,
        extraName: String = "",
        extraAmount: String = "",
        extraMsg: String = ""
    ): Pair<String, String?> {
        val clean = mainInput.trim()
        return when (type) {
            QrPresetType.URL -> {
                val u = if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) clean else "https://$clean"
                u to u
            }
            QrPresetType.WHATSAPP -> {
                val digits = clean.filter { it.isDigit() }
                val u = if (extraMsg.isNotBlank()) {
                    "https://wa.me/$digits?text=${java.net.URLEncoder.encode(extraMsg.trim(), "UTF-8")}"
                } else {
                    "https://wa.me/$digits"
                }
                u to u
            }
            QrPresetType.UPI -> {
                val pa = clean
                val pn = java.net.URLEncoder.encode(extraName.trim().ifBlank { "Payee" }, "UTF-8")
                val amt = extraAmount.trim().toDoubleOrNull()?.let { "&am=${String.format(java.util.Locale.US, "%.2f", it)}" } ?: ""
                val u = "upi://pay?pa=$pa&pn=$pn$amt&cu=INR"
                u to null
            }
            QrPresetType.PHONE -> {
                val u = "tel:${clean.filter { it.isDigit() || it == '+' }}"
                u to u
            }
            QrPresetType.LOCATION -> {
                val u = if (clean.startsWith("http", true) || clean.startsWith("geo:", true)) clean
                else "https://maps.google.com/?q=${java.net.URLEncoder.encode(clean, "UTF-8")}"
                u to u
            }
            QrPresetType.TEXT -> clean to null
        }
    }

    fun generateVectorLayer(
        payload: String,
        fgColor: Int = Color.BLACK,
        bgColor: Int = Color.WHITE,
        roundedDots: Boolean = false,
        hasCenterLogoGap: Boolean = false,
        linkUrl: String? = null,
        canvasWidth: Int = 1080,
        canvasHeight: Int = 1080
    ): VectorLayer? {
        val matrix = encodeMatrix(payload.ifBlank { "https://github.com/shamil-ai/LumaLab" }) ?: return null
        val n = matrix.size
        val quiet = 2
        val total = n + quiet * 2
        val cell = 10f
        val dim = total * cell

        val bgPath = "M0,0 H$dim V$dim H0 Z"
        val fgBuilder = StringBuilder()

        val centerStart = n / 2 - (n / 7)
        val centerEnd = n / 2 + (n / 7)

        for (r in 0 until n) {
            for (c in 0 until n) {
                if (!matrix[r][c]) continue
                if (hasCenterLogoGap && r in centerStart..centerEnd && c in centerStart..centerEnd) continue
                val x = (c + quiet) * cell
                val y = (r + quiet) * cell
                val isFinder = (r < 7 && c < 7) || (r < 7 && c >= n - 7) || (r >= n - 7 && c < 7)
                if (roundedDots && !isFinder) {
                    val rad = cell * 0.44f
                    val cx = x + cell * 0.5f
                    val cy = y + cell * 0.5f
                    fgBuilder.append("M${cx - rad},$cy A$rad,$rad 0 1,0 ${cx + rad},$cy A$rad,$rad 0 1,0 ${cx - rad},$cy Z ")
                } else {
                    fgBuilder.append("M$x,$y h$cell v$cell h-$cell Z ")
                }
            }
        }

        val paths = ArrayList<VectorPathItem>(2)
        if (Color.alpha(bgColor) > 0) {
            paths.add(VectorPathItem(svgPathData = bgPath, fillColor = bgColor, useEvenOdd = false))
        }
        paths.add(VectorPathItem(svgPathData = fgBuilder.toString().trim(), fillColor = fgColor, useEvenOdd = false))

        val box = minOf(canvasWidth, canvasHeight) * 0.44f
        return VectorLayer(
            id = UUID.randomUUID().toString(),
            name = "QR Code",
            x = canvasWidth / 2f,
            y = canvasHeight / 2f,
            width = box,
            height = box,
            paths = paths,
            sourceWidth = dim,
            sourceHeight = dim,
            linkUrl = linkUrl
        )
    }

    // ---- Pure Kotlin QR Encoder (ECC Level M, Versions 1..10, Byte Mode) ----

    // Total codewords & ECC codewords per block & block count for ECC Level M (Versions 1..10)
    private val VERSION_PARAMS = arrayOf(
        intArrayOf(1, 16, 10, 1),   // V1: 16 data, 10 ecc, 1 block (max 14 bytes)
        intArrayOf(2, 28, 16, 1),   // V2: 28 data, 16 ecc, 1 block (max 26 bytes)
        intArrayOf(3, 44, 26, 1),   // V3: 44 data, 26 ecc, 1 block (max 42 bytes)
        intArrayOf(4, 64, 18, 2),   // V4: 32*2=64 data, 18*2=36 ecc, 2 blocks (max 62 bytes)
        intArrayOf(5, 86, 24, 2),   // V5: 43*2=86 data, 24*2=48 ecc, 2 blocks (max 84 bytes)
        intArrayOf(6, 108, 16, 4),  // V6: 27*4=108 data, 16*4=64 ecc, 4 blocks (max 106 bytes)
        intArrayOf(7, 124, 18, 4),  // V7: 31*4=124 data, 18*4=72 ecc, 4 blocks (max 122 bytes)
        intArrayOf(8, 152, 22, 4),  // V8: 2 blocks 38 + 2 blocks 38 = 152 data (approx uniform 4*38)
        intArrayOf(9, 180, 22, 5),  // V9: 36*5 approx
        intArrayOf(10, 213, 26, 5)
    )

    // Exact ECC M table: [version] -> (numBlocksG1, dataPerG1, numBlocksG2, dataPerG2, eccPerBlock)
    private val EXACT_M_TABLE = arrayOf(
        intArrayOf(1, 16, 0, 0, 10),
        intArrayOf(1, 28, 0, 0, 16),
        intArrayOf(1, 44, 0, 0, 26),
        intArrayOf(2, 32, 0, 0, 18),
        intArrayOf(2, 43, 0, 0, 24),
        intArrayOf(4, 27, 0, 0, 16),
        intArrayOf(4, 31, 0, 0, 18),
        intArrayOf(2, 38, 2, 39, 22),
        intArrayOf(3, 36, 2, 37, 22),
        intArrayOf(4, 43, 1, 44, 26)
    )

    private val ALIGN_POS = arrayOf(
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50)
    )

    fun encodeMatrix(text: String): Array<BooleanArray>? {
        val bytes = text.toByteArray(Charsets.UTF_8)
        var ver = -1
        for (v in 1..10) {
            val tbl = EXACT_M_TABLE[v - 1]
            val dataCapBytes = tbl[0] * tbl[1] + tbl[2] * tbl[3]
            val headerBits = 4 + (if (v < 10) 8 else 16)
            if (headerBits + bytes.size * 8 <= dataCapBytes * 8) {
                ver = v
                break
            }
        }
        if (ver < 0) return null

        val tbl = EXACT_M_TABLE[ver - 1]
        val g1Count = tbl[0]; val g1Data = tbl[1]
        val g2Count = tbl[2]; val g2Data = tbl[3]
        val eccLen = tbl[4]
        val totalData = g1Count * g1Data + g2Count * g2Data

        val bits = ArrayList<Int>(totalData * 8)
        fun pushBits(v: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((v ushr i) and 1)
        }
        pushBits(0b0100, 4) // Byte mode
        pushBits(bytes.size, if (ver < 10) 8 else 16)
        for (b in bytes) pushBits(b.toInt() and 0xFF, 8)
        val rem = totalData * 8 - bits.size
        pushBits(0, minOf(4, rem))
        while (bits.size % 8 != 0) bits.add(0)
        var padToggle = 0
        while (bits.size < totalData * 8) {
            pushBits(if (padToggle % 2 == 0) 0xEC else 0x11, 8)
            padToggle++
        }

        val dataBytes = IntArray(totalData) { i ->
            var v = 0
            for (b in 0..7) v = (v shl 1) or bits[i * 8 + b]
            v
        }

        // Split blocks + compute Reed-Solomon ECC
        val blocksData = ArrayList<IntArray>()
        val blocksEcc = ArrayList<IntArray>()
        var off = 0
        repeat(g1Count) {
            val blk = dataBytes.copyOfRange(off, off + g1Data)
            off += g1Data
            blocksData.add(blk)
            blocksEcc.add(rsComputeEcc(blk, eccLen))
        }
        repeat(g2Count) {
            val blk = dataBytes.copyOfRange(off, off + g2Data)
            off += g2Data
            blocksData.add(blk)
            blocksEcc.add(rsComputeEcc(blk, eccLen))
        }

        val interleaved = ArrayList<Int>(totalData + (g1Count + g2Count) * eccLen)
        val maxD = maxOf(g1Data, g2Data)
        for (i in 0 until maxD) {
            for (b in blocksData) if (i < b.size) interleaved.add(b[i])
        }
        for (i in 0 until eccLen) {
            for (e in blocksEcc) interleaved.add(e[i])
        }

        val size = 17 + ver * 4
        val mod = Array(size) { BooleanArray(size) }
        val isFunc = Array(size) { BooleanArray(size) }

        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                mod[r][c] = dark
                isFunc[r][c] = true
            }
        }

        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val rr = top + dr; val cc = left + dc
                    if (rr !in 0 until size || cc !in 0 until size) continue
                    val dark = dr in 0..6 && dc in 0..6 &&
                        (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr in 2..4 && dc in 2..4))
                    setFunc(rr, cc, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        for (i in 8 until size - 8) {
            setFunc(6, i, i % 2 == 0)
            setFunc(i, 6, i % 2 == 0)
        }
        setFunc(size - 8, 8, true) // Dark module

        // Alignment patterns
        val al = ALIGN_POS[ver - 1]
        for (r in al) {
            for (c in al) {
                if (isFunc[r][c]) continue
                for (dr in -2..2) for (dc in -2..2) {
                    val d = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
                    setFunc(r + dr, c + dc, d == 0 || d == 2)
                }
            }
        }

        // Reserve format info (and version info for ver >= 7)
        for (i in 0..8) {
            if (i != 6) {
                isFunc[8][i] = true
                isFunc[i][8] = true
            }
        }
        for (i in 0..7) {
            isFunc[8][size - 1 - i] = true
            isFunc[size - 1 - i][8] = true
        }
        if (ver >= 7) {
            for (i in 0..5) for (j in 0..2) {
                isFunc[i][size - 11 + j] = true
                isFunc[size - 11 + j][i] = true
            }
        }

        // Place data bits in zig-zag columns
        val allBits = IntArray(interleaved.size * 8)
        for (i in interleaved.indices) {
            val v = interleaved[i]
            for (b in 0..7) allBits[i * 8 + b] = (v ushr (7 - b)) and 1
        }
        var bitIdx = 0
        var dirUp = true
        var col = size - 1
        while (col > 0) {
            if (col == 6) col--
            for (step in 0 until size) {
                val r = if (dirUp) size - 1 - step else step
                for (dc in 0..1) {
                    val c = col - dc
                    if (!isFunc[r][c]) {
                        val bit = if (bitIdx < allBits.size) allBits[bitIdx++] == 1 else false
                        mod[r][c] = bit
                    }
                }
            }
            dirUp = !dirUp
            col -= 2
        }

        // Evaluate masks 0..7 and pick lowest penalty
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        for (m in 0..7) {
            val cand = Array(size) { r ->
                BooleanArray(size) { c ->
                    if (isFunc[r][c]) mod[r][c] else (mod[r][c] xor maskCond(m, r, c))
                }
            }
            applyFormatAndVersion(cand, size, ver, m)
            val pen = penaltyScore(cand, size)
            if (pen < bestPenalty) {
                bestPenalty = pen
                bestMask = m
            }
        }

        val finalMat = Array(size) { r ->
            BooleanArray(size) { c ->
                if (isFunc[r][c]) mod[r][c] else (mod[r][c] xor maskCond(bestMask, r, c))
            }
        }
        applyFormatAndVersion(finalMat, size, ver, bestMask)
        return finalMat
    }

    private fun maskCond(m: Int, r: Int, c: Int): Boolean = when (m) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> (r / 2 + c / 3) % 2 == 0
        5 -> (r * c) % 2 + (r * c) % 3 == 0
        6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0
        else -> ((r + c) % 2 + (r * c) % 3) % 2 == 0
    }

    private fun applyFormatAndVersion(mat: Array<BooleanArray>, size: Int, ver: Int, mask: Int) {
        // ECC Level M = 00
        val data = mask // (00 << 3) | mask
        var rem = data shl 10
        for (i in 4 downTo 0) {
            if (((rem ushr (i + 10)) and 1) != 0) rem = rem xor (0x537 shl i)
        }
        val bits = ((data shl 10) or rem) xor 0x5412
        for (i in 0..5) mat[8][i] = ((bits ushr (14 - i)) and 1) != 0
        mat[8][7] = ((bits ushr 8) and 1) != 0
        mat[8][8] = ((bits ushr 7) and 1) != 0
        mat[7][8] = ((bits ushr 6) and 1) != 0
        for (i in 0..5) mat[5 - i][8] = ((bits ushr i) and 1) != 0

        for (i in 0..6) mat[size - 1 - i][8] = ((bits ushr (14 - i)) and 1) != 0
        for (i in 0..7) mat[8][size - 8 + i] = ((bits ushr (7 - i)) and 1) != 0

        if (ver >= 7) {
            var vrem = ver shl 12
            for (i in 5 downTo 0) {
                if (((vrem ushr (i + 12)) and 1) != 0) vrem = vrem xor (0x1F25 shl i)
            }
            val vbits = (ver shl 12) or vrem
            for (i in 0..17) {
                val dark = ((vbits ushr i) and 1) != 0
                val a = i / 3; val b = i % 3
                mat[a][size - 11 + b] = dark
                mat[size - 11 + b][a] = dark
            }
        }
    }

    private fun penaltyScore(mat: Array<BooleanArray>, size: Int): Int {
        var score = 0
        for (r in 0 until size) {
            var run = 1
            for (c in 1 until size) {
                if (mat[r][c] == mat[r][c - 1]) run++ else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        for (c in 0 until size) {
            var run = 1
            for (r in 1 until size) {
                if (mat[r][c] == mat[r - 1][c]) run++ else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        for (r in 0 until size - 1) {
            for (c in 0 until size - 1) {
                val v = mat[r][c]
                if (v == mat[r][c + 1] && v == mat[r + 1][c] && v == mat[r + 1][c + 1]) score += 3
            }
        }
        return score
    }

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)
    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) GF_EXP[i] = GF_EXP[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun rsComputeEcc(data: IntArray, eccLen: Int): IntArray {
        var gen = intArrayOf(1)
        for (i in 0 until eccLen) {
            val next = IntArray(gen.size + 1)
            val root = GF_EXP[i]
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], root)
            }
            gen = next
        }
        val res = IntArray(eccLen)
        for (d in data) {
            val factor = d xor res[0]
            System.arraycopy(res, 1, res, 0, eccLen - 1)
            res[eccLen - 1] = 0
            for (j in 0 until eccLen) {
                res[j] = res[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return res
    }
}
