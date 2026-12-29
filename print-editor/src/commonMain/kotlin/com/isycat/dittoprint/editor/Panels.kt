package com.isycat.dittoprint.editor

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.isycat.compose.ditto.Chip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.ColourField
import com.isycat.compose.ditto.Dial
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.ListItem
import com.isycat.dittoprint.model.addingParent
import com.isycat.dittoprint.model.parentName
import com.isycat.dittoprint.model.parentUse
import com.isycat.dittoprint.model.removingParent
import com.isycat.dittoprint.model.withParent
import com.isycat.dittoprint.model.withParentOnAll
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Drop
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.NoticeBar
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.Paint
import com.isycat.compose.ditto.PairField
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tone
import com.isycat.compose.ditto.Tree
import com.isycat.compose.ditto.TreeItem
import com.isycat.compose.ditto.pressable
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.PathLine
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PictureFit
import com.isycat.dittoprint.model.PrintMarks
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Problem
import com.isycat.dittoprint.model.ProblemFix
import com.isycat.dittoprint.model.Problems
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.ShapeKind
import com.isycat.dittoprint.model.SheetLayout
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.Stroke
import com.isycat.dittoprint.model.TextAlign
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.VerticalAlign
import kotlin.math.abs

/** What the object is, at a glance; one on a cutter's layer is a line to cut. */
fun PrintObject.icon(layer: Layer?) = if (layer?.role?.line == true) PrintIcons.Cut else when (this) {
    is TextFrame -> PrintIcons.Text
    is Picture -> PrintIcons.Picture
    is PathLine -> PrintIcons.Path
    is com.isycat.dittoprint.model.Code -> PrintIcons.Qr
    is Shape -> when (kind) {
        ShapeKind.ELLIPSE -> PrintIcons.Ellipse
        ShapeKind.POLYGON -> PrintIcons.Polygon
        ShapeKind.ROUNDED_RECTANGLE -> PrintIcons.RoundedRectangle
        ShapeKind.RECTANGLE -> PrintIcons.Rectangle
    }
}

/** The panels of a page document: its pages and layers at the left, and at the right what is chosen, or the page where nothing is. */
@Composable
fun pagePanels(doc: PrintDoc): List<PanelSpec> {
    val chosen = doc.selected
    val problems = Problems.of(doc.document)
    val left = listOf(
        PanelSpec(
            "pages", "Pages (${doc.document.pages.size})",
            actions = { IconButton(DittoIcons.Add, "Add page", { doc.addPage() }, size = IconSize.Small) },
        ) { PagesPanel(doc) },
        layersSpec(doc),
    )
    val right = if (chosen.isEmpty()) listOf(
        PanelSpec("page", "Page") { PagePanel(doc) },
        PanelSpec("layout", "Layout") { LayoutPanel(doc) },
        PanelSpec("guides", "Guides") { GuidesPanel(doc) },
    ) else objectPanels(doc, chosen)
    val fonts = missingFonts(doc)
    val last = if (problems.isEmpty() && fonts.isEmpty()) emptyList() else listOf(PanelSpec("problems", "Problems (${problems.size + fonts.size})") { ProblemsPanel(doc, problems, fonts) })
    return left + right + last
}

/** The Layers panel, whose plus adds a layer. */
@Composable
internal fun layersSpec(doc: PrintDoc, key: String = "layers", content: @Composable () -> Unit = { LayersPanel(doc) }) = PanelSpec(
    key, "Layers",
    actions = { IconButton(DittoIcons.Add, "Add layer", { doc.addLayer(LayerRole.COLOR) }, size = IconSize.Small, opensMenu = false) },
    menu = { LayerRole.entries.map { role -> MenuItem("Add ${role.label.lowercase()} layer", onClick = { doc.addLayer(role) }) } },
) { content() }

/** The panels of the chosen objects: what one is and how it looks, or what several share. */
@Composable
fun objectPanels(doc: PrintDoc, chosen: List<PrintObject>): List<PanelSpec> =
    if (chosen.size == 1) {
        val one = chosen[0]
        if (one is TextFrame) listOf(
            PanelSpec("character", "Character") { CharacterPanel(doc, one) }, PanelSpec("paragraph", "Paragraph") { ParagraphPanel(doc, one) },
            PanelSpec("frame", "Text frame") { TextFramePanel(doc, one) },
        )
        else listOf(PanelSpec("thing", one.name, onRename = { name -> doc.editSelected("Rename ${one.name}") { it.named(name) } }, icon = one.icon(doc.document.layer(one.layer)), named = true) { ObjectPanel(doc, one) }) +
            when (one) {
                is TextFrame -> emptyList()
                is Shape -> listOf(PanelSpec("look", "Fill and line") { ShapePanel(doc, one) })
                is PathLine -> listOf(PanelSpec("look", "Line") { LinePanel(doc, one) })
                is Picture -> listOf(PanelSpec("picture", "Picture") { PicturePanel(doc, one) })
                is com.isycat.dittoprint.model.Code -> listOf(PanelSpec("code", "QR code") { CodePanel(doc, one) })
            }
    } else listOf(PanelSpec("thing", "${chosen.size} objects", icon = PrintIcons.Layers, named = true) { ManyPanel(doc, chosen) })

val PAGE_PANELS_LEFT = listOf("pages", "layers")
val PAGE_PANELS_RIGHT = listOf("thing", "page", "character", "paragraph", "frame", "look", "picture", "code", "layout", "guides", "problems")

fun PrintDoc.addPage() {
    val after = pageId
    var added: String? = null
    edit("Add page") { before -> before.addingPage(after).also { added = it.second.id }.first }
    added?.let { pageId = it }
}

