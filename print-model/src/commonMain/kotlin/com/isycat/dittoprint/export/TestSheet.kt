package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.mm

/**
 * A sheet for measuring how far a printer's two sides are apart. The front has a cross at its middle. The back has a
 * scale of millimetre lines through its middle, so the line the front's cross falls on, held to the light, is how far
 * the back has to move.
 */
object TestSheet {
    /** How far the scale reaches each way from the middle, in millimetres. */
    const val REACH = 10
    private const val LINE = 0.2

    fun document(paper: Size): PrintDocument {
        val blank = PrintDocument.blankPage()
        val layer = blank.layers.first { it.role == LayerRole.COLOR }.id
        val cx = paper.width.mm / 2
        val cy = paper.height.mm / 2
        fun bar(id: String, x: Double, y: Double, w: Double, h: Double): PrintObject =
            Shape(id, "Line", layer, Rect(Length(x), Length(y), Length(w), Length(h)), fill = Ink.BLACK)
        fun words(id: String, text: String, x: Double, y: Double, w: Double, h: Double, size: Double = 9.0): PrintObject =
            TextFrame(id, "Words", layer, Rect(Length(x), Length(y), Length(w), Length(h)), text = text, style = TextStyle(sizePt = size))
        val front = listOf(
            bar("f-x", cx - 20, cy - LINE / 2, 40.0, LINE),
            bar("f-y", cx - LINE / 2, cy - 20, LINE, 40.0),
            words("f-w", "Front", cx - 20, cy + 24, 60.0, 8.0),
        )
        val back = ArrayList<PrintObject>()
        back += bar("b-x", cx - REACH, cy - LINE / 2, REACH * 2.0, LINE)
        back += bar("b-y", cx - LINE / 2, cy - REACH, LINE, REACH * 2.0)
        for (step in -REACH..REACH) {
            if (step == 0) continue
            // Every fifth line is longer.
            val half = if (step % 5 == 0) 3.0 else 1.5
            back += bar("b-x$step", cx + step - LINE / 2, cy - half, LINE, half * 2)
            back += bar("b-y$step", cx - half, cy + step - LINE / 2, half * 2, LINE)
        }
        back += words("b-px", "X +", cx + REACH + 2, cy - 2, 12.0, 6.0, 7.0)
        back += words("b-py", "Y +", cx - 3, cy + REACH + 1.5, 12.0, 6.0, 7.0)
        back += words(
            "b-w", "Back. Hold the sheet to the light. Count the lines from the middle to where the front's cross falls, towards + or away from it, across (X) and down (Y). Those are the back offset.",
            cx - 50, cy + 24, 100.0, 30.0,
        )
        val first = blank.pages.first().copy(size = paper, objects = front, bleed = Length.ZERO)
        return blank.copy(pages = listOf(first, Page("page-2", paper, bleed = Length.ZERO, objects = back)))
    }
}
