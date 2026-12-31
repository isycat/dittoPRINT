package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.numberStep
import com.isycat.compose.ditto.SecondViewPlace
import androidx.compose.runtime.mutableIntStateOf
import toolkit.files.FilePath
import toolkit.ui.wheelNotches
import kotlinx.coroutines.launch
import com.isycat.dittoprint.export.PngWriter
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoColors
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.GridLook
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ParallelSight
import com.isycat.compose.ditto.Sight
import com.isycat.compose.ditto.Slider
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Turn
import com.isycat.compose.ditto.Vec3
import com.isycat.compose.ditto.gridLine
import com.isycat.compose.ditto.gridX
import com.isycat.compose.ditto.gridY
import com.isycat.dittoprint.model.Face
import com.isycat.dittoprint.model.FoldPaint
import com.isycat.dittoprint.model.FoldPattern
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Xyz
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** How the folded pattern of a document is looked at: how far it is folded, from where, and what shows. */
class FoldedLook {
    /** How far it is folded, from 0, flat, to 1. */
    var fold by mutableStateOf(0.72)
    var playing by mutableStateOf(false)

    /** Where the small view stands, how large it is, and whether it shows. */
    val place = SecondViewPlace("folded")

    /** How wide the small view is now, in pixels. */
    var wide by mutableIntStateOf(0)

    /** Whether the folded view is the main one, with the flat sheet as the small one. */
    var main: Boolean by place::swapped

    /** Whether the small view shows. */
    var second: Boolean by place::shown
    var turn by mutableStateOf(looking(28.0, 20.0))
    var zoom by mutableStateOf(1.0)
    var inside by mutableStateOf(false)
    var artwork by mutableStateOf(true)
    var foldLines by mutableStateOf(false)
    var ground by mutableStateOf(true)

    /** Whether the sizes of the panel the others fold round show beside it. */
    var sizes by mutableStateOf(true)

    /** Turns the view by [by] pixels of a drag: round what is up, and over it. */
    fun orbit(by: Offset) {
        val facing = turn.facing
        val yaw = atan2(-facing.x, -facing.z) * 180 / PI
        val pitch = asin((-facing.y).coerceIn(-1.0, 1.0)) * 180 / PI
        turn = looking(yaw - by.x * 0.4, (pitch + by.y * 0.4).coerceIn(-85.0, 85.0))
    }

    /** Shows it [factor] times as large. */
    fun nearer(factor: Double) {
        zoom = (zoom * factor).coerceIn(0.2, 8.0)
    }

    fun home() {
        turn = looking(28.0, 20.0)
        zoom = 1.0
    }

    companion object {
        /** Looking at the front from [yaw] degrees to its right and [pitch] degrees above. */
        fun looking(yaw: Double, pitch: Double): Turn {
            val a = yaw * PI / 180
            val b = pitch * PI / 180
            return Turn.looking(Vec3(-sin(a) * cos(b), -sin(b), -cos(a) * cos(b)), Vec3.Y, Vec3.Z)
        }
    }
}

private fun Xyz.vec() = Vec3(x, y, z)

/** How far, in pixels, a further part of a cut face reaches under the nearer one. */
private const val UNDER = 1.5

/** The size of the folded pattern of [document], for a view that does not jump while it folds: its middle and its radius. */
private fun reach(pattern: FoldPattern, lying: Boolean): Pair<Vec3, Double> {
    val all = (pattern.folded(1.0, lying) + pattern.folded(0.5, lying)).flatMap { it.corners }
    val middle = Vec3((all.minOf { it.x } + all.maxOf { it.x }) / 2, (all.minOf { it.y } + all.maxOf { it.y }) / 2, (all.minOf { it.z } + all.maxOf { it.z }) / 2)
    return middle to all.maxOf { (it.vec() - middle).length }.coerceAtLeast(1.0)
}

