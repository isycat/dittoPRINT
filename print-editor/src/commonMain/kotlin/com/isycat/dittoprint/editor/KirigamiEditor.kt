package com.isycat.dittoprint.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import com.isycat.compose.ditto.BarPlace
import com.isycat.compose.ditto.CubeLanding
import com.isycat.compose.ditto.CubePlace
import com.isycat.compose.ditto.Popover
import com.isycat.dittoprint.model.FoldWay
import com.isycat.dittoprint.model.FoldStep
import com.isycat.compose.ditto.TreeItem
import com.isycat.compose.ditto.Tree
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import com.isycat.dittoprint.model.Problems
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.ColourField
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Ditto
import com.isycat.dittoprint.model.savedName
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Fact
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ListItem
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.Paint
import com.isycat.compose.ditto.PanelSpec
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
import com.isycat.compose.ditto.ViewCube
import com.isycat.dittoprint.model.Board
import com.isycat.dittoprint.model.CardFit
import com.isycat.dittoprint.model.FoldPattern
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Size
import kotlin.math.roundToInt

val KIRIGAMI_PANELS_LEFT = listOf("fold-panels", "fold-lines", "fold-order")
val KIRIGAMI_PANELS_RIGHT = listOf("fold-panel", "fold-line", "fold-step", "kirigami", "board", "fold-look", "fold-size")

private val boxLimits = Limits(1.0, 2000.0, soft = true, fills = false)
private val flapLimits = Limits(0.0, 30.0, soft = true)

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
            PanelSpec(
                "fold-order", "Fold order (${steps.size})",
                actions = {
                    IconButton(DittoIcons.Refresh, "Put every fold back as the preset has it", { doc.editKirigami("Put the folds back") { it.copy(angles = emptyMap(), ways = emptyMap()) } }, size = IconSize.Small, enabled = kirigami.angles.isNotEmpty() || kirigami.ways.isNotEmpty())
                },
            ) { FoldOrderPanel(doc, pattern, now) },
        ) + listOfNotNull(
            steps.getOrNull(now)?.let { step -> PanelSpec("fold-step", step.name) { FoldStepPanel(doc, kirigami, pattern, now) } },
            PanelSpec("fold-look", "Look") { LookPanel(doc, kirigami) },
            PanelSpec("fold-size", "Size") { FoldedSizePanel(kirigami, pattern) },
        )
    }
    val chosen = doc.selected
    val panel = doc.panel?.let { pattern.panel(it) }
    val fold = doc.fold?.takeIf { chosen.isEmpty() }?.let { name -> pattern.steps.firstOrNull { it.name == name } }
    val left = listOf(
        if (fold != null) PanelSpec("fold-lines", "Fold lines (${pattern.steps.size})") { FoldLinesPanel(doc, pattern, fold) }
        else PanelSpec("fold-panels", "Panels (${pattern.panels.size})") { PanelsPanel(doc, pattern) },
        layersSpec(doc),
    )
    val right = if (chosen.isNotEmpty()) objectPanels(doc, chosen) else listOfNotNull(
        fold?.let { step -> PanelSpec("fold-line", "Fold line") { FoldLinePanel(doc, step) } },
        panel?.let { one -> PanelSpec("fold-panel", if (one.name.endsWith("panel")) one.name else "${one.name} panel") { OnePanelPanel(doc, kirigami, one.id, one.bounds.size) } },
        PanelSpec("kirigami", "Kirigami", actions = { MyPresetButton(kirigami) }) { KirigamiPanel(doc, kirigami, pattern) },
        PanelSpec("board", "Board") { BoardPanel(doc, kirigami, sheet = true) },
    )
    val problems = Problems.of(doc.document)
    val fonts = missingFonts(doc)
    val last = if (problems.isEmpty() && fonts.isEmpty()) emptyList() else listOf(PanelSpec("problems", "Problems (${problems.size + fonts.size})") { ProblemsPanel(doc, problems, fonts) })
    return left + right + last
}

