package com.isycat.dittoprint.eufymake

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** AES-256 in Galois/Counter Mode (NIST SP 800-38D), with a 12-byte nonce, no associated data and a 16-byte tag. */
internal class AesGcm(key: ByteArray) {
    private val roundKeys = IntArray(60)

    /** The hash key's multiples, for multiplying eight bits at a time. */
    private val tableHigh = LongArray(256)
    private val tableLow = LongArray(256)

    init {
        require(key.size == 32) { "the key is ${key.size} bytes, not 32" }
        for (i in 0 until 8) roundKeys[i] = word(key, i * 4)
        var constant = 1
        for (i in 8 until 60) {
            var word = roundKeys[i - 1]
            if (i % 8 == 0) {
                word = substituted((word shl 8) or (word ushr 24)) xor (constant shl 24)
                constant = double(constant)
            } else if (i % 8 == 4) word = substituted(word)
            roundKeys[i] = roundKeys[i - 8] xor word
        }
        val hash = ByteArray(16)
        encryptBlock(ByteArray(16), 0, hash)
        var high = long(hash, 0)
        var low = long(hash, 8)
        // The highest bit of a byte stands for the key itself, each one below it for the key times the next power.
        var bit = 128
        while (bit > 0) {
            tableHigh[bit] = high
            tableLow[bit] = low
            val out = low and 1L
            low = (high shl 63) or (low ushr 1)
            high = (high ushr 1) xor (if (out != 0L) 0xE1L shl 56 else 0L)
            bit = bit shr 1
        }
        bit = 2
        while (bit < 256) {
            for (rest in 1 until bit) {
                tableHigh[bit + rest] = tableHigh[bit] xor tableHigh[rest]
                tableLow[bit + rest] = tableLow[bit] xor tableLow[rest]
            }
            bit *= 2
        }
    }

    private fun substituted(word: Int): Int =
        (S[word ushr 24] shl 24) or (S[(word ushr 16) and 0xFF] shl 16) or (S[(word ushr 8) and 0xFF] shl 8) or S[word and 0xFF]

    /** Encrypts the 16 bytes of [from] at [at] into [to]. */
    private fun encryptBlock(from: ByteArray, at: Int, to: ByteArray) {
        val k = roundKeys
        var s0 = word(from, at) xor k[0]
        var s1 = word(from, at + 4) xor k[1]
        var s2 = word(from, at + 8) xor k[2]
        var s3 = word(from, at + 12) xor k[3]
        var r = 4
        for (round in 1 until 14) {
            val t0 = T0[s0 ushr 24] xor T1[(s1 ushr 16) and 0xFF] xor T2[(s2 ushr 8) and 0xFF] xor T3[s3 and 0xFF] xor k[r]
            val t1 = T0[s1 ushr 24] xor T1[(s2 ushr 16) and 0xFF] xor T2[(s3 ushr 8) and 0xFF] xor T3[s0 and 0xFF] xor k[r + 1]
            val t2 = T0[s2 ushr 24] xor T1[(s3 ushr 16) and 0xFF] xor T2[(s0 ushr 8) and 0xFF] xor T3[s1 and 0xFF] xor k[r + 2]
            val t3 = T0[s3 ushr 24] xor T1[(s0 ushr 16) and 0xFF] xor T2[(s1 ushr 8) and 0xFF] xor T3[s2 and 0xFF] xor k[r + 3]
            s0 = t0
            s1 = t1
            s2 = t2
            s3 = t3
            r += 4
        }
        put(to, 0, ((S[s0 ushr 24] shl 24) or (S[(s1 ushr 16) and 0xFF] shl 16) or (S[(s2 ushr 8) and 0xFF] shl 8) or S[s3 and 0xFF]) xor k[r])
        put(to, 4, ((S[s1 ushr 24] shl 24) or (S[(s2 ushr 16) and 0xFF] shl 16) or (S[(s3 ushr 8) and 0xFF] shl 8) or S[s0 and 0xFF]) xor k[r + 1])
        put(to, 8, ((S[s2 ushr 24] shl 24) or (S[(s3 ushr 16) and 0xFF] shl 16) or (S[(s0 ushr 8) and 0xFF] shl 8) or S[s1 and 0xFF]) xor k[r + 2])
        put(to, 12, ((S[s3 ushr 24] shl 24) or (S[(s0 ushr 16) and 0xFF] shl 16) or (S[(s1 ushr 8) and 0xFF] shl 8) or S[s2 and 0xFF]) xor k[r + 3])
    }

    /** The running hash. */
    private class Hash(var high: Long = 0, var low: Long = 0)

    /** Takes the 16 bytes [high] and [low] into [hash] and multiplies it by the hash key. */
    private fun take(hash: Hash, high: Long, low: Long) {
        val xh = hash.high xor high
        val xl = hash.low xor low
        var zh = 0L
        var zl = 0L
        for (i in 0 until 16) {
            val byte = ((if (i < 8) xl ushr (8 * i) else xh ushr (8 * (i - 8))) and 0xFF).toInt()
            if (i > 0) {
                val rest = (zl and 0xFF).toInt()
                zl = (zh shl 56) or (zl ushr 8)
                zh = (zh ushr 8) xor REDUCE[rest]
            }
            zh = zh xor tableHigh[byte]
            zl = zl xor tableLow[byte]
        }
        hash.high = zh
        hash.low = zl
    }

