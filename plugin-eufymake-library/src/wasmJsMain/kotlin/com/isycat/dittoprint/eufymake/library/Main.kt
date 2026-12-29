package com.isycat.dittoprint.eufymake.library

import com.isycat.cardstudio.modules.entry.openModule

/** Starts the plugin in the page of the program that loads it. */
fun main() = openModule(::offerExport) { EufyMakeModule }
