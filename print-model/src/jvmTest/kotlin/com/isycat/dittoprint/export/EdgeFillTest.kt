package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import kotlinx.coroutines.runBlocking
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class EdgeFillTest {
    private val red = Color(200, 30, 30)

    private fun picture(draw: Graphics2D.() -> Unit): Pixels {
        val image = BufferedImage(315, 440, BufferedImage.TYPE_INT_ARGB)
        image.createGraphics().apply { setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON) }.draw()
        return Pixels(315, 440, ByteArray(315 * 440 * 4) { i -> Color(image.getRGB(i / 4 % 315, i / 4 / 315), true).let { listOf(it.red, it.green, it.blue, it.alpha)[i % 4] }.toByte() })
    }

    private fun Pixels.at(x: Int, y: Int) = ((y * width + x) * 4).let { Color(rgba[it].toInt() and 0xFF, rgba[it + 1].toInt() and 0xFF, rgba[it + 2].toInt() and 0xFF, rgba[it + 3].toInt() and 0xFF) }
    private val corners = listOf(0 to 0, 314 to 0, 0 to 439, 314 to 439)

    @Test
    fun `rounded corners are squared, clear or on white`() {
        val card = picture { color = red; fillRoundRect(0, 0, 315, 440, 30, 30) }
        val scan = picture { color = Color.WHITE; fillRect(0, 0, 315, 440); color = red; fillRoundRect(0, 0, 315, 440, 30, 30) }
        for ((x, y) in corners) {
            assertEquals(0, card.at(x, y).alpha)
            assertEquals(red, card.edged().at(x, y))
            assertEquals(red, scan.edged().at(x, y))
        }
    }

    @Test
    fun `a layer that does not reach the edges stays as it is`() {
        val frame = picture { color = Color.ORANGE; stroke = BasicStroke(3f); drawRoundRect(12, 12, 290, 415, 16, 16) }
        assertContentEquals(frame.rgba, frame.edged().rgba)
    }

    /** Four cards with rounded corners meet with no clear pixel between them where the gaps are filled. */
    @Test
    fun `no notch is left where filled cards meet`() = runBlocking {
        val card = picture { color = red; fillRoundRect(0, 0, 315, 440, 30, 30) }
        val source = object : ExportSource {
            override suspend fun pixels(source: String) = card
            override fun font(style: TextStyle): FontFile? = null
            override fun lines(frame: TextFrame): List<SetLine> = emptyList()
        }
        var document = PrintDocument.sheet()
        val layer = document.layerFor(LayerRole.COLOR)!!.id
        repeat(9) { n -> document = document.addingItem { GridItem(it, "card $n", listOf(LayerImage(layer, "card", 315, 440))) }.first }
        val png = ImageIO.read(SheetPng(document, 0, setOf(layer), 127.0, false, source).write().inputStream())
        val places = document.grid!!.cells(document.sheet)
        val from = places.first().centre
        val to = places.last().centre
        val clear = ((from.y.mm * 5).toInt()..(to.y.mm * 5).toInt()).sumOf { y -> ((from.x.mm * 5).toInt()..(to.x.mm * 5).toInt()).count { x -> png.getRGB(x, y) != red.rgb } }
        assertEquals(0, clear)
    }
}
