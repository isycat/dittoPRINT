package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Preset
import com.isycat.compose.ditto.PresetGroup
import com.isycat.compose.ditto.StartAction
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Guides
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.SheetLayout
import com.isycat.dittoprint.model.Size
import com.isycat.editormodule.Command
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.frame.HostStart
import com.isycat.editormodule.host.EditorProgram
import com.isycat.editormodule.host.HostDocuments
import com.isycat.editormodule.host.HostMenu
import com.isycat.editormodule.host.PANELS
import toolkit.ui.MenuItem
import com.isycat.editormodule.host.ProgramAbout
import toolkit.appshell.keys.KeyChord
import toolkit.appshell.keys.KeyCodes
import toolkit.appshell.keys.KeyContext
import toolkit.appshell.keys.KeyDeclaration
import toolkit.ui.keyCaps

/** The product directory in the person's home, and the maker. */
const val PRODUCT = "dittoprint"
const val COMPANY = "isycat"

/** The program, the same on every platform but for the platform's own entries of its [menu] and the dialogs drawn [over] its window. */
fun dittoPrint(version: String, menu: (HostDocuments) -> List<toolkit.ui.MenuItem> = { emptyList() }, over: @Composable () -> Unit = {}): EditorProgram {
    lateinit var program: EditorProgram
    program = EditorProgram(
        id = "dittoprint",
        name = "dittoPRINT",
        // Its icon has colours of its own, where the host draws one named here in the accent: each platform gives its window [ProgramIcon].
        icon = null,
        documentIcon = { PrintIcons.Page },
        mainView = "the page",
        newMakesDocument = true,
        // New makes a blank page; the plus after the tabs shows the start.
        onNewTab = { it.showStart() },
        // Ctrl with =, - and 0 zooms the page here, so the interface's size has no keys until the person gives it some.
        standardKeys = PAGE_KEYS,
        menu = menu,
        menuOrder = ::menuWithLicences,
        body = { content ->
            content()
            over()
            if (Licences.open) LicencesDialog()
        },
        showsWarnings = true,
        about = ProgramAbout("", version = version, mark = { ProgramIcon.Mark }, wordmark = { Wordmark() }),
        start = { state -> PrintStart(state, program) },
        pages = { state -> listOf(generalPage(state), pluginsPage(state)) },
        searchables = ::printSearchables,
    )
    return program
}

/** What quick search finds beside the host's own: the tools of the document in front, and a new document of each preset. */
internal fun printSearchables(state: HostDocuments): List<toolkit.ui.SearchResult> {
    val front = state.front as? PrintDoc
    val tools = front?.takeIf { it.importing == null }?.tools.orEmpty().flatMap { listOf(it) + it.family }.distinctBy { it.name }
    val open = { document: PrintDocument -> state.show(PrintType.started(state.documentContext, document), PrintType) }
    val presets = presetGroups(open) {}.flatMap { it.presets }.filterNot { it.name.startsWith("Custom") }
    return tools.map { tool -> toolkit.ui.SearchResult(tool.name, "Tools", toolkit.ui.SearchKind.COMMAND, tool.icon, tool.keys.joinToString("+").ifEmpty { null }, tool.enabled, local = true, run = tool.onPick) } +
        presets.map { preset -> toolkit.ui.SearchResult("New ${preset.name.lowercase()}", "Presets", toolkit.ui.SearchKind.COMMAND, PrintIcons.Page, run = preset.onOpen) } +
        KirigamiPreset.offered.map { preset -> toolkit.ui.SearchResult("New ${preset.label.lowercase()}", "Kirigami", toolkit.ui.SearchKind.COMMAND, PrintIcons.Kirigami) { open(PrintDocument.kirigami(Kirigami(preset))) } }
}

/** The host's own menu order, with the licences after About. Temporary: the host's About is to have a place for a link to them. */
private fun menuWithLicences(state: HostDocuments, host: HostMenu): List<MenuItem> = buildList {
    val line = MenuItem.SEPARATOR
    add(host.new)
    addAll(host.program + line + host.open + host.recent + host.save + host.saveAs + host.close)
    host.showInFileManager?.let(::add)
    addAll(listOf(line) + host.document + line + host.undo + host.redo + line)
    host.leftPanels?.let(::add)
    if (host.panels.isNotEmpty() && host.program.none { it.label == PANELS }) add(MenuItem(PANELS, children = host.panels))
    addAll(host.overPanels + host.quickSearch + host.preferences + host.shortcuts)
    host.about?.let(::add)
    add(MenuItem("Third-party licences") { Licences.open = true })
    add(line)
    host.quit?.let(::add)
}

