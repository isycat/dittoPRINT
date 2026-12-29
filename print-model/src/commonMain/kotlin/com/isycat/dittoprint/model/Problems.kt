package com.isycat.dittoprint.model

/** Something about a document that would print badly, with what puts it right. */
data class Problem(val pageId: String, val objectId: String?, val text: String, val fix: ProblemFix)

enum class ProblemFix(val label: String) { REPLACE_PICTURE("Replace picture"), EXTEND_TO_BLEED("Extend to bleed") }

object Problems {
    /** Pictures print soft below this resolution. */
    const val MIN_DPI = 150.0

    /** Every problem of [document], page by page. */
    fun of(document: PrintDocument): List<Problem> = document.pages.flatMap { page ->
        page.objects.filter { it.visible }.flatMap { thing -> lowResolution(page, thing) + missingBleed(page, thing) }
    }

    private fun lowResolution(page: Page, thing: PrintObject): List<Problem> {
        val dpi = (thing as? Picture)?.dpi ?: return emptyList()
        if (dpi >= MIN_DPI) return emptyList()
        return listOf(Problem(page.id, thing.id, "Picture “${thing.name}” prints at ${dpi.toInt()} DPI.", ProblemFix.REPLACE_PICTURE))
    }

    /** A filled object that ends exactly on a page edge leaves a white line when the cut is off: it must reach the bleed. */
    private fun missingBleed(page: Page, thing: PrintObject): List<Problem> {
        if (page.bleed.mm <= 0.0 || thing.rotation != 0.0) return emptyList()
        if (thing is TextFrame || thing is PathLine || (thing is Shape && thing.fill == null)) return emptyList()
        val frame = thing.frame
        val sides = buildList {
            if (onEdge(frame.x, Length.ZERO)) add("left")
            if (onEdge(frame.right, page.size.width)) add("right")
            if (onEdge(frame.y, Length.ZERO)) add("top")
            if (onEdge(frame.bottom, page.size.height)) add("bottom")
        }
        if (sides.isEmpty()) return emptyList()
        val where = if (sides.size == 1) "on the ${sides[0]}" else "on the " + sides.dropLast(1).joinToString(", ") + " and ${sides.last()}"
        return listOf(Problem(page.id, thing.id, "Bleed is missing $where of ${thing.name.replaceFirstChar { it.lowercase() }}.", ProblemFix.EXTEND_TO_BLEED))
    }

    private fun onEdge(at: Length, edge: Length) = kotlin.math.abs(at.mm - edge.mm) < 0.05

    /** [thing] with every side that lies on a page edge moved out to the bleed. */
    fun extendedToBleed(page: Page, thing: PrintObject): PrintObject {
        val frame = thing.frame
        val left = if (onEdge(frame.x, Length.ZERO)) -page.bleed else frame.x
        val top = if (onEdge(frame.y, Length.ZERO)) -page.bleed else frame.y
        val right = if (onEdge(frame.right, page.size.width)) page.size.width + page.bleed else frame.right
        val bottom = if (onEdge(frame.bottom, page.size.height)) page.size.height + page.bleed else frame.bottom
        return thing.placed(Rect(left, top, right - left, bottom - top))
    }
}
