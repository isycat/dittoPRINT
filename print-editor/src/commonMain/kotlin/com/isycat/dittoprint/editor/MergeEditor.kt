package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Floating
import com.isycat.compose.ditto.FloatingContent
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ListItem
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PathField
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.SecondView
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.floating
import com.isycat.dittoprint.model.DataTable
import com.isycat.dittoprint.model.FieldKind
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Merge
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.mergedSheets
import com.isycat.dittoprint.model.unknownFields
import com.isycat.dittoprint.read.XlsxReader
import kotlinx.coroutines.launch
import toolkit.files.FilePath

val MERGE_PANELS_LEFT = listOf("fields")
val MERGE_PANELS_RIGHT = listOf("merge-field", "data", "merge-grid", "merge-problems")

private val cellLimits = Limits(5.0, 1000.0, soft = true, fills = false)

/** The files a table can be read from. */
private val TABLES = listOf("*.xlsx", "*.csv", "*.tsv", "*.txt")

private fun icon(kind: FieldKind) = when (kind) {
    FieldKind.TEXT -> PrintIcons.Text
    FieldKind.PICTURE -> PrintIcons.Picture
    FieldKind.NUMBER -> PrintIcons.Number
}

/** Changes what the document is merged from, as one undo step. */
private fun PrintDoc.editMerge(step: String, change: (Merge) -> Merge) = edit(step) { before -> before.merge?.let { before.copy(merge = change(it)) } ?: before }

/** [file] as the document keeps it: from the document's own directory where it is in there, else whole. */
private fun PrintDoc.kept(file: FilePath): String {
    val folder = this.file.parent
    return if (!untitled && folder != null && file.startsWith(folder)) file.relativeTo(folder) else file.text
}

/** Reads the table in [file] and makes it the document's data. What cannot be read is said in a notice. */
fun PrintDoc.readData(file: FilePath) {
    context.scope.launch {
        val table = runCatching {
            val bytes = context.files.read(file)
            if (file.name.endsWith(".xlsx", ignoreCase = true)) XlsxReader.read(bytes) else DataTable.csv(bytes.decodeToString())
        }
        val read = table.getOrNull()
        if (read == null || read.columns.isEmpty()) {
            notice = ExportNotice("${file.name} could not be read as a table", table.exceptionOrNull()?.message.orEmpty(), failed = true)
            return@launch
        }
        editMerge("Read ${file.name}") { merge ->
            merge.copy(
                source = kept(file), table = read,
                copiesFrom = merge.copiesFrom?.takeIf { it in read.columns }, sortBy = merge.sortBy?.takeIf { it in read.columns },
                filterColumn = merge.filterColumn?.takeIf { it in read.columns },
            )
        }
        mergeRow = null
    }
}

/** Reads the document's table again from its file. */
private fun PrintDoc.rereadData() {
    val source = document.merge?.source?.takeIf { it.isNotBlank() } ?: return
    readData(pictures.path(source))
}

/** Puts a frame for [column] in the middle of the template and chooses it: a picture frame for pictures, else text. */
private fun PrintDoc.addField(column: String, kind: FieldKind) {
    val page = document.pages.first()
    val layer = (document.layerFor(LayerRole.COLOR) ?: document.layers.first()).id
    val centre = page.bounds.centre
    var made: String? = null
    edit("Add the field $column") { before ->
        before.adding(page.id) { id ->
            made = id
            if (kind == FieldKind.PICTURE) {
                val side = Length(minOf(page.size.width.mm, page.size.height.mm) * 0.45)
                Picture(id, Merge.field(column), layer, Rect(centre.x - side / 2.0, centre.y - side / 2.0, side, side), source = Merge.field(column))
            } else {
                val width = page.size.width * 0.6
                TextFrame(id, Merge.field(column), layer, Rect(centre.x - width / 2.0, centre.y - Length(4.0), width, Length(8.0)), text = Merge.field(column))
            }
        }?.first ?: before
    }
    pageId = page.id
    made?.let { selection = setOf(it) }
}

