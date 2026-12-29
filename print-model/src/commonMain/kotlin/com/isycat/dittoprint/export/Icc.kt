package com.isycat.dittoprint.export

import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The ICC profile of a press: what cyan, magenta, yellow and black it takes to print a colour. Read from the bytes of an
 * `.icc` file, which are kept as they are for the PDF that names the press. Screen colours are sRGB and are brought into
 * the press's range by the profile's perceptual table.
 */
class IccProfile(val bytes: ByteArray) {
    /** The profile's own name for the press. */
    val name: String

    /** The registered name of the printing condition where the profile is one we know, else "Custom". */
    val condition: String get() = CONDITIONS.firstOrNull { name.contains(it.first, ignoreCase = true) }?.second ?: "Custom"

    /** Colours to inks: perceptual, as is printed, and the nearest colour, which only [dulls] needs. */
    private val toInks: Table
    private val toNearest: Table?
    private val toColour: Table?

    /** Cyan, magenta, yellow and black for every corner of a [LINK] cubed grid of screen colours, made on first use. */
    private val link: FloatArray by lazy { linked() }

    init {
        require(bytes.size > 132 && tag(36) == "acsp") { "The file is not an ICC profile" }
        require(tag(12) == "prtr" && tag(16) == "CMYK" && tag(20) == "Lab ") { "The profile is not one of a CMYK press" }
        toInks = Table(find("B2A0") ?: throw IllegalArgumentException("The profile has no table from colours to inks"), 3, 4)
        toNearest = find("B2A1")?.let { runCatching { Table(it, 3, 4) }.getOrNull() }
        toColour = find("A2B1")?.let { runCatching { Table(it, 4, 3) }.getOrNull() }
        name = find("desc")?.let { at ->
            val length = u32(at + 8)
            bytes.decodeToString(at + 12, (at + 12 + length).coerceAtMost(bytes.size)).trimEnd('\u0000')
        }.orEmpty().ifEmpty { "CMYK press" }
    }

    private fun tag(at: Int) = bytes.decodeToString(at, at + 4)
    private fun u16(at: Int) = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
    private fun u32(at: Int) = (u16(at) shl 16) or u16(at + 2)

    /** Where the tag called [name] starts, or null. */
    private fun find(name: String): Int? {
        for (index in 0 until u32(128)) {
            val at = 132 + index * 12
            if (tag(at) == name) return u32(at + 4)
        }
        return null
    }

    /** The table at [at]: a curve for each value in, a grid of [inputs] sides, and a curve for each of the [outputs] values out. */
    private inner class Table(at: Int, private val inputs: Int, private val outputs: Int) {
        /** Whether its values have 16 bits, else 8. */
        val wide: Boolean
        private val grid: Int
        private val inputSize: Int
        private val outputSize: Int
        private val inputAt: Int
        private val tableAt: Int
        private val outputAt: Int

        init {
            val kind = tag(at)
            require(kind == "mft2" || kind == "mft1") { "The profile's table is of a type that is not read: $kind" }
            require(bytes[at + 8].toInt() == inputs && bytes[at + 9].toInt() == outputs) { "The profile's table is not from $inputs values to $outputs" }
            wide = kind == "mft2"
            grid = bytes[at + 10].toInt() and 0xFF
            inputSize = if (wide) u16(at + 48) else 256
            outputSize = if (wide) u16(at + 50) else 256
            val step = if (wide) 2 else 1
            inputAt = at + if (wide) 52 else 48
            tableAt = inputAt + inputs * inputSize * step
            var corners = 1
            repeat(inputs) { corners *= grid }
            outputAt = tableAt + corners * outputs * step
            require(outputAt + outputs * outputSize * step <= bytes.size) { "The profile's table is cut short" }
        }

        /** The value at [index] of what starts at [at], from 0 to 1. */
        private fun value(at: Int, index: Int) = if (wide) u16(at + index * 2) / 65535.0 else (bytes[at + index].toInt() and 0xFF) / 255.0

        /** A curve of [size] values at [at], read at [x] from 0 to 1. */
        private fun curve(at: Int, size: Int, x: Double): Double {
            val place = x.coerceIn(0.0, 1.0) * (size - 1)
            val low = place.toInt().coerceAtMost(size - 2)
            val part = place - low
            return value(at, low) * (1 - part) + value(at, low + 1) * part
        }

        /** What it has for [from], into [out]: each from 0 to 1. */
        fun read(from: DoubleArray, out: DoubleArray) {
            val step = if (wide) 2 else 1
            val low = IntArray(inputs)
            val part = DoubleArray(inputs)
            for (side in 0 until inputs) {
                val place = curve(inputAt + side * inputSize * step, inputSize, from[side]) * (grid - 1)
                low[side] = place.toInt().coerceAtMost(grid - 2)
                part[side] = place - low[side]
            }
            for (output in 0 until outputs) out[output] = 0.0
            for (corner in 0 until (1 shl inputs)) {
                var weight = 1.0
                var at = 0
                for (side in 0 until inputs) {
                    val upper = (corner shr (inputs - 1 - side)) and 1
                    weight *= if (upper == 1) part[side] else 1 - part[side]
                    at = at * grid + low[side] + upper
                }
                if (weight != 0.0) for (output in 0 until outputs) out[output] += weight * value(tableAt, at * outputs + output)
            }
            for (output in 0 until outputs) out[output] = curve(outputAt + output * outputSize * step, outputSize, out[output])
        }

        /** [lab] as this table counts it: 16 bits count lightness to 0xFF00 and the other two from -128 in steps of 1/256. */
        fun counted(lab: DoubleArray) =
            if (wide) doubleArrayOf(lab[0] / 100 * 65280 / 65535, (lab[1] + 128) * 256 / 65535, (lab[2] + 128) * 256 / 65535) else doubleArrayOf(lab[0] / 100, (lab[1] + 128) / 255, (lab[2] + 128) / 255)

        /** The value [index] of a colour as this table counts it: how red or yellow it is, from -128. */
        fun tone(out: DoubleArray, index: Int) = out[index] * (if (wide) 65535.0 / 256 else 255.0) - 128
    }

