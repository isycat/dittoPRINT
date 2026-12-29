package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.Text
import toolkit.appshell.PreferencesPage

/** The licences of what the program is made with and carries, by the name of each and its file. */
internal val licences = listOf(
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
    "ISO Coated v2 (ECI)" to "print-profiles/ISOcoated_v2_eci-LICENSE.txt",
)

/** The Licences page of Preferences. */
internal fun licencesPage() = PreferencesPage("Licences", toolkit.ui.Icons.Info, "The licences of what dittoPRINT is made with") { Licences(it) }

@Composable
private fun Licences(modifier: Modifier) {
    var texts by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    LaunchedEffect(Unit) {
        texts = licences.mapNotNull { (name, file) -> beside(file)?.let { name to it.decodeToString().replace("\r", "") } }
    }
    ScrollColumn(modifier) {
        SelectionContainer {
            Column(Modifier.widthIn(max = 760.dp).padding(horizontal = 28.dp, vertical = 8.dp)) {
                for ((name, text) in texts) {
                    Text(name, Modifier.padding(top = 16.dp, bottom = 8.dp), Ditto.type.title, Ditto.colors.onSurface)
                    Text(text, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = Int.MAX_VALUE)
                }
            }
        }
    }
}
