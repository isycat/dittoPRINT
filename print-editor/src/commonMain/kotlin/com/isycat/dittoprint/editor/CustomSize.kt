package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.PageButton
import com.isycat.compose.ditto.Panel
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Size

/** A size typed on the start page for a new document: a page of that size, or a sheet of [cards] of it. */
class CustomSize(val cards: Boolean) {
    var width by mutableStateOf(if (cards) 63.0 else 210.0)
    var height by mutableStateOf(if (cards) 88.0 else 297.0)

    val size: Size get() = Size(Length(width), Length(height))

    /** The grid of a sheet of cards of this size, a gap of 3 mm between them. */
    val grid: GridLayout get() = GridLayout.CARD_SHEET.withCell(size).copy(preset = "Custom", pitch = Size(Length(width + GAP), Length(height + GAP)))

    /** The document the size makes. */
    fun document(): PrintDocument =
        if (cards) PrintDocument.sheet(grid)
        // The margins of a small page are a tenth of its shorter side, and never more than those of A4.
        else PrintDocument(pages = listOf(Page("page-1", size, margins = Insets.all(Length(minOf(15.0, minOf(width, height) / 10))))), nextId = 2)

    private companion object {
        const val GAP = 3.0
    }
}

private val pageLimits = Limits(10.0, 5000.0, soft = true, fills = false)

/** The size of a new page or card, typed beside the start page's tiles. */
@Composable
fun CustomSizeSetup(custom: CustomSize, onCreate: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.width(PrintPrefs.setupWidth)) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.End) {
            Panel(if (custom.cards) "Custom card size" else "Custom size", actions = { IconButton(DittoIcons.Close, "Close", onClose, size = IconSize.Small) }) {
                PropertyRows {
                    PropertyRow(if (custom.cards) "Card size" else "Size") {
                        Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                            NumberField(custom.width, { custom.width = pageLimits.least(it) }, "Width", Modifier.weight(1f), Measure.Millimetres, limits = pageLimits, word = "W")
                            NumberField(custom.height, { custom.height = pageLimits.least(it) }, "Height", Modifier.weight(1f), Measure.Millimetres, limits = pageLimits, word = "H")
                        }
                    }
                    if (custom.cards) {
                        val fit = custom.grid.fits(Paper.A4.size)
                        PropertyRow("Fits") { ReadValue(if (fit.perSheet == 0) "None: the card is larger than A4" else "${fit.columns} × ${fit.rows}, ${fit.perSheet} on A4", Modifier.weight(1f)) }
                    }
                }
            }
            PageButton(if (custom.cards) "Create card sheet" else "Create page", onCreate, icon = if (custom.cards) PrintIcons.CardSheet else PrintIcons.AddPage)
        }
        Box(Modifier.matchParentSize()) { SetupEdge() }
    }
}
