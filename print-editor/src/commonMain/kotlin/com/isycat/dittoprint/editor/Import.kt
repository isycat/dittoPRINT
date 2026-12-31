package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Popover
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.roundToInt
import com.isycat.dittoprint.model.LineStyle
import com.isycat.compose.ditto.Part
import com.isycat.compose.ditto.PairField
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.NoticeBar
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.pressable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.isycat.compose.ditto.ActionBar
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Tool
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.PageButton
import com.isycat.compose.ditto.PanelArea
import com.isycat.compose.ditto.PanelPlaces
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SampleButton
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.StatusLine
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tone
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.unit.IntSize
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.SecondView
import com.isycat.compose.ditto.ViewEye
import com.isycat.dittoprint.model.FoldPattern
import com.isycat.dittoprint.model.FoldTrace
import com.isycat.dittoprint.model.FoldWay
import com.isycat.dittoprint.model.TraceLine
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.read.Gaps
import com.isycat.dittoprint.read.Guess
import com.isycat.dittoprint.read.SavedRoles
import com.isycat.dittoprint.read.gaps
import com.isycat.dittoprint.read.joined
import com.isycat.compose.ditto.Field
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.read.DrawnLine
import com.isycat.dittoprint.read.Drawing
import com.isycat.dittoprint.read.LineUse
import com.isycat.dittoprint.read.toDocument
import com.isycat.editormodule.extension.DocumentContext
import toolkit.files.FilePath

/** The drawings whose lines can be brought into a print document. */
internal val DRAWINGS = listOf("svg", "dxf")

/** The drawing in [file], to be brought into a new document beside it. The drawing itself is never written over. */
internal suspend fun openedDrawing(context: DocumentContext, file: FilePath): PrintDoc {
    val drawing = Drawing.read(file.name, context.files.read(file).decodeToString())
    return PrintDoc(context, file.sibling("${file.nameWithoutExtension}.${com.isycat.dittoprint.model.PrintFormat.EXTENSION}"), PrintDocument.blankPage(), untitled = true, importing = Importing(file.name, drawing))
}

/** The units a drawing's numbers can be read in, each in millimetres. */
private val UNITS = linkedMapOf("mm" to 1.0, "cm" to 10.0, "in" to 25.4, "pt" to 25.4 / 72, "px" to 25.4 / 96)

/** A drawing on its way into a document: what its lines are to be used for. */
class Importing(val name: String, val read: Drawing) {
    /** Whether the lines are grouped by the colour they have in the file, and not by their layer there: at first where only the colours tell them apart. */
    var byColour by mutableStateOf(read.lines.map { it.layer }.distinct().size == 1 && read.lines.map { it.rgb }.distinct().size > 1)
    var scale by mutableStateOf(1.0)
    private var uses by mutableStateOf(emptyMap<String, LineUse>())

    /** The lines that are chosen, by their place in the file. */
    var chosen by mutableStateOf(emptySet<Int>())

    /** The use a line was given by itself, which goes before its group's. */
    private var own by mutableStateOf(emptyMap<Int, LineUse>())
    var hidden by mutableStateOf(emptySet<String>())
    var withoutDoubles by mutableStateOf(false)

    /** Whether the gaps between cut lines were closed. */
    var joined by mutableStateOf(false)

    /** The unit the file's numbers are read in, where that is not the one the file names. */
    var units: String? by mutableStateOf(null)

    /** The angle each fold line folds to, in degrees, where it is not the 90 a fold has until it is given another. */
    private var angles by mutableStateOf(emptyMap<Int, Double>())

    fun angleOf(index: Int): Double = angles[index] ?: 90.0

    /** Folds the chosen fold lines to [angle] degrees. */
    fun setChosenAngle(angle: Double) {
        angles = angles + chosen.filter { useOf(it)?.way != null }.associateWith { angle }
    }

    /** Where the drawing lies in the view. */
    val view = PageView()

    /** How the folded drawing is looked at, and where its small view stands. */
    val folded = FoldedLook()

