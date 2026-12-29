package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Part
import com.isycat.compose.ditto.PairField
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.NoticeBar
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Tone
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Floating
import com.isycat.compose.ditto.FloatingContent
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PathField
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.Table
import com.isycat.compose.ditto.TableColumn
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tree
import com.isycat.compose.ditto.TreeItem
import com.isycat.compose.ditto.floating
import com.isycat.dittoprint.model.DataTable
import com.isycat.dittoprint.model.FieldKind
import com.isycat.dittoprint.model.Frames
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Merge
import com.isycat.dittoprint.model.Page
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
                source = sourceOf(file), table = read,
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

/** Puts a frame for [column] on the template, clear of what is there, and chooses it: a picture frame for pictures, else text. */
fun PrintDoc.addField(column: String, kind: FieldKind) {
    val page = document.pages.first()
    val layer = (document.layerFor(LayerRole.COLOR) ?: document.layers.first()).id
    var made: String? = null
    edit("Add the field $column") { before ->
        before.adding(page.id) { id ->
            made = id
            if (kind == FieldKind.PICTURE) {
                val side = Length(minOf(page.size.width.mm, page.size.height.mm) * 0.45)
                Picture(id, Merge.field(column), layer, page.freePlace(side, side), source = Merge.field(column))
            } else {
                val width = page.size.width * 0.6
                TextFrame(id, Merge.field(column), layer, page.freePlace(width, Length(8.0)), text = Merge.field(column))
            }
        }?.first ?: before
    }
    pageId = page.id
    made?.let { selection = setOf(it) }
}

/** The place for a frame of this size that is nearest the middle of the page and clear of its objects; the middle where none is clear. */
internal fun Page.freePlace(width: Length, height: Length): Rect {
    val middle = Rect(bounds.centre.x - width / 2.0, bounds.centre.y - height / 2.0, width, height)
    val taken = objects.map { Frames.bounds(it.frame, it.rotation) }
    return generateSequence(0) { it + 1 }.takeWhile { it <= middle.y.mm }.flatMap { listOf(it, -it) }
        .map { middle.movedBy(Length.ZERO, Length(it.toDouble())) }
        .firstOrNull { place -> taken.none { it.x < place.right && place.x < it.right && it.y < place.bottom && place.y < it.bottom } } ?: middle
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
        layersSpec(doc),
    )
    val picture = chosen.singleOrNull() as? Picture
    val right = if (chosen.isNotEmpty()) (if (picture != null) listOf(PanelSpec("merge-field", "Field") { PictureFieldPanel(doc, merge, picture) }) else emptyList()) + objectPanels(doc, chosen)
    else listOf(
        PanelSpec("data", "Data") { DataPanel(doc, merge) },
        PanelSpec("merge-grid", "Grid", actions = { IconButton(PrintIcons.Grid, "Grid presets", { doc.gridPresets = true }, size = IconSize.Small) }) { MergeGridPanel(doc, merge, grid) },
    )
    val problems = mergeProblems(doc)
    val last = if (problems.isEmpty()) emptyList() else listOf(PanelSpec("merge-problems", "Problems (${problems.size})") { ProblemList(doc, problems) })
    return left + right + last
}

/** What stops a merge document from making what it should, in a sentence. [missing] is the picture that was looked for and not found, where that is it. */
class MergeProblem(val text: String, val missing: String? = null)

/** The choices of a merge document's filter: a column with few different values can be filtered by one of them. */
fun filterChoices(merge: Merge): List<Pair<String, String>> = merge.table.columns.flatMap { column ->
    val values = merge.table.rows.indices.map { merge.table.value(it, column) }.distinct()
    if (values.size in 2..MOST_FILTER_VALUES && values.size < merge.table.rows.size) values.map { column to it } else emptyList()
}

/** Makes only the rows whose column is the value of [choice]; all rows where it is null. */
fun PrintDoc.filterRows(choice: Pair<String, String>?) {
    if (choice != null) lastFilter = choice
    editMerge(if (choice == null) "Show all rows" else "Filter the rows") { it.copy(filterColumn = choice?.first, filterValue = choice?.second.orEmpty()) }
}

