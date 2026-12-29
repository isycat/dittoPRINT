package com.isycat.dittoprint.editor

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DropPlace
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.scrollsNearEdges
import com.isycat.compose.ditto.takesDrop
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.SnapLines
import com.isycat.editormodule.Carried
import com.isycat.editormodule.CarryTarget
import com.isycat.editormodule.DropEffect
import com.isycat.editormodule.LetGo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.FileStore

/** What letting go does, as the sign at the pointer says it. */
internal enum class Mark { ADD, REPLACE, OPEN, REFUSED }

/** What letting go at a place does, and how that shows until then. */
internal class Landing(
    val mark: Mark,
    /** The words at the pointer, those of the undo step. Null shows none. */
    val words: String?,
    /** What more there is to say, quieter: how many cards that makes, what is left out. */
    val more: String? = null,
    /** The place that is lit, by its key; null on free space. */
    val place: Any? = null,
    /** Rows of lists that show a line where the things go: true after the row, false before it. */
    val lines: Map<Any, Boolean> = emptyMap(),
    /** Where pictures or a text go on the page, in its own millimetres. */
    val frames: List<Rect> = emptyList(),
    val snapped: SnapLines.Snapped? = null,
    /** The files that go in [frames], or on the cards [made], in their order, or the one that is read; null for one not known. */
    val files: List<FilePath?> = emptyList(),
    /** The text that goes in the first of [frames]. */
    val text: String? = null,
    /** The sheet as it will be, with [made] as the ids of its new cards, their pictures not in it yet. */
    val sheet: PrintDocument? = null,
    val made: List<String> = emptyList(),
    /** A frame on the page or a cell of a sheet that is lit: a picture or a card that is replaced, a panel that is filled. By its corners in view millimetres. */
    val lit: List<com.isycat.dittoprint.model.Point> = emptyList(),
    /** The page or the sheet itself takes the things, and is ringed. */
    val ground: Boolean = false,
    /** The whole window takes them: they open, or a directory finds pictures. */
    val whole: Boolean = false,
    /** A layer that is locked stops it. */
    val locked: Boolean = false,
    /** The documents and drawings open in tabs of their own. */
    val opens: Boolean = false,
    val drop: suspend () -> Unit = {},
) {
    val effect: DropEffect get() = when (mark) {
        Mark.ADD, Mark.REPLACE -> DropEffect.COPY
        Mark.OPEN -> DropEffect.LINK
        Mark.REFUSED -> DropEffect.NONE
    }

    companion object {
        /** Nothing is done here. [words] say why, where there is something to say. */
        fun refused(words: String? = null, locked: Boolean = false) = Landing(Mark.REFUSED, words, locked = locked)
    }
}

/** A part of the window that things can be let go on. */
internal class LandPlace(
    val bounds: () -> PxRect,
    /** What the load does here with the pointer at a place of the window; null where it is none of its business. */
    val lands: (Load, Offset) -> Landing?,
    /** It lies in a dialog. While one is open only its places take anything. */
    val inDialog: Boolean,
    /** A field that holds a file or a directory: it goes before what a directory does anywhere. */
    val field: Boolean,
)

/** How far the reading of what was let go is. */
internal class ReadingPictures(val done: Int, val of: Int, val stop: () -> Unit)

/**
 * What another program carries over a document or the start page: where it is, what letting go there does, and the pictures
 * of the files as far as they are read. [open] opens a file in a tab of its own, [refused] tells of a website that keeps its picture, and [land] says what a load does at a place of the window that is none of [places].
 */
@Stable
internal class Carrying(private val files: () -> FileStore, private val scope: () -> CoroutineScope, private val open: (FilePath) -> Unit, private val refused: (ExportNotice) -> Unit, private val land: Carrying.(Load, Offset) -> Landing) : CarryTarget {
    /** What is carried now, or null. */
    var load: Load? by mutableStateOf(null)
        private set
    var at: Offset by mutableStateOf(Offset.Zero)
        private set
    var landing: Landing? by mutableStateOf(null)
        private set

    /** What was let go shows where it goes until all of it is read. */
    var settling: Landing? by mutableStateOf(null)
        private set
    var reading: ReadingPictures? by mutableStateOf(null)

