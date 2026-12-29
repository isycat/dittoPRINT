package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import com.isycat.compose.ditto.DittoTheme
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.export.TurnOn
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.movingItems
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The back of a card sheet in the view: turning to it, setting backs, and where each one lies. */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class, ExperimentalForeignApi::class)
class SheetBacksTest {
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

    private inner class Hand(val doc: PrintDoc, val scene: ImageComposeScene) {
        private var time = 1000L

        suspend fun frames(count: Int = 3) = repeat(count) {
            time += 16
            scene.render(time * 1_000_000)
            delay(2)
        }

        suspend fun send(type: PointerEventType, at: Offset, down: Boolean = false, changed: Boolean = false) {
            scene.sendPointerEvent(type, at, timeMillis = time, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = down), button = if (changed) PointerButton.Primary else null)
            frames(1)
        }

        suspend fun press(at: Offset) {
            time += 1000
            send(PointerEventType.Move, at)
            send(PointerEventType.Press, at, down = true, changed = true)
            send(PointerEventType.Release, at, changed = true)
        }

        /** Holds what is at [from] over [to]. */
        suspend fun hold(from: Offset, to: Offset) {
            time += 1000
            send(PointerEventType.Move, from)
            send(PointerEventType.Press, from, down = true, changed = true)
            for (step in 1..4) send(PointerEventType.Move, from + (to - from) * (step / 4f), down = true)
        }

        fun px(at: Point) = doc.view.toView(at)

