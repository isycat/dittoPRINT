package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Elevation
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.outerShadow
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PictureFit
import com.isycat.dittoprint.model.Point
import kotlin.math.exp
import kotlin.math.roundToInt

/** The frames of what will be placed, on white paper: the colour of what is chosen there. */
private val CHOSEN = Color(0xFF7A4DF0)

/** Laid over what is replaced or filled. */
private val COVERED = Color(0xFFBCB1F1)

/** A file that is refused. */
private val REFUSED_GROUND = Color(0xFF4A4858)
private val REFUSED_INK = Color(0xFFA5A3B4)
private val REFUSED_PICTURE = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToSaturation(0f)
    for (row in 0..2) for (column in 0..2) this[row, column] *= 0.6f
})

/** Where the corner of what is carried hangs from the pointer's tip, in dp. */
internal val HANGS = Offset(4f, 42f)

/** Where the label stands from the tip in a browser, which draws what is carried itself. */
private val LABEL_UNDER = Offset(4f, 110f)

/** What is carried over the window: what shows at the pointer, and the ring of the whole window. It lies over everything else, and [Carrying.origin] is its corner. */
@Composable
internal fun CarriedAtPointer(carrying: Carrying) {
    val density = LocalDensity.current
    carrying.reach = with(density) { 6.dp.toPx() }
    if (carrying.settling != null) LaunchedEffect(carrying) { while (true) withFrameNanos { carrying.turned = (it / 1_000_000 % 1000) * 0.36f } }
    val primary = Ditto.colors.primary
    Box(Modifier.fillMaxSize().onGloballyPositioned { carrying.origin = it.positionInWindow() }.clearAndSetSemantics {}) {
        val load = carrying.load ?: return@Box
        val landing = carrying.landing ?: return@Box
        if (landing.whole) Canvas(Modifier.fillMaxSize()) {
            val edge = Path().apply { addRoundRect(RoundRect(PxRect(Offset.Zero, size), CornerRadius(12.dp.toPx()))) }
            drawRing(edge, primary, 3.dp, blur = 48.dp, spread = 6.dp, strength = 0.4f, inside = true)
        }
        val tip = carrying.at - carrying.origin
        val refused = landing.mark == Mark.REFUSED
        // In a browser the system draws the things and their number.
        val ours = load.text != null || load.named && load.things.isNotEmpty()
        val taken = landing.taken(load)
        val two = ours && load.text == null && taken.size > 1
        AtPointer(tip + (if (ours) HANGS else LABEL_UNDER) * density.density, beside = ours, second = two, label = landing.words?.let { words -> { CarriedWords(landing, words, sign = ours) } }) {
            if (ours) CarriedStack(carrying, load, taken, landing.count(load), refused)
        }
    }
}

/** Those of [load] that are taken here, the first in front; all of them where nothing is. */
private fun Landing.taken(load: Load): List<LoadThing> = when {
    mark == Mark.REFUSED -> load.things
    opens -> load.opened
    files.isNotEmpty() -> load.things.filter { it.file in files }.ifEmpty { load.things }
    place != null -> (load.pictures + load.unknown + load.directories).take(1)
    else -> load.things
}

private fun Landing.count(load: Load): Int = if (mark == Mark.REFUSED) 1 else if (files.isNotEmpty()) files.size else taken(load).size

/**
 * Puts [stack] with its corner at [place] and [label] at its right, or at its left where the window ends before it.
 * Without [beside] the label stands at [place] itself. [second] makes room for the second thing of the stack.
 */
