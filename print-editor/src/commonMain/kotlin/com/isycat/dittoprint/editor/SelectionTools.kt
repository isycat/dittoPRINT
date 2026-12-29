package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Tool
import com.isycat.dittoprint.model.combines
import com.isycat.dittoprint.model.combined
import com.isycat.dittoprint.model.Combined
import com.isycat.dittoprint.model.repeating
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.GridLayout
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

/** Opens a new grid document that repeats [things] of this page over a sheet. Its pictures keep their files. */
fun PrintDoc.makeGrid(things: List<PrintObject> = selected) {
    val whole = things.map { if (it is Picture && it.source.isNotEmpty() && Merge.fields(it.source).isEmpty()) it.copy(source = pictures.path(it.source).text) else it }
    val made = document.repeating(page, whole) ?: return
    PrintHost.documents?.show(PrintType.started(context, made), PrintType)
}

/** The Grid tool's family: this page's objects as a grid, and the grid presets. Each opens a new document. */
fun gridTools(doc: PrintDoc): List<Tool> {
    fun preset(name: String, key: String, at: Int, grid: GridLayout) = Tool(name, gridIcon(grid.preset), listOf("G", key)) {
        doc.lastGrid = at
        PrintHost.documents?.show(PrintType.started(doc.context, PrintDocument.sheet(grid)), PrintType)
    }
    return listOf(
        Tool("Grid of this page's objects", PrintIcons.Grid, listOf("G", "G"), enabled = doc.page.objects.isNotEmpty(), why = "The page is empty.") {
            doc.lastGrid = 0
            doc.makeGrid(doc.page.objects)
        },
        preset("Card sheet", "C", 1, GridLayout.CARD_SHEET), preset("Labels", "L", 2, GridLayout.LABELS),
        preset("Stickers", "S", 3, GridLayout.STICKERS), preset("Business cards", "B", 4, GridLayout.BUSINESS_CARDS),
        Tool("Grid presets", PrintIcons.Grid, listOf("G", "P")) { doc.gridPresets = true },
    )
}

/** Opens a new kirigami document. Its panel sets the preset and the size. */
fun PrintDoc.newKirigami() {
    PrintHost.documents?.show(PrintType.started(context, PrintDocument.kirigami(Kirigami())), PrintType)
}

/** Starts or ends the cropping of [picture]. */
fun PrintDoc.crop(picture: Picture) {
    cropping = if (cropping == picture.id || picture.pixelWidth <= 0 || picture.pixelHeight <= 0) null else picture.id
}

/** Types in the text [frame] shows: a frame that goes on from another has its text in the first frame of its chain. */
fun PrintDoc.editText(frame: TextFrame) {
    val head = Flow.head(page.objects, frame)
    selection = setOf(head.id)
    editing = head.id
}

/** Lets the text of the frame [from] go on in [into]. What [into] held is added to the end of the chain's text. */
fun PrintDoc.continueIn(from: String, into: TextFrame) {
    val source = page.find(from) as? TextFrame ?: return
    val head = Flow.head(page.objects, source)
    // A frame the text already runs through cannot take it a second time.
    if (Flow.chain(page.objects, head).any { it.id == into.id } || page.objects.filterIsInstance<TextFrame>().any { it.continuesIn == into.id }) {
        notice = ExportNotice("The text already runs through ${into.name}.", failed = true)
        return
    }
    val on = pageId
    edit("Continue ${source.name} in ${into.name}") { before ->
        val added = if (into.text.isEmpty()) head.text else if (head.text.isEmpty()) into.text else head.text + "\n" + into.text
        before.withObject(on, head.id) { (it as TextFrame).copy(text = added) }
            .withObject(on, source.id) { (it as TextFrame).copy(continuesIn = into.id) }
            .withObject(on, into.id) { (it as TextFrame).copy(text = "") }
    }
    selection = setOf(source.id)
}

/** Ends the chain after [frame]: the frames after it start empty, and the text stays in the frames before. */
fun PrintDoc.stopContinuing(frame: TextFrame) {
    val on = pageId
    edit("Stop continuing ${frame.name}") { it.withObject(on, frame.id) { thing -> (thing as TextFrame).copy(continuesIn = null) } }
}

/** Makes the chosen objects one group, or lets the groups they are in go. */
fun PrintDoc.group(on: Boolean) {
    val ids = selection
    if (ids.size < 2) return
    edit(if (on) "Group ${ids.size} objects" else "Ungroup") { before -> before.page(pageId)?.let { before.withPage(if (on) it.grouping(ids) else it.ungrouping(ids)) } ?: before }
    selection = ids
}