/** Asks for the file of the picture [source] that was not found, and puts a copy where the table says it is. */
private fun PrintDoc.findPicture(source: String) {
    val name = source.substringAfterLast('/').substringAfterLast('\\')
    PrintHost.askPicture("The file for “$name”") { chosen ->
        context.scope.launch {
            val to = pictures.path(source)
            val copied = runCatching {
                to.parent?.let { context.files.makeDirectories(it) }
                context.files.write(to, context.files.read(chosen))
            }
            if (copied.isFailure) notice = ExportNotice("${chosen.name} could not be copied to ${to.text}", copied.exceptionOrNull()?.message.orEmpty(), failed = true)
            else pictures.reload(source)
        }
    }
}

fun mergeProblems(doc: PrintDoc): List<MergeProblem> {
    val merge = doc.document.merge ?: return emptyList()
    val grid = doc.document.grid ?: return emptyList()
    val out = ArrayList<MergeProblem>()
    // With no table the template is repeated as it is, which is only wrong where it names a column.
    if (merge.table.columns.isEmpty()) { if (doc.document.unknownFields().isNotEmpty()) out += MergeProblem("No table is read yet. Choose one under Data, Source.") }
    else for (name in doc.document.unknownFields()) out += MergeProblem("The table has no column “$name”.")
    if (grid.fits(merge.paper).perSheet == 0) out += MergeProblem("The ${grid.noun.lowercase()} is larger than the paper.")
    // A picture that was looked for and not found, by the row that names it.
    val pictures = (doc.document.pages.first().objects.filterIsInstance<Picture>().flatMap { Merge.fields(it.source) } + listOfNotNull(merge.backFrom.takeIf { grid.printBacks })).distinct()
    for (column in pictures) {
        for (row in merge.rows()) {
            val value = merge.table.value(row, column)
            if (value.isNotBlank() && doc.pictures.failed(merge.picture(value))) {
                out += MergeProblem("Row ${row + 1}: “$value” is not in ${if (merge.pictures.isBlank()) "the table's directory" else pathText(merge.pictures)}.", merge.picture(value))
            }
        }
    }
    return out
}

@Composable
private fun ProblemList(doc: PrintDoc, problems: List<MergeProblem>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (problem in problems.take(8)) {
            val missing = problem.missing
            NoticeBar(problem.text, tone = Tone.Warning, inPanel = true, actions = if (missing == null) emptyList() else listOf(NoticeAction("Find file") { doc.findPicture(missing) }))
        }
        if (problems.size > 8) Text("And ${problems.size - 8} more.", Modifier.padding(horizontal = 4.dp), color = Ditto.colors.onSurfaceVariant)
    }
}

@Composable
private fun FieldsPanel(doc: PrintDoc, merge: Merge) {
    if (merge.table.columns.isEmpty()) {
        Text("The columns of the table are listed here once one is read.", Modifier.padding(4.dp), color = Ditto.colors.onSurfaceVariant, lines = 3)
        return
    }
    val used = doc.selected.flatMap { thing -> if (thing is TextFrame) Merge.fields(thing.text) else if (thing is Picture) Merge.fields(thing.source) else if (thing is com.isycat.dittoprint.model.Code) Merge.fields(thing.text) else emptyList() }
    Tree(
        merge.table.columns.map { column -> merge.table.kind(column).let { kind -> TreeItem(column, column, icon = icon(kind), detail = kind.label) } },
        setOfNotNull(used.singleOrNull()),
        // Pressing a field puts a frame for it on the template.
        { columns -> columns.singleOrNull()?.let { doc.addField(it, merge.table.kind(it)) } },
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
        pathText(merge.pictures), { typed -> doc.editMerge("Set the picture directory") { it.copy(pictures = typed.trim()) } },
        onBrowse = {
            doc.context.scope.launch {
                PrintHost.chooseDirectory("Pictures of the rows", doc.file.parent.takeIf { !doc.untitled })?.let { chosen ->
                    doc.editMerge("Set the picture directory") { it.copy(pictures = doc.sourceOf(chosen)) }
                }
            }
        },
        "Picture directory",
        modifier.dropPlace(doc.carrying, "pictures", field = true) { load, _ ->
            setsDirectory(load, "pictures", { "Take pictures from $it" }) { chosen -> doc.editMerge("Set the picture directory") { it.copy(pictures = doc.sourceOf(chosen)) } }
        },
        placeholder = "Beside the table",
    )
}

