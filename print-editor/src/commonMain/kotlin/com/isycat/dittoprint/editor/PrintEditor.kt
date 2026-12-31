package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.DialogLayer
import com.isycat.dittoprint.model.PrintObject
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.rememberTextMeasurer
import com.isycat.dittoprint.model.parentName
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.TextFrame
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.ActionBar
import com.isycat.compose.ditto.ContextMenu
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.BarPlace
import com.isycat.compose.ditto.Fact
import com.isycat.compose.ditto.Guide
import com.isycat.compose.ditto.GuideActions
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.NoticeBar
import com.isycat.compose.ditto.PanelArea
import com.isycat.compose.ditto.PanelPlaces
import com.isycat.compose.ditto.Rulers
import com.isycat.compose.ditto.SplitButton
import com.isycat.compose.ditto.StatusLine
import com.isycat.compose.ditto.Tone
import com.isycat.compose.ditto.Tool
import com.isycat.compose.ditto.ViewEye
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Frames
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.Problems
import com.isycat.dittoprint.model.Rect
import kotlinx.coroutines.launch

internal val editorPlaces = KeptPlaces("editor") { saved ->
    PanelPlaces(KIRIGAMI_PANELS_LEFT + PAGE_PANELS_LEFT + SHEET_PANELS_LEFT, KIRIGAMI_PANELS_RIGHT + PAGE_PANELS_RIGHT + SHEET_PANELS_RIGHT, emptySet(), mapOf(Edge.Left to 264.dp, Edge.Right to 308.dp), saved)
}