fun PrintDoc.addLayer(role: LayerRole) {
    edit("Add ${role.label.lowercase()} layer") { before ->
        val names = before.layers.map { it.name }.toSet()
        var name = role.label
        var number = 2
        while (name in names) name = "${role.label} ${number++}"
        before.copy(layers = listOf(Layer("layer-${before.nextId}", name, role)) + before.layers, nextId = before.nextId + 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PagesPanel(doc: PrintDoc) {
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    val accent = Ditto.colors.primary
    val parents = doc.document.parents
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(10.dp)) {
            doc.document.pages.forEachIndexed { index, page ->
                val carried = doc.pageDrag.place(page.id)
                val shape = RoundedCornerShape(4.dp)
                val high = 64.dp
                val wide = high * (page.size.width.mm / page.size.height.mm).toFloat()
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.isycat.compose.ditto.ContextMenu({
                        listOf(
                            MenuItem("Add page after", PrintIcons.AddPage, onClick = { doc.pageId = page.id; doc.addPage() }),
                            MenuItem("Add parent page", PrintIcons.Parent, onClick = { doc.addParent() }),
                        ) + parents.map { parent ->
                            val name = doc.document.parentName(parent.id).orEmpty()
                            MenuItem("Show ${name.lowercase()}", checked = page.parent == parent.id, onClick = {
                                val to = parent.id.takeIf { page.parent != it }
                                doc.edit(if (to == null) "Take ${name.lowercase()} off page ${index + 1}" else "Show ${name.lowercase()} on page ${index + 1}") { it.withParent(page.id, to) }
                            })
                        } + listOf(
                            com.isycat.compose.ditto.MenuLine,
                            MenuItem("Delete page", DittoIcons.Delete, enabled = doc.document.pages.size > 1, why = "A document keeps at least one page.", deletes = true, onClick = {
                                doc.edit("Delete page ${index + 1}") { it.removingPage(page.id) }
                            }),
                        )
                    }) {
                        Canvas(carried.size(wide, high).pointerInput(doc, page.id) { doc.pageDrag.follows(this, page.id) }.clip(shape).pressable(shape) { doc.pageId = page.id }.semantics { contentDescription = "Page ${index + 1}" }) {
                            val scale = size.height / page.size.height.mm.toFloat()
                            drawPaper(page, Offset.Zero, scale)
                            drawObjects(doc.document, page, Offset.Zero, scale, art)
                            if (page.id == doc.pageId) drawRect(accent, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
                        }
                    }
                    Text("${index + 1}", style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                }
            }
        }
        // A parent page is worked on like a page: picking its row shows it in the view.
        if (parents.isNotEmpty()) ItemList(
            parents.map { ListItem(it.id, doc.document.parentName(it.id).orEmpty(), value = doc.document.parentUse(it.id), icon = PrintIcons.Parent) },
            doc.pageId.takeIf { id -> parents.any { it.id == id } },
            { picked -> doc.pageId = picked ?: doc.document.pages.first().id },
            menu = { id ->
                val name = doc.document.parentName(id).orEmpty()
                listOf(
                    MenuItem("Show on every page", onClick = { doc.edit("Show ${name.lowercase()} on every page") { it.withParentOnAll(id) } }),
                    MenuItem("Add parent page", PrintIcons.Parent, onClick = { doc.addParent() }),
                    com.isycat.compose.ditto.MenuLine,
                    MenuItem("Delete parent page", DittoIcons.Delete, deletes = true, onClick = {
                        if (doc.pageId == id) doc.pageId = doc.document.pages.first().id
                        doc.edit("Delete ${name.lowercase()}") { it.removingParent(id) }
                    }),
                )
            },
        )
    }
}

/** Adds a parent page and shows it in the view. */
fun PrintDoc.addParent() {
    var added: String? = null
    edit("Add parent page") { before -> before.addingParent().also { added = it.second.id }.first }
    added?.let { pageId = it }
}

/** A row of the Layers tree: a layer, or an object on one. */
private sealed interface LayerRow {
    data class OfLayer(val id: String) : LayerRow
    data class OfObject(val id: String) : LayerRow
}

@Composable
internal fun LayersPanel(doc: PrintDoc) {
    val page = doc.page
    val rows = doc.document.layers.flatMap { layer ->
        val open = layer.id !in doc.closedLayers
        val things = page.objects.filter { it.layer == layer.id }
        listOf(
            TreeItem<LayerRow>(
                LayerRow.OfLayer(layer.id), layer.name, onRemove = null, locked = layer.locked,
                onLock = { locked -> doc.edit(if (locked) "Lock ${layer.name}" else "Unlock ${layer.name}") { it.withLayer(layer.copy(locked = locked)) } },
                icon = PrintIcons.Dot, color = Ink(layer.role.rgb).color(), open = if (things.isEmpty()) null else open, hidden = !layer.visible,
                modifier = Modifier.dropPlace(doc.carrying, LayerPlace(layer.id), indent = 44.dp) { load, _ -> if (layer.locked && load.pictures.isNotEmpty()) Landing.refused("${layer.name} is locked", locked = true) else null },
            ),
        ) + if (!open) emptyList() else things.map { thing ->
            TreeItem<LayerRow>(LayerRow.OfObject(thing.id), thing.name, onRemove = null, locked = null, onLock = {}, level = 1, icon = thing.icon(layer), hidden = !thing.visible, modifier = Modifier.dropPlace(doc.carrying, ObjectPlace(thing.id)) { _, _ -> null })
        }
    }
    Tree(
        rows, doc.selection.map { LayerRow.OfObject(it) }.toSet(),
        onChoose = { keys -> doc.selection = keys.filterIsInstance<LayerRow.OfObject>().map { it.id }.toSet() },
        onOpen = { key, open -> if (key is LayerRow.OfLayer) doc.closedLayers = if (open) doc.closedLayers - key.id else doc.closedLayers + key.id },
        onRename = { key, name ->
            when (key) {
                is LayerRow.OfLayer -> doc.edit("Rename layer") { before -> before.layer(key.id)?.let { before.withLayer(it.copy(name = name)) } ?: before }
                is LayerRow.OfObject -> doc.edit("Rename object") { it.withObject(doc.pageId, key.id) { thing -> thing.named(name) } }
            }
        },
        onHide = { keys, hidden ->
            doc.edit(if (hidden) "Hide" else "Show") { before ->
                keys.fold(before) { held, key ->
                    when (key) {
                        is LayerRow.OfLayer -> held.layer(key.id)?.let { held.withLayer(it.copy(visible = !hidden)) } ?: held
                        is LayerRow.OfObject -> held.withObject(doc.pageId, key.id) { it.shown(!hidden) }
                    }
                }
            }
        },
        onMove = { moved, drop -> doc.moveRows(moved, drop) },
        refuses = { moved, drop -> doc.refusesRows(moved, drop) },
        menu = { key -> if (key is LayerRow.OfLayer) layerMenu(doc, key.id) else objectMenu(doc) },
    )
}

/** Why the rows [moved] cannot go to [drop], or null. */
private fun PrintDoc.refusesRows(moved: List<LayerRow>, drop: Drop<LayerRow>): String? {
    if (moved.any { it is LayerRow.OfLayer }) return if (moved.any { it is LayerRow.OfObject }) "Layers and objects move separately." else null
    return layerAt(drop.at)?.takeIf { it.locked }?.let { "${it.name} is locked" }
}

/** The layer of [row], or the one its object is on. */
private fun PrintDoc.layerAt(row: LayerRow): Layer? = when (row) {
    is LayerRow.OfLayer -> document.layer(row.id)
    is LayerRow.OfObject -> page.find(row.id)?.let { document.layer(it.layer) }
}

/** Puts the dragged rows where they were dropped: objects into a layer or beside another object, layers among the layers. */
private fun PrintDoc.moveRows(moved: List<LayerRow>, drop: Drop<LayerRow>) {
    val on = pageId
    val objects = moved.filterIsInstance<LayerRow.OfObject>().map { it.id }
    val layers = moved.filterIsInstance<LayerRow.OfLayer>().map { it.id }
    val after = drop.where != Drop.Where.Before
    val to = layerAt(drop.at)
    val leaving = objects.mapNotNull(page::find).filter { it.layer != to?.id }
    val step = when {
        objects.isEmpty() -> "Reorder layers"
        to == null || leaving.isEmpty() -> "Reorder objects"
        else -> "Move ${leaving.singleOrNull()?.name ?: "${leaving.size} objects"} to ${to.name}"
    }
    edit(step) { before ->
        val target = drop.at
        if (objects.isNotEmpty()) {
            val page = before.page(on) ?: return@edit before
            val carried = page.objects.filter { it.id in objects }
            val rest = page.objects.filterNot { it.id in objects }
            when (target) {
                is LayerRow.OfLayer -> before.withPage(page.copy(objects = carried.map { it.onLayer(target.id) } + rest))
                is LayerRow.OfObject -> {
                    val beside = rest.firstOrNull { it.id == target.id } ?: return@edit before
                    val index = rest.indexOf(beside) + if (after) 1 else 0
                    before.withPage(page.copy(objects = rest.take(index) + carried.map { it.onLayer(beside.layer) } + rest.drop(index)))
                }
            }
        } else if (target is LayerRow.OfLayer) {
            val carried = before.layers.filter { it.id in layers }
            val rest = before.layers.filterNot { it.id in layers }
            val index = rest.indexOfFirst { it.id == target.id }.let { if (it < 0) rest.size else it + if (after) 1 else 0 }
            before.copy(layers = rest.take(index) + carried + rest.drop(index))
        } else before
    }
}

private val marginLimits = Limits(0.0, 100.0, soft = true, fills = false)

/** A small length, as a bleed or a corner's radius: its field fills as a slider does. */
internal val smallLimits = Limits(0.0, 10.0, soft = true)
private val gutterLimits = Limits(0.0, 20.0, soft = true)
/** The space round and between the paragraphs of a text. */
private val spaceLimits = Limits(0.0, 20.0, soft = true)

/** A type size fills its field by how many times larger it is, so 8 and 80 are both easy to see; a drag changes it by whole points. */
internal val typeSizeLimits = Limits(1.0, 1000.0, logarithmic = true, stepped = true)
internal val trackingLimits = Limits(-50.0, 200.0, stepped = true)
internal val leadingLimits = Limits(50.0, 400.0, stepped = true)
internal val lineWidthLimits = Limits(0.05, 20.0, soft = true, logarithmic = true)

/** A turn goes on past a whole one, back to 0. */
private val turnLimits = Limits(0.0, 360.0, soft = true, stepped = true)
private val sizeLimits = Limits(1.0, 5000.0, soft = false, fills = false)

/** A page and a document as they start, for the settings that go back to it. */
private val FIRST_PAGE = Page("")
private val FIRST = PrintDocument()

@Composable
private fun PagePanel(doc: PrintDoc) {
    val page = doc.page
    val id = page.id
    fun setPage(change: (com.isycat.dittoprint.model.Page, Double) -> com.isycat.dittoprint.model.Page) =
        { document: com.isycat.dittoprint.model.PrintDocument, value: Double -> document.page(id)?.let { document.withPage(change(it, value)) } ?: document }
    PropertyRows {
        PropertyRow("Size") {
            val named = Paper.named(page.size)
            SelectField(
                Paper.standard.map { Option(it.name, it.name, detail = "${mm(it.size.width)} × ${mm(it.size.height)} mm") } + Option("Custom", "Custom"),
                named?.name ?: "Custom",
                { name -> Paper.standard.firstOrNull { it.name == name }?.let { paper -> doc.editPage("Set page size") { it.copy(size = if (it.size.landscape) paper.size.turned() else paper.size) } } },
                "Size", Modifier.weight(1f),
            )
        }
        PropertyRow("Orientation") {
            SegmentedChoice(
                listOf(Choice(false, "Portrait", PrintIcons.Portrait), Choice(true, "Landscape", PrintIcons.Landscape)), page.size.landscape,
                { landscape -> if (landscape != page.size.landscape) doc.editPage(if (landscape) "Turn page to landscape" else "Turn page to portrait") { it.copy(size = it.size.turned()) } },
                Modifier.weight(1f), fill = true,
            )
        }
        PairField(
            "Dimensions", "W" to "H",
            part(doc, Setter("$id/width", "Set page width", page.size.width.mm, sizeLimits, setPage { it, value -> it.copy(size = Size(Length(value), it.size.height)) })),
            part(doc, Setter("$id/height", "Set page height", page.size.height.mm, sizeLimits, setPage { it, value -> it.copy(size = Size(it.size.width, Length(value))) })),
            unit = Measure.Millimetres,
        )
        LengthRow(doc, "Bleed", Setter("$id/bleed", "Set bleed", page.bleed.mm, smallLimits, setPage { it, value -> it.copy(bleed = Length(value)) }), FIRST_PAGE.bleed)
        val linked = doc.marginsLinked
        PropertyRow("Margins") {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            IconButton(if (linked) DittoIcons.Link else DittoIcons.LinkOff, if (linked) "Margins are the same" else "Keep margins the same", { doc.marginsLinked = !linked }, size = IconSize.Small, on = linked)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            fun margin(side: String, step: String, value: Length, set: (Insets, Length) -> Insets) = Setter(
                "$id/margin-$side", step, value.mm, marginLimits,
                setPage { it, typed -> it.copy(margins = if (linked) Insets.all(Length(typed)) else set(it.margins, Length(typed))) },
            )
            LengthField(doc, "Top margin", margin("top", "Set top margin", page.margins.top) { all, value -> all.copy(top = value) }, "T")
            LengthField(doc, "Bottom margin", margin("bottom", "Set bottom margin", page.margins.bottom) { all, value -> all.copy(bottom = value) }, "B")
            LengthField(doc, "Left margin", margin("left", "Set left margin", page.margins.left) { all, value -> all.copy(left = value) }, "L")
            LengthField(doc, "Right margin", margin("right", "Set right margin", page.margins.right) { all, value -> all.copy(right = value) }, "R")
        }
        PropertyRow("Paper", changed = "White".takeIf { page.paper != FIRST_PAGE.paper }, onBack = { doc.editPage("Set paper colour") { it.copy(paper = FIRST_PAGE.paper) } }) {
            SelectField(
                paperColours(page.paper).map { (ink, name) -> Option(ink, name, picture = { PaperSwatch(ink) }) }, page.paper,
                { ink -> doc.finish("Set paper colour") { it.page(id)?.let { held -> it.withPage(held.copy(paper = ink)) } ?: it } },
                "Paper", Modifier.weight(1f),
            )
        }
    }
}

/** The colours paper comes in, by name, and [now] by its value where it is none of them. */
internal fun paperColours(now: Ink): List<Pair<Ink, String>> =
    listOf(Ink.WHITE to "White", Ink(0xFFFDF2) to "Ivory", Ink(0xF7EBCB) to "Cream", Ink(0xC9A77C) to "Kraft", Ink(0xD9D9D9) to "Grey", Ink(0x1E1E1E) to "Black")
        .let { all -> if (all.any { it.first == now }) all else all + (now to now.hex) }

@Composable
private fun PaperSwatch(ink: Ink) = Box(Modifier.size(14.dp).background(ink.color(), RoundedCornerShape(4.dp)))

@Composable
private fun LayoutPanel(doc: PrintDoc) {
    val document = doc.document
    PropertyRows {
        PropertyRow("Layout", changed = FIRST.layout.label.takeIf { document.layout != FIRST.layout }, onBack = { doc.edit("Set layout") { it.copy(layout = FIRST.layout) } }) {
            SelectField(SheetLayout.entries.map { Option(it, it.label) }, document.layout, { layout -> doc.edit("Set layout") { it.copy(layout = layout) } }, "Layout", Modifier.weight(1f))
        }
        PropertyRow("Marks", changed = FIRST.marks.label.takeIf { document.marks != FIRST.marks }, onBack = { doc.edit("Set marks") { it.copy(marks = FIRST.marks) } }) {
            SelectField(PrintMarks.entries.map { Option(it, it.label) }, document.marks, { marks -> doc.edit("Set marks") { it.copy(marks = marks) } }, "Marks", Modifier.weight(1f))
        }
        LengthRow(doc, "Mark offset", Setter("mark-offset", "Set mark offset", document.markOffset.mm, smallLimits) { it, value -> it.copy(markOffset = Length(value)) }, FIRST.markOffset)
    }
}

@Composable
private fun GuidesPanel(doc: PrintDoc) {
    val guides = doc.page.guides
    PropertyRows {
        val id = doc.pageId
        val first = FIRST_PAGE.guides
        val columns = Setter("$id/columns", "Set columns", guides.columns.toDouble(), counts(1, 24)) { it, value -> it.page(id)?.let { page -> it.withPage(page.copy(guides = page.guides.copy(columns = value.toInt()))) } ?: it }
        DefaultRow(doc, "Columns", columns, first.columns.toDouble(), "${first.columns}") { CountField(doc, "Columns", it) }
        LengthRow(doc, "Gutter", Setter("$id/gutter", "Set gutter", guides.gutter.mm, gutterLimits) { it, value -> it.page(id)?.let { page -> it.withPage(page.copy(guides = page.guides.copy(gutter = Length(value)))) } ?: it }, first.gutter)
        val snapToGuides = { on: Boolean -> doc.editPage(if (on) "Snap to guides" else "Stop snapping to guides") { it.copy(guides = it.guides.copy(snapToGuides = on)) } }
        SwitchRow("Snap to guides", guides.snapToGuides, snapToGuides, changed = onOff(first.snapToGuides).takeIf { guides.snapToGuides != first.snapToGuides }, onBack = { snapToGuides(first.snapToGuides) })
        val snapToObjects = { on: Boolean -> doc.editPage(if (on) "Snap to objects" else "Stop snapping to objects") { it.copy(guides = it.guides.copy(snapToObjects = on)) } }
        SwitchRow("Snap to objects", guides.snapToObjects, snapToObjects, changed = onOff(first.snapToObjects).takeIf { guides.snapToObjects != first.snapToObjects }, onBack = { snapToObjects(first.snapToObjects) })
    }
}

@Composable
internal fun ProblemsPanel(doc: PrintDoc, problems: List<Problem>, fonts: List<MissingFont>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (font in fonts) {
            val show = {
                doc.pageId = font.pageId
                doc.selection = setOf(font.objectId)
            }
            NoticeBar(
                font.text, tone = Tone.Warning, inPanel = true, onText = show,
                actions = listOf(font.download?.let { NoticeAction("Download", onClick = it) } ?: NoticeAction("Show text", onClick = show)),
            )
        }
        for (problem in problems) {
            NoticeBar(
                problem.text, tone = Tone.Warning, inPanel = true,
                actions = listOf(
                    NoticeAction(problem.fix.label) {
                        doc.pageId = problem.pageId
                        problem.objectId?.let { doc.selection = setOf(it) }
                        if (problem.fix == ProblemFix.EXTEND) doc.edit("Extend cut lines") { Problems.extended(it, problem) }
                        if (problem.fix == ProblemFix.EXTEND_TO_BLEED) doc.edit("Extend to bleed") { before ->
                            val page = before.page(problem.pageId) ?: return@edit before
                            before.withObject(problem.pageId, problem.objectId.orEmpty()) { Problems.extendedToBleed(page, it) }
                        }
                    },
                ),
                onText = {
                    doc.pageId = problem.pageId
                    problem.objectId?.let { doc.selection = setOf(it) }
                },
            )
        }
    }
}

private fun objectSetter(doc: PrintDoc, thing: PrintObject, key: String, step: String, value: Double, limits: Limits?, set: (PrintObject, Double) -> PrintObject): Setter {
    val on = doc.pageId
    return Setter("${thing.id}/$key", step, value, limits) { document, typed -> document.withObject(on, thing.id) { set(it, typed) } }
}

/** Where the chosen object is, how large, how far turned and on which layer. */
@Composable
private fun ObjectPanel(doc: PrintDoc, thing: PrintObject) {
    PropertyRows {
        PlaceRows(doc, thing)
        PropertyRow("Layer") {
            SelectField(
                layerOptions(doc), thing.layer, { layer -> doc.editSelected("Move ${thing.name} to another layer") { it.onLayer(layer) } }, "Layer", Modifier.weight(1f),
            )
        }
    }
}

/** The document's layers to choose from, each with its colour. */
private fun layerOptions(doc: PrintDoc) = doc.document.layers.map { layer ->
    Option(layer.id, layer.name, picture = { Canvas(Modifier.size(10.dp)) { drawCircle(Ink(layer.role.rgb).color()) } })
}

@Composable
private fun PlaceRows(doc: PrintDoc, thing: PrintObject) {
    val far = Limits(-5000.0, 5000.0, soft = true, fills = false)
    AxisPair(
        doc, "Position",
        objectSetter(doc, thing, "x", "Move ${thing.name}", thing.frame.x.mm, far) { it, value -> it.placed(it.frame.copy(x = Length(value))) },
        objectSetter(doc, thing, "y", "Move ${thing.name}", thing.frame.y.mm, far) { it, value -> it.placed(it.frame.copy(y = Length(value))) },
    )
    val linked = doc.sizeLinked
    val shape = if (thing.frame.width.mm > 0) thing.frame.height.mm / thing.frame.width.mm else 1.0
    PairField(
        "Size", "W" to "H",
        part(doc, objectSetter(doc, thing, "width", "Resize ${thing.name}", thing.frame.width.mm, sizeLimits) { it, value ->
            it.placed(it.frame.copy(width = Length(value), height = if (linked) Length(value * shape) else it.frame.height))
        }),
        part(doc, objectSetter(doc, thing, "height", "Resize ${thing.name}", thing.frame.height.mm, sizeLimits) { it, value ->
            it.placed(it.frame.copy(height = Length(value), width = if (linked && shape > 0) Length(value / shape) else it.frame.width))
        }),
        unit = Measure.Millimetres, linked = linked, onLinked = { doc.sizeLinked = it },
    )
    val turn = objectSetter(doc, thing, "rotation", "Rotate ${thing.name}", thing.rotation, null) { it, value -> it.placed(it.frame, ((value % 360) + 360) % 360) }
    DefaultRow(doc, "Rotation", turn, 0.0, "0°") {
        val bound = bind(doc, it)
        Dial(thing.rotation, bound.onSet, "Rotation", onLive = bound.onLive, zero = com.isycat.compose.ditto.Zero.Up, clockwise = true)
        NumberField(thing.rotation, bound.onSet, "Rotation", Modifier.weight(1f), Measure.Degrees, bound.onLive, turnLimits, decimals = 1, onBack = bound.onBack)
    }
}

/** What a switch reads as in the words of a menu. */
private fun onOff(on: Boolean) = if (on) "On" else "Off"

/** The number that [read] gives of all of [things]; null where they differ, or where one has none. */
private fun <T> shared(things: List<T>, read: (T) -> Double?): Double? {
    val first = things.firstOrNull()?.let(read) ?: return null
    return first.takeIf { things.all { thing -> read(thing)?.let { abs(it - first) < 1e-6 } == true } }
}

/** How a number of all [chosen] objects is read and set. It has no value where they differ, and one that is set goes to each. */
private fun manySetter(doc: PrintDoc, chosen: List<PrintObject>, step: String, limits: Limits?, read: (PrintObject) -> Double?, set: (PrintObject, Double) -> PrintObject): Setter {
    val on = doc.pageId
    return Setter(null, step, shared(chosen, read), limits) { document, typed -> chosen.fold(document) { held, thing -> held.withObject(on, thing.id) { set(it, typed) } } }
}

/** What several objects have in common: their places and sizes, their layer, and the look of shapes or of texts alone. A setting they differ in reads Mixed. */
@Composable
private fun ManyPanel(doc: PrintDoc, chosen: List<PrintObject>) {
    val far = Limits(-5000.0, 5000.0, soft = true, fills = false)
    val count = "${chosen.size} objects"
    PropertyRows {
        AxisPair(
            doc, "Position",
            manySetter(doc, chosen, "Move $count", far, { it.frame.x.mm }) { it, value -> it.placed(it.frame.copy(x = Length(value))) },
            manySetter(doc, chosen, "Move $count", far, { it.frame.y.mm }) { it, value -> it.placed(it.frame.copy(y = Length(value))) },
        )
        PairField(
            "Size", "W" to "H",
            part(doc, manySetter(doc, chosen, "Resize $count", sizeLimits, { it.frame.width.mm }) { it, value -> it.placed(it.frame.copy(width = Length(value))) }),
            part(doc, manySetter(doc, chosen, "Resize $count", sizeLimits, { it.frame.height.mm }) { it, value -> it.placed(it.frame.copy(height = Length(value))) }),
            unit = Measure.Millimetres,
        )
        PropertyRow("Rotation") {
            val turn = manySetter(doc, chosen, "Rotate $count", null, { it.rotation }) { it, value -> it.placed(it.frame, ((value % 360) + 360) % 360) }
            val bound = bind(doc, turn)
            NumberField(turn.value, bound.onSet, "Rotation", Modifier.weight(1f), Measure.Degrees, bound.onLive, turnLimits, decimals = 1, onBack = bound.onBack)
        }
        PropertyRow("Layer") {
            SelectField(
                layerOptions(doc), chosen.map { it.layer }.distinct().singleOrNull(),
                { layer -> doc.editSelected("Move $count to another layer") { it.onLayer(layer) } }, "Layer", Modifier.weight(1f),
            )
        }
        val shapes = chosen.filterIsInstance<Shape>()
        val texts = chosen.filterIsInstance<TextFrame>()
        // Its layer gives a line for a cutter its colour and style.
        if (shapes.size == chosen.size && shapes.none { doc.document.layer(it.layer)?.role?.line == true }) {
            PropertyRow("Fill") {
                InkField(doc, "Fill", shapes[0].fill, "Set fill", none = true, mixed = shapes.any { it.fill != shapes[0].fill }) { thing, ink -> (thing as Shape).copy(fill = ink) }
            }
            PropertyRow("Line") {
                InkField(doc, "Line", shapes[0].stroke?.ink, "Set line colour", none = true, mixed = shapes.any { it.stroke?.ink != shapes[0].stroke?.ink }) { thing, ink -> (thing as Shape).inked(ink) }
            }
            if (shapes.any { it.stroke != null }) PropertyRow("Line width") {
                LengthField(doc, "Line width", manySetter(doc, shapes, "Set line width", lineWidthLimits, { (it as Shape).stroke?.width?.mm }) { it, value -> (it as Shape).copy(stroke = it.stroke?.copy(width = Length(value))) })
            }
        }
        if (texts.size == chosen.size) {
            PropertyRow("Type size") {
                val size = manySetter(doc, texts, "Set type size", typeSizeLimits, { (it as TextFrame).style.sizePt }) { it, value -> (it as TextFrame).copy(style = it.style.copy(sizePt = value)) }
                val bound = bind(doc, size)
                NumberField(size.value, bound.onSet, "Type size", Modifier.weight(1f), Measure.Points, bound.onLive, typeSizeLimits, onBack = bound.onBack)
            }
            PropertyRow("Colour") {
                InkField(doc, "Colour", texts[0].style.ink, "Set text colour", mixed = texts.any { it.style.ink != texts[0].style.ink }) { thing, ink -> (thing as TextFrame).copy(style = thing.style.copy(ink = ink ?: thing.style.ink)) }
            }
        }
    }
}

/** The shape with a line of colour [ink], as wide as before; without a line for null. */
private fun Shape.inked(ink: Ink?): Shape = copy(stroke = ink?.let { Stroke(it, stroke?.width ?: Length(0.5)) })

/** The kinds of font, as Google Fonts sorts them. */
private val FONT_KINDS = listOf("Serif", "Sans serif", "Display", "Handwriting", "Monospace")

@Composable
private fun CharacterPanel(doc: PrintDoc, frame: TextFrame) {
    fun style(step: String, change: (com.isycat.dittoprint.model.TextStyle) -> com.isycat.dittoprint.model.TextStyle) = doc.editSelected(step) { (it as? TextFrame)?.let { text -> text.copy(style = change(text.style)) } ?: it }
    val info = PrintFonts.info(frame.style.family)
    PropertyRows {
        PropertyRow("Font") {
            val used = doc.document.pages.flatMap { page -> page.objects.filterIsInstance<TextFrame>().map { it.style.family } }.distinct().sorted()
            val online = PrintPrefs.onlineFonts
            fun option(family: String, group: String): Option<String> {
                val known = PrintFonts.info(family)
                val styles = known?.faces?.size ?: 0
                val detail = if (known == null) "Not there" else if (!online && !PrintFonts.offline(family)) "Not downloaded" else if (known.bundled) "Bundled" else if (styles == 1) "1 style" else "$styles styles"
                return Option(family, family, detail = detail, group = group, font = PrintFonts.nameFont(family))
            }
            var kind by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(online) { if (online) PrintFonts.wantNames() }
            val listed = PrintFonts.listed
            val heading = "${if (online) "All" else "Offline"} fonts, ${spaced(listed.size)}"
            SelectField(
                used.map { option(it, "In this document") } + listed.map { option(it.name, heading) },
                frame.style.family,
                { family ->
                    val to = PrintFonts.info(family)?.nearest(frame.style.weight, frame.style.italic)
                    style("Set font") { it.copy(family = family, weight = to?.weight ?: it.weight, italic = to?.italic ?: it.italic) }
                },
                "Font", Modifier.weight(1f), enabled = PrintFonts.ready, search = "Search fonts",
                onPreview = { family -> if (family != null) PrintFonts.want(family, frame.style.weight, frame.style.italic) },
                filters = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("All", kind == null, { kind = null })
                        for (each in FONT_KINDS) Chip(each, kind == each, { on -> kind = if (on) each else null })
                    }
                    SwitchRow("Online fonts", online, PrintPrefs::chooseOnlineFonts)
                },
                passes = { family -> kind == null || PrintFonts.info(family)?.kind == kind },
            )
        }
        PropertyRow("Weight") {
            val weights = (info?.faces?.filter { it.italic == frame.style.italic }?.map { it.weight } ?: listOf(frame.style.weight)).distinct().sorted()
            SelectField(
                (weights + frame.style.weight).distinct().sorted().map { Option(it, PrintFonts.weightName(it)) }, frame.style.weight,
                { weight -> style("Set weight") { it.copy(weight = weight) } }, "Weight", Modifier.weight(1f),
            )
        }
        PropertyRow("Style") {
            val bold = frame.style.weight >= 600
            com.isycat.compose.ditto.SegmentedToggles(
                listOf(
                    Choice("bold", "Bold", PrintIcons.Bold, iconOnly = true), Choice("italic", "Italic", PrintIcons.Italic, iconOnly = true, enabled = info?.italics != false || frame.style.italic),
                    Choice("underline", "Underline", PrintIcons.Underline, iconOnly = true),
                ),
                setOfNotNull("bold".takeIf { bold }, "italic".takeIf { frame.style.italic }, "underline".takeIf { frame.style.underline }),
                { on ->
                    val wanted = if (("bold" in on) == bold) frame.style.weight else if (bold) 400 else 700
                    val to = info?.nearest(wanted, "italic" in on)
                    style("Set text style") { it.copy(weight = to?.weight ?: wanted, italic = to?.italic ?: ("italic" in on), underline = "underline" in on) }
                },
                Modifier.weight(1f), fill = true,
            )
        }
        PropertyRow("Size") {
            val bound = bind(doc, objectSetter(doc, frame, "size", "Set type size", frame.style.sizePt, typeSizeLimits) { it, value -> (it as TextFrame).copy(style = it.style.copy(sizePt = value)) })
            NumberField(frame.style.sizePt, bound.onSet, "Size", Modifier.weight(1f), Measure.Points, bound.onLive, typeSizeLimits, sum = bound.sum, onSum = bound.onSum, onBack = bound.onBack)
        }
        PropertyRow("Colour") { InkField(doc, "Colour", frame.style.ink, "Set text colour") { thing, ink -> (thing as TextFrame).copy(style = thing.style.copy(ink = ink ?: thing.style.ink)) } }
        PropertyRow("Tracking") {
            val bound = bind(doc, objectSetter(doc, frame, "tracking", "Set tracking", frame.style.tracking * 100, trackingLimits) { it, value -> (it as TextFrame).copy(style = it.style.copy(tracking = value / 100)) })
            NumberField(frame.style.tracking * 100, bound.onSet, "Tracking", Modifier.weight(1f), Measure.Percent, bound.onLive, trackingLimits, decimals = 0, onBack = bound.onBack)
        }
    }
}