    /** How far the sign of a picture that is being read has turned, in degrees. */
    var turned: Float by mutableStateOf(0f)

    /** Where the corner of the editor is in the window, and how many pixels away a line of the page draws things to it. */
    var origin: Offset by mutableStateOf(Offset.Zero)
    var reach: Float = 6f

    val places = mutableStateMapOf<Any, LandPlace>()
    private val inside = HashMap<FilePath, List<FilePath>>()
    private val read = mutableStateMapOf<FilePath, ReadPicture?>()
    private var carried: Carried? = null

    /** The picture in [file], once it is read. */
    fun picture(file: FilePath?): ReadPicture? = file?.let { read[it] }

    override fun over(what: Carried, at: Offset): DropEffect {
        val new = carried?.let { it.files != what.files || it.directories != what.directories || it.kinds != what.kinds || it.count != what.count || it.text != what.text } != false
        if (new) {
            carried = what
            load = Load.of(what, inside)
            lookAt(what)
        }
        this.at = at
        return again()
    }

    /** Shows what a drag that began in another document of the window does here, or nothing any more where [landing] is null. That document draws what is carried. */
    fun shows(landing: Landing?) {
        if (load != null) return
        this.landing = landing
        if (landing == null && settling == null) read.clear()
    }

    /** Finds out anew what letting go does, as what lies under the pointer moved or more is known. */
    fun again(): DropEffect {
        val load = load ?: return DropEffect.NONE
        return landing(load, at).also { landing = it }.effect
    }

    override fun left() {
        carried = null
        load = null
        landing = null
        if (settling == null) read.clear()
        inside.clear()
    }

    override fun dropped(what: LetGo, at: Offset): Boolean {
        val promised = carried?.let { it.kinds.isNotEmpty() || (it.count ?: 0) > 0 } == true
        val address = pictureAddress(what, promised)
        if (address != null) {
            settling = landing
            scope().launch {
                val file = attempt { websitePicture(files(), address) }
                settling = null
                left()
                if (file != null) dropped(LetGo(listOf(file)), at) else refused(ExportNotice("That website does not hand over its picture. Save it, then drop the file.", failed = true))
            }
            return true
        }
        val load = Load.of(what.files, what.directories, inside, what.text)
        val lands = landing(load, at)
        val unlisted = load.directories.any { it.inside == null }
        settling = lands
        scope().launch {
            try {
                // What a file is, a browser tells only now.
                val known = if (!unlisted) lands else {
                    load.directories.forEach { list(it.file!!) }
                    landing(Load.of(what.files, what.directories, inside, what.text), at).also { settling = it }
                }
                if (known.opens) Load.of(what.files, what.directories, inside, what.text).opened.forEach { thing -> thing.file?.let(open) } else known.drop()
            } finally {
                settling = null
                reading = null
                left()
            }
        }
        this.load = null
        landing = null
        carried = null
        return true
    }

    private fun landing(load: Load, at: Offset): Landing {
        val dialog = dialogOpen()
        val under = places.entries.filter { (_, place) -> place.inDialog == dialog && place.bounds().contains(at) }.minByOrNull { (_, place) -> place.bounds().let { it.width * it.height } }
        val place = under?.value
        if (place?.field == true) place.lands(load, at)?.let { return it }
        // Documents open anywhere, and a directory finds the missing pictures wherever it is let go.
        if (!dialog) everywhere(load)?.let { return it }
        return (if (place != null) place.lands(load, at) else if (dialog) null else land(load, at)) ?: Landing.refused(load.unread)
    }

    /** Whether a dialog is open: then nothing outside it takes anything. */
    var dialogOpen: () -> Boolean = { false }

    /** What a load does at every place alike, or null. */
    var everywhere: (Load) -> Landing? = { null }

