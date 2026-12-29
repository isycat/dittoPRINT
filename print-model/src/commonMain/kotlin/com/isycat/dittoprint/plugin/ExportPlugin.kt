package com.isycat.dittoprint.plugin

import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size
import kotlin.math.roundToInt

/** What a plugin can do with a layer of the document, such as print it in one of its inks. */
class LayerUse(
    val id: String, val label: String, val printed: Boolean = true,
    /** The colour its layers are shown in where they are shown alone, as 0xRRGGBB; null for their own colours. */
    val tint: Int? = null,
)

/** A setting of a plugin's export. The export dialog draws it. */
sealed interface PluginSetting {
    val id: String
    val label: String
}

/** A number, kept as its text. */
class NumberSetting(
    override val id: String, override val label: String, val default: Double,
    /** "mm", or another unit's short name. */
    val unit: String, val least: Double, val most: Double, val decimals: Int = 1,
) : PluginSetting

/** One of a few answers, each an id and the words shown for it. */
class PickSetting(
    override val id: String, override val label: String, val options: List<Pair<String, String>>, val default: String,
    /** By a use's id, the answer it starts with instead where a layer has that use. */
    val withUse: Map<String, String> = emptyMap(),
) : PluginSetting

/** The largest sheet a plugin exports, either way round, and what sets it, such as "the printer's bed". */
class SheetLimit(val size: Size, val of: String)

/** A layer as an export sees it, with the use chosen for it. [height] is what white stands for on a depth layer that says so. */
class JobLayer(val id: String, val name: String, val role: LayerRole, val use: String, val height: Length? = null)

/**
 * One side of a sheet, or a page, that is exported. [name] tells it from the document's others: the document's name,
 * with the sheet's number where there are several and the word back on a back. [suffix] is the same for its file's name.
 */
class JobSide(val name: String, val suffix: String, val size: Size, /** The layers with something on it, by id. */ val layers: Set<String>)

/** The part of a whole export that one piece of its work is, from 0 to 1. */
class Share(val from: Float, val until: Float)

/** One export for a plugin: the document as sheets of pictures, and what the dialog is set to. */
interface ExportJob {
    /** The document's name. */
    val name: String

    /** What is exported: the front of each sheet, followed by its back where it has one, or each page. */
    val sides: List<JobSide>
    val dpi: Double

    /** The layers, back first. */
    val layers: List<JobLayer>

    /** What the setting of this id is set to: a number's text, or the id of the answer picked. */
    fun value(setting: String): String

    fun number(setting: String): Double = value(setting).toDouble()

    /**
     * Side [side], counted from 0, as a PNG at [dpi] with a clear ground, of [layers] alone. With [shrink], what is drawn
     * ends that far inside its own edge. With [share], the export's progress goes through that part while it is made.
     */
    suspend fun png(side: Int, layers: Set<String>, shrink: Length = Length.ZERO, share: Share? = null): ByteArray

    /** The same picture as plain pixels at [dpi], for a small picture of the side. */
    suspend fun pixels(side: Int, layers: Set<String>, dpi: Double): Pixels

    /** Tells how far the export is, from 0 to 1. */
    suspend fun progress(share: Float)

    /** Writes a file the plugin made. [suffix] goes after the chosen file's name: a side's own ([JobSide.suffix]) for a file of that side. */
    suspend fun file(suffix: String, bytes: ByteArray)
}

/**
 * An export the program does not have itself. The export dialog lists it under Plugins. All but [export] is data, which a
 * plugin that is a file of its own sends the program once.
 */
interface ExportPlugin {
    val id: String

    /** The name in the dialog's list. */
    val name: String

    /** What it makes, in a few words. */
    val about: String

    /** The extension of its files, without the dot. */
    val extension: String

    /** The program its files are opened in once they are made, where the person has them opened; null where they are not. */
    val opensIn: String? get() = null

    /** The heading over the layers' uses, and the word for one of them. */
    val usesLabel: String
    val useLabel: String
    val uses: List<LayerUse>

    /** The use a layer with something on it starts with, by the layer's role. */
    val roleUses: Map<LayerRole, String>

    /** The use every other layer starts with. */
    val otherUse: String

    /** The heading over [settings]. */
    val settingsLabel: String
    val settings: List<PluginSetting>

    /** Null where it exports sheets of any size. */
    val limit: SheetLimit?

    /** Makes the files and gives each to [job] once it is made. */
    suspend fun export(job: ExportJob)
}

/** The use a layer of [role] starts with; [empty] where nothing is on it. */
fun ExportPlugin.use(role: LayerRole, empty: Boolean): String = roleUses[role]?.takeIf { !empty } ?: otherUse

/** What [setting] starts as for a document with [layers]. */
fun ExportPlugin.start(setting: PluginSetting, layers: List<JobLayer>): String = when (setting) {
    is NumberSetting -> setting.default.toString()
    is PickSetting -> layers.firstNotNullOfOrNull { setting.withUse[it.use] } ?: setting.default
}

/** Why a sheet of [size] cannot be exported, or null where it can. */
fun ExportPlugin.refusal(size: Size): String? {
    val limit = limit ?: return null
    fun fits(width: Length, height: Length) = width.mm <= limit.size.width.mm && height.mm <= limit.size.height.mm
    if (fits(size.width, size.height) || fits(size.height, size.width)) return null
    return "The sheet is larger than ${limit.of}, ${limit.size.width.mm.roundToInt()} × ${limit.size.height.mm.roundToInt()} mm"
}

/** The export plugins the program was started with. */
object ExportPlugins {
    private val held = ArrayList<ExportPlugin>()
    val all: List<ExportPlugin> get() = held

    fun add(plugin: ExportPlugin) {
        if (held.none { it.id == plugin.id }) held += plugin
    }

    fun of(id: String?): ExportPlugin? = held.firstOrNull { it.id == id }
}