        /** The colour in the picture of the window at [at]. */
        suspend fun colour(at: Offset): Int {
            frames(12)
            val pixels = decodePixels(scene.render(time * 1_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            val start = (at.y.toInt() * pixels.width + at.x.toInt()) * 4
            return (0..2).fold(0) { all, part -> (all shl 8) or (pixels.rgba[start + part].toInt() and 255) }
        }

        suspend fun set(file: FilePath, item: String?) {
            doc.setBack(file, item)
            repeat(300) { if (!doc.onBack) delay(5) }
            frames(20)
        }

        /** Keeps the editor as it shows now, in the directory that DITTOPRINT_SHOTS names. */
        suspend fun shot(name: String) {
            val directory = platform.posix.getenv("DITTOPRINT_SHOTS")?.toKString() ?: return
            frames(40)
            systemFiles.write(FilePath.of("$directory/$name.png"), scene.render(time * 1_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }

    private fun with(document: PrintDocument, test: suspend Hand.() -> Unit) = runBlocking {
        val doc = PrintDoc(HeldContext(files, this), FilePath.of("/deck/Deck.dittoprint"), document, untitled = false)
        val scene = ImageComposeScene(WIDTH, 940, Density(1f)) { DittoTheme { PrintEditor(doc, Modifier.fillMaxSize()) } }
        try {
            Hand(doc, scene).run {
                frames(20)
                test()
            }
        } finally {
            scene.close()
            doc.carrying.left()
        }
    }

    private fun sheet(count: Int): PrintDocument {
        val sheet = PrintDocument.sheet()
        val color = sheet.layerFor(LayerRole.COLOR)!!.id
        return (0 until count).fold(sheet) { held, index ->
            val name = "Card ${index + 1}"
            picture("/deck/$name.png", rgb = listOf(0xA33B3B, 0x2F6B45, 0x2A4D8F, 0x7A5A22, 0x5B2A86, 0x1F6470)[index % 6])
            held.addingItem { GridItem(it, name, listOf(LayerImage(color, "$name.png", 630, 880)), "$name.png") }.first
        }
    }

    private fun near(expected: Int, actual: Int) =
        assertTrue((0..2).all { abs((expected shr 8 * it and 255) - (actual shr 8 * it and 255)) < 12 }, "expected ${expected.toString(16)}, was ${actual.toString(16)}")

    @Test
    fun theButtonTurnsTheSheetOver() = with(sheet(2)) {
        val card = px(slots(doc.document)[0].box.centre)
        near(0xA33B3B, colour(card))
        shot("front")
        // Left of the right panels, under the ruler.
        val button = Offset(WIDTH - 308f - 24f - 8f - 18f, 48f + 18f)
        press(button)
        assertNotNull(doc.shownBack)
        near(0xFFFFFF, colour(card))
        shot("back-none")
        press(button)
        assertNull(doc.shownBack)
        near(0xA33B3B, colour(card))
        doc.edit("Stop printing backs") { it.copy(grid = it.grid!!.copy(printBacks = false)) }
        doc.onBack = true
        assertNull(doc.shownBack)
    }

    @Test
    fun aBackThatIsSetIsShownBehindItsCard() = with(sheet(2).let { it.movingItems(setOf(it.items[1].id), 5) }) {
        val every = picture("/Back.png", rgb = 0x203A80)
        val own = picture("/Own.png", rgb = 0xB08020)
        val cells = slots(doc.document).map { px(it.box.centre) }
        set(every, null)
        assertNotNull(doc.shownBack, "setting a back shows it")
        // Turned over its side edge: the first cell's back is third in its row, the sixth's is fourth.
        near(0x203A80, colour(cells[2]))
        near(0x203A80, colour(cells[3]))
        near(0xFFFFFF, colour(cells[0]))
        near(0xFFFFFF, colour(cells[5]))
        shot("back-every")
        press(cells[3])
        assertEquals(doc.document.items[1].id, doc.item, "a press on a back chooses its card")
        set(own, doc.item)
        near(0x203A80, colour(cells[2]))
        near(0xB08020, colour(cells[3]))
        shot("back-own")
        // Over the short edge the rows change places.
        doc.export.turnOn = TurnOn.SHORT_EDGE
        near(0x203A80, colour(cells[6]))
        near(0xB08020, colour(cells[5]))
        doc.export.turnOn = TurnOn.LONG_EDGE
        doc.undo.undo()
        doc.undo.undo()
        near(0xFFFFFF, colour(cells[2]))
        // A tool draws on the front.
        doc.pick(ToolKind.RECTANGLE)
        assertNull(doc.shownBack)
    }

    @Test
    fun everySheetHasItsBack() = with(sheet(11)) {
        set(picture("/Back.png", rgb = 0x203A80), null)
        val back = assertNotNull(doc.shownBack)
        assertEquals(2, back.sheets().size)
        assertEquals(doc.document.items.map { it.id }.toSet(), shownCells(doc).map { it.item.id }.toSet())
        val second = shownCells(doc).filter { it.sheet == 1 }.map { it.box }
        assertEquals(slots(doc.document).filter { it.sheet == 1 && it.cell % 9 in 1..2 }.map { it.box.y }, second.map { it.y })
        assertEquals(slots(doc.document).filter { it.sheet == 1 && it.cell % 9 in 1..2 }.map { it.box.x.mm.toInt() }, second.map { it.x.mm.toInt() }.sorted())
    }

    @Test
    fun aCarriedCardShowsWhereItGoes() = with(sheet(4)) {
        val cells = slots(doc.document).map { px(it.box.centre) }
        hold(cells[0], cells[7] + Offset(20f, 10f))
        shot("move-empty")
        near(0x2F6B45, colour(cells[1]))
        assertTrue(doc.cancelDrag())
        hold(cells[3], cells[1])
        // The second and third stand where they will.
        near(0x2F6B45, colour(cells[2]))
        shot("move-between")
        assertTrue(doc.cancelDrag())
        near(0x2A4D8F, colour(cells[2]))
        // Two of them, to the place of the first.
        doc.items = doc.document.items.drop(2).map { it.id }.toSet()
        hold(cells[2], cells[0])
        assertEquals(slots(doc.document).take(2).map { it.box }, doc.cardDrag.lands)
        assertEquals(doc.document.items[0].id to false, doc.cardDrag.line)
        near(0xA33B3B, colour(cells[2]))
        shot("move-two")
        send(PointerEventType.Release, cells[0], changed = true)
        assertEquals(listOf("Card 3", "Card 4", "Card 1", "Card 2"), doc.document.items.map { it.name })
        assertTrue(!doc.cardDrag.lifted && doc.cardDrag.others == null)
    }

    private companion object {
        const val WIDTH = 1440
    }
}
