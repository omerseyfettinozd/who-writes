package io.whowrites.qr

import kotlin.math.abs

/**
 * Immutable QR code bit matrix produced by [QrEncoder].
 * `get(x, y)` is `true` for a dark module, `false` for a light module, with `0 <= x, y < size`.
 */
data class QrMatrix(
    val version: Int,
    val size: Int,
    val mask: Int,
    val modules: BooleanArray,
) {
    operator fun get(x: Int, y: Int): Boolean = modules[y * size + x]

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QrMatrix) return false
        return version == other.version &&
            size == other.size &&
            mask == other.mask &&
            modules.contentEquals(other.modules)
    }

    override fun hashCode(): Int {
        var result = version
        result = 31 * result + size
        result = 31 * result + mask
        result = 31 * result + modules.contentHashCode()
        return result
    }
}

/**
 * Pure Kotlin ISO/IEC 18004 QR code encoder (Byte mode, Error Correction Level M, Versions 1–40).
 */
object QrEncoder {

    private const val MODE_BYTE = 0b0100
    private const val EC_LEVEL_M_FORMAT_BITS = 0b00 // L=01, M=00, Q=11, H=10

    // ISO/IEC 18004 Table 9 — EC codewords per block for Error Correction Level M (index = version 1..40).
    internal val EC_CODEWORDS_PER_BLOCK_M = intArrayOf(
        -1,
        10, 16, 26, 18, 24, 16, 18, 22, 22, 26,
        30, 22, 22, 24, 24, 28, 28, 26, 26, 26,
        26, 28, 28, 28, 28, 28, 28, 28, 28, 28,
        28, 28, 28, 28, 28, 28, 28, 28, 28, 28,
    )

    // ISO/IEC 18004 Table 9 — Number of EC blocks for Error Correction Level M (index = version 1..40).
    internal val NUM_EC_BLOCKS_M = intArrayOf(
        -1,
        1, 1, 1, 2, 2, 4, 4, 4, 5, 5,
        5, 8, 9, 9, 10, 10, 11, 13, 14, 16,
        17, 17, 18, 20, 21, 23, 25, 26, 28, 29,
        31, 33, 35, 37, 38, 40, 43, 45, 47, 49,
    )

    fun encode(text: String): QrMatrix = encodeBytes(text.encodeToByteArray())

    fun encodeBytes(data: ByteArray): QrMatrix {
        val version = selectVersion(data.size)
        val size = version * 4 + 17

        val dataCodewords = buildDataCodewords(data, version)
        val allCodewords = addEccAndInterleave(dataCodewords, version)

        val isFunction = BooleanArray(size * size)
        val baseModules = BooleanArray(size * size)
        drawFunctionPatterns(baseModules, isFunction, version, size)
        drawCodewords(baseModules, isFunction, allCodewords, size)

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestModules = BooleanArray(size * size)

        for (mask in 0..7) {
            val candidate = baseModules.copyOf()
            applyMask(candidate, isFunction, mask, size)
            drawFormatBits(candidate, mask, size)
            val penalty = computePenaltyScore(candidate, size)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestModules = candidate
            }
        }

