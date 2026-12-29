package com.isycat.dittoprint.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.isycat.dittoprint.export.FontFile
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.read.inflated
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One style of a family: the file a PDF embeds and the font the page is drawn with. */
class Face(val family: String, val weight: Int, val italic: Boolean, val file: FontFile, val font: Font)

/** One style of a family by its weight and slant, and where its file is. */
class FaceInfo(val weight: Int, val italic: Boolean, val address: String)

/** A family of fonts by its name, as the font list shows it. [bundled] ones are carried by the program; the others are fetched from Google Fonts when first used. */
class FamilyInfo(val name: String, val kind: String, val faces: List<FaceInfo>, val bundled: Boolean) {
    val weights: List<Int> get() = faces.map { it.weight }.distinct().sorted()
    val italics: Boolean get() = faces.any { it.italic }

    /** The style nearest to [weight] and [italic]: the slant first, then the weight. */
    fun nearest(weight: Int, italic: Boolean): FaceInfo? = faces.minByOrNull { abs(it.weight - weight) + if (it.italic == italic) 0 else 10_000 }
}

/** The bytes of the file at [path] among those the program carries beside itself; null where it is not there. */
internal expect suspend fun beside(path: String): ByteArray?

/** The bytes of the file [file] of the directory `print-fonts`. */
internal suspend fun bundledFont(file: String): ByteArray? = beside("print-fonts/$file")

/** What [address] on the web answers, or null where it does not. */
internal expect suspend fun fetched(address: String): ByteArray?

/** A font file fetched before and kept under [name] with the program, or null. */
internal expect suspend fun keptFont(name: String): ByteArray?

internal expect suspend fun keepFont(name: String, bytes: ByteArray)

/** The names of the font files kept with the program. */
internal expect suspend fun keptFonts(): List<String>

/** Where fonts are read from and kept. */
internal interface FontFiles {
    /** The file [file] of the directory `print-fonts` that the program carries. */
    suspend fun bundled(file: String): ByteArray?
    suspend fun fetched(address: String): ByteArray?
    suspend fun kept(name: String): ByteArray?
    suspend fun keep(name: String, bytes: ByteArray)
    suspend fun keptNames(): List<String>

    object Program : FontFiles {
        override suspend fun bundled(file: String) = bundledFont(file)
        override suspend fun fetched(address: String) = com.isycat.dittoprint.editor.fetched(address)
        override suspend fun kept(name: String) = keptFont(name)
        override suspend fun keep(name: String, bytes: ByteArray) = keepFont(name, bytes)
        override suspend fun keptNames() = keptFonts()
    }
}

/** The fonts documents are set in. The same files draw the page and go into a PDF, so both show the same letters. */
object PrintFonts : FontShelf(FontFiles.Program, { PrintPrefs.onlineFonts }) {
    const val DEFAULT = "Bitter"
}

/** The small fonts of `print-fonts/font-names.bin`, each with the letters of one family's name. tools/font-names.py writes them. */
internal class NameFonts(private val bytes: ByteArray) {
    private val starts = HashMap<String, Int>()
    private val made = HashMap<String, FontFamily>()

    init {
        var end = 1
        while (bytes[end - 1] != LINE || bytes[end] != LINE) end++
        var at = end + 1
        for (line in bytes.decodeToString(0, end - 1).split('\n')) {
            val (name, length) = line.split('\t')
            starts[name] = at
            at += length.toInt()
        }
    }

    /** What [family]'s name is drawn with, or null where the file has nothing for it. */
    operator fun get(family: String): FontFamily? {
        val start = starts[family] ?: return null
        return made.getOrPut(family) { FontFamily(androidx.compose.ui.text.platform.Font("name of $family", { inflated(bytes, start) })) }
    }

    private companion object {
        const val LINE = '\n'.code.toByte()
    }
}

/** Fonts by their family: those of [files] the program carries, those kept since an earlier download, and, where [online] says so, all of Google Fonts. */
open class FontShelf internal constructor(private val files: FontFiles, private val online: () -> Boolean) {
    private companion object {
        const val FILES = "https://fonts.gstatic.com/s/"
    }

    /** The families dittoPRINT carries, all under the SIL Open Font License. */
    private val carried = listOf("Bitter" to "Serif", "Roboto" to "Sans serif", "Playfair Display" to "Serif", "Caveat" to "Handwriting", "JetBrains Mono" to "Monospace").map { (name, kind) ->
        val slants = if (name == "Caveat") listOf(false) else listOf(false, true)
        FamilyInfo(name, kind, listOf(400, 700).flatMap { weight -> slants.map { FaceInfo(weight, it, name.replace(" ", "") + "-" + weight + (if (it) "i" else "") + ".ttf") } }, bundled = true)
    }

