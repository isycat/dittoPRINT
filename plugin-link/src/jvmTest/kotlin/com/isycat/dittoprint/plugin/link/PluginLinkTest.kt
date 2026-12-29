package com.isycat.dittoprint.plugin.link

import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.JobSide
import com.isycat.dittoprint.plugin.Share
import com.isycat.dittoprint.plugin.LayerUse
import com.isycat.dittoprint.plugin.NumberSetting
import com.isycat.dittoprint.plugin.PickSetting
import com.isycat.dittoprint.plugin.SheetLimit
import com.isycat.dittoprint.plugin.refusal
import com.isycat.dittoprint.plugin.start
import com.isycat.dittoprint.plugin.use
import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter
import com.isycat.editormodule.services.ServiceCalls
import com.isycat.editormodule.services.ServiceCodec
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** A plugin and a program that know each other by messages alone. */
class PluginLinkTest {
    /** [service] behind its messages, each read to its end. */
    private fun <S : Any> ServiceCodec<S>.across(service: () -> S): S = client(
        ServiceCalls { method, request ->
            val reader = MessageReader(request)
            val reply = MessageWriter()
            dispatch(service(), method, reader, reply)
            check(reader.atEnd) { "the call $method left some of its message unread" }
            reply.toBytes()
        },
    )

    private class Plugin(val exports: suspend (ExportJob) -> Unit = {}) : ExportPlugin {
        override val id = "sample"
        override val name = "Sample"
        override val about = "A file (.smp)"
        override val extension = "smp"
        override val opensIn = "Sample Studio"
        override val usesLabel = "Inks"
        override val useLabel = "Ink"
        override val uses = listOf(LayerUse("ink", "Ink", tint = 0x123456), LayerUse("raised", "Raised"), LayerUse("none", "Not printed", printed = false))
        override val roleUses = mapOf(LayerRole.COLOR to "ink", LayerRole.DEPTH to "raised")
        override val otherUse = "none"
        override val settingsLabel = "Printing"
        override val settings = listOf(
            NumberSetting("shrink", "Shrink", 0.1, "mm", 0.0, 2.0, decimals = 2),
            PickSetting("texture", "Texture", listOf("flat" to "Flat", "layer" to "Raised"), "flat", withUse = mapOf("raised" to "layer")),
        )
        override val limit = SheetLimit(Size(Length(300.0), Length(400.0)), "the bed")
        override suspend fun export(job: ExportJob) = exports(job)
    }

    private class Export : ExportJob {
        override val name = "Deck ä"
        override val sides = listOf(JobSide("Deck ä", "", Size(Length(210.0), Length(297.0)), setOf("c", "d")), JobSide("Deck ä back", "-back", Size(Length(211.0), Length(297.0)), setOf("c")))
        override val dpi = 1130.5
        override val layers = listOf(JobLayer("c", "Color", LayerRole.COLOR, "ink"), JobLayer("d", "Depth", LayerRole.DEPTH, "raised", Length(0.8)))
        val said = ArrayList<String>()
        override fun value(setting: String) = if (setting == "shrink") "0.25" else "layer"
        override suspend fun png(side: Int, layers: Set<String>, shrink: Length, share: Share?) = "png $side $layers ${shrink.mm} ${share?.from} ${share?.until}".encodeToByteArray()
        override suspend fun pixels(side: Int, layers: Set<String>, dpi: Double) = Pixels(2, 1, ByteArray(8) { (it - 3).toByte() })
        override suspend fun progress(share: Float) {
            said += "progress $share"
        }

        override suspend fun file(suffix: String, bytes: ByteArray) {
            said += "file $suffix ${bytes.decodeToString()}"
        }
    }

    private suspend fun loaded(plugin: ExportPlugin): ExportPlugin {
        val jobs = ExportJobs()
        val service = served(plugin, ExportJobCodec.across { jobs })
        return loadedPlugin(ExportPluginCodec.across { service }, jobs)
    }

    @Test
    fun `the program sees the plugin as it is`() = runBlocking {
        val here = Plugin()
        val there = loaded(here)
        fun ExportPlugin.told() = listOf(id, name, about, extension, opensIn, usesLabel, useLabel, roleUses, otherUse, settingsLabel) +
            uses.map { listOf(it.id, it.label, it.printed, it.tint) } +
            settings.map {
                when (it) {
                    is NumberSetting -> listOf(it.id, it.label, it.default, it.unit, it.least, it.most, it.decimals)
                    is PickSetting -> listOf(it.id, it.label, it.options, it.default, it.withUse)
                }
            } + limit?.of + limit?.size
        assertEquals(here.told(), there.told())
    }

    @Test
    fun `an export runs in the plugin with the program's pictures`() = runBlocking {
        val export = Export()
        var seen = emptyList<Any?>()
        loaded(
            Plugin { job ->
                seen = listOf(job.name, job.sides.size, job.dpi, job.sides[1].name, job.sides[1].suffix, job.sides[1].size.width.mm, job.sides[1].layers, job.number("shrink"), job.value("texture")) +
                    job.layers.map { listOf(it.id, it.name, it.role, it.use, it.height?.mm) }
                job.progress(0.5f)
                assertContentEquals(ByteArray(8) { (it - 3).toByte() }, job.pixels(0, setOf("c"), 72.0).rgba)
                job.file("-2", job.png(1, setOf("c", "d"), Length(0.25), Share(0.25f, 0.5f)) + job.png(0, setOf("c")))
            },
        ).export(export)
        assertEquals(
            listOf("Deck ä", 2, 1130.5, "Deck ä back", "-back", 211.0, setOf("c"), 0.25, "layer", listOf("c", "Color", LayerRole.COLOR, "ink", null), listOf("d", "Depth", LayerRole.DEPTH, "raised", 0.8)),
            seen,
        )
        assertEquals(listOf("progress 0.5", "file -2 png 1 [c, d] 0.25 0.25 0.5png 0 [c] 0.0 null null"), export.said)
    }

    @Test
    fun `an export that has ended is not answered`() = runBlocking {
        var kept: ExportJob? = null
        loaded(Plugin { kept = it }).export(Export())
        assertFailsWith<IllegalStateException> { kept!!.png(0, setOf("c")) }
        Unit
    }

    @Test
    fun `layers and settings start as the plugin says`() {
        val plugin = Plugin()
        assertEquals(listOf("ink", "none", "none"), listOf(plugin.use(LayerRole.COLOR, false), plugin.use(LayerRole.COLOR, true), plugin.use(LayerRole.CUT, false)))
        val color = JobLayer("c", "Color", LayerRole.COLOR, "ink")
        val depth = JobLayer("d", "Depth", LayerRole.DEPTH, "raised")
        assertEquals(listOf("0.1", "flat"), plugin.settings.map { plugin.start(it, listOf(color)) })
        assertEquals("layer", plugin.start(plugin.settings[1], listOf(color, depth)))
        assertNull(plugin.refusal(Size(Length(400.0), Length(300.0))))
        assertEquals("The sheet is larger than the bed, 300 × 400 mm", plugin.refusal(Size(Length(310.0), Length(310.0))))
    }
}