/** Which fold is being made at [fold] of the way through [count] folds. */
fun currentStep(fold: Double, count: Int): Int = if (count == 0) 0 else (fold * count).toInt().coerceIn(0, count - 1)

private fun size(size: Size) = "${mm(size.width)} × ${mm(size.height)} mm"

@Composable
private fun PanelsPanel(doc: PrintDoc, pattern: FoldPattern) {
    Tree(
        pattern.rows.map { (row, panels) ->
            TreeItem(panels.first().id, if (panels.size > 1) "$row (${panels.size})" else row, onRemove = null, locked = null, onLock = {}, icon = PrintIcons.Rectangle, detail = size(panels.first().bounds.size),
                modifier = Modifier.dropPlace(doc.carrying, PanelPlace(panels.first().id)) { load, _ -> doc.fills(load, panels.first()) })
        },
        setOfNotNull(doc.panel?.let { id -> pattern.rows.firstOrNull { row -> row.second.any { it.id == id } }?.second?.first()?.id }),
        onChoose = { chosen ->
            doc.selection = emptySet()
            doc.panel = chosen.lastOrNull()
        },
        menu = { panelRowMenu(doc) },
    )
}

/** The folds of the pattern, each with its line as the sheet shows it and the angle it is made to. */
@Composable
private fun FoldLinesPanel(doc: PrintDoc, pattern: FoldPattern, chosen: FoldStep) {
    ItemList(
        pattern.steps.map { step ->
            val layer = doc.document.foldLayer(step.way)
            ListItem(
                step.name, if (step.panels.size > 1) "${step.name} (${step.panels.size})" else step.name, value = "${step.angle.roundToInt()}°",
                picture = { Canvas(Modifier.width(16.dp).height(12.dp)) { if (layer != null) drawLine(Ink(layer.role.rgb).color(), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx()))) } },
            )
        },
        chosen.name, { doc.fold = it },
        menu = { name ->
            val step = pattern.steps.first { it.name == name }
            listOf(
                MenuItem("Mountain fold", checked = step.way == FoldWay.AWAY, onClick = { doc.turnFold(step, FoldWay.AWAY) }),
                MenuItem("Valley fold", checked = step.way == FoldWay.TOWARDS, onClick = { doc.turnFold(step, FoldWay.TOWARDS) }),
            )
        },
    )
}

/** One fold line of the flat sheet: which way it folds and how far, and where it lies. The preset sets its place. */
@Composable
private fun FoldLinePanel(doc: PrintDoc, step: FoldStep) {
    PropertyRows {
        PropertyRow("Direction") {
            SegmentedChoice(listOf(Choice(FoldWay.AWAY, "Mountain"), Choice(FoldWay.TOWARDS, "Valley")), step.way, { doc.turnFold(step, it) }, Modifier.weight(1f), fill = true)
        }
        FoldToRow(doc, step)
        step.panels.first().hinge?.let { (from, to) ->
            PropertyRow("Start") { ReadValue("X ${mm(from.x)}  Y ${mm(from.y)}", Modifier.weight(1f), unit = "mm") }
            PropertyRow("End") { ReadValue("X ${mm(to.x)}  Y ${mm(to.y)}", Modifier.weight(1f), unit = "mm") }
            PropertyRow("Length") { ReadValue(mm(Length(kotlin.math.hypot((to.x - from.x).mm, (to.y - from.y).mm))), Modifier.weight(1f), unit = "mm") }
        }
    }
}

/** Makes [step] fold the way [way]. */
fun PrintDoc.turnFold(step: FoldStep, way: FoldWay) {
    if (way != step.way) editKirigami("Turn the fold of ${step.name.lowercase()}") { it.copy(ways = it.ways + (step.name to way)) }
}

