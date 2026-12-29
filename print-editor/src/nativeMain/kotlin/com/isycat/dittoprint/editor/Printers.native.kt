package com.isycat.dittoprint.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import toolkit.shell.ChildProcess

/** Runs [command], gives it [input] and waits: its exit code, what it wrote and its errors. Null where it did not start. */
private fun ran(command: List<String>, input: ByteArray? = null): Triple<Int, String, String>? {
    val process = ChildProcess.start(command) ?: return null
    if (input != null) process.write(input)
    process.closeInput()
    fun all(read: (ByteArray) -> Int): String {
        val buffer = ByteArray(4096)
        val text = StringBuilder()
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            text.append(buffer.decodeToString(0, count))
        }
        return text.toString()
    }
    val written = all(process::read)
    val errors = all(process::readErrors)
    val code = process.waitFor()
    process.close()
    return Triple(code, written, errors)
}

// CUPS lists the printers of Linux and macOS. Windows has no such command, so there the list is empty.
internal actual suspend fun systemPrinters(): List<String> = withContext(Dispatchers.Default) {
    val answer = runCatching { ran(listOf("lpstat", "-e")) }.getOrNull() ?: return@withContext emptyList()
    if (answer.first != 0) emptyList() else answer.second.lines().map { it.trim() }.filter { it.isNotEmpty() }
}

internal actual suspend fun sendToPrinter(printer: String, title: String, pdf: ByteArray, arguments: List<String>): String? = withContext(Dispatchers.Default) {
    // Without a file named, lp prints what it is given on its input.
    val answer = runCatching { ran(listOf("lp", "-d", printer, "-t", title) + arguments, pdf) }.getOrNull() ?: return@withContext "The print command could not be started"
    if (answer.first == 0) null else answer.third.trim().ifEmpty { "The print command ended with ${answer.first}" }
}
