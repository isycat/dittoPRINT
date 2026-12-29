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
import com.isycat.dittoprint.model.PrintDocument
import kotlin.test.Test
import kotlin.test.assertEquals

class SheetDrawingTest {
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
                drawSheet(document, 0, { pictures[it] }, scale, null, { it.role != LayerRole.CUT }) { box ->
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
