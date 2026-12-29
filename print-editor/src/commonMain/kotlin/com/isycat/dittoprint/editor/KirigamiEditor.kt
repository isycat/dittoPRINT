package com.isycat.dittoprint.editor

import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Canvas
import com.isycat.compose.ditto.Panel
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.PageButton
import com.isycat.compose.ditto.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.ColourField
import com.isycat.compose.ditto.Diagram
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Ditto
import com.isycat.dittoprint.model.savedName
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Fact
import com.isycat.compose.ditto.Floating
import com.isycat.compose.ditto.FloatingContent
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ListItem
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.Paint
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.ParallelSight
import com.isycat.compose.ditto.Preset
import com.isycat.compose.ditto.PresetGroup
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.SecondView
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Tool
import com.isycat.compose.ditto.Upright
import com.isycat.compose.ditto.Vec3
import com.isycat.compose.ditto.ViewCube
import com.isycat.compose.ditto.floating
import com.isycat.dittoprint.model.Board
import com.isycat.dittoprint.model.CardFit
import com.isycat.dittoprint.model.FoldPattern
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PresetGroupKind
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Size
import kotlin.math.roundToInt

val KIRIGAMI_PANELS_LEFT = listOf("fold-panels", "fold-order")
val KIRIGAMI_PANELS_RIGHT = listOf("fold-panel", "fold-step", "kirigami", "board", "fold-look", "fold-size")

private val boxLimits = Limits(1.0, 2000.0, soft = true, fills = false)
private val flapLimits = Limits(0.0, 100.0, soft = true, fills = false)

/** The panels of a kirigami document: its panels and layers beside the flat sheet, the fold order beside the folded one. */
@Composable
fun kirigamiPanels(doc: PrintDoc): List<PanelSpec> {
    val kirigami = doc.document.kirigami ?: return emptyList()
    val pattern = doc.document.pattern() ?: return emptyList()
    val look = doc.folded
    if (look.main) {
        val steps = pattern.steps
        val now = currentStep(look.fold, steps.size)
        return listOf(
            PanelSpec("fold-order", "Fold order (${steps.size})") { FoldOrderPanel(doc, pattern, now) },
        ) + listOfNotNull(
            steps.getOrNull(now)?.let { step -> PanelSpec("fold-step", step.name) { FoldStepPanel(doc, kirigami, pattern, now) } },
            PanelSpec("fold-look", "Look") { LookPanel(doc, kirigami) },
            PanelSpec("fold-size", "Size") { FoldedSizePanel(kirigami, pattern) },
        )
    }
    val chosen = doc.selected
    val panel = doc.panel?.let { pattern.panel(it) }
    val left = listOf(
        PanelSpec("fold-panels", "Panels (${pattern.panels.size})") { PanelsPanel(doc, pattern) },
        PanelSpec("layers", "Layers") { LayersPanel(doc) },
    )
    val right = if (chosen.isNotEmpty()) objectPanels(doc, chosen) else listOfNotNull(
        panel?.let { one -> PanelSpec("fold-panel", if (one.name.endsWith("panel")) one.name else "${one.name} panel") { OnePanelPanel(doc, kirigami, one.id, one.bounds.size) } },
        PanelSpec("kirigami", "Kirigami", actions = { MyPresetButton(kirigami) }) { KirigamiPanel(doc, kirigami, pattern) },
        PanelSpec("board", "Board") { BoardPanel(doc, kirigami) },
    )
    return left + right
}

/** Which fold is being made at [fold] of the way through [count] folds. */
fun currentStep(fold: Double, count: Int): Int = if (count == 0) 0 else (fold * count).toInt().coerceIn(0, count - 1)

private fun size(size: Size) = "${mm(size.width)} × ${mm(size.height)} mm"

