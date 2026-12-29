package com.isycat.dittoprint.desktop

import com.isycat.cardstudio.modules.loader.loadModules
import com.isycat.dittoprint.editor.COMPANY
import com.isycat.dittoprint.editor.PRODUCT
import com.isycat.dittoprint.editor.PrintHost
import com.isycat.dittoprint.editor.ProgramIcon
import com.isycat.dittoprint.editor.SystemClip
import com.isycat.dittoprint.editor.dittoPrint
import com.isycat.dittoprint.editor.dittoPrintModules
import com.isycat.editormodule.frame.runEditor
import com.isycat.dittoprint.editor.PrintPrefs
import com.isycat.dittoprint.plugin.loading.Plugins
import kotlinx.coroutines.runBlocking
import toolkit.appshell.FileTypesChoice
import toolkit.appshell.FileTypesOffer
import toolkit.appshell.nativeFileTypesSystem
import toolkit.appshell.nativeLauncherFile
import toolkit.files.FilePath
import toolkit.files.Product
import toolkit.files.programDirectory
import toolkit.shell.FileOpener
import toolkit.shell.FileType
import toolkit.ui.SystemClipboard

private const val VERSION = "0.1.0"

fun main(args: Array<String>) {
    Product.start(PRODUCT, COMPANY)
    val fonts = readyFiles()
    val program = dittoPrint(VERSION)
    val plugins = runBlocking {
        Plugins.of { failed ->
            // Those in `plugins` beside the program, each a directory with a library `module` in it.
            val directory = programDirectory()?.resolve("plugins") ?: return@of emptyList()
            loadModules(directory, fonts) { library, why -> failed(library.parent?.name ?: library.text, why) }
        }
    }
    PrintHost.unloaded = plugins.failed
    PrintHost.clip = object : SystemClip {
        override suspend fun text() = SystemClipboard.text()
        override suspend fun files() = SystemClipboard.files()
        override suspend fun picture() = SystemClipboard.picture()
        override fun put(text: String) = SystemClipboard.put(text)
    }
    PrintHost.pasted = Product.home().resolve("pasted")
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
        program, args, dittoPrintModules(plugins.modules, plugins.cards), icon = ProgramIcon.Tile, titleBarIcon = ProgramIcon.Mark,
        makeDocuments = PrintHost::documents, fileTypes = offer,
    )
}

/** Readies the files the program carries, before anything is drawn: the directory with the interface's fonts, for plugins. */
internal expect fun readyFiles(): FilePath?
