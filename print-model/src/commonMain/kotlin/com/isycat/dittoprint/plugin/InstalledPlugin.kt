package com.isycat.dittoprint.plugin

/** A plugin in the program's `plugins` directory, as it was when the program started. */
class InstalledPlugin(
    /** The name of its directory. */
    val directory: String,
    val name: String,
    /** What it adds to the program, such as a type of file. */
    val adds: List<String> = emptyList(),
    val loaded: Boolean = true,
    /** Why it could not be loaded; null where it was, or where it is off. */
    val problem: String? = null,
)
