package com.isycat.dittoprint.editor

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.dittoprint.model.Frames
import com.isycat.dittoprint.model.Grip
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.PathLine
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.ShapeKind
import com.isycat.dittoprint.model.SnapLines
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.scaled
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a press that is still held is doing. */
private sealed interface Gesture {
    /** Pressed on a chosen object: a move once the pointer has gone far enough. */
    class Move(val from: Offset, val bounds: Rect?, val lines: SnapLines, var moved: Boolean = false) : Gesture
    class Size(val thing: PrintObject, val grip: Grip, val lines: SnapLines) : Gesture
    class Turn(val thing: PrintObject, val from: Double) : Gesture

    /** Several objects sized or turned by the handles of the box round them all. */
    class SizeAll(val things: List<PrintObject>, val box: Rect, val grip: Grip, val lines: SnapLines) : Gesture
    class TurnAll(val things: List<PrintObject>, val centre: Point, val from: Double) : Gesture
    class Band(val from: Offset, val kept: Set<String>) : Gesture
    class Make(val tool: ToolKind, val from: Point, val lines: SnapLines) : Gesture
    class Pan(var last: Offset) : Gesture
}

/** What shows over the page while a gesture goes on. */
internal class Shown {
    var band: PxRect? by mutableStateOf(null)

    /** Whether the box takes all it touches, not only what is inside it. */
    var touches by mutableStateOf(false)
    var made: Rect? by mutableStateOf(null)
    var snapped: SnapLines.Snapped? by mutableStateOf(null)
    var pointer: Offset? by mutableStateOf(null)

    fun clear() {
        band = null
        made = null
        snapped = null
    }
}

/** How far a press goes before it lifts what it is on. */
internal val LIFT = 8.dp

/** The presses and drags on the objects of a page, for the canvas of a page and of a sheet. */
internal class PageHand(private val doc: PrintDoc, private val shown: Shown) {
    private var gesture: Gesture? = null
    val busy: Boolean get() = gesture != null

    /** Whether the press at [at] is one for the objects of the page: a tool is in use, or it is on a handle or on an object. */
    fun wants(at: Offset, slack: Float): Boolean =
        doc.tool != ToolKind.SELECT || doc.continuing != null || handleAt(doc, at, slack) != null || topAt(doc, at, slack) != null

    fun press(event: PointerEvent, at: Offset, twice: Boolean, slack: Float) {
        begin(pressed(doc, event, at, twice, slack))
    }

    fun pan(at: Offset) {
        gesture = Gesture.Pan(at)
    }

    /** Goes on with [next] until the button is let go or Escape puts it back. */
    private fun begin(next: Gesture?) {
        gesture = next
        if (next == null) return
        val before = doc.selection
        doc.dragging = {
            gesture = null
            doc.back()
            if (next is Gesture.Band) doc.selection = next.kept else doc.selection = before
            doc.changing = false
            shown.clear()
        }
    }

    fun drag(event: PointerEvent, at: Offset, slack: Float, lift: Float) {
        gesture?.let { dragged(doc, it, event, at, slack, lift, shown) }
    }

    fun release() {
        gesture?.let { released(doc, it, shown) }
        gesture = null
        doc.dragging = null
    }
}

/** How near a finger has to be to a handle, where the pointer's 4 are enough. */
internal val FINGER = 12.dp

/** Fingers on the objects of a page. */
internal open class ObjectTouch(protected val doc: PrintDoc, protected val hand: PageHand, protected val slack: Float) : Touched {
    override fun atOnce(at: Offset) = doc.tool != ToolKind.SELECT || doc.continuing != null || handleAt(doc, at, slack) != null
    override fun lifts(at: Offset) = topAt(doc, at, slack) != null
    override fun press(event: PointerEvent, at: Offset, twice: Boolean) = hand.press(event, at, twice, slack)
    override fun lifted(event: PointerEvent, at: Offset) {
        doc.menuOn = MenuOn.OBJECT
    }

    override fun drag(event: PointerEvent, at: Offset) = hand.drag(event, at, slack, 0f)
    override fun release() = hand.release()
    override fun cancel() {
        doc.cancelDrag()
        hand.release()
    }
}

private const val GUIDE = 0xFF7A4DF0
private const val BLEED = 0xFFE6007E

/**
 * The page in its view: the paper, its guides, its objects and what is chosen. A press chooses, a drag moves, sizes or
 * turns, and a tool's press draws its shape. The wheel scrolls, with Ctrl it zooms about the pointer, and the middle
 * button drags the page.
 */
