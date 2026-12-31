package com.isycat.dittoprint.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import com.isycat.compose.ditto.DittoMotion

/** What a finger does on a page or a sheet. Places are in the view. */
internal interface Touched {
    /** Whether a drag at [at] does something at once, with no rest before it: it is on a handle, or a tool draws. */
    fun atOnce(at: Offset): Boolean

    /** Whether something lies at [at] that is lifted once a finger has rested there. */
    fun lifts(at: Offset): Boolean

    fun press(event: PointerEvent, at: Offset, twice: Boolean)

    /** What was pressed is lifted, before it has moved. */
    fun lifted(event: PointerEvent, at: Offset)
    fun drag(event: PointerEvent, at: Offset)
    fun release()

    /** Puts back what the drag has changed. */
    fun cancel()
}

/**
 * The fingers on [view]. A tap is a press. One finger scrolls, two scroll and zoom, and one that has rested for
 * [DittoMotion.HOLD] on something lifts it.
 */
internal suspend fun PointerInputScope.touches(view: PageView, on: Touched) {
    var lastTap = 0L
    var lastAt = Offset.Unspecified
    awaitEachGesture {
        val slop = viewConfiguration.touchSlop
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.type != PointerType.Touch) return@awaitEachGesture
        val at = down.position
        val pressed = currentEvent
        val twice = down.uptimeMillis - lastTap < 400 && (at - lastAt).getDistance() < slop * 2
        fun tap() {
            lastTap = down.uptimeMillis
            lastAt = at
            on.press(pressed, at, twice)
            on.release()
        }
        if (on.atOnce(at)) {
            on.press(pressed, at, twice)
            down.consume()
            return@awaitEachGesture dragsOrZooms(down, view, on)
        }
        val first = rests(down)
        if (first == Rest.LET_GO) return@awaitEachGesture tap()
        if (first == Rest.RESTED && on.lifts(at)) {
            on.press(pressed, at, false)
            on.lifted(pressed, at)
            return@awaitEachGesture dragsOrZooms(down, view, on)
        }
        if (scrolls(down, view)) return@awaitEachGesture
        // A finger that rested on nothing and was let go there chooses nothing, as a press beside everything does.
        if (first == Rest.RESTED) tap()
    }
}

/** What a finger does in its first [DittoMotion.HOLD]. */
private enum class Rest { LET_GO, RESTED, MOVED }

private suspend fun AwaitPointerEventScope.rests(down: PointerInputChange): Rest = try {
    withTimeout(DittoMotion.HOLD) { beforeRest(down) }
} catch (_: PointerEventTimeoutCancellationException) {
    Rest.RESTED
}

private suspend fun AwaitPointerEventScope.beforeRest(down: PointerInputChange): Rest {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return Rest.MOVED
        if (!change.pressed) return Rest.LET_GO
        if (event.changes.size > 1 || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) return Rest.MOVED
    }
}

/** As [drags]; once a second finger is down, the two scroll and zoom [view]. */
private suspend fun AwaitPointerEventScope.dragsOrZooms(down: PointerInputChange, view: PageView, on: Touched) {
    if (drags(down, on)) scrolls(down, view)
}

/** Hands the finger's moves to what was pressed until it is let go. A second finger, or one taken from the view, puts it back. Whether a second finger came. */
private suspend fun AwaitPointerEventScope.drags(down: PointerInputChange, on: Touched): Boolean {
    var moved = false
    var kept = false
    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: return false
            if (event.changes.count { it.pressed } > 1) return true
            if (!change.pressed) {
                kept = true
                on.release()
                return false
            }
            // A finger that only rests is left to the menu.
            moved = moved || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            if (moved) {
                on.drag(event, change.position)
                change.consume()
            }
        }
    } finally {
        if (!kept) on.cancel()
    }
}

/** Moves [view] with the fingers, and zooms it as two of them go apart, until all are let go. Whether they moved. */
private suspend fun AwaitPointerEventScope.scrolls(down: PointerInputChange, view: PageView): Boolean {
    var moved = false
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.none { it.pressed }) return moved || event.changes.any { it.isConsumed }
        val fingers = event.changes.filter { it.pressed && it.previousPressed }
        if (fingers.isEmpty()) continue
        val now = middle(fingers.map { it.position })
        val before = middle(fingers.map { it.previousPosition })
        if (!moved && fingers.size == 1 && (now - down.position).getDistance() <= viewConfiguration.touchSlop) continue
        moved = true
        view.pan(now - before)
        val apart = fingers.map { (it.position - now).getDistance() }.sum()
        val was = fingers.map { (it.previousPosition - before).getDistance() }.sum()
        if (fingers.size > 1 && was > 0 && apart > 0) view.zoom(apart / was, now)
        fingers.forEach { it.consume() }
    }
}

private fun middle(points: List<Offset>) = points.fold(Offset.Zero, Offset::plus) / points.size.toFloat()

/**
 * Lifts what the pointer took hold of once it has gone [LIFT], or a finger once it has rested for [DittoMotion.HOLD].
 * [onMove] hears where the pointer is, and [onEnd] that it was let go, or by false that it was taken away.
 */
internal suspend fun PointerInputScope.lifts(onMove: (Offset) -> Unit, onEnd: (kept: Boolean) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    var lifted = false
    if (down.type == PointerType.Touch) {
        if (rests(down) != Rest.RESTED) return@awaitEachGesture
        lifted = true
        onMove(down.position)
    }
    var kept = false
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                kept = true
                break
            }
            if (change.isConsumed && !lifted) break
            lifted = lifted || (change.position - down.position).getDistance() >= LIFT.toPx()
            if (lifted && change.position != change.previousPosition) {
                onMove(change.position)
                change.consume()
            }
        }
    } finally {
        if (lifted) onEnd(kept)
    }
}
