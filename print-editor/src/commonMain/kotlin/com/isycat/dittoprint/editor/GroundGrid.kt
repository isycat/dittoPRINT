package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Vec3
import kotlin.math.abs
import kotlin.math.sqrt

/** Which line of the ground grid a piece belongs to: a thin or a strong one, the axis line across, or the one towards the eye. */
enum class GridLine { THIN, STRONG, ACROSS, TOWARDS }

/** One stretch of a [line] of the ground grid, with how much of the line's own strength it shows, from 0 to 1. */
class GridPiece(val from: Vec3, val to: Vec3, val strength: Float, val line: GridLine)

/**
 * The ground grid of the folded view. With the dynamic grid it shows round the object: its field reaches [FIELD] times
 * the object's radius, at full strength over the inner half and falling to nothing over the outer half. Without it,
 * the fallback grid's strength falls with the squared distance from the middle of the view.
 *
 * The spacing of the lines goes by the zoom alone. The pieces are worked out once for an object's place and size and
 * the spacing, and kept: turning the view makes none.
 */
object GroundGrid {
    /** How far the field reaches, in radii of the object. The same number in every ditto program. */
    const val FIELD = 4.0

    /** How far the fallback grid reaches at 100%, in radii of the object. Zooming keeps its size on the screen. */
    const val FALLBACK = 4.0

    /** Every how many lines one is strong. */
    private const val STRONG_EVERY = 5
    private const val FADE_PIECES = 6
    private const val FALLBACK_PIECES = 12

    /** How often the pieces were worked out: it stays as it is while the view turns. */
    var builds = 0
        private set

    private var madeFor: List<Double>? = null
    private var made: List<GridPiece> = emptyList()

    /** How strongly the grid shows [distance] from the middle of a field or fallback grid that reaches [reach]. */
    fun strength(distance: Double, reach: Double, dynamic: Boolean): Double {
        val far = distance / reach
        if (far >= 1) return 0.0
        if (!dynamic) return 1 - far * far
        if (far <= 0.5) return 1.0
        val t = (far - 0.5) / 0.5
        return 1 - t * t * (3 - 2 * t)
    }

    /** How far the grid reaches from the middle, for an object of [radius] in a view at [zoom]. */
    fun reach(radius: Double, zoom: Double, dynamic: Boolean): Double = if (dynamic) radius * FIELD else radius * FALLBACK / zoom

    /** The distances there can be between two lines, in millimetres. compose-lib's rulers use the same steps, in a function other programs cannot call yet. */
    private val STEPS = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0)

    /**
     * The distance between two lines, in millimetres, in a view that draws a millimetre [scale] pixels large: the
     * smallest step whose lines are at least [apart] pixels from each other seen from above.
     */
    fun step(scale: Double, apart: Float): Double = STEPS.firstOrNull { it * scale >= apart } ?: STEPS.last()

    /** The grid on the ground at [under], out to [reach], with a line every [step]. */
    fun pieces(under: Vec3, reach: Double, step: Double, dynamic: Boolean): List<GridPiece> {
        val key = listOf(under.x, under.y, under.z, reach, step, if (dynamic) 1.0 else 0.0)
        if (key == madeFor) return made
        builds++
        val count = (reach / step).toInt()
        val out = ArrayList<GridPiece>()
        // A line [off] from the middle, along X where [alongX], cut where its strength changes.
        fun line(off: Double, alongX: Boolean, line: GridLine) {
            fun at(along: Double) = if (alongX) under + Vec3(along, 0.0, off) else under + Vec3(off, 0.0, along)
            fun piece(from: Double, to: Double) {
                val middle = (from + to) / 2
                val strength = strength(sqrt(middle * middle + off * off), reach, dynamic)
                if (strength > 0.01) out += GridPiece(at(from), at(to), strength.toFloat(), line)
            }
            if (!dynamic) {
                for (index in 0 until FALLBACK_PIECES) piece(-reach + 2 * reach * index / FALLBACK_PIECES, -reach + 2 * reach * (index + 1) / FALLBACK_PIECES)
                return
            }
            if (abs(off) >= reach) return
            val half = sqrt(reach * reach - off * off)
            val inner = if (abs(off) < reach / 2) sqrt(reach * reach / 4 - off * off) else 0.0
            // The inner half of the field is one piece at full strength; the fade is cut finer.
            if (inner > 0) piece(-inner, inner)
            for (index in 0 until FADE_PIECES) {
                val from = inner + (half - inner) * index / FADE_PIECES
                val to = inner + (half - inner) * (index + 1) / FADE_PIECES
                piece(from, to)
                piece(-to, -from)
            }
        }
        for (index in -count..count) {
            if (index == 0) continue
            val line = if (index % STRONG_EVERY == 0) GridLine.STRONG else GridLine.THIN
            line(index * step, alongX = false, line)
            line(index * step, alongX = true, line)
        }
        line(0.0, alongX = true, GridLine.ACROSS)
        line(0.0, alongX = false, GridLine.TOWARDS)
        madeFor = key
        made = out
        return out
    }
}