/** The text style of [frame], and what makes one of its look. */
@Composable
private fun TextStyleRow(doc: PrintDoc, frame: TextFrame) {
    val styles = doc.document.textStyles
    val named = styles.firstOrNull { it.name == frame.textStyle }
    PropertyRow(
        "Text style", changed = named?.name?.takeIf { named.style != frame.style },
        onBack = { named?.let { back -> doc.editSelected("Go back to ${back.name}") { thing -> (thing as? TextFrame)?.copy(style = back.style) ?: thing } } },
    ) {
        SelectField(
            styles.map { Option(it.name, it.name, detail = "${mm(Length(it.style.sizePt))} pt") }, named?.name,
            { name -> styles.firstOrNull { it.name == name }?.let { to -> doc.editSelected("Set text style $name") { thing -> (thing as? TextFrame)?.copy(style = to.style, textStyle = name) ?: thing } } },
            "Text style", Modifier.weight(1f), placeholder = "None",
            actions = listOfNotNull(
                named?.let { MenuItem("Make ${it.name} look like this", enabled = it.style != frame.style, why = "This text looks as ${it.name} does.", onClick = { doc.edit("Change the text style ${it.name}") { before -> before.withTextStyle(it.name, frame.style) } }) },
                MenuItem("New style from this text", DittoIcons.Add, onClick = {
                    val base = "${frame.style.family} ${mm(Length(frame.style.sizePt))} pt"
                    val name = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base, $it" }.first { made -> styles.none { it.name == made } }
                    val on = doc.pageId
                    doc.edit("Add the text style $name") { before -> before.withObject(on, frame.id) { (it as TextFrame).copy(textStyle = name) }.withTextStyle(name, frame.style) }
                }),
            ),
        )
    }
}

