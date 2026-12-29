package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Rect
import kotlin.math.roundToLong

/** A picture as its pixels: [rgba] holds red, green, blue and opacity for each, row by row. */
class Pixels(val width: Int, val height: Int, val rgba: ByteArray) {
    /** The picture with its outermost pixels repeated outwards by so many pixels on each side. */
    fun spread(left: Int, top: Int, right: Int, bottom: Int): Pixels {
        if (left <= 0 && top <= 0 && right <= 0 && bottom <= 0) return this
        val toWidth = width + left + right
        val toHeight = height + top + bottom
        val out = ByteArray(toWidth * toHeight * 4)
        for (y in 0 until toHeight) {
            val row = (y - top).coerceIn(0, height - 1)
            for (x in 0 until toWidth) {
                val column = (x - left).coerceIn(0, width - 1)
                rgba.copyInto(out, (y * toWidth + x) * 4, (row * width + column) * 4, (row * width + column) * 4 + 4)
            }
        }
        return Pixels(toWidth, toHeight, out)
    }

    /** The picture no larger than [mostWidth] by [mostHeight], each pixel the average of those it covers. */
    fun atMost(mostWidth: Int, mostHeight: Int): Pixels {
        if (width <= mostWidth && height <= mostHeight) return this
        val by = minOf(mostWidth.toDouble() / width, mostHeight.toDouble() / height)
        val toWidth = (width * by).toInt().coerceAtLeast(1)
        val toHeight = (height * by).toInt().coerceAtLeast(1)
        val out = ByteArray(toWidth * toHeight * 4)
        val sums = LongArray(4)
        for (y in 0 until toHeight) {
            val top = y * height / toHeight
            val bottom = maxOf(top + 1, (y + 1) * height / toHeight)
            for (x in 0 until toWidth) {
                val left = x * width / toWidth
                val right = maxOf(left + 1, (x + 1) * width / toWidth)
                sums.fill(0)
                for (row in top until bottom) for (column in left until right) {
                    val at = (row * width + column) * 4
                    for (channel in 0 until 4) sums[channel] += rgba[at + channel].toLong() and 0xFF
                }
                val count = (bottom - top) * (right - left)
                for (channel in 0 until 4) out[(y * toWidth + x) * 4 + channel] = (sums[channel] / count).toByte()
            }
        }
        return Pixels(toWidth, toHeight, out)
    }
}

class PdfImage internal constructor(internal val name: String, internal val id: Int, override val width: Int, override val height: Int) : SheetImage
class PdfLayer internal constructor(internal val name: String, internal val id: Int) : SheetLayer

/** An ink of its own at the printer, as white or a cut line is: named, and shown on screen in [shown]. */
class PdfSpot internal constructor(internal val name: String, internal val id: Int, override val shown: Ink) : SheetSpot

class PdfFont internal constructor(internal val name: String, internal val id: Int, override val file: FontFile) : SheetFont {
    /** Every glyph used, with the characters it stands for, for the reader's search and copy. */
    internal val used = LinkedHashMap<Int, String>()
}

/**
 * A PDF file, written from the first page to the last. Pages are measured in millimetres from their top left corner,
 * as a print document is. Pictures, fonts and layers are made once and used on any page.
 */
enum class PdfStandard(val label: String) { PLAIN("PDF 1.6"), X4("PDF/X-4") }

/**
 * How a [Pdf] holds colour. In [cmyk] every colour and picture is in the inks of [press]; else they stay screen colours.
 * [PdfStandard.X4] names [press] as the press the file is made for and says what every colour means, as a print shop's
 * checks ask. [made] is when, as `2026-01-22T19:00:00Z`.
 */
class PdfColour(val cmyk: Boolean = false, val standard: PdfStandard = PdfStandard.PLAIN, val press: IccProfile? = null, val made: String = "") {
    /** Whether nothing is missing: CMYK and PDF/X-4 need the press. */
    val complete: Boolean get() = press != null || (!cmyk && standard == PdfStandard.PLAIN)
}

