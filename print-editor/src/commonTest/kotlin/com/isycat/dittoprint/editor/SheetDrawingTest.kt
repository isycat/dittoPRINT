package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.export.toned
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Tone
import com.isycat.dittoprint.model.mm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SheetDrawingTest {
    /** The colour in the middle of the first card and the paper's, with only the layers of [roles] shown. An empty layer among them changes nothing. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun seen(vararg roles: LayerRole): Pair<Color, Color> {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        val sheet = PrintDocument.sheet()
        fun on(role: LayerRole) = LayerImage(sheet.layers.first { it.role == role }.id, role.name)
        val document = sheet.addingItem { GridItem(it, "card", listOf(on(LayerRole.WHITE), on(LayerRole.COLOR), on(LayerRole.DEPTH))) }.first
        val pictures = mapOf("WHITE" to flat(Color.White), "COLOR" to flat(Color.Red), "DEPTH" to flat(Color.Gray))
        val bitmap = ImageBitmap(210, 297)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), PxSize(210f, 297f)) {
            drawSheet(document, 0, { _, picture -> pictures[picture.image.source] }, 1f, null, { it.role in roles }) { box ->
                PxRect(box.x.mm.toFloat(), box.y.mm.toFloat(), box.right.mm.toFloat(), box.bottom.mm.toFloat())
            }
        }
        val centre = document.placed(0).first().box.centre
        return bitmap.toPixelMap().let { it[centre.x.mm.toInt(), centre.y.mm.toInt()] to it[1, 1] }
    }

    @Test
    fun whiteAndDepthShowOnceTheColourIsHidden() {
        assertEquals(Color.Red to Color.White, seen(LayerRole.WHITE, LayerRole.COLOR, LayerRole.DEPTH, LayerRole.OVERLAY))
        val (white, paper) = seen(LayerRole.WHITE, LayerRole.DEPTH, LayerRole.OVERLAY)
        assertEquals(Color.White, white)
        assertTrue(paper.red < 0.2f, "white ink on light paper: $paper")
        assertEquals(Color.Gray to Color.White, seen(LayerRole.DEPTH, LayerRole.OVERLAY))
    }

    /** A dithered picture is shown as dots of full ink, half of them for a picture half clear, and as it is until they are made. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun ditheredPixelsBecomeAPicture() {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        val made = flat(Color.Red.copy(alpha = 0.5f)).plainPixels().toned(Tone(dot = 1.0.mm), 1.0).bitmap().toPixelMap()
        val alphas = (0 until 88).flatMap { y -> (0 until 63).map { x -> made[x, y].alpha } }
        assertEquals(setOf(0f, 1f), alphas.toSet())
        assertEquals(0.5, alphas.count { it == 1f } / alphas.size.toDouble(), 0.02)
    }

    private fun flat(color: Color) = ImageBitmap(63, 88).also { Canvas(it).drawRect(0f, 0f, 63f, 88f, Paint().apply { this.color = color }) }

    /** Cards whose artwork fills the gaps meet with no paper between them, at scales where a cell's edge is not on a whole pixel. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun filledGapsShowNoPaperBetweenCards() {
        // A window registers Compose's drawing as it opens; a test has none.
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        var document = PrintDocument.sheet()
        for (name in listOf("a", "b", "c", "d")) document = document.addingItem { GridItem(it, name, listOf(LayerImage("color", name))) }.first
        val pictures = mapOf("a" to flat(Color.Red), "b" to flat(Color.Blue), "c" to flat(Color.Green), "d" to flat(Color.Magenta))
        val places = document.grid!!.cells(document.sheet)
        for (scale in listOf(1.37f, 2.3f, 2.9f, 3.33f)) {
            val width = (210 * scale).toInt()
            val height = (297 * scale).toInt()
            val bitmap = ImageBitmap(width, height)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), PxSize(width.toFloat(), height.toFloat())) {
                drawSheet(document, 0, { _, picture -> pictures[picture.image.source] }, scale, null, { it.role != LayerRole.CUT }) { box ->
                    PxRect((box.x.mm * scale).toFloat(), (box.y.mm * scale).toFloat(), (box.right.mm * scale).toFloat(), (box.bottom.mm * scale).toFloat())
                }
            }
            val pixels = bitmap.toPixelMap()
            // Across the first row of cards at half their height, and down the first column at half their width.
            val y = (places[0].centre.y.mm * scale).toInt()
            val paperAcross = ((places[0].x.mm * scale).toInt() + 1 until (places[2].right.mm * scale).toInt() - 1).count { pixels[it, y] == Color.White }
            assertEquals(0, paperAcross, "paper between cards in a row at scale $scale")
            val x = (places[0].centre.x.mm * scale).toInt()
            val paperDown = ((places[0].y.mm * scale).toInt() + 1 until (places[3].bottom.mm * scale).toInt() - 1).count { pixels[x, it] == Color.White }
            assertEquals(0, paperDown, "paper between cards in a column at scale $scale")
        }
    }
}
