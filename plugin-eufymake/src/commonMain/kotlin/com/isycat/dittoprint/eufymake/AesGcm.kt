package com.isycat.dittoprint.eufymake

/** AES-256 in Galois/Counter Mode (NIST SP 800-38D), with a 12-byte nonce, no associated data and a 16-byte tag. */
internal class AesGcm(key: ByteArray) {
    private val roundKeys = IntArray(60)

    /** The hash key's multiples, for multiplying four bits at a time. */
    private val tableHigh = LongArray(16)
    private val tableLow = LongArray(16)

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
        tableHigh[8] = high
        tableLow[8] = low
        var i = 4
        while (i > 0) {
            val carry = (low and 1L) * 0xe1000000L
            low = (high shl 63) or (low ushr 1)
            high = (high ushr 1) xor (carry shl 32)
            tableHigh[i] = high
            tableLow[i] = low
            i = i shr 1
        }
        i = 2
        while (i <= 8) {
            for (j in 1 until i) {
                tableHigh[i + j] = tableHigh[i] xor tableHigh[j]
                tableLow[i + j] = tableLow[i] xor tableLow[j]
            }
            i *= 2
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

    /** Multiplies the running hash [x] by the hash key. */
    private fun multiply(x: ByteArray) {
        var low = x[15].toInt() and 0xF
        var zh = tableHigh[low]
        var zl = tableLow[low]
        for (i in 15 downTo 0) {
            low = x[i].toInt() and 0xF
            val high = (x[i].toInt() shr 4) and 0xF
            if (i != 15) {
                val rest = (zl and 0xF).toInt()
                zl = (zh shl 60) or (zl ushr 4)
                zh = (zh ushr 4) xor (REDUCE[rest] shl 48) xor tableHigh[low]
                zl = zl xor tableLow[low]
            }
            val rest = (zl and 0xF).toInt()
            zl = (zh shl 60) or (zl ushr 4)
            zh = (zh ushr 4) xor (REDUCE[rest] shl 48) xor tableHigh[high]
            zl = zl xor tableLow[high]
        }
        putLong(x, 0, zh)
        putLong(x, 8, zl)
    }

    /**
     * Encrypts [plain] under the 12-byte [nonce]. The cipher text is written into [to] from [at], followed by the 16-byte
     * tag; [to] needs room for the length of [plain] and 16 bytes more. [progress] hears how many bytes are done.
     */
    suspend fun seal(nonce: ByteArray, plain: ByteArray, to: ByteArray, at: Int, progress: suspend (done: Int) -> Unit = {}) {
        require(nonce.size == 12) { "the nonce is ${nonce.size} bytes, not 12" }
        val counter = ByteArray(16)
        nonce.copyInto(counter)
        counter[15] = 1
        val first = ByteArray(16)
        encryptBlock(counter, 0, first)
        val stream = ByteArray(16)
        val hash = ByteArray(16)
        var offset = 0
        var count = 1
        while (offset < plain.size) {
            count++
            put(counter, 12, count)
            encryptBlock(counter, 0, stream)
            val length = minOf(16, plain.size - offset)
            for (i in 0 until length) {
                val byte = (plain[offset + i].toInt() xor stream[i].toInt()).toByte()
                to[at + offset + i] = byte
                hash[i] = (hash[i].toInt() xor byte.toInt()).toByte()
            }
            multiply(hash)
            offset += length
            if (offset % STEP == 0) progress(offset)
        }
        // The lengths in bits: of the associated data, none, and of the cipher text.
        val bits = plain.size.toLong() * 8
        for (i in 0 until 8) hash[8 + i] = (hash[8 + i].toInt() xor (bits ushr (56 - 8 * i)).toInt()).toByte()
        multiply(hash)
        for (i in 0 until 16) to[at + plain.size + i] = (hash[i].toInt() xor first[i].toInt()).toByte()
    }

    private companion object {
        /** How many bytes are encrypted between two reports of progress. */
        const val STEP = 1 shl 20

        val S = IntArray(256)
        val T0 = IntArray(256)
        val T1 = IntArray(256)
        val T2 = IntArray(256)
        val T3 = IntArray(256)

        /** What the four bits shifted out of a product fold back in as. */
        val REDUCE = longArrayOf(
            0x0000, 0x1c20, 0x3840, 0x2460, 0x7080, 0x6ca0, 0x48c0, 0x54e0, 0xe100, 0xfd20, 0xd940, 0xc560, 0x9180, 0x8da0, 0xa9c0, 0xb5e0,
        )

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
