package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.NightRedExtendedColors

/**
 * Pure-Kotlin, 100% offline ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level L, Versions 1–9)
 * and crisp Compose Canvas renderer. Respects Night-Red luminance caps automatically.
 */
@Composable
fun QrMatrixCanvas(
    payload: String,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val nightRed = colors == NightRedExtendedColors
    val matrix = remember(payload) { TacticalQrEncoder.encode(payload) }

    // High-contrast quiet zone card; Night-Red uses luminance-safe crimson surface so dark vision stays intact
    val cardBg = if (nightRed) colors.primary else Color(0xFFF3EFE6)
    val moduleFg = if (nightRed) Color(0xFF0A0202) else Color(0xFF07090B)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(AegisShapes.BentoTile)
            .background(cardBg)
            .border(1.5.dp, colors.outlineHighlight, AegisShapes.BentoTile)
            .padding(14.dp)
            .testTag("qr_matrix_canvas"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val n = matrix.size
            if (n <= 0) return@Canvas
            val quiet = 2
            val totalModules = n + quiet * 2
            val cellSize = size.minDimension / totalModules.toFloat()
            val offsetX = (size.width - cellSize * totalModules) / 2f
            val offsetY = (size.height - cellSize * totalModules) / 2f
            val corner = CornerRadius(cellSize * 0.14f, cellSize * 0.14f)

            for (row in 0 until n) {
                for (col in 0 until n) {
                    if (matrix[row][col]) {
                        drawRoundRect(
                            color = moduleFg,
                            topLeft = Offset(
                                offsetX + (col + quiet) * cellSize,
                                offsetY + (row + quiet) * cellSize,
                            ),
                            size = Size(cellSize + 0.35f, cellSize + 0.35f),
                            cornerRadius = corner,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Minimal, zero-dependency QR Code Version 1–9 encoder (Byte mode, ECC Level L, Mask 0).
 */
internal object TacticalQrEncoder {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val blocks: Int,
        val ecPerBlock: Int,
        val alignments: IntArray,
        val versionBits: Int,
    )

    // Standard ISO/IEC 18004 Level L specifications for Versions 1..9
    private val SPECS = listOf(
        VersionSpec(1, 21, 19, 1, 7, intArrayOf(), 0),
        VersionSpec(2, 25, 34, 1, 10, intArrayOf(6, 18), 0),
        VersionSpec(3, 29, 55, 1, 15, intArrayOf(6, 22), 0),
        VersionSpec(4, 33, 80, 1, 20, intArrayOf(6, 26), 0),
        VersionSpec(5, 37, 108, 1, 26, intArrayOf(6, 30), 0),
        VersionSpec(6, 41, 136, 2, 18, intArrayOf(6, 34), 0),
        VersionSpec(7, 45, 156, 2, 20, intArrayOf(6, 22, 38), 0x07C94),
        VersionSpec(8, 49, 194, 2, 24, intArrayOf(6, 24, 42), 0x085BC),
        VersionSpec(9, 53, 232, 2, 30, intArrayOf(6, 26, 46), 0x09A99),
    )

    // Format info for ECC Level L (01) + Mask 0 (000): BCH(15,5) ^ 0x5412 = 0x77C4
    private const val FORMAT_L_MASK0 = 0x77C4

    fun encode(text: String): Array<BooleanArray> {
        val rawBytes = text.toByteArray(Charsets.UTF_8)
        // Truncate safely if payload exceeds Version 9 Level L capacity (230 bytes)
        val payload = if (rawBytes.size > 230) rawBytes.copyOf(230) else rawBytes
        val spec = SPECS.firstOrNull { payload.size <= it.dataCodewords - 2 } ?: SPECS.last()

        val dataCodewords = buildDataCodewords(payload, spec.dataCodewords)
        val finalStream = interleaveWithReedSolomon(dataCodewords, spec)
        return renderMatrix(finalStream, spec)
    }

    private fun buildDataCodewords(payload: ByteArray, capacity: Int): ByteArray {
        val bits = ArrayList<Boolean>(capacity * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add(((value ushr i) and 1) == 1)
            }
        }
        // Byte mode indicator (0100) + 8-bit character count (valid for Versions 1..9)
        appendBits(0b0100, 4)
        appendBits(payload.size, 8)
        for (b in payload) {
            appendBits(b.toInt() and 0xFF, 8)
        }
        val maxBits = capacity * 8
        val terminator = minOf(4, maxBits - bits.size)
        repeat(terminator) { bits.add(false) }
        while (bits.size % 8 != 0) bits.add(false)

        val out = ByteArray(capacity)
        var idx = 0
        var i = 0
        while (i < bits.size && idx < capacity) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or if (bits[i + b]) 1 else 0
            }
            out[idx++] = v.toByte()
            i += 8
        }
        var padIdx = 0
        while (idx < capacity) {
            out[idx++] = if (padIdx % 2 == 0) 0xEC.toByte() else 0x11.toByte()
            padIdx++
        }
        return out
    }

    private fun interleaveWithReedSolomon(data: ByteArray, spec: VersionSpec): ByteArray {
        val blockSize = spec.dataCodewords / spec.blocks
        val dataBlocks = Array(spec.blocks) { b ->
            data.copyOfRange(b * blockSize, (b + 1) * blockSize)
        }
        val gen = rsGeneratorPoly(spec.ecPerBlock)
        val ecBlocks = Array(spec.blocks) { b ->
            rsRemainder(dataBlocks[b], gen)
        }
        val out = ByteArray(spec.dataCodewords + spec.blocks * spec.ecPerBlock)
        var pos = 0
        for (i in 0 until blockSize) {
            for (b in 0 until spec.blocks) {
                out[pos++] = dataBlocks[b][i]
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.blocks) {
                out[pos++] = ecBlocks[b][i]
            }
        }
        return out
    }

    private fun gfMul(a: Int, b: Int): Int {
        var x = a
        var y = b
        var r = 0
        while (y > 0) {
            if ((y and 1) != 0) r = r xor x
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11D
            y = y ushr 1
        }
        return r
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        var root = 1
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
            }
            poly = next
            root = gfMul(root, 2)
        }
        return poly
    }

    private fun rsRemainder(data: ByteArray, gen: IntArray): ByteArray {
        val ecLen = gen.size - 1
        val rem = IntArray(ecLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            for (j in 0 until ecLen) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return ByteArray(ecLen) { rem[it].toByte() }
    }

    private fun renderMatrix(codewords: ByteArray, spec: VersionSpec): Array<BooleanArray> {
        val n = spec.size
        val modules = Array(n) { BooleanArray(n) }
        val reserved = Array(n) { BooleanArray(n) }

        fun setFunction(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until n && c in 0 until n) {
                modules[r][c] = dark
                reserved[r][c] = true
            }
        }

        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = top + dr
                    val c = left + dc
                    if (r !in 0 until n || c !in 0 until n) continue
                    val dark = dr in 0..6 && dc in 0..6 && (
                        dr == 0 || dr == 6 || dc == 0 || dc == 6 ||
                            (dr in 2..4 && dc in 2..4)
                        )
                    setFunction(r, c, dark)
                }
            }
        }

        // 3 Finder Patterns
        drawFinder(0, 0)
        drawFinder(0, n - 7)
        drawFinder(n - 7, 0)

        // Alignment Patterns
        for (ar in spec.alignments) {
            for (ac in spec.alignments) {
                val overlapsFinder = (ar <= 8 && ac <= 8) ||
                    (ar <= 8 && ac >= n - 9) ||
                    (ar >= n - 9 && ac <= 8)
                if (overlapsFinder) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
                        setFunction(ar + dr, ac + dc, dist != 1)
                    }
                }
            }
        }

        // Timing Patterns
        for (i in 8 until n - 8) {
            val dark = i % 2 == 0
            if (!reserved[6][i]) setFunction(6, i, dark)
            if (!reserved[i][6]) setFunction(i, 6, dark)
        }

        // Reserve Format Info Areas + Dark Module
        for (i in 0..8) {
            if (i != 6) {
                if (!reserved[8][i]) setFunction(8, i, false)
                if (!reserved[i][8]) setFunction(i, 8, false)
            }
        }
        for (i in n - 8 until n) {
            if (!reserved[8][i]) setFunction(8, i, false)
            if (!reserved[i][8]) setFunction(i, 8, false)
        }
        setFunction(n - 8, 8, true)

        // Version Info Blocks (Versions 7..9)
        if (spec.version >= 7) {
            val vBits = spec.versionBits
            for (i in 0 until 18) {
                val dark = ((vBits ushr i) and 1) == 1
                val a = n - 11 + (i % 3)
                val b = i / 3
                setFunction(b, a, dark)
                setFunction(a, b, dark)
            }
        }

        // Place Data Bits in standard 2-column zigzag + apply Mask 0 ((row + col) % 2 == 0)
        var bitIndex = 0
        val totalBits = codewords.size * 8
        var upward = true
        var col = n - 1
        while (col > 0) {
            if (col == 6) col-- // Skip vertical timing column
            for (step in 0 until n) {
                val row = if (upward) n - 1 - step else step
                for (dx in 0..1) {
                    val c = col - dx
                    if (!reserved[row][c]) {
                        val rawBit = if (bitIndex < totalBits) {
                            val byteVal = codewords[bitIndex / 8].toInt() and 0xFF
                            ((byteVal ushr (7 - (bitIndex % 8))) and 1) == 1
                        } else {
                            false
                        }
                        bitIndex++
                        val maskBit = (row + c) % 2 == 0
                        modules[row][c] = rawBit xor maskBit
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Write Format Bits (ECC L, Mask 0)
        val fmt = FORMAT_L_MASK0
        // Copy 1: around top-left finder
        for (i in 0..5) modules[8][i] = ((fmt ushr (14 - i)) and 1) == 1
        modules[8][7] = ((fmt ushr 8) and 1) == 1
        modules[8][8] = ((fmt ushr 7) and 1) == 1
        modules[7][8] = ((fmt ushr 6) and 1) == 1
        for (i in 0..5) modules[5 - i][8] = ((fmt ushr (5 - i)) and 1) == 1
        // Copy 2: bottom-left & top-right
        for (i in 0..6) modules[n - 1 - i][8] = ((fmt ushr (14 - i)) and 1) == 1
        for (i in 0..7) modules[8][n - 8 + i] = ((fmt ushr (7 - i)) and 1) == 1

        return modules
    }
}
