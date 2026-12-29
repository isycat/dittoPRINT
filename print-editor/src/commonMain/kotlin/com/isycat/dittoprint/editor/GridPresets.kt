package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import com.isycat.compose.ditto.DialogFrame
import com.isycat.compose.ditto.LabelColumn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Badge
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Card
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.InlineEdit
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.Refusal
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.SearchField
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tone
import com.isycat.compose.ditto.matchScore
import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.SavedGrid
import com.isycat.dittoprint.model.SavedPresets
import com.isycat.dittoprint.model.Size

/** The grids to choose from: the ones dittoPRINT has, on the sheet each is made for, then the person's own. */
fun allGridPresets(saved: SavedPresets): List<SavedGrid> =
    GridLayout.presets.map { SavedGrid(it, if (it == GridLayout.BOOKLET) Paper.A4.size.turned() else Paper.A4.size) } + saved.grids

/** [size] as a sheet is named: "A4 portrait", or its sides where it is no standard paper. */
fun paperName(size: Size): String =
    Paper.named(size)?.let { "${it.name} ${if (size.landscape) "landscape" else "portrait"}" } ?: "${mm(size.width)} × ${mm(size.height)} mm"

/** [document] with [preset] as its grid. A sheet takes the preset's paper; a merge keeps its own and sizes its template. */
fun withGridPreset(document: PrintDocument, preset: SavedGrid): PrintDocument = when {
    document.merge != null -> document.copy(grid = preset.grid, pages = document.pages.mapIndexed { index, page -> if (index == 0) page.copy(size = preset.grid.cell) else page })
    else -> document.copy(grid = preset.grid, pages = document.pages.map { it.copy(size = preset.paper) })
}

/**
 * Every grid preset with what it sets, to choose one from or to keep the document's own grid as one. In a document
 * with a grid a press changes its grid; in any other it opens a new sheet of that grid.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GridPresetsDialog(doc: PrintDoc) {
    val close = { doc.gridPresets = false }
    val own = doc.document.grid
    var query by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    DialogFrame(
        "Grid presets", close, Modifier.width(1400.dp), closes = true,
        heading = {
            if (naming && own != null) {
                InlineEdit(
                    "",
                    { name ->
                        val kept = name.trim()
                        PrintPrefs.keepPresets(PrintPrefs.presets.withGrid(kept, own, doc.document.merge?.paper ?: doc.document.sheet))
                        doc.edit("Name the grid $kept") { it.copy(grid = it.grid?.copy(preset = kept)) }
                    },
                    { naming = false }, Modifier.width(240.dp),
                    check = { typed -> SavedPresets.gridNameRefused(typed)?.let { Refusal(it) } }, placeholder = "Name of the preset",
                )
                Button("Cancel", { naming = false })
            } else {
                SearchField(query, { query = it }, "Find a preset", Modifier.width(240.dp))
                Button("Save this grid", { naming = true }, icon = DittoIcons.Add, enabled = own != null, tip = if (own == null) "This document has no grid." else "")
            }
        },
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            ScrollColumn(Modifier.fillMaxWidth()) {
                val found = allGridPresets(PrintPrefs.presets).filter { query.isBlank() || matchScore(it.name, query) != null }
                FlowRow(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(12.dp)) {
                    for (preset in found) GridPresetCard(
                        preset, inUse = own?.preset == preset.name, mine = PrintPrefs.presets.grids.any { it.name == preset.name },
                        onClick = {
                            if (own != null) doc.edit("Use the ${preset.name} preset") { withGridPreset(it, preset) }
                            else PrintHost.documents?.show(PrintType.started(doc.context, PrintDocument.sheet(preset.grid, Paper(paperName(preset.paper), preset.paper))), PrintType)
                            close()
                        },
                    )
                    if (found.isEmpty()) Text("No preset by that name.", color = Ditto.colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** The mark of a grid preset: its own for each the program has. */
internal fun gridIcon(preset: String) = when (preset) {
    GridLayout.CARD_SHEET.preset, GridLayout.TAROT.preset -> PrintIcons.CardSheet
    GridLayout.LABELS.preset -> PrintIcons.Labels
    GridLayout.STICKERS.preset -> PrintIcons.Stickers
    GridLayout.BUSINESS_CARDS.preset, GridLayout.NAME_BADGES.preset -> PrintIcons.BusinessCards
    GridLayout.BOOKLET.preset -> PrintIcons.Booklet
    else -> PrintIcons.Grid
}

private fun lines(grid: GridLayout) = when (grid.cutLines) {
    CutLines.NONE -> if (grid.preset == GridLayout.LABELS.preset) "None, pre-cut sheet" else "None"
    CutLines.SQUARE -> "Cut, square corners"
    CutLines.ROUND -> "Cut, round corners"
    CutLines.ELLIPSE -> "Cut, round each"
    CutLines.CROP_MARKS -> "Crop marks"
    CutLines.FOLD -> "Fold line"
}

