package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable

/**
 * A size as the person set it: its value, and the sum it was typed as where it was one ("20 + 4"). The field shows the
 * sum again when it is pressed.
 */
@Serializable
data class Measure(val value: Length, val sum: String? = null) {
    companion object {
        fun mm(value: Double, sum: String? = null) = Measure(Length(value), sum)
    }
}
