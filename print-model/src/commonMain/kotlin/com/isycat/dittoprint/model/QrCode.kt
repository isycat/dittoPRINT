package com.isycat.dittoprint.model

/**
 * A QR code of a text: its dark modules on a square grid. The text is kept as UTF-8 bytes with error correction level
 * M, in the smallest of versions 1 to 10 that holds it, which is up to [MOST_BYTES] bytes.
 */
class QrCode private constructor(val size: Int, private val dark: BooleanArray) {
    /** Whether the module in column [x] of row [y] is dark. */
    fun dark(x: Int, y: Int): Boolean = x in 0 until size && y in 0 until size && dark[y * size + x]

    /** The dark modules as runs along each row: (row, first column, length). */
    fun runs(): List<Triple<Int, Int, Int>> {
        val out = ArrayList<Triple<Int, Int, Int>>()
        for (y in 0 until size) {
            var x = 0
            while (x < size) {
                if (!dark(x, y)) {
                    x++
                    continue
                }
                val from = x
                while (x < size && dark(x, y)) x++
                out += Triple(y, from, x - from)
            }
        }
        return out
    }

    /** One version at level M: how many error correction bytes each block has, and its blocks as (count, data bytes). */
    private class Version(val number: Int, val correction: Int, val blocks: List<Pair<Int, Int>>, val alignment: List<Int>) {
        val size get() = 17 + number * 4
        val data get() = blocks.sumOf { it.first * it.second }
    }

    private class Grid(val size: Int) {
        val dark = BooleanArray(size * size)
        val fixed = BooleanArray(size * size)

        fun set(x: Int, y: Int, on: Boolean, function: Boolean = true) {
            if (x !in 0 until size || y !in 0 until size) return
            dark[y * size + x] = on
            if (function) fixed[y * size + x] = true
        }

        fun get(x: Int, y: Int) = dark[y * size + x]
    }

    companion object {
        /** The longest text a code holds, in UTF-8 bytes. */
        const val MOST_BYTES = 213

        /** The quiet zone a reader needs round the code, in modules. */
        const val QUIET = 4

        private val VERSIONS = listOf(
            Version(1, 10, listOf(1 to 16), emptyList()),
            Version(2, 16, listOf(1 to 28), listOf(6, 18)),
            Version(3, 26, listOf(1 to 44), listOf(6, 22)),
            Version(4, 18, listOf(2 to 32), listOf(6, 26)),
            Version(5, 24, listOf(2 to 43), listOf(6, 30)),
            Version(6, 16, listOf(4 to 27), listOf(6, 34)),
            Version(7, 18, listOf(4 to 31), listOf(6, 22, 38)),
            Version(8, 22, listOf(2 to 38, 2 to 39), listOf(6, 24, 42)),
            Version(9, 22, listOf(3 to 36, 2 to 37), listOf(6, 26, 46)),
            Version(10, 26, listOf(4 to 43, 1 to 44), listOf(6, 28, 50)),
        )

        /** The code of [text], or null where it is empty or too long for one. */
        fun of(text: String): QrCode? {
            val bytes = text.encodeToByteArray()
            if (bytes.isEmpty()) return null
            // The mode takes 4 bits and the length 8, or 16 from version 10 on.
            val version = VERSIONS.firstOrNull { it.data * 8 >= 4 + (if (it.number < 10) 8 else 16) + bytes.size * 8 } ?: return null
            val codewords = interleaved(version, dataBytes(version, bytes))
            val best = (0 until 8).map { mask -> drawn(version, codewords, mask) }.minBy { penalty(it) }
            return QrCode(best.size, best.dark)
        }

        private fun dataBytes(version: Version, bytes: ByteArray): IntArray {
            val bits = ArrayList<Boolean>()
            fun put(value: Int, count: Int) {
                for (bit in count - 1 downTo 0) bits += (value shr bit) and 1 == 1
            }
            put(4, 4)
            put(bytes.size, if (version.number < 10) 8 else 16)
            for (byte in bytes) put(byte.toInt() and 0xFF, 8)
            val room = version.data * 8
            put(0, minOf(4, room - bits.size))
            put(0, (8 - bits.size % 8) % 8)
            var pad = 0xEC
            while (bits.size < room) {
                put(pad, 8)
                pad = if (pad == 0xEC) 0x11 else 0xEC
            }
            return IntArray(version.data) { index -> (0 until 8).fold(0) { value, bit -> (value shl 1) or (if (bits[index * 8 + bit]) 1 else 0) } }
        }

        // The field of 256 elements the error correction is worked out in, by powers of 2.
        private val EXP = IntArray(512)
        private val LOG = IntArray(256)

        init {
            var value = 1
            for (power in 0 until 255) {
                EXP[power] = value
                LOG[value] = power
                value = value shl 1
                if (value and 0x100 != 0) value = value xor 0x11D
            }
            for (power in 255 until 512) EXP[power] = EXP[power - 255]
        }

        private fun times(a: Int, b: Int) = if (a == 0 || b == 0) 0 else EXP[LOG[a] + LOG[b]]

        /** The [count] error correction bytes of [data]. */
        private fun correction(data: IntArray, count: Int): IntArray {
            // The generator polynomial, highest power first, without its leading 1.
            val generator = IntArray(count)
            generator[count - 1] = 1
            var root = 1
            repeat(count) {
                for (index in 0 until count) {
                    generator[index] = times(generator[index], root)
                    if (index + 1 < count) generator[index] = generator[index] xor generator[index + 1]
                }
                root = times(root, 2)
            }
            val rest = IntArray(count)
            for (byte in data) {
                val factor = byte xor rest[0]
                for (index in 0 until count - 1) rest[index] = rest[index + 1]
                rest[count - 1] = 0
                for (index in 0 until count) rest[index] = rest[index] xor times(generator[index], factor)
            }
            return rest
        }

        /** The data in its blocks with each block's error correction, a byte of each block in turn. */
        private fun interleaved(version: Version, data: IntArray): IntArray {
            val blocks = ArrayList<IntArray>()
            var at = 0
            for ((count, length) in version.blocks) repeat(count) {
                blocks += data.copyOfRange(at, at + length)
                at += length
            }
            val corrections = blocks.map { correction(it, version.correction) }
            val out = ArrayList<Int>()
            for (index in 0 until blocks.maxOf { it.size }) for (block in blocks) if (index < block.size) out += block[index]
            for (index in 0 until version.correction) for (block in corrections) out += block[index]
            return out.toIntArray()
        }

        private fun drawn(version: Version, codewords: IntArray, mask: Int): Grid {
            val size = version.size
            val grid = Grid(size)
            // Timing lines.
            for (index in 0 until size) {
                grid.set(6, index, index % 2 == 0)
                grid.set(index, 6, index % 2 == 0)
            }
            // The three finders, each with its light border.
            for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) {
                for (dy in -4..4) for (dx in -4..4) {
                    val far = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    grid.set(cx + dx, cy + dy, far != 2 && far != 4)
                }
            }
            // Alignment marks, but not on the finders.
            val last = version.alignment.lastIndex
            for ((i, cx) in version.alignment.withIndex()) for ((j, cy) in version.alignment.withIndex()) {
                if ((i == 0 && j == 0) || (i == 0 && j == last) || (i == last && j == 0)) continue
                for (dy in -2..2) for (dx in -2..2) grid.set(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
            }
            format(grid, mask)
            if (version.number >= 7) {
                var rest = version.number
                repeat(12) { rest = (rest shl 1) xor ((rest ushr 11) * 0x1F25) }
                val bits = (version.number shl 12) or rest
                for (index in 0 until 18) {
                    val on = (bits ushr index) and 1 == 1
                    val a = size - 11 + index % 3
                    val b = index / 3
                    grid.set(a, b, on)
                    grid.set(b, a, on)
                }
            }
            // The codewords, in a zigzag of column pairs from the bottom right.
            var bit = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (step in 0 until size) for (side in 0..1) {
                    val x = right - side
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - step else step
                    if (grid.fixed[y * size + x]) continue
                    val on = bit < codewords.size * 8 && (codewords[bit ushr 3] ushr (7 - (bit and 7))) and 1 == 1
                    bit++
                    val flip = when (mask) {
                        0 -> (x + y) % 2 == 0
                        1 -> y % 2 == 0
                        2 -> x % 3 == 0
                        3 -> (x + y) % 3 == 0
                        4 -> (x / 3 + y / 2) % 2 == 0
                        5 -> x * y % 2 + x * y % 3 == 0
                        6 -> (x * y % 2 + x * y % 3) % 2 == 0
                        else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                    }
                    grid.set(x, y, on != flip, function = false)
                }
                right -= 2
            }
            return grid
        }