@Composable
fun PageCanvas(doc: PrintDoc, modifier: Modifier = Modifier) {
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    val accent = Ditto.colors.primary
    val label = Ditto.type.caption.copy(color = Color.White, fontWeight = FontWeight.SemiBold)
    val shown = remember(doc) { Shown() }
    val hand = remember(doc, shown) { PageHand(doc, shown) }
    var cursor by remember(doc) { mutableStateOf(Cursor.ARROW) }
    val density = LocalDensity.current
    doc.view.fullSize = 96f / 25.4f * density.density

    Box(modifier.fillMaxSize().inWindow(doc.view)) {
        Canvas(
            Modifier.fillMaxSize().takesKeyboard().pointerHoverIcon(pointerIcon(cursor)).pointerInput(doc) {
                var lastPress = 0L
                var lastAt = Offset.Unspecified
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.type == PointerType.Touch) continue
                        val at = change.position
                        shown.pointer = at
                        doc.view.pointer = at
                        when (event.type) {
                            PointerEventType.Scroll -> {
                                doc.view.wheel(event, at, 48.dp.toPx())
                                change.consume()
                            }
                            PointerEventType.Press -> {
                                val twice = change.uptimeMillis - lastPress < 400 && (at - lastAt).getDistance() < 6.dp.toPx()
                                lastPress = change.uptimeMillis
                                lastAt = at
                                when {
                                    event.buttons.isTertiaryPressed -> hand.pan(at)
                                    event.buttons.isSecondaryPressed -> if (!hand.busy) rightPressed(doc, at, 4.dp.toPx())
                                    event.buttons.isPrimaryPressed -> hand.press(event, at, twice, 4.dp.toPx())
                                }
                                if (hand.busy) change.consume()
                            }
                            PointerEventType.Move -> if (hand.busy) {
                                hand.drag(event, at, 4.dp.toPx(), LIFT.toPx())
                                change.consume()
                            } else cursor = cursorAt(doc, at, 4.dp.toPx())
                            PointerEventType.Release -> if (!event.buttons.isPrimaryPressed && !event.buttons.isTertiaryPressed) {
                                hand.release()
                                cursor = cursorAt(doc, at, 4.dp.toPx())
                            }
                            PointerEventType.Exit -> {
                                shown.pointer = null
                                doc.view.pointer = null
                            }
                        }
                    }
                }
            }.pointerInput(doc) { touches(doc.view, ObjectTouch(doc, hand, FINGER.toPx())) },
        ) {
            val view = doc.view
            if (!view.fitted) return@Canvas
            val page = doc.page
            val unit = 1.dp.toPx()
            drawPaper(page, view.origin, view.scale)
            drawSheetMarks(doc.document, view.origin, view.scale)
            drawObjects(doc.document, page, view.origin, view.scale, art, typed = doc.editing)
            if (PrintPrefs.gridLines) drawGridLines(view, page.size)
            // While a picture is cropped, the part of it outside its frame shows faintly, with its edge.
            doc.cropped?.let { picture ->
                val bitmap = art.pictures?.of(picture.source)?.bitmap ?: return@let
                val box = view.toView(picture.frame)
                rotate(picture.rotation.toFloat(), box.center) {
                    drawWhole(bitmap, picture, box, past = true, alpha = 0.35f)
                    val whole = picture.whole(bitmap.width, bitmap.height)
                    val by = box.width / picture.frame.width.mm
                    val corner = Offset(box.left + ((whole.x.mm - picture.frame.x.mm) * by).toFloat(), box.top + ((whole.y.mm - picture.frame.y.mm) * by).toFloat())
                    drawRect(accent.copy(alpha = 0.6f), corner, PxSize((whole.width.mm * by).toFloat(), (whole.height.mm * by).toFloat()), style = Stroke(unit))
                }
            }
            doc.document.pattern()?.let { drawPatternMarks(it, doc.panel.takeIf { doc.selection.isEmpty() }, doc.fold.takeIf { doc.selection.isEmpty() }, view, accent, Color(GUIDE)) }
            drawGuides(page, view, unit)
            drawHand(doc, shown, art, accent, label)
            drawLanding(doc, accent)
        }
        TypedText(doc, art)
    }
}