    /** Every family that can be chosen, by name: the carried ones, then all of Google Fonts once its list is read. */
    var families: List<FamilyInfo> by mutableStateOf(carried)
        private set
    private var byName: Map<String, FamilyInfo> = carried.associateBy { it.name }

    private var faces by mutableStateOf(emptyMap<String, List<Face>>())

    /** The styles being read or already asked for, by family, weight and slant, so each is read once. */
    private val asked = HashMap<String, Deferred<Face?>>()

    /** The families a read failed for: offline, or a name no list has. */
    var missing: Set<String> by mutableStateOf(emptySet())
        private set

    /** The styles text asked for that are not kept, as nothing is fetched while online fonts are off. */
    private var absent: Set<String> by mutableStateOf(emptySet())

    /** The families fetched before that were kept with the program. */
    private var kept: Set<String> by mutableStateOf(emptySet())

    /** Whether everything the font list first shows is read. The list is not opened before, so no row of it changes. */
    var ready: Boolean by mutableStateOf(false)
        private set

    private var names: NameFonts? by mutableStateOf(null)
    private var namesRead: Boolean by mutableStateOf(false)
    private var namesAsked: Deferred<Unit>? = null

    /** What each carried family's name is drawn with. */
    private var carriedNames: Map<String, FontFamily> by mutableStateOf(emptyMap())

    /** What [family]'s name is drawn with in the list; null for the interface's font. It stays the same once the list shows [family]. */
    fun nameFont(family: String): FontFamily? = carriedNames[family] ?: names?.get(family)

    /** The families the list has: without online fonts those that need no download, and online ones once their names can be drawn. */
    val listed: List<FamilyInfo> get() = if (online() && namesRead) families else families.filter { offline(it.name) }

    /** Reads what the names of families the program does not carry are drawn with. */
    fun wantNames() {
        scope?.let { readNames(it) }
    }

    private fun readNames(scope: CoroutineScope): Deferred<Unit> = namesAsked ?: scope.async {
        names = files.bundled("font-names.bin")?.let { bytes -> runCatching { NameFonts(bytes) }.getOrNull() }
        namesRead = true
    }.also { namesAsked = it }

    /** Whether [family] can be used without the web: carried by the program, read already, or kept since an earlier fetch. */
    fun offline(family: String): Boolean = byName[family]?.bundled == true || family in faces || family in kept

    private var scope: CoroutineScope? = null

    /** Reads the carried fonts and the list of Google Fonts, once. What is drawn with them is drawn again as each arrives. */
    suspend fun load(scope: CoroutineScope) {
        if (this.scope != null) return
        this.scope = scope
        val reading = carried.associate { family -> family.name to family.faces.map { read(family, it) } }
        kept = files.keptNames().map { it.substringBeforeLast('-').replace('_', ' ') }.toSet()
        if (online() || kept.isNotEmpty()) wantNames()
        files.bundled("google-fonts.txt")?.let { readIndex(it.decodeToString()) }
        carriedNames = reading.mapNotNull { (family, styles) -> styles.map { it?.await() }.firstOrNull()?.let { family to FontFamily(it.font) } }.toMap()
        namesAsked?.await()
        ready = true
    }

