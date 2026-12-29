package com.isycat.dittoprint.editor

import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.SystemPointerIcon
import kotlin.experimental.ExperimentalNativeApi

/** Compose on Windows gives an arrow for the names it does not map: these are the nearest it does. */
@OptIn(ExperimentalNativeApi::class)
private val few = Platform.osFamily == OsFamily.WINDOWS

internal actual fun pointerIcon(cursor: Cursor): PointerIcon = when (cursor) {
    Cursor.ARROW -> PointerIcon.Default
    Cursor.TEXT -> PointerIcon.Text
    Cursor.CROSS -> PointerIcon.Crosshair
    Cursor.ACROSS -> SystemPointerIcon("ew-resize")
    Cursor.DOWN -> SystemPointerIcon("ns-resize")
    Cursor.MOVE -> if (few) PointerIcon.Hand else SystemPointerIcon("move")
    Cursor.TURN -> if (few) PointerIcon.Hand else SystemPointerIcon("grab")
    Cursor.FALLING -> if (few) PointerIcon.Crosshair else SystemPointerIcon("nwse-resize")
    Cursor.RISING -> if (few) PointerIcon.Crosshair else SystemPointerIcon("nesw-resize")
}