    /** What the cut and fold lines fold into; null where they bound nothing. */
    val pattern: FoldPattern? by derivedStateOf {
        val twice = if (withoutDoubles) read.doubles().toSet() else emptySet()
        val lines = drawing.lines.mapIndexedNotNull { index, line ->
            val use = useOf(index) ?: return@mapIndexedNotNull null
            if (left(index, twice) || (use != LineUse.CUT && use.way == null)) null else TraceLine(line.points, line.closed, use.way, angleOf(index))
        }
        FoldTrace.pattern(lines)
    }

    /** The name the roles are kept under when the drawing is imported. Blank keeps none. */
    var saveAs by mutableStateOf("")

    /** The lines a cutter follows, among which gaps matter. */
    private fun cuts(): Set<Int> = read.lines.indices.filter { useOf(it) == LineUse.CUT && group(read.lines[it]) !in hidden }.toSet()

    /** How much larger the drawing is in the chosen unit than in the file's. */
    private val unitScale: Double get() = units?.let { (UNITS[it] ?: 1.0) / (UNITS[read.units] ?: 1.0) } ?: 1.0

    /** The gaps between the cut lines, as wide as they are in the drawing as it will be imported. None once they are joined. */
    val gaps: Gaps get() = if (joined) Gaps(0, Length.ZERO) else found(cuts()).first.let { found ->
        val by = scale * unitScale
        found.copy(widest = found.widest * by, places = found.places.map { Point(it.x * by, it.y * by) })
    }

    val drawing: Drawing get() = (if (joined) found(cuts()).second else read).scaled(scale * unitScale)

    // The search compares every end with every other, so its answer is kept until the cut lines change.
    private var searched: Set<Int>? = null
    private var answer = Gaps(0, Length.ZERO) to read

    /** The gaps among the lines [cuts] and the drawing with them closed. */
    private fun found(cuts: Set<Int>): Pair<Gaps, Drawing> {
        if (cuts != searched) {
            answer = read.gaps(cuts) to read.joined(cuts)
            searched = cuts
        }
        return answer
    }

    /** Keeps the role of every group under the name typed for them, for later drawings. */
    fun remember() {
        val name = saveAs.trim()
        val kept = groups.mapNotNull { (group, _) -> use(group)?.let { key(group) to it } }.toMap()
        if (name.isNotEmpty() && kept.isNotEmpty()) PrintPrefs.keepImportRoles(SavedRoles(name, kept))
    }

    fun group(line: DrawnLine): String = if (byColour) line.rgb?.let { Ink(it).hex } ?: "No colour" else line.layer

    /** The groups in the order the file has them, each with its lines. */
    val groups: List<Pair<String, List<DrawnLine>>> get() = read.lines.groupBy(::group).toList()

    /** What the lines of [group] are used for: what was chosen, else what its name or colour gives away; null where neither says. */
    fun use(group: String): LineUse? = uses[key(group)] ?: guessed(group)?.use

    /** What gives the use of [group] away: roles kept from an earlier import, the latest first, else its name or colour. */
    fun guessed(group: String): Guess? {
        PrintPrefs.importRoles.asReversed().firstNotNullOfOrNull { set -> set.uses[key(group)]?.let { Guess(it, "Saved roles “${set.name}”") } }?.let { return it }
        return read.lines.firstOrNull { group(it) == group }?.let { Drawing.guess(if (byColour) "" else it.layer, it.rgb) }
    }

    fun set(group: String, use: LineUse) {
        uses = uses + (key(group) to use)
    }

    private fun key(group: String) = (if (byColour) "colour/" else "layer/") + group

    /** What the line at [index] is used for: its own use, else its group's. */
    fun useOf(index: Int): LineUse? = own[index] ?: use(group(read.lines[index]))

    /** Gives the chosen lines [use]. */
    fun setChosen(use: LineUse) {
        own = own + chosen.associateWith { use }
    }

    /** Whether [group]'s lines are the chosen ones. */
    fun isChosen(group: String): Boolean = chosen.isNotEmpty() && chosen == linesOf(group)

    /** Chooses the lines of [group], or none where they are chosen. */
    fun choose(group: String) {
        chosen = if (isChosen(group)) emptySet() else linesOf(group)
    }

    private fun linesOf(group: String): Set<Int> = read.lines.indices.filter { group(read.lines[it]) == group }.toSet()