@Composable
private fun ParagraphPanel(doc: PrintDoc, frame: TextFrame) {
    PropertyRows {
        TextStyleRow(doc, frame)
        PropertyRow("Align") {
            SegmentedChoice(
                listOf(
                    Choice(TextAlign.LEFT, "Left", PrintIcons.AlignLeft, iconOnly = true), Choice(TextAlign.CENTRE, "Centre", PrintIcons.AlignCentre, iconOnly = true),
                    Choice(TextAlign.RIGHT, "Right", PrintIcons.AlignRight, iconOnly = true), Choice(TextAlign.JUSTIFY, "Justify", PrintIcons.Justify, iconOnly = true),
                ),
                frame.style.align,
                { align -> doc.editSelected("Align text") { (it as? TextFrame)?.let { text -> text.copy(style = text.style.copy(align = align)) } ?: it } }, Modifier.weight(1f), fill = true,
            )
        }
        PropertyRow("Leading") {
            val bound = bind(doc, objectSetter(doc, frame, "leading", "Set leading", frame.style.leading * 100, leadingLimits) { it, value -> (it as TextFrame).copy(style = it.style.copy(leading = value / 100)) })
            NumberField(frame.style.leading * 100, bound.onSet, "Leading", Modifier.weight(1f), Measure.Percent, bound.onLive, leadingLimits, decimals = 0, onBack = bound.onBack)
        }
        PropertyRow("Space above") {
            LengthField(doc, "Space above", objectSetter(doc, frame, "space-above", "Set space above", frame.style.spaceAbove.mm, spaceLimits) { it, value -> (it as TextFrame).copy(style = it.style.copy(spaceAbove = Length(value))) })
        }
        PropertyRow("Space below") {
            LengthField(doc, "Space below", objectSetter(doc, frame, "space-below", "Set space below", frame.style.spaceBelow.mm, spaceLimits) { it, value -> (it as TextFrame).copy(style = it.style.copy(spaceBelow = Length(value))) })
        }
        SwitchRow("Hyphenate", frame.style.hyphenate, { on ->
            doc.editSelected(if (on) "Hyphenate text" else "Stop hyphenating text") { (it as? TextFrame)?.let { text -> text.copy(style = text.style.copy(hyphenate = on)) } ?: it }
        })
    }
}

