package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable

/** What a column of a data table holds, as its values show. */
enum class FieldKind(val label: String) { TEXT("Text"), PICTURE("Picture"), NUMBER("Number") }

/** Rows of text under named columns, as read from a spreadsheet. */
@Serializable
data class DataTable(val columns: List<String> = emptyList(), val rows: List<List<String>> = emptyList()) {
    fun value(row: Int, column: String): String = columns.indexOf(column).let { if (it < 0) "" else rows.getOrNull(row)?.getOrNull(it).orEmpty() }

    /** What [column] holds: numbers where every value is one, pictures where every value names a picture file, else text. */
    fun kind(column: String): FieldKind {
        val values = rows.indices.map { value(it, column) }.filter { it.isNotBlank() }
        return when {
            values.isEmpty() -> FieldKind.TEXT
            values.all { it.trim().toDoubleOrNull() != null } -> FieldKind.NUMBER
            values.all { value -> value.trim().substringAfterLast('.', "").lowercase() in PICTURE_FILES } -> FieldKind.PICTURE
            else -> FieldKind.TEXT
        }
    }

    companion object {
        /** A table of [cells], whose first row names the columns. Rows with nothing in them are left out. */
        fun of(cells: List<List<String>>): DataTable {
            val filled = cells.filter { row -> row.any { it.isNotBlank() } }
            val head = filled.firstOrNull() ?: return DataTable()
            val columns = head.mapIndexed { index, name -> name.trim().ifEmpty { "column ${index + 1}" } }
            return DataTable(columns, filled.drop(1).map { row -> List(columns.size) { row.getOrNull(it).orEmpty().trim() } })
        }

        /**
         * The table in CSV [text]. Values are split at commas, semicolons or tabs, whichever the first line has most of.
         * A value in double quotes may hold the separator, line ends and doubled quotes.
         */
        fun csv(text: String): DataTable {
            val clean = text.removePrefix("\uFEFF")
            val first = clean.lineSequence().firstOrNull().orEmpty()
            val separator = listOf(',', ';', '\t').maxBy { mark -> first.count { it == mark } }
            val cells = ArrayList<List<String>>()
            var row = ArrayList<String>()
            val value = StringBuilder()
            var quoted = false
            var at = 0
            fun endValue() {
                row += value.toString()
                value.clear()
            }
            fun endRow() {
                endValue()
                cells += row
                row = ArrayList()
            }
            while (at < clean.length) {
                val c = clean[at]
                when {
                    quoted && c == '"' && clean.getOrNull(at + 1) == '"' -> {
                        value.append('"')
                        at++
                    }
                    c == '"' -> quoted = !quoted
                    quoted -> value.append(c)
                    c == separator -> endValue()
                    c == '\r' -> {}
                    c == '\n' -> endRow()
                    else -> value.append(c)
                }
                at++
            }
            if (value.isNotEmpty() || row.isNotEmpty()) endRow()
            return of(cells)
        }
    }
}

/**
 * A document made once for every row of a table. Its first page is the template, as large as one cell of the grid;
 * «column» in a text, or as a picture's file, is replaced by the row's value.
 */
