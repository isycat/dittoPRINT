package com.isycat.dittoprint.editor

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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ParallelSight
import com.isycat.compose.ditto.Sight
import com.isycat.compose.ditto.Slider
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Turn
import com.isycat.compose.ditto.Vec3
import com.isycat.dittoprint.model.Face
import com.isycat.dittoprint.model.FoldPattern
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Xyz
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** How the folded pattern of a document is looked at: how far it is folded, from where, and what shows. */
class FoldedLook {
    /** How far it is folded, from 0, flat, to 1. */
    var fold by mutableStateOf(0.72)
    var playing by mutableStateOf(false)

    /** Whether the folded view is the main one, with the flat sheet as the small one. */
    var main by mutableStateOf(false)

    /** Whether the small view shows. */
    var second by mutableStateOf(true)
    var turn by mutableStateOf(looking(28.0, 20.0))
    var zoom by mutableStateOf(1.0)
    var inside by mutableStateOf(false)
    var artwork by mutableStateOf(true)
    var foldLines by mutableStateOf(false)
    var ground by mutableStateOf(true)

    /** Turns the view by [by] pixels of a drag: round what is up, and over it. */
    fun orbit(by: Offset) {
        val facing = turn.facing
        val yaw = atan2(-facing.x, -facing.z) * 180 / PI
        val pitch = asin((-facing.y).coerceIn(-1.0, 1.0)) * 180 / PI
        turn = looking(yaw - by.x * 0.4, (pitch + by.y * 0.4).coerceIn(-85.0, 85.0))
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

/** A face as the view shows it. */
private class Seen(val face: Face, val at: List<Offset>, val corners: List<Vec3>, val normal: Vec3, val depth: Double, val box: PxRect, val printed: Boolean)

/** [seen] in the order they are painted, the furthest first, so that each covers what is behind it. */
private fun ordered(seen: List<Seen>, eye: Vec3): List<Seen> {
    val near = 1e-3
    // 1 where the first is behind the second, -1 where it is in front, 0 where the two do not say.
    fun behind(a: Seen, b: Seen): Int {
        if (!a.box.overlaps(b.box)) return 0
        fun sides(of: Seen, plane: Seen): Pair<Double, Double> {
            val towards = if (plane.normal dot eye >= 0) 1.0 else -1.0
            val all = of.corners.map { ((it - plane.corners[0]) dot plane.normal) * towards }
            return all.min() to all.max()
        }
        val (aLow, aHigh) = sides(a, b)
        val (bLow, bHigh) = sides(b, a)
        return when {
            aHigh <= near && aLow < -near -> 1
            bLow >= -near && bHigh > near -> 1
            aLow >= -near && aHigh > near -> -1
            bHigh <= near && bLow < -near -> -1
            else -> 0
        }
    }
    val after = Array(seen.size) { mutableListOf<Int>() }
    val waits = IntArray(seen.size)
    for (i in seen.indices) for (j in i + 1 until seen.size) {
        when (behind(seen[i], seen[j])) {
            1 -> { after[i] += j; waits[j]++ }
            -1 -> { after[j] += i; waits[i]++ }
        }
    }
    val left = seen.indices.toMutableSet()
    val out = mutableListOf<Seen>()
    while (left.isNotEmpty()) {
        // What nothing waits to be painted before; where faces cross and all wait, the furthest of them.
        val next = left.filter { waits[it] == 0 }.minByOrNull { seen[it].depth } ?: left.minBy { seen[it].depth }
        left -= next
        out += seen[next]
        for (other in after[next]) waits[other]--
    }
    return out
}

/** The size of the folded pattern of [document], for a view that does not jump while it folds: its middle and its radius. */
private fun reach(pattern: FoldPattern, lying: Boolean): Pair<Vec3, Double> {
    val all = (pattern.folded(1.0, lying) + pattern.folded(0.5, lying)).flatMap { it.corners }
    val middle = Vec3((all.minOf { it.x } + all.maxOf { it.x }) / 2, (all.minOf { it.y } + all.maxOf { it.y }) / 2, (all.minOf { it.z } + all.maxOf { it.z }) / 2)
    return middle to all.maxOf { (it.vec() - middle).length }.coerceAtLeast(1.0)
}

/** Draws the pattern of [document] folded as [look] says, in the middle of the scope. */
fun DrawScope.drawFolded(document: PrintDocument, look: FoldedLook, art: PageArt) {
    val pattern = document.pattern() ?: return
    val kirigami = document.kirigami ?: return
    val page = document.pages.first()
    drawFolded(pattern, kirigami.preset.lies, Color(0xFF000000.toInt() or kirigami.board.rgb), look) {
        drawObjects(document, page, Offset.Zero, DRAWN_AT, art, shown = { it.visible && !it.role.line })
    }
}

/** The pixels a millimetre of artwork is drawn at before it is laid on a folded face. */
private const val DRAWN_AT = 6f

/**
 * Draws [pattern] folded as [look] says, in the middle of the scope, its faces in [board]. [artwork] draws what is
 * printed on the flat sheet, [DRAWN_AT] pixels to the millimetre from the page's corner; null for bare board.
 */
fun DrawScope.drawFolded(pattern: FoldPattern, lying: Boolean, board: Color, look: FoldedLook, artwork: (DrawScope.() -> Unit)?) {
    val (middle, radius) = reach(pattern, lying)
    val scale = minOf(size.width, size.height) * 0.42 / radius * look.zoom
    val sight: Sight = ParallelSight(look.turn, center, scale, middle)
    val eye = -look.turn.facing
    val faces = pattern.folded(look.fold, lying)
    val lowest = minOf(pattern.folded(1.0, lying).minOf { face -> face.corners.minOf { it.y } }, faces.minOf { face -> face.corners.minOf { it.y } })
    if (look.ground) drawGround(sight, Vec3(middle.x, lowest, middle.z), radius)

    val seen = faces.mapNotNull { face ->
        val corners = face.corners.map { it.vec() }
        val at = corners.map { sight.at(it) ?: return@mapNotNull null }
        val normal = face.normal.vec()
        val printed = (normal dot eye) > 0
        // A face seen edge on covers nothing.
        if (abs(normal dot eye) < 1e-4) return@mapNotNull null
        val depth = corners.sumOf { it dot eye } / corners.size
        Seen(face, at, corners, normal, depth, PxRect(at.minOf { it.x }, at.minOf { it.y }, at.maxOf { it.x }, at.maxOf { it.y }), printed)
    }
    val light = Vec3(0.35, 0.8, 0.5).unit
    val drawnAt = DRAWN_AT
    for (one in ordered(seen, eye)) {
        // Looking at the inside, what faces the eye with its printed side is left out, so the eye sees into it.
        if (look.inside && one.printed) continue
        val path = Path().apply {
            one.at.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
            close()
        }
        val facing = if (one.printed) one.normal else -one.normal
        val lit = 0.6 + 0.4 * (facing dot light).coerceAtLeast(0.0)
        clipPath(path) {
            drawPath(path, board)
            if (one.printed && look.artwork && artwork != null) {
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
            }
            drawPath(path, Color.Black.copy(alpha = (1 - lit).toFloat().coerceIn(0f, 1f) * if (one.printed) 1f else 1.25f.coerceAtMost(1f)))
            if (!one.printed) drawPath(path, Color.Black.copy(alpha = 0.12f))
        }
        drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(1.dp.toPx(), join = StrokeJoin.Round))
        if (look.foldLines) one.face.panel.hinge?.let { hinge ->
            val from = sight.at(one.face.at(hinge.first).vec())!!
            val to = sight.at(one.face.at(hinge.second).vec())!!
            drawLine(Ink(LayerRole.VALLEY_FOLD.rgb).color(), from, to, 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        }
    }
}

/** The ground under the object: a grid that fades out round it, with a red line across and a green one towards the eye. */
private fun DrawScope.drawGround(sight: Sight, under: Vec3, radius: Double) {
    val line = Color(0xFF8E8BA8)
    val width = 1.dp.toPx()
    for (piece in GroundGrid.pieces(under, radius, PrintPrefs.dynamicGrid)) {
        val color = when (piece.axis) {
            1 -> Color(0xFFE5484D).copy(alpha = 0.8f * piece.strength)
            2 -> Color(0xFF46A758).copy(alpha = 0.8f * piece.strength)
            else -> line.copy(alpha = 0.22f * piece.strength)
        }
        drawLine(color, sight.at(piece.from) ?: continue, sight.at(piece.to) ?: continue, width)
    }
}

/** The folded pattern of [doc]'s document. A drag turns it and the wheel brings it nearer. */
@Composable
fun FoldedCanvas(doc: PrintDoc, modifier: Modifier = Modifier) {
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    FoldedCanvas(doc.folded, modifier) { drawFolded(doc.document, doc.folded, art) }
}

/** A folded pattern that [draw] draws as [look] says. A drag turns it and the wheel brings it nearer. */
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
        modifier.fillMaxSize().pointerInput(look) {
            awaitPointerEventScope {
                var last: Offset? = null
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: continue
                    when (event.type) {
                        PointerEventType.Press -> last = if (event.buttons.isPrimaryPressed) change.position else null
                        PointerEventType.Move -> last?.let {
                            look.orbit(change.position - it)
                            last = change.position
                            change.consume()
                        }
                        PointerEventType.Release -> last = null
                        PointerEventType.Scroll -> {
                            look.zoom = (look.zoom * if (change.scrollDelta.y < 0) 1.1 else 1 / 1.1).coerceIn(0.2, 8.0)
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
        IconButton(if (look.playing) DittoIcons.Pause else DittoIcons.PlayArrow, if (look.playing) "Pause" else "Play the folding", { look.playing = !look.playing }, size = IconSize.Small)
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

/** The flat sheet of [doc], whole, to look at. */
@Composable
fun FlatCanvas(doc: PrintDoc, modifier: Modifier = Modifier) {
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    Canvas(modifier.fillMaxSize()) {
        val page = doc.document.pages.first()
        val scale = minOf(size.width / page.size.width.mm.toFloat(), size.height / page.size.height.mm.toFloat())
        val origin = Offset((size.width - page.size.width.mm.toFloat() * scale) / 2, (size.height - page.size.height.mm.toFloat() * scale) / 2)
        drawPaper(page, origin, scale)
        drawObjects(doc.document, page, origin, scale, art)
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

/** What the flat sheet shows of a pattern besides its lines: the glue areas hatched, and the [chosen] panel outlined. */
fun DrawScope.drawPatternMarks(pattern: FoldPattern, chosen: String?, view: PageView, accent: Color) {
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
}