@Composable
private fun TextFramePanel(doc: PrintDoc, frame: TextFrame) {
    PropertyRows {
        PlaceRows(doc, frame)
        PropertyRow("Columns") {
            CountField(doc, "Columns", objectSetter(doc, frame, "columns", "Set columns", frame.columns.toDouble(), counts(1, 12)) { it, value -> (it as TextFrame).copy(columns = value.toInt()) })
        }
        PropertyRow("Inset") { LengthField(doc, "Inset", objectSetter(doc, frame, "inset", "Set text inset", frame.inset.mm, spaceLimits) { it, value -> (it as TextFrame).copy(inset = Length(value)) }) }
        PropertyRow("Vertical") {
            SegmentedChoice(
                listOf(
                    Choice(VerticalAlign.TOP, "Top", PrintIcons.AlignTop, iconOnly = true), Choice(VerticalAlign.MIDDLE, "Middle", PrintIcons.AlignMiddle, iconOnly = true),
                    Choice(VerticalAlign.BOTTOM, "Bottom", PrintIcons.AlignBottom, iconOnly = true),
                ),
                frame.vertical,
                { vertical -> doc.editSelected("Align text in its frame") { (it as? TextFrame)?.copy(vertical = vertical) ?: it } }, Modifier.weight(1f), fill = true,
            )
        }
    }
}