/** The panels of a merge document: its fields and layers at the left; what is chosen, or its data and grid, at the right. */
@Composable
fun mergePanels(doc: PrintDoc): List<PanelSpec> {
    val merge = doc.document.merge ?: return emptyList()
    val grid = doc.document.grid ?: return emptyList()
    val chosen = doc.selected
    val left = listOf(
        PanelSpec(
            "fields", "Fields (${merge.table.columns.size})",
            actions = { IconButton(DittoIcons.Refresh, "Read the table again", { doc.rereadData() }, size = IconSize.Small, enabled = merge.source.isNotBlank()) },
        ) { FieldsPanel(doc, merge) },
        PanelSpec("layers", "Layers") { LayersPanel(doc) },
    )
    val picture = chosen.singleOrNull() as? Picture
    val right = if (chosen.isNotEmpty()) (if (picture != null) listOf(PanelSpec("merge-field", "Field") { PictureFieldPanel(doc, merge, picture) }) else emptyList()) + objectPanels(doc, chosen)
    else listOf(
        PanelSpec("data", "Data") { DataPanel(doc, merge) },
        PanelSpec("merge-grid", "Grid") { MergeGridPanel(doc, merge, grid) },
    )
    val problems = mergeProblems(doc)
    val last = if (problems.isEmpty()) emptyList() else listOf(PanelSpec("merge-problems", "Problems (${problems.size})") { ProblemList(problems) })
    return left + right + last
}

/** What stops a merge document from making what it should, each in a sentence. */
fun mergeProblems(doc: PrintDoc): List<String> {
    val merge = doc.document.merge ?: return emptyList()
    val grid = doc.document.grid ?: return emptyList()
    val out = ArrayList<String>()
    if (merge.table.columns.isEmpty()) out += "No table is read yet. Choose one under Data, Source."
    else for (name in doc.document.unknownFields()) out += "The table has no column “$name”."
    if (grid.fits(merge.paper).perSheet == 0) out += "The ${grid.noun.lowercase()} is larger than the paper."
    // A picture that was looked for and not found, by the row that names it.
    val pictures = doc.document.pages.first().objects.filterIsInstance<Picture>().flatMap { Merge.fields(it.source) }.distinct()
    for (column in pictures) {
        for (row in merge.rows()) {
            val value = merge.table.value(row, column)
            if (value.isNotBlank() && doc.pictures.failed(merge.picture(value))) {
                out += "Row ${row + 1}: “$value” is not in ${merge.pictures.ifBlank { "the document's directory" }}."
            }
        }
    }
    return out
}

@Composable
private fun ProblemList(problems: List<String>) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), Arrangement.spacedBy(6.dp)) {
        for (problem in problems.take(8)) Text(problem, color = Ditto.colors.warning, lines = 3)
        if (problems.size > 8) Text("And ${problems.size - 8} more.", color = Ditto.colors.onSurfaceVariant)
    }
}

@Composable
private fun FieldsPanel(doc: PrintDoc, merge: Merge) {
    if (merge.table.columns.isEmpty()) {
        Text("The columns of the table are listed here once one is read.", Modifier.padding(4.dp), color = Ditto.colors.onSurfaceVariant, lines = 3)
        return
    }
    val used = doc.selected.flatMap { thing -> if (thing is TextFrame) Merge.fields(thing.text) else if (thing is Picture) Merge.fields(thing.source) else emptyList() }
    ItemList(
        merge.table.columns.map { column -> merge.table.kind(column).let { kind -> ListItem(column, column, value = kind.label, icon = icon(kind)) } },
        used.singleOrNull(),
        // Pressing a field puts a frame for it on the template.
        { column -> if (column != null) doc.addField(column, merge.table.kind(column)) },
    )
}

