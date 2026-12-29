package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.isycat.dittoprint.model.Kirigami
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import com.isycat.compose.ditto.Diagram
import com.isycat.compose.ditto.Preset
import com.isycat.compose.ditto.PresetGroup
import com.isycat.compose.ditto.StartAction
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Guides
import com.isycat.dittoprint.model.Insets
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
import toolkit.ui.keyCaps

/** The product directory in the person's home, and the maker. */
const val PRODUCT = "dittoprint"
const val COMPANY = "isycat"

/** The program, the same on every platform. */
fun dittoPrint(version: String): EditorProgram {
    lateinit var program: EditorProgram
    program = EditorProgram(
        id = "dittoprint",
        name = "dittoPRINT",
        icon = PrintIcons.Mark,
        mainView = "the page",
        newMakesDocument = true,
        showsWarnings = true,
        about = ProgramAbout("Pages, cards, stickers and folded boxes, to print and cut.", version = version),
        start = { state -> PrintStart(state, program) },
        pages = { state -> listOf(generalPage(state)) },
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

/** Its modules. */
fun dittoPrintModules(): List<EditorExtension> = listOf(PrintModule())

/** What shows with no document open: a blank page, opening a file, what was open lately, and the presets to start from. */
@Composable
private fun PrintStart(state: HostDocuments, program: EditorProgram) {
    val keymap = state.settings.keymap
    // The kirigami preset being set up beside the tiles, as the document it becomes.
    var setup by remember { mutableStateOf<PrintDoc?>(null) }
    // The size being typed beside the tiles for a new page or card sheet.
    var custom by remember { mutableStateOf<CustomSize?>(null) }
    // The New kirigami page stands in place of the start page while it is open.
    var allKirigami by remember { mutableStateOf(false) }
    if (allKirigami) return NewKirigamiPage(state) { allKirigami = false }
    val open = { document: PrintDocument -> state.show(PrintType.started(state.documentContext, document), PrintType) }
    HostStart(
        state, program,
        actions = listOf(
            StartAction("Blank page", "A4, to draw on", toolkit.ui.Icons.Plus, keyCaps(keymap.label(Command.NEW))) { state.newDocument() },
            StartAction("Open…", "A document saved before", toolkit.ui.Icons.Directory, keyCaps(keymap.label(Command.OPEN))) { state.chooseFile() },
            StartAction("Import SVG or DXF", "Lines to cut, fold or print", PrintIcons.Cut) { state.askOpen("Import SVG or DXF", listOf("*.svg", "*.dxf"), "Drawings") { state.open(it) } },
        ),
        presets = presetGroups(open) {
            setup = null
            custom = CustomSize(it)
        } + kirigamiPresets(
            setup?.document?.kirigami?.preset, { preset ->
                custom = null
                setup = PrintType.started(state.documentContext, PrintDocument.kirigami(Kirigami(preset)))
            }, { open(PrintDocument.blankSheet()) },
        ),
        below = {
            com.isycat.compose.ditto.Button(
                "All ${com.isycat.dittoprint.model.KirigamiPreset.entries.size} presets", { allKirigami = true }, androidx.compose.ui.Modifier.padding(top = 16.dp),
                kind = com.isycat.compose.ditto.ButtonKind.Text, icon = PrintIcons.Grid,
            )
        },
        search = "Search presets and files",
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

private fun page(size: Size, columns: Int = 1, margins: Length = Length(15.0)) = Page("page-1", size, margins = Insets.all(margins), guides = Guides(columns = columns))

/** The presets of the start page, in its groups. Each opens a new document through [open]; a custom size is typed first, through [custom]. */
private fun presetGroups(open: (PrintDocument) -> Unit, custom: (cards: Boolean) -> Unit): List<PresetGroup> = listOf(
    PresetGroup(
        "Pages",
        listOf(
            Preset("Page", Diagrams.page, "A4, 210 × 297 mm") { open(PrintDocument.blankPage()) },
            Preset("Booklet", Diagrams.booklet, "A5, folded from A4") {
                open(PrintDocument(pages = listOf(page(Paper.A5.size, margins = Length(12.0))), layout = SheetLayout.BOOKLET, nextId = 2))
            },
            Preset("Leaflet", Diagrams.leaflet, "A4, three panels") {
                open(PrintDocument(pages = listOf(page(Paper.A4.size.turned(), columns = 3, margins = Length(10.0))), nextId = 2))
            },
            Preset("Custom size", Diagrams.custom, "Width × height, mm") { custom(false) },
        ),
    ),
    PresetGroup(
        "Posters and photos",
        listOf(
            Preset("Poster", Diagrams.poster, "A1 on 9 A4 sheets") { open(PrintDocument(pages = listOf(page(Size(Length(594.0), Length(841.0)), margins = Length(20.0))), nextId = 2)) },
            Preset("Photo sheet", Diagrams.photos, "90 × 90 mm, 6 on A4") { open(PrintDocument.sheet(GridLayout.PHOTO_SHEET)) },
        ),
    ),
    PresetGroup(
        "Labels and stickers",
        listOf(
            Preset("Address labels", Diagrams.labels, "63.5 × 38.1 mm") { open(PrintDocument.sheet(GridLayout.LABELS)) },
            Preset("Stickers", Diagrams.stickers, "Cut line round each") { open(PrintDocument.sheet(GridLayout.STICKERS)) },
            Preset("Name badges", Diagrams.badges, "90 × 54 mm, one for each row") { open(PrintDocument.merge(GridLayout.NAME_BADGES)) },
        ),
    ),
    PresetGroup(
        "Cards",
        listOf(
            Preset("Card sheet", Diagrams.cards, "63 × 88 mm, 9 on A4") { open(PrintDocument.sheet(GridLayout.CARD_SHEET)) },
            Preset("Tarot sheet", Diagrams.tarot, "70 × 120 mm, 4 on A4") { open(PrintDocument.sheet(GridLayout.TAROT)) },
            Preset("Business cards", Diagrams.business, "85 × 55 mm, 10 on A4") { open(PrintDocument.sheet(GridLayout.BUSINESS_CARDS)) },
            Preset("From spreadsheet", Diagrams.fromTable, "One card per row") { open(PrintDocument.merge(GridLayout.CARD_SHEET)) },
            Preset("Custom card size", Diagrams.custom, "Width × height, mm") { custom(true) },
        ),
    ),
)

/** The pictures of the presets, on the tile's 96 by 72 grid. */
private object Diagrams {
    private fun box(x: Int, y: Int, w: Int, h: Int, r: Int = 2) = "M${x + r} ${y}H${x + w - r}Q${x + w} $y ${x + w} ${y + r}V${y + h - r}Q${x + w} ${y + h} ${x + w - r} ${y + h}H${x + r}Q$x ${y + h} $x ${y + h - r}V${y + r}Q$x $y ${x + r} ${y}Z"

    private fun grid(columns: Int, rows: Int, w: Int, h: Int, gap: Int, lit: Int = -1) = Diagram {
        val left = (96 - (columns * w + (columns - 1) * gap)) / 2
        val top = (72 - (rows * h + (rows - 1) * gap)) / 2
        for (row in 0 until rows) for (column in 0 until columns) {
            val path = box(left + column * (w + gap), top + row * (h + gap), w, h)
            if (row * columns + column == lit) part(path) else line(path)
        }
    }

    val page = Diagram {
        line(box(33, 12, 30, 48, 3))
        part(box(38, 18, 20, 12))
        line("M38 37H58M38 43H58M38 49H51")
    }
    val custom = Diagram {
        line(box(30, 14, 28, 38, 2), folds = true)
        // Its height at the right and its width under it, each a line with ends.
        line("M66 14V52M63 14H69M63 52H69")
        line("M30 59H58M30 56V62M58 56V62")
    }
    val booklet = Diagram {
        line("M48 20Q38 14 22 16V54Q38 52 48 58Q58 52 74 54V16Q58 14 48 20ZM48 20V58")
        line("M28 28H41M28 35H41M28 42H37")
        part(box(56, 26, 12, 9))
    }
    val leaflet = Diagram {
        line("M24 20L40 14V52L24 58ZM40 14L56 20V58L40 52M56 20L72 14V52L56 58")
        part("M56 20L72 14V52L56 58Z")
    }
    val poster = Diagram {
        line(box(30, 10, 36, 52, 2))
        line("M42 10V62M54 10V62M30 27H66M30 45H66", folds = true)
        part(box(43, 28, 10, 16, 1))
    }
    val photos = grid(2, 3, 16, 13, 4, lit = 0)
    val labels = grid(3, 5, 14, 6, 4)
    val stickers = Diagram {
        line("M38 14a9 9 0 1 0 0 18a9 9 0 1 0 0-18Z")
        line(box(52, 14, 18, 18, 5))
        line("M38 40L41 47L48.5 47.5L42.7 52.3L44.6 59.5L38 55.5L31.4 59.5L33.3 52.3L27.5 47.5L35 47Z")
        line("M61 40a9 9 0 1 0 0 18a9 9 0 1 0 0-18Z")
    }
    val fromTable = Diagram {
        line(box(14, 20, 38, 32, 2))
        line("M14 31H52M14 41H52M27 20V52")
        line("M58 36H66M63 32L67 36L63 40")
        part(box(72, 22, 14, 28, 3))
    }
    val badges = Diagram {
        line(box(10, 16, 34, 18, 3))
        part(box(52, 16, 34, 18, 3))
        line(box(10, 40, 34, 18, 3))
        line(box(52, 40, 34, 18, 3))
        line("M58 22H72M58 28H66")
    }
    val cards = grid(3, 3, 11, 15, 3, lit = 4)
    val tarot = grid(2, 2, 13, 22, 4, lit = 0)
    val business = Diagram {
        line(box(24, 20, 34, 22, 3))
        part(box(40, 30, 34, 22, 3))
        line("M46 38H62M46 44H56")
    }
}
