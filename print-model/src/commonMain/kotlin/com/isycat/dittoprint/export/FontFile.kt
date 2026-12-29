package com.isycat.dittoprint.export

/**
 * A TrueType font file, read as far as setting text in a PDF needs: which glyph draws a character, how wide each glyph
 * is, and the few measures a PDF reader asks for. Throws IllegalArgumentException where [bytes] are not such a file.
 */
class FontFile(val bytes: ByteArray) {
    private val tables: Map<String, Int>
    val unitsPerEm: Int
    val ascent: Int
    val descent: Int
    val capHeight: Int
    val italicAngle: Double
    val box: IntArray
    val glyphs: Int
    val name: String
    private val metrics: Int
    private val hmtx: Int
    private val segments: List<IntArray>
    private val groups: List<IntArray>
    private val cmap4: Int

    private fun u8(at: Int) = bytes[at].toInt() and 0xFF
    private fun u16(at: Int) = (u8(at) shl 8) or u8(at + 1)
    private fun s16(at: Int) = u16(at).toShort().toInt()
    private fun u32(at: Int) = (u16(at) shl 16) or u16(at + 2)

    init {
        require(bytes.size > 12) { "it is not a font file" }
        val version = u32(0)
        require(version == 0x00010000 || version == 0x74727565) { "it is not a TrueType font" }
        tables = (0 until u16(4)).associate { index ->
            val at = 12 + index * 16
            CharArray(4) { u8(at + it).toChar() }.concatToString() to u32(at + 8)
        }
        fun table(name: String) = requireNotNull(tables[name]) { "the font has no $name table" }
        val head = table("head")
        unitsPerEm = u16(head + 18)
        box = intArrayOf(s16(head + 36), s16(head + 38), s16(head + 40), s16(head + 42))
        val hhea = table("hhea")
        ascent = s16(hhea + 4)
        descent = s16(hhea + 6)
        metrics = u16(hhea + 34)
        hmtx = table("hmtx")
        glyphs = u16(table("maxp") + 4)
        val os2 = tables["OS/2"]
        capHeight = if (os2 != null && u16(os2) >= 2) s16(os2 + 88) else ascent
        italicAngle = tables["post"]?.let { s16(it + 4) + u16(it + 6) / 65536.0 } ?: 0.0
        name = readName() ?: "Font"

        // The Unicode table: format 12 where there is one, for characters past U+FFFF, else format 4.
        val cmap = table("cmap")
        var four = 0
        var twelve = 0
        for (index in 0 until u16(cmap + 2)) {
            val record = cmap + 4 + index * 8
            val platform = u16(record)
            val encoding = u16(record + 2)
            val at = cmap + u32(record + 4)
            val unicode = platform == 0 || (platform == 3 && (encoding == 1 || encoding == 10))
            if (!unicode) continue
            when (u16(at)) {
                4 -> four = at
                12 -> twelve = at
            }
        }
        require(four != 0 || twelve != 0) { "the font has no Unicode table" }
        cmap4 = four
        groups = if (twelve == 0) emptyList() else List(u32(twelve + 12)) { index ->
            val at = twelve + 16 + index * 12
            intArrayOf(u32(at), u32(at + 4), u32(at + 8))
        }
        segments = if (four == 0) emptyList() else {
            val count = u16(four + 6) / 2
            val ends = four + 14
            val starts = ends + count * 2 + 2
            val deltas = starts + count * 2
            val offsets = deltas + count * 2
            List(count) { index -> intArrayOf(u16(starts + index * 2), u16(ends + index * 2), s16(deltas + index * 2), u16(offsets + index * 2), offsets + index * 2) }
        }
    }

    private fun readName(): String? {
        val at = tables["name"] ?: return null
        val strings = at + u16(at + 4)
        for (wanted in listOf(6, 4, 1)) for (index in 0 until u16(at + 2)) {
            val record = at + 6 + index * 12
            if (u16(record + 6) != wanted) continue
            val start = strings + u16(record + 10)
            val length = u16(record + 8)
            val wide = u16(record) == 3 || u16(record) == 0
            val text = if (wide) CharArray(length / 2) { u16(start + it * 2).toChar() }.concatToString() else CharArray(length) { u8(start + it).toChar() }.concatToString()
            // A PDF name holds no spaces or brackets.
            val clean = text.filter { it.isLetterOrDigit() || it == '-' }
            if (clean.isNotEmpty()) return clean
        }
        return null
    }

    /** The glyph that draws the character [code], or 0, the font's missing glyph. */
    fun glyph(code: Int): Int {
        for (group in groups) if (code >= group[0] && code <= group[1]) return group[2] + code - group[0]
        if (code > 0xFFFF) return 0
        for (segment in segments) {
            if (code > segment[1]) continue
            if (code < segment[0]) return 0
            if (segment[3] == 0) return (code + segment[2]) and 0xFFFF
            val at = segment[4] + segment[3] + (code - segment[0]) * 2
            val glyph = u16(at)
            return if (glyph == 0) 0 else (glyph + segment[2]) and 0xFFFF
        }
        return 0
    }

    /** How far [glyph] moves the pen, in the font's units. */
    fun advance(glyph: Int): Int = u16(hmtx + minOf(glyph, metrics - 1) * 4)

    /** How wide [text] is at [size], in the unit of the size. */
    fun width(text: String, size: Double): Double = codes(text).sumOf { advance(glyph(it)) } * size / unitsPerEm

    companion object {
        /** The Unicode characters of [text], a pair of surrogates as one. */
        fun codes(text: String): List<Int> {
            val out = ArrayList<Int>(text.length)
            var at = 0
            while (at < text.length) {
                val high = text[at]
                if (high.isHighSurrogate() && at + 1 < text.length && text[at + 1].isLowSurrogate()) {
                    out += 0x10000 + ((high.code - 0xD800) shl 10) + (text[at + 1].code - 0xDC00)
                    at += 2
                } else {
                    out += high.code
                    at++
                }
            }
            return out
        }
    }
}
