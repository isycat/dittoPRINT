@file:OptIn(ExperimentalComposeUiApi::class)

package com.isycat.dittoprint.web

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.isycat.dittoprint.editor.BrowserClip
import com.isycat.dittoprint.editor.BrowserDirectory
import com.isycat.dittoprint.editor.BrowserDownloads
import com.isycat.dittoprint.editor.COMPANY
import com.isycat.dittoprint.editor.PRODUCT
import com.isycat.dittoprint.editor.PluginChoices
import com.isycat.dittoprint.editor.PluginList
import com.isycat.dittoprint.editor.PrintHost
import com.isycat.dittoprint.editor.ProgramIcon
import com.isycat.dittoprint.editor.VERSION
import com.isycat.dittoprint.editor.dittoPrint
import com.isycat.dittoprint.editor.dittoPrintModules
import com.isycat.editormodule.frame.BrowserEditor
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import toolkit.files.Preferences
import toolkit.files.Product
import toolkit.ui.LocalPopupPlaces
import toolkit.ui.PopupPlaces
import toolkit.ui.host.IdlePrefetched

/** dittoPRINT in the page. Its files are the origin's own. */
fun main() {
    Product.start(PRODUCT, COMPANY)
    PrintHost.downloads = BrowserDownloads
    PrintHost.clip = BrowserClip
    PrintHost.pasted = FilePath.of("/pasted")
    BrowserClip.listen()
    val ui = CoroutineScope(Dispatchers.Main)
    ui.launch {
        val choices = PluginChoices(Preferences.shared())
        val plugins = pagePlugins(choices.off)
        PrintHost.plugins = PluginList(plugins.installed, choices)
        val program = dittoPrint(VERSION, BrowserDirectory::menu) { BrowserDirectory.Shown() }
        val modules = dittoPrintModules(plugins.modules, plugins.cards)
        ComposeViewport(checkNotNull(document.body) { "the page has no body to draw in" }) {
            // A plugin's documents are elements over the page's canvas, which are hidden where a popup is over them.
            CompositionLocalProvider(LocalPopupPlaces provides remember { PopupPlaces() }) {
                IdlePrefetched(ui) { BrowserEditor(program, modules, makeDocuments = PrintHost::documents, titleBarIcon = ProgramIcon.Mark) }
            }
        }
    }
}