/** Draws the pattern of [document] folded as [look] says, in the middle of the scope; as large as fits within [air] of its edges where that is given. The ground grid shows in the colours of [grid]; null for none. */
fun DrawScope.drawFolded(document: PrintDocument, look: FoldedLook, art: PageArt, small: Boolean = false, air: Dp? = null, grid: DittoColors? = null) {
    val pattern = document.pattern() ?: return
    val kirigami = document.kirigami ?: return
    val page = document.pages.first()
    drawFolded(pattern, kirigami.preset.lies, Color(0xFF000000.toInt() or kirigami.board.rgb), look, grid = grid, fill = if (small) SMALL_FILL else 0.42, sizes = if (small) null else art.measurer, wall = kirigami.thickness, air = air) {
        drawObjects(document, page, Offset.Zero, DRAWN_AT, art, shown = { it.visible && !it.role.line })
    }
}

/** The least room round the folded object in a view that folds. */
private val EDGE = 12.dp

/** Where the middle goes and how much larger everything is drawn, for what fills [box] to be as large as fits in [size] with [air] round it. */
private fun fitted(box: PxRect, size: PxSize, air: Float): Pair<Offset, Float> {
    val larger = minOf((size.width - air * 2) / box.width.coerceAtLeast(1f), (size.height - air * 2) / box.height.coerceAtLeast(1f))
    val centre = Offset(size.width / 2, size.height / 2)
    return centre - (box.center - centre) * larger to larger
}

/**
 * The same for a view that folds, which keeps one size and place for every fold, except where [box] would not be whole
 * in it: there it is made as much smaller and moved as far as it takes. Brought nearer by [zoom], it may reach outside.
 */
internal fun kept(box: PxRect, size: PxSize, air: Float, zoom: Float): Pair<Offset, Float> {
    val centre = Offset(size.width / 2, size.height / 2)
    val nearer = zoom.coerceAtLeast(1f)
    val room = PxSize((size.width - air * 2).coerceAtLeast(1f), (size.height - air * 2).coerceAtLeast(1f))
    val larger = minOf(1f, room.width * nearer / box.width.coerceAtLeast(1f), room.height * nearer / box.height.coerceAtLeast(1f))
    // How far the object, as it is without being brought nearer, is moved to be whole in the view.
    fun move(low: Float, high: Float, room: Float) = when {
        low < -room / 2 -> -room / 2 - low
        high > room / 2 -> room / 2 - high
        else -> 0f
    }
    val by = larger / nearer
    val moved = Offset(move((box.left - centre.x) * by, (box.right - centre.x) * by, room.width), move((box.top - centre.y) * by, (box.bottom - centre.y) * by, room.height))
    return centre + moved * nearer to larger
}

/** The least distance between two lines of the ground grid, seen from above. */
private val GRID_APART = 28.dp

/** How much of half a small view the object takes, folded any way. */
internal const val SMALL_FILL = 0.55

/** The pixels a millimetre of artwork is drawn at before it is laid on a folded face. */
private const val DRAWN_AT = 6f

/**
 * Draws [pattern] folded as [look] says, in the middle of the scope, its faces in [board]. [artwork] draws what is
 * printed on the flat sheet, [DRAWN_AT] pixels to the millimetre from the page's corner; null for bare board. The ground
 * grid shows in the colours of [grid]; null for none.
 */
