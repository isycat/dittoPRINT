package com.isycat.dittoprint.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.RecentDocument
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintFormat
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.host.EditorProgram
import com.isycat.editormodule.frame.recentOnStart
import com.isycat.editormodule.host.HostDocuments
import kotlinx.coroutines.CancellationException
import toolkit.files.FilePath
import kotlin.math.roundToInt
import kotlin.time.Clock

/** The room for the picture on a recent document's card. */
private val CARD = DpSize(232.dp, 130.dp)

/** What stays free round the picture on a card. */
private val AIR = 14.dp

/** The longest side of a picture in a recent document, in pixels: enough for one that fills the card. */
private const val LONGEST_IN_CARD = 480

/** The recent documents with a picture of their first page, sheet or folded box; a drawing, or a file that cannot be read, has none. */
@Composable
internal fun recentWithPictures(state: HostDocuments, program: EditorProgram): List<RecentDocument> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val files = state.recent
    LaunchedEffect(files, density.density) {
        // One after another: a document's pictures can be large.
        for (file in files) if (file.isPrintDocument) RecentPictures.read(state.documentContext, file, measurer, density)
    }
    return recentOnStart(state, program).zip(state.recentKept) { document, kept ->
        val file = kept.file
        if (kept.missing || !file.isPrintDocument || RecentPictures.failed(file)) document
        else RecentDocument(file.nameWithoutExtension, document.path, onOpen = document.onOpen, icon = document.icon, line = RecentPictures.line(file), picture = {
            RecentPictures.of(file)?.let { Image(it, null, Modifier.size(CARD)) }
        })
    }
}

private val FilePath.isPrintDocument get() = name.endsWith(".${PrintFormat.EXTENSION}", ignoreCase = true)

/** The pictures of recent documents, kept while the program runs and drawn again when a file has changed. */
private object RecentPictures {
    /** [bitmap] is null where the file could not be read. */
    private class Drawn(val modified: Long?, val density: Float, val bitmap: ImageBitmap?, val kind: String)

    private val drawn = mutableStateMapOf<FilePath, Drawn>()

    fun of(file: FilePath): ImageBitmap? = drawn[file]?.bitmap

    /** What [file] holds and when it was changed last: "Page, today 14:20". */
    fun line(file: FilePath): String = drawn[file]?.let { known ->
        val changed = known.modified?.let { localMoment(it).seenFrom(localMoment(Clock.System.now().toEpochMilliseconds())) }
        listOfNotNull(known.kind, changed).joinToString(", ")
    }.orEmpty()

    fun failed(file: FilePath): Boolean = drawn[file]?.let { it.bitmap == null } == true

    suspend fun read(context: DocumentContext, file: FilePath, measurer: TextMeasurer, density: Density) {
        val modified = runCatching { context.files.modified(file) }.getOrNull()
        val known = drawn[file]
        if (known != null && known.modified == modified && known.density == density.density) return
        var kind = ""
        val bitmap = try {
            val doc = PrintType.open(context, file) as PrintDoc
            kind = doc.document.kindName
            doc.cardPicture(measurer, density)
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            null
        }
        drawn[file] = Drawn(modified, density.density, bitmap, kind)
    }
}

/** What this document is, in a word or two. */
internal val PrintDocument.kindName: String get() = when {
    kind == DocumentKind.KIRIGAMI -> "Kirigami"
    kind == DocumentKind.SHEET -> "${grid?.noun ?: "Card"} sheet"
    else -> "Page"
}

/** This document's first page or sheet, or its box folded, in the room of a recent document's card. */
internal suspend fun PrintDoc.cardPicture(measurer: TextMeasurer, density: Density): ImageBitmap {
    val made = document
    val page = made.pages.first()
    val sheet = made.kind == DocumentKind.SHEET
    val sources = if (sheet) {
        val inks = made.inks { it.visible }
        val shown = inks.filter { com.isycat.dittoprint.export.SheetPng.drawn(it, inks) }.map { it.id }.toSet()
        made.sheets().firstOrNull().orEmpty().filterNotNull().flatMap { it.images }.filter { it.layer in shown }.map { it.source } + page.objects.filterIsInstance<Picture>().map { it.source }
    } else (listOf(page) + made.parents.filter { it.id == page.parent }).flatMap { it.objects }.filterIsInstance<Picture>().map { it.source }
    val small = Pictures(this, LONGEST_IN_CARD)
    for (source in sources.distinct()) small.readNow(source)
    if (sheet) small.toneNow(made.placed(0))
    PrintFonts.ensure(made)

    val room = with(density) { PxSize(CARD.width.toPx(), CARD.height.toPx()) }
    val bitmap = ImageBitmap(room.width.roundToInt(), room.height.roundToInt())
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), room) {
        val art = PageArt(measurer, null, small)
        if (made.pattern() != null) drawFolded(made, FoldedLook(), art, small = true, air = AIR)
        else drawInCard(PxSize(page.size.width.mm.toFloat(), page.size.height.mm.toFloat())) { scale ->
            if (sheet) drawSheet(made, 0, small::shown, scale, null, { it.visible && !it.role.line }, objects = sheetObjects(made, 0, Offset.Zero, scale, art)) { box ->
                PxRect(box.x.mm.toFloat() * scale, box.y.mm.toFloat() * scale, box.right.mm.toFloat() * scale, box.bottom.mm.toFloat() * scale)
            } else {
                drawPaper(page, Offset.Zero, scale)
                drawObjects(made, page, Offset.Zero, scale, art)
            }
        }
    }
    return bitmap.finished()
}

/** Draws something [size] large, in millimetres, as large as fits the card with some air round it. */
private fun DrawScope.drawInCard(size: PxSize, draw: DrawScope.(scale: Float) -> Unit) {
    val air = AIR.toPx()
    val scale = minOf((this.size.width - air * 2) / size.width, (this.size.height - air * 2) / size.height)
    val inside = PxSize(size.width * scale, size.height * scale)
    translate((this.size.width - inside.width) / 2, (this.size.height - inside.height) / 2) {
        drawContext.canvas.save()
        drawContext.canvas.clipRect(0f, 0f, inside.width, inside.height)
        draw(scale)
        drawContext.canvas.restore()
    }
}
