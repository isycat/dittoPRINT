package com.isycat.dittoprint.editor

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.isycat.dittoprint.export.edged
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.toned
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.PictureFit
import com.isycat.dittoprint.model.PlacedImage
import com.isycat.dittoprint.model.PlacedItem
import com.isycat.dittoprint.model.Tone
import com.isycat.dittoprint.read.CardStudio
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

    /** Where the file of [source] is: as written where that is a whole path, else from the directory the document was opened in. */
    fun path(source: String): FilePath {
        val path = FilePath.of(source)
        return if (path.isAbsolute) path else doc.folder?.resolve(source) ?: path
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

    /** A picture of a file as a tone makes it, at so many pixels to the millimetre; with [spreads] its edges are repeated past it. */
    private data class TonedPicture(val of: ReadPicture, val tone: Tone, val scale: Double, val spreads: Boolean)

    private val TonedPicture.asRead: Boolean get() = tone == Tone.NONE && !spreads

    private val toned = mutableStateMapOf<TonedPicture, ImageBitmap>()

    /** What each picture of each item was shown as last and is to be shown as, so it stays while a changed tone is made. */
    private val last = HashMap<String, TonedPicture>()
    private val wanted = HashMap<String, TonedPicture>()

    private fun wants(picture: PlacedImage): TonedPicture? = of(picture.image.source)?.let { TonedPicture(it, picture.tone, it.bitmap.width / picture.box.width.mm, picture.spread != Insets.NONE) }

    private fun made(of: TonedPicture): ImageBitmap = of.of.bitmap.plainPixels().let { if (of.spreads) it.edged() else it }.toned(of.tone, of.scale).bitmap()

    /** The [picture] of [item] as it prints, or null while its file is not read. */
    fun shown(item: PlacedItem, picture: PlacedImage): ImageBitmap? {
        val wants = wants(picture) ?: return null
        if (wants.asRead) return wants.of.bitmap
        val place = "${item.item.id}|${picture.image.layer}|${picture.image.source}"
        toned[wants]?.let { made ->
            wanted[place] = wants
            val before = last.put(place, wants)
            if (before != null && before != wants && before !in last.values) doc.context.scope.launch { if (before !in last.values) toned.remove(before) }
            return made
        }
        if (wanted[place] != wants) {
            val making = wants in wanted.values
            wanted[place] = wants
            if (!making) doc.context.scope.launch {
                val made = withContext(Dispatchers.Default) { made(wants) }
                if (wants in wanted.values) toned[wants] = made
            }
        }
        return last[place]?.let { toned[it] } ?: wants.of.bitmap
    }

    /** Makes the pictures of [items] as they print and waits for them: before drawing once, where nothing is drawn again. */
    suspend fun toneNow(items: List<PlacedItem>) {
        for (wants in items.flatMap { it.images }.mapNotNull { wants(it) }) if (!wants.asRead && wants !in toned) toned[wants] = made(wants)
    }

    fun failed(source: String): Boolean = known[source] == State.Failed

    /** Reads [source] again from its file. */
    fun reload(source: String) {
        known.remove(source)
    }

    /** Reads [source] again and shows it as it was until then. */
    fun refresh(source: String) {
        if (known[source] !is State.Ready) return reload(source)
        doc.context.scope.launch { known[source] = runCatching { State.Ready(read(path(source))) }.getOrElse { State.Failed } }
    }

    /** The picture [file] at its full size, which can be one that a card maker draws from a card file. Throws where there is none. */
    suspend fun pixels(file: FilePath): Pixels {
        val held = CardFiles.held(file.text) ?: return bytes(file).let { withContext(Dispatchers.Default) { decodePixels(it) } }
        return CardFiles.pixels(doc.context.files, locate(FilePath.of(held.file)), held)
    }

    /** The bytes of the picture [file], which can be one that a cardSTUDIO card holds: `Ember.cscard#0`. */
    private suspend fun bytes(file: FilePath): ByteArray {
        val (card, index) = CardStudio.held(file.text) ?: return found(file)
        val text = found(FilePath.of(card))
        return withContext(Dispatchers.Default) { CardStudio.picture(text.decodeToString(), index) }
    }

    /**
     * [file], or the file of its name beside the document where there is none: files that came without their
     * directories, as those dropped on a page in a browser, are found there.
     */
    suspend fun locate(file: FilePath): FilePath {
        if (doc.context.files.kind(file) != null) return file
        return doc.folder?.resolve(file.name)?.takeIf { doc.context.files.kind(it) != null } ?: file
    }

    private suspend fun found(file: FilePath): ByteArray = doc.context.files.read(locate(file))

    /** Reads and decodes [file]. Throws where it is not a picture. */
    suspend fun read(file: FilePath): ReadPicture {
        if (CardFiles.held(file.text) != null) {
            val pixels = pixels(file)
            return withContext(Dispatchers.Default) { shrunk(pixels.whole(), longest) }
        }
        val bytes = bytes(file)
        // Away from the interface's thread: a print-size card takes a while to decode.
        return withContext(Dispatchers.Default) { shrunk(decodeBitmap(bytes), longest) }
    }

    /** Keeps [shown] as the picture of [source], as one that was just read to be placed. */
    fun keep(source: String, shown: ReadPicture) {
        known[source] = State.Ready(shown)
    }

    private companion object {
        const val LONGEST = 1400
    }
}

/** Reads and decodes the picture file [file] of [files], no longer than [longest] pixels. Throws where it is not a picture. */
internal suspend fun readPicture(files: toolkit.files.FileStore, file: FilePath, longest: Int = 1400): ReadPicture {
    val bytes = files.read(file)
    return withContext(Dispatchers.Default) { shrunk(decodeBitmap(bytes), longest) }
}

internal fun shrunk(whole: ImageBitmap, longest: Int): ReadPicture {
    val rate = whole.pngRate()
    val side = maxOf(whole.width, whole.height)
    if (side <= longest) return ReadPicture(whole.finished(), whole.width, whole.height, rate)
    val width = (whole.width.toFloat() * longest / side).roundToInt().coerceAtLeast(1)
    val height = (whole.height.toFloat() * longest / side).roundToInt().coerceAtLeast(1)
    val small = ImageBitmap(width, height)
    Canvas(small).drawImageRect(whole, IntOffset.Zero, IntSize(whole.width, whole.height), IntOffset.Zero, IntSize(width, height), Paint().apply { filterQuality = FilterQuality.High })
    return ReadPicture(small.finished(), whole.width, whole.height, rate)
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