@Composable
private fun PanelsPanel(doc: PrintDoc, pattern: FoldPattern) {
    ItemList(
        pattern.rows.map { (row, panels) ->
            ListItem(panels.first().id, if (panels.size > 1) "$row (${panels.size})" else row, value = size(panels.first().bounds.size), icon = PrintIcons.Rectangle)
        },
        doc.panel?.let { id -> pattern.rows.firstOrNull { row -> row.second.any { it.id == id } }?.second?.first()?.id },
        {
            doc.selection = emptySet()
            doc.panel = it
        },
    )
}

private fun PrintDoc.editKirigami(step: String, change: (Kirigami) -> Kirigami) = edit(step) { before -> before.kirigami?.let { before.withKirigami(change(it)) } ?: before }

private fun kirigamiSetter(key: String, step: String, value: Double, limits: Limits, set: (Kirigami, Double) -> Kirigami) =
    Setter("kirigami/$key", step, value, limits) { document, typed -> document.kirigami?.let { document.withKirigami(set(it, typed)) } ?: document }

@Composable
private fun OnePanelPanel(doc: PrintDoc, kirigami: Kirigami, id: String, size: Size) {
    fun filled(document: PrintDocument, ink: Ink?) = document.kirigami?.let { document.copy(kirigami = it.copy(fills = if (ink == null) it.fills - id else it.fills + (id to ink))) } ?: document
    PropertyRows {
        PropertyRow("Fill") {
            ColourField(
                kirigami.fills[id]?.let { Paint.Solid(it.color()) } ?: Paint.None, { color -> doc.finish("Set panel fill") { filled(it, color.ink()) } }, "Fill", Modifier.weight(1f),
                onLive = { color -> doc.live { filled(it, color.ink()) } }, onNone = { doc.edit("Remove panel fill") { filled(it, null) } },
            )
        }
        PropertyRow("Size") { ReadValue("${mm(size.width)} × ${mm(size.height)}", Modifier.weight(1f), unit = "mm") }
    }
}

/** Keeps [kirigami]'s preset, sizes and board among the person's presets, or takes them out again. */
@Composable
private fun MyPresetButton(kirigami: Kirigami) {
    val saved = PrintPrefs.presets.kirigami.firstOrNull { it.kirigami == kirigami.copy(fills = emptyMap()) }
    IconButton(
        DittoIcons.Star, if (saved != null) "Remove from my presets" else "Save as my preset",
        { PrintPrefs.keepPresets(if (saved != null) PrintPrefs.presets.withoutKirigami(saved.name) else PrintPrefs.presets.withKirigami(kirigami.savedName(), kirigami)) },
        size = IconSize.Small, on = saved != null,
    )
}

