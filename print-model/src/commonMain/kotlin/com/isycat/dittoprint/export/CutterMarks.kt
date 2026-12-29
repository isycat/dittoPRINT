package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.mm

/** The cutter the artwork gets marks for. */
enum class Cutter(val label: String) {
    NONE("None"),

    /** A square in the top left corner, and an angle in the top right and the bottom left one. */
    SILHOUETTE("Silhouette, 3 marks"),
}

/** The marks a cutter finds a printed sheet by, and the area it cuts between them. */
object CutterMarks {
    /** The side of the square mark. */
    val SQUARE = 5.mm

    /** The length of each arm of the angles, and its width. */
    val ARM = 15.mm
    val WIDTH = 1.mm

    /** From the marks' outer edge to the area that is cut. */
    val CLEAR = 3.mm

    /** The marks on a sheet of size [sheet], their outer edges [inset] from its edges, as filled boxes. */
    fun boxes(sheet: Size, inset: Length): List<Rect> {
        val right = sheet.width - inset
        val bottom = sheet.height - inset
        return listOf(
            Rect(inset, inset, SQUARE, SQUARE),
            Rect(right - ARM, inset, ARM, WIDTH), Rect(right - WIDTH, inset, WIDTH, ARM),
            Rect(inset, bottom - WIDTH, ARM, WIDTH), Rect(inset, bottom - ARM, WIDTH, ARM),
        )
    }

    /** The part of a sheet of size [sheet] that is cut, with marks [inset] from its edges. */
    fun area(sheet: Size, inset: Length): Rect {
        val edge = inset + CLEAR
        return Rect(edge, edge, (sheet.width - edge * 2.0).coerceAtLeast(Length.ZERO), (sheet.height - edge * 2.0).coerceAtLeast(Length.ZERO))
    }
}