    /** Chooses every line of the groups the chosen lines are in, or only [keep] of them again. */
    fun wholeGroups(on: Boolean, keep: Int?) {
        val groups = chosen.map { group(read.lines[it]) }.toSet()
        chosen = if (on) read.lines.indices.filter { group(read.lines[it]) in groups }.toSet() else setOfNotNull(keep ?: chosen.minOrNull())
    }

    /** Whether the chosen lines are all the lines of their groups. */
    val wholeGroups: Boolean
        get() = chosen.isNotEmpty() && chosen.map { group(read.lines[it]) }.toSet().let { groups -> read.lines.indices.count { group(read.lines[it]) in groups } == chosen.size }

    /** The groups in which a line has no use yet. */
    fun unset(): List<String> = read.lines.indices.filter { useOf(it) == null }.map { group(read.lines[it]) }.distinct()

    /** How many lines lie on top of another. */
    val doubles: Int get() = read.doubles().size

    private fun left(index: Int, twice: Set<Int>) = index in twice || group(read.lines[index]) in hidden

    /** The lines that go into the document. */
    fun kept(): List<Pair<DrawnLine, LineUse>> {
        val twice = if (withoutDoubles) read.doubles().toSet() else emptySet()
        return read.lines.mapIndexedNotNull { index, line ->
            val use = useOf(index) ?: return@mapIndexedNotNull null
            if (left(index, twice) || use == LineUse.IGNORE) null else line to use
        }
    }

    fun document(): PrintDocument {
        val twice = if (withoutDoubles) read.doubles().toSet() else emptySet()
        return drawing.toDocument(read.lines.indices.map { index -> if (left(index, twice)) LineUse.IGNORE else useOf(index) ?: LineUse.IGNORE })
    }
}

private fun LineUse.color(): Color = when (this) {
    LineUse.ARTWORK -> Color(0xFFECEBF5)
    LineUse.IGNORE -> Color(0xFF6E6C85)
    else -> Ink(role!!.rgb).color()
}

/** The grid behind a drawing of [scale] pixels to the millimetre with its corner at [origin]: a line every 10 mm, a brighter one every 100. */
private fun DrawScope.drawBackdrop(origin: Offset, scale: Float) {
    val step = (if (scale * 10 >= 8.dp.toPx()) 10 else 100) * scale
    if (step < 8.dp.toPx()) return
    fun ink(at: Int) = if (step > scale * 50 || at % 10 == 0) Color(0x24FFFFFF) else Color(0x0DFFFFFF)
    for (at in (-origin.x / step).toInt()..((size.width - origin.x) / step).toInt()) drawLine(ink(at), Offset(origin.x + at * step, 0f), Offset(origin.x + at * step, size.height), 1.dp.toPx())
    for (at in (-origin.y / step).toInt()..((size.height - origin.y) / step).toInt()) drawLine(ink(at), Offset(0f, origin.y + at * step), Offset(size.width, origin.y + at * step), 1.dp.toPx())
}

