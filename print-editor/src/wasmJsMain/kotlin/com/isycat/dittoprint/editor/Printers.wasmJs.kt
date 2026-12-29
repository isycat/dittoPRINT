package com.isycat.dittoprint.editor

// A page cannot list printers or print without the browser's own dialog, so its print is a PDF file.
internal actual suspend fun systemPrinters(): List<String> = emptyList()

internal actual suspend fun sendToPrinter(printer: String, title: String, pdf: ByteArray, arguments: List<String>): String? = "This page cannot reach a printer"
