package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable
import kotlin.math.floor

/** What cuts each cell of a grid out of the sheet. */
@Serializable
enum class CutLines(val label: String) {
    NONE("None"), SQUARE("Square corners"), ROUND("Round corners"), ELLIPSE("Round each"), CROP_MARKS("Crop marks"), FOLD("Fold line"),
}

/**
 * Cells of one size repeated on a sheet. The card sheet, labels, stickers, business cards and booklets are presets of
 * it. The distance from one cell's left edge to the next is the [pitch]; the gap is what is left between two cells.
 */
@Serializable
data class GridLayout(
    val preset: String = "Card sheet",
    val cell: Size = Size(63.mm, 88.mm),
    val pitch: Size = Size(66.mm, 91.mm),
    /** Whether the person sets the pitch (true) or the gap (false). The other follows. */
    val setByPitch: Boolean = true,
    val position: Anchor = Anchor.CENTRE,
    /** How many of each design are printed. */
    val copies: Int = 1,
    /** Whether each cell's artwork is extended into the gaps round it, so a cut that is slightly off shows no paper. */
    val fillGaps: Boolean = true,
    /** How far past the outer cells the fill goes. */
    val fillMargin: Length = 3.mm,
    val printBacks: Boolean = true,
    /** The picture on the back of every design that has no back of its own. Empty for none. */
    val back: String = "",
    /** Whether every design is drawn turned half round in its cell, as the backs of a sheet turned over its top edge are. */
    val turned: Boolean = false,
    val cutLines: CutLines = CutLines.ROUND,
    val cornerRadius: Length = 3.mm,
    val cropMarks: Boolean = false,
    /** What one cell holds, as its panels name it: "Card", "Label". */
    val noun: String = "Card",
) {
    val gap: Size get() = Size(pitch.width - cell.width, pitch.height - cell.height)

    fun withCell(cell: Size): GridLayout =
        if (setByPitch) copy(cell = cell) else copy(cell = cell, pitch = Size(cell.width + gap.width, cell.height + gap.height))

    fun withGap(gap: Size): GridLayout = copy(pitch = Size(cell.width + gap.width, cell.height + gap.height))

    /** How many columns and rows fit on [sheet]. A cell that does not fit at all gives none. */
    fun fits(sheet: Size): GridFit {
        fun along(space: Length, cell: Length, pitch: Length): Int = when {
            cell.mm <= 0.0 || cell > space + EPSILON -> 0
            pitch.mm <= 0.0 -> 1
            else -> floor((space.mm - cell.mm + EPSILON.mm) / pitch.mm).toInt() + 1
        }
        return GridFit(along(sheet.width, cell.width, pitch.width), along(sheet.height, cell.height, pitch.height))
    }

    /**
     * How far the artwork of cell [index] on [sheet] is extended past each of its sides to fill the gaps: half the gap
     * towards a neighbour, the [fillMargin] at the outside of the grid.
     */
    fun spread(sheet: Size, index: Int): Insets {
        val fit = fits(sheet)
        if (fit.perSheet == 0) return Insets.NONE
        val column = index % fit.columns
        val row = index / fit.columns
        val across = Length(gap.width.mm.coerceAtLeast(0.0) / 2)
        val down = Length(gap.height.mm.coerceAtLeast(0.0) / 2)
        return Insets(
            top = if (row == 0) fillMargin else down, bottom = if (row == fit.rows - 1) fillMargin else down,
            left = if (column == 0) fillMargin else across, right = if (column == fit.columns - 1) fillMargin else across,
        )
    }

    /** The cells on [sheet] in reading order, placed by [position]. */
    fun cells(sheet: Size): List<Rect> {
        val fit = fits(sheet)
        if (fit.perSheet == 0) return emptyList()
        val used = Size(pitch.width * (fit.columns - 1).toDouble() + cell.width, pitch.height * (fit.rows - 1).toDouble() + cell.height)
        val left = (sheet.width - used.width) * (position.column / 2.0)
        val top = (sheet.height - used.height) * (position.row / 2.0)
        return List(fit.perSheet) { index ->
            val column = index % fit.columns
            val row = index / fit.columns
            Rect(left + pitch.width * column.toDouble(), top + pitch.height * row.toDouble(), cell.width, cell.height)
        }
    }

    /**
     * The same cells for the back of the sheet, in the order of the fronts they lie behind: the sheet is turned on its
     * long edge, or on its short one, so the columns or the rows mirror. [offset] moves every back, for a printer whose
     * two sides do not line up.
     */
    fun backCells(sheet: Size, turnOnLongEdge: Boolean = true, offset: Point = Point.ORIGIN): List<Rect> {
        val mirrorColumns = turnOnLongEdge != sheet.landscape
        return cells(sheet).map { front ->
            val x = if (mirrorColumns) sheet.width - front.right else front.x
            val y = if (mirrorColumns) front.y else sheet.height - front.bottom
            Rect(x + offset.x, y + offset.y, front.width, front.height)
        }
    }

    /** How many sheets [designs] designs need, with [copies] of each. */
    fun sheets(designs: Int, sheet: Size): Int {
        val perSheet = fits(sheet).perSheet
        if (perSheet == 0 || designs <= 0) return 0
        return (designs * copies + perSheet - 1) / perSheet
    }

    companion object {
        private val EPSILON = Length(1e-6)

        val CARD_SHEET = GridLayout()
        val TAROT = GridLayout("Tarot sheet", Size(70.mm, 120.mm), Size(73.mm, 123.mm))
        val LABELS = GridLayout(
            "Labels", Size(63.5.mm, 38.1.mm), Size(66.mm, 38.1.mm), fillGaps = false, printBacks = false, cutLines = CutLines.NONE, noun = "Label",
        )
        val STICKERS = GridLayout(
            "Stickers", Size(50.mm, 50.mm), Size(54.mm, 54.mm), fillMargin = 2.mm, printBacks = false, cutLines = CutLines.ELLIPSE, noun = "Sticker",
        )
        val BUSINESS_CARDS = GridLayout(
            "Business cards", Size(85.mm, 55.mm), Size(85.mm, 55.mm), fillGaps = false, cutLines = CutLines.CROP_MARKS, cropMarks = true,
        )
        val PHOTO_SHEET = GridLayout(
            "Photo sheet", Size(90.mm, 90.mm), Size(93.mm, 93.mm), printBacks = false, cutLines = CutLines.SQUARE, noun = "Photo",
        )
        val BOOKLET = GridLayout(
            "Booklet", Size(148.mm, 210.mm), Size(148.5.mm, 210.mm), fillGaps = false, cutLines = CutLines.FOLD, noun = "Page",
        )

        val NAME_BADGES = GridLayout(
            "Name badges", Size(90.mm, 54.mm), Size(94.mm, 55.mm), fillGaps = false, printBacks = false, cutLines = CutLines.SQUARE, noun = "Badge",
        )

        /** The presets offered under Grid, Preset. */
        val presets = listOf(CARD_SHEET, LABELS, STICKERS, BUSINESS_CARDS, NAME_BADGES, BOOKLET, TAROT, PHOTO_SHEET)
    }
}