/** The lines of [drawing] as they will be used, where [view] has them, or as large as fits: the chosen ones marked, and a ring at each gap between cut lines. */
private fun DrawScope.drawImport(state: Importing, drawing: Drawing, view: PageView? = null) {
    if (view?.fitted == false) return
    val by = view?.scale ?: minOf(size.width / drawing.size.width.mm.toFloat(), size.height / drawing.size.height.mm.toFloat())
    val origin = view?.origin ?: Offset((size.width - drawing.size.width.mm.toFloat() * by) / 2, (size.height - drawing.size.height.mm.toFloat() * by) / 2)
    fun at(point: Point) = Offset(origin.x + point.x.mm.toFloat() * by, origin.y + point.y.mm.toFloat() * by)
    if (view != null) drawBackdrop(origin, by)
    drawing.lines.forEachIndexed { index, line ->
        if (state.group(state.read.lines[index]) in state.hidden) return@forEachIndexed
        val use = state.useOf(index)
        val path = Path().apply {
            line.points.forEachIndexed { place, point -> at(point).let { if (place == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            if (line.closed) close()
        }
        if (index in state.chosen) drawPath(path, CHOSEN, style = Stroke(4.dp.toPx()))
        else drawPath(path, use?.color() ?: Color(0xFF8E8BA8), style = use?.role?.takeIf { it.line }?.let { roleStroke(Layer("", "", it)) } ?: Stroke(1.5.dp.toPx()))
    }
    for (gap in state.gaps.places) drawCircle(GAP, 9.dp.toPx(), at(gap), style = Stroke(2.dp.toPx()))
}

/** The colours of a chosen line, and of the ring round a gap. */
private val CHOSEN = Color(0xFFBCB1F1)
private val GAP = Color(0xFFF2C94C)

private val importPlaces = KeptPlaces("import") { saved ->
    PanelPlaces(listOf("import-groups"), listOf("import-lines", "import-size", "import-problems", "import-remember"), emptySet(), mapOf(Edge.Left to 320.dp, Edge.Right to 308.dp), saved)
}

/** Chooses the line within [reach] pixels of [at]; with Shift or Ctrl it is added or taken away. */
private fun choose(state: Importing, event: PointerEvent, at: Offset, reach: Float) {
    val lines = state.drawing.lines
    val point = state.view.toPage(at)
    val near = lines.indices.filter { state.group(state.read.lines[it]) !in state.hidden }
        .map { it to lines[it].distanceTo(point.x.mm, point.y.mm) }.filter { it.second <= state.view.length(reach).mm }.minByOrNull { it.second }?.first
    val more = event.keyboardModifiers.isShiftPressed || event.keyboardModifiers.isCtrlPressed
    state.chosen = when {
        near == null -> if (more) state.chosen else emptySet()
        more -> if (near in state.chosen) state.chosen - near else state.chosen + near
        else -> setOf(near)
    }
}

/** A finger on an import: a tap chooses a line by [tap], and nothing is dragged. */
private class LineTouch(private val tap: (PointerEvent, Offset) -> Unit) : Touched {
    override fun atOnce(at: Offset) = false
    override fun lifts(at: Offset) = false
    override fun press(event: PointerEvent, at: Offset, twice: Boolean) = tap(event, at)
    override fun lifted(event: PointerEvent, at: Offset) = Unit
    override fun drag(event: PointerEvent, at: Offset) = Unit
    override fun release() = Unit
    override fun cancel() = Unit
}

/** The drawing with its lines as they will be used, the list of its groups at the left, its size and problems at the right. */
@Composable
fun ImportEditor(doc: PrintDoc, state: Importing, modifier: Modifier = Modifier) {
    val places = importPlaces.panels
    importPlaces.Keeps()
    val groups = state.groups
    val unset = state.unset()
    val bar = importPlaces.bar
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val kept = state.kept().size
    val drawing = state.drawing
    val density = LocalDensity.current
    val view = state.view
    view.fullSize = 96f / 25.4f * density.density
    fun fit() = view.room?.let { view.fit(drawing.size, it) }
    var extent by remember(doc) { mutableStateOf(IntSize.Zero) }
    val panels = listOfNotNull(
        PanelSpec("import-groups", if (state.byColour) "Colours (${groups.size})" else "Layers (${groups.size})") { GroupsPanel(state, groups) },
        if (state.chosen.isEmpty()) null else PanelSpec("import-lines", "Selected lines (${state.chosen.size})") { ChosenLinesPanel(state) },
        PanelSpec("import-size", "Size") { ImportSizePanel(state, drawing) },
        problems(state, unset).takeIf { it > 0 }?.let { count -> PanelSpec("import-problems", "Problems ($count)") { ImportProblems(state, unset) } },
        PanelSpec("import-remember", "Remember") { RememberPanel(state) },
    )
    // The columns as wide as they are now, or none.
    val keys = panels.map { it.key }
    val narrow = extent != IntSize.Zero && with(density) { extent.width.toDp() } < NARROW
    if (extent != IntSize.Zero) importPlaces.Fits(narrow)
    val leftColumn = if (places.docked(Edge.Left, keys)) places.width(Edge.Left) + COLUMN else 0.dp
    val rightColumn = if (places.docked(Edge.Right, keys)) places.width(Edge.Right) + COLUMN else 0.dp
    val (pageLeft, pageRight) = importPlaces.room.beside(leftColumn, rightColumn, narrow)
    // Between the panels, and beside the small view where that leaves room enough.
    val clear = if (state.folded.second && state.pattern != null) with(density) { state.folded.wide.toDp() } + COLUMN else 0.dp
    LaunchedEffect(drawing.size, extent, clear, pageLeft, pageRight) {
        if (extent == IntSize.Zero) return@LaunchedEffect
        view.room = with(density) {
            val left = (pageLeft + 16.dp).toPx()
            val right = extent.width - (pageRight + 16.dp).toPx()
            val beside = right - clear.toPx()
            PxRect(left, (if (narrow) MARGIN + PANELS_BUTTON else 48.dp).toPx(), if (beside - left >= 240.dp.toPx()) beside else right, extent.height - 96.dp.toPx())
        }
        if (!view.fitted || view.whole) fit()
    }
    Box(
        modifier.fillMaxSize().clipToBounds().viewGround().focusRequester(focus).focusable().onKeyEvent { event ->
            // A role's letter gives it to the chosen lines; Escape lets them go.
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            if (event.isCtrlPressed) return@onKeyEvent view.zoomKey(event) { fit() }
            if (event.key == Key.Escape && state.chosen.isNotEmpty()) {
                state.chosen = emptySet()
                return@onKeyEvent true
            }
            val use = roleKeys[event.key] ?: return@onKeyEvent false
            if (state.chosen.isEmpty()) return@onKeyEvent false
            state.setChosen(use)
            true
        },
    ) {
        val pattern = state.pattern
        val swapped = state.folded.main && pattern != null
        val grid = Ditto.colors
        if (swapped) FoldedCanvas(state.folded) { drawFolded(pattern, false, BARE_BOARD, state.folded, grid = grid, artwork = null) }
        else Canvas(
            Modifier.fillMaxSize().onSizeChanged { extent = it }.inWindow(view).pointerInput(state, drawing) {
                var pan: Offset? = null
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.first().type == PointerType.Touch) continue
                        val at = event.changes.first().position
                        when (event.type) {
                            PointerEventType.Scroll -> view.wheel(event, at, 48.dp.toPx())
                            PointerEventType.Move -> pan?.let {
                                view.pan(at - it)
                                pan = at
                            }
                            PointerEventType.Release -> pan = null
                            PointerEventType.Press -> if (event.buttons.isTertiaryPressed) pan = at
                        }
                        if (event.type != PointerEventType.Press || !event.buttons.isPrimaryPressed) continue
                        choose(state, event, at, 6.dp.toPx())
                        focus.requestFocus()
                    }
                }
            }.pointerInput(state, drawing) {
                touches(view, LineTouch { event, at ->
                    choose(state, event, at, FINGER.toPx())
                    focus.requestFocus()
                })
            },
        ) {
            drawImport(state, drawing, view)
        }
        PanelArea(
            places,
            panels,
            margins = panelMargins(narrow, MARGIN),
        )
        PanelsButton(places, narrow, Modifier.align(if (narrow) Alignment.TopCenter else Alignment.TopStart).padding(start = if (narrow) 0.dp else MARGIN, top = MARGIN))
        StatusLine(
            facts(
                problems(state, unset) > 0,
                unset.firstOrNull()?.let { if (unset.size == 1) "$it has no role yet" else "${unset.size} groups have no role yet" },
                if (state.chosen.isEmpty()) null else if (state.chosen.size == 1) "1 line selected" else "${state.chosen.size} lines selected",
                "${mm(drawing.size.width)} × ${mm(drawing.size.height)} mm", if (swapped || !view.fitted) null else "${view.percent}%",
            ),
            emptyList(), Modifier.align(Alignment.BottomStart), onView = true, bar = bar,
        )
        ActionBar(importTools(state), bar)
        // In the room between the panels and the small view.
        val aside = if (state.folded.second) rightColumn + with(density) { state.folded.wide.toDp() } + COLUMN else rightColumn + MARGIN
        if (swapped) Popover(Modifier.align(Alignment.BottomCenter).padding(start = leftColumn + MARGIN, end = aside, bottom = OVER_BAR).widthIn(max = 300.dp)) { FoldBar(state.folded, Modifier.fillMaxWidth()) }
        if (pattern != null) SecondView(
            state.folded.place, if (swapped) "Flat" else "Folded", Modifier.onSizeChanged { state.folded.wide = it.width }, size = SECOND_SIZE, rests = secondRests(rightColumn),
        ) {
            if (swapped) Canvas(Modifier.fillMaxSize().padding(16.dp)) { drawImport(state, drawing) }
            else FoldedCanvas(state.folded, Modifier.padding(bottom = 36.dp)) { drawFolded(pattern, false, BARE_BOARD, state.folded, fill = SMALL_FILL, artwork = null) }
            if (!swapped) FoldBar(state.folded, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp))
        }
        // Clear of the buttons where no panel stands over them.
        ViewEye(Modifier.align(Alignment.BottomEnd).padding(end = maxOf(rightColumn, 300.dp), bottom = 8.dp), bar = bar) {
            val zooms = if (swapped) emptyList() else listOf(
                com.isycat.compose.ditto.MenuLine,
                MenuItem("Zoom in", keys = "Ctrl+=", onClick = { view.step(closer = true) }), MenuItem("Zoom out", keys = "Ctrl+-", onClick = { view.step(closer = false) }),
                MenuItem("Fit the drawing", keys = "Ctrl+0", onClick = { fit() }),
            )
            listOf(MenuItem(
                "Folded view", checked = state.folded.second && pattern != null, enabled = pattern != null, why = "The cut and fold lines bound nothing yet.",
                onClick = { state.folded.second = !state.folded.second },
            )) + zooms
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(MARGIN), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Button("Cancel", { doc.context.close(doc) })
            PageButton(if (kept == 1) "Import 1 line" else "Import $kept lines", { state.remember(); doc.finishImport(state) }, icon = PrintIcons.Lines, enabled = kept > 0, tip = if (kept > 0) "" else "No line has a role yet.")
        }
    }
}

