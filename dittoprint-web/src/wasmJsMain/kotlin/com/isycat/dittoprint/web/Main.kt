package com.isycat.dittoprint.web

import com.isycat.dittoprint.eufymake.EufyMakePlugin
import com.isycat.dittoprint.plugin.ExportPlugins
import com.isycat.dittoprint.editor.BrowserClip
import com.isycat.dittoprint.editor.BrowserDirectory
import com.isycat.dittoprint.editor.BrowserDownloads
import com.isycat.dittoprint.editor.PrintHost
import com.isycat.dittoprint.editor.dittoPrint
import com.isycat.dittoprint.editor.dittoPrintModules
import com.isycat.editormodule.frame.runBrowserEditor

/** dittoPRINT in the page. Its files are the origin's own. */
fun main() {
    ExportPlugins.add(EufyMakePlugin)
    PrintHost.downloads = BrowserDownloads
    PrintHost.clip = BrowserClip
    BrowserClip.listen()
    runBrowserEditor(dittoPrint("0.1.0", BrowserDirectory::menu) { BrowserDirectory.Shown() }, dittoPrintModules(), makeDocuments = PrintHost::documents)
}