@Composable
private fun KirigamiPanel(doc: PrintDoc, kirigami: Kirigami, pattern: FoldPattern) {
    val preset = kirigami.preset
    PropertyRows {
        PropertyRow("Preset") {
            SelectField(
                KirigamiPreset.entries.map { Option(it, it.label, detail = it.about, group = it.group.label) }, preset,
                { chosen -> if (chosen != preset) doc.editKirigami("Use the ${chosen.label.lowercase()} preset") { Kirigami(chosen, fills = emptyMap()) } }, "Preset", Modifier.weight(1f),
            )
        }
        if (preset.fromCards) PropertyRow("Size from") {
            SelectField(
                listOf(Option(true, "Cards"), Option(false, "Own size")), kirigami.cards != null,
                { cards -> doc.editKirigami(if (cards) "Size the box from cards" else "Size the box by hand") { it.copy(cards = if (cards) CardFit() else null) } }, "Size from", Modifier.weight(1f),
            )
        }
        val cards = kirigami.cards
        if (cards != null) {
            PropertyRow("Cards") {
                NumberField(
                    cards.cards.toDouble(), { value -> doc.editKirigami("Set cards") { it.copy(cards = cards.copy(cards = value.toInt().coerceIn(1, 999))) } }, "Cards", Modifier.weight(1f),
                    limits = Limits(1.0, 999.0, soft = false, fills = false), decimals = 0, steppers = true,
                )
            }
            com.isycat.compose.ditto.PairField(
                "Card size", "W" to "H",
                part(doc, kirigamiSetter("card-width", "Set card width", cards.card.width.mm, boxLimits) { it, value -> it.copy(cards = cards.copy(card = Size(Length(value), cards.card.height))) }),
                part(doc, kirigamiSetter("card-height", "Set card height", cards.card.height.mm, boxLimits) { it, value -> it.copy(cards = cards.copy(card = Size(cards.card.width, Length(value)))) }),
                unit = Measure.Millimetres,
            )
            PropertyRow("Card thickness") {
                LengthField(doc, "Card thickness", kirigamiSetter("card-thickness", "Set card thickness", cards.cardThickness.mm, Limits(0.05, 5.0, soft = true, fills = false)) { it, value -> it.copy(cards = cards.copy(cardThickness = Length(value))) })
            }
            PropertyRow("Clearance") {
                LengthField(doc, "Clearance", kirigamiSetter("clearance", "Set clearance", cards.clearance.mm, flapLimits) { it, value -> it.copy(cards = cards.copy(clearance = Length(value))) })
            }
        }
        if (cards != null) PropertyRow("Inside") { ReadValue(listOf(kirigami.width, kirigami.height, kirigami.depth).joinToString(" × ") { mm(it) }, Modifier.weight(1f), unit = "mm") }
        // Three sizes on one line need the room of a narrower name.
        else {
            // The sizes the fields set: the room inside, or the box from outside, which is the board's thickness more on each side.
            val outside = preset.deep && kirigami.sizeOutside
            val wall = if (outside) kirigami.thickness.mm * 2 else 0.0
            if (preset.deep) PropertyRow("Size is") {
                SegmentedChoice(listOf(Choice(false, "Inside"), Choice(true, "Outside")), kirigami.sizeOutside, { on -> doc.editKirigami(if (on) "Set the outside size" else "Set the inside size") { it.copy(sizeOutside = on) } }, Modifier.weight(1f), fill = true)
            }
            PropertyRows(column = remember(preset.deep, outside) { com.isycat.compose.ditto.LabelColumn(if (!preset.deep) 96.dp else if (outside) 52.dp else 44.dp) }) {
                PropertyRow(if (!preset.deep) "Panel" else if (outside) "Outside" else "Inside") {
                    LengthField(doc, "Width", kirigamiSetter("width", "Set width", kirigami.width.mm + wall, boxLimits) { it, value -> it.copy(width = Length(value - wall)) }, word = "W")
                    LengthField(doc, "Height", kirigamiSetter("height", "Set height", kirigami.height.mm + wall, boxLimits) { it, value -> it.copy(height = Length(value - wall)) }, word = "H")
                    if (preset.deep) LengthField(doc, "Depth", kirigamiSetter("depth", "Set depth", kirigami.depth.mm + wall, boxLimits) { it, value -> it.copy(depth = Length(value - wall)) }, word = "D")
                }
            }
            if (preset.deep) PropertyRow(if (outside) "Inside" else "Outside") {
                ReadValue((if (outside) listOf(kirigami.width, kirigami.height, kirigami.depth) else kirigami.outside.toList()).joinToString(" × ") { mm(it) }, Modifier.weight(1f), unit = "mm")
            }
        }
        PropertyRow("Flat size") { ReadValue("${mm(pattern.bounds.width)} × ${mm(pattern.bounds.height)}", Modifier.weight(1f), unit = "mm") }
    }
}

