package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Licence

/** The licences of what the program is made with and carries, by the name of each and its file. */
private val licences = listOf(
    "Skia, Skiko and Compose" to "licences/THIRD-PARTY-NOTICES.txt",
    "dav1d" to "licences/dav1d.txt",
    "libavif" to "licences/libavif.txt",
    "Roboto Flex" to "ditto-fonts/RobotoFlex.LICENSE.txt",
    "JetBrains Mono" to "ditto-fonts/JetBrainsMono.LICENSE.txt",
    "Source Code Pro" to "ditto-fonts/SourceCodePro.LICENSE.txt",
    "Bitter" to "print-fonts/OFL-bitter.txt",
    "Caveat" to "print-fonts/OFL-caveat.txt",
    "Playfair Display" to "print-fonts/OFL-playfairdisplay.txt",
    "Roboto" to "print-fonts/OFL-roboto.txt",
    "Names in the font list" to "print-fonts/LICENCES-font-names.txt",
    "ISO Coated v2 (ECI)" to "print-profiles/ISOcoated_v2_eci-LICENSE.txt",
)

/** The licences with their texts, as About shows them. One whose file is not there has an empty text. */
internal suspend fun readLicences(): List<Licence> = licences.map { (name, file) -> Licence(name, beside(file)?.decodeToString().orEmpty().replace("\r", "")) }
