package com.isycat.dittoprint.eufymake

import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.LayerUse
import com.isycat.dittoprint.plugin.NumberSetting
import com.isycat.dittoprint.plugin.PickSetting
import com.isycat.dittoprint.plugin.PluginFile
import com.isycat.dittoprint.plugin.PluginSetting
import kotlin.math.roundToInt
import kotlin.time.Clock

/** Exports a document's sheets as eufyMake Studio projects, one a sheet, each layer a picture in the ink chosen for it. */
object EufyMakePlugin : ExportPlugin {
    private const val WHITE = "white"
    private const val COLOR = "color"
    private const val GLOSS = "gloss"
    private const val RAISED = "raised"
    private const val LAYER = "layer"
    private const val LEAST_RAISED = 0.3
    private const val MOST_RAISED = 2.0
    private const val NONE = "none"
    private const val SHRINK = "shrinkWhite"
    private const val ORDER = "order"
    private const val TEXTURE = "texture"
    private const val FLAT = "flat"

    override val id = "eufymake"
    override val name = "eufyMake"
    override val about = "Studio project (.empf)"
    override val extension = "empf"
    override val usesLabel = "Inks"
    override val useLabel = "Ink"
    override val uses = listOf(
        LayerUse(WHITE, "White ink", tint = 0xDCDCE6), LayerUse(COLOR, "Colour ink"), LayerUse(GLOSS, "Gloss", tint = 0xF29BC1), LayerUse(RAISED, "Raised gloss", tint = 0x6B9CF6),
        LayerUse(NONE, "Not printed", printed = false),
    )

    override fun use(role: LayerRole, empty: Boolean): String = if (empty) NONE else when (role) {
        LayerRole.WHITE -> WHITE
        LayerRole.COLOR -> COLOR
        LayerRole.OVERLAY -> GLOSS
        LayerRole.DEPTH -> RAISED
        else -> NONE
    }

    override val settingsLabel = "Printing"
    override val settings: List<PluginSetting> = listOf(
        NumberSetting(SHRINK, "Shrink white", 0.1, "mm", 0.0, 2.0, decimals = 2),
        PickSetting(ORDER, "Ink order", listOf("white" to "White, colour, gloss", "color" to "Colour, white, gloss"), "white"),
        PickSetting(TEXTURE, "Texture", listOf(FLAT to "Flat", LAYER to "Raised, layer's height", "0.3" to "Raised 0.3 mm", "0.6" to "Raised 0.6 mm", "1" to "Raised 1 mm", "2" to "Raised 2 mm"), FLAT),
    )

    /** A document with a height map starts with it raised as high as its layer says. */
    override fun start(setting: String, layers: List<JobLayer>): String? = if (setting == TEXTURE && layers.any { it.use == RAISED }) LAYER else null

    /**
     * Where a sheet of [size] lies on the bed: in the bottom right corner, which is the printer's zero point, and lying
     * on its long side where it fits so. Null where it fits neither way.
     */
    internal fun placement(size: Size): Placement? {
        val w = size.width.mm
        val h = size.height.mm
        val uprightFits = w <= Bed.WIDTH && h <= Bed.HEIGHT
        val turnedFits = h <= Bed.WIDTH && w <= Bed.HEIGHT
        val turned = when {
            h > w && turnedFits -> true
            uprightFits -> false
            turnedFits -> true
            else -> return null
        }
        val wide = if (turned) h else w
        val high = if (turned) w else h
        return Placement(Bed.WIDTH - wide, Bed.HEIGHT - high, wide, high, turned)
    }

    override fun refusal(size: Size): String? =
        if (placement(size) == null) "The sheet is larger than the printer's bed, ${Bed.WIDTH.roundToInt()} × ${Bed.HEIGHT.roundToInt()} mm" else null

    /** The layers in the order they are printed, which is the order of the canvas, back first. */
    private fun ordered(job: ExportJob): List<JobLayer> {
        val first = if (job.pick(ORDER) == "color") listOf(COLOR, WHITE) else listOf(WHITE, COLOR)
        return (first + GLOSS + RAISED).flatMap { use -> job.layers.filter { it.use == use } }
    }