/** The presets whose lid tucks in, and of those the ones whose back can have a thumb cut. */
private val TUCKED = setOf(KirigamiPreset.TUCK_BOX, KirigamiPreset.STRAIGHT_TUCK, KirigamiPreset.REVERSE_TUCK, KirigamiPreset.SNAP_LOCK, KirigamiPreset.CRASH_LOCK, KirigamiPreset.HANGING_TAB)
private val THUMB_CUT = TUCKED - KirigamiPreset.HANGING_TAB
private val GLUE_FLAPPED = TUCKED + setOf(KirigamiPreset.SLEEVE, KirigamiPreset.SLOTTED_BOX, KirigamiPreset.FULL_OVERLAP, KirigamiPreset.TENT_CARD, KirigamiPreset.DOCUMENT_WALLET)

@Composable
private fun BoardPanel(doc: PrintDoc, kirigami: Kirigami) {
    PropertyRows {
        PropertyRow("Board") {
            SelectField(
                (Board.all + kirigami.board).distinctBy { it.name }.map { Option(it.name, it.name, detail = "${mm(it.thickness)} mm") }, kirigami.board.name,
                { name -> Board.all.firstOrNull { it.name == name }?.let { board -> doc.editKirigami("Set board") { it.copy(board = board) } } }, "Board", Modifier.weight(1f),
            )
        }
        PropertyRow("Thickness") {
            LengthField(doc, "Thickness", kirigamiSetter("thickness", "Set board thickness", kirigami.thickness.mm, Limits(0.05, 10.0, soft = true, fills = false)) { it, value -> it.copy(board = it.board.copy(thickness = Length(value))) })
        }
        if (kirigami.preset in GLUE_FLAPPED) PropertyRow(when (kirigami.preset) { KirigamiPreset.TENT_CARD -> "Tab"; KirigamiPreset.DOCUMENT_WALLET -> "Pocket tab"; else -> "Glue flap" }) {
            LengthField(doc, "Glue flap", kirigamiSetter("glue-flap", "Set glue flap", kirigami.glueFlap.mm, flapLimits) { it, value -> it.copy(glueFlap = Length(value)) })
        }
        if (kirigami.preset in TUCKED) {
            PropertyRow("Tuck flap") { LengthField(doc, "Tuck flap", kirigamiSetter("tuck-flap", "Set tuck flap", kirigami.tuckFlap.mm, flapLimits) { it, value -> it.copy(tuckFlap = Length(value)) }) }
            if (kirigami.preset in THUMB_CUT) SwitchRow("Thumb cut", kirigami.thumbCut, { on -> doc.editKirigami(if (on) "Add thumb cut" else "Remove thumb cut") { it.copy(thumbCut = on) } })
        }
        if (!kirigami.preset.glued && kirigami.preset.deep) PropertyRow("Glue") { ReadValue("None", Modifier.weight(1f)) }
        SwitchRow("Register marks", kirigami.registerMarks, { on -> doc.editKirigami(if (on) "Add register marks" else "Remove register marks") { it.copy(registerMarks = on) } })
    }
}

@Composable
private fun FoldOrderPanel(doc: PrintDoc, pattern: FoldPattern, now: Int) {
    val steps = pattern.steps
    ItemList(
        steps.mapIndexed { index, step ->
            val done = doc.folded.fold * steps.size >= index + 1 - 1e-9
            ListItem(index, if (step.panels.size > 1) "${step.name} (${step.panels.size})" else step.name, value = "${step.angle.roundToInt()}°", icon = if (done) DittoIcons.CheckCircle else PrintIcons.Crease)
        },
        now,
        { index ->
            doc.folded.playing = false
            // Picking a fold shows the pattern with that fold made.
            if (index != null) doc.folded.fold = (index + 1.0) / steps.size
        },
    )
}

