package com.isycat.dittoprint.editor

/** The bytes of the file at [path] among those inside the program's own file; null where it carries none there. */
internal expect fun inProgram(path: String): ByteArray?