        return QrMatrix(
            version = version,
            size = size,
            mask = bestMask,
            modules = bestModules,
        )
    }

    internal fun rawDataModuleCount(version: Int): Int {
        var result = (16 * version + 128) * version + 64
        if (version >= 2) {
            val numAlign = version / 7 + 2
            result -= (25 * numAlign - 10) * numAlign - 55
            if (version >= 7) {
                result -= 36
            }
        }
        return result
    }

    internal fun dataCodewordCountM(version: Int): Int {
        val totalCodewords = rawDataModuleCount(version) / 8
        return totalCodewords - EC_CODEWORDS_PER_BLOCK_M[version] * NUM_EC_BLOCKS_M[version]
    }

    internal fun charCountBitLength(version: Int): Int = if (version <= 9) 8 else 16

    internal fun byteCapacityM(version: Int): Int {
        val dataBits = dataCodewordCountM(version) * 8
        val headerBits = 4 + charCountBitLength(version)
        return (dataBits - headerBits) / 8
    }

    internal fun selectVersion(byteLength: Int): Int {
        for (v in 1..40) {
            if (byteLength <= byteCapacityM(v)) {
                return v
            }
        }
        throw IllegalArgumentException("Data length $byteLength exceeds QR Version 40-M capacity (${byteCapacityM(40)} bytes)")
    }

    private fun buildDataCodewords(data: ByteArray, version: Int): ByteArray {
        val capacityCodewords = dataCodewordCountM(version)
        val capacityBits = capacityCodewords * 8
        val bits = BitBuffer()

        bits.appendBits(MODE_BYTE, 4)
        bits.appendBits(data.size, charCountBitLength(version))
        for (b in data) {
            bits.appendBits(b.toInt() and 0xFF, 8)
        }

        val terminatorLen = minOf(4, capacityBits - bits.bitLength)
        bits.appendBits(0, terminatorLen)

        val padToByte = (8 - (bits.bitLength % 8)) % 8
        bits.appendBits(0, padToByte)

        var padByte = 0xEC
        while (bits.bitLength < capacityBits) {
            bits.appendBits(padByte, 8)
            padByte = padByte xor (0xEC xor 0x11)
        }

        return bits.toByteArray()
    }

    private fun addEccAndInterleave(data: ByteArray, version: Int): ByteArray {
        val numBlocks = NUM_EC_BLOCKS_M[version]
        val blockEccLen = EC_CODEWORDS_PER_BLOCK_M[version]
        val rawCodewords = rawDataModuleCount(version) / 8
        val numShortBlocks = numBlocks - rawCodewords % numBlocks
        val shortBlockLen = rawCodewords / numBlocks

        val rsDivisor = reedSolomonComputeDivisor(blockEccLen)
        val blocks = ArrayList<ByteArray>(numBlocks)
        var offset = 0
        for (i in 0 until numBlocks) {
            val dataLen = shortBlockLen - blockEccLen + if (i < numShortBlocks) 0 else 1
            val dat = data.copyOfRange(offset, offset + dataLen)
            offset += dataLen
            val ecc = reedSolomonComputeRemainder(dat, rsDivisor)
            val block = ByteArray(shortBlockLen + 1)
            dat.copyInto(block, 0)
            ecc.copyInto(block, dataLen)
            blocks.add(block)
        }

        val result = ByteArray(rawCodewords)
        var outIdx = 0
        val maxDataLen = shortBlockLen - blockEccLen + 1
        for (i in 0 until maxDataLen) {
            for (j in 0 until numBlocks) {
                if (i == shortBlockLen - blockEccLen && j < numShortBlocks) continue
                result[outIdx++] = blocks[j][i]
            }
        }
        for (i in 0 until blockEccLen) {
            for (j in 0 until numBlocks) {
                val dataLen = shortBlockLen - blockEccLen + if (j < numShortBlocks) 0 else 1
                result[outIdx++] = blocks[j][dataLen + i]
            }
        }
        return result
    }

    internal fun reedSolomonComputeDivisor(degree: Int): ByteArray {
        val result = ByteArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = gfMultiply(result[j].toInt() and 0xFF, root).toByte()
                if (j + 1 < degree) {
                    result[j] = (result[j].toInt() xor (result[j + 1].toInt() and 0xFF)).toByte()
                }
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    internal fun reedSolomonComputeRemainder(data: ByteArray, divisor: ByteArray): ByteArray {
        val result = ByteArray(divisor.size)
        for (b in data) {
            val factor = (b.toInt() xor result[0].toInt()) and 0xFF
            result.copyInto(result, destinationOffset = 0, startIndex = 1, endIndex = result.size)
            result[result.size - 1] = 0
            for (i in divisor.indices) {
                result[i] = (result[i].toInt() xor gfMultiply(divisor[i].toInt() and 0xFF, factor)).toByte()
            }
        }
        return result
    }

    internal fun gfMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    internal fun alignmentPatternPositions(version: Int): IntArray {
        if (version == 1) return IntArray(0)
        val numAlign = version / 7 + 2
        val step = if (version == 32) {
            26
        } else {
            ((version * 4 + numAlign * 2 + 1) / (numAlign * 2 - 2)) * 2
        }
        val result = IntArray(numAlign)
        result[0] = 6
        var pos = version * 4 + 10 // size - 7
        for (i in numAlign - 1 downTo 1) {
            result[i] = pos
            pos -= step
        }
        return result
    }

    private fun setFunctionModule(
        modules: BooleanArray,
        isFunction: BooleanArray,
        size: Int,
        x: Int,
        y: Int,
        isDark: Boolean,
    ) {
        val idx = y * size + x
        modules[idx] = isDark
        isFunction[idx] = true
    }

    private fun drawFunctionPatterns(
        modules: BooleanArray,
        isFunction: BooleanArray,
        version: Int,
        size: Int,
    ) {
        // Timing patterns
        for (i in 0 until size) {
            setFunctionModule(modules, isFunction, size, 6, i, i % 2 == 0)
            setFunctionModule(modules, isFunction, size, i, 6, i % 2 == 0)
        }

        // Three finder patterns + separators
        drawFinderPattern(modules, isFunction, size, 3, 3)
        drawFinderPattern(modules, isFunction, size, size - 4, 3)
        drawFinderPattern(modules, isFunction, size, 3, size - 4)

        // Alignment patterns
        val alignPos = alignmentPatternPositions(version)
        val numAlign = alignPos.size
        for (i in 0 until numAlign) {
            for (j in 0 until numAlign) {
                if ((i == 0 && j == 0) || (i == 0 && j == numAlign - 1) || (i == numAlign - 1 && j == 0)) {
                    continue
                }
                drawAlignmentPattern(modules, isFunction, size, alignPos[i], alignPos[j])
            }
        }

        // Reserve format info strips (filled later per mask) and dark module
        drawFormatBits(modules, mask = 0, size = size, markFunction = isFunction)

        // Version info (versions 7..40)
        if (version >= 7) {
            drawVersionBits(modules, isFunction, version, size)
        }
    }

    private fun drawFinderPattern(
        modules: BooleanArray,
        isFunction: BooleanArray,
        size: Int,
        cx: Int,
        cy: Int,
    ) {
        for (dy in -4..4) {
            for (dx in -4..4) {
                val xx = cx + dx
                val yy = cy + dy
                if (xx in 0 until size && yy in 0 until size) {
                    val dist = maxOf(abs(dx), abs(dy))
                    val dark = dist != 2 && dist != 4
                    setFunctionModule(modules, isFunction, size, xx, yy, dark)
                }
            }
        }
    }

    private fun drawAlignmentPattern(
        modules: BooleanArray,
        isFunction: BooleanArray,
        size: Int,
        cx: Int,
        cy: Int,
    ) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                val dist = maxOf(abs(dx), abs(dy))
                setFunctionModule(modules, isFunction, size, cx + dx, cy + dy, dist != 1)
            }
        }
    }

    internal fun formatInfoBits(mask: Int): Int {
        val data = (EC_LEVEL_M_FORMAT_BITS shl 3) or (mask and 0b111)
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        return ((data shl 10) or rem) xor 0x5412
    }

    private fun drawFormatBits(
        modules: BooleanArray,
        mask: Int,
        size: Int,
        markFunction: BooleanArray? = null,
    ) {
        val bits = formatInfoBits(mask)
        fun put(x: Int, y: Int, dark: Boolean) {
            val idx = y * size + x
            modules[idx] = dark
            if (markFunction != null) markFunction[idx] = true
        }

        // First copy around top-left finder
        for (i in 0..5) put(8, i, ((bits ushr i) and 1) != 0)
        put(8, 7, ((bits ushr 6) and 1) != 0)
        put(8, 8, ((bits ushr 7) and 1) != 0)
        put(7, 8, ((bits ushr 8) and 1) != 0)
        for (i in 9..14) put(14 - i, 8, ((bits ushr i) and 1) != 0)

        // Second copy along top-right and bottom-left finders
        for (i in 0..7) put(size - 1 - i, 8, ((bits ushr i) and 1) != 0)
        for (i in 8..14) put(8, size - 15 + i, ((bits ushr i) and 1) != 0)

        // Fixed dark module
        put(8, size - 8, true)
    }

    internal fun versionInfoBits(version: Int): Int {
        var rem = version
        repeat(12) {
            rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
        }
        return (version shl 12) or rem
    }

    private fun drawVersionBits(
        modules: BooleanArray,
        isFunction: BooleanArray,
        version: Int,
        size: Int,
    ) {
        val bits = versionInfoBits(version)
        for (i in 0 until 18) {
            val dark = ((bits ushr i) and 1) != 0
            val a = size - 11 + i % 3
            val b = i / 3
            setFunctionModule(modules, isFunction, size, a, b, dark)
            setFunctionModule(modules, isFunction, size, b, a, dark)
        }
    }

    private fun drawCodewords(
        modules: BooleanArray,
        isFunction: BooleanArray,
        data: ByteArray,
        size: Int,
    ) {
        var bitIdx = 0
        val totalBits = data.size * 8
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                val upward = ((right + 1) and 2) == 0
                val y = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    val idx = y * size + x
                    if (!isFunction[idx]) {
                        val dark = if (bitIdx < totalBits) {
                            ((data[bitIdx ushr 3].toInt() ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else {
                            false
                        }
                        modules[idx] = dark
                        bitIdx++
                    }
                }
            }
            right -= 2
        }
    }

    internal fun maskBit(mask: Int, x: Int, y: Int): Boolean = when (mask) {
        0 -> (x + y) % 2 == 0
        1 -> y % 2 == 0
        2 -> x % 3 == 0
        3 -> (x + y) % 3 == 0
        4 -> (x / 3 + y / 2) % 2 == 0
        5 -> (x * y) % 2 + (x * y) % 3 == 0
        6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
        7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
        else -> throw IllegalArgumentException("Invalid QR mask $mask")
    }

    private fun applyMask(
        modules: BooleanArray,
        isFunction: BooleanArray,
        mask: Int,
        size: Int,
    ) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (!isFunction[idx] && maskBit(mask, x, y)) {
                    modules[idx] = !modules[idx]
                }
            }
        }
    }

    private fun computePenaltyScore(modules: BooleanArray, size: Int): Int {
        var penalty = 0

        // N1: Adjacent modules in row/col with same color (>= 5)
        for (y in 0 until size) {
            var runColor = modules[y * size]
            var runLen = 1
            for (x in 1 until size) {
                val color = modules[y * size + x]
                if (color == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = color
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (x in 0 until size) {
            var runColor = modules[x]
            var runLen = 1
            for (y in 1 until size) {
                val color = modules[y * size + x]
                if (color == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = color
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }

        // N2: 2x2 blocks of same color
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y * size + x]
                if (c == modules[y * size + x + 1] &&
                    c == modules[(y + 1) * size + x] &&
                    c == modules[(y + 1) * size + x + 1]
                ) {
                    penalty += 3
                }
            }
        }

        // N3: Finder-like 1:1:3:1:1 patterns preceded/followed by 4 light modules
        for (y in 0 until size) {
            var bits = 0
            for (x in 0 until size) {
                bits = ((bits shl 1) and 0x7FF) or (if (modules[y * size + x]) 1 else 0)
                if (x >= 10 && (bits == 0b10111010000 || bits == 0b00001011101)) {
                    penalty += 40
                }
            }
        }
        for (x in 0 until size) {
            var bits = 0
            for (y in 0 until size) {
                bits = ((bits shl 1) and 0x7FF) or (if (modules[y * size + x]) 1 else 0)
                if (y >= 10 && (bits == 0b10111010000 || bits == 0b00001011101)) {
                    penalty += 40
                }
            }
        }

        // N4: Proportion of dark modules deviating from 50% in 5% steps
        var darkCount = 0
        for (m in modules) {
            if (m) darkCount++
        }
        val total = size * size
        val k = (abs(darkCount * 20 - total * 10) + total - 1) / total - 1
        if (k > 0) {
            penalty += k * 10
        }

        return penalty
    }

    private class BitBuffer {
        private var bytes = ByteArray(64)
        var bitLength: Int = 0
            private set

        fun appendBits(value: Int, length: Int) {
            for (i in length - 1 downTo 0) {
                val byteIdx = bitLength ushr 3
                if (byteIdx >= bytes.size) {
                    bytes = bytes.copyOf(bytes.size * 2)
                }
                if (((value ushr i) and 1) != 0) {
                    bytes[byteIdx] = (bytes[byteIdx].toInt() or (1 shl (7 - (bitLength and 7)))).toByte()
                }
                bitLength++
            }
        }

        fun toByteArray(): ByteArray = bytes.copyOf((bitLength + 7) ushr 3)
    }
}
