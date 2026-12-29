package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.bridged
import com.isycat.dittoprint.model.CutLine
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.cellOutline
import com.isycat.dittoprint.model.LineStyle
import com.isycat.dittoprint.model.Size
import kotlin.math.roundToLong

/** Cut and fold lines as files a cutter's program opens. Lines are grouped by what they are for, each group in its print colour. */
object CutFiles {
    /** A number with at most three decimals: a thousandth of a millimetre. */
    private fun n(value: Double): String {
        val rounded = (value * 1000).roundToLong()
        val whole = rounded / 1000
        val rest = kotlin.math.abs(rounded % 1000)
        val sign = if (rounded < 0 && whole == 0L) "-" else ""
        return if (rest == 0L) "$sign$whole" else "$sign$whole.${rest.toString().padStart(3, '0').trimEnd('0')}"
    }

    /** Whether [grid] has a line round each of its cells. */
    fun outlined(grid: com.isycat.dittoprint.model.GridLayout): Boolean = grid.cellOutline(com.isycat.dittoprint.model.Rect(Length.ZERO, Length.ZERO, grid.cell.width, grid.cell.height)) != null

    private fun hex(rgb: Int) = "#" + rgb.toString(16).uppercase().padStart(6, '0')

    /** The colour [role]'s lines have in a file, in a word. */
    fun colourName(role: LayerRole): String = when (role) {
        LayerRole.CUT -> "red"
        LayerRole.MOUNTAIN_FOLD -> "orange"
        LayerRole.VALLEY_FOLD -> "blue"
        LayerRole.PERFORATION -> "yellow"
        LayerRole.HALF_CUT -> "green"
        else -> "grey"
    }

    /** What is left uncut on each side of a corner that is bridged. */
    val BRIDGE = Length(0.4)

    /** [lines] with the corners of what is cut left joined to the sheet. */
    fun bridged(lines: List<CutLine>): List<CutLine> = lines.flatMap { line -> if (line.role == LayerRole.CUT) line.outline.bridged(BRIDGE).map { CutLine(line.role, it) } else listOf(line) }

    /** The name a group or layer of [role]'s lines has in a file. */
    fun layerName(role: LayerRole): String = role.label.replace(' ', '_')

    /**
     * An SVG of [sheet]'s size in millimetres, one group for each kind of line. Lines are hairlines in the role's colour,
     * which is how a cutter's program tells them apart.
     */
    fun svg(sheet: Size, lines: List<CutLine>, title: String = ""): String {
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${n(sheet.width.mm)}mm\" height=\"${n(sheet.height.mm)}mm\" viewBox=\"0 0 ${n(sheet.width.mm)} ${n(sheet.height.mm)}\">\n")
        if (title.isNotEmpty()) out.append("  <title>${escaped(title)}</title>\n")
        for ((role, group) in lines.groupBy { it.role }) {
            val dashes = when (role.style) {
                LineStyle.SOLID -> ""
                LineStyle.DASHED -> " stroke-dasharray=\"2 1\""
                LineStyle.DOTTED -> " stroke-dasharray=\"0.3 1\""
                LineStyle.DASH_DOT -> " stroke-dasharray=\"3 1 0.3 1\""
            }
            out.append("  <g id=\"${layerName(role)}\" fill=\"none\" stroke=\"${hex(role.rgb)}\" stroke-width=\"0.1\"$dashes>\n")
            for (line in group) {
                val outline = line.outline
                val d = StringBuilder("M${n(outline.start.x.mm)} ${n(outline.start.y.mm)}")
                for (step in outline.steps) {
                    val h1 = step.handle1
                    val h2 = step.handle2
                    if (h1 != null && h2 != null) d.append(" C${n(h1.x.mm)} ${n(h1.y.mm)} ${n(h2.x.mm)} ${n(h2.y.mm)} ${n(step.to.x.mm)} ${n(step.to.y.mm)}")
                    else d.append(" L${n(step.to.x.mm)} ${n(step.to.y.mm)}")
                }
                if (outline.closed) d.append(" Z")
                out.append("    <path d=\"$d\"/>\n")
            }
            out.append("  </g>\n")
        }
        out.append("</svg>\n")
        return out.toString()
    }

    private fun escaped(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** The DXF colour index nearest each role's colour. */
    private fun colourIndex(role: LayerRole) = when (role) {
        LayerRole.CUT -> 6
        LayerRole.MOUNTAIN_FOLD -> 30
        LayerRole.VALLEY_FOLD -> 5
        LayerRole.PERFORATION -> 2
        LayerRole.HALF_CUT -> 3
        else -> 8
    }

    /**
     * A DXF (R12, which every cutter's program reads) in millimetres, one layer for each kind of line. Curves are
     * written as short straight lines. DXF counts up from the bottom, so the sheet is turned over to keep its look.
     */
    fun dxf(sheet: Size, lines: List<CutLine>): String {
        val out = StringBuilder()
        fun pair(code: Int, value: String) {
            out.append(code).append('\n').append(value).append('\n')
        }
        pair(0, "SECTION")
        pair(2, "HEADER")
        pair(9, "\$ACADVER")
        pair(1, "AC1009")
        pair(9, "\$INSUNITS")
        pair(70, "4")
        pair(9, "\$EXTMIN")
        pair(10, "0")
        pair(20, "0")
        pair(9, "\$EXTMAX")
        pair(10, n(sheet.width.mm))
        pair(20, n(sheet.height.mm))
        pair(0, "ENDSEC")
        val roles = lines.map { it.role }.distinct()
        pair(0, "SECTION")
        pair(2, "TABLES")
        pair(0, "TABLE")
        pair(2, "LAYER")
        pair(70, roles.size.toString())
        for (role in roles) {
            pair(0, "LAYER")
            pair(2, layerName(role))
            pair(70, "0")
            pair(62, colourIndex(role).toString())
            pair(6, "CONTINUOUS")
        }
        pair(0, "ENDTAB")
        pair(0, "ENDSEC")
        pair(0, "SECTION")
        pair(2, "ENTITIES")
        for (line in lines) {
            val points = line.outline.flattened()
            pair(0, "POLYLINE")
            pair(8, layerName(line.role))
            pair(66, "1")
            pair(70, if (line.outline.closed) "1" else "0")
            for (point in points) {
                pair(0, "VERTEX")
                pair(8, layerName(line.role))
                pair(10, n(point.x.mm))
                pair(20, n(sheet.height.mm - point.y.mm))
            }
            pair(0, "SEQEND")
        }
        pair(0, "ENDSEC")
        pair(0, "EOF")
        return out.toString()
    }
}