/** A print document in its tab: the page in a view that fills it, with rulers, floating panels, the action bar and the status text over it. */
@Composable
fun PrintEditor(doc: PrintDoc, modifier: Modifier = Modifier) {
    doc.importing?.let { return ImportEditor(doc, it, modifier) }
    val sheet = doc.document.kind == DocumentKind.SHEET
    val kirigami = doc.document.kind == DocumentKind.KIRIGAMI && doc.document.kirigami != null
    if (sheet) LaunchedEffect(doc) { doc.followCards() }
    val folded = kirigami && doc.folded.main
    val places = editorPlaces.panels
    val bar = editorPlaces.bar
    editorPlaces.Keeps()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val fallback = Ditto.type.body.fontFamily
    // How high a frame must be to hold its text, measured at 10 pixels to a millimetre.
    val textHeight: (TextFrame) -> Length = { frame -> Length(layText(frame, 10f, PageArt(measurer, fallback), density).height / 10.0 + frame.inset.mm * 2) }
    val panels = if (sheet) sheetPanels(doc) else if (kirigami) kirigamiPanels(doc) else pagePanels(doc)
    val keys = panels.map { it.key }
    doc.carrying.reach = with(density) { 6.dp.toPx() }
    ScrollsAtEdges(doc)
    Box(modifier.fillMaxSize().onGloballyPositioned { doc.carrying.origin = it.positionInWindow() }) {
    DialogLayer(Modifier.fillMaxSize(), dialogs = {
        if (doc.exporting != null) ExportDialog(doc)
        if (doc.gridPresets) GridPresetsDialog(doc)
        if (doc.tableImport != null) TableImportDialog(doc)
    }) {
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().viewGround()) {
            val left = if (places.docked(Edge.Left, keys)) places.width(Edge.Left) + COLUMN else 0.dp
            val right = if (places.docked(Edge.Right, keys)) places.width(Edge.Right) + COLUMN else 0.dp
            val narrow = maxWidth < NARROW
            editorPlaces.Fits(narrow)
            val (pageLeft, pageRight) = editorPlaces.room.beside(left, right, narrow)
            val room = with(density) {
                // Beside the ruler, and above the action bar.
                PxRect((pageLeft + PageView.RULER_WIDTH + PageView.RULER_GAP).toPx(), (if (narrow) 40.dp + PANELS_BUTTON else 48.dp).toPx(), (maxWidth - pageRight - 24.dp).toPx(), (maxHeight - OVER_BAR).toPx())
            }
            val rulers = !folded && PrintPrefs.rulers
            doc.view.room = room
            FitsView(doc, room)
            // A pan reads its place here without composing the editor again.
            val window by remember(doc, density, maxWidth, maxHeight, rulers, left) {
                derivedStateOf {
                    with(density) {
                        PageView.window(androidx.compose.ui.geometry.Size(maxWidth.toPx(), maxHeight.toPx()), density, rulers, left.toPx(), doc.view.origin.x)
                    }
                }
            }
            doc.view.window = window
            if (folded) FoldedCanvas(doc)
            else if (sheet) ContextMenu({ canvasMenu(doc) }) { SheetCanvas(doc, Modifier.endsLayerLook(doc)) }
            else ContextMenu({ canvasMenu(doc) }) { PageCanvas(doc) }
            if (rulers) PageRulers(doc, sheet, left, right)
            if (sheet) SheetStart(doc, left, right)
            val top = if (rulers) 36.dp else MARGIN
            PanelsButton(places, narrow, Modifier.align(if (narrow) Alignment.TopCenter else Alignment.TopStart).padding(start = if (narrow) 0.dp else 44.dp, top = top))
            PanelArea(places, panels.map { it.asGround(doc.carrying) }, margins = panelMargins(narrow, top))
            if (kirigami) KirigamiSecondView(doc, right)
            // The bars stand in the room the second view leaves.
            val aside = if (kirigami && doc.folded.second) (if (folded) left else left + 44.dp) to right + MARGIN + with(density) { doc.folded.wide.toDp() } else 0.dp to 0.dp
            if (folded) FoldedOverlays(doc, left, right, aside, bar)
            val tools = if (sheet) sheetTools(doc, textHeight) else if (folded) foldedTools(doc) { doc.saveFoldedPicture(measurer) } else pageTools(doc, textHeight)
            SideEffect { doc.tools = tools.flatten() }
            ActionBar(tools, bar, margins = PaddingValues(start = aside.first + MARGIN, end = aside.second + MARGIN, top = MARGIN, bottom = MARGIN))
            Facts(Modifier.align(Alignment.BottomStart), bar) { if (sheet) sheetFacts(doc) else if (kirigami) kirigamiFacts(doc) else statusFacts(doc) }
            if (sheet && doc.document.grid?.printBacks == true) TurnOverButton(doc, Modifier.align(Alignment.TopEnd).padding(top = if (rulers) 48.dp else 12.dp, end = right + 8.dp))
            // Beside the panels' column, and clear of the export button where no panel stands there.
            ViewEye(Modifier.endsLayerLook(doc).align(Alignment.BottomEnd).padding(end = maxOf(right, 240.dp), bottom = 8.dp), bar = bar) {
                if (kirigami) listOf(MenuItem(if (folded) "Flat view" else "Folded view", checked = doc.folded.second, onClick = { doc.folded.second = !doc.folded.second })) + (if (folded) emptyList() else viewMenu(doc))
                else viewMenu(doc)
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(MARGIN).endsLayerLook(doc)) {
                val layers = usedLayers(doc.document)
                val plugin = com.isycat.dittoprint.plugin.ExportPlugins.of(PrintPrefs.exportWith)
                val chosen = ExportKind.entries.firstOrNull { it.name == PrintPrefs.exportWith }
                SplitButton(
                    if (plugin != null) "Export .${plugin.extension}" else if (chosen != null) chosen.does else if (cutOnly(doc)) "Export SVG" else if (!sheet) "Export PDF" else if (layers == 0) "Export" else if (layers == 1) "Export 1 layer" else "Export $layers layers",
                    { doc.openExport() },
                    icon = PrintIcons.Export, large = true, enabled = doc.exports, why = "The sheet has nothing on it yet.",
                ) {
                    ExportKind.entries.map { kind ->
                        MenuItem(kind.label, onClick = {
                            doc.exportPlugin = null
                            doc.exporting = kind
                        })
                    } + com.isycat.dittoprint.plugin.ExportPlugins.all.map { plugin ->
                        MenuItem("${plugin.name} (.${plugin.extension})", onClick = {
                            doc.exportPlugin = plugin.id
                            doc.exporting = ExportKind.PNG
                        })
                    }
                }
            }
            // Over everything else, 56 under the title bar, clear of the ruler.
            doc.notice?.let { notice ->
                NoticeBar(
                    notice.text, Modifier.align(Alignment.TopCenter).padding(top = 56.dp, start = 16.dp, end = 16.dp).widthIn(max = NOTICE_WIDTH), if (notice.failed) Tone.Failed else Tone.Quiet, about = notice.about,
                    actions = listOfNotNull(
                        notice.file?.let { file -> NoticeAction("Show in directory") { PrintHost.reveal(file) } },
                        notice.choose?.let { choose -> NoticeAction("Choose another") { doc.notice = null; choose() } },
                    ), onClose = { doc.notice = null },
                )
            }
            doc.carrying.reading?.let { reading ->
                NoticeBar(
                    "Reading ${reading.done} of ${counted(reading.of, "picture")}", Modifier.align(Alignment.TopCenter).padding(top = 56.dp, start = 16.dp, end = 16.dp).widthIn(max = NOTICE_WIDTH),
                    actions = listOf(NoticeAction("Stop") { reading.stop() }), icon = PrintIcons.Picture,
                )
            }
        }
    }
    CarriedOver(doc.carrying)
    CarriedCards(doc)
    CarriedPage(doc)
    }
}

