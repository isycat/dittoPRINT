package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.backSide
import com.isycat.dittoprint.model.turnsOverTop
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.compose.ditto.DittoIcons
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.carryingObjects
import com.isycat.dittoprint.model.withSheetPages
import com.isycat.dittoprint.model.PrintFormat
import com.isycat.dittoprint.model.Side
import com.isycat.dittoprint.model.sides
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PrintObject
import com.isycat.editormodule.CarryTarget
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.DocumentSnapshot
import com.isycat.editormodule.extension.EditorDocument
import toolkit.appshell.keys.KeyAction
import toolkit.files.FileStore
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import toolkit.ui.model.Edit
import toolkit.ui.model.UndoStack

/** What a press on the page does. */
enum class ToolKind(val label: String) {
    SELECT("Select"), TEXT("Text"), PICTURE("Picture"), CODE("QR code"), RECTANGLE("Rectangle"), ROUNDED_RECTANGLE("Rounded rectangle"),
    POLYGON("Polygon"), ELLIPSE("Ellipse"), PATH("Path"), CUT_LINE("Cut line"), CREASE("Crease"), PERFORATION("Perforation"), GLUE("Glue area"),
}

/** What a right press can be on. */
enum class MenuOn { OBJECT, CARD, PANEL, GROUND }