@Composable
internal fun AtPointer(place: Offset, beside: Boolean, second: Boolean, label: (@Composable () -> Unit)?, stack: @Composable () -> Unit) {
    Layout({
        Box { stack() }
        Box { label?.invoke() }
    }, Modifier.fillMaxSize()) { (carried, words), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val hung = carried.measure(loose)
        val said = words.measure(loose)
        val edge = 8.dp.roundToPx()
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = place.x.roundToInt()
            val y = place.y.roundToInt()
            hung.place(x, y)
            val right = if (beside) x + hung.width + (if (second) 36.dp else 22.dp).roundToPx() else x
            val room = constraints.maxWidth - edge - said.width
            val across = if (right <= room) right else if (beside) x - 14.dp.roundToPx() - said.width else room
            val down = if (beside) y + (hung.height - said.height) / 2 + 16.dp.roundToPx() else y
            said.place(across.coerceIn(edge, maxOf(edge, room)), down.coerceIn(edge, maxOf(edge, constraints.maxHeight - edge - said.height)))
        }
    }
}

/** What letting go does, with its sign where [sign] is set. */
@Composable
internal fun CarriedWords(landing: Landing, words: String, sign: Boolean) {
    val refused = landing.mark == Mark.REFUSED
    val color = if (refused) Ditto.colors.error else Ditto.colors.primary
    val shape = RoundedCornerShape(12.dp)
    val style = Ditto.type.page.copy(fontWeight = FontWeight.Medium)
    Row(
        Modifier.outerShadow(Elevation.Popup, shape).background(Ditto.colors.surfaceHighest, shape).border(1.5.dp, color, shape).height(36.dp).padding(start = if (sign) 10.dp else 14.dp, end = 14.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        if (sign) Icon(
            when (landing.mark) {
                Mark.ADD -> PrintIcons.Adds
                Mark.REPLACE -> PrintIcons.Replaces
                Mark.OPEN -> PrintIcons.Opens
                Mark.REFUSED -> if (landing.locked) DittoIcons.Lock else DittoIcons.Block
            }, null, size = 18.dp, tint = color,
        )
        Text(words, Modifier.widthIn(max = 480.dp), style, Ditto.colors.onSurface)
        landing.more?.let { Text(it, Modifier.widthIn(max = 320.dp), Ditto.type.page, Ditto.colors.onSurfaceVariant) }
    }
}

/** The first of the things in front of the second, with their number; or the text that is carried. */
@Composable
private fun CarriedStack(carrying: Carrying, load: Load, things: List<LoadThing>, count: Int, refused: Boolean) {
    Box {
        if (load.text != null) return@Box Held(-3f, 8.dp) { CarriedText(load.text, refused) }
        things.getOrNull(1)?.let { Box(Modifier.offset(16.dp, 6.dp).matchParentSize()) { CarriedThing(carrying, it, 7f, refused) } }
        things.firstOrNull()?.let { CarriedThing(carrying, it, -5f, refused) }
        if (count > 1) CarriedNumber(count)
    }
}

/** How many things a stack holds, at the corner of the first. */
@Composable
internal fun BoxScope.CarriedNumber(count: Int) {
    Box(Modifier.matchParentSize(), Alignment.TopEnd) {
        val round = RoundedCornerShape(13.dp)
        // Its middle is at the corner of the first thing; the edge of 3 lies round the 26 of the number.
        Box(Modifier.offset(33.dp, (-15).dp).background(Ditto.colors.surfaceHighest, RoundedCornerShape(16.dp)).padding(3.dp).background(Ditto.colors.primary, round).defaultMinSize(26.dp, 26.dp).padding(horizontal = 6.dp), Alignment.Center) {
            Text("$count", style = Ditto.type.page.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), color = Ditto.colors.onPrimary)
        }
    }
}

/** Something that is carried, [turned] and with its edge and shadow. */
@Composable
internal fun Held(turned: Float, round: Dp, content: @Composable () -> Unit) {
    val edge = RoundedCornerShape(round + 3.dp)
    Box(Modifier.rotate(turned)) {
        Box(Modifier.matchParentSize().grown(3.dp).outerShadow(Elevation.Popup, edge).background(Ditto.colors.surfaceHighest, edge))
        Box(Modifier.clip(RoundedCornerShape(round))) { content() }
    }
}

/** Larger than its room by [by] on each side. */
private fun Modifier.grown(by: Dp) = layout { measurable, constraints ->
    val more = by.roundToPx()
    val placed = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(constraints.maxWidth + 2 * more, constraints.maxHeight + 2 * more))
    layout(constraints.maxWidth, constraints.maxHeight) { placed.place(-more, -more) }
}

