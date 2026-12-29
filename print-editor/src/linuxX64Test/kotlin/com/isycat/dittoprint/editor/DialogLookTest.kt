package com.isycat.dittoprint.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.DialogFrame
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertTrue

class DialogLookTest {
    /** The dialog the editor's dialogs are made of has round corners and a line round it. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun aDialogHasRoundCornersAndALine() {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        val scene = ImageComposeScene(400, 300, Density(1f)) {
            Box(Modifier.fillMaxSize().background(Color.Red), Alignment.Center) {
                DialogFrame("Export", {}, Modifier.width(300.dp).height(200.dp), closes = true) {}
            }
        }
        try {
            var image = scene.render(0)
            for (frame in 1..40) image = scene.render(frame * 16_000_000L)
            val pixels = Bitmap.makeFromImage(image)
            // Outside the dialog the red ground shows, darker in its shadow.
            fun ground(x: Int, y: Int) = pixels.getColor(x, y).let { (it shr 16 and 0xFF) > 3 * (it and 0xFF) + 16 }
            assertTrue(ground(45, 150) && !ground(55, 150), "the dialog starts at 50")
            assertTrue(ground(51, 51), "the corner is cut round")
            fun light(x: Int) = pixels.getColor(x, 150) shr 8 and 0xFF
            assertTrue((47..53).maxOf(::light) > light(60) + 8, "a line stands round the dialog: ${(45..60).map(::light)}")
        } finally {
            scene.close()
        }
    }
}
