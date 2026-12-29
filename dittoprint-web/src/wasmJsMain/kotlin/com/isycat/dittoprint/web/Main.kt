package com.isycat.dittoprint.web

import com.isycat.dittoprint.eufymake.EufyMakePlugin
import com.isycat.dittoprint.plugin.ExportPlugins
import com.isycat.dittoprint.editor.PrintHost
import com.isycat.dittoprint.editor.dittoPrint
import com.isycat.dittoprint.editor.dittoPrintModules
import com.isycat.editormodule.frame.runBrowserEditor

/** dittoPRINT in the page. Its files are the origin's own. */
fun main() {
    ExportPlugins.add(EufyMakePlugin)
    runBrowserEditor(dittoPrint("0.1.0"), dittoPrintModules(), makeDocuments = PrintHost::documents)
}