/** Which way a line of this use folds; null where it is no fold. */
private val LineUse.way: FoldWay? get() = when (this) {
    LineUse.MOUNTAIN -> FoldWay.AWAY
    LineUse.VALLEY -> FoldWay.TOWARDS
    else -> null
}

/** The colour of board with nothing printed on it. */
private val BARE_BOARD = Color(0xFFE9E7F2)

/** How far the point ([x], [y]), in millimetres, is from the line. */
private fun DrawnLine.distanceTo(x: Double, y: Double): Double {
    val all = if (closed) points + points.first() else points
    return all.zipWithNext().minOfOrNull { (a, b) ->
        val dx = b.x.mm - a.x.mm
        val dy = b.y.mm - a.y.mm
        val along = if (dx == 0.0 && dy == 0.0) 0.0 else (((x - a.x.mm) * dx + (y - a.y.mm) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        kotlin.math.hypot(x - (a.x.mm + dx * along), y - (a.y.mm + dy * along))
    } ?: Double.MAX_VALUE
}

private val roleKeys = mapOf(
    Key.C to LineUse.CUT, Key.M to LineUse.MOUNTAIN, Key.V to LineUse.VALLEY, Key.P to LineUse.PERFORATION,
    Key.H to LineUse.HALF_CUT, Key.G to LineUse.GLUE, Key.A to LineUse.ARTWORK, Key.I to LineUse.IGNORE,
)

private fun LineUse.icon() = when (this) {
    LineUse.CUT -> PrintIcons.Cut
    LineUse.MOUNTAIN, LineUse.VALLEY, LineUse.HALF_CUT -> PrintIcons.Crease
    LineUse.PERFORATION -> PrintIcons.Perforation
    LineUse.GLUE -> PrintIcons.Glue
    LineUse.ARTWORK -> PrintIcons.Picture
    LineUse.IGNORE -> DittoIcons.Block
}

/** The roles the chosen lines can be given, choosing the lines alike, and closing the gaps between cut lines. */
private fun importTools(state: Importing): List<List<Tool>> {
    val some = state.chosen.isNotEmpty()
    fun role(use: LineUse) = Tool(use.label, use.icon(), listOf(use.key), enabled = some, why = "Choose lines first.") { state.setChosen(use) }
    val folds = listOf(LineUse.MOUNTAIN, LineUse.VALLEY, LineUse.HALF_CUT, LineUse.PERFORATION).map(::role)
    return listOf(
        listOf(role(LineUse.CUT), Tool(folds.first().name, folds.first().icon, folds.first().keys, enabled = some, why = "Choose lines first.", family = folds, onPick = folds.first().onPick), role(LineUse.GLUE), role(LineUse.ARTWORK), role(LineUse.IGNORE)),
        listOf(
            Tool("Select alike", PrintIcons.WholeGroup, enabled = some && !state.wholeGroups, why = if (some) "Every line of the ${if (state.byColour) "colour" else "layer"} is chosen." else "Choose lines first.") { state.wholeGroups(true, null) },
            Tool("Join lines", PrintIcons.Combine, enabled = state.gaps.lines > 0, why = "No cut line has a gap.") { state.joined = true },
        ),
    )
}

/** The chosen lines: the role they have, each role one press away, and where they come from. */
@Composable
private fun ChosenLinesPanel(state: Importing) {
    val uses = state.chosen.map { state.useOf(it) }.distinct()
    val now = uses.singleOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (pair in LineUse.entries.chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
            for (use in pair) SampleButton(use.label, { state.setChosen(use) }, Modifier.weight(1f), use.key, now == use) { LineSample(use.color(), use.style()) }
        }
    }
    val groups = state.chosen.map { state.group(state.read.lines[it]) }.distinct()
    PropertyRows {
        PropertyRow(if (state.byColour) "In colour" else "In layer") { ReadValue(groups.joinToString(), Modifier.weight(1f)) }
        PropertyRow("Recognised by") { ReadValue(groups.singleOrNull()?.let { state.guessed(it)?.by } ?: "Nothing yet", Modifier.weight(1f)) }
        val folds = state.chosen.filter { state.useOf(it)?.way != null }
        if (folds.isNotEmpty()) PropertyRow("Fold angle") {
            NumberField(
                folds.map { state.angleOf(it) }.distinct().singleOrNull(), { state.setChosenAngle(it) }, "Fold angle", Modifier.weight(1f), Measure.Degrees,
                limits = Limits(0.0, 180.0), decimals = 1,
            )
        }
        SwitchRow("Whole group", state.wholeGroups, { state.wholeGroups(it, null) })
    }
}

/** A short piece of a line in its colour and style. */
@Composable
private fun LineSample(color: Color, style: LineStyle) = Canvas(Modifier.size(14.dp, 10.dp)) {
    val dashes = when (style) {
        LineStyle.SOLID -> null
        LineStyle.DASHED, LineStyle.DASH_DOT -> floatArrayOf(4.dp.toPx(), 2.dp.toPx())
        LineStyle.DOTTED -> floatArrayOf(2.dp.toPx(), 2.dp.toPx())
    }
    drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), pathEffect = dashes?.let { PathEffect.dashPathEffect(it) })
}

