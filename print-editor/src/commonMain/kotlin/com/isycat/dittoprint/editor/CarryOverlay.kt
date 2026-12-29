package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.isycat.compose.ditto.CarriedAtPointer
import com.isycat.compose.ditto.CarriedKind
import com.isycat.compose.ditto.CarriedStack
import com.isycat.compose.ditto.CarriedWords
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.DropPlace
import com.isycat.compose.ditto.takesDrop
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PictureFit
import com.isycat.dittoprint.model.Point
import kotlin.math.exp

/** The frames of what will be placed, on white paper: the colour of what is chosen there. */
private val CHOSEN = Color(0xFF7A4DF0)

/** Laid over what is replaced or filled. */
private val COVERED = Color(0xFFBCB1F1)

/** What is carried over the window: what shows at the pointer, and the ring of the whole window. It lies over everything else. */
@Composable
internal fun CarriedOver(carrying: Carrying) {
    if (carrying.settling != null) LaunchedEffect(carrying) { while (true) withFrameNanos { carrying.turned = (it / 1_000_000 % 1000) * 0.36f } }
    val load = carrying.load ?: return
    val landing = carrying.landing ?: return
    if (landing.whole) Popup(WHOLE_WINDOW, properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        Box(Modifier.fillMaxSize().takesDrop(DropPlace.Lit, large = true, shape = RoundedCornerShape(12.dp), inside = true).clearAndSetSemantics {})
    }
    val refused = landing.mark == Mark.REFUSED
    // In a browser the system draws the things and their number, and the label stands under them.
    val ours = load.text != null || load.named && load.things.isNotEmpty()
    val at = if (ours) carrying.at else carrying.at + UNDER_THE_BROWSERS * LocalDensity.current.density
    CarriedAtPointer(at, words = {
        landing.words?.let { CarriedWords(it, Modifier.widthIn(max = 720.dp), landing.more.orEmpty(), if (ours) landing.icon else null, refused) }
    }) {
        if (!ours) return@CarriedAtPointer
        if (load.text != null) return@CarriedAtPointer CarriedStack(1, kind = CarriedKind(PrintIcons.Text, ""), refused = refused)
        val taken = landing.taken(load)
        val pictures = taken.map { thing -> carrying.picture(thing.file)?.let { BitmapPainter(it.bitmap) } }
        CarriedStack(landing.count(load), kind = taken.firstOrNull()?.carriedKind(), picture = pictures.firstOrNull(), second = pictures.getOrNull(1), refused = refused)
    }
}

/** Where the label of what a browser draws itself stands from where the shared one does. */
private val UNDER_THE_BROWSERS = Offset(-22f, 86f)

internal val WHOLE_WINDOW = object : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

internal val Landing.icon: ImageVector get() = when (mark) {
    Mark.ADD -> PrintIcons.Adds
    Mark.REPLACE -> PrintIcons.Replaces
    Mark.OPEN -> PrintIcons.Opens
    Mark.REFUSED -> if (locked) DittoIcons.Lock else DittoIcons.Block
}

/** Those of [load] that are taken here, the first in front; all of them where nothing is. */
private fun Landing.taken(load: Load): List<LoadThing> = when {
    mark == Mark.REFUSED -> load.things
    opens -> load.opened
    files.isNotEmpty() -> load.things.filter { it.file in files }.ifEmpty { load.things }
    place != null -> (load.pictures + load.unknown + load.directories).take(1).ifEmpty { load.things }
    else -> load.things
}

private fun Landing.count(load: Load): Int = if (mark == Mark.REFUSED) 1 else if (files.isNotEmpty()) files.size else taken(load).size

/** What a file without a picture is drawn as. */
private fun LoadThing.carriedKind() = CarriedKind(
    when (kind) {
        LoadKind.DIRECTORY -> DittoIcons.Folder
        LoadKind.PICTURE -> PrintIcons.Picture
        LoadKind.DRAWING -> PrintIcons.Lines
        LoadKind.CARD -> PrintIcons.CardSheet
        LoadKind.TABLE -> PrintIcons.Table
        else -> DittoIcons.Description
    }, if (kind == LoadKind.DIRECTORY) "" else file?.name?.substringAfterLast('.', "")?.takeIf { it.length in 1..8 }?.uppercase().orEmpty(),
)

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

/**
 * Moves the view of [doc] while something is held near the edge of its free part. What comes in from outside crosses that
 * edge, so it moves nothing until it has been further in, and then only once it stays at the edge for [REST] seconds.
 */
@Composable
internal fun ScrollsAtEdges(doc: PrintDoc) {
    val carrying = doc.carrying
    val near = with(LocalDensity.current) { 32.dp.toPx() }
    LaunchedEffect(carrying, carrying.load != null) {
        var last = 0L
        var inside = false
        var held = 0f
        while (carrying.load != null) withFrameNanos { now ->
            val passed = if (last == 0L) 0f else (now - last) / 1_000_000_000f
            last = now
            val room = doc.view.window ?: return@withFrameNanos
            val at = carrying.at - carrying.origin
            // Over a panel the panel is meant, not the view under it.
            if (carrying.places.values.any { it.bounds().contains(carrying.at) } || !room.contains(at)) {
                held = 0f
                return@withFrameNanos
            }
            fun by(at: Float, from: Float, to: Float) = if (at - from < near) near - (at - from) else if (to - at < near) (to - at) - near else 0f
            val pan = Offset(by(at.x, room.left, room.right), by(at.y, room.top, room.bottom))
            if (pan == Offset.Zero) {
                inside = true
                held = 0f
                return@withFrameNanos
            }
            held += passed
            if (!inside || held < REST) return@withFrameNanos
            doc.view.pan(pan * (passed * SPEED))
            carrying.again()
        }
    }
}

/** How many pixels a second the view moves for each pixel the pointer is into its edge. */
private const val SPEED = 12f

/** How many seconds something stays at an edge before the view moves. */
private const val REST = 0.25f
