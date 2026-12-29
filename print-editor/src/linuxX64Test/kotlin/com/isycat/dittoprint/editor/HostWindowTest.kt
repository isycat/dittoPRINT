package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.editormodule.frame.EditorWindow
import com.isycat.editormodule.frame.LocalFrameWindows
import com.isycat.editormodule.host.EditorSession
import com.isycat.editormodule.host.HostDialogs
import com.isycat.editormodule.host.HostDocuments
import com.isycat.editormodule.host.InputRouter
import com.isycat.editormodule.host.SessionHome
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.systemFiles
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The host's own window with documents in its tabs. */
@OptIn(ExperimentalForeignApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class HostWindowTest {
    private object NoDialogs : HostDialogs {
        override suspend fun openFile(title: String, directory: FilePath?, patterns: List<String>, description: String): FilePath? = null
        override suspend fun saveFile(title: String, suggested: FilePath, patterns: List<String>, description: String): FilePath? = null
    }

    private var mode: InputModeManager? = null
    private val directory = FilePath.of("/tmp/dittoprint-host-window-test")

    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    @AfterTest
    fun end() = runBlocking {
        for (entry in systemFiles.entries(directory)) systemFiles.delete(entry.path)
        systemFiles.delete(directory)
    }

    private inner class Window(val state: HostDocuments, val screen: Driven) {
        suspend fun open(name: String, document: PrintDocument): PrintDoc {
            val doc = PrintDoc(state.documentContext, directory.resolve("$name.dittoprint"), document, untitled = false)
            state.show(doc, PrintType)
            screen.rest(100)
            return doc
        }

        fun tab(name: String): Offset = assertNotNull(
            screen.nodes.filter { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true && node.boundsInRoot.top < 40 }.minByOrNull { it.boundsInRoot.width }, "no tab $name",
        ).boundsInRoot.center

        fun cell(doc: PrintDoc, index: Int): Offset = doc.view.toView(slots(doc.document)[index].box.centre) + doc.carrying.origin

        suspend fun shot(name: String) {
            val to = platform.posix.getenv("DITTOPRINT_SHOTS")?.toKString() ?: return
            screen.frames(30)
            systemFiles.write(FilePath.of("$to/$name.png"), screen.png())
        }
    }

    private fun window(test: suspend Window.() -> Unit) = runBlocking {
        systemFiles.makeDirectories(directory)
        lateinit var state: HostDocuments
        val screen = Driven { scope ->
            mode = LocalInputModeManager.current
            val program = androidx.compose.runtime.remember {
                dittoPrint("test").also { state = PrintHost.documents(EditorSession(it, dittoPrintModules(), scope, NoDialogs, SessionHome.NOTHING, onQuit = {})) }
            }
            EditorWindow(state, program, LocalFrameWindows.current, androidx.compose.runtime.remember { InputRouter(state, toolkit.ui.TextFocus()) {} }, composeKeys = true, {}, searching = false, {})
        }
        try {
            Window(state, screen).test()
        } finally {
            screen.close()
        }
    }

    /** A sheet with a card of its own colour for each name, and a white picture on the first. */
    private suspend fun deck(vararg names: String): PrintDocument {
        val sheet = PrintDocument.sheet()
        fun layer(role: LayerRole) = sheet.layers.first { it.role == role }.id
        return sheet.copy(items = names.mapIndexed { index, name ->
            val rgb = listOf(0xA33B34, 0x2F6B4F, 0x2B4E91, 0x8C5A2B, 0x5B2A86)[index % 5]
            val pixels = ByteArray(63 * 88 * 4) { if (it % 4 == 3) -1 else (rgb shr (16 - 8 * (it % 4)) and 255).toByte() }
            systemFiles.write(directory.resolve("$name.png"), PngWriter(63, 88, alpha = true).apply { rows(pixels, 88) }.end())
            GridItem(name, name, images = listOf(LayerImage(layer(LayerRole.COLOR), "$name.png", 63, 88)) + if (index == 0) listOf(LayerImage(layer(LayerRole.WHITE), "$name.png", 63, 88)) else emptyList())
        }, nextId = 100)
    }

    private fun PrintDoc.names() = document.items.map { it.name }

    @Test
    fun aCardLetGoOnAnotherTabIsCopiedThere() = window {
        val night = open("Card night", deck("Tide"))
        val deck = open("Deck", deck("Dusk", "Grove"))
        val from = cell(deck, 0)
        screen.hold(from)
        screen.carry(from, tab("Card night"))
        assertEquals("Copy Dusk to Card night", deck.cardDrag.copy?.lands?.words)
        assertTrue(deck.cardDrag.lands.isEmpty(), "nothing moves on its own sheet")
        shot("carry-tab")
        screen.letGo(tab("Card night"))
        screen.rest(100)
        assertEquals(listOf("Tide", "Dusk"), night.names())
        assertEquals(2, night.document.items.last().images.size, "its white picture came with it")
        assertEquals("Undo copy Dusk to Card night", night.undo.undoLabel)
        assertEquals(listOf("Dusk", "Grove"), deck.names())
        assertFalse(deck.dirty)
        assertSame<Any?>(deck, state.front)
        assertNull(deck.cardDrag.copy)
    }

    @Test
    fun aRestOnATabShowsItsDocumentAndTheCardGoesInThere() = window {
        val night = open("Card night", deck("Tide", "Reef"))
        val deck = open("Deck", deck("Dusk", "Grove"))
        val from = cell(deck, 0)
        val tab = tab("Card night")
        screen.hold(from)
        screen.carry(from, tab)
        screen.rest(900)
        assertSame<Any?>(night, state.front)
        val to = cell(night, 1) - Offset(night.view.scale * 25, 0f)
        screen.carry(tab, to)
        assertEquals(listOf("Tide", "Dusk", "Reef"), night.carrying.landing?.sheet?.items?.map { it.name })
        shot("carry-other-sheet")
        screen.letGo(to)
        screen.rest(100)
        assertEquals(listOf("Tide", "Dusk", "Reef"), night.names())
        assertEquals(setOf(night.document.items[1].id), night.items)
        assertNull(night.carrying.landing)
        assertNull(night.dragging)
        assertEquals(listOf("Dusk", "Grove"), deck.names())
    }

    @Test
    fun aCardOnAPageIsItsPicture() = window {
        val page = open("Poster", PrintDocument.blankPage())
        val deck = open("Deck", deck("Dusk"))
        val from = cell(deck, 0)
        val tab = tab("Poster")
        screen.hold(from)
        screen.carry(from, tab)
        screen.rest(900)
        assertSame<Any?>(page, state.front)
        val to = page.view.toView(page.page.contentBox.centre) + page.carrying.origin
        screen.carry(tab, to)
        assertEquals("Place Dusk", page.carrying.landing?.words)
        shot("carry-page")
        screen.letGo(to)
        screen.rest(300)
        assertEquals("Dusk", (page.page.objects.single() as Picture).name)
        assertEquals(listOf("Dusk"), deck.names())
    }

    @Test
    fun escapeAndTheWayBackChangeNothingThere() = window {
        val night = open("Card night", deck("Tide"))
        val deck = open("Deck", deck("Dusk", "Grove"))
        val from = cell(deck, 0)
        val tab = tab("Card night")
        screen.hold(from)
        screen.carry(from, tab)
        screen.rest(900)
        screen.carry(tab, cell(night, 0))
        assertNotNull(night.carrying.landing)
        screen.carry(cell(night, 0), tab("Deck"))
        screen.rest(900)
        assertSame<Any?>(deck, state.front)
        assertNull(night.carrying.landing)
        assertNull(night.dragging)
        screen.carry(tab("Deck"), cell(deck, 1))
        assertEquals(1, deck.cardDrag.lands.size, "over its own sheet it moves again")
        screen.carry(cell(deck, 1), tab)
        screen.rest(900)
        screen.carry(tab, cell(night, 0))
        assertTrue(night.cancelDrag())
        assertNull(night.carrying.landing)
        assertNull(deck.cardDrag.copy)
        screen.letGo(cell(night, 0))
        screen.rest(100)
        assertEquals(listOf("Tide"), night.names())
        assertEquals(listOf("Dusk", "Grove"), deck.names())
    }

    /** The host brings the licences: its About has the link, and each text is read. */
    @Test
    fun aboutHasTheLicences() = window {
        assertEquals(12, readLicences().size)
        state.aboutOpen = true
        screen.rest(100)
        val link = screen.nodes.first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Third-party licences" } == true }
        screen.click(link.boundsInRoot.center)
        screen.rest(200)
        assertTrue(screen.nodes.any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "ISO Coated v2 (ECI)" } == true }, "the list of licences is open")
        shot("licences")
    }

    /** After a press of the pointer F6 shows where it brought the keyboard, by the ring that Tab shows. */
    @Test
    fun f6ShowsItsRing() = window {
        val page = open("Poster", PrintDocument.blankPage())
        screen.click(page.view.toView(page.page.contentBox.centre) + page.carrying.origin)
        assertEquals(InputMode.Touch, mode?.inputMode)
        screen.key(Key.F6)
        assertEquals(InputMode.Keyboard, mode?.inputMode)
        shot("f6")
    }

    /** A press on the document's own tab leaves the tool keys to the page. */
    @Test
    fun toolKeysWorkAfterAPressOnTheOwnTab() = window {
        val page = open("Poster", PrintDocument.blankPage())
        screen.click(page.view.toView(page.page.contentBox.centre) + page.carrying.origin)
        screen.key(Key.E)
        assertEquals(ToolKind.ELLIPSE, page.tool, "the page has the keyboard")
        screen.click(tab("Poster"))
        screen.key(Key.R)
        assertEquals(ToolKind.RECTANGLE, page.tool)
    }
}
