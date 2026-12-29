package com.isycat.dittoprint.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A colour as 0xRRGGBB with an opacity from 0 to 1. */
@Serializable
data class Ink(val rgb: Int, val opacity: Double = 1.0) {
    val hex: String get() = "#" + rgb.toString(16).uppercase().padStart(6, '0')

    companion object {
        val BLACK = Ink(0x222222)
        val WHITE = Ink(0xFFFFFF)

        /** The colour [text] names as hex, with or without #, in 3 or 6 digits; null where it is not one. */
        fun parse(text: String): Ink? {
            val digits = text.trim().removePrefix("#")
            val six = when (digits.length) {
                3 -> digits.map { "$it$it" }.joinToString("")
                6 -> digits
                else -> return null
            }
            return six.toIntOrNull(16)?.let { Ink(it) }
        }
    }
}

@Serializable
data class Stroke(val ink: Ink, val width: Length)

enum class TextAlign { LEFT, CENTRE, RIGHT, JUSTIFY }

enum class VerticalAlign { TOP, MIDDLE, BOTTOM }

/** How a run of text is set. Sizes are in points, as type is. */
@Serializable
data class TextStyle(
    val family: String = "Bitter",
    val weight: Int = 400,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val sizePt: Double = 11.0,
    val ink: Ink = Ink.BLACK,
    /** Extra space between letters, as a share of the size. */
    val tracking: Double = 0.0,
    val align: TextAlign = TextAlign.LEFT,
    /** Line height as a share of the size. */
    val leading: Double = 1.4,
    val spaceAbove: Length = Length.ZERO,
    val spaceBelow: Length = Length.ZERO,
    val hyphenate: Boolean = false,
)

enum class PictureFit(val label: String) { FILL("Fill"), FIT("Fit"), WIDTH("Width") }

enum class ShapeKind(val label: String) {
    RECTANGLE("Rectangle"), ROUNDED_RECTANGLE("Rounded rectangle"), ELLIPSE("Ellipse"), POLYGON("Polygon"),
}

/** Something on a page. Its [frame] is in page millimetres before its [rotation], which turns it about its centre. */
@Serializable
sealed interface PrintObject {
    val id: String
    val name: String
    val layer: String
    val frame: Rect
    val rotation: Double
    val visible: Boolean

    fun placed(frame: Rect, rotation: Double = this.rotation): PrintObject
    fun named(name: String): PrintObject
    fun onLayer(layer: String): PrintObject
    fun shown(visible: Boolean): PrintObject
}

@Serializable
@SerialName("text")
data class TextFrame(
    override val id: String,
    override val name: String,
    override val layer: String,
    override val frame: Rect,
    override val rotation: Double = 0.0,
    override val visible: Boolean = true,
    val text: String = "",
    val style: TextStyle = TextStyle(),
    val columns: Int = 1,
    val inset: Length = Length.ZERO,
    val vertical: VerticalAlign = VerticalAlign.TOP,
    /** The frame its text goes on in, by id. */
    val continuesIn: String? = null,
) : PrintObject {
    override fun placed(frame: Rect, rotation: Double) = copy(frame = frame, rotation = rotation)
    override fun named(name: String) = copy(name = name)
    override fun onLayer(layer: String) = copy(layer = layer)
    override fun shown(visible: Boolean) = copy(visible = visible)
}

@Serializable
@SerialName("picture")
data class Picture(
    override val id: String,
    override val name: String,
    override val layer: String,
    override val frame: Rect,
    override val rotation: Double = 0.0,
    override val visible: Boolean = true,
    /** Where the picture's file is, relative to the document where it can be. */
    val source: String = "",
    /** Its size in pixels, for the resolution it prints at. Zero while unknown. */
    val pixelWidth: Int = 0,
    val pixelHeight: Int = 0,
    val fit: PictureFit = PictureFit.FILL,
) : PrintObject {
    /** The resolution it prints at in its frame, in dots per inch; null while its pixel size is unknown. */
    val dpi: Double? get() = if (pixelWidth > 0 && frame.width.mm > 0) pixelWidth / frame.width.inches else null

    override fun placed(frame: Rect, rotation: Double) = copy(frame = frame, rotation = rotation)
    override fun named(name: String) = copy(name = name)
    override fun onLayer(layer: String) = copy(layer = layer)
    override fun shown(visible: Boolean) = copy(visible = visible)
}