/** What a page's gestures show over it: the line being drawn, what is chosen with its handles, the lines snapped to and the box that chooses. */
internal fun DrawScope.drawHand(doc: PrintDoc, shown: Shown, art: PageArt, accent: Color, label: androidx.compose.ui.text.TextStyle) {
    val view = doc.pageView
    val unit = 1.dp.toPx()
    // The unfinished line of the path tool, to the pointer.
    if (doc.drawing.isNotEmpty()) {
        val points = doc.drawing.map(view::toView) + listOfNotNull(shown.pointer)
        points.zipWithNext().forEach { (a, b) -> drawLine(accent, a, b, 1.5f * unit) }
        points.dropLast(1).forEach { drawCircle(accent, 3 * unit, it) }
    }
    shown.made?.let { drawRect(accent, view.toView(it).topLeft, view.toView(it).size, style = Stroke(1.5f * unit)) }
    shown.snapped?.let { snapped ->
        snapped.upright?.let { x -> view.toView(Point(x, Length.ZERO)).x.let { drawLine(accent, Offset(it, 0f), Offset(it, size.height), unit) } }
        snapped.level?.let { y -> view.toView(Point(Length.ZERO, y)).y.let { drawLine(accent, Offset(0f, it), Offset(size.width, it), unit) } }
    }
    val chosen = doc.selected
    for (thing in chosen) drawChosen(thing, view, Color(GUIDE), unit)
    // The handles of one object, or of the box round several.
    if (doc.editing == null) handled(doc)?.let { (box, rotation) ->
        if (chosen.size > 1) drawFrame(box, rotation, view, Color(GUIDE), unit)
        drawHandles(box, rotation, view, Color(GUIDE), unit)
    }
    // The size of what is chosen or being made, under it, while it changes.
    (shown.made ?: (chosen.singleOrNull()?.frame ?: handled(doc)?.first)?.takeIf { doc.changing })?.let { frame ->
        drawSize(frame.size, view.toView(Frames.bounds(frame, chosen.singleOrNull()?.rotation ?: 0.0)), art.measurer, label)
    }
    shown.band?.let {
        drawRect(accent.copy(alpha = 0.12f), it.topLeft, it.size)
        drawRect(accent, it.topLeft, it.size, style = Stroke(unit, pathEffect = if (shown.touches) PathEffect.dashPathEffect(floatArrayOf(4 * unit, 3 * unit)) else null))
    }
}

/** [size] in a label under [box]. */
internal fun DrawScope.drawSize(size: com.isycat.dittoprint.model.Size, box: PxRect, measurer: androidx.compose.ui.text.TextMeasurer, label: androidx.compose.ui.text.TextStyle) {
    val unit = 1.dp.toPx()
    val laid = measurer.measure("${mm(size.width)} × ${mm(size.height)} mm", label)
    val corner = Offset(box.center.x - laid.size.width / 2f - 8 * unit, box.bottom + 10 * unit)
    drawRoundRect(Color(GUIDE), corner, PxSize(laid.size.width + 16 * unit, laid.size.height + 6 * unit), CornerRadius(999f))
    drawText(laid, topLeft = corner + Offset(8 * unit, 3 * unit))
}

private fun Length.tenth() = Length((mm * 10).roundToInt() / 10.0)

/** [point] snapped to these lines within [reach]; along a direction where nothing is near, to a tenth of a millimetre. */
private fun SnapLines.placed(point: Point, reach: Length): Pair<Point, SnapLines.Snapped> {
    val (to, snapped) = point(point, reach)
    return Point(if (snapped.upright != null) to.x else to.x.tenth(), if (snapped.level != null) to.y else to.y.tenth()) to snapped
}

