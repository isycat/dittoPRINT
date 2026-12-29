package com.isycat.dittoprint.read

import com.isycat.dittoprint.plugin.PluginArchive
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PluginArchiveTest {
    private fun zip(vararg names: String): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                if (!name.endsWith("/")) zip.write(name.encodeToByteArray())
            }
        }
    }.toByteArray()

    @Test
    fun `a plugin's files are read by their path in its directory`() {
        val plugin = PluginArchive.read(zip("magic/", "magic/module.dll", "magic/fonts/a.ttf"), "module.dll")
        assertEquals("magic", plugin.directory)
        assertEquals(setOf("module.dll", "fonts/a.ttf"), plugin.files.keys)
        assertContentEquals("magic/fonts/a.ttf".encodeToByteArray(), plugin.files["fonts/a.ttf"])
    }

    @Test
    fun `what is no plugin for this system is refused`() {
        for (names in listOf(listOf("magic/libmodule.so"), listOf("module.dll"), listOf("a/b/module.dll"))) {
            assertFailsWith<IllegalArgumentException>("$names") { PluginArchive.read(zip(*names.toTypedArray()), "module.dll") }
        }
    }

    @Test
    fun `a file that would go outside its directory is refused`() {
        for (name in listOf("other/a.txt", "a.txt", "magic/../../a.txt", "magic/..\\a.txt", "magic/c:a.txt", "../magic/a", "magic//a")) {
            assertFailsWith<IllegalArgumentException>(name) { PluginArchive.read(zip("magic/module.dll", name), "module.dll") }
        }
        assertFailsWith<IllegalArgumentException> { PluginArchive.read(zip("../module.dll"), "module.dll") }
    }
}
