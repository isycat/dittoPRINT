package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable

/** A place on a page, from its top left corner. */
@Serializable
data class Point(val x: Length, val y: Length) {
    operator fun plus(other: Point) = Point(x + other.x, y + other.y)
    operator fun minus(other: Point) = Point(x - other.x, y - other.y)

    companion object {
        val ORIGIN = Point(Length.ZERO, Length.ZERO)
    }
}

@Serializable
data class Size(val width: Length, val height: Length) {
    val landscape: Boolean get() = width > height
    fun turned() = Size(height, width)
}

/** A box on a page, by its top left corner and its size. */
@Serializable
data class Rect(val x: Length, val y: Length, val width: Length, val height: Length) {
    val right: Length get() = x + width
    val bottom: Length get() = y + height
    val origin: Point get() = Point(x, y)
    val size: Size get() = Size(width, height)
    val centre: Point get() = Point(x + width / 2.0, y + height / 2.0)

    fun contains(point: Point) = point.x >= x && point.x <= right && point.y >= y && point.y <= bottom
    fun intersects(other: Rect) = x < other.right && other.x < right && y < other.bottom && other.y < bottom
    fun movedBy(dx: Length, dy: Length) = copy(x = x + dx, y = y + dy)

    /** A box of [size] in the middle of this one; this one where there is no size. */
    fun around(size: Size?) = if (size == null) this else Rect(x + (width - size.width) / 2.0, y + (height - size.height) / 2.0, size.width, size.height)

    /** The box grown by [by] on every side; shrunk where it is negative. */
    fun grown(by: Length) = Rect(x - by, y - by, width + by * 2.0, height + by * 2.0)

    companion object {
        fun of(origin: Point, size: Size) = Rect(origin.x, origin.y, size.width, size.height)

        /** The smallest box round all of [rects], or null for none. */
        fun around(rects: List<Rect>): Rect? {
            if (rects.isEmpty()) return null
            val left = rects.minOf { it.x }
            val top = rects.minOf { it.y }
            return Rect(left, top, rects.maxOf { it.right } - left, rects.maxOf { it.bottom } - top)
        }
    }
}

/** Distances in from the four edges of a page or frame. */
@Serializable
data class Insets(val top: Length, val bottom: Length, val left: Length, val right: Length) {
    /** The insets as they lie after a half turn. */
    fun turned() = Insets(bottom, top, right, left)

    companion object {
        fun all(value: Length) = Insets(value, value, value, value)
        val NONE = all(Length.ZERO)
    }
}

/** One of nine places to hold something by. */
@Serializable
enum class Anchor(val column: Int, val row: Int, val label: String) {
    TOP_LEFT(0, 0, "Top left"), TOP(1, 0, "Top"), TOP_RIGHT(2, 0, "Top right"),
    LEFT(0, 1, "Left"), CENTRE(1, 1, "Centred"), RIGHT(2, 1, "Right"),
    BOTTOM_LEFT(0, 2, "Bottom left"), BOTTOM(1, 2, "Bottom"), BOTTOM_RIGHT(2, 2, "Bottom right"),
}