/** What the panels, the bars and the buttons over a view keep from its edges, as [PanelArea] and the action bar have it. */
internal val MARGIN = 10.dp

/** What a column of panels takes beside its own width. */
internal val COLUMN = MARGIN * 2

/** What stands over the action bar keeps so far from the view's foot. */
internal val OVER_BAR = 70.dp

/** The panels end above the buttons at the foot. */
internal val PANEL_MARGINS = PaddingValues(start = MARGIN, top = MARGIN, end = MARGIN, bottom = 66.dp)

/** The widest a notice gets before its words take another line. */
private val NOTICE_WIDTH = 720.dp

/** Whether the document is only lines for a cutter: a pattern with nothing printed on it. */
internal fun cutOnly(doc: PrintDoc): Boolean = doc.document.kirigami?.let { it.fills.isEmpty() && doc.document.pages.all { page -> page.objects.isEmpty() } } == true

/** What Export makes. Each is a section of the one export dialog. */
enum class ExportKind(val label: String, val group: String, val about: String, val extension: String) {
    PDF("PDF", "Print", "Vector text and lines", "pdf"),
    PRINTER("Printer", "Print", "Both sides, tiles", "pdf"),
    PNG("PNG per layer", "Pictures", "One picture for each layer", "png"),
    SVG("SVG", "Cutting", "Cut, fold, perforation", "svg"),
    DXF("DXF", "Cutting", "Cut, fold, perforation", "dxf"),
    ;

    /** The words of a button that makes it. */
    val does: String get() = if (this == PRINTER) "Print" else "Export ${name}"
}

private class RulerGuides(private val doc: PrintDoc) : GuideActions {
    private fun change(name: String, upright: Boolean, change: (List<Length>) -> List<Length>) = doc.editPage(name) {
        it.copy(guides = if (upright) it.guides.copy(vertical = change(it.guides.vertical)) else it.guides.copy(horizontal = change(it.guides.horizontal)))
    }

    private fun index(guide: Guide) = (guide.key as String).drop(1).toInt()

    override fun onAdd(upright: Boolean, at: Double) = change("Add guide", upright) { it + Length(at) }
    override fun onMove(guide: Guide, to: Double) = change("Move guide", guide.upright) { all -> all.mapIndexed { index, at -> if (index == index(guide)) Length(to) else at } }
    override fun onRemove(guide: Guide) = change("Remove guide", guide.upright) { all -> all.filterIndexed { index, _ -> index != index(guide) } }
}

