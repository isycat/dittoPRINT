package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.isycat.compose.ditto.Ditto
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
}

/** Draws the background of a view. In light and high contrast it is the plain surface, as in ditto3D. */
@Composable
fun Modifier.viewGround(): Modifier {
    val colors = Ditto.colors
    val plain = if (colors.surface.luminance() > 0.5f || colors.surfaceLowest == Color.Black) colors.surface else null
    return drawBehind {
        if (plain != null) return@drawBehind drawRect(plain)
        val middle = Offset(size.width * ViewGround.ACROSS, size.height * ViewGround.DOWN)
        val far = hypot(maxOf(middle.x, size.width - middle.x), maxOf(middle.y, size.height - middle.y))
        drawRect(Brush.radialGradient(listOf(ViewGround.GLOW, ViewGround.EDGE), middle, (far * ViewGround.REACH).coerceAtLeast(1f)))
    }
}