private fun LineUse.style() = if (this == LineUse.IGNORE) LineStyle.DOTTED else if (this == LineUse.ARTWORK) LineStyle.SOLID else role!!.style

/** The groups of the file, each with its line, how many lines it has, the role they get and whether they show. */
@Composable
private fun GroupsPanel(state: Importing, groups: List<Pair<String, List<DrawnLine>>>) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        for ((group, lines) in groups) {
            val use = state.use(group)
            val hidden = group in state.hidden
            Row(
                Modifier.fillMaxWidth()
                    .pressable(RoundedCornerShape(8.dp), role = Role.Button, ground = if (state.isChosen(group)) Ditto.colors.secondaryContainer else Color.Transparent) { state.choose(group) }
                    .padding(start = 6.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                LineSample(lines.first().rgb?.let { Ink(it).color() } ?: Color(0xFF8E8BA8), use?.style() ?: LineStyle.SOLID)
                Text(group, Modifier.weight(1f), color = if (hidden) Ditto.colors.onSurfaceVariant else Ditto.colors.onSurface)
                Text("${lines.size}", style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                SelectField(
                    LineUse.entries.map { Option(it, it.label, picture = { LineSample(it.color(), it.style()) }) }, use, { state.set(group, it) }, "Role of $group", Modifier.width(130.dp),
                    placeholder = "Not set", warns = use == null,
                )
                IconButton(if (hidden) DittoIcons.VisibilityOff else DittoIcons.Visibility, if (hidden) "Show $group" else "Hide $group", { state.hidden = if (hidden) state.hidden - group else state.hidden + group }, size = IconSize.Small)
            }
        }
    }
    PropertyRows {
        PropertyRow("Group by") {
            SegmentedChoice(listOf(Choice(false, "Layer"), Choice(true, "Colour")), state.byColour, { state.byColour = it }, Modifier.weight(1f), fill = true)
        }
    }
}

