package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.Length
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Code
import com.isycat.dittoprint.model.LineStyle
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.PathLine
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.ShapeKind
import com.isycat.dittoprint.model.TextAlign
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.VerticalAlign
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun Ink.color(): Color = Color(0xFF000000.toInt() or rgb).copy(alpha = opacity.toFloat().coerceIn(0f, 1f))

fun Color.ink(): Ink = Ink(
    ((red * 255).toInt() shl 16) or ((green * 255).toInt() shl 8) or (blue * 255).toInt(),
    alpha.toDouble(),
)

/**
 * What drawing a page needs besides the page: how text is measured, and the [fallback] face for text whose own family is
 * not there.
 */
class PageArt(val measurer: TextMeasurer, val fallback: FontFamily?, val pictures: Pictures? = null) {
    fun family(style: com.isycat.dittoprint.model.TextStyle): FontFamily? {
        // Asking reads the style where it is not read yet, and the page is drawn again once it is.
        PrintFonts.want(style.family, style.weight, style.italic)
        return PrintFonts.family(style.family) ?: PrintFonts.family(PrintFonts.DEFAULT) ?: fallback
    }
}

/** Millimetres of a point of type. */
const val MM_PER_POINT = 25.4 / 72

/** The style [frame]'s text is set in at [scale] pixels to a millimetre. */
fun textStyle(frame: TextFrame, scale: Float, art: PageArt, density: Density): TextStyle {
    val style = frame.style
    return TextStyle(
        color = style.ink.color(),
        fontSize = with(density) { (style.sizePt * MM_PER_POINT * scale).toFloat().toSp() },
        fontFamily = art.family(style),
        fontWeight = FontWeight(style.weight.coerceIn(1, 1000)),
        fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (style.underline) TextDecoration.Underline else TextDecoration.None,
        letterSpacing = style.tracking.em,
        lineHeight = style.leading.em,
        textAlign = when (style.align) {
            TextAlign.LEFT -> androidx.compose.ui.text.style.TextAlign.Left
            TextAlign.CENTRE -> androidx.compose.ui.text.style.TextAlign.Center
            TextAlign.RIGHT -> androidx.compose.ui.text.style.TextAlign.Right
            TextAlign.JUSTIFY -> androidx.compose.ui.text.style.TextAlign.Justify
        },
    )
}

/**
 * Draws the objects of [page], back to front by layer and then by their order, at [scale] pixels to a millimetre with
 * the page's corner at [origin]. The text frame [typed] is left out: its text shows in a field while it is typed.
 * [shown] says which layers are drawn.
 */
fun DrawScope.drawObjects(document: PrintDocument, page: Page, origin: Offset, scale: Float, art: PageArt, typed: String? = null, shown: (Layer) -> Boolean = { it.visible }) {
    val parent = page.parent?.let { document.page(it) }
    for (layer in document.layers.asReversed()) {
        if (!shown(layer)) continue
        for (source in listOfNotNull(parent, page)) {
            for (thing in Flow.shared(document.shown(source), art, typed).asReversed()) {
                if (thing.layer != layer.id || !thing.visible || thing.id == typed) continue
                drawObject(thing, layer, origin, scale, art)
            }
        }
    }
}

private fun DrawScope.drawObject(thing: PrintObject, layer: Layer, origin: Offset, scale: Float, art: PageArt) {
    val box = PxRect(
        origin.x + (thing.frame.x.mm * scale).toFloat(), origin.y + (thing.frame.y.mm * scale).toFloat(),
        origin.x + (thing.frame.right.mm * scale).toFloat(), origin.y + (thing.frame.bottom.mm * scale).toFloat(),
    )
    rotate(thing.rotation.toFloat(), box.center) {
        when (thing) {
            is Shape -> drawShape(thing, layer, box, scale)
            is PathLine -> drawLine(thing, layer, box, scale)
            is TextFrame -> drawTextFrame(thing, box, scale, art)
            is Picture -> drawPicture(thing, box, art)
            is Code -> drawCode(thing, layer, origin, scale, box)
        }
    }
}

/** How a line of [layer] is stroked: a cutter's line in its role's colour and style, as wide as a hairline shows. */
fun DrawScope.roleStroke(layer: Layer): Stroke {
    val unit = 1.dp.toPx()
    val effect = when (layer.role.style) {
        LineStyle.SOLID -> null
        LineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(6 * unit, 4 * unit))
        LineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(1.5f * unit, 3 * unit))
        LineStyle.DASH_DOT -> PathEffect.dashPathEffect(floatArrayOf(8 * unit, 3 * unit, 1.5f * unit, 3 * unit))
    }
    return Stroke(1.5f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
}

