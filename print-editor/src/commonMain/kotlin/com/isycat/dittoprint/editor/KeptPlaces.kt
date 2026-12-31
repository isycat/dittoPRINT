package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import com.isycat.compose.ditto.BarPlace
import com.isycat.compose.ditto.PanelPlaces
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** Where the panels and the action bar of one screen stand: the same in every document, and at the next start as they were left. */
internal class KeptPlaces(private val name: String, private val panelsAtFirst: (saved: String?) -> PanelPlaces) {
    private var by = PrintPrefs.places(name)
    private var placed = panelsAtFirst(by.panels)
    private var stood = BarPlace(by.bar)
    private var around = PanelRoom(placed)

    val panels: PanelPlaces get() = current().let { placed }
    val bar: BarPlace get() = current().let { stood }

    /** The room the panels take. It outlives a document's tab, as the panels do. */
    val room: PanelRoom get() = current().let { around }

    /** Other preferences, as a program's own at its start, hold other places. */
    private fun current() {
        if (by.of === PrintPrefs.kept) return
        by = PrintPrefs.places(name)
        placed = panelsAtFirst(by.panels)
        stood = BarPlace(by.bar)
        around = PanelRoom(placed)
    }

    /** Hides the panels while the view is [narrow]. */
    @Composable
    fun Fits(narrow: Boolean) {
        val room = room
        LaunchedEffect(room, narrow) { room.fit(narrow) }
        LaunchedEffect(room) { snapshotFlow { panels.hidden }.collect { if (!it) room.shown() } }
    }

    /** Writes the places once a drag rests, and as the screen goes. */
    @Composable
    fun Keeps() {
        val panels = panels
        val bar = bar
        fun keep() = PrintPrefs.keepPlaces(name, panels.saved, bar.saved)
        LaunchedEffect(panels, bar) { snapshotFlow { panels.saved to bar.saved }.drop(1).collectLatest { delay(500); keep() } }
        DisposableEffect(panels, bar) { onDispose { keep() } }
    }
}

/** What the preferences [of] hold of a screen's places. */
internal class SavedPlaces(val of: Any?, val panels: String?, val bar: String?)
