package com.isycat.dittoprint.editor

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.wcstr
import kotlinx.coroutines.runBlocking
import platform.windows.FindResourceW
import platform.windows.GetLastError
import platform.windows.LoadLibraryW
import platform.windows.LoadResource
import platform.windows.LockResource
import platform.windows.SizeofResource
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.Product
import toolkit.files.systemFiles
import toolkit.ui.useDittoFonts
import toolkit.ui.useSymbolFont

@OptIn(ExperimentalForeignApi::class)
internal actual fun inProgram(path: String): ByteArray? = memScoped {
    val found = FindResourceW(null, path.uppercase().wcstr.ptr.reinterpret(), RT_RCDATA.toCPointer()) ?: return null
    val data: CPointer<ByteVar> = LockResource(LoadResource(null, found))?.reinterpret() ?: return null
    data.readBytes(SizeofResource(null, found).toInt())
}

private const val RT_RCDATA = 10L

/** What the program carries inside its file but has to be on disk as it runs: Skia's library, and the fonts plugins read. */
object UnpackedProgram {
    private const val SKIA = "skiko-windows-x64.dll"
    private const val SYMBOLS = "fonts/toolkit-symbols.ttf"

    /**
     * Unpacks the files into a directory of this build's own in the product's directory, unless an earlier run did,
     * and loads Skia's library from there. Call it before anything is drawn. The directories of other builds are
     * removed, but for one that is still running, whose files Windows holds.
     */
    @OptIn(ExperimentalForeignApi::class)
    fun load(): FilePath = runBlocking {
        val list = checkNotNull(inProgram("RUNTIME")) { "The program was built without its files" }.decodeToString().lines()
        val all = Product.home().resolve("runtime")
        val directory = all.resolve(list.first())
        for (path in list.drop(1)) {
            val file = directory.resolve(path)
            if (systemFiles.kind(file) == FileKind.FILE) continue
            // Written whole or not at all, so a file that is there is complete.
            systemFiles.write(file, checkNotNull(inProgram(path)) { "The program carries no $path" })
        }
        checkNotNull(LoadLibraryW(directory.resolve(SKIA).text)) { "Windows did not load $SKIA: error ${GetLastError()}" }
        for (other in systemFiles.entries(all)) if (other.path.name != directory.name) runCatching { remove(other.path) }
        // The interface takes its fonts from the program, as it finds none beside it.
        useSymbolFont(checkNotNull(inProgram(SYMBOLS)) { "The program carries no $SYMBOLS" })
        useDittoFonts { checkNotNull(inProgram("ditto-fonts/$it")) { "The program carries no $it" } }
        directory
    }

    /** Removes another build's [directory], Skia's library first: where that is in use, the rest stays too. */
    private suspend fun remove(directory: FilePath) {
        systemFiles.delete(directory.resolve(SKIA))
        removeAll(directory)
    }

    private suspend fun removeAll(directory: FilePath) {
        for (entry in systemFiles.entries(directory)) if (entry.kind == FileKind.DIRECTORY) removeAll(entry.path) else systemFiles.delete(entry.path)
        systemFiles.delete(directory)
    }
}
