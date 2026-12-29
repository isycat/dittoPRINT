package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.Sides
import com.isycat.dittoprint.export.TurnOn
import com.isycat.dittoprint.model.Size

// The browser's print dialog takes the PDF.
internal actual fun picturePrinters(): List<String>? = null

internal actual fun startPictures(printer: String, title: String, sheet: Size, copies: Int, sides: Sides, turnOn: TurnOn): PictureJob =
    throw UnsupportedOperationException("This system's printers take a PDF")
