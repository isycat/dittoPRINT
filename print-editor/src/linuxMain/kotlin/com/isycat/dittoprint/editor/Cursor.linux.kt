package com.isycat.dittoprint.editor

import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.SystemPointerIcon

internal actual fun systemPointer(name: String, nearest: PointerIcon): PointerIcon = SystemPointerIcon(name)
