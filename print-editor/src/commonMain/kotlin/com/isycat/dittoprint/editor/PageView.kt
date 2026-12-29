package com.isycat.dittoprint.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import toolkit.ui.wheelNotches
import kotlin.math.pow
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

    /** The part of the view the page shows in: it ends at the rulers and above the status text. Null is all of the view. */
    var window: PxRect? by mutableStateOf(null)

    /** Whether the page is shown whole, as [fit] placed it, so that it is placed again as its room changes. */
    var whole by mutableStateOf(false)
        private set

    /** Where the pointer is over the view, for the rulers. */
    var pointer: Offset? by mutableStateOf(null)

    /** This view of a page whose top left corner lies at [corner]: one of several pages it shows. */
    fun of(corner: Point): PageView = PageView().also {
        it.scale = scale
        it.fullSize = fullSize
        it.origin = toView(corner)
    }

    val fitted: Boolean get() = scale > 0f
    val percent: Int get() = (scale / fullSize * 100).roundToInt()

    fun toView(point: Point) = Offset(origin.x + (point.x.mm * scale).toFloat(), origin.y + (point.y.mm * scale).toFloat())
    fun toView(rect: Rect) = PxRect(toView(rect.origin), androidx.compose.ui.geometry.Size((rect.width.mm * scale).toFloat(), (rect.height.mm * scale).toFloat()))
    fun toPage(at: Offset) = Point(Length(((at.x - origin.x) / scale).toDouble()), Length(((at.y - origin.y) / scale).toDouble()))
    fun length(pixels: Float) = Length((pixels / scale).toDouble())

    /** Shows all of a page of [size] within [room], as large as it goes: in the middle, or [atLeft] of the room. */
    fun fit(size: Size, room: PxRect, atLeft: Boolean = false) {
        if (room.width <= 0f || room.height <= 0f) return
        val across = room.width / size.width.mm.toFloat()
        val down = room.height / size.height.mm.toFloat()
        scale = minOf(across, down).coerceIn(MIN * fullSize, MAX * fullSize)
        origin = Offset(
            if (atLeft) room.left else room.left + (room.width - size.width.mm.toFloat() * scale) / 2,
            room.top + (room.height - size.height.mm.toFloat() * scale) / 2,
        )
        whole = true
    }

    /** Zooms by [factor] keeping the page under [at] where it is. */
    fun zoom(factor: Float, at: Offset) {
        val next = (scale * factor).coerceIn(MIN * fullSize, MAX * fullSize)
        val held = toPage(at)
        scale = next
        origin = Offset(at.x - (held.x.mm * next).toFloat(), at.y - (held.y.mm * next).toFloat())
        whole = false
    }

    fun zoomTo(percent: Int, centre: Offset) = zoom(percent / 100f * fullSize / scale, centre)

    fun pan(by: Offset) {
        origin += by
        whole = false
    }

    /** Zooms by a step about the middle of the free room. */
    fun step(closer: Boolean) {
        room?.let { zoom(if (closer) 1.25f else 0.8f, it.center) }
    }

    /** What the wheel turned at [at] does: it scrolls by [step] pixels a notch, sideways with Shift, and zooms with Ctrl. */
    fun wheel(event: PointerEvent, at: Offset, step: Float) {
        val by = event.wheelNotches()
        when {
            event.keyboardModifiers.isCtrlPressed -> if (by.y != 0f) zoom(1.15f.pow(-by.y), at)
            // A browser's wheel already counts as sideways with Shift.
            event.keyboardModifiers.isShiftPressed && by.x == 0f -> pan(Offset(-by.y * step, 0f))
            else -> pan(Offset(-by.x * step, -by.y * step))
        }
    }

    /** The keys that zoom, pressed with Ctrl. Whether [event] was one of them. [fit] shows all of the page. */
    fun zoomKey(event: KeyEvent, fit: () -> Unit): Boolean {
        when (event.key) {
            Key.Equals, Key.NumPadAdd -> step(closer = true)
            Key.Minus, Key.NumPadSubtract -> step(closer = false)
            Key.Zero, Key.NumPad0 -> fit()
            else -> return false
        }
        return true
    }

    companion object {
        private const val MIN = 0.05f
        private const val MAX = 64f

        /** How deep the ruler along the top is. */
        val RULER_DEPTH = 36.dp

        /** How wide the ruler beside the page is, and how far from the page it ends. */
        val RULER_WIDTH = 56.dp
        val RULER_GAP = 16.dp

        /** What the status text, the eye and the rulers' end keep free at the bottom of the view. */
        val FOOT = 44.dp

        /**
         * The part of a view of [size] that the page shows in. With [rulers] nothing of the page lies under them: the one
         * beside the page stands at the edge of the panels, [left] pixels wide, where the page's left edge, [pageLeft], is
         * too near for it.
         */
        fun window(size: androidx.compose.ui.geometry.Size, density: Density, rulers: Boolean, left: Float, pageLeft: Float): PxRect = with(density) {
            val beside = rulers && pageLeft < left + (RULER_WIDTH + RULER_GAP).toPx()
            PxRect(if (beside) left + RULER_WIDTH.toPx() else 0f, if (rulers) RULER_DEPTH.toPx() else 0f, size.width, size.height - FOOT.toPx())
        }
    }
}

/** Keeps what is drawn here within the window of [view], clear of the title bar, the rulers and the status text. */
fun Modifier.inWindow(view: PageView): Modifier = clipToBounds().drawWithContent {
    val window = view.window
    if (window == null) drawContent() else clipRect(window.left, window.top, window.right, window.bottom) { this@drawWithContent.drawContent() }
}

/** A press on the view takes the keyboard from the panels, as from a heading that Tab or F6 went to: the keys are then the document's. */
internal fun Modifier.takesKeyboard(): Modifier = composed {
    val focus = LocalFocusManager.current
    pointerInput(focus) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            focus.clearFocus()
        }
    }
}
