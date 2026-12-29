package com.isycat.dittoprint.model

import kotlin.math.abs

/**
 * A part of a [face] to paint. [corners] go round it. [cut] says for each corner whether the edge that starts there was
 * made by cutting the face in parts, and so is no edge of the face.
 */
class FacePart(val face: Face, val corners: List<Xyz>, val cut: List<Boolean>)

/**
 * Puts the faces of a folded pattern in the order they are painted in, the furthest first, so that what is painted
 * last at a point is what the eye sees there. Faces that pass through each other are cut where they meet. Faces in one
 * plane lie on each other as [Face.layer] says.
 */
object FoldPaint {
    /** Faces nearer to one plane than this, in millimetres, lie in it. */
    const val FLAT = 0.01

    /** What is seen more edge on than this shows no area. */
    private const val EDGE_ON = 1e-4

    /** [exact] is the part itself; [painted] also reaches under the part in front of it. */
    private class Piece(val face: Face, val exact: FacePart, val painted: FacePart)

    /**
     * The parts of [faces] in painting order, for parallel sight with [eye] the unit vector towards the eye. Where a face
     * is cut, its further part reaches [overlap] millimetres of the view under the nearer one, so no gap shows between them.
     */
    fun ordered(faces: List<Face>, eye: Xyz, overlap: Double = 0.0): List<FacePart> {
        val seen = faces.filter { abs(it.normal dot eye) > EDGE_ON }.map { face ->
            FacePart(face, face.corners, face.corners.map { false }).let { Piece(face, it, it) }
        }
        return buildList { paint(seen, eye, overlap, this) }
    }

    private fun paint(pieces: List<Piece>, eye: Xyz, overlap: Double, out: MutableList<FacePart>) {
        if (pieces.size < 2) {
            pieces.mapTo(out) { it.painted }
            return
        }
        // The plane that cuts the fewest of the others.
        val by = pieces.minBy { plane -> pieces.count { crosses(it, plane.face) } }.face
        val normal = if (by.normal dot eye > 0) by.normal else by.normal * -1.0
        val from = by.corners[0]
        val near = mutableListOf<Piece>()
        val far = mutableListOf<Piece>()
        val level = mutableListOf<Piece>()
        for (piece in pieces) {
            fun off(corner: Xyz) = (corner - from) dot normal
            val low = piece.exact.corners.minOf(::off)
            val high = piece.exact.corners.maxOf(::off)
            when {
                piece.face === by || (low >= -FLAT && high <= FLAT) -> level += piece
                low >= -FLAT -> near += piece
                high <= FLAT -> far += piece
                else -> {
                    val facing = piece.face.normal
                    // How far from the plane the face gets for each millimetre of the view.
                    val steep = (normal - facing * ((normal dot eye) / (facing dot eye))).length
                    near += Piece(piece.face, clipped(piece.exact) { -off(it) }, clipped(piece.painted) { -off(it) })
                    far += Piece(piece.face, clipped(piece.exact, ::off), clipped(piece.painted) { off(it) - overlap * steep })
                }
            }
        }
        paint(far, eye, overlap, out)
        level.sortedBy { if (it.face.normal dot normal > 0) it.face.layer else -it.face.layer }.mapTo(out) { it.painted }
        paint(near, eye, overlap, out)
    }

    private fun crosses(piece: Piece, plane: Face): Boolean {
        var under = false
        var over = false
        for (corner in piece.exact.corners) {
            val off = (corner - plane.corners[0]) dot plane.normal
            if (off < -FLAT) under = true
            if (off > FLAT) over = true
        }
        return under && over
    }

    /** The part of [part] where [off] is not above 0. */
    private fun clipped(part: FacePart, off: (Xyz) -> Double): FacePart {
        val offs = part.corners.map { corner -> off(corner).let { if (abs(it) < 1e-9) 0.0 else it } }
        val corners = mutableListOf<Xyz>()
        val cut = mutableListOf<Boolean>()
        for (index in part.corners.indices) {
            val next = (index + 1) % part.corners.size
            val a = offs[index]
            val b = offs[next]
            if (a <= 0) {
                corners += part.corners[index]
                cut += part.cut[index] || (a == 0.0 && b > 0)
            }
            if ((a < 0 && b > 0) || (a > 0 && b < 0)) {
                corners += part.corners[index] + (part.corners[next] - part.corners[index]) * (a / (a - b))
                cut += part.cut[index] || b > 0
            }
        }
        return FacePart(part.face, corners, cut)
    }
}