/** Millimetres as they are written beside the page: at most two decimals, none where there are none. */
fun mm(length: Length): String {
    val rounded = (length.mm * 100).roundToInt() / 100.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

private fun DrawScope.drawGuides(page: Page, view: PageView, unit: Float) {
    val guide = Color(GUIDE).copy(alpha = 0.55f)
    val content = view.toView(page.contentBox)
    if (page.margins != com.isycat.dittoprint.model.Insets.NONE) drawRect(guide, content.topLeft, content.size, style = Stroke(unit))
    val columns = page.guides.columnEdges(page.contentBox.x, page.contentBox.right)
    if (columns.size > 1) {
        for ((index, column) in columns.withIndex()) {
            if (index > 0) view.toView(Point(column.first, Length.ZERO)).x.let { drawLine(guide, Offset(it, content.top), Offset(it, content.bottom), unit) }
            if (index < columns.lastIndex) view.toView(Point(column.second, Length.ZERO)).x.let { drawLine(guide, Offset(it, content.top), Offset(it, content.bottom), unit) }
        }
    }
    val paper = view.toView(page.bounds)
    for (x in page.guides.vertical) view.toView(Point(x, Length.ZERO)).x.let { drawLine(guide, Offset(it, paper.top), Offset(it, paper.bottom), unit) }
    for (y in page.guides.horizontal) view.toView(Point(Length.ZERO, y)).y.let { drawLine(guide, Offset(paper.left, it), Offset(paper.right, it), unit) }
    if (page.bleed.mm > 0) {
        val bleed = view.toView(page.bleedBox)
        drawRect(Color(BLEED).copy(alpha = 0.7f), bleed.topLeft, bleed.size, style = Stroke(unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * unit, 3 * unit))))
    }
}

private fun gripPlaces(frame: Rect, rotation: Double, view: PageView): List<Pair<Grip, Offset>> =
    Grip.entries.map { it to view.toView(Frames.place(frame, rotation, it)) }

/** Where the handle that turns [frame] stands: out from the middle of its top side. */
private fun turnPlace(frame: Rect, rotation: Double, view: PageView, out: Float): Offset =
    view.toView(Frames.turn(Point(frame.centre.x, frame.y - view.length(out)), frame.centre, rotation))

/** The box that has the handles, and how it is turned: that of the one chosen object, or the one round several. Null where nothing is chosen. */
private fun handled(doc: PrintDoc): Pair<Rect, Double>? {
    val chosen = doc.selected
    chosen.singleOrNull()?.let { return it.frame to it.rotation }
    return Rect.around(chosen.map { Frames.bounds(it.frame, it.rotation) })?.let { it to 0.0 }
}

/** What a press on a handle takes hold of: the [grip] it sizes by, or null for the handle that turns. */
private class Handle(val grip: Grip?, val rotation: Double)

private fun handleAt(doc: PrintDoc, at: Offset, slack: Float): Handle? {
    if (doc.tool != ToolKind.SELECT || doc.editing != null) return null
    val view = doc.pageView
    val (box, rotation) = handled(doc) ?: return null
    if ((turnPlace(box, rotation, view, slack * 6) - at).getDistance() <= slack * 2) return Handle(null, rotation)
    return gripPlaces(box, rotation, view).firstOrNull { (it.second - at).getDistance() <= slack * 2 }?.let { Handle(it.first, rotation) }
}

private fun DrawScope.drawFrame(frame: Rect, rotation: Double, view: PageView, accent: Color, unit: Float) {
    val box = view.toView(frame)
    rotate(rotation.toFloat(), box.center) { drawRect(accent, box.topLeft, box.size, style = Stroke(1.5f * unit)) }
}

private fun DrawScope.drawChosen(thing: PrintObject, view: PageView, accent: Color, unit: Float) = drawFrame(thing.frame, thing.rotation, view, accent, unit)

private fun DrawScope.drawHandles(frame: Rect, rotation: Double, view: PageView, accent: Color, unit: Float) {
    val turn = turnPlace(frame, rotation, view, 24 * unit)
    drawLine(accent, view.toView(Frames.place(frame, rotation, Grip.TOP)), turn, unit)
    drawCircle(Color.White, 5 * unit, turn)
    drawCircle(accent, 5 * unit, turn, style = Stroke(1.5f * unit))
    for ((_, at) in gripPlaces(frame, rotation, view)) {
        rotate(rotation.toFloat(), at) {
            drawRect(Color.White, at - Offset(4 * unit, 4 * unit), PxSize(8 * unit, 8 * unit))
            drawRect(accent, at - Offset(4 * unit, 4 * unit), PxSize(8 * unit, 8 * unit), style = Stroke(1.5f * unit))
        }
    }
}

/** What the pointer over [at] would do to the objects of the page, as its shape says it. */
internal fun cursorAt(doc: PrintDoc, at: Offset, slack: Float): Cursor {
    if (doc.tool == ToolKind.TEXT) return Cursor.TEXT
    if (doc.tool != ToolKind.SELECT || doc.continuing != null) return Cursor.CROSS
    handleAt(doc, at, slack)?.let { return if (it.grip == null) Cursor.TURN else sizing(it.grip, it.rotation) }
    return if (topAt(doc, at, slack) != null || doc.cropped != null && Frames.hit(doc.cropped!!, doc.pageView.toPage(at), doc.pageView.length(slack))) Cursor.MOVE else Cursor.ARROW
}

