package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable

/** How a line on a line layer is drawn. */
enum class LineStyle { SOLID, DASHED, DOTTED, DASH_DOT }

/**
 * What a layer is for at the printer or cutter. Ink roles hold artwork. Line roles hold lines a cutter reads, each with
 * its print colour and line style.
 */
@Serializable
enum class LayerRole(val label: String, val line: Boolean, val rgb: Int, val style: LineStyle = LineStyle.SOLID) {
    COLOR("Color", false, 0xBCB1F1),
    WHITE("White", false, 0xFFFFFF),
    OVERLAY("Overlay", false, 0xF29BC1),
    DEPTH("Depth", false, 0x6B9CF6),
    CUT("Cut", true, 0xE6007E),
    MOUNTAIN_FOLD("Mountain fold", true, 0xF39200, LineStyle.DASH_DOT),
    VALLEY_FOLD("Valley fold", true, 0x009FE3, LineStyle.DASHED),
    PERFORATION("Perforation", true, 0xFFD400, LineStyle.DOTTED),
    HALF_CUT("Half cut", true, 0x3AAA35, LineStyle.DASHED),
    GLUE("Glue area", true, 0x9A9AA8, LineStyle.DOTTED),
}

/** A layer of a document. Every object is on one. */
@Serializable
data class Layer(
    val id: String,
    val name: String,
    val role: LayerRole,
    val visible: Boolean = true,
    val locked: Boolean = false,
    /** How its pictures print on a sheet. */
    val settings: LayerSettings? = null,
) {
    companion object {
        /** The layers a new page document starts with, front first. */
        fun pageDefaults() = listOf(
            Layer("cut", "Cut", LayerRole.CUT),
            Layer("color", "Color", LayerRole.COLOR),
            Layer("white", "White", LayerRole.WHITE),
        )
    }
}
