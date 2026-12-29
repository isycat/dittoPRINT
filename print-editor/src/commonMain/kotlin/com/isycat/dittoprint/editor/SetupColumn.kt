package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

/** What a new document is set up with before it is made: its [panels], and the buttons that make it, [go]. */
class Setup(val panels: List<PanelSpec>, val go: @Composable RowScope.() -> Unit)

/** A [page] of tiles with the panels of [setup] beside it, which it gives way to, or alone without one. */
@Composable
internal fun SetupBeside(setup: Setup?, modifier: Modifier = Modifier, places: PanelPlaces = setupPlaces.panels, page: @Composable () -> Unit) {
    setupPlaces.Keeps()
    PanelsBeside(places, setup?.panels.orEmpty(), modifier.fillMaxSize(), setup?.go ?: {}, page)
}
