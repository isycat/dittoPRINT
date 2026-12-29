package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.copied
import com.isycat.dittoprint.model.cutRound
import com.isycat.dittoprint.model.pasting
import kotlin.math.hypot

/** Copies the chosen objects, to paste on a page of any open document. */
fun PrintDoc.copy() {
    val things = document.copied(pageId, selection) { pictures.path(it).text }
    if (things.isEmpty()) return
    // The text tells a later paste whether these objects are still what the system's clipboard holds.
    val text = "dittoPRINT: " + things.joinToString(", ") { it.thing.name }
    PrintHost.copied = things
    PrintHost.copiedAs = text
    PrintHost.clip?.put(text)
}

fun PrintDoc.cut() {
    copy()
    val ids = selection
    if (ids.isEmpty()) return
    val on = pageId
    edit("Cut ${selected.singleOrNull()?.name ?: "${ids.size} objects"}") { it.removing(on, ids) }
}

/** Pastes what was copied last: objects of a page, or picture files copied in the system's file manager. */
fun PrintDoc.paste() {
    val clip = PrintHost.clip
    val sheet = document.kind == DocumentKind.SHEET
    val things = PrintHost.copied
    if (!sheet && things.isNotEmpty() && (clip == null || clip.text() == PrintHost.copiedAs)) {
        val on = pageId
        var made = emptySet<String>()
        // A paste on the page the objects are on lands beside them.
        val by = Length(if (things.any { copied -> page.objects.any { it.frame == copied.thing.frame } }) 5.0 else 0.0)
        edit(if (things.size == 1) "Paste ${things[0].thing.name}" else "Paste ${things.size} objects") { before -> before.pasting(on, things, by).also { made = it.second }.first }
        selection = made
        return
    }
    val files = clip?.files().orEmpty().filter { file -> PrintHost.PICTURES.any { file.name.endsWith(it.drop(1), ignoreCase = true) } }
    when {
        files.isEmpty() -> notice = ExportNotice(if (sheet) "The clipboard holds no picture files." else "The clipboard holds no objects or picture files.", failed = true)
        sheet -> files.forEach { addItem(it) }
        else -> files.forEach { place(it) }
    }
}

/** Adds a cut line round the chosen objects and chooses it. */
fun PrintDoc.cutRound() {
    val ids = selection
    val on = pageId
    if (document.cutRound(on, ids) == null) {
        notice = ExportNotice(if (document.layerFor(com.isycat.dittoprint.model.LayerRole.CUT) == null) "The document has no cut layer." else "No line can be made round these objects.", failed = true)
        return
    }
    var made = emptySet<String>()
    edit("Add cut line round ${selected.singleOrNull()?.name ?: "${ids.size} objects"}") { before -> before.cutRound(on, ids)?.also { made = it.second }?.first ?: before }
    selection = made
}

/** The grid lines' ink: a grey that shows on paper and on artwork. */
private val GRID_LINE = Color(0x40505070)

/** A line every 10 mm over a page of [size]. */
fun DrawScope.drawGridLines(view: PageView, size: Size, color: Color = GRID_LINE) {
    val unit = 1.dp.toPx()
    val step = 10f * view.scale
    if (step < 4 * unit) return
    val width = (size.width.mm * view.scale).toFloat()
    val height = (size.height.mm * view.scale).toFloat()
    var x = step
    while (x < width) {
        drawLine(color, Offset(view.origin.x + x, view.origin.y), Offset(view.origin.x + x, view.origin.y + height), unit)
        x += step
    }
    var y = step
    while (y < height) {
        drawLine(color, Offset(view.origin.x, view.origin.y + y), Offset(view.origin.x + width, view.origin.y + y), unit)
        y += step
    }
}

/** The line of a measurement, with a mark across each end. */
fun DrawScope.drawMeasure(from: Offset, to: Offset, color: Color) {
    val unit = 1.dp.toPx()
    drawLine(color, from, to, 2 * unit)
    val length = hypot(to.x - from.x, to.y - from.y)
    if (length < 1f) return
    val across = Offset(-(to.y - from.y) / length, (to.x - from.x) / length) * (5 * unit)
    drawLine(color, from - across, from + across, 2 * unit)
    drawLine(color, to - across, to + across, 2 * unit)
}
