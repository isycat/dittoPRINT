package com.isycat.dittoprint.export

import kotlin.math.sqrt

/** About how large the file of a [PngWriter] will be, worked out from a few rows of each picture in it. */
object PngSize {
    /** The rows one sample of a picture has, and how many samples are taken down it. */
    const val ROWS = 8
    const val SAMPLES = 6

    /** The bytes a pixel takes where nothing is drawn: 258 equal bytes are written as 13 bits. */
    private const val EMPTY = 4 * 13.0 / 8 / 258

    /** A picture in the file: the [pixels] it covers there, the bytes one of its own pixels takes, and how many pixels of the file one of its own is wide. */
    class Piece(val pixels: Double, val rate: Double, val larger: Double)

    /** The bytes a pixel of a picture takes, by [samples] of it: whole rows, each sample [ROWS] of them, RGBA. */
    fun rate(width: Int, samples: List<ByteArray>): Double {
        if (width <= 0 || samples.isEmpty()) return 0.0
        val bytes = samples.sumOf { rows ->
            val count = rows.size / (width * 4)
            PngWriter(width, count, alpha = true).apply { rows(rows, count, 0) }.end().size - FRAME
        }
        return bytes.toDouble() / (samples.sumOf { it.size } / 4)
    }

    /** The size of a file of [width] by [height] pixels with [pieces] in it. A picture that is drawn larger has smoother rows, which take less each. */
    fun bytes(width: Int, height: Int, pieces: List<Piece>): Long =
        (width.toDouble() * height * EMPTY + pieces.sumOf { it.pixels * maxOf(it.rate - EMPTY, 0.0) / sqrt(it.larger.coerceIn(1.0, 20.0)) }).toLong()

    /** What a file takes beside its rows. */
    private const val FRAME = 68

    /** [bytes] as a person says it: "84 MB". */
    fun said(bytes: Long): String = when {
        bytes >= 995_000_000 -> "${(bytes / 100_000_000.0).let { kotlin.math.round(it) / 10 }} GB"
        bytes >= 9_950_000 -> "${(bytes + 500_000) / 1_000_000} MB"
        bytes >= 995_000 -> "${kotlin.math.round(bytes / 100_000.0) / 10} MB"
        else -> "${maxOf(1, (bytes + 500) / 1000)} KB"
    }
}
