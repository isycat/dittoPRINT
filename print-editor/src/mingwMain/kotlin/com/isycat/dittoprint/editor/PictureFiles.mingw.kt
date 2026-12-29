package com.isycat.dittoprint.editor

import com.isycat.dittoprint.avif.readAvif
import com.isycat.dittoprint.export.Pixels

internal actual suspend fun avifPixels(bytes: ByteArray): Pixels = readAvif(bytes).let { Pixels(it.width, it.height, it.rgba) }
