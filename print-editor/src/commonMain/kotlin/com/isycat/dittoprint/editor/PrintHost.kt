package com.isycat.dittoprint.editor

import com.isycat.editormodule.host.EditorSession
import com.isycat.editormodule.host.HostDocuments
import toolkit.files.FilePath

/** The host's documents, which the program's file dialogs go through on every platform. */
object PrintHost {
    var documents: HostDocuments? = null
        private set

    /** The documents of [session], kept for the dialogs. Each platform's main hands this to the host as `makeDocuments`. */
    fun documents(session: EditorSession): HostDocuments = session.standardDocuments().also {
        documents = it
        this.session = session
        PrintPrefs.attach(session.home.preferences)
    }

    private var session: EditorSession? = null

    /** The system's clipboard, where the platform gives it at once. A desktop does; a page in a browser does not. */
    var clip: SystemClip? = null

    /** The objects copied from a page, and the text put on the system's clipboard for them. */
    var copied: List<com.isycat.dittoprint.model.Copied> = emptyList()
    var copiedAs: String? = null

    /** The file to save to, [suggested] at first; null where none was chosen. */
    suspend fun saveFile(title: String, suggested: FilePath, pattern: String, description: String): FilePath? =
        session?.dialogs?.saveFile(title, suggested, listOf(pattern), description)

    /** The directory to write into, starting in [from]; null where none was chosen. */
    suspend fun chooseDirectory(title: String, from: FilePath?): FilePath? = session?.dialogs?.chooseDirectory(title, from)

    /** Shows [file] in the system's file manager. */
    fun reveal(file: FilePath) {
        documents?.reveal(file)
    }

    val PICTURES = listOf("*.png", "*.jpg", "*.jpeg", "*.webp")

    /** Asks for a picture file under [title] and gives it to [then]. Nothing happens if none is chosen. */
    fun askPicture(title: String, then: (FilePath) -> Unit) {
        documents?.askOpen(title, PICTURES, "Pictures", then)
    }

    fun askSave(title: String, suggested: FilePath, pattern: String, description: String, then: (FilePath) -> Unit) {
        documents?.askSave(title, suggested, listOf(pattern), description, then)
    }
}

/** The system's clipboard as a desktop gives it. */
interface SystemClip {
    fun text(): String?
    fun files(): List<FilePath>
    fun put(text: String)
}
