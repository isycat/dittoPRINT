package com.isycat.dittoprint.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import kotlin.math.roundToInt

/** Where the page lies in the view: [scale] pixels to a millimetre, with the page's top left corner at [origin]. */
class PageView {
    var scale by mutableStateOf(0f)
        private set
    var origin by mutableStateOf(Offset.Zero)
        private set

    /** Pixels to a millimetre at 100%, where the page shows at its printed size on a 96 DPI screen. */
    var fullSize by mutableStateOf(96f / 25.4f)

    /** The part of the view the panels leave free, which a fitted page fills. */
    var room: PxRect? = null

    /** Where the pointer is over the view, for the rulers. */
    var pointer: Offset? by mutableStateOf(null)

    val fitted: Boolean get() = scale > 0f
    val percent: Int get() = (scale / fullSize * 100).roundToInt()

    fun toView(point: Point) = Offset(origin.x + (point.x.mm * scale).toFloat(), origin.y + (point.y.mm * scale).toFloat())
    fun toView(rect: Rect) = PxRect(toView(rect.origin), androidx.compose.ui.geometry.Size((rect.width.mm * scale).toFloat(), (rect.height.mm * scale).toFloat()))
    fun toPage(at: Offset) = Point(Length(((at.x - origin.x) / scale).toDouble()), Length(((at.y - origin.y) / scale).toDouble()))
    fun length(pixels: Float) = Length((pixels / scale).toDouble())

    /** Shows all of a page of [size] within [room], with a little air round it. */
    fun fit(size: Size, room: PxRect) {
        if (room.width <= 0f || room.height <= 0f) return
        val air = 48f
        val across = (room.width - air * 2) / size.width.mm.toFloat()
        val down = (room.height - air * 2) / size.height.mm.toFloat()
        scale = minOf(across, down).coerceIn(MIN * fullSize, MAX * fullSize)
        origin = Offset(
            room.left + (room.width - size.width.mm.toFloat() * scale) / 2,
            room.top + (room.height - size.height.mm.toFloat() * scale) / 2,
        )
    }

    /** Zooms by [factor] keeping the page under [at] where it is. */
    fun zoom(factor: Float, at: Offset) {
        val next = (scale * factor).coerceIn(MIN * fullSize, MAX * fullSize)
        val held = toPage(at)
        scale = next
        origin = Offset(at.x - (held.x.mm * next).toFloat(), at.y - (held.y.mm * next).toFloat())
    }

    fun zoomTo(percent: Int, centre: Offset) = zoom(percent / 100f * fullSize / scale, centre)

    fun pan(by: Offset) {
        origin += by
    }

    private companion object {
        const val MIN = 0.05f
        const val MAX = 64f
    }
}