    /** Lists the directories and reads the first pictures, so that they show while they are carried. */
    private fun lookAt(what: Carried) {
        if (what.files.isNullOrEmpty() && what.directories.isNullOrEmpty()) return
        scope().launch {
            for (directory in what.directories.orEmpty()) list(directory)
            if (carried !== what && load == null) return@launch
            if (!what.directories.isNullOrEmpty()) {
                load = Load.of(what, inside)
                again()
            }
            for (thing in load?.pictures.orEmpty().take(SHOWN)) {
                val file = thing.file ?: continue
                if (load == null) return@launch
                if (file !in read) read[file] = attempt { readPicture(files(), file) }
                again()
            }
        }
    }

    private suspend fun list(directory: FilePath) {
        if (directory in inside) return
        inside[directory] = attempt { files().entries(directory) }.orEmpty().filter { it.kind == FileKind.FILE && Load.kind(it.path.name) == LoadKind.PICTURE }.map { it.path }.sortedBy { it.name.lowercase() }
    }

    /** Keeps [picture] of [file], to show it where it goes until all are read. */
    fun keep(file: FilePath, picture: ReadPicture) {
        read[file] = picture
    }

    private companion object {
        /** How many pictures are read while they are carried. */
        const val SHOWN = 12
    }
}

/** What [read] gives, or null where that fails. */
internal suspend fun <T> attempt(read: suspend () -> T): T? = try {
    read()
} catch (stopped: CancellationException) {
    throw stopped
} catch (_: Exception) {
    null
}

/**
 * A place that takes what is carried over the window, as [lands] says: ringed while something it takes is in the air, and
 * lit with the pointer on it. [key] names it among the places of [carrying]. [ring] is false for ground that shows nothing.
 * The line that says where things go starts [indent] from its left.
 */
@Composable
internal fun Modifier.dropPlace(carrying: Carrying, key: Any, round: Dp = 8.dp, field: Boolean = false, inDialog: Boolean = false, ring: Boolean = true, indent: Dp = 0.dp, around: PxRect = PxRect.Zero, lands: (Load, Offset) -> Landing?): Modifier {
    val latest by rememberUpdatedState(lands)
    val held = remember(carrying, key) { arrayOf(PxRect.Zero) }
    DisposableEffect(carrying, key) {
        val place = LandPlace({ held[0] }, { load, at -> latest(load, at) }, inDialog, field)
        carrying.places[key] = place
        onDispose { if (carrying.places[key] === place) carrying.places.remove(key) }
    }
    val positioned = onGloballyPositioned { held[0] = it.boundsInWindow().let { box -> PxRect(box.left + around.left, box.top + around.top, box.right + around.right, box.bottom + around.bottom) } }
    if (!ring) return positioned
    val load = carrying.load
    val landing = carrying.landing
    val lit = landing?.place == key
    val line = landing?.lines?.get(key)
    val takes = load != null && !lit && line == null && latest(load, held[0].center).let { it != null && it.mark != Mark.REFUSED && it.place == key }
    if (!lit && line == null && !takes) return positioned
    if (line == null) return positioned.takesDrop(if (lit) DropPlace.Lit else DropPlace.Could, shape = RoundedCornerShape(round))
    val color = Ditto.colors.primary
    return positioned.drawWithContent {
        drawContent()
        val wide = 2.dp.toPx()
        drawRoundRect(color, Offset(indent.toPx(), (if (line) size.height else 0f) - wide / 2), PxSize(size.width - indent.toPx(), wide), CornerRadius(1.dp.toPx()))
    }
}

/** The panel with its content as ground that takes nothing by itself, so that what is held over it is not meant for the page under it. It scrolls as something is held near its ends. */
internal fun PanelSpec.asGround(carrying: Carrying): PanelSpec {
    val inner = content
    return PanelSpec(key, title, onRename, icon, actions, menu, named, scrolls, iconColor, empty) {
        // The panel's padding and its heading are ground too.
        val around = with(androidx.compose.ui.platform.LocalDensity.current) { PxRect(-12.dp.toPx(), -40.dp.toPx(), 12.dp.toPx(), 12.dp.toPx()) }
        androidx.compose.foundation.layout.Column(Modifier.dropPlace(carrying, "ground-$key", ring = false, around = around) { _, _ -> null }.scrollsNearEdges { carrying.at.takeIf { carrying.load != null } }) { inner() }
    }
}
