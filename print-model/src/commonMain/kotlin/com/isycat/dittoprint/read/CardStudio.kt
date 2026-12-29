package com.isycat.dittoprint.read

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.isycat.dittoprint.model.Anchor
import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.LayerSettings
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.mm
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * cardSTUDIO's files: a project (`.cshproj`) names its pictures' files, and a card (`.cscard`) holds its pictures. The
 * endings before 2026-10-23, `.chproj` and `.chcard`, are the same formats.
 */
object CardStudio {
    val PROJECTS = listOf("cshproj", "chproj")
    val CARDS = listOf("cscard", "chcard")
    private const val VERSION = 1

    @Serializable
    private data class Header(val version: Int)

    @Serializable
    private data class Project(
        val page: PageEntry,
        val spacing: SpacingEntry,
        val anchor: AnchorEntry = AnchorEntry(),
        val fill: FillEntry? = null,
        val customTags: List<String> = emptyList(),
        val layerOrder: List<String> = emptyList(),
        val tagSettings: Map<String, Settings> = emptyMap(),
        val cards: List<Card> = emptyList(),
    )

    @Serializable
    private data class PageEntry(val widthMm: Double, val heightMm: Double)

    @Serializable
    private enum class SpacingMode { BETWEEN, PERIOD }

    @Serializable
    private data class SpacingEntry(val xMm: Double, val yMm: Double, val mode: SpacingMode)

    @Serializable
    private enum class Along(val place: Int) { START(0), CENTER(1), END(2) }

    @Serializable
    private data class AnchorEntry(val horizontal: Along = Along.CENTER, val vertical: Along = Along.CENTER)

    @Serializable
    private data class FillEntry(val marginMm: Double)

    @Serializable
    private data class Settings(val opacity: Double? = null, val dither: Boolean? = null, val ditherDotMm: Double? = null, val depthMm: Double? = null) {
        fun ours() = LayerSettings(opacity, dither, ditherDotMm?.mm, depthMm?.mm).orNull()
    }

    /** A card, of a project or in a file of its own. */
    @Serializable
    private data class Card(val layers: List<LayerEntry> = emptyList(), val widthPx: Int? = null, val heightPx: Int? = null)

    /** [file] is where a project's picture is; in a card's own file it is where the picture held there came from. */
    @Serializable
    private data class LayerEntry(
        val tag: String, val widthPx: Int, val heightPx: Int, val file: String? = null, val url: String? = null, val name: String? = null, val settings: Settings? = null,
    )

    private val yaml = Yaml(configuration = YamlConfiguration(encodeDefaults = false, strictMode = false, codePointLimit = Int.MAX_VALUE))

    private fun <T> read(text: String, kind: String, read: () -> T): T {
        val version = try {
            yaml.decodeFromString(Header.serializer(), text).version
        } catch (e: Exception) {
            throw IllegalArgumentException("it is not a cardSTUDIO $kind", e)
        }
        require(version <= VERSION) { "it was saved by a newer cardSTUDIO (format $version, dittoPRINT reads $VERSION)" }
        return try {
            read()
        } catch (e: Exception) {
            throw IllegalArgumentException("the $kind does not read: ${e.message}", e)
        }
    }

    /** The project in [text] as a sheet. Its pictures are named as the project names them: beside it, or by a whole path. */
    fun project(text: String): PrintDocument {
        val project = read(text, "project") { yaml.decodeFromString(Project.serializer(), text) }
        val sizes = project.cards.mapNotNull { it.size() }
        // Every card has a cell as large as the largest, and lies in the middle of it.
        val cell = if (sizes.isEmpty()) GridLayout.CARD_SHEET.cell else Size(sizes.maxOf { it.width }, sizes.maxOf { it.height })
        val grid = grid(cell).copy(
            setByPitch = project.spacing.mode == SpacingMode.PERIOD,
            position = Anchor.entries.first { it.column == project.anchor.horizontal.place && it.row == project.anchor.vertical.place },
            fillGaps = project.fill != null, fillMargin = Length(project.fill?.marginMm ?: GridLayout.CARD_SHEET.fillMargin.mm),
        ).let {
            val by = Size(Length(project.spacing.xMm), Length(project.spacing.yMm))
            if (it.setByPitch) it.copy(pitch = by) else it.withGap(by)
        }
        val order = (project.layerOrder + listOf("White", "Color", "Overlay") + project.customTags + "Depth").distinctBy { it.trim().lowercase() }
        val sheet = PrintDocument.sheet(grid)
        val inks = sheet.layers.filter { !it.role.line }
        val empty = sheet.copy(
            pages = sheet.pages.map { it.copy(size = Size(Length(project.page.widthMm), Length(project.page.heightMm))) },
            layers = sheet.layers.filter { it.role.line } + order.asReversed().mapIndexed { index, tag -> inks.named(tag) ?: Layer("layer-$index", tag.trim(), LayerRole.OVERLAY) },
        )
        val filled = project.cards.fold(empty) { held, card -> held.adding(card) { _, layer -> layer.file.orEmpty() }.first }
        return filled.copy(layers = filled.layers.map { layer ->
            val own = project.tagSettings.entries.firstOrNull { !layer.role.line && it.key.trim().equals(layer.name, ignoreCase = true) }
            layer.copy(settings = own?.value?.ours())
        })
    }