@Composable
private fun DataPanel(doc: PrintDoc, merge: Merge) {
    val table = merge.table
    PropertyRows {
        PropertyRow("Source") {
            PathField(
                pathText(merge.source), { typed -> if (typed.isNotBlank()) doc.readData(doc.pictures.path(typed.trim())) },
                onBrowse = { PrintHost.documents?.askOpen("Table to fill the template from", TABLES, "Spreadsheets") { doc.readData(it) } },
                "Source", Modifier.weight(1f).dropPlace(doc.carrying, TABLE_PLACE, field = true) { load, _ -> doc.table(load) }, icon = DittoIcons.Description, placeholder = "A spreadsheet or CSV file",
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
            val choices = filterChoices(merge)
            SelectField(
                listOf(Option<Pair<String, String>?>(null, "All rows")) + choices.map { (column, value) -> Option<Pair<String, String>?>(column to value, "$column is ${value.ifEmpty { "empty" }}", group = column) },
                merge.filterColumn?.let { it to merge.filterValue },
                { choice -> doc.filterRows(choice) }, "Filter", Modifier.weight(1f),
            )
        }
        PropertyRow("Pictures") { PictureDirectory(doc, merge, Modifier.weight(1f)) }
        val made = merge.records().size
        val noun = doc.document.grid?.noun.orEmpty().ifEmpty { "Cell" }
        val repeated = doc.document.grid?.fits(merge.paper)?.perSheet ?: 0
        PropertyRow("${noun}s") {
            ReadValue(if (merge.table.columns.isEmpty()) "$repeated, the template repeated" else "$made from ${merge.rows().size} ${if (merge.rows().size == 1) "row" else "rows"}", Modifier.weight(1f))
        }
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
                gridPresets(grid), grid.preset,
                { name -> allGridPresets(PrintPrefs.presets).map { it.grid }.firstOrNull { it.preset == name }?.let { preset -> change("Use the ${name.lowercase()} preset") { preset } } }, "Preset", Modifier.weight(1f),
            )
        }
        PropertyRow("Paper") {
            val upright = if (merge.paper.landscape) merge.paper.turned() else merge.paper
            SelectField(
                Paper.standard.map { Option(it.size, it.name, detail = "${mm(it.size.width)} × ${mm(it.size.height)} mm") }, upright,
                { size -> doc.editMerge("Set the paper") { it.copy(paper = if (it.paper.landscape) size.turned() else size) } }, "Paper", Modifier.weight(1f),
            )
        }
        PairField(
            "Card size", "W" to "H",
            Part(grid.cell.width.mm, { value -> change("Set $noun width") { it.withCell(Size(Length(value), it.cell.height)) } }, limits = cellLimits),
            Part(grid.cell.height.mm, { value -> change("Set $noun height") { it.withCell(Size(it.cell.width, Length(value))) } }, limits = cellLimits),
            unit = Measure.Millimetres,
        )
        PropertyRow("Pitch") {
            NumberField(grid.pitch.width.mm, { value -> change("Set pitch") { it.copy(pitch = Size(Length(value), it.pitch.height)) } }, "Pitch X", Modifier.weight(1f), Measure.Millimetres, limits = cellLimits, axis = Ditto.colors.axisX)
            NumberField(grid.pitch.height.mm, { value -> change("Set pitch") { it.copy(pitch = Size(it.pitch.width, Length(value))) } }, "Pitch Y", Modifier.weight(1f), Measure.Millimetres, limits = cellLimits, axis = Ditto.colors.axisY)
        }
        val fit = grid.fits(merge.paper)
        PropertyRow("Fits") { ReadValue(if (fit.perSheet == 0) "None: the $noun is larger than the paper" else "${fit.columns} × ${fit.rows}, ${fit.perSheet} per sheet", Modifier.weight(1f)) }
        PropertyRow("Cut lines") {
            SelectField(
                com.isycat.dittoprint.model.CutLines.entries.filter { it != com.isycat.dittoprint.model.CutLines.CROP_MARKS && it != com.isycat.dittoprint.model.CutLines.FOLD }.map { Option(it, it.label) },
                grid.cutLines, { lines -> change("Set cut lines") { it.copy(cutLines = lines) } }, "Cut lines", Modifier.weight(1f),
            )
        }
        SwitchRow("Print backs", grid.printBacks, { on -> change(if (on) "Print backs" else "Stop printing backs") { it.copy(printBacks = on) } })
        if (grid.printBacks) {
            PropertyRow("Back") {
                SelectField(
                    listOf(Option<String?>(null, "Same for all")) + merge.table.columns.filter { merge.table.kind(it) == FieldKind.PICTURE }.map { Option<String?>(it, "From $it") },
                    merge.backFrom, { column -> doc.editMerge("Set where backs come from") { it.copy(backFrom = column) } }, "Back", Modifier.weight(1f),
                )
            }
            if (merge.backFrom == null) PropertyRow("Picture") {
                fun set(file: FilePath) = change("Set the back picture") { it.copy(back = doc.sourceOf(file)) }
                PathField(
                    grid.back, { typed -> if (typed.isBlank()) change("Remove the back picture") { it.copy(back = "") } else set(doc.pictures.path(typed.trim())) },
                    onBrowse = { PrintHost.askPicture("Picture for every back") { set(it) } },
                    "Back picture", Modifier.weight(1f).dropPlace(doc.carrying, "back", field = true) { load, _ -> setsPicture(load, "back", "Set the back") { set(it) } }, icon = PrintIcons.Picture, placeholder = "A picture for every back",
                )
            }
        }
    }
}

