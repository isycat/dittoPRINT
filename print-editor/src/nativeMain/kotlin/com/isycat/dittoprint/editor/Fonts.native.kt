package com.isycat.dittoprint.editor

import com.isycat.editormodule.host.systemHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import toolkit.files.FilePath
import toolkit.files.programDirectory
import toolkit.shell.Web

internal actual suspend fun bundledFont(file: String): ByteArray? {
    val beside = programDirectory() ?: return null
    return runCatching { systemHost.files.read(beside.resolve("print-fonts/$file")) }.getOrNull()
}

// The system's web client blocks, so it is called off the interface's thread.
internal actual suspend fun fetched(address: String): ByteArray? = withContext(Dispatchers.Default) { runCatching { Web.get(address) }.getOrNull() }

/** Where fetched fonts are kept: with the program, as what can be fetched again is. */
private fun kept(): FilePath? = programDirectory()?.resolve("cache/print-fonts")

internal actual suspend fun keptFont(name: String): ByteArray? {
    val directory = kept() ?: return null
    return runCatching { systemHost.files.read(directory.resolve(name)) }.getOrNull()
}

internal actual suspend fun keepFont(name: String, bytes: ByteArray) {
    val directory = kept() ?: return
    // Where the program's directory cannot be written, the font is fetched again next time.
    runCatching {
        systemHost.files.makeDirectories(directory)
        systemHost.files.write(directory.resolve(name), bytes)
    }
}
