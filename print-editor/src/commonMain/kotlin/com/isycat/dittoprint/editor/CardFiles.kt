package com.isycat.dittoprint.editor

import androidx.compose.runtime.snapshotFlow
import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.cards.CardSheet
import com.isycat.cardstudio.cards.DocumentCommands
import com.isycat.cardstudio.cards.FileQuestions
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.read.CardStudio
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.EditorExtensionHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import toolkit.files.FilePath
import toolkit.files.FileStore

/**
 * The card files of the card makers the program has. A sheet names a picture of one by the card file, which of
 * its cards it is and the layer: `Ember.mtgcard#0 White`. The card maker draws it from the file as it is asked for.
 */
object CardFiles {
    var types: List<CardFileType> = emptyList()

    /** The card files as a file dialog asks for them. */
    val patterns: List<String> get() = types.flatMap { it.extensions }.map { "*.$it" }

    fun typeOf(file: FilePath): CardFileType? = types.firstOrNull { type -> type.extensions.any { it.equals(file.extension, ignoreCase = true) } }

    /** A picture in a card file: the [card] it is of, counted from 0, and the [tag] of its layer. */
    class Held(val file: String, val card: Int, val tag: String)

    private val HELD = Regex("(.*)#(\\d+) (.+)")

    /** The picture of a card file that [source] names; null where it is a picture's own file. */
    fun held(source: String): Held? {
        val (file, card, tag) = HELD.matchEntire(source)?.destructured ?: return null
        return if (typeOf(FilePath.of(file)) == null) null else Held(file, card.toInt(), tag)
    }

    /** The pictures of [card], number [index] in the file a document names [source]. */
    fun pictures(card: Card, source: String, index: Int) = card.layers.map { CardStudio.CardPicture(it.tag, it.widthPx, it.heightPx, "$source#$index ${it.tag}") }

    private class Read(val modified: Long?, val cards: List<Card>)

    /** The files read last, the oldest first. */
    private val read = LinkedHashMap<FilePath, Read>()
    private const val KEPT = 12

    /** One card is drawn at a time: a picture at print size is 44 MB. */
    private val drawing = Mutex()

    /** The cards in [file] as it is now. Throws IllegalArgumentException, saying why, where it is no card. */
    suspend fun cards(files: FileStore, file: FilePath): List<Card> = drawing.withLock { listed(files, file) }

    private suspend fun listed(files: FileStore, file: FilePath): List<Card> {
        val type = requireNotNull(typeOf(file)) { "it is not a card file" }
        val modified = files.modified(file)
        val known = read.remove(file)?.takeIf { modified != null && it.modified == modified } ?: Read(modified, withContext(Dispatchers.Default) { type.cards(files, file) })
        read[file] = known
        if (read.size > KEPT) read.remove(read.keys.first())
        return known.cards
    }

    /** The picture [held] names, of the card file [file]. */
    suspend fun pixels(files: FileStore, file: FilePath, held: Held): Pixels = drawing.withLock {
        val card = requireNotNull(listed(files, file).getOrNull(held.card)) { "${file.name} has no card ${held.card + 1}" }
        val layer = requireNotNull(card.layers.firstOrNull { it.tag == held.tag }) { "${card.name} has no ${held.tag} layer" }
        Pixels(layer.widthPx, layer.heightPx, withContext(Dispatchers.Default) { layer.pixels() })
    }

    /** Gives the card makers what they ask the program for. */
    fun install(host: EditorExtensionHost) {
        host.service(FileQuestions::class) { Questions }
        host.service(DocumentCommands::class) { Commands }
        host.service(CardSheet::class) { Sheet }
    }

    private object Questions : FileQuestions {
        override suspend fun open(title: String, description: String, patterns: List<String>, from: FilePath?, several: Boolean): List<FilePath> =
            listOfNotNull(PrintHost.openFile(title, from, patterns, description))

        override suspend fun save(title: String, description: String, suggested: FilePath, write: suspend (FilePath) -> Unit): FilePath? {
            val downloads = PrintHost.downloads
            val files = PrintHost.documents?.documentContext?.files
            if (downloads == null || files == null) return PrintHost.saveFile(title, suggested, "*.${suggested.extension}", description)?.also { write(it) }
            val directory = files.temporaryDirectory("card")
            val file = directory.resolve(suggested.name)
            try {
                write(file)
                downloads.give(file.name, files.read(file))
            } finally {
                files.delete(file)
                files.delete(directory)
            }
            return file
        }