fun DrawScope.drawFolded(pattern: FoldPattern, lying: Boolean, board: Color, look: FoldedLook, grid: DittoColors? = null, fill: Double = 0.42, sizes: TextMeasurer? = null, wall: Length = Length.ZERO, air: Dp? = null, artwork: (DrawScope.() -> Unit)?) {
    val (middle, radius) = reach(pattern, lying)
    val scale = minOf(size.width, size.height) * fill / radius * look.zoom
    val eye = -look.turn.facing
    val faces = pattern.folded(look.fold, lying)
    val steady = ParallelSight(look.turn, center, scale, middle)
    val at = faces.flatMap { it.corners }.mapNotNull { steady.at(it.vec()) }
    val box = PxRect(at.minOf { it.x }, at.minOf { it.y }, at.maxOf { it.x }, at.maxOf { it.y })
    val (seenAt, larger) = if (air != null) fitted(box, size, air.toPx()) else kept(box, size, EDGE.toPx(), look.zoom.toFloat())
    val sight: Sight = ParallelSight(look.turn, seenAt, scale * larger, middle)
    val lowest = minOf(pattern.folded(1.0, lying).minOf { face -> face.corners.minOf { it.y } }, faces.minOf { face -> face.corners.minOf { it.y } })
    if (grid != null && look.ground) {
        // The spacing goes by the scale before the object is kept in the view, which changes as the view turns.
        val step = numberStep(scale.toFloat(), GRID_APART.toPx())
        drawGround(sight, Vec3(middle.x, lowest, middle.z), GroundGrid.reach(radius, look.zoom, PrintPrefs.dynamicGrid), step, grid)
    }

    val light = Vec3(0.35, 0.8, 0.5).unit
    val drawnAt = DRAWN_AT
    val parts = FoldPaint.ordered(faces, Xyz(eye.x, eye.y, eye.z), overlap = UNDER / (scale * larger))
    for (one in parts) {
        val normal = one.face.normal.vec()
        val printed = (normal dot eye) > 0
        // Looking at the inside, what faces the eye with its printed side is left out, so the eye sees into it.
        if (look.inside && printed) continue
        val corners = one.corners.map { sight.at(it.vec())!! }
        val path = Path().apply {
            corners.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
            close()
        }
        val facing = if (printed) normal else -normal
        val lit = 0.6 + 0.4 * (facing dot light).coerceAtLeast(0.0)
        val shade = Color.Black.copy(alpha = (1 - lit).toFloat().coerceIn(0f, 1f) * if (printed) 1f else 1.25f)
        val inner = Color.Black.copy(alpha = if (printed) 0f else 0.12f)
        if (printed && look.artwork && artwork != null) clipPath(path) {
            // Drawn whole and then cut to the part, so the parts of a cut face meet without a line between them.
            drawContext.canvas.saveLayer(path.getBounds().inflate(1f), Paint())
            drawRect(board)
            val o = sight.at(one.face.at(Point(Length.ZERO, Length.ZERO)).vec())!!
            val x = sight.at(one.face.at(Point(Length(100.0), Length.ZERO)).vec())!!
            val y = sight.at(one.face.at(Point(Length.ZERO, Length(100.0))).vec())!!
            val by = 100f * drawnAt
            val matrix = Matrix()
            matrix.values[Matrix.ScaleX] = (x.x - o.x) / by
            matrix.values[Matrix.SkewY] = (x.y - o.y) / by
            matrix.values[Matrix.SkewX] = (y.x - o.x) / by
            matrix.values[Matrix.ScaleY] = (y.y - o.y) / by
            matrix.values[Matrix.TranslateX] = o.x
            matrix.values[Matrix.TranslateY] = o.y
            withTransform({ transform(matrix) }) { artwork() }
            drawRect(shade)
            drawContext.canvas.restore()
        } else drawPath(path, inner.compositeOver(shade.compositeOver(board)))
        val edges = Path().apply {
            for (index in corners.indices) {
                if (one.cut[index]) continue
                val from = corners[index]
                val to = corners[(index + 1) % corners.size]
                if (index == 0 || one.cut[index - 1]) moveTo(from.x, from.y)
                lineTo(to.x, to.y)
            }
            if (true !in one.cut) close()
        }
        drawPath(edges, Color.Black.copy(alpha = 0.35f), style = Stroke(1.dp.toPx(), join = StrokeJoin.Round))
        if (look.foldLines) one.face.panel.hinge?.let { hinge ->
            val from = sight.at(one.face.at(hinge.first).vec())!!
            val to = sight.at(one.face.at(hinge.second).vec())!!
            drawLine(Ink(LayerRole.VALLEY_FOLD.rgb).color(), from, to, 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        }
    }
    if (sizes != null && look.sizes) drawSizes(faces, sight, wall, sizes)
}

/** The width and height of the panel the others fold round, less the board's [wall], beside it as it stands. */
private fun DrawScope.drawSizes(faces: List<Face>, sight: Sight, wall: Length, measurer: TextMeasurer) {
    val root = faces.firstOrNull { it.panel.parent == null } ?: return
    val box = root.panel.bounds
    val off = Length(minOf(box.width.mm, box.height.mm) * 0.12)
    val ink = Color(0xFFC9C4EE)
    val unit = 1.dp.toPx()
    fun at(x: Length, y: Length) = sight.at(root.at(Point(x, y)).vec())
    fun size(from: Offset?, to: Offset?, length: Length) {
        if (from == null || to == null) return
        val along = (to - from).let { if (it.getDistance() < 1f) return else it / it.getDistance() }
        val across = Offset(-along.y, along.x) * (4 * unit)
        drawLine(ink, from, to, 1.5f * unit)
        for (end in listOf(from, to)) drawLine(ink, end - across, end + across, 1.5f * unit)
        val laid = measurer.measure("${mm(length)} mm", TextStyle(color = Color(0xFFECEBF5), fontSize = 12.sp))
        val pad = Offset(8 * unit, 4 * unit)
        val corner = (from + to) / 2f - Offset(laid.size.width / 2f, laid.size.height / 2f) - pad
        val room = PxSize(laid.size.width + pad.x * 2, laid.size.height + pad.y * 2)
        drawRoundRect(Color(0xFF1D1C28), corner, room, CornerRadius(8 * unit))
        drawRoundRect(Color(0xFF3A384B), corner, room, CornerRadius(8 * unit), style = Stroke(unit))
        drawText(laid, topLeft = corner + pad)
    }
    size(at(box.right + off, box.y), at(box.right + off, box.bottom), box.height - wall)
    size(at(box.x, box.bottom + off), at(box.right, box.bottom + off), box.width - wall)
}

/**
 * The ground under the object: a grid that fades out round it, with one axis line across and one towards the eye, in the
 * grid colours of [colors]. Preferences say how strongly it shows; at 0% nothing is drawn.
 */
private fun DrawScope.drawGround(sight: Sight, under: Vec3, reach: Double, step: Double, colors: DittoColors) {
    val opacity = PrintPrefs.gridOpacity
    if (opacity <= 0f) return
    val thin = colors.gridLine.copy(alpha = GridLook.thin(opacity))
    val strong = colors.gridLine.copy(alpha = GridLook.strong(opacity))
    val across = colors.gridX.copy(alpha = GridLook.axis(opacity))
    val towards = colors.gridY.copy(alpha = GridLook.axis(opacity))
    for (piece in GroundGrid.pieces(under, reach, step, PrintPrefs.dynamicGrid)) {
        val color = when (piece.line) {
            GridLine.THIN -> thin
            GridLine.STRONG -> strong
            GridLine.ACROSS -> across
            GridLine.TOWARDS -> towards
        }
        val width = if (piece.line == GridLine.ACROSS || piece.line == GridLine.TOWARDS) 1.5.dp else 1.dp
        val from = sight.at(piece.from) ?: continue
        val to = sight.at(piece.to) ?: continue
        // Brought nearer, most of the grid is outside the view.
        if (maxOf(from.x, to.x) < 0 || maxOf(from.y, to.y) < 0 || minOf(from.x, to.x) > size.width || minOf(from.y, to.y) > size.height) continue
        drawLine(color.copy(alpha = color.alpha * piece.strength), from, to, width.toPx())
    }
}

/** The folded pattern of [doc]'s document. A drag turns it and the wheel brings it nearer. */
@Composable
fun FoldedCanvas(doc: PrintDoc, modifier: Modifier = Modifier, small: Boolean = false) {
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    val grid = if (small) null else Ditto.colors
    FoldedCanvas(doc.folded, modifier) { drawFolded(doc.document, doc.folded, art, small, grid = grid) }
}

/** A folded pattern that [draw] draws as [look] says. A drag turns it; the wheel, or two fingers going apart, brings it nearer. */
@Composable
fun FoldedCanvas(look: FoldedLook, modifier: Modifier = Modifier, draw: DrawScope.() -> Unit) {
    LaunchedEffect(look.playing) {
        if (!look.playing) return@LaunchedEffect
        if (look.fold >= 1.0) look.fold = 0.0
        var last = withFrameNanos { it }
        while (look.fold < 1.0) {
            val now = withFrameNanos { it }
            look.fold = (look.fold + (now - last) / 1e9 / PLAY_SECONDS).coerceAtMost(1.0)
            last = now
        }
        look.playing = false
    }
    Canvas(
        modifier.fillMaxSize().takesKeyboard().pointerInput(look) {
            awaitPointerEventScope {
                var last: Offset? = null
                var finger: PointerId? = null
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: continue
                    if (change.type == PointerType.Touch) {
                        val down = event.changes.filter { it.pressed }
                        val one = down.singleOrNull()
                        if (down.size > 1) look.nearer(event.calculateZoom().toDouble())
                        // The finger left of two turns it from where it is then.
                        else if (one != null && one.id == finger) look.orbit(one.position - one.previousPosition)
                        finger = one?.id
                        down.forEach { it.consume() }
                        continue
                    }
                    when (event.type) {
                        PointerEventType.Press -> last = if (event.buttons.isPrimaryPressed) change.position else null
                        PointerEventType.Move -> last?.let {
                            look.orbit(change.position - it)
                            last = change.position
                            change.consume()
                        }
                        PointerEventType.Release -> last = null
                        PointerEventType.Scroll -> {
                            look.nearer(1.1.pow(-event.wheelNotches().y.toDouble()))
                            change.consume()
                        }
                    }
                }
            }
        },
    ) { draw() }
}