private fun contents(grid: GridLayout) = when {
    grid.preset == GridLayout.BOOKLET.preset -> "Pages in booklet order"
    grid.preset == GridLayout.LABELS.preset -> "One design, repeated"
    grid.preset == GridLayout.STICKERS.preset -> "Pictures, one design"
    grid.printBacks -> if (grid.preset == GridLayout.BUSINESS_CARDS.preset) "One design, with back" else "Pictures, with backs"
    else -> "Pictures"
}

@Composable
private fun GridPresetCard(preset: SavedGrid, inUse: Boolean, mine: Boolean, onClick: () -> Unit) {
    val grid = preset.grid
    val fit = grid.fits(preset.paper)
    val edge = if (inUse) Modifier else Modifier.border(1.dp, Ditto.colors.line, RoundedCornerShape(16.dp))
    Card(Modifier.width(260.dp).then(edge), chosen = inUse, onClick = onClick) {
        Row(Modifier.fillMaxWidth().height(24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(gridIcon(preset.name), null, size = 18.dp, tint = Ditto.colors.primary)
            Text(preset.name, Modifier.weight(1f), Ditto.type.title, Ditto.colors.onSurface, lines = 1)
            if (inUse) Badge("In use", tone = Tone.Chosen)
            if (mine) IconButton(DittoIcons.Delete, "Remove ${preset.name} from my presets", { PrintPrefs.keepPresets(PrintPrefs.presets.withoutGrid(preset.name)) }, size = IconSize.Small)
        }
        GridPicture(preset, Modifier.fillMaxWidth().height(226.dp))
        PropertyRows(Modifier.padding(top = 6.dp), remember { LabelColumn(78.dp) }) {
            PropertyRow("Page") { ReadValue(paperName(preset.paper), Modifier.weight(1f)) }
            PropertyRow("Cell size") { ReadValue("${mm(grid.cell.width)} × ${mm(grid.cell.height)}", Modifier.weight(1f), unit = "mm") }
            PropertyRow("Pitch") { ReadValue("${mm(grid.pitch.width)} × ${mm(grid.pitch.height)}", Modifier.weight(1f), unit = "mm") }
            PropertyRow("Per sheet") { ReadValue(if (fit.perSheet == 0) "None" else "${fit.columns} × ${fit.rows} = ${fit.perSheet}", Modifier.weight(1f)) }
            PropertyRow("Fill gaps") { ReadValue(if (grid.fillGaps) "On, ${mm(grid.fillMargin)} mm margin" else "Off", Modifier.weight(1f)) }
            PropertyRow("Lines") { ReadValue(lines(grid) + if (grid.cropMarks && grid.cutLines != CutLines.CROP_MARKS) ", crop marks" else "", Modifier.weight(1f)) }
            PropertyRow("Contents") { ReadValue(contents(grid), Modifier.weight(1f)) }
        }
    }
}

private val cellFill = Color(0xFFE3DDFF)
private val quietLine = Color(0xFF9A96B8)

/** The sheet of [preset] with its cells, the lines that are cut in the cut layer's colour. */
@Composable
private fun GridPicture(preset: SavedGrid, modifier: Modifier) {
    val grid = preset.grid
    val cut = Color(0xFF000000 or LayerRole.CUT.rgb.toLong())
    Canvas(modifier) {
        val sheetW = preset.paper.width.mm.toFloat()
        val sheetH = preset.paper.height.mm.toFloat()
        val by = minOf(size.width / sheetW, size.height / sheetH)
        val origin = Offset((size.width - sheetW * by) / 2, (size.height - sheetH * by) / 2)
        drawRect(Color.White, origin, PxSize(sheetW * by, sheetH * by))
        val line = Stroke(1.dp.toPx())
        for (cell in grid.cells(preset.paper)) {
            val at = origin + Offset(cell.x.mm.toFloat() * by, cell.y.mm.toFloat() * by)
            val area = PxSize(cell.width.mm.toFloat() * by, cell.height.mm.toFloat() * by)
            when (grid.cutLines) {
                CutLines.ELLIPSE -> {
                    drawOval(cellFill, at, area)
                    drawOval(cut, at, area, style = line)
                }
                CutLines.ROUND -> {
                    val corner = CornerRadius(grid.cornerRadius.mm.toFloat() * by)
                    drawRoundRect(cellFill, at, area, corner)
                    drawRoundRect(cut, at, area, corner, style = line)
                }
                else -> {
                    drawRect(cellFill, at, area)
                    drawRect(if (grid.cutLines == CutLines.SQUARE) cut else quietLine, at, area, style = line)
                }
            }
        }
    }
}
