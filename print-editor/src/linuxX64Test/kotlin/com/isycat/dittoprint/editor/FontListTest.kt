package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.SelectField
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.cinterop.toKString
import toolkit.files.FilePath
import toolkit.files.systemFiles
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private typealias DocumentStyle = com.isycat.dittoprint.model.TextStyle

/** The files of `print-fonts`, read before a test so that its steps wait for none. */
private val carriedFiles: Map<String, ByteArray> by lazy {
    runBlocking { systemFiles.entries(FilePath.of("../print-fonts")).associate { it.path.name to systemFiles.read(it.path) } }
}

/** A name in the font list is drawn once and stays, and nothing is fetched while online fonts are off. */
class FontListTest {
    /** The files the program carries, and a web that answers with a font and counts what it is asked. */
    private class Files(val stored: MutableMap<String, ByteArray> = mutableMapOf()) : FontFiles {
        val asked = mutableListOf<String>()
        override suspend fun bundled(file: String): ByteArray? = carriedFiles[file]
        override suspend fun fetched(address: String): ByteArray? {
            asked += address
            return bundled("Caveat-400.ttf")
        }
        override suspend fun kept(name: String): ByteArray? = stored[name]
        override suspend fun keep(name: String, bytes: ByteArray) { stored[name] = bytes }
        override suspend fun keptNames(): List<String> = stored.keys.toList()
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    private fun shelf(files: Files, online: () -> Boolean, look: suspend (FontShelf) -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val shelf = FontShelf(files, online)
        assertFalse(shelf.ready)
        shelf.load(scope)
        assertTrue(shelf.ready)
        look(shelf)
        scope.cancel()
    }

    private suspend fun settle() = repeat(200) { yield() }

    @Test
    fun nothingIsFetchedWhileOnlineFontsAreOff() {
        val files = Files()
        shelf(files, { false }) { shelf ->
            assertEquals(listOf("Bitter", "Caveat", "JetBrains Mono", "Playfair Display", "Roboto"), shelf.listed.map { it.name })
            val style = DocumentStyle(family = "Lobster")
            shelf.want("Lobster", style.weight, style.italic)
            settle()
            assertTrue(shelf.ready)
            assertEquals(emptyList(), files.asked)
            assertTrue(shelf.notDownloaded(style))
            assertNull(shelf.own(style))

            shelf.download(style)
            settle()
            assertEquals(1, files.asked.size)
            assertFalse(shelf.notDownloaded(style))
            assertNotNull(shelf.own(style))
            assertTrue("Lobster" in shelf.listed.map { it.name })
        }
        // The next start has the copy.
        shelf(Files(files.stored), { false }) { shelf ->
            assertTrue("Lobster" in shelf.listed.map { it.name })
            shelf.want("Lobster", 400, false)
            settle()
            assertNotNull(shelf.own(DocumentStyle(family = "Lobster")))
        }
    }

    @Test
    fun aNameKeepsItsFontWhenTheFamilyIsRead() {
        val files = Files()
        shelf(files, { true }) { shelf ->
            assertTrue(shelf.listed.size > 2000)
            val before = shelf.listed.associate { it.name to shelf.nameFont(it.name) }
            assertTrue(before.values.count { it != null } > 1900)
            assertEquals(emptyList(), files.asked)
            for (family in listOf("Lobster", "Pacifico", "Bitter")) shelf.want(family, 700, false)
            settle()
            assertNotNull(shelf.family("Lobster"))
            for ((family, font) in before) assertSame(font, shelf.nameFont(family), family)
        }
    }

    /** Pointing at a row downloads its font, and the open list looks as before. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun theOpenListDoesNotChangeAsFontsArrive() = shelf(Files(), { true }) { shelf ->
        val scene = ImageComposeScene(500, 600, Density(1f)) {
            SelectField(
                shelf.listed.map { Option(it.name, it.name, font = shelf.nameFont(it.name)) }, "Lobster", {}, "Font", Modifier.width(300.dp),
                onPreview = { family -> if (family != null) shelf.want(family, 400, false) }, search = "Search fonts",
            )
        }
        try {
            var time = 0L
            suspend fun drawn(): ByteArray {
                var image = scene.render(time)
                repeat(40) {
                    time += 16_000_000
                    settle()
                    image = scene.render(time)
                }
                return org.jetbrains.skia.Bitmap.makeFromImage(image).readPixels()!!
            }
            val closed = drawn()
            scene.sendPointerEvent(PointerEventType.Move, Offset(100f, 15f))
            scene.sendPointerEvent(PointerEventType.Press, Offset(100f, 15f))
            scene.sendPointerEvent(PointerEventType.Release, Offset(100f, 15f))
            drawn()
            val at = Offset(100f, 300f)
            scene.sendPointerEvent(PointerEventType.Move, at)
            scene.sendPointerEvent(PointerEventType.Move, at + Offset(3f, 0f))
            val first = drawn()
            assertFalse(closed.contentEquals(first), "the list is open")
            for (family in shelf.listed) if (family.name.startsWith("L")) shelf.want(family.name, 400, false)
            // The rows, from 72 px down: above them blinks the text cursor of the search field.
            val rows = 72 * 500 * 4
            assertTrue(first.drop(rows) == drawn().drop(rows), "the open list changed")
        } finally {
            scene.close()
        }
    }

    /** Every name has all its letters and is as high as every other, so no row moves. */
    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    @Test
    fun everyNameIsAsHighAsTheOthers() = shelf(Files(), { true }) { shelf ->
        val sizes = HashMap<String, androidx.compose.ui.unit.IntSize>()
        val names = shelf.listed.filter { !it.bundled && shelf.nameFont(it.name) != null }.map { it.name }
        val scene = ImageComposeScene(8000, 4000, Density(1f)) {
            Row {
                for (some in names.chunked(100)) Column(Modifier.width(390.dp)) {
                    for (name in some) BasicText(name, Modifier.onSizeChanged { sizes[name] = it }, TextStyle(fontFamily = shelf.nameFont(name), fontSize = 16.sp), softWrap = false)
                }
            }
        }
        try {
            val image = scene.render()
            assertEquals(names.size, sizes.size)
            assertEquals(1, sizes.values.map { it.height }.distinct().size, "heights ${sizes.entries.groupBy({ it.value.height }, { it.key }).mapValues { it.value.take(3) }}")
            assertEquals(emptyList(), sizes.filter { it.value.width < 8 }.keys.toList())
            platform.posix.getenv("DITTOPRINT_LOOK")?.let { directory ->
                systemFiles.write(FilePath.of("${directory.toKString()}/font-names.png"), image.encodeToData()!!.bytes)
            }
        } finally {
            scene.close()
        }
    }
}
