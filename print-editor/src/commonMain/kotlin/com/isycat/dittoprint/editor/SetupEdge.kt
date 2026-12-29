package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Splitter

/** How wide the column that sets up a new document is. */
internal object SetupWidth {
    val STANDARD = 308.dp
    val LEAST = 220.dp
    val MOST = 560.dp
}

/** The left edge of the column that sets up a new document: dragged, it sizes the column; a double press puts it back. */
@Composable
internal fun SetupEdge(modifier: Modifier = Modifier) {
    val from = remember { floatArrayOf(0f) }
    Splitter(
        vertical = true,
        onDrag = { first, by ->
            if (first) from[0] = PrintPrefs.setupWidth.value
            else PrintPrefs.sizeSetup((from[0].dp - by).coerceIn(SetupWidth.LEAST, SetupWidth.MOST))
        },
        onReset = {
            PrintPrefs.sizeSetup(SetupWidth.STANDARD)
            PrintPrefs.keepSetupWidth()
        },
        // Not alpha(), which clips it to its line, too narrow to press.
        modifier.graphicsLayer { alpha = 0f },
        onEnd = PrintPrefs::keepSetupWidth,
    )
}
