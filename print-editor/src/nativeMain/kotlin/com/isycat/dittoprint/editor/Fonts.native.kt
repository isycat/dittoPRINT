package com.isycat.dittoprint.editor

import com.isycat.editormodule.host.systemHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import toolkit.files.FilePath
import toolkit.files.Product
import toolkit.files.programDirectory
import toolkit.shell.Web

internal actual suspend fun beside(path: String): ByteArray? {
    inProgram(path)?.let { return it }
    val program = programDirectory() ?: return null
    return runCatching { systemHost.files.read(program.resolve(path)) }.getOrNull()
}

// The system's web client blocks, so it is called off the interface's thread.
internal actual suspend fun fetched(address: String): ByteArray? = withContext(Dispatchers.Default) { runCatching { Web.get(address) }.getOrNull() }

/** Where fetched fonts are kept: in the product's directory, so that nothing appears beside the program. None where no product is named, as in a test. */
private fun kept(): FilePath? = runCatching { Product.home().resolve("cache/print-fonts") }.getOrNull()

internal actual suspend fun keptFont(name: String): ByteArray? {
    val directory = kept() ?: return null
    return runCatching { systemHost.files.read(directory.resolve(name)) }.getOrNull()
}

internal actual suspend fun keepFont(name: String, bytes: ByteArray) {
    val directory = kept() ?: return
    // Where the directory cannot be written, the font is fetched again next time.
    runCatching {
        systemHost.files.makeDirectories(directory)
        systemHost.files.write(directory.resolve(name), bytes)
    }
}

internal actual suspend fun keptFonts(): List<String> {
    val directory = kept() ?: return emptyList()
    return runCatching { systemHost.files.entries(directory).map { it.path.name } }.getOrDefault(emptyList())
}
