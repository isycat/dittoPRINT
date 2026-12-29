package com.isycat.dittoprint.export

/**
 * A PNG written a few rows at a time: 8 bits a channel, RGB, or RGBA where [alpha]. Rows are given as their bytes one
 * after another, each [width] pixels.
 */
class PngWriter(private val width: Int, private val height: Int, private val alpha: Boolean, private val pixelsPerMetre: Int = 0) : PictureRows {
    private val out = Bytes(1 shl 16)
    private val data = Bytes(1 shl 16)
    private val zlib = Zlib(data)
    private val channels = if (alpha) 4 else 3
    private var written = 0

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
        val start = Bytes(4 + body.size).apply {
            text(type)
            bytes(body)
        }.toByteArray()
        out.bytes(start)
        out.int(Crc32.of(start))
    }

    /** Adds [count] rows from [pixels]: [count] × width × channels bytes from [offset]. */
    override fun rows(pixels: ByteArray, count: Int, offset: Int) {
        require(written + count <= height) { "more rows than the picture is high" }
        val stride = width * channels
        // Each row is written as the difference from the pixel at its left, which compresses flat colour well.
        val filtered = ByteArray(count * (stride + 1))
        for (row in 0 until count) {
            val from = offset + row * stride
            val to = row * (stride + 1)
            filtered[to] = 1
            for (index in 0 until stride) {
                val left = if (index >= channels) pixels[from + index - channels].toInt() else 0
                filtered[to + 1 + index] = (pixels[from + index].toInt() - left).toByte()
            }
        }
        zlib.write(filtered)
        written += count
    }

    /** Ends the picture and gives its file. */
    override fun end(): ByteArray {
        require(written == height) { "the picture has $written of its $height rows" }
        zlib.end()
        chunk("IDAT", data.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }
}
