package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.Sides
import com.isycat.dittoprint.export.TurnOn
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.mm
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.getenv
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WindowsPrintTest {
    @Test
    fun windowsListsItsPrinters() {
        assertNotNull(picturePrinters())
    }

    /**
     * Prints two sheets on the printer named in DITTOPRINT_TEST_PRINTER: a purple band at the top of the first, a red
     * one at the bottom of the second. Without the name there is no printer to print on, and nothing is done.
     */
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun twoSheetsGoToThePrinter() {
        val printer = getenv("DITTOPRINT_TEST_PRINTER")?.toKString() ?: return
        assertTrue(printer in picturePrinters().orEmpty(), "Windows lists ${picturePrinters()}")
        val paper = Paper.A4.size
        val job = startPictures(printer, "dittoPRINT test", paper, 1, Sides.FRONT, TurnOn.LONG_EDGE)
        assertTrue(job.dpi in 72.0..600.0, "${job.dpi} dots per inch")
        val sheets = RasterSheets(job.dpi) { job.band(it) }
        val first = sheets.page(paper.width, paper.height)
        first.rect(20.0, 20.0, 170.0, 40.0)
        first.fill(Ink(0x5B2A86))
        val second = sheets.page(paper.width, paper.height)
        second.rect(20.0, 237.0, 170.0, 40.0)
        second.fill(Ink(0xFF0000))
        sheets.finish()
        job.end()
    }
}