/** Makes the chosen shapes one path round them all, with the look of the one in front. Says why where they make none. */
fun PrintDoc.combine() {
    val things = selected
    if (things.size < 2 || !things.all(::combines)) return
    val ids = things.map { it.id }.toSet()
    val on = pageId
    val id = "object-${document.nextId}"
    val (path, result) = combined(things, id, document.freeName(on, "Combined shape"))
    if (path == null) {
        notice = ExportNotice(if (result == Combined.Gap) "The shapes enclose a gap, which one outline cannot keep." else "The shapes do not all touch.", failed = true)
        return
    }
    edit("Combine ${things.size} shapes") { before ->
        val at = before.page(on)?.objects?.indexOfFirst { it.id in ids } ?: return@edit before
        val cleared = before.removing(on, ids)
        val page = cleared.page(on) ?: return@edit before
        cleared.withPage(page.copy(objects = page.objects.take(at) + path + page.objects.drop(at))).copy(nextId = before.nextId + 1)
    }
    selection = setOf(id)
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
            Tool("Edit text", DittoIcons.Edit, listOf("Enter")) { doc.editText(one) },
            if (one.continuesIn != null) Tool("Stop continuing in another frame", DittoIcons.LinkOff) { doc.stopContinuing(one) }
            else Tool("Continue in another frame", DittoIcons.Link, on = doc.continuing == one.id) { doc.continuing = if (doc.continuing == one.id) null else one.id },
            Tool("Fit frame to text", PrintIcons.FitFrame, enabled = one.text.isNotEmpty(), why = "The frame has no text.") {
                val height = textHeight(one)
                doc.editSelected("Fit frame to text") { it.placed(it.frame.copy(height = height)) }
            },
        ),
        listOf(alignTool(doc)),
        listOf(delete(doc)),
    )
    if (one is Picture) return listOf(
        listOf(
            Tool("Crop", DittoIcons.Crop, listOf("Enter"), on = doc.cropping == one.id, enabled = one.pixelWidth > 0 && one.pixelHeight > 0, why = "The picture's file is not read.") { doc.crop(one) },
            Tool("Fit to frame", PrintIcons.FitFrame, on = one.crop == null && one.fit == PictureFit.FIT) { doc.editSelected("Fit picture to frame") { (it as? Picture)?.copy(fit = PictureFit.FIT, crop = null) ?: it } },
            Tool("Fill frame", PrintIcons.FillFrame, on = one.crop == null && one.fit == PictureFit.FILL) { doc.editSelected("Fill frame with picture") { (it as? Picture)?.copy(fit = PictureFit.FILL, crop = null) ?: it } },
            Tool("Cut line round it", PrintIcons.Cut, enabled = doc.document.layerFor(LayerRole.CUT) != null, why = "The document has no cut layer.") {
                doc.addOver(one, LayerRole.CUT, "Add cut line round ${one.name}", "Cut round ${one.name}") { id, name, layer ->
                    PathLine(id, name, layer, one.frame, one.rotation, points = listOf(UnitPoint(0.0, 0.0), UnitPoint(1.0, 0.0), UnitPoint(1.0, 1.0), UnitPoint(0.0, 1.0)), closed = true)
                }
            },
            Tool("White ink under it", PrintIcons.Layers, enabled = doc.document.layerFor(LayerRole.WHITE) != null, why = "The document has no white layer.") {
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
        val grouped = doc.page.isGrouped(doc.selection)
        return listOf(
            listOf(
                alignTool(doc), Tool(spread.name, spread.icon, spread.keys, enabled = spread.enabled, why = spread.why, family = spreads, onPick = spread.onPick),
                if (grouped) Tool("Ungroup", PrintIcons.Ungroup, listOf("Ctrl", "Shift", "G")) { doc.group(false) } else Tool("Group", PrintIcons.Group, listOf("Ctrl", "G")) { doc.group(true) },
                Tool("Make grid", PrintIcons.Grid, listOf("G")) { doc.makeGrid() },
                Tool("Combine shapes", PrintIcons.Combine, enabled = chosen.all(::combines), why = "Only shapes and closed paths combine.") { doc.combine() },
            ),
            listOf(delete(doc)),
        )
    }
    return listOf(listOf(alignTool(doc)), listOf(delete(doc)))
}

/** The tool of a merge document that puts a column of its table on the template, as a text frame or into the text being typed. */
/** The tool that filters a merge document's rows: a press sets the last filter or takes it off, a hold lists them all. */
fun filterTool(doc: PrintDoc): Tool? {
    val merge = doc.document.merge ?: return null
    val choices = filterChoices(merge)
    val now = merge.filterColumn?.let { it to merge.filterValue }
    if (choices.isEmpty()) return Tool("Filter rows", PrintIcons.Filter, enabled = false, why = if (merge.table.columns.isEmpty()) "Read a table first, under Data, Source." else "No column has few enough different values to filter by.") {}
    return Tool(
        "Filter rows", PrintIcons.Filter,
        menu = {
            listOf(MenuItem("All rows", checked = now == null) { doc.filterRows(null) }) +
                choices.map { choice -> MenuItem("${choice.first} is ${choice.second.ifEmpty { "empty" }}", checked = choice == now) { doc.filterRows(choice) } }
        },
        on = now != null,
    ) { doc.filterRows(if (now != null) null else doc.lastFilter?.takeIf { it in choices } ?: choices.first()) }
}

fun fieldTool(doc: PrintDoc): Tool? {
    val merge = doc.document.merge ?: return null
    val columns = merge.table.columns
    val all = columns.take(7).map { column -> Tool("Insert ${Merge.field(column)}", PrintIcons.Field) { doc.addField(column, merge.table.kind(column)) } }
    return if (all.isEmpty()) Tool("Insert field", PrintIcons.Field, enabled = false, why = "Read a table first, under Data, Source.") {}
    else Tool("Insert field", PrintIcons.Field, family = all, onPick = all.first().onPick)
}
