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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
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

/** A font file fetched before and kept under [name] with the program, or null. A page keeps none itself: its browser does. */
internal expect suspend fun keptFont(name: String): ByteArray?

internal expect suspend fun keepFont(name: String, bytes: ByteArray)

/** The names of the font files kept with the program. A page does not know what its browser keeps. */
internal expect suspend fun keptFonts(): List<String>

/** The fonts documents are set in. The same files draw the page and go into a PDF, so both show the same letters. */
object PrintFonts {
    const val DEFAULT = "Bitter"
    private const val FILES = "https://fonts.gstatic.com/s/"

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

    /** The families fetched before that were kept with the program. */
    private var kept: Set<String> by mutableStateOf(emptySet())

    /** Whether [family] can be used without the web: carried by the program, read already, or kept since an earlier fetch. */
    fun offline(family: String): Boolean = byName[family]?.bundled == true || family in faces || family in kept

    private var scope: CoroutineScope? = null

    /** Reads the carried fonts and the list of Google Fonts, once. What is drawn with them is drawn again as each arrives. */
    suspend fun load(scope: CoroutineScope) {
        if (this.scope != null) return
        this.scope = scope
        for (family in carried) for (face in family.faces) read(family, face)
        kept = keptFonts().map { it.substringBeforeLast('-').replace('_', ' ') }.toSet()
        val list = bundledFont("google-fonts.txt")?.decodeToString() ?: return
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

    /** Reads one style, from the program, from what was kept of an earlier fetch, or from the web. */
    private fun read(family: FamilyInfo, face: FaceInfo): Deferred<Face?>? {
        val scope = scope ?: return null
        return asked.getOrPut(key(family.name, face)) {
            scope.async {
                val kept = key(family.name, face).replace(' ', '_') + ".ttf"
                val bytes = if (family.bundled) bundledFont(face.address) else keptFont(kept) ?: fetched(face.address)?.also { keepFont(kept, it) }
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
        info.nearest(weight, italic)?.let { read(info, it) }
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
        val info = byName[DEFAULT] ?: return
        info.nearest(400, false)?.let { read(info, it)?.await() }
    }

    /** The family [name] to draw with, or null where none of it is read. */
    fun family(name: String): FontFamily? = faces[name]?.let { all -> FontFamily(all.map { it.font }) }

    /** The read style of [style]'s family nearest to what it asks for, or null where none of that family is read. */
    fun own(style: TextStyle): Face? = faces[style.family]?.minByOrNull { abs(it.weight - style.weight) + if (it.italic == style.italic) 0 else 10_000 }

    /** As [own], or of the default family where the style's own is not read. Null before any font is read. */
    fun face(style: TextStyle): Face? = own(style) ?: own(style.copy(family = DEFAULT))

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