/** How high a table of [rows] is: its names and rows, up to about five and a half of them. */
private fun tableHeight(rows: Int): Dp = minOf(TABLE_LINE * (rows + 1) + 12.dp, TABLE_LINE * 6.5f)

/** A row of a table, and the row of its columns' names. */
private val TABLE_LINE = 32.dp

/** The room the table of a merge document takes at the bottom of the view. */
fun mergeTableRoom(doc: PrintDoc): Dp {
    val rows = doc.document.merge?.table?.takeIf { it.columns.isNotEmpty() }?.rows?.size ?: return 0.dp
    return if (doc.mergeTable) tableHeight(rows) + 76.dp else 76.dp
}

/** The name over the template. It stays in view, beside the panels that end at [left], as the template is moved. */
@Composable
fun BoxScope.MergeLabels(doc: PrintDoc, left: Dp) {
    if (!doc.view.fitted) return
    val density = LocalDensity.current
    val at = with(density) { DpOffset(maxOf(doc.view.origin.x.toDp(), left + 16.dp), maxOf(doc.view.origin.y.toDp() - 28.dp, 16.dp)) }
    Text("Template", Modifier.offset(at.x, at.y), Ditto.type.body, Ditto.colors.onSurfaceVariant)
}

/** One of the sheets a merge document makes, beside its template, with the sheet before and after one press away. */
@Composable
fun BoxScope.MergeSheetView(doc: PrintDoc, from: Dp, right: Dp, under: Dp) {
    val made = doc.fronts
    val count = doc.document.mergedSheets().coerceAtLeast(1)
    val at = doc.mergeSheet.coerceIn(0, count - 1)
    val page = made.pages.getOrNull(at) ?: return
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    Column(Modifier.fillMaxSize().padding(start = from + 12.dp, end = right + 24.dp, top = 44.dp, bottom = 76.dp + under), Arrangement.Center) {
        Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Sheet ${at + 1} of $count", Modifier.padding(end = 8.dp), Ditto.type.body, Ditto.colors.onSurfaceVariant)
            if (count > 1) {
                IconButton(DittoIcons.KeyboardArrowLeft, "Sheet before", { doc.mergeSheet = at - 1 }, size = IconSize.Small, enabled = at > 0)
                IconButton(DittoIcons.KeyboardArrowRight, "Sheet after", { doc.mergeSheet = at + 1 }, size = IconSize.Small, enabled = at < count - 1)
            }
        }
        Canvas(Modifier.weight(1f, fill = false).aspectRatio((page.size.width.mm / page.size.height.mm).toFloat(), matchHeightConstraintsFirst = true)) {
            val scale = minOf(size.width / page.size.width.mm.toFloat(), size.height / page.size.height.mm.toFloat())
            // The sheet stands at the left, under its name.
            val origin = Offset(0f, 0f)
            drawPaper(page, origin, scale)
            clipRect(origin.x, origin.y, origin.x + page.size.width.mm.toFloat() * scale, origin.y + page.size.height.mm.toFloat() * scale) {
                drawObjects(made, page, origin, scale, art)
            }
        }
    }
}

