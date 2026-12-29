package com.isycat.dittoprint.editor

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
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.isycat.compose.ditto.ActionBar
import com.isycat.compose.ditto.BarPlace
import com.isycat.compose.ditto.Chip
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Tool
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.Fact
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ListItem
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
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.StatusLine
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tone
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.unit.DpSize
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
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.read.Gaps
import com.isycat.dittoprint.read.Guess
import com.isycat.dittoprint.read.SavedRoles
import com.isycat.dittoprint.read.gaps
import com.isycat.dittoprint.read.joined
import com.isycat.compose.ditto.Field
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.read.DrawnLine
import com.isycat.dittoprint.read.Drawing
import com.isycat.dittoprint.read.LineUse
import com.isycat.dittoprint.read.toDocument
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.FileDocumentType
import toolkit.files.FilePath
import kotlin.math.roundToInt

/** SVG and DXF drawings, opened to bring their lines into a print document. */
object DrawingType : FileDocumentType {
    override val id = "dittoprint.drawing"
    override val name = "drawings to import"
    override val icon = PrintIcons.Kirigami
    override val extensions = listOf("svg", "dxf")

    override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument {
        val drawing = Drawing.read(file.name, context.files.read(file).decodeToString())
        // Its document is a new one beside the drawing, which is never written over.
        return PrintDoc(context, file.sibling("${file.nameWithoutExtension}.${com.isycat.dittoprint.model.PrintFormat.EXTENSION}"), PrintDocument.blankPage(), untitled = true, importing = Importing(file.name, drawing))
    }
}

/** The units a drawing's numbers can be read in, each in millimetres. */
private val UNITS = linkedMapOf("mm" to 1.0, "cm" to 10.0, "in" to 25.4, "pt" to 25.4 / 72, "px" to 25.4 / 96)

/** A drawing on its way into a document: what its lines are to be used for. */
class Importing(val name: String, val read: Drawing) {
    /** Whether the lines are grouped by the colour they have in the file, and not by their layer there. */
    var byColour by mutableStateOf(false)
    var scale by mutableStateOf(1.0)
    var picked: String? by mutableStateOf(null)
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

