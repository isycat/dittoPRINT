package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.PanelPlaces
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PanelsBeside

internal const val SETUP_PRESET = "setup-preset"
internal const val SETUP_SIZE = "setup-size"
internal const val SETUP_BOARD = "setup-board"
internal const val SETUP_CUSTOM = "setup-custom"

/** Where the setup panels stand and how wide their columns are, as [saved] has it. */
internal fun setupPlaces(saved: String?): PanelPlaces =
    PanelPlaces(emptyList(), listOf(SETUP_PRESET, SETUP_SIZE, SETUP_BOARD, SETUP_CUSTOM), emptySet(), mapOf(Edge.Right to 308.dp), saved)

/** The places of the setup panels, kept for the next start. */
internal val setupPlaces = KeptPlaces("setup", ::setupPlaces)

/**
 * What a new document, [of], is set up with before it is made: its [panels], and the buttons at their foot, [go], the main
 * one of which does [onCreate].
 */
class Setup(val of: Any, val panels: List<PanelSpec>, val onCreate: () -> Unit, val go: @Composable RowScope.() -> Unit)

/**
 * A [page] of tiles with the panels of [setup] beside it, which it gives way to, or alone without one. A setup takes the
 * keyboard as it appears and whenever nothing in it has it: Enter then presses its main button, where no field or button used it.
 */
@Composable
internal fun SetupBeside(setup: Setup?, modifier: Modifier = Modifier, places: PanelPlaces = setupPlaces.panels, page: @Composable () -> Unit) {
    setupPlaces.Keeps()
    val keyboard = remember { FocusRequester() }
    var within by remember { mutableStateOf(false) }
    val held = if (setup == null) Modifier else Modifier.onKeyEvent { event ->
        val enter = event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)
        if (enter) setup.onCreate()
        enter
    }.onFocusChanged { within = it.hasFocus }.focusRequester(keyboard).focusTarget()
    LaunchedEffect(setup?.of) { if (setup != null) keyboard.requestFocus() }
    LaunchedEffect(within) { if (setup != null && !within) keyboard.requestFocus() }
    PanelsBeside(places, setup?.panels.orEmpty(), modifier.fillMaxSize().then(held), setup?.go ?: {}, page)
}
