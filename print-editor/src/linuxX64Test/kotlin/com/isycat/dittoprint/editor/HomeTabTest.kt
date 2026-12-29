package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.PrintDocument
import com.isycat.editormodule.Command
import com.isycat.editormodule.host.EditorSession
import com.isycat.editormodule.host.HostDialogs
import com.isycat.editormodule.host.SessionHome
import com.isycat.editormodule.host.perform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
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
}
