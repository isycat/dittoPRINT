package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.StoredZip
import toolkit.files.FilePath

/** Hands a file to the person's computer, where the program cannot write to it itself: a page in a browser. */
fun interface Downloads {
    suspend fun give(name: String, bytes: ByteArray)
}

/**
 * The file an export is written to: [typed] beside the document, or the one that is chosen where the document has no
 * directory yet; null where none was chosen. A download needs only a name.
 */
internal suspend fun PrintDoc.exportTarget(typed: String, title: String, extension: String, about: String): FilePath? =
    if (PrintHost.downloads != null) FilePath.of("/" + FilePath.of(typed).name)
    else resolved(typed) ?: PrintHost.saveFile(title, FilePath.of(typed), "*.$extension", about)

/** The files one export of this document makes. They are written as they are made, or handed over together by [end] where they are downloaded. */
internal class ExportFiles(private val doc: PrintDoc) {
    private val downloads = PrintHost.downloads
    private val made = ArrayList<Pair<String, ByteArray>>()

    suspend fun write(file: FilePath, bytes: ByteArray) {
        if (downloads != null) {
            made += file.name to bytes
            return
        }
        file.parent?.let { doc.context.files.makeDirectories(it) }
        doc.context.files.write(file, bytes)
    }

    /**
     * Downloads what was made: a file by itself, several in one zip under the document's name, as a browser asks before
     * each file of many. What a message adds about it: " in deck.zip", or nothing.
     */
    suspend fun end(): String {
        if (downloads == null || made.isEmpty()) return ""
        if (made.size == 1) {
            downloads.give(made[0].first, made[0].second)
            return ""
        }
        val zip = StoredZip(kotlin.time.Clock.System.now().toEpochMilliseconds())
        for ((file, bytes) in made) zip.add(file, bytes)
        val name = "${doc.exportName}.zip"
        downloads.give(name, zip.end())
        return " in $name"
    }

    /** [file] where the person can be shown it: not one that was downloaded. */
    fun shown(file: FilePath): FilePath? = file.takeIf { downloads == null }
}