    /** The card in [text], of the file [source], as a sheet of its size. */
    fun card(text: String, source: String): PrintDocument {
        val card = cardIn(text)
        val sheet = PrintDocument.sheet(grid(card.size() ?: GridLayout.CARD_SHEET.cell))
        return sheet.adding(card, source) { index, _ -> held(source, index) }.first
    }

    /** The card in a card file, read once, to put on a sheet. */
    class ReadCard internal constructor(private val add: (PrintDocument, String) -> Pair<PrintDocument, GridItem>) {
        /** [document], a sheet, with the card after its others. [source] is how the document names the card's file. */
        fun addTo(document: PrintDocument, source: String): Pair<PrintDocument, GridItem> = add(document, source)
    }

    fun readCard(text: String): ReadCard {
        val card = cardIn(text)
        return ReadCard { document, source -> document.adding(card, source) { index, _ -> held(source, index) } }
    }

    private fun cardIn(text: String): Card = withoutPictures(text).let { short -> read(short, "card") { yaml.decodeFromString(Card.serializer(), short) } }

    private fun grid(cell: Size) = GridLayout.CARD_SHEET.withCell(cell).let { it.withGap(GridLayout.CARD_SHEET.gap) }.copy(cutLines = CutLines.NONE)

    private fun List<Layer>.named(tag: String) = firstOrNull { it.name.equals(tag.trim(), ignoreCase = true) }

    /** A picture of a card for the layer [tag], at print size: [source] is how the document names it. */
    class CardPicture(val tag: String, val widthPx: Int, val heightPx: Int, val source: String)

    /** [document], a sheet, with the card [name] of the card file [file] in its first empty cell. */
    fun adding(document: PrintDocument, name: String, file: String, pictures: List<CardPicture>): Pair<PrintDocument, GridItem> =
        document.adding(card(pictures), file, name) { index, _ -> pictures[index].source }

    /** [document] with [pictures] as those of its item [id], which each keep what was set for the item on their layer. */
    fun updating(document: PrintDocument, id: String, name: String, pictures: List<CardPicture>): PrintDocument {
        val before = document.items.firstOrNull { it.id == id } ?: return document
        val (added, made) = document.adding(card(pictures), before.source, name) { index, _ -> pictures[index].source }
        val images = made.images.map { image -> image.copy(settings = before.images.firstOrNull { it.layer == image.layer }?.settings) }
        val after = before.copy(name = name, images = images, size = made.size)
        return added.copy(items = document.items.map { if (it.id == id) after else it }, nextId = if (added.layers == document.layers) document.nextId else added.nextId)
    }

    private fun card(pictures: List<CardPicture>) = Card(pictures.map { LayerEntry(it.tag, it.widthPx, it.heightPx) })

