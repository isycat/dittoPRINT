package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import com.isycat.compose.ditto.Ditto
import kotlin.math.ceil
import kotlin.math.hypot

/** The background of every view: ditto3D's, a glow in the middle that fades to the edges. This is its one definition. */
object ViewGround {
    val GLOW = Color(0xFF211F2D)
    val EDGE = Color(0xFF111017)

    /** Where the glow's middle is, as shares of the view's width and height. */
    const val ACROSS = 0.5f
    const val DOWN = 0.48f

    /** Where the glow has faded to the edge's colour, as a share of the distance from its middle to the farthest corner. */
    const val REACH = 0.62f

    /** Whether the glow is kept as a picture. Not in a browser, where the graphics card draws it for nothing. */
    var pictured = false
}

/** Draws the background of a view. In light and high contrast it is the plain surface, as in ditto3D. */
@Composable
fun Modifier.viewGround(): Modifier {
    val colors = Ditto.colors
    val plain = if (colors.surface.luminance() > 0.5f || colors.surfaceLowest == Color.Black) colors.surface else null
    val glow = remember { Glow() }
    return drawBehind { if (plain != null) drawRect(plain) else glow.drawOn(this) }
}

/**
 * The glow, made again only for another size: the window takes a new gradient for a change of the whole view. Without a
 * graphics card a gradient takes many times longer to draw than its picture, so that is drawn from the second time on.
 * Until then the size may still be changing.
 */
internal class Glow {
    private var size = Size.Unspecified
    private var gradient: Brush? = null
    private var picture: ImageBitmap? = null

    fun drawOn(scope: DrawScope) = with(scope) {
        val before = gradient.takeIf { size == this@Glow.size }
        if (before == null) {
            this@Glow.size = size
            picture = null
            drawRect(gradientOf(size).also { gradient = it })
        } else if (!ViewGround.pictured) {
            drawRect(before)
        } else {
            drawImage(picture ?: pictureOf(before, size).also { picture = it })
        }
    }

    private fun gradientOf(size: Size): Brush {
        val middle = Offset(size.width * ViewGround.ACROSS, size.height * ViewGround.DOWN)
        val far = hypot(maxOf(middle.x, size.width - middle.x), maxOf(middle.y, size.height - middle.y))
        return Brush.radialGradient(listOf(ViewGround.GLOW, ViewGround.EDGE), middle, (far * ViewGround.REACH).coerceAtLeast(1f))
    }

    private fun pictureOf(gradient: Brush, size: Size): ImageBitmap {
        val pixels = IntSize(ceil(size.width).toInt().coerceAtLeast(1), ceil(size.height).toInt().coerceAtLeast(1))
        val picture = ImageBitmap(pixels.width, pixels.height, hasAlpha = false)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), pixels.toSize()) { drawRect(gradient) }
        return picture.finished()
    }
}