class Pdf(private val title: String = "", private val creator: String = "dittoPRINT", internal val colour: PdfColour = PdfColour()) : SheetOutput {
    private val objects = ArrayList<ByteArray?>()
    private val pages = ArrayList<PdfPage>()
    private val images = ArrayList<PdfImage>()
    private val fonts = ArrayList<PdfFont>()
    private val layers = ArrayList<PdfLayer>()
    private val opacities = LinkedHashMap<Int, Int>()
    private val spots = ArrayList<PdfSpot>()
    private var overprint = 0
    private var screen = 0

    /** The colour space of screen colours where the file must say what they mean: sRGB by its profile. Null where it need not. */
    private fun screenSpace(): Int? {
        if (colour.cmyk || colour.standard != PdfStandard.X4) return null
        if (screen == 0) {
            val profile = reserve()
            stream(profile, "/N 3", IccProfile.srgb())
            screen = reserve().also { put(it, "[/ICCBased $profile 0 R]") }
        }
        return screen
    }

    /** The operands and operator that set [ink] as the colour to fill with, or to draw lines with where [line]. */
    internal fun paint(ink: Ink, line: Boolean): String {
        val press = colour.press
        require(colour.complete) { "CMYK and PDF/X-4 need a press profile" }
        if (colour.cmyk && press != null) {
            // Black is the black ink alone, so text and thin lines print sharp; other colours go through the profile.
            val inks = if (ink.rgb and 0xFFFFFF == 0) doubleArrayOf(0.0, 0.0, 0.0, 1.0) else press.cmyk(ink.rgb)
            return inks.joinToString(" ") { number(it) } + if (line) " K" else " k"
        }
        val rgb = "${number(((ink.rgb shr 16) and 0xFF) / 255.0)} ${number(((ink.rgb shr 8) and 0xFF) / 255.0)} ${number((ink.rgb and 0xFF) / 255.0)}"
        screenSpace() ?: return rgb + if (line) " RG" else " rg"
        return if (line) "/CS_screen CS $rgb SCN" else "/CS_screen cs $rgb scn"
    }

    private fun reserve(): Int {
        objects += null
        return objects.size
    }

    private fun put(id: Int, body: ByteArray) {
        objects[id - 1] = body
    }

    private fun put(id: Int, body: String) = put(id, Bytes().apply { text(body) }.toByteArray())

    private fun stream(id: Int, dictionary: String, data: ByteArray) {
        val packed = Zlib.compress(data)
        put(id, Bytes(packed.size + 128).apply {
            text("<< $dictionary /Filter /FlateDecode /Length ${packed.size} >>\nstream\n")
            bytes(packed)
            text("\nendstream")
        }.toByteArray())
    }

    override fun page(width: Length, height: Length, trim: Rect?, bleed: Rect?): PdfPage = PdfPage(this, width, height, trim, bleed).also { pages += it }

    /** An ink called [name]. A reader that has no such ink shows [shown] in its place. */
    override fun spot(name: String, shown: Ink): PdfSpot {
        spots.firstOrNull { it.name == "CS_" + safe(name) }?.let { return it }
        val id = reserve()
        val press = colour.press
        if (colour.cmyk && press != null) {
            val full = press.cmyk(shown.rgb).joinToString(" ") { number(it) }
            put(id, "[/Separation /${safe(name)} /DeviceCMYK << /FunctionType 2 /Domain [0 1] /C0 [0 0 0 0] /C1 [$full] /N 1 >>]")
        } else {
            val r = number(((shown.rgb shr 16) and 0xFF) / 255.0)
            val g = number(((shown.rgb shr 8) and 0xFF) / 255.0)
            val b = number((shown.rgb and 0xFF) / 255.0)
            val space = screenSpace()?.let { "$it 0 R" } ?: "/DeviceRGB"
            put(id, "[/Separation /${safe(name)} $space << /FunctionType 2 /Domain [0 1] /C0 [1 1 1] /C1 [$r $g $b] /N 1 >>]")
        }
        return PdfSpot("CS_" + safe(name), id, shown).also { spots += it }
    }