/** A right press at [at]: it chooses the object or the panel under it where that is not chosen, for its menu, and cancels nothing. */
internal fun rightPressed(doc: PrintDoc, at: Offset, slack: Float) {
    val under = topAt(doc, at, slack)
    val point = doc.pageView.toPage(at)
    doc.menuAt = point
    val panel = if (under != null) null else doc.document.pattern()?.panels?.lastOrNull { within(point, it.corners) }
    when {
        under != null -> {
            if (under.id !in doc.selection) doc.selection = setOf(under.id)
            doc.menuOn = MenuOn.OBJECT
        }
        panel != null -> {
            doc.selection = emptySet()
            doc.fold = null
            doc.panel = panel.id
            doc.menuOn = MenuOn.PANEL
        }
        else -> doc.menuOn = MenuOn.GROUND
    }
}

/** What a move snaps to: the lines of the page, and on a sheet the edges and middles of its cells too. */
private fun PrintDoc.snapLines(moved: Set<String>): SnapLines {
    val lines = SnapLines.of(page, moved)
    val cells = if (document.kind == com.isycat.dittoprint.model.DocumentKind.SHEET) document.grid?.cells(document.sheet).orEmpty() else return lines
    return SnapLines((lines.upright + cells.flatMap { listOf(it.x, it.centre.x, it.right) }).distinct(), (lines.level + cells.flatMap { listOf(it.y, it.centre.y, it.bottom) }).distinct())
}

/** The frontmost object under [at] that can be chosen: shown, and on a layer that is shown and not locked. */
internal fun topAt(doc: PrintDoc, at: Offset, slack: Float, wanted: (PrintObject) -> Boolean = { true }): PrintObject? {
    val point = doc.pageView.toPage(at)
    val reach = doc.pageView.length(slack)
    val layers = doc.document.layers
    return layers.firstNotNullOfOrNull { layer ->
        if (!layer.visible || layer.locked) null
        else doc.page.objects.firstOrNull { it.layer == layer.id && it.visible && wanted(it) && Frames.hit(it, point, reach) }
    }
}

private fun pressed(doc: PrintDoc, event: PointerEvent, at: Offset, twice: Boolean, slack: Float): Gesture? {
    val view = doc.pageView
    val ctrl = event.keyboardModifiers.isCtrlPressed
    val shift = event.keyboardModifiers.isShiftPressed
    val point = view.toPage(at)
    if (doc.editing != null) doc.endTyping()
    when (doc.tool) {
        ToolKind.SELECT -> {
            handleAt(doc, at, slack)?.let { handle ->
                val lines = doc.snapLines(doc.selection)
                doc.selected.singleOrNull()?.let { one ->
                    return if (handle.grip == null) Gesture.Turn(one, Frames.angle(one.frame.centre, point) - one.rotation) else Gesture.Size(one, handle.grip, lines)
                }
                val box = handled(doc)!!.first
                return if (handle.grip == null) Gesture.TurnAll(doc.selected, box.centre, Frames.angle(box.centre, point)) else Gesture.SizeAll(doc.selected, box, handle.grip, lines)
            }
            // A press on the picture that is cropped takes hold of the picture, whatever lies over it.
            doc.cropped?.let { if (Frames.hit(it, point, view.length(slack))) return Gesture.Move(at, null, doc.snapLines(emptySet())) }
            val under = topAt(doc, at, slack)
            doc.continuing?.let { from ->
                // The press names the frame the text goes on in; a press on anything else puts the tool away.
                doc.continuing = null
                // A text frame under a cut line or another object is still the one meant.
                val into = topAt(doc, at, slack) { it is TextFrame && it.id != from } as? TextFrame
                if (into != null) {
                    doc.continueIn(from, into)
                    return null
                }
            }
            if (under == null) {
                if (!shift && !ctrl) doc.selection = emptySet()
                val pattern = doc.document.pattern()
                doc.fold = pattern?.foldAt(point, view.length(slack * 1.5f))
                doc.panel = if (doc.fold != null) null else pattern?.panels?.lastOrNull { within(point, it.corners) }?.id
                return Gesture.Band(at, doc.selection)
            }
            if (twice && under is TextFrame) {
                doc.editText(under)
                return null
            }
            doc.selection = when {
                ctrl && under.id in doc.selection -> doc.selection - doc.page.withGroups(setOf(under.id))
                ctrl || shift -> doc.selection + under.id
                under.id in doc.selection -> doc.selection
                else -> setOf(under.id)
            }
            if (under.id !in doc.selection) return null
            val bounds = Rect.around(doc.selected.map { Frames.bounds(it.frame, it.rotation) })
            return Gesture.Move(at, bounds, doc.snapLines(doc.selection))
        }
        ToolKind.PATH, ToolKind.CUT_LINE, ToolKind.CREASE, ToolKind.PERFORATION, ToolKind.GLUE -> {
            val lines = doc.snapLines(emptySet())
            val placed = lines.placed(point, view.length(slack * 1.5f)).first
            val first = doc.drawing.firstOrNull()
            when {
                // A press on the first point closes the line; a second press in one place ends it there.
                first != null && doc.drawing.size > 2 && (view.toView(first) - at).getDistance() <= slack * 2 -> doc.finishLine(closed = true)
                twice && doc.drawing.size >= 2 -> doc.finishLine(closed = false)
                else -> doc.drawing = doc.drawing + placed
            }
            return null
        }
        else -> {
            val lines = doc.snapLines(emptySet())
            return Gesture.Make(doc.tool, lines.placed(point, view.length(slack * 1.5f)).first, lines)
        }
    }
}

