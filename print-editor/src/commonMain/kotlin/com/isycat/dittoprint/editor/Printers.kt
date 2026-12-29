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

/** The system's printers, read once when the export dialog first shows them. */
object Printers {
    var names: List<String> by mutableStateOf(emptyList())
        private set
    private var read = false

    suspend fun load() {
        if (read) return
        read = true
        names = systemPrinters()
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
