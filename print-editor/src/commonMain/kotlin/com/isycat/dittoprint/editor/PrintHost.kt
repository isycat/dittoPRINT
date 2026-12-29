package com.isycat.dittoprint.editor

import com.isycat.editormodule.host.EditorSession
import com.isycat.editormodule.host.HostDocuments
import toolkit.files.FilePath

/** The host's documents, which the program's file dialogs go through on every platform. */
object PrintHost {
    var documents: HostDocuments? = null
        private set

    /** The documents of [session], kept for the dialogs. Each platform's main hands this to the host as `makeDocuments`. */
    fun documents(session: EditorSession): HostDocuments = session.standardDocuments().also { documents = it }

    val PICTURES = listOf("*.png", "*.jpg", "*.jpeg", "*.webp")

    /** Asks for a picture file under [title] and gives it to [then]. Nothing happens if none is chosen. */
    fun askPicture(title: String, then: (FilePath) -> Unit) {
        documents?.askOpen(title, PICTURES, "Pictures", then)
    }

    fun askSave(title: String, suggested: FilePath, pattern: String, description: String, then: (FilePath) -> Unit) {
        documents?.askSave(title, suggested, listOf(pattern), description, then)
    }
}
