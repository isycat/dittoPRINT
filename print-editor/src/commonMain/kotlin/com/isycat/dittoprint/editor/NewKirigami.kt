package com.isycat.dittoprint.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Chip
import com.isycat.compose.ditto.DiagramTile
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.DittoPage
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.SearchField
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.matchScore
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PresetGroupKind
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.editormodule.host.HostDocuments

/**
 * Every kirigami preset, to start one from: found by name or by its code, narrowed to one group by the chips. A press
 * on a preset sets it up in the panel at the right, and Create there opens it. [onBack] goes back to the start page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewKirigamiPage(state: HostDocuments, onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<PresetGroupKind?>(null) }
    var setup by remember { mutableStateOf<PrintDoc?>(null) }
    // Whether only the person's own presets show, and the name of the one being set up.
    var mine by remember { mutableStateOf(false) }
    var own by remember { mutableStateOf<String?>(null) }
    val chosen = setup?.document?.kirigami?.preset.takeIf { own == null }
    val saved = PrintPrefs.presets.kirigami.filter { query.isBlank() || matchScore(it.name, query) != null }
    fun found(preset: KirigamiPreset) = (group == null || preset.group == group) &&
        (query.isBlank() || matchScore(preset.label, query) != null || (preset.code.isNotEmpty() && matchScore(preset.code, query) != null))
    Row(
        Modifier.fillMaxSize().background(Ditto.colors.surface).onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && query.isEmpty()) {
                if (setup != null) setup = null else onBack()
                true
            } else false
        },
    ) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 32.dp, end = 24.dp, top = 24.dp, bottom = 40.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                // The board has no way back of its own; without one the start page could not be reached again.
                IconButton(DittoIcons.ArrowBack, "Back to the start page", onBack)
                Text("New kirigami", Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, Ditto.type.headsUp, Ditto.colors.onSurface)
                Button("Blank sheet", { state.show(PrintType.started(state.documentContext, PrintDocument.blankSheet()), PrintType) }, icon = PrintIcons.Draw)
                Button("Import SVG or DXF", { state.askOpen("Import SVG or DXF", listOf("*.svg", "*.dxf"), "Drawings") { state.open(it) } }, icon = PrintIcons.Lines)
            }
            DittoPage {
                FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    SearchField(query, { query = it }, "Search presets and codes", Modifier.width(280.dp))
                    Chip("All", group == null && !mine, {
                        group = null
                        mine = false
                    })
                    for (kind in PresetGroupKind.entries) Chip(kind.chip, group == kind, { on ->
                        group = if (on) kind else null
                        mine = false
                    })
                    Chip("My presets", mine, { on ->
                        mine = on
                        group = null
                    })
                }
            }
            if ((mine || group == null) && saved.isNotEmpty()) {
                Text("My presets", Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }, Ditto.type.heading, Ditto.colors.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (preset in saved) DiagramTile(preset.name, PresetDrawings.of(preset.kirigami.preset), {
                        setup = PrintType.started(state.documentContext, PrintDocument.kirigami(preset.kirigami))
                        own = preset.name
                    }, chosen = preset.name == own, tip = preset.name)
                }
            }
            if (mine && saved.isEmpty()) Text(
                if (PrintPrefs.presets.kirigami.isEmpty()) "No presets of your own yet. The star on a kirigami document’s Kirigami panel saves its sizes as one." else "None of your presets has that name.",
                Modifier.padding(top = 24.dp), color = Ditto.colors.onSurfaceVariant,
            )
            if (!mine) for (kind in PresetGroupKind.entries) {
                val presets = KirigamiPreset.entries.filter { it.group == kind && found(it) }
                if (presets.isEmpty()) continue
                Text(kind.label, Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }, Ditto.type.heading, Ditto.colors.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (preset in presets) DiagramTile(preset.label, PresetDrawings.of(preset), {
                        setup = PrintType.started(state.documentContext, PrintDocument.kirigami(Kirigami(preset)))
                        own = null
                    }, chosen = preset == chosen, line = preset.about)
                }
            }
            if (!mine && KirigamiPreset.entries.none(::found) && saved.isEmpty()) Text("No preset by that name or code.", Modifier.padding(top = 24.dp), color = Ditto.colors.onSurfaceVariant)
        }
        setup?.let { doc ->
            // The panels scroll by themselves, so nothing round them may.
            Box(Modifier.fillMaxHeight().padding(16.dp)) {
                KirigamiSetup(doc, onCreate = {
                    state.show(doc, PrintType)
                    setup = null
                }, onClose = { setup = null }, onRemove = own?.let { name ->
                    {
                        PrintPrefs.keepPresets(PrintPrefs.presets.withoutKirigami(name))
                        setup = null
                        own = null
                    }
                })
            }
        }
        if (setup == null) Spacer(Modifier.width(16.dp))
    }
}