private fun shapePath(thing: Shape, box: PxRect, scale: Float): Path = Path().apply {
    when (thing.kind) {
        ShapeKind.RECTANGLE, ShapeKind.ROUNDED_RECTANGLE -> {
            val radius = (thing.cornerRadius.mm * scale).toFloat().coerceAtMost(minOf(box.width, box.height) / 2)
            addRoundRect(androidx.compose.ui.geometry.RoundRect(box, CornerRadius(radius)))
        }
        ShapeKind.ELLIPSE -> addOval(box)
        ShapeKind.POLYGON -> {
            val sides = thing.sides.coerceIn(3, 64)
            for (corner in 0 until sides) {
                val angle = -PI / 2 + corner * 2 * PI / sides
                val x = box.center.x + (cos(angle) * box.width / 2).toFloat()
                val y = box.center.y + (sin(angle) * box.height / 2).toFloat()
                if (corner == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }
}

private fun DrawScope.drawShape(thing: Shape, layer: Layer, box: PxRect, scale: Float) {
    val path = shapePath(thing, box, scale)
    if (layer.role.line) {
        drawPath(path, Ink(layer.role.rgb).color(), style = roleStroke(layer))
        return
    }
    thing.fill?.let { drawPath(path, it.color()) }
    thing.stroke?.let { drawPath(path, it.ink.color(), style = Stroke((it.width.mm * scale).toFloat().coerceAtLeast(1f), join = StrokeJoin.Round)) }
}

private fun DrawScope.drawLine(thing: PathLine, layer: Layer, box: PxRect, scale: Float) {
    if (thing.points.size < 2) return
    val path = Path().apply {
        thing.points.forEachIndexed { index, point ->
            val x = box.left + (box.width * point.x).toFloat()
            val y = box.top + (box.height * point.y).toFloat()
            if (index == 0) moveTo(x, y) else lineTo(x, y)
        }
        if (thing.closed) close()
    }
    val fill = thing.fill
    if (layer.role.line) drawPath(path, Ink(layer.role.rgb).color(), style = roleStroke(layer))
    else if (fill != null) drawPath(path, fill.color())
    else drawPath(path, thing.stroke.ink.color(), style = Stroke((thing.stroke.width.mm * scale).toFloat().coerceAtLeast(1f), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Some [lines] of a paragraph, laid out: where the paragraph would begin from the frame's corner, in pixels. */
class LaidPart(val layout: TextLayoutResult, val lines: IntRange, val left: Float, val top: Float)

/** The text of a frame laid out at some pixels to a millimetre: its parts, column by column, and how high the highest column is. */
class LaidText(
    val parts: List<LaidPart>, val height: Float,
    /** Where in the text the first line begins that has no room in the frame; null where all of it has. */
    val past: Int?,
    /** Whether that line goes on with a word the line before it broke with a hyphen. */
    val pastInWord: Boolean = false,
)

/** The space between two columns of a text frame. */
private val COLUMN_GAP = Length(5.0)

fun layText(frame: TextFrame, scale: Float, art: PageArt, density: Density): LaidText {
    val inset = (frame.inset.mm * scale).toFloat()
    val columns = frame.columns.coerceAtLeast(1)
    val gap = (COLUMN_GAP.mm * scale).toFloat()
    val across = (frame.frame.width.mm * scale).toFloat() - inset * 2
    val width = ((across - gap * (columns - 1)) / columns).toInt().coerceAtLeast(1)
    val room = (frame.frame.height.mm * scale).toFloat() - inset * 2
    val style = textStyle(frame, scale, art, density)
    val above = (frame.style.spaceAbove.mm * scale).toFloat()
    val below = (frame.style.spaceBelow.mm * scale).toFloat()
    // With no space between paragraphs the text is one piece, whose empty lines the layout sees to.
    val pieces = if (above == 0f && below == 0f) listOf(0 to frame.text) else {
        var at = 0
        frame.text.split('\n').map { piece -> (at to piece).also { at += piece.length + 1 } }
    }
    // From one line's baseline to the next: a paragraph laid on its own does not say how far the next one's is.
    val pitch = if (pieces.size == 1) 0f else art.measurer.measure("x\nx\nx\nx\nx", style).let { (it.getLineBaseline(4) - it.getLineBaseline(0)) / 4 }
    var baseline = 0f
    val parts = ArrayList<LaidPart>()
    var column = 0
    var y = 0f
    var highest = 0f
    var past: Int? = null
    var pastInWord = false
    for ((index, piece) in pieces.withIndex()) {
        val (start, text) = piece
        val broken = if (frame.style.hyphenate) Hyphenated.of(text, style, width, art.measurer) else Hyphenated(text)
        val laid = art.measurer.measure(broken.text, style, constraints = Constraints(minWidth = width, maxWidth = width))
        // Nothing over the first paragraph of a column.
        if (index > 0 && y > 0f) y = baseline + pitch + below + above - laid.firstBaseline
        var first = 0
        for (line in 0 until laid.lineCount) {
            val bottom = y + laid.getLineBottom(line) - laid.getLineTop(first)
            if (bottom <= room + 0.5f) continue
            if (column < columns - 1 && (y > 0f || line > first)) {
                if (line > first) parts += LaidPart(laid, first until line, inset + column * (width + gap), y - laid.getLineTop(first))
                highest = maxOf(highest, y + laid.getLineTop(line) - laid.getLineTop(first))
                column++
                y = 0f
                first = line
            } else if (past == null && column == columns - 1) {
                past = start + broken.typed(laid.getLineStart(line))
                pastInWord = broken.breaksAt(laid.getLineStart(line))
            }
        }
        parts += LaidPart(laid, first until laid.lineCount, inset + column * (width + gap), y - laid.getLineTop(first))
        baseline = y - laid.getLineTop(first) + laid.lastBaseline
        y += laid.getLineBottom(laid.lineCount - 1) - laid.getLineTop(first)
        highest = maxOf(highest, y)
    }
    val down = inset + when (frame.vertical) {
        VerticalAlign.TOP -> 0f
        VerticalAlign.MIDDLE -> (room - highest) / 2
        VerticalAlign.BOTTOM -> room - highest
    }
    return LaidText(parts.map { LaidPart(it.layout, it.lines, it.left, it.top + down) }, highest, past, pastInWord)
}

internal fun DrawScope.drawTextFrame(thing: TextFrame, box: PxRect, scale: Float, art: PageArt) {
    if (thing.text.isEmpty()) return
    val laid = layText(thing, scale, art, this)
    clipRect(box.left, box.top, box.right, box.bottom) {
        for (part in laid.parts) {
            val at = Offset(box.left + part.left, box.top + part.top)
            if (part.lines.first == 0 && part.lines.last == part.layout.lineCount - 1) drawText(part.layout, topLeft = at)
            // The rest of the paragraph is in another column.
            else clipRect(box.left, at.y + part.layout.getLineTop(part.lines.first), box.right, at.y + part.layout.getLineBottom(part.lines.last)) { drawText(part.layout, topLeft = at) }
        }
    }
}

private fun DrawScope.drawPicture(thing: Picture, box: PxRect, art: PageArt) {
    // A picture that a merge fills has no file of its own to read.
    if (com.isycat.dittoprint.model.Merge.fields(thing.source).isEmpty()) art.pictures?.of(thing.source)?.let { return drawWhole(it.bitmap, thing, box) }
    // A picture whose file is not there, or not read yet, shows as its frame, crossed.
    val ground = Color(0xFFD9D7E6)
    val line = Color(0xFF8E8BA8)
    drawRect(ground, box.topLeft, box.size)
    drawLine(line, box.topLeft, box.bottomRight, 1.dp.toPx())
    drawLine(line, box.topRight, box.bottomLeft, 1.dp.toPx())
    drawRect(line, box.topLeft, box.size, style = Stroke(1.dp.toPx()))
}

/** A QR code as its dark modules; one whose text makes no code shows as its frame with the three corner marks of a code. */
private fun DrawScope.drawCode(thing: Code, layer: Layer, origin: Offset, scale: Float, box: PxRect) {
    val ink = if (layer.role == LayerRole.COLOR) thing.ink.color() else Ink(layer.role.rgb).color()
    val modules = thing.modules()
    if (modules != null) {
        for (dark in modules.boxes()) {
            val left = origin.x + (dark.x.mm * scale).toFloat()
            val top = origin.y + (dark.y.mm * scale).toFloat()
            // Each box reaches the next one's edge, so no line of paper shows between two rows.
            drawRect(ink, Offset(left, top), PxSize((dark.width.mm * scale).toFloat() + 0.5f, (dark.height.mm * scale).toFloat() + 0.5f))
        }
        return
    }
    val line = Color(0xFF8E8BA8)
    val side = minOf(box.width, box.height)
    val corner = Offset(box.left + (box.width - side) / 2, box.top + (box.height - side) / 2)
    drawRect(Color(0xFFD9D7E6), corner, PxSize(side, side))
    val mark = side * 0.28f
    for (at in listOf(Offset(0.08f, 0.08f), Offset(0.64f, 0.08f), Offset(0.08f, 0.64f))) {
        drawRect(line, corner + Offset(at.x * side, at.y * side), PxSize(mark, mark), style = Stroke(side * 0.05f))
    }
    drawRect(line, corner, PxSize(side, side), style = Stroke(1.dp.toPx()))
}

/** The paper of [page] with nothing on it. */
fun DrawScope.drawPaper(page: Page, origin: Offset, scale: Float) {
    drawRect(page.paper.color(), origin, PxSize((page.size.width.mm * scale).toFloat(), (page.size.height.mm * scale).toFloat()))
}

/** The register marks inside the corners of a kirigami sheet. */
fun DrawScope.drawSheetMarks(document: PrintDocument, origin: Offset, scale: Float) {
    val reach = (com.isycat.dittoprint.model.SheetMarks.REACH.mm * scale).toFloat()
    // Thinner on a small picture of the sheet, where whole pixels would fill the ring.
    val width = minOf(1.dp.toPx(), 0.4f * scale)
    for (mark in com.isycat.dittoprint.model.SheetMarks.of(document)) {
        val at = origin + Offset((mark.x.mm * scale).toFloat(), (mark.y.mm * scale).toFloat())
        drawCircle(Color.Black, (com.isycat.dittoprint.model.SheetMarks.RING.mm * scale).toFloat(), at, style = Stroke(width))
        drawLine(Color.Black, at - Offset(reach, 0f), at + Offset(reach, 0f), width)
        drawLine(Color.Black, at - Offset(0f, reach), at + Offset(0f, reach), width)
    }
}
