package com.isycat.dittoprint.editor

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import com.isycat.dittoprint.export.Pixels
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** The pixels of the AVIF file [bytes], turned as the file says. Skia is built without this format. Throws where it cannot be read. */
internal expect suspend fun avifPixels(bytes: ByteArray): Pixels

/** Whether [bytes] are an AVIF file: its first box names the kinds of file it is. */
internal fun isAvif(bytes: ByteArray): Boolean {
    fun name(at: Int) = if (at + 4 <= bytes.size) bytes.decodeToString(at, at + 4) else ""
    if (name(4) != "ftyp") return false
    val end = (0 until 4).fold(0) { length, at -> (length shl 8) or (bytes[at].toInt() and 0xFF) }.coerceIn(0, bytes.size)
    // The main kind, then its version, then the others.
    return (listOf(8) + (16 until end step 4)).any { name(it) == "avif" || name(it) == "avis" }
}

/** The pixels of the picture file [bytes], as the file has them. Throws where it is not a picture. */
suspend fun decodePixels(bytes: ByteArray): Pixels {
    if (isAvif(bytes)) return avifPixels(bytes)
    val image = Image.makeFromEncoded(bytes)
    val info = ImageInfo(image.width, image.height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
    val bitmap = org.jetbrains.skia.Bitmap()
    check(bitmap.allocPixels(info) && image.readPixels(bitmap)) { "the picture could not be read" }
    val rgba = checkNotNull(bitmap.readPixels(info, info.minRowBytes, 0, 0)) { "the picture could not be read" }
    bitmap.close()
    image.close()
    return Pixels(info.width, info.height, rgba)
}

/** The picture file [bytes] to be drawn. Throws where it is not a picture. */
internal suspend fun decodeBitmap(bytes: ByteArray): ImageBitmap = if (isAvif(bytes)) avifPixels(bytes).bitmap() else bytes.decodeToImageBitmap()
