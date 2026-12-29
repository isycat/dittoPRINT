package com.isycat.dittoprint.model

import kotlin.math.hypot

/** An object taken from a page to be put on another, with the role of the layer it was on. */
data class Copied(val thing: PrintObject, val role: LayerRole)

/** [thing] as the object [id]. */
fun PrintObject.withId(id: String): PrintObject = when (this) {
    is TextFrame -> copy(id = id, continuesIn = null)
    is Picture -> copy(id = id)
    is Shape -> copy(id = id)
    is PathLine -> copy(id = id)
    is Code -> copy(id = id)
}

/** The objects [ids] of the page [pageId], front first, to paste. [whole] gives a picture's source as a path that holds from any document. */
fun PrintDocument.copied(pageId: String, ids: Set<String>, whole: (String) -> String = { it }): List<Copied> =
    page(pageId)?.objects.orEmpty().filter { it.id in ids }.map { thing ->
        val kept = if (thing is Picture && thing.source.isNotEmpty() && Merge.fields(thing.source).isEmpty()) thing.copy(source = whole(thing.source)) else thing
        Copied(kept, layers.firstOrNull { it.id == thing.layer }?.role ?: LayerRole.COLOR)
    }

/**
 * The document with [things] added to the page [pageId], moved by [by], in front of what is there, and the ids they got.
 * Each goes on the layer of the role it came from, or on the artwork where the document has no such layer.
 */
fun PrintDocument.pasting(pageId: String, things: List<Copied>, by: Length = Length.ZERO): Pair<PrintDocument, Set<String>> {
    val made = mutableSetOf<String>()
    val after = things.asReversed().fold(this) { held, copied ->
        val layer = (held.layerFor(copied.role) ?: held.layerFor(LayerRole.COLOR) ?: held.layers.first()).id
        held.adding(pageId) { id ->
            made += id
            val moved = copied.thing.placed(copied.thing.frame.movedBy(by, by)).named(held.freeName(pageId, copied.thing.name)).withId(id)
            when (moved) {
                is TextFrame -> moved.copy(layer = layer)
                is Picture -> moved.copy(layer = layer)
                is Shape -> moved.copy(layer = layer)
                is PathLine -> moved.copy(layer = layer)
                is Code -> moved.copy(layer = layer)
            }
        }?.first ?: held
    }
    return after to made
}

/**
 * The document with cut lines round the objects [ids] of the page [pageId], and the ids of the lines: one line round all
 * of them where they overlap or touch, else one round each. Curves are followed in straight pieces. Null where the
 * document has no cut layer or nothing is named.
 */
fun PrintDocument.cutRound(pageId: String, ids: Set<String>): Pair<PrintDocument, Set<String>>? {
    val layer = layerFor(LayerRole.CUT)?.id ?: return null
    val things = page(pageId)?.objects.orEmpty().filter { it.id in ids }
    if (things.isEmpty()) return null
    fun outline(thing: PrintObject) = thing.outline().copy(closed = true)
    val all = (Combine.union(things.map(::outline)) as? Combined.Joined)?.points
    val rounds = if (all != null) listOf((things.singleOrNull()?.name ?: "selection") to all)
    else things.mapNotNull { thing -> (Combine.union(listOf(outline(thing))) as? Combined.Joined)?.points?.let { thing.name to it } }
    val made = mutableSetOf<String>()
    val after = rounds.fold(this) { held, (name, points) ->
        val box = Rect.around(points.map { Rect(it.x, it.y, Length.ZERO, Length.ZERO) }) ?: return@fold held
        fun share(value: Length, from: Length, size: Length) = if (size.mm == 0.0) 0.0 else (value - from).mm / size.mm
        held.adding(pageId) { id ->
            made += id
            PathLine(id, held.freeName(pageId, "Cut round $name"), layer, box, points = points.map { UnitPoint(share(it.x, box.x, box.width), share(it.y, box.y, box.height)) }, closed = true)
        }?.first ?: held
    }
    return if (made.isEmpty()) null else after to made
}

/** What a measurement from [from] to [to] reads: how far across, how far down, and the straight distance. */
fun measured(from: Point, to: Point): String {
    val across = kotlin.math.abs((to.x - from.x).mm)
    val down = kotlin.math.abs((to.y - from.y).mm)
    fun text(value: Double) = (kotlin.math.round(value * 10) / 10).let { if (it == kotlin.math.floor(it)) it.toLong().toString() else it.toString() }
    return "${text(across)} mm across, ${text(down)} mm down, ${text(hypot(across, down))} mm"
}