@Composable
private fun FoldToRow(doc: PrintDoc, step: FoldStep) = PropertyRow("Fold to") {
    val bound = bind(doc, kirigamiSetter("angle/${step.name}", "Set the angle of ${step.name.lowercase()}", step.angle, Limits(0.0, 180.0)) { it, value -> it.copy(angles = it.angles + (step.name to value)) })
    NumberField(step.angle, bound.onSet, "Fold to", Modifier.weight(1f), Measure.Degrees, bound.onLive, Limits(0.0, 180.0), decimals = 1, onBack = bound.onBack)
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
                onLive = { color -> doc.live { filled(it, color.ink()) } }, onNone = { doc.edit("Remove panel fill") { filled(it, null) } }, warning = pressWarning(doc, kirigami.fills[id]),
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
private fun KirigamiPanel(doc: PrintDoc, kirigami: Kirigami, pattern: FoldPattern, setup: Boolean = false) {
    val preset = kirigami.preset
    PropertyRows {
        // Beside the tiles the chosen tile says which preset it is.
        if (!setup) PropertyRow("Preset") {
            SelectField(
                (KirigamiPreset.offered + listOfNotNull(preset.takeIf { !it.offered })).map { Option(it, it.label, detail = it.about, group = it.group.label) }, preset,
                { chosen -> if (chosen != preset) doc.editKirigami("Use the ${chosen.label.lowercase()} preset") { Kirigami(chosen, fills = emptyMap()) } }, "Preset", Modifier.weight(1f),
            )
        }
        // While a size is dragged that ends the size from cards, their rows stay, so that the field stays under the pointer.
        val cards = kirigami.cards ?: doc.started.kirigami?.cards
        if (preset.fromCards) PropertyRow("Size from") {
            SelectField(
                listOf(Option(true, "Cards", PrintIcons.CardSheet), Option(false, "Own size")), cards != null,
                { cards -> doc.editKirigami(if (cards) "Size the box from cards" else "Size the box by hand") { it.copy(cards = if (cards) CardFit() else null) } }, "Size from", Modifier.weight(1f),
            )
        }
        if (cards != null) {
            PropertyRow("Cards") {
                CountField(doc, "Cards", kirigamiSetter("cards", "Set cards", cards.cards.toDouble(), counts(1, 999)) { it, value -> it.copy(cards = cards.copy(cards = value.toInt())) })
            }
            com.isycat.compose.ditto.PairField(
                "Card size", "W" to "H",
                part(doc, kirigamiSetter("card-width", "Set card width", cards.card.width.mm, boxLimits) { it, value -> it.copy(cards = cards.copy(card = Size(Length(value), cards.card.height))) }),
                part(doc, kirigamiSetter("card-height", "Set card height", cards.card.height.mm, boxLimits) { it, value -> it.copy(cards = cards.copy(card = Size(cards.card.width, Length(value)))) }),
                unit = Measure.Millimetres,
            )
            PropertyRow("Card thickness") {
                LengthField(doc, "Card thickness", kirigamiSetter("card-thickness", "Set card thickness", cards.cardThickness.mm, Limits(0.0, 1.0, soft = true)) { it, value -> it.copy(cards = cards.copy(cardThickness = Length(value))) })
            }
            PropertyRow("Clearance") {
                LengthField(doc, "Clearance", kirigamiSetter("clearance", "Set clearance", cards.clearance.mm, Limits(0.0, 5.0, soft = true)) { it, value -> it.copy(cards = cards.copy(clearance = Length(value))) })
            }
        }
        // The sizes the fields set: the room inside, or the box from outside, which is the board's thickness more on each side.
        val outside = cards == null && preset.deep && kirigami.sizeOutside
        val wall = if (outside) kirigami.thickness.mm * 2 else 0.0
        if (cards == null && preset.deep) PropertyRow("Size is") {
            SegmentedChoice(listOf(Choice(false, "Inside"), Choice(true, "Outside")), kirigami.sizeOutside, { on -> doc.editKirigami(if (on) "Set the outside size" else "Set the inside size") { it.copy(sizeOutside = on) } }, Modifier.weight(1f), fill = true)
        }
        val width = part(doc, kirigamiSetter("width", "Set width", kirigami.width.mm + wall, boxLimits) { it, value -> it.sizedByHand(width = Length(value - wall)) })
        val height = part(doc, kirigamiSetter("height", "Set height", kirigami.height.mm + wall, boxLimits) { it, value -> it.sizedByHand(height = Length(value - wall)) })
        if (preset.deep) {
            val depth = part(doc, kirigamiSetter("depth", "Set depth", kirigami.depth.mm + wall, boxLimits) { it, value -> it.sizedByHand(depth = Length(value - wall)) })
            com.isycat.compose.ditto.TripleField(if (outside) "Outside" else "Inside", Triple("W", "H", "D"), width, height, depth, unit = Measure.Millimetres)
        } else com.isycat.compose.ditto.PairField("Panel", "W" to "H", width, height, unit = Measure.Millimetres)
        if (preset.deep) PropertyRow(if (outside) "Inside" else "Outside") {
            ReadValue((if (outside) listOf(kirigami.width, kirigami.height, kirigami.depth) else kirigami.outside.toList()).joinToString(" × ") { mm(it) }, Modifier.weight(1f), unit = "mm")
        }
        PropertyRow("Flat size") { ReadValue("${mm(pattern.bounds.width)} × ${mm(pattern.bounds.height)}", Modifier.weight(1f), unit = "mm") }
    }
}

/** The presets whose lid tucks in, and of those the ones whose back can have a thumb cut. */
private val TUCKED = setOf(KirigamiPreset.TUCK_BOX, KirigamiPreset.STRAIGHT_TUCK, KirigamiPreset.REVERSE_TUCK, KirigamiPreset.SNAP_LOCK, KirigamiPreset.CRASH_LOCK, KirigamiPreset.HANGING_TAB)
private val THUMB_CUT = TUCKED - KirigamiPreset.HANGING_TAB
private val GLUE_FLAPPED = TUCKED + setOf(KirigamiPreset.SLEEVE, KirigamiPreset.SLOTTED_BOX, KirigamiPreset.FULL_OVERLAP, KirigamiPreset.TENT_CARD, KirigamiPreset.DOCUMENT_WALLET)

@Composable
private fun BoardRow(doc: PrintDoc, kirigami: Kirigami) {
    PropertyRow("Board") {
        SelectField(
            (Board.all + kirigami.board).distinctBy { it.name }.map { Option(it.name, it.name, detail = "${mm(it.thickness)} mm") }, kirigami.board.name,
            { name -> Board.all.firstOrNull { it.name == name }?.let { board -> doc.editKirigami("Set board") { it.copy(board = board) } } }, "Board", Modifier.weight(1f),
        )
    }
}

@Composable
private fun BoardPanel(doc: PrintDoc, kirigami: Kirigami, sheet: Boolean = false) {
    PropertyRows {
        BoardRow(doc, kirigami)
        PropertyRow("Thickness") {
            LengthField(doc, "Thickness", kirigamiSetter("thickness", "Set board thickness", kirigami.thickness.mm, Limits(0.0, if ((Board.all.firstOrNull { it.name == kirigami.board.name } ?: kirigami.board).thickness.mm > 1) 5.0 else 2.0, soft = true)) { it, value -> it.copy(board = it.board.copy(thickness = Length(value))) })
        }
        if (kirigami.preset in GLUE_FLAPPED) PropertyRow(when (kirigami.preset) { KirigamiPreset.TENT_CARD -> "Tab"; KirigamiPreset.DOCUMENT_WALLET -> "Pocket tab"; else -> "Glue flap" }) {
            LengthField(doc, "Glue flap", kirigamiSetter("glue-flap", "Set glue flap", kirigami.glueFlap.mm, flapLimits) { it, value -> it.copy(glueFlap = Length(value)) })
        }
        if (kirigami.preset in TUCKED) {
            PropertyRow("Tuck flap") { LengthField(doc, "Tuck flap", kirigamiSetter("tuck-flap", "Set tuck flap", kirigami.tuckFlap.mm, flapLimits) { it, value -> it.copy(tuckFlap = Length(value)) }) }
            if (kirigami.preset in THUMB_CUT) SwitchRow("Thumb cut", kirigami.thumbCut, { on -> doc.editKirigami(if (on) "Add thumb cut" else "Remove thumb cut") { it.copy(thumbCut = on) } })
        }
        if (!kirigami.preset.glued && kirigami.preset.deep) PropertyRow("Glue") { ReadValue("None", Modifier.weight(1f)) }
        if (sheet) {
            val now = doc.document.sheet
            fun sized(document: PrintDocument, to: Size) = document.copy(pages = document.pages.map { it.copy(size = to) })
            com.isycat.compose.ditto.PairField(
                "Sheet", "W" to "H",
                part(doc, Setter("sheet/width", "Set sheet width", now.width.mm, boxLimits) { it, value -> sized(it, Size(Length(value), it.sheet.height)) }),
                part(doc, Setter("sheet/height", "Set sheet height", now.height.mm, boxLimits) { it, value -> sized(it, Size(it.sheet.width, Length(value))) }),
                unit = Measure.Millimetres,
            )
            SwitchRow("Register marks", kirigami.registerMarks, { on -> doc.editKirigami(if (on) "Add register marks" else "Remove register marks") { it.copy(registerMarks = on) } })
        }
    }
}

@Composable
private fun FoldOrderPanel(doc: PrintDoc, pattern: FoldPattern, now: Int) {
    val steps = pattern.steps
    ItemList(
        steps.mapIndexed { index, step ->
            val done = doc.folded.fold * steps.size >= index + 1 - 1e-9
            ListItem(index, if (step.panels.size > 1) "${step.name} (${step.panels.size})" else step.name, value = "${step.angle.roundToInt()}°", picture = { FoldMark(index + 1, done, index == now) })
        },
        now,
        { index ->
            doc.folded.playing = false
            // Picking a fold shows the pattern with that fold made.
            if (index != null) doc.folded.fold = (index + 1.0) / steps.size
        },
    )
}

/** The number of a fold in the order: a tick once it is made, and filled while it is being made. */
@Composable
private fun FoldMark(number: Int, done: Boolean, now: Boolean) {
    val ground = if (done) Ditto.colors.secondaryContainer else if (now) Ditto.colors.primary else Color.Transparent
    val edge = if (done || now) Modifier else Modifier.border(1.dp, Ditto.colors.outline, CircleShape)
    Box(Modifier.size(16.dp).background(ground, CircleShape).then(edge), contentAlignment = Alignment.Center) {
        if (done) com.isycat.compose.ditto.Icon(DittoIcons.Check, null, size = 12.dp, tint = Ditto.colors.primary)
        else Text("$number", style = Ditto.type.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold), color = if (now) Ditto.colors.onPrimary else Ditto.colors.onSurface)
    }
}