@Composable
private fun FoldStepPanel(doc: PrintDoc, kirigami: Kirigami, pattern: FoldPattern, index: Int) {
    val steps = pattern.steps
    val step = steps[index]
    val share = (doc.folded.fold * steps.size - index).coerceIn(0.0, 1.0)
    PropertyRows {
        PropertyRow("Fold to") {
            NumberField(
                step.angle, { value -> doc.editKirigami("Set the angle of ${step.name.lowercase()}") { it.copy(angles = it.angles + (step.name to value.coerceIn(0.0, 180.0))) } }, "Fold to", Modifier.weight(1f),
                unit = Measure.Degrees, limits = Limits(0.0, 180.0, soft = false, fills = true), decimals = 1,
            )
        }
        PropertyRow("Now") { ReadValue("${(minOf(step.angle, FoldPattern.FLATTEST) * share).roundToInt()}°", Modifier.weight(1f)) }
        PropertyRow("Direction") { ReadValue(step.way.label, Modifier.weight(1f)) }
    }
}

@Composable
private fun LookPanel(doc: PrintDoc, kirigami: Kirigami) {
    val look = doc.folded
    PropertyRows {
        PropertyRow("Board") { ReadValue(kirigami.board.name, Modifier.weight(1f)) }
        PropertyRow("Show") { SegmentedChoice(listOf(Choice(false, "Outside"), Choice(true, "Inside")), look.inside, { look.inside = it }, Modifier.weight(1f), fill = true) }
        SwitchRow("Artwork", look.artwork, { look.artwork = it })
        SwitchRow("Fold lines", look.foldLines, { look.foldLines = it })
        SwitchRow("Ground grid", look.ground, { look.ground = it })
    }
}

@Composable
private fun FoldedSizePanel(kirigami: Kirigami, pattern: FoldPattern) {
    PropertyRows {
        if (kirigami.preset.deep) {
            PropertyRow("Outside") { ReadValue(kirigami.outside.toList().joinToString(" × ") { mm(it) }, Modifier.weight(1f), unit = "mm") }
            PropertyRow("Volume") { ReadValue("${kirigami.volume.roundToInt()}", Modifier.weight(1f), unit = "cm³") }
        } else PropertyRow("Folded") { ReadValue("${mm(kirigami.width)} × ${mm(kirigami.height)}", Modifier.weight(1f), unit = "mm") }
        val grams = kirigami.weight(pattern)
        PropertyRow("Weight") { ReadValue(if (grams < 10) "${(grams * 10).roundToInt() / 10.0}" else "${grams.roundToInt()}", Modifier.weight(1f), unit = "g, empty") }
    }
}

/** The action bar over the folded view: playing the folding, and going from fold to fold. */
fun foldedTools(doc: PrintDoc): List<List<Tool>> {
    val look = doc.folded
    val count = doc.document.pattern()?.steps?.size ?: 0
    fun go(by: Int) {
        look.playing = false
        if (count == 0) return
        // From part way through a fold, back goes to its start and on to its end.
        val made = look.fold * count
        val next = if (by > 0) kotlin.math.floor(made + 1e-9) + 1 else kotlin.math.ceil(made - 1e-9) - 1
        look.fold = (next / count).coerceIn(0.0, 1.0)
    }
    return listOf(
        listOf(
            Tool(if (look.playing) "Pause" else "Play the folding", if (look.playing) DittoIcons.Pause else DittoIcons.PlayArrow, listOf("Space")) { look.playing = !look.playing },
            Tool("Previous fold", DittoIcons.KeyboardArrowUp, listOf("Page Up"), enabled = look.fold > 0.0) { go(-1) },
            Tool("Next fold", DittoIcons.KeyboardArrowDown, listOf("Page Down"), enabled = look.fold < 1.0) { go(1) },
        ),
        listOf(Tool("Home view", DittoIcons.Home, listOf("Home")) { look.home() }),
    )
}

