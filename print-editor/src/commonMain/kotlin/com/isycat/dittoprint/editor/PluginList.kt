package com.isycat.dittoprint.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.dittoprint.plugin.InstalledPlugin
import com.isycat.dittoprint.plugin.PluginArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.files.Preferences
import toolkit.files.walk

/** Which plugins the person turned off or removed, kept in [store]. Read as the program starts, before it loads any. */
class PluginChoices(private val store: Preferences?) {
    /** Those turned off, by directory, with the name each last had. */
    var off: Map<String, String> by mutableStateOf(store?.read(OFF_KEY).pairs())
        private set

    /** The directories of those to delete as the program next starts: a plugin's files are in use while it is loaded. */
    var removed: Set<String> by mutableStateOf(store?.read(REMOVED_KEY).orEmpty().lines().filter { it.isNotBlank() }.toSet())
        private set

    fun turn(directory: String, name: String, on: Boolean) {
        off = if (on) off - directory else off + (directory to name)
        store?.write(OFF_KEY, off.text())
    }

    fun remove(directory: String, removed: Boolean) {
        this.removed = if (removed) this.removed + directory else this.removed - directory
        store?.write(REMOVED_KEY, this.removed.joinToString("\n"))
    }

    private companion object {
        const val OFF_KEY = "dittoprint.pluginsOff"
        const val REMOVED_KEY = "dittoprint.pluginsRemoved"
    }
}

/** The directory [place], which holds a directory for each plugin with its library, named [library], in it. */
class PluginDirectory(val place: FilePath, private val library: String, private val files: FileStore) {
    fun libraryOf(directory: String): FilePath = place.resolve(directory).resolve(library)

    /** The names of the plugins' directories. */
    suspend fun names(): List<String> = if (files.kind(place) != FileKind.DIRECTORY) emptyList() else
        files.entries(place).filter { it.kind == FileKind.DIRECTORY }.map { it.path.name }.filter { files.kind(libraryOf(it)) == FileKind.FILE }.sorted()

    /** Deletes the plugins that [choices] says are removed. One that cannot be deleted stays removed, for the next start. */
    suspend fun deleteRemoved(choices: PluginChoices) {
        val there = names()
        for (directory in choices.removed) {
            val gone = directory !in there || runCatching { delete(directory) }.isSuccess
            if (!gone) continue
            choices.remove(directory, false)
            if (directory in choices.off) choices.turn(directory, directory, on = true)
        }
    }

    private suspend fun delete(directory: String) {
        val path = place.resolve(directory)
        // A link's files belong to the directory it leads to.
        check(files.realPath(path) == files.realPath(place).resolve(directory)) { "$path is a link" }
        // The library goes last: until then it is still a plugin to delete.
        val inside = files.walk(path).asReversed().map { it.path }
        for (file in inside.filter { it != libraryOf(directory) } + libraryOf(directory) + path) files.delete(file)
    }

    /** Copies the plugin in the zip file [archive] here, to be loaded as the program next starts. */
    suspend fun add(archive: FilePath): InstalledPlugin {
        // Off the window's thread: a plugin unpacks to about 50 MB.
        val plugin = withContext(Dispatchers.Default) { PluginArchive.read(files.read(archive), library) }
        val directory = place.resolve(plugin.directory)
        check(files.kind(directory) == null) { "“${plugin.directory}” is installed already. Remove it and restart dittoPRINT first" }
        try {
            // The library goes last: without it the directory is no plugin.
            for ((name, bytes) in plugin.files.entries.sortedBy { it.key == library }) files.write(directory.resolve(name), bytes)
        } catch (failure: Exception) {
            runCatching {
                for (entry in files.walk(directory).asReversed()) files.delete(entry.path)
                files.delete(directory)
            }
            throw failure
        }
        return InstalledPlugin(plugin.directory, plugin.directory, loaded = false)
    }
}

/** The program's plugins, as its Preferences show them. */
class PluginList(
    installed: List<InstalledPlugin> = emptyList(),
    val choices: PluginChoices = PluginChoices(null),
    /** Where they are; null in a page, whose site holds them. */
    val directory: PluginDirectory? = null,
) {
    var installed: List<InstalledPlugin> by mutableStateOf(installed)
        private set

    /** The plugin in the zip file [archive], added to those installed. */
    suspend fun add(archive: FilePath) {
        val added = checkNotNull(directory).add(archive)
        choices.turn(added.directory, added.name, on = true)
        installed = (installed + added).sortedBy { it.directory }
    }

    /** Why [plugin] is not as the person set it, or what it does, in a few words. */
    internal fun about(plugin: InstalledPlugin): String {
        val on = plugin.directory !in choices.off
        val later = if (directory == null) "when the page is reloaded" else "when dittoPRINT restarts"
        val state = when {
            plugin.directory in choices.removed -> "removed $later"
            plugin.loaded && !on -> "turns off $later"
            plugin.loaded -> plugin.adds.joinToString().ifEmpty { null }?.let { "adds $it" }
            !on -> "off"
            plugin.problem != null -> "could not be loaded: ${plugin.problem}"
            else -> "loads $later"
        }
        return listOfNotNull(plugin.directory, state).joinToString(" · ")
    }

    internal fun failed(plugin: InstalledPlugin) = plugin.problem != null && plugin.directory !in choices.off && plugin.directory !in choices.removed
}

/** A map kept as text: a line each, a tab between the key and the value. */
internal fun Map<String, String>.text(): String = entries.joinToString("\n") { "${it.key}\t${it.value}" }

internal fun String?.pairs(): Map<String, String> = orEmpty().lines().filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t').trim() }
