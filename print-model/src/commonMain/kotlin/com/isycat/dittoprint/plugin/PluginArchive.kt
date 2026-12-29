package com.isycat.dittoprint.plugin

import com.isycat.dittoprint.read.ZipFile

/** A plugin as it is passed on: a zip file of one directory, which holds the plugin's library and what goes with it. */
class PluginArchive private constructor(
    /** The name of its directory. */
    val directory: String,
    /** Its files, by their path in the directory. */
    val files: Map<String, ByteArray>,
) {
    companion object {
        /** Reads [zip]. [library] is the file name a plugin's library has on this system. Throws where it is no plugin for it. */
        fun read(zip: ByteArray, library: String): PluginArchive {
            val archive = ZipFile(zip)
            val names = archive.names.filter { !it.endsWith("/") }
            val directory = names.firstOrNull { it.substringAfter('/', "") == library }?.substringBefore('/')
            requireNotNull(directory) { "it holds no plugin for this system: there is no $library in it" }
            require(names.all { name -> name.startsWith("$directory/") && name.split('/').all(::plain) }) { "it holds files outside its directory" }
            return PluginArchive(directory, names.associate { it.removePrefix("$directory/") to checkNotNull(archive.read(it)) })
        }

        /** Whether [part] of a path names a file or directory of that name, on every system. */
        private fun plain(part: String) = part.isNotBlank() && part != "." && part != ".." && part.none { it in "\\:*?\"<>|" || it < ' ' }
    }
}