/** The quiet text under a kirigami document: what is chosen, the sheets and the zoom, or the fold that is being made. */
fun kirigamiFacts(doc: PrintDoc): List<Fact> {
    val pattern = doc.document.pattern() ?: return emptyList()
    if (doc.folded.main) {
        val count = pattern.steps.size
        return listOf(Fact(if (count == 0) "No folds" else "Fold ${currentStep(doc.folded.fold, count) + 1} of $count · ${(doc.folded.zoom * 100).roundToInt()}%"))
    }
    val chosen = doc.selected
    val what = when {
        chosen.size == 1 -> chosen[0].name
        chosen.size > 1 -> "${chosen.size} objects"
        else -> doc.panel?.let { pattern.panel(it) }?.let { if (it.name.endsWith("panel")) it.name else "${it.name} panel" } ?: "Nothing selected"
    }
    return listOf(Fact("$what · 1 sheet · ${doc.view.percent}%"))
}

/** Where the small view stands and how large it is. */
class SecondPlace {
    var moved by mutableStateOf(DpOffset.Zero)
    var size by mutableStateOf(DpSize(292.dp, 372.dp))
}

/** The small view of a kirigami document, at the bottom right of the free room: the folded pattern beside the flat sheet, or the other way round. */
@Composable
fun BoxScope.KirigamiSecondView(doc: PrintDoc, place: SecondPlace, right: Dp) {
    val look = doc.folded
    if (!look.second) return
    SecondView(
        if (look.main) "Flat" else "Folded", { look.second = false },
        Modifier.align(Alignment.BottomEnd).padding(end = right + 16.dp, bottom = 76.dp).offset(place.moved.x, place.moved.y).size(place.size),
        onSwap = { look.main = !look.main },
        onDrag = { place.moved += it },
        onSize = { place.size = DpSize((place.size.width + it.x).coerceIn(200.dp, 640.dp), (place.size.height + it.y).coerceIn(200.dp, 640.dp)) },
    ) {
        if (look.main) FlatCanvas(doc)
        else {
            FoldedCanvas(doc, Modifier.padding(bottom = 36.dp))
            FoldBar(look, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}

/** What stands over the folded view when it is the main one: the fold bar over the action bar, and the cube that turns the view. */
@Composable
fun BoxScope.FoldedOverlays(doc: PrintDoc, right: Dp) {
    val look = doc.folded
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 76.dp).width(300.dp).floating(Floating.Panel)) {
        FloatingContent { FoldBar(look, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) }
    }
    ViewCube({ look.turn }, { look.turn = it }, { by: Offset -> look.orbit(by) }, Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = right + 16.dp), upright = Upright.YUp)
}

/** The kirigami presets of the start page, in their groups. Each drawing is the preset itself, part folded. */
/** The kirigami presets in their groups. A press picks one, to be set up in a panel beside the tiles; [chosen] is the one picked. */
/** The kirigami presets of the start page: the ones most used, and a blank sheet. The New kirigami page has them all. */
fun kirigamiPresets(chosen: KirigamiPreset?, pick: (KirigamiPreset) -> Unit, blank: () -> Unit): List<PresetGroup> = listOf(
    PresetGroup(
        "Kirigami: boxes and folded paper",
        listOf(KirigamiPreset.TUCK_BOX, KirigamiPreset.DECK_BOX, KirigamiPreset.MAILER, KirigamiPreset.SLOTTED_BOX, KirigamiPreset.ENVELOPE, KirigamiPreset.TENT_CARD)
            .map { preset -> Preset(preset.label, kirigamiDiagram(preset), preset.about, chosen = preset == chosen) { pick(preset) } } +
            Preset("Blank sheet", BLANK_SHEET, "Draw cuts and folds", onOpen = blank),
    ),
)

/** A sheet with a cut outline and two folds across it. */
private val BLANK_SHEET = Diagram {
    line("M26 14H70V58H26Z")
    line("M26 28H70M26 44H70", folds = true)
}

/**
 * What a kirigami preset is made with, beside the tiles of the start page: its flat pattern, its sizes and its board. [doc] is the
 * document it becomes, not yet shown; [onCreate] shows it.
 */