@Composable
private fun PictureFieldPanel(doc: PrintDoc, merge: Merge, picture: Picture) {
    val field = Merge.fields(picture.source).singleOrNull()
    PropertyRows {
        PropertyRow("Field") {
            SelectField(
                listOf(Option<String?>(null, "None", detail = "One picture for every row")) + merge.table.columns.filter { merge.table.kind(it) == FieldKind.PICTURE }.map { Option<String?>(it, it) },
                field,
                { column -> doc.editSelected(if (column == null) "Take the field off the picture" else "Fill the picture from $column") { thing -> if (thing is Picture) thing.copy(source = column?.let { Merge.field(it) }.orEmpty(), pixelWidth = 0, pixelHeight = 0) else thing } },
                "Field", Modifier.weight(1f),
            )
        }
        if (field != null) PropertyRow("Directory") { PictureDirectory(doc, merge, Modifier.weight(1f)) }
    }
}

@Composable
private fun PictureDirectory(doc: PrintDoc, merge: Merge, modifier: Modifier) {
    PathField(
        merge.pictures, { typed -> doc.editMerge("Set the picture directory") { it.copy(pictures = typed.trim()) } },
        onBrowse = {
            doc.context.scope.launch {
                PrintHost.chooseDirectory("Pictures of the rows", doc.file.parent.takeIf { !doc.untitled })?.let { chosen ->
                    doc.editMerge("Set the picture directory") { it.copy(pictures = doc.kept(chosen)) }
                }
            }
        },
        "Picture directory", modifier, placeholder = "Beside the document",
    )
}

@Composable
private fun DataPanel(doc: PrintDoc, merge: Merge) {
    val table = merge.table
    PropertyRows {
        PropertyRow("Source") {
            PathField(
                merge.source, { typed -> if (typed.isNotBlank()) doc.readData(doc.pictures.path(typed.trim())) },
                onBrowse = { PrintHost.documents?.askOpen("Table to fill the template from", TABLES, "Spreadsheets") { doc.readData(it) } },
                "Source", Modifier.weight(1f), icon = DittoIcons.TableChart, placeholder = "A spreadsheet or CSV file",
            )
        }
        PropertyRow("Copies from") {
            SelectField(
                listOf(Option<String?>(null, "One of each")) + table.columns.filter { table.kind(it) == FieldKind.NUMBER }.map { Option<String?>(it, it) },
                merge.copiesFrom, { column -> doc.editMerge("Set where copies come from") { it.copy(copiesFrom = column) } }, "Copies from", Modifier.weight(1f),
            )
        }
        PropertyRow("Sort by") {
            SelectField(
                listOf(Option<String?>(null, "Row order")) + table.columns.map { Option<String?>(it, it) },
                merge.sortBy, { column -> doc.editMerge("Sort the rows") { it.copy(sortBy = column) } }, "Sort by", Modifier.weight(1f),
            )
        }
        PropertyRow("Filter") {
            // A column with few different values can be filtered by one of them.
            val choices = table.columns.flatMap { column ->
                val values = table.rows.indices.map { table.value(it, column) }.distinct()
                if (values.size in 2..MOST_FILTER_VALUES && values.size < table.rows.size) values.map { column to it } else emptyList()
            }
            SelectField(
                listOf(Option<Pair<String, String>?>(null, "All rows")) + choices.map { (column, value) -> Option<Pair<String, String>?>(column to value, "$column is ${value.ifEmpty { "empty" }}", group = column) },
                merge.filterColumn?.let { it to merge.filterValue },
                { choice -> doc.editMerge("Filter the rows") { it.copy(filterColumn = choice?.first, filterValue = choice?.second.orEmpty()) } }, "Filter", Modifier.weight(1f),
            )
        }
        PropertyRow("Pictures") { PictureDirectory(doc, merge, Modifier.weight(1f)) }
        val made = merge.records().size
        val noun = doc.document.grid?.noun.orEmpty().ifEmpty { "Cell" }
        PropertyRow("${noun}s") { ReadValue("$made from ${merge.rows().size} ${if (merge.rows().size == 1) "row" else "rows"}", Modifier.weight(1f)) }
    }
}

private const val MOST_FILTER_VALUES = 12