@Composable
private fun CarriedText(text: String, refused: Boolean) {
    val ground = if (refused) REFUSED_GROUND else Ditto.colors.primaryContainer
    val ink = if (refused) REFUSED_INK else Ditto.colors.onPrimaryContainer
    // A text that is not told before it is let go shows as a sheet.
    if (text.isBlank()) return FileSheet(PrintIcons.Text, null, ground, ink)
    val lines = text.trim().lines()
    Box(Modifier.background(ground).padding(horizontal = 12.dp, vertical = 9.dp)) {
        Text(lines.take(3).joinToString("\n"), Modifier.widthIn(max = 220.dp), TextStyle(fontFamily = FontFamily.Serif, fontSize = 12.sp, lineHeight = 18.sp), ink, lines = 3)
    }
}

/** A picture, or a sheet with the icon and the ending of a file. */
@Composable
private fun CarriedThing(carrying: Carrying, thing: LoadThing, turned: Float, refused: Boolean) {
    val picture = carrying.picture(thing.file)
    if (picture != null) return Held(turned, 6.dp) {
        Canvas(Modifier.size(96.dp, 64.dp)) {
            val box = PxRect(Offset.Zero, size)
            if (refused) drawContext.canvas.saveLayer(box, Paint().apply { colorFilter = REFUSED_PICTURE })
            drawFitted(picture.bitmap, box, PictureFit.FILL)
            if (refused) drawContext.canvas.restore()
        }
    }
    val ground = if (refused) REFUSED_GROUND else Ditto.colors.primaryContainer
    val ink = if (refused) REFUSED_INK else Ditto.colors.onPrimaryContainer
    Held(turned, 8.dp) {
        if (thing.kind == LoadKind.DIRECTORY) Box(Modifier.size(84.dp, 68.dp).background(ground), Alignment.Center) { Icon(DittoIcons.Folder, null, size = 32.dp, tint = ink) }
        else FileSheet(
            when (thing.kind) {
                LoadKind.PICTURE -> PrintIcons.Picture
                LoadKind.DRAWING -> PrintIcons.Lines
                LoadKind.CARD -> PrintIcons.CardSheet
                LoadKind.TABLE -> PrintIcons.Table
                else -> DittoIcons.Description
            }, thing.file?.name?.substringAfterLast('.', "")?.takeIf { it.length in 1..8 }?.uppercase(), ground, ink,
        )
    }
}

@Composable
private fun FileSheet(icon: ImageVector, ending: String?, ground: Color, ink: Color) {
    Column(Modifier.size(72.dp, 84.dp).background(ground), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(icon, null, size = 24.dp, tint = ink)
        if (ending != null) Text(ending, style = Ditto.type.small.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp), color = ink)
    }
}

/**
 * A line [wide] along [path] outside it, and a glow round that: a shadow of [blur] and [spread] as CSS has them, with
 * [strength] of the colour. [inside] draws both on the inner side.
 */
private fun DrawScope.drawRing(path: Path, color: Color, wide: Dp, blur: Dp = 0.dp, spread: Dp = 0.dp, strength: Float = 0f, inside: Boolean = false) =
    clipPath(path, if (inside) ClipOp.Intersect else ClipOp.Difference) {
        if (strength > 0) {
            val deviation = blur.toPx() / 2
            val reach = spread.toPx() + 2.5f * deviation
            // The colour's strength at a distance from the edge: a blurred edge, by the logistic curve nearest to it.
            fun at(distance: Float) = strength / (1 + exp(1.7f * (distance - spread.toPx()) / deviation))
            var before = 0f
            for (step in STEPS downTo 1) {
                val now = at(reach * (step - 0.5f) / STEPS)
                // Each wider stroke lies under the narrower ones, so each adds only what is missing.
                drawPath(path, color.copy(alpha = 1 - (1 - now) / (1 - before)), style = Stroke(2 * reach * step / STEPS, join = StrokeJoin.Round))
                before = now
            }
        }
        drawPath(path, color, style = Stroke(2 * wide.toPx(), join = StrokeJoin.Round))
    }