private const val PLAY_SECONDS = 4.0

/** Play, and how far the pattern is folded. */
@Composable
fun FoldBar(look: FoldedLook, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        IconButton(if (look.playing) DittoIcons.Pause else DittoIcons.PlayArrow, if (look.playing) "Pause" else "Play the folding", { look.playing = !look.playing }, size = IconSize.Small, tint = PLAYS)
        Text("Fold", style = Ditto.type.body, color = Ditto.colors.onSurfaceVariant)
        Slider(
            look.fold, { look.fold = it }, Limits(0.0, 1.0), "Fold", "${(look.fold * 100).roundToInt()}%", Modifier.weight(1f),
            onLive = {
                look.playing = false
                look.fold = it
            },
            step = 0.01, small = true,
        )
    }
}

/** The flat pattern of [doc], whole and as large as fits, on white. */
@Composable
fun FlatCanvas(doc: PrintDoc, modifier: Modifier = Modifier) {
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    Canvas(modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))) {
        val page = doc.document.pages.first()
        val box = doc.document.pattern()?.bounds ?: page.bounds
        val air = 10.dp.toPx()
        val scale = minOf((size.width - air * 2) / box.width.mm.toFloat(), (size.height - air * 2) / box.height.mm.toFloat())
        drawRect(page.paper.color())
        drawObjects(doc.document, page, Offset(size.width / 2 - box.centre.x.mm.toFloat() * scale, size.height / 2 - box.centre.y.mm.toFloat() * scale), scale, art)
    }
}

