package com.isycat.dittoprint.editor

import androidx.compose.ui.input.pointer.PointerIcon

/** Compose on macOS has only the four pointers of [PointerIcon]. */
internal actual fun systemPointer(name: String, nearest: PointerIcon): PointerIcon = nearest
