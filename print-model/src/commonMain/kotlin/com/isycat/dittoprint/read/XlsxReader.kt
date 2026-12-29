package com.isycat.dittoprint.read

import com.isycat.dittoprint.model.DataTable

/** Reads the first sheet of an Excel workbook (.xlsx) as a table. Dates and formulas are read as the values the file holds. */
object XlsxReader {
    private val CELL = Regex("<c\\b([^>]*?)(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL)
    private val ROW = Regex("<row\\b[^>]*?(?:/>|>(.*?)</row>)", RegexOption.DOT_MATCHES_ALL)
    private val ITEM = Regex("<si\\b[^>]*?(?:/>|>(.*?)</si>)", RegexOption.DOT_MATCHES_ALL)
    private val TEXT = Regex("<t\\b[^>]*?(?:/>|>(.*?)</t>)", RegexOption.DOT_MATCHES_ALL)
    private val VALUE = Regex("<v\\b[^>]*>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
    private val PHONETIC = Regex("<rPh\\b.*?</rPh>", RegexOption.DOT_MATCHES_ALL)

    private fun attribute(tag: String, name: String): String? = Regex("\\b$name=\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private fun plain(text: String): String = text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace(Regex("&#(x?)([0-9A-Fa-f]+);")) { found -> found.groupValues[2].toIntOrNull(if (found.groupValues[1].isEmpty()) 10 else 16)?.let { code -> charArrayOf(code.toChar()).concatToString() } ?: found.value }
        .replace("&amp;", "&")

    private fun texts(xml: String): String = TEXT.findAll(xml.replace(PHONETIC, "")).joinToString("") { plain(it.groupValues[1]) }

    /** The column a cell reference such as "C7" names, counted from 0. */
    private fun column(reference: String): Int {
        var column = 0
        for (letter in reference) {
            if (!letter.isLetter()) break
            column = column * 26 + (letter.uppercaseChar() - 'A' + 1)
        }
        return column - 1
    }

    /** A number as a person writes it: 3 where the file holds 3.0. */
    private fun number(text: String): String {
        val value = text.toDoubleOrNull() ?: return text
        return if (value == value.toLong().toDouble() && kotlin.math.abs(value) < 1e15) value.toLong().toString() else text
    }

    fun read(bytes: ByteArray): DataTable {
        val zip = ZipFile(bytes)
        val shared = zip.read("xl/sharedStrings.xml")?.decodeToString()?.let { xml -> ITEM.findAll(xml).map { texts(it.groupValues[1]) }.toList() }.orEmpty()
        val name = zip.names.filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .minByOrNull { it.removePrefix("xl/worksheets/sheet").removeSuffix(".xml").toIntOrNull() ?: Int.MAX_VALUE }
            ?: throw IllegalArgumentException("the workbook has no sheet")
        val sheet = zip.read(name)!!.decodeToString()
        val cells = ROW.findAll(sheet).map { row ->
            val values = ArrayList<String>()
            for (cell in CELL.findAll(row.groupValues[1])) {
                val tag = cell.groupValues[1]
                val inside = cell.groupValues[2]
                val at = attribute(tag, "r")?.let { column(it) }?.takeIf { it >= 0 } ?: values.size
                while (values.size < at) values += ""
                val raw = VALUE.find(inside)?.groupValues?.get(1)
                values += when (attribute(tag, "t")) {
                    "s" -> raw?.trim()?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                    "inlineStr" -> texts(inside)
                    "str", "e" -> plain(raw.orEmpty())
                    "b" -> if (raw?.trim() == "1") "TRUE" else "FALSE"
                    else -> number(raw.orEmpty().trim())
                }
            }
            values
        }.toList()
        return DataTable.of(cells)
    }
}
