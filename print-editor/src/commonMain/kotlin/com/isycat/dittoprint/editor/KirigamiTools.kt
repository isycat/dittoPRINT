package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.FoldWay
import com.isycat.compose.ditto.Tool
import com.isycat.dittoprint.model.FoldPanel
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.artworkOn
import com.isycat.dittoprint.model.withArtworkTurned

/** The fill a panel gets from the bar: the one last given to a panel of this pattern, else a light grey. */
private val PANEL_FILL = Ink(0xD9D7E8)

/** The bar of a kirigami while no object is chosen: what its chosen panel takes, else what can be drawn on the sheet. */
fun kirigamiTools(doc: PrintDoc, line: Tool, shape: Tool): List<List<Tool>> {
    val panel = doc.panel?.let { doc.document.pattern()?.panel(it) }
    if (panel != null && doc.tool == ToolKind.SELECT) return panelTools(doc, panel)
    val fold = doc.fold?.takeIf { doc.tool == ToolKind.SELECT }?.let { name -> doc.document.pattern()?.steps?.firstOrNull { it.name == name } }
    fun tool(kind: ToolKind, name: String, icon: androidx.compose.ui.graphics.vector.ImageVector, key: String?) =
        Tool(name, icon, listOfNotNull(key), on = doc.tool == kind) { doc.pick(kind) }
    if (fold != null) return listOf(
        listOf(
            tool(ToolKind.CREASE, "Fold line", PrintIcons.Crease, "F"), line,
            Tool("Mountain or valley", PrintIcons.MountainValley) { doc.turnFold(fold, if (fold.way == FoldWay.AWAY) FoldWay.TOWARDS else FoldWay.AWAY) },
            tool(ToolKind.GLUE, "Glue area", PrintIcons.Glue, null),
        ),
    )
    return listOf(
        listOf(line, tool(ToolKind.CREASE, "Fold line", PrintIcons.Crease, "F"), tool(ToolKind.GLUE, "Glue area", PrintIcons.Glue, null)),
        listOf(tool(ToolKind.TEXT, "Text", PrintIcons.Text, "T"), tool(ToolKind.PICTURE, "Picture", PrintIcons.AddPicture, "I"), shape),
    )
}

internal fun panelTools(doc: PrintDoc, panel: FoldPanel): List<List<Tool>> {
    val kirigami = doc.document.kirigami ?: return emptyList()
    val name = panel.name.lowercase()
    val filled = panel.id in kirigami.fills
    val artwork = doc.page.artworkOn(panel)
    return listOf(
        listOf(
            Tool("Picture on panel", PrintIcons.AddPicture) { PrintHost.askPicture("Picture on the $name") { doc.place(it, panel.bounds) } },
            Tool("Picture across panels", PrintIcons.PictureAcross) { doc.document.pattern()?.let { pattern -> PrintHost.askPicture("Picture across the panels") { doc.place(it, pattern.bounds) } } },
            Tool("Text on panel", PrintIcons.Text) { doc.textOn(panel) },
        ),
        listOf(
            Tool(if (filled) "Remove the fill" else "Fill panel", PrintIcons.Fill) { doc.fillPanel(panel.id, !filled) },
            Tool("Turn artwork 90°", PrintIcons.Turn, enabled = artwork.isNotEmpty(), why = "No artwork lies on this panel.") {
                val on = doc.pageId
                doc.edit("Turn the artwork on the $name") { it.pattern()?.panel(panel.id)?.let { now -> it.withArtworkTurned(on, now) } ?: it }
            },
            Tool("Glue area", PrintIcons.Glue, on = panel.glue) { doc.gluePanel(panel) },
        ),
    )
}

/** Fills the panel [id] with the fill last given to a panel, or takes its fill away. */
fun PrintDoc.fillPanel(id: String, fill: Boolean) = edit(if (fill) "Fill panel" else "Remove panel fill") { before ->
    val kirigami = before.kirigami ?: return@edit before
    before.withKirigami(kirigami.copy(fills = if (fill) kirigami.fills + (id to (kirigami.fills.values.lastOrNull() ?: PANEL_FILL)) else kirigami.fills - id))
}

/** Makes [panel] a glue area, or no longer one. A panel set back to what its preset makes it is no longer kept as set. */
fun PrintDoc.gluePanel(panel: FoldPanel) = edit(if (panel.glue) "Take the glue off the ${panel.name.lowercase()}" else "Make the ${panel.name.lowercase()} a glue area") { before ->
    val kirigami = before.kirigami ?: return@edit before
    val own = kirigami.copy(glue = kirigami.glue - panel.id).pattern().panel(panel.id)?.glue
    before.withKirigami(kirigami.copy(glue = if (own == !panel.glue) kirigami.glue - panel.id else kirigami.glue + (panel.id to !panel.glue)))
}

/** Adds a text frame that fills [panel] less a margin, and starts typing in it. */
fun PrintDoc.textOn(panel: FoldPanel) {
    val room = panel.bounds
    val margin = Length(minOf(3.0, room.width.mm / 6, room.height.mm / 6))
    val frame = Rect(room.x + margin, room.y + margin, room.width - margin * 2.0, room.height - margin * 2.0)
    val on = pageId
    val layer = (document.layerFor(LayerRole.COLOR) ?: document.layers.first()).id
    var made: String? = null
    edit("Add text on the ${panel.name.lowercase()}") { before ->
        before.adding(on) { id ->
            made = id
            TextFrame(id, before.freeName(on, "${panel.name} text"), layer, frame)
        }?.first ?: before
    }
    made?.let {
        selection = setOf(it)
        editing = it
    }
}
