package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import com.isycat.dittoprint.read.Drawing
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PathLine
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.ShapeKind
import com.isycat.dittoprint.model.Stroke
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.mm
import kotlinx.coroutines.CoroutineScope
import toolkit.files.FilePath
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every number of the program, dragged with a pointer on the screen it stands on. */
@OptIn(InternalComposeUiApi::class)
class NumberFieldsTest {
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    private class Screen(val doc: PrintDoc?, val expected: Set<String>, val open: (() -> Unit)? = null, val content: @Composable () -> Unit)

    private fun drags(screens: Map<String, (CoroutineScope) -> Screen>) {
        val wrong = mutableListOf<String>()
        for ((name, make) in screens) {
            lateinit var made: Screen
            val screen = Driven(1500, 2400) { scope -> remember { make(scope).also { made = it } }.content() }
            try {
                // What a dialog covers stays on the screen behind it.
                val open = made.open
                val behind = if (open == null) emptySet() else screen.numbers.map { it.name to it.box }.toSet().also { open(); screen.frames(20) }
                val names = screen.numbers.filter { (it.name to it.box) !in behind }.map { it.name }.distinct()
                (made.expected - names.toSet()).forEach { wrong += "$name has no number $it: $names" }
                for (number in names) wrong += dragged(name, screen, made.doc, number, behind)
            } finally {
                screen.close()
            }
        }
        assertEquals(emptyList(), wrong, wrong.joinToString("\n"))
    }

    /** What is wrong as the number [name] is pulled to one side and then the other. */
    private fun dragged(where: String, screen: Driven, doc: PrintDoc?, name: String, behind: Set<Pair<String, androidx.compose.ui.geometry.Rect>>): List<String> {
        val wrong = mutableListOf<String>()
        fun now() = screen.numbers.firstOrNull { it.name == name && (it.name to it.box) !in behind }
        val first = now() ?: return listOf("$where: $name went away")
        val from = first.box.let { Offset(it.left + it.width * 0.4f, it.center.y) }
        val steps = doc?.undo?.history?.size
        val before = doc?.document
        var live = false
        screen.drag(from, Offset(30f, 0f)) { live = doc?.document !== before }
        var by = 30f
        if (now()?.number == first.number) {
            by = -30f
            screen.drag(from, Offset(by, 0f)) { live = doc?.document !== before }
        }
        val moved = now()
        if (moved == null) return wrong + "$where: $name went away as it was dragged"
        if (moved.number == first.number) return wrong + "$where: $name does not drag, it stays ${first.text}"
        // What it changes shows while it is dragged; an export's settings and the folding are not the document's.
        if (doc != null && !live && behind.isEmpty() && name != "Now") wrong += "$where: the page does not follow $name as it is dragged"
        /** Back to how it was before the last change. */
        fun back(what: String) {
            if (doc != null && steps != null && steps != doc.undo.history.size) {
                if (doc.undo.history.size > steps + 1) wrong += "$where: $what of $name is ${doc.undo.history.size - steps} undo steps"
                while (doc.undo.history.size > steps) doc.undo.undo()
                screen.frames()
                if (now()?.text != first.text) wrong += "$where: undo after $what leaves $name at ${now()?.text}, it was ${first.text}"
            } else screen.type(from, first.text)
        }
        back("a drag")
        screen.drag(from, Offset(by, 0f), fine = true)
        val finely = now()?.number ?: return wrong + "$where: $name went away as it was dragged with Shift"
        if (finely != first.number) back("a fine drag")
        if (abs(finely - first.number) > abs(moved.number - first.number) / 4) {
            // The end of a filled field's fill comes to the pointer at once: there only what a longer drag adds tells how fast it goes.
            screen.drag(from, Offset(by * 2, 0f))
            val further = now()?.number ?: return wrong + "$where: $name went away as it was dragged"
            // Twice as far without Shift. The way back that appears beside a changed number makes its field narrower meanwhile, which adds a little to both.
            if (abs(finely - first.number) > abs(further - first.number) / 4) wrong += "$where: Shift does not make $name finer: ${first.text}, ${moved.text}, ${further}, with Shift $finely"
            back("a longer drag")
        }
        screen.drag(from, Offset(by, 0f)) { screen.key(Key.Escape) }
        if (now()?.text != first.text) {
            wrong += "$where: Escape leaves $name at ${now()?.text}, it was ${first.text}"
            back("a drag put back")
        } else if (doc != null && doc.undo.history.size != steps) wrong += "$where: a drag of $name put back is an undo step"
        // 100% is the most there is.
        val up = by > 0 && first.text != "100%"
        val sum = if (up) "+1" else "-1"
        val whole = first.number + if (up) 1 else -1
        if (!screen.type(from, "${NUMBER.find(first.text)!!.value} $sum")) return wrong + "$where: $name takes no typing"
        /** What the sum that was typed comes to. A field that keeps it shows the sum, so [result] typed there has to make the same document. */
        fun come(what: String, result: Double): Double? {
            if (doc != null && steps != null && doc.undo.history.size > steps + 1) wrong += "$where: a sum in $name is ${doc.undo.history.size - steps} undo steps"
            val shown = now()
            if (shown == null || ' ' !in shown.text) return shown?.number
            val summed = doc?.document ?: return null
            back(what)
            screen.type(from, "$result")
            return now()?.number?.takeIf { doc.document.copy(sums = emptyMap()) == summed.copy(sums = emptyMap()) }
        }
        val summed = come("a sum", whole)
        if (summed == null || abs(summed - whole) > 0.006) wrong += "$where: ${first.text} $sum in $name comes to ${now()?.text}"
        back("a sum")
        if (first.text.endsWith("mm")) {
            screen.type(from, "0.1in + 1")
            // 3.54 mm, or the least that the field takes.
            val least = come("a sum of units", 3.54)
            if (least == null || least < 3.54 || least > 3.54 && least !in LEASTS) wrong += "$where: 0.1in + 1 in $name comes to ${now()?.text}"
            back("a sum of units")
        }
        if (first.text.last().isDigit() && name !in COUNTS) wrong += "$where: $name shows no unit: ${first.text}"
        return wrong
    }