@Composable
private fun ImportSizePanel(state: Importing, drawing: Drawing) {
    PropertyRows {
        PropertyRow("File units") {
            SelectField(UNITS.keys.map { Option(it, it) }, state.units ?: drawing.units, { state.units = it.takeIf { unit -> unit != state.read.units } }, "File units", Modifier.weight(1f))
        }
        PropertyRow("Scale") {
            NumberField(
                state.scale * 100, { state.scale = (it / 100).coerceIn(0.001, 1000.0) }, "Scale", Modifier.weight(1f), Measure.Percent, limits = Limits(1.0, 1000.0, soft = true, fills = false), decimals = 1,
            )
        }
        // A drawing keeps its proportions, so either size sets the scale.
        fun side(now: Length) = Part(now.mm, { value -> if (now.mm > 0) state.scale = (state.scale * value / now.mm).coerceIn(0.001, 1000.0) }, limits = Limits(0.1, 5000.0, soft = true, fills = false))
        PairField("Drawing", "W" to "H", side(drawing.size.width), side(drawing.size.height), unit = Measure.Millimetres, linked = true)
    }
}

/** How many problems the drawing has: groups with no role, cut lines with gaps, lines on top of another. */
private fun problems(state: Importing, unset: List<String>) =
    (if (unset.isEmpty()) 0 else 1) + (if (state.gaps.lines > 0) 1 else 0) + (if (state.doubles > 0 && !state.withoutDoubles) 1 else 0)

