@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.Pixels
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import toolkit.ui.WebBytes
import kotlin.js.Promise

// The browser reads the format itself, and turns the picture as the file says.
internal actual suspend fun avifPixels(bytes: ByteArray): Pixels {
    val read = readPixels(WebBytes.page(bytes)).await<JsAny?>() ?: throw IllegalArgumentException("The AVIF picture could not be read")
    return Pixels(widthOf(read), heightOf(read), WebBytes.kotlin(bytesOf(read)))
}

@JsFun(
    """bytes => createImageBitmap(new Blob([bytes], { type: 'image/avif' }), { colorSpaceConversion: 'none' }).then(picture => {
    const canvas = new OffscreenCanvas(picture.width, picture.height);
    const drawing = canvas.getContext('2d', { willReadFrequently: true });
    drawing.drawImage(picture, 0, 0);
    picture.close();
    return drawing.getImageData(0, 0, canvas.width, canvas.height);
}).catch(() => null)""",
)
private external fun readPixels(bytes: Int8Array): Promise<JsAny?>

private fun widthOf(pixels: JsAny): Int = js("pixels.width")

private fun heightOf(pixels: JsAny): Int = js("pixels.height")

private fun bytesOf(pixels: JsAny): Int8Array = js("new Int8Array(pixels.data.buffer)")