    /** The screen colour [red], [green], [blue], each from 0 to 1, as its lightness and how red and yellow it is, under the light a profile measures in. */
    private fun seen(red: Double, green: Double, blue: Double): DoubleArray {
        val r = linear(red)
        val g = linear(green)
        val b = linear(blue)
        val fx = lab((0.4360747 * r + 0.3850649 * g + 0.1430804 * b) / 0.9642)
        val fy = lab(0.2225045 * r + 0.7168786 * g + 0.0606169 * b)
        val fz = lab((0.0139322 * r + 0.0971045 * g + 0.7141733 * b) / 0.8249)
        return doubleArrayOf(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
    }

    /** The inks for the screen colour [red], [green], [blue], each from 0 to 1, into [inks]. */
    private fun inks(red: Double, green: Double, blue: Double, inks: DoubleArray) = toInks.read(toInks.counted(seen(red, green, blue)), inks)

    /**
     * Whether the press can't print the screen colour [rgb] (0xRRGGBB) nearly as strong as it is on screen: the nearest it
     * can print is [DULLER] or more away in hue and strength. False where the profile has no tables to tell.
     */
    fun dulls(rgb: Int): Boolean {
        val nearest = toNearest ?: return false
        val colour = toColour ?: return false
        val wanted = seen(((rgb shr 16) and 0xFF) / 255.0, ((rgb shr 8) and 0xFF) / 255.0, (rgb and 0xFF) / 255.0)
        val inks = DoubleArray(4).also { nearest.read(nearest.counted(wanted), it) }
        val got = DoubleArray(3).also { colour.read(inks, it) }
        return hypot(colour.tone(got, 1) - wanted[1], colour.tone(got, 2) - wanted[2]) >= DULLER
    }

    /** The inks for the screen colour [rgb] (0xRRGGBB): cyan, magenta, yellow and black, each from 0 to 1. */
    fun cmyk(rgb: Int): DoubleArray = DoubleArray(4).also {
        inks(((rgb shr 16) and 0xFF) / 255.0, ((rgb shr 8) and 0xFF) / 255.0, (rgb and 0xFF) / 255.0, it)
    }

    private fun linked(): FloatArray {
        val out = FloatArray(LINK * LINK * LINK * 4)
        val inks = DoubleArray(4)
        var at = 0
        for (r in 0 until LINK) for (g in 0 until LINK) for (b in 0 until LINK) {
            inks(r / (LINK - 1.0), g / (LINK - 1.0), b / (LINK - 1.0), inks)
            for (ink in 0 until 4) out[at++] = inks[ink].toFloat()
        }
        return out
    }

    /**
     * The pixels of [rgba] (four bytes each, the fourth not read) as cyan, magenta, yellow and black, four bytes each.
     * Read between the corners of a grid of colours, which is what makes a large picture quick.
     */
    fun cmyk(rgba: ByteArray, count: Int): ByteArray {
        val out = ByteArray(count * 4)
        val link = link
        var last = -1
        for (index in 0 until count) {
            val at = index * 4
            val r = rgba[at].toInt() and 0xFF
            val g = rgba[at + 1].toInt() and 0xFF
            val b = rgba[at + 2].toInt() and 0xFF
            val rgb = (r shl 16) or (g shl 8) or b
            if (rgb == last) {
                out.copyInto(out, at, at - 4, at)
                continue
            }
            last = rgb
            val pr = r * (LINK - 1) / 255f
            val pg = g * (LINK - 1) / 255f
            val pb = b * (LINK - 1) / 255f
            val r0 = pr.toInt().coerceAtMost(LINK - 2)
            val g0 = pg.toInt().coerceAtMost(LINK - 2)
            val b0 = pb.toInt().coerceAtMost(LINK - 2)
            val dr = pr - r0
            val dg = pg - g0
            val db = pb - b0
            val base = ((r0 * LINK + g0) * LINK + b0) * 4
            val stepR = LINK * LINK * 4
            val stepG = LINK * 4
            val stepB = 4
            // The cube between eight corners is cut into six parts that all hold its dark and its light corner.
            val first: Int
            val second: Int
            val w1: Float
            val w2: Float
            val w3: Float
            if (dr >= dg) {
                if (dg >= db) { first = stepR; second = stepR + stepG; w1 = dr; w2 = dg; w3 = db }
                else if (dr >= db) { first = stepR; second = stepR + stepB; w1 = dr; w2 = db; w3 = dg }
                else { first = stepB; second = stepB + stepR; w1 = db; w2 = dr; w3 = dg }
            } else {
                if (dr >= db) { first = stepG; second = stepG + stepR; w1 = dg; w2 = dr; w3 = db }
                else if (dg >= db) { first = stepG; second = stepG + stepB; w1 = dg; w2 = db; w3 = dr }
                else { first = stepB; second = stepB + stepG; w1 = db; w2 = dg; w3 = dr }
            }
            val far = stepR + stepG + stepB
            for (ink in 0 until 4) {
                val value = link[base + ink] * (1 - w1) + link[base + first + ink] * (w1 - w2) + link[base + second + ink] * (w2 - w3) + link[base + far + ink] * w3
                out[at + ink] = (value * 255).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    companion object {
        /** How many corners along each side the grid for pictures has. */
        private const val LINK = 49

        /** From here on a colour is plainly duller in print. 2 is just seen side by side. */
        private const val DULLER = 10.0

        private val CONDITIONS = listOf(
            "ISO Coated v2" to "FOGRA39", "PSO Coated v3" to "FOGRA51", "GRACoL2006" to "CGATS TR 006", "SWOP2006_Coated3" to "CGATS TR 003",
        )

        private fun linear(value: Double) = if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        private fun lab(value: Double) = if (value > 216.0 / 24389) cbrt(value) else (24389.0 / 27 * value + 16) / 116

        /**
         * A profile of sRGB, the colours of the screen, for a PDF that must say what its red, green and blue mean.
         * Made here from the numbers of the standard, so it is no one's file.
         */
        fun srgb(): ByteArray {
            val tags = ArrayList<Pair<String, ByteArray>>()
            fun body(kind: String, fill: Bytes.() -> Unit) = Bytes().apply {
                text(kind)
                int(0)
                fill()
                while (size % 4 != 0) byte(0)
            }.toByteArray()
            fun fixed(value: Double) = (value * 65536).roundToInt()
            fun xyz(x: Double, y: Double, z: Double) = body("XYZ ") { int(fixed(x)); int(fixed(y)); int(fixed(z)) }
            val named = "sRGB IEC61966-2.1"
            tags += "desc" to body("desc") {
                int(named.length + 1)
                text(named)
                byte(0)
                // No name in other writing: its two empty forms, as the kind of tag lays them out.
                repeat(4 + 4 + 2 + 1 + 67) { byte(0) }
            }
            tags += "cprt" to body("text") { text("No copyright, use freely"); byte(0) }
            tags += "wtpt" to xyz(0.9642, 1.0, 0.8249)
            tags += "rXYZ" to xyz(0.4360747, 0.2225045, 0.0139322)
            tags += "gXYZ" to xyz(0.3850649, 0.7168786, 0.0971045)
            tags += "bXYZ" to xyz(0.1430804, 0.0606169, 0.7141733)
            val curve = body("curv") {
                int(CURVE)
                for (index in 0 until CURVE) short((linear(index / (CURVE - 1.0)) * 65535).roundToInt())
            }
            tags += "rTRC" to curve
            tags += "gTRC" to curve
            tags += "bTRC" to curve
            val out = Bytes()
            // The three curves are one stretch of the file, named three times.
            val bodies = tags.map { it.second }.distinct()
            val starts = HashMap<ByteArray, Int>()
            var at = 128 + 4 + tags.size * 12
            for (one in bodies) {
                starts[one] = at
                at += one.size
            }
            out.int(at)
            out.int(0)
            out.int(0x02100000)
            out.text("mntrRGB XYZ ")
            // Made on no day in particular: the first of 2000.
            out.short(2000); out.short(1); out.short(1); out.short(0); out.short(0); out.short(0)
            out.text("acsp")
            repeat(6) { out.int(0) }
            out.int(0)
            out.int(fixed(0.9642)); out.int(fixed(1.0)); out.int(fixed(0.8249))
            repeat(48 / 4) { out.int(0) }
            out.int(tags.size)
            for ((name, one) in tags) {
                out.text(name)
                out.int(starts.getValue(one))
                out.int(one.size)
            }
            for (one in bodies) out.bytes(one)
            return out.toByteArray()
        }

        private const val CURVE = 1024
    }
}
