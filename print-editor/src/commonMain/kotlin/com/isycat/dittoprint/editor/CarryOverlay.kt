package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Floating
import com.isycat.compose.ditto.FloatingContent
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.floating
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PictureFit
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.TextFrame
import kotlin.math.roundToInt

/** The ground of a file that shows no picture of its own, and its ink. */
private val FILE_GROUND = Color(0xFFE9E6F5)
private val FILE_INK = Color(0xFF4A3A6E)
/** A frame on the page whose picture is not known. */
private val EMPTY_FRAME = Color(0xFFC9BFEA)
private val COUNT_GROUND = Color(0xFF1B1A22)

/** Where the badge and the label stand from the pointer's tip, and the small picture behind it. */
private val BADGE = Offset(11f, 15f)
private val LABEL = Offset(37f, 12f)
private val THUMB = Offset(-34f, -30f)

/** Under the system's own small picture, in a browser. */
private val LABEL_UNDER = Offset(-40f, 36f)

/** What is carried over the window: what shows at the pointer. It lies over everything else, and [Carrying.origin] is its corner. */
@Composable
internal fun CarriedAtPointer(carrying: Carrying) {
    val density = LocalDensity.current
    carrying.reach = with(density) { 6.dp.toPx() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { carrying.origin = it.positionInWindow() }.clearAndSetSemantics {}) {
        val load = carrying.load ?: return@Box
        val landing = carrying.landing ?: return@Box
        val tip = carrying.at - carrying.origin
        val unit = density.density
        // In a browser the system draws the small picture and the badge.
        val ours = load.named && load.things.isNotEmpty()
        if (ours) {
            if (!landing.free) Box(Modifier.at(tip + THUMB * unit)) { Thumbnail(carrying, load) }
            if (landing.mark != Mark.REFUSED) Box(Modifier.at(tip + BADGE * unit)) { Badge(landing.mark) }
        }
        landing.words?.let { words -> Box(Modifier.at(tip + (if (ours || load.text != null) LABEL else LABEL_UNDER) * unit, inside = true)) { Label(landing, words) } }
    }
}

/** Puts the content's corner at [place]. [inside] keeps all of it in the window, 8 from its edges. */
private fun Modifier.at(place: Offset, inside: Boolean = false) = layout { measurable, constraints ->
    val placed = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val edge = 8.dp.roundToPx()
    layout(constraints.maxWidth, constraints.maxHeight) {
        fun held(at: Float, size: Int, room: Int) = if (inside) at.roundToInt().coerceAtMost(room - edge - size).coerceAtLeast(edge) else at.roundToInt()
        placed.place(held(place.x, placed.width, constraints.maxWidth), held(place.y, placed.height, constraints.maxHeight))
    }
}

/** What letting go does, in a sign: something is added, replaced, or opened. */
@Composable
private fun Badge(mark: Mark) {
    Box(Modifier.shadow(3.dp, CircleShape).background(Ditto.colors.surfaceHighest, CircleShape).padding(1.5.dp).background(Ditto.colors.primary, CircleShape).size(20.dp), Alignment.Center) {
        Icon(if (mark == Mark.ADD) DittoIcons.Add else if (mark == Mark.REPLACE) DittoIcons.SwapHoriz else PrintIcons.Opens, null, size = 14.dp, tint = Ditto.colors.onPrimary)
    }
}

@Composable
private fun Label(landing: Landing, words: String) {
    Row(Modifier.floating(Floating.Tooltip).padding(horizontal = 8.dp, vertical = 5.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        FloatingContent {
            if (landing.mark == Mark.REFUSED) Icon(if (landing.locked) DittoIcons.Lock else DittoIcons.Block, null, size = 14.dp, tint = Ditto.colors.onSurfaceVariant)
            Text(words, style = Ditto.type.small)
            landing.more?.let { Text(it, style = Ditto.type.small, color = Ditto.colors.onSurfaceVariant) }
        }
    }
}

/** The first of the carried files, small and see-through; several lie on each other, with their number. */
@Composable
private fun Thumbnail(carrying: Carrying, load: Load) {
    val first = load.things.firstOrNull() ?: return
    val count = load.things.size
    val picture = carrying.picture(first.file)
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.size(64.dp, 44.dp).alpha(0.8f)) {
        if (count > 1) Canvas(Modifier.size(64.dp, 44.dp)) {
            for ((by, shade) in listOf(6.dp.toPx() to Color(0xFF6F7884), 3.dp.toPx() to Color(0xFFAAB3BF))) translate(by, -by) { drawRoundRect(shade, cornerRadius = CornerRadius(4.dp.toPx())) }
        }
        Box(Modifier.size(64.dp, 44.dp).clip(shape).background(FILE_GROUND), Alignment.Center) {
            if (picture != null) Canvas(Modifier.fillMaxSize()) { drawFitted(picture.bitmap, PxRect(Offset.Zero, size), PictureFit.FILL) }
            else Icon(
                when (first.kind) {
                    LoadKind.PICTURE -> PrintIcons.Picture
                    LoadKind.DIRECTORY -> DittoIcons.Folder
                    LoadKind.DRAWING -> PrintIcons.Lines
                    LoadKind.CARD -> PrintIcons.CardSheet
                    LoadKind.TABLE -> PrintIcons.Merge
                    else -> DittoIcons.Description
                }, null, size = 22.dp, tint = FILE_INK,
            )
        }
    }
    if (count > 1) Box(Modifier.at(Offset(-8f, -8f) * LocalDensity.current.density)) {
        Box(Modifier.background(COUNT_GROUND, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp)) { Text("$count", style = Ditto.type.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White) }
    }
}

