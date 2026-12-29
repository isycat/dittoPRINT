package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import com.isycat.compose.ditto.DittoTheme
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.startingDesign
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.mm
import com.isycat.editormodule.Carried
import com.isycat.editormodule.DropEffect
import com.isycat.editormodule.LetGo
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import toolkit.files.FilePath
import toolkit.files.systemFiles
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What files from other programs do in each type of document, while they are carried over it and once they are let go. */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class, ExperimentalForeignApi::class)
class CarryingTest {
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    private val files = HeldFiles(mutableMapOf())

    /** A picture file of one colour with a lighter band at its top. */
    private fun picture(path: String, width: Int = 630, height: Int = 880, rgb: Int = 0x3F8F98): FilePath {
        val rows = ByteArray(width * height * 4)
        for (y in 0 until height) for (x in 0 until width) {
            val at = (y * width + x) * 4
            for (part in 0..2) rows[at + part] = ((rgb shr (16 - 8 * part) and 255) + if (y < height / 6) 60 else 0).coerceAtMost(255).toByte()
            rows[at + 3] = -1
        }
        files.held[path] = PngWriter(width, height, alpha = true).apply { rows(rows, height) }.end()
        return FilePath.of(path)
    }

    private inner class Hand(val doc: PrintDoc, private val scene: ImageComposeScene) {
        private var time = 0L
        val landing get() = assertNotNull(doc.carrying.landing)

        suspend fun frames(count: Int = 3) = repeat(count) {
            time += 16
            scene.render(time * 1_000_000)
            delay(1)
        }

        fun px(x: Double, y: Double) = doc.view.toView(Point(x.mm, y.mm))
        fun middle(key: Any): Offset = assertNotNull(doc.carrying.places[key], "$key is no place: ${doc.carrying.places.keys}").bounds().center

        /** Carries [things] to [at] and waits until their pictures are read. */
        suspend fun over(at: Offset, vararg things: FilePath, directories: List<FilePath> = emptyList(), text: Boolean = false): DropEffect {
            val what = Carried(things.toList(), directories, emptyList(), things.size + directories.size, text)
            doc.carrying.over(what, at)
            repeat(200) { if (doc.carrying.load?.let { load -> load.directories.any { it.inside == null } || load.pictures.any { doc.carrying.picture(it.file) == null } } == true) { delay(5); frames(1) } }
            frames()
            return doc.carrying.over(what, at)
        }

        suspend fun drop(at: Offset, vararg things: FilePath, directories: List<FilePath> = emptyList(), text: String? = null): Boolean {
            val taken = doc.carrying.dropped(LetGo(things.toList(), directories, text), at)
            repeat(400) { if (doc.carrying.settling != null) delay(5) }
            frames()
            return taken
        }

        /** Keeps the editor as it shows now, in the directory that DITTOPRINT_SHOTS names. */
        suspend fun shot(name: String) {
            val directory = platform.posix.getenv("DITTOPRINT_SHOTS")?.toKString() ?: return
            frames(30)
            systemFiles.write(FilePath.of("$directory/$name.png"), scene.render(time * 1_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }

    private fun with(document: PrintDocument, test: suspend Hand.() -> Unit) = runBlocking {
        val doc = PrintDoc(HeldContext(files, this), FilePath.of("/deck/Deck.dittoprint"), document, untitled = false)
        val scene = ImageComposeScene(1440, 940, Density(1f)) { DittoTheme { PrintEditor(doc, Modifier.fillMaxSize()) } }
        try {
            Hand(doc, scene).run {
                frames(6)
                test()
            }
        } finally {
            scene.close()
            doc.carrying.left()
        }
    }

    private fun sheet(vararg names: String): PrintDocument {
        val sheet = PrintDocument.sheet(GridLayout.CARD_SHEET)
        val color = sheet.layerFor(LayerRole.COLOR)!!.id
        return names.foldIndexed(sheet) { index, held, name ->
            picture("/deck/$name.png", rgb = listOf(0xA33B3B, 0x2F6B45, 0x2A4D8F, 0x7A5A22, 0x5B2A86, 0x1F6470)[index % 6])
            held.addingItem { GridItem(it, name, listOf(LayerImage(color, "$name.png", 630, 880)), "$name.png") }.first
        }
    }

    /** A file that comes in over an edge leaves the page where it is; back at the edge from further in, it moves it. */
    @Test
    fun aFileThatComesInMovesNoPage() = with(PrintDocument.blankPage()) {
        val tide = picture("/Tide.png", 600, 400)
        val room = assertNotNull(doc.view.window)
        val edge = Offset(room.center.x, room.top + 4f) + doc.carrying.origin
        val before = px(0.0, 0.0)
        over(edge, tide)
        frames(60)
        assertEquals(before, px(0.0, 0.0), "it is still coming in")
        over(room.center + doc.carrying.origin, tide)
        over(edge, tide)
        assertEquals(before, px(0.0, 0.0), "it only just came to the edge")
        frames(60)
        assertTrue(px(0.0, 0.0).y > before.y + 20f, "held at the edge it moves the page")
    }

    @Test
    fun picturesAreSetDownAtThePointerInARow() = with(PrintDocument.blankPage()) {
        val at = px(60.0, 100.0)
        val tide = picture("/Tide.png", 600, 400)
        val moss = picture("/Moss.png", 600, 400, 0x7F9E42)
        assertEquals(DropEffect.COPY, over(at, tide, moss))
        assertEquals("Place 2 pictures", landing.words)
        assertEquals(Mark.ADD, landing.mark)
        assertEquals(2, landing.frames.size)
        assertEquals(50.8, landing.frames[0].width.mm, 0.01, "600 pixels at 300 dpi")
        assertEquals(5.0, (landing.frames[1].x - landing.frames[0].right).mm, 0.01)
        shot("page")
        val frames = landing.frames
        assertTrue(drop(at, tide, moss))
        assertEquals(listOf("Tide", "Moss"), doc.page.objects.map { it.name }.reversed())
        assertEquals(frames, doc.page.objects.map { it.frame }.reversed())
        assertEquals(2, doc.selection.size)
        shot("page-dropped")
        doc.undo.undo()
        assertTrue(doc.page.objects.isEmpty(), "one drop is one step")
        assertNull(doc.carrying.landing)
    }

    @Test
    fun aPictureSnapsToTheMiddleOfThePage() = with(PrintDocument.blankPage()) {
        val tide = picture("/Tide.png", 600, 400)
        over(px(105.4, 100.0), tide)
        assertEquals(105.0, landing.frames[0].centre.x.mm, 0.001)
        assertNotNull(landing.snapped?.upright)
        assertEquals("Place Tide", landing.words)
    }

    @Test
    fun onePictureOnAPictureTakesItsPlace() {
        val old = picture("/deck/Tide.png")
        val before = PrintDocument.blankPage().let { page ->
            page.adding("page-1") { Picture(it, "Tide", page.layerFor(LayerRole.COLOR)!!.id, Rect(40.mm, 60.mm, 63.mm, 88.mm), rotation = 6.0, source = old.name, pixelWidth = 630, pixelHeight = 880) }!!.first
        }
        with(before) {
            val cove = picture("/Cove.png", 400, 400)
            val at = px(70.0, 100.0)
            over(at, cove)
            assertEquals("Replace Tide" to Mark.REPLACE, landing.words to landing.mark)
            assertTrue(landing.frames.isEmpty())
            shot("replace")
            drop(at, cove)
            val now = doc.page.objects.single() as Picture
            assertEquals(Rect(40.mm, 60.mm, 63.mm, 88.mm) to 6.0, now.frame to now.rotation)
            assertEquals("/Cove.png" to "Cove", now.source to now.name)
            over(at, cove, old)
            assertEquals("Place 2 pictures", landing.words, "several are placed on the page")
        }
    }

    @Test
    fun whatCannotBeReadIsSaid() = with(PrintDocument.blankPage()) {
        val at = px(60.0, 100.0)
        assertEquals(DropEffect.NONE, over(at, FilePath.of("/Art.psd")))
        assertEquals("dittoPRINT cannot read PSD files", landing.words)
        shot("refused")
        over(at, picture("/Tide.png"), FilePath.of("/Notes.docx"))
        assertEquals("Place Tide" to "Notes.docx is left out", landing.words to landing.more)
        doc.edit("Lock") { it.withLayer(it.layerFor(LayerRole.COLOR)!!.copy(locked = true)) }
        assertEquals(DropEffect.NONE, over(at, picture("/Tide.png")))
        assertEquals("Color is locked", landing.words)
    }

    @Test
    fun aDamagedPictureIsNamedAndTheOthersArePlaced() = with(PrintDocument.blankPage()) {
        files.held["/Bad.avif"] = ByteArray(40)
        drop(px(60.0, 100.0), picture("/Tide.png"), FilePath.of("/Bad.avif"))
        assertEquals(listOf("Tide"), doc.page.objects.map { it.name })
        assertEquals("Bad.avif is not a picture dittoPRINT can read.", doc.notice?.text)
        assertNotNull(doc.notice?.choose)
    }

    @Test
    fun documentsAndDrawingsOpenInTabs() = with(PrintDocument.blankPage()) {
        val at = px(60.0, 100.0)
        assertEquals(DropEffect.LINK, over(at, FilePath.of("/Mailer.dxf")))
        assertEquals("Import Mailer.dxf", landing.words)
        shot("open")
        assertTrue(drop(at, FilePath.of("/Mailer.dxf")))
        assertTrue(doc.page.objects.isEmpty(), "it opens in a tab of its own")
        over(at, FilePath.of("/Poster.dittoprint"))
        assertEquals("Open Poster", landing.words)
    }

    @Test
    fun textBecomesATextFrame() = with(PrintDocument.blankPage()) {
        val at = px(90.0, 100.0)
        over(at, text = true)
        assertEquals("Place text", landing.words)
        shot("text")
        drop(at, text = "Doors open at half past six.\nBring a friend.")
        val frame = doc.page.objects.single() as TextFrame
        assertTrue(frame.text.endsWith("friend."))
        assertTrue(abs(frame.frame.centre.x.mm - 90.0) < 3 && abs(frame.frame.centre.y.mm - 100.0) < 3)
    }

    @Test
    fun picturesBecomeCardsWhereTheyAreLetGo() = with(sheet("Ember", "Grove", "Tide", "Dune", "Dusk")) {
        val new = listOf("Flint", "Cove", "Marsh").mapIndexed { index, name -> picture("/new/$name.png", rgb = listOf(0x6F7884, 0x17606A, 0x8B9640)[index]) }.toTypedArray()
        val grove = cells(doc.document)[1].box
        fun across(share: Double) = doc.view.toView(Point(grove.x + grove.width * share, grove.centre.y))
        over(across(0.1), *new)
        assertEquals("Add 3 cards" to "8 cards, 1 sheet", landing.words to landing.more)
        assertEquals(mapOf<Any, Boolean>(ItemPlace(doc.document.items[1].id) to false), landing.lines)
        shot("sheet-between")
        drop(across(0.1), *new)
        assertEquals(listOf("Ember", "Flint", "Cove", "Marsh", "Grove", "Tide", "Dune", "Dusk"), doc.document.items.map { it.name })
        assertEquals(3, doc.items.size)
        doc.undo.undo()
        assertEquals(5, doc.document.items.size, "one drop is one step")
        over(across(0.9), new[0])
        assertEquals("Add Flint", landing.words)
        drop(across(0.9), new[0])
        assertEquals(listOf("Ember", "Grove", "Flint"), doc.document.items.take(3).map { it.name })
        doc.undo.undo()
        val end = px(180.0, 240.0)
        over(end, *new)
        shot("sheet-end")
        drop(end, *new)
        assertEquals("Marsh", doc.document.items.last().name)
    }

    @Test
    fun onePictureOnTheMiddleOfACardTakesItsPlace() = with(sheet("Ember", "Dusk")) {
        val cove = picture("/new/Cove.png")
        val at = doc.view.toView(cells(doc.document)[1].box.centre)
        over(at, cove)
        assertEquals("Replace Dusk" to Mark.REPLACE, landing.words to landing.mark)
        shot("sheet-replace")
        drop(at, cove)
        assertEquals(listOf("Ember", "Cove"), doc.document.items.map { it.name })
        over(at, cove, picture("/new/Flint.png"))
        assertEquals("Add 2 cards", landing.words)
        // The name of a picture says the card and the layer it is for.
        val white = picture("/new/Ember.white.png")
        over(at, white)
        assertEquals("Add to White of Ember", landing.words)
        drop(at, white)
        assertEquals(listOf("Color", "White"), doc.document.items[0].images.map { doc.document.layer(it.layer)!!.name })
    }

    @Test
    fun rowsOfTheListsArePlacesToo() = with(sheet("Ember", "Dusk")) {
        val flint = picture("/new/Flint.png")
        val rows = doc.document.items.map { ItemPlace(it.id) }
        over(middle(rows[1]) + Offset(0f, -8f), flint)
        assertEquals("Add Flint", landing.words)
        assertEquals(mapOf<Any, Boolean>(rows[1] to false), landing.lines)
        shot("list")
        // A layer takes a picture for the chosen card.
        val overlay = assertNotNull(doc.document.layers.firstOrNull { it.name == "Overlay" || it.role == LayerRole.WHITE })
        val cut = assertNotNull(doc.document.layers.firstOrNull { it.role.line })
        doc.item = doc.document.items[1].id
        frames()
        assertEquals(DropEffect.COPY, over(middle(LayerPlace(overlay.id)), flint))
        assertEquals("Add to ${overlay.name} of Dusk", landing.words)
        shot("layer")
        assertEquals(DropEffect.NONE, over(middle(LayerPlace(cut.id)), flint))
        drop(middle(LayerPlace(overlay.id)), flint)
        assertEquals(2, doc.document.items[1].images.size)
        // The heading of a panel lies over the sheet and takes nothing.
        assertEquals(DropEffect.NONE, over(assertNotNull(doc.carrying.places["ground-grid"]).bounds().let { Offset(it.center.x, it.top + 4) }, flint))
        assertEquals(DropEffect.COPY, over(middle("back"), flint))
        assertEquals("Set the back", landing.words)
        shot("field")
        drop(middle("back"), flint)
        assertEquals("/new/Flint.png", doc.document.grid?.back)
    }

    @Test
    fun aDirectoryBringsItsPicturesByName() = with(sheet("Ember")) {
        picture("/set/Reef.png")
        picture("/set/Bloom.png")
        files.held["/set/notes.txt"] = ByteArray(3)
        val at = px(180.0, 240.0)
        over(at, directories = listOf(FilePath.of("/set")))
        assertEquals("Add 2 cards", landing.words)
        drop(at, directories = listOf(FilePath.of("/set")))
        assertEquals(listOf("Ember", "Bloom", "Reef"), doc.document.items.map { it.name })
    }

    @Test
    fun aDirectoryFindsTheMissingPictures() = with(sheet("Ember", "Dusk").withSources { "gone/$it" }.also { files.held.clear() }) {
        frames(20)
        assertEquals(2, doc.missingPictures().size)
        picture("/found/in/Ember.png")
        picture("/found/Dusk.png")
        val at = px(100.0, 240.0)
        assertEquals(DropEffect.LINK, over(at, directories = listOf(FilePath.of("/found"))))
        assertEquals("Find the 2 missing pictures here", landing.words)
        shot("missing")
        drop(at, directories = listOf(FilePath.of("/found")))
        frames(20)
        assertEquals(listOf("/found/in/Ember.png", "/found/Dusk.png"), doc.document.items.map { it.images.single().source })
        assertTrue(doc.missingPictures().isEmpty())
    }

    @Test
    fun aPanelOfABoxIsFilled() = with(PrintDocument.kirigami(Kirigami(KirigamiPreset.entries.first()))) {
        val tide = picture("/Tide.png")
        val panel = doc.document.pattern()!!.rows[1].second.first()
        val at = middle(PanelPlace(panel.id))
        over(at, tide, picture("/Moss.png"))
        assertEquals("Fill ${panel.name}" to "Moss.png is left out", landing.words to landing.more)
        shot("box-row")
        doc.folded.main = false
        frames(4)
        val on = doc.view.toView(panel.bounds.centre)
        over(on, tide)
        assertEquals("Fill ${panel.name}", landing.words)
        shot("box")
        drop(on, tide)
        assertEquals(panel.bounds, doc.page.objects.single().frame)
    }

    @Test
    fun aTableMakesACardForEachRow() = with(sheet("Frame")) {
        files.held["/data/cards.csv"] = "Name,Photo,Cost\nEmber,ember.png,3\nTide,tide.png,5\nDusk,gone.png,1\n".encodeToByteArray()
        picture("/data/ember.png", 400, 300)
        picture("/data/tide.png", 400, 300, 0x7F9E42)
        val table = FilePath.of("/data/cards.csv")
        over(px(100.0, 240.0), table)
        assertEquals("Import cards.csv", landing.words)
        drop(px(100.0, 240.0), table)
        suspend fun until(done: () -> Boolean) {
            repeat(400) { if (!done()) { delay(5); frames(1) } }
            assertTrue(done())
        }
        until { doc.tableImport?.table != null }
        shot("import-no-design")
        // No card has a name in braces yet: the dialog adds one with the columns on it.
        assertNull(doc.tableDesign)
        doc.edit("Add a card") { it.startingDesign(doc.tableImport!!.table!!) }
        assertEquals(listOf("Name", "Cost", "Photo").toSet(), doc.tableDesign!!.fields.toSet())
        shot("import")
        val before = doc.document
        doc.makeCards()
        frames()
        assertNull(doc.tableImport)
        assertEquals(listOf("Frame", "Ember", "Tide", "Dusk"), doc.document.items.map { it.name })
        val pictures = doc.document.pages.single().objects.filterIsInstance<com.isycat.dittoprint.model.Picture>()
        assertEquals(mapOf("ember" to 400, "tide" to 400, "gone" to 0), pictures.associate { it.name to it.pixelWidth })
        assertEquals(3, doc.items.size)
        assertEquals("1 picture of cards.csv was not found", doc.notice?.text)
        shot("import-done")
        doc.undo.undo()
        assertEquals(before, doc.document)
    }

    @Test
    fun aTableThatDoesNotReadSaysSo() = with(sheet("Frame")) {
        files.held["/bad.xlsx"] = ByteArray(20)
        doc.importTable(FilePath.of("/bad.xlsx"))
        repeat(200) { if (doc.tableImport?.problem == null) delay(5) }
        assertTrue(assertNotNull(doc.tableImport?.problem).startsWith("bad.xlsx could not be read as a table"))
        shot("import-bad")
    }

    @Test
    fun anOpenDialogTakesOnlyWhatItsFieldsHold() = with(sheet("Ember")) {
        doc.exporting = ExportKind.PNG
        frames(30)
        val key = assertNotNull(doc.carrying.places.keys.firstOrNull { it.toString().startsWith("target-") })
        assertEquals(DropEffect.NONE, over(px(100.0, 240.0), picture("/Tide.png")))
        assertEquals(DropEffect.LINK, over(middle(key), directories = listOf(FilePath.of("/Finished"))))
        assertEquals("Export into Finished", landing.words)
        shot("dialog")
    }

    @Test
    fun aPictureOfAWebsiteIsFetchedOrSaidToBeKeptBack() = with(PrintDocument.blankPage()) {
        val at = px(90.0, 100.0)
        PrintHost.pasted = FilePath.of("/program/pasted")
        try {
            picture("/there.png")
            val there = files.held.remove("/there.png")!!
            PrintHost.fetches = { address -> if (address.endsWith("grove.png?size=2")) there else if (address.endsWith("page.png")) "<html>".encodeToByteArray() else null }
            for (kept in listOf("https://example.com/tide.png", "https://example.com/page.png")) {
                over(at, text = true)
                assertTrue(drop(at, text = kept))
                repeat(40) { if (doc.notice == null) { delay(5); frames(1) } }
                assertEquals("That website does not hand over its picture. Save it, then drop the file.", doc.notice?.text)
                assertTrue(doc.page.objects.isEmpty() && files.held.isEmpty())
                shot("website-kept")
                doc.notice = null
            }
            over(at, text = true)
            drop(at, text = "https://example.com/art/grove.png?size=2")
            repeat(40) { if (doc.page.objects.isEmpty()) { delay(5); frames(1) } }
            assertEquals("grove", doc.page.objects.single().name)
            over(at, text = true)
            drop(at, text = "https://example.com/")
            assertTrue(doc.page.objects.any { it is TextFrame }, "another address is text")
        } finally {
            PrintHost.pasted = null
            PrintHost.fetches = ::fetched
        }
    }

    @Test
    fun aBrowserTellsKindsAndNumberOnly() = with(PrintDocument.blankPage()) {
        val at = px(60.0, 100.0)
        doc.carrying.over(Carried(null, null, listOf("image/png", "image/avif"), 2, false), at)
        assertEquals("Place 2 pictures", landing.words)
        assertEquals(listOf(40.0, 40.0), landing.frames.map { it.width.mm })
        shot("browser")
        doc.carrying.over(Carried(null, null, listOf(""), 1, false), at)
        assertEquals("Place on the page", landing.words)
        assertTrue(landing.frames.isEmpty() && landing.ground)
        doc.carrying.over(Carried(null, null, listOf("application/pdf"), 1, false), at)
        assertEquals("dittoPRINT cannot read this file", landing.words)
        doc.carrying.left()
        assertTrue(drop(at, FilePath.of("/Poster.dittoprint")))
        assertTrue(doc.page.objects.isEmpty(), "what it is shows once it is let go")
    }
}