@Composable
private fun MergeGridPanel(doc: PrintDoc, merge: Merge, grid: GridLayout) {
    val noun = grid.noun.lowercase()
    // The template is one cell, so its page follows the cell's size.
    fun change(step: String, change: (GridLayout) -> GridLayout) = doc.edit(step) { before ->
        val next = change(before.grid ?: grid)
        before.copy(grid = next, pages = before.pages.mapIndexed { index, page -> if (index == 0) page.copy(size = next.cell) else page })
    }
    PropertyRows {
        PropertyRow("Preset") {
            SelectField(
                GridLayout.presets.map { Option(it.preset, it.preset, detail = "${mm(it.cell.width)} × ${mm(it.cell.height)} mm") }, grid.preset,
                { name -> GridLayout.presets.firstOrNull { it.preset == name }?.let { preset -> change("Use the ${name.lowercase()} preset") { preset } } }, "Preset", Modifier.weight(1f),
            )
        }
        PropertyRow("Paper") {
            val upright = if (merge.paper.landscape) merge.paper.turned() else merge.paper
            SelectField(
                Paper.standard.map { Option(it.size, it.name, detail = "${mm(it.size.width)} × ${mm(it.size.height)} mm") }, upright,
                { size -> doc.editMerge("Set the paper") { it.copy(paper = if (it.paper.landscape) size.turned() else size) } }, "Paper", Modifier.weight(1f),
            )
        }
        PropertyRow("${grid.noun} size") {
            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                NumberField(grid.cell.width.mm, { value -> change("Set $noun width") { it.withCell(Size(Length(value), it.cell.height)) } }, "${grid.noun} width", Modifier.weight(1f), Measure.Millimetres, limits = cellLimits, word = "W")
                NumberField(grid.cell.height.mm, { value -> change("Set $noun height") { it.withCell(Size(it.cell.width, Length(value))) } }, "${grid.noun} height", Modifier.weight(1f), Measure.Millimetres, limits = cellLimits, word = "H")
            }
        }
        PropertyRow("Pitch") {
            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                NumberField(grid.pitch.width.mm, { value -> change("Set pitch") { it.copy(pitch = Size(Length(value), it.pitch.height)) } }, "Pitch across", Modifier.weight(1f), Measure.Millimetres, limits = cellLimits, word = "X")
                NumberField(grid.pitch.height.mm, { value -> change("Set pitch") { it.copy(pitch = Size(it.pitch.width, Length(value))) } }, "Pitch down", Modifier.weight(1f), Measure.Millimetres, limits = cellLimits, word = "Y")
            }
        }
        val fit = grid.fits(merge.paper)
        PropertyRow("Fits") { ReadValue(if (fit.perSheet == 0) "None: the $noun is larger than the paper" else "${fit.columns} × ${fit.rows}, ${fit.perSheet} per sheet", Modifier.weight(1f)) }
        PropertyRow("Cut lines") {
            SelectField(
                com.isycat.dittoprint.model.CutLines.entries.filter { it != com.isycat.dittoprint.model.CutLines.CROP_MARKS && it != com.isycat.dittoprint.model.CutLines.FOLD }.map { Option(it, it.label) },
                grid.cutLines, { lines -> change("Set cut lines") { it.copy(cutLines = lines) } }, "Cut lines", Modifier.weight(1f),
            )
        }
    }
}

