package com.isycat.dittoprint.export

import com.isycat.dittoprint.read.XlsxReader
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class XlsxTest {
    private fun workbook(level: Int): ByteArray {
        val names = (1..300).joinToString("") { "<si><t>Guest &amp; friend $it</t></si>" }
        val rows = (1..300).joinToString("") { """<row r="${it + 1}"><c r="A${it + 1}" t="s"><v>${it + 1}</v></c><c r="C${it + 1}"><v>${it}.0</v></c></row>""" }
        val files = mapOf(
            "xl/sharedStrings.xml" to """<sst><si><t>name</t></si><si><r><t>co</t></r><r><t>unt</t></r></si>$names</sst>""",
            "xl/worksheets/sheet1.xml" to """<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="inlineStr"><is><t>note</t></is></c><c r="C1" t="s"><v>1</v></c></row>$rows</sheetData></worksheet>""",
        )
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.setLevel(level)
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun aWorkbookIsReadAtEveryCompression() {
        // 0 stores, 1 uses short matches, 9 makes its own code tables.
        for (level in listOf(0, 1, 9)) {
            val table = XlsxReader.read(workbook(level))
            assertEquals(listOf("name", "note", "count"), table.columns)
            assertEquals(300, table.rows.size)
            assertEquals("Guest & friend 1", table.value(0, "name"))
            assertEquals("", table.value(0, "note"))
            assertEquals("300", table.value(299, "count"))
        }
    }
}
