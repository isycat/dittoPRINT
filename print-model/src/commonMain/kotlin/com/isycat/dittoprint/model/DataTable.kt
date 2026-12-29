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
         * With [tabs] only at tabs. A value in double quotes may hold the separator, line ends and doubled quotes.
         */
        fun csv(text: String, tabs: Boolean = false): DataTable {
            val clean = text.removePrefix("\uFEFF")
            val first = clean.lineSequence().firstOrNull().orEmpty()
            val separator = if (tabs) '\t' else listOf(',', ';', '\t').maxBy { mark -> first.count { it == mark } }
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

        /** The text in a CSV file: UTF-8 or UTF-16, or Windows' Western letters where it is neither, as older Excel writes it. */
        fun text(bytes: ByteArray): String {
            fun at(index: Int) = bytes.getOrElse(index) { 0 }.toInt() and 0xFF
            fun wide(high: Int, low: Int) = CharArray((bytes.size - 2) / 2) { ((at(2 + it * 2 + high) shl 8) or at(2 + it * 2 + low)).toChar() }.concatToString()
            if (at(0) == 0xFF && at(1) == 0xFE) return wide(1, 0)
            if (at(0) == 0xFE && at(1) == 0xFF) return wide(0, 1)
            return try {
                bytes.decodeToString(throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                bytes.map { byte -> (byte.toInt() and 0xFF).let { if (it in 0x80..0x9F) WINDOWS[it - 0x80] else it.toChar() } }.toCharArray().concatToString()
            }
        }

        /** The letters 80 to 9F of Windows-1252. */
        private const val WINDOWS = "\u20AC\u0081\u201A\u0192\u201E\u2026\u2020\u2021\u02C6\u2030\u0160\u2039\u0152\u008D\u017D\u008F\u0090\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u02DC\u2122\u0161\u203A\u0153\u009D\u017E\u0178"
    }
}
