package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.PanelPlaces

/** Narrower than this the panels would cover the page, as in the card editors. */
internal val NARROW = 960.dp

/**
 * Hides the panels while the view is too narrow for them beside the page, and shows them again once it is wide enough.
 * Panels the person hid stay hidden, and those the person shows in a narrow view stay shown.
 */
internal class PanelRoom(private val places: PanelPlaces) {
    private var narrow = false

    /** Whether the panels are hidden for want of room, not by the person. */
    private var hid = false

    fun fit(narrow: Boolean) {
        if (narrow == this.narrow) return
        this.narrow = narrow
        if (narrow) {
            hid = !places.hidden
            places.hidden = true
        } else {
            if (hid) places.hidden = false
            hid = false
        }
    }

    /** The panels show: hiding them again is then the person's own doing. */
    fun shown() {
        hid = false
    }

    private var last = 0.dp to 0.dp

    /**
     * The room at the left and right of the page that its panels take, [left] and [right] now: what they took when they
     * last showed, so that hiding them doesn't move the page. In a [narrow] view they lie over the page.
     */
    fun beside(left: Dp, right: Dp, narrow: Boolean): Pair<Dp, Dp> {
        if (narrow) return 0.dp to 0.dp
        if (!places.hidden) last = left to right
        return last
    }
}

/** What [PanelsButton] takes at the top of a narrow view. */
internal val PANELS_BUTTON = 52.dp

/** What the panels keep from the view's edges. In a [narrow] view they stand below [PanelsButton]. */
internal fun panelMargins(narrow: Boolean, top: Dp) = if (narrow) PaddingValues(start = MARGIN, top = top + PANELS_BUTTON, end = MARGIN, bottom = 66.dp) else PANEL_MARGINS

/** Shows the panels while they are hidden, and in a [narrow] view, where they cover the page, also hides them. */
@Composable
internal fun PanelsButton(places: PanelPlaces, narrow: Boolean, modifier: Modifier = Modifier) {
    if (!places.hidden && !narrow) return
    Button(if (places.hidden) "Show panels" else "Hide panels", { places.hidden = !places.hidden }, modifier, icon = if (places.hidden) DittoIcons.Visibility else DittoIcons.VisibilityOff, keys = listOf("Tab"))
}
