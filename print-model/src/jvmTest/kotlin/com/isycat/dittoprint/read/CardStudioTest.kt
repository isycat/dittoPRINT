package com.isycat.dittoprint.read

import com.charleskorn.kaml.MultiLineStringStyle
import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.isycat.dittoprint.export.ExportSource
import com.isycat.dittoprint.export.FontFile
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.SetLine
import com.isycat.dittoprint.export.SheetPng
import com.isycat.dittoprint.model.Anchor
import com.isycat.dittoprint.model.AppliedSettings
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.LayerSettings
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintFormat
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.applied
import com.isycat.dittoprint.model.mm
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Files as cardSTUDIO writes them: its classes and its YAML settings. */
class CardStudioTest {
    @Serializable
    private data class CardFile(val version: Int, val widthPx: Int? = null, val heightPx: Int? = null, val layers: List<CardLayer> = emptyList())

    @Serializable
    private data class Settings(val opacity: Double? = null, val dither: Boolean? = null, val ditherDotMm: Double? = null, val depthMm: Double? = null)

    @Serializable
    private data class CardLayer(
        val tag: String, val tagSetByUser: Boolean = false, val file: String? = null, val url: String? = null, val name: String? = null,
        val widthPx: Int, val heightPx: Int, val settings: Settings? = null, val png: String,
    )

    private val yaml = Yaml(configuration = YamlConfiguration(encodeDefaults = false, strictMode = false, multiLineStringStyle = MultiLineStringStyle.Literal))
    private fun encoded(bytes: ByteArray) = Base64.getMimeEncoder(76, "\n".toByteArray()).encodeToString(bytes)

    private val project = """
        version: 1
        page:
          name: "US Letter"
          widthMm: 215.9
          heightMm: 279.4
        spacing:
          xMm: 2.0
          yMm: 4.0
          mode: "BETWEEN"
          yFormula: "1.5 + 2.5"
        anchor:
          horizontal: "START"
          vertical: "END"
        fill:
          marginMm: 1.5
        customTags:
        - "Foil"
        tagSettings:
          "White":
            opacity: 0.5
        cards:
        - layers:
          - tag: "White"
            file: "art/a.white.png"
            widthPx: 2803
            heightPx: 3915
          - tag: "Color"
            file: "art/a.png"
            widthPx: 2803
            heightPx: 3915
          - tag: "foil"
            file: "deck-images/pasted-1.png"
            widthPx: 1000
            heightPx: 1000
            tagSetByUser: true
            source: "D:/x.png"
        - layers:
          - tag: "Color"
            file: "C:/cards/b.png"
            widthPx: 2803
            heightPx: 3915
          widthPx: 2225
          heightPx: 3115
    """.trimIndent()

    @Test
    fun aProjectOpensAsASheet() {
        val document = CardStudio.project(project)
        val grid = document.grid!!
        assertEquals(Size(215.9.mm, 279.4.mm), document.sheet)
        assertEquals(Size(63.mm, 88.mm), grid.cell)
        assertEquals(Size(65.mm, 92.mm), grid.pitch)
        assertEquals(false, grid.setByPitch)
        assertEquals(Anchor.BOTTOM_LEFT, grid.position)
        assertEquals(true to 1.5, grid.fillGaps to grid.fillMargin.mm)
        assertEquals(listOf("Cut", "Depth", "Foil", "Overlay", "Color", "White"), document.layers.map { it.name })
        assertEquals(listOf("a", "b"), document.items.map { it.name })
        assertEquals(listOf("art/a.white.png", "art/a.png", "deck-images/pasted-1.png"), document.items[0].images.map { it.source })
        assertNull(document.items[0].size)
        assertEquals(50.0, document.items[1].size!!.width.mm, 0.02)
        assertEquals(LayerSettings(opacity = 0.5), document.layers.last().settings)
        assertEquals(AppliedSettings(0.5, true, 0.1.mm, 0.3.mm), document.applied(document.items[0].images[0]))
        assertEquals(document, PrintFormat.read(PrintFormat.write(document)))
    }

    /** A card smaller than the largest lies in the middle of its cell, as does a picture smaller than its card, and both are spread as far as the cell. */
    @Test
    fun cardsAndPicturesKeepTheirSize() {
        val document = CardStudio.project(project)
        val cells = document.grid!!.cells(document.sheet)
        val (first, second) = document.placed(0)
        assertEquals(cells[0], first.box)
        val foil = first.on(document.layers.first { it.name == "Foil" }.id).single()
        assertEquals(1000 * 89.9 / 4000, foil.box.width.mm, 0.01)
        assertEquals(cells[0].centre.x.mm, foil.box.centre.x.mm, 1e-6)
        assertEquals(cells[1].centre.y.mm, second.box.centre.y.mm, 1e-6)
        val colour = second.images.single()
        assertEquals(cells[1].x.mm - 1.0, (colour.box.x - colour.spread.left).mm, 1e-6)
    }

