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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import toolkit.files.FilePath

class HomeTabTest {
    private object NoDialogs : HostDialogs {
        override suspend fun openFile(title: String, directory: FilePath?, patterns: List<String>, description: String): FilePath? = null
        override suspend fun saveFile(title: String, suggested: FilePath, patterns: List<String>, description: String): FilePath? = null
    }

    /** The plus opens the home page beside the documents; what is started from it takes its place, and a tab only looked at does not. */
    @Test
    fun thePlusOpensTheHomePage() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val session = EditorSession(dittoPrint("test"), dittoPrintModules(), scope, NoDialogs, SessionHome.NOTHING, onQuit = {})
        val state = PrintDocuments(session)
        suspend fun settled() {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            delay(50)
        }
        settled()
        val first = PrintType.started(state.documentContext, PrintDocument.blankPage())
        state.show(first, PrintType)
        settled()
        perform(state, Command.NEW)
        settled()
        assertEquals(listOf("home"), state.documents.drop(1).map { it.editor })
        assertIs<HomeTab>(state.front)

        state.show(first)
        settled()
        assertEquals(2, state.documents.size, "the home page stays while another tab is looked at")

        state.show(state.documents.last())
        settled()
        state.newDocument()
        settled()
        assertEquals(2, state.documents.size)
        assertEquals(emptyList(), state.documents.filterIsInstance<HomeTab>(), "the new page takes the home page's place")
        scope.cancel()
    }
}
