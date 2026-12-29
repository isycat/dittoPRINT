package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.PrintFormat
import com.isycat.dittoprint.read.CardStudio
import com.isycat.editormodule.extension.DocumentContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toolkit.files.FilePath

/** The card files that go on a sheet, as a file dialog asks for them. */
val CARD_FILES: List<String> get() = CardStudio.CARDS.map { "*.$it" } + CardFiles.patterns

/** The cardSTUDIO project or card in [file] as a new card sheet beside it. The file itself is never written over. */
internal suspend fun openedFromCardStudio(context: DocumentContext, file: FilePath): PrintDoc {
    val text = context.files.read(file).decodeToString()
    val opened = if (file.extension.lowercase() in CardStudio.CARDS) CardStudio.card(text, file.name) else CardStudio.project(text)
    val made = file.sibling("${file.nameWithoutExtension}.${PrintFormat.EXTENSION}")
    return PrintDoc(context, made, opened, untitled = true, folder = file.parent)
}

/** What the card file [file] adds to a sheet: a cardSTUDIO card with its layers and its own size, or a card maker's cards. Null where it cannot be read, which a notice says. */
internal suspend fun PrintDoc.cardAdder(file: FilePath): Adder? {
    if (file.extension.lowercase() !in CardStudio.CARDS) return cardsAdder(file)
    val source = sourceOf(file)
    val text = runCatching { context.files.read(file).decodeToString() }.getOrElse {
        notice = ExportNotice("${file.name} could not be read.", failed = true)
        return null
    }
    val short = try {
        withContext(Dispatchers.Default) { CardStudio.readCard(text) }
    } catch (e: IllegalArgumentException) {
        notice = ExportNotice("${file.name} could not be added: ${e.message}.", failed = true)
        return null
    }
    return Adder(file.nameWithoutExtension) { before -> short.addTo(before, source).let { it.first to listOf(it.second.id) } }
}
