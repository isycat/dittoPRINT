package com.isycat.dittoprint.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.dittoprint.export.PrintOptions
import com.isycat.dittoprint.export.Sides
import com.isycat.dittoprint.export.TurnOn
import com.isycat.dittoprint.model.Size

/** The names of the system's printers; none where the system has no list this program can read. */
internal expect suspend fun systemPrinters(): List<String>

/**
 * Sends the PDF [pdf] to [printer] under [title], with [arguments] for the system's print command. Null where it was
 * taken, else what the system said.
 */
internal expect suspend fun sendToPrinter(printer: String, title: String, pdf: ByteArray, arguments: List<String>): String?

/** A print under way at a printer that is given pictures of its sheets. What fails is thrown with what the system said. */
internal interface PictureJob {
    /** The dots per inch the sheets are to be drawn at. */
    val dpi: Double

    /** The next rows of a sheet. A sheet's bands come in order, and a sheet after the one before it. */
    fun band(band: SheetBand)

    /** Ends the print after its last band, which sets the printer going. */
    fun end()

    /** Gives the print up; nothing of it is printed. */
    fun abort()
}

/**
 * The names of the printers where the system's printers take pictures of the sheets and no PDF, as those of Windows do;
 * null where they take a PDF.
 */
internal expect fun picturePrinters(): List<String>?

/**
 * Starts a print called [title] at [printer] on paper of [sheet], lying as it is given, with [copies] of every sheet,
 * on one side or on both as [sides] and [turnOn] say. Only where [picturePrinters] is not null.
 */
internal expect fun startPictures(printer: String, title: String, sheet: Size, copies: Int, sides: Sides, turnOn: TurnOn): PictureJob

/** The system's printers, read once when the export dialog first shows them. */
object Printers {
    var names: List<String> by mutableStateOf(emptyList())
        private set
    private var read = false

    suspend fun load() {
        if (read) return
        read = true
        names = picturePrinters() ?: systemPrinters()
    }

    /** What the print command is told about a job on paper lying as [sheet]: its size, its sides and how many. */
    fun arguments(job: PrintOptions, sheet: Size, copies: Int): List<String> = buildList {
        add("-n")
        add(copies.coerceAtLeast(1).toString())
        add("-o")
        add("media=Custom.${number(minOf(sheet.width.mm, sheet.height.mm))}x${number(maxOf(sheet.width.mm, sheet.height.mm))}mm")
        add("-o")
        add("print-scaling=none")
        add("-o")
        add(
            when {
                job.sides == Sides.FRONT -> "sides=one-sided"
                job.turnOn == TurnOn.LONG_EDGE -> "sides=two-sided-long-edge"
                else -> "sides=two-sided-short-edge"
            },
        )
    }

    private fun number(value: Double): String = ((value * 100).toLong() / 100.0).toString().removeSuffix(".0")
}
