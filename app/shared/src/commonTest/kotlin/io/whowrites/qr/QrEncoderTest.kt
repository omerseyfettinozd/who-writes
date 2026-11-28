package io.whowrites.qr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QrEncoderTest {

    @Test
    fun formatInfoVectorsMatchIso18004LevelM() {
        // Standard ISO/IEC 18004 Annex C format info strings for EC Level M (00) + mask 0..7
        val expected = intArrayOf(
            0x5412,
            0x5125,
            0x5E7C,
            0x5B4B,
            0x45F9,
            0x40CE,
            0x4F97,
            0x4AA0,
        )
        for (mask in 0..7) {
            assertEquals(expected[mask], QrEncoder.formatInfoBits(mask), "Format bits mismatch for mask $mask")
        }
    }

    @Test
    fun versionInfoVectorMatchesIso18004() {
        // ISO/IEC 18004 Annex D: Version 7 = 0x07C94
        assertEquals(0x07C94, QrEncoder.versionInfoBits(7))
    }

    @Test
    fun capacitiesAreMonotonicAcrossVersions1To40() {
        assertEquals(14, QrEncoder.byteCapacityM(1))
        assertEquals(213, QrEncoder.byteCapacityM(10))
        assertEquals(251, QrEncoder.byteCapacityM(11))
        assertEquals(2331, QrEncoder.byteCapacityM(40))
        var prev = 0
        for (v in 1..40) {
            val cap = QrEncoder.byteCapacityM(v)
            assertTrue(cap > prev, "Version $v capacity $cap should exceed $prev")
            prev = cap
        }
    }

    @Test
    fun helloWorldVersion1LevelMRoundTrip() {
        val matrix = QrEncoder.encode("HELLO WORLD")
        assertEquals(1, matrix.version)
        assertEquals(21, matrix.size)
        verifyMatrixAndDecode(matrix, "HELLO WORLD")
    }

    @Test
    fun emptyAndTurkishUtf8RoundTrip() {
        val emptyMatrix = QrEncoder.encode("")
        assertEquals(1, emptyMatrix.version)
        verifyMatrixAndDecode(emptyMatrix, "")

        val turkish = "Merhaba dünya! ÇĞIİÖŞÜ çğıiöşü"
        val trMatrix = QrEncoder.encode(turkish)
        verifyMatrixAndDecode(trMatrix, turkish)
    }

    @Test
    fun whatsmeowLengthQrRoundTripAndVersionBits() {
        // Typical whatsmeow QR payload (~240 ASCII chars: ref,pubKey,identityKey,advKey)
        val whatsmeowQr = "2@" +
            "aBcDeFgHiJkLmNoPqRsTuVwXyZ0123456789+/=aBcDeFgHiJkLmNoPqRsTuVwXyZ0123456789+/=," +
            "K9mNpQrStUvWxYz0123456789+/AbCdEfGhIjKlMnOpQrStUvWxYz=," +
            "Q1w2E3r4T5y6U7i8O9p0A1s2D3f4G5h6J7k8L9z0X1c2V3b4N5m6==," +
            "ZzYyXxWwVvUuTtSsRrQqPpOoNnMmLlKkJjIiHhGgFfEeDdCcBbAa01=="
        assertTrue(whatsmeowQr.length in 230..250)

        val matrix = QrEncoder.encode(whatsmeowQr)
        assertEquals(11, matrix.version)
        assertEquals(61, matrix.size)
        verifyMatrixAndDecode(matrix, whatsmeowQr)
    }

    /**
     * Independent verifier that checks function patterns, format/version BCH bits,
     * unmasks the matrix, de-interleaves blocks, validates Reed-Solomon syndromes == 0,
     * and decodes the Byte-mode UTF-8 payload back to [expectedText].
     */
    private fun verifyMatrixAndDecode(matrix: QrMatrix, expectedText: String) {
        val size = matrix.size
        val version = matrix.version
        assertEquals(version * 4 + 17, size)

        // 1. Fixed dark module
        assertTrue(matrix[8, size - 8], "Fixed dark module missing")

        // 2. Three finder patterns (7x7)
        val finderCenters = listOf(3 to 3, size - 4 to 3, 3 to size - 4)
        for ((cx, cy) in finderCenters) {
            for (dy in -3..3) {
                for (dx in -3..3) {
                    val expectedDark = maxOf(abs(dx), abs(dy)) != 2
                    assertEquals(expectedDark, matrix[cx + dx, cy + dy], "Finder mismatch at (${cx + dx},${cy + dy})")
                }
            }
        }

        // 3. Timing patterns
        for (i in 8 until size - 8) {
            assertEquals(i % 2 == 0, matrix[6, i], "Vertical timing mismatch at y=$i")
            assertEquals(i % 2 == 0, matrix[i, 6], "Horizontal timing mismatch at x=$i")
        }

        // 4. Both format info copies match expected BCH bits for EC Level M and matrix.mask
        var copy1 = 0
        for (i in 0..5) if (matrix[8, i]) copy1 = copy1 or (1 shl i)
        if (matrix[8, 7]) copy1 = copy1 or (1 shl 6)
        if (matrix[8, 8]) copy1 = copy1 or (1 shl 7)
        if (matrix[7, 8]) copy1 = copy1 or (1 shl 8)
        for (i in 9..14) if (matrix[14 - i, 8]) copy1 = copy1 or (1 shl i)

        var copy2 = 0
        for (i in 0..7) if (matrix[size - 1 - i, 8]) copy2 = copy2 or (1 shl i)
        for (i in 8..14) if (matrix[8, size - 15 + i]) copy2 = copy2 or (1 shl i)

        val expectedFormat = QrEncoder.formatInfoBits(matrix.mask)
        assertEquals(expectedFormat, copy1, "Primary format info mismatch")
        assertEquals(expectedFormat, copy2, "Secondary format info mismatch")

        // 5. Version info bits for v >= 7
        if (version >= 7) {
            var vCopy1 = 0
            var vCopy2 = 0
            for (i in 0 until 18) {
                val a = size - 11 + i % 3
                val b = i / 3
                if (matrix[a, b]) vCopy1 = vCopy1 or (1 shl i)
                if (matrix[b, a]) vCopy2 = vCopy2 or (1 shl i)
            }
            val expectedVersion = QrEncoder.versionInfoBits(version)
            assertEquals(expectedVersion, vCopy1, "Top-right version info mismatch")
            assertEquals(expectedVersion, vCopy2, "Bottom-left version info mismatch")
        }

        // 6. Build function mask and extract unmasked codeword bytes
        val isFunction = buildFunctionMask(version, size)
        val rawCodewords = QrEncoder.rawDataModuleCount(version) / 8
        val extracted = ByteArray(rawCodewords)
        var bitIdx = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                val upward = ((right + 1) and 2) == 0
                val y = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    if (!isFunction[y * size + x]) {
                        val bit = matrix[x, y] xor QrEncoder.maskBit(matrix.mask, x, y)
                        if (bitIdx < rawCodewords * 8) {
                            if (bit) {
                                extracted[bitIdx ushr 3] =
                                    (extracted[bitIdx ushr 3].toInt() or (1 shl (7 - (bitIdx and 7)))).toByte()
                            }
                        } else {
                            assertFalse(bit, "Remainder bit should be 0")
                        }
                        bitIdx++
                    }
                }
            }
            right -= 2
        }

        // 7. De-interleave blocks and verify Reed-Solomon syndromes == 0
        val numBlocks = QrEncoder.NUM_EC_BLOCKS_M[version]
        val blockEccLen = QrEncoder.EC_CODEWORDS_PER_BLOCK_M[version]
        val numShortBlocks = numBlocks - rawCodewords % numBlocks
        val shortBlockLen = rawCodewords / numBlocks
        val divisor = QrEncoder.reedSolomonComputeDivisor(blockEccLen)

        val dataBlocks = Array(numBlocks) { i ->
            ByteArray(shortBlockLen - blockEccLen + if (i < numShortBlocks) 0 else 1)
        }
        val eccBlocks = Array(numBlocks) { ByteArray(blockEccLen) }

        var idx = 0
        val maxDataLen = shortBlockLen - blockEccLen + 1
        for (i in 0 until maxDataLen) {
            for (j in 0 until numBlocks) {
                if (i == shortBlockLen - blockEccLen && j < numShortBlocks) continue
                dataBlocks[j][i] = extracted[idx++]
            }
        }
        for (i in 0 until blockEccLen) {
            for (j in 0 until numBlocks) {
                eccBlocks[j][i] = extracted[idx++]
            }
        }

        for (b in 0 until numBlocks) {
            val expectedEcc = QrEncoder.reedSolomonComputeRemainder(dataBlocks[b], divisor)
            assertTrue(expectedEcc.contentEquals(eccBlocks[b]), "RS ECC mismatch in block $b")
        }

        // 8. Concatenate data blocks and decode Byte mode payload
        val totalDataBytes = dataBlocks.sumOf { it.size }
        val stream = ByteArray(totalDataBytes)
        var pos = 0
        for (blk in dataBlocks) {
            blk.copyInto(stream, pos)
            pos += blk.size
        }

        var readPos = 0
        fun readBits(n: Int): Int {
            var v = 0
            repeat(n) {
                val bit = (stream[readPos ushr 3].toInt() ushr (7 - (readPos and 7))) and 1
                v = (v shl 1) or bit
                readPos++
            }
            return v
        }

        assertEquals(0b0100, readBits(4), "Expected Byte mode indicator 0100")
        val countLen = QrEncoder.charCountBitLength(version)
        val byteLen = readBits(countLen)
        val payload = ByteArray(byteLen) { readBits(8).toByte() }
        assertEquals(expectedText, payload.decodeToString())
    }

    private fun buildFunctionMask(version: Int, size: Int): BooleanArray {
        val isFn = BooleanArray(size * size)
        fun mark(x: Int, y: Int) {
            if (x in 0 until size && y in 0 until size) isFn[y * size + x] = true
        }
        for (i in 0 until size) {
            mark(6, i)
            mark(i, 6)
        }
        for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) {
            for (dy in -4..4) for (dx in -4..4) mark(cx + dx, cy + dy)
        }
        val align = QrEncoder.alignmentPatternPositions(version)
        for (i in align.indices) {
            for (j in align.indices) {
                if ((i == 0 && j == 0) || (i == 0 && j == align.lastIndex) || (i == align.lastIndex && j == 0)) {
                    continue
                }
                for (dy in -2..2) for (dx in -2..2) mark(align[i] + dx, align[j] + dy)
            }
        }
        for (i in 0..8) {
            mark(8, i)
            mark(i, 8)
        }
        for (i in 0..7) {
            mark(size - 1 - i, 8)
            mark(8, size - 8 + i)
        }
        if (version >= 7) {
            for (i in 0 until 18) {
                val a = size - 11 + i % 3
                val b = i / 3
                mark(a, b)
                mark(b, a)
            }
        }
        return isFn
    }
}