/** A print document open in the editor: the document, what is chosen in it, and its undo steps. */
class PrintDoc(
    val context: DocumentContext, file: FilePath, document: PrintDocument, untitled: Boolean, importing: Importing? = null,
    /** The directory that the files the document names are looked for in, for as long as it is open. Saving elsewhere names them from there. */
    val folder: FilePath? = file.parent.takeIf { !untitled },
) : EditorDocument {
    override var file: FilePath by mutableStateOf(file)
        private set
    override var untitled by mutableStateOf(untitled)
        private set
    /** The name without its extension, whose place the icon takes. A drawing that is brought in keeps the name of its file. */
    override val title: String get() = importing?.name ?: file.nameWithoutExtension
    override val icon: ImageVector get() = when {
        importing != null -> PrintIcons.Lines
        document.kind == DocumentKind.SHEET -> PrintIcons.CardSheet
        document.kind == DocumentKind.KIRIGAMI -> PrintIcons.Kirigami
        else -> DittoIcons.Description
    }

    /** The drawing that is being brought in, while its lines are given their roles. The document is empty until then. */
    var importing: Importing? by mutableStateOf(importing)
        private set

    /** Makes the document of the drawing as [state] says, to work on from here. */
    fun finishImport(state: Importing) {
        val made = state.document()
        document = made
        importing = null
    }
    override val undo = UndoStack()
    override val editedBeside: Boolean get() = true

    /** What another program carries over this document. */
    internal val carrying: Carrying = Carrying({ context.files }, { context.scope }, { PrintHost.documents?.open(it) }, { notice = it }) { load, at -> land(this, load, at) }.also {
        it.everywhere = ::landsAnywhere
        it.dialogOpen = { exporting != null || gridPresets || tableImport != null }
    }
    override val carryTarget: CarryTarget get() = carrying


    var document by mutableStateOf(document.withSheetPages())
        private set
    private var saved by mutableStateOf(this.document)
    override val dirty: Boolean get() = importing == null && document !== saved

    /** The document as it was before a change that is shown live, while one is. */
    private var held: PrintDocument? by mutableStateOf(null, referentialEqualityPolicy())

    /** The document without the change that is shown live. */
    val started: PrintDocument get() = held ?: document

    private var shownPage by mutableStateOf(document.pages.first().id)
    var pageId: String
        get() = if (document.page(shownPage) != null) shownPage else document.pages.first().id
        set(value) {
            shownPage = value
            chosen = emptySet()
        }
    val page: Page get() = document.page(pageId) ?: document.pages.first()

    private var chosen by mutableStateOf(emptySet<String>())
    var selection: Set<String>
        get() = chosen.filterTo(mutableSetOf()) { page.find(it) != null }
        set(value) {
            if (value.isNotEmpty()) {
                chosenItems = emptySet()
                onBack = false
            }
            // Grouped objects are chosen together.
            chosen = page.withGroups(value)
            if (editing != null && editing !in value) editing = null
            if (cropping != null && chosen != setOf(cropping)) cropping = null
        }
    val selected: List<PrintObject> get() = page.objects.filter { it.id in chosen }

    private var chosenItems by mutableStateOf(emptySet<String>())

    /** The items of a sheet that are chosen, by id. Items and objects are not chosen together. */
    var items: Set<String>
        get() = if (chosenItems.isEmpty()) chosenItems else document.items.mapNotNullTo(LinkedHashSet()) { item -> item.id.takeIf { it in chosenItems } }
        set(value) {
            if (value.isNotEmpty()) selection = emptySet()
            chosenItems = value
        }

    /** The one item that is chosen, by id; null where none or several are. */
    var item: String?
        get() = items.singleOrNull()
        set(value) {
            items = setOfNotNull(value)
        }

    /** What the last right press was on, for the menu that opens there. */
    var menuOn by mutableStateOf(MenuOn.GROUND)

    /** Where the last right press was, on the page it was over. */
    var menuAt = com.isycat.dittoprint.model.Point.ORIGIN

    /** Puts back what the drag that goes on now has changed and ends it; null while there is none. */
    var dragging: (() -> Unit)? = null

    /** What a drag of the chosen cards of a sheet does now. */
    internal val cardDrag = CardDrag()

    /** What a drag of a page in the Pages panel does now. */
    internal val pageDrag = PageDrag(this)

    /** Ends the drag that goes on now with nothing changed. False where there is none. */
    fun cancelDrag(): Boolean {
        val cancel = dragging ?: return false
        dragging = null
        cancel()
        return true
    }

    private var inUse by mutableStateOf(ToolKind.SELECT)
    var tool: ToolKind
        get() = inUse
        set(value) {
            inUse = value
            if (value != ToolKind.SELECT) onBack = false
            // The bar's button for a family of tools shows the one used last.
            when (value) {
                ToolKind.RECTANGLE -> lastShape = 0
                ToolKind.ROUNDED_RECTANGLE -> lastShape = 1
                ToolKind.POLYGON -> lastShape = 2
                ToolKind.CUT_LINE -> lastLine = 0
                ToolKind.CREASE -> lastLine = 1
                ToolKind.PERFORATION -> lastLine = 2
                else -> {}
            }
        }
    /** Whether the sheet's measure tool is in use, and the two ends of what it last measured. */
    var measure by mutableStateOf(false)
    var measured: Pair<com.isycat.dittoprint.model.Point, com.isycat.dittoprint.model.Point>? by mutableStateOf(null)

    var lastShape by mutableStateOf(0)
        private set
    var lastAlign by mutableStateOf(0)
    var lastSpread by mutableStateOf(0)
    var lastLine by mutableStateOf(0)
        private set

    /** The grid last picked from the Grid tool's family, by its place there. */
    var lastGrid by mutableStateOf(0)

    private var sidesOf: PrintDocument? = null
    private var sidesMade: List<Side> = emptyList()

    /** Whether the view of a sheet is turned to its back. Drawing on the sheet or choosing what is drawn there turns it to the front. */
    var onBack by mutableStateOf(false)

    private var backOf: PrintDocument? = null
    private var backOver = false
    private var backMade: PrintDocument? = null

    /** The back of the sheets, as it lies when the paper is turned over the way the Printer export says; null while the view shows the front. */
    val shownBack: PrintDocument?
        get() {
            if (!onBack || document.kind != DocumentKind.SHEET || document.grid?.printBacks != true) return null
            val over = turnsOverTop(document.sheet, export.turnOn == com.isycat.dittoprint.export.TurnOn.LONG_EDGE)
            if (backOf !== document || backOver != over) {
                backMade = document.backSide(over)
                backOf = document
                backOver = over
            }
            return backMade
        }

    /** The sides that picture files are made of: each sheet or page, followed by its back where it prints backs. */
    val sides: List<Side>
        get() {
            if (sidesOf !== document) {
                sidesMade = document.sides()
                sidesOf = document
            }
            return sidesMade
        }

    /** Whether the grid presets are open over the document. */
    var gridPresets: Boolean by mutableStateOf(false)

    /** The table being brought in, while its dialog is open. */
    var tableImport: TableImport? by mutableStateOf(null)

    /** The section of the export dialog that is open, or null while it is closed. */
    var exporting: ExportKind? by mutableStateOf(null)

    /** The export plugin the dialog shows in place of [exporting]'s own page, by id; null for none. */
    var exportPlugin: String? by mutableStateOf(null)

    /** The tools on its action bar, for quick search. */
    var tools: List<com.isycat.compose.ditto.Tool> = emptyList()

    /** Runs the last export again, or null before the first. */
    var exportedAs: (() -> Unit)? by mutableStateOf(null)

    /** What the export dialog was last set to, kept while the document is open. */
    val export = ExportSettings()

    /** What the last export came to, shown over the page until it is closed. */
    var notice: ExportNotice? by mutableStateOf(null)

    /** What is marked in the text that is typed, or where its cursor is. */
    internal var typedAt: IntRange = 0..0

    /** The text frame whose text is being typed on the page, by id. */
    var editing: String? by mutableStateOf(null)

    /** The picture that is being cropped, by id: its frame is sized and the picture is moved under it. */
    var cropping: String? by mutableStateOf(null)
    val cropped: Picture? get() = (cropping?.let { page.find(it) } as? Picture)?.takeIf { selection == setOf(it.id) && it.pixelWidth > 0 && it.pixelHeight > 0 }

    /** The text frame that is waiting for the frame its text goes on in to be pressed, by id. */
    var continuing: String? by mutableStateOf(null)

    /** Whether a drag is changing what is chosen now: its size shows under it. */
    var changing by mutableStateOf(false)

    /** Whether the four margins are set together, and whether a width and height keep their proportions. */
    var marginsLinked by mutableStateOf(true)
    var sizeLinked by mutableStateOf(false)

    init {
        context.scope.launch { PrintFonts.load(context.scope) }
    }

    val view = PageView()

    /** The view of the page that is worked on: on a sheet document, of the sheet whose objects are chosen and drawn. */
    val pageView: PageView get() = if (document.kind != DocumentKind.SHEET) view else view.of(sheetCorner(document, sheetIndex))

    /** The sheet whose objects are worked on, counted from 0. */
    val sheetIndex: Int get() = document.pages.indexOfFirst { it.id == pageId }.coerceAtLeast(0)
    val pictures = Pictures(this)

    /** When each card file on the sheet had changed last as it was read. */
    val cardTimes = HashMap<FilePath, Long?>()

    /** When the document last came to the front, as [PrintHost.looks] counts. */
    var seen: Int = 0

    /** The panel of a kirigami pattern that is chosen, by id. */
    var panel: String? by mutableStateOf(null)

    /** The fold of a kirigami pattern that is chosen on the flat sheet, by the name of its step. */
    var fold: String? by mutableStateOf(null)

    /** The layers of a sheet whose images show in the Layers panel, by id. */
    var openLayers by mutableStateOf(emptySet<String>())

    /** How the folded pattern is looked at. */
    val folded = FoldedLook()

    /** The layer of a sheet that is chosen in the Layers panel, by id: its settings show at the right. */
    var sheetLayer: String? by mutableStateOf(null)

    /** The layers whose objects are folded away in the Layers panel, by id. */
    var closedLayers by mutableStateOf(emptySet<String>())

    /** The unfinished line of the path tool, in page millimetres. */
    var drawing by mutableStateOf(emptyList<com.isycat.dittoprint.model.Point>())

    /** Makes [change] as one undo step called [name]. A change shown live before it is part of the step. */
    fun edit(name: String, change: (PrintDocument) -> PrintDocument) {
        keepTyped()
        val before = held ?: document
        held = null
        val after = settled(before, change(before))
        if (after == before) {
            document = before
            return
        }
        undo.perform(object : Edit {
            override val name = name
            override fun apply() {
                document = after
            }

            override fun revert() {
                document = before
            }
        })
    }

    /** [after], made of [before], with the objects on a sheet's cards where their cards now are, and a page for each sheet. */
    private fun settled(before: PrintDocument, after: PrintDocument) = after.carryingObjects(before).withSheetPages()

    /** Makes [change] to the document as it shows now, live changes included, as one undo step back to before them. */
    fun finish(name: String, change: (PrintDocument) -> PrintDocument) {
        val shown = document
        edit(name) { change(shown) }
    }

    /** Shows [change] without an undo step, as a drag does until it ends. Each one starts from the document before the first. */
    fun live(change: (PrintDocument) -> PrintDocument) {
        keepTyped()
        val before = held ?: document.also { held = it }
        document = settled(before, change(before))
    }

    /** Whether [held] is the document as it was before the typing that goes on. */
    private var typing = false

    /** Shows [change], made by typing, without an undo step until [keepTyped]. */
    fun type(change: (PrintDocument) -> PrintDocument) {
        if (held == null) {
            held = document
            typing = true
        }
        document = settled(document, change(document))
    }

    /** Makes what was typed one undo step. Any other change does so first, as it would start from the document without the typed text. */
    fun keepTyped() {
        if (!typing) return
        typing = false
        edit("Type text") { document }
    }

    /** Keeps what was shown live as one undo step called [name]. */
    fun keep(name: String) {
        if (held != null) edit(name) { document }
    }

    /** Puts back the document as it was before the live change. */
    fun back() {
        keepTyped()
        held?.let { document = it }
        held = null
    }

    /** Changes the chosen objects of the page, as one step. */
    fun editSelected(name: String, change: (PrintObject) -> PrintObject) {
        val ids = selection
        val on = pageId
        edit(name) { ids.fold(it) { doc, id -> doc.withObject(on, id, change) } }
    }

    fun liveSelected(change: (PrintObject) -> PrintObject) {
        val ids = selection
        val on = pageId
        live { ids.fold(it) { doc, id -> doc.withObject(on, id, change) } }
    }

    fun editPage(name: String, change: (Page) -> Page) {
        val on = pageId
        edit(name) { doc -> doc.page(on)?.let { doc.withPage(change(it)) } ?: doc }
    }

    override fun snapshot(): DocumentSnapshot {
        val taken = document
        return object : DocumentSnapshot {
            override suspend fun write(files: FileStore, file: FilePath) {
                val beside = pastedBeside(taken, files, file)
                files.write(file, PrintFormat.write(if (file.parent == folder) taken else taken.withSources { beside[it] ?: named(pictures.path(it), file.parent) }).encodeToByteArray())
            }

            override fun savedAs(file: FilePath) {
                this@PrintDoc.file = file
                untitled = false
                saved = taken
            }
        }
    }

    /** Pasted pictures were kept with the program while the document had no file: they are put beside [file], and [document]'s names for them are given with the new ones. */
    private suspend fun pastedBeside(document: PrintDocument, files: FileStore, file: FilePath): Map<String, String> {
        val pasted = PrintHost.pasted ?: return emptyMap()
        val directory = file.parent ?: return emptyMap()
        val sources = LinkedHashSet<String>()
        document.withSources { source -> source.also { if (pictures.path(it).startsWith(pasted)) sources += it } }
        return sources.filter { files.kind(pictures.path(it)) != null }.associateWith { source ->
            named(files.keepPicture(directory, pictures.path(source).nameWithoutExtension, files.read(pictures.path(source))), directory)
        }
    }

    /** How the document names [file]: from its own directory where the file is in there, else by the whole path. */
    fun sourceOf(file: FilePath): String = named(file, folder)

    private fun named(file: FilePath, from: FilePath?): String = if (from != null && file.startsWith(from)) file.relativeTo(from) else file.text

    override val keyActions = listOf(KeyAction(START_KEY) { PrintHost.documents?.showStart() }, KeyAction(EXPORT_KEY) { exportAgain() })

    override fun commands(): List<toolkit.ui.MenuItem> =
        if (importing != null) emptyList() else listOf(toolkit.ui.MenuItem("Export…", PrintHost.documents?.settings?.keymap?.label(EXPORT_KEY).takeIf { exportedAs == null }, PrintIcons.Export, enabled = exports) { openExport() }) +
            listOfNotNull(exportedAs?.let { toolkit.ui.MenuItem("Export again", PrintHost.documents?.settings?.keymap?.label(EXPORT_KEY), enabled = exports) { exportAgain() } })

    override fun keyLeft(event: KeyEvent): Boolean = pageKey(this, event)

    @Composable
    override fun Content(modifier: Modifier) = PrintEditor(this, modifier)
}

/** [path] as its system writes it: with \ where it begins with a drive. */
internal fun pathText(path: String): String = if (path.getOrNull(1) == ':') path.replace('/', '\\') else path
