package com.isycat.dittoprint.eufymake.library

import com.isycat.cardstudio.modules.Link
import com.isycat.dittoprint.eufymake.EufyMakePlugin
import com.isycat.dittoprint.plugin.link.ExportJobCodec
import com.isycat.dittoprint.plugin.link.ExportPluginCodec
import com.isycat.dittoprint.plugin.link.served
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.extension.EditorExtensionHost
import com.isycat.editormodule.extension.EditorModuleApi

/** The plugin as an editor module: it opens no files, it only exports. */
internal object EufyMakeModule : EditorExtension {
    override val id = "dittoprint.eufymake"
    override val name = "eufyMake"
    override val apiVersion = EditorModuleApi.VERSION

    override fun install(host: EditorExtensionHost) = Unit
}

/** Offers the program at the other end of [link] the export. */
internal fun offerExport(link: Link) = link.provide(ExportPluginCodec, served(EufyMakePlugin, link.service(ExportJobCodec)))
