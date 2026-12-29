package com.isycat.dittoprint.plugin

import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size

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
class PickSetting(override val id: String, override val label: String, val options: List<Pair<String, String>>, val default: String) : PluginSetting

/** A layer as an export sees it, with the use chosen for it. [height] is what white stands for on a depth layer that says so. */
class JobLayer(val id: String, val name: String, val role: LayerRole, val use: String, val height: Length? = null)

/** A file a plugin made. [suffix] goes after the chosen file's name where there is more than one. */
class PluginFile(val suffix: String, val bytes: ByteArray)

/** One export for a plugin: the document as sheets of pictures, and what the dialog is set to. */
interface ExportJob {
    /** The document's name. */
    val name: String

    val sheets: Int

    /** The size of sheet or page [sheet], counted from 0. */
    fun size(sheet: Int): Size
    val dpi: Double

    /** The layers, back first. */
    val layers: List<JobLayer>

    fun number(setting: String): Double

    fun pick(setting: String): String

    /** Sheet [sheet] as a PNG at [dpi] with a clear ground, of [layers] alone. With [shrink], what is drawn ends that far inside its own edge. */
    suspend fun png(sheet: Int, layers: Set<String>, shrink: Length = Length.ZERO): ByteArray

    /** The same picture as plain pixels at [dpi], for a small picture of the sheet. */
    suspend fun pixels(sheet: Int, layers: Set<String>, dpi: Double): Pixels

    /** Tells how far the export is, from 0 to 1. */
    suspend fun progress(share: Float)
}

/** An export the program does not have itself. The export dialog lists it under Plugins. */
interface ExportPlugin {
    val id: String

    /** The name in the dialog's list. */
    val name: String

    /** What it makes, in a few words. */
    val about: String

    /** The extension of its files, without the dot. */
    val extension: String

    /** The heading over the layers' uses, and the word for one of them. */
    val usesLabel: String
    val useLabel: String
    val uses: List<LayerUse>

    /** The use a layer of [role] starts with; [empty] where nothing is on it. */
    fun use(role: LayerRole, empty: Boolean): String

    /** The heading over [settings]. */
    val settingsLabel: String
    val settings: List<PluginSetting>

    /** What [setting] starts as for a document with [layers], where that is not the setting's own default; else null. */
    fun start(setting: String, layers: List<JobLayer>): String? = null

    /** Why a sheet of [size] cannot be exported, or null where it can. */
    fun refusal(size: Size): String?

    suspend fun export(job: ExportJob): List<PluginFile>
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