    @Test
    fun aCardFileHoldsItsPictures() {
        val pictures = listOf(Random(1).nextBytes(5000), Random(2).nextBytes(40), Random(3).nextBytes(900))
        val text = yaml.encodeToString(
            CardFile.serializer(),
            CardFile(1, 2803, 3915, listOf(
                CardLayer("Color", file = "D:\\cards\\Mega Absol.png", widthPx = 2803, heightPx = 3915, png = encoded(pictures[0])),
                CardLayer("Color", url = "https://example.com/foil.png", widthPx = 2803, heightPx = 3915, png = encoded(pictures[1])),
                CardLayer("Gold foil", tagSetByUser = true, name = "Pasted", widthPx = 2803, heightPx = 3915, settings = Settings(0.75, ditherDotMm = 0.15), png = encoded(pictures[2])),
            )),
        )
        pictures.forEachIndexed { index, bytes -> assertContentEquals(bytes, CardStudio.picture(text, index)) }
        assertFailsWith<IllegalArgumentException> { CardStudio.picture(text, 3) }
        val opened = CardStudio.card(text, "Absol.cscard")
        val item = opened.items.single()
        assertEquals("Mega Absol" to "Absol.cscard", item.name to item.source)
        assertEquals(listOf("Absol.cscard#0", "Absol.cscard#1", "Absol.cscard#2"), item.images.map { it.source })
        assertEquals("Absol.cscard" to 1, CardStudio.held("Absol.cscard#1"))
        assertNull(CardStudio.held("art#1.png"))
        assertEquals(listOf(null, null, LayerSettings(0.75, dot = 0.15.mm)), item.images.map { it.settings })
        // On a sheet of its own the new tag's layer is over the colour and under the depth map.
        val (after, added) = CardStudio.readCard(text).addTo(PrintDocument.sheet(), "Absol.cscard")
        assertEquals(listOf("Cut", "Depth", "Gold foil", "Overlay", "Color", "White"), after.layers.map { it.name })
        assertEquals(3, after.placed(0).single { it.item.id == added.id }.images.size)
        assertEquals(LayerRole.OVERLAY, after.layers[2].role)
    }

    /** Two pictures on one layer are printed on one sheet, the later one over the earlier. */
    @Test
    fun severalPicturesOnOneLayerAreMerged() = runBlocking {
        val document = CardStudio.project("""
            version: 1
            page: { name: "A4", widthMm: 210.0, heightMm: 297.0 }
            spacing: { xMm: 66.0, yMm: 91.0, mode: "PERIOD" }
            cards:
            - layers:
              - { tag: "Color", file: "under", widthPx: 2803, heightPx: 3915 }
              - { tag: "Color", file: "over", widthPx: 1000, heightPx: 1000 }
        """.trimIndent())
        val source = object : ExportSource {
            override suspend fun pixels(source: String) = Pixels(1, 1, if (source == "under") byteArrayOf(-1, 0, 0, -1) else byteArrayOf(0, 0, -1, -1))
            override fun font(style: TextStyle): FontFile? = null
            override fun lines(frame: TextFrame): List<SetLine> = emptyList()
        }
        val sheet = ImageIO.read(ByteArrayInputStream(SheetPng(document, 0, setOf("color"), 25.4, white = false, source = source).write()))
        val box = document.placed(0).single().box
        fun at(x: Length, y: Length) = sheet.getRGB(x.mm.toInt(), y.mm.toInt())
        assertEquals(0xFF0000FF.toInt(), at(box.centre.x, box.centre.y))
        assertEquals(0xFFFF0000.toInt(), at(box.x + 3.mm, box.y + 3.mm))
        assertEquals(0, at(box.x - 3.mm, box.y) ushr 24)
    }

    @Test
    fun otherFilesAreRefusedWithTheReason() {
        assertTrue("not a cardSTUDIO project" in assertFailsWith<IllegalArgumentException> { CardStudio.project("cards: []") }.message!!)
        assertTrue("newer cardSTUDIO" in assertFailsWith<IllegalArgumentException> { CardStudio.project("version: 2") }.message!!)
    }

    /** Saved in another directory, a document names its files from there. */
    @Test
    fun everyFileOfADocumentIsNamedAnew() {
        val document = CardStudio.project(project).let { it.copy(grid = it.grid!!.copy(back = "back.png")) }
        val moved = document.withSources { "/x/$it" }
        assertEquals("/x/back.png", moved.grid!!.back)
        assertTrue(moved.items.all { item -> item.source!!.startsWith("/x/") && item.images.all { it.source.startsWith("/x/") } })
    }
}
