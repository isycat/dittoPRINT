package com.isycat.dittoprint.editor

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onKeyEvent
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
import com.isycat.editormodule.host.ProgramAbout
import toolkit.appshell.keys.KeyChord
import toolkit.appshell.keys.KeyCodes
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
        // The plus after the tabs opens the home page in a tab (see PrintDocuments); Ctrl N stays a blank page's.
        // Ctrl with =, - and 0 zooms the page here, so the interface's size has no keys until the person gives it some.
        standardKeys = mapOf(Command.NEW.id to listOf(KeyChord(KeyCodes.T, control = true))) +
            listOf(Command.LARGER_INTERFACE, Command.SMALLER_INTERFACE, Command.INTERFACE_AS_SET).associate { it.id to emptyList() },
        menu = { state -> listOf(toolkit.ui.MenuItem("Blank page", BLANK_PAGE_KEYS, PrintIcons.Page) { state.newDocument() }) + menu(state) },
        body = { content ->
            content()
            over()
        },
        showsWarnings = true,
        about = ProgramAbout("", version = version, mark = { ProgramIcon.Mark }, wordmark = { Wordmark() }),
        start = { state -> PrintStart(state, program) },
        pages = { state -> listOf(generalPage(state), licencesPage()) },
    )
    return program
}

/** The General page of Preferences: the interface and files rows every ditto program has, then dittoPRINT's own. */
private fun generalPage(state: HostDocuments) = toolkit.appshell.PreferencesPage.of("General", PrintIcons.Sliders, "The interface, files and the view") {
    listOf(
        toolkit.appshell.interfaceSection(state.settings.interfaceSettings),
        toolkit.appshell.filesSection(state.settings.interfaceSettings).let { files ->
            com.isycat.compose.ditto.SettingsSection(
                files.name,
                if (!PrintPrefs.canOfferFileTypes) files.settings else files.settings + toolkit.appshell.switchSetting(
                    "Offer to open dittoPRINT’s files on a double-click", "Asks once, in a bar under the title bar, whether .dittoprint files open in dittoPRINT",
                    PrintPrefs.offerFileTypes, true, PrintPrefs::chooseOfferFileTypes,
                ),
            )
        },
        com.isycat.compose.ditto.SettingsSection(
            "View",
            listOf(
                toolkit.appshell.switchSetting(
                    "Dynamic grid", "The folded view's ground grid shows round the object; off, it fades from the middle of the view",
                    PrintPrefs.dynamicGrid, PrintPrefs.DEFAULT_DYNAMIC_GRID, PrintPrefs::chooseDynamicGrid,
                ),
            ),
        ),
    )
}

/** Its modules, with those of the plugins, [plugins], and the card files they open, [cards]. */
fun dittoPrintModules(plugins: List<EditorExtension> = emptyList(), cards: List<com.isycat.cardstudio.cards.CardFileType> = emptyList()): List<EditorExtension> =
    listOf(PrintModule(cards)) + plugins

/** The keys that make a blank page, as menus say them. */
private const val BLANK_PAGE_KEYS = "Ctrl+N"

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
    // It has the keyboard as it comes, so that Ctrl N makes a blank page here too, where no document hears it.
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(Unit) { keyboard.requestFocus() }
    Box(Modifier.fillMaxSize().onKeyEvent { event -> event.isBlankPage.also { if (it) state.newDocument() } }.focusRequester(keyboard).focusable()) {
        HostStart(
            state, program,
            actions = listOf(
                StartAction("Blank page", "A4, to draw on", toolkit.ui.Icons.Plus, keyCaps(BLANK_PAGE_KEYS)) { state.newDocument() },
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
                    "All ${com.isycat.dittoprint.model.KirigamiPreset.entries.size} presets, and your own", { allKirigami = true }, androidx.compose.ui.Modifier.padding(top = 16.dp),
                    kind = com.isycat.compose.ditto.ButtonKind.Text, icon = PrintIcons.Grid,
                )
            },
            search = "Search presets and files",
            presetsName = "New from a preset",
            beside = setup?.let { doc ->
                {
                    KirigamiSetup(doc, onCreate = {
                        state.show(doc, PrintType)
                        setup = null
                    }, onClose = { setup = null })
                }
            } ?: custom?.let { size ->
                {
                    CustomSizeSetup(size, onCreate = {
                        open(size.document())
                        custom = null
                    }, onClose = { custom = null })
                }
            },
        )
    }
}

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
            Preset("Custom size", PresetDrawings.custom, line = "Width × height, mm") { custom(false) },
        ),
    ),
    PresetGroup(
        "Posters and photos",
        listOf(
            Preset("Poster", PresetDrawings.poster, line = "A1 on 9 A4 sheets") { open(PrintDocument(pages = listOf(page(Size(Length(594.0), Length(841.0)), margins = Length(20.0))), nextId = 2)) },
            Preset("Photo sheet", PresetDrawings.photos, line = "90 × 90 mm, 6 on A4") { open(PrintDocument.sheet(GridLayout.PHOTO_SHEET)) },
        ),
    ),
    PresetGroup(
        "Labels and stickers",
        listOf(
            Preset("Address labels", PresetDrawings.labels, line = "63.5 × 38.1 mm") { open(PrintDocument.sheet(GridLayout.LABELS)) },
            Preset("Stickers", PresetDrawings.stickers, line = "Cut line round each") { open(PrintDocument.sheet(GridLayout.STICKERS)) },
            Preset("Name badges", PresetDrawings.badges, line = "One badge per row") { open(PrintDocument.merge(GridLayout.NAME_BADGES)) },
        ),
    ),
    PresetGroup(
        CARDS,
        listOf(
            Preset("Card sheet", PresetDrawings.cards, line = "63 × 88 mm, 9 on A4") { open(PrintDocument.sheet(GridLayout.CARD_SHEET)) },
            Preset("Tarot sheet", PresetDrawings.tarot, line = "70 × 120 mm, 4 on A4") { open(PrintDocument.sheet(GridLayout.TAROT)) },
            Preset("Business cards", PresetDrawings.business, line = "85 × 55 mm, 10 on A4") { open(PrintDocument.sheet(GridLayout.BUSINESS_CARDS)) },
            Preset("From spreadsheet", PresetDrawings.fromTable, line = "One card per row") { open(PrintDocument.merge(GridLayout.CARD_SHEET)) },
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
