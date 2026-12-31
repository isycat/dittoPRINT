package com.isycat.dittoprint.desktop

import com.isycat.cardstudio.modules.loader.loadModule
import com.isycat.dittoprint.editor.COMPANY
import com.isycat.dittoprint.editor.PRODUCT
import com.isycat.dittoprint.editor.PrintHost
import com.isycat.dittoprint.editor.ProgramIcon
import com.isycat.dittoprint.editor.SystemClip
import com.isycat.dittoprint.editor.UPDATES
import com.isycat.dittoprint.editor.VERSION
import com.isycat.dittoprint.editor.dittoPrint
import com.isycat.dittoprint.editor.dittoPrintModules
import com.isycat.dittoprint.editor.ViewGround
import com.isycat.dittoprint.editor.viewGround
import com.isycat.editormodule.frame.runEditor
import com.isycat.dittoprint.editor.PluginChoices
import com.isycat.dittoprint.editor.PluginDirectory
import com.isycat.dittoprint.editor.PluginList
import com.isycat.dittoprint.editor.PrintPrefs
import com.isycat.dittoprint.plugin.loading.Plugins
import kotlinx.coroutines.runBlocking
import toolkit.appshell.FileTypesChoice
import toolkit.appshell.FileTypesOffer
import toolkit.appshell.nativeFileTypesSystem
import toolkit.appshell.nativeLauncherFile
import toolkit.files.FilePath
import toolkit.files.NativeFileStore
import toolkit.files.Preferences
import toolkit.files.Product
import toolkit.files.programDirectory
import toolkit.libraries.NativeLibraries
import toolkit.shell.FileOpener
import toolkit.shell.FileType
import toolkit.shell.Outside
import toolkit.ui.SystemClipboard
import toolkit.updates.Updater
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds

fun main(args: Array<String>) {
    Product.start(PRODUCT, COMPANY)
    val fonts = readyFiles()
    val program = dittoPrint(VERSION, updates = UPDATES)
    // Before the plugins and the preferences: a trial run of a new version ends here, and a version that ends while it
    // loads its plugins is counted. runEditor counts each start again, so one that did not get going is replaced by the
    // version before it at the second start.
    Updater(UPDATES, program.id).start(args.toList(), settles = null)
    val plugins = runBlocking {
        // Where runEditor keeps the program's preferences, read here before it starts.
        val choices = PluginChoices(Preferences(Product.home().resolve(program.id).resolve("preferences")))
        // Those in `plugins` beside the program, each a directory with a library `module` in it.
        val directory = programDirectory()?.let { PluginDirectory(it.resolve("plugins"), NativeLibraries.fileName("module"), NativeFileStore(EmptyCoroutineContext)) }
        directory?.deleteRemoved(choices)
        Plugins.of(directory?.names().orEmpty().filter { it !in choices.removed }, choices.off, 20.seconds) { loadModule(checkNotNull(directory).libraryOf(it), fonts) }
            .also { PrintHost.plugins = PluginList(it.installed, choices, directory) }
    }
    ViewGround.pictured = true
    plugins.modules.forEach { module -> module.background = { it.viewGround() } }
    PrintHost.clip = object : SystemClip {
        override suspend fun text() = SystemClipboard.text()
        override suspend fun files() = SystemClipboard.files()
        override suspend fun picture() = SystemClipboard.picture()
        override fun put(text: String) = SystemClipboard.put(text)
    }
    PrintHost.opens = { file, failed -> Outside.open(file) { failed() } }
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