/** The small view of a merge document: one of the sheets it makes, with the sheet before and after one press away. */
@Composable
fun BoxScope.MergeSheetView(doc: PrintDoc, place: SecondPlace, right: Dp) {
    if (!doc.mergeView) return
    val made = doc.output
    val count = doc.document.mergedSheets().coerceAtLeast(1)
    val at = doc.mergeSheet.coerceIn(0, count - 1)
    val page = made.pages.getOrNull(at) ?: return
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    SecondView(
        "Sheet ${at + 1} of $count", { doc.mergeView = false },
        Modifier.align(Alignment.BottomEnd).padding(end = right + 16.dp, bottom = 76.dp).offset(place.moved.x, place.moved.y).size(place.size),
        onDrag = { place.moved += it },
        onSize = { place.size = DpSize((place.size.width + it.x).coerceIn(200.dp, 640.dp), (place.size.height + it.y).coerceIn(200.dp, 640.dp)) },
    ) {
        Canvas(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 40.dp)) {
            val scale = minOf(size.width / page.size.width.mm.toFloat(), size.height / page.size.height.mm.toFloat())
            val origin = Offset((size.width - page.size.width.mm.toFloat() * scale) / 2, (size.height - page.size.height.mm.toFloat() * scale) / 2)
            drawPaper(page, origin, scale)
            clipRect(origin.x, origin.y, origin.x + page.size.width.mm.toFloat() * scale, origin.y + page.size.height.mm.toFloat() * scale) {
                drawObjects(made, page, origin, scale, art)
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(DittoIcons.KeyboardArrowLeft, "Sheet before", { doc.mergeSheet = at - 1 }, size = IconSize.Small, enabled = at > 0)
            Text("${at + 1} / $count", Modifier.widthIn(min = 48.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant, align = TextAlign.Center)
            IconButton(DittoIcons.KeyboardArrowRight, "Sheet after", { doc.mergeSheet = at + 1 }, size = IconSize.Small, enabled = at < count - 1)
        }
    }
}

/** The table a merge document is filled from, over the bottom of the view. Pressing a row shows the sheet it is on. */
@Composable
fun BoxScope.MergeTable(doc: PrintDoc, left: Dp, right: Dp, place: SecondPlace) {
    val merge = doc.document.merge ?: return
    val table = merge.table
    if (table.columns.isEmpty()) return
    val name = merge.source.substringAfterLast('/').substringAfterLast('\\').ifEmpty { "Table" }
    // The table stops short of the small view of the sheets while that is open.
    val view = if (doc.mergeView) place.size.width + 12.dp else 0.dp
    Box(Modifier.align(Alignment.BottomCenter).padding(start = left + 16.dp, end = right + 16.dp + view, bottom = 76.dp).widthIn(max = 800.dp).fillMaxWidth().floating(Floating.Panel)) {
        FloatingContent {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), Ditto.type.body.copy(fontWeight = FontWeight.SemiBold), Ditto.colors.primary)
                    Text(if (table.rows.size == 1) "1 row" else "${table.rows.size} rows", Modifier.padding(end = 8.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant)
                    IconButton(DittoIcons.Refresh, "Read the table again", { doc.rereadData() }, size = IconSize.Small)
                    IconButton(if (doc.mergeTable) DittoIcons.KeyboardArrowDown else DittoIcons.KeyboardArrowUp, if (doc.mergeTable) "Fold the table away" else "Unfold the table", { doc.mergeTable = !doc.mergeTable }, size = IconSize.Small)
                }
                if (!doc.mergeTable) return@Column
                val numbers = remember(table) { table.columns.map { table.kind(it) == FieldKind.NUMBER } }
                @Composable
                fun Line(index: String, values: List<String>, head: Boolean, chosen: Boolean, onPress: (() -> Unit)?) {
                    Row(
                        Modifier.fillMaxWidth().height(if (head) 34.dp else 30.dp)
                            .background(if (chosen) Ditto.colors.secondaryContainer else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                            .let { if (onPress != null) it.clickable(onClick = onPress) else it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(index, Modifier.width(44.dp).padding(start = 12.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant)
                        values.forEachIndexed { column, value ->
                            Text(
                                value, Modifier.weight(1f).padding(horizontal = 6.dp), if (head) Ditto.type.body.copy(fontWeight = FontWeight.SemiBold) else Ditto.type.body,
                                align = if (numbers[column]) TextAlign.End else TextAlign.Start,
                            )
                        }
                    }
                }
                Line("", table.columns, head = true, chosen = false, onPress = null)
                val records = remember(merge) { merge.records() }
                val per = doc.document.grid?.fits(merge.paper)?.perSheet ?: 0
                ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 152.dp)) {
                    for (row in table.rows.indices) {
                        Line((row + 1).toString(), table.rows[row], head = false, chosen = doc.mergeRow == row) {
                            doc.mergeRow = row
                            // The sheet the row's first cell is on.
                            val first = records.indexOf(row)
                            if (first >= 0 && per > 0) {
                                doc.mergeSheet = first / per
                                doc.mergeView = true
                            }
                        }
                    }
                }
            }
        }
    }
}
