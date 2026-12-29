package com.isycat.dittoprint.editor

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
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.PrintDocument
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

/** A drawing on its way into a document: what its lines are to be used for. */
class Importing(val name: String, val read: Drawing) {
    /** Whether the lines are grouped by the colour they have in the file, and not by their layer there. */
    var byColour by mutableStateOf(false)
    var scale by mutableStateOf(1.0)
    var picked: String? by mutableStateOf(null)
    private var uses by mutableStateOf(emptyMap<String, LineUse>())
    var hidden by mutableStateOf(emptySet<String>())
    var withoutDoubles by mutableStateOf(false)

    val drawing: Drawing get() = read.scaled(scale)

    fun group(line: DrawnLine): String = if (byColour) line.rgb?.let { Ink(it).hex } ?: "No colour" else line.layer

    /** The groups in the order the file has them, each with its lines. */
    val groups: List<Pair<String, List<DrawnLine>>> get() = read.lines.groupBy(::group).toList()

    /** What the lines of [group] are used for: what was chosen, else what its name or colour gives away; null where neither says. */
    fun use(group: String): LineUse? = uses[key(group)] ?: guessed(group)?.use

    fun guessed(group: String) = read.lines.firstOrNull { group(it) == group }?.let { Drawing.guess(if (byColour) "" else it.layer, it.rgb) }

    fun set(group: String, use: LineUse) {
        uses = uses + (key(group) to use)
    }

    private fun key(group: String) = (if (byColour) "colour/" else "layer/") + group

    /** How many lines lie on top of another. */
    val doubles: Int get() = read.doubles().size

    /** The lines that go into the document. */
    fun kept(): List<Pair<DrawnLine, LineUse>> {
        val twice = if (withoutDoubles) read.doubles().toSet() else emptySet()
        return read.lines.mapIndexedNotNull { index, line ->
            val group = group(line)
            val use = use(group) ?: return@mapIndexedNotNull null
            if (index in twice || group in hidden || use == LineUse.IGNORE) null else line to use
        }
    }

    fun document(): PrintDocument {
        val twice = if (withoutDoubles) read.doubles().toSet() else emptySet()
        val scaled = drawing
        val wanted = Drawing(scaled.lines.filterIndexed { index, line -> index !in twice && group(read.lines[index]) !in hidden }, scaled.size, scaled.units)
        return wanted.toDocument { use(group(it)) ?: LineUse.IGNORE }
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
    val places = remember(doc) { PanelPlaces(listOf("import-groups"), listOf("import-size", "import-problems"), emptySet(), mapOf(Edge.Left to 320.dp, Edge.Right to 308.dp)) }
    val groups = state.groups
    val unset = groups.filter { state.use(it.first) == null }
    val kept = state.kept().size
    val drawing = state.drawing
    Box(modifier.fillMaxSize().background(Ditto.colors.surfaceLowest)) {
        Canvas(Modifier.fillMaxSize().padding(start = 360.dp, top = 48.dp, end = 348.dp, bottom = 96.dp)) {
            val by = minOf(size.width / drawing.size.width.mm.toFloat(), size.height / drawing.size.height.mm.toFloat())
            val origin = Offset((size.width - drawing.size.width.mm.toFloat() * by) / 2, (size.height - drawing.size.height.mm.toFloat() * by) / 2)
            val accent = Color(0xFFF2C94C)
            drawing.lines.forEachIndexed { index, line ->
                val group = state.group(state.read.lines[index])
                if (group in state.hidden) return@forEachIndexed
                val use = state.use(group)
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
            }
        }
        PanelArea(
            places,
            listOfNotNull(
                PanelSpec("import-groups", if (state.byColour) "Colours (${groups.size})" else "Layers (${groups.size})") { GroupsPanel(state, groups) },
                PanelSpec("import-size", "Size") { ImportSizePanel(state, drawing) },
                if (unset.isEmpty() && state.doubles == 0) null else PanelSpec("import-problems", "Problems (${(if (unset.isEmpty()) 0 else 1) + (if (state.doubles > 0 && !state.withoutDoubles) 1 else 0)})") { ImportProblems(state, unset.map { it.first }) },
            ),
            margins = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 72.dp),
        )
        StatusLine(
            listOfNotNull(
                unset.firstOrNull()?.let { Fact(if (unset.size == 1) "${it.first} has no role yet" else "${unset.size} groups have no role yet", state = Tone.Warning) },
                Fact("${mm(drawing.size.width)} × ${mm(drawing.size.height)} mm"),
            ),
            emptyList(), Modifier.align(Alignment.BottomStart), onView = true,
        )
        Row(Modifier.align(Alignment.BottomEnd).padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Button("Cancel", { doc.context.close(doc) })
            PageButton(if (kept == 1) "Import 1 line" else "Import $kept lines", { doc.finishImport(state) }, icon = PrintIcons.Kirigami, enabled = kept > 0, tip = if (kept > 0) "" else "No line has a role yet.")
        }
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
        PropertyRow("File units") { ReadValue(drawing.units, Modifier.weight(1f)) }
        PropertyRow("Scale") {
            NumberField(
                state.scale * 100, { state.scale = (it / 100).coerceIn(0.001, 1000.0) }, "Scale", Modifier.weight(1f), limits = Limits(1.0, 1000.0, soft = true, fills = false), decimals = 1,
                say = { "${(it * 10).roundToInt() / 10.0}%" },
            )
        }
        PropertyRow("Drawing") { ReadValue("${mm(drawing.size.width)} × ${mm(drawing.size.height)}", Modifier.weight(1f), unit = "mm") }
    }
}

@Composable
private fun ImportProblems(state: Importing, unset: List<String>) {
    if (unset.isNotEmpty()) Text(
        if (unset.size == 1) "${unset[0]} has no role yet. Its lines are left out." else "${unset.size} groups have no role yet. Their lines are left out.",
        style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = 3,
    )
    if (state.doubles > 0 && !state.withoutDoubles) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (state.doubles == 1) "1 line lies on top of another." else "${state.doubles} lines lie on top of another.", Modifier.weight(1f), Ditto.type.caption, Ditto.colors.onSurfaceVariant, lines = 2)
        Button("Remove", { state.withoutDoubles = true })
    }
}
