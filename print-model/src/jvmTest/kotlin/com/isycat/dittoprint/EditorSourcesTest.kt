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

    @Test
    fun whatScrollsSaysThatThereIsMore() {
        // Only the shared ScrollColumn has the fade, the arrow and the bar; a list of its own would need them too.
        for (bare in listOf("verticalScroll(", "horizontalScroll(", "LazyColumn(", "LazyRow(", "LazyVerticalGrid(")) assertEquals(emptyList(), uses(bare), bare)
        assertTrue("ScrollColumn" in sources.single { it.name == "NewKirigami.kt" }.readText())
    }

    @Test
    fun panelsAreTheSharedPanelArea() {
        // A panel stands in a PanelArea, which places, moves, folds and sizes it. What floats without a heading is a Popover.
        for (own in listOf("Panel(", "PanelHeading(", "PanelTabs(", "floating(", "FloatingContent", "Splitter(", "outerShadow(")) {
            val word = Regex("(?<![A-Za-z])" + Regex.escape(own))
            val found = sources.filter { file -> file.readLines().any { word.containsMatchIn(it) && !it.trimStart().startsWith("import") } }.map { it.name }
            // The label of what is dragged, until the shared CarriedStack is in the host's compose-lib.
            assertEquals(emptyList(), if (own == "outerShadow(") found - "CarryOverlay.kt" else found, own)
        }
    }

    @Test
    fun textSaysTypeAndNeverKind() {
        val program = File("..").listFiles().orEmpty().flatMap { module ->
            File(module, "src").listFiles().orEmpty().filter { it.name.endsWith("Main") }.flatMap { set -> set.walk().filter { it.extension == "kt" } }
        }
        assertTrue(program.size > sources.size, "the sources of every module are found")
        assertEquals(emptyList(), program.flatMap { file -> file.readLines().filter(::saysKind).map { "${file.name}: ${it.trim()}" } })
        assertTrue(saysKind("""Text("Pick a kind")"""))
        assertTrue(!saysKind("""if (kind == "a" || kind == "b") Text("c")"""))
        assertTrue(!saysKind("""Text("Export ${'$'}{kind.label} as ${'$'}kind")"""))
    }

    /** Whether a text in [line] has the word, apart from the names of values put into it. */
    private fun saysKind(line: String): Boolean {
        var text = line
        while (true) {
            val less = text.replace(Regex("""\$\{[^{}]*\}"""), "")
            if (less == text) break
            text = less
        }
        return TEXT.findAll(text.replace(Regex("""\$\w+"""), "")).any { KIND.containsMatchIn(it.value) }
    }

    private companion object {
        val TEXT = Regex(""""[^"\\]*(?:\\.[^"\\]*)*"""")
        val KIND = Regex("""\bkinds?\b""", RegexOption.IGNORE_CASE)
    }
}