/** How many strokes make a glow. */
private const val STEPS = 32

internal fun DrawScope.drawFrame(box: PxRect, round: Dp) {
    val corner = CornerRadius(round.toPx())
    drawRoundRect(CHOSEN.copy(alpha = 0.14f), box.topLeft, box.size, corner)
    val wide = 2.dp.toPx()
    val dashes = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    drawRoundRect(CHOSEN, box.topLeft + Offset(wide / 2, wide / 2), PxSize(box.width - wide, box.height - wide), corner, Stroke(wide, pathEffect = dashes))
}

/** What will change on the page or the sheet, drawn over it in the view of [doc]: frames where new things go, and rings round what takes them. */
internal fun DrawScope.drawLanding(doc: PrintDoc, primary: Color) {
    val carrying = doc.carrying
    val settling = carrying.settling
    val landing = settling ?: carrying.landing ?: return
    val view = doc.view
    val unit = 1.dp.toPx()
    val cells = landing.sheet?.let { made -> cells(made).filter { it.item.id in landing.made } }.orEmpty()
    if (settling == null) {
        if (landing.ground) {
            val document = landing.sheet ?: doc.document
            val sheets = if (document.kind != DocumentKind.SHEET) listOf(Point(Length.ZERO, Length.ZERO)) else cells.map { it.sheet }.distinct().ifEmpty { listOf(document.sheets().lastIndex.coerceAtLeast(0)) }.map { sheetCorner(document, it) }
            val paper = if (document.kind == DocumentKind.SHEET) document.sheet else doc.page.size
            for (corner in sheets) drawRing(Path().apply { addRect(view.toView(com.isycat.dittoprint.model.Rect(corner.x, corner.y, paper.width, paper.height))) }, primary, 3.dp, 48.dp, 6.dp, 0.55f)
        }
        if (landing.lit.isNotEmpty()) {
            val path = Path().apply {
                landing.lit.forEachIndexed { index, point -> view.toView(point).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                close()
            }
            // An object on the page has the ring alone; a card or a panel of a box glows too.
            if (landing.place == null || landing.place is ObjectPlace) {
                drawPath(path, COVERED.copy(alpha = 0.35f))
                drawRing(path, CHOSEN, 3.dp)
            } else {
                drawPath(path, COVERED.copy(alpha = 0.3f))
                drawRing(path, primary, 3.dp, 32.dp, 4.dp, 0.6f)
            }
        }
        landing.snapped?.let { snapped ->
            snapped.upright?.let { x -> view.toView(Point(x, Length.ZERO)).x.let { drawLine(primary, Offset(it, 0f), Offset(it, size.height), unit) } }
            snapped.level?.let { y -> view.toView(Point(Length.ZERO, y)).y.let { drawLine(primary, Offset(0f, it), Offset(size.width, it), unit) } }
        }
    }
    landing.frames.forEachIndexed { index, frame -> drawArriving(carrying, landing.files.getOrNull(index), view.toView(frame), 4.dp) }
    for (cell in cells) drawArriving(carrying, landing.files.getOrNull(landing.made.indexOf(cell.item.id)), view.toView(cell.box), 8.dp)
}

/** Where [file] goes. After it is let go its picture shows there once it is read, and a sign turns until then. */
private fun DrawScope.drawArriving(carrying: Carrying, file: toolkit.files.FilePath?, box: PxRect, round: Dp) {
    if (carrying.settling == null) return drawFrame(box, round)
    carrying.picture(file)?.let { return drawFitted(it.bitmap, box, PictureFit.FILL) }
    drawFrame(box, round)
    val half = 8.dp.toPx()
    drawArc(CHOSEN, carrying.turned - 90f, 270f, false, box.center - Offset(half, half), PxSize(2 * half, 2 * half), style = Stroke(2.dp.toPx()))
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
