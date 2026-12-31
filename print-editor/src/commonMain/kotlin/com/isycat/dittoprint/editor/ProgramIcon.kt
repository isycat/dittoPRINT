package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser

/**
 * dittoPRINT's icon: two cards with a stack of layers, as `icons/dittoprint.svg` ([Tile]) and `icons/dittoprint-mark.svg` ([Mark])
 * have it. `tools/program-icons.mjs` writes those files; ProgramIconTest holds this drawing to them. It is drawn in code, so
 * the program needs no picture beside it.
 */
class ProgramIcon private constructor(private val tile: Boolean) : Painter() {
    // Made as it is first drawn: a program makes its icon before Compose's graphics are registered.
    private val full by lazy(LazyThreadSafetyMode.NONE) { fullGlyph() }
    private val small by lazy(LazyThreadSafetyMode.NONE) { if (tile) smallTileGlyph() else smallMarkGlyph() }
    private val middle by lazy(LazyThreadSafetyMode.NONE) { smallMarkGlyph() }

    override val intrinsicSize = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        val side = size.minDimension
        if (tile) ground(side)
        when {
            side <= SMALL -> glyph(small, side / SMALL, Offset.Zero)
            tile && side <= MIDDLE -> glyph(middle, side / MIDDLE, Offset((MIDDLE - SMALL) / 2, (MIDDLE - SMALL) / 2))
            else -> {
                val scale = side * (if (tile) TILE_GLYPH else MARK_GLYPH) / INK_HEIGHT
                val middle = side / scale / 2
                glyph(full, scale, Offset(middle - INK_LEFT - INK_WIDTH / 2, middle - INK_TOP - INK_HEIGHT / 2))
            }
        }
    }

    private fun DrawScope.ground(side: Float) {
        val line = side * BORDER
        val corner = CornerRadius(side * CORNER)
        val inside = Size(side - line, side - line)
        drawRoundRect(GROUND, Offset(line / 2, line / 2), inside, corner)
        drawRoundRect(BORDER_COLOR, Offset(line / 2, line / 2), inside, corner, style = Stroke(line))
    }

    /** [glyph] moved by [by] in its own units, then scaled by [scale]. */
    private fun DrawScope.glyph(glyph: Glyph, scale: Float, by: Offset) = withTransform({
        scale(scale, scale, Offset.Zero)
        translate(by.x, by.y)
    }) {
        val gradient = Brush.linearGradient(*GRADIENT, start = glyph.from, end = glyph.to)
        for (part in glyph.parts) when (part.width) {
            null -> drawPath(part.path, gradient)
            else -> drawPath(part.path, gradient, style = Stroke(part.width, cap = part.cap, join = StrokeJoin.Round))
        }
    }

    companion object {
        /** With the background and border the ditto programs share: the window's, the taskbar's and the file's icon. */
        val Tile: Painter = ProgramIcon(tile = true)

        /** On no background: beside the program's name in its title bar and in its About. */
        val Mark: Painter = ProgramIcon(tile = false)
    }
}

/** A line of the glyph [width] wide, or a filled shape where null. */
private class Part(data: String, val width: Float? = null, val cap: StrokeCap = StrokeCap.Butt) {
    val path: Path = PathParser().parsePathString(data).toPath()
}

/** What the gradient is drawn in, and the corners of its box the gradient runs between, [from] the top right [to] the bottom left. */
private class Glyph(val from: Offset, val to: Offset, vararg val parts: Part)

/** cardSTUDIO's icon, in its own coordinates. */
private fun fullGlyph() = Glyph(
    Offset(INK_LEFT + INK_WIDTH, INK_TOP), Offset(INK_LEFT, INK_TOP + INK_HEIGHT),
    Part("M26.5 26.75H68.5a5 5 0 0 1 5 5V96.75a5 5 0 0 1 -5 5H26.5a5 5 0 0 1 -5 -5V31.75a5 5 0 0 1 5 -5Z", 7f),
    Part("M40.6 14.25H89.3a5.35 5.35 0 0 1 5.35 5.35V84.05a5.35 5.35 0 0 1 -5.35 5.35H82.4", 7f),
    Part("M47.4 50.25L64.95 59.3L47.4 68.35L29.9 59.3Z"),
    Part("M29.8 69.95L47.4 79L65 69.95M29.8 80.55L47.4 89.6L65 80.55", 5f, StrokeCap.Round),
)

/** The glyph in the tile at 16 px, its lines on whole pixels. */
private fun smallTileGlyph() = Glyph(
    Offset(13f, 2f), Offset(3f, 14f),
    Part("M4.5 4.5H9.5a1 1 0 0 1 1 1V12.5a1 1 0 0 1 -1 1H4.5a1 1 0 0 1 -1 -1V5.5a1 1 0 0 1 1 -1Z", 1f),
    Part("M6 2.5H11.5a1 1 0 0 1 1 1V11", 1f),
    Part("M5 6h4v1h-1v1h-2v-1h-1ZM5 8h1v1h2v-1h1v1h-1v1h-2v-1h-1ZM5 10h1v1h2v-1h1v1h-1v1h-2v-1h-1Z"),
)

/** The glyph alone at 16 px and in the tile at 20 px, its lines on whole pixels. */
private fun smallMarkGlyph() = Glyph(
    Offset(14f, 1f), Offset(2f, 15f),
    Part("M3.5 4.5H9.5a1 1 0 0 1 1 1V13.5a1 1 0 0 1 -1 1H3.5a1 1 0 0 1 -1 -1V5.5a1 1 0 0 1 1 -1Z", 1f),
    Part("M5 1.5H12.5a1 1 0 0 1 1 1V12", 1f),
    Part("M5 6h3v1h1v1h-1v1h-3v-1h-1v-1h1ZM4 9h1v1h3v-1h1v1h-1v1h-3v-1h-1ZM4 11h1v1h3v-1h1v1h-1v1h-3v-1h-1Z"),
)

// The sizes with drawings of their own.
private const val SMALL = 16f
private const val MIDDLE = 20f

// The box the full glyph's ink fills in its coordinates.
private const val INK_LEFT = 18f
private const val INK_TOP = 10.75f
private const val INK_WIDTH = 80.15f
private const val INK_HEIGHT = 94.5f

// How much of the square the glyph's height fills, as in the other ditto programs' icons.
private const val TILE_GLYPH = 0.717f
private const val MARK_GLYPH = 0.9375f

// The tile of the other ditto programs' icons, in parts of its side.
private const val BORDER = 0.032f
private const val CORNER = 0.22f
private val GROUND = Color(0xFF1D1C28)
private val BORDER_COLOR = Color(0xFF363545)

private val GRADIENT = arrayOf(0f to Color(0xFFE0D2FF), 0.25f to Color(0xFFC3ACFE), 0.55f to Color(0xFFA685FC), 1f to Color(0xFF855AF7))
