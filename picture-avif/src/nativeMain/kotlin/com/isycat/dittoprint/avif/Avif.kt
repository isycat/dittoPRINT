package com.isycat.dittoprint.avif

import com.isycat.dittoprint.avif.c.ditto_avif_free
import com.isycat.dittoprint.avif.c.ditto_avif_read
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlin.experimental.ExperimentalNativeApi

/** A picture's pixels: [rgba] has red, green, blue and alpha a byte each, not premultiplied, row by row. */
class AvifPicture(val width: Int, val height: Int, val rgba: ByteArray)

/** The most threads one picture is read on: more gain little on pictures of a card's size. */
private const val THREADS = 4

/** The picture in the AVIF file [bytes], turned as the file says. Throws where it cannot be read. */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
fun readAvif(bytes: ByteArray): AvifPicture = memScoped {
    require(bytes.isNotEmpty()) { "The file is empty" }
    val width = alloc<UIntVar>()
    val height = alloc<UIntVar>()
    val problem = alloc<CPointerVar<ByteVar>>()
    val pixels = bytes.usePinned {
        ditto_avif_read(it.addressOf(0).reinterpret(), bytes.size.convert(), Platform.getAvailableProcessors().coerceIn(1, THREADS), width.ptr, height.ptr, problem.ptr)
    } ?: throw IllegalArgumentException("The AVIF picture could not be read: ${problem.value?.toKString()}")
    try {
        val size = width.value.toLong() * height.value.toLong() * 4
        require(size <= Int.MAX_VALUE) { "The AVIF picture is too large: ${width.value} × ${height.value}" }
        AvifPicture(width.value.toInt(), height.value.toInt(), pixels.readBytes(size.toInt()))
    } finally {
        ditto_avif_free(pixels)
    }
}
