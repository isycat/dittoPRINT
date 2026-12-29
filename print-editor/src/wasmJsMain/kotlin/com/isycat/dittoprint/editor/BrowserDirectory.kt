@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.compose.ditto.Disk
import com.isycat.compose.ditto.FileBrowser
import com.isycat.compose.ditto.FileEntry
import com.isycat.compose.ditto.FileKind
import com.isycat.compose.ditto.FilePicker
import com.isycat.compose.ditto.FilePlace
import com.isycat.compose.ditto.FileWork
import com.isycat.editormodule.host.HostDocuments
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.ui.Icons
import toolkit.ui.MenuItem
import toolkit.ui.OverWindow
import toolkit.files.FileKind as StoredKind

/**
 * Open a directory in a page: the browser lets the page use a directory of the computer, so a document in it finds its
 * pictures, and is saved there where the browser lets a page write. A desktop's own dialogs reach every directory.
 */
object BrowserDirectory {
    private class Asking(val directory: FilePath, val disk: Disk, val browser: FileBrowser, val open: (FilePath) -> Unit)

    private var asking by mutableStateOf<Asking?>(null)

    private val kinds = listOf(FileKind("Documents and drawings", (PrintType.extensions + PrintType.imports).map { ".$it" }))

    fun menu(documents: HostDocuments): List<MenuItem> = listOf(MenuItem("Open a directory…", icon = Icons.Directory) { open(documents) })

    /** Asks for the directory, then opens the one document in it, or asks which. */
    private fun open(documents: HostDocuments) {
        documents.documentContext.scope.launch {
            val directory = PrintHost.chooseDirectory("Open a directory", null) ?: return@launch
            val files = documents.platform.files
            val one = files.entries(directory).map { it.path }.singleOrNull { file -> kinds[0].endings.any { file.name.endsWith(it, ignoreCase = true) } }
            if (one != null) return@launch documents.open(one)
            val disk = StoreDisk(files)
            asking = Asking(directory, disk, FileBrowser(disk, directory.text, kinds, within = directory.text), documents::open)
        }
    }

    /** The dialog that asks which document of the directory to open, while it asks. */
    @Composable
    fun Shown() {
        val now = asking ?: return
        OverWindow {
            FilePicker(
                "Open from ${now.directory.name}", FileWork.Open, now.disk, now.browser,
                onPick = { picked ->
                    asking = null
                    now.open(FilePath.of(picked.first()))
                },
                onCancel = { asking = null },
            )
        }
    }
}

/** The page's files as the shared file dialog lists them. */
private class StoreDisk(private val files: FileStore) : Disk {
    override suspend fun list(directory: String?): List<FileEntry> = files.entries(FilePath.of(directory ?: "/")).map { entry ->
        val folder = entry.kind == StoredKind.DIRECTORY
        FileEntry(
            entry.path.text, entry.path.name, folder, entry.size.takeIf { !folder }, entry.modified.takeIf { !folder },
            hidden = entry.path.name.startsWith('.'),
        )
    }

    override suspend fun entry(path: String): FileEntry? {
        val at = FilePath.of(path)
        return files.kind(at)?.let { FileEntry(path, at.name, it == StoredKind.DIRECTORY) }
    }

    override suspend fun places(): List<FilePlace> = emptyList()

    override suspend fun make(directory: String, name: String): String =
        FilePath.of(directory).resolve(name).also { files.makeDirectories(it) }.text

    override suspend fun rename(path: String, name: String): String {
        val from = FilePath.of(path)
        return from.sibling(name).also { files.move(from, it) }.text
    }

    override fun parent(path: String): String? = FilePath.of(path).parent?.text
    override fun name(path: String): String = FilePath.of(path).name

    override fun resolve(directory: String?, typed: String): String? =
        typed.trim().takeIf { it.isNotEmpty() }?.let { FilePath.of(directory ?: "/").resolve(it).text }

    override fun refuses(name: String): String? = if ('/' in name) "A name cannot have a slash in it" else null
    override fun written(modified: Long): String = written(modified.toDouble())
}

private fun written(modified: Double): String = js("new Date(modified).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' })")
