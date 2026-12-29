package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals

class DataTableTest {
    private val table = DataTable.csv(
        "name,company,role,photo,count\r\nAda Moss,Fernworks,Speaker,ada.png,2\nBen Hale,Tidepool,Guest,ben.png,1\n\"Park, Cleo\",\"The \"\"Fern\"\"\",Guest,cleo.png,0\n\n",
    )

    @Test
    fun csvIsReadWithQuotesAndItsColumnKinds() {
        assertEquals(listOf("name", "company", "role", "photo", "count"), table.columns)
        assertEquals(3, table.rows.size)
        assertEquals("Park, Cleo", table.value(2, "name"))
        assertEquals("The \"Fern\"", table.value(2, "company"))
        assertEquals(FieldKind.TEXT, table.kind("name"))
        assertEquals(FieldKind.PICTURE, table.kind("photo"))
        assertEquals(FieldKind.NUMBER, table.kind("count"))
        assertEquals(listOf("a", "b"), DataTable.csv("a;b\n1;2").columns)
    }

    @Test
    fun filesOfOlderProgramsAreRead() {
        assertEquals(listOf("a,b", "c"), DataTable.csv("a,b\tc\n1\t2", tabs = true).columns)
        assertEquals("Zo\u00EB \u20AC", DataTable.text(byteArrayOf(0x5A, 0x6F, 0xEB.toByte(), 0x20, 0x80.toByte())))
        assertEquals("Zo\u00EB", DataTable.text("Zo\u00EB".encodeToByteArray()))
        assertEquals("Zo\u00EB", DataTable.text(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x5A, 0, 0x6F, 0, 0xEB.toByte(), 0)))
    }
}
