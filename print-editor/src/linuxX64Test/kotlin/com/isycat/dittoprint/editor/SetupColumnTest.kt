package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PrintDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SetupColumnTest {
    /** Panels taller than the window leave the button whole and in sight. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun theButtonsStayInALowWindow() {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        var top = -1f
        var bottom = -1f
        val scene = ImageComposeScene(400, 600, Density(1f)) {
            Box(Modifier.width(400.dp).height(600.dp)) {
                SetupColumn(buttons = {
                    Box(Modifier.width(120.dp).height(40.dp).onGloballyPositioned {
                        top = it.boundsInRoot().top
                        bottom = it.boundsInRoot().bottom
                    })
                }) {
                    Box(Modifier.width(308.dp).height(500.dp))
                    Box(Modifier.width(308.dp).height(500.dp))
                }
            }
        }
        try {
            scene.render()
            assertEquals(40f, bottom - top)
            assertTrue(bottom <= 600f, "the button ends at $bottom in a window 600 high")
        } finally {
            scene.close()
        }
    }

    /** The column's free edge sizes it between its least and its most, and a double press puts it back. */
    @Test
    fun itsEdgeSizesIt() {
        val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)), toolkit.files.FilePath.of("/Untitled.dittoprint"), PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)), untitled = true)
        PrintPrefs.sizeSetup(SetupWidth.STANDARD)
        val screen = Driven(1400, 900) { Box(Modifier.fillMaxSize(), Alignment.TopEnd) { KirigamiSetup(doc, {}, {}) } }
        try {
            fun edge() = Offset(1402f - PrintPrefs.setupWidth.value, 450f)
            screen.drag(edge(), Offset(-100f, 0f))
            assertEquals(408f, PrintPrefs.setupWidth.value)
            screen.drag(edge(), Offset(-600f, 0f))
            assertEquals(SetupWidth.MOST, PrintPrefs.setupWidth)
            screen.drag(edge(), Offset(600f, 0f))
            assertEquals(SetupWidth.LEAST, PrintPrefs.setupWidth)
            screen.click(edge(), twice = true)
            assertEquals(SetupWidth.STANDARD, PrintPrefs.setupWidth)
        } finally {
            screen.close()
            PrintPrefs.sizeSetup(SetupWidth.STANDARD)
        }
    }
}
