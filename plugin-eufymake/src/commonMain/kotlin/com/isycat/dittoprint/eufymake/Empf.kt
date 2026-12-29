package com.isycat.dittoprint.eufymake

import com.isycat.dittoprint.export.StoredZip
import kotlin.io.encoding.Base64
import kotlin.math.roundToInt
import kotlin.random.Random

/** How a picture is printed: eufyMake's ink mode with how many passes of each ink it makes. */
internal class InkMode(val mode: Int, val color: Int? = null, val white: Int? = null, val varnish: Int? = null) {
    val key: String get() = "$mode/$color/$white/$varnish"

    companion object {
        val COLOR = InkMode(1, color = 1)
        val GLOSS = InkMode(2, varnish = 1)
        val WHITE = InkMode(3, white = 1)
        val WHITE_COLOR = InkMode(0, color = 1, white = 1)
        val COLOR_WHITE = InkMode(4, color = 1, white = 1)
        val COLOR_WHITE_COLOR = InkMode(5, color = 1, white = 1)
        val COLOR_GLOSS = InkMode(6, color = 1, varnish = 1)
        val WHITE_COLOR_GLOSS = InkMode(7, color = 1, white = 1, varnish = 1)
    }
}

/** A picture on the bed, as a PNG. With [ink] it is printed flat in that ink; without, it is a height map printed raised, [thickness] millimetres at its whitest, in gloss or in [colour]. */
internal class EmpfLayer(val name: String, val png: ByteArray, val pixelWidth: Int, val pixelHeight: Int, val ink: InkMode?, val thickness: Double = 0.0, val colour: Boolean = false)

/**
 * Where the pictures lie on the bed, in millimetres from its top left corner: the box they cover, and how many quarters
 * anticlockwise they are turned within it.
 */
internal class Placement(val x: Double, val y: Double, val width: Double, val height: Double, val quarters: Int) {
    /** Whether they lie on their side. */
    val turned: Boolean get() = quarters % 2 == 1
}

/** How the printer is to print, by the ids eufyMake Studio's menus save. */
internal class PrintSettings(val material: Int = PLASTIC, val quality: Int = HIGH, val sequential: Boolean = true) {
    companion object {
        const val PLASTIC = 5
        const val HIGH = 2
    }
}

internal class EmpfProject(
    val name: String,
    /** Back first. Every layer lies in [placement]. */
    val layers: List<EmpfLayer>,
    val placement: Placement,
    /** A PNG of the bed with the pictures on it. */
    val thumbnail: ByteArray,
    val print: PrintSettings = PrintSettings(),
)

/** The bed of the eufyMake E1, and what eufyMake Studio calls it. */
internal object Bed {
    const val WIDTH = 333.0
    const val HEIGHT = 418.0
    const val CATEGORY = 101
    const val BASE_MAP = "https://public-makeitreal-cms-prod-eu.s3.eu-central-1.amazonaws.com/max_board_bottom_c92bef0890.svg"
    const val CANVAS_MAP = "https://public-makeitreal-cms-prod-eu.s3.eu-central-1.amazonaws.com/max_board_c99e854f11.svg"

    /** eufyMake Studio's canvas counts 50 units to an inch. */
    fun units(mm: Double): Double = mm * 50.0 / 25.4
}

/** A PNG as the text eufyMake Studio keeps pictures as, held as bytes: a picture at print size is too long for a string. */
internal class DataUrl(png: ByteArray) {
    val bytes: ByteArray = PREFIX.encodeToByteArray() + Base64.Default.encodeToByteArray(png)

    private fun body(from: Int, until: Int): String = if (from >= until) "" else bytes.decodeToString(PREFIX.length + from, PREFIX.length + until)

