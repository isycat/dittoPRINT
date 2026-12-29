package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.PanelPlaces

/** The room at the left and right of a view that its panels take: what they took when they last showed, so that hiding them doesn't move the page. */
internal class ColumnRoom {
    private var last = 0.dp to 0.dp

    fun of(places: PanelPlaces, left: Dp, right: Dp): Pair<Dp, Dp> {
        if (!places.hidden) last = left to right
        return last
    }
}

@Composable
internal fun rememberColumnRoom(places: PanelPlaces): ColumnRoom = remember(places) { ColumnRoom() }