/** A colour of the chosen objects, [mixed] where they differ in it: shown as it changes, one undo step when the picker closes. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.InkField(doc: PrintDoc, name: String, ink: Ink?, step: String, none: Boolean = false, mixed: Boolean = false, set: (PrintObject, Ink?) -> PrintObject) {
    val ids = doc.selection
    val on = doc.pageId
    fun all(document: com.isycat.dittoprint.model.PrintDocument, value: Ink?) = ids.fold(document) { held, id -> held.withObject(on, id) { set(it, value) } }
    ColourField(
        if (mixed) Paint.Mixed else ink?.let { Paint.Solid(it.color()) } ?: Paint.None, { color -> doc.finish(step) { all(it, color.ink()) } }, name, Modifier.weight(1f),
        onLive = { color -> doc.live { all(it, color.ink()) } }, opacity = true, onNone = if (none) ({ doc.edit(step) { all(it, null) } }) else null,
        // A line for the cutter is not printed.
        warning = if (doc.selected.any { doc.document.layer(it.layer)?.role?.line == true }) "" else pressWarning(doc, ink.takeIf { !mixed }),
    )
}

@Composable
private fun ShapePanel(doc: PrintDoc, shape: Shape) {
    val line = doc.document.layer(shape.layer)?.role?.line == true
    PropertyRows {
        // Its layer gives a line for a cutter its colour and style.
        if (line) RoleRow(doc, shape) else {
            PropertyRow("Fill") { InkField(doc, "Fill", shape.fill, "Set fill", none = true) { thing, ink -> (thing as Shape).copy(fill = ink) } }
            PropertyRow("Line") {
                InkField(doc, "Line", shape.stroke?.ink, "Set line colour", none = true) { thing, ink -> (thing as Shape).inked(ink) }
            }
            shape.stroke?.let { stroke ->
                PropertyRow("Line width") {
                LengthField(doc, "Line width", objectSetter(doc, shape, "line-width", "Set line width", stroke.width.mm, lineWidthLimits) { it, value -> (it as Shape).copy(stroke = it.stroke?.copy(width = Length(value))) })
                }
            }
        }
        if (shape.kind == ShapeKind.RECTANGLE || shape.kind == ShapeKind.ROUNDED_RECTANGLE) PropertyRow("Corner radius") {
            LengthField(doc, "Corner radius", objectSetter(doc, shape, "radius", "Set corner radius", shape.cornerRadius.mm, smallLimits) { it, value ->
                (it as Shape).copy(cornerRadius = Length(value), kind = if (value > 0) ShapeKind.ROUNDED_RECTANGLE else ShapeKind.RECTANGLE)
            })
        }
        if (shape.kind == ShapeKind.POLYGON) PropertyRow("Sides") {
            CountField(doc, "Sides", objectSetter(doc, shape, "sides", "Set sides", shape.sides.toDouble(), counts(3, 64)) { it, value -> (it as Shape).copy(sides = value.toInt()) })
        }
    }
}

/** What a cutter does along [thing], which is on a layer of lines: the layer it is on. */
@Composable
private fun RoleRow(doc: PrintDoc, thing: PrintObject) = PropertyRow("Role") {
    SelectField(
        doc.document.layers.filter { it.role.line }.map { Option(it.id, it.role.label, picture = { Canvas(Modifier.size(10.dp)) { drawCircle(Ink(it.role.rgb).color()) } }) }, thing.layer,
        { id -> doc.editSelected("Set line role") { it.onLayer(id) } }, "Role", Modifier.weight(1f),
    )
}