    /**
     * eufyMake Studio's quickImageHash, kept as a picture's `_cacheHash`: two hashes over the part before the comma, the
     * length after it, the first 200 characters, 100 round each eighth of the way through, and the last 200.
     */
    val cacheHash: String by lazy {
        val length = bytes.size - PREFIX.length
        val parts = arrayListOf(PREFIX.substringBefore(','), length.toString(), body(0, minOf(200, length)))
        for (eighth in 1..7) {
            val at = (length.toLong() * eighth / 8).toInt()
            parts += body(maxOf(0, at - 50), minOf(length, at + 50))
        }
        if (length > 200) parts += body(length - 200, length)
        var first = 5381
        var second = 52711
        for (c in parts.joinToString(":")) {
            first = (first shl 5) + first + c.code
            second = (second shl 5) + second + c.code
        }
        fun hex(value: Int) = value.toUInt().toString(16).padStart(8, '0')
        hex(first) + hex(second)
    }

    companion object {
        const val PREFIX = "data:image/png;base64,"
    }
}

/** Writes eufyMake Studio project files (.empf): a zip of the canvas and its pictures, encrypted with the key Studio saves local projects under. */
internal class Empf(private val random: Random = Random.Default, private val time: Long) {
    private fun uuid(): String {
        val bytes = random.nextBytes(16)
        // A random UUID, version 4.
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x40).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val hex = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }

    /** The canvas object of [layer]: a Fabric.js image with eufyMake Studio's own fields after Fabric's. */
    private fun imageObject(layer: EmpfLayer, at: Placement, src: Any, hash: String): Map<String, Any?> {
        val texture = layer.ink == null
        // The picture's own size on the bed, before it is turned.
        val width = Bed.units(if (at.turned) at.height else at.width)
        val height = Bed.units(if (at.turned) at.width else at.height)
        val x = Bed.units(at.x)
        val y = Bed.units(at.y)
        val out = LinkedHashMap<String, Any?>()
        out["type"] = "image"
        out["version"] = FABRIC
        // A texture is held by its centre, as Studio makes them; a picture by its top left corner, which the turn puts at another corner of the box.
        out["originX"] = if (texture) "center" else "left"
        out["originY"] = if (texture) "center" else "top"
        out["left"] = if (texture) x + Bed.units(at.width) / 2 else if (at.quarters == 2 || at.quarters == 3) x + Bed.units(at.width) else x
        out["top"] = if (texture) y + Bed.units(at.height) / 2 else if (at.quarters == 1 || at.quarters == 2) y + Bed.units(at.height) else y
        out["width"] = layer.pixelWidth
        out["height"] = layer.pixelHeight
        out["fill"] = "rgb(0,0,0)"
        out["stroke"] = null
        out["strokeWidth"] = 0
        out["strokeDashArray"] = null
        out["strokeLineCap"] = "butt"
        out["strokeDashOffset"] = 0
        out["strokeLineJoin"] = "miter"
        out["strokeUniform"] = false
        out["strokeMiterLimit"] = 4
        out["scaleX"] = width / layer.pixelWidth
        out["scaleY"] = height / layer.pixelHeight
        out["angle"] = (360 - 90 * at.quarters) % 360
        out["flipX"] = false
        out["flipY"] = false
        out["opacity"] = 1
        out["shadow"] = null
        out["visible"] = true
        out["backgroundColor"] = ""
        out["fillRule"] = "nonzero"
        out["paintFirst"] = "fill"
        out["globalCompositeOperation"] = "source-over"
        out["skewX"] = 0
        out["skewY"] = 0
        out["cropX"] = 0
        out["cropY"] = 0
        out["id"] = uuid()
        out["selectable"] = true
        out["hasControls"] = true
        out["hasBorders"] = true
        out["fileType"] = "png"
        // A picture added from this computer.
        out["importSource"] = 1019
        out["layerId"] = uuid()
        out["key_prefix"] = ""
        out["evented"] = true
        out["_layerNameCus"] = layer.name
        out["_customType"] = "customImage"
        out["_skipPrint"] = false
        out["pixelWidth"] = layer.pixelWidth
        out["pixelHeight"] = layer.pixelHeight
        out["_layerName"] = if (texture) "Texture Layer" else layer.name
        out["_cacheHash"] = hash
        out["padding"] = 0
        out["lockMovementX"] = false
        out["lockMovementY"] = false
        out["parentId"] = null
        out["src"] = src
        out["crossOrigin"] = null
        out["filters"] = emptyList<Any>()
        val ink = layer.ink
        if (ink != null) {
            out["subPrintModel"] = ink.mode
            ink.color?.let { out["colorLayerNum"] = it }
            ink.white?.let { out["whiteLayerNum"] = it }
            ink.varnish?.let { out["varnishLayerNum"] = it }
        } else {
            // A pattern texture: the grey picture is the height map, and the picture shown is the same one.
            out["textureType"] = "pattern"
            out["isCanvasTexture"] = true
            out["_isCustomizeTexture"] = false
            out["isPublish"] = false
            out["grayscale"] = src
            out["inkMode"] = if (layer.colour) "cmyk" else "gloss"
            out["isRaised"] = false
            out["thickness"] = layer.thickness
            out["contrastNew"] = 0
            out["invert"] = false
            out["maxGrayValue"] = 255
            out["brightness"] = 0
            out["highlights"] = 0
            out["shadows"] = 0
            out["subPrintModel"] = ""
            out["varnishLayerNum"] = 1
            out["strokeWidthMM"] = 0
            out["isBaseShape"] = false
            out["_isBrushstroke"] = false
            out["groupParents"] = null
        }
        return out
    }

    private fun printParam(project: EmpfProject): Map<String, Any?> {
        // The ink modes in use, each once, in the order the layers first use them.
        val masks = project.layers.mapNotNull { it.ink }.distinctBy { it.key }.mapIndexed { index, ink ->
            linkedMapOf("maskId" to index + 1, "subPrintModel" to ink.mode, "colorLayerNum" to (ink.color ?: -1), "whiteLayerNum" to (ink.white ?: -1), "varnishLayerNum" to (ink.varnish ?: -1))
        }
        val width = Bed.WIDTH.roundToInt()
        val height = Bed.HEIGHT.roundToInt()
        return linkedMapOf(
            // 200 and "PicCusInk": each layer has an ink mode of its own.
            "printModel" to 200,
            "imgQuality" to 720,
            "printLayerData" to listOf(
                linkedMapOf(
                    "printType" to 3, "printTypeFileStr" to "PicCusInk", "printTypeMaskFileStr" to "PicCusMaskInk", "maskList" to masks,
                    "layerNum" to 1, "printLayerObjIds" to emptyList<Any>(),
                ),
            ),
            "format_size_w" to width,
            "format_size_h" to height,
            "format_size_w_non" to width,
            "format_size_h_non" to height,
            "cavas_map" to Bed.CANVAS_MAP,
            "shape_cavas_map" to "",
            "selectedInkMode" to 200,
            "subPrintType" to -1,
            "is3dPrint" to false,
            "inkModeEnabled" to false,
            "maskList" to masks,
            "maxThickness" to 0,
            "max_thickness" to 0,
            "gloss_thickness" to 0,
            "max_gray_value" to 0,
            "material" to project.print.material,
            "selectedPrintQuality" to project.print.quality,
            "printMode" to if (project.print.sequential) "sequential" else "composite",
        )
    }

    private fun projectInfo(project: EmpfProject): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        out["project_info"] = linkedMapOf(
            "project_name" to project.name, "category" to Bed.CATEGORY, "sub_category" to Bed.CATEGORY, "is_standard_product" to 1,
            "project_id" to "local_project_${uuid()}", "project_type" to 1, "is_local_project" to true, "isSavedLocal" to true,
        )
        out["canvasesIndex"] = 0
        out["canvases"] = listOf(
            linkedMapOf(
                "canvas_name" to "Untitled Design",
                "is_standard_product" to 1,
                "category" to Bed.CATEGORY,
                "sub_category" to Bed.CATEGORY,
                "scenes" to "[]",
                "base_map" to Bed.BASE_MAP,
                "base_map_width" to Bed.units(Bed.WIDTH).roundToInt(),
                "base_map_height" to Bed.units(Bed.HEIGHT).roundToInt(),
                "model_link" to "",
                "print_param" to json(printParam(project)),
                // The design is lined up with the printer's zero point, not with a photo of the bed.
                "extra" to json(
                    linkedMapOf(
                        "cutData" to "", "appCavas" to "", "pcCavas" to "", "canvasShape" to null, "bleedingLine" to null,
                        "pcZeroAlignmentEnabled" to true, "pcPhotoAlignmentEnabled" to false,
                    ),
                ),
                "thumb_file" to linkedMapOf("thumbnail" to DataUrl(project.thumbnail).bytes.decodeToString()),
                "effect_file" to linkedMapOf("file_name" to "", "effectImage" to ""),
            ),
        )
        // Studio's warnings, none of them raised.
        for (flag in FLAGS) out[flag] = false
        return out
    }

    /** The project's file. [progress] hears how far it is, from 0 to 1. */
    suspend fun write(project: EmpfProject, progress: suspend (Float) -> Unit = {}): ByteArray {
        val zip = StoredZip(time)
        zip.add("Metadata/")
        zip.add("Metadata/project_info.json", json(projectInfo(project)).encodeToByteArray())
        zip.add("Asset/")
        zip.add("Asset/images/")
        zip.add("Asset/images/thumbnail.png", project.thumbnail)
        zip.add("Asset/project_file/")
        var chunks = 0
        val objects = project.layers.map { layer ->
            val url = DataUrl(layer.png)
            // Studio keeps a long text in a file of its own and names that file where the text would be.
            val src: Any = if (url.bytes.size >= LARGE) {
                val name = "prop_${chunks++}.dat"
                zip.add("Asset/project_file/canvas_undefined_$name", url.bytes)
                linkedMapOf("__ref" to name)
            } else url.bytes.decodeToString()
            imageObject(layer, project.placement, src, url.cacheHash)
        }
        val canvas = linkedMapOf("version" to FABRIC, "objects" to objects, "id" to "canvas", "selectable" to true, "selection" to true, "evented" to true)
        // A local project's canvas has no id, and Studio writes the word "undefined" for it.
        zip.add("Asset/project_file/canvas_undefined.json", json(canvas).encodeToByteArray())
        zip.add("Asset/font/")
        zip.add("Asset/font/font_mapping.json", "{}".encodeToByteArray())
        val plain = zip.end()
        val header = header()
        val out = ByteArray(header.size + NONCE + plain.size + TAG)
        header.copyInto(out)
        val nonce = random.nextBytes(NONCE)
        nonce.copyInto(out, header.size)
        AesGcm(KEY).seal(nonce, plain, out, header.size + NONCE) { done -> progress(done.toFloat() / plain.size) }
        progress(1f)
        return out
    }

    companion object {
        const val FABRIC = "5.3.0"

        /** How long a text is before Studio keeps it in a file of its own. */
        const val LARGE = 512 * 1024
        const val NONCE = 12
        const val TAG = 16

        /** The key Studio saves local projects under: 32 letters, kept in its web code as Base64 of Base64. */
        val KEY: ByteArray = Base64.Default.decode(Base64.Default.decode("WVdJeU5HSmhOell3WVRnNU5tTmtPRGxsWWpsbE1UVmhPV05oWldNM1ptRT0="))

        private val FLAGS = listOf(
            "inkLayerException", "showInkLayerException", "inkLayerExceptionTriggered", "userClosedInkLayerException",
            "stickerException", "showStickerException", "userClosedStickerException", "stickerExceptionTriggered",
            "gildException", "showGildException", "userClosedGildException", "gildExceptionTriggered",
            "cutLineException", "showCutLineException", "undoable",
        )

        /** The file's start: the word eufyMake, the header's length, and its fields, each a tag, a length and a value. */
        fun header(): ByteArray {
            val fields = ArrayList<Byte>()
            fun field(tag: Int, value: ByteArray) {
                fields += tag.toByte()
                fields += (value.size ushr 8).toByte()
                fields += value.size.toByte()
                fields += value.toList()
            }
            // The header's version, the key's version, who saved it, what is inside, and its name.
            field(1, byteArrayOf(1))
            field(3, byteArrayOf(1))
            field(4, "offline".encodeToByteArray().copyOf(40))
            field(6, "application/zip".encodeToByteArray())
            field(5, "file".encodeToByteArray())
            val length = 12 + fields.size
            return "eufyMake".encodeToByteArray() + byteArrayOf((length ushr 24).toByte(), (length ushr 16).toByte(), (length ushr 8).toByte(), length.toByte()) + fields.toByteArray()
        }
    }
}
