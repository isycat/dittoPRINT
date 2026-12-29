package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintFormat
import com.isycat.dittoprint.read.CardStudio
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.extension.EditorExtensionHost
import com.isycat.editormodule.extension.EditorModuleApi
import com.isycat.editormodule.extension.FileDocumentType
import toolkit.files.FilePath

/** Print documents in the editor host: pages, sheets of cards, labels and stickers, and kirigami. */
class PrintModule(private val cards: List<com.isycat.cardstudio.cards.CardFileType> = emptyList()) : EditorExtension {
    override val id = "dittoprint"
    override val name = "dittoPRINT"
    override val apiVersion = EditorModuleApi.VERSION

    override fun install(host: EditorExtensionHost) {
        host.files(PrintType)
        host.keys(listOf(START_KEY, EXPORT_KEY))
        CardFiles.types = cards
        CardFiles.install(host)
    }
}

object PrintType : FileDocumentType {
    override val id = "dittoprint.document"
    override val name = "print documents"
    override val icon = toolkit.ui.Icons.File
    override val extensions = listOf(PrintFormat.EXTENSION)
    override val imports = DRAWINGS + CardStudio.PROJECTS + CardStudio.CARDS

    private val untitled get() = FilePath.of("Untitled.${PrintFormat.EXTENSION}")

    override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument = when (file.extension.lowercase()) {
        in DRAWINGS -> openedDrawing(context, file)
        in CardStudio.PROJECTS + CardStudio.CARDS -> openedFromCardStudio(context, file)
        else -> PrintDoc(context, file, PrintFormat.read(context.files.read(file).decodeToString()), untitled = false)
    }

    override fun new(context: DocumentContext): EditorDocument = started(context, PrintDocument.blankPage())

    /** A new document that begins as [document]. */
    fun started(context: DocumentContext, document: PrintDocument): PrintDoc = PrintDoc(context, untitled, document, untitled = true)

    override suspend fun recover(context: DocumentContext, copy: FilePath, file: FilePath?): EditorDocument =
        PrintDoc(context, file ?: copy.sibling("Recovered.${PrintFormat.EXTENSION}"), PrintFormat.read(context.files.read(copy).decodeToString()), untitled = true)
}
