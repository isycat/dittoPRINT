package com.isycat.dittoprint.model

/** A length on paper. Kept in millimetres. */
@kotlinx.serialization.Serializable
@kotlin.jvm.JvmInline
value class Length(val mm: Double) : Comparable<Length> {
    val points: Double get() = mm * POINTS_PER_MM
    val inches: Double get() = mm / MM_PER_INCH

    operator fun plus(other: Length) = Length(mm + other.mm)
    operator fun minus(other: Length) = Length(mm - other.mm)
    operator fun times(factor: Double) = Length(mm * factor)
    operator fun div(divisor: Double) = Length(mm / divisor)
    operator fun unaryMinus() = Length(-mm)
    override fun compareTo(other: Length) = mm.compareTo(other.mm)

    companion object {
        const val MM_PER_INCH = 25.4
        const val POINTS_PER_MM = 72.0 / MM_PER_INCH
        val ZERO = Length(0.0)
        fun points(points: Double) = Length(points / POINTS_PER_MM)
        fun inches(inches: Double) = Length(inches * MM_PER_INCH)
    }
}

val Double.mm: Length get() = Length(this)
val Int.mm: Length get() = Length(toDouble())
