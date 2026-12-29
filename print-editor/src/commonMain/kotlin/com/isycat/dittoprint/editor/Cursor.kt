package com.isycat.dittoprint.editor

import androidx.compose.ui.input.pointer.PointerIcon
import com.isycat.dittoprint.model.Grip
import kotlin.math.atan2
import kotlin.math.roundToInt

/** What the pointer's shape says a press would do. [handle] is whether it is on a handle. */
enum class Cursor(val handle: Boolean = false) {
    ARROW, MOVE, CROSS, TEXT, TURN(true),

    /** Sizing across, down, and along the two diagonals: from the top left to the bottom right, and from the top right to the bottom left. */
    ACROSS(true), DOWN(true), FALLING(true), RISING(true),
}

/** The shape for sizing by [grip] a thing that is turned by [rotation]. */
internal fun sizing(grip: Grip, rotation: Double): Cursor {
    val angle = atan2(grip.y.toDouble(), grip.x.toDouble()) * 180 / kotlin.math.PI + rotation
    return listOf(Cursor.ACROSS, Cursor.FALLING, Cursor.DOWN, Cursor.RISING)[((angle / 45).roundToInt() % 4 + 4) % 4]
}

/** The system's pointer for [cursor], or the nearest it has. */
internal expect fun pointerIcon(cursor: Cursor): PointerIcon