private fun dragged(doc: PrintDoc, gesture: Gesture, event: PointerEvent, at: Offset, slack: Float, lift: Float, shown: Shown) {
    val view = doc.pageView
    val shift = event.keyboardModifiers.isShiftPressed
    val reach = view.length(slack * 1.5f)
    when (gesture) {
        is Gesture.Pan -> {
            doc.view.pan(at - gesture.last)
            gesture.last = at
        }
        is Gesture.Band -> {
            val band = PxRect(minOf(gesture.from.x, at.x), minOf(gesture.from.y, at.y), maxOf(gesture.from.x, at.x), maxOf(gesture.from.y, at.y))
            shown.band = band
            // Drawn to the right it takes what is inside it, to the left all it touches.
            shown.touches = at.x < gesture.from.x
            val from = view.toPage(band.topLeft)
            val to = view.toPage(band.bottomRight)
            val box = Rect(from.x, from.y, to.x - from.x, to.y - from.y)
            val layers = doc.document.layers.filter { it.visible && !it.locked }.map { it.id }.toSet()
            doc.selection = gesture.kept + doc.page.objects.filter { it.visible && it.layer in layers && taken(Frames.bounds(it.frame, it.rotation), box, shown.touches) }.map { it.id }
        }
        is Gesture.Move -> {
            val by = at - gesture.from
            if (!gesture.moved && by.getDistance() < lift) return
            gesture.moved = true
            var dx = view.length(by.x)
            var dy = view.length(by.y)
            // Shift keeps the move along one direction.
            if (shift) if (abs(by.x) > abs(by.y)) dy = Length.ZERO else dx = Length.ZERO
            val snapped = gesture.bounds?.let { gesture.lines.move(it, dx, dy, reach) }
            shown.snapped = snapped
            // Where nothing was snapped to, a move goes in tenths of a millimetre.
            val x = if (snapped?.upright != null) snapped.dx else dx.tenth()
            val y = if (snapped?.level != null) snapped.dy else dy.tenth()
            doc.changing = true
            if (doc.cropped != null) doc.liveSelected { (it as? Picture)?.slid(dx, dy, it.pixelWidth, it.pixelHeight) ?: it }
            else doc.liveSelected { it.placed(it.frame.movedBy(x, y)) }
        }
        is Gesture.Size -> {
            val (to, snapped) = if (gesture.thing.rotation == 0.0) gesture.lines.placed(view.toPage(at), reach) else view.toPage(at) to null
            shown.snapped = snapped
            doc.changing = true
            val cropped = doc.cropped != null
            val frame = Frames.resized(gesture.thing.frame, gesture.thing.rotation, gesture.grip, to, keepShape = shift || (gesture.thing is Picture && !cropped))
            // A cropped picture stays where it is while its frame is sized.
            if (cropped) doc.liveSelected { (it as? Picture)?.reframed(frame, it.pixelWidth, it.pixelHeight) ?: it }
            else doc.liveSelected { it.placed(frame) }
        }
        is Gesture.Turn -> {
            var angle = Frames.angle(gesture.thing.frame.centre, view.toPage(at)) - gesture.from
            if (shift) angle = (angle / 15).roundToInt() * 15.0
            angle = ((angle % 360) + 360) % 360
            doc.changing = true
            doc.liveSelected { it.placed(it.frame, (angle * 10).roundToInt() / 10.0) }
        }
        is Gesture.SizeAll -> {
            val (to, snapped) = gesture.lines.placed(view.toPage(at), reach)
            shown.snapped = snapped
            doc.changing = true
            // Pictures and turned objects keep their shape, so all of them do.
            val keeps = shift || gesture.things.any { it is Picture || it.rotation != 0.0 }
            val sized = Frames.scaled(gesture.things, gesture.box, Frames.resized(gesture.box, 0.0, gesture.grip, to, keepShape = keeps)).associateBy { it.id }
            doc.liveSelected { sized[it.id] ?: it }
        }
        is Gesture.TurnAll -> {
            var angle = Frames.angle(gesture.centre, view.toPage(at)) - gesture.from
            if (shift) angle = (angle / 15).roundToInt() * 15.0
            angle = (angle * 10).roundToInt() / 10.0
            val turned = gesture.things.associate { it.id to Frames.turned(it, gesture.centre, angle) }
            doc.liveSelected { turned[it.id] ?: it }
        }
        is Gesture.Make -> {
            val (to, snapped) = gesture.lines.placed(view.toPage(at), reach)
            shown.snapped = snapped
            var width = to.x - gesture.from.x
            var height = to.y - gesture.from.y
            // Shift makes it as wide as it is high.
            if (shift) {
                val side = maxOf(abs(width.mm), abs(height.mm))
                width = Length(if (width.mm < 0) -side else side)
                height = Length(if (height.mm < 0) -side else side)
            }
            shown.made = Rect(
                if (width.mm < 0) gesture.from.x + width else gesture.from.x, if (height.mm < 0) gesture.from.y + height else gesture.from.y,
                Length(abs(width.mm)), Length(abs(height.mm)),
            )
        }
    }
}

