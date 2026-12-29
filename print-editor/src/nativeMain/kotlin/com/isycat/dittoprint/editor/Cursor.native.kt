package com.isycat.dittoprint.editor

import androidx.compose.ui.input.pointer.PointerIcon

internal actual fun pointerIcon(cursor: Cursor): PointerIcon = when (cursor) {
    Cursor.ARROW -> PointerIcon.Default
    Cursor.TEXT -> PointerIcon.Text
    Cursor.CROSS -> PointerIcon.Crosshair
    Cursor.ACROSS -> systemPointer("ew-resize", PointerIcon.Hand)
    Cursor.DOWN -> systemPointer("ns-resize", PointerIcon.Hand)
    Cursor.MOVE -> systemPointer("move", PointerIcon.Hand)
    Cursor.TURN -> systemPointer("grab", PointerIcon.Hand)
    Cursor.FALLING -> systemPointer("nwse-resize", PointerIcon.Crosshair)
    Cursor.RISING -> systemPointer("nesw-resize", PointerIcon.Crosshair)
}

/** The system's pointer called [name], or [nearest] where Compose has no such pointer on this system. */
internal expect fun systemPointer(name: String, nearest: PointerIcon): PointerIcon