    /** The state in which an ink is laid over what is under it, not in place of it. */
    internal fun overprint(): String {
        if (overprint == 0) overprint = reserve().also { put(it, "<< /Type /ExtGState /OP true /op true /OPM 1 >>") }
        return "GS$overprint"
    }

    override fun image(pixels: Pixels, spot: SheetSpot): PdfImage {
        spot as PdfSpot
        val count = pixels.width * pixels.height
        val tint = ByteArray(count) { pixels.rgba[it * 4 + 3] }
        val id = reserve()
        stream(id, "/Type /XObject /Subtype /Image /Width ${pixels.width} /Height ${pixels.height} /BitsPerComponent 8 /ColorSpace ${spot.id} 0 R", tint)
        return PdfImage("Im${images.size + 1}", id, pixels.width, pixels.height).also { images += it }
    }

    /** A picture, compressed without loss. Its opacity is kept where any of it is not opaque. */
    override fun image(pixels: Pixels): PdfImage {
        val count = pixels.width * pixels.height
        val rgb = ByteArray(count * 3)
        val alpha = ByteArray(count)
        var clear = false
        for (index in 0 until count) {
            rgb[index * 3] = pixels.rgba[index * 4]
            rgb[index * 3 + 1] = pixels.rgba[index * 4 + 1]
            rgb[index * 3 + 2] = pixels.rgba[index * 4 + 2]
            alpha[index] = pixels.rgba[index * 4 + 3]
            if (alpha[index] != 0xFF.toByte()) clear = true
        }
        val id = reserve()
        val size = "/Type /XObject /Subtype /Image /Width ${pixels.width} /Height ${pixels.height} /BitsPerComponent 8"
        var mask = ""
        if (clear) {
            val maskId = reserve()
            stream(maskId, "$size /ColorSpace /DeviceGray", alpha)
            mask = " /SMask $maskId 0 R"
        }
        val press = colour.press
        if (colour.cmyk && press != null) stream(id, "$size /ColorSpace /DeviceCMYK$mask", press.cmyk(pixels.rgba, count))
        else stream(id, "$size /ColorSpace ${screenSpace()?.let { "$it 0 R" } ?: "/DeviceRGB"}$mask", rgb)
        return PdfImage("Im${images.size + 1}", id, pixels.width, pixels.height).also { images += it }
    }

    override fun font(file: FontFile): PdfFont = PdfFont("F${fonts.size + 1}", reserve(), file).also { fonts += it }

    /** A layer the reader can show and hide, as a print shop turns off the cut lines. */
    override fun layer(name: String): PdfLayer {
        val id = reserve()
        put(id, "<< /Type /OCG /Name ${literal(name)} >>")
        return PdfLayer("L${layers.size + 1}", id).also { layers += it }
    }

    internal fun opacity(alpha: Double): String {
        val key = (alpha.coerceIn(0.0, 1.0) * 1000).toInt()
        val id = opacities.getOrPut(key) {
            reserve().also { put(it, "<< /Type /ExtGState /ca ${number(key / 1000.0)} /CA ${number(key / 1000.0)} >>") }
        }
        return "GS$id"
    }

