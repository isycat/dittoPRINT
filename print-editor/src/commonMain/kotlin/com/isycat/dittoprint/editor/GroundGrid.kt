package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Vec3
import kotlin.math.abs
import kotlin.math.sqrt

/** One stretch of a line of the ground grid, with how strongly it shows, from 0 to 1. [axis] is 1 on the X axis line, 2 on the Z one, else 0. */
class GridPiece(val from: Vec3, val to: Vec3, val strength: Float, val axis: Int)

/**
 * The ground grid of the folded view. With the dynamic grid it shows round the object: its field reaches [FIELD] times
 * the object's radius, at full strength over the inner half and falling to nothing over the outer half. Without it,
 * the fallback grid's strength falls with the squared distance from the middle of the view.
 *
 * The pieces are worked out once for an object's place and size and kept: turning or zooming the view makes none.
 */
object GroundGrid {
    /** How far the field reaches, in radii of the object. */
    const val FIELD = 8.0

    /** How far the fallback grid reaches, in radii of the object. */
    const val FALLBACK = 4.0
    private const val FADE_PIECES = 6
    private const val FALLBACK_PIECES = 12

    /** How often the pieces were worked out: it stays as it is while only the view moves. */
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

    /** The distance between two lines for an object of [radius]: at most 12 lines to the radius. */
    fun step(radius: Double): Double = listOf(5.0, 10.0, 20.0, 50.0, 100.0).first { radius / it <= 12 || it == 100.0 }

    /** The grid on the ground at [under], for an object of [radius] over it. */
    fun pieces(under: Vec3, radius: Double, dynamic: Boolean): List<GridPiece> {
        val key = listOf(under.x, under.y, under.z, radius, if (dynamic) 1.0 else 0.0)
        if (key == madeFor) return made
        builds++
        val reach = radius * if (dynamic) FIELD else FALLBACK
        val step = step(radius)
        val count = (reach / step).toInt()
        val out = ArrayList<GridPiece>()
        // A line [off] from the middle, along X where [alongX], cut where its strength changes.
        fun line(off: Double, alongX: Boolean, axis: Int) {
            fun at(along: Double) = if (alongX) under + Vec3(along, 0.0, off) else under + Vec3(off, 0.0, along)
            fun piece(from: Double, to: Double) {
                val middle = (from + to) / 2
                val strength = strength(sqrt(middle * middle + off * off), reach, dynamic)
                if (strength > 0.01) out += GridPiece(at(from), at(to), strength.toFloat(), axis)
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
            line(index * step, alongX = false, axis = 0)
            line(index * step, alongX = true, axis = 0)
        }
        line(0.0, alongX = true, axis = 1)
        line(0.0, alongX = false, axis = 2)
        madeFor = key
        made = out
        return out
    }
}
