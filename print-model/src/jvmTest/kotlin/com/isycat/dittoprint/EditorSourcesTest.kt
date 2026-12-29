package com.isycat.dittoprint

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the UX standard asks of the editor's sources, where a picture of one screen would not show it for the next. */
class EditorSourcesTest {
    private val sources = File("../print-editor/src/commonMain/kotlin").walk().filter { it.extension == "kt" }.toList()

    private fun uses(word: String, among: List<File> = sources) = among.filter { file -> file.readLines().any { word in it && !it.trimStart().startsWith("import") } }.map { it.name }

    @Test
    fun dialogsAreTheSharedDialogInsideTheWindow() {
        assertTrue(sources.size > 20, "the editor's sources are found")
        // A window of its own has square corners and no border.
        assertEquals(emptyList(), uses("LocalFrameWindows"))
        assertEquals(emptyList(), uses("DialogWindow("))
    }

    @Test
    fun choicesInDialogsAreButtonGroups() {
        val dialogs = sources.filter { file -> file.name in setOf("PrintSection.kt", "PluginExport.kt") || "DialogFrame(" in file.readText() }
        assertTrue(dialogs.size >= 4, dialogs.map { it.name }.toString())
        assertEquals(emptyList(), uses("SegmentedChoice(", dialogs))
    }
}
