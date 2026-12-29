package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.PropertyRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Part
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.launch

/** How one number of the document is read and set from a field. */
class Setter(
    /** The name the sum typed for it is kept under; null where none is kept. */
    val key: String?,
    /** The undo step a change of it makes: "Set bleed". */
    val step: String,
    val value: Double?,
    val limits: Limits? = null,
    val set: (PrintDocument, Double) -> PrintDocument,
)

/** [value], or the least there may be: a soft limit lets a larger number be typed, never one below the least. */
internal fun Limits?.least(value: Double): Double = if (this == null) value else value.coerceAtLeast(min)

/** What a field needs to show [setter]'s number live and keep it as one undo step, with the sum it was typed as. */
class Bound(val onSet: (Double) -> Unit, val onLive: (Double) -> Unit, val sum: String?, val onSum: ((String?) -> Unit)?, val onBack: () -> Unit)

@Composable
fun bind(doc: PrintDoc, setter: Setter): Bound {
    val scope = rememberCoroutineScope()
    return Bound(
        onSet = { value -> doc.finish(setter.step) { setter.set(it, setter.limits.least(value)) } },
        onLive = { value -> doc.live { setter.set(it, setter.limits.least(value)) } },
        sum = setter.key?.let { doc.document.sums[it] },
        onSum = setter.key?.let { key -> { sum ->
            doc.live { it.withSum(key, sum) }
            // The field sets the number next where it changed too, which keeps both as one step. Where only the sum
            // changed nothing follows, and it is kept here once the field is done.
            scope.launch { doc.keep(setter.step) }
        } },
        onBack = doc::back,
    )
}

/** The row of a number that starts at [default], written as [says]: once it differs, the row is marked and goes back to it. */
@Composable
fun DefaultRow(doc: PrintDoc, name: String, setter: Setter, default: Double, says: String, field: @Composable RowScope.(Setter) -> Unit) = PropertyRow(
    name, changed = says.takeIf { setter.value != default },
    onBack = { doc.edit(setter.step) { before -> setter.set(before, default).let { if (setter.key == null) it else it.withSum(setter.key, null) } } },
) { field(setter) }

/** A [DefaultRow] of a length, in millimetres. */
@Composable
fun LengthRow(doc: PrintDoc, name: String, setter: Setter, default: Length) = DefaultRow(doc, name, setter, default.mm, "${mm(default)} mm") { LengthField(doc, name, it) }

/** A length of the document in millimetres, with its unit behind it. */
@Composable
fun RowScope.LengthField(doc: PrintDoc, name: String, setter: Setter, word: String = "", modifier: Modifier = Modifier.weight(1f)) {
    val bound = bind(doc, setter)
    NumberField(
        setter.value, bound.onSet, name, modifier, Measure.Millimetres, bound.onLive, setter.limits, sum = bound.sum, onSum = bound.onSum, word = word,
        onBack = bound.onBack,
    )
}

/** A number of the document that counts things, with minus and plus at its end. */
@Composable
fun RowScope.CountField(doc: PrintDoc, name: String, setter: Setter, unit: Measure? = null) {
    val bound = bind(doc, setter)
    NumberField(
        setter.value, bound.onSet, name, Modifier.weight(1f), unit, bound.onLive, setter.limits, decimals = 0, steppers = true, onBack = bound.onBack,
    )
}

/** Limits of a count, which nothing goes past. */
internal fun counts(least: Int, most: Int) = Limits(least.toDouble(), most.toDouble(), soft = false, fills = false)

/** One of the two numbers of a pair field. */
@Composable
fun part(doc: PrintDoc, setter: Setter): Part {
    val bound = bind(doc, setter)
    return Part(setter.value, bound.onSet, bound.onLive, bound.sum, bound.onSum, setter.limits, onBack = bound.onBack)
}

/** Two numbers along the page's X and Y, each known by its axis's colour, in millimetres. */
@Composable
fun AxisPair(doc: PrintDoc, name: String, x: Setter, y: Setter) = PropertyRow(name) {
    for ((setter, axis, colour) in listOf(Triple(x, "X", Ditto.colors.axisX), Triple(y, "Y", Ditto.colors.axisY))) {
        val bound = bind(doc, setter)
        NumberField(
            setter.value, bound.onSet, "$name $axis", Modifier.weight(1f), Measure.Millimetres, bound.onLive, setter.limits, sum = bound.sum, onSum = bound.onSum, axis = colour,
            onBack = bound.onBack,
        )
    }
}

fun Double.mmLength() = Length(this)

/** A whole number with a thin space between its thousands. */
fun spaced(number: Int): String = number.toString().reversed().chunked(3).joinToString("\u202F").reversed()