/** The table a merge document is filled from, over the bottom of the view. Pressing a row shows the sheet it is on. */
@Composable
fun BoxScope.MergeTable(doc: PrintDoc, left: Dp, right: Dp) {
    val merge = doc.document.merge ?: return
    val table = merge.table
    if (table.columns.isEmpty()) return
    val name = merge.source.substringAfterLast('/').substringAfterLast('\\').ifEmpty { "Table" }
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).padding(start = left + 16.dp, end = right + 16.dp, bottom = 76.dp).widthIn(max = 800.dp).fillMaxWidth().dropPlace(doc.carrying, "table-panel", 12.dp) { load, _ -> doc.table(load, "table-panel") }.floating(Floating.Panel)) {
        // The columns share the table's width; a table with many keeps each wide enough to read and scrolls.
        val each = maxOf(96.dp, (maxWidth - 12.dp - 56.dp) / table.columns.size)
        FloatingContent {
            Column(Modifier.fillMaxWidth().padding(bottom = if (doc.mergeTable) 12.dp else 0.dp)) {
                Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), Ditto.type.body.copy(fontWeight = FontWeight.SemiBold), Ditto.colors.primary)
                    Text(if (table.rows.size == 1) "1 row" else "${table.rows.size} rows", Modifier.padding(end = 8.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant)
                    IconButton(DittoIcons.Refresh, "Read the table again", { doc.rereadData() }, size = IconSize.Small)
                    if (PrintHost.documents?.platform?.hasFileManager != false) IconButton(DittoIcons.OpenInNew, "Show the table's file", { PrintHost.reveal(doc.pictures.path(merge.source)) }, size = IconSize.Small, enabled = merge.source.isNotBlank())
                    IconButton(if (doc.mergeTable) DittoIcons.KeyboardArrowDown else DittoIcons.KeyboardArrowUp, if (doc.mergeTable) "Fold the table away" else "Unfold the table", { doc.mergeTable = !doc.mergeTable }, size = IconSize.Small)
                }
                if (!doc.mergeTable) return@Column
                val records = remember(merge) { merge.records() }
                val per = doc.document.grid?.fits(merge.paper)?.perSheet ?: 0
                val columns = remember(table, each) {
                    table.columns.mapIndexed { at, column ->
                        TableColumn<Int>(column, column, { table.rows[it].getOrElse(at) { "" } }, width = each, numeric = table.kind(column) == FieldKind.NUMBER)
                    }
                }
                val rows = remember(table) { table.rows.indices.toList() }
                Table(
                    rows, columns, { it }, Modifier.fillMaxWidth().height(tableHeight(rows.size)),
                    chosen = setOfNotNull(doc.mergeRow),
                    onChoose = { picked ->
                        val row = picked.lastOrNull()
                        doc.mergeRow = row
                        // The sheet the row's first cell is on.
                        val first = if (row != null) records.indexOf(row) else -1
                        if (first >= 0 && per > 0) doc.mergeSheet = first / per
                    },
                    numbers = true,
                )
            }
        }
    }
}
