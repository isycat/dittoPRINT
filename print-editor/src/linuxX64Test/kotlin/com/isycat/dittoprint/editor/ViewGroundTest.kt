package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import toolkit.files.FilePath
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** Every type of document has ditto3D's background. The sheet has a card: an empty one shows a panel in the middle. */
class ViewGroundTest {
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    @Test
    fun theBackgroundGlowsInTheMiddleOfEveryDocument() = runBlocking {
        val documents = mapOf(
            "page" to PrintDocument.blankPage(), "sheet" to PrintDocument.sheet().addingItem { GridItem(it, "Card", emptyList()) }.first,
            "kirigami" to PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)),
        )
        for ((name, document) in documents) {
            val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), this), FilePath.of("/Untitled.dittoprint"), document, untitled = true)
            val scene = ImageComposeScene(1400, 900, Density(1f)) { PrintEditor(doc, Modifier.fillMaxSize()) }
            for (frame in 0..5) scene.render(frame * 16_000_000L)
            // The page is moved away, so that the middle of the view is its background.
            doc.view.pan(androidx.compose.ui.geometry.Offset(5000f, 0f))
            val pixels = Bitmap.makeFromImage(scene.render(200_000_000L))
            scene.close()
            fun near(x: Int, y: Int, rgb: Int) = pixels.getColor(x, y).let { found -> listOf(16, 8, 0).all { abs((found shr it and 255) - (rgb shr it and 255)) <= 3 } }
            assertTrue(near(700, 432, 0x211F2D), "$name: the middle is ${pixels.getColor(700, 432).toUInt().toString(16)}")
            assertTrue(near(3, 640, 0x111017), "$name: the edge is ${pixels.getColor(3, 640).toUInt().toString(16)}")
        }
    }
}