@Composable
fun KirigamiSetup(doc: PrintDoc, onCreate: () -> Unit, onClose: () -> Unit, onRemove: (() -> Unit)? = null) {
    val kirigami = doc.document.kirigami ?: return
    val pattern = doc.document.pattern() ?: return
    val page = doc.document.pages.first()
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily)
    val layers = doc.document.layers.filter { layer -> layer.role.line && doc.document.shown(page).any { it.layer == layer.id } }
    SetupColumn(buttons = {
        if (onRemove != null) Button("Remove from my presets", onRemove, icon = DittoIcons.Delete)
        PageButton("Create ${kirigami.preset.label.lowercase()}", onCreate, icon = PrintIcons.Kirigami)
    }) {
        Panel(kirigami.preset.label, actions = { IconButton(DittoIcons.Close, "Close", onClose, size = IconSize.Small) }) {
            Canvas(Modifier.fillMaxWidth().height(220.dp)) {
                val scale = minOf(size.width / page.size.width.mm.toFloat(), size.height / page.size.height.mm.toFloat())
                val origin = Offset((size.width - page.size.width.mm.toFloat() * scale) / 2, (size.height - page.size.height.mm.toFloat() * scale) / 2)
                drawObjects(doc.document, page, origin, scale, art)
            }
            Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                for (layer in layers) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Canvas(Modifier.width(16.dp).height(2.dp)) { drawLine(Ink(layer.role.rgb).color(), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx()) }
                    Text(layer.name, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                }
            }
            if (kirigami.preset.code.isNotEmpty()) PropertyRows { PropertyRow("Code") { ReadValue(kirigami.preset.code, Modifier.weight(1f)) } }
        }
        Panel("Size") { KirigamiPanel(doc, kirigami, pattern) }
        Panel("Board") { BoardPanel(doc, kirigami) }
    }
}

/**
 * What sets a new document up beside the start page's tiles: [panels], then [buttons] at the right under them. The
 * panels take the height the buttons leave, so the buttons stay in a low window, and the last panel scrolls.
 */
@Composable
fun SetupColumn(buttons: @Composable () -> Unit, panels: @Composable () -> Unit) {
    Column(Modifier.width(308.dp), Arrangement.spacedBy(8.dp), Alignment.End) {
        Column(Modifier.weight(1f, fill = false), Arrangement.spacedBy(8.dp)) { panels() }
        buttons()
    }
}

/** [preset] folded most of the way, seen from the front and above, as lines on the tile's 96 by 72 field. */
private val diagrams = HashMap<KirigamiPreset, Diagram>()

/** The drawing of [preset] on a tile. It is worked out once. */
fun kirigamiDiagram(preset: KirigamiPreset): Diagram = diagrams.getOrPut(preset) { diagram(preset) }

private fun diagram(preset: KirigamiPreset): Diagram {
    val pattern = Kirigami(preset).sized().pattern()
    val faces = pattern.folded(if (preset.deep) 0.86 else 0.55, preset.lies)
    val sight = ParallelSight(FoldedLook.looking(32.0, 24.0), Offset.Zero, 1.0)
    val drawn = faces.map { face -> face.corners.map { sight.at(Vec3(it.x, it.y, it.z)) } }
    val all = drawn.flatten()
    val left = all.minOf { it.x }
    val top = all.minOf { it.y }
    val by = minOf(72f / (all.maxOf { it.x } - left), 52f / (all.maxOf { it.y } - top))
    val dx = (96f - (all.maxOf { it.x } - left) * by) / 2
    val dy = (72f - (all.maxOf { it.y } - top) * by) / 2
    fun n(value: Float) = ((value * 10).roundToInt() / 10.0).toString()
    return Diagram {
        for (corners in drawn) line(corners.mapIndexed { index, at -> (if (index == 0) "M" else "L") + n(dx + (at.x - left) * by) + " " + n(dy + (at.y - top) * by) }.joinToString("") + "Z", wide = 1.5f)
    }
}