    private fun doc(scope: CoroutineScope, document: PrintDocument) =
        PrintDoc(HeldContext(HeldFiles(mutableMapOf()), scope), FilePath.of("/Untitled.dittoprint"), document, untitled = true)

    private fun editor(document: PrintDocument, vararg expected: String, set: (PrintDoc) -> Unit = {}): (CoroutineScope) -> Screen = { scope ->
        val doc = doc(scope, document).also(set)
        Screen(doc, expected.toSet()) { PrintEditor(doc, Modifier.fillMaxSize()) }
    }

    /** The editor of [document] with the dialog that [open] opens over it. */
    private fun dialog(document: PrintDocument, open: (PrintDoc) -> Unit): (CoroutineScope) -> Screen = { scope ->
        val doc = doc(scope, document)
        Screen(doc, emptySet(), { open(doc) }) { PrintEditor(doc, Modifier.fillMaxSize()) }
    }

    /** A page with [thing] chosen on it. */
    private fun chosen(thing: (String) -> PrintObject, vararg expected: String) = PrintDocument.blankPage().let { blank ->
        editor(blank.withPage(blank.pages.first().copy(objects = listOf(thing(blank.layerFor(LayerRole.COLOR)!!.id)))), *expected) { it.selection = setOf("a") }
    }

    private val frame = Rect(40.mm, 40.mm, 60.mm, 30.mm)
    private val deck = PrintDocument.sheet().copy(items = listOf(GridItem("i", "Ember")), nextId = 100)

    @Test
    fun ofAPage() = drags(mapOf(
        "page" to editor(PrintDocument.blankPage(), "Bleed", "Top margin", "Gutter"),
        "text" to chosen({ TextFrame("a", "Text", it, frame, text = "Words") }, "Size", "Tracking", "Leading", "Space above", "Space below", "Inset", "Rotation"),
        "rectangle" to chosen({ Shape("a", "Box", it, frame, stroke = Stroke(Ink.BLACK, Length(0.5))) }, "Line width", "Corner radius"),
        "polygon" to chosen({ Shape("a", "Box", it, frame, kind = ShapeKind.POLYGON) }, "Sides"),
        "line" to chosen({ PathLine("a", "Line", it, frame) }, "Line width"),
    ))

    @Test
    fun ofASheet() = drags(mapOf(
        "sheet" to editor(deck),
        "gaps" to editor(deck.copy(grid = deck.grid!!.copy(fillGaps = true, cornerRadius = 3.mm))),
        "layer" to editor(deck, "Opacity") { it.sheetLayer = it.document.layerFor(LayerRole.COLOR)!!.id },
        "depth" to editor(deck, "Opacity") { it.sheetLayer = it.document.layerFor(LayerRole.DEPTH)!!.id },
    ))

    @Test
    fun ofAKirigami() = drags(mapOf(
        "tuck box" to editor(PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)), "Card thickness", "Clearance", "Thickness", "Glue flap", "Tuck flap"),
        "folded" to editor(PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX))) { it.folded.main = true },
        "fold" to PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)).let { box -> editor(box, "Fold to") { it.fold = box.pattern()!!.steps.first().name } },
        "setup" to { scope -> doc(scope, PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX))).let { doc -> Screen(doc, setOf("Thickness")) { SetupBeside(kirigamiSetup(doc, {}, {})) {} } } },
        "custom" to { _ -> CustomSize(true).let { size -> Screen(null, setOf("Width", "Height")) { SetupBeside(customSizeSetup(size, {}, {})) {} } } },
    ))

    @Test
    fun ofAnImport() = drags(mapOf("import" to { scope ->
        val lines = """<svg xmlns="http://www.w3.org/2000/svg" width="120mm" height="90mm" viewBox="0 0 120 90"><g fill="none"><path stroke="red" d="M10 10H110V80H10Z"/><path stroke="blue" d="M40 10V80"/></g></svg>"""
        val importing = Importing("box.svg", Drawing.read("box.svg", lines))
        val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), scope), FilePath.of("/Untitled.dittoprint"), PrintDocument.blankPage(), untitled = true, importing = importing)
        Screen(null, emptySet()) { PrintEditor(doc, Modifier.fillMaxSize()) }
    }))

    @Test
    fun ofTheExports() = drags(ExportKind.entries.associate { kind -> kind.label to dialog(if (kind.group == "Cutting") PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)) else deck) { it.exporting = kind } })

    /** A soft limit is where a drag goes; what is typed may be larger, never less than the least. */
    @Test
    fun nothingGoesBelowTheLeast() {
        assertEquals(0.05, lineWidthLimits.least(-3.0))
        assertEquals(400.0, lineWidthLimits.least(400.0))
        for (limits in listOf(typeSizeLimits, trackingLimits, leadingLimits)) assertTrue(!limits.soft && limits.fills)
    }

    private companion object {
        /** Numbers that count things, so they have no unit. */
        val COUNTS = setOf("Sides", "Columns", "Rows", "Pages", "Cards", "Copies")

        /** The least that the sizes of a grid and of a custom size take. */
        val LEASTS = setOf(5.0, 10.0)
        val NUMBER = Regex("""-?\d+(\.\d+)?""")
    }
}
