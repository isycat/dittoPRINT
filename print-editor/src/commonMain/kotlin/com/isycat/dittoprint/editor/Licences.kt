package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.DialogKind
import com.isycat.compose.ditto.DialogKinds
import com.isycat.compose.ditto.DialogKindsWidth
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.ListDialogFrame
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.Text
import toolkit.ui.OverWindow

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
    "Names in the font list" to "print-fonts/LICENCES-font-names.txt",
    "ISO Coated v2 (ECI)" to "print-profiles/ISOcoated_v2_eci-LICENSE.txt",
)

/** Whether the licences show, over the window. */
internal object Licences {
    var open: Boolean by mutableStateOf(false)
}

/** The licences of what the program is made with: their names at the left, the text of the chosen one at the right. */
@Composable
internal fun LicencesDialog() {
    var texts by remember { mutableStateOf(emptyMap<String, String>()) }
    var chosen by remember { mutableStateOf(licences.first().first) }
    LaunchedEffect(Unit) {
        texts = licences.mapNotNull { (name, file) -> beside(file)?.let { name to it.decodeToString().replace("\r", "") } }.toMap()
    }
    val close = { Licences.open = false }
    OverWindow {
        ListDialogFrame(
            "Third-party licences", close, Modifier.size(960.dp, 656.dp), DialogKindsWidth, onEnter = close,
            answers = { Row(Modifier.fillMaxWidth(), Arrangement.End) { Button("Close", close) } },
            list = { DialogKinds(licences.map { (name, _) -> DialogKind(name, name, PrintIcons.Page) }, chosen, { chosen = it }) },
        ) {
            key(chosen) {
                ScrollColumn(Modifier.fillMaxSize()) {
                    SelectionContainer {
                        Text(texts[chosen].orEmpty(), Modifier.padding(20.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant, lines = Int.MAX_VALUE)
                    }
                }
            }
        }
    }
}