/** The rulers, composed apart from the editor: they follow each step of a pan and a zoom, the panels do not. */
@Composable
private fun PageRulers(doc: PrintDoc, sheet: Boolean, left: Dp, right: Dp) {
    if (!doc.view.fitted) return
    val things = Rect.around(doc.selected.map { Frames.bounds(it.frame, it.rotation) })
    val chosen = Rect.around(doc.carrying.landing?.frames.orEmpty()) ?: if (!sheet) things else if (things != null) sheetCorner(doc.document, doc.sheetIndex).let { things.movedBy(it.x, it.y) }
    else doc.items.let { items -> if (items.isEmpty()) null else Rect.around(shownCells(doc).filter { it.item.id in items }.map { it.box }) }
    Rulers(
        doc.view.origin, doc.view.scale, Measure.Millimetres,
        chosen = chosen?.let { PxRect(it.x.mm.toFloat(), it.y.mm.toFloat(), it.right.mm.toFloat(), it.bottom.mm.toFloat()) },
        pointer = { doc.view.pointer },
        guides = if (sheet) emptyList() else doc.page.guides.vertical.mapIndexed { index, at -> Guide("v$index", true, at.mm) } + doc.page.guides.horizontal.mapIndexed { index, at -> Guide("h$index", false, at.mm) },
        onGuides = if (sheet) null else remember(doc) { RulerGuides(doc) },
        clear = PaddingValues(start = left, end = right, bottom = PageView.FOOT), depth = PageView.RULER_DEPTH,
    )
}

/** What [facts] says at the view's foot, composed apart from the editor as the zoom is one of them. */
@Composable
private fun Facts(modifier: Modifier, bar: BarPlace, facts: @Composable () -> List<Fact>) =
    StatusLine(facts(), emptyList(), modifier, onView = true, bar = bar)

/** The page or the sheet, as large as the free room of the view holds it. A kirigami stands at its left, clear of the folded view. */
fun PrintDoc.fitView() {
    view.room?.let { view.fit(paperSize, it, atLeft = document.kirigami != null && folded.second) }
}

private val PrintDoc.paperSize get() = if (document.kind == DocumentKind.SHEET) document.sheet else page.size

/** Shows the whole page as the document opens, and again as its [room] or its paper changes, until it is zoomed or moved. */
@Composable
private fun FitsView(doc: PrintDoc, room: PxRect) {
    val paper = doc.paperSize
    LaunchedEffect(doc, room, paper) { if (!doc.view.fitted || doc.view.whole) doc.fitView() }
}

private fun viewMenu(doc: PrintDoc) = listOf(
    MenuItem("Zoom in", keys = "Ctrl+=", onClick = { doc.view.step(closer = true) }),
    MenuItem("Zoom out", keys = "Ctrl+-", onClick = { doc.view.step(closer = false) }),
    MenuItem("Fit the page", keys = "Ctrl+0", onClick = { doc.fitView() }),
    com.isycat.compose.ditto.MenuLine,
    MenuItem("Rulers", checked = PrintPrefs.rulers, onClick = { PrintPrefs.chooseRulers(!PrintPrefs.rulers) }),
    MenuItem("Grid lines", checked = PrintPrefs.gridLines, onClick = { PrintPrefs.chooseGridLines(!PrintPrefs.gridLines) }),
)

/** Chooses all cards of a sheet, or all objects of the page; on a sheet with no cards, or with an object chosen, the objects on it. */
fun PrintDoc.selectAll() {
    if (document.kind == DocumentKind.SHEET && document.items.isNotEmpty() && selection.isEmpty()) {
        items = document.items.map { it.id }.toSet()
        return
    }
    val open = document.layers.filter { it.visible && !it.locked }.map { it.id }.toSet()
    selection = page.objects.filter { it.visible && it.layer in open }.map { it.id }.toSet()
}

/** The quiet text at the view's bottom left: problems, what is chosen, the page and the zoom. */
private fun statusFacts(doc: PrintDoc): List<Fact> {
    val problems = Problems.of(doc.document).size + missingFonts(doc).size
    val page = doc.page
    val paper = Paper.named(page.size)?.name
    val pages = doc.document.pages.size
    return facts(
        problems > 0,
        if (problems == 0) null else if (problems == 1) "1 problem" else "$problems problems",
        chosenWords(doc),
        listOfNotNull(paper, "${mm(page.size.width)} × ${mm(page.size.height)} mm").joinToString(" "),
        doc.document.parentName(doc.pageId) ?: if (pages == 1) "1 page" else "$pages pages",
        "${doc.view.percent}%",
    )
}

