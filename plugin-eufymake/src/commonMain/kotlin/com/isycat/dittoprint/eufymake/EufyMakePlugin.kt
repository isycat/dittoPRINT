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
import com.isycat.dittoprint.plugin.PluginSetting
import com.isycat.dittoprint.plugin.Share
import com.isycat.dittoprint.plugin.SheetLimit
import com.isycat.dittoprint.plugin.refusal
import kotlin.math.roundToInt
import kotlin.time.Clock

/** Exports a document's sheets as eufyMake Studio projects, one for each side, each layer a picture in the ink chosen for it. */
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
    private const val RAISED_COLOR = "raisedColor"
    private const val MATERIAL = "material"
    private const val QUALITY = "quality"
    private const val PRINT_ORDER = "printOrder"
    private const val TURNED = "turned"
    private const val AUTOMATIC = "auto"
    private const val CORNER = "corner"
    private const val ACROSS = "x"
    private const val DOWN = "y"

    /** The uses that print more than one ink, or one twice. */
    private val mixed = mapOf(
        "whiteColor" to InkMode.WHITE_COLOR, "colorWhite" to InkMode.COLOR_WHITE, "colorWhiteColor" to InkMode.COLOR_WHITE_COLOR,
        "colorGloss" to InkMode.COLOR_GLOSS, "whiteColorGloss" to InkMode.WHITE_COLOR_GLOSS,
    )

    /** The key Studio saves local projects under. It is no part of the source: the build is given it (build.gradle.kts). Null in a build without it. */
    internal var key: ByteArray? = StudioKey.TEXT.ifEmpty { null }?.encodeToByteArray()

    override val id = "eufymake"
    override val name = "eufyMake"
    override val about = if (StudioKey.TEXT.isEmpty()) "Not in this build" else "Studio project (.empf)"
    override val extension = "empf"
    override val opensIn = "eufyMake Studio"
    override val usesLabel = "Inks"
    override val useLabel = "Ink"
    override val uses = listOf(
        LayerUse(WHITE, "White ink", tint = 0xDCDCE6), LayerUse(COLOR, "Colour ink"), LayerUse(GLOSS, "Gloss", tint = 0xF29BC1), LayerUse(RAISED, "Raised gloss", tint = 0x6B9CF6),
        LayerUse(RAISED_COLOR, "Raised colour", tint = 0x6B9CF6),
        LayerUse("whiteColor", "White + colour"), LayerUse("colorWhite", "Colour + white"), LayerUse("colorWhiteColor", "Colour + white + colour"),
        LayerUse("colorGloss", "Colour + gloss"), LayerUse("whiteColorGloss", "White + colour + gloss"),
        LayerUse(NONE, "Not printed", printed = false),
    )

    override val roleUses = mapOf(LayerRole.WHITE to WHITE, LayerRole.COLOR to COLOR, LayerRole.OVERLAY to GLOSS, LayerRole.DEPTH to RAISED)
    override val otherUse = NONE

    override val settingsLabel = "Printing"
    override val settings: List<PluginSetting> = listOf(
        NumberSetting(SHRINK, "Shrink white", 0.1, "mm", 0.0, 2.0, decimals = 2),
        PickSetting(ORDER, "Ink order", listOf("white" to "White, colour, gloss", "color" to "Colour, white, gloss"), "white"),
        PickSetting(
            TEXTURE, "Texture", listOf(FLAT to "Flat", LAYER to "Raised, layer's height", "0.3" to "Raised 0.3 mm", "0.6" to "Raised 0.6 mm", "1" to "Raised 1 mm", "2" to "Raised 2 mm"), FLAT,
            // A document with a height map starts with it raised as high as its layer says.
            withUse = mapOf(RAISED to LAYER, RAISED_COLOR to LAYER),
        ),
        // The ids are eufyMake Studio's. It has glass for its rotary attachment only.
        PickSetting(
            MATERIAL, "Material",
            listOf(
                "5" to "Plastic", "13" to "Cardboard", "1" to "Wood", "2" to "Acrylic", "3" to "Metal", "4" to "Drawing board", "6" to "Ceramics", "8" to "Cotton canvas",
                "9" to "Polyester canvas", "10" to "Linen canvas", "11" to "Artificial leather", "12" to "Genuine leather", "0" to "Unknown",
            ),
            "5",
        ),
        PickSetting(QUALITY, "Quality", listOf("2" to "High quality", "1" to "Standard", "0" to "Draft"), "2"),
        PickSetting(PRINT_ORDER, "Print order", listOf("sequential" to "Layer by layer", "composite" to "All layers together"), "sequential"),
        PickSetting(TURNED, "Rotation", listOf(AUTOMATIC to "Automatic", "0" to "None", "1" to "90° anticlockwise", "3" to "90° clockwise", "2" to "180°"), AUTOMATIC),
        PickSetting(
            CORNER, "Position from", listOf(Corner.BOTTOM_RIGHT, Corner.BOTTOM_LEFT, Corner.TOP_RIGHT, Corner.TOP_LEFT).map { it.name to it.label }, Corner.BOTTOM_RIGHT.name,
        ),
        NumberSetting(ACROSS, "Horizontal offset", 0.0, "mm", 0.0, Bed.WIDTH, decimals = 2),
        NumberSetting(DOWN, "Vertical offset", 0.0, "mm", 0.0, Bed.HEIGHT, decimals = 2),
    )

    override val limit = SheetLimit(Size(Length(Bed.WIDTH), Length(Bed.HEIGHT)), "the printer's bed")

    /**
     * Where a sheet of [size] lies on the bed: [across] and [down] millimetres in from [corner], of which the bottom right
     * is the printer's zero point, turned by [quarters] anticlockwise. Without them it lies on its long side where it
     * fits so. Null where it does not fit.
     */
    internal fun placement(size: Size, quarters: Int? = null, corner: Corner = Corner.BOTTOM_RIGHT, across: Double = 0.0, down: Double = 0.0): Placement? {
        val w = size.width.mm
        val h = size.height.mm
        // A sheet that fits exactly is not kept out by rounding.
        fun fits(wide: Double, high: Double) = across + wide <= Bed.WIDTH + 0.001 && down + high <= Bed.HEIGHT + 0.001
        val turn = quarters ?: if (fits(h, w) && (h > w || !fits(w, h))) 1 else 0
        val sideways = turn % 2 == 1
        val wide = if (sideways) h else w
        val high = if (sideways) w else h
        if (!fits(wide, high)) return null
        return Placement(if (corner.right) Bed.WIDTH - wide - across else across, if (corner.bottom) Bed.HEIGHT - high - down else down, wide, high, turn)
    }

    /** The layers in the order they are printed, which is the order of the canvas, back first. */
    private fun ordered(job: ExportJob): List<JobLayer> {
        val first = if (job.value(ORDER) == "color") listOf(COLOR, WHITE) else listOf(WHITE, COLOR)
        val steps = first.map { if (it == COLOR) mixed.keys + COLOR else setOf(it) } + listOf(setOf(GLOSS), setOf(RAISED, RAISED_COLOR))
        return steps.flatMap { uses -> job.layers.filter { it.use in uses } }
    }

    /** A picture of the bed 600 pixels high, as Studio shows a project before it is opened: white ink is grey, and what is raised is left out. */
    private suspend fun thumbnail(job: ExportJob, side: Int, layers: List<JobLayer>, at: Placement): ByteArray {
        val height = 600
        val scale = height / Bed.HEIGHT
        val width = (Bed.WIDTH * scale).roundToInt()
        val rgb = ByteArray(width * height * 3) { 0xFF.toByte() }
        val left = (at.x * scale).roundToInt()
        val top = (at.y * scale).roundToInt()
        for (layer in layers) {
            if (raises(layer)) continue
            val upright = job.pixels(side, setOf(layer.id), scale * 25.4)
            val picture = (0 until at.quarters).fold(upright) { turned, _ -> turned.quarterAnticlockwise() }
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

    private fun raises(layer: JobLayer) = layer.use == RAISED || layer.use == RAISED_COLOR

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

    override suspend fun export(job: ExportJob) {
        val key = checkNotNull(key) { "This build of dittoPRINT can't write eufyMake projects" }
        val layers = ordered(job)
        check(layers.isNotEmpty()) { "No layer is printed" }
        val shrink = Length(job.number(SHRINK))
        val texture = job.value(TEXTURE)
        val print = PrintSettings(job.value(MATERIAL).toInt(), job.value(QUALITY).toInt(), job.value(PRINT_ORDER) == "sequential")
        // A layer with nothing on a side makes no picture there, and a side with none no file.
        val sides = job.sides.mapIndexed { index, side -> index to layers.filter { it.id in side.layers } }.filter { it.second.isNotEmpty() }
        // Per side: a picture of each layer, then the file's encryption.
        val steps = sides.sumOf { it.second.size + 1 }.toFloat()
        var step = 0
        for ((index, own) in sides) {
            val side = job.sides[index]
            val size = side.size
            val at = checkNotNull(placement(size, job.value(TURNED).toIntOrNull(), Corner.valueOf(job.value(CORNER)), job.number(ACROSS), job.number(DOWN))) {
                refusal(size) ?: "The sheet does not fit on the printer's bed with this rotation and offset"
            }
            val pixelWidth = (size.width.mm * job.dpi / 25.4).roundToInt().coerceAtLeast(1)
            val pixelHeight = (size.height.mm * job.dpi / 25.4).roundToInt().coerceAtLeast(1)
            val printed = own.map { layer ->
                val png = job.png(index, setOf(layer.id), if (layer.use == WHITE) shrink else Length.ZERO, Share(step / steps, ++step / steps))
                when {
                    layer.use == WHITE -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, InkMode.WHITE)
                    layer.use == COLOR -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, InkMode.COLOR)
                    raises(layer) && texture != FLAT -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, null, texture.toDoubleOrNull() ?: raised(layer.height), colour = layer.use == RAISED_COLOR)
                    layer.use == RAISED_COLOR -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, InkMode.COLOR)
                    layer.use in mixed -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, mixed.getValue(layer.use))
                    else -> EmpfLayer(layer.name, png, pixelWidth, pixelHeight, InkMode.GLOSS)
                }
            }
            val project = EmpfProject(side.name, printed, at, thumbnail(job, index, own, at), print)
            val bytes = Empf(key, time = Clock.System.now().toEpochMilliseconds()).write(project) { part -> job.progress((step + part) / steps) }
            step++
            job.file(side.suffix, bytes)
        }
    }
}

/** A corner of the bed, which a sheet's place is measured from. */
internal enum class Corner(val label: String, val right: Boolean, val bottom: Boolean) {
    TOP_LEFT("Top left", right = false, bottom = false),
    TOP_RIGHT("Top right", right = true, bottom = false),
    BOTTOM_LEFT("Bottom left", right = false, bottom = true),
    BOTTOM_RIGHT("Bottom right", right = true, bottom = true),
}