@Composable
private fun LinePanel(doc: PrintDoc, line: PathLine) {
    val layer = doc.document.layer(line.layer)
    PropertyRows {
        PropertyRow("Length") { com.isycat.compose.ditto.ReadValue(mm(line.length), Modifier.weight(1f), unit = "mm") }
        if (layer?.role?.line == true) RoleRow(doc, line)
        else if (line.closed && line.fill != null) {
            // A filled path has no line of its own to set.
            PropertyRow("Fill") { InkField(doc, "Fill", line.fill, "Set fill colour") { thing, ink -> (thing as PathLine).copy(fill = ink ?: thing.fill) } }
        } else {
            PropertyRow("Colour") { InkField(doc, "Colour", line.stroke.ink, "Set line colour") { thing, ink -> (thing as PathLine).copy(stroke = thing.stroke.copy(ink = ink ?: thing.stroke.ink)) } }
            PropertyRow("Width") {
                LengthField(doc, "Line width", objectSetter(doc, line, "line-width", "Set line width", line.stroke.width.mm, lineWidthLimits) { it, value -> (it as PathLine).copy(stroke = it.stroke.copy(width = Length(value))) })
            }
        }
        SwitchRow("Closed", line.closed, { on -> doc.editSelected(if (on) "Close line" else "Open line") { (it as? PathLine)?.copy(closed = on) ?: it } })
    }
}