/** What is chosen on the page, in words. */
internal fun chosenWords(doc: PrintDoc): String {
    val chosen = doc.selected
    val one = chosen.singleOrNull()
    return when {
        chosen.isEmpty() -> "Nothing selected"
        one == null -> "${chosen.size} objects"
        else -> "${one.kindName()} · X ${mm(one.frame.x)} Y ${mm(one.frame.y)} mm, ${mm(one.frame.width)} × ${mm(one.frame.height)} mm"
    }
}

/** What the status line says, its parts in one text behind the document's state: amber while something is wrong. */
internal fun facts(wrong: Boolean, vararg parts: String?): List<Fact> = listOf(Fact(parts.filterNotNull().joinToString(" · "), state = if (wrong) Tone.Warning else Tone.Good))

/** What kind of thing the object is, in words. */
private fun PrintObject.kindName() = when (this) {
    is TextFrame -> "Text frame"
    is Picture -> "Picture"
    is com.isycat.dittoprint.model.PathLine -> "Path"
    is com.isycat.dittoprint.model.Code -> "QR code"
    is com.isycat.dittoprint.model.Shape -> kind.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal fun tool(doc: PrintDoc, kind: ToolKind, icon: androidx.compose.ui.graphics.vector.ImageVector, key: String, family: List<Tool> = emptyList()) =
    Tool(kind.label, icon, listOf(key), on = doc.tool == kind, family = family) { doc.pick(kind) }

/** Takes up [kind], or puts it away where it is the tool in use. A line half drawn is dropped. */
fun PrintDoc.pick(kind: ToolKind) {
    drawing = emptyList()
    if (editing != null) endTyping()
    if (kind == ToolKind.PICTURE) return PrintHost.askPicture("Place picture") { place(it) }
    tool = if (tool == kind) ToolKind.SELECT else kind
    if (tool != ToolKind.SELECT) {
        selection = emptySet()
        items = emptySet()
        measure = false
    }
}

private fun shapes(doc: PrintDoc) = listOf(
    tool(doc, ToolKind.RECTANGLE, PrintIcons.Rectangle, "R"), tool(doc, ToolKind.ROUNDED_RECTANGLE, PrintIcons.RoundedRectangle, "R"), tool(doc, ToolKind.POLYGON, PrintIcons.Polygon, "R"),
)

/** The tool of the shape in use or used last, with the others in its family. */
internal fun shapeTool(doc: PrintDoc): Tool {
    val shapes = shapes(doc)
    val shape = shapes.firstOrNull { it.on } ?: shapes[doc.lastShape.coerceIn(0, 2)]
    return Tool(shape.name, shape.icon, shape.keys, on = shape.on, family = shapes, onPick = shape.onPick)
}

/** The tool of the line for a cutter in use or used last, with the others in its family. */
internal fun lineTool(doc: PrintDoc): Tool {
    val drawn = listOf(tool(doc, ToolKind.CUT_LINE, PrintIcons.Cut, "C"), tool(doc, ToolKind.CREASE, PrintIcons.Crease, "C"), tool(doc, ToolKind.PERFORATION, PrintIcons.Perforation, "C"))
    // The last of the family needs chosen objects, and this bar shows while none is: C with objects chosen makes it.
    val lines = drawn + Tool("Cut line round selection", PrintIcons.Cut, listOf("C"), enabled = false, why = "Choose the objects first, then press C.") {}
    val line = drawn.firstOrNull { it.on } ?: drawn[doc.lastLine.coerceIn(0, 2)]
    return Tool(line.name, line.icon, line.keys, on = line.on, family = lines, onPick = line.onPick)
}

/** The action bar: what can be made while nothing is chosen, else what can be done with what is. */
private fun pageTools(doc: PrintDoc, textHeight: (TextFrame) -> Length): List<List<Tool>> {
    if (doc.selection.isNotEmpty() && doc.tool == ToolKind.SELECT) return selectionTools(doc, textHeight)
    val shape = shapeTool(doc)
    val line = lineTool(doc)
    if (doc.document.kirigami != null) return kirigamiTools(doc, line, shape)
    return listOf(
        listOf(
            tool(doc, ToolKind.TEXT, PrintIcons.Text, "T"), tool(doc, ToolKind.PICTURE, PrintIcons.AddPicture, "I"), shape,
            tool(doc, ToolKind.ELLIPSE, PrintIcons.Ellipse, "E"), tool(doc, ToolKind.PATH, PrintIcons.Path, "P"),
        ),
        listOf(line),
        // A grid or a kirigami is a document of its own: these open one beside this page.
        if (doc.document.kirigami != null) emptyList() else gridTools(doc).let { grids ->
            val grid = grids[doc.lastGrid.coerceIn(0, grids.size - 1)]
            listOf(Tool(grid.name, grid.icon, listOf("G"), enabled = grid.enabled, why = grid.why, family = grids, onPick = grid.onPick), Tool("Kirigami", PrintIcons.Kirigami, listOf("K")) { doc.newKirigami() })
        },
        listOf(Tool("Add page", PrintIcons.AddPage, listOf("Ctrl", "Shift", "N")) { doc.addPage() }),
    ).filter { it.isNotEmpty() }
}

/** The keys of the page while nothing else has the keyboard. Whether [event] was one of them. */
fun pageKey(doc: PrintDoc, event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown || doc.importing != null || doc.carrying.dialogOpen()) return false
    if (event.key == Key.Escape && doc.cancelDrag()) return true
    val ctrl = event.isCtrlPressed
    val step = if (event.isShiftPressed) 10.0 else 1.0
    if (ctrl && !(doc.document.kirigami != null && doc.folded.main) && doc.view.zoomKey(event, doc::fitView)) return true
    if (doc.document.kind == DocumentKind.SHEET && doc.editing == null) sheetKey(doc, event, ctrl)?.let { return it }
    if (doc.document.kirigami != null && doc.folded.main) {
        when (event.key) {
            Key.Spacebar -> doc.folded.playing = !doc.folded.playing
            Key.MoveHome -> doc.folded.home()
            Key.M -> doc.folded.sizes = !doc.folded.sizes
            Key.PageUp -> doc.stepFold(-1)
            Key.PageDown -> doc.stepFold(1)
            else -> return false
        }
        return true
    }
    when {
        event.key == Key.Escape && doc.cropping != null -> doc.cropping = null
        event.key == Key.Escape -> return doc.stepBack()
        doc.editing != null -> return false
        event.key == Key.Enter && doc.drawing.isEmpty() && doc.selected.singleOrNull() is Picture -> doc.crop(doc.selected.single() as Picture)
        event.key == Key.Enter && doc.drawing.size >= 2 -> doc.finishLine(closed = false)
        event.key == Key.Delete || event.key == Key.Backspace -> if (doc.selection.isEmpty()) return false else doc.delete()
        ctrl && event.key == Key.D -> doc.duplicate()
        ctrl && event.key == Key.C -> if (doc.selection.isEmpty()) return false else doc.copy()
        ctrl && event.key == Key.X -> if (doc.selection.isEmpty()) return false else doc.cut()
        ctrl && event.key == Key.V -> return doc.pasteKey()
        ctrl && event.key == Key.G -> doc.group(!event.isShiftPressed)
        ctrl && event.key == Key.A -> doc.selectAll()
        ctrl && event.isShiftPressed && event.key == Key.N -> doc.addPage()
        ctrl -> return false
        event.key == Key.DirectionLeft -> doc.nudge(-step, 0.0)
        event.key == Key.DirectionRight -> doc.nudge(step, 0.0)
        event.key == Key.DirectionUp -> doc.nudge(0.0, -step)
        event.key == Key.DirectionDown -> doc.nudge(0.0, step)
        event.key == Key.T -> doc.pick(ToolKind.TEXT)
        event.key == Key.I -> doc.pick(ToolKind.PICTURE)
        event.key == Key.Q && !ctrl -> doc.pick(ToolKind.CODE)
        event.key == Key.A && !ctrl && doc.selection.isNotEmpty() -> doc.align(com.isycat.dittoprint.model.AlignTo.entries[doc.lastAlign.coerceIn(0, 5)])
        event.key == Key.D && !ctrl && doc.selection.size > 2 -> doc.distribute(doc.lastSpread == 0)
        event.key == Key.R -> doc.pick(listOf(ToolKind.RECTANGLE, ToolKind.ROUNDED_RECTANGLE, ToolKind.POLYGON)[doc.lastShape.coerceIn(0, 2)])
        event.key == Key.G && !ctrl && doc.selection.size > 1 -> doc.makeGrid()
        event.key == Key.G && !ctrl && doc.selection.isEmpty() && doc.document.kirigami == null ->
            gridTools(doc)[doc.lastGrid.coerceIn(0, 2)].let { if (it.enabled) it.onPick() else return false }
        event.key == Key.K && !ctrl && doc.selection.isEmpty() && doc.document.kirigami == null -> doc.newKirigami()
        event.key == Key.F && doc.document.kirigami != null -> doc.pick(ToolKind.CREASE)
        event.key == Key.E -> doc.pick(ToolKind.ELLIPSE)
        event.key == Key.P -> doc.pick(ToolKind.PATH)
        event.key == Key.C && doc.selection.isNotEmpty() && doc.tool == ToolKind.SELECT -> doc.cutRound()
        event.key == Key.C -> doc.pick(listOf(ToolKind.CUT_LINE, ToolKind.CREASE, ToolKind.PERFORATION)[doc.lastLine.coerceIn(0, 2)])
        else -> return false
    }
    return true
}

