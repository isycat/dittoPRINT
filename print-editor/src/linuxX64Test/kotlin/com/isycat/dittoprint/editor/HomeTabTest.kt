package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Offset
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.editormodule.Carried
import com.isycat.editormodule.Command
import com.isycat.editormodule.LetGo
import com.isycat.editormodule.host.EditorSession
import com.isycat.editormodule.host.HostDialogs
import com.isycat.editormodule.host.SessionHome
import com.isycat.editormodule.host.perform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import toolkit.appshell.keys.KeyChord
import toolkit.appshell.keys.KeyCodes
import toolkit.files.FilePath

/** Runs without Compose's graphics, as the program does while it starts. */
class HomeTabTest {
    private object NoDialogs : HostDialogs {
        override suspend fun openFile(title: String, directory: FilePath?, patterns: List<String>, description: String): FilePath? = null
        override suspend fun saveFile(title: String, suggested: FilePath, patterns: List<String>, description: String): FilePath? = null
    }

    /** The plus shows the start beside the documents, which stay; New makes a blank page at once. */
    @Test
    fun thePlusShowsTheStart() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val program = dittoPrint("test")
        val session = EditorSession(program, dittoPrintModules(), scope, NoDialogs, SessionHome.NOTHING, onQuit = {})
        val state = PrintHost.documents(session)
        val first = PrintType.started(state.documentContext, PrintDocument.blankPage())
        state.show(first, PrintType)
        assertEquals(first, state.front)

        assertNotNull(program.onNewTab)(state)
        assertNull(state.front)
        assertEquals(listOf<Any>(first), state.documents.toList())

        assertTrue(perform(state, Command.NEW))
        assertEquals(2, state.documents.size)
        val page = assertIs<PrintDoc>(state.front)
        assertEquals(state.documents.last(), page)

        val key = page.keyActions.single { it.key == START_KEY.key }
        assertEquals(listOf(KeyChord(KeyCodes.T, control = true)), key.defaults)
        key.run()
        assertNull(state.front)
        scope.cancel()
    }

    /** Files let go on the start page make a new document of what they are, and documents open. */
    @Test
    fun filesOnTheStartMakeDocuments() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val session = EditorSession(dittoPrint("test"), dittoPrintModules(), scope, NoDialogs, SessionHome.NOTHING, onQuit = {})
        val state = PrintHost.documents(session)
        val carrying = assertNotNull(PrintHost.startCarrying)
        fun words(vararg names: String): String? {
            carrying.over(Carried(names.map { FilePath.of("/none/$it") }, emptyList(), emptyList(), names.size, false), Offset.Zero)
            return carrying.landing?.words
        }
        assertEquals("New page from a picture", words("Ember.png"))
        assertEquals("New page from 2 pictures", words("Ember.png", "Tide.jpg"))
        assertEquals("New card sheet from a card", words("Ember.cscard"))
        assertEquals("New card sheet from Deck.csv", words("Deck.csv"))
        assertEquals("Open Poster", words("Poster.dittoprint"))
        assertEquals("dittoPRINT cannot read MP3 files", words("Song.mp3"))
        carrying.left()
        words("Deck.csv")
        assertTrue(carrying.dropped(LetGo(listOf(FilePath.of("/none/Deck.csv"))), Offset.Zero))
        repeat(100) { if (state.documents.isEmpty()) delay(5) }
        assertEquals(DocumentKind.SHEET, assertIs<PrintDoc>(state.documents.single()).document.kind)
        scope.cancel()
    }
}
