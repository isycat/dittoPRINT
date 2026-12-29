package com.isycat.dittoprint.export

/**
 * A zlib stream written piece by piece. Each piece is compressed by itself, with the fixed codes of DEFLATE and matches
 * found within the piece, so a large picture can be written in strips without holding more than one.
 */
class Zlib private constructor(private val out: Bytes, header: Boolean) {
    constructor(out: Bytes) : this(out, header = true)

    /** Data compressed apart from its stream, on another thread say: its bytes there, and the check sum and length of what it was. */
    class Piece(val bytes: ByteArray, val sum: Int, val length: Int)

    private val adler = Adler32()
    private var bits = 0
    private var count = 0
    private var ended = false

    init {
        // Deflate with a 32 K window, no preset dictionary.
        if (header) {
            out.byte(0x78)
            out.byte(0x9C)
        }
    }

    private fun put(value: Int, length: Int) {
        bits = bits or (value shl count)
        count += length
        while (count >= 8) {
            out.byte(bits and 0xFF)
            bits = bits ushr 8
            count -= 8
        }
    }

    /** A Huffman code, which is written from its highest bit. */
    private fun code(value: Int, length: Int) {
        var reversed = 0
        for (bit in 0 until length) if (value and (1 shl bit) != 0) reversed = reversed or (1 shl (length - 1 - bit))
        put(reversed, length)
    }

    private fun literal(value: Int) = when {
        value < 144 -> code(0x30 + value, 8)
        value < 256 -> code(0x190 + value - 144, 9)
        value < 280 -> code(value - 256, 7)
        else -> code(0xC0 + value - 280, 8)
    }

    private fun match(length: Int, distance: Int) {
        var index = LENGTH_BASE.size - 1
        while (LENGTH_BASE[index] > length) index--
        literal(257 + index)
        if (LENGTH_EXTRA[index] > 0) put(length - LENGTH_BASE[index], LENGTH_EXTRA[index])
        index = DISTANCE_BASE.size - 1
        while (DISTANCE_BASE[index] > distance) index--
        code(index, 5)
        if (DISTANCE_EXTRA[index] > 0) put(distance - DISTANCE_BASE[index], DISTANCE_EXTRA[index])
    }

    /** Compresses [length] bytes of [data] from [offset] as one block. */
    fun write(data: ByteArray, offset: Int = 0, length: Int = data.size - offset) {
        check(!ended) { "the stream has ended" }
        adler.add(data, offset, length)
        put(0, 1)
        put(1, 2)
        val head = IntArray(HASH_SIZE) { -1 }
        val previous = IntArray(length)
        val end = offset + length
        var at = offset
        fun hash(index: Int) = ((data[index].toInt() and 0xFF) * 0x9E3779B1.toInt() + (data[index + 1].toInt() and 0xFF) * 0x85EBCA6B.toInt() + (data[index + 2].toInt() and 0xFF) * 0xC2B2AE35.toInt()) ushr (32 - HASH_BITS)
        fun insert(index: Int) {
            if (index + 2 >= end) return
            val slot = hash(index)
            previous[index - offset] = head[slot]
            head[slot] = index
        }
        while (at < end) {
            var best = 0
            var bestAt = 0
            if (at + 2 < end) {
                var candidate = head[hash(at)]
                var tries = MAX_CHAIN
                val most = minOf(MAX_MATCH, end - at)
                while (candidate >= 0 && at - candidate <= WINDOW && tries-- > 0) {
                    var same = 0
                    while (same < most && data[candidate + same] == data[at + same]) same++
                    if (same > best) {
                        best = same
                        bestAt = candidate
                        if (same == most) break
                    }
                    candidate = previous[candidate - offset]
                }
            }
            if (best >= MIN_MATCH) {
                match(best, at - bestAt)
                // Long runs need not be looked up byte by byte: their start is enough to find them again.
                val step = if (best > 32) best else 1
                var index = at
                while (index < at + best) {
                    insert(index)
                    index += step
                }
                at += best
            } else {
                literal(data[at].toInt() and 0xFF)
                insert(at)
                at++
            }
        }
        literal(256)
    }

    /** Fills up the byte that is begun, by an empty stored block, so that what comes next starts a byte of its own. */
    private fun align() {
        put(0, 3)
        if (count > 0) put(0, 8 - count)
        out.byte(0)
        out.byte(0)
        out.byte(0xFF)
        out.byte(0xFF)
    }

    /** Adds [piece] after what is written. */
    fun add(piece: Piece) {
        check(!ended) { "the stream has ended" }
        if (count > 0) align()
        out.bytes(piece.bytes)
        adler.add(piece.sum, piece.length)
    }

    /** Ends the stream. Nothing can be written after it. */
    fun end() {
        if (ended) return
        ended = true
        // An empty last block, then the bits left over, then the check sum.
        put(1, 1)
        put(1, 2)
        literal(256)
        if (count > 0) put(0, 8 - count)
        out.int(adler.value)
    }

    companion object {
        private const val HASH_BITS = 15
        private const val HASH_SIZE = 1 shl HASH_BITS
        private const val WINDOW = 32768
        private const val MIN_MATCH = 3
        private const val MAX_MATCH = 258
        private const val MAX_CHAIN = 24
        private val LENGTH_BASE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        private val LENGTH_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        private val DISTANCE_BASE = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
        private val DISTANCE_EXTRA = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)

        /** [data] compressed to be added to a stream. */
        fun piece(data: ByteArray): Piece {
            val out = Bytes(data.size / 4 + 64)
            val own = Zlib(out, header = false)
            own.write(data)
            own.align()
            return Piece(out.toByteArray(), own.adler.value, data.size)
        }

        /** [data] as one zlib stream. */
        fun compress(data: ByteArray): ByteArray {
            val out = Bytes(data.size / 2 + 64)
            Zlib(out).apply {
                // Pieces of a megabyte keep the tables small and lose little.
                var at = 0
                while (at < data.size) {
                    val length = minOf(1 shl 20, data.size - at)
                    write(data, at, length)
                    at += length
                }
                end()
            }
            return out.toByteArray()
        }
    }
}