/** The keys that do something else on a sheet than on a page: whether [event] is dealt with, or null where the page's keys are asked. */
private fun sheetKey(doc: PrintDoc, event: KeyEvent, ctrl: Boolean): Boolean? {
    val items = doc.items
    val objects = doc.selection.isNotEmpty() || doc.tool != ToolKind.SELECT || doc.drawing.isNotEmpty()
    when {
        event.key == Key.Escape && doc.measure -> doc.measure = false
        event.key == Key.Escape && !objects && (items.isNotEmpty() || doc.sheetLayer != null) -> {
            doc.items = emptySet()
            doc.sheetLayer = null
        }
        !ctrl && event.key == Key.M -> {
            if (doc.tool != ToolKind.SELECT) doc.pick(ToolKind.SELECT)
            doc.measure = !doc.measure
        }
        !ctrl && event.isShiftPressed && event.key == Key.B && doc.document.grid?.printBacks == true -> doc.turnOver()
        !ctrl && event.key == Key.I -> doc.addItems()
        ctrl && event.key == Key.R -> if (items.isEmpty()) doc.reloadItems(null) else items.forEach { doc.reloadItems(it) }
        // A sheet's pages come by themselves, and it is a grid already.
        ctrl && event.key == Key.N || !ctrl && !objects && (event.key == Key.G || event.key == Key.K) -> return false
        items.isEmpty() -> return null
        ctrl && event.key == Key.C -> doc.copyItems(items)
        ctrl && event.key == Key.X -> doc.cutItems(items)
        ctrl && event.key == Key.D -> doc.duplicateItems(items)
        event.key == Key.Delete || event.key == Key.Backspace -> doc.removeItems(items)
        event.key == Key.Enter && doc.item?.let { doc.cardFile(it) } != null -> doc.editCard(doc.item!!)
        else -> return null
    }
    return true
}

/** Escape goes back one step: the unfinished line's last point, then the typing, the tool, and last what is chosen. */
fun PrintDoc.stepBack(): Boolean {
    when {
        drawing.isNotEmpty() -> drawing = emptyList()
        editing != null -> endTyping()
        tool != ToolKind.SELECT -> tool = ToolKind.SELECT
        selection.isNotEmpty() -> selection = emptySet()
        else -> return false
    }
    return true
}
