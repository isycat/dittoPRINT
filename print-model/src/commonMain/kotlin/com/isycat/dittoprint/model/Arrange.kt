package com.isycat.dittoprint.model

/** Where objects are lined up to. */
enum class AlignTo(val label: String, val across: Boolean) {
    LEFT("Align left", true), CENTRE("Align centres across", true), RIGHT("Align right", true),
    TOP("Align top", false), MIDDLE("Align centres down", false), BOTTOM("Align bottom", false),
}

object Arrange {
    /** [things] moved so that each one's box, turned as it is, meets [within] at [to]. */
    fun align(things: List<PrintObject>, within: Rect, to: AlignTo): List<PrintObject> = things.map { thing ->
        val box = Frames.bounds(thing.frame, thing.rotation)
        val by = when (to) {
            AlignTo.LEFT -> within.x.mm - box.x.mm
            AlignTo.CENTRE -> within.centre.x.mm - box.centre.x.mm
            AlignTo.RIGHT -> within.right.mm - box.right.mm
            AlignTo.TOP -> within.y.mm - box.y.mm
            AlignTo.MIDDLE -> within.centre.y.mm - box.centre.y.mm
            AlignTo.BOTTOM -> within.bottom.mm - box.bottom.mm
        }
        thing.placed(if (to.across) thing.frame.movedBy(Length(by), Length.ZERO) else thing.frame.movedBy(Length.ZERO, Length(by)))
    }

    /**
     * [things] with the same gap between each box and the next, [across] the page or down it. The first and the last
     * stay where they are; fewer than three come back as they are.
     */
    fun distribute(things: List<PrintObject>, across: Boolean): List<PrintObject> {
        if (things.size < 3) return things
        fun start(box: Rect) = if (across) box.x.mm else box.y.mm
        fun length(box: Rect) = if (across) box.width.mm else box.height.mm
        val boxes = things.associate { it.id to Frames.bounds(it.frame, it.rotation) }
        val order = things.sortedBy { start(boxes.getValue(it.id)) }
        val first = boxes.getValue(order.first().id)
        val last = boxes.getValue(order.last().id)
        val gap = (start(last) + length(last) - start(first) - order.sumOf { length(boxes.getValue(it.id)) }) / (order.size - 1)
        var at = start(first)
        val moved = HashMap<String, PrintObject>()
        for (thing in order) {
            val box = boxes.getValue(thing.id)
            val by = at - start(box)
            moved[thing.id] = thing.placed(if (across) thing.frame.movedBy(Length(by), Length.ZERO) else thing.frame.movedBy(Length.ZERO, Length(by)))
            at += length(box) + gap
        }
        return things.map { moved.getValue(it.id) }
    }
}
