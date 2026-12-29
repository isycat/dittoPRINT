package com.isycat.dittoprint.editor

import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.Anchor
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintFormat
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.LayerUse
import com.isycat.dittoprint.plugin.Share
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Exports of a card sheet with backs. */
class BackExportTest {
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun decoder() = registerSkikoComposeImplementation()

    @AfterTest
    fun closed() {
        PrintHost.opens = null
        Sample().setOpens(true)
    }

    private val measurer by lazy { TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr) }

    private fun png(red: Int, blue: Int) = PngWriter(63, 88, alpha = true).apply { rows(ByteArray(63 * 88 * 4) { byteArrayOf(red.toByte(), 0, blue.toByte(), -1)[it % 4] }, 88) }.end()

    private class Sample(val run: suspend (ExportJob) -> Unit = {}) : ExportPlugin {
        override val id = "sample"
        override val name = "Sample"
        override val about = ""
        override val extension = "smp"
        override val opensIn = "Sample Studio"
        override val usesLabel = "Inks"
        override val useLabel = "Ink"
        override val uses = listOf(LayerUse("ink", "Ink"), LayerUse("none", "Not printed", printed = false))
        override val roleUses = mapOf(LayerRole.COLOR to "ink")
        override val otherUse = "none"
        override val settingsLabel = ""
        override val settings = emptyList<com.isycat.dittoprint.plugin.PluginSetting>()
        override val limit = null
        override suspend fun export(job: ExportJob) = run(job)
    }

    /** Makes each side's picture its file. */
    private val pictures = Sample { job ->
        for ((index, side) in job.sides.withIndex()) job.file(side.suffix, job.png(index, side.layers intersect setOf("color"), share = Share(index / 2f, (index + 1) / 2f)))
    }

    private suspend fun deck(scope: CoroutineScope, cards: Int = 1): Pair<PrintDoc, HeldFiles> {
        val grid = GridLayout.CARD_SHEET.copy(printBacks = true, back = "back.png", position = Anchor.TOP_LEFT, fillGaps = false)
        val document = PrintDocument.sheet(grid).copy(items = List(cards) { GridItem("i$it", "Card", listOf(LayerImage("color", "front.png"))) })
        val files = HeldFiles(mutableMapOf("/Deck.dittoprint" to PrintFormat.write(document).encodeToByteArray(), "/front.png" to png(255, 0), "/back.png" to png(0, 255)))
        val doc = PrintType.open(HeldContext(files, scope), FilePath.of("/Deck.dittoprint")) as PrintDoc
        doc.export.pngDpi = 50.0
        doc.export.pluginDpi["sample"] = 50.0
        return doc to files
    }

    /** Red, blue or nothing in the middle of the left and of the right cell of the first row. */
    private fun Pixels.row(): String = listOf(width / 6, width / 2, width * 5 / 6).joinToString("") { x ->
        val at = (height / 6 * width + x) * 4
        if (rgba[at + 3].toInt() == 0) "." else if (rgba[at].toInt() == -1) "f" else "b"
    }

    @Test
    fun picturesAreMadeOfTheBacksToo() = runBlocking {
        val (doc, files) = deck(this, 10)
        assertEquals(4, doc.pngFiles(doc.export).size)
        doc.exportPng(measurer)
        assertNotNull(doc.export.running).join()
        assertEquals(listOf("1", "1 back", "2", "2 back").map { "/exports/deck/Deck $it-color.png" }.toSet(), files.held.keys.filter { "/exports/" in it }.toSet())
        assertEquals(listOf("fff", "bbb", "f..", "..b"), listOf("1", "1 back", "2", "2 back").map { decodePixels(files.held.getValue("/exports/deck/Deck $it-color.png")).row() })
    }

    @Test
    fun aPluginWritesEachBackAndEveryFileIsOpened() = runBlocking {
        val (doc, files) = deck(this)
        val opened = ArrayList<String>()
        PrintHost.opens = { file, _ -> opened += file.text }
        doc.exportWith(pictures, measurer)
        assertNotNull(doc.export.running).join()
        assertEquals(listOf("f..", "..b"), listOf("/Deck.smp", "/Deck-back.smp").map { decodePixels(files.held.getValue(it)).row() })
        assertEquals(listOf("/Deck.smp", "/Deck-back.smp"), opened)
        assertEquals("Exported 2 Sample files" to "Deck.smp, Deck-back.smp.", doc.notice?.let { it.text to it.about })
        assertNull(doc.export.progress)
        assertEquals("1 sheet and 1 back, A4 210 × 297 mm, 1 ink", pluginSummary(doc, pictures))
        opened.clear()
        pictures.setOpens(false)
        doc.exportWith(pictures, measurer)
        assertNotNull(doc.export.running).join()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun anExportThatIsStoppedLeavesTheDialogAndCanBeStartedAgain() = runBlocking {
        val (doc, files) = deck(this)
        doc.exporting = ExportKind.PNG
        val reached = CompletableDeferred<Unit>()
        doc.exportWith(Sample { job ->
            job.png(0, setOf("color"))
            reached.complete(Unit)
            awaitCancellation()
        }, measurer)
        val running = assertNotNull(doc.export.running)
        reached.await()
        doc.export.stop()
        running.join()
        assertNull(doc.export.progress)
        assertNull(doc.notice)
        assertEquals(ExportKind.PNG, doc.exporting)
        assertEquals(emptyList(), files.held.keys.filter { it.endsWith(".smp") })
        doc.exportWith(pictures, measurer)
        assertNotNull(doc.export.running).join()
        assertContentEquals(listOf("/Deck-back.smp", "/Deck.smp"), files.held.keys.filter { it.endsWith(".smp") }.sorted())
        assertNull(doc.exporting)
    }
}