/** Whether [point] is inside the outline through [corners]. */
fun within(point: Point, corners: List<Point>): Boolean {
    var inside = false
    for (index in corners.indices) {
        val a = corners[index]
        val b = corners[(index + 1) % corners.size]
        if ((a.y > point.y) != (b.y > point.y) && point.x.mm < (b.x.mm - a.x.mm) * (point.y.mm - a.y.mm) / (b.y.mm - a.y.mm) + a.x.mm) inside = !inside
    }
    return inside
}

/** The fold of the pattern that passes within [reach] of [point], by the name of its step; null where none does. */
fun FoldPattern.foldAt(point: Point, reach: Length): String? = panels.mapNotNull { panel -> panel.hinge?.let { panel.step to away(point, it.first, it.second) } }
    .filter { it.second <= reach.mm }.minByOrNull { it.second }?.first

private fun away(point: Point, a: Point, b: Point): Double {
    val dx = (b.x - a.x).mm
    val dy = (b.y - a.y).mm
    val long = dx * dx + dy * dy
    val along = if (long == 0.0) 0.0 else (((point.x - a.x).mm * dx + (point.y - a.y).mm * dy) / long).coerceIn(0.0, 1.0)
    return kotlin.math.hypot((point.x - a.x).mm - dx * along, (point.y - a.y).mm - dy * along)
}