private fun released(doc: PrintDoc, gesture: Gesture, shown: Shown) {
    val what = doc.selected.singleOrNull()?.name ?: "${doc.selection.size} objects"
    when (gesture) {
        is Gesture.Move -> if (gesture.moved) if (doc.cropped != null) doc.keep("Move $what in its frame") else doc.keepMove("Move $what")
        is Gesture.SizeAll -> doc.keep("Resize $what")
        is Gesture.TurnAll -> doc.keep("Rotate $what")
        is Gesture.Size -> doc.keep(if (doc.cropped != null) "Crop $what" else "Resize $what")
        is Gesture.Turn -> doc.keep("Rotate $what")
        is Gesture.Make -> {
            val frame = shown.made
            // A press without a drag places text at its usual size; other shapes need their second corner.
            when {
                frame != null && frame.width.mm >= 1 && frame.height.mm >= 1 -> doc.make(gesture.tool, frame)
                gesture.tool == ToolKind.TEXT -> doc.make(gesture.tool, Rect(gesture.from.x, gesture.from.y, Length(80.0), Length(20.0)))
            }
        }
        is Gesture.Band, is Gesture.Pan -> {}
    }
    doc.changing = false
    shown.clear()
}

/** Whether the box [by] takes a thing in [box]: all of it is inside, or any of it where the box takes what it [touches]. */
internal fun taken(box: Rect, by: Rect, touches: Boolean): Boolean =
    if (touches) box.intersects(by) else box.x >= by.x && box.y >= by.y && box.right <= by.right && box.bottom <= by.bottom

/** Makes what [tool] draws in [frame] as one undo step, chooses it and puts the tool away. */
fun PrintDoc.make(tool: ToolKind, frame: Rect) {
    val on = pageId
    val layer = (document.layerFor(LayerRole.COLOR) ?: document.layers.first()).id
    var made: String? = null
    edit("Add ${tool.label.lowercase()}") { before ->
        val name = before.freeName(on, tool.label)
        before.adding(on) { id ->
            made = id
            when (tool) {
                ToolKind.TEXT -> TextFrame(id, name, layer, frame)
                ToolKind.PICTURE -> Picture(id, name, layer, frame)
                ToolKind.CODE -> com.isycat.dittoprint.model.Code(id, name, layer, frame)
                ToolKind.ELLIPSE -> Shape(id, name, layer, frame, kind = ShapeKind.ELLIPSE)
                ToolKind.POLYGON -> Shape(id, name, layer, frame, kind = ShapeKind.POLYGON, sides = 6)
                ToolKind.ROUNDED_RECTANGLE -> Shape(id, name, layer, frame, kind = ShapeKind.ROUNDED_RECTANGLE, cornerRadius = Length(3.0))
                else -> Shape(id, name, layer, frame)
            }
        }?.first ?: before
    }
    this.tool = ToolKind.SELECT
    made?.let {
        selection = setOf(it)
        if (tool == ToolKind.TEXT) editing = it
    }
}