@Serializable
@SerialName("shape")
data class Shape(
    override val id: String,
    override val name: String,
    override val layer: String,
    override val frame: Rect,
    override val rotation: Double = 0.0,
    override val visible: Boolean = true,
    val kind: ShapeKind = ShapeKind.RECTANGLE,
    val fill: Ink? = Ink(0xBCB1F1),
    val stroke: Stroke? = null,
    val cornerRadius: Length = Length.ZERO,
    /** The corners of a polygon. */
    val sides: Int = 3,
) : PrintObject {
    override fun placed(frame: Rect, rotation: Double) = copy(frame = frame, rotation = rotation)
    override fun named(name: String) = copy(name = name)
    override fun onLayer(layer: String) = copy(layer = layer)
    override fun shown(visible: Boolean) = copy(visible = visible)
}

/**
 * A line of straight segments through [points], given as shares of its [frame] from 0 to 1, so the line follows its
 * frame as that moves and scales. On a line layer its role, colour and style are the layer's.
 */
@Serializable
@SerialName("path")
data class PathLine(
    override val id: String,
    override val name: String,
    override val layer: String,
    override val frame: Rect,
    override val rotation: Double = 0.0,
    override val visible: Boolean = true,
    val points: List<UnitPoint> = listOf(UnitPoint(0.0, 0.0), UnitPoint(1.0, 1.0)),
    val closed: Boolean = false,
    val stroke: Stroke = Stroke(Ink.BLACK, Length(0.25)),
    /** What a closed line is filled with. A filled one has no stroke of its own. */
    val fill: Ink? = null,
) : PrintObject {
    override fun placed(frame: Rect, rotation: Double) = copy(frame = frame, rotation = rotation)
    override fun named(name: String) = copy(name = name)
    override fun onLayer(layer: String) = copy(layer = layer)
    override fun shown(visible: Boolean) = copy(visible = visible)

    /** Its points on the page. */
    fun pagePoints(): List<Point> = points.map { Point(frame.x + frame.width * it.x, frame.y + frame.height * it.y) }

    val length: Length
        get() {
            val all = pagePoints().let { if (closed && it.size > 2) it + it.first() else it }
            return Length(all.zipWithNext().sumOf { (a, b) -> kotlin.math.hypot(b.x.mm - a.x.mm, b.y.mm - a.y.mm) })
        }
}

/** A place in a frame as shares of its width and height. */
@Serializable
data class UnitPoint(val x: Double, val y: Double)

/**
 * A QR code of [text], drawn as large as fits its [frame] with its quiet zone, in the middle of it. In a merge
 * document «column» in the text is replaced by the row's value.
 */
@Serializable
@SerialName("code")
data class Code(
    override val id: String,
    override val name: String,
    override val layer: String,
    override val frame: Rect,
    override val rotation: Double = 0.0,
    override val visible: Boolean = true,
    val text: String = "",
    val ink: Ink = Ink.BLACK,
) : PrintObject {
    override fun placed(frame: Rect, rotation: Double) = copy(frame = frame, rotation = rotation)
    override fun named(name: String) = copy(name = name)
    override fun onLayer(layer: String) = copy(layer = layer)
    override fun shown(visible: Boolean) = copy(visible = visible)

    /** The square the code and its quiet zone fill, and the side of one module; null where the text makes no code. */
    fun modules(): CodeModules? {
        val code = QrCode.of(text) ?: return null
        val side = minOf(frame.width.mm, frame.height.mm)
        val module = side / (code.size + QrCode.QUIET * 2)
        return CodeModules(code, Length(frame.x.mm + (frame.width.mm - side) / 2 + module * QrCode.QUIET), Length(frame.y.mm + (frame.height.mm - side) / 2 + module * QrCode.QUIET), Length(module))
    }
}

/** A QR code placed on a page: its first module's corner at ([x], [y]), each module [module] wide. */
class CodeModules(val code: QrCode, val x: Length, val y: Length, val module: Length) {
    /** The dark modules as boxes on the page, one for each run along a row. */
    fun boxes(): List<Rect> = code.runs().map { (row, from, length) -> Rect(x + module * from.toDouble(), y + module * row.toDouble(), module * length.toDouble(), module) }
}
