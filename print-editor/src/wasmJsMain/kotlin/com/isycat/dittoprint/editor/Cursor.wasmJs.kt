package com.isycat.dittoprint.editor

import androidx.compose.ui.input.pointer.PointerIcon

/** Compose in a browser has four shapes: these are the nearest of them. */
internal actual fun pointerIcon(cursor: Cursor): PointerIcon = when (cursor) {
    Cursor.ARROW -> PointerIcon.Default
    Cursor.TEXT -> PointerIcon.Text
    Cursor.MOVE, Cursor.TURN -> PointerIcon.Hand
    else -> PointerIcon.Crosshair
}