/** The General page of Preferences: the interface and files rows every ditto program has, then dittoPRINT's own. */
private fun generalPage(state: HostDocuments) = toolkit.appshell.PreferencesPage.of("General", PrintIcons.Sliders, "The interface, files and the view") {
    listOf(
        toolkit.appshell.interfaceSection(state.settings.interfaceSettings),
        toolkit.appshell.filesSection(state.settings.interfaceSettings).let { files ->
            com.isycat.compose.ditto.SettingsSection(
                files.name,
                if (!PrintPrefs.canOfferFileTypes) files.settings else files.settings + toolkit.appshell.switchSetting(
                    "Ask to make dittoPRINT the default app for .dittoprint files", "Asks at startup while another app opens .dittoprint files",
                    PrintPrefs.offerFileTypes, true, PrintPrefs::chooseOfferFileTypes,
                ),
            )
        },
        com.isycat.compose.ditto.SettingsSection(
            "View",
            listOf(
                toolkit.appshell.switchSetting(
                    "Dynamic grid", "In the folded view, the grid surrounds the object. When off, the grid is centred in the view.",
                    PrintPrefs.dynamicGrid, PrintPrefs.DEFAULT_DYNAMIC_GRID, PrintPrefs::chooseDynamicGrid,
                ),
            ),
        ),
    )
}

/** Its modules, with those of the plugins, [plugins], and the card files they open, [cards]. */
fun dittoPrintModules(plugins: List<EditorExtension> = emptyList(), cards: List<com.isycat.cardstudio.cards.CardFileType> = emptyList()): List<EditorExtension> =
    listOf(PrintModule(cards)) + plugins

/** The key that shows the start from a document, as the plus after the tabs does. */
internal val START_KEY = KeyDeclaration("start", "Home", "Shows the start page, where documents are opened and begun", KeyContext("dittoprint", "dittoPRINT"), listOf(KeyChord(KeyCodes.T, control = true)))

/** The key that exports again with the last choices, or asks for them the first time. */
internal val EXPORT_KEY = KeyDeclaration("export", "Export again", "Exports with the last choices, or opens Export the first time", KeyContext("dittoprint", "dittoPRINT"), listOf(KeyChord(KeyCodes.E, control = true)))

/** What shows with no document open: a blank page, opening a file, what was open lately, and the presets to start from. */
@Composable
internal fun PrintStart(state: HostDocuments, program: EditorProgram) {
    val keymap = state.settings.keymap
    // The kirigami preset being set up beside the tiles, as the document it becomes.
    var setup by remember { mutableStateOf<PrintDoc?>(null) }
    // The size being typed beside the tiles for a new page or card sheet.
    var custom by remember { mutableStateOf<CustomSize?>(null) }
    // The New kirigami page stands in place of the start page while it is open.
    var allKirigami by remember { mutableStateOf(false) }
    if (allKirigami) return NewKirigamiPage(state) { allKirigami = false }
    val open = { document: PrintDocument -> state.show(PrintType.started(state.documentContext, document), PrintType) }
    val beside = setup?.let { doc ->
        kirigamiSetup(doc, onCreate = {
            state.show(doc, PrintType)
            setup = null
        }, onClose = { setup = null })
    } ?: custom?.let { size ->
        customSizeSetup(size, onCreate = {
            open(size.document())
            custom = null
        }, onClose = { custom = null })
    }
    SetupBeside(beside) {
        HostStart(
            state, program,
            actions = listOf(
                StartAction("Blank page", "A4, to draw on", toolkit.ui.Icons.Plus, keyCaps(keymap.label(Command.NEW))) { state.newDocument() },
                StartAction("Open…", "A document saved before", toolkit.ui.Icons.Directory, keyCaps(keymap.label(Command.OPEN))) { state.chooseFile() },
                StartAction("Import SVG or DXF", "Lines to cut, fold or print", PrintIcons.Lines) { state.askOpen("Import SVG or DXF", listOf("*.svg", "*.dxf"), "Drawings") { state.open(it) } },
            ),
            recent = recentWithPictures(state, program),
            presets = withCardMakers(presetGroups(open) {
                setup = null
                custom = CustomSize(it)
            }, cardMakers(state)) + kirigamiPresets(
                setup?.document?.kirigami?.preset, { preset ->
                    custom = null
                    setup = PrintType.started(state.documentContext, PrintDocument.kirigami(Kirigami(preset)))
                }, { open(PrintDocument.blankSheet()) },
            ),
            below = {
                com.isycat.compose.ditto.Button(
                    "All ${com.isycat.dittoprint.model.KirigamiPreset.offered.size} presets, and your own", { allKirigami = true }, androidx.compose.ui.Modifier.padding(top = 16.dp),
                    kind = com.isycat.compose.ditto.ButtonKind.Text, icon = PrintIcons.Grid,
                )
            },
            search = "Search presets and files",
            presetsName = "New from a preset",
        )
    }
}