/** The role of the layer a line tool draws on, or null for the path tool, which draws on the artwork. */
private fun ToolKind.lineRole(): LayerRole? = when (this) {
    ToolKind.CUT_LINE -> LayerRole.CUT
    ToolKind.CREASE -> LayerRole.VALLEY_FOLD
    ToolKind.PERFORATION -> LayerRole.PERFORATION
    ToolKind.GLUE -> LayerRole.GLUE
    else -> null
}

/** Keeps the line being drawn as an object, one undo step, on the layer of the tool's role, which is added if the document has none. */
fun PrintDoc.finishLine(closed: Boolean) {
    val points = drawing
    val drawn = tool
    drawing = emptyList()
    if (points.size < 2) return
    val left = points.minOf { it.x }
    val top = points.minOf { it.y }
    val frame = Rect(left, top, points.maxOf { it.x } - left, points.maxOf { it.y } - top)
    val unit = points.map {
        com.isycat.dittoprint.model.UnitPoint(
            if (frame.width.mm == 0.0) 0.0 else (it.x - left).mm / frame.width.mm, if (frame.height.mm == 0.0) 0.0 else (it.y - top).mm / frame.height.mm,
        )
    }
    val on = pageId
    val role = drawn.lineRole()
    var made: String? = null
    edit("Add ${drawn.label.lowercase()}") { before ->
        var doc = before
        val layer = if (role == null) doc.layerFor(LayerRole.COLOR) ?: doc.layers.first() else doc.layerFor(role) ?: run {
            val added = com.isycat.dittoprint.model.Layer("layer-${doc.nextId}", if (role == LayerRole.VALLEY_FOLD) "Crease" else role.label, role)
            doc = doc.copy(layers = listOf(added) + doc.layers, nextId = doc.nextId + 1)
            added
        }
        doc.adding(on) { id ->
            made = id
            PathLine(id, doc.freeName(on, drawn.label), layer.id, frame, points = unit, closed = closed)
        }?.first ?: before
    }
    tool = ToolKind.SELECT
    made?.let { selection = setOf(it) }
}

/** Ends typing in a text frame: what was typed since it began is one undo step. */
fun PrintDoc.endTyping() {
    keepTyped()
    editing = null
}

/** The text of the frame being typed in, as a field that lies on the frame. */
@Composable
internal fun TypedText(doc: PrintDoc, art: PageArt) {
    val frame = doc.page.find(doc.editing ?: return) as? TextFrame ?: return
    val view = doc.pageView
    val box = view.toView(frame.frame)
    val density = LocalDensity.current
    val focus = remember(frame.id) { FocusRequester() }
    var value by remember(frame.id) { mutableStateOf(TextFieldValue(frame.text, TextRange(0, frame.text.length))) }
    if (value.text != frame.text) value = value.copy(text = frame.text)
    val style = textStyle(frame, view.scale, art, density)
    val inset = (frame.inset.mm * view.scale).toFloat()
    BasicTextField(
        value,
        { typed ->
            value = typed
            doc.typedAt = typed.selection.min..typed.selection.max
            if (typed.text != frame.text) {
                val id = frame.id
                val on = doc.pageId
                doc.type { it.withObject(on, id) { thing -> (thing as TextFrame).copy(text = typed.text) } }
            }
        },
        Modifier
            .offset { IntOffset((box.left + inset).roundToInt(), (box.top + inset).roundToInt()) }
            .size(with(density) { (box.width - inset * 2).toDp() }, with(density) { (box.height - inset * 2).toDp() })
            .rotate(frame.rotation.toFloat())
            .focusRequester(focus),
        textStyle = style,
        cursorBrush = SolidColor(Color(0xFF7A4DF0)),
    )
    LaunchedEffect(frame.id) { focus.requestFocus() }
}
