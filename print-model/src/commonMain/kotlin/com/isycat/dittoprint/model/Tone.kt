package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable

/**
 * How the pictures on a layer of a sheet print: how opaque they are, whether their tones become dots and how large the
 * dots are, and how high white stands on a depth layer. Set for a layer, and for one picture on it, where what is null
 * follows the layer. What neither sets is as [applied] says.
 */
@Serializable
data class LayerSettings(
    /** From 0 to 1. */
    val opacity: Double? = null,
    val dither: Boolean? = null,
    val dot: Length? = null,
    val height: Length? = null,
) {
    /** These settings, with what they leave open as [base] has it. */
    infix fun over(base: LayerSettings?): LayerSettings =
        if (base == null) this else LayerSettings(opacity ?: base.opacity, dither ?: base.dither, dot ?: base.dot, height ?: base.height)

    fun applied(role: LayerRole) = AppliedSettings(
        (opacity ?: 1.0).coerceIn(0.0, 1.0),
        // White ink prints solid, so its tones have to be dots.
        dither ?: (role == LayerRole.WHITE), maxOf(dot ?: DOT, LEAST_DOT), height ?: HEIGHT,
    )

    fun orNull(): LayerSettings? = takeIf { it != NONE }

    companion object {
        val NONE = LayerSettings()

        /** Fine enough to read as a tone at arm's length, and coarse enough for ink to hold each dot. */
        val DOT = Length(0.1)
        val LEAST_DOT = Length(0.02)
        val HEIGHT = Length(0.3)
    }
}

/** [LayerSettings] with nothing left open. */
data class AppliedSettings(val opacity: Double, val dither: Boolean, val dot: Length, val height: Length)

/** What is done to a picture at its printed size: its cover times [opacity], its colour times [brightness], then dots of the size [dot] where that is set. */
data class Tone(val opacity: Double = 1.0, val dot: Length? = null, val brightness: Double = 1.0) {
    companion object {
        val NONE = Tone()
    }
}

/** How the picture [image] prints, with its layer's settings where it has none of its own. */
fun PrintDocument.applied(image: LayerImage): AppliedSettings {
    val layer = layer(image.layer)
    return ((image.settings ?: LayerSettings.NONE) over layer?.settings).applied(layer?.role ?: LayerRole.COLOR)
}

/** The height that white stands for on the document's depth layers: the greatest of their pictures'. Null without one. */
val PrintDocument.depth: Length?
    get() {
        val depths = layers.filter { it.role == LayerRole.DEPTH }.mapTo(HashSet()) { it.id }
        return items.flatMap { it.images }.filter { it.layer in depths }.maxOfOrNull { applied(it).height }
    }

/** What is done to [image] as it prints. A depth picture that is lower than [depth] is darker by as much. */
fun PrintDocument.tone(image: LayerImage, depth: Length? = this.depth): Tone {
    val applied = applied(image)
    val low = layer(image.layer)?.role == LayerRole.DEPTH && depth != null && depth.mm > 0
    return Tone(applied.opacity, applied.dot.takeIf { applied.dither }, if (low) (applied.height.mm / depth!!.mm).coerceIn(0.0, 1.0) else 1.0)
}