@Composable
private fun FoldStepPanel(doc: PrintDoc, kirigami: Kirigami, pattern: FoldPattern, index: Int) {
    val steps = pattern.steps
    val step = steps[index]
    val share = (doc.folded.fold * steps.size - index).coerceIn(0.0, 1.0)
    PropertyRows {
        FoldToRow(doc, step)
        PropertyRow("Now") {
            val most = minOf(step.angle, FoldPattern.FLATTEST)
            // The angle this fold has now: setting it plays the folding to there.
            fun to(value: Double) {
                doc.folded.playing = false
                if (most > 0) doc.folded.fold = (index + (value / most).coerceIn(0.0, 1.0)) / steps.size
            }
            NumberField(most * share, { to(it) }, "Now", Modifier.weight(1f), unit = Measure.Degrees, onLive = { to(it) }, limits = Limits(0.0, maxOf(most, 1.0)), decimals = 0)
        }
        PropertyRow("Direction") { SegmentedChoice(FoldWay.entries.map { Choice(it, it.label) }, step.way, { doc.turnFold(step, it) }, Modifier.weight(1f), fill = true) }
    }
}

@Composable
private fun LookPanel(doc: PrintDoc, kirigami: Kirigami) {
    val look = doc.folded
    PropertyRows {
        BoardRow(doc, kirigami)
        PropertyRow("Show") { SegmentedChoice(listOf(Choice(false, "Outside"), Choice(true, "Inside")), look.inside, { look.inside = it }, Modifier.weight(1f), fill = true) }
        SwitchRow("Artwork", look.artwork, { look.artwork = it })
        SwitchRow("Fold lines", look.foldLines, { look.foldLines = it })
        SwitchRow("Sizes", look.sizes, { look.sizes = it })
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

/** Goes to the end of the fold being made, or back to its start: the folds are gone through one by one. */
fun PrintDoc.stepFold(by: Int) {
    val count = document.pattern()?.steps?.size ?: 0
    folded.playing = false
    if (count == 0) return
    val made = folded.fold * count
    val next = if (by > 0) kotlin.math.floor(made + 1e-9) + 1 else kotlin.math.ceil(made - 1e-9) - 1
    folded.fold = (next / count).coerceIn(0.0, 1.0)
}

/** The action bar over the folded view: the folding, the view, and a picture of it. */
fun foldedTools(doc: PrintDoc, savePicture: () -> Unit): List<List<Tool>> {
    val look = doc.folded
    fun to(fold: Double) {
        look.playing = false
        look.fold = fold
    }
    return listOf(
        listOf(
            Tool(if (look.playing) "Pause" else "Play the folding", if (look.playing) DittoIcons.Pause else DittoIcons.PlayArrow, listOf("Space"), color = PLAYS) { look.playing = !look.playing },
            Tool("Unfold everything", PrintIcons.UnfoldAll, enabled = look.fold > 0.0, why = "Nothing is folded.") { to(0.0) },
            Tool("Fold everything", PrintIcons.FoldAll, enabled = look.fold < 1.0, why = "Every fold is made.") { to(1.0) },
        ),
        listOf(
            Tool("Fit the view", PrintIcons.FitFrame, listOf("Home")) { look.home() },
            Tool("Sizes", DittoIcons.Straighten, listOf("M")) { look.sizes = !look.sizes },
        ),
        listOf(Tool("Save a picture", PrintIcons.Camera, onPick = savePicture)),
    )
}

/** The green of what plays, in every app. */
internal val PLAYS = Color(0xFF8FD694)

/** The quiet text under a kirigami document: what is chosen, the sheets and the zoom, or the fold that is being made. */
fun kirigamiFacts(doc: PrintDoc): List<Fact> {
    val pattern = doc.document.pattern() ?: return emptyList()
    if (doc.folded.main) {
        val count = pattern.steps.size
        return facts(false, if (count == 0) "No folds" else "Fold ${currentStep(doc.folded.fold, count) + 1} of $count", "${(doc.folded.zoom * 100).roundToInt()}%")
    }
    val chosen = doc.selected
    val what = when {
        chosen.size == 1 -> chosen[0].name
        chosen.size > 1 -> "${chosen.size} objects"
        doc.fold != null -> "Fold line"
        else -> doc.panel?.let { pattern.panel(it) }?.let { if (it.name.endsWith("panel")) it.name else "${it.name} panel" } ?: "Nothing selected"
    }
    val problems = Problems.of(doc.document).size + missingFonts(doc).size
    return facts(problems > 0, if (problems == 0) null else if (problems == 1) "1 problem" else "$problems problems", what, "1 sheet", "${doc.view.percent}%")
}

/** The small view of a kirigami document, first at the bottom right of the free room: the folded pattern beside the flat sheet, or the other way round. */
@Composable
fun KirigamiSecondView(doc: PrintDoc, right: Dp) {
    val look = doc.folded
    SecondView(
        look.place, if (look.main) "Flat" else "Folded",
        Modifier.onSizeChanged { look.wide = it.width }.dropPlace(doc.carrying, "second-view", ring = false) { _, _ -> null },
        size = SECOND_SIZE, rests = secondRests(right),
    ) {
        if (look.main) FlatCanvas(doc, Modifier.padding(8.dp))
        else {
            FoldedCanvas(doc, Modifier.padding(bottom = 36.dp), small = true)
            FoldBar(look, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}

/** The small view's size until it is sized by hand. */
internal val SECOND_SIZE = DpSize(292.dp, 372.dp)

/** Where the small view rests: beside the column of panels at the right, which takes [right], and over the action bar. */
internal fun secondRests(right: Dp) = PaddingValues(start = MARGIN, top = MARGIN, end = right + MARGIN, bottom = OVER_BAR)

/**
 * What stands over the folded view when it is the main one: the fold bar over the action bar, and the cube that turns the
 * view, at the place it was dragged to. [left] and [right] are what the columns of panels take, [aside] what the bars leave free.
 */
@Composable
fun BoxScope.FoldedOverlays(doc: PrintDoc, left: Dp, right: Dp, aside: Pair<Dp, Dp>, bar: BarPlace) {
    val look = doc.folded
    var foldBar by remember { mutableIntStateOf(0) }
    val overFoldBar = OVER_BAR + with(LocalDensity.current) { foldBar.toDp() } + MARGIN
    val spot = PrintPrefs.cube
    val margins = { place: CubePlace -> cubeMargins(place, left, right, aside, bar.at, overFoldBar) }
    Popover(Modifier.align(Alignment.BottomCenter).padding(start = aside.first, end = aside.second, bottom = OVER_BAR).width(300.dp).onSizeChanged { foldBar = it.height }) { FoldBar(look, Modifier.fillMaxWidth()) }
    CubeLanding(spot, margins = margins)
    ViewCube({ look.turn }, { look.turn = it }, spot, Modifier.align(spot.place.alignment).zIndex(if (spot.carried) 1f else 0f).padding(margins(spot.place)), upright = Upright.YUp)
}

/** How far from the view's edges the cube stands at [place]: beside the panels and the small view, and clear of the bars. */
internal fun cubeMargins(place: CubePlace, left: Dp, right: Dp, aside: Pair<Dp, Dp>, bar: BarPlace.At, overFoldBar: Dp): PaddingValues {
    val under = bar == when (place) {
        CubePlace.TopLeft -> BarPlace.At.TopLeft
        CubePlace.Top -> BarPlace.At.Top
        CubePlace.TopRight -> BarPlace.At.TopRight
        else -> null
    }
    val top = if (under) OVER_BAR else MARGIN
    return when (place) {
        CubePlace.TopLeft, CubePlace.Top, CubePlace.TopRight -> PaddingValues(start = left + MARGIN, end = right + MARGIN, top = top)
        CubePlace.BottomLeft -> PaddingValues(start = left + MARGIN, bottom = OVER_BAR)
        CubePlace.Bottom -> PaddingValues(start = aside.first, end = aside.second, bottom = overFoldBar)
        CubePlace.BottomRight -> PaddingValues(end = maxOf(right, aside.second) + MARGIN, bottom = OVER_BAR)
    }
}

/**
 * The kirigami presets of the start page: the ones most used, and a blank sheet. The New kirigami page has them all. A press
 * picks one, to be set up in a panel beside the tiles; [chosen] is the one picked.
 */
@Composable
fun kirigamiPresets(
    chosen: KirigamiPreset?, pick: (KirigamiPreset) -> Unit, blank: () -> Unit,
    /** Makes a tile a place for files, which go on what is made. */
    place: @Composable (name: String, make: () -> PrintDocument) -> Modifier,
): List<PresetGroup> = listOf(
    PresetGroup(
        "Kirigami: boxes and folded paper",
        listOf(
            KirigamiPreset.TUCK_BOX to "Sized from the deck", KirigamiPreset.DECK_BOX to "Lid and base", KirigamiPreset.MAILER to "Corrugated board",
            KirigamiPreset.SLOTTED_BOX to "Corrugated board", KirigamiPreset.ENVELOPE to "C6 to C4",
        ).map { (preset, line) -> Preset(preset.label, PresetDrawings.of(preset), preset.code, chosen = preset == chosen, line = line, modifier = place(preset.label) { PrintDocument.kirigami(Kirigami(preset)) }) { pick(preset) } } +
            Preset("Blank sheet", PresetDrawings.blankSheet, line = "Draw cuts and folds", modifier = place("Blank sheet") { PrintDocument.blankSheet() }, onOpen = blank),
    ),
)

/**
 * What a kirigami preset is made with, beside the tiles of the start page: its flat pattern, its sizes and its board. [doc] is the
 * document it becomes, not yet shown; [onCreate] shows it.
 */
@Composable
fun kirigamiSetup(doc: PrintDoc, onCreate: () -> Unit, onClose: () -> Unit, onRemove: (() -> Unit)? = null): Setup? {
    val kirigami = doc.document.kirigami ?: return null
    val pattern = doc.document.pattern() ?: return null
    val page = doc.document.pages.first()
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily)
    val layers = doc.document.layers.filter { layer -> layer.role.line && doc.document.shown(page).any { it.layer == layer.id } }
    val go: @Composable RowScope.() -> Unit = {
        if (onRemove != null) Button("Remove from my presets", onRemove, icon = DittoIcons.Delete)
        PageButton("Create ${kirigami.preset.label.lowercase()}", onCreate, icon = PrintIcons.Kirigami)
    }
    return Setup(doc, listOf(
        PanelSpec(SETUP_PRESET, kirigami.preset.label, actions = { IconButton(DittoIcons.Close, "Close", onClose, size = IconSize.Small) }) {
            val board = Ditto.colors.primaryContainer.copy(alpha = 0.5f)
            Canvas(Modifier.fillMaxWidth().height(280.dp).background(Ditto.colors.surfaceLowest, RoundedCornerShape(12.dp)).padding(16.dp)) {
                val box = pattern.bounds
                val scale = minOf(size.width / box.width.mm.toFloat(), size.height / box.height.mm.toFloat())
                val origin = Offset(size.width / 2 - box.centre.x.mm.toFloat() * scale, size.height / 2 - box.centre.y.mm.toFloat() * scale)
                for (panel in pattern.panels) drawPath(
                    androidx.compose.ui.graphics.Path().apply {
                        panel.corners.forEachIndexed { index, at -> (origin + Offset(at.x.mm.toFloat(), at.y.mm.toFloat()) * scale).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                        close()
                    },
                    board,
                )
                drawObjects(doc.document, page, origin, scale, art, shown = { it.role.line })
            }
            Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                for (layer in layers) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val dashes = if (layer.role.style == com.isycat.dittoprint.model.LineStyle.SOLID) null else floatArrayOf(4f, 3f)
                    Canvas(Modifier.width(18.dp).height(2.dp)) {
                        drawLine(Ink(layer.role.rgb).color(), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), pathEffect = dashes?.let { PathEffect.dashPathEffect(floatArrayOf(it[0].dp.toPx(), it[1].dp.toPx())) })
                    }
                    Text(if (layer.name == "Crease") "Fold" else layer.name, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                }
            }
            if (kirigami.preset.code.isNotEmpty()) PropertyRows { PropertyRow("Code") { ReadValue(kirigami.preset.code, Modifier.weight(1f)) } }
        },
        PanelSpec(SETUP_SIZE, "Size") { KirigamiPanel(doc, kirigami, pattern, setup = true) },
        PanelSpec(SETUP_BOARD, "Board") { BoardPanel(doc, kirigami) },
    ), onCreate, go)
}

