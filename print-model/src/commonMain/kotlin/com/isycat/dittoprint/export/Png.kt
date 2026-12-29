package com.isycat.dittoprint.export

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/**
 * A PNG written a few rows at a time: 8 bits a channel, RGB, or RGBA where [alpha]. Rows are given as their bytes one
 * after another, each [width] pixels. They are compressed in strips of [STRIP] rows, each by itself: [pack] does that on
 * every processor for the strips that are full, and [end] for what is left.
 */
class PngWriter(private val width: Int, private val height: Int, private val alpha: Boolean, private val pixelsPerMetre: Int = 0) : PictureRows {
    private val out = Bytes(1 shl 16)
    private val data = Bytes(1 shl 16)
    private val zlib = Zlib(data)
    private val channels = if (alpha) 4 else 3
    private val stride = width * channels
    private var written = 0

    /** Rows that wait to be compressed. [pixels] is null while they are all clear, which most of a sheet is. */
    private class Strip(var pixels: ByteArray? = null, var rows: Int = 0)

    private val waiting = ArrayDeque<Strip>()

    /** A whole strip of clear rows, compressed once. */
    private var clear: Zlib.Piece? = null

    /** How many strips are full and not compressed yet. */
    val full: Int get() = waiting.count { it.rows == STRIP }

    init {
        out.bytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk("IHDR", Bytes(13).apply {
            int(width)
            int(height)
            byte(8)
            byte(if (alpha) 6 else 2)
            byte(0)
            byte(0)
            byte(0)
        }.toByteArray())
        // The size it prints at, so a program that opens it knows its resolution.
        if (pixelsPerMetre > 0) chunk("pHYs", Bytes(9).apply {
            int(pixelsPerMetre)
            int(pixelsPerMetre)
            byte(1)
        }.toByteArray())
    }

    private fun chunk(type: String, body: ByteArray) {
        out.int(body.size)
        val name = Bytes(4).apply { text(type) }.toByteArray()
        out.bytes(name)
        out.bytes(body)
        out.int(Crc32.of(body, from = Crc32.of(name)))
    }

    /** Adds [count] rows from [pixels]: [count] × width × channels bytes from [offset]. */
    override fun rows(pixels: ByteArray, count: Int, offset: Int) {
        require(written + count <= height) { "more rows than the picture is high" }
        var done = 0
        while (done < count) {
            val strip = waiting.lastOrNull()?.takeIf { it.rows < STRIP } ?: Strip().also { waiting += it }
            val more = minOf(STRIP - strip.rows, count - done)
            val from = offset + done * stride
            val until = from + more * stride
            var at = from
            if (strip.pixels == null) while (at < until && pixels[at].toInt() == 0) at++
            if (at < until) {
                val held = strip.pixels ?: ByteArray(minOf(STRIP, height - written + strip.rows) * stride).also { strip.pixels = it }
                pixels.copyInto(held, strip.rows * stride, from, until)
            }
            strip.rows += more
            written += more
            done += more
        }
    }

    private fun packed(strip: Strip): Zlib.Piece {
        val pixels = strip.pixels
        // Each row is written as the difference from the pixel at its left, which compresses flat colour well.
        val filtered = ByteArray(strip.rows * (stride + 1))
        for (row in 0 until strip.rows) {
            val from = row * stride
            val to = row * (stride + 1)
            filtered[to] = 1
            if (pixels == null) continue
            pixels.copyInto(filtered, to + 1, from, from + channels)
            for (index in channels until stride) filtered[to + 1 + index] = (pixels[from + index] - pixels[from + index - channels]).toByte()
        }
        return Zlib.piece(filtered)
    }

    /** A whole strip of clear rows. */
    private fun clear(): Zlib.Piece = clear ?: packed(Strip(rows = STRIP)).also { clear = it }

    private fun Strip.isClear() = pixels == null && rows == STRIP

    /** Compresses the strips that are full, side by side. */
    suspend fun pack() {
        val strips = List(full) { waiting.removeFirst() }
        if (strips.any { it.isClear() }) clear()
        withContext(Dispatchers.Default) { strips.map { strip -> async { if (strip.isClear()) clear() else packed(strip) } }.awaitAll() }.forEach(zlib::add)
    }

    /** Ends the picture and gives its file. */
    override fun end(): ByteArray {
        require(written == height) { "the picture has $written of its $height rows" }
        while (waiting.isNotEmpty()) waiting.removeFirst().let { zlib.add(if (it.isClear()) clear() else packed(it)) }
        zlib.end()
        chunk("IDAT", data.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    companion object {
        /** The rows that are compressed together. */
        const val STRIP = 64
    }
}