    private fun readIndex(list: String) {
        val online = list.lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 4 || parts[0] in byName) return@mapNotNull null
            val styles = parts[3].split(' ').mapNotNull { style ->
                val (key, file) = style.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                FaceInfo(key.trimEnd('i').toIntOrNull() ?: return@mapNotNull null, key.endsWith('i'), "$FILES${parts[2]}/$file.ttf")
            }
            FamilyInfo(parts[0], parts[1], styles, bundled = false)
        }.toList()
        families = (carried + online).sortedBy { it.name.lowercase() }
        byName = families.associateBy { it.name }
    }

    fun info(family: String): FamilyInfo? = byName[family]

    /** Whether any style of [family] is read. */
    fun has(family: String): Boolean = family in faces

    private fun key(family: String, face: FaceInfo) = "$family-${face.weight}${if (face.italic) "i" else ""}"

    /** Reads one style, from the program, from what was kept of an earlier fetch, or, with [fetch], from the web. */
    private fun read(family: FamilyInfo, face: FaceInfo, fetch: Boolean = online()): Deferred<Face?>? {
        val scope = scope ?: return null
        if (!fetch && key(family.name, face) in absent) return null
        return asked.getOrPut(key(family.name, face)) {
            scope.async {
                val kept = key(family.name, face).replace(' ', '_') + ".ttf"
                val bytes = if (family.bundled) files.bundled(face.address) else files.kept(kept) ?: if (fetch) files.fetched(face.address)?.also { files.keep(kept, it) } else null
                if (bytes == null && !fetch && !family.bundled) {
                    absent = absent + key(family.name, face)
                    asked.remove(key(family.name, face))
                    return@async null
                }
                val parsed = bytes?.let { runCatching { FontFile(it) }.getOrNull() }
                if (bytes == null || parsed == null) {
                    missing = missing + family.name
                    // A later try may find the web there again.
                    asked.remove(key(family.name, face))
                    return@async null
                }
                val made = Face(family.name, face.weight, face.italic, parsed, androidx.compose.ui.text.platform.Font(kept, bytes, FontWeight(face.weight), if (face.italic) FontStyle.Italic else FontStyle.Normal))
                faces = faces + (family.name to (faces[family.name].orEmpty() + made))
                missing = missing - family.name
                absent = absent - key(family.name, face)
                made
            }
        }
    }

    /** Asks for the style of [family] nearest to [weight] and [italic] to be read, where it is not yet. A family no list has is [missing]. */
    fun want(family: String, weight: Int, italic: Boolean) {
        val info = byName[family]
        if (info == null) {
            if (scope != null && families.size > carried.size && family !in missing) missing = missing + family
            return
        }
        if (!info.bundled) wantNamesFirst()
        info.nearest(weight, italic)?.let { read(info, it) }
    }

    /** A document with a font the program does not carry: the list shows its name, so it waits for what that is drawn with. */
    private fun wantNamesFirst() {
        val scope = scope ?: return
        if (namesAsked != null) return
        val reading = readNames(scope)
        scope.launch {
            if (reading.isCompleted) return@launch
            ready = false
            reading.await()
            ready = true
        }
    }

    /** Whether [style]'s own font is not downloaded, and is not fetched as online fonts are off. */
    fun notDownloaded(style: TextStyle): Boolean {
        if (absent.isEmpty()) return false
        val info = byName[style.family] ?: return false
        return info.nearest(style.weight, style.italic)?.let { key(info.name, it) in absent } == true
    }

    /** Fetches [style]'s own font, whether or not online fonts are on. */
    fun download(style: TextStyle) {
        val info = byName[style.family] ?: return
        info.nearest(style.weight, style.italic)?.let { read(info, it, fetch = true) }
    }

    /** Reads every style the text of [document] is set in, and waits for them: before an export, which embeds them. */
    suspend fun ensure(document: PrintDocument) {
        val styles = (document.pages + document.parents).flatMap { page -> page.objects.filterIsInstance<TextFrame>().map { it.style } }
        for (style in styles.distinctBy { Triple(it.family, it.weight, it.italic) }) {
            val info = byName[style.family] ?: continue
            info.nearest(style.weight, style.italic)?.let { read(info, it)?.await() }
        }
    }

    /** Reads the regular style of the default family and waits for it: for words the program adds to a print. */
    suspend fun ensureDefault() {
        val info = byName[PrintFonts.DEFAULT] ?: return
        info.nearest(400, false)?.let { read(info, it)?.await() }
    }

    /** The family [name] to draw with, or null where none of it is read. */
    fun family(name: String): FontFamily? = faces[name]?.let { all -> FontFamily(all.map { it.font }) }

    /** The read style of [style]'s family nearest to what it asks for, or null where none of that family is read. */
    fun own(style: TextStyle): Face? = faces[style.family]?.minByOrNull { abs(it.weight - style.weight) + if (it.italic == style.italic) 0 else 10_000 }

    /** As [own], or of the default family where the style's own is not read. Null before any font is read. */
    fun face(style: TextStyle): Face? = own(style) ?: own(style.copy(family = PrintFonts.DEFAULT))

    /** The name of a weight as type names it. */
    fun weightName(weight: Int): String = when (weight) {
        100 -> "Thin"
        200 -> "Extra light"
        300 -> "Light"
        400 -> "Regular"
        500 -> "Medium"
        600 -> "Semi bold"
        700 -> "Bold"
        800 -> "Extra bold"
        900 -> "Black"
        else -> "Weight"
    } + " $weight"
}
