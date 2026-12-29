package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.PICTURE_FILES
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
        startCarrying = startCarrying(it)
        this.session = session
        PrintPrefs.attach(session.home.preferences)
        val unloaded = plugins.installed.filter { plugin -> plugin.problem != null }
        if (unloaded.isNotEmpty()) {
            val names = unloaded.map { plugin -> plugin.name }.joinToString { "“$it”" }
            val message = if (unloaded.size == 1) "The plugin $names could not be loaded" else "These plugins could not be loaded: $names"
            it.log.warning(message, unloaded.joinToString("\n") { plugin -> "${plugin.name}: ${plugin.problem}" })
            it.warn(message)
        }
    }

    /** What other programs carry over the start page. */
    internal var startCarrying: Carrying? = null
        private set

    private var session: EditorSession? = null

    /** The program's plugins. The person is told of those that could not be loaded as the window opens. Set before the program starts. */
    var plugins: PluginList = PluginList()

    /** The system's clipboard, as the platform gives it. */
    var clip: SystemClip? = null

    /** Where a picture pasted into a document without a file is kept until the document is saved. */
    var pasted: FilePath? = null

    /** Reads what is at an address; null where that is not handed over. */
    internal var fetches: suspend (address: String) -> ByteArray? = ::fetched

    /** How exported files reach the person's computer; null where they are written to it as any file is. */
    var downloads: Downloads? = null

    /** The objects copied from a page, and the text put on the system's clipboard for them. */
    var copied: List<com.isycat.dittoprint.model.Copied> = emptyList()
    var copiedAs: String? = null

    /** The items copied from a sheet; empty where objects were copied last. */
    var copiedItems: List<CopiedItem> = emptyList()

    /** The file to save to, [suggested] at first; null where none was chosen. */
    suspend fun saveFile(title: String, suggested: FilePath, pattern: String, description: String): FilePath? =
        session?.dialogs?.saveFile(title, suggested, listOf(pattern), description)

    /** The file to open, one that [patterns] match; null where none was chosen. */
    suspend fun openFile(title: String, directory: FilePath?, patterns: List<String>, description: String): FilePath? =
        session?.dialogs?.openFile(title, directory, patterns, description)

    /** How many times a sheet has come to the front: what tells which one was looked at last. */
    var looks: Int = 0

    /** The directory to write into, starting in [from]; null where none was chosen. */
    suspend fun chooseDirectory(title: String, from: FilePath?): FilePath? = session?.dialogs?.chooseDirectory(title, from)

    /** Opens a file in the system's program for its kind, and tells where that fails; null where the platform cannot. */
    var opens: ((file: FilePath, failed: () -> Unit) -> Unit)? = null

    /** Shows [file] in the system's file manager. */
    fun reveal(file: FilePath) {
        documents?.reveal(file)
    }

    /** The picture files that can be read, by name. */
    val PICTURES = PICTURE_FILES.map { "*.$it" }

    /** Asks for a picture file under [title], or one of the kinds [also], and gives it to [then]. Nothing happens if none is chosen. */
    fun askPicture(title: String, also: List<String> = emptyList(), then: (FilePath) -> Unit) {
        documents?.askOpen(title, PICTURES + also, "Pictures", then)
    }

    fun askSave(title: String, suggested: FilePath, pattern: String, description: String, then: (FilePath) -> Unit) {
        documents?.askSave(title, suggested, listOf(pattern), description, then)
    }
}

/** The system's clipboard. */
interface SystemClip {
    suspend fun text(): String?
    suspend fun files(): List<FilePath>

    /** The picture on the clipboard as a PNG file, where it is no file; null where it holds none, or [files] has it. Asked only as the person pastes. */
    suspend fun picture(): ByteArray? = null
    fun put(text: String)

    /**
     * Told that Ctrl V was pressed, with what to do with what the clipboard holds. True where the system brings that by
     * itself, as a browser does after the key, so the key is to be left to it; false where the clipboard is to be read.
     */
    fun awaits(paste: (text: String?, files: List<FilePath>) -> Unit): Boolean = false
}