        override suspend fun directory(title: String, from: FilePath?): FilePath? = PrintHost.chooseDirectory(title, from)
        override val canReveal: Boolean get() = PrintHost.documents?.platform?.hasFileManager != false
        override suspend fun reveal(file: FilePath) = PrintHost.reveal(file)
    }

    private object Commands : DocumentCommands {
        override fun open() {
            PrintHost.documents?.chooseFile()
        }

        override fun save(document: EditorDocument) {
            PrintHost.documents?.save(document)
        }

        override fun saveAs(document: EditorDocument) {
            PrintHost.documents?.saveAs(document)
        }

        override fun close(document: EditorDocument) {
            PrintHost.documents?.close(document)
        }
    }

    /** The sheet that was looked at last, or a new one where none is open. */
    private object Sheet : CardSheet {
        override suspend fun add(file: FilePath) {
            val documents = PrintHost.documents ?: return
            val context = documents.documentContext
            val open = documents.documents.filterIsInstance<PrintDoc>().filter { it.document.kind == DocumentKind.SHEET && it.document.merge == null && it.importing == null }.maxByOrNull { it.seen }
            val sheet = open ?: PrintType.started(context, PrintDocument.sheet())
            if (open == null) documents.show(sheet, PrintType) else documents.show(sheet)
            sheet.addAll(listOf(file))
        }
    }
}

/** What the card maker's file [file] adds to a sheet: a card for each face. Null where it cannot be read, which a notice says. */
internal suspend fun PrintDoc.cardsAdder(file: FilePath): Adder? {
    val cards = try {
        CardFiles.cards(context.files, file)
    } catch (stopped: CancellationException) {
        throw stopped
    } catch (e: Exception) {
        notice = ExportNotice("${file.name} could not be added: ${e.message}.", failed = true)
        return null
    }
    cardTimes[file] = context.files.modified(file)
    val source = sourceOf(file)
    return Adder(file.nameWithoutExtension) { before ->
        val made = ArrayList<String>()
        cards.foldIndexed(before) { index, sheet, card ->
            CardStudio.adding(sheet, card.name.ifBlank { file.nameWithoutExtension }, source, CardFiles.pictures(card, source, index)).also { made += it.second.id }.first
        } to made
    }
}

/** The card file the item [id] was made from, which its card maker can edit; null where it is none. */
fun PrintDoc.cardFile(id: String): String? = document.items.firstOrNull { it.id == id }?.source?.takeIf { CardFiles.typeOf(FilePath.of(it)) != null }

/** Opens the card of the item [id] in its card maker, in a tab. */
fun PrintDoc.editCard(id: String) {
    val source = cardFile(id) ?: return
    context.scope.launch { context.open(pictures.locate(pictures.path(source))) }
}

/** Keeps the cards of the sheet as their files say for as long as it shows: it looks as it comes to the front and as a card open beside it is saved. */
suspend fun PrintDoc.followCards() {
    seen = ++PrintHost.looks
    if (CardFiles.types.isEmpty()) return
    snapshotFlow { PrintHost.documents?.documents.orEmpty().filter { document -> document.file?.let { CardFiles.typeOf(it) } != null }.map { it.file to it.dirty } }.collect { refreshCards() }
}

/** Draws the cards again whose files changed since the sheet last read them, or with [again] those of the item [again] names. */
suspend fun PrintDoc.refreshCards(again: (String) -> Boolean = { false }) {
    for ((source, items) in document.items.filter { cardFile(it.id) != null }.groupBy { it.source!! }) {
        val file = pictures.locate(pictures.path(source))
        val modified = context.files.modified(file) ?: continue
        val known = cardTimes.put(file, modified)
        if (items.none { again(it.id) } && (known == null || known == modified)) continue
        val cards = try {
            CardFiles.cards(context.files, file)
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (e: Exception) {
            notice = ExportNotice("${file.name} could not be read: ${e.message}.", failed = true)
            continue
        }
        val updated = { before: PrintDocument ->
            items.fold(before) { sheet, item ->
                val index = item.images.firstNotNullOfOrNull { CardFiles.held(it.source) }?.card
                val card = index?.let { cards.getOrNull(it) } ?: return@fold sheet
                CardStudio.updating(sheet, item.id, card.name.ifBlank { file.nameWithoutExtension }, CardFiles.pictures(card, source, index))
            }
        }
        // A card that is drawn otherwise but has the same layers changes nothing in the document.
        if (updated(document) != document) edit("Update ${file.nameWithoutExtension}", updated)
        document.items.filter { it.source == source }.flatMap { it.images }.map { it.source }.filter { CardFiles.held(it) != null }.distinct().forEach { pictures.refresh(it) }
    }
}
