package com.isycat.dittoprint.desktop

import com.isycat.dittoprint.eufymake.EufyMakePlugin
import com.isycat.dittoprint.plugin.ExportPlugins
import com.isycat.dittoprint.editor.COMPANY
import com.isycat.dittoprint.editor.PRODUCT
import com.isycat.dittoprint.editor.PrintHost
import com.isycat.dittoprint.editor.SystemClip
import com.isycat.dittoprint.editor.dittoPrint
import com.isycat.dittoprint.editor.dittoPrintModules
import com.isycat.editormodule.frame.runEditor
import com.isycat.dittoprint.editor.PrintPrefs
import toolkit.appshell.FileTypesChoice
import toolkit.appshell.FileTypesOffer
import toolkit.appshell.nativeFileTypesSystem
import toolkit.appshell.nativeLauncherFile
import toolkit.files.Product
import toolkit.shell.FileOpener
import toolkit.shell.FileType
import toolkit.ui.SystemClipboard

private const val VERSION = "0.1.0"

fun main(args: Array<String>) {
    Product.start(PRODUCT, COMPANY)
    val program = dittoPrint(VERSION)
    ExportPlugins.add(EufyMakePlugin)
    PrintHost.clip = object : SystemClip {
        override suspend fun text() = SystemClipboard.text()
        override suspend fun files() = SystemClipboard.files()
        override fun put(text: String) = SystemClipboard.put(text)
    }
    // The offer to open .dittoprint files on a double-click; the preferences turn it off.
    PrintPrefs.canOfferFileTypes = true
    val offer = FileTypesOffer(
        object : FileTypesChoice {
            override var offerFileTypes: Boolean
                get() = PrintPrefs.offerFileTypes
                set(value) = PrintPrefs.chooseOfferFileTypes(value)
        },
        nativeFileTypesSystem(), nativeLauncherFile(),
        object : FileOpener {
            override val id = PRODUCT
            override val name = program.name
            override val fileTypes = listOf(FileType("dittoprint", "dittoPRINT document", "application/x-dittoprint", "com.isycat.dittoprint.document"))
            override val categories = listOf("Graphics", "Publishing")
        },
    )
    runEditor(
        program, args, dittoPrintModules(), makeDocuments = PrintHost::documents,
        fileTypes = offer,
    )
}
