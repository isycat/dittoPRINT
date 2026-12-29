package com.isycat.dittoprint.editor

import androidx.compose.ui.platform.registerSkikoComposeImplementation
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a page in a browser does otherwise than a desktop, with a platform that the test plays. */
class BrowserParityTest {
    /** Pictures are decoded only once this is done, whichever test runs first. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun decoder() = registerSkikoComposeImplementation()

    private val files = HeldFiles(mutableMapOf())

    private fun doc(scope: CoroutineScope, document: PrintDocument = PrintDocument.blankPage()) =
        PrintDoc(HeldContext(files, scope), FilePath.of("/deck.dittoprint"), document, untitled = false)

    private fun png(width: Int, height: Int) = PngWriter(width, height, alpha = true).apply { rows(ByteArray(width * height * 4) { -1 }, height) }.end()

    @AfterTest
    fun platform() {
        PrintHost.downloads = null
        PrintHost.clip = null
        PrintHost.pasted = null
        PrintHost.copied = emptyList()
        PrintHost.copiedAs = null
    }

    @Test
    fun whatIsExportedIsDownloadedAndSeveralFilesInOneZip() = runBlocking {
        val given = ArrayList<Pair<String, ByteArray>>()
        PrintHost.downloads = Downloads { name, bytes -> given += name to bytes }
        val doc = doc(this)
        assertEquals("/sheet.pdf", doc.exportTarget("out/sheet.pdf", "Export PDF", "pdf", "PDF files")?.text)
        val one = ExportFiles(doc)
        one.write(FilePath.of("/a.svg"), byteArrayOf(1, 2))
        assertEquals("", one.end())
        assertNull(one.shown(FilePath.of("/a.svg")), "a downloaded file cannot be shown")
        val two = ExportFiles(doc)
        two.write(FilePath.of("/a.svg"), byteArrayOf(1, 2))
        two.write(FilePath.of("/b.svg"), byteArrayOf(3))
        assertEquals(" in deck.zip", two.end())
        assertEquals(listOf("a.svg", "deck.zip"), given.map { it.first })
        assertEquals("PK", given[1].second.decodeToString(0, 2))
        assertTrue(files.held.isEmpty(), "an export was left among the page's files")
    }

    @Test
    fun aPictureIsFoundBesideTheDocumentWhereItsDirectoryIsNotThere() = runBlocking {
        files.held["/Ember.png"] = png(63, 88)
        val doc = doc(this)
        for (source in listOf("art/Ember.png", "/home/cards/Ember.png")) {
            doc.pictures.readNow(source)
            assertEquals(63, assertNotNull(doc.pictures.of(source), source).pixelWidth)
        }
        doc.pictures.readNow("art/Tide.png")
        assertTrue(doc.pictures.failed("art/Tide.png"))
    }

    /** Ctrl V is left to a system that then brings what was copied itself. */
    @Test
    fun aPictureTheSystemBringsAfterTheKeyIsPasted() = runBlocking {
        files.held["/Pasted.png"] = png(63, 88)
        var bring: ((String?, List<FilePath>) -> Unit)? = null
        PrintHost.clip = object : SystemClip {
            override suspend fun text(): String? = null
            override suspend fun files(): List<FilePath> = emptyList()
            override fun put(text: String) {}
            override fun awaits(paste: (text: String?, files: List<FilePath>) -> Unit): Boolean {
                bring = paste
                return true
            }
        }
        val doc = doc(this, PrintDocument.sheet(GridLayout.presets.first()))
        assertFalse(doc.pasteKey())
        assertNotNull(bring)(null, listOf(FilePath.of("/Pasted.png")))
        repeat(200) { if (doc.document.items.isEmpty()) delay(10) }
        assertEquals("Pasted.png", doc.document.items.single().images.single().source.substringAfterLast('/'))
    }

    /** A copied picture that is no file is kept beside a saved document, and with the program until an unsaved one is saved. */
    @Test
    fun aCopiedPictureIsKeptBesideTheDocument() = runBlocking {
        val copied = png(63, 88)
        PrintHost.clip = object : SystemClip {
            override suspend fun text(): String? = null
            override suspend fun files(): List<FilePath> = emptyList()
            override suspend fun picture() = copied
            override fun put(text: String) {}
        }
        val context = HeldContext(files, this)
        val sheet = PrintDocument.sheet(GridLayout.presets.first())
        suspend fun pasted(doc: PrintDoc): String {
            doc.paste()
            repeat(200) { if (doc.document.items.isEmpty()) delay(10) }
            return doc.document.items.single().images.single().source
        }
        files.held["/saved/Pasted.png"] = png(10, 10)
        assertEquals("Pasted 2.png", pasted(PrintDoc(context, FilePath.of("/saved/deck.dittoprint"), sheet, untitled = false)))

        PrintHost.pasted = FilePath.of("/program/pasted")
        val doc = PrintDoc(context, FilePath.of("/Untitled.dittoprint"), sheet, untitled = true)
        assertEquals("/program/pasted/Pasted.png", pasted(doc))
        // Saved twice, the picture is put there once.
        repeat(2) { doc.snapshot().write(files, FilePath.of("/new/deck.dittoprint")) }
        assertEquals(listOf("/new/Pasted.png", "/new/deck.dittoprint"), files.held.keys.filter { it.startsWith("/new/") }.sorted())
        assertTrue("/program" !in files.held.getValue("/new/deck.dittoprint").decodeToString())
    }
}
