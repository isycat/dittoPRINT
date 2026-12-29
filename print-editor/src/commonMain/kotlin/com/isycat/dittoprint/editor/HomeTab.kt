package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.isycat.compose.ditto.DittoIcons
import com.isycat.editormodule.Command
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.host.EditorProgram
import com.isycat.editormodule.host.EditorSession
import com.isycat.editormodule.host.HostDocuments
import com.isycat.editormodule.host.PreferencesDocument
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import toolkit.ui.model.DocumentHistory

/** The home page in a tab, as the plus after the tabs opens it. What is started or opened from it takes its place. */
class HomeTab(private val state: HostDocuments, private val program: EditorProgram) : EditorDocument {
    override val file: FilePath? get() = null
    override val title get() = "Home"
    override val tip get() = title
    override val icon: ImageVector get() = DittoIcons.Home
    override val dirty get() = false
    override val undo: DocumentHistory? get() = null
    override val editor get() = "home"
    override val coversWindow get() = true

    override fun keyLeft(event: KeyEvent): Boolean = event.isBlankPage.also { if (it) state.newDocument() }

    @Composable
    override fun Content(modifier: Modifier) = Box(modifier) { PrintStart(state, program) }
}

/** The host's documents, where New opens the home page in a tab. A blank page is made by [HostDocuments.newDocument]. */
class PrintDocuments(session: EditorSession) : HostDocuments(
    session.program.name, session.extensions, session.log, session.dialogs, session.scope, session.home.preferences, session.settings, session.onQuit, session.platform, session.home.recovery,
    newMakesDocument = true,
) {
    private val program = session.program

    override val ownCommands = setOf(Command.NEW.worded("New tab", "Opens the home page in a tab"))

    override fun runs(command: Command): Boolean {
        if (command != Command.NEW) return false
        show(HomeTab(this, program))
        return true
    }

    init {
        session.scope.launch {
            var before: EditorDocument? = null
            var known = emptyList<EditorDocument>()
            snapshotFlow { front to documents.toList() }.collect { (now, all) ->
                val home = before
                if (home is HomeTab && now != null && now !in known && now !is HomeTab && now !is PreferencesDocument) close(home)
                before = now
                known = all
            }
        }
    }
}

/** Whether this is Ctrl N going down, which makes a blank page. */
internal val KeyEvent.isBlankPage: Boolean
    get() = type == KeyEventType.KeyDown && key == Key.N && isCtrlPressed && !isShiftPressed && !isAltPressed
