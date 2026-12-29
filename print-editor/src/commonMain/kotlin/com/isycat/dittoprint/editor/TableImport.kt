package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.AnswerRow
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.DialogFrame
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.NoticeBar
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.PathField
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tone
import com.isycat.dittoprint.model.CARD
import com.isycat.dittoprint.model.CardDesign
import com.isycat.dittoprint.model.DataTable
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.FieldKind
import com.isycat.dittoprint.model.Fields
import com.isycat.dittoprint.model.PictureColumns
import com.isycat.dittoprint.model.PictureFile
import com.isycat.dittoprint.model.cardDesign
import com.isycat.dittoprint.model.fillingCards
import com.isycat.dittoprint.model.pictureColumns
import com.isycat.dittoprint.model.startingDesign
import com.isycat.dittoprint.read.XlsxReader
import kotlinx.coroutines.launch
import toolkit.files.FilePath

/** The files a table can be read from. */
private val TABLES = TABLE_FILES.map { "*.$it" }

/** A table that is being brought into a sheet, while its dialog is open. Nothing of it is kept in the document but the cards. */
class TableImport {
    var file: FilePath? by mutableStateOf(null)
        internal set
    var table: DataTable? by mutableStateOf(null)
        internal set

    /** Why the file could not be read, or null. */
    var problem: String? by mutableStateOf(null)
        internal set

    /** Where the columns of pictures go, as the person chose; null while they go where they do by themselves. */
    var pictures: PictureColumns? by mutableStateOf(null)
        internal set
    var running by mutableStateOf(false)
        internal set

    fun columns(design: CardDesign): PictureColumns {
        val table = table ?: return emptyMap()
        val ids = design.pictures.map { it.id } + CARD
        return (pictures ?: design.pictureColumns(table)).filter { it.value in ids && it.key in table.columns }
    }
}

/** The card a table fills: the chosen one where it has a name in braces, else the first that has. */
internal val PrintDoc.tableDesign: CardDesign? get() = document.cardDesign(item)

/** Opens the dialog that makes a card for each row of a table, with [file] read where one is given. */
fun PrintDoc.importTable(file: FilePath? = null) {
    if (document.kind != DocumentKind.SHEET) return
    tableImport = TableImport()
    if (file != null) readTable(file)
}

/** Reads the table in [file] for the open dialog, which says so where it does not read. */
internal fun PrintDoc.readTable(file: FilePath) {
    val state = tableImport ?: return
    state.file = file
    context.scope.launch {
        val read = runCatching {
            val bytes = context.files.read(file)
            when (file.extension.lowercase()) {
                "xlsx" -> XlsxReader.read(bytes)
                "csv", "tsv" -> DataTable.csv(DataTable.text(bytes), tabs = file.extension.equals("tsv", ignoreCase = true))
                else -> throw IllegalArgumentException("dittoPRINT reads xlsx, csv and tsv files")
            }
        }
        // Another file may have been chosen since.
        if (state.file != file) return@launch
        val table = read.getOrNull()?.takeIf { it.columns.isNotEmpty() }
        state.table = table
        state.pictures = null
        state.problem = when {
            table == null -> listOfNotNull("${file.name} could not be read as a table", read.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }).joinToString(": ")
            table.rows.isEmpty() -> "${file.name} has names in its first row and nothing under them"
            else -> null
        }
    }
}

/** Makes the cards of the open dialog as one undo step, and closes it. */
internal suspend fun PrintDoc.makeCards() {
    val state = tableImport ?: return
    val table = state.table?.takeIf { it.rows.isNotEmpty() } ?: return
    val file = state.file ?: return
    val design = tableDesign ?: return
    if (state.running) return
    state.running = true
    try {
        val columns = state.columns(design)
        val shown = table.columns.filter { column -> table.kind(column) == FieldKind.PICTURE && (column in columns || design.fields.any { it.equals(column, ignoreCase = true) }) }
        val values = shown.flatMap { column -> table.rows.indices.map { table.value(it, column) } }.filter { it.isNotBlank() }.distinct()
        // A picture is named from the table's directory, or with its whole path.
        fun place(value: String) = FilePath.of(value.trim()).let { if (it.isAbsolute) it else file.parent?.resolve(it.text) ?: it }
        val pictures = values.associateWith { value ->
            val read = pictureOf(place(value))
            if (read == null) null else PictureFile(sourceOf(place(value)), read.pixelWidth, read.pixelHeight)
        }
        var made = emptyList<String>()
        edit("Import ${file.name}") { before ->
            before.fillingCards(design, table, columns) { value -> pictures[value] ?: PictureFile(sourceOf(place(value))) }.also { made = it.second }.first
        }
        tableImport = null
        onBack = false
        selection = emptySet()
        items = made.toSet()
        val missing = pictures.values.count { it == null }
        if (missing > 0) notice = ExportNotice(
            "${counted(missing, "picture")} of ${file.name} ${if (missing == 1) "was" else "were"} not found", "Drop the directory ${if (missing == 1) "it is" else "they are"} in on the window.", failed = true,
        )
    } finally {
        state.running = false
    }
}