    private fun finishFont(font: PdfFont) {
        val file = font.file
        val scale = 1000.0 / file.unitsPerEm
        fun units(value: Int) = (value * scale).roundToLong()
        val fileId = reserve()
        val packed = Zlib.compress(file.bytes)
        put(fileId, Bytes(packed.size + 128).apply {
            text("<< /Length1 ${file.bytes.size} /Filter /FlateDecode /Length ${packed.size} >>\nstream\n")
            bytes(packed)
            text("\nendstream")
        }.toByteArray())
        val descriptor = reserve()
        val flags = 4 or if (file.italicAngle != 0.0) 64 else 0
        put(
            descriptor,
            "<< /Type /FontDescriptor /FontName /${file.name} /Flags $flags /FontBBox [${file.box.joinToString(" ") { units(it).toString() }}] /ItalicAngle ${number(file.italicAngle)} " +
                "/Ascent ${units(file.ascent)} /Descent ${units(file.descent)} /CapHeight ${units(file.capHeight)} /StemV 80 /FontFile2 $fileId 0 R >>",
        )
        val widths = font.used.keys.sorted().joinToString(" ") { "$it [${units(file.advance(it))}]" }
        val descendant = reserve()
        put(
            descendant,
            "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /${file.name} /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> " +
                "/FontDescriptor $descriptor 0 R /DW 1000 /W [$widths] /CIDToGIDMap /Identity >>",
        )
        val unicode = reserve()
        val map = StringBuilder()
        map.append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
        map.append("/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
        for (chunk in font.used.entries.chunked(100)) {
            map.append("${chunk.size} beginbfchar\n")
            for ((glyph, text) in chunk) map.append("<${hex4(glyph)}> <${text.map { hex4(it.code) }.joinToString("")}>\n")
            map.append("endbfchar\n")
        }
        map.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend")
        stream(unicode, "", Bytes().apply { text(map.toString()) }.toByteArray())
        put(font.id, "<< /Type /Font /Subtype /Type0 /BaseFont /${file.name} /Encoding /Identity-H /DescendantFonts [$descendant 0 R] /ToUnicode $unicode 0 R >>")
    }

    /** The finished file. */
    fun toByteArray(): ByteArray {
        require(colour.complete) { "CMYK and PDF/X-4 need a press profile" }
        val catalog = reserve()
        val tree = reserve()
        fonts.forEach(::finishFont)
        val resources = reserve()
        val parts = StringBuilder("<< /ProcSet [/PDF /Text /ImageC]")
        if (images.isNotEmpty()) parts.append(" /XObject << ${images.joinToString(" ") { "/${it.name} ${it.id} 0 R" }} >>")
        if (fonts.isNotEmpty()) parts.append(" /Font << ${fonts.joinToString(" ") { "/${it.name} ${it.id} 0 R" }} >>")
        val states = opacities.values + listOfNotNull(overprint.takeIf { it != 0 })
        if (states.isNotEmpty()) parts.append(" /ExtGState << ${states.joinToString(" ") { "/GS$it $it 0 R" }} >>")
        val spaces = spots.map { "/${it.name} ${it.id} 0 R" } + listOfNotNull("/CS_screen $screen 0 R".takeIf { screen != 0 })
        if (spaces.isNotEmpty()) parts.append(" /ColorSpace << ${spaces.joinToString(" ")} >>")
        if (layers.isNotEmpty()) parts.append(" /Properties << ${layers.joinToString(" ") { "/${it.name} ${it.id} 0 R" }} >>")
        put(resources, parts.append(" >>").toString())
        val kids = pages.map { page ->
            val content = reserve()
            stream(content, "", Bytes().apply { text(page.content.toString()) }.toByteArray())
            val id = reserve()
            fun box(name: String, rect: Rect?) = rect?.let {
                " /$name [${number(it.x.points)} ${number(page.height.points - it.bottom.points)} ${number(it.right.points)} ${number(page.height.points - it.y.points)}]"
            }.orEmpty()
            put(
                id,
                "<< /Type /Page /Parent $tree 0 R /MediaBox [0 0 ${number(page.width.points)} ${number(page.height.points)}]${box("TrimBox", page.trim)}${box("BleedBox", page.bleed)} " +
                    "/Resources $resources 0 R /Contents $content 0 R >>",
            )
            id
        }
        put(tree, "<< /Type /Pages /Kids [${kids.joinToString(" ") { "$it 0 R" }}] /Count ${kids.size} >>")
        val info = reserve()
        val x4 = colour.standard == PdfStandard.X4
        // 2026-01-22T19:00:00Z as D:20260122190000Z.
        val date = colour.made.filter { it.isDigit() }.take(14).takeIf { it.length == 14 }?.let { "D:${it}Z" }
        val dates = if (date != null) " /CreationDate ($date) /ModDate ($date)" else ""
        put(info, "<< /Title ${literal(title)} /Creator ${literal(creator)} /Producer ${literal(creator)}$dates${if (x4) " /Trapped /False" else ""} >>")
        val shown = if (layers.isEmpty()) "" else {
            val all = layers.joinToString(" ") { "${it.id} 0 R" }
            " /OCProperties << /OCGs [$all] /D << /Name (Layers) /Order [$all] /ON [$all] >> >>"
        }
        val mark = mark(objects.size)
        var press = ""
        if (x4) {
            val profile = checkNotNull(colour.press)
            val profileId = reserve()
            stream(profileId, "/N 4", profile.bytes)
            val about = reserve()
            val text = Bytes().apply { bytes(xmp(mark, date).encodeToByteArray()) }.toByteArray()
            put(about, Bytes(text.size + 128).apply {
                // Left unpacked, so that a program that knows no PDF can still find it.
                text("<< /Type /Metadata /Subtype /XML /Length ${text.size} >>\nstream\n")
                bytes(text)
                text("\nendstream")
            }.toByteArray())
            press = " /Metadata $about 0 R /OutputIntents [<< /Type /OutputIntent /S /GTS_PDFX /OutputConditionIdentifier ${literal(profile.condition)} " +
                "/RegistryName (http://www.color.org) /Info ${literal(profile.name)} /DestOutputProfile $profileId 0 R >>]"
        }
        put(catalog, "<< /Type /Catalog /Pages $tree 0 R$shown$press >>")

        val out = Bytes(1 shl 16)
        out.text("%PDF-1.6\n%")
        out.bytes(byteArrayOf(0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte()))
        out.text("\n")
        val offsets = IntArray(objects.size)
        objects.forEachIndexed { index, body ->
            offsets[index] = out.size
            out.text("${index + 1} 0 obj\n")
            out.bytes(checkNotNull(body) { "object ${index + 1} was never written" })
            out.text("\nendobj\n")
        }
        val xref = out.size
        out.text("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        for (offset in offsets) out.text("${offset.toString().padStart(10, '0')} 00000 n \n")
        out.text("trailer\n<< /Size ${objects.size + 1} /Root $catalog 0 R /Info $info 0 R /ID [<$mark> <$mark>] >>\nstartxref\n$xref\n%%EOF\n")
        return out.toByteArray()
    }

    /** 32 hexadecimal digits that tell this file from another: from its title, when it was made and how much it holds. */
    private fun mark(count: Int): String {
        var first = -0x340d631b7bdddcdbL
        var second = 0x6c62272e07bb0142L
        for (char in "$title|${colour.made}|$count|${pages.size}|${pages.sumOf { it.content.length }}") {
            first = (first xor char.code.toLong()) * 0x100000001b3L
            second = (second xor (char.code.toLong() + 0x9e)) * 0x100000001b3L
        }
        return (first.toULong().toString(16).padStart(16, '0') + second.toULong().toString(16).padStart(16, '0')).uppercase()
    }

    /** What the file is, in the form a print shop's checks read. */
    private fun xmp(mark: String, date: String?): String {
        fun plain(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val made = colour.made.take(19).takeIf { date != null }?.let { "${it}Z" }
        val id = "uuid:${mark.substring(0, 8)}-${mark.substring(8, 12)}-${mark.substring(12, 16)}-${mark.substring(16, 20)}-${mark.substring(20)}".lowercase()
        return buildString {
            append("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
            append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
            append("<rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\" ")
            append("xmlns:pdf=\"http://ns.adobe.com/pdf/1.3/\" xmlns:xmpMM=\"http://ns.adobe.com/xap/1.0/mm/\" xmlns:pdfxid=\"http://www.npes.org/pdfx/ns/id/\">\n")
            append("<dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">${plain(title)}</rdf:li></rdf:Alt></dc:title>\n")
            append("<xmp:CreatorTool>${plain(creator)}</xmp:CreatorTool>\n")
            if (made != null) append("<xmp:CreateDate>$made</xmp:CreateDate>\n<xmp:ModifyDate>$made</xmp:ModifyDate>\n<xmp:MetadataDate>$made</xmp:MetadataDate>\n")
            append("<pdf:Producer>${plain(creator)}</pdf:Producer>\n<pdf:Trapped>False</pdf:Trapped>\n")
            append("<xmpMM:DocumentID>$id</xmpMM:DocumentID>\n<xmpMM:InstanceID>$id</xmpMM:InstanceID>\n")
            append("<xmpMM:VersionID>1</xmpMM:VersionID>\n<xmpMM:RenditionClass>default</xmpMM:RenditionClass>\n")
            append("<pdfxid:GTS_PDFXVersion>PDF/X-4</pdfxid:GTS_PDFXVersion>\n")
            append("</rdf:Description>\n</rdf:RDF>\n</x:xmpmeta>\n<?xpacket end=\"w\"?>")
        }
    }

    internal companion object {
        /** A number as PDF writes it: no exponent, at most four decimals. */
        fun number(value: Double): String {
            val rounded = (value * 10000).roundToLong()
            val whole = rounded / 10000
            val rest = kotlin.math.abs(rounded % 10000)
            val sign = if (rounded < 0 && whole == 0L) "-" else ""
            return if (rest == 0L) "$sign$whole" else "$sign$whole.${rest.toString().padStart(4, '0').trimEnd('0')}"
        }

        /** [name] as a PDF name: letters and digits, the rest as its code. */
        fun safe(name: String): String = name.encodeToByteArray().joinToString("") { byte ->
            val code = byte.toInt() and 0xFF
            if (code.toChar().isLetterOrDigit() && code < 128) code.toChar().toString() else "#" + code.toString(16).uppercase().padStart(2, '0')
        }

        fun hex4(value: Int) = value.toString(16).uppercase().padStart(4, '0')

        /** [text] as a PDF string: in Latin-1 where it fits, else as UTF-16 with its mark. */
        fun literal(text: String): String =
            if (text.all { it.code in 32..126 }) "(" + text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)") + ")"
            else "<FEFF" + text.map { hex4(it.code) }.joinToString("") + ">"
    }
}

/** One page of a [Pdf]. */
class PdfPage internal constructor(private val pdf: Pdf, val width: Length, val height: Length, internal val trim: Rect?, internal val bleed: Rect?) : SheetPage {
    internal val content = StringBuilder()

    init {
        // Millimetres from the top left, as the document measures.
        val unit = Pdf.number(72 / 25.4)
        content.append("$unit 0 0 -$unit 0 ${Pdf.number(height.points)} cm\n")
    }

    private fun n(value: Double) = Pdf.number(value)
    private fun op(text: String) {
        content.append(text).append('\n')
    }

    override fun save() = op("q")
    override fun restore() = op("Q")

    override fun translate(x: Double, y: Double) = op("1 0 0 1 ${n(x)} ${n(y)} cm")

    override fun scale(by: Double) = op("${n(by)} 0 0 ${n(by)} 0 0 cm")

    override fun fill(spot: SheetSpot) {
        spot as PdfSpot
        save()
        op("/${pdf.overprint()} gs")
        op("/${spot.name} cs 1 scn")
        op("f")
        restore()
    }

    override fun stroke(spot: SheetSpot, width: Double, dashes: List<Double>) {
        spot as PdfSpot
        save()
        op("/${pdf.overprint()} gs")
        op("/${spot.name} CS 1 SCN")
        op("${n(width)} w")
        op("1 J 1 j")
        if (dashes.isNotEmpty()) op("[${dashes.joinToString(" ") { n(it) }}] 0 d")
        op("S")
        restore()
    }

    override fun rotate(degrees: Double, x: Double, y: Double) {
        if (degrees == 0.0) return
        val angle = degrees * kotlin.math.PI / 180
        val cos = kotlin.math.cos(angle)
        val sin = kotlin.math.sin(angle)
        op("${n(cos)} ${n(sin)} ${n(-sin)} ${n(cos)} ${n(x - x * cos + y * sin)} ${n(y - x * sin - y * cos)} cm")
    }

    override fun begin(layer: SheetLayer) = op("/OC /${(layer as PdfLayer).name} BDC")
    override fun end() = op("EMC")

    override fun moveTo(x: Double, y: Double) = op("${n(x)} ${n(y)} m")
    override fun lineTo(x: Double, y: Double) = op("${n(x)} ${n(y)} l")
    override fun curveTo(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double) = op("${n(x1)} ${n(y1)} ${n(x2)} ${n(y2)} ${n(x)} ${n(y)} c")
    override fun close() = op("h")
    override fun rect(x: Double, y: Double, width: Double, height: Double) = op("${n(x)} ${n(y)} ${n(width)} ${n(height)} re")

    private fun alpha(ink: Ink) {
        if (ink.opacity < 1.0) op("/${pdf.opacity(ink.opacity)} gs")
    }

    override fun fill(ink: Ink) {
        save()
        alpha(ink)
        op(pdf.paint(ink, line = false))
        op("f")
        restore()
    }

    override fun stroke(ink: Ink, width: Double, dashes: List<Double>, round: Boolean) {
        save()
        alpha(ink)
        op(pdf.paint(ink, line = true))
        op("${n(width)} w")
        if (round) op("1 J 1 j")
        if (dashes.isNotEmpty()) op("[${dashes.joinToString(" ") { n(it) }}] 0 d")
        op("S")
        restore()
    }

    override fun clip() = op("W n")

    override fun image(image: SheetImage, x: Double, y: Double, width: Double, height: Double, over: Boolean) {
        image as PdfImage
        save()
        if (over) op("/${pdf.overprint()} gs")
        // A picture is drawn in a unit square whose top is up, so it is turned over within the page that counts down.
        op("${n(width)} 0 0 ${n(-height)} ${n(x)} ${n(y + height)} cm")
        op("/${image.name} Do")
        restore()
    }

    override fun text(font: SheetFont, size: Double, ink: Ink, x: Double, baseline: Double, text: String, tracking: Double, wordGap: Double, advances: DoubleArray?) {
        font as PdfFont
        if (text.isEmpty()) return
        val mm = size * 25.4 / 72
        val file = font.file
        val shown = StringBuilder("[<")
        for ((index, code) in FontFile.codes(text).withIndex()) {
            val glyph = file.glyph(code)
            font.used.getOrPut(glyph) { if (code > 0xFFFF) charArrayOf((0xD800 + ((code - 0x10000) shr 10)).toChar(), (0xDC00 + ((code - 0x10000) and 0x3FF)).toChar()).concatToString() else code.toChar().toString() }
            shown.append(Pdf.hex4(glyph))
            // Space between words is given as a step back of the pen, in thousandths of the size.
            if (code == 32 && wordGap != 0.0) shown.append("> ${n(-wordGap / mm * 1000)} <")
            val wanted = advances?.getOrNull(index)
            if (wanted != null) {
                val own = file.advance(glyph).toDouble() / file.unitsPerEm * mm
                if (kotlin.math.abs(wanted - own) > 0.0005) shown.append("> ${n(-(wanted - own) / mm * 1000)} <")
            }
        }
        shown.append(">] TJ")
        save()
        alpha(ink)
        op(pdf.paint(ink, line = false))
        op("BT")
        op("/${font.name} ${n(mm)} Tf")
        if (tracking != 0.0 && advances == null) op("${n(tracking)} Tc")
        op("1 0 0 -1 ${n(x)} ${n(baseline)} Tm")
        op(shown.toString())
        op("ET")
        restore()
    }
}
