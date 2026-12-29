package com.isycat.dittoprint.editor

import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.SystemPointerIcon

/** Compose on Windows gives an arrow for other names. */
private val known = setOf("ew-resize", "ns-resize")

internal actual fun systemPointer(name: String, nearest: PointerIcon): PointerIcon = if (name in known) SystemPointerIcon(name) else nearest
