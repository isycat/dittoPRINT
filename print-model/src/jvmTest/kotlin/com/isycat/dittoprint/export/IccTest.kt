package com.isycat.dittoprint.export

import java.awt.color.ICC_Profile
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IccTest {
    private val press = IccProfile(File("../print-profiles/ISOcoated_v2_eci.icc").readBytes())

    /** Screen colours and their inks out of 255 on ISO Coated v2, as Little CMS gives them through the perceptual table. */
    private val known = listOf(
        0x000000 to listOf(212, 202, 185, 242), 0xFFFFFF to listOf(0, 0, 0, 0), 0xFF0000 to listOf(1, 247, 237, 2), 0x00FF00 to listOf(174, 2, 213, 0),
        0x0000FF to listOf(245, 207, 1, 0), 0x808080 to listOf(115, 92, 91, 53), 0xBCB1F1 to listOf(93, 89, 2, 0), 0x4B2A86 to listOf(217, 237, 11, 37),
        0xF0C850 to listOf(11, 48, 199, 11), 0x143C1E to listOf(212, 86, 230, 170), 0x5B2A86 to listOf(195, 234, 13, 46), 0x222222 to listOf(185, 161, 153, 179),
    )

    @Test
    fun theBundledProfileNamesItsPress() {
        assertEquals("ISO Coated v2 (ECI)", press.name)
        assertEquals("FOGRA39", press.condition)
    }

    @Test
    fun aColourBecomesTheInksTheProfileGives() {
        for ((rgb, inks) in known) {
            val got = press.cmyk(rgb).map { it * 255 }
            for (ink in 0 until 4) assertTrue(abs(got[ink] - inks[ink]) <= 2.5, "${rgb.toString(16)}: $got, not $inks")
        }
    }

    @Test
    fun aColourTooStrongForThePressIsTold() {
        for (rgb in listOf(0xFF0000, 0x00FF00, 0x0000FF, 0x00FFFF, 0xFF00FF)) assertTrue(press.dulls(rgb), rgb.toString(16))
        // Black, white, greys and colours that print nearly as they look.
        for (rgb in listOf(0x000000, 0xFFFFFF, 0x808080, 0x222222, 0xA04030, 0xF0C0C0, 0x206030, 0x203060)) assertTrue(!press.dulls(rgb), rgb.toString(16))
    }

    @Test
    fun aPictureBecomesTheSameInksAsItsColours() {
        val rgba = ByteArray(known.size * 4)
        known.forEachIndexed { index, (rgb, _) ->
            rgba[index * 4] = (rgb shr 16).toByte()
            rgba[index * 4 + 1] = (rgb shr 8).toByte()
            rgba[index * 4 + 2] = rgb.toByte()
        }
        val got = press.cmyk(rgba, known.size)
        known.forEachIndexed { index, (rgb, inks) ->
            for (ink in 0 until 4) assertTrue(abs((got[index * 4 + ink].toInt() and 0xFF) - inks[ink]) <= 4, "${rgb.toString(16)} ink $ink: ${got[index * 4 + ink].toInt() and 0xFF}, not ${inks[ink]}")
        }
    }

    @Test
    fun theScreenProfileIsOneJavaReadsAsSrgb() {
        val made = ICC_Profile.getInstance(IccProfile.srgb())
        assertEquals(ICC_Profile.CLASS_DISPLAY, made.profileClass)
        val space = java.awt.color.ICC_ColorSpace(made)
        val standard = java.awt.color.ColorSpace.getInstance(java.awt.color.ColorSpace.CS_sRGB)
        for (colour in listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0.2f, 0.6f, 0.9f), floatArrayOf(0.5f, 0.5f, 0.5f))) {
            val ours = space.toCIEXYZ(colour)
            val theirs = standard.toCIEXYZ(colour)
            for (part in 0 until 3) assertEquals(theirs[part], ours[part], 0.01f)
        }
    }

    @Test
    fun aProfileThatIsNoPressIsRefused() {
        assertFailsWith<IllegalArgumentException> { IccProfile(IccProfile.srgb()) }
        assertFailsWith<IllegalArgumentException> { IccProfile(ByteArray(200)) }
    }
}
