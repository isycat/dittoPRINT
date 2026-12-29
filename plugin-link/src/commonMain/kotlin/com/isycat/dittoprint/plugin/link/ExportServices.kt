@file:Suppress("MagicNumber") // The numbers name the calls.

package com.isycat.dittoprint.plugin.link

import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.JobSide
import com.isycat.dittoprint.plugin.LayerUse
import com.isycat.dittoprint.plugin.PluginSetting
import com.isycat.dittoprint.plugin.Share
import com.isycat.dittoprint.plugin.SheetLimit
import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter
import com.isycat.editormodule.services.ServiceCalls
import com.isycat.editormodule.services.ServiceCodec
import com.isycat.editormodule.services.call

/** An export plugin, which the plugin's file provides to the program ([served]). */
interface ExportPluginService {
    suspend fun facts(): PluginFacts

    suspend fun export(job: JobFacts)
}

/** What an export plugin is, all but its export: see ExportPlugin. */
class PluginFacts(
    val id: String, val name: String, val about: String, val extension: String, val opensIn: String?,
    val usesLabel: String, val useLabel: String, val uses: List<LayerUse>, val roleUses: Map<LayerRole, String>, val otherUse: String,
    val settingsLabel: String, val settings: List<PluginSetting>, val limit: SheetLimit?,
)

/** An export as it starts: see ExportJob. The program knows it by [id] in the calls to [ExportJobService]. */
class JobFacts(
    val id: Long, val name: String, val sides: List<JobSide>, val dpi: Double, val layers: List<JobLayer>,
    /** What each setting is set to, by its id. */
    val values: Map<String, String>,
)

object ExportPluginCodec : ServiceCodec<ExportPluginService> {
    override val id = "com.isycat.dittoprint.plugin.link.ExportPluginService"
    override val version = 2

    override fun client(calls: ServiceCalls): ExportPluginService = object : ExportPluginService {
        override suspend fun facts() = calls.call(0, {}) {
            PluginFacts(
                string(), string(), string(), string(), maybe { string() }, string(), string(), list { use() }, list { role() to string() }.toMap(), string(),
                string(), list { setting() }, maybe { limit() },
            )
        }

        override suspend fun export(job: JobFacts) = calls.call(1, {
            long(job.id)
            string(job.name)
            list(job.sides) { side(it) }
            double(job.dpi)
            list(job.layers) { layer(it) }
            strings(job.values)
        }) {}
    }

    override suspend fun dispatch(service: ExportPluginService, method: Int, request: MessageReader, reply: MessageWriter) = with(request) {
        when (method) {
            0 -> reply.facts(service.facts())
            1 -> service.export(JobFacts(long(), string(), list { side() }, double(), list { layer() }, strings()))
            else -> error("the call $method is not known")
        }
    }

    private fun MessageWriter.facts(facts: PluginFacts) {
        for (text in listOf(facts.id, facts.name, facts.about, facts.extension)) string(text)
        maybe(facts.opensIn) { string(it) }
        string(facts.usesLabel)
        string(facts.useLabel)
        list(facts.uses) { use(it) }
        list(facts.roleUses.entries.toList()) {
            role(it.key)
            string(it.value)
        }
        string(facts.otherUse)
        string(facts.settingsLabel)
        list(facts.settings) { setting(it) }
        maybe(facts.limit) { limit(it) }
    }
}

/** The exports that run, which the program provides to the plugin's file ([ExportJobs]). [job] is the export's [JobFacts.id]. */
interface ExportJobService {
    suspend fun png(job: Long, side: Int, layers: Set<String>, shrink: Length, share: Share?): ByteArray

    suspend fun pixels(job: Long, side: Int, layers: Set<String>, dpi: Double): Pixels

    suspend fun progress(job: Long, share: Double)

    suspend fun file(job: Long, suffix: String, bytes: ByteArray)
}

object ExportJobCodec : ServiceCodec<ExportJobService> {
    override val id = "com.isycat.dittoprint.plugin.link.ExportJobService"
    override val version = 2

    override fun client(calls: ServiceCalls): ExportJobService = object : ExportJobService {
        override suspend fun png(job: Long, side: Int, layers: Set<String>, shrink: Length, share: Share?) = calls.call(0, {
            long(job)
            int(side)
            list(layers.toList()) { string(it) }
            length(shrink)
            maybe(share) { share(it) }
        }) { bytes() }

        override suspend fun pixels(job: Long, side: Int, layers: Set<String>, dpi: Double) = calls.call(1, {
            long(job)
            int(side)
            list(layers.toList()) { string(it) }
            double(dpi)
        }) { pixels() }

        override suspend fun progress(job: Long, share: Double) = calls.call(2, {
            long(job)
            double(share)
        }) {}

        override suspend fun file(job: Long, suffix: String, bytes: ByteArray) = calls.call(3, {
            long(job)
            string(suffix)
            bytes(bytes)
        }) {}
    }

    override suspend fun dispatch(service: ExportJobService, method: Int, request: MessageReader, reply: MessageWriter) = with(request) {
        when (method) {
            0 -> reply.bytes(service.png(long(), int(), list { string() }.toSet(), length(), maybe { share() }))
            1 -> reply.pixels(service.pixels(long(), int(), list { string() }.toSet(), double()))
            2 -> service.progress(long(), double())
            3 -> service.file(long(), string(), bytes())
            else -> error("the call $method is not known")
        }
    }
}
