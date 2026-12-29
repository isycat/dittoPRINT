package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Tool
import com.isycat.dittoprint.model.AlignTo
import com.isycat.dittoprint.model.Arrange
import com.isycat.dittoprint.model.Frames
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Merge
import com.isycat.dittoprint.model.PathLine
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PictureFit
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.UnitPoint

private fun AlignTo.icon() = when (this) {
    AlignTo.LEFT -> PrintIcons.AlignLeft
    AlignTo.CENTRE -> PrintIcons.AlignCentre
    AlignTo.RIGHT -> PrintIcons.AlignRight
    AlignTo.TOP -> PrintIcons.AlignTop
    AlignTo.MIDDLE -> PrintIcons.AlignMiddle
    AlignTo.BOTTOM -> PrintIcons.AlignBottom
}

/** Lines the chosen objects up: one to the page, several to the box round them all. */
fun PrintDoc.align(to: AlignTo) {
    val chosen = selected
    if (chosen.isEmpty()) return
    val within = if (chosen.size == 1) Rect(Length.ZERO, Length.ZERO, page.size.width, page.size.height)
    else Rect.around(chosen.map { Frames.bounds(it.frame, it.rotation) }) ?: return
    val moved = Arrange.align(chosen, within, to).associateBy { it.id }
    lastAlign = to.ordinal
    editSelected(to.label) { moved[it.id] ?: it }
}

fun PrintDoc.distribute(across: Boolean) {
    val moved = Arrange.distribute(selected, across).associateBy { it.id }
    lastSpread = if (across) 0 else 1
    editSelected(if (across) "Distribute across" else "Distribute down") { moved[it.id] ?: it }
}

/** A closed line on the layer of [role] along the frame of [under], turned as it is, and chosen. Null where the document has no such layer. */
private fun PrintDoc.addOver(under: PrintObject, role: LayerRole, step: String, name: String, made: (id: String, name: String, layer: String) -> PrintObject) {
    val layer = document.layerFor(role)?.id ?: return
    val on = pageId
    var added: String? = null
    edit(step) { before ->
        before.adding(on) { id ->
            added = id
            made(id, before.freeName(on, name), layer)
        }?.first ?: before
    }
    added?.let { selection = setOf(it) }
}

private fun alignTool(doc: PrintDoc): Tool {
    val all = AlignTo.entries.map { to -> Tool(to.label, to.icon(), listOf("A")) { doc.align(to) } }
    val shown = all[doc.lastAlign.coerceIn(0, all.size - 1)]
    return Tool(shown.name, shown.icon, shown.keys, family = all, onPick = shown.onPick)
}

private fun delete(doc: PrintDoc) = Tool("Delete", DittoIcons.Delete, listOf("Delete")) { doc.delete() }

/** What the action bar offers for the chosen objects. [textHeight] is how high a frame must be to hold its text. */
fun selectionTools(doc: PrintDoc, textHeight: (TextFrame) -> Length): List<List<Tool>> {
    val chosen = doc.selected
    val one = chosen.singleOrNull()
    if (one is TextFrame) return listOf(
        listOf(
            Tool("Edit text", DittoIcons.Edit, listOf("Enter")) { doc.editing = one.id },
            Tool("Fit frame to text", PrintIcons.FitText, enabled = one.text.isNotEmpty(), why = "The frame has no text.") {
                val height = textHeight(one)
                doc.editSelected("Fit frame to text") { it.placed(it.frame.copy(height = height)) }
            },
        ),
        listOf(alignTool(doc)),
        listOf(delete(doc)),
    )
    if (one is Picture) return listOf(
        listOf(
            Tool("Fit to frame", PrintIcons.FitFrame, on = one.fit == PictureFit.FIT) { doc.editSelected("Fit picture to frame") { (it as? Picture)?.copy(fit = PictureFit.FIT) ?: it } },
            Tool("Fill frame", PrintIcons.FillFrame, on = one.fit == PictureFit.FILL) { doc.editSelected("Fill frame with picture") { (it as? Picture)?.copy(fit = PictureFit.FILL) ?: it } },
            Tool("Cut line round it", PrintIcons.Cut, enabled = doc.document.layerFor(LayerRole.CUT) != null, why = "The document has no cut layer.") {
                doc.addOver(one, LayerRole.CUT, "Add cut line round ${one.name}", "Cut round ${one.name}") { id, name, layer ->
                    PathLine(id, name, layer, one.frame, one.rotation, points = listOf(UnitPoint(0.0, 0.0), UnitPoint(1.0, 0.0), UnitPoint(1.0, 1.0), UnitPoint(0.0, 1.0)), closed = true)
                }
            },
            Tool("White ink under it", PrintIcons.WhiteUnder, enabled = doc.document.layerFor(LayerRole.WHITE) != null, why = "The document has no white layer.") {
                doc.addOver(one, LayerRole.WHITE, "Add white ink under ${one.name}", "Under ${one.name}") { id, name, layer ->
                    Shape(id, name, layer, one.frame, one.rotation, fill = Ink.WHITE, stroke = null)
                }
            },
        ),
        listOf(alignTool(doc)),
        listOf(delete(doc)),
    )
    if (chosen.size > 1) {
        val spreads = listOf(
            Tool("Distribute across", PrintIcons.SpreadAcross, listOf("D"), enabled = chosen.size > 2, why = "Choose three objects or more.") { doc.distribute(true) },
            Tool("Distribute down", PrintIcons.SpreadDown, listOf("D"), enabled = chosen.size > 2, why = "Choose three objects or more.") { doc.distribute(false) },
        )
        val spread = spreads[doc.lastSpread.coerceIn(0, 1)]
        return listOf(
            listOf(alignTool(doc), Tool(spread.name, spread.icon, spread.keys, enabled = spread.enabled, why = spread.why, family = spreads, onPick = spread.onPick)),
            listOf(delete(doc)),
        )
    }
    return listOf(listOf(alignTool(doc)), listOf(delete(doc)))
}

/** The tool of a merge document that puts a column of its table on the template, as a text frame or into the text being typed. */
fun fieldTool(doc: PrintDoc): Tool? {
    val merge = doc.document.merge ?: return null
    val columns = merge.table.columns
    val all = columns.take(7).map { column -> Tool("Insert ${Merge.field(column)}", PrintIcons.Field) { doc.addField(column, merge.table.kind(column)) } }
    return if (all.isEmpty()) Tool("Insert field", PrintIcons.Field, enabled = false, why = "Read a table first, under Data, Source.") {}
    else Tool("Insert field", PrintIcons.Field, family = all, onPick = all.first().onPick)
}