    private fun PrintDocument.adding(card: Card, source: String? = null, called: String? = null, picture: (index: Int, layer: LayerEntry) -> String): Pair<PrintDocument, GridItem> {
        var next = nextId
        val held = layers.toMutableList()
        // A tag the sheet has no layer for prints over the colour and under a depth map.
        fun layer(tag: String): Layer = held.filter { !it.role.line }.named(tag) ?: Layer("layer-${next++}", tag.trim(), LayerRole.OVERLAY).also { made ->
            held.add(held.indexOfFirst { !it.role.line && it.role != LayerRole.DEPTH }.let { if (it < 0) held.size else it }, made)
        }
        val size = card.size()
        val natural = card.natural()
        val images = card.layers.mapIndexed { index, entry ->
            val own = if (size == null || natural == null || (entry.widthPx == natural.first && entry.heightPx == natural.second)) null
            else Size(size.width * (entry.widthPx.toDouble() / natural.first), size.height * (entry.heightPx.toDouble() / natural.second))
            LayerImage(layer(entry.tag).id, picture(index, entry), entry.widthPx, entry.heightPx, own, entry.settings?.ours())
        }
        // A project can list "a.white.png" before "a.png".
        val first = card.layers.firstOrNull { it.tag.equals("Color", ignoreCase = true) } ?: card.layers.firstOrNull()
        val name = called ?: (first?.file ?: first?.url?.substringBefore('?') ?: first?.name).orEmpty().substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.').ifBlank { "Card" }
        val cell = grid?.cell
        return copy(layers = held, nextId = next).addingItem { id -> GridItem(id, name, images, source ?: images.firstOrNull()?.source, size.takeIf { it != cell }) }
    }

    /** The largest width and height of the card's pictures, in pixels. */
    private fun Card.natural(): Pair<Int, Int>? = if (layers.isEmpty()) null else layers.maxOf { it.widthPx } to layers.maxOf { it.heightPx }

    private fun Card.size(): Size? {
        val natural = natural() ?: return null
        val (width, height) = if (widthPx != null && heightPx != null) widthPx to heightPx else natural
        return Size(printed(width), printed(height))
    }

    /** The size [px] pixels print at, 4000 to 89.9 mm, in as few decimals as come back to the same pixels: 2803 is 63 mm. */
    private fun printed(px: Int): Length {
        val exact = px * 89.9 / 4000
        for (tens in listOf(1, 10, 100)) round(exact * tens).div(tens).let { if ((it * 4000 / 89.9).roundToInt() == px) return it.mm }
        return exact.mm
    }

    /** What names the picture at [index] in the card file [source]: `Ember.cscard#0`. */
    private fun held(source: String, index: Int) = "$source#$index"

    private val HELD = Regex("(.*\\.(?:${CARDS.joinToString("|")}))#(\\d+)", RegexOption.IGNORE_CASE)

    /** The card file and the place in it that [source] names; null where it is a picture's own file. */
    fun held(source: String): Pair<String, Int>? = HELD.matchEntire(source)?.let { it.groupValues[1] to it.groupValues[2].toInt() }

    /** The PNG at [index] in the card file [text]. */
    fun picture(text: String, index: Int): ByteArray {
        var at = 0
        var found: ByteArray? = null
        eachPicture(text) { encoded -> if (at++ == index) found = Base64.Mime.decode(encoded()) }
        return requireNotNull(found) { "the card has no picture ${index + 1}" }
    }

    /** [text] with its pictures left out, for the reader of the rest: a print-size picture is tens of megabytes of base64. */
    private fun withoutPictures(text: String): String = eachPicture(text) {}

    /**
     * Hands every picture of the card file [text] to [found] and returns the text without them. A picture is the lines
     * under `png: |` that are further in than it, or one line behind `png:`, as cardSTUDIO writes them.
     */
    private fun eachPicture(text: String, found: (encoded: () -> CharSequence) -> Unit): String {
        val rest = StringBuilder()
        var at = 0
        while (at < text.length) {
            val end = text.indexOf('\n', at).let { if (it < 0) text.length else it + 1 }
            val key = text.indexOf("png:", at).takeIf { it in at until end }
            // The key of a list's entry can stand behind its dash.
            if (key == null || !(at until key).all { text[it] == ' ' || text[it] == '-' }) {
                rest.append(text, at, end)
                at = end
                continue
            }
            rest.append(text, at, key).append("png: \"\"\n")
            val value = text.substring(key + 4, end).trim()
            // One that fits on a line stands behind its key.
            if (!value.startsWith("|")) {
                found { value.trim('"', '\'') }
                at = end
                continue
            }
            val from = end
            var until = end
            while (until < text.length) {
                var letter = until
                while (letter < text.length && text[letter] == ' ') letter++
                val blank = letter == text.length || text[letter] == '\n' || text[letter] == '\r'
                if (!blank && letter - until <= key - at) break
                until = text.indexOf('\n', letter).let { if (it < 0) text.length else it + 1 }
            }
            found { text.subSequence(from, until) }
            at = until
        }
        return rest.toString()
    }
}