/** The keys that differ from the host's: the interface's size has none, as Ctrl with =, - and 0 zooms the page. */
internal val PAGE_KEYS: Map<String, List<KeyChord>> =
    listOf(Command.LARGER_INTERFACE, Command.SMALLER_INTERFACE, Command.INTERFACE_AS_SET).associate { it.id to emptyList() }

/** A new card of each card maker the program loaded, named as its files are. */
private fun cardMakers(state: HostDocuments): List<Preset> = CardFiles.types.map { cards -> Preset(cards.name, PresetDrawings.card, line = "Plugin") { state.new(cards) } }

/** The start page's groups with that of the card makers before the cards; without it where the program has none. */
internal fun withCardMakers(groups: List<PresetGroup>, makers: List<Preset>): List<PresetGroup> =
    if (makers.isEmpty()) groups else groups.flatMap { if (it.name == CARDS) listOf(PresetGroup("Card makers", makers), it) else listOf(it) }

private const val CARDS = "Cards"

private fun page(size: Size, columns: Int = 1, margins: Length = Length(15.0)) = Page("page-1", size, margins = Insets.all(margins), guides = Guides(columns = columns))

/** The presets of the start page, in its groups. Each opens a new document through [open]; a custom size is typed first, through [custom]. */
private fun presetGroups(open: (PrintDocument) -> Unit, custom: (cards: Boolean) -> Unit): List<PresetGroup> = listOf(
    PresetGroup(
        "Pages",
        listOf(
            Preset("Page", PresetDrawings.page, line = "A4, 210 × 297 mm") { open(PrintDocument.blankPage()) },
            Preset("Booklet", PresetDrawings.booklet, line = "A5, folded from A4") {
                open(PrintDocument(pages = listOf(page(Paper.A5.size, margins = Length(12.0))), layout = SheetLayout.BOOKLET, nextId = 2))
            },
            Preset("Leaflet", PresetDrawings.leaflet, line = "A4, three panels") {
                open(PrintDocument(pages = listOf(page(Paper.A4.size.turned(), columns = 3, margins = Length(10.0))), nextId = 2))
            },
            Preset("Poster", PresetDrawings.poster, line = "A1 on 9 A4 sheets") { open(PrintDocument(pages = listOf(page(Size(Length(594.0), Length(841.0)), margins = Length(20.0))), nextId = 2)) },
            Preset("Custom size", PresetDrawings.custom, line = "Width × height, mm") { custom(false) },
        ),
    ),
    PresetGroup(
        CARDS,
        listOf(
            Preset("Card sheet", PresetDrawings.cards, line = "63 × 88 mm, 9 on A4") { open(PrintDocument.sheet(GridLayout.CARD_SHEET)) },
            Preset("Tarot sheet", PresetDrawings.tarot, line = "70 × 120 mm, 4 on A4") { open(PrintDocument.sheet(GridLayout.TAROT)) },
            Preset("Business cards", PresetDrawings.business, line = "85 × 55 mm, 10 on A4") { open(PrintDocument.sheet(GridLayout.BUSINESS_CARDS)) },
            Preset("Custom card size", PresetDrawings.custom, line = "Width × height, mm") { custom(true) },
        ),
    ),
)

/** The program's name as it writes it. */
@Composable
private fun Wordmark() = com.isycat.compose.ditto.Text(
    androidx.compose.ui.text.buildAnnotatedString {
        append("ditto")
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Ditto.colors.primary)) { append("PRINT") }
    },
    style = Ditto.type.headline.copy(fontWeight = FontWeight.Normal), color = Ditto.colors.onSurface,
)
