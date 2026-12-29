package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.plugin.InstalledPlugin
import com.isycat.dittoprint.plugin.LayerUse
import com.isycat.dittoprint.plugin.PluginSetting
import com.isycat.dittoprint.plugin.NumberSetting
import com.isycat.dittoprint.plugin.PickSetting
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.Preferences
import toolkit.files.systemFiles
import toolkit.files.walk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginListTest {
    private fun inDirectory(run: suspend (FilePath) -> Unit) = runBlocking {
        val directory = systemFiles.temporaryDirectory("plugins")
        try {
            run(directory)
        } finally {
            for (entry in systemFiles.walk(directory).asReversed()) systemFiles.delete(entry.path)
            systemFiles.delete(directory)
        }
    }

    private suspend fun plugin(place: FilePath, name: String) {
        systemFiles.write(place.resolve(name).resolve("module.so"), byteArrayOf(1))
        systemFiles.write(place.resolve(name).resolve("fonts").resolve("a.ttf"), byteArrayOf(2))
    }

    @Test
    fun whatIsTurnedOffStaysOff() = inDirectory { directory ->
        val store = Preferences(directory.resolve("preferences"))
        PluginChoices(store).turn("magic", "Magic: The Gathering", on = false)
        assertEquals(mapOf("magic" to "Magic: The Gathering"), PluginChoices(store).off)
        PluginChoices(store).turn("magic", "Magic: The Gathering", on = true)
        assertEquals(emptyMap(), PluginChoices(store).off)
    }

    @Test
    fun aRemovedPluginIsDeletedAtTheNextStartAndNoOther() = inDirectory { directory ->
        val store = Preferences(directory.resolve("preferences"))
        val place = directory.resolve("plugins")
        plugin(place, "magic")
        plugin(place, "pokemon")
        systemFiles.write(place.resolve("notes").resolve("a.txt"), byteArrayOf(3))
        val plugins = PluginDirectory(place, "module.so", systemFiles)
        assertEquals(listOf("magic", "pokemon"), plugins.names())
        val choices = PluginChoices(store)
        choices.turn("magic", "Magic", on = false)
        choices.remove("magic", true)
        // Names of no plugin delete nothing.
        for (name in listOf("notes", "..", "gone")) choices.remove(name, true)
        assertEquals(listOf("magic", "pokemon"), plugins.names())
        val next = PluginChoices(store)
        plugins.deleteRemoved(next)
        assertNull(systemFiles.kind(place.resolve("magic")))
        assertEquals(listOf("pokemon"), plugins.names())
        assertTrue(systemFiles.kind(place.resolve("notes").resolve("a.txt")) != null)
        assertEquals(emptySet(), PluginChoices(store).removed)
        assertEquals(emptyMap(), PluginChoices(store).off)
    }

    @Test
    fun aPluginIsInstalledFromAZipFileOnce() = inDirectory { directory ->
        // A zip file of stored entries: magic/module.so and magic/a.txt.
        val zip = directory.resolve("magic.zip")
        systemFiles.write(zip, storedZip("magic/module.so" to "one", "magic/a.txt" to "two"))
        val list = PluginList(emptyList(), PluginChoices(null), PluginDirectory(directory.resolve("plugins"), "module.so", systemFiles))
        list.add(zip)
        assertEquals(listOf("magic"), list.directory!!.names())
        assertEquals("two", systemFiles.read(directory.resolve("plugins").resolve("magic").resolve("a.txt")).decodeToString())
        assertEquals("magic · loads when dittoPRINT restarts", list.about(list.installed.single()))
        assertTrue("installed already" in assertFailsWith<IllegalStateException> { list.add(zip) }.message!!)
        assertEquals(1, list.installed.size)
    }

    @Test
    fun aPluginSaysHowItStands() {
        val magic = InstalledPlugin("magic", "Magic", listOf("Magic card"))
        val broken = InstalledPlugin("broken", "broken", loaded = false, problem = "it did not answer")
        val list = PluginList(listOf(magic, broken))
        assertEquals("magic · adds Magic card", list.about(magic))
        assertEquals("broken · could not be loaded: it did not answer", list.about(broken))
        list.choices.turn("magic", "Magic", on = false)
        list.choices.turn("broken", "broken", on = false)
        assertEquals("magic · turns off when the page is reloaded", list.about(magic))
        assertEquals("broken · off", list.about(broken))
        assertTrue(!list.failed(broken))
    }

    @Test
    fun aKeptValueThePluginDoesNotHaveIsNotUsed() {
        val pick = PickSetting("material", "Material", listOf("5" to "Plastic", "1" to "Wood"), "5")
        val number = NumberSetting("x", "Offset", 0.0, "mm", 0.0, 10.0)
        val plugin = TestPlugin(listOf(pick, number))
        for ((set, kept) in listOf("1" to "1", "77" to null)) {
            PrintPrefs.setPlugin(plugin.key(pick), set)
            assertEquals(kept, plugin.chosen(pick))
        }
        for ((set, kept) in listOf("3.5" to "3.5", "11.0" to null, "x" to null)) {
            PrintPrefs.setPlugin(plugin.key(number), set)
            assertEquals(kept, plugin.chosen(number))
        }
        PrintPrefs.setPlugin(plugin.key(pick), null)
        PrintPrefs.setPlugin(plugin.key(number), null)
        assertEquals(emptyMap(), PrintPrefs.pluginValues)
    }
}