        /** The 15 bits that say the level and the mask, twice. */
        private fun format(grid: Grid, mask: Int) {
            val size = grid.size
            // Level M is 0.
            val data = mask
            var rest = data
            repeat(10) { rest = (rest shl 1) xor ((rest ushr 9) * 0x537) }
            val bits = ((data shl 10) or rest) xor 0x5412
            fun bit(index: Int) = (bits ushr index) and 1 == 1
            for (index in 0..5) grid.set(8, index, bit(index))
            grid.set(8, 7, bit(6))
            grid.set(8, 8, bit(7))
            grid.set(7, 8, bit(8))
            for (index in 9 until 15) grid.set(14 - index, 8, bit(index))
            for (index in 0 until 8) grid.set(size - 1 - index, 8, bit(index))
            for (index in 8 until 15) grid.set(8, size - 15 + index, bit(index))
            grid.set(8, size - 8, true)
        }

        /** How hard a reader finds the pattern: the standard's four counts. */
        private fun penalty(grid: Grid): Int {
            val size = grid.size
            var result = 0
            fun line(get: (Int) -> Boolean) {
                var run = 1
                for (index in 1 until size) {
                    if (get(index) == get(index - 1)) {
                        run++
                        if (run == 5) result += 3 else if (run > 5) result++
                    } else run = 1
                }
                // A finder-like pattern with four light modules beside it.
                for (index in 0..size - 11) {
                    val a = listOf(true, false, true, true, true, false, true, false, false, false, false)
                    if ((0 until 11).all { get(index + it) == a[it] } || (0 until 11).all { get(index + it) == a[10 - it] }) result += 40
                }
            }
            for (y in 0 until size) line { grid.get(it, y) }
            for (x in 0 until size) line { grid.get(x, it) }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val colour = grid.get(x, y)
                if (colour == grid.get(x + 1, y) && colour == grid.get(x, y + 1) && colour == grid.get(x + 1, y + 1)) result += 3
            }
            val darkCount = grid.dark.count { it }
            val total = size * size
            result += (kotlin.math.abs(darkCount * 20 - total * 10) / total) * 10
            return result
        }
    }
}
