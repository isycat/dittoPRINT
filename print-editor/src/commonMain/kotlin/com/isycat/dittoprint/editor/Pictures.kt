package com.isycat.dittoprint.editor

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.isycat.dittoprint.model.PictureFit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toolkit.files.FilePath
import kotlin.math.roundToInt

/** A picture as the view shows it: scaled down where its file is larger than a screen needs, with the file's own size. */
class ReadPicture(
    val bitmap: ImageBitmap, val pixelWidth: Int, val pixelHeight: Int,
    /** The bytes one of the file's pixels takes in a PNG, for the size of an export. */
    val pngRate: Double = 0.0,
)

/**
 * The pictures of one open document, read from their files as they are first drawn. The view keeps each at most
 * [longest] pixels long, so a sheet of print-size cards does not fill the memory; an export reads the files again.
 */
class Pictures(private val doc: PrintDoc, private val longest: Int = LONGEST) {
    private sealed interface State {
        data object Reading : State
        data object Failed : State
        class Ready(val shown: ReadPicture) : State
    }

    private val known = mutableStateMapOf<String, State>()

    /** Where the file of [source] is: as written where that is a whole path, else beside the document. */
    fun path(source: String): FilePath {
        val path = FilePath.of(source)
        return if (path.isAbsolute) path else doc.file.parent?.resolve(source) ?: path
    }

    /** The picture of [source], or null while it is read or where it cannot be. Reading it shows it once it is there. */
    fun of(source: String): ReadPicture? {
        if (source.isEmpty()) return null
        return when (val state = known[source]) {
            is State.Ready -> state.shown
            State.Reading, State.Failed -> null
            null -> {
                known[source] = State.Reading
                doc.context.scope.launch { known[source] = runCatching { State.Ready(read(path(source))) }.getOrElse { State.Failed } }
                null
            }
        }
    }

    /** Reads the picture of [source] and waits for it: before drawing once, where nothing is drawn again. */
    suspend fun readNow(source: String) {
        if (source.isEmpty() || known[source] is State.Ready) return
        known[source] = try {
            State.Ready(read(path(source)))
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            State.Failed
        }
    }

    fun failed(source: String): Boolean = known[source] == State.Failed

    /** Reads [source] again from its file. */
    fun reload(source: String) {
        known.remove(source)
    }

    /** Reads and decodes [file]. Throws where it is not a picture. */
    suspend fun read(file: FilePath): ReadPicture {
        val bytes = doc.context.files.read(file)
        // Away from the interface's thread: a print-size card takes a while to decode.
        return withContext(Dispatchers.Default) { shrunk(bytes.decodeToImageBitmap()) }
    }

    private fun shrunk(whole: ImageBitmap): ReadPicture {
        val rate = whole.pngRate()
        val side = maxOf(whole.width, whole.height)
        if (side <= longest) return ReadPicture(whole, whole.width, whole.height, rate)
        val width = (whole.width.toFloat() * longest / side).roundToInt().coerceAtLeast(1)
        val height = (whole.height.toFloat() * longest / side).roundToInt().coerceAtLeast(1)
        val small = ImageBitmap(width, height)
        Canvas(small).drawImageRect(whole, IntOffset.Zero, IntSize(whole.width, whole.height), IntOffset.Zero, IntSize(width, height), Paint().apply { filterQuality = FilterQuality.High })
        return ReadPicture(small, whole.width, whole.height, rate)
    }

    /** Keeps [shown] as the picture of [source], as one that was just read to be placed. */
    fun keep(source: String, shown: ReadPicture) {
        known[source] = State.Ready(shown)
    }

    private companion object {
        const val LONGEST = 1400
    }
}

/** Draws [bitmap] in [box] as [fit] says, cut off at the box. */
/** [bitmap] as the picture [thing], whose frame is [box] here: the part of it the frame shows. With [past] the rest shows too. */
fun DrawScope.drawWhole(bitmap: ImageBitmap, thing: com.isycat.dittoprint.model.Picture, box: PxRect, past: Boolean = false, alpha: Float = 1f) {
    val whole = thing.whole(bitmap.width, bitmap.height)
    val scale = box.width / thing.frame.width.mm
    val corner = Offset(box.left + ((whole.x.mm - thing.frame.x.mm) * scale).toFloat(), box.top + ((whole.y.mm - thing.frame.y.mm) * scale).toFloat())
    val size = IntSize((whole.width.mm * scale).roundToInt(), (whole.height.mm * scale).roundToInt())
    val draw = { drawImage(bitmap, IntOffset.Zero, IntSize(bitmap.width, bitmap.height), IntOffset(corner.x.roundToInt(), corner.y.roundToInt()), size, alpha = alpha, filterQuality = FilterQuality.Medium) }
    if (past) draw() else clipRect(box.left, box.top, box.right, box.bottom) { draw() }
}

fun DrawScope.drawFitted(bitmap: ImageBitmap, box: PxRect, fit: PictureFit) {
    val across = box.width / bitmap.width
    val down = box.height / bitmap.height
    val scale = when (fit) {
        PictureFit.FILL -> maxOf(across, down)
        PictureFit.FIT -> minOf(across, down)
        PictureFit.WIDTH -> across
    }
    val size = PxSize(bitmap.width * scale, bitmap.height * scale)
    val corner = Offset(box.left + (box.width - size.width) / 2, if (fit == PictureFit.WIDTH) box.top else box.top + (box.height - size.height) / 2)
    clipRect(box.left, box.top, box.right, box.bottom) {
        drawImage(
            bitmap, IntOffset.Zero, IntSize(bitmap.width, bitmap.height), IntOffset(corner.x.roundToInt(), corner.y.roundToInt()),
            IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium,
        )
    }
}