/** What a dropped table does on a sheet: it opens the dialog with it. */
internal fun PrintDoc.takesTable(load: Load): Landing? {
    if (document.kind != DocumentKind.SHEET) return null
    val table = load.tables.firstOrNull() ?: return null
    val left = load.things.filter { it !== table }.map { it.file?.name }
    return Landing(Mark.OPEN, "Import ${table.file?.name ?: "the table"}", Load.leftOut(left), files = listOf(table.file), ground = tableImport == null) { table.file?.let { if (tableImport == null) importTable(it) else readTable(it) } }
}

/** Asks for a table and shows which of its columns the design has, before its rows become cards. */
@Composable
fun TableImportDialog(doc: PrintDoc) {
    val state = doc.tableImport ?: return
    val close = { if (!state.running) doc.tableImport = null }
    val design = doc.tableDesign
    val table = state.table?.takeIf { it.rows.isNotEmpty() }
    val noun = (doc.document.grid?.noun ?: "Card").lowercase()
    val ready = design != null && table != null
    val run: () -> Unit = { doc.context.scope.launch { doc.makeCards() } }
    DialogFrame("Import table", close, Modifier.width(560.dp), onEnter = { if (ready && !state.running) run() }) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp), Arrangement.spacedBy(14.dp)) {
            Text("Makes one $noun for each row. The first row of the table holds the names of its columns.", color = Ditto.colors.onSurfaceVariant, lines = 3)
            PropertyRows {
                PropertyRow("File") {
                    PathField(
                        state.file?.let { pathText(it.text) }.orEmpty(), { typed -> if (typed.isNotBlank()) doc.readTable(FilePath.of(typed.trim())) },
                        onBrowse = { PrintHost.documents?.askOpen("Import table", TABLES, "Tables") { doc.readTable(it) } },
                        "File", Modifier.weight(1f).dropPlace(doc.carrying, "table-file", field = true, inDialog = true) { load, _ -> doc.takesTable(load) },
                        DittoIcons.Description, placeholder = "An xlsx, csv or tsv file",
                    )
                }
            }
            state.problem?.let { NoticeBar(it, tone = Tone.Warning, inPanel = true) }
            if (table != null) {
                if (design == null) {
                    NoticeBar("No $noun has a name such as ${Fields.written(table.columns.first())} in a text yet. That $noun is the design the rows fill.", tone = Tone.Warning, inPanel = true)
                    Button("Add a $noun with these names", { doc.edit("Add a $noun for ${state.file?.name}") { it.startingDesign(table) } }, icon = DittoIcons.Add)
                }
                ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) { Columns(doc, state, table, design) }
                val absent = design?.fields.orEmpty().filter { name -> table.columns.none { it.equals(name, ignoreCase = true) } }
                if (absent.isNotEmpty()) NoticeBar("The table has no column ${absent.joinToString(" or ")}. That text stays as it is.", tone = Tone.Warning, inPanel = true)
            }
            AnswerRow(if (table == null) "Import" else "Make ${counted(table.rows.size, noun)}", run, onCancel = close, enabled = ready, busy = state.running, gap = 8.dp) {
                if (design != null) Text("Design: ${design.item?.name ?: "the text on sheet ${design.cell / (doc.document.grid?.fits(doc.document.sheet)?.perSheet ?: 1) + 1}"}", color = Ditto.colors.onSurfaceVariant)
            }
        }
    }
}

/** Each column of the table with what it fills. */
@Composable
private fun Columns(doc: PrintDoc, state: TableImport, table: DataTable, design: CardDesign?) {
    val chosen = if (design == null) emptyMap() else state.columns(design)
    PropertyRows {
        for (column in table.columns) PropertyRow(column) {
            val named = design?.uses(column) == true
            val places = if (design == null || named || table.kind(column) != FieldKind.PICTURE) emptyList()
            else design.pictures.map { Option<String?>(it.id, "Picture ${it.name}") } + if (design.item?.images?.isNotEmpty() == true) listOf(Option<String?>(CARD, "The card's own picture")) else emptyList()
            if (places.isEmpty()) ReadValue(if (named) "Fills ${Fields.written(column)}" else "Not used. Write ${Fields.written(column)} in a text to use it.", Modifier.weight(1f))
            else SelectField(
                listOf(Option<String?>(null, "Not used")) + places, chosen[column],
                { place -> state.pictures = chosen.filterKeys { it != column }.filterValues { it != place } + if (place == null) emptyMap() else mapOf(column to place) },
                column, Modifier.weight(1f),
            )
        }
    }
}
