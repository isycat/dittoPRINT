package com.isycat.dittoprint.export

/** Bytes written one after another into an array that grows. */
class Bytes(capacity: Int = 1024) {
    private var held = ByteArray(capacity)
    var size = 0
        private set

    private fun room(more: Int) {
        if (size + more <= held.size) return
        var next = held.size * 2
        while (next < size + more) next *= 2
        held = held.copyOf(next)
    }

    fun byte(value: Int) {
        room(1)
        held[size++] = value.toByte()
    }

    fun bytes(from: ByteArray, offset: Int = 0, length: Int = from.size - offset) {
        room(length)
        from.copyInto(held, size, offset, offset + length)
        size += length
    }

    /** [value] as four bytes, the highest first. */
    fun int(value: Int) {
        byte(value ushr 24)
        byte(value ushr 16)
        byte(value ushr 8)
        byte(value)
    }

    /** The low 16 bits of [value], high byte first. */
    fun short(value: Int) {
        byte(value shr 8)
        byte(value)
    }

    /** [text] as Latin-1: one byte for each character. */
    fun text(text: String) {
        room(text.length)
        for (char in text) held[size++] = char.code.toByte()
    }

    fun toByteArray(): ByteArray = held.copyOf(size)
}

/** The CRC-32 of PNG chunks. */
object Crc32 {
    private val table = IntArray(256) { index ->
        var value = index
        repeat(8) { value = if (value and 1 != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1 }
        value
    }

    fun of(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset, from: Int = 0): Int {
        var crc = from.inv()
        for (index in offset until offset + length) crc = table[(crc xor bytes[index].toInt()) and 0xFF] xor (crc ushr 8)
        return crc.inv()
    }
}

/** The Adler-32 a zlib stream ends with, taken over data that comes in pieces. */
class Adler32 {
    private var a = 1
    private var b = 0

    fun add(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset) {
        var at = offset
        val end = offset + length
        while (at < end) {
            // 2000 bytes is fewer than can be added before the sums pass what an Int holds.
            val stop = minOf(end, at + 2000)
            while (at < stop) {
                a += bytes[at++].toInt() and 0xFF
                b += a
            }
            a %= MOD
            b %= MOD
        }
    }

    /** Adds data that comes after what was added so far and whose own check sum is [sum], by that and its [length] alone. */
    fun add(sum: Int, length: Int) {
        val first = sum and 0xFFFF
        val second = sum ushr 16
        // Each byte that was before counts once more in the second sum for every byte that comes after it.
        b = ((b + second + (length % MOD).toLong() * (a + MOD - 1)) % MOD).toInt()
        a = (a + first + MOD - 1) % MOD
    }

    val value: Int get() = (b shl 16) or a

    private companion object {
        const val MOD = 65521
    }
}