/** Where the things go on the page or the sheet, drawn over it in the view of [doc]; until they are read as empty frames. */
internal fun DrawScope.drawLanding(doc: PrintDoc, art: PageArt, accent: Color) {
    val carrying = doc.carrying
    val landing = carrying.settling ?: carrying.landing ?: return
    val view = doc.view
    val unit = 1.dp.toPx()
    if (landing.lit.isNotEmpty() && carrying.settling == null) {
        val path = Path().apply {
            landing.lit.forEachIndexed { index, point -> view.toView(point).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            close()
        }
        drawPath(path, accent.copy(alpha = 0.12f))
        drawPath(path, accent, style = Stroke(2 * unit))
    }
    landing.snapped?.takeIf { carrying.settling == null }?.let { snapped ->
        snapped.upright?.let { x -> view.toView(Point(x, Length.ZERO)).x.let { drawLine(accent, Offset(it, 0f), Offset(it, size.height), unit) } }
        snapped.level?.let { y -> view.toView(Point(Length.ZERO, y)).y.let { drawLine(accent, Offset(0f, it), Offset(size.width, it), unit) } }
    }
    landing.frames.forEachIndexed { index, frame ->
        val box = view.toView(frame)
        if (landing.text != null) {
            drawRect(Color.White.copy(alpha = 0.8f), box.topLeft, box.size)
            drawRect(accent, box.topLeft, box.size, style = Stroke(unit))
            if (landing.text.isNotEmpty()) drawTextFrame(TextFrame("", "", "", frame, text = landing.text), box, view.scale, art)
        } else drawCarried(carrying, landing.files.getOrNull(index), box, 0.8f)
    }
    val made = landing.sheet ?: return
    for (cell in cells(made)) {
        val index = landing.made.indexOf(cell.item.id)
        if (index < 0) continue
        val box = view.toView(cell.box)
        drawCarried(carrying, landing.files.getOrNull(index), box, 0.6f)
        drawRect(accent, box.topLeft, box.size, style = Stroke(unit))
    }
}

private fun DrawScope.drawCarried(carrying: Carrying, file: toolkit.files.FilePath?, box: PxRect, alpha: Float) {
    val picture = carrying.picture(file)
    if (picture != null) {
        drawContext.canvas.saveLayer(box, androidx.compose.ui.graphics.Paint().also { it.alpha = alpha })
        drawFitted(picture.bitmap, box, PictureFit.FILL)
        drawContext.canvas.restore()
        return
    }
    drawRect((if (carrying.settling != null) FILE_GROUND else EMPTY_FRAME).copy(alpha = alpha), box.topLeft, box.size)
    // Still being read.
    if (carrying.settling != null) drawArc(FILE_INK, -90f, 270f, false, box.center - Offset(8.dp.toPx(), 8.dp.toPx()), androidx.compose.ui.geometry.Size(16.dp.toPx(), 16.dp.toPx()), style = Stroke(2.dp.toPx()))
}

/** Moves the view of [doc] while something is held near the edge of its free part. */
@Composable
internal fun ScrollsAtEdges(doc: PrintDoc) {
    val carrying = doc.carrying
    val near = with(LocalDensity.current) { 32.dp.toPx() }
    LaunchedEffect(carrying, carrying.load != null) {
        var last = 0L
        while (carrying.load != null) withFrameNanos { now ->
            val passed = if (last == 0L) 0f else (now - last) / 1_000_000_000f
            last = now
            val room = doc.view.window ?: return@withFrameNanos
            val at = carrying.at - carrying.origin
            // Over a panel the panel is meant, not the view under it.
            if (carrying.places.values.any { it.bounds().contains(carrying.at) } || !room.contains(at)) return@withFrameNanos
            fun by(at: Float, from: Float, to: Float) = if (at - from < near) near - (at - from) else if (to - at < near) (to - at) - near else 0f
            val pan = Offset(by(at.x, room.left, room.right), by(at.y, room.top, room.bottom))
            if (pan == Offset.Zero) return@withFrameNanos
            doc.view.pan(pan * (passed * SPEED))
            carrying.again()
        }
    }
}

/** How many pixels a second the view moves for each pixel the pointer is into its edge. */
private const val SPEED = 12f