    /** Encrypts the bytes of [plain] from [from] to [until] into [to], where [plain] starts at [at]. [from] is a multiple of 16. */
    private fun cipher(nonce: ByteArray, plain: ByteArray, from: Int, until: Int, to: ByteArray, at: Int) {
        val counter = nonce.copyOf(16)
        val stream = ByteArray(16)
        var offset = from
        while (offset < until) {
            // Block 1 is kept for the tag.
            put(counter, 12, offset / 16 + 2)
            encryptBlock(counter, 0, stream)
            for (i in 0 until minOf(16, until - offset)) to[at + offset + i] = (plain[offset + i].toInt() xor stream[i].toInt()).toByte()
            offset += 16
        }
    }

    /**
     * Encrypts [plain] under the 12-byte [nonce]. The cipher text is written into [to] from [at], followed by the 16-byte
     * tag; [to] needs room for the length of [plain] and 16 bytes more. [progress] hears how many bytes are done.
     */
    suspend fun seal(nonce: ByteArray, plain: ByteArray, to: ByteArray, at: Int, progress: suspend (done: Int) -> Unit = {}) {
        require(nonce.size == 12) { "the nonce is ${nonce.size} bytes, not 12" }
        val first = ByteArray(16)
        encryptBlock(nonce.copyOf(16).also { it[15] = 1 }, 0, first)
        val hash = Hash()
        var offset = 0
        while (offset < plain.size) {
            val until = if (plain.size - offset > STEP) offset + STEP else plain.size
            // The blocks do not depend on each other, so each processor takes some. The hash is over all in order.
            coroutineScope {
                for (part in offset until until step PART) launch(Dispatchers.Default) { cipher(nonce, plain, part, minOf(until, part + PART), to, at) }
            }
            val whole = until - (until - offset) % 16
            for (block in at + offset until at + whole step 16) take(hash, long(to, block), long(to, block + 8))
            if (whole < until) {
                val last = ByteArray(16)
                to.copyInto(last, 0, at + whole, at + until)
                take(hash, long(last, 0), long(last, 8))
            }
            offset = until
            progress(offset)
        }
        // The lengths in bits: of the associated data, none, and of the cipher text.
        take(hash, 0, plain.size.toLong() * 8)
        putLong(to, at + plain.size, hash.high xor long(first, 0))
        putLong(to, at + plain.size + 8, hash.low xor long(first, 8))
    }

    private companion object {
        /** How many bytes are encrypted between two reports of progress. */
        const val STEP = 1 shl 22

        /** How many of them one processor encrypts at a time. */
        const val PART = 1 shl 18

        val S = IntArray(256)
        val T0 = IntArray(256)
        val T1 = IntArray(256)
        val T2 = IntArray(256)
        val T3 = IntArray(256)

        /** What the eight bits shifted out of a product fold back in as. */
        val REDUCE = LongArray(256) { byte ->
            var rest = byte.toLong()
            repeat(8) { rest = if (rest and 1L != 0L) (rest ushr 1) xor (0xE1L shl 56) else rest ushr 1 }
            rest
        }

        /** Twice [value] in AES's field of 256 elements. */
        fun double(value: Int): Int = ((value shl 1) xor (if (value and 0x80 != 0) 0x1B else 0)) and 0xFF

        init {
            // The substitution box: each byte's inverse in the field, then AES's fixed mixing of its bits.
            var p = 1
            var q = 1
            do {
                p = p xor double(p)
                q = q xor (q shl 1)
                q = q xor (q shl 2)
                q = q xor (q shl 4)
                q = q and 0xFF
                if (q and 0x80 != 0) q = q xor 0x09
                fun turned(by: Int) = ((q shl by) or (q ushr (8 - by))) and 0xFF
                S[p] = q xor turned(1) xor turned(2) xor turned(3) xor turned(4) xor 0x63
            } while (p != 1)
            S[0] = 0x63
            for (i in 0 until 256) {
                val s = S[i]
                val twice = double(s)
                val word = (twice shl 24) or (s shl 16) or (s shl 8) or (twice xor s)
                T0[i] = word
                T1[i] = (word ushr 8) or (word shl 24)
                T2[i] = (word ushr 16) or (word shl 16)
                T3[i] = (word ushr 24) or (word shl 8)
            }
        }

        fun word(bytes: ByteArray, at: Int): Int =
            ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)

        fun put(bytes: ByteArray, at: Int, word: Int) {
            bytes[at] = (word ushr 24).toByte()
            bytes[at + 1] = (word ushr 16).toByte()
            bytes[at + 2] = (word ushr 8).toByte()
            bytes[at + 3] = word.toByte()
        }

        fun long(bytes: ByteArray, at: Int): Long = (word(bytes, at).toLong() shl 32) or (word(bytes, at + 4).toLong() and 0xFFFFFFFFL)

        fun putLong(bytes: ByteArray, at: Int, value: Long) {
            put(bytes, at, (value ushr 32).toInt())
            put(bytes, at + 4, value.toInt())
        }
    }
}