private class TestPlugin(override val settings: List<PluginSetting>) : ExportPlugin {
    override val id = "test"
    override val name = "Test"
    override val about = "A test's"
    override val extension = "test"
    override val usesLabel = "Uses"
    override val useLabel = "Use"
    override val uses = listOf(LayerUse("none", "Not printed"))
    override val roleUses = emptyMap<LayerRole, String>()
    override val otherUse = "none"
    override val settingsLabel = "Settings"
    override val limit = null
    override suspend fun export(job: ExportJob) {}
}

/** A zip file of [files], not compressed. */
private fun storedZip(vararg files: Pair<String, String>): ByteArray {
    val out = ArrayList<Byte>()
    val directory = ArrayList<Byte>()
    fun ArrayList<Byte>.number(value: Long, bytes: Int) = repeat(bytes) { add((value shr (8 * it)).toByte()) }
    for ((name, text) in files) {
        val bytes = text.encodeToByteArray()
        val at = out.size.toLong()
        for ((to, central) in listOf(out to false, directory to true)) {
            to.number(if (central) 0x02014b50 else 0x04034b50, 4)
            if (central) to.number(20, 2)
            to.number(20, 2)
            to.number(0, 8)
            to.number(crc(bytes), 4)
            to.number(bytes.size.toLong(), 4)
            to.number(bytes.size.toLong(), 4)
            to.number(name.length.toLong(), 2)
            to.number(0, 2)
            if (central) {
                to.number(0, 10)
                to.number(at, 4)
            }
            to.addAll(name.encodeToByteArray().toList())
        }
        out.addAll(bytes.toList())
    }
    val start = out.size.toLong()
    out.addAll(directory)
    out.number(0x06054b50, 4)
    out.number(0, 4)
    out.number(files.size.toLong(), 2)
    out.number(files.size.toLong(), 2)
    out.number(directory.size.toLong(), 4)
    out.number(start, 4)
    out.number(0, 2)
    return out.toByteArray()
}

private fun crc(bytes: ByteArray): Long {
    var crc = 0xFFFFFFFFL
    for (byte in bytes) {
        crc = crc xor (byte.toLong() and 0xFF)
        repeat(8) { crc = if (crc and 1L == 1L) (crc shr 1) xor 0xEDB88320L else crc shr 1 }
    }
    return crc xor 0xFFFFFFFFL
}