    /** A picture of the bed 600 pixels high, as Studio shows a project before it is opened: white ink is grey, and what is raised is left out. */
    private suspend fun thumbnail(job: ExportJob, sheet: Int, layers: List<JobLayer>, at: Placement): ByteArray {
        val height = 600
        val scale = height / Bed.HEIGHT
        val width = (Bed.WIDTH * scale).roundToInt()
        val rgb = ByteArray(width * height * 3) { 0xFF.toByte() }
        val left = (at.x * scale).roundToInt()
        val top = (at.y * scale).roundToInt()
        for (layer in layers) {
            if (layer.use == RAISED) continue
            val upright = job.pixels(sheet, setOf(layer.id), scale * 25.4)
            val picture = if (at.turned) upright.quarterAnticlockwise() else upright
            for (y in 0 until picture.height) for (x in 0 until picture.width) {
                val toX = left + x
                val toY = top + y
                if (toX !in 0 until width || toY !in 0 until height) continue
                val from = (y * picture.width + x) * 4
                val alpha = picture.rgba[from + 3].toInt() and 0xFF
                if (alpha == 0) continue
                val to = (toY * width + toX) * 3
                for (channel in 0 until 3) {
                    val ink = if (layer.use == WHITE) 220 else picture.rgba[from + channel].toInt() and 0xFF
                    val under = rgb[to + channel].toInt() and 0xFF
                    rgb[to + channel] = ((ink * alpha + under * (255 - alpha) + 127) / 255).toByte()
                }
            }
        }
        return PngWriter(width, height, alpha = false).apply { rows(rgb, height) }.end()
    }

    /** The picture turned a quarter anticlockwise: its top edge becomes its left edge. */
    internal fun Pixels.quarterAnticlockwise(): Pixels {
        val out = ByteArray(rgba.size)
        for (y in 0 until width) for (x in 0 until height) {
            rgba.copyInto(out, (y * height + x) * 4, (x * width + (width - 1 - y)) * 4, (x * width + (width - 1 - y)) * 4 + 4)
        }
        return Pixels(height, width, out)
    }

    /** The texture height for a layer whose white stands for [height], within what the printer makes. */
    internal fun raised(height: Length?): Double = (height?.mm ?: LEAST_RAISED).coerceIn(LEAST_RAISED, MOST_RAISED)

    override suspend fun export(job: ExportJob): List<PluginFile> {
        val layers = ordered(job)
        check(layers.isNotEmpty()) { "No layer is printed" }
        val shrink = Length(job.number(SHRINK))
        val texture = job.pick(TEXTURE)
        val out = ArrayList<PluginFile>()
        // Per sheet: a picture of each layer, then the file's encryption.
        val steps = job.sheets * (layers.size + 1)
        for (sheet in 0 until job.sheets) {
            val start = sheet * (layers.size + 1)
            val size = job.size(sheet)
            val at = checkNotNull(placement(size)) { refusal(size).orEmpty() }
            val pixelWidth = (size.width.mm * job.dpi / 25.4).roundToInt().coerceAtLeast(1)
            val pixelHeight = (size.height.mm * job.dpi / 25.4).roundToInt().coerceAtLeast(1)
            val printed = layers.mapIndexed { index, layer ->
                val png = job.png(sheet, setOf(layer.id), if (layer.use == WHITE) shrink else Length.ZERO)
                job.progress((start + index + 1f) / steps)
                when {
                    layer.use == WHITE -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, InkMode.WHITE)
                    layer.use == COLOR -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, InkMode.COLOR)
                    layer.use == RAISED && texture != FLAT -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, null, texture.toDoubleOrNull() ?: raised(layer.height))
                    else -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, InkMode.GLOSS)
                }
            }
            val name = if (job.sheets == 1) job.name else "${job.name} ${sheet + 1}"
            val project = EmpfProject(name, printed, at, thumbnail(job, sheet, layers, at), sequential = true)
            val bytes = Empf(time = Clock.System.now().toEpochMilliseconds()).write(project) { part ->
                job.progress((start + layers.size + part) / steps)
            }
            out += PluginFile(if (job.sheets == 1) "" else "-${sheet + 1}", bytes)
        }
        return out
    }
}
