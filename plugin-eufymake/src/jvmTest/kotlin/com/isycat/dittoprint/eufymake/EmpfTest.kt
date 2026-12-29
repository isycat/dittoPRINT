package com.isycat.dittoprint.eufymake

import com.isycat.dittoprint.eufymake.EufyMakePlugin.quarterAnticlockwise
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.refusal
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.zip.ZipFile
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmpfTest {
    private fun javaSeal(key: ByteArray, nonce: ByteArray, plain: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }.doFinal(plain)

    private fun javaOpen(key: ByteArray, nonce: ByteArray, sealed: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }.doFinal(sealed)

    @Test
    fun `the cipher gives what the standard's test case gives`() = runBlocking {
        // NIST's GCM test case 14: a key and nonce of zeros and one block of zeros.
        val out = ByteArray(32)
        AesGcm(ByteArray(32)).seal(ByteArray(12), ByteArray(16), out, 0)
        assertEquals("cea7403d4d606b6e074ec5d3baf39d18d0d1c8a799996bf0265b98b5d48ab919", out.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun `the cipher agrees with Java's at every length`() = runBlocking {
        val random = Random(7)
        for (length in listOf(0, 1, 15, 16, 17, 31, 32, 33, 1000, 70_001)) {
            val key = random.nextBytes(32)
            val nonce = random.nextBytes(12)
            val plain = random.nextBytes(length)
            val out = ByteArray(length + 16)
            AesGcm(key).seal(nonce, plain, out, 0)
            assertContentEquals(javaSeal(key, nonce, plain), out, "at $length bytes")
        }
    }

    /** A picture of noise, which does not compress: [width] × [height] pixels. */
    private fun noise(width: Int, height: Int, seed: Int): Pixels = Pixels(width, height, Random(seed).nextBytes(width * height * 4))

    private fun png(pixels: Pixels): ByteArray = PngWriter(pixels.width, pixels.height, alpha = true).apply { rows(pixels.rgba, pixels.height) }.end()

    private class Job(val size: Size, override val dpi: Double, override val layers: List<JobLayer>, val texture: String = "flat", override val sheets: Int = 1) : ExportJob {
        override val name = "Deck"

        override fun size(sheet: Int) = size
        val files = ArrayList<Pair<String, ByteArray>>()

        override suspend fun file(suffix: String, bytes: ByteArray) {
            files += suffix to bytes
        }

        val shrunk = ArrayList<Pair<String, Double>>()
        var last = 0f

        override fun value(setting: String) = when (setting) {
            "texture" -> texture
            "shrinkWhite" -> "0.1"
            else -> "white"
        }

        private fun picture(layers: Set<String>, dpi: Double): Pixels {
            val width = (size.width.mm * dpi / 25.4).toInt().coerceAtLeast(1)
            val height = (size.height.mm * dpi / 25.4).toInt().coerceAtLeast(1)
            return Pixels(width, height, Random(layers.first().hashCode()).nextBytes(width * height * 4))
        }

        override suspend fun png(sheet: Int, layers: Set<String>, shrink: Length): ByteArray {
            shrunk += layers.first() to shrink.mm
            val pixels = picture(layers, dpi)
            return PngWriter(pixels.width, pixels.height, alpha = true).apply { rows(pixels.rgba, pixels.height) }.end()
        }

        override suspend fun pixels(sheet: Int, layers: Set<String>, dpi: Double) = picture(layers, dpi)

        override suspend fun progress(share: Float) {
            check(share >= last) { "progress went back" }
            last = share
        }
    }

    private val a4 = Size(Length(210.0), Length(297.0))

    private fun layers() = listOf(
        JobLayer("d", "Depth", LayerRole.DEPTH, "raised"), JobLayer("o", "Overlay", LayerRole.OVERLAY, "gloss"),
        JobLayer("c", "Color", LayerRole.COLOR, "color"), JobLayer("w", "White", LayerRole.WHITE, "white"), JobLayer("x", "Cut", LayerRole.CUT, "none"),
    )

    /** The entries of the project in [file], by name in the file's order, read as another program reads them. */
    private fun entries(file: ByteArray): LinkedHashMap<String, ByteArray> {
        assertEquals("eufyMake", file.decodeToString(0, 8))
        val header = ByteBuffer.wrap(file).getInt(8)
        assertContentEquals(Empf.header(), file.copyOf(header))
        val zip = javaOpen(Empf.KEY, file.copyOfRange(header, header + 12), file.copyOfRange(header + 12, file.size))
        val path = Files.createTempFile("empf", ".zip")
        try {
            Files.write(path, zip)
            val out = LinkedHashMap<String, ByteArray>()
            ZipFile(path.toFile()).use { read ->
                for (entry in read.entries()) {
                    assertEquals(java.util.zip.ZipEntry.STORED, entry.method, entry.name)
                    assertEquals(entry.name.endsWith("/"), entry.isDirectory)
                    out[entry.name] = read.getInputStream(entry).readBytes()
                }
            }
            // Read from front to back as well, which goes by the entries' own headers.
            java.util.zip.ZipInputStream(ByteArrayInputStream(zip)).use { stream ->
                val names = generateSequence { stream.nextEntry }.map { it.name }.toList()
                assertEquals(out.keys.toList(), names)
            }
            return out
        } finally {
            Files.delete(path)
        }
    }

    @Test
    fun `a sheet becomes a project Studio's own reader takes`() = runBlocking {
        val job = Job(a4, 60.0, layers())
        EufyMakePlugin.export(job)
        val files = job.files
        assertEquals(1, files.size)
        assertEquals("", files[0].first)
        assertEquals(1f, job.last)
        // Only the white ink is shrunk.
        assertEquals(listOf("w" to 0.1, "c" to 0.0, "o" to 0.0, "d" to 0.0), job.shrunk)
        val entries = entries(files[0].second)
        assertEquals(
            listOf(
                "Metadata/", "Metadata/project_info.json", "Asset/", "Asset/images/", "Asset/images/thumbnail.png", "Asset/project_file/",
                "Asset/project_file/canvas_undefined_prop_0.dat", "Asset/project_file/canvas_undefined_prop_1.dat",
                "Asset/project_file/canvas_undefined_prop_2.dat", "Asset/project_file/canvas_undefined_prop_3.dat",
                "Asset/project_file/canvas_undefined.json", "Asset/font/", "Asset/font/font_mapping.json",
            ),
            entries.keys.toList(),
        )
        val thumbnail = ImageIO.read(ByteArrayInputStream(entries.getValue("Asset/images/thumbnail.png")))
        assertEquals(478, thumbnail.width)
        assertEquals(600, thumbnail.height)
        // The bed's top left is bare, and the sheet lies in its bottom right corner.
        assertEquals(0xFFFFFF, thumbnail.getRGB(5, 5) and 0xFFFFFF)
        assertTrue(thumbnail.getRGB(470, 590) and 0xFFFFFF != 0xFFFFFF)
        val canvas = entries.getValue("Asset/project_file/canvas_undefined.json").decodeToString()
        // White, colour, gloss, in that order, each a picture of the whole sheet turned onto its long side.
        val names = Regex("\"_layerNameCus\":\"(\\w+)\"").findAll(canvas).map { it.groupValues[1] }.toList()
        assertEquals(listOf("White", "Color", "Overlay", "Depth"), names)
        assertEquals(listOf("3", "1", "2", "2"), Regex("\"subPrintModel\":(\\d)").findAll(canvas).map { it.groupValues[1] }.toList())
        assertEquals(4, Regex("\"angle\":270,").findAll(canvas).count())
        assertEquals(4, Regex("\"pixelWidth\":496,\"pixelHeight\":702,").findAll(canvas).count())
        // 297 mm wide and 210 mm high on a bed of 333 × 418 mm, in units of a fiftieth of an inch.
        val left = (333 - 297) * 50 / 25.4
        val top = 418 * 50 / 25.4
        assertTrue("\"left\":${left.toString().take(10)}" in canvas, canvas.take(200))
        assertTrue("\"top\":${top.toString().take(10)}" in canvas, canvas.take(200))
        val picture = entries.getValue("Asset/project_file/canvas_undefined_prop_0.dat").decodeToString()
        assertTrue(picture.startsWith("data:image/png;base64,"))
        assertTrue("{\"__ref\":\"prop_0.dat\"}" in canvas)
        val read = ImageIO.read(ByteArrayInputStream(java.util.Base64.getDecoder().decode(picture.substringAfter(','))))
        assertEquals(496, read.width)
        val info = entries.getValue("Metadata/project_info.json").decodeToString()
        assertTrue("\"project_name\":\"Deck\"" in info)
        assertTrue("\\\"printMode\\\":\\\"sequential\\\"" in info)
        assertTrue("\\\"maskList\\\":[{\\\"maskId\\\":1,\\\"subPrintModel\\\":3,\\\"colorLayerNum\\\":-1,\\\"whiteLayerNum\\\":1,\\\"varnishLayerNum\\\":-1}" in info)
        assertEquals("{}", entries.getValue("Asset/font/font_mapping.json").decodeToString())
    }

    /** The layer's own height is taken as far as the printer makes it. */
    @Test
    fun `the texture height follows the layer`() {
        assertEquals(listOf(0.3, 0.3, 0.8, 2.0), listOf(null, Length(0.1), Length(0.8), Length(5.0)).map { EufyMakePlugin.raised(it) })
    }

    @Test
    fun `a height map is printed raised where the texture is not flat`() = runBlocking {
        val files = Job(a4, 10.0, layers(), texture = "0.6", sheets = 2).also { EufyMakePlugin.export(it) }.files
        assertEquals(listOf("-1", "-2"), files.map { it.first })
        val canvas = entries(files[1].second).getValue("Asset/project_file/canvas_undefined.json").decodeToString()
        assertEquals(1, Regex("\"_layerName\":\"Texture Layer\"").findAll(canvas).count())
        assertTrue("\"thickness\":0.6," in canvas)
        assertTrue("\"originX\":\"center\"" in canvas)
        // A small picture is held in the canvas itself.
        assertTrue("\"src\":\"data:image/png;base64," in canvas)
        assertTrue("\"project_name\":\"Deck 2\"" in entries(files[1].second).getValue("Metadata/project_info.json").decodeToString())
    }

    /** Studio's hash, written the plain way over the whole text. */
    private fun hash(text: String): String {
        val head = text.substringBefore(',')
        val body = text.substringAfter(',')
        val parts = arrayListOf(head, body.length.toString(), body.take(200))
        for (eighth in 1..7) {
            val at = (body.length.toLong() * eighth / 8).toInt()
            parts += body.substring(maxOf(0, at - 50), minOf(body.length, at + 50))
        }
        if (body.length > 200) parts += body.takeLast(200)
        var first = 5381
        var second = 52711
        for (c in parts.joinToString(":")) {
            first = first * 33 + c.code
            second = second * 33 + c.code
        }
        return "%08x%08x".format(first, second)
    }

    @Test
    fun `a picture's hash is Studio's`() {
        for (size in listOf(1, 6, 40)) {
            val url = DataUrl(png(noise(size, size, size)))
            assertEquals(hash(url.bytes.decodeToString()), url.cacheHash)
        }
    }

    @Test
    fun `a sheet lies on its long side in the bed's bottom right corner where it fits`() {
        val portrait = assertNotNull(EufyMakePlugin.placement(a4))
        assertTrue(portrait.turned)
        assertEquals(listOf(36.0, 208.0, 297.0, 210.0), listOf(portrait.x, portrait.y, portrait.width, portrait.height))
        val landscape = assertNotNull(EufyMakePlugin.placement(Size(Length(297.0), Length(210.0))))
        assertTrue(!landscape.turned)
        assertEquals(listOf(36.0, 208.0), listOf(landscape.x, landscape.y))
        // Too high to lie down, it stands.
        assertTrue(!assertNotNull(EufyMakePlugin.placement(Size(Length(300.0), Length(400.0)))).turned)
        assertTrue(assertNotNull(EufyMakePlugin.placement(Size(Length(400.0), Length(300.0)))).turned)
        assertNull(EufyMakePlugin.placement(Size(Length(400.0), Length(400.0))))
        assertNotNull(EufyMakePlugin.refusal(Size(Length(400.0), Length(400.0))))
        assertNull(EufyMakePlugin.refusal(a4))
    }

    @Test
    fun `a quarter turn anticlockwise puts the top edge at the left`() {
        // Two pixels side by side: red, then green.
        val picture = Pixels(2, 1, byteArrayOf(-1, 0, 0, -1, 0, -1, 0, -1))
        val turned = picture.quarterAnticlockwise()
        assertEquals(1 to 2, turned.width to turned.height)
        // Green was at the right, and is now at the top.
        assertContentEquals(byteArrayOf(0, -1, 0, -1, -1, 0, 0, -1), turned.rgba)
    }
}