/** How many cells of a grid fit on a sheet. */
data class GridFit(val columns: Int, val rows: Int) {
    val perSheet: Int get() = columns * rows
}

/** One design placed in a grid: a card, a label, a sticker. Each of its [images] is on a layer. */
@Serializable
data class GridItem(
    val id: String,
    val name: String,
    val images: List<LayerImage> = emptyList(),
    /** The card file or plugin document it was made from, to reload it. */
    val source: String? = null,
    /** Its own size where it differs from the grid's cell. */
    val size: Size? = null,
    /** The picture on its back, where that is not the grid's. */
    val back: String? = null,
)

/** A picture of a design for one layer. */
@Serializable
data class LayerImage(
    val layer: String, val source: String, val pixelWidth: Int = 0, val pixelHeight: Int = 0,
    /** Its own size where it does not fill its design. It lies in the middle of it. */
    val size: Size? = null,
    /** How it prints where that is not as its layer says. */
    val settings: LayerSettings? = null,
)

/** A picture on a sheet: the [box] it is drawn in, how far its outermost pixels are repeated past that, and what is done to it. */
class PlacedImage(val image: LayerImage, val box: Rect, val spread: Insets, val tone: Tone = Tone.NONE)

/** A design in a cell of a sheet: the [box] it is cut out along, and its pictures, the ones on one layer back first. */
class PlacedItem(val item: GridItem, val box: Rect, val images: List<PlacedImage>) {
    fun on(layer: String): List<PlacedImage> = images.filter { it.image.layer == layer }
}