/** Keeps the roles for later drawings under the file's name, another kept name, or one that is typed. */
@Composable
private fun RememberPanel(state: Importing) {
    var typing by remember(state) { mutableStateOf(false) }
    PropertyRows {
        PropertyRow("Save roles as") {
            if (typing) Field(state.saveAs, { state.saveAs = it }, "Save roles as", Modifier.weight(1f), placeholder = "Name", live = true)
            else SelectField(
                (listOf("") + state.name.substringBeforeLast('.') + PrintPrefs.importRoles.map { it.name } + state.saveAs).distinct().map { Option(it, it.ifEmpty { "Do not save" }) }, state.saveAs, { state.saveAs = it },
                "Save roles as", Modifier.weight(1f), actions = listOf(MenuItem("Another name…", onClick = { typing = true })),
            )
        }
    }
}

@Composable
private fun ImportProblems(state: Importing, unset: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val gaps = state.gaps
    if (gaps.lines > 0) {
        val wide = "${(gaps.widest.mm * 100).roundToInt() / 100.0} mm"
        NoticeBar(if (gaps.lines == 1) "1 cut line has a gap of $wide." else "${gaps.lines} cut lines have gaps of up to $wide.", tone = Tone.Warning, inPanel = true, actions = listOf(NoticeAction("Join") { state.joined = true }))
    }
    if (unset.isNotEmpty()) NoticeBar(if (unset.size == 1) "${unset[0]} has no role yet. Its lines are left out." else "${unset.size} groups have no role yet. Their lines are left out.", tone = Tone.Warning, inPanel = true)
    if (state.doubles > 0 && !state.withoutDoubles) NoticeBar(
        if (state.doubles == 1) "1 line lies on top of another." else "${state.doubles} lines lie on top of another.", tone = Tone.Warning, inPanel = true, actions = listOf(NoticeAction("Remove") { state.withoutDoubles = true }),
    )
}