    /** How the folded drawing is looked at, and where its small view stands. */
    val folded = FoldedLook()
    val foldedPlace = SecondPlace()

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
    val gaps: Gaps get() = if (joined) Gaps(0, Length.ZERO) else found(cuts()).first.let { it.copy(widest = it.widest * (scale * unitScale)) }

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

/** The drawing with its lines as they will be used, the list of its groups at the left, its size and problems at the right. */
@Composable
fun ImportEditor(doc: PrintDoc, state: Importing, modifier: Modifier = Modifier) {
    val places = remember(doc) { PanelPlaces(listOf("import-groups"), listOf("import-lines", "import-size", "import-problems", "import-remember"), emptySet(), mapOf(Edge.Left to 320.dp, Edge.Right to 308.dp)) }
    val groups = state.groups
    val unset = state.unset()
    val bar = remember(doc) { BarPlace() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val kept = state.kept().size
    val drawing = state.drawing
    Box(
        modifier.fillMaxSize().background(Ditto.colors.surfaceLowest).focusRequester(focus).focusable().onKeyEvent { event ->
            // A role's letter gives it to the chosen lines; Escape lets them go.
            if (event.type != KeyEventType.KeyDown || event.isCtrlPressed) return@onKeyEvent false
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
        Canvas(
            Modifier.fillMaxSize().padding(start = 360.dp, top = 48.dp, end = 348.dp, bottom = 96.dp).pointerInput(state, drawing) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Press) continue
                        val at = event.changes.first().position
                        val by = minOf(size.width / drawing.size.width.mm.toFloat(), size.height / drawing.size.height.mm.toFloat())
                        val origin = Offset((size.width - drawing.size.width.mm.toFloat() * by) / 2, (size.height - drawing.size.height.mm.toFloat() * by) / 2)
                        val reach = 6.dp.toPx() / by
                        val x = (at.x - origin.x) / by
                        val y = (at.y - origin.y) / by
                        val near = drawing.lines.indices.filter { state.group(state.read.lines[it]) !in state.hidden }
                            .map { it to drawing.lines[it].distanceTo(x.toDouble(), y.toDouble()) }.filter { it.second <= reach }.minByOrNull { it.second }?.first
                        val more = event.keyboardModifiers.isShiftPressed || event.keyboardModifiers.isCtrlPressed
                        state.chosen = when {
                            near == null -> if (more) state.chosen else emptySet()
                            more -> if (near in state.chosen) state.chosen - near else state.chosen + near
                            else -> setOf(near)
                        }
                        focus.requestFocus()
                    }
                }
            },
        ) {
            val by = minOf(size.width / drawing.size.width.mm.toFloat(), size.height / drawing.size.height.mm.toFloat())
            val origin = Offset((size.width - drawing.size.width.mm.toFloat() * by) / 2, (size.height - drawing.size.height.mm.toFloat() * by) / 2)
            val accent = Color(0xFFF2C94C)
            drawing.lines.forEachIndexed { index, line ->
                val group = state.group(state.read.lines[index])
                if (group in state.hidden) return@forEachIndexed
                val use = state.useOf(index)
                val path = Path().apply {
                    line.points.forEachIndexed { at, point ->
                        val x = origin.x + point.x.mm.toFloat() * by
                        val y = origin.y + point.y.mm.toFloat() * by
                        if (at == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    if (line.closed) close()
                }
                val picked = group == state.picked
                val stroke = use?.role?.takeIf { it.line }?.let { roleStroke(Layer("", "", it)) } ?: Stroke(1.5.dp.toPx())
                if (picked) drawPath(path, accent.copy(alpha = 0.35f), style = Stroke(6.dp.toPx()))
                drawPath(path, use?.color() ?: Color(0xFF8E8BA8), style = stroke)
                // A chosen line has a ring at each end.
                if (index in state.chosen) for (end in listOf(line.points.first(), line.points.last())) {
                    drawCircle(accent, 5.dp.toPx(), Offset(origin.x + end.x.mm.toFloat() * by, origin.y + end.y.mm.toFloat() * by), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        PanelArea(
            places,
            listOfNotNull(
                PanelSpec("import-groups", if (state.byColour) "Colours (${groups.size})" else "Layers (${groups.size})") { GroupsPanel(state, groups) },
                if (state.chosen.isEmpty()) null else PanelSpec("import-lines", "Selected lines (${state.chosen.size})") { ChosenLinesPanel(state) },
                PanelSpec("import-size", "Size") { ImportSizePanel(state, drawing) },
                problems(state, unset).takeIf { it > 0 }?.let { count -> PanelSpec("import-problems", "Problems ($count)") { ImportProblems(state, unset) } },
                PanelSpec("import-remember", "Remember") { RememberPanel(state) },
            ),
            margins = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 72.dp),
        )
        StatusLine(
            listOfNotNull(
                unset.firstOrNull()?.let { Fact(if (unset.size == 1) "$it has no role yet" else "${unset.size} groups have no role yet", state = Tone.Warning) },
                if (state.chosen.isEmpty()) null else Fact(if (state.chosen.size == 1) "1 line selected" else "${state.chosen.size} lines selected"),
                Fact("${mm(drawing.size.width)} × ${mm(drawing.size.height)} mm"),
            ),
            emptyList(), Modifier.align(Alignment.BottomStart), onView = true,
        )
        ActionBar(importTools(state), bar)
        val pattern = state.pattern
        if (pattern != null && state.folded.second) SecondView(
            "Folded", { state.folded.second = false },
            Modifier.align(Alignment.BottomEnd).padding(end = 340.dp, bottom = 76.dp).offset(state.foldedPlace.moved.x, state.foldedPlace.moved.y).size(state.foldedPlace.size),
            onDrag = { state.foldedPlace.moved += it },
            onSize = { state.foldedPlace.size = DpSize((state.foldedPlace.size.width + it.x).coerceIn(200.dp, 640.dp), (state.foldedPlace.size.height + it.y).coerceIn(200.dp, 640.dp)) },
        ) {
            FoldedCanvas(state.folded, Modifier.padding(bottom = 36.dp)) { drawFolded(pattern, false, BARE_BOARD, state.folded, null) }
            FoldBar(state.folded, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp))
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            ViewEye {
                listOf(MenuItem(
                    "Folded view", checked = state.folded.second && pattern != null, enabled = pattern != null, why = "The cut and fold lines bound nothing yet.",
                    onClick = { state.folded.second = !state.folded.second },
                ))
            }
            Button("Cancel", { doc.context.close(doc) })
            PageButton(if (kept == 1) "Import 1 line" else "Import $kept lines", { state.remember(); doc.finishImport(state) }, icon = PrintIcons.Kirigami, enabled = kept > 0, tip = if (kept > 0) "" else "No line has a role yet.")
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

/** The roles the chosen lines can be given, and choosing the whole of their groups. */
private fun importTools(state: Importing): List<List<Tool>> {
    val some = state.chosen.isNotEmpty()
    fun role(use: LineUse) = Tool(use.label, use.icon(), listOf(use.key), enabled = some, why = "Choose lines first.") { state.setChosen(use) }
    val folds = listOf(LineUse.MOUNTAIN, LineUse.VALLEY, LineUse.HALF_CUT, LineUse.PERFORATION).map(::role)
    return listOf(
        listOf(role(LineUse.CUT), Tool(folds.first().name, folds.first().icon, folds.first().keys, enabled = some, why = "Choose lines first.", family = folds, onPick = folds.first().onPick), role(LineUse.GLUE), role(LineUse.ARTWORK), role(LineUse.IGNORE)),
        listOf(Tool("Select the whole group", PrintIcons.WholeGroup, enabled = some && !state.wholeGroups, why = if (some) "The whole group is chosen." else "Choose lines first.") { state.wholeGroups(true, null) }),
    )
}

/** The chosen lines: the role they have, each role one press away, and where they come from. */
@Composable
private fun ChosenLinesPanel(state: Importing) {
    val uses = state.chosen.map { state.useOf(it) }.distinct()
    val now = uses.singleOrNull()
    for (pair in LineUse.entries.chunked(2)) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(4.dp)) {
        for (use in pair) Chip("${use.label}  ${use.key}", now == use, { state.setChosen(use) }, Modifier.weight(1f), dot = use.color())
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

@Composable
private fun GroupsPanel(state: Importing, groups: List<Pair<String, List<DrawnLine>>>) {
    ItemList(
        groups.map { (group, lines) ->
            val use = state.use(group)
            ListItem(
                group, group, value = "${lines.size}", hidden = group in state.hidden,
                picture = { Canvas(Modifier.width(16.dp).padding(vertical = 7.dp)) { drawLine(lines.first().rgb?.let { Ink(it).color() } ?: Color(0xFF8E8BA8), Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx()) } },
                field = {
                    SelectField(LineUse.entries.map { Option(it, it.label) }, use, { state.set(group, it) }, "Role of $group", Modifier.width(150.dp), placeholder = "Not set")
                },
            )
        },
        state.picked, { state.picked = it },
        onHide = { group, hidden -> state.hidden = if (hidden) state.hidden + group else state.hidden - group },
    )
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
                state.scale * 100, { state.scale = (it / 100).coerceIn(0.001, 1000.0) }, "Scale", Modifier.weight(1f), limits = Limits(1.0, 1000.0, soft = true, fills = false), decimals = 1,
                say = { "${(it * 10).roundToInt() / 10.0}%" },
            )
        }
        PropertyRow("Drawing") { ReadValue("${mm(drawing.size.width)} × ${mm(drawing.size.height)}", Modifier.weight(1f), unit = "mm") }
    }
}

/** How many problems the drawing has: groups with no role, cut lines with gaps, lines on top of another. */
private fun problems(state: Importing, unset: List<String>) =
    (if (unset.isEmpty()) 0 else 1) + (if (state.gaps.lines > 0) 1 else 0) + (if (state.doubles > 0 && !state.withoutDoubles) 1 else 0)

@Composable
private fun RememberPanel(state: Importing) {
    PropertyRows {
        PropertyRow("Save roles as") { Field(state.saveAs, { state.saveAs = it }, "Save roles as", Modifier.weight(1f), placeholder = "Do not save", live = true) }
    }
}

@Composable
private fun ImportProblems(state: Importing, unset: List<String>) {
    val gaps = state.gaps
    if (gaps.lines > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val wide = "${(gaps.widest.mm * 100).roundToInt() / 100.0} mm"
        Text(if (gaps.lines == 1) "1 cut line has a gap of $wide." else "${gaps.lines} cut lines have gaps of up to $wide.", Modifier.weight(1f), Ditto.type.caption, Ditto.colors.onSurfaceVariant, lines = 2)
        Button("Join", { state.joined = true })
    }
    if (unset.isNotEmpty()) Text(
        if (unset.size == 1) "${unset[0]} has no role yet. Its lines are left out." else "${unset.size} groups have no role yet. Their lines are left out.",
        style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = 3,
    )
    if (state.doubles > 0 && !state.withoutDoubles) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (state.doubles == 1) "1 line lies on top of another." else "${state.doubles} lines lie on top of another.", Modifier.weight(1f), Ditto.type.caption, Ditto.colors.onSurfaceVariant, lines = 2)
        Button("Remove", { state.withoutDoubles = true })
    }
}
