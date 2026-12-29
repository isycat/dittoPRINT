package com.isycat.dittoprint.desktop

import com.isycat.dittoprint.editor.UnpackedProgram
import toolkit.files.FilePath

/** They are all inside the program's one file. */
internal actual fun readyFiles(): FilePath? = UnpackedProgram.load()