@Serializable
data class Merge(
    /** The spreadsheet's file, relative to the document where it can be. */
    val source: String = "",
    /** The rows as last read, so the document opens without the file. */
    val table: DataTable = DataTable(),
    /** The paper the cells are printed on. */
    val paper: Size = Paper.A4.size,
    /** The column that says how many of a row are made; null for one of each. */
    val copiesFrom: String? = null,
    val sortBy: String? = null,
    /** Only rows whose [filterColumn] is [filterValue] are made; null for all. */
    val filterColumn: String? = null,
    val filterValue: String = "",
    /** The directory a picture column's files are in, relative to the document where it can be; blank where they are beside the table. */
    val pictures: String = "",
    /** The column that names each row's back picture; null where every back is the grid's one picture. */
    val backFrom: String? = null,
) {
    /** The rows that are made, counted from 0, in the order they are made in. */
    fun rows(): List<Int> {
        val kept = table.rows.indices.filter { filterColumn == null || table.value(it, filterColumn) == filterValue }
        val by = sortBy ?: return kept
        return if (table.kind(by) == FieldKind.NUMBER) kept.sortedBy { table.value(it, by).trim().toDoubleOrNull() ?: 0.0 }
        else kept.sortedBy { table.value(it, by).lowercase() }
    }

    /** The row of each cell that is made: every row as often as its copies say. */
    fun records(): List<Int> = rows().flatMap { row ->
        val copies = copiesFrom?.let { table.value(row, it).trim().toDoubleOrNull()?.toInt() ?: 0 } ?: 1
        List(copies.coerceIn(0, MOST_COPIES)) { row }
    }

    /**
     * The row of each cell on sheets of [perSheet] cells. With no table there is nothing to fill in, and the template is
     * repeated over one sheet: each cell's row is then [NO_ROW].
     */
    fun cells(perSheet: Int): List<Int> = if (table.columns.isEmpty()) List(perSheet) { NO_ROW } else records()

    /** [text] with every «column» replaced by [row]'s value. A name no column has is left as it is. */
    fun filled(text: String, row: Int): String = FIELD.replace(text) { found ->
        val name = found.groupValues[1]
        if (name in table.columns) table.value(row, name) else found.value
    }

    /** The file of the picture [value] names. */
    fun picture(value: String): String {
        val whole = value.startsWith('/') || value.startsWith('\\') || value.getOrNull(1) == ':'
        val directory = pictures.ifBlank { source.substringBeforeLast('/', "") }.trimEnd('/', '\\')
        return if (value.isBlank() || whole || directory.isEmpty()) value else "$directory/$value"
    }

    companion object {
        const val MOST_COPIES = 1000
        const val NO_ROW = -1
        val FIELD = Regex("«([^«»]+)»")

        /** How a field is written in a template. */
        fun field(column: String) = "«$column»"

        /** The columns [text] names. */
        fun fields(text: String): List<String> = FIELD.findAll(text).map { it.groupValues[1] }.toList()
    }
}

/** The columns the template of a merge document uses that its table does not have. */
fun PrintDocument.unknownFields(): List<String> {
    val merge = merge ?: return emptyList()
    val used = pages.first().objects.flatMap { thing ->
        when (thing) {
            is TextFrame -> Merge.fields(thing.text)
            is Picture -> Merge.fields(thing.source)
            is Code -> Merge.fields(thing.text)
            else -> emptyList()
        }
    }
    return used.distinct().filter { it !in merge.table.columns }
}

/** How many sheets a merge document makes. */
fun PrintDocument.mergedSheets(): Int {
    val merge = merge ?: return 0
    val per = grid?.fits(merge.paper)?.perSheet ?: 0
    return if (per == 0) 0 else ((merge.cells(per).size + per - 1) / per).coerceAtLeast(1)
}

/**
 * A merge document as the sheets it makes: a page document with the template filled once for each row, in the cells
 * of the grid, and each cell's outline on the cut layer. Any other document is itself.
 */
