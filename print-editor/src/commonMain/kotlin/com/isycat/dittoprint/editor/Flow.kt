package com.isycat.dittoprint.editor

import androidx.compose.ui.unit.Density
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.TextFrame

/** Text that goes on from one frame into the next: the first frame of a chain holds all of it, and each frame shows what fits. */
object Flow {
    /** The pixels to a millimetre the text is laid at to see what fits. */
    private const val SCALE = 10f

    /** The first frame of the chain [frame] is in. */
    fun head(objects: List<PrintObject>, frame: TextFrame): TextFrame {
        val frames = objects.filterIsInstance<TextFrame>()
        var at = frame
        val seen = HashSet<String>()
        while (seen.add(at.id)) at = frames.firstOrNull { it.continuesIn == at.id } ?: return at
        return at
    }

    /** The frames of the chain that starts at [head], in order. */
    fun chain(objects: List<PrintObject>, head: TextFrame): List<TextFrame> {
        val frames = objects.filterIsInstance<TextFrame>().associateBy { it.id }
        val out = ArrayList<TextFrame>()
        var at: TextFrame? = head
        while (at != null && out.none { it.id == at!!.id }) {
            out += at
            at = at.continuesIn?.let { frames[it] }
        }
        return out
    }

    /**
     * [objects] with each chain's text shared out: every frame but the last has the lines that fit it, the last the rest.
     * While the chain of [typing] is typed in, all of its text stays in its first frame.
     */
    fun shared(objects: List<PrintObject>, art: PageArt, typing: String? = null): List<PrintObject> {
        val frames = objects.filterIsInstance<TextFrame>()
        if (frames.none { it.continuesIn != null }) return objects
        val continued = frames.mapNotNull { it.continuesIn }.toSet()
        val parts = HashMap<String, String>()
        for (head in frames.filter { it.continuesIn != null && it.id !in continued }) {
            val chain = chain(objects, head)
            var text = head.text
            chain.forEachIndexed { index, frame ->
                if (index == chain.size - 1 || head.id == typing) {
                    parts[frame.id] = if (head.id == typing && index > 0) "" else text
                    return@forEachIndexed
                }
                val layout = layText(frame.copy(text = text), SCALE, art, Density(1f)).layout
                val room = (frame.frame.height.mm - frame.inset.mm * 2) * SCALE
                var fits = 0
                while (fits < layout.lineCount && layout.getLineBottom(fits) <= room + 0.5f) fits++
                val end = if (fits >= layout.lineCount) text.length else layout.getLineStart(fits)
                parts[frame.id] = text.substring(0, end).trimEnd('\n')
                text = text.substring(end)
            }
        }
        return objects.map { thing -> if (thing is TextFrame && thing.id in parts) thing.copy(text = parts.getValue(thing.id)) else thing }
    }

    /** [document] with the text of every chain shared out, for an export. */
    fun document(document: PrintDocument, art: PageArt): PrintDocument =
        document.copy(pages = document.pages.map { it.copy(objects = shared(it.objects, art)) }, parents = document.parents.map { it.copy(objects = shared(it.objects, art)) })
}