/** What the flat sheet shows of a pattern besides its lines: the glue areas hatched, the [chosen] panel outlined, and the lines of the chosen [fold]. */
fun DrawScope.drawPatternMarks(pattern: FoldPattern, chosen: String?, fold: String?, view: PageView, accent: Color, line: Color) {
    fun path(corners: List<Point>) = Path().apply {
        corners.forEachIndexed { index, corner -> view.toView(corner).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
        close()
    }
    val grey = Ink(LayerRole.GLUE.rgb).color()
    for (area in pattern.glue()) {
        val outline = path(area)
        val box = outline.getBounds()
        clipPath(outline) {
            val gap = 6.dp.toPx()
            var x = box.left - box.height
            while (x < box.right) {
                drawLine(grey, Offset(x, box.bottom), Offset(x + box.height, box.top), 1.dp.toPx())
                x += gap
            }
        }
    }
    chosen?.let { pattern.panel(it) }?.let { drawPath(path(it.corners), accent, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round)) }
    if (fold != null) for (panel in pattern.panels) {
        val hinge = panel.hinge?.takeIf { panel.step == fold } ?: continue
        val ends = listOf(view.toView(hinge.first), view.toView(hinge.second))
        val unit = 1.dp.toPx()
        drawLine(line, ends[0], ends[1], 3 * unit)
        for (end in ends) {
            drawRoundRect(Color.White, end - Offset(4 * unit, 4 * unit), PxSize(8 * unit, 8 * unit), CornerRadius(2 * unit))
            drawRoundRect(line, end - Offset(4 * unit, 4 * unit), PxSize(8 * unit, 8 * unit), CornerRadius(2 * unit), style = Stroke(1.5f * unit))
        }
    }
}

/** Asks for a file and saves the folded pattern there as it is seen, on a clear ground. */
fun PrintDoc.saveFoldedPicture(measurer: TextMeasurer) {
    context.scope.launch {
        val suggested = if (untitled) FilePath.of("$exportName-folded.png") else file.sibling("$exportName-folded.png")
        val to = (if (PrintHost.downloads != null) suggested else PrintHost.saveFile("Save a picture", suggested, "*.png", "PNG pictures")) ?: return@launch
        PrintFonts.ensure(document)
        val bitmap = ImageBitmap(PICTURE_SIDE, PICTURE_SIDE)
        CanvasDrawScope().draw(Density(PICTURE_SIDE / 800f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(bitmap), PxSize(PICTURE_SIDE.toFloat(), PICTURE_SIDE.toFloat())) {
            drawFolded(document, folded, PageArt(measurer, null, pictures), small = true)
        }
        val png = PngWriter(PICTURE_SIDE, PICTURE_SIDE, alpha = true, pixelsPerMetre = 11811)
        png.rows(bitmap.plainPixels().rgba, PICTURE_SIDE)
        val files = ExportFiles(this@saveFoldedPicture)
        files.write(to, png.end())
        files.end()
        notice = ExportNotice("Saved ${to.name}", file = files.shown(to))
    }
}

/** The width and height of a saved picture of the folded pattern, in pixels. */
private const val PICTURE_SIDE = 2000