@Composable
private fun PicturePanel(doc: PrintDoc, picture: Picture) {
    PropertyRows {
        PropertyRow("Fit") {
            SegmentedChoice(PictureFit.entries.map { Choice<PictureFit?>(it, it.label) }, picture.fit.takeIf { picture.crop == null }, { fit -> doc.editSelected("Set picture fit") { (it as? Picture)?.copy(fit = fit ?: it.fit, crop = null) ?: it } }, Modifier.weight(1f), fill = true)
        }
        PropertyRow("Resolution") { com.isycat.compose.ditto.ReadValue(picture.dpi?.let { "${it.toInt()}" } ?: "Unknown", Modifier.weight(1f), unit = if (picture.dpi != null) "DPI" else "") }
        PropertyRow("File") { com.isycat.compose.ditto.ReadValue(picture.source.ifEmpty { "None" }, Modifier.weight(1f)) }
    }
}

@Composable
private fun CodePanel(doc: PrintDoc, code: com.isycat.dittoprint.model.Code) {
    val modules = code.modules()
    PropertyRows {
        PropertyRow("Text") {
            com.isycat.compose.ditto.Field(
                code.text, { text -> doc.editSelected("Set the QR code's text") { (it as? com.isycat.dittoprint.model.Code)?.copy(text = text) ?: it } }, "Text", Modifier.weight(1f),
                placeholder = "A link or other text",
                error = if (code.text.isNotEmpty() && modules == null) "The text is longer than ${com.isycat.dittoprint.model.QrCode.MOST_BYTES} bytes, the most a code here holds" else null,
            )
        }
        if (modules != null) {
            PropertyRow("Squares") { com.isycat.compose.ditto.ReadValue("${modules.code.size} × ${modules.code.size}, each ${mm(modules.module)}", Modifier.weight(1f), unit = "mm") }
            // Phones read squares of about 0.4 mm and larger.
            if (modules.module.mm < 0.4) NoticeBar("Squares under 0.4 mm may not scan.", tone = Tone.Warning, inPanel = true)
        }
    }
}

fun PrintDoc.delete() {
    val ids = selection
    if (ids.isEmpty()) return
    val on = pageId
    val what = selected.singleOrNull()?.name ?: "${ids.size} objects"
    edit("Delete $what") { it.removing(on, ids) }
}

fun PrintDoc.duplicate() {
    val on = pageId
    val copied = selected
    if (copied.isEmpty()) return
    val made = mutableSetOf<String>()
    edit(if (copied.size == 1) "Duplicate ${copied[0].name}" else "Duplicate ${copied.size} objects") { before ->
        copied.asReversed().fold(before) { held, thing ->
            held.adding(on) { id ->
                made += id
                val moved = thing.placed(thing.frame.movedBy(Length(5.0), Length(5.0))).named(held.freeName(on, thing.name))
                when (moved) {
                    is TextFrame -> moved.copy(id = id)
                    is Picture -> moved.copy(id = id)
                    is Shape -> moved.copy(id = id)
                    is PathLine -> moved.copy(id = id)
                    is com.isycat.dittoprint.model.Code -> moved.copy(id = id)
                }
            }?.first ?: held
        }
    }
    selection = made
}

fun PrintDoc.reorder(front: Boolean) {
    val ids = selection
    if (ids.isEmpty()) return
    edit(if (front) "Bring to front" else "Send to back") { before ->
        val page = before.page(pageId) ?: return@edit before
        val carried = page.objects.filter { it.id in ids }
        val rest = page.objects.filterNot { it.id in ids }
        before.withPage(page.copy(objects = if (front) carried + rest else rest + carried))
    }
}

/** Moves the chosen objects by [dx] and [dy] millimetres: one step for each press of an arrow. */
fun PrintDoc.nudge(dx: Double, dy: Double) {
    if (selection.isEmpty()) return
    val what = selected.singleOrNull()?.name ?: "${selection.size} objects"
    editSelected("Move $what") { it.placed(it.frame.movedBy(Length(dx), Length(dy))) }
}

/** A font some text is set in that is not there, with the first text that uses it. [text] says why, and [download] fetches it where that can be done. */
class MissingFont(val text: String, val pageId: String, val objectId: String, val download: (() -> Unit)?)

/** The fonts of [doc]'s text that are not there: a name no list has, one the web did not give, or one that is not downloaded. */
fun missingFonts(doc: PrintDoc): List<MissingFont> = doc.document.pages.flatMap { page ->
    page.objects.filterIsInstance<TextFrame>().mapNotNull { frame -> whyMissing(frame.style)?.let { why -> MissingFont(why, page.id, frame.id, { PrintFonts.download(frame.style) }.takeIf { PrintFonts.info(frame.style.family) != null }) } }
}.distinctBy { it.text }

/** Why [style]'s own font is not drawn, and what stands in for it; null where it is there or still being read. */
internal fun whyMissing(style: com.isycat.dittoprint.model.TextStyle): String? {
    val some = PrintFonts.has(style.family)
    return when {
        style.family in PrintFonts.missing && !some -> "The font ${style.family} could not be read. ${PrintFonts.DEFAULT} stands in for it."
        !PrintFonts.notDownloaded(style) -> null
        some -> "${style.family} ${PrintFonts.weightName(style.weight)}${if (style.italic) " italic" else ""} is not downloaded. Another style is used."
        else -> "${style.family} is not downloaded. ${PrintFonts.DEFAULT} is used."
    }
}
