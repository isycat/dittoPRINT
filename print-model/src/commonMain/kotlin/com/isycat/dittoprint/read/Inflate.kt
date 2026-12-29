package com.isycat.dittoprint.read

/** The zlib data that starts at [at] in [data], decompressed. Its checksum is not read. */
fun inflated(data: ByteArray, at: Int = 0): ByteArray = Inflate(data, at + 2).read()

/** Reads data compressed with deflate, as the entries of a zip file are. */
internal class Inflate(private val data: ByteArray, private var at: Int = 0) {
    private var bits = 0
    private var held = 0
    private val out = ByteStore()

    private class ByteStore {
        var bytes = ByteArray(1 shl 14)
        var size = 0
        fun add(value: Int) {
            if (size == bytes.size) bytes = bytes.copyOf(size * 2)
            bytes[size++] = value.toByte()
        }
    }

    private fun bit(): Int {
        if (held == 0) {
            if (at >= data.size) throw IllegalArgumentException("the compressed data ends early")
            bits = data[at++].toInt() and 0xFF
            held = 8
        }
        val bit = bits and 1
        bits = bits shr 1
        held--
        return bit
    }

    private fun bits(count: Int): Int {
        var value = 0
        for (index in 0 until count) value = value or (bit() shl index)
        return value
    }

    /** A Huffman code by the length of each symbol's code. */
    private class Code(lengths: IntArray) {
        val counts = IntArray(16)
        val symbols = IntArray(lengths.size)

        init {
            for (length in lengths) counts[length]++
            counts[0] = 0
            val offsets = IntArray(16)
            for (length in 1 until 16) offsets[length] = offsets[length - 1] + counts[length - 1]
            for ((symbol, length) in lengths.withIndex()) if (length != 0) symbols[offsets[length]++] = symbol
        }
    }

    private fun symbol(code: Code): Int {
        var value = 0
        var first = 0
        var index = 0
        for (length in 1 until 16) {
            value = value or bit()
            val count = code.counts[length]
            if (value - count < first) return code.symbols[index + (value - first)]
            index += count
            first = (first + count) shl 1
            value = value shl 1
        }
        throw IllegalArgumentException("the compressed data has a code no table holds")
    }

    private fun block(literals: Code, distances: Code) {
        while (true) {
            val symbol = symbol(literals)
            when {
                symbol < 256 -> out.add(symbol)
                symbol == 256 -> return
                else -> {
                    val index = symbol - 257
                    if (index >= LENGTHS.size) throw IllegalArgumentException("the compressed data has a length that is not one")
                    val length = LENGTHS[index] + bits(LENGTH_BITS[index])
                    val far = symbol(distances)
                    val distance = DISTANCES[far] + bits(DISTANCE_BITS[far])
                    if (distance > out.size) throw IllegalArgumentException("the compressed data repeats what is not there")
                    repeat(length) { out.add(out.bytes[out.size - distance].toInt()) }
                }
            }
        }
    }

    fun read(): ByteArray {
        while (true) {
            val last = bit()
            when (bits(2)) {
                0 -> {
                    held = 0
                    val length = (data[at].toInt() and 0xFF) or ((data[at + 1].toInt() and 0xFF) shl 8)
                    at += 4
                    repeat(length) { out.add(data[at++].toInt()) }
                }
                1 -> block(FIXED_LITERALS, FIXED_DISTANCES)
                2 -> {
                    val literalCount = bits(5) + 257
                    val distanceCount = bits(5) + 1
                    val codeCount = bits(4) + 4
                    val codeLengths = IntArray(19)
                    for (index in 0 until codeCount) codeLengths[ORDER[index]] = bits(3)
                    val lengthCode = Code(codeLengths)
                    val lengths = IntArray(literalCount + distanceCount)
                    var index = 0
                    while (index < lengths.size) {
                        val symbol = symbol(lengthCode)
                        when {
                            symbol < 16 -> lengths[index++] = symbol
                            else -> {
                                val (value, times) = when (symbol) {
                                    16 -> lengths[index - 1] to 3 + bits(2)
                                    17 -> 0 to 3 + bits(3)
                                    else -> 0 to 11 + bits(7)
                                }
                                repeat(times) { lengths[index++] = value }
                            }
                        }
                    }
                    block(Code(lengths.copyOfRange(0, literalCount)), Code(lengths.copyOfRange(literalCount, lengths.size)))
                }
                else -> throw IllegalArgumentException("the compressed data has a block of no known type")
            }
            if (last == 1) break
        }
        return out.bytes.copyOf(out.size)
    }

    private companion object {
        val LENGTHS = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        val LENGTH_BITS = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        val DISTANCES = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
        val DISTANCE_BITS = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
        val ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        val FIXED_LITERALS = Code(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 })
        val FIXED_DISTANCES = Code(IntArray(30) { 5 })
    }
}

/** The files of a zip archive, by name. */
internal class ZipFile(private val bytes: ByteArray) {
    private class Entry(val method: Int, val packed: Int, val header: Int)

    private val entries = HashMap<String, Entry>()

    private fun u16(at: Int) = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
    private fun u32(at: Int) = u16(at) or (u16(at + 2) shl 16)

    init {
        // The list of entries is at the end, after a record that says where it starts.
        var end = bytes.size - 22
        while (end >= 0 && u32(end) != 0x06054b50) end--
        require(end >= 0) { "this is not a zip file" }
        var at = u32(end + 16)
        repeat(u16(end + 10)) {
            require(u32(at) == 0x02014b50) { "the zip file's list is damaged" }
            val name = bytes.decodeToString(at + 46, at + 46 + u16(at + 28))
            entries[name] = Entry(u16(at + 10), u32(at + 20), u32(at + 42))
            at += 46 + u16(at + 28) + u16(at + 30) + u16(at + 32)
        }
    }

    val names: Set<String> get() = entries.keys

    /** The file [name], or null where the archive has none. */
    fun read(name: String): ByteArray? {
        val entry = entries[name] ?: return null
        val start = entry.header + 30 + u16(entry.header + 26) + u16(entry.header + 28)
        return when (entry.method) {
            0 -> bytes.copyOfRange(start, start + entry.packed)
            8 -> Inflate(bytes, start).read()
            else -> throw IllegalArgumentException("$name is packed in a way this program does not read")
        }
    }
}
