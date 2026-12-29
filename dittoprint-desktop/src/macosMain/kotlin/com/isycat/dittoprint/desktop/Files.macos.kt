package com.isycat.dittoprint.desktop

import toolkit.files.FilePath
import toolkit.files.programDirectory

/** They are beside the program. */
internal actual fun readyFiles(): FilePath? = programDirectory()