fun PrintDocument.merged(): PrintDocument {
    val merge = merge ?: return this
    val grid = grid ?: return this
    val template = pages.first()
    val places = grid.cells(merge.paper)
    val cut = layerFor(LayerRole.CUT)
    val sheets = if (places.isEmpty()) emptyList() else merge.cells(places.size).chunked(places.size)
    val made = sheets.mapIndexed { sheet, rows ->
        val lines = ArrayList<PrintObject>()
        val filled = rows.flatMapIndexed { cell, row ->
            val place = places[cell]
            if (cut != null) grid.cellOutline(place)?.let { outline ->
                val points = outline.flattened().let { if (outline.closed && it.size > 1 && it.first() == it.last()) it.dropLast(1) else it }
                Rect.around(points.map { Rect(it.x, it.y, Length.ZERO, Length.ZERO) })?.let { box ->
                    fun share(value: Length, from: Length, size: Length) = if (size.mm == 0.0) 0.0 else (value - from).mm / size.mm
                    lines += PathLine("cut-$sheet-$cell", "Cut", cut.id, box, points = points.map { UnitPoint(share(it.x, box.x, box.width), share(it.y, box.y, box.height)) }, closed = outline.closed)
                }
            }
            template.objects.map { thing ->
                val moved = thing.frame.copy(x = thing.frame.x + place.x, y = thing.frame.y + place.y)
                when (thing) {
                    is TextFrame -> thing.copy(id = "${thing.id}@$sheet-$cell", frame = moved, text = merge.filled(thing.text, row))
                    is Picture -> {
                        val named = Merge.fields(thing.source).isNotEmpty()
                        thing.copy(id = "${thing.id}@$sheet-$cell", frame = moved, source = if (named) merge.picture(merge.filled(thing.source, row)) else thing.source, pixelWidth = if (named) 0 else thing.pixelWidth, pixelHeight = if (named) 0 else thing.pixelHeight)
                    }
                    is Shape -> thing.copy(id = "${thing.id}@$sheet-$cell", frame = moved)
                    is PathLine -> thing.copy(id = "${thing.id}@$sheet-$cell", frame = moved)
                    is Code -> thing.copy(id = "${thing.id}@$sheet-$cell", frame = moved, text = merge.filled(thing.text, row))
                }
            }
        }
        Page("sheet-${sheet + 1}", merge.paper, bleed = Length.ZERO, margins = Insets.NONE, paper = Ink.WHITE, objects = lines + filled)
    }
    return copy(pages = made.ifEmpty { listOf(Page("sheet-1", merge.paper, bleed = Length.ZERO, margins = Insets.NONE)) }, merge = null, grid = null, marks = PrintMarks.NONE)
}

/** Whether a merge document prints backs: its grid asks for them and there is a picture for them. */
val PrintDocument.mergeHasBacks: Boolean
    get() = merge != null && grid?.let { it.printBacks && (merge.backFrom != null || it.back.isNotEmpty()) } == true

/**
 * The backs of a merge document's sheets, as [merged] gives the fronts: sheet n holds a back picture behind each front
 * of sheet n, where it falls once the paper is turned over its long edge. On paper that lies wide that is its top edge,
 * so the rows mirror and every back is turned half round. A row whose back column is empty leaves its cell empty.
 * Null where the document prints no backs.
 */
fun PrintDocument.mergedBacks(): PrintDocument? {
    if (!mergeHasBacks) return null
    val merge = merge ?: return null
    val grid = grid ?: return null
    val layer = layerFor(LayerRole.COLOR) ?: return null
    val places = grid.backCells(merge.paper)
    if (places.isEmpty()) return null
    val turned = merge.paper.landscape
    val made = merge.cells(places.size).chunked(places.size).mapIndexed { sheet, rows ->
        val backs = rows.mapIndexedNotNull { cell, row ->
            val source = merge.backFrom?.let { column -> merge.table.value(row, column).takeIf { it.isNotBlank() }?.let { merge.picture(it) } } ?: grid.back.takeIf { merge.backFrom == null }
            if (source.isNullOrEmpty()) null else Picture("back@$sheet-$cell", "Back", layer.id, places[cell], rotation = if (turned) 180.0 else 0.0, source = source)
        }
        Page("sheet-${sheet + 1}-back", merge.paper, bleed = Length.ZERO, margins = Insets.NONE, paper = Ink.WHITE, objects = backs)
    }
    return copy(pages = made, merge = null, grid = null, marks = PrintMarks.NONE)
}

/** The sheets a merge document prints: each front of [merged] followed by its back, where it prints backs. */
fun PrintDocument.mergedWithBacks(): PrintDocument {
    val fronts = merged()
    val backs = mergedBacks() ?: return fronts
    return fronts.copy(pages = fronts.pages.flatMapIndexed { index, page -> listOfNotNull(page, backs.pages.getOrNull(index)) })
}
